"use client";

import React from "react";
import { CheckSquare, Languages, Wrench, Sparkles, Swords } from "lucide-react";
import { Checkbox } from "@/components/ui/checkbox";
import { Label } from "@/components/ui/label";
import {
    CreationCatalog,
    PreviewResolvedSheet,
    WizardDraftState,
    formatLabel,
} from "../creationTypes";

const TOOL_CATEGORIES: Record<string, { id: string; name: string }[]> = {
    artisans_tools: [
        { id: "alchemists-supplies", name: "Alchemist's Supplies" },
        { id: "brewers-supplies", name: "Brewer's Supplies" },
        { id: "calligraphers-supplies", name: "Calligrapher's Supplies" },
        { id: "carpenters-tools", name: "Carpenter's Tools" },
        { id: "cartographers-tools", name: "Cartographer's Tools" },
        { id: "cobblers-tools", name: "Cobbler's Tools" },
        { id: "cooks-utensils", name: "Cook's Utensils" },
        { id: "glassblowers-tools", name: "Glassblower's Tools" },
        { id: "jewelers-tools", name: "Jeweler's Tools" },
        { id: "leatherworkers-tools", name: "Leatherworker's Tools" },
        { id: "masons-tools", name: "Mason's Tools" },
        { id: "painters-supplies", name: "Painter's Supplies" },
        { id: "potters-tools", name: "Potter's Tools" },
        { id: "smiths-tools", name: "Smith's Tools" },
        { id: "tinkers-tools", name: "Tinker's Tools" },
        { id: "weavers-tools", name: "Weaver's Tools" },
        { id: "woodcarvers-tools", name: "Woodcarver's Tools" },
    ],
    gaming_sets: [
        { id: "gaming-set-dice", name: "Dice Set" },
        { id: "gaming-set-dragonchess", name: "Dragonchess Set" },
        { id: "gaming-set-cards", name: "Playing Card Set" },
        { id: "gaming-set-three-dragon", name: "Three-Dragon Ante Set" },
    ],
    musical_instruments: [
        { id: "musical-instrument-bagpipes", name: "Bagpipes" },
        { id: "musical-instrument-drum", name: "Drum" },
        { id: "musical-instrument-dulcimer", name: "Dulcimer" },
        { id: "musical-instrument-flute", name: "Flute" },
        { id: "musical-instrument-horn", name: "Horn" },
        { id: "musical-instrument-lute", name: "Lute" },
        { id: "musical-instrument-lyre", name: "Lyre" },
        { id: "musical-instrument-panflute", name: "Pan Flute" },
        { id: "musical-instrument-shawm", name: "Shawm" },
        { id: "musical-instrument-viol", name: "Viol" },
    ],
};

interface Props {
    draft: WizardDraftState;
    catalog: CreationCatalog;
    preview: PreviewResolvedSheet | null;
    startingEquipmentIds: string[];
    onUpdateDraft: (updater: (prev: WizardDraftState) => WizardDraftState) => void;
}

