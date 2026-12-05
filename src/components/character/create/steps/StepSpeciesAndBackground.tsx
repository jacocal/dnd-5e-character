"use client";

import React from "react";
import { Users, BookOpen, Sparkles, Eye } from "lucide-react";
import {
    ALL_SKILLS,
    CreationCatalog,
    WizardDraftState,
    formatLabel,
    getDefaultSizeForRace,
    supportsSizeChoiceForRace,
} from "../creationTypes";

interface Props {
    draft: WizardDraftState;
    catalog: CreationCatalog;
    onChangeRace: (raceId: string) => void;
    onChangeSize: (size: "Small" | "Medium") => void;
    onChangeBackground: (backgroundId: string) => void;
    onChangeHumanOriginFeat: (featId: string) => void;
    onChangeHumanSkill: (skill: string) => void;
}

export default function StepSpeciesAndBackground({
    draft,
    catalog,
    onChangeRace,
    onChangeSize,
    onChangeBackground,
    onChangeHumanOriginFeat,
    onChangeHumanSkill,
}: Props) {
    const selectedBg = catalog.backgrounds.find((b) => b.id === draft.backgroundId);
    const bgOriginFeat = selectedBg?.originFeatId
        ? catalog.feats.find((f) => f.id === selectedBg.originFeatId)
        : null;

    const isHuman = draft.raceId.toLowerCase().startsWith("human");
    const supportsSizeChoice = supportsSizeChoiceForRace(draft.raceId);

    const backgroundSkills: string[] = (selectedBg?.modifiers || [])
        .filter((m) => m.type === "skill_proficiency" && m.value !== false)
        .map((m) => m.target.toLowerCase());

    const takenSkills = new Set([
        ...backgroundSkills,
        ...draft.classSkills.map((s) => s.toLowerCase()),
    ]);
    const availableHumanSkills = ALL_SKILLS.filter((s) => !takenSkills.has(s));

    const originFeats = catalog.feats.filter(
        (f) => f.category === "origin" && (f.repeatable || f.id !== selectedBg?.originFeatId)
    );

    const getRaceTraits = (raceId: string) => {
        const lower = raceId.toLowerCase();
        const basePrefix = lower.split("-")[0];
        return catalog.traits.filter((t) => {
            const tr = t.race?.toLowerCase();
            if (!tr) return false;
            return lower === tr || lower.startsWith(`${tr}-`) || tr === basePrefix;
        });
    };

    const getRaceSpeedAndDv = (race: CreationCatalog["races"][number]) => {
        const mods = race.modifiers || [];
        const speedMod = mods.find((m) => m.target === "speed");
        const dvMod = mods.find((m) => m.target === "darkvision");
        const speed = speedMod && typeof speedMod.value === "number" ? speedMod.value : 30;
        const darkvision = dvMod && typeof dvMod.value === "number" ? dvMod.value : 0;
        return { speed, darkvision };
    };

    return (
        <div className="space-y-8">
            {/* 1. Species Selection */}
            <section className="space-y-3">
                <div>
                    <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <Users className="h-5 w-5 text-red-600" /> Choose Your Species (2024 PHB)
                    </h2>
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                        Grants your Size, Speed, Darkvision, and innate Species Traits &amp; Lineages.
                    </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-3 max-h-[380px] overflow-y-auto pr-1">
                    {catalog.races.map((race) => {
                        const active = race.id === draft.raceId;
                        const { speed, darkvision } = getRaceSpeedAndDv(race);
                        const defaultSize = getDefaultSizeForRace(race.id);
                        const flexibleSize = supportsSizeChoiceForRace(race.id);
                        const traits = getRaceTraits(race.id);

                        return (
                            <button
                                key={race.id}
                                type="button"
                                onClick={() => onChangeRace(race.id)}
                                className={`text-left p-3.5 rounded-xl border-2 transition-all cursor-pointer flex flex-col justify-between ${
                                    active
                                        ? "border-red-600 bg-red-50/70 dark:bg-red-950/30 shadow-sm"
                                        : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300 dark:hover:border-slate-700"
                                }`}
                            >
                                <div>
                                    <div className="flex items-center justify-between gap-2 mb-1">
                                        <span className="font-bold text-sm text-slate-900 dark:text-white">
                                            {race.name}
                                        </span>
                                        <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 font-medium">
                                            {flexibleSize ? "S / M" : defaultSize}
                                        </span>
                                    </div>
                                    <div className="flex flex-wrap gap-1.5 text-[10px] text-slate-500 mb-1.5">
                                        <span>{speed} ft.</span>
                                        {darkvision > 0 && (
                                            <span className="inline-flex items-center gap-0.5 text-indigo-600 dark:text-indigo-400 font-medium">
                                                <Eye className="h-2.5 w-2.5" /> {darkvision} ft.
                                            </span>
                                        )}
                                    </div>
                                    {race.description && (
                                        <p className="text-[11px] text-slate-600 dark:text-slate-400 line-clamp-2 mb-2">
                                            {race.description}
                                        </p>
                                    )}
                                </div>
                                {traits.length > 0 && (
                                    <div className="flex flex-wrap gap-1 mt-1">
                                        {traits.slice(0, 3).map((t) => (
                                            <span
                                                key={t.id}
                                                className="text-[10px] px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300"
                                            >
                                                {t.name}
                                            </span>
                                        ))}
                                        {traits.length > 3 && (
                                            <span className="text-[10px] text-slate-400">+{traits.length - 3}</span>
                                        )}
                                    </div>
                                )}
                            </button>
                        );
                    })}
                </div>

                {/* 2024 Species Size Choice & Human Versatile / Skillful */}
                {(supportsSizeChoice || isHuman) && (
                    <div className="p-4 rounded-xl bg-indigo-50/60 dark:bg-indigo-950/25 border border-indigo-200 dark:border-indigo-800 space-y-4">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                            <span className="text-sm font-bold text-indigo-900 dark:text-indigo-200">
                                2024 Species Options
                            </span>
                            {isHuman && (
                                <span className="text-[11px] px-2 py-0.5 rounded-full bg-amber-100 dark:bg-amber-900/50 text-amber-800 dark:text-amber-200 font-semibold">
                                    Resourceful: Starts with Heroic Inspiration
                                </span>
                            )}
                        </div>

                        {supportsSizeChoice && (
                            <div className="flex items-center gap-3">
                                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">Size:</span>
                                {(["Medium", "Small"] as const).map((sz) => (
                                    <button
                                        key={sz}
                                        type="button"
                                        onClick={() => onChangeSize(sz)}
                                        className={`px-3 py-1.5 text-xs font-semibold rounded-md border transition-colors ${
                                            draft.size === sz
                                                ? "border-red-600 bg-red-600 text-white"
                                                : "border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300"
                                        }`}
                                    >
                                        {sz}
                                    </button>
                                ))}
                            </div>
                        )}

                        {isHuman && (
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-indigo-900 dark:text-indigo-200 block">
                                        Versatile — 2nd Origin Feat
                                    </label>
                                    <select
                                        value={draft.humanOriginFeatId}
                                        onChange={(e) => onChangeHumanOriginFeat(e.target.value)}
                                        className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-900 border border-indigo-200 dark:border-indigo-700 rounded-md"
                                    >
                                        <option value="">Choose an Origin Feat...</option>
                                        {originFeats.map((f) => (
                                            <option key={f.id} value={f.id}>
                                                {f.name}
                                            </option>
                                        ))}
                                    </select>
                                    {draft.humanOriginFeatId && (
                                        <p className="text-[11px] text-slate-600 dark:text-slate-400">
                                            {originFeats.find((f) => f.id === draft.humanOriginFeatId)?.description}
                                        </p>
                                    )}
                                </div>

                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-indigo-900 dark:text-indigo-200 block">
                                        Skillful — Bonus Skill Proficiency
                                    </label>
                                    <select
                                        value={draft.humanSkillProficiency}
                                        onChange={(e) => onChangeHumanSkill(e.target.value)}
                                        className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-900 border border-indigo-200 dark:border-indigo-700 rounded-md"
                                    >
                                        <option value="">Choose any skill...</option>
                                        {availableHumanSkills.map((sk) => (
                                            <option key={sk} value={sk}>
                                                {formatLabel(sk)}
                                            </option>
                                        ))}
                                    </select>
                                </div>
                            </div>
                        )}
                    </div>
                )}
            </section>

            {/* 2. Background Selection */}
            <section className="space-y-3">
                <div>
                    <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <BookOpen className="h-5 w-5 text-amber-600" /> Choose Your Background
                    </h2>
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                        Grants your 3 Ability Bonus options (+2/+1 or +1/+1/+1), 2 Skill Proficiencies, Tool Proficiency, and Origin Feat.
                    </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 max-h-[380px] overflow-y-auto pr-1">
                    {catalog.backgrounds.map((bg) => {
                        const active = bg.id === draft.backgroundId;
                        const feat = bg.originFeatId ? catalog.feats.find((f) => f.id === bg.originFeatId) : null;
                        const bgSkills = (bg.modifiers || [])
                            .filter((m) => m.type === "skill_proficiency" && m.value !== false)
                            .map((m) => formatLabel(m.target));

                        return (
                            <button
                                key={bg.id}
                                type="button"
                                onClick={() => onChangeBackground(bg.id)}
                                className={`text-left p-3.5 rounded-xl border-2 transition-all cursor-pointer ${
                                    active
                                        ? "border-amber-500 bg-amber-50/70 dark:bg-amber-950/30 shadow-sm"
                                        : "border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300 dark:hover:border-slate-700"
                                }`}
                            >
                                <div className="flex items-center justify-between gap-2 mb-1">
                                    <span className="font-bold text-sm text-slate-900 dark:text-white">{bg.name}</span>
                                    {feat && (
                                        <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-100 dark:bg-amber-900/50 text-amber-800 dark:text-amber-200 font-semibold inline-flex items-center gap-0.5">
                                            <Sparkles className="h-2.5 w-2.5" /> {feat.name}
                                        </span>
                                    )}
                                </div>
                                {bg.abilityOptions && bg.abilityOptions.length > 0 && (
                                    <div className="text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                                        Abilities: {bg.abilityOptions.join(", ")}
                                    </div>
                                )}
                                {bgSkills.length > 0 && (
                                    <div className="text-[11px] text-slate-500 dark:text-slate-400">
                                        Skills: {bgSkills.join(", ")}
                                    </div>
                                )}
                            </button>
                        );
                    })}
                </div>

                {bgOriginFeat && (
                    <div className="p-3.5 rounded-xl bg-amber-50/80 dark:bg-amber-900/20 border border-amber-200 dark:border-amber-800">
                        <div className="flex items-center gap-2 mb-1">
                            <span className="text-xs font-bold uppercase tracking-wider text-amber-800 dark:text-amber-300">
                                Background Origin Feat: {bgOriginFeat.name}
                            </span>
                            {selectedBg?.originFeatClass && (
                                <span className="text-[10px] px-2 py-0.5 rounded bg-amber-200 dark:bg-amber-800 text-amber-900 dark:text-amber-100 font-semibold">
                                    {formatLabel(selectedBg.originFeatClass)} Spell List
                                </span>
                            )}
                        </div>
                        <p className="text-xs text-amber-900/80 dark:text-amber-200/80">{bgOriginFeat.description}</p>
                    </div>
                )}
            </section>
        </div>
    );
}
