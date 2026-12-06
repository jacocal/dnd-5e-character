"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";

export function KmpSpellSlotsTracker() {
    const { viewModel, state } = useKmpCharacter();
    const character = state?.character;
    const resolvedSlots = state?.resolvedSpellSlots;

    if (!character || !resolvedSlots) return null;

    const maxSpellSlots = resolvedSlots.slots || {};
    const pactSlotsCount = resolvedSlots.pactSlots ?? 0;
    const pactSlotLevel = resolvedSlots.pactSlotLevel ?? 0;
    const usedPactSlots = character.usedPactSlots ?? 0;

    const slotLevels = Object.keys(maxSpellSlots)
        .map(Number)
        .filter((lvl) => lvl > 0 && ((maxSpellSlots as any)[lvl] || 0) > 0)
        .sort((a, b) => a - b);

    const hasSpellSlots = slotLevels.length > 0;
    const hasPactSlots = pactSlotsCount > 0;
    const freeCastSlots = (state?.spellGrantSlots || []).filter(
        (g: any) => g.grantsFreeCastPerLongRest && g.selectedSpellId
    );
    const hasFreeCasts = freeCastSlots.length > 0;

    if (!hasSpellSlots && !hasPactSlots && !hasFreeCasts) return null;

    return (
        <div className="rounded-xl bg-muted/40 border border-border px-3 py-2.5 space-y-2.5">
            {/* Standard Spell Slots (Long Rest) */}
            {hasSpellSlots && (
                <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground">
                        Slots · LR
                    </span>
                    <div className="flex flex-wrap items-center gap-3">
                        {slotLevels.map((lvl) => {
                            const total = (maxSpellSlots as any)[lvl.toString()] || 0;
                            const used = character.usedSpellSlots?.get
                                ? character.usedSpellSlots.get(lvl)
                                : (character.usedSpellSlots?.slots as any)?.[lvl.toString()] || 0;
                            const remaining = Math.max(0, total - used);

                            return (
                                <div
                                    key={lvl}
                                    className="inline-flex items-center gap-1.5 px-2 py-1 rounded-lg bg-background/80 border border-border/80"
                                >
                                    <span className="text-[10px] font-mono font-bold text-muted-foreground">
                                        L{lvl}
                                    </span>
                                    <div className="flex items-center gap-1">
                                        {Array.from({ length: total }).map((_, i) => {
                                            const isAvailable = i < remaining;
                                            return (
                                                <button
                                                    key={i}
                                                    type="button"
                                                    onClick={() => {
                                                        if (isAvailable) viewModel?.consumeSpellSlot(lvl);
                                                        else viewModel?.restoreSpellSlot(lvl);
                                                    }}
                                                    title={
                                                        isAvailable
                                                            ? `Spend Level ${lvl} slot`
                                                            : `Restore Level ${lvl} slot`
                                                    }
                                                    aria-label={`Level ${lvl} slot ${i + 1}: ${isAvailable ? "available" : "used"}`}
                                                    className={cn(
                                                        "w-3 h-3 rounded-full border transition-all",
                                                        isAvailable
                                                            ? "bg-indigo-600 border-indigo-500 hover:bg-indigo-500 hover:scale-110"
                                                            : "bg-transparent border-muted-foreground/35 hover:border-indigo-400"
                                                    )}
                                                />
                                            );
                                        })}
                                    </div>
                                    <span className="text-[10px] font-mono tabular-nums font-semibold text-foreground/80 ml-0.5">
                                        {remaining}/{total}
                                    </span>
                                </div>
                            );
                        })}
                    </div>
                </div>
            )}

            {/* Pact Magic Slots (Short Rest) */}
            {hasPactSlots && (
                <div
                    className={cn(
                        "flex flex-wrap items-center gap-3",
                        hasSpellSlots && "pt-2 border-t border-border/60"
                    )}
                >
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-purple-600 dark:text-purple-400">
                        Pact · SR
                    </span>
                    <div className="inline-flex items-center gap-2 px-2 py-1 rounded-lg bg-purple-500/10 border border-purple-500/25">
                        <span className="text-[10px] font-mono font-bold text-purple-700 dark:text-purple-300">
                            L{pactSlotLevel}
                        </span>
                        <div className="flex items-center gap-1">
                            {Array.from({ length: pactSlotsCount }).map((_, i) => {
                                const remainingPact = Math.max(0, pactSlotsCount - usedPactSlots);
                                const isAvailable = i < remainingPact;
                                return (
                                    <button
                                        key={i}
                                        type="button"
                                        onClick={() => {
                                            if (isAvailable) viewModel?.consumePactSlot();
                                            else viewModel?.restorePactSlot();
                                        }}
                                        title={isAvailable ? "Spend Pact Slot" : "Restore Pact Slot"}
                                        aria-label={`Pact slot ${i + 1}: ${isAvailable ? "available" : "used"}`}
                                        className={cn(
                                            "w-3 h-3 rounded-full border transition-all",
                                            isAvailable
                                                ? "bg-purple-600 border-purple-500 hover:bg-purple-500 hover:scale-110"
                                                : "bg-transparent border-purple-400/45 hover:border-purple-400"
                                        )}
                                    />
                                );
                            })}
                        </div>
                        <span className="text-[10px] font-mono tabular-nums font-semibold text-purple-700 dark:text-purple-300">
                            {Math.max(0, pactSlotsCount - usedPactSlots)}/{pactSlotsCount}
                        </span>
                    </div>
                </div>
            )}

            {/* 1/Long Rest Free Cast Grants */}
            {hasFreeCasts && (
                <div
                    className={cn(
                        "flex flex-wrap items-center gap-1.5",
                        (hasSpellSlots || hasPactSlots) && "pt-2 border-t border-border/60"
                    )}
                >
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-emerald-600 dark:text-emerald-400 mr-1">
                        Free (1/LR)
                    </span>
                    {freeCastSlots.map((slot: any) => (
                        <span
                            key={slot.slotId}
                            title={slot.sourceName}
                            className={cn(
                                "inline-flex items-center gap-1 text-[11px] px-2 py-0.5 rounded-full border font-medium",
                                slot.freeCastUsed
                                    ? "bg-muted/60 border-border text-muted-foreground line-through"
                                    : "bg-emerald-500/10 border-emerald-500/30 text-emerald-700 dark:text-emerald-300"
                            )}
                        >
                            <span
                                className={cn(
                                    "w-1.5 h-1.5 rounded-full",
                                    slot.freeCastUsed ? "bg-muted-foreground/50" : "bg-emerald-500"
                                )}
                            />
                            {slot.selectedSpellName || slot.selectedSpellId}
                        </span>
                    ))}
                </div>
            )}
        </div>
    );
}
