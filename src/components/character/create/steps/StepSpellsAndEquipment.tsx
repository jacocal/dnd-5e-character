"use client";

import React, { useMemo, useState } from "react";
import { Backpack, Sparkles, Wand2, Search, BookMarked } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
    CreationCatalog,
    CreationSpellOption,
    PreviewResolvedSheet,
    RECOMMENDED_SPELLS_BY_CLASS,
    WizardDraftState,
    formatLabel,
    getWizardSpellbookLimit,
} from "../creationTypes";

interface Props {
    draft: WizardDraftState;
    catalog: CreationCatalog;
    preview: PreviewResolvedSheet | null;
    onUpdateDraft: (updater: (prev: WizardDraftState) => WizardDraftState) => void;
}

function formatItemsList(items: string[]): string {
    const counts = new Map<string, number>();
    items.forEach((id) => counts.set(id, (counts.get(id) || 0) + 1));
    return (
        Array.from(counts.entries())
            .map(([id, qty]) => (qty > 1 ? `${formatLabel(id)} (×${qty})` : formatLabel(id)))
            .join(", ") || "Gold only"
    );
}

export default function StepSpellsAndEquipment({
    draft,
    catalog,
    preview,
    onUpdateDraft,
}: Props) {
    const [spellSearch, setSpellSearch] = useState("");
    const [levelFilter, setLevelFilter] = useState<number | "all">("all");

    const selectedClass = catalog.classes.find((c) => c.id === draft.classId);
    const selectedBg = catalog.backgrounds.find((b) => b.id === draft.backgroundId);

    const classEquip = selectedClass?.startingEquipmentOptions || null;
    const bgEquip = selectedBg?.startingEquipmentOptions || null;
    const classGp = classEquip?.[draft.classEquipmentOption]?.gp || 0;
    const bgGp = bgEquip?.[draft.backgroundEquipmentOption]?.gp || 0;

    // Spellcasting limits directly from KMP engine preview!
    const maxCantrips = preview?.maxCantrips || 0;
    const maxPrepared = preview?.maxPreparedSpells || 0;
    const isWizardSpellbook = draft.classId === "wizard";
    const maxSpellbook = isWizardSpellbook ? getWizardSpellbookLimit(draft.level) : maxPrepared;
    const choiceGrantSlots = (preview?.spellGrantSlots || []).filter((s) => s.isChoice);

    const hasAnySpellcasting = maxCantrips > 0 || maxPrepared > 0 || choiceGrantSlots.length > 0;

    // Available class spells from preview (already filtered to class + subclass + max castable spell level!)
    const availablePool: CreationSpellOption[] = useMemo(() => {
        if (preview?.availableClassSpells && preview.availableClassSpells.length > 0) {
            return preview.availableClassSpells;
        }
        return catalog.spells.filter((sp) =>
            sp.classes.some((c) => c.toLowerCase() === draft.classId.toLowerCase()) && sp.level <= 1
        );
    }, [preview?.availableClassSpells, catalog.spells, draft.classId]);

    const availableCantrips = useMemo(
        () => availablePool.filter((sp) => sp.level === 0).sort((a, b) => a.name.localeCompare(b.name)),
        [availablePool]
    );
    const availableLeveled = useMemo(
        () =>
            availablePool
                .filter((sp) => sp.level >= 1)
                .sort((a, b) => (a.level !== b.level ? a.level - b.level : a.name.localeCompare(b.name))),
        [availablePool]
    );

    const distinctSpellLevels = useMemo(
        () => Array.from(new Set(availableLeveled.map((sp) => sp.level))).sort((a, b) => a - b),
        [availableLeveled]
    );

    const filteredCantrips = availableCantrips.filter((sp) =>
        sp.name.toLowerCase().includes(spellSearch.trim().toLowerCase())
    );
    const filteredLeveled = availableLeveled.filter((sp) => {
        if (levelFilter !== "all" && sp.level !== levelFilter) return false;
        return sp.name.toLowerCase().includes(spellSearch.trim().toLowerCase());
    });

    const toggleCantrip = (spellId: string) => {
        onUpdateDraft((prev) => {
            if (prev.selectedCantripIds.includes(spellId)) {
                return { ...prev, selectedCantripIds: prev.selectedCantripIds.filter((id) => id !== spellId) };
            }
            if (maxCantrips > 0 && prev.selectedCantripIds.length >= maxCantrips) return prev;
            return { ...prev, selectedCantripIds: [...prev.selectedCantripIds, spellId] };
        });
    };

    const toggleLeveledSpell = (spellId: string) => {
        onUpdateDraft((prev) => {
            if (prev.selectedSpellIds.includes(spellId)) {
                return {
                    ...prev,
                    selectedSpellIds: prev.selectedSpellIds.filter((id) => id !== spellId),
                    preparedSpellIds: prev.preparedSpellIds.filter((id) => id !== spellId),
                };
            }
            if (maxSpellbook > 0 && prev.selectedSpellIds.length >= maxSpellbook) return prev;
            const autoPrepare = !isWizardSpellbook || prev.preparedSpellIds.length < maxPrepared;
            return {
                ...prev,
                selectedSpellIds: [...prev.selectedSpellIds, spellId],
                preparedSpellIds: autoPrepare ? [...prev.preparedSpellIds, spellId] : prev.preparedSpellIds,
            };
        });
    };

    const toggleWizardPrepared = (spellId: string) => {
        onUpdateDraft((prev) => {
            if (prev.preparedSpellIds.includes(spellId)) {
                return { ...prev, preparedSpellIds: prev.preparedSpellIds.filter((id) => id !== spellId) };
            }
            if (maxPrepared > 0 && prev.preparedSpellIds.length >= maxPrepared) return prev;
            return { ...prev, preparedSpellIds: [...prev.preparedSpellIds, spellId] };
        });
    };

    const quickFillRecommended = () => {
        const rec = RECOMMENDED_SPELLS_BY_CLASS[draft.classId] || { cantrips: [], leveled: [] };
        const cantripSet = new Set(availableCantrips.map((s) => s.id));
        const leveledSet = new Set(availableLeveled.map((s) => s.id));

        const pickedCantrips: string[] = [];
        for (const id of rec.cantrips) {
            if (cantripSet.has(id) && pickedCantrips.length < maxCantrips) pickedCantrips.push(id);
        }
        for (const sp of availableCantrips) {
            if (pickedCantrips.length >= maxCantrips) break;
            if (!pickedCantrips.includes(sp.id)) pickedCantrips.push(sp.id);
        }

        const pickedLeveled: string[] = [];
        for (const id of rec.leveled) {
            if (leveledSet.has(id) && pickedLeveled.length < maxSpellbook) pickedLeveled.push(id);
        }
        for (const sp of availableLeveled) {
            if (pickedLeveled.length >= maxSpellbook) break;
            if (!pickedLeveled.includes(sp.id)) pickedLeveled.push(sp.id);
        }

        const pickedPrepared = isWizardSpellbook ? pickedLeveled.slice(0, maxPrepared) : [...pickedLeveled];

        onUpdateDraft((prev) => ({
            ...prev,
            selectedCantripIds: pickedCantrips,
            selectedSpellIds: pickedLeveled,
            preparedSpellIds: pickedPrepared,
        }));
    };

    const getMatchingSpellsForGrantSlot = (slot: PreviewResolvedSheet["spellGrantSlots"][number]) => {
        const rawFilter = (slot.spellClassFilter || "").toLowerCase();
        const classSchoolMaxMatch = rawFilter.match(/^([a-z,]+):school:([a-z,]+):maxlevel:(\d+)$/);
        return catalog.spells
            .filter((sp) => {
                if (classSchoolMaxMatch) {
                    const allowedClasses = classSchoolMaxMatch[1].split(",").map((c) => c.trim()).filter(Boolean);
                    const allowedSchools = classSchoolMaxMatch[2].split(",").map((s) => s.trim()).filter(Boolean);
                    const maxL = parseInt(classSchoolMaxMatch[3], 10) || 9;
                    if (sp.level < 1 || sp.level > maxL) return false;
                    const classOk = allowedClasses.includes("any") || sp.classes.some((c) => allowedClasses.includes(c.toLowerCase()));
                    const spSchool = sp.school.toLowerCase();
                    const schoolOk = allowedSchools.some((sch) => spSchool === sch || spSchool.startsWith(sch) || sch.startsWith(spSchool));
                    return classOk && schoolOk;
                }
                // Level filter
                if (rawFilter.includes(":anylvl:")) {
                    const maxL = parseInt(rawFilter.split(":anylvl:")[1] || "1", 10);
                    if (sp.level > maxL) return false;
                } else if (slot.spellLevel >= 0 && sp.level !== slot.spellLevel) {
                    return false;
                }

                // School filter (e.g. "school:divination,enchantment")
                if (rawFilter.startsWith("school:")) {
                    const schools = rawFilter.replace("school:", "").split(",");
                    return schools.some((sch) => sp.school.toLowerCase() === sch.trim());
                }

                // Ritual filter (e.g. "ritual")
                if (rawFilter === "ritual") {
                    return sp.isRitual;
                }

                if (!rawFilter || rawFilter === "any") return true;

                // Class list filter (single or comma-separated)
                const classFilters = rawFilter.split(":anylvl:")[0].split(",").map((c) => c.trim());
                return sp.classes.some((c) => classFilters.includes(c.toLowerCase()));
            })
            .sort((a, b) => (a.level !== b.level ? a.level - b.level : a.name.localeCompare(b.name)));
    };

    return (
        <div className="space-y-8">
            {/* 1. Starting Equipment */}
            <section className="space-y-4">
                <div className="flex items-center justify-between">
                    <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <Backpack className="h-5 w-5 text-red-600" /> Starting Equipment
                    </h2>
                    <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-amber-100 dark:bg-amber-900/40 text-amber-800 dark:text-amber-300">
                        Total Starting GP: {classGp + bgGp} gp
                    </span>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {classEquip && (
                        <div className="space-y-2">
                            <div className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                {selectedClass?.name} Equipment
                            </div>
                            {(["A", "B", ...(classEquip.C ? ["C"] : [])] as ("A" | "B" | "C")[]).map((optKey) => {
                                const opt = classEquip[optKey];
                                if (!opt) return null;
                                const active = draft.classEquipmentOption === optKey;
                                return (
                                    <button
                                        key={optKey}
                                        type="button"
                                        onClick={() => onUpdateDraft((prev) => ({ ...prev, classEquipmentOption: optKey }))}
                                        className={`w-full text-left p-3 rounded-xl border-2 transition-colors ${
                                            active
                                                ? "border-red-600 bg-red-50/70 dark:bg-red-950/30"
                                                : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300"
                                        }`}
                                    >
                                        <div className="flex items-center justify-between text-sm font-bold text-slate-900 dark:text-white mb-0.5">
                                            <span>Option {optKey}</span>
                                            <span className="text-xs font-mono text-amber-700 dark:text-amber-400">
                                                {opt.gp} gp
                                            </span>
                                        </div>
                                        <p className="text-xs text-slate-500 dark:text-slate-400">
                                            {formatItemsList(opt.items)}
                                        </p>
                                    </button>
                                );
                            })}
                        </div>
                    )}

                    {bgEquip && (
                        <div className="space-y-2">
                            <div className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                {selectedBg?.name} Equipment
                            </div>
                            {(["A", "B"] as const).map((optKey) => {
                                const opt = bgEquip[optKey];
                                if (!opt) return null;
                                const active = draft.backgroundEquipmentOption === optKey;
                                return (
                                    <button
                                        key={optKey}
                                        type="button"
                                        onClick={() => onUpdateDraft((prev) => ({ ...prev, backgroundEquipmentOption: optKey }))}
                                        className={`w-full text-left p-3 rounded-xl border-2 transition-colors ${
                                            active
                                                ? "border-amber-500 bg-amber-50/70 dark:bg-amber-950/30"
                                                : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300"
                                        }`}
                                    >
                                        <div className="flex items-center justify-between text-sm font-bold text-slate-900 dark:text-white mb-0.5">
                                            <span>Option {optKey}</span>
                                            <span className="text-xs font-mono text-amber-700 dark:text-amber-400">
                                                {opt.gp} gp
                                            </span>
                                        </div>
                                        <p className="text-xs text-slate-500 dark:text-slate-400">
                                            {formatItemsList(opt.items)}
                                        </p>
                                    </button>
                                );
                            })}
                        </div>
                    )}
                </div>
            </section>

            {/* 2. Starting Spells & Granted Spell Slots */}
            {hasAnySpellcasting && (
                <section className="space-y-4">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                        <div>
                            <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                                <Sparkles className="h-5 w-5 text-indigo-500" /> Starting Spells
                            </h2>
                            <p className="text-xs text-slate-500">
                                Pick your exact 2024 PHB cantrips and starting spells — or use Quick-Fill to auto-pick solid defaults.
                            </p>
                        </div>
                        {(maxCantrips > 0 || maxPrepared > 0) && (
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={quickFillRecommended}
                                className="gap-1.5 border-indigo-300 text-indigo-700 dark:text-indigo-300"
                            >
                                <Wand2 className="h-3.5 w-3.5" /> Quick-Fill Recommended
                            </Button>
                        )}
                    </div>

                    {/* Choice-based Granted Spells (Magic Initiate, High Elf, Pact of the Tome, Fey/Shadow Touched) */}
                    {choiceGrantSlots.length > 0 && (
                        <div className="p-4 rounded-xl bg-indigo-50/60 dark:bg-indigo-950/25 border border-indigo-200 dark:border-indigo-800 space-y-3">
                            <div className="text-xs font-bold uppercase tracking-wider text-indigo-800 dark:text-indigo-300">
                                Granted Spell Choices (Feats, Species &amp; Invocations)
                            </div>
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                                {choiceGrantSlots.map((slot) => {
                                    const matching = getMatchingSpellsForGrantSlot(slot);
                                    const currentVal = draft.grantedSpellSelections[slot.slotId] || slot.selectedSpellId || "";
                                    return (
                                        <div key={slot.slotId} className="space-y-1">
                                            <label className="text-xs font-semibold text-slate-700 dark:text-slate-300 block">
                                                {slot.sourceName}
                                                {slot.grantsFreeCastPerLongRest && (
                                                    <span className="ml-1.5 text-[10px] text-emerald-600 dark:text-emerald-400">
                                                        (1/LR Free Cast)
                                                    </span>
                                                )}
                                            </label>
                                            <select
                                                value={currentVal}
                                                onChange={(e) =>
                                                    onUpdateDraft((prev) => ({
                                                        ...prev,
                                                        grantedSpellSelections: {
                                                            ...prev.grantedSpellSelections,
                                                            [slot.slotId]: e.target.value,
                                                        },
                                                    }))
                                                }
                                                className="w-full px-2.5 py-1.5 text-sm rounded-md border border-indigo-200 dark:border-indigo-700 bg-white dark:bg-slate-900"
                                            >
                                                <option value="">Choose spell...</option>
                                                {matching.map((sp) => (
                                                    <option key={sp.id} value={sp.id}>
                                                        {sp.name} ({sp.level === 0 ? "Cantrip" : `Lv ${sp.level}`} • {sp.school})
                                                    </option>
                                                ))}
                                            </select>
                                        </div>
                                    );
                                })}
                            </div>
                        </div>
                    )}

                    {/* Search + Level Filter */}
                    {(maxCantrips > 0 || maxPrepared > 0) && (
                        <div className="flex flex-wrap items-center gap-2">
                            <div className="relative flex-1 min-w-[200px]">
                                <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
                                <input
                                    type="text"
                                    value={spellSearch}
                                    onChange={(e) => setSpellSearch(e.target.value)}
                                    placeholder="Search spells..."
                                    className="w-full pl-9 pr-3 py-1.5 text-sm rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
                                />
                            </div>
                            {distinctSpellLevels.length > 1 && (
                                <div className="flex flex-wrap gap-1">
                                    <button
                                        type="button"
                                        onClick={() => setLevelFilter("all")}
                                        className={`px-2 py-1 text-xs rounded border ${
                                            levelFilter === "all"
                                                ? "border-indigo-600 bg-indigo-600 text-white"
                                                : "border-slate-200 dark:border-slate-700"
                                        }`}
                                    >
                                        All
                                    </button>
                                    {distinctSpellLevels.map((lvl) => (
                                        <button
                                            key={lvl}
                                            type="button"
                                            onClick={() => setLevelFilter(lvl)}
                                            className={`px-2 py-1 text-xs rounded border ${
                                                levelFilter === lvl
                                                    ? "border-indigo-600 bg-indigo-600 text-white"
                                                    : "border-slate-200 dark:border-slate-700"
                                            }`}
                                        >
                                            L{lvl}
                                        </button>
                                    ))}
                                </div>
                            )}
                        </div>
                    )}

                    {/* Cantrips */}
                    {maxCantrips > 0 && (
                        <div className="space-y-2">
                            <div className="flex items-center justify-between text-xs font-bold">
                                <span className="uppercase tracking-wider text-slate-500">Cantrips</span>
                                <span
                                    className={`px-2 py-0.5 rounded ${
                                        draft.selectedCantripIds.length >= maxCantrips
                                            ? "bg-emerald-100 dark:bg-emerald-900/40 text-emerald-700 dark:text-emerald-300"
                                            : "bg-indigo-100 dark:bg-indigo-900/40 text-indigo-700 dark:text-indigo-300"
                                    }`}
                                >
                                    {draft.selectedCantripIds.length} / {maxCantrips}
                                </span>
                            </div>
                            <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-2 max-h-48 overflow-y-auto pr-1">
                                {filteredCantrips.map((sp) => {
                                    const active = draft.selectedCantripIds.includes(sp.id);
                                    const disabled = !active && draft.selectedCantripIds.length >= maxCantrips;
                                    return (
                                        <button
                                            key={sp.id}
                                            type="button"
                                            disabled={disabled}
                                            onClick={() => toggleCantrip(sp.id)}
                                            className={`text-left p-2.5 rounded-lg border text-xs transition-colors ${
                                                active
                                                    ? "border-indigo-600 bg-indigo-50 dark:bg-indigo-950/40"
                                                    : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300"
                                            } disabled:opacity-45`}
                                        >
                                            <div className="font-bold text-slate-900 dark:text-white truncate">{sp.name}</div>
                                            <div className="text-[10px] text-slate-500">
                                                {sp.school} • {sp.castingTime}
                                            </div>
                                        </button>
                                    );
                                })}
                            </div>
                        </div>
                    )}

                    {/* Leveled Spells (Prepared / Spellbook) */}
                    {maxPrepared > 0 && (
                        <div className="space-y-2">
                            <div className="flex flex-wrap items-center justify-between gap-2 text-xs font-bold">
                                <span className="uppercase tracking-wider text-slate-500 inline-flex items-center gap-1.5">
                                    <BookMarked className="h-3.5 w-3.5" />
                                    {isWizardSpellbook ? "Spellbook & Prepared Spells" : "Prepared Spells"}
                                </span>
                                <div className="flex items-center gap-2">
                                    {isWizardSpellbook && (
                                        <span className="px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                                            Spellbook: {draft.selectedSpellIds.length} / {maxSpellbook}
                                        </span>
                                    )}
                                    <span
                                        className={`px-2 py-0.5 rounded ${
                                            draft.preparedSpellIds.length >= maxPrepared
                                                ? "bg-emerald-100 dark:bg-emerald-900/40 text-emerald-700 dark:text-emerald-300"
                                                : "bg-indigo-100 dark:bg-indigo-900/40 text-indigo-700 dark:text-indigo-300"
                                        }`}
                                    >
                                        Prepared: {draft.preparedSpellIds.length} / {maxPrepared}
                                    </span>
                                </div>
                            </div>

                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 max-h-64 overflow-y-auto pr-1">
                                {filteredLeveled.map((sp) => {
                                    const inBook = draft.selectedSpellIds.includes(sp.id);
                                    const isPrep = draft.preparedSpellIds.includes(sp.id);
                                    const disabled = !inBook && draft.selectedSpellIds.length >= maxSpellbook;
                                    return (
                                        <div
                                            key={sp.id}
                                            className={`p-2.5 rounded-lg border text-xs flex items-center justify-between gap-2 ${
                                                inBook
                                                    ? "border-indigo-600 bg-indigo-50/70 dark:bg-indigo-950/30"
                                                    : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900"
                                            } ${disabled ? "opacity-45" : ""}`}
                                        >
                                            <button
                                                type="button"
                                                disabled={disabled}
                                                onClick={() => toggleLeveledSpell(sp.id)}
                                                className="text-left flex-1 min-w-0"
                                            >
                                                <div className="font-bold text-slate-900 dark:text-white truncate">
                                                    {sp.name}
                                                </div>
                                                <div className="text-[10px] text-slate-500">
                                                    Lv {sp.level} {sp.school}
                                                    {sp.isConcentration ? " • Conc." : ""}
                                                    {sp.isRitual ? " • Ritual" : ""}
                                                </div>
                                            </button>
                                            {isWizardSpellbook && inBook && (
                                                <button
                                                    type="button"
                                                    onClick={() => toggleWizardPrepared(sp.id)}
                                                    className={`px-2 py-1 text-[10px] font-bold rounded border shrink-0 ${
                                                        isPrep
                                                            ? "border-emerald-600 bg-emerald-600 text-white"
                                                            : "border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300"
                                                    }`}
                                                >
                                                    {isPrep ? "Prepared" : "Prepare"}
                                                </button>
                                            )}
                                        </div>
                                    );
                                })}
                            </div>
                        </div>
                    )}
                </section>
            )}
        </div>
    );
}
