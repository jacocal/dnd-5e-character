"use client";

import React, { useEffect, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Check, ChevronDown, Dices, Pencil, RotateCcw, Sparkles } from "lucide-react";
import { cn } from "@/lib/utils";

export function useDivinerPortentState() {
    const { state } = useKmpCharacter();
    const character = state?.character;
    const classesList: any[] = character?.classes || [];
    const divinerCls = classesList.find(
        (c: any) =>
            String(c.classId).toLowerCase() === "wizard" &&
            (c.level ?? 0) >= 3 &&
            String(c.subclassId || "").toLowerCase().includes("diviner")
    );
    const maxDice = divinerCls ? ((divinerCls.level ?? 0) >= 14 ? 3 : 2) : 0;
    const availableDice: number[] = Array.isArray(character?.proficiencies?.portentDice)
        ? character.proficiencies.portentDice
        : [];
    const usedDice: number[] = Array.isArray(character?.proficiencies?.portentUsedDice)
        ? character.proficiencies.portentUsedDice
        : [];

    return {
        isDiviner: !!divinerCls,
        divinerLevel: divinerCls?.level ?? 0,
        maxDice,
        availableDice,
        usedDice
    };
}

function getDieToneClasses(val: number) {
    if (val === 20) {
        return "bg-emerald-500/15 border-emerald-500/50 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/25";
    }
    if (val === 1) {
        return "bg-rose-500/15 border-rose-500/50 text-rose-700 dark:text-rose-300 hover:bg-rose-500/25";
    }
    return "bg-violet-500/15 border-violet-500/45 text-violet-800 dark:text-violet-200 hover:bg-violet-500/25";
}

/**
 * Full interactive Portent Dice studio (used inside the Vitals Popover and expanded Resource Row).
 * Supports:
 * 1) Clicking any available die to mark it Used (e.g., for an ally or enemy roll at the table).
 * 2) Viewing checked/used dice and clicking any used die to Undo / Restore it.
 * 3) Manually entering physical d20 rolls after a Long Rest (2 dice, or 3 at Lv 14+).
 * 4) Rolling digital Portent dice in 1 click.
 */
