"use client";

import React, { useEffect, useRef, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import {
    ChevronDown,
    Focus,
    MoreHorizontal,
    Sparkles,
    Sword,
    Wand2
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { KmpCompanionPanel } from "./KmpCompanionPanel";
import {
    CONCENTRATION_AUTO_ON_RIDER_IDS,
    formatRiderShortBonus,
    getRemainingUsesForRider,
    KmpCombatTogglesBar
} from "./KmpCombatTogglesBar";

export function KmpAttacksList() {
    const { state, viewModel, openRollComposer, executeInstantRoll } = useKmpCharacter();
    const allActions: any[] = state?.actions || [];
    const availableRiders: any[] = state?.availableRiders || [];
    const masteryLimit: number = state?.weaponMasteryLimit ?? 0;
    const masteredIds: string[] = state?.masteredWeaponIds || [];
    const pb: number = state?.resolvedCombatStats?.proficiencyBonus ?? 2;
    const hasSpellsTab = (state?.resolvedSpells || []).length > 0;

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

    // Single Source of Truth: Caster spells & cantrips live exclusively in the Spells tab!
    // Actions tab shows Weapons, Unarmed Strikes, Feature Actions, Magic Item Spells, and 0-slot Active Concentration/Ongoing follow-ups.
    const actions = allActions.filter((atk: any) => {
        const isCasterSpell =
            (atk.actionCategory === "spell" || atk.actionCategory === "cantrip") &&
            !String(atk.id || "").startsWith("item-spell-");
        return !(hasSpellsTab && isCasterSpell);
    });

    const ongoingActions = actions.filter(
        (atk: any) => atk.actionCategory === "concentration" || atk.actionCategory === "ongoing"
    );
    const weaponActions = actions.filter(
        (atk: any) => atk.actionCategory === "weapon" || atk.actionCategory === "unarmed"
    );
    const featureAndItemActions = actions.filter(
        (atk: any) =>
            atk.actionCategory !== "concentration" &&
            atk.actionCategory !== "ongoing" &&
            atk.actionCategory !== "weapon" &&
            atk.actionCategory !== "unarmed"
    );

    const handleToggleStance = (riderId: string) => {
        setActiveStanceIds((prev) => {
            if (prev.includes(riderId)) {
                return prev.filter((id) => id !== riderId);
            }
            let next = [...prev];
            if (riderId === "rider-brutal-strike") {
                next = next.filter((id) => id !== "rider-reckless");
            } else if (riderId === "rider-reckless") {
                next = next.filter((id) => id !== "rider-brutal-strike");
            }
            return [...next, riderId];
        });
    };

    const handleToggleArmedRider = (riderId: string) => {
        setArmedResourceRiderIds((prev) =>
            prev.includes(riderId) ? prev.filter((id) => id !== riderId) : [...prev, riderId]
        );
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

        const triggerInstantRoll = () => {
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

        const openActionComposer = (e: React.MouseEvent) => {
            e.stopPropagation();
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

        const hasDetails =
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
                        ? "bg-purple-500/[0.05]"
                        : isOngoingAction
                          ? "bg-amber-500/[0.05]"
                          : "bg-background/60"
                )}
            >
                {/* Calm 1-Line Tap-to-Roll Row */}
                <div
                    role="button"
                    tabIndex={0}
                    onClick={triggerInstantRoll}
                    onKeyDown={(e) => {
                        if (e.key === "Enter" || e.key === " ") {
                            e.preventDefault();
                            triggerInstantRoll();
                        }
                    }}
                    title={
                        isZeroSlotRecurring
                            ? `Tap to trigger ${atk.name} (0 slots)`
                            : `Tap to roll ${atk.name} (applies active stances/riders)`
                    }
                    className={cn(
                        "group flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer select-none transition-colors",
                        isConcentrationAction
                            ? "hover:bg-purple-500/10"
                            : isOngoingAction
                              ? "hover:bg-amber-500/10"
                              : "hover:bg-indigo-500/[0.05] active:bg-indigo-500/10"
                    )}
                >
                    {/* Left: Icon + Name + Compact Meta */}
                    <div className="flex items-center gap-2.5 min-w-0 flex-1">
                        <span
                            className={cn(
                                "w-6 h-6 rounded-lg flex items-center justify-center shrink-0 border",
                                isConcentrationAction
                                    ? "bg-purple-500/15 border-purple-500/30 text-purple-600 dark:text-purple-400"
                                    : isOngoingAction
                                      ? "bg-amber-500/15 border-amber-500/30 text-amber-600 dark:text-amber-400"
                                      : isSpell || isFeature
                                        ? "bg-indigo-500/10 border-indigo-500/20 text-indigo-600 dark:text-indigo-400"
                                        : isProficient
                                          ? "bg-muted border-border text-foreground/80"
                                          : "bg-amber-500/10 border-amber-500/30 text-amber-600"
                            )}
                        >
                            {isConcentrationAction ? (
                                <Focus className="w-3.5 h-3.5" />
                            ) : isOngoingAction ? (
                                <Sparkles className="w-3.5 h-3.5" />
                            ) : isSpell ? (
                                <Wand2 className="w-3.5 h-3.5" />
                            ) : isFeature ? (
                                <Sparkles className="w-3.5 h-3.5" />
                            ) : (
                                <Sword className="w-3.5 h-3.5" />
                            )}
                        </span>

                        <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-1.5 min-w-0">
                                <span className="font-semibold text-sm text-foreground truncate group-hover:text-indigo-600 dark:group-hover:text-indigo-400 transition-colors">
                                    {atk.name}
                                </span>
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
                                        className="text-[9px] h-4 px-1.5 bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 shrink-0"
                                    >
                                        {rawMasteryProp}
                                    </Badge>
                                )}
                                {!isZeroSlotRecurring && atk.freeCastAvailable && (
                                    <Badge className="text-[9px] h-4 px-1.5 bg-emerald-600 text-white shrink-0">
                                        Free
                                    </Badge>
                                )}
                            </div>

                            <div className="flex items-center gap-1.5 text-[11px] text-muted-foreground mt-0.5 flex-wrap">
                                <span className="truncate">
                                    {atk.castingTime}
                                    {atk.range ? ` · ${atk.range}` : ""}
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
                                                    ? "bg-amber-500/20 text-amber-700 dark:text-amber-300"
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

                    {/* Right: Tabular Primary Numbers + ⋯ Composer + ⌄ Expand */}
                    <div className="flex items-center gap-2 shrink-0">
                        <div className="flex items-center gap-2 text-right">
                            {atk.saveAbility && atk.saveDC ? (
                                <span className="px-2 py-0.5 rounded-md bg-purple-500/10 border border-purple-500/25 font-mono tabular-nums text-xs font-bold text-purple-700 dark:text-purple-300">
                                    DC {atk.saveDC} {atk.saveAbility}
                                </span>
                            ) : hasToHit ? (
                                <span className="px-2 py-0.5 rounded-md bg-muted border border-border font-mono tabular-nums text-xs font-bold text-foreground group-hover:border-indigo-500/40 group-hover:text-indigo-600 dark:group-hover:text-indigo-400 transition-colors">
                                    {hitBonus >= 0 ? `+${hitBonus}` : hitBonus}
                                </span>
                            ) : null}

                            {damageStr && (
                                <div className="flex flex-col items-end leading-tight min-w-[64px]">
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
                                <div className="flex flex-col items-end leading-tight min-w-[56px]">
                                    <span className="font-mono tabular-nums text-xs font-semibold text-emerald-600 dark:text-emerald-400">
                                        {healStr}
                                    </span>
                                    <span className="text-[10px] text-emerald-600/80 dark:text-emerald-400/80">
                                        Heal
                                    </span>
                                </div>
                            )}
                        </div>

                        <div className="flex items-center gap-0.5 pl-1 border-l border-border/60">
                            <button
                                type="button"
                                onClick={openActionComposer}
                                title={`Open ${atk.name} in Roll Composer (Advantage / Physical Dice / Riders)`}
                                aria-label={`Configure ${atk.name}`}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
                            >
                                <MoreHorizontal className="w-3.5 h-3.5" />
                            </button>
                            {hasDetails && (
                                <button
                                    type="button"
                                    onClick={(e) => {
                                        e.stopPropagation();
                                        toggleExpanded(atk.id);
                                    }}
                                    title={isExpanded ? "Hide details" : "Show mastery, triggers & details"}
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

                {/* Expanded Inline Details Drawer */}
                {isExpanded && hasDetails && (
                    <div className="px-3.5 pb-3 pt-1.5 bg-muted/30 border-t border-border/50 space-y-2 text-xs">
                        <div className="flex flex-wrap items-center gap-2">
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
                                    title="Toggle 2024 Weapon Mastery Loadout"
                                >
                                    {isMastered
                                        ? `★ Mastered: ${rawMasteryProp}`
                                        : `+ Equip Mastery (${rawMasteryProp})`}
                                </button>
                            )}

                            {atk.versatileDamageDice && (
                                <span className="text-[11px] font-mono tabular-nums px-2 py-0.5 rounded-md bg-background border border-border text-muted-foreground">
                                    2-Handed: {atk.versatileDamageDice}
                                    {atk.damageBonus !== 0
                                        ? atk.damageBonus > 0
                                            ? `+${atk.damageBonus}`
                                            : `${atk.damageBonus}`
                                        : ""}
                                </span>
                            )}

                            {atk.saveHalfDamage && (
                                <span className="text-[11px] px-2 py-0.5 rounded-md bg-background border border-border text-muted-foreground">
                                    Half damage on successful save
                                </span>
                            )}
                        </div>

                        {activeTriggers.length > 0 && (
                            <div className="flex flex-wrap items-center gap-1">
                                <span className="text-[10px] uppercase font-semibold text-muted-foreground mr-1 flex items-center gap-0.5">
                                    <Sparkles className="w-3 h-3 text-indigo-500" />
                                    Active Triggers:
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

    return (
        <div className="space-y-4">
            {/* Compact Combat States, Stances & Arm-Next-Hit Strip */}
            <KmpCombatTogglesBar
                activeRiderIds={activeStanceIds}
                onToggleStance={handleToggleStance}
                armedResourceRiderIds={armedResourceRiderIds}
                onToggleArmedRider={handleToggleArmedRider}
            />

            {actions.length === 0 ? (
                <div className="text-sm text-muted-foreground italic py-6 text-center rounded-xl border border-dashed border-border">
                    No equipped weapons or feature actions. Equip a weapon in Gear or cast spells from the Spells tab.
                </div>
            ) : (
                <div className="space-y-4">
                    {/* Active Recurring Concentration / Ongoing Effects (0 Slots) */}
                    {ongoingActions.length > 0 && (
                        <div className="space-y-1.5">
                            <div className="flex items-center justify-between px-0.5">
                                <h3 className="text-[11px] font-semibold uppercase tracking-wider text-purple-600 dark:text-purple-400">
                                    Active Ongoing Effects · 0 Slots
                                </h3>
                                <span className="text-[10px] text-muted-foreground">Tap to trigger</span>
                            </div>
                            <div className="divide-y divide-border/60 rounded-xl border border-purple-500/30 overflow-hidden">
                                {ongoingActions.map(renderActionRow)}
                            </div>
                        </div>
                    )}

                    {/* Weapons & Unarmed Strikes */}
                    {weaponActions.length > 0 && (
                        <div className="space-y-1.5">
                            <div className="flex items-center justify-between gap-2 px-0.5">
                                <div className="flex items-center gap-2">
                                    <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                        Weapons &amp; Attacks
                                    </h3>
                                    {masteryLimit > 0 && (
                                        <Badge
                                            variant="secondary"
                                            className="text-[10px] h-4 px-1.5 font-mono tabular-nums bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30"
                                            title="Expand any proficient weapon row (⌄) to toggle 2024 Weapon Mastery"
                                        >
                                            Mastery {masteredIds.length}/{masteryLimit}
                                        </Badge>
                                    )}
                                </div>
                                <span className="text-[10px] text-muted-foreground">
                                    Tap to roll · ⋯ Composer
                                </span>
                            </div>
                            <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden">
                                {weaponActions.map(renderActionRow)}
                            </div>
                        </div>
                    )}

                    {/* Feature Actions & Magic Item Spells */}
                    {featureAndItemActions.length > 0 && (
                        <div className="space-y-1.5">
                            <div className="flex items-center justify-between px-0.5">
                                <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                    Feature &amp; Item Actions
                                </h3>
                                <span className="text-[10px] text-muted-foreground">Tap to roll</span>
                            </div>
                            <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden">
                                {featureAndItemActions.map(renderActionRow)}
                            </div>
                        </div>
                    )}
                </div>
            )}

            {/* 2024 Wild Shape, Familiar, Steed & Summoned Companion Studio */}
            <KmpCompanionPanel />
        </div>
    );
}
