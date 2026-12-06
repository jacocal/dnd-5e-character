"use client";

import React, { useState, useMemo } from "react";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogHeader,
    DialogTitle,
    DialogTrigger
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Check, ChevronDown, Plus, Search, SearchX, X } from "lucide-react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { getSchoolName, formatDuration } from "@/lib/format-description";
import { cn } from "@/lib/utils";

interface KmpAddContentDialogProps {
    type: "spell" | "item";
    trigger?: React.ReactNode;
    open?: boolean;
    onOpenChange?: (open: boolean) => void;
}

function formatComponents(components: any): string | null {
    if (!components) return null;
    if (typeof components === "string") return components;
    const parts: string[] = [];
    if (components.v) parts.push("V");
    if (components.s) parts.push("S");
    if (components.m) {
        parts.push(components.material_description ? `M (${components.material_description})` : "M");
    }
    return parts.length > 0 ? parts.join(", ") : null;
}

export function KmpAddContentDialog({
    type,
    trigger,
    open: controlledOpen,
    onOpenChange: controlledOnOpenChange
}: KmpAddContentDialogProps) {
    const { viewModel, catalog, state } = useKmpCharacter();
    const [internalOpen, setInternalOpen] = useState(false);
    const isControlled = controlledOpen !== undefined;
    const open = isControlled ? controlledOpen : internalOpen;

    const setOpen = (next: boolean) => {
        if (!isControlled) setInternalOpen(next);
        controlledOnOpenChange?.(next);
        if (!next) {
            setQuery("");
            setQuantity(1);
            setRecentlyAdded({});
            setExpandedId(null);
        }
    };

    const [query, setQuery] = useState("");
    const [itemCategoryFilter, setItemCategoryFilter] = useState<string>("all");
    const [spellLevelFilter, setSpellLevelFilter] = useState<string>("all");
    const [spellRitualOnly, setSpellRitualOnly] = useState(false);
    const [spellClassOnly, setSpellClassOnly] = useState(true);
    const [quantity, setQuantity] = useState<number>(1);
    const [recentlyAdded, setRecentlyAdded] = useState<Record<string, number>>({});
    const [expandedId, setExpandedId] = useState<string | null>(null);

    const charClassIds: string[] = useMemo(
        () =>
            (state?.character?.classes || [])
                .map((c: any) => String(c.classId || "").toLowerCase())
                .filter(Boolean),
        [state?.character?.classes]
    );

    const existingSpellIds = useMemo(() => {
        const set = new Set<string>();
        for (const entry of state?.resolvedSpells || []) {
            if (entry?.spell?.id) set.add(entry.spell.id);
        }
        return set;
    }, [state?.resolvedSpells]);

    const allEntries: any[] = useMemo(() => {
        if (type === "spell") {
            return catalog?.spells || state?.availableClassSpells || [];
        }
        return catalog?.items || [];
    }, [type, catalog, state?.availableClassSpells]);

    const hasClassFilteredSpells = useMemo(() => {
        if (type !== "spell" || charClassIds.length === 0) return false;
        return allEntries.some((sp: any) =>
            (sp.classes || []).some((c: string) => charClassIds.includes(c.toLowerCase()))
        );
    }, [type, allEntries, charClassIds]);

    const availableSpellLevels = useMemo(() => {
        if (type !== "spell") return [];
        const lvlSet = new Set<number>();
        for (const sp of allEntries) {
            if (typeof sp.level === "number") lvlSet.add(sp.level);
        }
        return Array.from(lvlSet).sort((a, b) => a - b);
    }, [type, allEntries]);

    const filteredResults = useMemo(() => {
        const q = query.trim().toLowerCase();
        const list = allEntries.filter((entry: any) => {
            if (type === "item" && itemCategoryFilter !== "all") {
                const cat = (entry.category || entry.type || "").toLowerCase();
                if (itemCategoryFilter === "weapon" && !cat.includes("weapon")) return false;
                if (itemCategoryFilter === "armor" && !cat.includes("armor") && !cat.includes("shield")) return false;
                if (
                    itemCategoryFilter === "consumable" &&
                    !cat.includes("consumable") &&
                    !cat.includes("potion") &&
                    !cat.includes("scroll") &&
                    !(entry.name || "").toLowerCase().includes("potion")
                ) {
                    return false;
                }
            }

            if (type === "spell") {
                if (spellClassOnly && hasClassFilteredSpells) {
                    const spClasses: string[] = (entry.classes || []).map((c: string) => c.toLowerCase());
                    if (!spClasses.some((c) => charClassIds.includes(c))) return false;
                }
                if (spellLevelFilter !== "all" && String(entry.level) !== spellLevelFilter) {
                    return false;
                }
                if (spellRitualOnly && !entry.isRitual) return false;
            }

            if (!q) return true;
            return (
                (entry.name || "").toLowerCase().includes(q) ||
                (entry.type || "").toLowerCase().includes(q) ||
                (entry.category || "").toLowerCase().includes(q) ||
                (entry.school || "").toLowerCase().includes(q) ||
                (entry.description || "").toLowerCase().includes(q)
            );
        });

        if (type === "spell") {
            list.sort((a: any, b: any) => (a.level ?? 0) - (b.level ?? 0) || (a.name || "").localeCompare(b.name || ""));
        } else {
            list.sort((a: any, b: any) => (a.name || "").localeCompare(b.name || ""));
        }

        return list;
    }, [
        allEntries,
        query,
        itemCategoryFilter,
        spellLevelFilter,
        spellRitualOnly,
        spellClassOnly,
        hasClassFilteredSpells,
        charClassIds,
        type
    ]);

    const handleAdd = (e: React.MouseEvent, entry: any) => {
        e.stopPropagation();
        if (!viewModel) return;
        const amt = Math.max(1, quantity || 1);
        if (type === "spell") {
            if (existingSpellIds.has(entry.id)) return;
            viewModel.learnSpell(entry.id);
        } else {
            viewModel.addCharacterItem(entry.id, amt);
        }
        setRecentlyAdded((prev) => ({
            ...prev,
            [entry.id]: (prev[entry.id] || 0) + (type === "spell" ? 1 : amt)
        }));
    };

    const primaryClassLabel =
        (state?.character?.classes || [])
            .map((c: any) => c.className || c.classId)
            .filter(Boolean)
            .join(" / ") || "Class";

    return (
        <Dialog open={open} onOpenChange={setOpen}>
            {!isControlled && (
                <DialogTrigger asChild>
                    {trigger || (
                        <Button variant="outline" size="sm" className="gap-1.5 text-xs">
                            <Plus size={14} />
                            Add {type === "spell" ? "Spell" : "Item"}
                        </Button>
                    )}
                </DialogTrigger>
            )}
            <DialogContent className="sm:max-w-[580px] w-[95vw] max-h-[85dvh] flex flex-col p-0 overflow-hidden gap-0">
                <DialogHeader className="px-5 pt-5 pb-3 border-b border-border shrink-0">
                    <DialogTitle className="text-base">
                        {type === "spell" ? "Add Spells to Spellbook" : "Add Items to Inventory"}
                    </DialogTitle>
                    <DialogDescription className="text-xs">
                        Tap any {type} to read its full description before adding. Changes save live.
                    </DialogDescription>
                </DialogHeader>

                {/* Fixed Filter & Search Header */}
                <div className="px-5 py-3 border-b border-border/70 bg-muted/25 space-y-2.5 shrink-0">
                    <div className="flex items-center gap-2">
                        <div className="relative flex-1">
                            <Search className="absolute left-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted-foreground pointer-events-none" />
                            <Input
                                placeholder={
                                    type === "spell"
                                        ? "Search by name, school, or effect..."
                                        : `Search ${allEntries.length} items...`
                                }
                                value={query}
                                onChange={(e) => setQuery(e.target.value)}
                                className="pl-8 pr-7 h-9 text-xs bg-background"
                                autoFocus
                            />
                            {query && (
                                <button
                                    type="button"
                                    onClick={() => setQuery("")}
                                    aria-label="Clear search"
                                    className="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                                >
                                    <X className="w-3.5 h-3.5" />
                                </button>
                            )}
                        </div>

                        {type === "item" && (
                            <div className="flex items-center gap-1.5 shrink-0">
                                <span className="text-[11px] font-semibold uppercase text-muted-foreground">Qty</span>
                                <Input
                                    type="number"
                                    min={1}
                                    max={999}
                                    value={quantity}
                                    onFocus={(e) => e.currentTarget.select()}
                                    onChange={(e) =>
                                        setQuantity(Math.max(1, parseInt(e.target.value, 10) || 1))
                                    }
                                    className="w-16 h-9 text-center font-mono tabular-nums font-bold text-xs bg-background"
                                />
                            </div>
                        )}
                    </div>

                    {type === "spell" ? (
                        <div className="space-y-2">
                            {/* Spell Level Filter Pills (All + 0..9) */}
                            <div className="flex flex-wrap items-center gap-1">
                                <button
                                    type="button"
                                    onClick={() => setSpellLevelFilter("all")}
                                    className={cn(
                                        "px-2 py-0.5 rounded-md text-[11px] font-semibold border transition-colors",
                                        spellLevelFilter === "all"
                                            ? "bg-indigo-600 text-white border-indigo-600"
                                            : "bg-background text-muted-foreground border-border hover:text-foreground"
                                    )}
                                >
                                    All
                                </button>
                                {availableSpellLevels.map((lvl) => (
                                    <button
                                        key={lvl}
                                        type="button"
                                        onClick={() => setSpellLevelFilter(String(lvl))}
                                        className={cn(
                                            "px-2 py-0.5 rounded-md text-[11px] font-mono font-semibold border transition-colors",
                                            spellLevelFilter === String(lvl)
                                                ? "bg-indigo-600 text-white border-indigo-600"
                                                : "bg-background text-muted-foreground border-border hover:text-foreground"
                                        )}
                                    >
                                        {lvl === 0 ? "Cantrip" : `L${lvl}`}
                                    </button>
                                ))}
                            </div>

                            {/* Secondary Scope Toggles: Class List + Ritual + Result Count */}
                            <div className="flex items-center justify-between gap-2 flex-wrap">
                                <div className="flex items-center gap-1.5 flex-wrap">
                                    {hasClassFilteredSpells && (
                                        <button
                                            type="button"
                                            onClick={() => setSpellClassOnly((prev) => !prev)}
                                            className={cn(
                                                "px-2 py-0.5 rounded-md text-[11px] font-semibold border transition-colors capitalize",
                                                spellClassOnly
                                                    ? "bg-violet-600 text-white border-violet-600"
                                                    : "bg-background text-muted-foreground border-border hover:text-foreground"
                                            )}
                                        >
                                            {spellClassOnly ? `${primaryClassLabel} List` : "All Classes"}
                                        </button>
                                    )}
                                    <button
                                        type="button"
                                        onClick={() => setSpellRitualOnly((prev) => !prev)}
                                        className={cn(
                                            "px-2 py-0.5 rounded-md text-[11px] font-semibold border transition-colors",
                                            spellRitualOnly
                                                ? "bg-amber-600 text-white border-amber-600"
                                                : "bg-background text-muted-foreground border-border hover:text-foreground"
                                        )}
                                    >
                                        Ritual Only
                                    </button>
                                </div>
                                <span className="text-[11px] font-mono tabular-nums text-muted-foreground">
                                    {filteredResults.length} spell{filteredResults.length === 1 ? "" : "s"}
                                </span>
                            </div>
                        </div>
                    ) : (
                        <div className="flex items-center justify-between gap-2 flex-wrap">
                            <div className="flex flex-wrap gap-1">
                                {[
                                    { id: "all", label: "All" },
                                    { id: "weapon", label: "Weapons" },
                                    { id: "armor", label: "Armor" },
                                    { id: "consumable", label: "Potions & Scrolls" }
                                ].map((tab) => (
                                    <button
                                        key={tab.id}
                                        type="button"
                                        onClick={() => setItemCategoryFilter(tab.id)}
                                        className={cn(
                                            "px-2 py-0.5 rounded-md text-[11px] font-semibold border transition-colors",
                                            itemCategoryFilter === tab.id
                                                ? "bg-indigo-600 text-white border-indigo-600"
                                                : "bg-background text-muted-foreground border-border hover:text-foreground"
                                        )}
                                    >
                                        {tab.label}
                                    </button>
                                ))}
                            </div>

                            <div className="flex items-center gap-1">
                                {[1, 5, 10, 20].map((preset) => (
                                    <button
                                        key={preset}
                                        type="button"
                                        onClick={() => setQuantity(preset)}
                                        className={cn(
                                            "px-1.5 py-0.5 rounded text-[10px] font-mono font-bold border transition-colors",
                                            quantity === preset
                                                ? "bg-amber-500 text-slate-950 border-amber-400"
                                                : "bg-background border-border text-muted-foreground hover:text-foreground"
                                        )}
                                    >
                                        ×{preset}
                                    </button>
                                ))}
                            </div>
                        </div>
                    )}
                </div>

                {/* Scrollable Catalog Results with Expandable Full Descriptions */}
                <div
                    className="flex-1 min-h-0 overflow-y-auto overscroll-contain px-5 py-3 space-y-1.5"
                    onWheel={(e) => e.stopPropagation()}
                >
                    {filteredResults.length === 0 ? (
                        <div className="text-center text-xs text-muted-foreground py-10 flex flex-col items-center gap-2">
                            <SearchX className="h-7 w-7 opacity-50" />
                            <span>
                                No {type}s found{query ? ` matching "${query}"` : ""}.
                            </span>
                        </div>
                    ) : (
                        filteredResults.map((entry) => {
                            const addedCount = recentlyAdded[entry.id] || 0;
                            const isInSpellbook = type === "spell" && existingSpellIds.has(entry.id);
                            const isExpanded = expandedId === entry.id;
                            const schoolAbbr = String(entry.school || "").substring(0, 3).toUpperCase();
                            const components = type === "spell" ? formatComponents(entry.components) : null;

                            return (
                                <div
                                    key={entry.id}
                                    className={cn(
                                        "rounded-xl border transition-colors overflow-hidden",
                                        isExpanded
                                            ? "border-indigo-500/50 bg-muted/35"
                                            : "border-border bg-background hover:bg-muted/25"
                                    )}
                                >
                                    <div
                                        role="button"
                                        tabIndex={0}
                                        onClick={() => setExpandedId(isExpanded ? null : entry.id)}
                                        onKeyDown={(e) => {
                                            if (e.key === "Enter" || e.key === " ") {
                                                e.preventDefault();
                                                setExpandedId(isExpanded ? null : entry.id);
                                            }
                                        }}
                                        className="flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer select-none"
                                    >
                                        <div className="min-w-0 flex-1">
                                            <div className="flex items-center gap-1.5 flex-wrap">
                                                <span className="font-semibold text-xs text-foreground truncate">
                                                    {entry.name}
                                                </span>
                                                {type === "spell" && entry.isConcentration && (
                                                    <Badge
                                                        variant="outline"
                                                        className="text-[9px] h-4 px-1 border-purple-500/40 text-purple-600 dark:text-purple-400"
                                                    >
                                                        C
                                                    </Badge>
                                                )}
                                                {type === "spell" && entry.isRitual && (
                                                    <Badge
                                                        variant="outline"
                                                        className="text-[9px] h-4 px-1 border-amber-500/40 text-amber-600 dark:text-amber-400"
                                                    >
                                                        R
                                                    </Badge>
                                                )}
                                                {addedCount > 0 && type === "item" && (
                                                    <Badge className="bg-emerald-600 text-white text-[9px] h-4 px-1.5">
                                                        <Check className="w-2.5 h-2.5 mr-0.5" />
                                                        +{addedCount}
                                                    </Badge>
                                                )}
                                            </div>
                                            <div className="text-[11px] text-muted-foreground truncate mt-0.5">
                                                {type === "spell"
                                                    ? `${entry.level === 0 ? "Cantrip" : `Level ${entry.level}`} · ${getSchoolName(schoolAbbr)} · ${entry.castingTime} · ${entry.range}`
                                                    : `${entry.type} · ${entry.costAmount || 0} ${entry.costCurrency || "gp"}${
                                                          entry.damageDice
                                                              ? ` · ${entry.damageDice} ${entry.damageType || ""}`
                                                              : ""
                                                      }`}
                                            </div>
                                        </div>

                                        <div className="flex items-center gap-1.5 shrink-0">
                                            {isInSpellbook ? (
                                                <Badge
                                                    variant="secondary"
                                                    className="h-7 px-2.5 text-[11px] gap-1 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30"
                                                >
                                                    <Check className="w-3 h-3" /> In Book
                                                </Badge>
                                            ) : (
                                                <Button
                                                    type="button"
                                                    size="sm"
                                                    variant="outline"
                                                    onClick={(e) => handleAdd(e, entry)}
                                                    className="h-7 px-2.5 text-xs hover:bg-indigo-600 hover:text-white hover:border-indigo-600"
                                                >
                                                    <Plus className="w-3 h-3 mr-1" />
                                                    {type === "item" && quantity > 1 ? `Add ×${quantity}` : "Add"}
                                                </Button>
                                            )}
                                            <ChevronDown
                                                className={cn(
                                                    "w-3.5 h-3.5 text-muted-foreground transition-transform duration-150",
                                                    isExpanded && "rotate-180"
                                                )}
                                            />
                                        </div>
                                    </div>

                                    {isExpanded && (
                                        <div className="px-3.5 pb-3 pt-2 border-t border-border/60 bg-muted/20 space-y-2 text-xs">
                                            {type === "spell" && (
                                                <div className="flex flex-wrap gap-1.5">
                                                    {entry.duration && (
                                                        <Badge variant="outline" className="text-[10px] font-normal">
                                                            Duration: {formatDuration(entry.duration)}
                                                        </Badge>
                                                    )}
                                                    {components && (
                                                        <Badge variant="outline" className="text-[10px] font-normal">
                                                            Components: {components}
                                                        </Badge>
                                                    )}
                                                    {Array.isArray(entry.classes) && entry.classes.length > 0 && (
                                                        <Badge
                                                            variant="outline"
                                                            className="text-[10px] font-normal capitalize"
                                                        >
                                                            {entry.classes.join(", ")}
                                                        </Badge>
                                                    )}
                                                </div>
                                            )}
                                            <p className="text-xs sm:text-sm text-foreground/85 leading-relaxed whitespace-pre-line">
                                                {entry.description || entry.trueEffect || "No description available."}
                                            </p>
                                        </div>
                                    )}
                                </div>
                            );
                        })
                    )}
                </div>
            </DialogContent>
        </Dialog>
    );
}
