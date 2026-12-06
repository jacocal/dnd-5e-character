"use client";

import React, { useState } from "react";
import { cn } from "@/lib/utils";
import { Check, MoreHorizontal, Pencil, Search, X } from "lucide-react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { Input } from "@/components/ui/input";

interface ResolvedSkill {
    name: string;
    key: string;
    ability: string;
    total: number;
    isProficient: boolean;
    isExpertise: boolean;
    hasBonus: boolean;
    passive: number;
    advantageState?: string;
}

type SkillFilter = "all" | "proficient" | "physical" | "mental";

export function KmpSkillsPanel({ className }: { className?: string }) {
    const { viewModel, state, openRollComposer, executeInstantRoll, editMode } = useKmpCharacter();
    const [filter, setFilter] = useState<SkillFilter>("all");
    const [query, setQuery] = useState("");
    const skills = (state?.resolvedSkills || []) as ResolvedSkill[];

    const handleToggleSkill = (skill: ResolvedSkill) => {
        if (!viewModel || !state?.character) return;

        let nextState = "proficient";
        if (skill.isExpertise) {
            nextState = "none";
        } else if (skill.isProficient) {
            nextState = "expertise";
        }

        viewModel.updateCharacterSkill(skill.name, nextState);
    };

    const handleInstantRoll = (skill: ResolvedSkill) => {
        executeInstantRoll({
            rollType: "skill",
            targetId: skill.key,
            advantageMode: (skill.advantageState as any) || "NORMAL",
            label: `${skill.name} (${skill.ability.toUpperCase()}) Check`
        });
    };

    const handleOpenComposer = (e: React.MouseEvent, skill: ResolvedSkill) => {
        e.stopPropagation();
        openRollComposer({
            rollType: "skill",
            targetId: skill.key,
            advantageMode: (skill.advantageState as any) || "NORMAL",
            label: `${skill.name} (${skill.ability.toUpperCase()}) Check`
        });
    };

    if (!state?.character || skills.length === 0) {
        return <div className="text-sm text-muted-foreground p-4">Loading Skills...</div>;
    }

    const q = query.trim().toLowerCase();
    const filteredSkills = skills.filter((s) => {
        if (q && !s.name.toLowerCase().includes(q) && !s.ability.toLowerCase().includes(q)) {
            return false;
        }
        if (filter === "proficient") return s.isProficient || s.isExpertise;
        if (filter === "physical") return s.ability === "str" || s.ability === "dex";
        if (filter === "mental") return s.ability === "int" || s.ability === "wis" || s.ability === "cha";
        return true;
    });

    const profCount = skills.filter((s) => s.isProficient || s.isExpertise).length;

    return (
        <div className={cn("space-y-2.5", className)}>
            <div className="flex items-center justify-between gap-2">
                <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                    Skills
                </h3>
                {editMode ? (
                    <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-amber-600 dark:text-amber-400">
                        <Pencil className="w-2.5 h-2.5" /> Tap to cycle prof
                    </span>
                ) : (
                    <span className="text-[10px] text-muted-foreground/80">Tap to roll</span>
                )}
            </div>

            {/* Compact Search + Filter Pills */}
            <div className="space-y-1.5">
                <div className="relative">
                    <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <Input
                        type="text"
                        value={query}
                        onChange={(e) => setQuery(e.target.value)}
                        placeholder="Filter skills..."
                        className="h-8 pl-8 pr-7 text-xs bg-background/60"
                    />
                    {query && (
                        <button
                            type="button"
                            onClick={() => setQuery("")}
                            aria-label="Clear skill filter"
                            className="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                        >
                            <X className="w-3.5 h-3.5" />
                        </button>
                    )}
                </div>

                <div className="flex gap-1 bg-muted/60 p-0.5 rounded-lg border border-border/60">
                    {(
                        [
                            { id: "all", label: `All` },
                            { id: "proficient", label: `★ Prof (${profCount})` },
                            { id: "physical", label: "STR/DEX" },
                            { id: "mental", label: "INT/WIS/CHA" }
                        ] as Array<{ id: SkillFilter; label: string }>
                    ).map((tab) => (
                        <button
                            key={tab.id}
                            type="button"
                            onClick={() => setFilter(tab.id)}
                            className={cn(
                                "flex-1 py-1 px-1.5 rounded-md text-[10px] font-semibold transition-all whitespace-nowrap",
                                filter === tab.id
                                    ? "bg-background text-foreground shadow-xs"
                                    : "text-muted-foreground hover:text-foreground"
                            )}
                        >
                            {tab.label}
                        </button>
                    ))}
                </div>
            </div>

            {/* Calm 1-Line Skill Rows */}
            <div className="divide-y divide-border/60 rounded-xl border border-border bg-background/60 overflow-hidden">
                {filteredSkills.length === 0 ? (
                    <div className="px-3 py-4 text-center text-xs text-muted-foreground">
                        No skills match "{query}"
                    </div>
                ) : (
                    filteredSkills.map((skill) => {
                        const { name, total, isProficient, isExpertise, hasBonus, ability, passive, advantageState } =
                            skill;
                        const abilityLabel = ability.toUpperCase();
                        const modStr = total >= 0 ? `+${total}` : `${total}`;

                        const handleRowClick = () => {
                            if (editMode) {
                                handleToggleSkill(skill);
                            } else {
                                handleInstantRoll(skill);
                            }
                        };

                        return (
                            <div
                                key={name}
                                role="button"
                                tabIndex={0}
                                onClick={handleRowClick}
                                onKeyDown={(e) => {
                                    if (e.key === "Enter" || e.key === " ") {
                                        e.preventDefault();
                                        handleRowClick();
                                    }
                                }}
                                title={
                                    editMode
                                        ? `Click to cycle ${name} Proficiency (None → Proficient → Expertise)`
                                        : `Tap to roll ${name} (${abilityLabel}) Check · Passive ${passive}`
                                }
                                className={cn(
                                    "group flex items-center justify-between gap-2 px-2.5 py-2 cursor-pointer transition-colors select-none",
                                    editMode
                                        ? "hover:bg-amber-500/10"
                                        : "hover:bg-indigo-500/[0.05] active:bg-indigo-500/10",
                                    (isProficient || isExpertise) && "bg-muted/25"
                                )}
                            >
                                <div className="flex items-center gap-2 min-w-0 flex-1">
                                    {/* Proficiency Indicator */}
                                    <div className="w-4 flex items-center justify-center shrink-0">
                                        {isExpertise ? (
                                            <span
                                                className="inline-flex items-center justify-center w-4 h-4 rounded-full bg-purple-600 text-white text-[9px] font-black"
                                                title="Expertise (2× Proficiency)"
                                            >
                                                2×
                                            </span>
                                        ) : isProficient ? (
                                            <span
                                                className="inline-flex items-center justify-center w-3.5 h-3.5 rounded-full bg-indigo-600 text-white"
                                                title="Proficient"
                                            >
                                                <Check className="w-2.5 h-2.5" strokeWidth={3.5} />
                                            </span>
                                        ) : (
                                            <span
                                                className={cn(
                                                    "w-2 h-2 rounded-full border transition-colors",
                                                    editMode
                                                        ? "border-amber-500/70"
                                                        : "border-muted-foreground/35 group-hover:border-muted-foreground"
                                                )}
                                            />
                                        )}
                                    </div>

                                    {/* Name + Ability + Subtle Badges */}
                                    <div className="flex items-center gap-1.5 min-w-0 flex-1">
                                        <span
                                            className={cn(
                                                "text-[13px] truncate",
                                                isProficient || isExpertise
                                                    ? "font-semibold text-foreground"
                                                    : "font-normal text-muted-foreground group-hover:text-foreground"
                                            )}
                                        >
                                            {name}
                                        </span>
                                        <span className="text-[10px] font-medium uppercase text-muted-foreground/70 shrink-0">
                                            {abilityLabel}
                                        </span>
                                        {hasBonus && (
                                            <span
                                                className="w-1.5 h-1.5 rounded-full bg-amber-500 shrink-0"
                                                title="Bonus from Item/Feat"
                                            />
                                        )}
                                        {advantageState === "ADVANTAGE" && (
                                            <span className="text-[9px] bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 px-1 rounded font-semibold shrink-0">
                                                Adv
                                            </span>
                                        )}
                                        {advantageState === "DISADVANTAGE" && (
                                            <span className="text-[9px] bg-red-500/15 text-red-700 dark:text-red-300 px-1 rounded font-semibold shrink-0">
                                                Dis
                                            </span>
                                        )}
                                    </div>
                                </div>

                                {/* Right: Passive hint (subtle) + Tabular Modifier + Composer ⋯ */}
                                <div className="flex items-center gap-1.5 shrink-0">
                                    <span
                                        className="hidden sm:inline text-[10px] font-mono tabular-nums text-muted-foreground/60"
                                        title={`Passive ${name}: ${passive}`}
                                    >
                                        {passive}
                                    </span>
                                    <span
                                        className={cn(
                                            "min-w-[30px] text-right font-mono tabular-nums text-xs font-bold",
                                            isExpertise
                                                ? "text-purple-600 dark:text-purple-400"
                                                : isProficient
                                                  ? "text-indigo-600 dark:text-indigo-400"
                                                  : "text-foreground/80"
                                        )}
                                    >
                                        {modStr}
                                    </span>
                                    {!editMode && (
                                        <button
                                            type="button"
                                            onClick={(e) => handleOpenComposer(e, skill)}
                                            title={`Configure ${name} in Roll Composer (Physical Dice / Guidance / Bardic)`}
                                            aria-label={`Configure ${name} Check`}
                                            className="p-1 rounded-md text-muted-foreground/50 opacity-75 sm:opacity-0 group-hover:opacity-100 hover:text-foreground hover:bg-muted transition-all"
                                        >
                                            <MoreHorizontal className="w-3.5 h-3.5" />
                                        </button>
                                    )}
                                </div>
                            </div>
                        );
                    })
                )}
            </div>
        </div>
    );
}
