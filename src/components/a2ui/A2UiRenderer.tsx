"use client";

import React from "react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
    Swords,
    Sparkles,
    Shield,
    Dices,
    BookOpen,
    Zap,
    Target,
    CheckCircle2,
    AlertTriangle,
    ArrowUpRight,
    Compass,
    Plus,
    ScrollText,
    Trophy,
    MapPin,
    UserCheck,
    Hammer,
    EyeOff,
    Loader2
} from "lucide-react";
import { cn } from "@/lib/utils";

export interface A2UiSurfacePayload {
    surfaceId: string;
    componentType:
        | "TacticalActionAdvisorCard"
        | "RollHelperCard"
        | "StatBreakdownCard"
        | "SpellPrepAdvisorCard"
        | "QuestTacticalAdvisorCard"
        | "BulkItemForgeCard"
        | "DmQuestDraftCard"
        | string;
    title: string;
    subtitle?: string | null;
    data: Record<string, any>;
}

interface A2UiRendererProps {
    surface: A2UiSurfacePayload;
    onOpenRollComposer?: (rollRequest: any) => void;
    onQuickSimulatedRoll?: (rollRequest: any) => void;
    onLearnAndPrepareSpell?: (spellId: string) => void;
    onAddQuestObjective?: (questId: number, description: string) => void;
    onAddQuestLog?: (questId: number, content: string) => void;
    onCreateExtractedQuest?: (questData: {
        title: string;
        description?: string;
        category?: string;
        giver?: string;
        location?: string;
        rewardXp?: number;
        rewardGp?: number;
        objectives?: string[];
    }) => void;
    dmPlayers?: Array<{ id: number; name: string; classSummary?: string }>;
    onCommitBulkItems?: (
        items: any[],
        assignToCharacterIds: number[],
        isIdentified?: boolean
    ) => Promise<{ createdCount: number; assignedCount: number } | void>;
    onDispatchDmQuest?: (
        targetIds: number[],
        questData: {
            title: string;
            category?: string;
            giver?: string;
            location?: string;
            rewardXp?: number;
            rewardGp?: number;
            description?: string;
            objectives?: string[];
        }
    ) => Promise<void> | void;
}

export function A2UiRenderer({
    surface,
    onOpenRollComposer = () => {},
    onQuickSimulatedRoll = () => {},
    onLearnAndPrepareSpell,
    onAddQuestObjective,
    onAddQuestLog,
    onCreateExtractedQuest,
    dmPlayers = [],
    onCommitBulkItems,
    onDispatchDmQuest
}: A2UiRendererProps) {
    switch (surface.componentType) {
        case "TacticalActionAdvisorCard":
            return (
                <TacticalActionAdvisorCard
                    surface={surface}
                    onOpenRollComposer={onOpenRollComposer}
                    onQuickSimulatedRoll={onQuickSimulatedRoll}
                />
            );
        case "RollHelperCard":
            return (
                <RollHelperCard
                    surface={surface}
                    onOpenRollComposer={onOpenRollComposer}
                    onQuickSimulatedRoll={onQuickSimulatedRoll}
                />
            );
        case "StatBreakdownCard":
            return <StatBreakdownCard surface={surface} />;
        case "SpellPrepAdvisorCard":
            return (
                <SpellPrepAdvisorCard
                    surface={surface}
                    onLearnAndPrepareSpell={onLearnAndPrepareSpell}
                />
            );
        case "QuestTacticalAdvisorCard":
            return (
                <QuestTacticalAdvisorCard
                    surface={surface}
                    onOpenRollComposer={onOpenRollComposer}
                    onQuickSimulatedRoll={onQuickSimulatedRoll}
                    onLearnAndPrepareSpell={onLearnAndPrepareSpell}
                    onAddQuestObjective={onAddQuestObjective}
                    onAddQuestLog={onAddQuestLog}
                    onCreateExtractedQuest={onCreateExtractedQuest}
                />
            );
        case "BulkItemForgeCard":
            return (
                <BulkItemForgeCard
                    surface={surface}
                    dmPlayers={dmPlayers}
                    onCommitBulkItems={onCommitBulkItems}
                />
            );
        case "DmQuestDraftCard":
            return (
                <DmQuestDraftCard
                    surface={surface}
                    dmPlayers={dmPlayers}
                    onDispatchDmQuest={onDispatchDmQuest}
                />
            );
        default:
            return null;
    }
}

