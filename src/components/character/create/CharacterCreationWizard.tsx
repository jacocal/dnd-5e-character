"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { ChevronLeft, ChevronRight, Check, Loader2, Sparkles } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
    ABILITIES,
    AbilityKey,
    AsiChoiceEntry,
    CreationCatalog,
    PreviewResolvedSheet,
    ValidationIssue,
    WizardDraftState,
    getAsiLevelsForClass,
    getDefaultSizeForRace,
} from "./creationTypes";
import CreationPreviewSidebar from "./CreationPreviewSidebar";
import QuickStartPresets from "./QuickStartPresets";
import { Level1CharacterPreset, buildDraftFromPreset } from "./level1Presets";
import StepClassAndLevel from "./steps/StepClassAndLevel";
import StepSpeciesAndBackground from "./steps/StepSpeciesAndBackground";
import StepAbilityScores from "./steps/StepAbilityScores";
import StepProficienciesAndFeatures from "./steps/StepProficienciesAndFeatures";
import StepSpellsAndEquipment from "./steps/StepSpellsAndEquipment";
import StepIdentityAndReview from "./steps/StepIdentityAndReview";

const STEPS = [
    { label: "Class & Level", short: "Class" },
    { label: "Species & Origin", short: "Origin" },
    { label: "Ability Scores", short: "Stats" },
    { label: "Skills & Features", short: "Features" },
    { label: "Spells & Gear", short: "Gear" },
    { label: "Portrait & Finish", short: "Finish" },
] as const;

interface Props {
    catalog: CreationCatalog;
}