export function KmpPortentEditorPanel({ onClose }: { onClose?: () => void }) {
    const { viewModel } = useKmpCharacter();
    const { isDiviner, maxDice, availableDice, usedDice } = useDivinerPortentState();

    const [draftInputs, setDraftInputs] = useState<string[]>(() =>
        Array.from({ length: Math.max(2, maxDice) }, (_, idx) =>
            availableDice[idx] != null ? String(availableDice[idx]) : ""
        )
    );

    const diceSignature = `${maxDice}|${availableDice.join(",")}|${usedDice.join(",")}`;
    useEffect(() => {
        const combined = [...availableDice, ...usedDice];
        setDraftInputs(
            Array.from({ length: Math.max(2, maxDice) }, (_, idx) =>
                combined[idx] != null ? String(combined[idx]) : ""
            )
        );
    }, [diceSignature]);

    if (!isDiviner) return null;

    const handleSavePhysical = () => {
        const parsed = draftInputs
            .map((v) => parseInt(v.trim(), 10))
            .filter((n) => !isNaN(n) && n >= 1 && n <= 20)
            .slice(0, maxDice);
        if (parsed.length === 0) return;
        viewModel?.setPortentDice(parsed);
        onClose?.();
    };

    const canSave = draftInputs.some((v) => {
        const n = parseInt(v.trim(), 10);
        return !isNaN(n) && n >= 1 && n <= 20;
    });

    return (
        <div className="space-y-3">
            <div className="flex items-center justify-between gap-2">
                <div>
                    <div className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <Sparkles className="w-3.5 h-3.5 text-violet-500" />
                        <span>Diviner Portent ({maxDice}d20)</span>
                    </div>
                    <p className="text-[11px] text-muted-foreground">
                        Tap a die to mark spent on an ally/enemy, or pick it in the Roll Composer.
                    </p>
                </div>
            </div>

            {/* Tactile Portent Die Pool (Available + Checked Used) */}
            <div className="space-y-2">
                {availableDice.length === 0 && usedDice.length === 0 ? (
                    <div className="text-xs text-muted-foreground italic py-2 px-3 rounded-lg border border-dashed border-border text-center">
                        No Portent dice recorded yet. Enter your physical d20 rolls below.
                    </div>
                ) : (
                    <div className="flex flex-wrap gap-2">
                        {availableDice.map((val, idx) => (
                            <button
                                key={`avail-${idx}-${val}`}
                                type="button"
                                onClick={() => viewModel?.usePortentDie(idx, "Marked spent at table")}
                                title={`Click to mark Portent die [${val}] as Used (e.g., on ally or enemy roll)`}
                                className={cn(
                                    "group relative flex flex-col items-center justify-center min-w-[60px] px-3 py-2 rounded-xl border transition-all cursor-pointer active:scale-95",
                                    getDieToneClasses(val)
                                )}
                            >
                                <span className="text-[9px] font-semibold uppercase tracking-wider opacity-75">
                                    Ready
                                </span>
                                <span className="text-xl font-black font-mono tabular-nums leading-tight">
                                    {val}
                                </span>
                                <span className="text-[9px] font-medium opacity-70 group-hover:opacity-100">
                                    Mark Used
                                </span>
                            </button>
                        ))}

                        {usedDice.map((val, idx) => (
                            <button
                                key={`used-${idx}-${val}`}
                                type="button"
                                onClick={() => viewModel?.restorePortentDie(idx)}
                                title={`Portent die [${val}] used — click to Undo / Restore`}
                                className="group flex flex-col items-center justify-center min-w-[60px] px-3 py-2 rounded-xl border border-dashed border-border bg-muted/50 text-muted-foreground hover:border-violet-500/50 hover:text-foreground transition-all cursor-pointer"
                            >
                                <span className="inline-flex items-center gap-0.5 text-[9px] font-semibold uppercase tracking-wider">
                                    <Check className="w-2.5 h-2.5" /> Used
                                </span>
                                <span className="text-xl font-bold font-mono tabular-nums leading-tight line-through opacity-75">
                                    {val}
                                </span>
                                <span className="inline-flex items-center gap-0.5 text-[9px] opacity-60 group-hover:opacity-100">
                                    <RotateCcw className="w-2.5 h-2.5" /> Undo
                                </span>
                            </button>
                        ))}
                    </div>
                )}
            </div>

            {/* Manual Physical Roll Entry + Digital Roll */}
            <div className="pt-2.5 border-t border-border/70 space-y-2">
                <div className="flex items-center justify-between">
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1">
                        <Pencil className="w-3 h-3" /> Set Physical d20 Rolls
                    </span>
                    <button
                        type="button"
                        onClick={() => viewModel?.rollPortentDice()}
                        className="inline-flex items-center gap-1 text-[11px] font-medium text-indigo-600 dark:text-indigo-400 hover:underline"
                        title="Roll fresh digital Portent dice"
                    >
                        <Dices className="w-3 h-3" /> Roll Digital
                    </button>
                </div>

                <div className="flex items-center gap-1.5">
                    {draftInputs.slice(0, maxDice).map((val, idx) => (
                        <Input
                            key={`portent-in-${idx}`}
                            type="number"
                            inputMode="numeric"
                            min={1}
                            max={20}
                            value={val}
                            onChange={(e) => {
                                const next = [...draftInputs];
                                next[idx] = e.target.value;
                                setDraftInputs(next);
                            }}
                            onKeyDown={(e) => {
                                if (e.key === "Enter") handleSavePhysical();
                            }}
                            placeholder={`d20 #${idx + 1}`}
                            aria-label={`Portent die ${idx + 1}`}
                            className="h-8 text-center font-mono tabular-nums font-bold text-sm"
                        />
                    ))}
                    <Button
                        type="button"
                        size="sm"
                        disabled={!canSave}
                        onClick={handleSavePhysical}
                        className="h-8 px-3 text-xs font-semibold bg-violet-600 hover:bg-violet-500 text-white shrink-0"
                    >
                        Save
                    </Button>
                </div>
            </div>
        </div>
    );
}

