"use client";

import React, { useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import {
    Select,
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue
} from "@/components/ui/select";
import {
    Sheet,
    SheetContent,
    SheetDescription,
    SheetHeader,
    SheetTitle
} from "@/components/ui/sheet";
import {
    BookOpen,
    CheckCircle2,
    ChevronDown,
    Lock,
    Plus,
    RefreshCw,
    Search,
    Shield,
    SlidersHorizontal,
    Sparkles,
    Trash2,
    X,
    Zap
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { getSchoolName, formatDuration } from "@/lib/format-description";
import { KmpAddContentDialog } from "./KmpAddContentDialog";
import { KmpSpellSlotsTracker } from "./KmpSpellSlotsTracker";

interface ReadySpellItem {
    key: string;
    spell: any;
    level: number;
    kind: "class" | "fixed" | "choice" | "ritual_only";
    isRitual: boolean;
    sourceLabel?: string;
    freeCastReady: boolean;
}

export function KmpSpellList() {
    const { viewModel, state, catalog, openRollComposer, executeInstantRoll } = useKmpCharacter();
    const [readyFilter, setReadyFilter] = useState<string>("all");
    const [searchQuery, setSearchQuery] = useState<string>("");
    const [expandedSpells, setExpandedSpells] = useState<Set<string>>(new Set());

    // Slide-over "Prepare & Manage Spells" Drawer state
    const [prepDrawerOpen, setPrepDrawerOpen] = useState(false);
    const [addSpellDialogOpen, setAddSpellDialogOpen] = useState(false);
    const [prepFilter, setPrepFilter] = useState<"all" | "prepared" | "unprepared">("all");
    const [prepSearch, setPrepSearch] = useState("");
    const [editingGrantSlotId, setEditingGrantSlotId] = useState<string | null>(null);

    if (!state || !state.resolvedSpells) {
        return <div className="text-sm text-muted-foreground p-4">Loading Spells...</div>;
    }

    const spells = [...state.resolvedSpells].sort((a: any, b: any) => {
        const lvlDiff = (a.spell?.level ?? 0) - (b.spell?.level ?? 0);
        if (lvlDiff !== 0) return lvlDiff;
        return (a.spell?.name || "").localeCompare(b.spell?.name || "");
    });

    const grantSlots: any[] = state.spellGrantSlots || [];
    const allCatalogSpells: any[] = catalog?.spells || state.availableClassSpells || [];

    const fixedGrantedSpells = spells.filter((s: any) => s.source?.endsWith("_fixed"));
    const choiceGrantedSpells = spells.filter((s: any) => s.source?.startsWith("choice:"));
    const classOrSpellbookSpells = spells.filter(
        (s: any) => !s.source?.endsWith("_fixed") && !s.source?.startsWith("choice:")
    );

    const knownCantripsCount =
        state.knownCantripsCount ?? classOrSpellbookSpells.filter((s: any) => s.spell?.level === 0).length;
    const maxCantrips = state.maxCantrips ?? 0;
    const preparedCount =
        state.preparedSpellsCount ??
        classOrSpellbookSpells.filter((s: any) => s.spell?.level > 0 && s.prepared).length;
    const maxPrepared = state.maxPreparedSpells ?? 0;
    const isPrepCapReached = maxPrepared > 0 && preparedCount >= maxPrepared;
    const pendingGrantCount = grantSlots.filter((g: any) => !g.selectedSpellId).length;

    const toggleExpand = (key: string) => {
        setExpandedSpells((prev) => {
            const next = new Set(prev);
            if (next.has(key)) next.delete(key);
            else next.add(key);
            return next;
        });
    };

    const getDefaultSpellRiderIds = (spellId: string): string[] => {
        const matchedAct = (state.actions || []).find((a: any) => a.id === spellId);
        const riders: any[] = matchedAct?.eligibleRiders || [];
        return riders.filter((r) => !r.consumesSlotLevel && !r.consumesResourceId).map((r) => r.id);
    };

    const primarySpellStat = (state.resolvedSpellcastingStats || [])[0];
    const getSpellSummaryNumbers = (spell: any): { primary?: string; secondary?: string; secondaryLabel?: string } => {
        const m = spell?.mechanics;
        if (!m) return {};
        let primary: string | undefined;
        let secondary: string | undefined;
        let secondaryLabel: string | undefined;

        if (m.attackType && m.attackType !== "none") {
            const atkBonus = primarySpellStat?.attackBonus ?? 0;
            primary = atkBonus >= 0 ? `+${atkBonus}` : `${atkBonus}`;
        } else if (m.saveAbility) {
            const dc = primarySpellStat?.saveDC ?? 13;
            primary = `DC ${dc} ${String(m.saveAbility).toUpperCase().slice(0, 3)}`;
        }

        if (m.damage && m.damage.length > 0) {
            secondary = m.damage[0].dice;
            secondaryLabel = m.damage[0].type;
        } else if (m.healing?.dice) {
            secondary = m.healing.dice;
            secondaryLabel = "heal";
        } else if (m.appliesModifiers && m.appliesModifiers.length > 0) {
            secondaryLabel = "buff";
        }

        return { primary, secondary, secondaryLabel };
    };

    const formatSpellComponents = (components: any): string | null => {
        if (!components) return null;
        if (typeof components === "string") return components;
        const parts: string[] = [];
        if (components.v) parts.push("V");
        if (components.s) parts.push("S");
        if (components.m) {
            parts.push(components.material_description ? `M (${components.material_description})` : "M");
        }
        return parts.length > 0 ? parts.join(", ") : null;
    };

    // Build unified "Ready to Cast" list (Prepared + Cantrips + Fixed Grants + Chosen Grants + Unprepared Rituals)
    const readyItems: ReadySpellItem[] = [];
    const seenReadySpellIds = new Set<string>();

    // 1) Chosen Grants
    for (const slot of grantSlots) {
        const boundEntry = choiceGrantedSpells.find((s: any) => s.source === `choice:${slot.slotId}`);
        const boundSpell =
            boundEntry?.spell ||
            (slot.selectedSpellId ? allCatalogSpells.find((sp: any) => sp.id === slot.selectedSpellId) : null);
        if (!boundSpell) continue;
        seenReadySpellIds.add(boundSpell.id);
        readyItems.push({
            key: `choice:${slot.slotId}:${boundSpell.id}`,
            spell: boundSpell,
            level: boundSpell.level ?? slot.spellLevel ?? 0,
            kind: "choice",
            isRitual: !!(boundEntry?.isRitual || boundSpell.isRitual),
            sourceLabel: slot.sourceName || "Always",
            freeCastReady: !!(slot.grantsFreeCastPerLongRest && !slot.freeCastUsed)
        });
    }

    // 2) Fixed Subclass/Species Grants
    for (const entry of fixedGrantedSpells) {
        const sp = entry.spell;
        if (!sp || seenReadySpellIds.has(sp.id)) continue;
        seenReadySpellIds.add(sp.id);
        readyItems.push({
            key: `fixed:${sp.id}`,
            spell: sp,
            level: sp.level ?? 0,
            kind: "fixed",
            isRitual: !!(entry.isRitual || sp.isRitual),
            sourceLabel: entry.source === "subclass_fixed" ? "Subclass" : "Species",
            freeCastReady: false
        });
    }

    // 3) Prepared Class Spells, Cantrips, and Unprepared Rituals
    for (const entry of classOrSpellbookSpells) {
        const sp = entry.spell;
        if (!sp) continue;
        const lvl = sp.level ?? 0;
        const isPrepared = lvl === 0 || entry.prepared === true;
        const isRitualOnly = !isPrepared && !!(entry.isRitual || sp.isRitual);
        if (!isPrepared && !isRitualOnly) continue;
        if (seenReadySpellIds.has(sp.id)) continue;
        seenReadySpellIds.add(sp.id);
        readyItems.push({
            key: `class:${sp.id}`,
            spell: sp,
            level: lvl,
            kind: isRitualOnly ? "ritual_only" : "class",
            isRitual: !!(entry.isRitual || sp.isRitual),
            freeCastReady: false
        });
    }

    // Filter Ready-to-Cast list
    const qLower = searchQuery.trim().toLowerCase();
    const filteredReady = readyItems
        .filter((item) => {
            const sp = item.spell;
            const ct = String(sp.castingTime || "").toLowerCase();
            if (qLower) {
                const matchName = String(sp.name || "").toLowerCase().includes(qLower);
                const matchSchool = String(sp.school || "").toLowerCase().includes(qLower);
                const matchDesc = String(sp.description || "").toLowerCase().includes(qLower);
                if (!matchName && !matchSchool && !matchDesc) return false;
            }
            if (readyFilter === "all") return true;
            if (readyFilter === "action")
                return ct.includes("action") && !ct.includes("bonus") && !ct.includes("reaction");
            if (readyFilter === "bonus") return ct.includes("bonus");
            if (readyFilter === "reaction") return ct.includes("reaction");
            if (readyFilter === "concentration") return !!sp.isConcentration;
            if (readyFilter === "ritual") return item.isRitual;
            return true;
        })
        .sort((a, b) => a.level - b.level || String(a.spell.name).localeCompare(String(b.spell.name)));

    const readyByLevel: Record<number, ReadySpellItem[]> = {};
    for (const item of filteredReady) {
        if (!readyByLevel[item.level]) readyByLevel[item.level] = [];
        readyByLevel[item.level].push(item);
    }
    const readyLevels = Object.keys(readyByLevel).map(Number).sort((a, b) => a - b);

    // Filter Drawer Spellbook list
    const prepQLower = prepSearch.trim().toLowerCase();
    const drawerClassSpells = classOrSpellbookSpells.filter((entry: any) => {
        const sp = entry.spell || {};
        const lvl = sp.level ?? 0;
        if (prepQLower && !String(sp.name || "").toLowerCase().includes(prepQLower)) return false;
        if (prepFilter === "prepared") return lvl === 0 || entry.prepared;
        if (prepFilter === "unprepared") return lvl > 0 && !entry.prepared;
        return true;
    });
    const drawerByLevel: Record<number, any[]> = {};
    for (const entry of drawerClassSpells) {
        const lvl = entry.spell?.level ?? 0;
        if (!drawerByLevel[lvl]) drawerByLevel[lvl] = [];
        drawerByLevel[lvl].push(entry);
    }
    const drawerLevels = Object.keys(drawerByLevel).map(Number).sort((a, b) => a - b);

    const spellStats: any[] = state.resolvedSpellcastingStats || [];

    return (
        <TooltipProvider delayDuration={200} skipDelayDuration={100}>
            <div className="bg-card rounded-2xl shadow-xs border border-border overflow-hidden">
                {/* Top Calm Spellcasting Strip */}
                <div className="p-4 border-b border-border/70 space-y-3">
                    <div className="flex items-center justify-between flex-wrap gap-2">
                        <div className="flex items-center gap-2 flex-wrap">
                            <h2 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                Ready to Cast
                            </h2>
                            {spellStats.map((stat: any) => (
                                <div
                                    key={stat.classId}
                                    className="inline-flex items-center gap-2 px-2.5 py-1 rounded-lg bg-muted/60 border border-border/80 text-xs"
                                >
                                    <span className="font-semibold text-foreground">{stat.className}</span>
                                    <span className="text-muted-foreground">·</span>
                                    <span className="text-muted-foreground">
                                        DC{" "}
                                        <strong className="font-mono tabular-nums text-purple-600 dark:text-purple-400">
                                            {stat.saveDC}
                                        </strong>
                                    </span>
                                    <span className="text-muted-foreground">
                                        Atk{" "}
                                        <strong className="font-mono tabular-nums text-indigo-600 dark:text-indigo-400">
                                            +{stat.attackBonus}
                                        </strong>
                                    </span>
                                </div>
                            ))}
                        </div>

                        {/* Slide-Over Preparation Drawer Trigger */}
                        <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            onClick={() => setPrepDrawerOpen(true)}
                            className="h-8 gap-1.5 text-xs font-medium"
                        >
                            <SlidersHorizontal className="w-3.5 h-3.5 text-indigo-500" />
                            <span>Prepare &amp; Manage</span>
                            {maxPrepared > 0 && (
                                <Badge variant="secondary" className="font-mono tabular-nums text-[10px] h-4 px-1.5">
                                    {preparedCount}/{maxPrepared}
                                </Badge>
                            )}
                            {pendingGrantCount > 0 && (
                                <Badge className="bg-amber-500 text-slate-950 font-mono text-[10px] h-4 px-1.5">
                                    {pendingGrantCount}
                                </Badge>
                            )}
                        </Button>
                    </div>

                    {/* Interactive Spell Slots & Free Casts Bar */}
                    <KmpSpellSlotsTracker />

                    {/* Unchosen Grant Slots Callout */}
                    {pendingGrantCount > 0 && (
                        <button
                            type="button"
                            onClick={() => setPrepDrawerOpen(true)}
                            className="w-full flex items-center justify-between gap-2 px-3 py-2 rounded-xl bg-amber-500/10 border border-amber-500/35 text-xs text-amber-800 dark:text-amber-200 hover:bg-amber-500/15 transition-colors text-left"
                        >
                            <span className="flex items-center gap-2 font-medium">
                                <Sparkles className="w-3.5 h-3.5 text-amber-500 shrink-0" />
                                {pendingGrantCount} Feat or Lineage spell choice{pendingGrantCount > 1 ? "s" : ""} ready to pick
                            </span>
                            <span className="font-semibold underline shrink-0">Choose →</span>
                        </button>
                    )}

                    {/* Armor Proficiency Cast Warning */}
                    {state.hasArmorPenalty && (
                        <div className="rounded-xl bg-amber-500/10 border border-amber-500/35 px-3 py-2 flex items-start gap-2 text-xs text-amber-800 dark:text-amber-200">
                            <Shield className="w-3.5 h-3.5 shrink-0 mt-0.5 text-amber-500" />
                            <span>
                                <strong>Armor Penalty:</strong> Wearing non-proficient armor prevents spellcasting.
                            </span>
                        </div>
                    )}

                    {/* Search + Action Economy Filter Pills */}
                    <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2">
                        <div className="relative flex-1">
                            <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                            <Input
                                value={searchQuery}
                                onChange={(e) => setSearchQuery(e.target.value)}
                                placeholder="Filter ready spells..."
                                className="h-8 pl-8 pr-7 text-xs bg-background/60"
                            />
                            {searchQuery && (
                                <button
                                    type="button"
                                    onClick={() => setSearchQuery("")}
                                    aria-label="Clear spell search"
                                    className="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                                >
                                    <X className="w-3.5 h-3.5" />
                                </button>
                            )}
                        </div>

                        <div className="flex flex-wrap gap-1">
                            {[
                                { id: "all", label: "All" },
                                { id: "action", label: "Action" },
                                { id: "bonus", label: "Bonus" },
                                { id: "reaction", label: "Reaction" },
                                { id: "concentration", label: "Conc." },
                                { id: "ritual", label: "Ritual" }
                            ].map((tab) => (
                                <button
                                    key={tab.id}
                                    type="button"
                                    onClick={() => setReadyFilter(tab.id)}
                                    className={cn(
                                        "px-2.5 py-1 rounded-lg text-[11px] font-medium transition-colors border",
                                        readyFilter === tab.id
                                            ? "bg-indigo-600 text-white border-indigo-600"
                                            : "bg-background text-muted-foreground border-border hover:text-foreground"
                                    )}
                                >
                                    {tab.label}
                                </button>
                            ))}
                        </div>
                    </div>
                </div>

                {/* Ready-to-Cast Spells Grouped by Level (Calm 1-Line Rows) */}
                <div className="p-4 space-y-5">
                    {readyLevels.length === 0 ? (
                        <div className="flex flex-col items-center justify-center py-10 text-muted-foreground border border-dashed border-border rounded-xl text-center px-4">
                            <BookOpen className="h-7 w-7 mb-2 opacity-50" />
                            <p className="text-sm font-medium text-foreground">No ready spells match this filter</p>
                            <p className="text-xs mt-1">
                                Open Prepare &amp; Manage to prepare spells or add new ones from the catalog.
                            </p>
                            <Button
                                size="sm"
                                variant="outline"
                                className="mt-3 text-xs"
                                onClick={() => setPrepDrawerOpen(true)}
                            >
                                Open Prepare &amp; Manage
                            </Button>
                        </div>
                    ) : (
                        readyLevels.map((lvl) => (
                            <div key={lvl} className="space-y-1.5">
                                <div className="flex items-center justify-between px-0.5">
                                    <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                        {lvl === 0 ? "Cantrips · At-Will" : `Level ${lvl}`}
                                    </h3>
                                    <span className="text-[10px] text-muted-foreground">
                                        Tap to cast in Composer · ⚡ Quick roll
                                    </span>
                                </div>

                                <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden bg-background/60">
                                    {readyByLevel[lvl].map((item) => {
                                        const sp = item.spell;
                                        const isExpanded = expandedSpells.has(item.key);
                                        const schoolAbbr = String(sp.school || "UNK").substring(0, 3).toUpperCase();
                                        const components = formatSpellComponents(sp.components);
                                        const nums = getSpellSummaryNumbers(sp);
                                        const isRitualOnly = item.kind === "ritual_only";

                                        const handleInstantCast = (e: React.MouseEvent) => {
                                            e.stopPropagation();
                                            executeInstantRoll({
                                                rollType: "spell",
                                                targetId: sp.id,
                                                selectedRiderIds: getDefaultSpellRiderIds(sp.id),
                                                slotLevel: item.level > 0 ? item.level : null,
                                                useFreeCast: item.freeCastReady,
                                                isRitualCast: isRitualOnly,
                                                label: sp.name
                                            });
                                        };

                                        const handleOpenComposer = () => {
                                            openRollComposer({
                                                rollType: "spell",
                                                targetId: sp.id,
                                                selectedRiderIds: getDefaultSpellRiderIds(sp.id),
                                                slotLevel: item.level > 0 ? item.level : null,
                                                useFreeCast: item.freeCastReady,
                                                isRitualCast: isRitualOnly,
                                                label: sp.name
                                            });
                                        };

                                        return (
                                            <div key={item.key}>
                                                <div
                                                    role="button"
                                                    tabIndex={0}
                                                    onClick={handleOpenComposer}
                                                    onKeyDown={(e) => {
                                                        if (e.key === "Enter" || e.key === " ") {
                                                            e.preventDefault();
                                                            handleOpenComposer();
                                                        }
                                                    }}
                                                    title={
                                                        item.freeCastReady
                                                            ? `Tap to cast ${sp.name} in Composer (1/LR Free Cast)`
                                                            : isRitualOnly
                                                              ? `Tap to Ritual Cast ${sp.name} in Composer (0 slots)`
                                                              : `Tap to open ${sp.name} in Cast Composer (Physical Dice / Upcast / Portent)`
                                                    }
                                                    className="group flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer select-none hover:bg-indigo-500/[0.05] active:bg-indigo-500/10 transition-colors"
                                                >
                                                    {/* Left: Spell Name + Subtle Tags + Time/Range */}
                                                    <div className="min-w-0 flex-1">
                                                        <div className="flex items-center gap-1.5 flex-wrap">
                                                            <span className="font-semibold text-sm text-foreground truncate group-hover:text-indigo-600 dark:group-hover:text-indigo-400 transition-colors">
                                                                {sp.name}
                                                            </span>
                                                            {sp.isConcentration && (
                                                                <Badge
                                                                    variant="outline"
                                                                    className="text-[9px] h-4 px-1 border-purple-500/40 text-purple-600 dark:text-purple-400"
                                                                >
                                                                    C
                                                                </Badge>
                                                            )}
                                                            {item.isRitual && (
                                                                <Badge
                                                                    variant="outline"
                                                                    className="text-[9px] h-4 px-1 border-amber-500/40 text-amber-600 dark:text-amber-400"
                                                                >
                                                                    {isRitualOnly ? "Ritual Only" : "R"}
                                                                </Badge>
                                                            )}
                                                            {item.freeCastReady && (
                                                                <Badge className="text-[9px] h-4 px-1.5 bg-emerald-600 text-white">
                                                                    Free 1/LR
                                                                </Badge>
                                                            )}
                                                            {(item.kind === "fixed" || item.kind === "choice") && (
                                                                <span className="text-[10px] text-muted-foreground/80">
                                                                    · {item.sourceLabel || "Always"}
                                                                </span>
                                                            )}
                                                        </div>
                                                        <div className="text-[11px] text-muted-foreground truncate mt-0.5">
                                                            {sp.castingTime} · {sp.range} · {getSchoolName(schoolAbbr)}
                                                        </div>
                                                    </div>

                                                    {/* Right: Tabular Hit/DC + Dmg/Heal + ⋯ Composer + ⌄ Details */}
                                                    <div className="flex items-center gap-2 shrink-0">
                                                        {(nums.primary || nums.secondary || nums.secondaryLabel) && (
                                                            <div className="flex items-center gap-2 text-right">
                                                                {nums.primary && (
                                                                    <span
                                                                        className={cn(
                                                                            "px-2 py-0.5 rounded-md border font-mono tabular-nums text-xs font-bold",
                                                                            nums.primary.startsWith("DC")
                                                                                ? "bg-purple-500/10 border-purple-500/25 text-purple-700 dark:text-purple-300"
                                                                                : "bg-muted border-border text-foreground"
                                                                        )}
                                                                    >
                                                                        {nums.primary}
                                                                    </span>
                                                                )}
                                                                {(nums.secondary || nums.secondaryLabel) && (
                                                                    <div className="hidden sm:flex flex-col items-end leading-tight min-w-[54px]">
                                                                        {nums.secondary && (
                                                                            <span
                                                                                className={cn(
                                                                                    "font-mono tabular-nums text-xs font-semibold",
                                                                                    nums.secondaryLabel === "heal"
                                                                                        ? "text-emerald-600 dark:text-emerald-400"
                                                                                        : "text-foreground"
                                                                                )}
                                                                            >
                                                                                {nums.secondary}
                                                                            </span>
                                                                        )}
                                                                        {nums.secondaryLabel && (
                                                                            <span className="text-[10px] text-muted-foreground capitalize">
                                                                                {nums.secondaryLabel}
                                                                            </span>
                                                                        )}
                                                                    </div>
                                                                )}
                                                            </div>
                                                        )}

                                                        <div className="flex items-center gap-0.5 pl-1 border-l border-border/60">
                                                            <button
                                                                type="button"
                                                                onClick={handleInstantCast}
                                                                title={`Quick Auto-Cast ${sp.name}`}
                                                                aria-label={`Quick Auto-Cast ${sp.name}`}
                                                                className="p-1.5 rounded-md text-amber-500/80 hover:text-amber-500 hover:bg-muted transition-colors"
                                                            >
                                                                <Zap className="w-3.5 h-3.5" />
                                                            </button>
                                                            <button
                                                                type="button"
                                                                onClick={(e) => {
                                                                    e.stopPropagation();
                                                                    toggleExpand(item.key);
                                                                }}
                                                                title={isExpanded ? "Hide spell text" : "Show spell rules"}
                                                                aria-label={`Toggle rules for ${sp.name}`}
                                                                aria-expanded={isExpanded}
                                                                className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
                                                            >
                                                                <ChevronDown
                                                                    className={cn(
                                                                        "w-3.5 h-3.5 transition-transform duration-150",
                                                                        isExpanded && "rotate-180"
                                                                    )}
                                                                />
                                                            </button>
                                                        </div>
                                                    </div>
                                                </div>

                                                {/* Expanded Spell Description */}
                                                {isExpanded && (
                                                    <div className="px-3.5 pb-3 pt-2 bg-muted/30 border-t border-border/50 space-y-2 text-xs">
                                                        {(sp.duration || components) && (
                                                            <div className="flex flex-wrap gap-1.5">
                                                                {sp.duration && (
                                                                    <Badge variant="outline" className="text-[10px] font-normal">
                                                                        Duration: {formatDuration(sp.duration)}
                                                                    </Badge>
                                                                )}
                                                                {components && (
                                                                    <Badge variant="outline" className="text-[10px] font-normal">
                                                                        Components: {components}
                                                                    </Badge>
                                                                )}
                                                            </div>
                                                        )}
                                                        <p className="text-sm text-foreground/85 leading-relaxed whitespace-pre-line">
                                                            {sp.description || "No description available."}
                                                        </p>
                                                    </div>
                                                )}
                                            </div>
                                        );
                                    })}
                                </div>
                            </div>
                        ))
                    )}
                </div>
            </div>

            {/* Slide-Over "Prepare & Manage Spells" Drawer */}
            <Sheet open={prepDrawerOpen} onOpenChange={setPrepDrawerOpen}>
                <SheetContent side="right" className="w-full sm:max-w-lg flex flex-col p-0">
                    <SheetHeader className="px-5 pt-5 pb-3 border-b border-border space-y-2">
                        <div className="flex items-center justify-between gap-2 pr-6">
                            <SheetTitle className="text-base">Prepare &amp; Manage Spells</SheetTitle>
                            <Button
                                type="button"
                                size="sm"
                                variant="outline"
                                className="h-7 gap-1 text-xs"
                                onClick={() => {
                                    setPrepDrawerOpen(false);
                                    setAddSpellDialogOpen(true);
                                }}
                            >
                                <Plus className="w-3.5 h-3.5" />
                                Add Spell
                            </Button>
                        </div>
                        <SheetDescription className="text-xs">
                            Prepare daily spells up to your total limit, manage your spellbook, and pick Feat/Lineage grants.
                        </SheetDescription>

                        {/* Compact Pool Counters */}
                        <div className="grid grid-cols-3 gap-2 pt-1">
                            <div
                                className={cn(
                                    "px-2.5 py-1.5 rounded-lg border text-center",
                                    isPrepCapReached
                                        ? "bg-indigo-500/10 border-indigo-500/35"
                                        : "bg-muted/50 border-border"
                                )}
                            >
                                <div className="text-[10px] font-semibold uppercase text-muted-foreground">Prepared</div>
                                <div className="text-sm font-bold font-mono tabular-nums text-indigo-600 dark:text-indigo-400">
                                    {preparedCount}/{maxPrepared}
                                </div>
                            </div>
                            <div className="px-2.5 py-1.5 rounded-lg border bg-muted/50 border-border text-center">
                                <div className="text-[10px] font-semibold uppercase text-muted-foreground">Cantrips</div>
                                <div className="text-sm font-bold font-mono tabular-nums text-foreground">
                                    {knownCantripsCount}/{maxCantrips}
                                </div>
                            </div>
                            <div className="px-2.5 py-1.5 rounded-lg border bg-amber-500/10 border-amber-500/25 text-center">
                                <div className="text-[10px] font-semibold uppercase text-amber-700 dark:text-amber-300">
                                    Always Prep
                                </div>
                                <div className="text-sm font-bold font-mono tabular-nums text-amber-700 dark:text-amber-300">
                                    +{fixedGrantedSpells.length + choiceGrantedSpells.length}
                                </div>
                            </div>
                        </div>
                    </SheetHeader>

                    <div className="flex-1 overflow-y-auto px-5 py-4 space-y-6">
                        {/* SECTION A: Feat & Lineage Swappable Grant Slots */}
                        {grantSlots.length > 0 && (
                            <div className="space-y-2">
                                <h4 className="text-[11px] font-semibold uppercase tracking-wider text-amber-600 dark:text-amber-400 flex items-center gap-1.5">
                                    <Sparkles className="w-3.5 h-3.5" />
                                    Feat &amp; Lineage Spell Choices
                                </h4>
                                <div className="space-y-2">
                                    {grantSlots.map((slot: any) => {
                                        const boundEntry = spells.find((s: any) => s.source === `choice:${slot.slotId}`);
                                        const boundSpell =
                                            boundEntry?.spell ||
                                            (slot.selectedSpellId
                                                ? allCatalogSpells.find((sp: any) => sp.id === slot.selectedSpellId)
                                                : null);
                                        const isEditing = editingGrantSlotId === slot.slotId || !boundSpell;
                                        const rawFilter = (slot.spellClassFilter || "any").trim().toLowerCase();
                                        const isFixedGrant = rawFilter.startsWith("fixed:");
                                        const classSchoolMaxMatch = rawFilter.match(/^([a-z,]+):school:([a-z,]+):maxlevel:(\d+)$/);
                                        const maxLevelMatch = rawFilter.match(/^([a-z,]+):(maxlevel|anylvl):(\d+)$/);

                                        const eligibleChoices = allCatalogSpells
                                            .filter((sp: any) => {
                                                if (isFixedGrant) {
                                                    return sp.id === rawFilter.slice("fixed:".length);
                                                }
                                                if (classSchoolMaxMatch) {
                                                    const allowedClasses = classSchoolMaxMatch[1]
                                                        .split(",")
                                                        .map((c: string) => c.trim())
                                                        .filter(Boolean);
                                                    const allowedSchools = classSchoolMaxMatch[2]
                                                        .split(",")
                                                        .map((s: string) => s.trim())
                                                        .filter(Boolean);
                                                    const maxLvl = parseInt(classSchoolMaxMatch[3], 10) || 9;
                                                    if (sp.level < 1 || sp.level > maxLvl) return false;
                                                    const classOk =
                                                        allowedClasses.includes("any") ||
                                                        (sp.classes || []).some((c: string) =>
                                                            allowedClasses.includes(c.toLowerCase())
                                                        );
                                                    if (!classOk) return false;
                                                    const spSchool = (sp.school || "").toLowerCase();
                                                    const spFull = getSchoolName(sp.school || "").toLowerCase();
                                                    return allowedSchools.some(
                                                        (sch: string) =>
                                                            spSchool === sch ||
                                                            spFull === sch ||
                                                            spFull.startsWith(sch) ||
                                                            sch.startsWith(spSchool)
                                                    );
                                                }
                                                if (maxLevelMatch) {
                                                    const allowedClasses = maxLevelMatch[1]
                                                        .split(",")
                                                        .map((c: string) => c.trim())
                                                        .filter(Boolean);
                                                    const allowCantrips = maxLevelMatch[2] === "anylvl";
                                                    const maxLvl = parseInt(maxLevelMatch[3], 10) || 9;
                                                    const minLvl = allowCantrips ? 0 : 1;
                                                    if (sp.level < minLvl || sp.level > maxLvl) return false;
                                                    if (allowedClasses.includes("any")) return true;
                                                    return (sp.classes || []).some((c: string) =>
                                                        allowedClasses.includes(c.toLowerCase())
                                                    );
                                                }
                                                if (slot.spellLevel >= 0 && sp.level !== slot.spellLevel) return false;
                                                if (slot.spellLevel < 0 && sp.level < 1) return false;
                                                if (rawFilter === "any") return true;
                                                if (rawFilter === "ritual") return !!sp.isRitual;
                                                if (rawFilter.startsWith("school:")) {
                                                    const allowedSchools = rawFilter
                                                        .slice("school:".length)
                                                        .split(",")
                                                        .map((s: string) => s.trim())
                                                        .filter(Boolean);
                                                    const spSchool = (sp.school || "").toLowerCase();
                                                    const spFull = getSchoolName(sp.school || "").toLowerCase();
                                                    return allowedSchools.some(
                                                        (sch: string) =>
                                                            spSchool === sch ||
                                                            spFull === sch ||
                                                            spFull.startsWith(sch) ||
                                                            sch.startsWith(spSchool)
                                                    );
                                                }
                                                const allowedClasses = rawFilter
                                                    .split(",")
                                                    .map((c: string) => c.trim())
                                                    .filter(Boolean);
                                                return (sp.classes || []).some((c: string) =>
                                                    allowedClasses.includes(c.toLowerCase())
                                                );
                                            })
                                            .sort(
                                                (a: any, b: any) =>
                                                    a.level - b.level || (a.name || "").localeCompare(b.name || "")
                                            );

                                        return (
                                            <div
                                                key={slot.slotId}
                                                className={cn(
                                                    "rounded-xl border p-3 space-y-2",
                                                    !boundSpell
                                                        ? "bg-amber-500/10 border-amber-500/45"
                                                        : "bg-muted/30 border-border"
                                                )}
                                            >
                                                <div className="flex items-center justify-between gap-2">
                                                    <div className="min-w-0">
                                                        <div className="text-[10px] font-semibold uppercase text-amber-700 dark:text-amber-400">
                                                            {slot.sourceName}
                                                        </div>
                                                        <div className="text-xs font-semibold text-foreground">
                                                            {boundSpell ? boundSpell.name : "Select a spell..."}
                                                        </div>
                                                    </div>
                                                    {!isFixedGrant && boundSpell && (
                                                        <Button
                                                            type="button"
                                                            size="sm"
                                                            variant="ghost"
                                                            className="h-7 text-xs gap-1"
                                                            onClick={() =>
                                                                setEditingGrantSlotId(
                                                                    editingGrantSlotId === slot.slotId
                                                                        ? null
                                                                        : slot.slotId
                                                                )
                                                            }
                                                        >
                                                            <RefreshCw className="w-3 h-3" />
                                                            {editingGrantSlotId === slot.slotId ? "Cancel" : "Swap"}
                                                        </Button>
                                                    )}
                                                </div>

                                                {isEditing && !isFixedGrant && (
                                                    <Select
                                                        value={boundSpell?.id || ""}
                                                        onValueChange={(newSpellId) => {
                                                            viewModel?.selectGrantedSpell(slot.slotId, newSpellId);
                                                            setEditingGrantSlotId(null);
                                                        }}
                                                    >
                                                        <SelectTrigger className="h-8 text-xs bg-background">
                                                            <SelectValue placeholder="Choose eligible spell..." />
                                                        </SelectTrigger>
                                                        <SelectContent className="max-h-64">
                                                            {eligibleChoices.map((sp: any) => (
                                                                <SelectItem key={sp.id} value={sp.id}>
                                                                    {slot.spellLevel < 0 ? `[L${sp.level}] ` : ""}
                                                                    {sp.name} ({sp.castingTime})
                                                                </SelectItem>
                                                            ))}
                                                        </SelectContent>
                                                    </Select>
                                                )}
                                            </div>
                                        );
                                    })}
                                </div>
                            </div>
                        )}

                        {/* SECTION B: Daily Spell Preparation & Spellbook */}
                        <div className="space-y-2.5">
                            <div className="flex items-center justify-between gap-2">
                                <h4 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                    Spellbook &amp; Class List ({classOrSpellbookSpells.length})
                                </h4>
                                <div className="flex gap-1 bg-muted p-0.5 rounded-lg">
                                    {(["all", "prepared", "unprepared"] as const).map((f) => (
                                        <button
                                            key={f}
                                            type="button"
                                            onClick={() => setPrepFilter(f)}
                                            className={cn(
                                                "px-2 py-0.5 rounded-md text-[10px] font-semibold capitalize transition-colors",
                                                prepFilter === f
                                                    ? "bg-background text-foreground shadow-xs"
                                                    : "text-muted-foreground hover:text-foreground"
                                            )}
                                        >
                                            {f}
                                        </button>
                                    ))}
                                </div>
                            </div>

                            <div className="relative">
                                <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                                <Input
                                    value={prepSearch}
                                    onChange={(e) => setPrepSearch(e.target.value)}
                                    placeholder="Search your spellbook..."
                                    className="h-8 pl-8 text-xs"
                                />
                            </div>

                            {drawerLevels.length === 0 ? (
                                <div className="py-6 text-center text-xs text-muted-foreground border border-dashed border-border rounded-xl">
                                    No spells match. Use &ldquo;+ Add Spell&rdquo; above to add from the catalog.
                                </div>
                            ) : (
                                <div className="space-y-4">
                                    {drawerLevels.map((lvl) => (
                                        <div key={lvl} className="space-y-1">
                                            <div className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground px-0.5">
                                                {lvl === 0 ? "Cantrips" : `Level ${lvl}`}
                                            </div>
                                            <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden">
                                                {drawerByLevel[lvl].map((entry: any) => {
                                                    const sp = entry.spell;
                                                    const cannotPrepareMore =
                                                        !entry.prepared && lvl > 0 && isPrepCapReached;

                                                    return (
                                                        <div
                                                            key={sp.id}
                                                            className="flex items-center justify-between gap-2 px-3 py-2 bg-background hover:bg-muted/35 transition-colors"
                                                        >
                                                            <div className="min-w-0 flex-1">
                                                                <div className="text-xs font-semibold text-foreground truncate">
                                                                    {sp.name}
                                                                </div>
                                                                <div className="text-[10px] text-muted-foreground truncate">
                                                                    {sp.castingTime} · {sp.range}
                                                                </div>
                                                            </div>

                                                            <div className="flex items-center gap-1 shrink-0">
                                                                {lvl > 0 && (
                                                                    <Tooltip>
                                                                        <TooltipTrigger asChild>
                                                                            <button
                                                                                type="button"
                                                                                disabled={cannotPrepareMore}
                                                                                onClick={() =>
                                                                                    viewModel?.prepareSpell(
                                                                                        sp.id,
                                                                                        !entry.prepared
                                                                                    )
                                                                                }
                                                                                className={cn(
                                                                                    "inline-flex items-center gap-1 px-2.5 py-1 rounded-md text-[11px] font-semibold border transition-colors",
                                                                                    entry.prepared
                                                                                        ? "bg-indigo-600 text-white border-indigo-600 hover:bg-indigo-700"
                                                                                        : cannotPrepareMore
                                                                                          ? "bg-muted text-muted-foreground/50 border-border cursor-not-allowed"
                                                                                          : "bg-background text-foreground border-border hover:border-indigo-500"
                                                                                )}
                                                                            >
                                                                                {entry.prepared && (
                                                                                    <CheckCircle2 className="w-3 h-3" />
                                                                                )}
                                                                                {entry.prepared ? "Prepared" : "Prepare"}
                                                                            </button>
                                                                        </TooltipTrigger>
                                                                        {cannotPrepareMore && (
                                                                            <TooltipContent>
                                                                                <p className="text-xs">
                                                                                    Prepared limit reached ({preparedCount}/{maxPrepared}). Unprepare another spell first.
                                                                                </p>
                                                                            </TooltipContent>
                                                                        )}
                                                                    </Tooltip>
                                                                )}

                                                                <Button
                                                                    type="button"
                                                                    variant="ghost"
                                                                    size="icon"
                                                                    className="h-7 w-7 text-muted-foreground hover:text-destructive"
                                                                    title="Remove from Spellbook"
                                                                    onClick={() => viewModel?.forgetSpell(sp.id)}
                                                                >
                                                                    <Trash2 className="w-3.5 h-3.5" />
                                                                </Button>
                                                            </div>
                                                        </div>
                                                    );
                                                })}
                                            </div>
                                        </div>
                                    ))}
                                </div>
                            )}
                        </div>

                        {/* SECTION C: Fixed Always-Prepared Subclass/Species Grants */}
                        {fixedGrantedSpells.length > 0 && (
                            <div className="space-y-1.5 pt-2 border-t border-border/70">
                                <h4 className="text-[11px] font-semibold uppercase tracking-wider text-purple-600 dark:text-purple-400 flex items-center gap-1.5">
                                    <Lock className="w-3 h-3" />
                                    Always-Prepared Grants ({fixedGrantedSpells.length})
                                </h4>
                                <div className="flex flex-wrap gap-1.5">
                                    {fixedGrantedSpells.map((entry: any) => (
                                        <Badge
                                            key={entry.spell.id}
                                            variant="secondary"
                                            className="text-[11px] font-medium bg-purple-500/10 text-purple-700 dark:text-purple-300 border border-purple-500/20"
                                        >
                                            {entry.spell.name} (L{entry.spell.level})
                                        </Badge>
                                    ))}
                                </div>
                            </div>
                        )}
                    </div>
                </SheetContent>
            </Sheet>

            {/* Mounted as sibling of Sheet (and never simultaneously modal) so scrolling is always native & smooth */}
            <KmpAddContentDialog
                type="spell"
                open={addSpellDialogOpen}
                onOpenChange={(nextOpen) => {
                    setAddSpellDialogOpen(nextOpen);
                    if (!nextOpen) {
                        setPrepDrawerOpen(true);
                    }
                }}
            />
        </TooltipProvider>
    );
}