export default function CharacterCreationWizard({ catalog }: Props) {
    const router = useRouter();
    const initialClass = catalog.classes.find((c) => c.id === "fighter") || catalog.classes[0];
    const initialRace = catalog.races.find((r) => r.id === "human") || catalog.races[0];
    const initialBg = catalog.backgrounds[0];
    const initialAllowedBgAbils: AbilityKey[] = (initialBg?.abilityOptions || [])
        .map((a) => a.toLowerCase() as AbilityKey)
        .filter((a) => ABILITIES.includes(a));

    const [step, setStep] = useState(0);
    const [activePresetId, setActivePresetId] = useState<string | null>(null);
    const [submitting, setSubmitting] = useState(false);
    const [submitError, setSubmitError] = useState<string | null>(null);
    const [preview, setPreview] = useState<PreviewResolvedSheet | null>(null);
    const [previewLoading, setPreviewLoading] = useState(false);
    const abortRef = useRef<AbortController | null>(null);

    const [draft, setDraft] = useState<WizardDraftState>(() => ({
        classId: initialClass?.id || "fighter",
        level: 1,
        subclassId: "",
        hpMode: "auto",
        manualHp: null,
        asiChoices: {},

        raceId: initialRace?.id || "human",
        size: getDefaultSizeForRace(initialRace?.id || "human"),
        backgroundId: initialBg?.id || "",
        humanOriginFeatId: "",
        humanSkillProficiency: "",

        abilityMethod: "pointbuy",
        baseAbilities: { str: 15, dex: 14, con: 13, int: 12, wis: 10, cha: 8 },
        standardAssignments: { str: 15, dex: 14, con: 13, int: 12, wis: 10, cha: 8 },
        rolledValues: [],
        rollAssignments: { str: null, dex: null, con: null, int: null, wis: null, cha: null },
        bonusMode: "2and1",
        primaryBonus: initialAllowedBgAbils[0] || null,
        secondaryBonus: initialAllowedBgAbils[1] || null,
        tripleBonus: [],

        classSkills: [],
        toolProficiencyChoice: "",
        languages: ["elvish", "dwarvish"],
        featureChoices: {},
        masteredWeaponIds: [],

        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: [],
        selectedSpellIds: [],
        preparedSpellIds: [],
        grantedSpellSelections: {},

        name: "",
        alignment: "Neutral Good",
        imageUrl: null,
        appearance: "",
        backstory: "",
        notes: "",
    }));

    const selectedClass = catalog.classes.find((c) => c.id === draft.classId);
    const selectedBg = catalog.backgrounds.find((b) => b.id === draft.backgroundId);

    const allowedBackgroundAbilities: AbilityKey[] = useMemo(() => {
        const opts = (selectedBg?.abilityOptions || [])
            .map((a) => a.toLowerCase() as AbilityKey)
            .filter((a) => ABILITIES.includes(a));
        return opts.length > 0 ? opts : ABILITIES;
    }, [selectedBg]);

    // Compute cumulative ASI bonuses & additional feats from Step 1 milestones (Lv 4+)
    const asiLevels = useMemo(
        () => getAsiLevelsForClass(draft.classId, draft.level),
        [draft.classId, draft.level]
    );

    const { asiBonuses, additionalFeatIds, abilityCap } = useMemo(() => {
        const bonuses: Record<AbilityKey, number> = { str: 0, dex: 0, con: 0, int: 0, wis: 0, cha: 0 };
        const featIds: string[] = [];
        for (const lvl of asiLevels) {
            const entry = draft.asiChoices[lvl];
            if (!entry) continue;
            if (entry.mode === "asi") {
                if (entry.ability1) bonuses[entry.ability1] += 1;
                if (entry.ability2) bonuses[entry.ability2] += 1;
            } else if (entry.mode === "feat" && entry.featId) {
                featIds.push(entry.featId);
            }
        }
        const hasBoon = featIds.some((id) => {
            const f = catalog.feats.find((ft) => ft.id === id);
            return f?.category === "epic_boon" || id.startsWith("boon-");
        });
        return { asiBonuses: bonuses, additionalFeatIds: featIds, abilityCap: hasBoon ? 30 : 20 };
    }, [asiLevels, draft.asiChoices, catalog.feats]);

    // Compute starting equipment IDs + GP
    const { startingEquipmentIds, startingGp, toolProficiencies } = useMemo(() => {
        const items: string[] = [];
        let gp = 0;
        const cOpt = selectedClass?.startingEquipmentOptions?.[draft.classEquipmentOption];
        if (cOpt) {
            items.push(...(cOpt.items || []));
            gp += cOpt.gp || 0;
        }
        const bOpt = selectedBg?.startingEquipmentOptions?.[draft.backgroundEquipmentOption];
        if (bOpt) {
            items.push(...(bOpt.items || []));
            gp += bOpt.gp || 0;
        }
        const tools: string[] = [...(selectedBg?.toolProficiencies?.fixed || [])];
        if (draft.toolProficiencyChoice) {
            tools.push(draft.toolProficiencyChoice);
            items.push(draft.toolProficiencyChoice);
        }
        return { startingEquipmentIds: items, startingGp: gp, toolProficiencies: Array.from(new Set(tools)) };
    }, [selectedClass, selectedBg, draft.classEquipmentOption, draft.backgroundEquipmentOption, draft.toolProficiencyChoice]);

    // Build CreateCharacterRequest payload shared identically between live preview and final creation!
    const requestPayload = useMemo(() => {
        const baseMap: Record<string, number> = {};
        for (const ab of ABILITIES) {
            let v = 10;
            if (draft.abilityMethod === "pointbuy" || draft.abilityMethod === "manual") {
                v = draft.baseAbilities[ab];
            } else if (draft.abilityMethod === "standard") {
                v = draft.standardAssignments[ab] ?? 10;
            } else {
                const idx = draft.rollAssignments[ab];
                v = idx !== null && draft.rolledValues[idx] !== undefined ? draft.rolledValues[idx] : 10;
            }
            baseMap[ab.toUpperCase()] = v;
        }

        const bgBonusMap: Record<string, number> = {};
        if (draft.bonusMode === "2and1") {
            if (draft.primaryBonus) bgBonusMap[draft.primaryBonus.toUpperCase()] = 2;
            if (draft.secondaryBonus) bgBonusMap[draft.secondaryBonus.toUpperCase()] = 1;
        } else {
            for (const ab of draft.tripleBonus) {
                bgBonusMap[ab.toUpperCase()] = 1;
            }
        }

        const asiBonusMap: Record<string, number> = {};
        for (const ab of ABILITIES) {
            if (asiBonuses[ab] > 0) asiBonusMap[ab.toUpperCase()] = asiBonuses[ab];
        }

        const mergedSkills = Array.from(
            new Set([
                ...draft.classSkills,
                ...(draft.raceId.toLowerCase().startsWith("human") && draft.humanSkillProficiency
                    ? [draft.humanSkillProficiency]
                    : []),
            ])
        );

        const combinedSelectedSpells = Array.from(
            new Set([...draft.selectedCantripIds, ...draft.selectedSpellIds])
        );
        const combinedPreparedSpells = Array.from(
            new Set([...draft.selectedCantripIds, ...draft.preparedSpellIds])
        );

        return {
            name: draft.name.trim() || "Adventurer",
            raceId: draft.raceId,
            size: draft.size,
            classId: draft.classId,
            subclassId: draft.level >= 3 && draft.subclassId ? draft.subclassId : null,
            backgroundId: draft.backgroundId || null,
            alignment: draft.alignment,
            level: draft.level,
            hpMode: draft.hpMode,
            manualHp: draft.hpMode === "manual" ? draft.manualHp : null,
            baseAbilities: baseMap,
            backgroundBonuses: bgBonusMap,
            asiBonuses: asiBonusMap,
            skillProficiencies: mergedSkills,
            toolProficiencies,
            languages: Array.from(new Set(["common", ...draft.languages])),
            startingEquipmentIds,
            startingGp,
            originFeatId: selectedBg?.originFeatId || null,
            originFeatClass: selectedBg?.originFeatClass || null,
            humanOriginFeatId: draft.raceId.toLowerCase().startsWith("human") ? draft.humanOriginFeatId || null : null,
            additionalFeatIds,
            featureChoices: draft.featureChoices,
            masteredWeaponIds: draft.masteredWeaponIds,
            selectedSpellIds: combinedSelectedSpells,
            preparedSpellIds: combinedPreparedSpells,
            grantedSpellSelections: draft.grantedSpellSelections,
            imageUrl: draft.imageUrl || null,
            appearance: draft.appearance.trim() || null,
            backstory: draft.backstory.trim() || null,
            notes: draft.notes.trim() || null,
        };
    }, [draft, asiBonuses, additionalFeatIds, startingEquipmentIds, startingGp, toolProficiencies, selectedBg]);

    // Debounced live preview fetch against Ktor KMP engine
    useEffect(() => {
        const timer = setTimeout(async () => {
            abortRef.current?.abort();
            const controller = new AbortController();
            abortRef.current = controller;
            setPreviewLoading(true);
            try {
                const res = await fetch("/api/engine/characters/preview", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify(requestPayload),
                    signal: controller.signal,
                });
                if (res.ok) {
                    const data = (await res.json()) as PreviewResolvedSheet;
                    setPreview(data);
                }
            } catch (err) {
                if ((err as Error)?.name !== "AbortError") {
                    console.warn("Live preview request failed:", err);
                }
            } finally {
                if (!controller.signal.aborted) setPreviewLoading(false);
            }
        }, 180);

        return () => clearTimeout(timer);
    }, [requestPayload]);

    // Validation Checklist
    const issues: ValidationIssue[] = useMemo(() => {
        const list: ValidationIssue[] = [];

        if (!draft.name.trim()) {
            list.push({ step: 5, severity: "error", message: "Enter a Character Name." });
        }
        if (draft.level >= 3 && !draft.subclassId && catalog.subclasses.some((s) => s.classId === draft.classId)) {
            list.push({ step: 0, severity: "warning", message: `Choose a Level 3 Subclass for ${selectedClass?.name || "your class"}.` });
        }
        if (draft.hpMode === "manual" && (!draft.manualHp || draft.manualHp < 1)) {
            list.push({ step: 0, severity: "error", message: "Enter a valid Manual Total HP (>= 1)." });
        }

        // Ability Score completeness
        if (draft.abilityMethod === "standard") {
            const unassigned = ABILITIES.filter((a) => draft.standardAssignments[a] === null).length;
            if (unassigned > 0) {
                list.push({ step: 2, severity: "error", message: `Assign all 6 Standard Array values (${unassigned} remaining).` });
            }
        } else if (draft.abilityMethod === "roll") {
            if (draft.rolledValues.length === 0) {
                list.push({ step: 2, severity: "error", message: "Roll 4d6 Drop Lowest and assign your 6 scores." });
            } else {
                const unassigned = ABILITIES.filter((a) => draft.rollAssignments[a] === null).length;
                if (unassigned > 0) {
                    list.push({ step: 2, severity: "error", message: `Assign all 6 rolled ability scores (${unassigned} remaining).` });
                }
            }
        } else if (draft.abilityMethod === "pointbuy") {
            const costs: Record<number, number> = { 8: 0, 9: 1, 10: 2, 11: 3, 12: 4, 13: 5, 14: 7, 15: 9 };
            const rem = 27 - ABILITIES.reduce((s, ab) => s + (costs[draft.baseAbilities[ab]] ?? 0), 0);
            if (rem > 0) {
                list.push({ step: 2, severity: "warning", message: `You still have ${rem} unspent Point Buy point(s).` });
            }
        }

        const bgBonusMissing =
            draft.bonusMode === "2and1"
                ? !draft.primaryBonus || !draft.secondaryBonus
                : draft.tripleBonus.length < Math.min(3, allowedBackgroundAbilities.length);
        if (bgBonusMissing) {
            list.push({ step: 2, severity: "warning", message: "Assign your Background Ability Bonuses (+2/+1 or +1/+1/+1)." });
        }

        const maxSkills = selectedClass?.skillOptions?.choose || 0;
        if (maxSkills > 0 && draft.classSkills.length < maxSkills) {
            list.push({
                step: 3,
                severity: "warning",
                message: `Choose ${maxSkills - draft.classSkills.length} more Class Skill proficiency(ies).`,
            });
        }

        if (draft.raceId.toLowerCase().startsWith("human")) {
            if (!draft.humanOriginFeatId) {
                list.push({ step: 1, severity: "warning", message: "Choose your Human Versatile 2nd Origin Feat." });
            }
            if (!draft.humanSkillProficiency) {
                list.push({ step: 1, severity: "warning", message: "Choose your Human Skillful bonus skill." });
            }
        }

        if (preview) {
            if (preview.weaponMasteryLimit > 0 && draft.masteredWeaponIds.length < preview.weaponMasteryLimit) {
                list.push({
                    step: 3,
                    severity: "warning",
                    message: `Pick ${preview.weaponMasteryLimit - draft.masteredWeaponIds.length} more Weapon Mastery(ies).`,
                });
            }
            if (preview.maxCantrips > 0 && draft.selectedCantripIds.length < preview.maxCantrips) {
                list.push({
                    step: 4,
                    severity: "warning",
                    message: `Pick ${preview.maxCantrips - draft.selectedCantripIds.length} more Cantrip(s) (or use Quick-Fill).`,
                });
            }
            if (preview.maxPreparedSpells > 0 && draft.preparedSpellIds.length < preview.maxPreparedSpells) {
                list.push({
                    step: 4,
                    severity: "warning",
                    message: `Prepare ${preview.maxPreparedSpells - draft.preparedSpellIds.length} more Spell(s) (or use Quick-Fill).`,
                });
            }
        }

        return list;
    }, [draft, catalog.subclasses, selectedClass, allowedBackgroundAbilities, preview]);

    const blockingErrors = issues.filter((i) => i.severity === "error");

    // Step-scoped mutation helpers (reset dependent selections cleanly when class/race/background change)
    const handleClassChange = (classId: string) => {
        setDraft((prev) => ({
            ...prev,
            classId,
            subclassId: "",
            classSkills: [],
            classEquipmentOption: "A",
            featureChoices: {},
            masteredWeaponIds: [],
            selectedCantripIds: [],
            selectedSpellIds: [],
            preparedSpellIds: [],
            asiChoices: {},
        }));
    };

    const handleLevelChange = (level: number) => {
        const clamped = Math.max(1, Math.min(20, level));
        setDraft((prev) => ({
            ...prev,
            level: clamped,
            subclassId: clamped < 3 ? "" : prev.subclassId,
        }));
    };

    const handleRaceChange = (raceId: string) => {
        setDraft((prev) => ({
            ...prev,
            raceId,
            size: getDefaultSizeForRace(raceId),
            humanOriginFeatId: raceId.toLowerCase().startsWith("human") ? prev.humanOriginFeatId : "",
            humanSkillProficiency: raceId.toLowerCase().startsWith("human") ? prev.humanSkillProficiency : "",
        }));
    };

    const handleBackgroundChange = (backgroundId: string) => {
        const bg = catalog.backgrounds.find((b) => b.id === backgroundId);
        const nextAllowed: AbilityKey[] = (bg?.abilityOptions || [])
            .map((a) => a.toLowerCase() as AbilityKey)
            .filter((a) => ABILITIES.includes(a));
        const bgSkills = new Set(
            (bg?.modifiers || [])
                .filter((m) => m.type === "skill_proficiency" && m.value !== false)
                .map((m) => m.target.toLowerCase())
        );

        setDraft((prev) => ({
            ...prev,
            backgroundId,
            primaryBonus: nextAllowed[0] || null,
            secondaryBonus: nextAllowed[1] || null,
            tripleBonus: prev.bonusMode === "triple1" ? nextAllowed.slice(0, 3) : [],
            classSkills: prev.classSkills.filter((sk) => !bgSkills.has(sk.toLowerCase())),
            toolProficiencyChoice: "",
            backgroundEquipmentOption: "A",
            humanOriginFeatId:
                prev.humanOriginFeatId === bg?.originFeatId &&
                !catalog.feats.find((f) => f.id === prev.humanOriginFeatId)?.repeatable
                    ? ""
                    : prev.humanOriginFeatId,
        }));
    };

    const handleAsiChoice = (milestoneLevel: number, entry: AsiChoiceEntry) => {
        setDraft((prev) => ({
            ...prev,
            asiChoices: {
                ...prev.asiChoices,
                [milestoneLevel]: entry,
            },
        }));
    };

    const handleApplyPreset = (preset: Level1CharacterPreset) => {
        setDraft(buildDraftFromPreset(preset, catalog));
        setActivePresetId(preset.id);
        setSubmitError(null);
    };

    const handleCreateCharacter = async () => {
        if (blockingErrors.length > 0) {
            setStep(blockingErrors[0].step);
            setSubmitError(blockingErrors[0].message);
            return;
        }
        setSubmitting(true);
        setSubmitError(null);
        try {
            const res = await fetch("/api/engine/characters", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(requestPayload),
            });
            if (!res.ok) {
                const errText = await res.text();
                throw new Error(errText || `Server returned ${res.status}`);
            }
            const created = (await res.json()) as PreviewResolvedSheet;
            router.push(`/character/${created.character.id}`);
            router.refresh();
        } catch (err) {
            setSubmitError((err as Error)?.message || "Failed to create character. Make sure the Ktor engine server is running.");
            setSubmitting(false);
        }
    };

    return (
        <div className="container mx-auto max-w-7xl px-4 py-6 space-y-6">
            {/* Level 1 Quick-Start Presets for New Players */}
            <QuickStartPresets
                activePresetId={activePresetId}
                onApplyPreset={handleApplyPreset}
                onJumpToFinish={() => setStep(STEPS.length - 1)}
            />

            {/* Stepper Header */}
            <nav aria-label="Character creation steps" className="bg-white dark:bg-slate-900 rounded-xl shadow-sm border border-slate-200 dark:border-slate-800 p-3">
                <ol className="grid grid-cols-3 md:grid-cols-6 gap-2">
                    {STEPS.map((s, idx) => {
                        const isCurrent = idx === step;
                        const isPast = idx < step;
                        const stepHasError = issues.some((i) => i.step === idx && i.severity === "error");
                        return (
                            <li key={s.label}>
                                <button
                                    type="button"
                                    onClick={() => setStep(idx)}
                                    className={`w-full flex items-center gap-2 px-2.5 py-2 rounded-lg text-left transition-all cursor-pointer border ${
                                        isCurrent
                                            ? "border-red-600 bg-red-50 dark:bg-red-950/40 text-red-700 dark:text-red-300 font-bold"
                                            : isPast
                                                ? "border-emerald-200 dark:border-emerald-900/50 bg-emerald-50/40 dark:bg-emerald-950/20 text-slate-700 dark:text-slate-300"
                                                : "border-transparent hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 dark:text-slate-400"
                                    }`}
                                >
                                    <span
                                        className={`h-6 w-6 rounded-full text-xs font-bold flex items-center justify-center shrink-0 ${
                                            isCurrent
                                                ? "bg-red-600 text-white"
                                                : stepHasError
                                                    ? "bg-red-100 text-red-700 dark:bg-red-900/50 dark:text-red-300"
                                                    : isPast
                                                        ? "bg-emerald-600 text-white"
                                                        : "bg-slate-200 dark:bg-slate-800 text-slate-600 dark:text-slate-400"
                                        }`}
                                    >
                                        {isPast && !stepHasError ? <Check className="h-3.5 w-3.5" /> : idx + 1}
                                    </span>
                                    <span className="text-xs truncate hidden sm:inline">{s.label}</span>
                                    <span className="text-xs truncate sm:hidden">{s.short}</span>
                                </button>
                            </li>
                        );
                    })}
                </ol>
            </nav>

            {/* Main 2-Column Builder Layout */}
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
                <div className="lg:col-span-8 bg-white dark:bg-slate-900 rounded-xl shadow-md border border-slate-200 dark:border-slate-800 p-6 space-y-6">
                    {step === 0 && (
                        <StepClassAndLevel
                            draft={draft}
                            catalog={catalog}
                            onChangeClass={handleClassChange}
                            onChangeLevel={handleLevelChange}
                            onChangeSubclass={(subclassId) => setDraft((prev) => ({ ...prev, subclassId }))}
                            onChangeHpMode={(hpMode, manualHp) => setDraft((prev) => ({ ...prev, hpMode, manualHp }))}
                            onChangeAsiChoice={handleAsiChoice}
                        />
                    )}
                    {step === 1 && (
                        <StepSpeciesAndBackground
                            draft={draft}
                            catalog={catalog}
                            onChangeRace={handleRaceChange}
                            onChangeSize={(size) => setDraft((prev) => ({ ...prev, size }))}
                            onChangeBackground={handleBackgroundChange}
                            onChangeHumanOriginFeat={(humanOriginFeatId) => setDraft((prev) => ({ ...prev, humanOriginFeatId }))}
                            onChangeHumanSkill={(humanSkillProficiency) => setDraft((prev) => ({ ...prev, humanSkillProficiency }))}
                        />
                    )}
                    {step === 2 && (
                        <StepAbilityScores
                            draft={draft}
                            allowedBackgroundAbilities={allowedBackgroundAbilities}
                            asiBonuses={asiBonuses}
                            abilityCap={abilityCap}
                            onUpdateDraft={setDraft}
                        />
                    )}
                    {step === 3 && (
                        <StepProficienciesAndFeatures
                            draft={draft}
                            catalog={catalog}
                            preview={preview}
                            startingEquipmentIds={startingEquipmentIds}
                            onUpdateDraft={setDraft}
                        />
                    )}
                    {step === 4 && (
                        <StepSpellsAndEquipment
                            draft={draft}
                            catalog={catalog}
                            preview={preview}
                            onUpdateDraft={setDraft}
                        />
                    )}
                    {step === 5 && (
                        <StepIdentityAndReview
                            draft={draft}
                            issues={issues}
                            submitError={submitError}
                            onUpdateDraft={setDraft}
                            onJumpToStep={setStep}
                        />
                    )}

                    {/* Bottom Navigation Bar */}
                    <div className="pt-5 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between gap-3">
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setStep((s) => Math.max(0, s - 1))}
                            disabled={step === 0 || submitting}
                            className="gap-1.5"
                        >
                            <ChevronLeft className="h-4 w-4" /> Previous
                        </Button>

                        <div className="text-xs text-slate-400 hidden sm:block">
                            Step {step + 1} of {STEPS.length}
                        </div>

                        {step < STEPS.length - 1 ? (
                            <Button
                                type="button"
                                onClick={() => setStep((s) => Math.min(STEPS.length - 1, s + 1))}
                                className="gap-1.5 bg-red-700 hover:bg-red-800 text-white font-semibold"
                            >
                                Next: {STEPS[step + 1].short} <ChevronRight className="h-4 w-4" />
                            </Button>
                        ) : (
                            <Button
                                type="button"
                                onClick={handleCreateCharacter}
                                disabled={submitting}
                                className="gap-2 bg-red-700 hover:bg-red-800 text-white font-bold px-6"
                            >
                                {submitting ? (
                                    <>
                                        <Loader2 className="h-4 w-4 animate-spin" /> Creating...
                                    </>
                                ) : (
                                    <>
                                        <Sparkles className="h-4 w-4" /> Create Character
                                    </>
                                )}
                            </Button>
                        )}
                    </div>
                </div>

                <div className="lg:col-span-4">
                    <CreationPreviewSidebar
                        draft={draft}
                        catalog={catalog}
                        preview={preview}
                        loading={previewLoading}
                        issues={issues}
                        onJumpToStep={setStep}
                    />
                </div>
            </div>
        </div>
    );
}
