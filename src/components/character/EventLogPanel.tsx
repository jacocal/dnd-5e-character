"use client";

import React from "react";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Badge } from "@/components/ui/badge";
import { History, Swords, Flame, Dices, Heart, Moon, Zap, Compass } from "lucide-react";
import { cn } from "@/lib/utils";
import { getDamageTypeBadgeClass } from "@/components/character/rollComposerDice";

function parseEventOutcome(evt: any): any | null {
    const raw = evt?.payload ?? evt?.payloadJson;
    if (!raw) return null;
    if (typeof raw === "object") return raw;
    if (typeof raw === "string") {
        try {
            return JSON.parse(raw);
        } catch {
            return null;
        }
    }
    return null;
}

export function EventLogPanel({
    events,
    embedded = false
}: {
    events: any[];
    embedded?: boolean;
}) {
    const safeEvents = events || [];

    const getIcon = (type: string) => {
        switch (type) {
            case "attack":
                return <Swords className="w-3.5 h-3.5 text-amber-500 shrink-0" />;
            case "spell_cast":
                return <Flame className="w-3.5 h-3.5 text-purple-500 shrink-0" />;
            case "heal":
                return <Heart className="w-3.5 h-3.5 text-emerald-500 shrink-0" />;
            case "damage":
                return <Zap className="w-3.5 h-3.5 text-red-500 shrink-0" />;
            case "rest":
                return <Moon className="w-3.5 h-3.5 text-indigo-400 shrink-0" />;
            case "quest":
                return <Compass className="w-3.5 h-3.5 text-amber-400 shrink-0" />;
            default:
                return <Dices className="w-3.5 h-3.5 text-blue-500 shrink-0" />;
        }
    };

    const body =
        safeEvents.length === 0 ? (
            <div className="text-xs text-muted-foreground italic py-8 text-center">
                Tap any Skill, Save, Initiative, Attack, or Spell to roll and log activity.
            </div>
        ) : (
            <ScrollArea className={embedded ? "h-[calc(100dvh-8.5rem)] pr-3" : "h-56 pr-2"}>
                <div className="space-y-2">
                    {safeEvents.map((evt: any, idx: number) => {
                        const outcome = parseEventOutcome(evt);
                        const parts: any[] = Array.isArray(outcome?.damageParts) ? outcome.damageParts : [];
                        const hasStructuredParts = parts.length > 0;
                        return (
                            <div
                                key={evt.id || idx}
                                className="p-2.5 rounded-xl bg-muted/50 border border-border/70 text-xs space-y-1.5"
                            >
                                <div className="flex items-center justify-between gap-2">
                                    <div className="flex items-center gap-1.5 font-semibold text-foreground truncate">
                                        {getIcon(evt.eventType)}
                                        <span className="truncate">{evt.title}</span>
                                        {outcome?.isCriticalHit && (
                                            <Badge className="bg-amber-500 text-slate-950 font-black text-[9px] h-4 px-1">
                                                CRIT
                                            </Badge>
                                        )}
                                    </div>
                                    <div className="flex items-center gap-1.5 shrink-0">
                                        {hasStructuredParts && outcome?.totalD20Result != null && (
                                            <span className="text-[10px] font-mono font-bold px-1.5 py-0.5 rounded bg-background border border-border text-foreground">
                                                Hit {outcome.totalD20Result}
                                            </span>
                                        )}
                                        {hasStructuredParts && Number(outcome?.totalDamage || 0) > 0 ? (
                                            <span className="text-[10px] font-mono font-bold px-1.5 py-0.5 rounded bg-amber-500/15 border border-amber-500/40 text-amber-700 dark:text-amber-300">
                                                {outcome.totalDamage} dmg
                                            </span>
                                        ) : (
                                            <span className="text-[9px] text-muted-foreground font-mono uppercase">
                                                {evt.eventType}
                                            </span>
                                        )}
                                    </div>
                                </div>

                                {hasStructuredParts ? (
                                    <div className="space-y-1">
                                        {parts.map((part: any, pIdx: number) => {
                                            const rolls: number[] = Array.isArray(part.rolledValues)
                                                ? part.rolledValues
                                                : [];
                                            const flat = Number(part.flatBonus || 0);
                                            return (
                                                <div
                                                    key={pIdx}
                                                    className="flex items-center justify-between gap-2 px-2 py-1 rounded-md bg-background/70 border border-border/60 text-[11px]"
                                                >
                                                    <div className="min-w-0 flex-1 flex items-center gap-1 flex-wrap">
                                                        <span className="font-medium text-foreground truncate">
                                                            {part.source}
                                                        </span>
                                                        {rolls.length > 0 && (
                                                            <span className="font-mono text-[10px] text-muted-foreground">
                                                                [{rolls.join("+")}]
                                                                {flat !== 0 ? (flat > 0 ? `+${flat}` : flat) : ""}
                                                            </span>
                                                        )}
                                                    </div>
                                                    <div className="flex items-center gap-1 shrink-0">
                                                        <span className="font-mono font-bold text-foreground tabular-nums">
                                                            {part.subtotal}
                                                        </span>
                                                        <span
                                                            className={cn(
                                                                "text-[9px] px-1 py-0.2 rounded border capitalize",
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
                                ) : (
                                    evt.summary && (
                                        <div className="text-[11px] text-muted-foreground font-mono leading-snug break-words">
                                            {evt.summary}
                                        </div>
                                    )
                                )}
                            </div>
                        );
                    })}
                </div>
            </ScrollArea>
        );

    if (embedded) {
        return <div className="space-y-3">{body}</div>;
    }

    return (
        <div className="bg-card p-4 rounded-xl shadow-xs border border-border">
            <div className="flex items-center justify-between mb-3">
                <div className="flex items-center gap-2">
                    <History className="w-4 h-4 text-indigo-500" />
                    <h2 className="text-xs font-bold uppercase text-muted-foreground tracking-wider">
                        Action &amp; Roll Log
                    </h2>
                </div>
                <Badge variant="secondary" className="text-[10px] font-mono">
                    {safeEvents.length} events
                </Badge>
            </div>
            {body}
        </div>
    );
}
