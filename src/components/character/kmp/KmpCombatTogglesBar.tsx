"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import { Flame, Sparkles, X, Zap } from "lucide-react";

export interface KmpCombatTogglesBarProps {
    activeRiderIds: string[];
    onToggleStance: (riderId: string) => void;
    armedResourceRiderIds: string[];
    onToggleArmedRider: (riderId: string) => void;
}

const ATTACK_RIDER_APPLIES = new Set([
    "damage",
    "weapon_damage",
    "melee_damage",
    "finesse_or_ranged_damage",
    "heavy_weapon_damage",
    "attack_damage",
    "spell_damage",
    "spell_cast",
    "spell_save",
    "cantrip_damage",
    "melee_attack",
    "attack_roll",
    "spell_attack_roll",
    "attack_and_save"
]);

const AUTO_APPLIED_EXCLUDED_IDS = new Set([
    "rider-rage",
    "rider-gwm",
    "rider-agonizing-blast",
    "rider-empowered-evocation",
    "rider-elemental-affinity",
    "rider-martial-arts"
]);

export const CONCENTRATION_AUTO_ON_RIDER_IDS = new Set([
    "rider-hunters-mark",
    "spell-hunters-mark",
    "spell-hex",
    "spell-bless",
    "spell-conjure-minor-elementals",
    "spell-fount-of-moonlight",
    "spell-crusaders-mantle",
    "spell-elemental-weapon",
    "conc-bestow-curse",
    "conc-enlarge",
    "spell-divine-favor",
    "rider-sacred-weapon",
    "rider-vow-of-enmity"
]);

export function formatRiderShortBonus(rider: any, character: any, pb: number): string {
    if (rider.dice) return `+${rider.dice}`;
    if (rider.diceFormula === "sneak_attack_d6") {
        const rogueLvl =
            (character?.classes || []).find((c: any) => String(c.classId).toLowerCase() === "rogue")?.level || 1;
        const d6Count = Math.max(1, Math.ceil(rogueLvl / 2));
        return `+${d6Count}d6`;
    }
    if (rider.diceFormula === "martial_arts_die") {
        const monkLvl =
            (character?.classes || []).find((c: any) => String(c.classId).toLowerCase() === "monk")?.level || 1;
        const sides = monkLvl >= 17 ? 12 : monkLvl >= 11 ? 10 : monkLvl >= 5 ? 8 : 6;
        return `+1d${sides}`;
    }
    if (rider.formula === "proficiency") return `+${pb}`;
    if (rider.formula === "cha_mod_min_1") {
        const chaMod = Math.floor(((character?.cha ?? 10) - 10) / 2);
        return `+${Math.max(1, chaMod)} Hit`;
    }
    if (rider.formula === "half_class_level") {
        const barbLvl =
            (character?.classes || []).find((c: any) => String(c.classId).toLowerCase() === "barbarian")?.level ||
            character?.level ||
            1;
        return `+${Math.max(1, Math.floor(barbLvl / 2))}`;
    }
    if (rider.formula === "class_level") {
        return `+${character?.level || 1}`;
    }
    if (rider.grantsAdvantage) return "Adv";
    return "";
}

export function getRemainingUsesForRider(rider: any, state: any): number {
    if (rider.consumesResourceId) {
        const tracked = (state?.resolvedResources || []).find(
            (r: any) => String(r.resource?.id || "").toLowerCase() === String(rider.consumesResourceId).toLowerCase()
        );
        if (!tracked) return 0;
        const rem = Math.max(0, (tracked.max ?? 0) - (tracked.used ?? 0));
        const rId = String(rider.id || "").toLowerCase();
        if ((rId === "mm-quickened" || rId === "mm-heightened") && rem < 2) {
            return 0;
        }
        return rem;
    }

    const spellSlots = state?.resolvedSpellSlots;
    const usedSlotsMap = state?.character?.usedSpellSlots?.slots || {};
    const pactMax = spellSlots?.pactSlots ?? 0;
    const pactUsed = state?.character?.usedPactSlots ?? 0;
    const pactRem = Math.max(0, pactMax - pactUsed);
    const pactLvl = spellSlots?.pactSlotLevel ?? 0;

    if (rider.id === "inv-eldritch-smite") {
        return pactRem;
    }

    if (rider.consumesSlotLevel && rider.consumesSlotLevel > 0) {
        const reqLvl = Number(rider.consumesSlotLevel);
        let totalAvail = 0;
        const maxMap = spellSlots?.slots || {};
        for (let lvl = reqLvl; lvl <= 9; lvl++) {
            const maxForLvl = Number(maxMap[lvl] ?? maxMap[String(lvl)] ?? 0);
            const usedForLvl = Number(usedSlotsMap[String(lvl)] ?? usedSlotsMap[lvl] ?? 0);
            totalAvail += Math.max(0, maxForLvl - usedForLvl);
        }
        if (pactRem > 0 && pactLvl >= reqLvl) {
            totalAvail += pactRem;
        }
        if (rider.id === "rider-divine-smite" || rider.id === "spell-divine-smite") {
            const freeSmiteAvail = (state?.spellGrantSlots || []).some(
                (g: any) =>
                    g.slotId === "class:paladin:smite:divine-smite" &&
                    g.grantsFreeCastPerLongRest &&
                    !g.freeCastUsed
            );
            if (freeSmiteAvail) totalAvail += 1;
        }
        return totalAvail;
    }

    return 99;
}

