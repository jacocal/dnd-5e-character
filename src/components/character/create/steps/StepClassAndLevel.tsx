"use client";

import React from "react";
import { Shield, Sparkles, Swords, Heart, Award } from "lucide-react";
import {
    ABILITIES,
    ABILITY_LABELS,
    AbilityKey,
    AsiChoiceEntry,
    CreationCatalog,
    WizardDraftState,
    getAsiLevelsForClass,
} from "../creationTypes";

interface Props {
    draft: WizardDraftState;
    catalog: CreationCatalog;
    onChangeClass: (classId: string) => void;
    onChangeLevel: (level: number) => void;
    onChangeSubclass: (subclassId: string) => void;
    onChangeHpMode: (mode: "auto" | "manual", manualHp: number | null) => void;
    onChangeAsiChoice: (milestoneLevel: number, entry: AsiChoiceEntry) => void;
}

const LEVEL_PRESETS = [1, 3, 5, 10, 15, 20];

export default function StepClassAndLevel({
    draft,
    catalog,
    onChangeClass,
    onChangeLevel,
    onChangeSubclass,
    onChangeHpMode,
    onChangeAsiChoice,
}: Props) {
    const selectedClass = catalog.classes.find((c) => c.id === draft.classId);
    const classSubclasses = catalog.subclasses.filter((s) => s.classId === draft.classId);
    const asiLevels = getAsiLevelsForClass(draft.classId, draft.level);

    const generalFeats = catalog.feats.filter((f) => f.category === "general" || f.category === "fighting_style");
    const epicBoonFeats = catalog.feats.filter((f) => f.category === "epic_boon" || f.id.startsWith("boon-"));

    return (
        <div className="space-y-8">
            {/* 1. Class Picker Grid */}
            <section className="space-y-3">
                <div>
                    <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <Swords className="h-5 w-5 text-red-600" /> Choose Your Class
                    </h2>
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                        Determines your Hit Die, Saving Throw proficiencies, starting gear, and core 2024 features.
                    </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-3">
                    {catalog.classes.map((cls) => {
                        const active = cls.id === draft.classId;
                        const armorProfs = cls.proficiencies?.armor || [];
                        return (
                            <button
                                key={cls.id}
                                type="button"
                                onClick={() => onChangeClass(cls.id)}
                                className={`text-left p-3.5 rounded-xl border-2 transition-all cursor-pointer ${
                                    active
                                        ? "border-red-600 bg-red-50/70 dark:bg-red-950/30 shadow-sm"
                                        : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300 dark:hover:border-slate-700"
                                }`}
                            >
                                <div className="flex items-center justify-between gap-2 mb-1.5">
                                    <span className="font-bold text-sm text-slate-900 dark:text-white">
                                        {cls.name}
                                    </span>
                                    <span className="px-2 py-0.5 text-[11px] font-mono font-bold rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                                        d{cls.hitDie}
                                    </span>
                                </div>
                                <div className="flex flex-wrap gap-1 mb-1.5">
                                    <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400">
                                        Saves: {cls.savingThrows.join(" / ")}
                                    </span>
                                    {cls.spellcastingAbility && (
                                        <span className="text-[10px] px-1.5 py-0.5 rounded bg-indigo-100 dark:bg-indigo-900/50 text-indigo-700 dark:text-indigo-300 inline-flex items-center gap-0.5 font-medium">
                                            <Sparkles className="h-2.5 w-2.5" /> {cls.spellcastingAbility}
                                        </span>
                                    )}
                                </div>
                                <p className="text-[11px] text-slate-500 dark:text-slate-400 line-clamp-1">
                                    <Shield className="h-3 w-3 inline mr-1 opacity-70" />
                                    {armorProfs.length > 0 ? armorProfs.join(", ") : "Unarmored"}
                                </p>
                            </button>
                        );
                    })}
                </div>
            </section>

            {/* 2. Starting Level (1-20) & Hit Points */}
            <section className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50 space-y-3">
                    <div className="flex items-center justify-between">
                        <label className="text-sm font-bold text-slate-800 dark:text-slate-200">
                            Starting Level
                        </label>
                        <span className="text-sm font-mono font-bold text-red-600 dark:text-red-400">
                            Level {draft.level}
                        </span>
                    </div>

                    <div className="flex flex-wrap gap-1.5">
                        {LEVEL_PRESETS.map((lvl) => (
                            <button
                                key={lvl}
                                type="button"
                                onClick={() => onChangeLevel(lvl)}
                                className={`px-2.5 py-1 text-xs font-semibold rounded-md border transition-colors ${
                                    draft.level === lvl
                                        ? "border-red-600 bg-red-600 text-white"
                                        : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:border-red-400"
                                }`}
                            >
                                Lv {lvl}
                            </button>
                        ))}
                    </div>

                    <div className="flex items-center gap-3">
                        <input
                            type="range"
                            min={1}
                            max={20}
                            value={draft.level}
                            onChange={(e) => onChangeLevel(parseInt(e.target.value, 10))}
                            className="flex-1 accent-red-600"
                        />
                        <select
                            value={draft.level}
                            onChange={(e) => onChangeLevel(parseInt(e.target.value, 10))}
                            className="w-20 px-2 py-1 text-sm font-semibold rounded-md border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800"
                        >
                            {Array.from({ length: 20 }, (_, i) => i + 1).map((lvl) => (
                                <option key={lvl} value={lvl}>
                                    Lv {lvl}
                                </option>
                            ))}
                        </select>
                    </div>
                    <p className="text-[11px] text-slate-500">
                        Start at Level 1 for a fresh campaign, or Lv 3/5+ to unlock Subclasses, ASIs, and higher-tier spells right away.
                    </p>
                </div>

                {/* HP Mode */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50 space-y-3">
                    <div className="text-sm font-bold text-slate-800 dark:text-slate-200 flex items-center gap-1.5">
                        <Heart className="h-4 w-4 text-rose-500" /> Hit Points Mode
                    </div>
                    <div className="space-y-2">
                        <label className="flex items-start gap-2.5 text-sm cursor-pointer">
                            <input
                                type="radio"
                                name="hpMode"
                                checked={draft.hpMode === "auto"}
                                onChange={() => onChangeHpMode("auto", null)}
                                className="mt-1 accent-red-600"
                            />
                            <div>
                                <span className="font-medium text-slate-800 dark:text-slate-200">
                                    Auto-Calculate (2024 Fixed)
                                </span>
                                <p className="text-[11px] text-slate-500">
                                    Lv 1 Max (d{selectedClass?.hitDie || 8}) + {(selectedClass ? Math.floor(selectedClass.hitDie / 2) + 1 : 5)}/level + CON + Tough/Species bonuses.
                                </p>
                            </div>
                        </label>
                        <label className="flex items-center gap-2.5 text-sm cursor-pointer">
                            <input
                                type="radio"
                                name="hpMode"
                                checked={draft.hpMode === "manual"}
                                onChange={() => onChangeHpMode("manual", draft.manualHp ?? 10)}
                                className="accent-red-600"
                            />
                            <span className="font-medium text-slate-800 dark:text-slate-200">Manual Total HP</span>
                            <input
                                type="number"
                                min={1}
                                max={999}
                                disabled={draft.hpMode !== "manual"}
                                value={draft.manualHp ?? ""}
                                onChange={(e) => {
                                    const parsed = parseInt(e.target.value, 10);
                                    onChangeHpMode("manual", Number.isNaN(parsed) ? null : parsed);
                                }}
                                placeholder="e.g. 42"
                                className="w-24 px-2.5 py-1 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 disabled:opacity-50"
                            />
                        </label>
                    </div>
                </div>
            </section>

            {/* 3. Subclass Picker (Lv 3+) */}
            {draft.level >= 3 && (
                <section className="space-y-3">
                    <div>
                        <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                            <Award className="h-4 w-4 text-amber-500" />
                            Choose Subclass (Unlocked at Level 3)
                        </h3>
                        <p className="text-xs text-slate-500 dark:text-slate-400">
                            All 2024 PHB classes choose their Subclass at Level 3.
                        </p>
                    </div>
                    {classSubclasses.length === 0 ? (
                        <p className="text-xs text-slate-500 italic">No subclasses seeded for this class.</p>
                    ) : (
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                            {classSubclasses.map((sub) => {
                                const active = draft.subclassId === sub.id;
                                return (
                                    <button
                                        key={sub.id}
                                        type="button"
                                        onClick={() => onChangeSubclass(sub.id)}
                                        className={`text-left p-3.5 rounded-xl border-2 transition-all cursor-pointer ${
                                            active
                                                ? "border-amber-500 bg-amber-50/70 dark:bg-amber-950/30 shadow-sm"
                                                : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300 dark:hover:border-slate-700"
                                        }`}
                                    >
                                        <div className="font-bold text-sm text-slate-900 dark:text-white mb-1">
                                            {sub.name}
                                        </div>
                                        <p className="text-xs text-slate-600 dark:text-slate-400 line-clamp-3">
                                            {sub.description}
                                        </p>
                                    </button>
                                );
                            })}
                        </div>
                    )}
                </section>
            )}

            {/* 4. Higher-Level ASI / Feat / Epic Boon Milestones (Lv 4+) */}
            {asiLevels.length > 0 && (
                <section className="space-y-3">
                    <div>
                        <h3 className="text-base font-bold text-slate-900 dark:text-white">
                            Ability Score Improvements &amp; Feats ({asiLevels.length} Unlocked)
                        </h3>
                        <p className="text-xs text-slate-500 dark:text-slate-400">
                            Configure each unlocked milestone (ASI +2 / +1+1 or General Feat; Level 19 unlocks Epic Boons up to 30).
                        </p>
                    </div>

                    <div className="space-y-3">
                        {asiLevels.map((lvl) => {
                            const entry: AsiChoiceEntry = draft.asiChoices[lvl] || {
                                mode: "asi",
                                ability1: undefined,
                                ability2: undefined,
                            };
                            const isEpicMilestone = lvl >= 19;
                            const featPool = isEpicMilestone
                                ? [...epicBoonFeats, ...generalFeats]
                                : generalFeats;

                            return (
                                <div
                                    key={lvl}
                                    className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-2.5"
                                >
                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                        <span className="text-xs font-bold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                                            Level {lvl} {isEpicMilestone ? "Epic Boon / Feat" : "ASI / Feat"}
                                        </span>
                                        <div className="flex gap-1.5">
                                            <button
                                                type="button"
                                                onClick={() => onChangeAsiChoice(lvl, { mode: "asi", ability1: entry.ability1, ability2: entry.ability2 })}
                                                className={`px-2.5 py-1 text-xs font-semibold rounded border ${
                                                    entry.mode === "asi"
                                                        ? "border-red-600 bg-red-50 dark:bg-red-950/40 text-red-700 dark:text-red-300"
                                                        : "border-slate-200 dark:border-slate-700 text-slate-500"
                                                }`}
                                            >
                                                +2 Ability Score
                                            </button>
                                            <button
                                                type="button"
                                                onClick={() => onChangeAsiChoice(lvl, { mode: "feat", featId: entry.featId })}
                                                className={`px-2.5 py-1 text-xs font-semibold rounded border ${
                                                    entry.mode === "feat"
                                                        ? "border-amber-500 bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-300"
                                                        : "border-slate-200 dark:border-slate-700 text-slate-500"
                                                }`}
                                            >
                                                {isEpicMilestone ? "Epic Boon / Feat" : "General Feat"}
                                            </button>
                                        </div>
                                    </div>

                                    {entry.mode === "asi" ? (
                                        <div className="grid grid-cols-2 gap-3">
                                            <div>
                                                <label className="text-[11px] text-slate-500 block mb-1">+1 Ability (1st)</label>
                                                <select
                                                    value={entry.ability1 || ""}
                                                    onChange={(e) =>
                                                        onChangeAsiChoice(lvl, {
                                                            ...entry,
                                                            ability1: (e.target.value as AbilityKey) || undefined,
                                                        })
                                                    }
                                                    className="w-full px-2.5 py-1.5 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950"
                                                >
                                                    <option value="">Select ability...</option>
                                                    {ABILITIES.map((ab) => (
                                                        <option key={ab} value={ab}>
                                                            {ABILITY_LABELS[ab]} (+1)
                                                        </option>
                                                    ))}
                                                </select>
                                            </div>
                                            <div>
                                                <label className="text-[11px] text-slate-500 block mb-1">+1 Ability (2nd — same for +2)</label>
                                                <select
                                                    value={entry.ability2 || ""}
                                                    onChange={(e) =>
                                                        onChangeAsiChoice(lvl, {
                                                            ...entry,
                                                            ability2: (e.target.value as AbilityKey) || undefined,
                                                        })
                                                    }
                                                    className="w-full px-2.5 py-1.5 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950"
                                                >
                                                    <option value="">Select ability...</option>
                                                    {ABILITIES.map((ab) => (
                                                        <option key={ab} value={ab}>
                                                            {ABILITY_LABELS[ab]} (+1)
                                                        </option>
                                                    ))}
                                                </select>
                                            </div>
                                        </div>
                                    ) : (
                                        <div className="space-y-1.5">
                                            <select
                                                value={entry.featId || ""}
                                                onChange={(e) =>
                                                    onChangeAsiChoice(lvl, {
                                                        mode: "feat",
                                                        featId: e.target.value || undefined,
                                                    })
                                                }
                                                className="w-full px-2.5 py-1.5 text-sm rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950"
                                            >
                                                <option value="">Choose a feat...</option>
                                                {featPool.map((ft) => (
                                                    <option key={ft.id} value={ft.id}>
                                                        {ft.name} ({ft.category.replace("_", " ")})
                                                    </option>
                                                ))}
                                            </select>
                                            {entry.featId && (
                                                <p className="text-xs text-slate-500 dark:text-slate-400">
                                                    {featPool.find((f) => f.id === entry.featId)?.description}
                                                </p>
                                            )}
                                        </div>
                                    )}
                                </div>
                            );
                        })}
                    </div>
                </section>
            )}
        </div>
    );
}