function TacticalActionAdvisorCard({
    surface,
    onOpenRollComposer,
    onQuickSimulatedRoll
}: {
    surface: A2UiSurfacePayload;
    onOpenRollComposer: (req: any) => void;
    onQuickSimulatedRoll: (req: any) => void;
}) {
    const options: any[] = surface.data?.options || [];
    const hpPercent: number = surface.data?.hpPercent ?? 100;
    const targetAc: number = surface.data?.targetAc ?? 15;

    return (
        <Card className="border-border bg-card text-foreground shadow-lg overflow-hidden">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                        <Target className="w-4 h-4 text-primary shrink-0" />
                        <CardTitle className="text-xs font-bold uppercase tracking-wider text-primary">
                            {surface.title}
                        </CardTitle>
                    </div>
                    <Badge variant="outline" className="text-[10px] border-primary/30 text-primary bg-primary/10">
                        A2UI Advisor
                    </Badge>
                </div>
                {surface.subtitle && (
                    <p className={cn(
                        "text-[11px] mt-1 flex items-center gap-1.5",
                        hpPercent <= 35 ? "text-amber-800 dark:text-amber-300 font-medium" : "text-muted-foreground"
                    )}>
                        {hpPercent <= 35 && <AlertTriangle className="w-3.5 h-3.5 text-amber-700 dark:text-amber-400 shrink-0" />}
                        {surface.subtitle}
                    </p>
                )}
            </CardHeader>
            <CardContent className="p-2.5 space-y-2">
                {options.length === 0 ? (
                    <div className="text-xs text-muted-foreground italic p-2 text-center">
                        No offensive actions or prepared attack spells found. Equip a weapon or prepare a spell.
                    </div>
                ) : (
                    options.map((opt, idx) => (
                        <div
                            key={opt.id || idx}
                            className={cn(
                                "p-2.5 rounded-lg border transition-all",
                                idx === 0
                                    ? "bg-primary/8 border-primary/35 shadow-sm"
                                    : "bg-background/70 border-border hover:border-input"
                            )}
                        >
                            <div className="flex items-start justify-between gap-2">
                                <div className="min-w-0">
                                    <div className="flex items-center gap-1.5 flex-wrap">
                                        <span className={cn(
                                            "text-[10px] font-black px-1.5 py-0.5 rounded",
                                            idx === 0
                                                ? "bg-amber-500 text-slate-950"
                                                : "bg-muted text-muted-foreground"
                                        )}>
                                            #{opt.rank || idx + 1}
                                        </span>
                                        <span className="font-bold text-xs text-foreground truncate">
                                            {opt.name}
                                        </span>
                                        <Badge variant="secondary" className="text-[9px] h-4 px-1.5 bg-muted text-muted-foreground">
                                            {opt.actionCost}
                                        </Badge>
                                        {opt.isConcentration && (
                                            <Badge className="text-[9px] h-4 px-1.5 bg-primary/10 text-primary border border-primary/30 font-semibold">
                                                ⚡ Concentration
                                            </Badge>
                                        )}
                                    </div>
                                    <div className="text-[11px] text-muted-foreground mt-1 font-mono">
                                        {opt.summary}
                                    </div>
                                    {opt.recommendedRiders && opt.recommendedRiders.length > 0 && (
                                        <div className="flex flex-wrap gap-1 mt-1.5">
                                            {opt.recommendedRiders.map((r: string) => (
                                                <span
                                                    key={r}
                                                    className="text-[9px] px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-800 dark:text-amber-300 border border-border font-semibold flex items-center gap-1"
                                                >
                                                    <Zap className="w-2.5 h-2.5" />
                                                    {r}
                                                </span>
                                            ))}
                                        </div>
                                    )}
                                </div>

                                <div className="text-right shrink-0">
                                    <div className="text-sm font-black text-emerald-700 dark:text-emerald-400 font-mono leading-none">
                                        {opt.expectedDamage} <span className="text-[9px] font-normal text-muted-foreground">DPR</span>
                                    </div>
                                    <div className="text-[10px] text-muted-foreground mt-0.5">
                                        {opt.hitOrSuccessChancePct}% vs AC {targetAc}
                                    </div>
                                </div>
                            </div>

                            <div className="flex items-center justify-end gap-1.5 mt-2 pt-2 border-t border-border">
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-6 text-[10px] px-2 border-input bg-card hover:bg-muted text-foreground"
                                    onClick={() => onOpenRollComposer(opt.rollRequest)}
                                >
                                    <ArrowUpRight className="w-3 h-3 mr-1" />
                                    Composer / Physical Dice
                                </Button>
                                <Button
                                    size="sm"
                                    className="h-6 text-[10px] px-2.5 bg-primary hover:bg-primary/90 text-primary-foreground"
                                    onClick={() => onQuickSimulatedRoll(opt.rollRequest)}
                                >
                                    <Dices className="w-3 h-3 mr-1" />
                                    Auto-Roll
                                </Button>
                            </div>
                        </div>
                    ))
                )}
            </CardContent>
        </Card>
    );
}

function RollHelperCard({
    surface,
    onOpenRollComposer,
    onQuickSimulatedRoll
}: {
    surface: A2UiSurfacePayload;
    onOpenRollComposer: (req: any) => void;
    onQuickSimulatedRoll: (req: any) => void;
}) {
    const rollRequest = surface.data?.rollRequest;
    const modifier = surface.data?.modifier ?? 0;

    return (
        <Card className="border-border bg-card text-foreground shadow-md">
            <CardHeader className="p-3 pb-2 border-b border-border flex flex-row items-center justify-between">
                <div className="flex items-center gap-2">
                    <Dices className="w-4 h-4 text-amber-700 dark:text-amber-400" />
                    <div>
                        <CardTitle className="text-xs font-bold text-amber-800 dark:text-amber-800 dark:text-amber-300">{surface.title}</CardTitle>
                        {surface.subtitle && <p className="text-[10px] text-muted-foreground">{surface.subtitle}</p>}
                    </div>
                </div>
                <span className="text-base font-black font-mono text-amber-700 dark:text-amber-400">
                    {modifier >= 0 ? `+${modifier}` : modifier}
                </span>
            </CardHeader>
            <CardContent className="p-2.5 flex items-center justify-end gap-2">
                <Button
                    size="sm"
                    variant="outline"
                    className="h-7 text-xs border-input bg-background text-foreground hover:bg-muted"
                    onClick={() => rollRequest && onOpenRollComposer(rollRequest)}
                >
                    Physical Dice / Riders
                </Button>
                <Button
                    size="sm"
                    className="h-7 text-xs bg-amber-600 hover:bg-amber-500 text-white"
                    onClick={() => rollRequest && onQuickSimulatedRoll(rollRequest)}
                >
                    <Dices className="w-3.5 h-3.5 mr-1" />
                    Roll Now
                </Button>
            </CardContent>
        </Card>
    );
}

