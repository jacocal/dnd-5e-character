"use client";

import React from "react";
import { Badge } from "@/components/ui/badge";
import { CheckCircle2, Sparkles, XCircle, Zap } from "lucide-react";
import { cn } from "@/lib/utils";
import { getDamageTypeBadgeClass } from "./rollComposerDice";

interface RollOutcomeBreakdownProps {
    outcome: any;
    compact?: boolean;
    onClose?: () => void;
    closeButton?: React.ReactNode;
}

export function RollOutcomeBreakdown({
    outcome,
    compact = false,
    closeButton
}: RollOutcomeBreakdownProps) {
    if (!outcome) return null;

    const damageParts: any[] = Array.isArray(outcome.damageParts) ? outcome.damageParts : [];
    const hasDamageParts = damageParts.length > 0;
    const d20Rolls: number[] = Array.isArray(outcome.d20Rolls) ? outcome.d20Rolls : [];
    const triggeredEffects: string[] = Array.isArray(outcome.triggeredEffects) ? outcome.triggeredEffects : [];

    // Aggregate totals by damage type when 2+ distinct damage types are present
    const totalsByType = damageParts.reduce<Record<string, number>>((acc, p) => {
        const key = String(p.damageType || "physical").toLowerCase();
        acc[key] = (acc[key] || 0) + Number(p.subtotal || 0);
        return acc;
    }, {});
    const typeEntries = Object.entries(totalsByType).filter(([, sum]) => sum > 0);

    const modSign = (outcome.toHitOrCheckModifier ?? 0) >= 0 ? "+" : "";
    const hasToHit = outcome.totalD20Result != null;
    const hasTotalDamage = Number(outcome.totalDamage || 0) > 0;
    const hasHealing = Number(outcome.totalHealing || 0) > 0;
    const hasTempHp = Number(outcome.totalTempHp || 0) > 0;

    // Filter out redundant damage-summary lines from triggeredEffects when we already show the structured table
    const visibleEffects = compact ? triggeredEffects.slice(0, 2) : triggeredEffects;

    return (
        <div className="space-y-2.5">
            {/* Header Row: Title + Badges on left, Scannable Stat Pills (To Hit / Total Damage / Heal) on right */}
            <div className="flex items-start justify-between gap-2.5">
                <div className="min-w-0 flex-1 space-y-1">
                    <div className="flex items-center gap-1.5 flex-wrap">
                        {compact && <Zap className="w-3.5 h-3.5 text-amber-400 shrink-0" />}
                        <span className={cn("font-display font-bold truncate", compact ? "text-sm" : "text-sm")}>
                            {outcome.title}
                        </span>
                        {outcome.isCriticalHit && (
                            <Badge className="bg-amber-500 text-slate-950 font-black text-[9px] h-4 px-1.5">
                                CRIT!
                            </Badge>
                        )}
                        {outcome.isCriticalFail && (
                            <Badge className="bg-destructive text-white font-black text-[9px] h-4 px-1.5">
                                NAT 1!
                            </Badge>
                        )}
                        {outcome.isSuccess === true && !outcome.isCriticalHit && (
                            <Badge className="bg-emerald-600 text-white text-[9px] h-4 px-1.5 gap-0.5">
                                <CheckCircle2 className="w-2.5 h-2.5" /> HIT
                            </Badge>
                        )}
                        {outcome.isSuccess === false && !outcome.isCriticalFail && (
                            <Badge className="bg-rose-700 text-white text-[9px] h-4 px-1.5 gap-0.5">
                                <XCircle className="w-2.5 h-2.5" /> MISS
                            </Badge>
                        )}
                    </div>

                    {/* Clean d20 breakdown chips when there's a d20 roll */}
                    {hasToHit && outcome.chosenD20 != null && (
                        <div className="flex items-center gap-1 flex-wrap text-[11px] font-mono">
                            <span className={cn(compact ? "text-slate-400" : "text-muted-foreground")}>d20:</span>
                            {d20Rolls.length > 1 ? (
                                d20Rolls.map((r, idx) => {
                                    const isKept =
                                        r === outcome.chosenD20 &&
                                        d20Rolls.indexOf(outcome.chosenD20) === idx;
                                    return (
                                        <span
                                            key={idx}
                                            className={cn(
                                                "px-1.5 py-0.2 rounded border text-[11px] font-bold tabular-nums",
                                                isKept
                                                    ? compact
                                                        ? "bg-slate-800 border-amber-400/60 text-white"
                                                        : "bg-background border-primary/50 text-foreground"
                                                    : "opacity-45 line-through border-transparent"
                                            )}
                                        >
                                            {r}
                                        </span>
                                    );
                                })
                            ) : (
                                <span
                                    className={cn(
                                        "px-1.5 py-0.2 rounded border text-[11px] font-bold tabular-nums",
                                        compact
                                            ? "bg-slate-800 border-slate-600 text-white"
                                            : "bg-background border-border text-foreground"
                                    )}
                                >
                                    {outcome.chosenD20}
                                </span>
                            )}
                            <span className={cn(compact ? "text-slate-300" : "text-muted-foreground")}>
                                {modSign}
                                {outcome.toHitOrCheckModifier ?? 0}
                                {outcome.riderCheckDiceTotal ? ` + ${outcome.riderCheckDiceTotal} bonus` : ""}
                            </span>
                            {outcome.targetAcOrDc != null && (
                                <span className={cn("text-[10px]", compact ? "text-slate-400" : "text-muted-foreground")}>
                                    vs {outcome.targetAcOrDc}
                                </span>
                            )}
                        </div>
                    )}

                    {/* Only show raw formula string when there is NO structured damage breakdown & NO d20 chips */}
                    {!hasDamageParts && !hasToHit && (outcome.detailedFormula || outcome.summary) && (
                        <div
                            className={cn(
                                "text-[11px] font-mono break-words",
                                compact ? "text-slate-300" : "text-muted-foreground"
                            )}
                        >
                            {outcome.detailedFormula || outcome.summary}
                        </div>
                    )}
                </div>

                {/* Right-side Hero Stat Pills */}
                <div className="flex items-start gap-2 shrink-0">
                    {hasToHit && (
                        <div
                            className={cn(
                                "px-2.5 py-1 rounded-lg border text-right",
                                compact
                                    ? "bg-slate-900/90 border-slate-700"
                                    : "bg-background/80 border-border"
                            )}
                        >
                            <div
                                className={cn(
                                    "text-[8px] uppercase font-bold tracking-wider",
                                    compact ? "text-slate-400" : "text-muted-foreground"
                                )}
                            >
                                {hasTotalDamage ? "To Hit" : "Total"}
                            </div>
                            <div
                                className={cn(
                                    "font-display text-xl font-black tabular-nums leading-tight",
                                    compact ? "text-white" : "text-foreground"
                                )}
                            >
                                {outcome.totalD20Result}
                            </div>
                        </div>
                    )}

                    {hasTotalDamage && (
                        <div
                            className={cn(
                                "px-2.5 py-1 rounded-lg border text-right",
                                compact
                                    ? "bg-amber-500/15 border-amber-400/40"
                                    : "bg-amber-500/15 border-amber-500/40"
                            )}
                        >
                            <div className="text-[8px] uppercase font-bold tracking-wider text-amber-600 dark:text-amber-300">
                                Damage
                            </div>
                            <div className="font-display text-xl font-black tabular-nums leading-tight text-amber-700 dark:text-amber-300">
                                {outcome.totalDamage}
                            </div>
                        </div>
                    )}

                    {!hasTotalDamage && hasHealing && (
                        <div className="px-2.5 py-1 rounded-lg border bg-emerald-500/15 border-emerald-500/40 text-right">
                            <div className="text-[8px] uppercase font-bold tracking-wider text-emerald-600 dark:text-emerald-300">
                                Healed
                            </div>
                            <div className="font-display text-xl font-black tabular-nums leading-tight text-emerald-700 dark:text-emerald-300">
                                +{outcome.totalHealing}
                            </div>
                        </div>
                    )}

                    {!hasTotalDamage && !hasHealing && hasTempHp && (
                        <div className="px-2.5 py-1 rounded-lg border bg-sky-500/15 border-sky-500/40 text-right">
                            <div className="text-[8px] uppercase font-bold tracking-wider text-sky-600 dark:text-sky-300">
                                Temp HP
                            </div>
                            <div className="font-display text-xl font-black tabular-nums leading-tight text-sky-700 dark:text-sky-300">
                                +{outcome.totalTempHp}
                            </div>
                        </div>
                    )}

                    {closeButton}
                </div>
            </div>

            {/* Structured Per-Source Damage Breakdown */}
            {hasDamageParts && (
                <div
                    className={cn(
                        "pt-2 border-t space-y-1.5",
                        compact ? "border-slate-800/80" : "border-border"
                    )}
                >
                    <div className="flex items-center justify-between">
                        <span
                            className={cn(
                                "text-[10px] font-bold uppercase tracking-wider",
                                compact ? "text-slate-400" : "text-muted-foreground"
                            )}
                        >
                            Damage Breakdown
                        </span>
                        {typeEntries.length > 1 && (
                            <div className="flex items-center gap-1 flex-wrap justify-end">
                                {typeEntries.map(([dmgType, sum]) => (
                                    <span
                                        key={dmgType}
                                        className={cn(
                                            "text-[9px] font-mono font-semibold px-1.5 py-0.5 rounded-full border capitalize",
                                            getDamageTypeBadgeClass(dmgType)
                                        )}
                                    >
                                        {sum} {dmgType}
                                    </span>
                                ))}
                            </div>
                        )}
                    </div>

                    <div className="space-y-1">
                        {damageParts.map((part: any, i: number) => {
                            const rolls: number[] = Array.isArray(part.rolledValues) ? part.rolledValues : [];
                            const flat = Number(part.flatBonus || 0);
                            return (
                                <div
                                    key={i}
                                    className={cn(
                                        "flex items-center justify-between gap-2 px-2.5 py-1.5 rounded-lg border",
                                        compact
                                            ? "bg-slate-900/75 border-slate-800"
                                            : "bg-background/70 border-border/80"
                                    )}
                                >
                                    <div className="min-w-0 flex-1 space-y-0.5">
                                        <div className="flex items-center gap-1.5 flex-wrap">
                                            <span
                                                className={cn(
                                                    "font-semibold text-[11px] truncate",
                                                    compact ? "text-slate-100" : "text-foreground"
                                                )}
                                            >
                                                {part.source}
                                            </span>
                                            {part.diceFormula && (
                                                <span
                                                    className={cn(
                                                        "text-[10px] font-mono",
                                                        compact ? "text-slate-400" : "text-muted-foreground"
                                                    )}
                                                >
                                                    ({part.diceFormula})
                                                </span>
                                            )}
                                        </div>

                                        {(rolls.length > 0 || flat !== 0) && (
                                            <div className="flex items-center gap-1 flex-wrap font-mono text-[11px]">
                                                {rolls.map((val, dIdx) => (
                                                    <span
                                                        key={dIdx}
                                                        className={cn(
                                                            "inline-flex items-center justify-center min-w-[20px] h-5 px-1 rounded border text-[11px] font-bold tabular-nums",
                                                            compact
                                                                ? "bg-slate-800 border-slate-700 text-slate-100"
                                                                : "bg-muted/80 border-border text-foreground"
                                                        )}
                                                    >
                                                        {val}
                                                    </span>
                                                ))}
                                                {flat !== 0 && (
                                                    <span
                                                        className={cn(
                                                            "text-[11px] font-semibold px-0.5",
                                                            compact ? "text-slate-300" : "text-muted-foreground"
                                                        )}
                                                    >
                                                        {flat > 0 ? `+ ${flat}` : `- ${Math.abs(flat)}`}
                                                    </span>
                                                )}
                                            </div>
                                        )}
                                    </div>

                                    <div className="flex items-center gap-1.5 shrink-0">
                                        <span
                                            className={cn(
                                                "font-mono font-black text-sm tabular-nums",
                                                compact ? "text-white" : "text-foreground"
                                            )}
                                        >
                                            {part.subtotal}
                                        </span>
                                        <span
                                            className={cn(
                                                "text-[9px] font-semibold px-1.5 py-0.5 rounded border capitalize",
                                                getDamageTypeBadgeClass(part.damageType)
                                            )}
                                        >
                                            {part.damageType || "physical"}
                                        </span>
                                    </div>
                                </div>
                            );
                        })}
                    </div>
                </div>
            )}

            {/* Healing / Temp HP footer when ALSO accompanied by damage */}
            {hasTotalDamage && hasHealing && (
                <div className="pt-1.5 border-t border-border flex items-center justify-between text-xs font-bold text-emerald-700 dark:text-emerald-400">
                    <span>Healing Applied</span>
                    <span className="font-display text-sm font-bold">+{outcome.totalHealing} HP</span>
                </div>
            )}
            {hasTotalDamage && hasTempHp && (
                <div className="pt-1.5 border-t border-border flex items-center justify-between text-xs font-bold text-sky-700 dark:text-sky-400">
                    <span>Temporary HP Granted</span>
                    <span className="font-display text-sm font-bold">+{outcome.totalTempHp} Temp HP</span>
                </div>
            )}

            {/* Triggered Effects */}
            {visibleEffects.length > 0 && (
                <div
                    className={cn(
                        "pt-2 border-t space-y-1",
                        compact ? "border-slate-800/80" : "border-border"
                    )}
                >
                    {!compact && (
                        <div className="text-[10px] font-bold uppercase text-primary flex items-center gap-1">
                            <Sparkles className="w-3 h-3" />
                            Triggered Effects
                        </div>
                    )}
                    <div className="space-y-1">
                        {visibleEffects.map((eff: string, idx: number) => (
                            <div
                                key={idx}
                                className={cn(
                                    "px-2 py-1 rounded border",
                                    compact
                                        ? "text-[10px] bg-indigo-950/70 border-indigo-500/30 text-indigo-200"
                                        : "text-[11px] bg-primary/10 border-primary/20 text-foreground"
                                )}
                            >
                                ⚡ {eff}
                            </div>
                        ))}
                    </div>
                </div>
            )}
        </div>
    );
}