/**
 * Calm 1-line Portent Dice row shown at the top of Class Resources for Diviner Wizards.
 */
export function KmpPortentResourceRow() {
    const { viewModel } = useKmpCharacter();
    const { isDiviner, maxDice, availableDice, usedDice } = useDivinerPortentState();
    const [expanded, setExpanded] = useState(false);

    if (!isDiviner) return null;

    return (
        <div>
            <div className="flex items-center justify-between gap-2 px-3 py-2.5 hover:bg-muted/35 transition-colors flex-wrap sm:flex-nowrap">
                <div className="flex items-center gap-2 min-w-0">
                    <span className="w-6 h-6 rounded-lg flex items-center justify-center shrink-0 border bg-violet-500/15 border-violet-500/30 text-violet-600 dark:text-violet-400">
                        <Sparkles className="w-3.5 h-3.5" />
                    </span>
                    <div className="flex items-center gap-1.5 min-w-0">
                        <span className="text-sm font-semibold text-foreground truncate">
                            Portent Dice
                        </span>
                        <span className="text-[10px] font-mono uppercase px-1.5 py-0.2 rounded bg-muted text-muted-foreground shrink-0">
                            LR · {maxDice}d20
                        </span>
                    </div>
                </div>

                {/* Inline Tactile Dice + Set Rolls Toggle */}
                <div className="flex items-center gap-1.5 shrink-0 ml-auto flex-wrap">
                    {availableDice.map((val, idx) => (
                        <button
                            key={`res-avail-${idx}-${val}`}
                            type="button"
                            onClick={() => viewModel?.usePortentDie(idx, "Marked spent at table")}
                            title={`Portent ${val} — Click to mark Used`}
                            className={cn(
                                "h-7 min-w-[32px] px-2 rounded-lg border font-mono tabular-nums text-xs font-bold transition-all active:scale-95",
                                getDieToneClasses(val)
                            )}
                        >
                            {val}
                        </button>
                    ))}
                    {usedDice.map((val, idx) => (
                        <button
                            key={`res-used-${idx}-${val}`}
                            type="button"
                            onClick={() => viewModel?.restorePortentDie(idx)}
                            title={`Portent ${val} (Used) — Click to Undo`}
                            className="inline-flex items-center gap-0.5 h-7 px-2 rounded-lg border border-dashed border-border bg-muted/50 text-muted-foreground hover:text-foreground font-mono tabular-nums text-xs line-through transition-colors"
                        >
                            <Check className="w-3 h-3 no-underline shrink-0" />
                            {val}
                        </button>
                    ))}
                    {availableDice.length === 0 && usedDice.length === 0 && (
                        <span className="text-xs text-muted-foreground italic mr-1">Not set</span>
                    )}

                    <button
                        type="button"
                        onClick={() => setExpanded((prev) => !prev)}
                        className={cn(
                            "inline-flex items-center gap-1 h-7 px-2.5 rounded-md border text-[11px] font-medium transition-colors",
                            expanded
                                ? "bg-violet-500/10 border-violet-500/40 text-violet-700 dark:text-violet-300"
                                : "bg-background border-border text-muted-foreground hover:text-foreground hover:bg-muted"
                        )}
                        aria-expanded={expanded}
                    >
                        <span>Set Rolls</span>
                        <ChevronDown className={cn("w-3 h-3 transition-transform", expanded && "rotate-180")} />
                    </button>
                </div>
            </div>

            {expanded && (
                <div className="px-3.5 py-3 bg-muted/30 border-t border-border/50">
                    <KmpPortentEditorPanel />
                </div>
            )}
        </div>
    );
}