function StatBreakdownCard({ surface }: { surface: A2UiSurfacePayload }) {
    const d = surface.data || {};
    const acSources: Array<{ label: string; value: string }> = d.acSources || [];

    return (
        <Card className="border-border bg-card text-foreground shadow-md">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                        <Shield className="w-4 h-4 text-emerald-700 dark:text-emerald-400" />
                        <CardTitle className="text-xs font-bold uppercase tracking-wider text-emerald-800 dark:text-emerald-800 dark:text-emerald-300">
                            {surface.title}
                        </CardTitle>
                    </div>
                    <Badge variant="outline" className="text-[10px] border-border text-emerald-800 dark:text-emerald-300">
                        A2UI Stats
                    </Badge>
                </div>
            </CardHeader>
            <CardContent className="p-3 space-y-2.5 text-xs">
                <div className="grid grid-cols-3 gap-2 text-center">
                    <div className="p-2 rounded bg-background border border-border">
                        <div className="text-[10px] text-muted-foreground uppercase">Armor Class</div>
                        <div className="text-lg font-black text-emerald-700 dark:text-emerald-400">{d.armorClass}</div>
                    </div>
                    <div className="p-2 rounded bg-background border border-border">
                        <div className="text-[10px] text-muted-foreground uppercase">Initiative</div>
                        <div className="text-lg font-black text-primary">
                            {d.initiativeBonus >= 0 ? `+${d.initiativeBonus}` : d.initiativeBonus}
                        </div>
                    </div>
                    <div className="p-2 rounded bg-background border border-border">
                        <div className="text-[10px] text-muted-foreground uppercase">Proficiency</div>
                        <div className="text-lg font-black text-amber-700 dark:text-amber-400">+{d.proficiencyBonus}</div>
                    </div>
                </div>

                {acSources.length > 0 && (
                    <div className="p-2 rounded bg-background/80 border border-border space-y-1">
                        <div className="text-[10px] font-bold uppercase text-muted-foreground">AC Formula Sources</div>
                        {acSources.map((src, i) => (
                            <div key={i} className="flex justify-between text-[11px]">
                                <span className="text-muted-foreground">{src.label}</span>
                                <span className="font-mono font-bold text-emerald-800 dark:text-emerald-300">{src.value}</span>
                            </div>
                        ))}
                    </div>
                )}

                {d.spellcastingAbility && (
                    <div className="flex items-center justify-between p-2 rounded bg-muted/50 border border-border text-[11px]">
                        <span className="text-primary font-medium">
                            Spellcasting ({d.spellcastingAbility})
                        </span>
                        <span className="font-mono font-bold text-primary">
                            DC {d.spellSaveDc} • +{d.spellAttackBonus} Hit
                        </span>
                    </div>
                )}
            </CardContent>
        </Card>
    );
}

function SpellPrepAdvisorCard({
    surface,
    onLearnAndPrepareSpell
}: {
    surface: A2UiSurfacePayload;
    onLearnAndPrepareSpell?: (spellId: string) => void;
}) {
    const d = surface.data || {};
    const alwaysPrepared: any[] = d.alwaysPreparedSpells || [];
    const recommended: any[] = d.recommendedSpells || [];

    return (
        <Card className="border-border bg-card text-foreground shadow-md">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                        <BookOpen className="w-4 h-4 text-primary" />
                        <CardTitle className="text-xs font-bold uppercase tracking-wider text-primary">
                            {surface.title}
                        </CardTitle>
                    </div>
                    <Badge variant="outline" className="text-[10px] border-border text-primary">
                        {d.preparedCount ?? 0} / {d.maxPreparedSpells ?? 0} Prepared
                    </Badge>
                </div>
                {surface.subtitle && <p className="text-[10px] text-muted-foreground mt-1">{surface.subtitle}</p>}
            </CardHeader>
            <CardContent className="p-3 space-y-3 text-xs">
                {alwaysPrepared.length > 0 && (
                    <div className="space-y-1">
                        <div className="text-[10px] font-bold uppercase text-primary">
                            Auto-Granted Always-Prepared Spells
                        </div>
                        <div className="flex flex-wrap gap-1.5">
                            {alwaysPrepared.map((sp) => (
                                <span
                                    key={sp.id}
                                    className="text-[10px] px-2 py-0.5 rounded-full bg-primary/10 border border-primary/30 text-primary flex items-center gap-1"
                                >
                                    <CheckCircle2 className="w-3 h-3 text-primary" />
                                    {sp.name}
                                    <span className="text-[9px] text-primary">({sp.source})</span>
                                </span>
                            ))}
                        </div>
                    </div>
                )}

                {recommended.length > 0 && (
                    <div className="space-y-1.5">
                        <div className="text-[10px] font-bold uppercase text-muted-foreground">
                            Recommended Class Spells to Prepare
                        </div>
                        {recommended.map((sp) => (
                            <div
                                key={sp.id}
                                className="flex items-center justify-between p-2 rounded bg-background/80 border border-border"
                            >
                                <div className="min-w-0">
                                    <div className="font-semibold text-foreground flex items-center gap-1.5">
                                        <span>{sp.name}</span>
                                        <span className="text-[10px] text-muted-foreground font-mono">Lvl {sp.level}</span>
                                    </div>
                                    <div className="text-[10px] text-muted-foreground">
                                        {sp.school} • {sp.damageSummary}
                                    </div>
                                </div>
                                {onLearnAndPrepareSpell && (
                                    <Button
                                        size="sm"
                                        variant="outline"
                                        className="h-6 text-[10px] px-2 border-primary/30 text-primary hover:bg-primary/10"
                                        onClick={() => onLearnAndPrepareSpell(sp.id)}
                                    >
                                        + Prepare
                                    </Button>
                                )}
                            </div>
                        ))}
                    </div>
                )}
            </CardContent>
        </Card>
    );
}

