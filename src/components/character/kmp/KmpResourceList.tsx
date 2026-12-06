"use client";

import React, { useEffect, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { ChevronDown, Minus, MoreHorizontal, Plus, RotateCcw, Zap } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { cn } from "@/lib/utils";
import { KmpPortentResourceRow, useDivinerPortentState } from "./KmpPortentControls";

export function KmpResourceList() {
    const { state, viewModel } = useKmpCharacter();
    const { resolvedResources } = state || {};
    const { isDiviner } = useDivinerPortentState();

    if ((!resolvedResources || resolvedResources.length === 0) && !isDiviner) {
        return (
            <div className="text-center py-5 text-muted-foreground text-xs italic rounded-xl border border-dashed border-border">
                No trackable class, species, or feat resources.
            </div>
        );
    }

    return (
        <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden bg-background/60">
            <KmpPortentResourceRow />
            {(resolvedResources || []).map((res: any) => (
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
    const resourceId = res.resource.id;
    const rechargeRaw = String(res.resource.rechargeOn || "Long");
    const rechargeShort = rechargeRaw.toLowerCase().includes("short") ? "SR" : "LR";

    const [localRemaining, setLocalRemaining] = useState<string>(String(remaining));
    const [adjustOpen, setAdjustOpen] = useState(false);
    const [expanded, setExpanded] = useState(false);

    useEffect(() => {
        setLocalRemaining(String(remaining));
    }, [remaining]);

    const setRemainingExact = (nextRemRaw: number) => {
        const clampedRem = Math.max(0, Math.min(max, nextRemRaw));
        setLocalRemaining(String(clampedRem));
        const nextUsed = max - clampedRem;
        if (nextUsed !== currentUsed) {
            viewModel?.updateResource(resourceId, nextUsed);
        }
    };

    const commitDirectRemaining = () => {
        const parsed = parseInt(localRemaining, 10);
        if (isNaN(parsed)) {
            setLocalRemaining(String(remaining));
            return;
        }
        setRemainingExact(parsed);
    };

    const handlePipClick = (pipIndex: number) => {
        // pipIndex is 0..max-1. Clicking the last filled pip decrements by 1; clicking any other sets remaining to pipIndex + 1
        const targetRem = pipIndex + 1 === remaining ? pipIndex : pipIndex + 1;
        setRemainingExact(targetRem);
    };

    const classesList: any[] = state?.character?.classes || [];
    const sorcLvl =
        classesList.find((c: any) => String(c.classId).toLowerCase() === "sorcerer")?.level || 0;
    const hasFlexibleCasting = resourceId === "sorcery-points" && sorcLvl >= 2;
    const isClockwork6Plus =
        hasFlexibleCasting &&
        classesList.some(
            (c: any) =>
                String(c.classId).toLowerCase() === "sorcerer" &&
                (c.level ?? 0) >= 6 &&
                String(c.subclassId || "").toLowerCase().includes("clockwork")
        );
    const isElementsMonk3Plus =
        resourceId === "ki-points" &&
        classesList.some(
            (c: any) =>
                String(c.classId).toLowerCase() === "monk" &&
                (c.level ?? 0) >= 3 &&
                String(c.subclassId || "").toLowerCase().includes("elements")
        );
    const isGlamourBard3Plus =
        resourceId === "bardic-inspiration" &&
        classesList.some(
            (c: any) =>
                String(c.classId).toLowerCase() === "bard" &&
                (c.level ?? 0) >= 3 &&
                String(c.subclassId || "").toLowerCase().includes("glamour")
        );

    const hasSubActions =
        hasFlexibleCasting ||
        resourceId === "ki-points" ||
        isGlamourBard3Plus ||
        (resourceId === "healing-light" && remaining >= 2) ||
        (resourceId === "warrior-of-the-gods" && remaining >= 2) ||
        (resourceId === "boon-recovery-pool" && remaining >= 2);

    const subActionsLabel = hasFlexibleCasting
        ? "Font of Magic"
        : resourceId === "ki-points"
          ? "Focus"
          : isGlamourBard3Plus
            ? "Mantle"
            : "More";

    const useLabel =
        resourceId === "lay-on-hands"
            ? "+5 HP"
            : resourceId === "healing-light"
              ? "1d6 Heal"
              : resourceId === "warrior-of-the-gods"
                ? "1d12 Heal"
                : resourceId === "boon-recovery-pool"
                  ? "1d10 Heal"
                  : resourceId === "chef-treats"
                    ? "+PB Temp"
                    : resourceId === "inspiring-leader-bolster"
                      ? "+Temp HP"
                      : "Use";

    const usePips = max <= 8;

    return (
        <div className="transition-colors">
            {/* Calm 1-Line Resource Row */}
            <div className="flex items-center justify-between gap-2 px-3 py-2.5 hover:bg-muted/35 transition-colors">
                {/* Left: Icon + Name + Recharge Tag */}
                <div className="flex items-center gap-2 min-w-0 flex-1">
                    <span
                        className={cn(
                            "w-6 h-6 rounded-lg flex items-center justify-center shrink-0 border",
                            remaining > 0
                                ? "bg-indigo-500/10 border-indigo-500/25 text-indigo-600 dark:text-indigo-400"
                                : "bg-muted border-border text-muted-foreground/50"
                        )}
                    >
                        <Zap className="w-3.5 h-3.5" />
                    </span>
                    <div className="flex items-center gap-1.5 min-w-0">
                        <span
                            className={cn(
                                "text-sm font-semibold truncate",
                                remaining === 0 ? "text-muted-foreground" : "text-foreground"
                            )}
                        >
                            {res.resource.name}
                        </span>
                        <span
                            className="text-[10px] font-mono uppercase px-1.5 py-0.2 rounded bg-muted text-muted-foreground shrink-0"
                            title={`Recharges on ${rechargeRaw} Rest`}
                        >
                            {rechargeShort}
                        </span>
                    </div>
                </div>

                {/* Right: Clickable Pips or Counter + Sub-Action Drawer + Use + ⋯ Adjust */}
                <div className="flex items-center gap-2 shrink-0">
                    {usePips ? (
                        <div
                            className="hidden sm:flex items-center gap-1"
                            title={`${remaining} / ${max} remaining (click pip to set)`}
                        >
                            {Array.from({ length: max }).map((_, idx) => {
                                const filled = idx < remaining;
                                return (
                                    <button
                                        key={idx}
                                        type="button"
                                        onClick={() => handlePipClick(idx)}
                                        aria-label={`Set ${res.resource.name} to ${idx + 1 === remaining ? idx : idx + 1}`}
                                        className={cn(
                                            "w-2.5 h-2.5 rounded-full border transition-all",
                                            filled
                                                ? "bg-indigo-600 border-indigo-500 hover:bg-indigo-500"
                                                : "bg-transparent border-muted-foreground/35 hover:border-indigo-400"
                                        )}
                                    />
                                );
                            })}
                        </div>
                    ) : null}

                    {/* Compact Counter (always shown on mobile, or when max > 8 on desktop) */}
                    <span
                        className={cn(
                            "text-xs font-mono tabular-nums font-bold px-1.5 py-0.5 rounded bg-muted/70 border border-border/70",
                            usePips && "sm:hidden",
                            remaining === 0 ? "text-muted-foreground" : "text-foreground"
                        )}
                    >
                        {remaining}/{max}
                    </span>

                    {/* Sub-Actions Toggle Pill (Font of Magic, Focus, Mantle, Multi-die Heal) */}
                    {hasSubActions && (
                        <button
                            type="button"
                            onClick={() => setExpanded((prev) => !prev)}
                            className={cn(
                                "inline-flex items-center gap-1 h-7 px-2 rounded-md border text-[11px] font-medium transition-colors",
                                expanded
                                    ? "bg-indigo-500/10 border-indigo-500/40 text-indigo-700 dark:text-indigo-300"
                                    : "bg-background border-border text-muted-foreground hover:text-foreground hover:bg-muted"
                            )}
                            aria-expanded={expanded}
                        >
                            <span>{subActionsLabel}</span>
                            <ChevronDown
                                className={cn("w-3 h-3 transition-transform", expanded && "rotate-180")}
                            />
                        </button>
                    )}

                    {/* Primary Use Button */}
                    <Button
                        size="sm"
                        variant={remaining > 0 ? "default" : "outline"}
                        className={cn(
                            "h-7 px-2.5 text-xs font-semibold",
                            remaining > 0 && "bg-indigo-600 hover:bg-indigo-500 text-white"
                        )}
                        onClick={() => viewModel?.useResource(resourceId)}
                        disabled={remaining <= 0}
                        title="Use Resource & Trigger Automated Class Mechanics"
                    >
                        {useLabel}
                    </Button>

                    {/* Fine-Tune Adjustment Popover (⋯) */}
                    <Popover open={adjustOpen} onOpenChange={setAdjustOpen}>
                        <PopoverTrigger asChild>
                            <button
                                type="button"
                                title={`Adjust ${res.resource.name} count`}
                                aria-label={`Adjust ${res.resource.name}`}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
                            >
                                <MoreHorizontal className="w-3.5 h-3.5" />
                            </button>
                        </PopoverTrigger>
                        <PopoverContent align="end" className="w-56 p-3 space-y-2.5">
                            <div className="flex items-center justify-between">
                                <span className="text-xs font-semibold text-foreground truncate">
                                    {res.resource.name}
                                </span>
                                <span className="text-[10px] font-mono text-muted-foreground">
                                    Max {max}
                                </span>
                            </div>

                            <div className="flex items-center gap-1.5">
                                <Button
                                    type="button"
                                    variant="outline"
                                    size="icon"
                                    className="h-8 w-8 shrink-0"
                                    onClick={() => setRemainingExact(remaining - 1)}
                                    disabled={remaining <= 0}
                                    title="Spend 1 without triggering automation"
                                >
                                    <Minus className="w-3.5 h-3.5" />
                                </Button>
                                <Input
                                    type="number"
                                    min={0}
                                    max={max}
                                    value={localRemaining}
                                    onChange={(e) => setLocalRemaining(e.target.value)}
                                    onBlur={commitDirectRemaining}
                                    onKeyDown={(e) => {
                                        if (e.key === "Enter") {
                                            commitDirectRemaining();
                                            setAdjustOpen(false);
                                        }
                                    }}
                                    className="h-8 text-center font-mono tabular-nums text-sm font-bold"
                                />
                                <Button
                                    type="button"
                                    variant="outline"
                                    size="icon"
                                    className="h-8 w-8 shrink-0"
                                    onClick={() => setRemainingExact(remaining + 1)}
                                    disabled={currentUsed <= 0}
                                    title="Restore 1 charge"
                                >
                                    <Plus className="w-3.5 h-3.5" />
                                </Button>
                            </div>

                            {currentUsed > 0 && (
                                <Button
                                    type="button"
                                    variant="ghost"
                                    size="sm"
                                    className="w-full h-7 text-xs gap-1.5 text-muted-foreground hover:text-foreground"
                                    onClick={() => {
                                        setRemainingExact(max);
                                        setAdjustOpen(false);
                                    }}
                                >
                                    <RotateCcw className="w-3 h-3" /> Restore to Full ({max})
                                </Button>
                            )}
                        </PopoverContent>
                    </Popover>
                </div>
            </div>

            {/* Expandable Specialized Class/Subclass Controls */}
            {expanded && hasSubActions && (
                <div className="px-3.5 py-2.5 bg-muted/30 border-t border-border/50 space-y-2">
                    {/* Multi-die healing pools */}
                    {resourceId === "healing-light" && remaining >= 2 && (
                        <div className="flex flex-wrap items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                onClick={() => viewModel?.useResource(resourceId, 2)}
                            >
                                Spend 2 Dice (2d6 Heal)
                            </Button>
                        </div>
                    )}

                    {resourceId === "warrior-of-the-gods" && remaining >= 2 && (
                        <div className="flex flex-wrap items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                onClick={() => viewModel?.useResource(resourceId, 2)}
                            >
                                Spend 2 Dice (2d12 Heal)
                            </Button>
                        </div>
                    )}

                    {resourceId === "boon-recovery-pool" && remaining >= 2 && (
                        <div className="flex flex-wrap items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                onClick={() => viewModel?.useResource(resourceId, 2)}
                            >
                                Heal (2d10)
                            </Button>
                            {remaining >= 5 && (
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 text-xs border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                    onClick={() => viewModel?.useResource(resourceId, 5)}
                                >
                                    Heal (5d10)
                                </Button>
                            )}
                        </div>
                    )}

                    {/* Monk Focus Actions */}
                    {resourceId === "ki-points" && (
                        <div className="flex flex-wrap items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                disabled={remaining < 1}
                                className="h-7 text-xs border-sky-500/40 text-sky-700 dark:text-sky-300 hover:bg-sky-500/10"
                                onClick={() => viewModel?.useFocusAction("patient-defense")}
                                title="Patient Defense (1 Focus): Disengage + Dodge (+2 MA Die Temp HP at Lv 10+)"
                            >
                                Patient Defense (1)
                            </Button>
                            <Button
                                size="sm"
                                variant="outline"
                                disabled={remaining < 1}
                                className="h-7 text-xs border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                onClick={() => viewModel?.useFocusAction("step-of-the-wind")}
                                title="Step of the Wind (1 Focus): Disengage + Dash + 2× Jump Distance"
                            >
                                Step of Wind (1)
                            </Button>
                            {isElementsMonk3Plus && (
                                <Button
                                    size="sm"
                                    variant="outline"
                                    disabled={remaining < 1}
                                    className="h-7 text-xs border-amber-500/40 text-amber-700 dark:text-amber-300 hover:bg-amber-500/10"
                                    onClick={() => viewModel?.useFocusAction("elemental-attunement")}
                                    title="Elemental Attunement (1 Focus): 15 ft. Unarmed Reach + Elemental Damage + 10-ft. Push/Pull"
                                >
                                    Elemental Attune (1)
                                </Button>
                            )}
                        </div>
                    )}

                    {/* College of Glamour Bard Mantle of Inspiration */}
                    {isGlamourBard3Plus && (
                        <div className="flex flex-wrap items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                disabled={remaining < 1}
                                className="h-7 text-xs border-pink-500/40 text-pink-700 dark:text-pink-300 hover:bg-pink-500/10"
                                onClick={() => viewModel?.useMantleOfInspiration()}
                                title="Mantle of Inspiration (1 Bardic Inspiration): Roll 2× Bardic Die Temp HP & free Reaction movement"
                            >
                                Mantle of Inspiration (Temp HP)
                            </Button>
                        </div>
                    )}

                    {/* Sorcerer 2024 Flexible Casting & Clockwork Bastion of Law */}
                    {hasFlexibleCasting &&
                        (() => {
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
                                <div className="space-y-2">
                                    <div className="flex flex-wrap items-center gap-1">
                                        <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-1">
                                            Create Slot:
                                        </span>
                                        {slotCostTable.map((row) => (
                                            <button
                                                key={`sp-to-slot-${row.lvl}`}
                                                type="button"
                                                disabled={remaining < row.sp}
                                                onClick={() => viewModel?.convertSorceryPoints("to_slot", row.lvl)}
                                                className="px-2 py-0.5 rounded-md text-[11px] font-mono tabular-nums border border-purple-500/35 bg-purple-500/10 hover:bg-purple-500/20 text-purple-700 dark:text-purple-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
                                                title={`Spend ${row.sp} SP (Bonus Action) to create a Level ${row.lvl} Spell Slot`}
                                            >
                                                {row.sp} SP → L{row.lvl}
                                            </button>
                                        ))}
                                    </div>

                                    {availableSlotLvls.length > 0 && (
                                        <div className="flex flex-wrap items-center gap-1">
                                            <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-1">
                                                Burn Slot:
                                            </span>
                                            {availableSlotLvls.map((lvl) => (
                                                <button
                                                    key={`slot-to-sp-${lvl}`}
                                                    type="button"
                                                    disabled={remaining >= max}
                                                    onClick={() => viewModel?.convertSorceryPoints("to_sp", lvl)}
                                                    className="px-2 py-0.5 rounded-md text-[11px] font-mono tabular-nums border border-indigo-500/35 bg-indigo-500/10 hover:bg-indigo-500/20 text-indigo-700 dark:text-indigo-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
                                                    title={`Convert 1 Level ${lvl} Spell Slot into +${lvl} Sorcery Points (capped at max ${max})`}
                                                >
                                                    L{lvl} → +{lvl} SP
                                                </button>
                                            ))}
                                        </div>
                                    )}

                                    {isClockwork6Plus && (
                                        <div className="flex flex-wrap items-center gap-1 pt-1.5 border-t border-border/50">
                                            <span className="text-[10px] font-semibold uppercase tracking-wider text-amber-600 dark:text-amber-400 mr-1">
                                                Bastion of Law:
                                            </span>
                                            {[1, 2, 3, 4, 5].map((d) => (
                                                <button
                                                    key={`bastion-${d}`}
                                                    type="button"
                                                    disabled={remaining < d}
                                                    onClick={() => viewModel?.activateBastionOfLaw(d)}
                                                    className="px-2 py-0.5 rounded-md text-[11px] font-mono tabular-nums border border-amber-500/35 bg-amber-500/10 hover:bg-amber-500/20 text-amber-700 dark:text-amber-200 disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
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
            )}
        </div>
    );
}
