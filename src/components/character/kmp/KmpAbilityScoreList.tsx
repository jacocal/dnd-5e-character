"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import { MoreHorizontal } from "lucide-react";

export function KmpAbilityScoreList() {
    const { state, executeInstantRoll, openRollComposer } = useKmpCharacter();
    const character = state?.character;
    const resolvedAbilityScores = state?.resolvedAbilityScores || [];

    if (!character) return null;

    const abilities =
        resolvedAbilityScores.length > 0
            ? resolvedAbilityScores.map((ab: any) => ({
                  key: ab.ability,
                  label: ab.ability.toUpperCase(),
                  score: ab.effectiveValue,
                  baseScore: ab.baseValue ?? ab.effectiveValue
              }))
            : [
                  { key: "str", label: "STR", score: character.str, baseScore: character.str },
                  { key: "dex", label: "DEX", score: character.dex, baseScore: character.dex },
                  { key: "con", label: "CON", score: character.con, baseScore: character.con },
                  { key: "int", label: "INT", score: character.int, baseScore: character.int },
                  { key: "wis", label: "WIS", score: character.wis, baseScore: character.wis },
                  { key: "cha", label: "CHA", score: character.cha, baseScore: character.cha }
              ];

    return (
        <div className="space-y-2">
            <div className="flex items-center justify-between">
                <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                    Abilities
                </h3>
                <span className="text-[10px] text-muted-foreground/80">Tap to roll</span>
            </div>

            <div className="grid grid-cols-3 gap-2">
                {abilities.map(
                    (ability: { key: string; label: string; score: number; baseScore: number }) => {
                        const mod = Math.floor((ability.score - 10) / 2);
                        const modStr = mod >= 0 ? `+${mod}` : `${mod}`;
                        const isModified = ability.score !== ability.baseScore;

                        return (
                            <div
                                key={ability.key}
                                role="button"
                                tabIndex={0}
                                onClick={() =>
                                    executeInstantRoll({
                                        rollType: "ability_check",
                                        targetId: ability.key,
                                        label: `${ability.label} Ability Check`
                                    })
                                }
                                onKeyDown={(e) => {
                                    if (e.key === "Enter" || e.key === " ") {
                                        e.preventDefault();
                                        executeInstantRoll({
                                            rollType: "ability_check",
                                            targetId: ability.key,
                                            label: `${ability.label} Ability Check`
                                        });
                                    }
                                }}
                                title={`Tap to roll ${ability.label} Check`}
                                className={cn(
                                    "group relative flex flex-col items-center justify-between rounded-xl border border-border bg-background/60 px-2 py-2.5 text-center transition-all select-none cursor-pointer",
                                    "hover:border-indigo-500/50 hover:bg-indigo-500/[0.04] active:scale-[0.98]"
                                )}
                            >
                                <button
                                    type="button"
                                    onClick={(e) => {
                                        e.stopPropagation();
                                        openRollComposer({
                                            rollType: "ability_check",
                                            targetId: ability.key,
                                            label: `${ability.label} Ability Check`
                                        });
                                    }}
                                    title={`Configure ${ability.label} Check in Roll Composer`}
                                    aria-label={`Configure ${ability.label} Check`}
                                    className="absolute top-1 right-1 p-0.5 rounded text-muted-foreground/50 opacity-70 sm:opacity-0 group-hover:opacity-100 hover:text-foreground hover:bg-muted transition-all"
                                >
                                    <MoreHorizontal className="w-3.5 h-3.5" />
                                </button>

                                <span className="text-[10px] font-semibold uppercase tracking-widest text-muted-foreground">
                                    {ability.label}
                                </span>

                                <span className="text-xl font-bold font-mono tabular-nums text-foreground leading-tight my-0.5 group-hover:text-indigo-600 dark:group-hover:text-indigo-400 transition-colors">
                                    {modStr}
                                </span>

                                <span
                                    className={cn(
                                        "text-[10px] font-mono tabular-nums px-1.5 py-0.2 rounded-full border",
                                        isModified
                                            ? "border-indigo-500/30 bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 font-semibold"
                                            : "border-border/80 bg-muted/60 text-muted-foreground font-medium"
                                    )}
                                    title={
                                        isModified
                                            ? `Modified from base ${ability.baseScore}`
                                            : `Score: ${ability.score}`
                                    }
                                >
                                    {ability.score}
                                </span>
                            </div>
                        );
                    }
                )}
            </div>
        </div>
    );
}