export function KmpCombatTogglesBar({
    activeRiderIds,
    onToggleStance,
    armedResourceRiderIds,
    onToggleArmedRider
}: KmpCombatTogglesBarProps) {
    const { state, viewModel } = useKmpCharacter();
    if (!state?.character) return null;

    const character = state.character;
    const pb: number = state.resolvedCombatStats?.proficiencyBonus ?? 2;
    const trackedResources: any[] = state.resolvedResources || [];
    const activeModifiers: any[] = state.activeModifiers || [];
    const activeConditions: any[] = state.resolvedConditions || [];
    const availableRiders: any[] = state.availableRiders || [];

    const paladinSub = String(
        (character?.classes || []).find((c: any) => String(c.classId).toLowerCase() === "paladin")?.subclassId || ""
    ).toLowerCase();

    const resourceStateDefs = [
        {
            resourceId: "rage",
            sourceId: "rage",
            label: "Rage",
            onlyWhenActive: false,
            activeClass: "bg-red-500/15 border-red-500/40 text-red-700 dark:text-red-300",
            dotClass: "bg-red-500",
            isActive:
                activeConditions.some((c: any) => String(c.condition?.id).toLowerCase() === "raging") ||
                activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "rage")
        },
        {
            resourceId: "innate-sorcery",
            sourceId: "innate-sorcery",
            label: "Innate Sorcery",
            onlyWhenActive: false,
            activeClass: "bg-violet-500/15 border-violet-500/40 text-violet-700 dark:text-violet-300",
            dotClass: "bg-violet-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "innate-sorcery")
        },
        {
            resourceId: "celestial-revelation",
            sourceId: "celestial-revelation",
            label: "Celestial Revelation",
            onlyWhenActive: false,
            activeClass: "bg-amber-500/15 border-amber-500/40 text-amber-800 dark:text-amber-300",
            dotClass: "bg-amber-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "celestial-revelation")
        },
        {
            resourceId: "large-form",
            sourceId: "large-form",
            label: "Large Form",
            onlyWhenActive: false,
            activeClass: "bg-orange-500/15 border-orange-500/40 text-orange-800 dark:text-orange-300",
            dotClass: "bg-orange-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "large-form")
        },
        {
            resourceId: "draconic-flight",
            sourceId: "draconic-flight",
            label: "Draconic Flight",
            onlyWhenActive: false,
            activeClass: "bg-sky-500/15 border-sky-500/40 text-sky-800 dark:text-sky-300",
            dotClass: "bg-sky-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "draconic-flight")
        },
        {
            resourceId: "stonecunning",
            sourceId: "stonecunning",
            label: "Stonecunning",
            onlyWhenActive: false,
            activeClass: "bg-stone-500/15 border-stone-500/40 text-stone-800 dark:text-stone-300",
            dotClass: "bg-stone-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "stonecunning")
        },
        ...(paladinSub.includes("devotion")
            ? [
                  {
                      resourceId: "channel-divinity-paladin",
                      sourceId: "sacred-weapon",
                      label: "Sacred Weapon",
                      onlyWhenActive: false,
                      activeClass: "bg-yellow-500/15 border-yellow-500/40 text-yellow-800 dark:text-yellow-300",
                      dotClass: "bg-yellow-500",
                      isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "sacred-weapon")
                  }
              ]
            : []),
        ...(paladinSub.includes("vengeance")
            ? [
                  {
                      resourceId: "channel-divinity-paladin",
                      sourceId: "vow-of-enmity",
                      label: "Vow of Enmity",
                      onlyWhenActive: false,
                      activeClass: "bg-rose-500/15 border-rose-500/40 text-rose-800 dark:text-rose-300",
                      dotClass: "bg-rose-500",
                      isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "vow-of-enmity")
                  }
              ]
            : []),
        {
            resourceId: "",
            sourceId: "divine-favor",
            label: "Divine Favor",
            onlyWhenActive: true,
            activeClass: "bg-amber-500/15 border-amber-500/40 text-amber-800 dark:text-amber-300",
            dotClass: "bg-amber-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "divine-favor")
        },
        {
            resourceId: "",
            sourceId: "shillelagh",
            label: "Shillelagh",
            onlyWhenActive: true,
            activeClass: "bg-emerald-500/15 border-emerald-500/40 text-emerald-800 dark:text-emerald-300",
            dotClass: "bg-emerald-500",
            isActive: activeModifiers.some((m: any) => String(m.sourceId).toLowerCase() === "shillelagh")
        }
    ];

    const visibleResourceStates = resourceStateDefs
        .map((def) => {
            if (def.onlyWhenActive && !def.isActive) return null;
            const tracked = def.resourceId
                ? trackedResources.find((r: any) => String(r.resource?.id).toLowerCase() === def.resourceId)
                : null;
            if (!tracked && !def.isActive) return null;
            const maxUses = tracked?.max ?? 0;
            const remUses = Math.max(0, maxUses - (tracked?.used ?? 0));
            return { ...def, maxUses, remUses };
        })
        .filter(Boolean) as Array<(typeof resourceStateDefs)[number] & { maxUses: number; remUses: number }>;

    const freeStanceRiders = availableRiders.filter(
        (r: any) =>
            ATTACK_RIDER_APPLIES.has(r.appliesTo) &&
            !AUTO_APPLIED_EXCLUDED_IDS.has(r.id) &&
            !r.consumesSlotLevel &&
            !r.consumesResourceId
    );

    const armableResourceRiders = availableRiders.filter(
        (r: any) =>
            ATTACK_RIDER_APPLIES.has(r.appliesTo) &&
            !AUTO_APPLIED_EXCLUDED_IDS.has(r.id) &&
            (!!r.consumesSlotLevel || !!r.consumesResourceId)
    );

    const hasAnything =
        visibleResourceStates.length > 0 || freeStanceRiders.length > 0 || armableResourceRiders.length > 0;

    if (!hasAnything) return null;

    return (
        <div className="rounded-xl bg-muted/40 border border-border px-3 py-2.5 space-y-2">
            {/* Active & Resource-Backed States */}
            {visibleResourceStates.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-0.5">
                        States
                    </span>
                    {visibleResourceStates.map((st) =>
                        st.isActive ? (
                            <span
                                key={st.sourceId}
                                className={cn(
                                    "inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full border text-[11px] font-semibold",
                                    st.activeClass
                                )}
                                title={`${st.label} is active. Click × to end early.`}
                            >
                                <span className={cn("w-1.5 h-1.5 rounded-full animate-pulse", st.dotClass)} />
                                <span>{st.label}</span>
                                <button
                                    type="button"
                                    onClick={() => viewModel?.deactivateResourceEffect(st.sourceId)}
                                    className="p-0.5 rounded-full hover:bg-black/10 dark:hover:bg-white/15 transition-colors"
                                    title={`End ${st.label}`}
                                    aria-label={`End ${st.label}`}
                                >
                                    <X className="w-3 h-3" />
                                </button>
                            </span>
                        ) : (
                            <button
                                key={st.sourceId}
                                type="button"
                                disabled={!st.resourceId || st.remUses <= 0}
                                onClick={() => {
                                    if (st.resourceId && st.remUses > 0) {
                                        viewModel?.useResource(st.resourceId);
                                    }
                                }}
                                className={cn(
                                    "inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full border text-[11px] font-medium transition-all select-none",
                                    st.resourceId && st.remUses > 0
                                        ? "border-dashed border-border bg-background/80 text-foreground hover:border-primary/60 hover:bg-primary/5 cursor-pointer"
                                        : "border-dashed border-border bg-background/40 text-muted-foreground opacity-50 cursor-not-allowed"
                                )}
                                title={
                                    st.remUses > 0
                                        ? `Click to activate ${st.label} (spends 1 use; ${st.remUses}/${st.maxUses} remaining)`
                                        : `No uses remaining for ${st.label} (0/${st.maxUses})`
                                }
                            >
                                <Zap className="w-2.5 h-2.5 text-amber-500 shrink-0" />
                                <span>{st.label}</span>
                                <span className="text-[10px] font-mono tabular-nums opacity-75">
                                    {st.remUses}/{st.maxUses}
                                </span>
                            </button>
                        )
                    )}
                </div>
            )}

            {/* Situational Stances */}
            {freeStanceRiders.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-0.5">
                        Stances
                    </span>
                    {freeStanceRiders.map((rider: any) => {
                        const isOn = activeRiderIds.includes(rider.id);
                        const bonusText = formatRiderShortBonus(rider, character, pb);
                        const isConcRider = CONCENTRATION_AUTO_ON_RIDER_IDS.has(rider.id);
                        return (
                            <button
                                key={rider.id}
                                type="button"
                                onClick={() => onToggleStance(rider.id)}
                                className={cn(
                                    "inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full border text-[11px] font-medium transition-all",
                                    isOn
                                        ? isConcRider
                                            ? "bg-purple-600 text-white border-purple-500 shadow-xs"
                                            : "bg-indigo-600 text-white border-indigo-500 shadow-xs"
                                        : "bg-background text-muted-foreground border-border hover:border-indigo-500/50 hover:text-foreground"
                                )}
                                title={`${rider.name}${rider.source ? ` (${rider.source})` : ""} — Tap to toggle`}
                            >
                                <Sparkles className={cn("w-3 h-3 shrink-0", isOn ? "text-amber-200" : "opacity-60")} />
                                <span>{rider.name.split("(")[0].trim()}</span>
                                {bonusText && (
                                    <span
                                        className={cn(
                                            "font-mono tabular-nums text-[10px] px-1 rounded",
                                            isOn ? "bg-white/20 text-white" : "bg-muted text-foreground"
                                        )}
                                    >
                                        {bonusText}
                                    </span>
                                )}
                            </button>
                        );
                    })}
                </div>
            )}

            {/* Arm Next Hit (Auto-disarms after rolling) */}
            {armableResourceRiders.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-0.5">
                        Arm Hit
                    </span>
                    {armableResourceRiders.map((rider: any) => {
                        const rem = getRemainingUsesForRider(rider, state);
                        const depleted = rem <= 0;
                        const isArmed = !depleted && armedResourceRiderIds.includes(rider.id);
                        const bonusText = formatRiderShortBonus(rider, character, pb);
                        const costLabel = rider.consumesResourceId
                            ? `${rem}`
                            : rider.id === "inv-eldritch-smite"
                              ? `${rem} Pact`
                              : `${rem} slot${rem === 1 ? "" : "s"}`;

                        return (
                            <button
                                key={rider.id}
                                type="button"
                                disabled={depleted}
                                onClick={() => onToggleArmedRider(rider.id)}
                                className={cn(
                                    "inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full border text-[11px] font-medium transition-all",
                                    depleted
                                        ? "bg-muted/40 text-muted-foreground/50 border-border/60 cursor-not-allowed"
                                        : isArmed
                                          ? "bg-amber-500 text-slate-950 border-amber-400 font-semibold shadow-xs"
                                          : "bg-background text-foreground border-amber-500/40 hover:border-amber-500"
                                )}
                                title={
                                    depleted
                                        ? `${rider.name}: No uses/slots remaining`
                                        : `${rider.name} — Tap to ${isArmed ? "disarm" : "arm for next attack"} (auto-disarms after roll)`
                                }
                            >
                                {isArmed ? (
                                    <Flame className="w-3 h-3 text-slate-950 shrink-0" />
                                ) : (
                                    <Zap className="w-3 h-3 text-amber-500 shrink-0" />
                                )}
                                <span>{rider.name.split("(")[0].trim()}</span>
                                {bonusText && (
                                    <span
                                        className={cn(
                                            "font-mono tabular-nums text-[10px] px-1 rounded",
                                            isArmed
                                                ? "bg-black/15 text-slate-950"
                                                : "bg-amber-500/10 text-amber-700 dark:text-amber-300"
                                        )}
                                    >
                                        {bonusText}
                                    </span>
                                )}
                                <span
                                    className={cn(
                                        "text-[10px] font-mono tabular-nums",
                                        isArmed ? "text-slate-950/75" : "text-muted-foreground"
                                    )}
                                >
                                    ({costLabel})
                                </span>
                            </button>
                        );
                    })}
                </div>
            )}
        </div>
    );
}