function QuestTacticalAdvisorCard({
    surface,
    onOpenRollComposer,
    onQuickSimulatedRoll,
    onLearnAndPrepareSpell,
    onAddQuestObjective,
    onAddQuestLog,
    onCreateExtractedQuest
}: {
    surface: A2UiSurfacePayload;
    onOpenRollComposer: (req: any) => void;
    onQuickSimulatedRoll: (req: any) => void;
    onLearnAndPrepareSpell?: (spellId: string) => void;
    onAddQuestObjective?: (questId: number, description: string) => void;
    onAddQuestLog?: (questId: number, content: string) => void;
    onCreateExtractedQuest?: (questData: any) => void;
}) {
    const d = surface.data || {};
    const questId: number = d.questId || 0;
    const recommendedSkills: any[] = d.recommendedSkills || [];
    const recommendedTools: any[] = d.recommendedTools || [];
    const suggestedObjectives: string[] = d.suggestedObjectives || [];
    const suggestedChronicleEntry: string | undefined = d.suggestedChronicleEntry;
    const extractedQuest: any = d.extractedQuest;
    const [addedObjs, setAddedObjs] = React.useState<Record<string, boolean>>({});
    const [loggedBrief, setLoggedBrief] = React.useState(false);
    const [createdQuestDone, setCreatedQuestDone] = React.useState(false);

    return (
        <Card className="border-border bg-card text-foreground shadow-lg overflow-hidden">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                        <Compass className="w-4 h-4 text-amber-700 dark:text-amber-400 shrink-0" />
                        <CardTitle className="text-xs font-bold uppercase tracking-wider text-amber-800 dark:text-amber-800 dark:text-amber-300 truncate">
                            {surface.title}
                        </CardTitle>
                    </div>
                    <Badge variant="outline" className="text-[10px] border-border text-amber-800 dark:text-amber-300 bg-amber-500/12 shrink-0">
                        A2UI Quest Co-Pilot
                    </Badge>
                </div>
                {surface.subtitle && (
                    <p className="text-[10px] text-muted-foreground mt-1 flex flex-wrap items-center gap-2">
                        {surface.subtitle}
                    </p>
                )}
                {(d.rewardXp > 0 || d.rewardGp > 0 || d.rewardNotes) && (
                    <div className="flex flex-wrap items-center gap-1.5 mt-1.5">
                        {d.rewardXp > 0 && (
                            <span className="text-[9px] font-mono font-bold px-1.5 py-0.5 rounded bg-primary/10 text-primary border border-border">
                                +{d.rewardXp} XP
                            </span>
                        )}
                        {d.rewardGp > 0 && (
                            <span className="text-[9px] font-mono font-bold px-1.5 py-0.5 rounded bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-border">
                                +{d.rewardGp} GP
                            </span>
                        )}
                        {d.rewardNotes && (
                            <span className="text-[9px] px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-800 dark:text-emerald-300 border border-border">
                                🎁 {d.rewardNotes}
                            </span>
                        )}
                    </div>
                )}
            </CardHeader>

            <CardContent className="p-3 space-y-3 text-xs">
                {/* 1. Extracted Quest Blueprint (When Note-to-Quest Extractor is used) */}
                {extractedQuest && onCreateExtractedQuest && (
                    <div className="p-2.5 rounded-xl bg-amber-500/10 border border-amber-500/40 space-y-2">
                        <div className="flex items-center justify-between gap-2">
                            <span className="text-[10px] font-bold uppercase text-amber-800 dark:text-amber-300 flex items-center gap-1">
                                <Sparkles className="w-3 h-3" />
                                Extracted Quest Blueprint
                            </span>
                            <Badge className="bg-amber-500/20 text-amber-800 dark:text-amber-800 dark:text-amber-300 border-border text-[9px] uppercase">
                                {extractedQuest.category || "main"}
                            </Badge>
                        </div>
                        <div className="font-bold text-foreground text-xs">{extractedQuest.title}</div>
                        <div className="flex flex-wrap gap-2 text-[10px] text-muted-foreground">
                            {extractedQuest.giver && (
                                <span className="flex items-center gap-1">
                                    <UserCheck className="w-3 h-3 text-amber-700 dark:text-amber-400" />
                                    {extractedQuest.giver}
                                </span>
                            )}
                            {extractedQuest.location && (
                                <span className="flex items-center gap-1">
                                    <MapPin className="w-3 h-3 text-primary" />
                                    {extractedQuest.location}
                                </span>
                            )}
                            {extractedQuest.rewardXp > 0 && (
                                <span className="text-primary font-mono">+{extractedQuest.rewardXp} XP</span>
                            )}
                            {extractedQuest.rewardGp > 0 && (
                                <span className="text-amber-800 dark:text-amber-300 font-mono">+{extractedQuest.rewardGp} GP</span>
                            )}
                        </div>
                        <Button
                            size="sm"
                            disabled={createdQuestDone}
                            className="w-full h-7 text-[11px] bg-amber-600 hover:bg-amber-500 text-white font-bold"
                            onClick={() => {
                                onCreateExtractedQuest(extractedQuest);
                                setCreatedQuestDone(true);
                            }}
                        >
                            {createdQuestDone ? (
                                <>
                                    <CheckCircle2 className="w-3.5 h-3.5 mr-1" />
                                    Created Quest in Quest Log!
                                </>
                            ) : (
                                <>
                                    <Plus className="w-3.5 h-3.5 mr-1" />
                                    Create Quest with {(extractedQuest.objectives || []).length} Objectives
                                </>
                            )}
                        </Button>
                    </div>
                )}

                {/* 2. Best Character Skill Checks for Quest Objectives */}
                {recommendedSkills.length > 0 && (
                    <div className="space-y-1.5">
                        <div className="text-[10px] font-bold uppercase text-amber-800 dark:text-amber-300 flex items-center justify-between">
                            <span>Recommended Objective Skill Checks</span>
                            <span className="text-[9px] text-muted-foreground font-normal">1-Click Auto-Roll or Composer</span>
                        </div>
                        <div className="grid grid-cols-1 gap-1.5">
                            {recommendedSkills.map((sk) => (
                                <div
                                    key={sk.key}
                                    className="p-2 rounded-lg bg-background/80 border border-border flex items-center justify-between gap-2"
                                >
                                    <div className="min-w-0">
                                        <div className="flex items-center gap-1.5 flex-wrap">
                                            <span className="font-bold text-foreground">{sk.name}</span>
                                            <span className="text-[10px] font-mono font-bold text-amber-700 dark:text-amber-400">
                                                {sk.modifier >= 0 ? `+${sk.modifier}` : sk.modifier}
                                            </span>
                                            <span className="text-[9px] px-1.5 py-0.2 rounded bg-muted text-muted-foreground font-mono">
                                                Passive {sk.passive}
                                            </span>
                                            {sk.isExpertise && (
                                                <Badge className="text-[8px] h-3.5 px-1 bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/40">
                                                    EXP
                                                </Badge>
                                            )}
                                            {!sk.isExpertise && sk.isProficient && (
                                                <Badge className="text-[8px] h-3.5 px-1 bg-primary/10 text-primary border border-primary/35">
                                                    PROF
                                                </Badge>
                                            )}
                                        </div>
                                        <div className="text-[10px] text-muted-foreground truncate">{sk.reason}</div>
                                    </div>
                                    <div className="flex items-center gap-1 shrink-0">
                                        <Button
                                            size="sm"
                                            variant="outline"
                                            className="h-6 text-[10px] px-2 border-input bg-card hover:bg-muted text-foreground"
                                            onClick={() => sk.rollRequest && onOpenRollComposer(sk.rollRequest)}
                                            title={`Open ${sk.name} Check (DC ${sk.suggestedDc}) in Roll Composer`}
                                        >
                                            🎲 DC {sk.suggestedDc}
                                        </Button>
                                        <Button
                                            size="sm"
                                            className="h-6 text-[10px] px-2 bg-amber-600 hover:bg-amber-500 text-white"
                                            onClick={() => sk.rollRequest && onQuickSimulatedRoll(sk.rollRequest)}
                                            title={`Instant Auto-Roll ${sk.name}`}
                                        >
                                            ⚡ Roll
                                        </Button>
                                    </div>
                                </div>
                            ))}
                        </div>
                    </div>
                )}

                {/* 3. Recommended Spells, Rituals & Class Features for the Quest */}
                {recommendedTools.length > 0 && (
                    <div className="space-y-1.5">
                        <div className="text-[10px] font-bold uppercase text-primary">
                            Quest Utility Spells, Rituals &amp; Class Features
                        </div>
                        <div className="space-y-1">
                            {recommendedTools.slice(0, 4).map((tool, i) => (
                                <div
                                    key={tool.id || i}
                                    className="p-2 rounded-lg bg-background/70 border border-border flex items-center justify-between gap-2"
                                >
                                    <div className="min-w-0">
                                        <div className="flex items-center gap-1.5">
                                            <span className="font-semibold text-foreground">{tool.name}</span>
                                            <Badge variant="outline" className="text-[9px] h-4 px-1 border-border text-primary">
                                                {tool.type}
                                            </Badge>
                                        </div>
                                        <div className="text-[10px] text-muted-foreground line-clamp-1 mt-0.5">{tool.summary}</div>
                                    </div>
                                    {tool.spellId && !tool.prepared && onLearnAndPrepareSpell && (
                                        <Button
                                            size="sm"
                                            variant="outline"
                                            className="h-6 text-[10px] px-2 border-primary/30 text-primary hover:bg-primary/10 shrink-0"
                                            onClick={() => onLearnAndPrepareSpell(tool.spellId)}
                                        >
                                            + Prepare
                                        </Button>
                                    )}
                                </div>
                            ))}
                        </div>
                    </div>
                )}

                {/* 4. Suggested Sub-Objectives with 1-Click Append to Quest */}
                {suggestedObjectives.length > 0 && questId > 0 && onAddQuestObjective && (
                    <div className="space-y-1.5 pt-1 border-t border-border">
                        <div className="text-[10px] font-bold uppercase text-emerald-800 dark:text-emerald-300 flex items-center justify-between">
                            <span>AI Suggested Sub-Objectives</span>
                            <span className="text-[9px] text-muted-foreground font-normal">Click + to append to quest</span>
                        </div>
                        <div className="space-y-1">
                            {suggestedObjectives.map((objText, idx) => {
                                const isAdded = !!addedObjs[objText];
                                return (
                                    <div
                                        key={idx}
                                        className="p-2 rounded-lg bg-background/80 border border-border flex items-center justify-between gap-2"
                                    >
                                        <span className="text-[11px] text-foreground leading-snug">{objText}</span>
                                        <Button
                                            size="sm"
                                            variant={isAdded ? "secondary" : "outline"}
                                            disabled={isAdded}
                                            className="h-6 text-[10px] px-2 shrink-0 border-emerald-500/40 text-emerald-800 dark:text-emerald-300 hover:bg-emerald-500/10"
                                            onClick={() => {
                                                onAddQuestObjective(questId, objText);
                                                setAddedObjs((prev) => ({ ...prev, [objText]: true }));
                                            }}
                                        >
                                            {isAdded ? "Added ✓" : "+ Objective"}
                                        </Button>
                                    </div>
                                );
                            })}
                        </div>
                    </div>
                )}

                {/* 5. 1-Click Save Tactical Brief to Quest Chronicle */}
                {suggestedChronicleEntry && questId > 0 && onAddQuestLog && (
                    <div className="pt-1 flex justify-end">
                        <Button
                            size="sm"
                            variant="outline"
                            disabled={loggedBrief}
                            className="h-6 text-[10px] px-2.5 border-primary/35 text-primary hover:bg-primary/10"
                            onClick={() => {
                                onAddQuestLog(questId, suggestedChronicleEntry);
                                setLoggedBrief(true);
                            }}
                        >
                            <ScrollText className="w-3 h-3 mr-1" />
                            {loggedBrief ? "Saved to Quest Chronicle ✓" : "Save Brief to Quest Chronicle"}
                        </Button>
                    </div>
                )}
            </CardContent>
        </Card>
    );
}

