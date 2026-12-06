"use client";

import React, { useEffect, useRef, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import { Sword, Flame, Zap, Dices, Sparkles, Focus } from "lucide-react";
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
    const actions: any[] = state?.actions || [];
    const availableRiders: any[] = state?.availableRiders || [];
    const masteryLimit: number = state?.weaponMasteryLimit ?? 0;
    const masteredIds: string[] = state?.masteredWeaponIds || [];
    const pb: number = state?.resolvedCombatStats?.proficiencyBonus ?? 2;

    const [activeStanceIds, setActiveStanceIds] = useState<string[]>([]);
    const [armedResourceRiderIds, setArmedResourceRiderIds] = useState<string[]>([]);
    const seenConcRiderIdsRef = useRef<Set<string>>(new Set());

    // Keep toggle states strictly synchronized with currently available riders & active states:
    // - Prune any stance/armed rider that is no longer available (e.g., Rage ended, Concentration dropped, uses hit 0)
    // - Auto-enable active Concentration on-hit riders (Hex, Hunter's Mark, Bless, Conjure Minor Elementals, etc.) when newly cast!
    const availableRiderKey = availableRiders.map((r: any) => r.id).join("|");
    useEffect(() => {
        const availableSet = new Set(availableRiders.map((r: any) => r.id));

        const newlyAppearedConcRiders: string[] = [];
        for (const r of availableRiders) {
            if (CONCENTRATION_AUTO_ON_RIDER_IDS.has(r.id) && !seenConcRiderIdsRef.current.has(r.id)) {
                newlyAppearedConcRiders.push(r.id);
            }
        }
        // Update ref to only currently active concentration rider IDs so re-casting later auto-enables again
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

    const handleToggleStance = (riderId: string) => {
        setActiveStanceIds((prev) => {
            if (prev.includes(riderId)) {
                return prev.filter((id) => id !== riderId);
            }
            // 2024 PHB p. 53: Brutal Strike & Reckless Attack Advantage are mutually exclusive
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

    return (
        <div className="space-y-4">
            {/* Connected Combat States, Situational Stances & Armable Resource Riders */}
            <KmpCombatTogglesBar
                activeRiderIds={activeStanceIds}
                onToggleStance={handleToggleStance}
                armedResourceRiderIds={armedResourceRiderIds}
                onToggleArmedRider={handleToggleArmedRider}
            />

            {/* 2024 Weapon Mastery Loadout Bar (if character has Weapon Mastery slots) */}
            {masteryLimit > 0 && (
                <div className="p-2.5 rounded-xl bg-amber-50/50 dark:bg-amber-950/20 border border-amber-200/70 dark:border-amber-800/50 flex items-center justify-between flex-wrap gap-2 text-xs">
                    <div className="flex items-center gap-2">
                        <Sword className="w-4 h-4 text-amber-500 shrink-0" />
                        <span className="font-bold text-amber-800 dark:text-amber-200">
                            2024 Weapon Mastery Loadout: {masteredIds.length} / {masteryLimit} Active
                        </span>
                    </div>
                    <span className="text-[10px] text-slate-500">
                        Click the Mastery pill on any proficient weapon below to toggle its mastery on/off after a Long Rest
                    </span>
                </div>
            )}

            {actions.length === 0 ? (
                <div className="text-sm text-slate-500 italic p-4 text-center">
                    No equipped weapons or prepared combat spells.
                </div>
            ) : (
                <div className="space-y-2.5">
                    {actions.map((atk: any) => {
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

                        const resolvedRollType = isZeroSlotRecurring
                            ? "concentration"
                            : isSpell
                              ? "spell"
                              : isFeature
                                ? "feature"
                                : "weapon_attack";

                        const selectedForThisAction = getSelectedRidersForAction(riders);
                        const armedPreviewRiders = riders.filter(
                            (r: any) =>
                                selectedForThisAction.includes(r.id) && !String(r.id || "").startsWith("item-extra-")
                        );

                        return (
                            <div
                                key={atk.id}
                                onClick={() =>
                                    openRollComposer({
                                        rollType: resolvedRollType,
                                        targetId: atk.id,
                                        selectedRiderIds: selectedForThisAction,
                                        slotLevel:
                                            !isZeroSlotRecurring && atk.spellLevel && atk.spellLevel > 0
                                                ? atk.spellLevel
                                                : null,
                                        useFreeCast: !isZeroSlotRecurring && atk.freeCastAvailable === true,
                                        label: atk.name
                                    })
                                }
                                className={cn(
                                    "p-3.5 border rounded-xl cursor-pointer transition-all group shadow-sm",
                                    isConcentrationAction
                                        ? "bg-gradient-to-r from-purple-50/90 to-indigo-50/70 dark:from-purple-950/40 dark:to-indigo-950/30 border-purple-400/70 dark:border-purple-500/50 hover:border-purple-500"
                                        : isOngoingAction
                                          ? "bg-gradient-to-r from-amber-50/90 to-indigo-50/60 dark:from-amber-950/30 dark:to-indigo-950/30 border-amber-400/70 dark:border-amber-500/50 hover:border-amber-500"
                                          : !isProficient
                                            ? "bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800/80 border-amber-300 dark:border-amber-800"
                                            : "bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800/80 border-slate-200 dark:border-slate-800 hover:border-indigo-500/50"
                                )}
                            >
                                <div className="flex justify-between items-start sm:items-center mb-1.5 gap-2 flex-wrap">
                                    <div className="font-bold text-sm flex items-center gap-1.5 sm:gap-2 min-w-0 flex-wrap">
                                        {isConcentrationAction ? (
                                            <Focus size={15} className="text-purple-500 animate-pulse shrink-0" />
                                        ) : isOngoingAction ? (
                                            <Sparkles size={15} className="text-amber-500 shrink-0" />
                                        ) : isSpell ? (
                                            <Flame size={15} className="text-purple-500 shrink-0" />
                                        ) : (
                                            <Sword
                                                size={15}
                                                className={isProficient ? "text-amber-500 shrink-0" : "text-red-500 shrink-0"}
                                            />
                                        )}
                                        <span className="truncate text-slate-900 dark:text-white">{atk.name}</span>
                                        {isConcentrationAction && (
                                            <Badge className="text-[9px] h-4 px-1.5 bg-purple-600 text-white">
                                                Active Concentration • 0 Slots
                                            </Badge>
                                        )}
                                        {isOngoingAction && (
                                            <Badge className="text-[9px] h-4 px-1.5 bg-amber-600 text-white">
                                                Ongoing Effect • 0 Slots
                                            </Badge>
                                        )}
                                        {!isProficient && (
                                            <span className="text-[9px] bg-amber-100 text-amber-700 dark:bg-amber-900/50 dark:text-amber-300 px-1.5 py-0.5 rounded uppercase font-bold">
                                                Not Proficient
                                            </span>
                                        )}
                                        {isWeapon && rawMasteryProp && masteryLimit > 0 && isProficient && (
                                            <button
                                                type="button"
                                                onClick={(e) => {
                                                    e.stopPropagation();
                                                    viewModel?.toggleWeaponMastery(atk.id);
                                                }}
                                                className={cn(
                                                    "text-[9px] h-4 px-1.5 rounded border font-bold uppercase transition-colors",
                                                    isMastered
                                                        ? "bg-amber-500 text-slate-950 border-amber-400"
                                                        : "bg-slate-100 dark:bg-slate-800 text-slate-400 border-slate-300 dark:border-slate-700 hover:border-amber-400"
                                                )}
                                                title="Toggle 2024 Weapon Mastery Loadout"
                                            >
                                                {isMastered ? `★ Mastery: ${rawMasteryProp}` : `+ Master (${rawMasteryProp})`}
                                            </button>
                                        )}
                                        {!isZeroSlotRecurring && atk.freeCastAvailable && (
                                            <Badge className="text-[9px] h-4 px-1.5 bg-emerald-600 text-white">
                                                1/LR Free Cast
                                            </Badge>
                                        )}
                                    </div>

                                    <div className="flex items-center gap-1.5 shrink-0 ml-auto">
                                        <span className="text-[10px] font-mono uppercase bg-slate-100 dark:bg-slate-800 px-1.5 py-0.5 rounded text-slate-500">
                                            <span className="hidden sm:inline">{atk.castingTime} • </span>
                                            {isZeroSlotRecurring
                                                ? atk.spellLevel > 0
                                                    ? `Cast Lvl ${atk.spellLevel}`
                                                    : atk.range
                                                : atk.actionCategory === "cantrip"
                                                  ? "Cantrip"
                                                  : atk.actionCategory === "spell"
                                                    ? `Lvl ${atk.spellLevel}`
                                                    : atk.range}
                                        </span>
                                        <button
                                            type="button"
                                            onClick={(e) => {
                                                e.stopPropagation();
                                                executeInstantRoll({
                                                    rollType: resolvedRollType,
                                                    targetId: atk.id,
                                                    selectedRiderIds: selectedForThisAction,
                                                    slotLevel:
                                                        !isZeroSlotRecurring && atk.spellLevel && atk.spellLevel > 0
                                                            ? atk.spellLevel
                                                            : null,
                                                    useFreeCast: !isZeroSlotRecurring && atk.freeCastAvailable === true,
                                                    label: atk.name
                                                });
                                                // Auto-disarm per-attack slot/resource riders right after rolling
                                                if (armedResourceRiderIds.length > 0) {
                                                    setArmedResourceRiderIds([]);
                                                }
                                            }}
                                            className={cn(
                                                "px-2 py-0.5 rounded text-white text-[10px] font-bold flex items-center gap-1 shadow-sm transition-colors",
                                                isConcentrationAction
                                                    ? "bg-purple-600 hover:bg-purple-500"
                                                    : isOngoingAction
                                                      ? "bg-amber-600 hover:bg-amber-500"
                                                      : "bg-indigo-600 hover:bg-indigo-500"
                                            )}
                                            title={
                                                isConcentrationAction
                                                    ? "Trigger Active Concentration Effect (0 Spell Slots)"
                                                    : isOngoingAction
                                                      ? "Trigger Ongoing Non-Concentration Effect (0 Spell Slots)"
                                                      : "1-Click Instant Auto-Roll (uses active toggles above)"
                                            }
                                        >
                                            <Zap className="w-3 h-3 text-amber-300" />
                                            {isZeroSlotRecurring ? "Trigger" : "Roll"}
                                        </button>
                                        <span title="Click card to open Roll Composer">
                                            <Dices className="w-4 h-4 text-indigo-400 opacity-75 group-hover:opacity-100 transition-opacity" />
                                        </span>
                                    </div>
                                </div>

                                <div className="flex flex-wrap items-center gap-4 text-xs">
                                    {atk.saveAbility && atk.saveDC ? (
                                        <div className="flex items-center gap-1.5">
                                            <span className="text-slate-400 text-[10px] font-bold uppercase">Save</span>
                                            <span className="font-bold text-purple-600 dark:text-purple-400 font-mono">
                                                DC {atk.saveDC} {atk.saveAbility}
                                                {atk.saveHalfDamage ? " (½)" : ""}
                                            </span>
                                        </div>
                                    ) : hasToHit ? (
                                        <div className="flex items-center gap-1.5">
                                            <span className="text-slate-400 text-[10px] font-bold uppercase">Hit</span>
                                            <span className="font-bold text-slate-900 dark:text-white font-mono">
                                                {hitBonus >= 0 ? `+${hitBonus}` : hitBonus}
                                            </span>
                                        </div>
                                    ) : atk.baseDamageDice ? (
                                        <div className="flex items-center gap-1.5">
                                            <span className="text-purple-500 text-[10px] font-bold uppercase">Effect</span>
                                            <span className="font-bold text-purple-600 dark:text-purple-300 font-mono">
                                                Auto-Hit
                                            </span>
                                        </div>
                                    ) : null}

                                    {atk.baseDamageDice && (
                                        <div className="flex items-center gap-1.5">
                                            <span className="text-slate-400 text-[10px] font-bold uppercase">Dmg</span>
                                            <span className="font-semibold text-slate-700 dark:text-slate-200 font-mono">
                                                {atk.baseDamageDice}
                                                {atk.damageBonus !== 0
                                                    ? atk.damageBonus > 0
                                                        ? `+${atk.damageBonus}`
                                                        : `${atk.damageBonus}`
                                                    : ""}{" "}
                                                <span className="text-slate-400 font-sans text-[11px]">{atk.damageType}</span>
                                            </span>
                                            {atk.versatileDamageDice && (
                                                <span className="text-[10px] text-slate-400 font-mono">
                                                    (2H: {atk.versatileDamageDice})
                                                </span>
                                            )}
                                        </div>
                                    )}

                                    {atk.healingDice && (
                                        <div className="flex items-center gap-1.5">
                                            <span className="text-emerald-500 text-[10px] font-bold uppercase">Heal</span>
                                            <span className="font-semibold text-emerald-600 dark:text-emerald-400 font-mono">
                                                {atk.healingDice}
                                                {atk.healingBonus > 0 ? `+${atk.healingBonus}` : ""}
                                            </span>
                                        </div>
                                    )}

                                    {/* Live preview badges for currently active/armed toggles that apply to this card */}
                                    {armedPreviewRiders.length > 0 && (
                                        <div className="flex flex-wrap items-center gap-1">
                                            {armedPreviewRiders.map((r: any) => {
                                                const shortBonus = formatRiderShortBonus(r, state.character, pb);
                                                const isArmedRes = armedResourceRiderIds.includes(r.id);
                                                return (
                                                    <span
                                                        key={r.id}
                                                        className={cn(
                                                            "text-[10px] font-bold px-1.5 py-0.5 rounded font-mono",
                                                            isArmedRes
                                                                ? "bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/40"
                                                                : "bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30"
                                                        )}
                                                    >
                                                        {shortBonus ? `${shortBonus} ` : ""}
                                                        {r.name.split("(")[0].trim()}
                                                    </span>
                                                );
                                            })}
                                        </div>
                                    )}
                                </div>

                                {/* Causal Trigger Synergies (Weapon Masteries, Feats, Class Features, Racial Traits & Riders) */}
                                {activeTriggers.length > 0 && (
                                    <div className="flex flex-wrap items-center gap-1 mt-2 pt-2 border-t border-slate-100 dark:border-slate-800/80">
                                        <span className="text-[9px] uppercase font-bold text-indigo-400 mr-1 flex items-center gap-0.5">
                                            <Sparkles className="w-2.5 h-2.5" />
                                            Triggers:
                                        </span>
                                        {activeTriggers.slice(0, 5).map((trig: string, idx: number) => (
                                            <span
                                                key={idx}
                                                className="text-[9px] px-1.5 py-0.5 rounded bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border border-indigo-500/20 font-medium"
                                            >
                                                {trig}
                                            </span>
                                        ))}
                                        {activeTriggers.length > 5 && (
                                            <span className="text-[9px] text-slate-400">
                                                +{activeTriggers.length - 5} more
                                            </span>
                                        )}
                                    </div>
                                )}
                            </div>
                        );
                    })}
                </div>
            )}

            {/* Dedicated 2024 Wild Shape, Familiar, Steed & Summoned Companion Studio */}
            <KmpCompanionPanel />
        </div>
    );
}
