"use client";

import React from "react";
import { Plus, Minus, Shuffle, AlertCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
    ABILITIES,
    ABILITY_LABELS,
    AbilityKey,
    AbilityMethod,
    WizardDraftState,
    formatSigned,
    getAbilityMod,
} from "../creationTypes";

const POINT_COSTS: Record<number, number> = {
    8: 0, 9: 1, 10: 2, 11: 3, 12: 4, 13: 5, 14: 7, 15: 9,
};

const STANDARD_ARRAY = [15, 14, 13, 12, 10, 8];

interface Props {
    draft: WizardDraftState;
    allowedBackgroundAbilities: AbilityKey[];
    asiBonuses: Record<AbilityKey, number>;
    abilityCap: number;
    onUpdateDraft: (updater: (prev: WizardDraftState) => WizardDraftState) => void;
}

export default function StepAbilityScores({
    draft,
    allowedBackgroundAbilities,
    asiBonuses,
    abilityCap,
    onUpdateDraft,
}: Props) {
    const allowed = allowedBackgroundAbilities.length > 0 ? allowedBackgroundAbilities : ABILITIES;

    const pointsUsed = ABILITIES.reduce((sum, ab) => sum + (POINT_COSTS[draft.baseAbilities[ab]] ?? 0), 0);
    const pointsRemaining = 27 - pointsUsed;

    const getBaseScore = (ab: AbilityKey): number | null => {
        if (draft.abilityMethod === "pointbuy" || draft.abilityMethod === "manual") {
            return draft.baseAbilities[ab];
        }
        if (draft.abilityMethod === "standard") {
            return draft.standardAssignments[ab];
        }
        const idx = draft.rollAssignments[ab];
        return idx !== null && draft.rolledValues[idx] !== undefined ? draft.rolledValues[idx] : null;
    };

    const getBgBonus = (ab: AbilityKey): number => {
        if (draft.bonusMode === "2and1") {
            if (draft.primaryBonus === ab) return 2;
            if (draft.secondaryBonus === ab) return 1;
            return 0;
        }
        return draft.tripleBonus.includes(ab) ? 1 : 0;
    };

    const handleMethodChange = (next: AbilityMethod) => {
        onUpdateDraft((prev) => ({
            ...prev,
            abilityMethod: next,
            baseAbilities:
                next === "pointbuy"
                    ? { str: 8, dex: 8, con: 8, int: 8, wis: 8, cha: 8 }
                    : next === "manual"
                        ? { str: 10, dex: 10, con: 10, int: 10, wis: 10, cha: 10 }
                        : prev.baseAbilities,
            standardAssignments:
                next === "standard"
                    ? { str: null, dex: null, con: null, int: null, wis: null, cha: null }
                    : prev.standardAssignments,
            rolledValues: next === "roll" ? [] : prev.rolledValues,
            rollAssignments:
                next === "roll"
                    ? { str: null, dex: null, con: null, int: null, wis: null, cha: null }
                    : prev.rollAssignments,
        }));
    };

    const handlePointBuyChange = (ab: AbilityKey, delta: number) => {
        const curr = draft.baseAbilities[ab];
        const next = curr + delta;
        if (next < 8 || next > 15) return;
        const costDiff = POINT_COSTS[next] - POINT_COSTS[curr];
        if (pointsRemaining - costDiff < 0) return;
        onUpdateDraft((prev) => ({
            ...prev,
            baseAbilities: { ...prev.baseAbilities, [ab]: next },
        }));
    };

    const handleManualChange = (ab: AbilityKey, value: number) => {
        const clamped = Math.max(3, Math.min(20, value));
        onUpdateDraft((prev) => ({
            ...prev,
            baseAbilities: { ...prev.baseAbilities, [ab]: clamped },
        }));
    };

    const handleStandardSelect = (ab: AbilityKey, value: number | null) => {
        onUpdateDraft((prev) => {
            const next = { ...prev.standardAssignments };
            if (value !== null) {
                for (const key of ABILITIES) {
                    if (next[key] === value) next[key] = null;
                }
            }
            next[ab] = value;
            return { ...prev, standardAssignments: next };
        });
    };

    const getAvailableStandardValues = (currentAb: AbilityKey) => {
        const used = new Set(
            ABILITIES.filter((a) => a !== currentAb)
                .map((a) => draft.standardAssignments[a])
                .filter((v): v is number => v !== null)
        );
        return STANDARD_ARRAY.filter((v) => !used.has(v));
    };

    const roll4d6DropLowest = () => {
        const rolls: number[] = [];
        for (let i = 0; i < 6; i++) {
            const dice = Array.from({ length: 4 }, () => Math.floor(Math.random() * 6) + 1).sort((a, b) => b - a);
            rolls.push(dice[0] + dice[1] + dice[2]);
        }
        rolls.sort((a, b) => b - a);
        onUpdateDraft((prev) => ({
            ...prev,
            rolledValues: rolls,
            rollAssignments: { str: null, dex: null, con: null, int: null, wis: null, cha: null },
        }));
    };

    const handleRollSelect = (ab: AbilityKey, idx: number | null) => {
        onUpdateDraft((prev) => {
            const next = { ...prev.rollAssignments };
            if (idx !== null) {
                for (const key of ABILITIES) {
                    if (next[key] === idx) next[key] = null;
                }
            }
            next[ab] = idx;
            return { ...prev, rollAssignments: next };
        });
    };

    const getAvailableRollIndices = (currentAb: AbilityKey) => {
        const used = new Set(
            ABILITIES.filter((a) => a !== currentAb)
                .map((a) => draft.rollAssignments[a])
                .filter((idx): idx is number => idx !== null)
        );
        return draft.rolledValues.map((_, idx) => idx).filter((idx) => !used.has(idx));
    };

    const toggleTripleBonus = (ab: AbilityKey) => {
        onUpdateDraft((prev) => {
            if (prev.tripleBonus.includes(ab)) {
                return { ...prev, tripleBonus: prev.tripleBonus.filter((x) => x !== ab) };
            }
            if (prev.tripleBonus.length >= 3) return prev;
            return { ...prev, tripleBonus: [...prev.tripleBonus, ab] };
        });
    };

    const bgBonusIncomplete =
        draft.bonusMode === "2and1"
            ? !draft.primaryBonus || !draft.secondaryBonus
            : draft.tripleBonus.length < Math.min(3, allowed.length);

    return (
        <div className="space-y-6">
            <div>
                <h2 className="text-lg font-bold text-slate-900 dark:text-white">Ability Scores</h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                    Generate your base scores using Point Buy, Standard Array, 4d6 Drop Lowest, or enter physical table rolls manually.
                </p>
            </div>

            {/* Method Selector */}
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg">
                {(
                    [
                        { id: "pointbuy", label: "Point Buy (27)" },
                        { id: "standard", label: "Standard Array" },
                        { id: "roll", label: "Roll 4d6" },
                        { id: "manual", label: "Manual Entry" },
                    ] as const
                ).map((opt) => (
                    <button
                        key={opt.id}
                        type="button"
                        onClick={() => handleMethodChange(opt.id)}
                        className={`px-3 py-2 text-xs sm:text-sm font-semibold rounded-md transition-colors ${
                            draft.abilityMethod === opt.id
                                ? "bg-white dark:bg-slate-700 text-red-600 dark:text-red-300 shadow-sm"
                                : "text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white"
                        }`}
                    >
                        {opt.label}
                    </button>
                ))}
            </div>

            {/* Method Status Banner */}
            {draft.abilityMethod === "pointbuy" && (
                <div
                    className={`text-center text-sm font-bold px-3 py-2 rounded-lg ${
                        pointsRemaining === 0
                            ? "bg-emerald-100 dark:bg-emerald-900/30 text-emerald-700 dark:text-emerald-300"
                            : "bg-blue-100 dark:bg-blue-900/30 text-blue-700 dark:text-blue-300"
                    }`}
                >
                    Points Remaining: {pointsRemaining} / 27
                </div>
            )}

            {draft.abilityMethod === "standard" && (
                <div className="text-center text-xs text-slate-500">
                    Assign each value once: <span className="font-mono font-bold text-slate-700 dark:text-slate-300">15, 14, 13, 12, 10, 8</span>
                </div>
            )}

            {draft.abilityMethod === "roll" && (
                <div className="flex flex-wrap items-center justify-center gap-3">
                    <Button type="button" onClick={roll4d6DropLowest} className="gap-2 bg-red-700 hover:bg-red-800 text-white">
                        <Shuffle size={15} />
                        {draft.rolledValues.length > 0 ? "Reroll 4d6 Drop Lowest" : "Roll 4d6 Drop Lowest"}
                    </Button>
                    {draft.rolledValues.length > 0 && (
                        <div className="flex gap-1.5 items-center text-sm">
                            {draft.rolledValues.map((v, i) => (
                                <span
                                    key={i}
                                    className="px-2 py-1 bg-amber-100 dark:bg-amber-900/30 text-amber-800 dark:text-amber-300 rounded font-mono font-bold text-xs"
                                >
                                    {v}
                                </span>
                            ))}
                        </div>
                    )}
                </div>
            )}

            {/* 6 Ability Cards */}
            <div className="grid grid-cols-2 md:grid-cols-3 gap-3.5">
                {ABILITIES.map((ab) => {
                    const base = getBaseScore(ab);
                    const bgBonus = getBgBonus(ab);
                    const asiBonus = asiBonuses[ab] || 0;
                    const finalScore = base !== null ? Math.min(abilityCap, base + bgBonus + asiBonus) : null;
                    const mod = finalScore !== null ? getAbilityMod(finalScore) : null;

                    return (
                        <div
                            key={ab}
                            className={`p-3.5 rounded-xl border space-y-2.5 ${
                                base === null
                                    ? "border-amber-300 dark:border-amber-800 bg-amber-50/30 dark:bg-amber-950/10"
                                    : "border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900"
                            }`}
                        >
                            <div className="flex items-center justify-between">
                                <span className="font-bold uppercase text-xs text-slate-600 dark:text-slate-300">
                                    {ABILITY_LABELS[ab]}
                                </span>
                                {(bgBonus > 0 || asiBonus > 0) && (
                                    <span className="text-[10px] font-mono font-bold px-1.5 py-0.5 rounded bg-amber-100 dark:bg-amber-900/50 text-amber-800 dark:text-amber-200">
                                        {bgBonus > 0 ? `+${bgBonus} BG` : ""}
                                        {bgBonus > 0 && asiBonus > 0 ? " " : ""}
                                        {asiBonus > 0 ? `+${asiBonus} ASI` : ""}
                                    </span>
                                )}
                            </div>

                            {draft.abilityMethod === "pointbuy" && (
                                <div className="flex items-center justify-center gap-2">
                                    <Button
                                        type="button"
                                        variant="outline"
                                        size="icon"
                                        className="h-8 w-8"
                                        onClick={() => handlePointBuyChange(ab, -1)}
                                        disabled={draft.baseAbilities[ab] <= 8}
                                    >
                                        <Minus size={14} />
                                    </Button>
                                    <div className="text-2xl font-bold w-10 text-center text-slate-900 dark:text-white">
                                        {draft.baseAbilities[ab]}
                                    </div>
                                    <Button
                                        type="button"
                                        variant="outline"
                                        size="icon"
                                        className="h-8 w-8"
                                        onClick={() => handlePointBuyChange(ab, 1)}
                                        disabled={
                                            draft.baseAbilities[ab] >= 15 ||
                                            pointsRemaining < POINT_COSTS[draft.baseAbilities[ab] + 1] - POINT_COSTS[draft.baseAbilities[ab]]
                                        }
                                    >
                                        <Plus size={14} />
                                    </Button>
                                </div>
                            )}

                            {draft.abilityMethod === "manual" && (
                                <input
                                    type="number"
                                    min={3}
                                    max={20}
                                    value={draft.baseAbilities[ab]}
                                    onChange={(e) => {
                                        const v = parseInt(e.target.value, 10);
                                        if (!Number.isNaN(v)) handleManualChange(ab, v);
                                    }}
                                    className="w-full px-3 py-1.5 text-center text-xl font-bold border rounded-md bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                                />
                            )}

                            {draft.abilityMethod === "standard" && (
                                <select
                                    value={draft.standardAssignments[ab] !== null ? String(draft.standardAssignments[ab]) : ""}
                                    onChange={(e) => {
                                        const raw = e.target.value;
                                        handleStandardSelect(ab, raw === "" ? null : parseInt(raw, 10));
                                    }}
                                    className="w-full px-3 py-2 text-center text-lg font-bold border rounded-md bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                                >
                                    <option value="">--</option>
                                    {getAvailableStandardValues(ab).map((v) => (
                                        <option key={v} value={String(v)}>
                                            {v}
                                        </option>
                                    ))}
                                </select>
                            )}

                            {draft.abilityMethod === "roll" && (
                                <select
                                    value={draft.rollAssignments[ab] !== null ? String(draft.rollAssignments[ab]) : ""}
                                    onChange={(e) => {
                                        const raw = e.target.value;
                                        handleRollSelect(ab, raw === "" ? null : parseInt(raw, 10));
                                    }}
                                    disabled={draft.rolledValues.length === 0}
                                    className="w-full px-3 py-2 text-center text-lg font-bold border rounded-md bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 disabled:opacity-50"
                                >
                                    <option value="">--</option>
                                    {getAvailableRollIndices(ab).map((idx) => (
                                        <option key={idx} value={String(idx)}>
                                            {draft.rolledValues[idx]}
                                        </option>
                                    ))}
                                </select>
                            )}

                            <div className="text-center text-xs text-slate-500">
                                {finalScore !== null && mod !== null ? (
                                    <>
                                        Final: <strong className="text-slate-900 dark:text-white">{finalScore}</strong>{" "}
                                        <span className="font-mono font-semibold text-red-600 dark:text-red-400">
                                            ({formatSigned(mod)})
                                        </span>
                                    </>
                                ) : (
                                    <span className="text-amber-600 dark:text-amber-400">Unassigned</span>
                                )}
                            </div>
                        </div>
                    );
                })}
            </div>

            {/* 2024 Background Ability Bonuses */}
            <div className="p-4 rounded-xl border-2 border-amber-200 dark:border-amber-800 bg-amber-50/70 dark:bg-amber-900/20 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                        <h4 className="font-bold text-sm text-amber-800 dark:text-amber-300">
                            Background Ability Bonuses (2024 PHB)
                        </h4>
                        <p className="text-xs text-slate-600 dark:text-slate-400">
                            Allowed abilities: <strong>{allowed.map((a) => a.toUpperCase()).join(", ")}</strong>
                        </p>
                    </div>
                    {bgBonusIncomplete && (
                        <span className="inline-flex items-center gap-1 text-xs font-semibold text-amber-700 dark:text-amber-300">
                            <AlertCircle className="h-3.5 w-3.5" /> Assign bonuses
                        </span>
                    )}
                </div>

                <div className="flex gap-2">
                    <button
                        type="button"
                        onClick={() =>
                            onUpdateDraft((prev) => ({
                                ...prev,
                                bonusMode: "2and1",
                                tripleBonus: [],
                            }))
                        }
                        className={`flex-1 px-3 py-2 text-xs font-semibold rounded-md border ${
                            draft.bonusMode === "2and1"
                                ? "bg-amber-200 dark:bg-amber-800 border-amber-400 text-amber-900 dark:text-amber-100"
                                : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
                        }`}
                    >
                        +2 to One / +1 to Another
                    </button>
                    <button
                        type="button"
                        onClick={() =>
                            onUpdateDraft((prev) => ({
                                ...prev,
                                bonusMode: "triple1",
                                primaryBonus: null,
                                secondaryBonus: null,
                                tripleBonus: allowed.slice(0, 3),
                            }))
                        }
                        className={`flex-1 px-3 py-2 text-xs font-semibold rounded-md border ${
                            draft.bonusMode === "triple1"
                                ? "bg-amber-200 dark:bg-amber-800 border-amber-400 text-amber-900 dark:text-amber-100"
                                : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
                        }`}
                    >
                        +1 to Three Abilities
                    </button>
                </div>

                {draft.bonusMode === "2and1" ? (
                    <div className="grid grid-cols-2 gap-3">
                        <div>
                            <label className="text-xs font-medium text-slate-600 dark:text-slate-400 block mb-1">
                                +2 Bonus
                            </label>
                            <select
                                value={draft.primaryBonus ?? ""}
                                onChange={(e) => {
                                    const val = (e.target.value as AbilityKey) || null;
                                    onUpdateDraft((prev) => ({
                                        ...prev,
                                        primaryBonus: val,
                                        secondaryBonus: prev.secondaryBonus === val ? null : prev.secondaryBonus,
                                    }));
                                }}
                                className="w-full px-3 py-2 text-sm border rounded-md bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                            >
                                <option value="">Select...</option>
                                {allowed.map((a) => (
                                    <option key={a} value={a}>
                                        {ABILITY_LABELS[a]}
                                    </option>
                                ))}
                            </select>
                        </div>
                        <div>
                            <label className="text-xs font-medium text-slate-600 dark:text-slate-400 block mb-1">
                                +1 Bonus
                            </label>
                            <select
                                value={draft.secondaryBonus ?? ""}
                                onChange={(e) => {
                                    const val = (e.target.value as AbilityKey) || null;
                                    onUpdateDraft((prev) => ({ ...prev, secondaryBonus: val }));
                                }}
                                className="w-full px-3 py-2 text-sm border rounded-md bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                            >
                                <option value="">Select...</option>
                                {allowed
                                    .filter((a) => a !== draft.primaryBonus)
                                    .map((a) => (
                                        <option key={a} value={a}>
                                            {ABILITY_LABELS[a]}
                                        </option>
                                    ))}
                            </select>
                        </div>
                    </div>
                ) : (
                    <div className="flex flex-wrap items-center gap-2">
                        {allowed.map((a) => {
                            const selected = draft.tripleBonus.includes(a);
                            const disabled = !selected && draft.tripleBonus.length >= 3;
                            return (
                                <button
                                    key={a}
                                    type="button"
                                    disabled={disabled}
                                    onClick={() => toggleTripleBonus(a)}
                                    className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${
                                        selected
                                            ? "bg-amber-200 dark:bg-amber-700 border-amber-400 text-amber-900 dark:text-amber-100"
                                            : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
                                    } disabled:opacity-50`}
                                >
                                    {ABILITY_LABELS[a]} (+1)
                                </button>
                            );
                        })}
                        <span className="text-xs text-slate-500">({draft.tripleBonus.length}/3)</span>
                    </div>
                )}
            </div>
        </div>
    );
}