function BulkItemForgeCard({
    surface,
    dmPlayers,
    onCommitBulkItems
}: {
    surface: A2UiSurfacePayload;
    dmPlayers: Array<{ id: number; name: string; classSummary?: string }>;
    onCommitBulkItems?: (
        items: any[],
        assignToCharacterIds: number[],
        isIdentified?: boolean
    ) => Promise<{ createdCount: number; assignedCount: number } | void>;
}) {
    const rawEntries: Array<{ item: any; engineBadges?: string[] }> = surface.data?.items || [];
    const [draftItems, setDraftItems] = React.useState<any[]>(() => rawEntries.map((e) => ({ ...e.item })));
    const [selectedIdx, setSelectedIdx] = React.useState<Record<number, boolean>>(() => {
        const init: Record<number, boolean> = {};
        rawEntries.forEach((_, i) => {
            init[i] = true;
        });
        return init;
    });
    const [assignMode, setAssignMode] = React.useState<string>("catalog");
    const [dropUnidentified, setDropUnidentified] = React.useState<boolean>(true);
    const [isCommitting, setIsCommitting] = React.useState(false);
    const [commitSummary, setCommitSummary] = React.useState<string | null>(null);

    const selectedItems = draftItems.filter((_, i) => !!selectedIdx[i]);

    const handleCommit = async () => {
        if (!onCommitBulkItems || selectedItems.length === 0 || isCommitting) return;
        setIsCommitting(true);
        try {
            const targetIds =
                assignMode === "catalog"
                    ? []
                    : assignMode === "all"
                    ? dmPlayers.map((p) => p.id)
                    : [parseInt(assignMode, 10)].filter((n) => !isNaN(n));
            const res = await onCommitBulkItems(
                selectedItems,
                targetIds,
                dropUnidentified ? false : true
            );
            const cCount = res?.createdCount ?? selectedItems.length;
            const aCount = res?.assignedCount ?? targetIds.length;
            setCommitSummary(
                aCount > 0
                    ? `Forged ${cCount} item${cCount === 1 ? "" : "s"} & delivered to ${aCount} hero${aCount === 1 ? "" : "es"}!`
                    : `Saved ${cCount} item${cCount === 1 ? "" : "s"} into the Global Catalog!`
            );
        } finally {
            setIsCommitting(false);
        }
    };

    const updateDraft = (idx: number, patch: Record<string, any>) => {
        setDraftItems((prev) => prev.map((it, i) => (i === idx ? { ...it, ...patch } : it)));
    };

    return (
        <Card className="border-amber-500/40 bg-card text-foreground shadow-lg overflow-hidden">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                        <Hammer className="w-4 h-4 text-amber-700 dark:text-amber-400 shrink-0" />
                        <CardTitle className="text-xs font-bold uppercase tracking-wider text-amber-800 dark:text-amber-800 dark:text-amber-300 truncate">
                            {surface.title}
                        </CardTitle>
                    </div>
                    <Badge variant="outline" className="text-[10px] border-border text-amber-800 dark:text-amber-300 bg-amber-500/12 shrink-0">
                        A2UI Bulk Forge
                    </Badge>
                </div>
                {surface.subtitle && <p className="text-[10px] text-muted-foreground mt-1">{surface.subtitle}</p>}
            </CardHeader>

            <CardContent className="p-3 space-y-2.5 text-xs">
                <div className="flex items-center justify-between gap-2 text-[10px] text-muted-foreground">
                    <span>
                        Selected: <strong className="text-amber-800 dark:text-amber-300">{selectedItems.length}</strong> / {draftItems.length} items
                    </span>
                    <div className="flex items-center gap-2">
                        <button
                            type="button"
                            className="underline hover:text-foreground"
                            onClick={() => {
                                const all: Record<number, boolean> = {};
                                draftItems.forEach((_, i) => (all[i] = true));
                                setSelectedIdx(all);
                            }}
                        >
                            Select All
                        </button>
                        <button
                            type="button"
                            className="underline hover:text-foreground"
                            onClick={() => setSelectedIdx({})}
                        >
                            None
                        </button>
                    </div>
                </div>

                {/* Forged Items List with Inline Editing & Engine Mechanics Badges */}
                <div className="space-y-2 max-h-[340px] overflow-y-auto pr-1">
                    {draftItems.map((item, idx) => {
                        const checked = !!selectedIdx[idx];
                        const badges: string[] = rawEntries[idx]?.engineBadges || [];
                        return (
                            <div
                                key={idx}
                                className={cn(
                                    "p-2.5 rounded-xl border transition-all space-y-1.5",
                                    checked
                                        ? "bg-background border-amber-500/40"
                                        : "bg-muted/40 border-border opacity-55"
                                )}
                            >
                                <div className="flex items-start gap-2">
                                    <input
                                        type="checkbox"
                                        checked={checked}
                                        onChange={() =>
                                            setSelectedIdx((prev) => ({ ...prev, [idx]: !prev[idx] }))
                                        }
                                        className="mt-1 accent-amber-500 cursor-pointer"
                                    />
                                    <div className="flex-1 min-w-0 space-y-1">
                                        <div className="flex items-center gap-1.5 flex-wrap">
                                            <input
                                                type="text"
                                                value={item.name || ""}
                                                onChange={(e) => updateDraft(idx, { name: e.target.value })}
                                                className="flex-1 min-w-[120px] bg-background border border-input focus:border-primary rounded px-1.5 py-0.5 text-xs font-bold text-foreground outline-none"
                                            />
                                            <select
                                                value={(item.rarity || "common").toLowerCase()}
                                                onChange={(e) => updateDraft(idx, { rarity: e.target.value })}
                                                className="bg-card border border-border rounded px-1.5 py-0.5 text-[10px] font-semibold text-amber-800 dark:text-amber-300 uppercase"
                                            >
                                                <option value="common">Common</option>
                                                <option value="uncommon">Uncommon</option>
                                                <option value="rare">Rare</option>
                                                <option value="very rare">Very Rare</option>
                                                <option value="legendary">Legendary</option>
                                            </select>
                                            <div className="flex items-center gap-0.5 bg-card border border-border rounded px-1.5 py-0.5">
                                                <input
                                                    type="number"
                                                    min={0}
                                                    value={item.costAmount ?? 0}
                                                    onChange={(e) =>
                                                        updateDraft(idx, {
                                                            costAmount: Math.max(0, parseInt(e.target.value, 10) || 0)
                                                        })
                                                    }
                                                    className="w-12 bg-transparent text-[10px] font-mono text-amber-800 dark:text-amber-300 text-right outline-none"
                                                />
                                                <span className="text-[9px] text-muted-foreground">gp</span>
                                            </div>
                                        </div>

                                        {item.trueName && item.trueName !== item.name && (
                                            <div className="text-[10px] text-primary font-semibold">
                                                True Name: {item.trueName}
                                            </div>
                                        )}

                                        <div className="text-[10px] text-muted-foreground leading-snug">
                                            {item.trueEffect || item.description}
                                        </div>

                                        {badges.length > 0 && (
                                            <div className="flex flex-wrap gap-1 pt-0.5">
                                                {badges.map((b, bIdx) => (
                                                    <span
                                                        key={bIdx}
                                                        className="text-[9px] px-1.5 py-0.5 rounded bg-primary/10 text-primary border border-border font-semibold"
                                                    >
                                                        {b}
                                                    </span>
                                                ))}
                                            </div>
                                        )}
                                    </div>
                                </div>
                            </div>
                        );
                    })}
                </div>

                {/* Deployment Destination & Mystery Toggle */}
                <div className="pt-2 border-t border-border space-y-2">
                    <div className="flex items-center justify-between gap-2 flex-wrap">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">
                            Deploy To:
                        </label>
                        <select
                            value={assignMode}
                            onChange={(e) => setAssignMode(e.target.value)}
                            className="h-7 px-2 rounded bg-background border border-input text-[11px] text-foreground flex-1 max-w-[230px]"
                        >
                            <option value="catalog">Global Catalog Only (Assign Later)</option>
                            {dmPlayers.length > 0 && (
                                <option value="all">Catalog + Entire Party ({dmPlayers.length} Heroes)</option>
                            )}
                            {dmPlayers.map((p) => (
                                <option key={p.id} value={String(p.id)}>
                                    Catalog + Give to {p.name}
                                </option>
                            ))}
                        </select>
                    </div>

                    {assignMode !== "catalog" && (
                        <label className="flex items-center gap-2 text-[11px] text-amber-800 dark:text-amber-800 dark:text-amber-300 cursor-pointer">
                            <input
                                type="checkbox"
                                checked={dropUnidentified}
                                onChange={(e) => setDropUnidentified(e.target.checked)}
                                className="accent-amber-500"
                            />
                            <EyeOff className="w-3.5 h-3.5 text-amber-700 dark:text-amber-400" />
                            <span>Drop magic items Unidentified (players discover via Identify / play!)</span>
                        </label>
                    )}

                    {commitSummary ? (
                        <div className="p-2 rounded-lg bg-emerald-500/12 border border-emerald-500/50 text-emerald-800 dark:text-emerald-800 dark:text-emerald-300 text-[11px] font-semibold flex items-center gap-1.5">
                            <CheckCircle2 className="w-4 h-4 text-emerald-700 dark:text-emerald-400 shrink-0" />
                            <span>{commitSummary}</span>
                        </div>
                    ) : (
                        <Button
                            size="sm"
                            disabled={selectedItems.length === 0 || isCommitting || !onCommitBulkItems}
                            onClick={handleCommit}
                            className="w-full h-8 text-xs font-bold bg-amber-600 hover:bg-amber-500 text-white gap-1.5"
                        >
                            {isCommitting ? (
                                <>
                                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                                    Forging &amp; Saving...
                                </>
                            ) : (
                                <>
                                    <Hammer className="w-3.5 h-3.5" />
                                    Forge &amp; Deploy {selectedItems.length} Selected Item{selectedItems.length === 1 ? "" : "s"}
                                </>
                            )}
                        </Button>
                    )}
                </div>
            </CardContent>
        </Card>
    );
}

