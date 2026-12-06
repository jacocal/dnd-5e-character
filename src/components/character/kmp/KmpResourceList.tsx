"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { Zap, Plus, Minus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

export function KmpResourceList() {
    const { state, viewModel } = useKmpCharacter();
    const { resolvedResources } = state || {};

    if (!resolvedResources || resolvedResources.length === 0) {
        return (
            <div className="text-center py-6 text-slate-400 dark:text-slate-600 text-sm italic">
                No trackable resources available.
            </div>
        );
    }

    return (
        <div className="space-y-3">
            {resolvedResources.map((res: any) => (
                <ResourceRow
                    key={res.resource.id}
                    res={res}
                    state={state}
                    viewModel={viewModel}
                />
            ))}
        </div>
    );
}

function ResourceRow({ res, state, viewModel }: { res: any; state: any; viewModel: any }) {
    const max = res.max || 1;
    const currentUsed = res.used || 0;
    const remaining = Math.max(0, max - currentUsed);
    const percent = max > 0 ? (remaining / max) * 100 : 0;
    const resourceId = res.resource.id;

    const [localRemaining, setLocalRemaining] = React.useState<string>(String(remaining));
    const [isFocused, setIsFocused] = React.useState(false);

    React.useEffect(() => {
        if (!isFocused) {
            setLocalRemaining(String(remaining));
        }
    }, [remaining, isFocused]);

    const commitDirectRemaining = () => {
        setIsFocused(false);
        const parsed = parseInt(localRemaining, 10);
        if (isNaN(parsed)) {
            setLocalRemaining(String(remaining));
            return;
        }
        const clampedRem = Math.max(0, Math.min(max, parsed));
        setLocalRemaining(String(clampedRem));
        const newUsed = max - clampedRem;
        if (newUsed !== currentUsed) {
            viewModel?.updateResource(resourceId, newUsed);
        }
    };

    const handleStepRemaining = (deltaRem: number) => {
        const nextRem = Math.max(0, Math.min(max, remaining + deltaRem));
        setLocalRemaining(String(nextRem));
        const nextUsed = max - nextRem;
        if (nextUsed !== currentUsed) {
            viewModel?.updateResource(resourceId, nextUsed);
        }
    };

    return (
        <div className="group bg-slate-50 dark:bg-slate-800/50 rounded-lg p-3 border border-slate-100 dark:border-slate-800 hover:border-indigo-200 dark:hover:border-indigo-900 transition-colors">
            <div className="flex items-center justify-between gap-2 mb-2">
                <div className="flex items-center gap-2 min-w-0">
                    <div className="p-1.5 bg-indigo-100 dark:bg-indigo-900/30 text-indigo-600 dark:text-indigo-400 rounded-md shrink-0">
                        <Zap size={14} className="fill-current" />
                    </div>
                    <div className="min-w-0">
                        <h4 className="font-semibold text-slate-800 dark:text-slate-200 text-sm leading-tight truncate">
                            {res.resource.name}
                        </h4>
                        <p className="text-[10px] text-slate-500 font-medium uppercase tracking-wider">
                            Recharges on {res.resource.rechargeOn} Rest
                        </p>
                    </div>
                </div>

                {/* Direct Editable Remaining Pool / Charges */}
                <div className="flex items-center gap-1 shrink-0">
                    <input
                        type="number"
                        min={0}
                        max={max}
                        value={localRemaining}
                        onFocus={(e) => {
                            setIsFocused(true);
                            e.currentTarget.select();
                        }}
                        onChange={(e) => setLocalRemaining(e.target.value)}
                        onBlur={commitDirectRemaining}
                        onKeyDown={(e) => {
                            if (e.key === "Enter") e.currentTarget.blur();
                        }}
                        title="Click to type exact remaining charges/pool directly"
                        className={cn(
                            "w-12 h-7 px-1 text-center font-mono text-sm font-bold rounded border bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500",
                            remaining === 0
                                ? "text-slate-400"
                                : "text-indigo-600 dark:text-indigo-400"
                        )}
                    />
                    <span className="text-xs text-slate-400 font-mono font-bold">
                        / {max}
                    </span>
                </div>
            </div>

            {/* Progress Bar */}
            <div className="h-1.5 w-full bg-slate-200 dark:bg-slate-700 rounded-full overflow-hidden mb-2.5">
                <div
                    className={cn(
                        "h-full transition-all duration-200 ease-out",
                        remaining === 0 ? "bg-slate-400" : "bg-indigo-500"
                    )}
                    style={{ width: `${percent}%` }}
                />
            </div>

            {/* Actions */}
            <div className="flex items-center justify-end gap-1.5 flex-wrap">
                <Button
                    variant="outline"
                    size="sm"
                    className="h-7 text-xs px-2.5 bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                    onClick={() => handleStepRemaining(-1)}
                    disabled={remaining <= 0}
                    title="Spend 1 point/charge without triggering full ability"
                >
                    <Minus size={12} className="mr-0.5" /> 1
                </Button>
                <Button
                    variant="outline"
                    size="sm"
                    className="h-7 text-xs px-2.5 bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                    onClick={() => handleStepRemaining(1)}
                    disabled={currentUsed <= 0}
                    title="Refund / Restore 1 charge"
                >
                    <Plus size={12} className="mr-0.5" /> 1
                </Button>
                {resourceId === "healing-light" && remaining >= 2 && (
                    <Button
                        size="sm"
                        variant="outline"
                        className="h-7 text-xs px-2.5 border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                        onClick={() => viewModel?.useResource(resourceId, 2)}
                        title="Spend 2 Healing Light dice to roll 2d6 HP heal"
                    >
                        Heal (2d6)
                    </Button>
                )}
                {resourceId === "warrior-of-the-gods" && remaining >= 2 && (
                    <Button
                        size="sm"
                        variant="outline"
                        className="h-7 text-xs px-2.5 border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                        onClick={() => viewModel?.useResource(resourceId, 2)}
                        title="Spend 2 Warrior of the Gods dice to roll 2d12 HP heal"
                    >
                        Heal (2d12)
                    </Button>
                )}
                {resourceId === "boon-recovery-pool" && remaining >= 2 && (
                    <Button
                        size="sm"
                        variant="outline"
                        className="h-7 text-xs px-2.5 border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                        onClick={() => viewModel?.useResource(resourceId, 2)}
                        title="Spend 2 Recover Vitality dice to roll 2d10 HP heal"
                    >
                        Heal (2d10)
                    </Button>
                )}
                {resourceId === "boon-recovery-pool" && remaining >= 5 && (
                    <Button
                        size="sm"
                        variant="outline"
                        className="h-7 text-xs px-2.5 border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                        onClick={() => viewModel?.useResource(resourceId, 5)}
                        title="Spend 5 Recover Vitality dice to roll 5d10 HP heal"
                    >
                        Heal (5d10)
                    </Button>
                )}
                {resourceId === "ki-points" && (
                    <>
                        <Button
                            size="sm"
                            variant="outline"
                            disabled={remaining < 1}
                            className="h-7 text-xs px-2 border-sky-500/40 text-sky-700 dark:text-sky-300 hover:bg-sky-500/10"
                            onClick={() => viewModel?.useFocusAction("patient-defense")}
                            title="Patient Defense (1 Focus): Disengage + Dodge (+2 MA Die Temp HP at Lv 10+)"
                        >
                            Patient Defense
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            disabled={remaining < 1}
                            className="h-7 text-xs px-2 border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                            onClick={() => viewModel?.useFocusAction("step-of-the-wind")}
                            title="Step of the Wind (1 Focus): Disengage + Dash + 2× Jump Distance"
                        >
                            Step of Wind
                        </Button>
                        {(state?.character?.classes || []).some(
                            (c: any) =>
                                String(c.classId).toLowerCase() === "monk" &&
                                (c.level ?? 0) >= 3 &&
                                String(c.subclassId || "").toLowerCase().includes("elements")
                        ) && (
                            <Button
                                size="sm"
                                variant="outline"
                                disabled={remaining < 1}
                                className="h-7 text-xs px-2 border-amber-500/40 text-amber-700 dark:text-amber-300 hover:bg-amber-500/10"
                                onClick={() => viewModel?.useFocusAction("elemental-attunement")}
                                title="Elemental Attunement (1 Focus): 15 ft. Unarmed Reach + Elemental Damage + 10-ft. Push/Pull"
                            >
                                Elemental Attune
                            </Button>
                        )}
                    </>
                )}
                {resourceId === "bardic-inspiration" &&
                    (state?.character?.classes || []).some(
                        (c: any) =>
                            String(c.classId).toLowerCase() === "bard" &&
                            (c.level ?? 0) >= 3 &&
                            String(c.subclassId || "").toLowerCase().includes("glamour")
                    ) && (
                        <Button
                            size="sm"
                            variant="outline"
                            disabled={remaining < 1}
                            className="h-7 text-xs px-2 border-pink-500/40 text-pink-700 dark:text-pink-300 hover:bg-pink-500/10"
                            onClick={() => viewModel?.useMantleOfInspiration()}
                            title="Mantle of Inspiration (1 Bardic Inspiration): Roll 2× Bardic Die Temp HP & free Reaction movement"
                        >
                            Mantle (Temp HP)
                        </Button>
                    )}
                <Button
                    size="sm"
                    className="h-7 text-xs px-3.5 bg-indigo-600 hover:bg-indigo-500 text-white shadow-sm"
                    onClick={() => viewModel?.useResource(resourceId)}
                    disabled={remaining <= 0}
                    title="Use Resource & Trigger Automated Class Mechanics"
                >
                    Use
                    {resourceId === "lay-on-hands"
                        ? " (+5 HP)"
                        : resourceId === "healing-light"
                          ? " (1d6 Heal)"
                          : resourceId === "warrior-of-the-gods"
                            ? " (1d12 Heal)"
                            : resourceId === "boon-recovery-pool"
                              ? " (1d10 Heal)"
                              : resourceId === "chef-treats"
                                ? " (+PB Temp HP)"
                                : resourceId === "inspiring-leader-bolster"
                                  ? " (+Temp HP)"
                                  : ""}
                </Button>
            </div>

            {/* Sorcerer 2024 Flexible Casting (Font of Magic: SP <-> Spell Slots) */}
            {resourceId === "sorcery-points" && (() => {
                const sorcLvl =
                    (state?.character?.classes || []).find(
                        (c: any) => String(c.classId).toLowerCase() === "sorcerer"
                    )?.level || 0;
                if (sorcLvl < 2) return null;
                const slotCostTable = [
                    { lvl: 1, sp: 2, minLvl: 2 },
                    { lvl: 2, sp: 3, minLvl: 3 },
                    { lvl: 3, sp: 5, minLvl: 5 },
                    { lvl: 4, sp: 6, minLvl: 7 },
                    { lvl: 5, sp: 7, minLvl: 9 }
                ].filter((row) => sorcLvl >= row.minLvl);

                const maxSlotsMap = state?.resolvedSpellSlots?.slots || {};
                const usedSlotsMap = state?.character?.usedSpellSlots?.slots || {};
                const availableSlotLvls: number[] = [];
                for (let lvl = 1; lvl <= 9; lvl++) {
                    const maxS = Number(maxSlotsMap[lvl] ?? maxSlotsMap[String(lvl)] ?? 0);
                    const usedS = Number(usedSlotsMap[String(lvl)] ?? usedSlotsMap[lvl] ?? 0);
                    if (maxS - usedS > 0) availableSlotLvls.push(lvl);
                }

                return (
                    <div className="mt-2.5 pt-2.5 border-t border-slate-200/80 dark:border-slate-700/80 space-y-2">
                        <div className="text-[10px] font-bold uppercase tracking-wider text-purple-600 dark:text-purple-300">
                            Flexible Casting (2024 Font of Magic)
                        </div>
                        <div className="flex flex-wrap items-center gap-1">
                            <span className="text-[10px] text-slate-500 mr-1">Create Slot:</span>
                            {slotCostTable.map((row) => (
                                <button
                                    key={`sp-to-slot-${row.lvl}`}
                                    type="button"
                                    disabled={remaining < row.sp}
                                    onClick={() => viewModel?.convertSorceryPoints("to_slot", row.lvl)}
                                    className="px-2 py-0.5 rounded text-[10px] font-mono border border-purple-500/40 bg-purple-500/10 hover:bg-purple-500/20 text-purple-700 dark:text-purple-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
                                    title={`Spend ${row.sp} SP (Bonus Action) to create a Level ${row.lvl} Spell Slot`}
                                >
                                    {row.sp} SP → Lvl {row.lvl}
                                </button>
                            ))}
                        </div>
                        {availableSlotLvls.length > 0 && (
                            <div className="flex flex-wrap items-center gap-1">
                                <span className="text-[10px] text-slate-500 mr-1">Burn Slot:</span>
                                {availableSlotLvls.map((lvl) => (
                                    <button
                                        key={`slot-to-sp-${lvl}`}
                                        type="button"
                                        disabled={remaining >= max}
                                        onClick={() => viewModel?.convertSorceryPoints("to_sp", lvl)}
                                        className="px-2 py-0.5 rounded text-[10px] font-mono border border-indigo-500/40 bg-indigo-500/10 hover:bg-indigo-500/20 text-indigo-700 dark:text-indigo-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
                                        title={`Convert 1 Level ${lvl} Spell Slot into +${lvl} Sorcery Points (capped at max ${max})`}
                                    >
                                        Lvl {lvl} → +{lvl} SP
                                    </button>
                                ))}
                            </div>
                        )}
                        {(state?.character?.classes || []).some(
                            (c: any) =>
                                String(c.classId).toLowerCase() === "sorcerer" &&
                                (c.level ?? 0) >= 6 &&
                                String(c.subclassId || "").toLowerCase().includes("clockwork")
                        ) && (
                            <div className="flex flex-wrap items-center gap-1 pt-1 border-t border-slate-200/60 dark:border-slate-700/60">
                                <span className="text-[10px] text-amber-600 dark:text-amber-300 font-semibold mr-1">
                                    Bastion of Law:
                                </span>
                                {[1, 2, 3, 4, 5].map((d) => (
                                    <button
                                        key={`bastion-${d}`}
                                        type="button"
                                        disabled={remaining < d}
                                        onClick={() => viewModel?.activateBastionOfLaw(d)}
                                        className="px-2 py-0.5 rounded text-[10px] font-mono border border-amber-500/40 bg-amber-500/10 hover:bg-amber-500/20 text-amber-700 dark:text-amber-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
                                        title={`Spend ${d} SP to create a ${d}d8 Bastion of Law damage-reduction ward`}
                                    >
                                        {d} SP ({d}d8)
                                    </button>
                                ))}
                            </div>
                        )}
                    </div>
                );
            })()}
        </div>
    );
}