export default function StepProficienciesAndFeatures({
    draft,
    catalog,
    preview,
    startingEquipmentIds,
    onUpdateDraft,
}: Props) {
    const selectedClass = catalog.classes.find((c) => c.id === draft.classId);
    const selectedBg = catalog.backgrounds.find((b) => b.id === draft.backgroundId);

    const backgroundSkills = (selectedBg?.modifiers || [])
        .filter((m) => m.type === "skill_proficiency" && m.value !== false)
        .map((m) => m.target.toLowerCase());

    const excludedSkills = new Set([
        ...backgroundSkills,
        ...(draft.humanSkillProficiency ? [draft.humanSkillProficiency.toLowerCase()] : []),
    ]);

    const classSkillOptions = selectedClass?.skillOptions;
    const maxSkills = classSkillOptions?.choose || 0;
    const availableClassSkills = (classSkillOptions?.from || []).filter(
        (sk) => !excludedSkills.has(sk.toLowerCase())
    );

    const toggleClassSkill = (skill: string) => {
        onUpdateDraft((prev) => {
            if (prev.classSkills.includes(skill)) {
                return { ...prev, classSkills: prev.classSkills.filter((s) => s !== skill) };
            }
            if (prev.classSkills.length >= maxSkills) return prev;
            return { ...prev, classSkills: [...prev.classSkills, skill] };
        });
    };

    const toolChoice = selectedBg?.toolProficiencies?.choice || null;
    const fixedTools = selectedBg?.toolProficiencies?.fixed || [];
    const availableTools = toolChoice ? TOOL_CATEGORIES[toolChoice.category] || [] : [];

    const standardLanguages = catalog.languages.filter(
        (l) => l.id !== "common" && (l.type || "Standard").toLowerCase() === "standard"
    );

    const toggleLanguage = (langId: string) => {
        onUpdateDraft((prev) => {
            if (prev.languages.includes(langId)) {
                return { ...prev, languages: prev.languages.filter((id) => id !== langId) };
            }
            if (prev.languages.length >= 2) {
                return { ...prev, languages: [...prev.languages.slice(1), langId] };
            }
            return { ...prev, languages: [...prev.languages, langId] };
        });
    };

    // Engine-driven Feature Choice Slots (Fighting Style, Divine/Primal Order, Expertise, Invocations, Ancestries, Maneuvers, etc.)
    const featureSlots = preview?.featureChoiceSlots || [];

    // 2024 Weapon Mastery picker (only when preview.weaponMasteryLimit > 0)
    const masteryLimit = preview?.weaponMasteryLimit || 0;
    const startingSet = new Set(startingEquipmentIds.map((id) => id.toLowerCase()));
    const masteryWeapons = catalog.items
        .filter((item) => item.weaponMastery && item.weaponMastery.trim().length > 0)
        .sort((a, b) => {
            const aOwned = startingSet.has(a.id.toLowerCase()) ? 0 : 1;
            const bOwned = startingSet.has(b.id.toLowerCase()) ? 0 : 1;
            if (aOwned !== bOwned) return aOwned - bOwned;
            return a.name.localeCompare(b.name);
        });

    const toggleWeaponMastery = (weaponId: string) => {
        onUpdateDraft((prev) => {
            if (prev.masteredWeaponIds.includes(weaponId)) {
                return { ...prev, masteredWeaponIds: prev.masteredWeaponIds.filter((id) => id !== weaponId) };
            }
            if (prev.masteredWeaponIds.length >= masteryLimit) {
                return { ...prev, masteredWeaponIds: [...prev.masteredWeaponIds.slice(1), weaponId] };
            }
            return { ...prev, masteredWeaponIds: [...prev.masteredWeaponIds, weaponId] };
        });
    };

    return (
        <div className="space-y-8">
            {/* 1. Class Skill Proficiencies */}
            <section className="space-y-3">
                <div className="flex items-center justify-between">
                    <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <CheckSquare className="h-5 w-5 text-red-600" /> Class Skill Proficiencies
                    </h2>
                    <span
                        className={`text-xs font-bold px-2 py-0.5 rounded ${
                            draft.classSkills.length >= maxSkills
                                ? "bg-emerald-100 dark:bg-emerald-900/40 text-emerald-700 dark:text-emerald-300"
                                : "bg-amber-100 dark:bg-amber-900/40 text-amber-800 dark:text-amber-300"
                        }`}
                    >
                        {draft.classSkills.length} / {maxSkills} selected
                    </span>
                </div>

                {backgroundSkills.length > 0 && (
                    <p className="text-xs text-slate-500">
                        Already granted by {selectedBg?.name}:{" "}
                        <strong className="text-slate-700 dark:text-slate-300">
                            {backgroundSkills.map(formatLabel).join(", ")}
                        </strong>
                        {draft.humanSkillProficiency && (
                            <>
                                {" "}• Human Skillful: <strong>{formatLabel(draft.humanSkillProficiency)}</strong>
                            </>
                        )}
                    </p>
                )}

                <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                    {availableClassSkills.map((skill) => {
                        const checked = draft.classSkills.includes(skill);
                        const disabled = !checked && draft.classSkills.length >= maxSkills;
                        return (
                            <label
                                key={skill}
                                className={`flex items-center gap-2 p-2.5 rounded-lg border transition-colors cursor-pointer ${
                                    checked
                                        ? "border-red-600 bg-red-50/70 dark:bg-red-950/30"
                                        : disabled
                                            ? "border-slate-200 dark:border-slate-800 opacity-50 cursor-not-allowed"
                                            : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300"
                                }`}
                            >
                                <Checkbox
                                    checked={checked}
                                    disabled={disabled}
                                    onCheckedChange={() => toggleClassSkill(skill)}
                                />
                                <span className="text-sm font-medium text-slate-800 dark:text-slate-200">
                                    {formatLabel(skill)}
                                </span>
                            </label>
                        );
                    })}
                </div>
            </section>

            {/* 2. Tool Proficiencies & Languages */}
            <section className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {(fixedTools.length > 0 || toolChoice) && (
                    <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50 space-y-2.5">
                        <div className="text-sm font-bold text-slate-800 dark:text-slate-200 flex items-center gap-1.5">
                            <Wrench className="h-4 w-4 text-slate-500" /> Tool Proficiencies
                        </div>
                        {fixedTools.length > 0 && (
                            <p className="text-xs text-slate-600 dark:text-slate-400">
                                Granted: <strong>{fixedTools.map(formatLabel).join(", ")}</strong>
                            </p>
                        )}
                        {toolChoice && availableTools.length > 0 && (
                            <div className="space-y-1">
                                <Label className="text-xs text-slate-500">
                                    Choose {toolChoice.count} {formatLabel(toolChoice.category)}
                                </Label>
                                <select
                                    value={draft.toolProficiencyChoice}
                                    onChange={(e) =>
                                        onUpdateDraft((prev) => ({ ...prev, toolProficiencyChoice: e.target.value }))
                                    }
                                    className="w-full px-3 py-2 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
                                >
                                    <option value="">Select tool...</option>
                                    {availableTools.map((t) => (
                                        <option key={t.id} value={t.id}>
                                            {t.name}
                                        </option>
                                    ))}
                                </select>
                            </div>
                        )}
                    </div>
                )}

                {standardLanguages.length > 0 && (
                    <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50 space-y-2.5">
                        <div className="flex items-center justify-between">
                            <span className="text-sm font-bold text-slate-800 dark:text-slate-200 flex items-center gap-1.5">
                                <Languages className="h-4 w-4 text-slate-500" /> Languages
                            </span>
                            <span className="text-[11px] text-slate-500">
                                Common + {draft.languages.length}/2 Standard
                            </span>
                        </div>
                        <div className="flex flex-wrap gap-1.5">
                            <span className="px-2.5 py-1 text-xs font-semibold rounded-full bg-slate-200 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                                Common
                            </span>
                            {standardLanguages.map((lang) => {
                                const active = draft.languages.includes(lang.id);
                                return (
                                    <button
                                        key={lang.id}
                                        type="button"
                                        onClick={() => toggleLanguage(lang.id)}
                                        className={`px-2.5 py-1 text-xs font-medium rounded-full border transition-colors ${
                                            active
                                                ? "border-red-600 bg-red-50 dark:bg-red-950/40 text-red-700 dark:text-red-300"
                                                : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-400"
                                        }`}
                                    >
                                        {lang.name}
                                    </button>
                                );
                            })}
                        </div>
                    </div>
                )}
            </section>

            {/* 3. Engine-Driven Class, Subclass & Species Feature Choices */}
            {featureSlots.length > 0 && (
                <section className="space-y-3">
                    <div>
                        <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                            <Sparkles className="h-4 w-4 text-indigo-500" />
                            Class, Subclass &amp; Species Feature Choices ({featureSlots.length})
                        </h3>
                        <p className="text-xs text-slate-500 dark:text-slate-400">
                            Dynamically unlocked by the 2024 rules engine for your Class, Level {draft.level}, Subclass, and Species.
                        </p>
                    </div>

                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                        {featureSlots.map((slot) => {
                            const currentVal = draft.featureChoices[slot.slotId] ?? slot.selectedOptionId ?? "";
                            const matchedOpt = slot.options.find((o) => o.id === currentVal);
                            return (
                                <div
                                    key={slot.slotId}
                                    className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-2"
                                >
                                    <div className="flex items-center justify-between gap-2">
                                        <span className="text-xs font-bold text-slate-800 dark:text-slate-200">
                                            {slot.category}
                                        </span>
                                        <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-500">
                                            {slot.sourceName} (Lv {slot.unlockLevel})
                                        </span>
                                    </div>
                                    <select
                                        value={currentVal}
                                        onChange={(e) =>
                                            onUpdateDraft((prev) => ({
                                                ...prev,
                                                featureChoices: {
                                                    ...prev.featureChoices,
                                                    [slot.slotId]: e.target.value,
                                                },
                                            }))
                                        }
                                        className="w-full px-2.5 py-1.5 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950"
                                    >
                                        <option value="">Choose option...</option>
                                        {slot.options.map((opt) => (
                                            <option key={opt.id} value={opt.id}>
                                                {opt.name}
                                            </option>
                                        ))}
                                    </select>
                                    {matchedOpt && (
                                        <p className="text-[11px] text-slate-500 dark:text-slate-400">
                                            <strong className="text-indigo-600 dark:text-indigo-400">{matchedOpt.effectSummary}:</strong>{" "}
                                            {matchedOpt.description}
                                        </p>
                                    )}
                                </div>
                            );
                        })}
                    </div>
                </section>
            )}

            {/* 4. 2024 Weapon Masteries */}
            {masteryLimit > 0 && (
                <section className="space-y-3">
                    <div className="flex items-center justify-between">
                        <div>
                            <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                                <Swords className="h-4 w-4 text-red-600" />
                                2024 Weapon Masteries
                            </h3>
                            <p className="text-xs text-slate-500">
                                Pick up to {masteryLimit} weapons to unlock their Mastery properties (Vex, Nick, Topple, Graze, etc.). Starting gear appears first.
                            </p>
                        </div>
                        <span className="text-xs font-bold px-2 py-0.5 rounded bg-red-100 dark:bg-red-900/40 text-red-700 dark:text-red-300">
                            {draft.masteredWeaponIds.length} / {masteryLimit}
                        </span>
                    </div>

                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2 max-h-56 overflow-y-auto pr-1">
                        {masteryWeapons.map((w) => {
                            const active = draft.masteredWeaponIds.includes(w.id);
                            const owned = startingSet.has(w.id.toLowerCase());
                            return (
                                <button
                                    key={w.id}
                                    type="button"
                                    onClick={() => toggleWeaponMastery(w.id)}
                                    className={`text-left p-2.5 rounded-lg border text-xs transition-colors ${
                                        active
                                            ? "border-red-600 bg-red-50 dark:bg-red-950/30"
                                            : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300"
                                    }`}
                                >
                                    <div className="flex items-center justify-between gap-1">
                                        <span className="font-bold text-slate-800 dark:text-slate-200 truncate">
                                            {w.name}
                                        </span>
                                        {owned && (
                                            <span className="text-[9px] px-1 rounded bg-emerald-100 dark:bg-emerald-900/50 text-emerald-700 dark:text-emerald-300 font-semibold shrink-0">
                                                Gear
                                            </span>
                                        )}
                                    </div>
                                    <div className="text-[11px] text-amber-700 dark:text-amber-400 font-medium">
                                        {w.weaponMastery} {w.damageDice ? `• ${w.damageDice}` : ""}
                                    </div>
                                </button>
                            );
                        })}
                    </div>
                </section>
            )}
        </div>
    );
}