function DmQuestDraftCard({
    surface,
    dmPlayers,
    onDispatchDmQuest
}: {
    surface: A2UiSurfacePayload;
    dmPlayers: Array<{ id: number; name: string; classSummary?: string }>;
    onDispatchDmQuest?: (
        targetIds: number[],
        questData: {
            title: string;
            category?: string;
            giver?: string;
            location?: string;
            rewardXp?: number;
            rewardGp?: number;
            description?: string;
            objectives?: string[];
        }
    ) => Promise<void> | void;
}) {
    const data = surface.data || {};
    const [title, setTitle] = React.useState<string>(data.title || surface.title || "Untitled Quest");
    const [category, setCategory] = React.useState<string>(data.category || "side");
    const [giver, setGiver] = React.useState<string>(data.giver || "");
    const [location, setLocation] = React.useState<string>(data.location || "");
    const [rewardXp, setRewardXp] = React.useState<string>(String(data.rewardXp ?? 250));
    const [rewardGp, setRewardGp] = React.useState<string>(String(data.rewardGp ?? 75));
    const [description, setDescription] = React.useState<string>(data.description || "");
    const [objectivesText, setObjectivesText] = React.useState<string>(
        Array.isArray(data.objectives) ? data.objectives.join("\n") : ""
    );
    const [targetMode, setTargetMode] = React.useState<string>("all");
    const [isDispatching, setIsDispatching] = React.useState(false);
    const [dispatchedMsg, setDispatchedMsg] = React.useState<string | null>(null);

    const handleDispatch = async () => {
        if (!onDispatchDmQuest || !title.trim() || dmPlayers.length === 0) return;
        setIsDispatching(true);
        try {
            const targetIds =
                targetMode === "all"
                    ? dmPlayers.map((p) => p.id)
                    : [parseInt(targetMode, 10)].filter((n) => Number.isFinite(n));
            const objectives = objectivesText
                .split("\n")
                .map((l) => l.trim())
                .filter(Boolean);
            await onDispatchDmQuest(targetIds, {
                title: title.trim(),
                category,
                giver: giver.trim() || undefined,
                location: location.trim() || undefined,
                rewardXp: parseInt(rewardXp, 10) || 0,
                rewardGp: parseInt(rewardGp, 10) || 0,
                description: description.trim() || undefined,
                objectives
            });
            const recLabel =
                targetMode === "all"
                    ? `Entire Party (${targetIds.length} hero${targetIds.length === 1 ? "" : "es"})`
                    : dmPlayers.find((p) => String(p.id) === targetMode)?.name || "Hero";
            setDispatchedMsg(`Dispatched "${title.trim()}" to ${recLabel}!`);
        } finally {
            setIsDispatching(false);
        }
    };

    return (
        <Card className="border-emerald-500/40 bg-card text-foreground shadow-lg overflow-hidden">
            <CardHeader className="p-3 pb-2 bg-muted/50 border-b border-border">
                <div className="flex items-start justify-between gap-2 pr-6">
                    <div className="flex items-center gap-2">
                        <ScrollText className="w-4 h-4 text-emerald-700 dark:text-emerald-400 shrink-0" />
                        <div>
                            <CardTitle className="font-display text-sm font-bold text-foreground flex items-center gap-1.5 flex-wrap">
                                <span>DM Quest Draft</span>
                                <Badge
                                    variant="outline"
                                    className="text-[9px] uppercase border-emerald-500/40 text-emerald-800 dark:text-emerald-300"
                                >
                                    {category}
                                </Badge>
                            </CardTitle>
                            <p className="text-[11px] text-muted-foreground mt-0.5">
                                Review, edit any details, and dispatch directly to player Quest Logs
                            </p>
                        </div>
                    </div>
                </div>
            </CardHeader>

            <CardContent className="p-3 space-y-2.5 text-xs">
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    <div className="sm:col-span-2 space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Quest Title</label>
                        <input
                            value={title}
                            onChange={(e) => setTitle(e.target.value)}
                            className="w-full h-7 px-2 rounded bg-background border border-input text-xs font-semibold text-foreground"
                        />
                    </div>
                    <div className="space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Category</label>
                        <select
                            value={category}
                            onChange={(e) => setCategory(e.target.value)}
                            className="w-full h-7 px-2 rounded bg-background border border-input text-xs text-foreground"
                        >
                            <option value="main">Main</option>
                            <option value="side">Side</option>
                            <option value="faction">Faction</option>
                            <option value="personal">Personal</option>
                        </select>
                    </div>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                    <div className="space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Giver</label>
                        <input
                            value={giver}
                            onChange={(e) => setGiver(e.target.value)}
                            placeholder="NPC / Faction"
                            className="w-full h-7 px-2 rounded bg-background border border-input text-[11px] text-foreground"
                        />
                    </div>
                    <div className="space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Location</label>
                        <input
                            value={location}
                            onChange={(e) => setLocation(e.target.value)}
                            placeholder="Region / Dungeon"
                            className="w-full h-7 px-2 rounded bg-background border border-input text-[11px] text-foreground"
                        />
                    </div>
                    <div className="space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">XP Reward</label>
                        <input
                            type="number"
                            min={0}
                            value={rewardXp}
                            onChange={(e) => setRewardXp(e.target.value)}
                            className="w-full h-7 px-2 rounded bg-background border border-input text-[11px] font-mono text-amber-800 dark:text-amber-300"
                        />
                    </div>
                    <div className="space-y-1">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Gold (GP)</label>
                        <input
                            type="number"
                            min={0}
                            value={rewardGp}
                            onChange={(e) => setRewardGp(e.target.value)}
                            className="w-full h-7 px-2 rounded bg-background border border-input text-[11px] font-mono text-amber-800 dark:text-amber-300"
                        />
                    </div>
                </div>

                <div className="space-y-1">
                    <label className="text-[10px] font-bold uppercase text-muted-foreground">Summary / Hook</label>
                    <textarea
                        rows={2}
                        value={description}
                        onChange={(e) => setDescription(e.target.value)}
                        className="w-full px-2 py-1.5 rounded bg-background border border-input text-[11px] text-foreground resize-none"
                    />
                </div>

                <div className="space-y-1">
                    <label className="text-[10px] font-bold uppercase text-muted-foreground">
                        Objectives (1 per line)
                    </label>
                    <textarea
                        rows={3}
                        value={objectivesText}
                        onChange={(e) => setObjectivesText(e.target.value)}
                        placeholder="Investigate the ruins&#10;Defeat the cult leader&#10;Return to the tavern"
                        className="w-full px-2 py-1.5 rounded bg-background border border-input text-[11px] text-foreground resize-none"
                    />
                </div>

                <div className="pt-2 border-t border-border space-y-2">
                    <div className="flex items-center justify-between gap-2">
                        <label className="text-[10px] font-bold uppercase text-muted-foreground">Assign To:</label>
                        <select
                            value={targetMode}
                            onChange={(e) => setTargetMode(e.target.value)}
                            className="h-7 px-2 rounded bg-background border border-input text-[11px] text-foreground flex-1 max-w-[230px]"
                        >
                            <option value="all">Entire Party ({dmPlayers.length} Heroes)</option>
                            {dmPlayers.map((p) => (
                                <option key={p.id} value={String(p.id)}>
                                    {p.name} Only
                                </option>
                            ))}
                        </select>
                    </div>

                    {dispatchedMsg ? (
                        <div className="p-2 rounded-lg bg-emerald-500/12 border border-emerald-500/50 text-emerald-800 dark:text-emerald-800 dark:text-emerald-300 text-[11px] font-semibold flex items-center gap-1.5">
                            <CheckCircle2 className="w-4 h-4 text-emerald-700 dark:text-emerald-400 shrink-0" />
                            <span>{dispatchedMsg}</span>
                        </div>
                    ) : (
                        <Button
                            size="sm"
                            disabled={!title.trim() || dmPlayers.length === 0 || isDispatching || !onDispatchDmQuest}
                            onClick={handleDispatch}
                            className="w-full h-8 text-xs font-bold bg-emerald-600 hover:bg-emerald-500 text-white gap-1.5"
                        >
                            {isDispatching ? (
                                <>
                                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                                    Dispatching Quest...
                                </>
                            ) : (
                                <>
                                    <Compass className="w-3.5 h-3.5" />
                                    Dispatch Quest to {targetMode === "all" ? "Party" : "Selected Hero"}
                                </>
                            )}
                        </Button>
                    )}
                </div>
            </CardContent>
        </Card>
    );
}
