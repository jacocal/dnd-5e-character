"use client";

import React from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { cn } from "@/lib/utils";
import { Flame, Focus, Lock, Sparkles, Swords, X, Zap } from "lucide-react";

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
    const concentrationSpell = (state.resolvedSpells || []).find((s: any) => s.isConcentrating);
    const availableRiders: any[] = state.availableRiders || [];

    // 1. Resource-Backed & Spell-Backed States (Read-Only when OFF; Click X to End when ON)
    const paladinSub = String(
        (character?.classes || []).find((c: any) => String(c.classId).toLowerCase() === "paladin")?.subclassId || ""
    ).toLowerCase();
    const resourceStateDefs = [
        {
            resourceId: "rage",
            sourceId: "rage",
            label: "Rage",
            onlyWhenActive: false,
            activeClass:
                "bg-red-500/15 border-red-500/50 text-red-700 dark:text-red-200 shadow-sm",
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
            activeClass:
                "bg-violet-500/15 border-violet-500/50 text-violet-700 dark:text-violet-200 shadow-sm",
            dotClass: "bg-violet-500",
            isActive: activeModifiers.some(
                (m: any) => String(m.sourceId).toLowerCase() === "innate-sorcery"
            )
        },
        {
            resourceId: "celestial-revelation",
            sourceId: "celestial-revelation",
            label: "Celestial Revelation",
            onlyWhenActive: false,
            activeClass:
                "bg-amber-500/15 border-amber-500/50 text-amber-800 dark:text-amber-200 shadow-sm",
            dotClass: "bg-amber-500",
            isActive: activeModifiers.some(
                (m: any) => String(m.sourceId).toLowerCase() === "celestial-revelation"
            )
        },
        ...(paladinSub.includes("devotion")
            ? [
                  {
                      resourceId: "channel-divinity-paladin",
                      sourceId: "sacred-weapon",
                      label: "Sacred Weapon",
                      onlyWhenActive: false,
                      activeClass:
                          "bg-yellow-500/15 border-yellow-500/50 text-yellow-800 dark:text-yellow-200 shadow-sm",
                      dotClass: "bg-yellow-500",
                      isActive: activeModifiers.some(
                          (m: any) => String(m.sourceId).toLowerCase() === "sacred-weapon"
                      )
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
                      activeClass:
                          "bg-rose-500/15 border-rose-500/50 text-rose-800 dark:text-rose-200 shadow-sm",
                      dotClass: "bg-rose-500",
                      isActive: activeModifiers.some(
                          (m: any) => String(m.sourceId).toLowerCase() === "vow-of-enmity"
                      )
                  }
              ]
            : []),
        {
            resourceId: "",
            sourceId: "divine-favor",
            label: "Divine Favor",
            onlyWhenActive: true,
            activeClass:
                "bg-amber-500/15 border-amber-500/50 text-amber-800 dark:text-amber-200 shadow-sm",
            dotClass: "bg-amber-500",
            isActive: activeModifiers.some(
                (m: any) => String(m.sourceId).toLowerCase() === "divine-favor"
            )
        },
        {
            resourceId: "",
            sourceId: "shillelagh",
            label: "Shillelagh",
            onlyWhenActive: true,
            activeClass:
                "bg-emerald-500/15 border-emerald-500/50 text-emerald-800 dark:text-emerald-200 shadow-sm",
            dotClass: "bg-emerald-500",
            isActive: activeModifiers.some(
                (m: any) => String(m.sourceId).toLowerCase() === "shillelagh"
            )
        }
    ];

    const visibleResourceStates = resourceStateDefs
        .map((def) => {
            if (def.onlyWhenActive && !def.isActive) return null;
            const tracked = def.resourceId
                ? trackedResources.find(
                      (r: any) => String(r.resource?.id).toLowerCase() === def.resourceId
                  )
                : null;
            if (!tracked && !def.isActive) return null;
            const maxUses = tracked?.max ?? 0;
            const remUses = Math.max(0, maxUses - (tracked?.used ?? 0));
            return { ...def, maxUses, remUses };
        })
        .filter(Boolean) as Array<(typeof resourceStateDefs)[number] & { maxUses: number; remUses: number }>;

    // 2. Free Situational Stance / Active-State Riders (Freely Toggleable ON/OFF)
    const freeStanceRiders = availableRiders.filter(
        (r: any) =>
            ATTACK_RIDER_APPLIES.has(r.appliesTo) &&
            !AUTO_APPLIED_EXCLUDED_IDS.has(r.id) &&
            !r.consumesSlotLevel &&
            !r.consumesResourceId
    );

    // 3. Armable Per-Attack Resource/Slot Riders (Requires Uses/Slots > 0, Auto-Disarm After Roll)
    const armableResourceRiders = availableRiders.filter(
        (r: any) =>
            ATTACK_RIDER_APPLIES.has(r.appliesTo) &&
            !AUTO_APPLIED_EXCLUDED_IDS.has(r.id) &&
            (!!r.consumesSlotLevel || !!r.consumesResourceId)
    );

    const hasAnything =
        visibleResourceStates.length > 0 ||
        !!concentrationSpell ||
        freeStanceRiders.length > 0 ||
        armableResourceRiders.length > 0;

    if (!hasAnything) return null;

    return (
        <div className="p-3 rounded-xl bg-slate-50/90 dark:bg-slate-900/80 border border-slate-200 dark:border-slate-800 space-y-2.5 shadow-sm">
            <div className="flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                    <Swords className="w-3.5 h-3.5 text-indigo-500" />
                    <span>Combat States &amp; Attack Toggles</span>
                </div>
                <span className="text-[10px] text-slate-400">
                    Resource states activate in Resources • Stances apply to 1-Click Roll &amp; Composer
                </span>
            </div>

            {/* Row 1: Engine-Backed Active States (Read-only when OFF, Click X to End when ON) */}
            {(visibleResourceStates.length > 0 || concentrationSpell) && (
                <div className="flex flex-wrap items-center gap-1.5">
                    {visibleResourceStates.map((st) =>
                        st.isActive ? (
                            <div
                                key={st.resourceId}
                                className={cn(
                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-[11px] font-bold transition-all",
                                    st.activeClass
                                )}
                                title={`${st.label} is active. Click × to end it early.`}
                            >
                                <span className={cn("w-2 h-2 rounded-full animate-pulse", st.dotClass)} />
                                <span>{st.label} ACTIVE</span>
                                <button
                                    type="button"
                                    onClick={() => viewModel?.deactivateResourceEffect(st.sourceId)}
                                    className="ml-0.5 p-0.5 rounded-full hover:bg-black/10 dark:hover:bg-white/15 transition-colors"
                                    title={`End ${st.label}`}
                                    aria-label={`End ${st.label}`}
                                >
                                    <X className="w-3 h-3" />
                                </button>
                            </div>
                        ) : (
                            <div
                                key={st.resourceId}
                                className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border border-dashed border-slate-300 dark:border-slate-700 bg-slate-100/80 dark:bg-slate-950/60 text-[11px] text-slate-500 dark:text-slate-400 select-none cursor-default"
                                title={`Spend ${st.label} in the Resources tab to activate (${st.remUses}/${st.maxUses} remaining). Cannot be toggled on for free.`}
                            >
                                <Lock className="w-3 h-3 text-slate-400 shrink-0" />
                                <span className="font-semibold">{st.label}</span>
                                <span className="text-[10px] font-mono text-slate-400">
                                    Use in Resources ({st.remUses}/{st.maxUses})
                                </span>
                            </div>
                        )
                    )}

                    {concentrationSpell && (
                        <div
                            className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border border-purple-500/50 bg-purple-500/15 text-purple-800 dark:text-purple-200 text-[11px] font-bold shadow-sm"
                            title="Active Concentration spell. Click × to drop Concentration."
                        >
                            <Focus className="w-3 h-3 text-purple-500 animate-pulse shrink-0" />
                            <span>Conc: {concentrationSpell.spell?.name}</span>
                            <button
                                type="button"
                                onClick={() =>
                                    viewModel?.setConcentration(
                                        concentrationSpell.spell?.id,
                                        concentrationSpell.spell?.name
                                    )
                                }
                                className="ml-0.5 p-0.5 rounded-full hover:bg-purple-500/20 transition-colors"
                                title="Drop Concentration"
                                aria-label="Drop Concentration"
                            >
                                <X className="w-3 h-3" />
                            </button>
                        </div>
                    )}
                </div>
            )}

            {/* Row 2: Free Situational Stances & Active-State Riders (Toggleable ON/OFF) */}
            {freeStanceRiders.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[9px] font-bold uppercase tracking-wider text-slate-400 mr-0.5">
                        Stances:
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
                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-[11px] font-semibold transition-all",
                                    isOn
                                        ? isConcRider
                                            ? "bg-purple-600 text-white border-purple-500 shadow-sm"
                                            : "bg-indigo-600 text-white border-indigo-500 shadow-sm"
                                        : "bg-white dark:bg-slate-950 text-slate-600 dark:text-slate-300 border-slate-300 dark:border-slate-700 hover:border-indigo-400"
                                )}
                                title={`${rider.name}${rider.source ? ` (${rider.source})` : ""} — Click to toggle ${isOn ? "OFF" : "ON"}`}
                            >
                                <Sparkles className={cn("w-3 h-3 shrink-0", isOn ? "text-amber-300" : "text-slate-400")} />
                                <span>{rider.name.split("(")[0].trim()}</span>
                                {bonusText && (
                                    <span
                                        className={cn(
                                            "font-mono text-[10px] px-1 rounded",
                                            isOn
                                                ? "bg-white/20 text-white"
                                                : "bg-slate-100 dark:bg-slate-800 text-indigo-600 dark:text-indigo-300"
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

            {/* Row 3: Armable Per-Attack Slot / Resource Riders (Auto-Disarm After Roll) */}
            {armableResourceRiders.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[9px] font-bold uppercase tracking-wider text-slate-400 mr-0.5">
                        Arm Next Hit:
                    </span>
                    {armableResourceRiders.map((rider: any) => {
                        const rem = getRemainingUsesForRider(rider, state);
                        const depleted = rem <= 0;
                        const isArmed = !depleted && armedResourceRiderIds.includes(rider.id);
                        const bonusText = formatRiderShortBonus(rider, character, pb);
                        const costLabel = rider.consumesResourceId
                            ? `${rem} left`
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
                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-[11px] font-semibold transition-all",
                                    depleted
                                        ? "bg-slate-100 dark:bg-slate-950/50 text-slate-400 border-slate-200 dark:border-slate-800 opacity-60 cursor-not-allowed"
                                        : isArmed
                                          ? "bg-amber-500 text-slate-950 border-amber-400 shadow-sm"
                                          : "bg-white dark:bg-slate-950 text-slate-700 dark:text-slate-200 border-amber-400/50 dark:border-amber-700/60 hover:border-amber-500"
                                )}
                                title={
                                    depleted
                                        ? `${rider.name}: No uses/slots remaining`
                                        : `${rider.name} — Click to ${isArmed ? "disarm" : "arm for your next attack roll"} (auto-disarms after rolling)`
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
                                            "font-mono text-[10px] px-1 rounded",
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
                                        "text-[9px] font-mono",
                                        isArmed ? "text-slate-900/80" : "text-slate-400"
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
