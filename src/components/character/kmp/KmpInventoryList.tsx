"use client";

import React, { useState } from "react";
import { cn } from "@/lib/utils";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import {
    ChevronDown,
    Eye,
    Link2,
    Link2Off,
    Minus,
    Package,
    Plus,
    Search,
    ShieldAlert,
    Skull,
    Sparkles,
    Trash2,
    Wand2,
    X,
    Zap
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { KmpAddContentDialog } from "./KmpAddContentDialog";
import { TooltipProvider } from "@/components/ui/tooltip";
import { KmpEncumbranceBar } from "./KmpEncumbranceBar";

function formatModifier(modifier: any): string {
    const { type, target, value, condition, max } = modifier;
    let targetLabel = target;
    const abilities = ["str", "dex", "con", "int", "wis", "cha"];
    if (abilities.includes(target.toLowerCase())) {
        targetLabel = target.toUpperCase() + " score";
    } else {
        const targetMap: Record<string, string> = {
            ac: "AC",
            hp: "HP",
            speed: "Speed",
            initiative: "Initiative",
            acrobatics: "Acrobatics",
            "animal handling": "Animal Handling",
            arcana: "Arcana",
            athletics: "Athletics",
            deception: "Deception",
            history: "History",
            insight: "Insight",
            intimidation: "Intimidation",
            investigation: "Investigation",
            medicine: "Medicine",
            nature: "Nature",
            perception: "Perception",
            performance: "Performance",
            persuasion: "Persuasion",
            religion: "Religion",
            "sleight of hand": "Sleight of Hand",
            stealth: "Stealth",
            survival: "Survival"
        };
        targetLabel =
            targetMap[target.toLowerCase()] || target.charAt(0).toUpperCase() + target.slice(1).toLowerCase();
    }

    switch (type) {
        case "bonus":
            return `+${value} to ${targetLabel}`;
        case "set":
            return `Set ${targetLabel} to ${value}`;
        case "override":
            return `Override ${targetLabel} to ${value}`;
        case "ability_increase":
            return `+${value} to ${target.toUpperCase()}${max ? ` (max ${max})` : ""}`;
        case "ability_point_grant":
            return `+${value} Ability Score Increase point${Number(value) !== 1 ? "s" : ""}`;
        case "skill_proficiency":
            return `Proficiency in ${targetLabel}`;
        case "expertise":
            return `Expertise in ${targetLabel}`;
        case "saving_throw_proficiency":
            return `${target.toUpperCase()} saving throw proficiency`;
        case "armor_proficiency":
            return `${targetLabel} proficiency`;
        case "weapon_proficiency":
            return `${targetLabel} proficiency`;
        case "language":
            return `Speak ${targetLabel}`;
        default:
            return condition
                ? `${type}: ${value} to ${targetLabel} (${condition})`
                : `${type}: ${value} to ${targetLabel}`;
    }
}

function getItemCategory(item: any): "weapon" | "armor" | "consumable" | "treasure" | "misc" {
    if (!item) return "misc";
    const typeLower = (item.type || "").toLowerCase();
    const categoryLower = (item.category || "").toLowerCase();
    const nameLower = (item.name || "").toLowerCase();

    if (categoryLower === "weapon" || typeLower.includes("weapon")) return "weapon";
    if (categoryLower === "armor" || typeLower.includes("armor") || typeLower.includes("shield")) return "armor";
    if (
        categoryLower === "consumable" ||
        typeLower.includes("potion") ||
        typeLower.includes("scroll") ||
        nameLower.includes("potion") ||
        nameLower.includes("scroll")
    ) {
        return "consumable";
    }
    if (
        categoryLower === "treasure" ||
        typeLower.includes("treasure") ||
        typeLower.includes("gem") ||
        typeLower.includes("art object") ||
        typeLower.includes("(gem)") ||
        typeLower.includes("(art")
    ) {
        return "treasure";
    }
    return "misc";
}

function isEquippable(item: any): boolean {
    const cat = getItemCategory(item);
    return cat === "weapon" || cat === "armor" || cat === "misc";
}

function isConsumable(item: any): boolean {
    return getItemCategory(item) === "consumable";
}

function isTreasureItem(item: any): boolean {
    return getItemCategory(item) === "treasure";
}

type InventoryCategory = "all" | "equipment" | "consumables" | "treasures";

export function KmpInventoryList() {
    const { viewModel, state } = useKmpCharacter();
    const [selectedCategory, setSelectedCategory] = useState<InventoryCategory>("all");
    const [searchQuery, setSearchQuery] = useState("");
    const [expandedItems, setExpandedItems] = useState<Set<number>>(new Set());

    const getDisplayName = (entry: any) => {
        const item = entry.item;
        if (!item) return "";
        const requiresAttunement = item.requiresAttunement || false;
        const isMagical = item.isMagical || entry.isAttuned || requiresAttunement;
        const isUnidentified = entry.isIdentified === false && isMagical;
        return (isUnidentified ? item.name : item.trueName || item.name) || "";
    };

    const inventory = [...(state?.resolvedItems || [])].sort((a: any, b: any) => {
        // Equipped items first, then alphabetical
        if (a.equipped !== b.equipped) return a.equipped ? -1 : 1;
        return getDisplayName(a).localeCompare(getDisplayName(b));
    });

    const attunedCount = inventory.filter((i: any) => i.isAttuned).length;
    const isThief13Plus = (state?.character?.classes || []).some(
        (c: any) =>
            String(c.classId).toLowerCase() === "rogue" &&
            (c.level ?? 0) >= 13 &&
            String(c.subclassId || "").toLowerCase().includes("thief")
    );
    const maxAttunements = isThief13Plus ? 4 : 3;

    const toggleExpand = (itemId: number) => {
        setExpandedItems((prev) => {
            const next = new Set(prev);
            if (next.has(itemId)) next.delete(itemId);
            else next.add(itemId);
            return next;
        });
    };

    const q = searchQuery.trim().toLowerCase();
    const filteredInventory = inventory.filter((entry: any) => {
        if (q) {
            const name = getDisplayName(entry).toLowerCase();
            const type = String(entry.item?.type || "").toLowerCase();
            if (!name.includes(q) && !type.includes(q)) return false;
        }
        if (selectedCategory === "all") return true;
        const cat = getItemCategory(entry.item);
        if (selectedCategory === "consumables") return cat === "consumable";
        if (selectedCategory === "treasures") return cat === "treasure";
        if (selectedCategory === "equipment") return cat === "weapon" || cat === "armor" || cat === "misc";
        return true;
    });

    const categoryCounts = {
        all: inventory.length,
        equipment: inventory.filter((e: any) => ["weapon", "armor", "misc"].includes(getItemCategory(e.item))).length,
        consumables: inventory.filter((e: any) => getItemCategory(e.item) === "consumable").length,
        treasures: inventory.filter((e: any) => getItemCategory(e.item) === "treasure").length
    };

    if (inventory.length === 0) {
        return (
            <div className="bg-card rounded-2xl p-4 shadow-xs border border-border space-y-4">
                <div className="flex items-center justify-between gap-2">
                    <h2 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider">
                        Inventory &amp; Encumbrance
                    </h2>
                    <KmpAddContentDialog type="item" />
                </div>
                <KmpEncumbranceBar />
                <div className="flex flex-col items-center justify-center py-8 gap-2 border border-dashed border-border rounded-xl text-muted-foreground text-sm">
                    <Package className="w-6 h-6 opacity-50" />
                    <span>Your pack is empty.</span>
                </div>
            </div>
        );
    }

    return (
        <TooltipProvider delayDuration={200} skipDelayDuration={100}>
            <div className="bg-card rounded-2xl shadow-xs border border-border overflow-hidden">
                {/* Top Header: Encumbrance + Attunement + Add Item */}
                <div className="p-4 border-b border-border/70 space-y-3">
                    <div className="flex items-center justify-between flex-wrap gap-2">
                        <div className="flex items-center gap-2.5 flex-wrap">
                            <h2 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider">
                                Inventory
                            </h2>
                            <Badge
                                variant="secondary"
                                className={cn(
                                    "gap-1 font-mono tabular-nums text-[11px]",
                                    attunedCount >= maxAttunements
                                        ? "bg-red-500/15 text-red-700 dark:text-red-300 border border-red-500/30"
                                        : "bg-purple-500/10 text-purple-700 dark:text-purple-300 border border-purple-500/25"
                                )}
                            >
                                <Link2 className="w-3 h-3" />
                                Attuned {attunedCount}/{maxAttunements}
                            </Badge>
                        </div>
                        <KmpAddContentDialog type="item" />
                    </div>

                    <KmpEncumbranceBar />

                    {/* Search + Category Pills */}
                    <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2 pt-0.5">
                        <div className="relative flex-1">
                            <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                            <Input
                                value={searchQuery}
                                onChange={(e) => setSearchQuery(e.target.value)}
                                placeholder="Filter gear..."
                                className="h-8 pl-8 pr-7 text-xs bg-background/60"
                            />
                            {searchQuery && (
                                <button
                                    type="button"
                                    onClick={() => setSearchQuery("")}
                                    aria-label="Clear item search"
                                    className="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                                >
                                    <X className="w-3.5 h-3.5" />
                                </button>
                            )}
                        </div>

                        <div className="flex flex-wrap gap-1">
                            {(["all", "equipment", "consumables", "treasures"] as InventoryCategory[]).map((cat) => (
                                <button
                                    key={cat}
                                    type="button"
                                    onClick={() => setSelectedCategory(cat)}
                                    className={cn(
                                        "inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-medium capitalize border transition-colors",
                                        selectedCategory === cat
                                            ? "bg-indigo-600 text-white border-indigo-600"
                                            : "bg-background text-muted-foreground border-border hover:text-foreground"
                                    )}
                                >
                                    <span>
                                        {cat === "consumables" ? "Consumables" : cat === "equipment" ? "Gear" : cat}
                                    </span>
                                    <span
                                        className={cn(
                                            "text-[10px] font-mono tabular-nums",
                                            selectedCategory === cat ? "text-white/80" : "text-muted-foreground/70"
                                        )}
                                    >
                                        {categoryCounts[cat]}
                                    </span>
                                </button>
                            ))}
                        </div>
                    </div>
                </div>

                {/* Calm 1-Line Item Rows */}
                <div className="p-4">
                    {filteredInventory.length === 0 ? (
                        <div className="py-8 text-center text-xs text-muted-foreground border border-dashed border-border rounded-xl">
                            No items match the current filter.
                        </div>
                    ) : (
                        <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden bg-background/60">
                            {filteredInventory.map((entry: any) => {
                                const item = entry.item;
                                const showProfWarning = entry.equipped && viewModel && !viewModel.isProficient(entry);
                                const requiresAttunement = item.requiresAttunement || false;
                                const isAttuned = entry.isAttuned;
                                const isMagical = item.isMagical || isAttuned || requiresAttunement;
                                const isUnidentified = entry.isIdentified === false && isMagical;
                                const isCursedKnown =
                                    (item.isCursed && !isUnidentified) || (item.isCursed && entry.equipped);

                                const displayName = isUnidentified ? item.name : item.trueName || item.name;
                                const displayDesc = isUnidentified
                                    ? item.shownEffect || item.description
                                    : item.trueEffect || item.description;

                                const canEquip = isEquippable(item);
                                const isConsumableType = isConsumable(item);
                                const isTreasureType = isTreasureItem(item);
                                const isExpanded = expandedItems.has(entry.instanceId);
                                const hasActivatableUses =
                                    !isUnidentified &&
                                    !isConsumableType &&
                                    ((item.usesMax != null && item.usesMax > 0) ||
                                        (item.mechanics?.onUseEffects && item.mechanics.onUseEffects.length > 0));

                                return (
                                    <div
                                        key={entry.instanceId}
                                        className={cn(
                                            "transition-colors",
                                            isCursedKnown || showProfWarning
                                                ? "bg-red-500/[0.04]"
                                                : isMagical
                                                  ? "bg-purple-500/[0.03]"
                                                  : ""
                                        )}
                                    >
                                        <div
                                            onClick={() => toggleExpand(entry.instanceId)}
                                            className="flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer hover:bg-muted/40 transition-colors flex-wrap sm:flex-nowrap"
                                        >
                                            {/* Left: Status Icon + Name + Compact Meta */}
                                            <div className="flex items-center gap-2.5 min-w-0 flex-1">
                                                <span
                                                    className={cn(
                                                        "w-6 h-6 rounded-lg flex items-center justify-center shrink-0 border",
                                                        isCursedKnown
                                                            ? "bg-red-500/15 border-red-500/30 text-red-600 dark:text-red-400"
                                                            : showProfWarning
                                                              ? "bg-amber-500/15 border-amber-500/30 text-amber-600 dark:text-amber-400"
                                                              : isMagical
                                                                ? "bg-purple-500/10 border-purple-500/25 text-purple-600 dark:text-purple-400"
                                                                : "bg-muted border-border text-muted-foreground"
                                                    )}
                                                >
                                                    {isCursedKnown ? (
                                                        <Skull className="w-3.5 h-3.5" />
                                                    ) : showProfWarning ? (
                                                        <ShieldAlert className="w-3.5 h-3.5" />
                                                    ) : isMagical ? (
                                                        <Sparkles className="w-3.5 h-3.5" />
                                                    ) : (
                                                        <Package className="w-3.5 h-3.5" />
                                                    )}
                                                </span>

                                                <div className="min-w-0 flex-1">
                                                    <div className="flex items-center gap-1.5 flex-wrap">
                                                        <span
                                                            className={cn(
                                                                "text-sm truncate",
                                                                entry.equipped
                                                                    ? "font-semibold text-foreground"
                                                                    : "font-medium text-foreground/85"
                                                            )}
                                                            title={displayName}
                                                        >
                                                            {displayName}
                                                        </span>
                                                        {showProfWarning && (
                                                            <Badge
                                                                variant="outline"
                                                                className="text-[9px] h-4 px-1 border-amber-500/40 text-amber-700 dark:text-amber-300"
                                                            >
                                                                No Prof
                                                            </Badge>
                                                        )}
                                                        {isUnidentified && (
                                                            <Badge
                                                                variant="outline"
                                                                className="text-[9px] h-4 px-1 border-amber-500/40 text-amber-700 dark:text-amber-300 gap-0.5"
                                                            >
                                                                <Eye className="w-2.5 h-2.5" /> Unknown
                                                            </Badge>
                                                        )}
                                                        {isCursedKnown && (
                                                            <Badge
                                                                variant="outline"
                                                                className="text-[9px] h-4 px-1 border-red-500/40 text-red-700 dark:text-red-300"
                                                            >
                                                                Cursed
                                                            </Badge>
                                                        )}
                                                        {!isUnidentified && item.usesMax != null && item.usesMax > 0 && (
                                                            <Badge
                                                                variant="secondary"
                                                                className="text-[10px] h-4 px-1.5 font-mono tabular-nums bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border border-indigo-500/20"
                                                            >
                                                                {entry.currentUses ?? item.uses ?? item.usesMax}/
                                                                {item.usesMax} chg
                                                            </Badge>
                                                        )}
                                                    </div>

                                                    <div className="text-[11px] text-muted-foreground flex items-center gap-1.5 truncate mt-0.5">
                                                        <span className="capitalize">{item.type}</span>
                                                        {!isUnidentified && item.costAmount > 0 && (
                                                            <>
                                                                <span>·</span>
                                                                <span className="font-mono tabular-nums">
                                                                    {item.costAmount} gp
                                                                </span>
                                                            </>
                                                        )}
                                                        {isAttuned && (
                                                            <>
                                                                <span>·</span>
                                                                <span className="text-purple-600 dark:text-purple-400 font-medium">
                                                                    Attuned
                                                                </span>
                                                            </>
                                                        )}
                                                    </div>
                                                </div>
                                            </div>

                                            {/* Right: Quick Controls + Qty + ⌄ */}
                                            <div
                                                className="flex items-center gap-1.5 shrink-0 ml-auto"
                                                onClick={(e) => e.stopPropagation()}
                                            >
                                                {isUnidentified && (
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        className="h-7 px-2 text-[11px]"
                                                        onClick={() => viewModel?.identifyItem(entry.instanceId)}
                                                    >
                                                        Identify
                                                    </Button>
                                                )}

                                                {(requiresAttunement ||
                                                    item.description?.toLowerCase().includes("attunement")) &&
                                                    !isTreasureType &&
                                                    !isUnidentified && (
                                                        <button
                                                            type="button"
                                                            onClick={() => {
                                                                if (isAttuned && isCursedKnown) {
                                                                    alert(
                                                                        "This item is cursed and cannot be unattuned normally. Cast Remove Curse first."
                                                                    );
                                                                    return;
                                                                }
                                                                viewModel?.updateCharacterItemState(
                                                                    entry.instanceId,
                                                                    null,
                                                                    !isAttuned,
                                                                    null,
                                                                    null
                                                                );
                                                            }}
                                                            disabled={
                                                                (!isAttuned && attunedCount >= maxAttunements) ||
                                                                (isAttuned && isCursedKnown)
                                                            }
                                                            title={
                                                                isAttuned
                                                                    ? "Break attunement"
                                                                    : attunedCount >= maxAttunements
                                                                      ? "Max attunements reached"
                                                                      : "Attune to item"
                                                            }
                                                            className={cn(
                                                                "h-7 w-7 rounded-md border flex items-center justify-center transition-colors",
                                                                isAttuned
                                                                    ? "bg-purple-500/15 border-purple-500/40 text-purple-700 dark:text-purple-300"
                                                                    : "bg-background border-border text-muted-foreground hover:text-foreground disabled:opacity-40"
                                                            )}
                                                        >
                                                            {isAttuned ? (
                                                                <Link2 className="w-3.5 h-3.5" />
                                                            ) : (
                                                                <Link2Off className="w-3.5 h-3.5" />
                                                            )}
                                                        </button>
                                                    )}

                                                {hasActivatableUses && (
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        disabled={
                                                            item.usesMax != null &&
                                                            item.usesMax > 0 &&
                                                            (entry.currentUses ?? item.uses ?? item.usesMax) <= 0
                                                        }
                                                        className="h-7 px-2 text-[11px] gap-1 border-indigo-500/35 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/10"
                                                        onClick={() => viewModel?.useConsumableItem(entry.instanceId)}
                                                        title="Activate item / spend 1 charge"
                                                    >
                                                        <Zap className="w-3 h-3" /> Use
                                                    </Button>
                                                )}

                                                {isConsumableType ? (
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        className="h-7 px-2.5 text-[11px] border-emerald-500/40 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
                                                        onClick={() => viewModel?.useConsumableItem(entry.instanceId)}
                                                    >
                                                        Use
                                                    </Button>
                                                ) : canEquip && !isTreasureType ? (
                                                    <button
                                                        type="button"
                                                        onClick={() => {
                                                            if (entry.equipped && isCursedKnown) {
                                                                alert(
                                                                    "You cannot unequip a cursed item. Break the curse first."
                                                                );
                                                                return;
                                                            }
                                                            viewModel?.updateCharacterItemState(
                                                                entry.instanceId,
                                                                !entry.equipped,
                                                                null,
                                                                null,
                                                                null
                                                            );
                                                        }}
                                                        className={cn(
                                                            "h-7 px-2.5 rounded-md text-[11px] font-semibold border transition-colors",
                                                            entry.equipped
                                                                ? "bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/35"
                                                                : "bg-background text-muted-foreground border-border hover:text-foreground"
                                                        )}
                                                    >
                                                        {entry.equipped ? "Equipped" : "Equip"}
                                                    </button>
                                                ) : null}

                                                <ItemQuantityControl
                                                    instanceId={entry.instanceId}
                                                    quantity={entry.quantity}
                                                    onUpdateQuantity={(newQty) => {
                                                        if (newQty <= 0) {
                                                            viewModel?.removeCharacterItem(entry.instanceId);
                                                        } else {
                                                            viewModel?.updateCharacterItemState(
                                                                entry.instanceId,
                                                                null,
                                                                null,
                                                                null,
                                                                newQty
                                                            );
                                                        }
                                                    }}
                                                    onRemove={() => viewModel?.removeCharacterItem(entry.instanceId)}
                                                />

                                                <button
                                                    type="button"
                                                    onClick={() => toggleExpand(entry.instanceId)}
                                                    aria-label={isExpanded ? "Hide item details" : "Show item details"}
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

                                        {/* Expanded Details */}
                                        {isExpanded && (
                                            <div className="px-4 pb-3.5 pt-2.5 bg-muted/30 border-t border-border/50 space-y-2.5 text-xs">
                                                <p className="text-sm text-foreground/85 whitespace-pre-wrap leading-relaxed">
                                                    {displayDesc || "No description available."}
                                                </p>

                                                {isUnidentified && (
                                                    <p className="text-xs italic text-muted-foreground">
                                                        This item&apos;s true nature is unknown. Identify it to reveal its
                                                        properties.
                                                    </p>
                                                )}

                                                {!isUnidentified && item.modifiers && item.modifiers.length > 0 && (
                                                    <div className="pt-2 border-t border-border/50 space-y-1">
                                                        <span className="text-[10px] uppercase tracking-wider font-semibold text-muted-foreground block">
                                                            Properties
                                                        </span>
                                                        {item.modifiers.map((mod: any, idx: number) => (
                                                            <div
                                                                key={idx}
                                                                className="flex items-start gap-1.5 text-xs text-foreground"
                                                            >
                                                                <span className="text-emerald-600 dark:text-emerald-400 font-bold">
                                                                    ✓
                                                                </span>
                                                                <span>{formatModifier(mod)}</span>
                                                            </div>
                                                        ))}
                                                    </div>
                                                )}

                                                {!isUnidentified && item.mechanics && (
                                                    <div className="pt-2 border-t border-border/50 flex flex-wrap gap-1.5 text-[11px]">
                                                        {(item.mechanics.extraDamage || []).map(
                                                            (ed: any, idx: number) => (
                                                                <Badge
                                                                    key={`ed-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-orange-500/10 text-orange-700 dark:text-orange-300 border border-orange-500/25"
                                                                >
                                                                    +{ed.dice} {ed.damageType}
                                                                    {ed.condition ? ` (${ed.condition})` : ""}
                                                                </Badge>
                                                            )
                                                        )}
                                                        {(item.mechanics.grantedSpells || []).map(
                                                            (gs: any, idx: number) => (
                                                                <Badge
                                                                    key={`gs-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-purple-500/10 text-purple-700 dark:text-purple-300 border border-purple-500/25"
                                                                >
                                                                    Casts {gs.spellName || gs.spellId} (
                                                                    {gs.chargeCost || 1} chg)
                                                                </Badge>
                                                            )
                                                        )}
                                                        {(item.mechanics.resistances || []).map(
                                                            (res: string, idx: number) => (
                                                                <Badge
                                                                    key={`res-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-sky-500/10 text-sky-700 dark:text-sky-300 border border-sky-500/25"
                                                                >
                                                                    Resistant: {res}
                                                                </Badge>
                                                            )
                                                        )}
                                                        {(item.mechanics.immunities || []).map(
                                                            (imm: string, idx: number) => (
                                                                <Badge
                                                                    key={`imm-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/25"
                                                                >
                                                                    Immune: {imm}
                                                                </Badge>
                                                            )
                                                        )}
                                                        {(item.mechanics.advantageOn || []).map(
                                                            (adv: string, idx: number) => (
                                                                <Badge
                                                                    key={`adv-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-amber-500/10 text-amber-700 dark:text-amber-300 border border-amber-500/25"
                                                                >
                                                                    Advantage: {adv}
                                                                </Badge>
                                                            )
                                                        )}
                                                        {item.mechanics.rechargeRule &&
                                                            item.mechanics.rechargeRule !== "none" && (
                                                                <Badge
                                                                    variant="secondary"
                                                                    className="bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border border-indigo-500/25"
                                                                >
                                                                    Recharges {item.mechanics.rechargeDice || "all"} on{" "}
                                                                    {item.mechanics.rechargeRule.replace("_", " ")}
                                                                </Badge>
                                                            )}
                                                        {(item.mechanics.onUseEffects || []).map(
                                                            (eff: any, idx: number) => (
                                                                <Badge
                                                                    key={`eff-${idx}`}
                                                                    variant="secondary"
                                                                    className="bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/25"
                                                                >
                                                                    On Use:{" "}
                                                                    {eff.summary ||
                                                                        `${eff.kind}${eff.dice ? ` ${eff.dice}` : eff.flatAmount ? ` ${eff.flatAmount}` : ""}`}
                                                                </Badge>
                                                            )
                                                        )}
                                                    </div>
                                                )}

                                                {isCursedKnown && (
                                                    <div className="p-2.5 bg-red-500/10 border border-red-500/30 rounded-lg space-y-1.5">
                                                        <div className="flex items-center gap-1.5 text-red-700 dark:text-red-400 font-semibold text-xs">
                                                            <Skull className="w-3.5 h-3.5" /> Curse Active
                                                        </div>
                                                        <p className="text-xs text-red-700/90 dark:text-red-300">
                                                            Cast Remove Curse before unequipping or unattuning.
                                                        </p>
                                                        <Button
                                                            variant="outline"
                                                            size="sm"
                                                            className="h-7 text-xs border-red-500/40 text-red-700 dark:text-red-300 hover:bg-red-500/15"
                                                            onClick={(e) => {
                                                                e.stopPropagation();
                                                                if (
                                                                    confirm(
                                                                        "Has 'Remove Curse' been cast on this item?"
                                                                    )
                                                                ) {
                                                                    viewModel?.breakCurse(entry.instanceId);
                                                                }
                                                            }}
                                                        >
                                                            <Wand2 className="w-3 h-3 mr-1.5" /> Break Curse &amp;
                                                            Unequip
                                                        </Button>
                                                    </div>
                                                )}
                                            </div>
                                        )}
                                    </div>
                                );
                            })}
                        </div>
                    )}
                </div>
            </div>
        </TooltipProvider>
    );
}

function ItemQuantityControl({
    instanceId,
    quantity,
    onUpdateQuantity,
    onRemove
}: {
    instanceId: number;
    quantity: number;
    onUpdateQuantity: (newQty: number) => void;
    onRemove: () => void;
}) {
    const [localQty, setLocalQty] = React.useState<string>(String(quantity));
    const [isFocused, setIsFocused] = React.useState(false);
    const debounceRef = React.useRef<ReturnType<typeof setTimeout> | null>(null);

    React.useEffect(() => {
        if (!isFocused) {
            setLocalQty(String(quantity));
        }
    }, [quantity, isFocused, instanceId]);

    React.useEffect(() => {
        return () => {
            if (debounceRef.current) clearTimeout(debounceRef.current);
        };
    }, []);

    const scheduleCommit = (nextNum: number) => {
        if (debounceRef.current) clearTimeout(debounceRef.current);
        debounceRef.current = setTimeout(() => {
            onUpdateQuantity(nextNum);
        }, 180);
    };

    const handleStep = (delta: number) => {
        const currentNum = parseInt(localQty, 10) || quantity || 1;
        const nextNum = currentNum + delta;
        if (nextNum <= 0) {
            if (debounceRef.current) clearTimeout(debounceRef.current);
            onRemove();
            return;
        }
        setLocalQty(String(nextNum));
        scheduleCommit(nextNum);
    };

    const commitDirectInput = () => {
        setIsFocused(false);
        if (debounceRef.current) clearTimeout(debounceRef.current);
        const parsed = parseInt(localQty, 10);
        if (isNaN(parsed) || parsed < 0) {
            setLocalQty(String(quantity));
            return;
        }
        if (parsed === 0) {
            onRemove();
            return;
        }
        if (parsed !== quantity) {
            onUpdateQuantity(parsed);
        }
    };

    const currentNumeric = parseInt(localQty, 10) || quantity;

    return (
        <div className="flex items-center rounded-md border border-border bg-background overflow-hidden">
            <button
                type="button"
                className="h-7 w-6 flex items-center justify-center text-muted-foreground hover:text-destructive hover:bg-muted transition-colors"
                onClick={() => handleStep(-1)}
                title={currentNumeric <= 1 ? "Remove item" : "Decrease quantity (-1)"}
            >
                {currentNumeric <= 1 ? <Trash2 className="w-3 h-3" /> : <Minus className="w-3 h-3" />}
            </button>

            <input
                type="number"
                min={0}
                max={9999}
                value={localQty}
                onFocus={(e) => {
                    setIsFocused(true);
                    e.currentTarget.select();
                }}
                onChange={(e) => {
                    const val = e.target.value;
                    setLocalQty(val);
                    const parsed = parseInt(val, 10);
                    if (!isNaN(parsed) && parsed > 0) {
                        scheduleCommit(parsed);
                    }
                }}
                onBlur={commitDirectInput}
                onKeyDown={(e) => {
                    if (e.key === "Enter") e.currentTarget.blur();
                }}
                title="Type exact quantity"
                className="w-9 h-7 text-center text-xs font-mono tabular-nums font-semibold bg-transparent text-foreground focus:outline-none border-x border-border/60"
            />

            <button
                type="button"
                className="h-7 w-6 flex items-center justify-center text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
                onClick={() => handleStep(1)}
                title="Increase quantity (+1)"
            >
                <Plus className="w-3 h-3" />
            </button>
        </div>
    );
}
