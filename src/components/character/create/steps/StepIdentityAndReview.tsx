"use client";

import React from "react";
import { UserCircle2, AlertTriangle, CheckCircle2, ScrollText } from "lucide-react";
import { CharacterAvatarEditor } from "@/components/character/CharacterAvatarEditor";
import {
    ALIGNMENTS,
    ValidationIssue,
    WizardDraftState,
} from "../creationTypes";

interface Props {
    draft: WizardDraftState;
    issues: ValidationIssue[];
    submitError: string | null;
    onUpdateDraft: (updater: (prev: WizardDraftState) => WizardDraftState) => void;
    onJumpToStep: (step: number) => void;
}

export default function StepIdentityAndReview({
    draft,
    issues,
    submitError,
    onUpdateDraft,
    onJumpToStep,
}: Props) {
    const errors = issues.filter((i) => i.severity === "error");
    const warnings = issues.filter((i) => i.severity === "warning");

    return (
        <div className="space-y-6">
            <div>
                <h2 className="text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <UserCircle2 className="h-5 w-5 text-red-600" /> Identity, Portrait &amp; Final Review
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                    Name your hero, upload or crop a token portrait (shared automatically with the Battle Map), and review your build.
                </p>
            </div>

            {/* Portrait + Name + Alignment */}
            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50 flex flex-col sm:flex-row items-start sm:items-center gap-5">
                <div className="flex flex-col items-center gap-1.5 shrink-0">
                    <CharacterAvatarEditor
                        characterName={draft.name || "Hero"}
                        imageUrl={draft.imageUrl}
                        onSave={(url) => onUpdateDraft((prev) => ({ ...prev, imageUrl: url }))}
                        sizeClass="h-20 w-20"
                    />
                    <span className="text-[11px] text-slate-500">Click to edit portrait</span>
                </div>

                <div className="flex-1 w-full grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="space-y-1.5">
                        <label className="text-xs font-bold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                            Character Name <span className="text-red-500">*</span>
                        </label>
                        <input
                            type="text"
                            required
                            value={draft.name}
                            onChange={(e) => onUpdateDraft((prev) => ({ ...prev, name: e.target.value }))}
                            placeholder="e.g. Seraphina Dawnblade"
                            className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-950 border border-slate-200 dark:border-slate-700 rounded-lg focus:ring-2 focus:ring-red-600 outline-none"
                        />
                    </div>

                    <div className="space-y-1.5">
                        <label className="text-xs font-bold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                            Alignment
                        </label>
                        <select
                            value={draft.alignment}
                            onChange={(e) => onUpdateDraft((prev) => ({ ...prev, alignment: e.target.value }))}
                            className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-950 border border-slate-200 dark:border-slate-700 rounded-lg focus:ring-2 focus:ring-red-600 outline-none"
                        >
                            {ALIGNMENTS.map((a) => (
                                <option key={a} value={a}>
                                    {a}
                                </option>
                            ))}
                        </select>
                    </div>
                </div>
            </div>

            {/* Optional Bio Details */}
            <div className="space-y-4">
                <div className="text-sm font-bold text-slate-800 dark:text-slate-200 flex items-center gap-1.5">
                    <ScrollText className="h-4 w-4 text-slate-500" /> Appearance, Backstory &amp; Notes (Optional)
                </div>

                <div className="space-y-3">
                    <div className="space-y-1">
                        <label className="text-xs font-medium text-slate-600 dark:text-slate-400">Appearance</label>
                        <input
                            type="text"
                            value={draft.appearance}
                            onChange={(e) => onUpdateDraft((prev) => ({ ...prev, appearance: e.target.value }))}
                            placeholder="Silver hair, weathered cloak, glowing runic staff..."
                            className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-950 border border-slate-200 dark:border-slate-700 rounded-lg outline-none focus:ring-2 focus:ring-red-600"
                        />
                    </div>

                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                        <div className="space-y-1">
                            <label className="text-xs font-medium text-slate-600 dark:text-slate-400">Backstory</label>
                            <textarea
                                rows={3}
                                value={draft.backstory}
                                onChange={(e) => onUpdateDraft((prev) => ({ ...prev, backstory: e.target.value }))}
                                placeholder="Former guild apprentice seeking lost relics..."
                                className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-950 border border-slate-200 dark:border-slate-700 rounded-lg outline-none focus:ring-2 focus:ring-red-600"
                            />
                        </div>
                        <div className="space-y-1">
                            <label className="text-xs font-medium text-slate-600 dark:text-slate-400">Session 0 Notes</label>
                            <textarea
                                rows={3}
                                value={draft.notes}
                                onChange={(e) => onUpdateDraft((prev) => ({ ...prev, notes: e.target.value }))}
                                placeholder="Party connections, bonds, trinkets..."
                                className="w-full px-3 py-2 text-sm bg-white dark:bg-slate-950 border border-slate-200 dark:border-slate-700 rounded-lg outline-none focus:ring-2 focus:ring-red-600"
                            />
                        </div>
                    </div>
                </div>
            </div>

            {/* Final Validation Panel */}
            {submitError && (
                <div className="p-3.5 rounded-xl bg-red-50 dark:bg-red-950/40 border border-red-300 dark:border-red-800 text-sm text-red-700 dark:text-red-300 flex items-center gap-2">
                    <AlertTriangle className="h-4 w-4 shrink-0" />
                    <span>{submitError}</span>
                </div>
            )}

            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-2">
                {errors.length === 0 && warnings.length === 0 ? (
                    <div className="flex items-center gap-2 text-sm font-semibold text-emerald-700 dark:text-emerald-400">
                        <CheckCircle2 className="h-4 w-4" />
                        Everything looks complete! Click &ldquo;Create Character&rdquo; to enter the campaign.
                    </div>
                ) : (
                    <>
                        {errors.length > 0 && (
                            <div className="space-y-1">
                                <div className="text-xs font-bold uppercase text-red-600 dark:text-red-400">
                                    Required before creating ({errors.length})
                                </div>
                                {errors.map((err, i) => (
                                    <button
                                        key={i}
                                        type="button"
                                        onClick={() => onJumpToStep(err.step)}
                                        className="block w-full text-left text-xs text-red-700 dark:text-red-300 hover:underline"
                                    >
                                        • {err.message} (Step {err.step + 1})
                                    </button>
                                ))}
                            </div>
                        )}
                        {warnings.length > 0 && (
                            <div className="space-y-1 pt-1">
                                <div className="text-xs font-bold uppercase text-amber-600 dark:text-amber-400">
                                    Optional / Recommended ({warnings.length})
                                </div>
                                {warnings.map((w, i) => (
                                    <button
                                        key={i}
                                        type="button"
                                        onClick={() => onJumpToStep(w.step)}
                                        className="block w-full text-left text-xs text-amber-700 dark:text-amber-300 hover:underline"
                                    >
                                        • {w.message} (Step {w.step + 1})
                                    </button>
                                ))}
                            </div>
                        )}
                    </>
                )}
            </div>
        </div>
    );
}
