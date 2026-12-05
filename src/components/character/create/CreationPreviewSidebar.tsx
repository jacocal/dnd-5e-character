"use client";

import React from "react";
import { Shield, Heart, Zap, Footprints, Sparkles, AlertTriangle, CheckCircle2, Loader2, Eye } from "lucide-react";
import {
    ABILITIES,
    CreationCatalog,
    PreviewResolvedSheet,
    ValidationIssue,
    WizardDraftState,
    formatSigned,
} from "./creationTypes";

interface Props {
    draft: WizardDraftState;
    catalog: CreationCatalog;
    preview: PreviewResolvedSheet | null;
    loading: boolean;
    issues: ValidationIssue[];
    onJumpToStep: (step: number) => void;
}

export default function CreationPreviewSidebar({
    draft,
    catalog,
    preview,
    loading,
    issues,
    onJumpToStep,
}: Props) {
    const cls = catalog.classes.find((c) => c.id === draft.classId);
    const sub = catalog.subclasses.find((s) => s.id === draft.subclassId);
    const race = catalog.races.find((r) => r.id === draft.raceId);
    const bg = catalog.backgrounds.find((b) => b.id === draft.backgroundId);

    const errorCount = issues.filter((i) => i.severity === "error").length;
    const warningCount = issues.filter((i) => i.severity === "warning").length;

    const topWeaponActions = (preview?.actions || [])
        .filter((a) => a.actionCategory === "weapon" || a.actionCategory === "unarmed")
        .slice(0, 3);

    const primaryCastStat = preview?.spellcastingStats?.[0] || null;
    const activeSlots = (preview?.spellSlots?.slots || [])
        .map((count, lvl) => ({ lvl, count }))
        .filter((s) => s.lvl >= 1 && s.count > 0);

    return (
        <aside className="lg:sticky lg:top-6 space-y-4">
            <div className="bg-white dark:bg-slate-900 rounded-xl shadow-md border border-slate-200 dark:border-slate-800 overflow-hidden">
                {/* Identity Banner */}
                <div className="p-4 bg-gradient-to-r from-red-950/90 via-slate-900 to-slate-900 text-white flex items-center gap-3">
                    {draft.imageUrl ? (
                        <img
                            src={draft.imageUrl}
                            alt={draft.name || "Hero"}
                            className="h-12 w-12 rounded-full object-cover border-2 border-amber-400/70 shrink-0"
                        />
                    ) : (
                        <div className="h-12 w-12 rounded-full bg-red-800/70 border-2 border-amber-400/50 flex items-center justify-center text-lg font-bold shrink-0">
                            {(draft.name.trim()[0] || cls?.name?.[0] || "?").toUpperCase()}
                        </div>
                    )}
                    <div className="min-w-0 flex-1">
                        <div className="flex items-center justify-between gap-2">
                            <h3 className="font-bold text-base truncate">
                                {draft.name.trim() || "Unnamed Adventurer"}
                            </h3>
                            {loading && <Loader2 className="h-3.5 w-3.5 animate-spin text-amber-300 shrink-0" />}
                        </div>
                        <p className="text-xs text-slate-300 truncate">
                            Lv {draft.level} {cls?.name || "Class"}
                            {sub && draft.level >= 3 ? ` (${sub.name})` : ""}
                        </p>
                        <p className="text-[11px] text-slate-400 truncate">
                            {race?.name || "Species"} ({preview?.character.size || draft.size}) • {bg?.name || "Background"}
                        </p>
                    </div>
                </div>

                {/* Live Engine Vitals */}
                <div className="p-4 space-y-4">
                    <div className="grid grid-cols-4 gap-2 text-center">
                        <div className="p-2 rounded-lg bg-rose-50 dark:bg-rose-950/30 border border-rose-200 dark:border-rose-900/50">
                            <div className="flex items-center justify-center gap-1 text-[10px] font-semibold uppercase text-rose-600 dark:text-rose-400">
                                <Heart className="h-3 w-3" /> HP
                            </div>
                            <div className="text-lg font-bold text-slate-900 dark:text-white">
                                {preview?.character.hpMax ?? "—"}
                            </div>
                        </div>
                        <div
                            className="p-2 rounded-lg bg-sky-50 dark:bg-sky-950/30 border border-sky-200 dark:border-sky-900/50"
                            title={preview?.combatStats.armorClassBreakdown || "Armor Class"}
                        >
                            <div className="flex items-center justify-center gap-1 text-[10px] font-semibold uppercase text-sky-600 dark:text-sky-400">
                                <Shield className="h-3 w-3" /> AC
                            </div>
                            <div className="text-lg font-bold text-slate-900 dark:text-white">
                                {preview?.combatStats.armorClass ?? "—"}
                            </div>
                        </div>
                        <div className="p-2 rounded-lg bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-900/50">
                            <div className="flex items-center justify-center gap-1 text-[10px] font-semibold uppercase text-amber-600 dark:text-amber-400">
                                <Zap className="h-3 w-3" /> Init
                            </div>
                            <div className="text-lg font-bold text-slate-900 dark:text-white">
                                {preview ? formatSigned(preview.combatStats.initiative) : "—"}
                            </div>
                        </div>
                        <div className="p-2 rounded-lg bg-emerald-50 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-900/50">
                            <div className="flex items-center justify-center gap-1 text-[10px] font-semibold uppercase text-emerald-600 dark:text-emerald-400">
                                <Footprints className="h-3 w-3" /> Spd
                            </div>
                            <div className="text-lg font-bold text-slate-900 dark:text-white">
                                {preview ? `${preview.combatStats.speed}` : "—"}
                            </div>
                        </div>
                    </div>

                    {preview && (
                        <div className="flex flex-wrap items-center justify-between gap-1 text-[11px] text-slate-500 dark:text-slate-400 px-1">
                            <span>PB <strong>+{preview.combatStats.proficiencyBonus}</strong></span>
                            <span>Pass. Perc. <strong>{preview.combatStats.passivePerception}</strong></span>
                            {preview.combatStats.darkvisionFt > 0 && (
                                <span className="inline-flex items-center gap-0.5">
                                    <Eye className="h-3 w-3" /> {preview.combatStats.darkvisionFt} ft
                                </span>
                            )}
                            {preview.character.inspiration && (
                                <span className="px-1.5 py-0.5 rounded bg-amber-100 dark:bg-amber-900/40 text-amber-700 dark:text-amber-300 font-semibold">
                                    Heroic Insp.
                                </span>
                            )}
                        </div>
                    )}

                    {/* Ability Scores + Saving Throws */}
                    <div className="grid grid-cols-6 gap-1 text-center">
                        {ABILITIES.map((ab) => {
                            const stat = preview?.abilityScores?.find((a) => a.ability.toLowerCase() === ab);
                            const save = preview?.savingThrows?.find((s) => s.ability.toLowerCase() === ab);
                            const score = stat?.effectiveValue ?? draft.baseAbilities[ab];
                            const mod = stat?.modifier ?? Math.floor((score - 10) / 2);
                            return (
                                <div
                                    key={ab}
                                    className={`py-1.5 px-1 rounded border text-center ${
                                        save?.isProficient
                                            ? "border-red-300 dark:border-red-800 bg-red-50/50 dark:bg-red-950/20"
                                            : "border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-950"
                                    }`}
                                    title={save ? `Save: ${formatSigned(save.total)}${save.isProficient ? " (Proficient)" : ""}` : undefined}
                                >
                                    <div className="text-[9px] font-bold uppercase text-slate-500">{ab}</div>
                                    <div className="text-xs font-bold text-slate-900 dark:text-white">{formatSigned(mod)}</div>
                                    <div className="text-[10px] text-slate-500">{score}</div>
                                </div>
                            );
                        })}
                    </div>

                    {/* Spellcasting Preview */}
                    {(primaryCastStat || activeSlots.length > 0 || (preview?.spellSlots?.pactSlots || 0) > 0) && (
                        <div className="p-2.5 rounded-lg bg-indigo-50/70 dark:bg-indigo-950/25 border border-indigo-200 dark:border-indigo-900/50 space-y-1.5">
                            <div className="flex items-center justify-between text-xs">
                                <span className="font-semibold text-indigo-800 dark:text-indigo-300 inline-flex items-center gap-1">
                                    <Sparkles className="h-3.5 w-3.5" /> Spellcasting ({primaryCastStat?.ability || "—"})
                                </span>
                                {primaryCastStat && (
                                    <span className="text-[11px] font-mono text-indigo-700 dark:text-indigo-300">
                                        DC {primaryCastStat.saveDC} • {formatSigned(primaryCastStat.attackBonus)}
                                    </span>
                                )}
                            </div>
                            <div className="flex flex-wrap gap-1 text-[10px]">
                                {activeSlots.map((s) => (
                                    <span
                                        key={s.lvl}
                                        className="px-1.5 py-0.5 rounded bg-indigo-100 dark:bg-indigo-900/60 text-indigo-800 dark:text-indigo-200 font-medium"
                                    >
                                        L{s.lvl}: {s.count}
                                    </span>
                                ))}
                                {(preview?.spellSlots?.pactSlots || 0) > 0 && (
                                    <span className="px-1.5 py-0.5 rounded bg-purple-100 dark:bg-purple-900/60 text-purple-800 dark:text-purple-200 font-medium">
                                        Pact L{preview?.spellSlots.pactSlotLevel}: {preview?.spellSlots.pactSlots}
                                    </span>
                                )}
                            </div>
                        </div>
                    )}

                    {/* Top Weapon Attacks Preview */}
                    {topWeaponActions.length > 0 && (
                        <div className="space-y-1">
                            <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400">
                                Equipped Attacks
                            </div>
                            {topWeaponActions.map((act) => (
                                <div
                                    key={act.id}
                                    className="flex items-center justify-between text-xs py-1 px-2 rounded bg-slate-50 dark:bg-slate-950 border border-slate-200/70 dark:border-slate-800"
                                >
                                    <span className="font-medium truncate pr-2 text-slate-800 dark:text-slate-200">
                                        {act.name}
                                    </span>
                                    <span className="font-mono text-[11px] text-slate-600 dark:text-slate-400 shrink-0">
                                        {act.toHitBonus != null ? formatSigned(act.toHitBonus) : "—"} • {act.baseDamageDice || "1"}
                                        {act.damageBonus !== 0 ? formatSigned(act.damageBonus) : ""}
                                    </span>
                                </div>
                            ))}
                        </div>
                    )}

                    {/* AC Breakdown Caption */}
                    {preview?.combatStats.armorClassBreakdown && (
                        <div className="text-[11px] text-slate-500 dark:text-slate-400 border-t border-slate-100 dark:border-slate-800 pt-2">
                            <span className="font-medium">AC:</span> {preview.combatStats.armorClassBreakdown}
                        </div>
                    )}
                </div>
            </div>

            {/* Live Validation Checklist */}
            <div className="bg-white dark:bg-slate-900 rounded-xl shadow-sm border border-slate-200 dark:border-slate-800 p-4 space-y-2.5">
                <div className="flex items-center justify-between">
                    <span className="text-xs font-bold uppercase tracking-wider text-slate-500">
                        Build Readiness
                    </span>
                    {errorCount === 0 && warningCount === 0 ? (
                        <span className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-600 dark:text-emerald-400">
                            <CheckCircle2 className="h-3.5 w-3.5" /> Ready!
                        </span>
                    ) : (
                        <span className="text-[11px] font-medium text-amber-600 dark:text-amber-400">
                            {errorCount > 0 ? `${errorCount} required` : `${warningCount} optional`}
                        </span>
                    )}
                </div>

                {issues.length === 0 ? (
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                        All 2024 rules checks passed. Ready to create your hero!
                    </p>
                ) : (
                    <ul className="space-y-1.5 max-h-48 overflow-y-auto pr-1">
                        {issues.map((issue, idx) => (
                            <li key={idx}>
                                <button
                                    type="button"
                                    onClick={() => onJumpToStep(issue.step)}
                                    className={`w-full text-left text-xs px-2 py-1.5 rounded flex items-start gap-1.5 transition-colors ${
                                        issue.severity === "error"
                                            ? "bg-red-50 dark:bg-red-950/30 text-red-700 dark:text-red-300 hover:bg-red-100 dark:hover:bg-red-950/50"
                                            : "bg-amber-50 dark:bg-amber-950/20 text-amber-800 dark:text-amber-300 hover:bg-amber-100 dark:hover:bg-amber-950/40"
                                    }`}
                                >
                                    <AlertTriangle className="h-3.5 w-3.5 mt-0.5 shrink-0" />
                                    <span>{issue.message}</span>
                                </button>
                            </li>
                        ))}
                    </ul>
                )}
            </div>
        </aside>
    );
}
