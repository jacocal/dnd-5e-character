"use client";

import React, { useEffect, useRef, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import {
    ChevronDown,
    Flame,
    Focus,
    Shield,
    Sparkles,
    Sword,
    Wand2,
    Zap
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { getSchoolName, formatDuration } from "@/lib/format-description";
import { KmpCompanionPanel } from "./KmpCompanionPanel";
import { KmpSpellSlotsTracker } from "./KmpSpellSlotsTracker";
import {
    CONCENTRATION_AUTO_ON_RIDER_IDS,
    formatRiderShortBonus,
    getRemainingUsesForRider,
    KmpCombatTogglesBar
} from "./KmpCombatTogglesBar";

type TurnFilter = "all" | "action" | "bonus" | "reaction" | "weapons" | "spells";
type EconomyBucket = "ongoing" | "action" | "bonus" | "reaction";

function classifyEconomy(castingTimeRaw: string | undefined, actionCategory: string): EconomyBucket | null {
    if (actionCategory === "concentration" || actionCategory === "ongoing") return "ongoing";
    const ct = String(castingTimeRaw || "1 Action").toLowerCase();
    if (ct.includes("reaction")) return "reaction";
    if (ct.includes("bonus")) return "bonus";
    // Exclude long out-of-combat casting times (1 minute, 10 minutes, 1 hour, 8 hours) from Turn View
    if (
        (actionCategory === "spell" || actionCategory === "cantrip") &&
        (ct.includes("minute") || ct.includes("hour"))
    ) {
        return null;
    }
    return "action";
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

export function KmpAttacksList() {
    const { state, viewModel, openRollComposer, executeInstantRoll } = useKmpCharacter();
    const rawActions: any[] = state?.actions || [];
    const resolvedSpells: any[] = state?.resolvedSpells || [];
    const grantSlots: any[] = state?.spellGrantSlots || [];
    const availableRiders: any[] = state?.availableRiders || [];
    const masteryLimit: number = state?.weaponMasteryLimit ?? 0;
    const masteredIds: string[] = state?.masteredWeaponIds || [];
    const pb: number = state?.resolvedCombatStats?.proficiencyBonus ?? 2;
    const primarySpellStat = (state?.resolvedSpellcastingStats || [])[0];
    const hasSpellcasting = (state?.resolvedSpellcastingStats || []).length > 0 || resolvedSpells.length > 0;

    const [turnFilter, setTurnFilter] = useState<TurnFilter>("all");
    const [activeStanceIds, setActiveStanceIds] = useState<string[]>([]);
    const [armedResourceRiderIds, setArmedResourceRiderIds] = useState<string[]>([]);
    const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});
    const seenConcRiderIdsRef = useRef<Set<string>>(new Set());

    const availableRiderKey = availableRiders.map((r: any) => r.id).join("|");
    useEffect(() => {
        const availableSet = new Set(availableRiders.map((r: any) => r.id));

        const newlyAppearedConcRiders: string[] = [];
        for (const r of availableRiders) {
            if (CONCENTRATION_AUTO_ON_RIDER_IDS.has(r.id) && !seenConcRiderIdsRef.current.has(r.id)) {
                newlyAppearedConcRiders.push(r.id);
            }
        }
        const nextSeen = new Set<string>();
        for (const r of availableRiders) {
            if (CONCENTRATION_AUTO_ON_RIDER_IDS.has(r.id)) {
                nextSeen.add(r.id);
            }
        }
        seenConcRiderIdsRef.current = nextSeen;

        setActiveStanceIds((prev) => {
            const pruned = prev.filter((id) => availableSet.has(id));
            if (newlyAppearedConcRiders.length === 0) {
                return pruned.length === prev.length ? prev : pruned;
            }
            return Array.from(new Set([...pruned, ...newlyAppearedConcRiders]));
        });

        setArmedResourceRiderIds((prev) => {
            const pruned = prev.filter((id) => {
                if (!availableSet.has(id)) return false;
                const rider = availableRiders.find((r: any) => r.id === id);
                return rider ? getRemainingUsesForRider(rider, state) > 0 : false;
            });
            return pruned.length === prev.length ? prev : pruned;
        });
    }, [availableRiderKey]);

    if (!state?.character) return null;

    // Build lookup of spell metadata (description, components, duration, concentration, ritual, school)
    const spellMetaById = new Map<string, any>();
    for (const entry of resolvedSpells) {
        if (entry?.spell?.id) {
            spellMetaById.set(entry.spell.id, entry);
        }
    }

    // Merge engine actions + any prepared/always-prepared combat-timed spells (Action / Bonus / Reaction)
    // that don't deal direct damage (e.g. Shield, Counterspell, Misty Step, Absorb Elements, Web, Hold Person!)
    const seenIds = new Set<string>();
    const unifiedTurnItems: Array<any & { economy: EconomyBucket; spellMeta?: any }> = [];

    for (const atk of rawActions) {
        const bucket = classifyEconomy(atk.castingTime, atk.actionCategory);
        if (!bucket) continue;
        seenIds.add(atk.id);
        unifiedTurnItems.push({
            ...atk,
            economy: bucket,
            spellMeta: spellMetaById.get(atk.id)
        });
    }

    for (const entry of resolvedSpells) {
        const sp = entry?.spell;
        if (!sp || seenIds.has(sp.id)) continue;
        const lvl = sp.level ?? 0;
        const isReady =
            lvl === 0 ||
            entry.prepared === true ||
            entry.alwaysPrepared === true ||
            String(entry.source || "").endsWith("_fixed") ||
            String(entry.source || "").startsWith("choice:");
        if (!isReady) continue;

        const category = lvl === 0 ? "cantrip" : "spell";
        const bucket = classifyEconomy(sp.castingTime, category);
        if (!bucket) continue;

        const mech = sp.mechanics;
        const freeSlot = grantSlots.find(
            (g: any) => g.selectedSpellId === sp.id && g.grantsFreeCastPerLongRest && !g.freeCastUsed
        );

        seenIds.add(sp.id);
        unifiedTurnItems.push({
            id: sp.id,
            name: sp.name,
            actionCategory: category,
            castingTime: sp.castingTime || "1 Action",
            range: sp.range || "Self",
            spellLevel: lvl,
            isProficient: true,
            freeCastAvailable: !!freeSlot,
            toHitBonus:
                mech?.attackType && mech.attackType !== "none" ? (primarySpellStat?.attackBonus ?? null) : null,
            saveAbility: mech?.saveAbility ? String(mech.saveAbility).toUpperCase().slice(0, 3) : null,
            saveDC: mech?.saveAbility ? (primarySpellStat?.saveDC ?? null) : null,
            baseDamageDice: mech?.damage?.[0]?.dice ?? null,
            damageBonus: 0,
            damageType: mech?.damage?.[0]?.type ?? null,
            healingDice: mech?.healing?.dice ?? null,
            healingBonus: 0,
            eligibleRiders: [],
            activeTriggers: [],
            economy: bucket,
            spellMeta: entry
        });
    }

    // Apply user filter
    const filteredItems = unifiedTurnItems.filter((item) => {
        const isSpellLike = item.actionCategory === "spell" || item.actionCategory === "cantrip";
        const isWeaponLike = item.actionCategory === "weapon" || item.actionCategory === "unarmed";
        if (turnFilter === "action") return item.economy === "action";
        if (turnFilter === "bonus") return item.economy === "bonus";
        if (turnFilter === "reaction") return item.economy === "reaction";
        if (turnFilter === "weapons") return isWeaponLike;
        if (turnFilter === "spells") return isSpellLike || item.economy === "ongoing";
        return true;
    });

    // Sort within each bucket: for casters put cantrips & spells cleanly alongside weapons (weapons first or cantrips first by level)
    const sortBucket = (items: any[]) =>
        [...items].sort((a, b) => {
            const rank = (x: any) => {
                if (x.actionCategory === "cantrip") return 1;
                if (x.actionCategory === "spell") return 2 + (x.spellLevel ?? 1) * 0.1;
                if (x.actionCategory === "weapon") return 0.5;
                if (x.actionCategory === "feature") return 0.8;
                return 5;
            };
            const diff = rank(a) - rank(b);
            if (Math.abs(diff) > 0.001) return diff;
            return String(a.name || "").localeCompare(String(b.name || ""));
        });

    const ongoingItems = sortBucket(filteredItems.filter((i) => i.economy === "ongoing"));
    const actionItems = sortBucket(filteredItems.filter((i) => i.economy === "action"));
    const bonusItems = sortBucket(filteredItems.filter((i) => i.economy === "bonus"));
    const reactionItems = sortBucket(filteredItems.filter((i) => i.economy === "reaction"));

    const countAction = unifiedTurnItems.filter((i) => i.economy === "action").length;
    const countBonus = unifiedTurnItems.filter((i) => i.economy === "bonus").length;
    const countReaction = unifiedTurnItems.filter((i) => i.economy === "reaction").length;

    const handleToggleStance = (riderId: string) => {
        setActiveStanceIds((prev) => {
            if (prev.includes(riderId)) return prev.filter((id) => id !== riderId);
            let next = [...prev];
            if (riderId === "rider-brutal-strike") next = next.filter((id) => id !== "rider-reckless");
            else if (riderId === "rider-reckless") next = next.filter((id) => id !== "rider-brutal-strike");
            return [...next, riderId];
        });
    };

    const BONUS_ACTION_SMITE_IDS = new Set([
        "rider-divine-smite",
        "spell-divine-smite",
        "spell-searing-smite",
        "spell-thunderous-smite",
        "spell-wrathful-smite",
        "spell-shining-smite",
        "spell-blinding-smite",
        "spell-staggering-smite",
        "spell-banishing-smite",
        "spell-ensnaring-strike",
        "spell-hail-of-thorns",
        "spell-lightning-arrow"
    ]);

    const handleToggleArmedRider = (riderId: string) => {
        setArmedResourceRiderIds((prev) => {
            if (prev.includes(riderId)) return prev.filter((id) => id !== riderId);
            const next = BONUS_ACTION_SMITE_IDS.has(riderId)
                ? prev.filter((id) => !BONUS_ACTION_SMITE_IDS.has(id))
                : prev;
            return [...next, riderId];
        });
    };

    const toggleExpanded = (id: string) => {
        setExpandedIds((prev) => ({ ...prev, [id]: !prev[id] }));
    };

    const getSelectedRidersForAction = (riders: any[]): string[] => {
        const activeSet = new Set([...activeStanceIds, ...armedResourceRiderIds]);
        return riders
            .filter((r: any) => {
                if (String(r.id || "").startsWith("item-extra-")) return true;
                if (!activeSet.has(r.id)) return false;
                if (r.consumesSlotLevel || r.consumesResourceId) {
                    return getRemainingUsesForRider(r, state) > 0;
                }
                return true;
            })
            .map((r: any) => r.id);
    };

    const renderActionRow = (atk: any) => {
        const isConcentrationAction = atk.actionCategory === "concentration";
        const isOngoingAction = atk.actionCategory === "ongoing";
        const isZeroSlotRecurring = isConcentrationAction || isOngoingAction;
        const isSpell = atk.actionCategory === "spell" || atk.actionCategory === "cantrip";
        const isFeature = atk.actionCategory === "feature";
        const isWeapon = atk.actionCategory === "weapon";
        const isProficient = atk.isProficient !== false;
        const hasToHit = atk.toHitBonus != null;
        const hitBonus = atk.toHitBonus ?? 0;
        const riders: any[] = atk.eligibleRiders || [];
        const activeTriggers: string[] = atk.activeTriggers || [];
        const isMastered = masteredIds.includes(atk.id);
        const rawItem = (state?.resolvedItems || []).find((i: any) => i.item?.id === atk.id)?.item;
        const rawMasteryProp = rawItem?.weaponMastery;
        const spellObj = atk.spellMeta?.spell;
        const isExpanded = !!expandedIds[atk.id];

        const resolvedRollType = isZeroSlotRecurring
            ? "concentration"
            : isSpell
              ? "spell"
              : isFeature
                ? "feature"
                : "weapon_attack";

        const selectedForThisAction = getSelectedRidersForAction(riders);
        const armedPreviewRiders = riders.filter(
            (r: any) => selectedForThisAction.includes(r.id) && !String(r.id || "").startsWith("item-extra-")
        );

        const triggerInstantRoll = (e: React.MouseEvent) => {
            e.stopPropagation();
            executeInstantRoll({
                rollType: resolvedRollType,
                targetId: atk.id,
                selectedRiderIds: selectedForThisAction,
                slotLevel:
                    !isZeroSlotRecurring && atk.spellLevel && atk.spellLevel > 0 ? atk.spellLevel : null,
                useFreeCast: !isZeroSlotRecurring && atk.freeCastAvailable === true,
                label: atk.name
            });
            if (armedResourceRiderIds.length > 0) {
                setArmedResourceRiderIds([]);
            }
        };

        const openActionComposer = () => {
            openRollComposer({
                rollType: resolvedRollType,
                targetId: atk.id,
                selectedRiderIds: selectedForThisAction,
                slotLevel:
                    !isZeroSlotRecurring && atk.spellLevel && atk.spellLevel > 0 ? atk.spellLevel : null,
                useFreeCast: !isZeroSlotRecurring && atk.freeCastAvailable === true,
                label: atk.name
            });
        };

        const damageStr = atk.baseDamageDice
            ? `${atk.baseDamageDice}${
                  atk.damageBonus !== 0
                      ? atk.damageBonus > 0
                          ? `+${atk.damageBonus}`
                          : `${atk.damageBonus}`
                      : ""
              }`
            : null;

        const healStr = atk.healingDice
            ? `${atk.healingDice}${atk.healingBonus > 0 ? `+${atk.healingBonus}` : ""}`
            : null;

        const componentsStr = spellObj ? formatComponents(spellObj.components) : null;
        const schoolAbbr = spellObj?.school ? String(spellObj.school).substring(0, 3).toUpperCase() : null;

        const hasDetails =
            !!spellObj?.description ||
            activeTriggers.length > 0 ||
            !!atk.versatileDamageDice ||
            (isWeapon && !!rawMasteryProp && masteryLimit > 0 && isProficient) ||
            riders.length > 0;

        return (
            <div
                key={atk.id}
                className={cn(
                    "transition-colors",
                    isConcentrationAction
                        ? "bg-violet-500/[0.06]"
                        : isOngoingAction
                          ? "bg-amber-500/[0.06]"
                          : "bg-card/80"
                )}
            >
                <div
                    role="button"
                    tabIndex={0}
                    onClick={openActionComposer}
                    onKeyDown={(e) => {
                        if (e.key === "Enter" || e.key === " ") {
                            e.preventDefault();
                            openActionComposer();
                        }
                    }}
                    title={`Tap to open ${atk.name} in Composer (Physical Dice / Upcast / Portent)`}
                    className="group flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer select-none hover:bg-accent/60 active:bg-accent transition-colors"
                >
                    {/* Left: Icon + Name + Compact Tags */}
                    <div className="flex items-center gap-2.5 min-w-0 flex-1">
                        <span
                            className={cn(
                                "w-7 h-7 rounded-lg flex items-center justify-center shrink-0 border",
                                isConcentrationAction
                                    ? "bg-violet-500/15 border-violet-500/35 text-violet-700 dark:text-violet-300"
                                    : isOngoingAction
                                      ? "bg-amber-500/15 border-amber-500/35 text-amber-700 dark:text-amber-300"
                                      : isSpell
                                        ? atk.economy === "reaction"
                                            ? "bg-sky-500/12 border-sky-500/30 text-sky-700 dark:text-sky-300"
                                            : atk.economy === "bonus"
                                              ? "bg-emerald-500/12 border-emerald-500/30 text-emerald-700 dark:text-emerald-300"
                                              : "bg-indigo-500/12 border-indigo-500/30 text-indigo-700 dark:text-indigo-300"
                                        : isFeature
                                          ? "bg-amber-500/12 border-amber-500/30 text-amber-700 dark:text-amber-300"
                                          : isProficient
                                            ? "bg-muted border-border text-foreground/85"
                                            : "bg-amber-500/15 border-amber-500/35 text-amber-700"
                            )}
                        >
                            {isConcentrationAction ? (
                                <Focus className="w-3.5 h-3.5" />
                            ) : isOngoingAction ? (
                                <Sparkles className="w-3.5 h-3.5" />
                            ) : isSpell ? (
                                atk.economy === "reaction" ? (
                                    <Shield className="w-3.5 h-3.5" />
                                ) : atk.spellLevel === 0 ? (
                                    <Flame className="w-3.5 h-3.5" />
                                ) : (
                                    <Wand2 className="w-3.5 h-3.5" />
                                )
                            ) : isFeature ? (
                                <Sparkles className="w-3.5 h-3.5" />
                            ) : (
                                <Sword className="w-3.5 h-3.5" />
                            )}
                        </span>

                        <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-1.5 flex-wrap">
                                <span className="font-semibold text-sm text-foreground truncate group-hover:text-primary transition-colors">
                                    {atk.name}
                                </span>
                                {isSpell && (
                                    <span className="text-[10px] font-mono font-semibold px-1.5 py-0 rounded bg-muted text-muted-foreground border border-border/80 shrink-0">
                                        {atk.spellLevel === 0 ? "Cantrip" : `L${atk.spellLevel}`}
                                    </span>
                                )}
                                {spellObj?.isConcentration && (
                                    <Badge
                                        variant="outline"
                                        className="text-[9px] h-4 px-1 border-violet-500/40 text-violet-700 dark:text-violet-300 shrink-0"
                                    >
                                        C
                                    </Badge>
                                )}
                                {!isProficient && (
                                    <Badge
                                        variant="outline"
                                        className="text-[9px] h-4 px-1 border-amber-500/40 text-amber-700 dark:text-amber-300 shrink-0"
                                    >
                                        No Prof
                                    </Badge>
                                )}
                                {isMastered && rawMasteryProp && (
                                    <Badge
                                        variant="secondary"
                                        className="text-[9px] h-4 px-1.5 bg-amber-500/15 text-amber-800 dark:text-amber-300 border border-amber-500/30 shrink-0"
                                    >
                                        {rawMasteryProp}
                                    </Badge>
                                )}
                                {!isZeroSlotRecurring && atk.freeCastAvailable && (
                                    <Badge className="text-[9px] h-4 px-1.5 bg-emerald-600 text-white shrink-0">
                                        Free 1/LR
                                    </Badge>
                                )}
                            </div>

                            <div className="flex items-center gap-1.5 text-[11px] text-muted-foreground mt-0.5 flex-wrap">
                                <span className="truncate">
                                    {atk.range || "Self"}
                                    {schoolAbbr ? ` · ${getSchoolName(schoolAbbr)}` : ""}
                                </span>
                                {armedPreviewRiders.map((r: any) => {
                                    const shortBonus = formatRiderShortBonus(r, state.character, pb);
                                    const isArmedRes = armedResourceRiderIds.includes(r.id);
                                    return (
                                        <span
                                            key={r.id}
                                            className={cn(
                                                "text-[10px] font-semibold px-1.5 py-0 rounded font-mono tabular-nums",
                                                isArmedRes
                                                    ? "bg-amber-500/20 text-amber-800 dark:text-amber-300"
                                                    : "bg-indigo-500/15 text-indigo-700 dark:text-indigo-300"
                                            )}
                                        >
                                            {shortBonus ? `${shortBonus} ` : ""}
                                            {r.name.split("(")[0].trim()}
                                        </span>
                                    );
                                })}
                            </div>
                        </div>
                    </div>

                    {/* Right: Tabular Hit/Save + Damage/Heal + ⚡ Quick Roll + ⌄ Expand */}
                    <div className="flex items-center gap-2 shrink-0">
                        <div className="flex items-center gap-2 text-right">
                            {atk.saveAbility && atk.saveDC ? (
                                <span className="px-2 py-0.5 rounded-md bg-violet-500/12 border border-violet-500/30 font-mono tabular-nums text-xs font-bold text-violet-800 dark:text-violet-300">
                                    DC {atk.saveDC} {atk.saveAbility}
                                </span>
                            ) : hasToHit ? (
                                <span className="px-2 py-0.5 rounded-md bg-amber-500/12 border border-amber-500/30 font-mono tabular-nums text-xs font-bold text-foreground">
                                    {hitBonus >= 0 ? `+${hitBonus}` : hitBonus}
                                </span>
                            ) : null}

                            {damageStr && (
                                <div className="hidden sm:flex flex-col items-end leading-tight min-w-[64px]">
                                    <span className="font-mono tabular-nums text-xs font-semibold text-foreground">
                                        {damageStr}
                                    </span>
                                    {atk.damageType && (
                                        <span className="text-[10px] text-muted-foreground capitalize">
                                            {atk.damageType}
                                        </span>
                                    )}
                                </div>
                            )}

                            {!damageStr && healStr && (
                                <div className="hidden sm:flex flex-col items-end leading-tight min-w-[56px]">
                                    <span className="font-mono tabular-nums text-xs font-semibold text-emerald-700 dark:text-emerald-400">
                                        {healStr}
                                    </span>
                                    <span className="text-[10px] text-emerald-700/80 dark:text-emerald-400/80">
                                        Heal
                                    </span>
                                </div>
                            )}
                        </div>

                        <div className="flex items-center gap-0.5 pl-1 border-l border-border/70">
                            <button
                                type="button"
                                onClick={triggerInstantRoll}
                                title={`Quick Auto-Roll ${atk.name}`}
                                aria-label={`Quick Auto-Roll ${atk.name}`}
                                className="p-1.5 rounded-md text-amber-600/80 dark:text-amber-400/80 hover:text-amber-600 dark:hover:text-amber-300 hover:bg-muted transition-colors"
                            >
                                <Zap className="w-3.5 h-3.5" />
                            </button>
                            {hasDetails && (
                                <button
                                    type="button"
                                    onClick={(e) => {
                                        e.stopPropagation();
                                        toggleExpanded(atk.id);
                                    }}
                                    title={isExpanded ? "Hide details" : "Show full rules, mastery & triggers"}
                                    aria-label={`Toggle details for ${atk.name}`}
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
                            )}
                        </div>
                    </div>
                </div>

                {/* Expanded Inline Rules, Mastery & Triggers */}
                {isExpanded && hasDetails && (
                    <div className="px-3.5 pb-3 pt-2 bg-muted/35 border-t border-border/60 space-y-2 text-xs">
                        <div className="flex flex-wrap items-center gap-1.5">
                            {isWeapon && rawMasteryProp && masteryLimit > 0 && isProficient && (
                                <button
                                    type="button"
                                    onClick={(e) => {
                                        e.stopPropagation();
                                        viewModel?.toggleWeaponMastery(atk.id);
                                    }}
                                    className={cn(
                                        "text-[11px] px-2 py-0.5 rounded-md border font-semibold transition-colors",
                                        isMastered
                                            ? "bg-amber-500 text-slate-950 border-amber-400"
                                            : "bg-background text-muted-foreground border-border hover:border-amber-500/60 hover:text-foreground"
                                    )}
                                >
                                    {isMastered ? `★ Mastered: ${rawMasteryProp}` : `+ Equip Mastery (${rawMasteryProp})`}
                                </button>
                            )}

                            {atk.versatileDamageDice && (
                                <Badge variant="outline" className="font-mono text-[10px] font-normal">
                                    2-Handed: {atk.versatileDamageDice}
                                    {atk.damageBonus !== 0
                                        ? atk.damageBonus > 0
                                            ? `+${atk.damageBonus}`
                                            : `${atk.damageBonus}`
                                        : ""}
                                </Badge>
                            )}

                            {spellObj?.duration && (
                                <Badge variant="outline" className="text-[10px] font-normal">
                                    Duration: {formatDuration(spellObj.duration)}
                                </Badge>
                            )}
                            {componentsStr && (
                                <Badge variant="outline" className="text-[10px] font-normal">
                                    Components: {componentsStr}
                                </Badge>
                            )}
                        </div>

                        {spellObj?.description && (
                            <p className="text-xs sm:text-sm text-foreground/85 leading-relaxed whitespace-pre-line">
                                {spellObj.description}
                            </p>
                        )}

                        {activeTriggers.length > 0 && (
                            <div className="flex flex-wrap items-center gap-1 pt-1">
                                <span className="text-[10px] uppercase font-semibold text-muted-foreground mr-1 flex items-center gap-0.5">
                                    <Sparkles className="w-3 h-3 text-indigo-500" />
                                    Triggers:
                                </span>
                                {activeTriggers.map((trig: string, idx: number) => (
                                    <span
                                        key={idx}
                                        className="text-[10px] px-1.5 py-0.5 rounded-md bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border border-indigo-500/20 font-medium"
                                    >
                                        {trig}
                                    </span>
                                ))}
                            </div>
                        )}
                    </div>
                )}
            </div>
        );
    };

    const renderSection = (
        title: string,
        items: any[],
        accentClass: string,
        borderClass: string,
        extraBadge?: React.ReactNode
    ) => {
        if (items.length === 0) return null;
        return (
            <div className="space-y-1.5">
                <div className="flex items-center justify-between gap-2 px-0.5">
                    <div className="flex items-center gap-2">
                        <span className={cn("w-2 h-2 rounded-full", accentClass)} />
                        <h3 className="font-display text-xs font-bold uppercase tracking-wider text-foreground/90">
                            {title}
                        </h3>
                        <span className="text-[10px] font-mono tabular-nums text-muted-foreground">
                            ({items.length})
                        </span>
                        {extraBadge}
                    </div>
                    <span className="text-[10px] text-muted-foreground hidden sm:inline">
                        Tap to compose · ⚡ Quick
                    </span>
                </div>
                <div className={cn("divide-y divide-border/60 rounded-xl border overflow-hidden border-l-[3px]", borderClass)}>
                    {items.map(renderActionRow)}
                </div>
            </div>
        );
    };

    return (
        <div className="space-y-4">
            {/* Compact Spell Slots Bar right in Turn View for Casters */}
            {hasSpellcasting && <KmpSpellSlotsTracker />}

            {/* Combat States, Stances & Arm-Next-Hit Strip */}
            <KmpCombatTogglesBar
                activeRiderIds={activeStanceIds}
                onToggleStance={handleToggleStance}
                armedResourceRiderIds={armedResourceRiderIds}
                onToggleArmedRider={handleToggleArmedRider}
            />

            {/* Action-Economy Filter Bar */}
            <div className="flex items-center justify-between gap-2 flex-wrap">
                <div className="flex flex-wrap gap-1">
                    {(
                        [
                            { id: "all", label: "All Turn Options" },
                            { id: "action", label: `Action (${countAction})` },
                            ...(countBonus > 0 ? [{ id: "bonus", label: `Bonus (${countBonus})` }] : []),
                            ...(countReaction > 0 ? [{ id: "reaction", label: `Reaction (${countReaction})` }] : []),
                            { id: "weapons", label: "Weapons" },
                            ...(hasSpellcasting ? [{ id: "spells", label: "Spells" }] : [])
                        ] as Array<{ id: TurnFilter; label: string }>
                    ).map((tab) => (
                        <button
                            key={tab.id}
                            type="button"
                            onClick={() => setTurnFilter(tab.id)}
                            className={cn(
                                "px-2.5 py-1 rounded-lg text-[11px] font-semibold border transition-colors",
                                turnFilter === tab.id
                                    ? "bg-primary text-primary-foreground border-primary shadow-xs"
                                    : "bg-background text-muted-foreground border-border hover:text-foreground"
                            )}
                        >
                            {tab.label}
                        </button>
                    ))}
                </div>

                {masteryLimit > 0 && (
                    <Badge
                        variant="secondary"
                        className="text-[10px] h-5 px-2 font-mono tabular-nums bg-amber-500/15 text-amber-800 dark:text-amber-300 border border-amber-500/30"
                        title="Expand any proficient weapon (⌄) to toggle 2024 Weapon Mastery"
                    >
                        Mastery {masteredIds.length}/{masteryLimit}
                    </Badge>
                )}
            </div>

            {filteredItems.length === 0 ? (
                <div className="text-sm text-muted-foreground italic py-6 text-center rounded-xl border border-dashed border-border">
                    No actions match this filter. Equip weapons in Gear or prepare combat spells in Spells.
                </div>
            ) : (
                <div className="space-y-4">
                    {renderSection(
                        "Active Ongoing Effects · 0 Slots",
                        ongoingItems,
                        "bg-violet-500",
                        "border-border border-l-violet-500"
                    )}
                    {renderSection(
                        "Actions",
                        actionItems,
                        "bg-amber-500",
                        "border-border border-l-amber-500"
                    )}
                    {renderSection(
                        "Bonus Actions",
                        bonusItems,
                        "bg-emerald-500",
                        "border-border border-l-emerald-500"
                    )}
                    {renderSection(
                        "Reactions",
                        reactionItems,
                        "bg-sky-500",
                        "border-border border-l-sky-500"
                    )}
                </div>
            )}

            {/* Wild Shape, Familiar, Steed & Summoned Companion Studio */}
            <KmpCompanionPanel />
        </div>
    );
}
