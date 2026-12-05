"use client";

import React, { useState } from "react";
import { Sparkles, ChevronDown, ChevronUp, ArrowRight, CheckCircle2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { LEVEL_1_PRESETS, Level1CharacterPreset } from "./level1Presets";
import { formatLabel } from "./creationTypes";

interface Props {
    activePresetId: string | null;
    onApplyPreset: (preset: Level1CharacterPreset) => void;
    onJumpToFinish: () => void;
}

export default function QuickStartPresets({
    activePresetId,
    onApplyPreset,
    onJumpToFinish,
}: Props) {
    const [expanded, setExpanded] = useState(true);
    const activePreset = LEVEL_1_PRESETS.find((p) => p.id === activePresetId) || null;

    return (
        <section className="bg-gradient-to-br from-amber-50/90 via-white to-red-50/60 dark:from-slate-900 dark:via-slate-900 dark:to-red-950/20 rounded-xl shadow-sm border border-amber-200/80 dark:border-amber-900/40 overflow-hidden">
            <div className="px-4 py-3 flex flex-wrap items-center justify-between gap-2">
                <button
                    type="button"
                    onClick={() => setExpanded((v) => !v)}
                    className="flex items-center gap-2 text-left cursor-pointer"
                >
                    <span className="h-7 w-7 rounded-lg bg-amber-500/15 dark:bg-amber-500/20 text-amber-700 dark:text-amber-300 flex items-center justify-center shrink-0">
                        <Sparkles className="h-4 w-4" />
                    </span>
                    <div>
                        <div className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                            New Player Quick-Start Presets (Level 1)
                            <span className="text-[10px] font-semibold uppercase px-1.5 py-0.5 rounded bg-amber-100 dark:bg-amber-900/50 text-amber-800 dark:text-amber-200">
                                12 Classes
                            </span>
                        </div>
                        <p className="text-xs text-slate-500 dark:text-slate-400">
                            Pick any ready-to-play 2024 Level 1 hero to auto-fill stats, skills, spells, masteries &amp; gear — then customize or create immediately.
                        </p>
                    </div>
                </button>

                <button
                    type="button"
                    onClick={() => setExpanded((v) => !v)}
                    className="text-xs font-semibold text-slate-600 dark:text-slate-300 hover:text-slate-900 dark:hover:text-white inline-flex items-center gap-1 px-2.5 py-1 rounded-md hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                    {expanded ? (
                        <>
                            Hide Presets <ChevronUp className="h-3.5 w-3.5" />
                        </>
                    ) : (
                        <>
                            Show Presets <ChevronDown className="h-3.5 w-3.5" />
                        </>
                    )}
                </button>
            </div>

            {activePreset && (
                <div className="mx-4 mb-3 px-3.5 py-2.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/35 border border-emerald-200 dark:border-emerald-800 flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2 text-xs text-emerald-800 dark:text-emerald-200">
                        <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-600 dark:text-emerald-400" />
                        <span>
                            Loaded <strong>{activePreset.suggestedName}</strong> — Lv 1 {formatLabel(activePreset.classId)} ({activePreset.title}). You can edit any step or jump straight to Finish!
                        </span>
                    </div>
                    <Button
                        type="button"
                        size="sm"
                        onClick={onJumpToFinish}
                        className="h-7 text-xs gap-1 bg-emerald-700 hover:bg-emerald-800 text-white"
                    >
                        Portrait &amp; Create <ArrowRight className="h-3.5 w-3.5" />
                    </Button>
                </div>
            )}

            {expanded && (
                <div className="px-4 pb-4 grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-6 gap-2.5">
                    {LEVEL_1_PRESETS.map((preset) => {
                        const isActive = preset.id === activePresetId;
                        return (
                            <button
                                key={preset.id}
                                type="button"
                                onClick={() => onApplyPreset(preset)}
                                className={`text-left p-2.5 rounded-xl border-2 transition-all cursor-pointer flex flex-col justify-between ${
                                    isActive
                                        ? "border-red-600 bg-red-50/80 dark:bg-red-950/35 shadow-sm"
                                        : "border-slate-200/90 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-amber-400 dark:hover:border-amber-600"
                                }`}
                            >
                                <div>
                                    <div className="flex items-center justify-between gap-1 mb-0.5">
                                        <span className="text-[10px] font-bold uppercase tracking-wider text-red-700 dark:text-red-400">
                                            {formatLabel(preset.classId)}
                                        </span>
                                        <span className="text-[9px] px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 font-medium truncate">
                                            {preset.roleTag}
                                        </span>
                                    </div>
                                    <div className="font-bold text-xs text-slate-900 dark:text-white leading-snug">
                                        {preset.title}
                                    </div>
                                    <p className="text-[10px] text-slate-500 dark:text-slate-400 mt-1 line-clamp-2">
                                        {preset.tagline}
                                    </p>
                                </div>
                            </button>
                        );
                    })}
                </div>
            )}
        </section>
    );
}
