"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import { Zap } from "lucide-react";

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
                <span className="text-[10px] text-muted-foreground/80">Tap to compose · ⚡ Quick</span>
            </div>

            <div className="grid grid-cols-3 gap-2">
                {abilities.map(
                    (ability: { key: string; label: string; score: number; baseScore: number }) => {
                        const mod = Math.floor((ability.score - 10) / 2);
                        const modStr = mod >= 0 ? `+${mod}` : `${mod}`;
                        const isModified = ability.score !== ability.baseScore;

                        const openComposer = () =>
                            openRollComposer({
                                rollType: "ability_check",
                                targetId: ability.key,
                                label: `${ability.label} Ability Check`
                            });

                        return (
                            <div
                                key={ability.key}
                                role="button"
                                tabIndex={0}
                                onClick={openComposer}
                                onKeyDown={(e) => {
                                    if (e.key === "Enter" || e.key === " ") {
                                        e.preventDefault();
                                        openComposer();
                                    }
                                }}
                                title={`Tap to open ${ability.label} Check in Roll Composer (Physical / Digital)`}
                                className={cn(
                                    "group relative flex flex-col items-center justify-between rounded-xl border border-border bg-background/60 px-2 py-2.5 text-center transition-all select-none cursor-pointer",
                                    "hover:border-indigo-500/50 hover:bg-indigo-500/[0.04] active:scale-[0.98]"
                                )}
                            >
                                <button
                                    type="button"
                                    onClick={(e) => {
                                        e.stopPropagation();
                                        executeInstantRoll({
                                            rollType: "ability_check",
                                            targetId: ability.key,
                                            label: `${ability.label} Ability Check`
                                        });
                                    }}
                                    title={`Quick Auto-Roll ${ability.label} Check`}
                                    aria-label={`Quick Auto-Roll ${ability.label} Check`}
                                    className="absolute top-1 right-1 p-0.5 rounded text-amber-500/70 opacity-70 sm:opacity-0 group-hover:opacity-100 hover:text-amber-500 hover:bg-muted transition-all"
                                >
                                    <Zap className="w-3 h-3" />
                                </button>

                                <span className="text-[10px] font-display font-bold uppercase tracking-widest text-muted-foreground">
                                    {ability.label}
                                </span>

                                <span className="text-2xl font-display font-bold tabular-nums text-foreground leading-tight my-0.5 group-hover:text-amber-700 dark:group-hover:text-amber-400 transition-colors">
                                    {modStr}
                                </span>

                                <span
                                    className={cn(
                                        "text-[10px] font-mono tabular-nums px-2 py-0.5 rounded-full border",
                                        isModified
                                            ? "border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-300 font-semibold"
                                            : "border-border bg-muted/70 text-muted-foreground font-semibold"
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
