"use client";

import React, { useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { Check, Eye, Award, Swords, ShieldAlert, Plus, X, Zap, Pencil } from "lucide-react";
import { cn } from "@/lib/utils";
import { TooltipProvider } from "@/components/ui/tooltip";

const DAMAGE_TYPES = [
    "physical",
    "bludgeoning",
    "piercing",
    "slashing",
    "acid",
    "cold",
    "fire",
    "force",
    "lightning",
    "necrotic",
    "poison",
    "psychic",
    "radiant",
    "thunder",
    "all"
] as const;

type DefenseKind = "resistance" | "immunity" | "vulnerability";

export function getAutomaticResistances(character: any, activeConditions: any[]): Array<{ type: string; source: string }> {
    const out: Array<{ type: string; source: string }> = [];
    const raceId = String(character?.raceId || "").toLowerCase();
    const activeMods: any[] = character?.activeModifiers || [];

    const isPetrified = activeConditions.some(
        (c: any) => String(c?.condition?.id || c?.conditionId || "").toLowerCase() === "petrified"
    );
    if (isPetrified) out.push({ type: "all", source: "Petrified" });

    const isRaging = activeMods.some(
        (m: any) =>
            String(m?.sourceId || "").toLowerCase().includes("rage") ||
            String(m?.sourceName || "").toLowerCase().includes("rage")
    );
    if (isRaging) out.push({ type: "physical", source: "Rage" });

    if (raceId.includes("dwarf")) out.push({ type: "poison", source: "Dwarven Resilience" });
    if (raceId.includes("aasimar")) {
        out.push({ type: "necrotic", source: "Celestial Resistance" });
        out.push({ type: "radiant", source: "Celestial Resistance" });
    }
    if (raceId.startsWith("tiefling-abyssal")) out.push({ type: "poison", source: "Fiendish Legacy" });
    else if (raceId.startsWith("tiefling-chthonic")) out.push({ type: "necrotic", source: "Fiendish Legacy" });
    else if (raceId.startsWith("tiefling-infernal") || raceId === "tiefling") {
        out.push({ type: "fire", source: "Fiendish Legacy" });
    }
    if (raceId.startsWith("dragonborn-black") || raceId.startsWith("dragonborn-copper")) {
        out.push({ type: "acid", source: "Draconic Resistance" });
    } else if (raceId.startsWith("dragonborn-blue") || raceId.startsWith("dragonborn-bronze")) {
        out.push({ type: "lightning", source: "Draconic Resistance" });
    } else if (
        raceId.startsWith("dragonborn-brass") ||
        raceId.startsWith("dragonborn-gold") ||
        raceId.startsWith("dragonborn-red")
    ) {
        out.push({ type: "fire", source: "Draconic Resistance" });
    } else if (raceId.startsWith("dragonborn-green")) {
        out.push({ type: "poison", source: "Draconic Resistance" });
    } else if (raceId.startsWith("dragonborn-silver") || raceId.startsWith("dragonborn-white")) {
        out.push({ type: "cold", source: "Draconic Resistance" });
    }

    for (const am of activeMods) {
        const m = am?.modifier;
        if (String(m?.type || "").toLowerCase() === "damage_resistance" && m?.target) {
            out.push({ type: String(m.target).toLowerCase(), source: am.sourceName || am.sourceId || "Active Effect" });
        }
    }

    const classesList: any[] = character?.classes || [];
    const isAncients7Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "paladin" &&
            (c.level ?? 0) >= 7 &&
            String(c.subclassId || "").toLowerCase().includes("ancients")
    );
    if (isAncients7Plus) {
        out.push({ type: "necrotic", source: "Aura of Warding" });
        out.push({ type: "psychic", source: "Aura of Warding" });
        out.push({ type: "radiant", source: "Aura of Warding" });
    }
    const isWildHeartBearRaging =
        classesList.some(
            (c: any) =>
                String(c.classId).toLowerCase() === "barbarian" &&
                (c.level ?? 0) >= 3 &&
                String(c.subclassId || "").toLowerCase().includes("wildheart")
        ) &&
        ((character?.conditions || []).some((c: any) => String(c.conditionId || "").toLowerCase() === "raging") ||
            activeMods.some((m: any) => String(m.sourceId || "").toLowerCase() === "rage")) &&
        (character?.proficiencies?.featureChoices?.["subclass:barbarian-wildheart:rage:3"] || "wildheart-bear") ===
            "wildheart-bear";
    if (isWildHeartBearRaging) {
        for (const t of ["acid", "cold", "fire", "lightning", "poison", "thunder"]) {
            out.push({ type: t, source: "Wild Heart (Bear)" });
        }
    }
    const activeCompanionId = String(character?.proficiencies?.activeCompanionId || "").toLowerCase();
    const isStarsDruid14Plus = (character?.classes || []).some(
        (c: any) =>
            String(c?.classId || "").toLowerCase() === "druid" &&
            (c?.level ?? 0) >= 14 &&
            String(c?.subclassId || "").toLowerCase().includes("stars")
    );
    if (isStarsDruid14Plus && activeCompanionId.startsWith("starry-")) {
        for (const t of ["bludgeoning", "piercing", "slashing"]) {
            out.push({ type: t, source: "Full of Stars (Starry Form)" });
        }
    }
    const isAberrant6Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "sorcerer" &&
            (c.level ?? 0) >= 6 &&
            String(c.subclassId || "").toLowerCase().includes("aberrant")
    );
    if (isAberrant6Plus) {
        out.push({ type: "psychic", source: "Psychic Defenses" });
    }
    const isDraconic6Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "sorcerer" &&
            (c.level ?? 0) >= 6 &&
            String(c.subclassId || "").toLowerCase().includes("draconic")
    );
    if (isDraconic6Plus) {
        const dracRaw = String(
            character?.proficiencies?.featureChoices?.["subclass:sorcerer-draconic:element:6"] || "draconic-elem:fire"
        );
        const dracType = dracRaw.replace(/^draconic-elem:/i, "").toLowerCase();
        if (dracType) {
            out.push({ type: dracType, source: "Elemental Affinity" });
        }
    }
    const isLandDruid10Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "druid" &&
            (c.level ?? 0) >= 10 &&
            String(c.subclassId || "").toLowerCase().includes("land")
    );
    if (isLandDruid10Plus) {
        const landRaw = String(
            character?.proficiencies?.featureChoices?.["subclass:druid-land:terrain:3"] || "land-terrain-arid"
        ).toLowerCase();
        const landResMap: Record<string, string> = {
            "land-terrain-arid": "fire",
            "land-terrain-polar": "cold",
            "land-terrain-temperate": "lightning",
            "land-terrain-tropical": "poison"
        };
        const landType = landResMap[landRaw];
        if (landType) {
            out.push({ type: landType, source: "Nature's Ward" });
        }
    }
    const isCelestial6Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "warlock" &&
            (c.level ?? 0) >= 6 &&
            String(c.subclassId || "").toLowerCase().includes("celestial")
    );
    if (isCelestial6Plus) {
        out.push({ type: "radiant", source: "Radiant Soul" });
    }
    const isFiend10Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "warlock" &&
            (c.level ?? 0) >= 10 &&
            String(c.subclassId || "").toLowerCase().includes("fiend")
    );
    if (isFiend10Plus) {
        const fiendRaw = String(character?.proficiencies?.featureChoices?.["subclass:warlock-fiend:resilience:10"] || "");
        const fiendType = fiendRaw.replace(/^fiend-res:/i, "").toLowerCase();
        if (fiendType) {
            out.push({ type: fiendType, source: "Fiendish Resilience" });
        }
    }
    const isGoo10Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "warlock" &&
            (c.level ?? 0) >= 10 &&
            (String(c.subclassId || "").toLowerCase().includes("greatoldone") ||
                String(c.subclassId || "").toLowerCase().includes("great-old-one"))
    );
    if (isGoo10Plus) {
        out.push({ type: "psychic", source: "Thought Shield" });
    }
    const isPsiWarrior10Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "fighter" &&
            (c.level ?? 0) >= 10 &&
            String(c.subclassId || "").toLowerCase().includes("psi")
    );
    if (isPsiWarrior10Plus) {
        out.push({ type: "psychic", source: "Guarded Mind" });
    }
    const isSeaDruid10Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "druid" &&
            (c.level ?? 0) >= 10 &&
            String(c.subclassId || "").toLowerCase().includes("sea")
    );
    if (isSeaDruid10Plus) {
        for (const t of ["cold", "lightning", "thunder"]) {
            out.push({ type: t, source: "Stormborn" });
        }
    }
    const isWarCleric17Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "cleric" &&
            (c.level ?? 0) >= 17 &&
            String(c.subclassId || "").toLowerCase().includes("war")
    );
    if (isWarCleric17Plus) {
        for (const t of ["bludgeoning", "piercing", "slashing"]) {
            out.push({ type: t, source: "Avatar of Battle" });
        }
    }
    const isAbjurer14Plus = classesList.some(
        (c: any) =>
            String(c.classId).toLowerCase() === "wizard" &&
            (c.level ?? 0) >= 14 &&
            String(c.subclassId || "").toLowerCase().includes("abjur")
    );
    if (isAbjurer14Plus) {
        out.push({ type: "spell damage", source: "Spell Resistance (Abjurer Lv 14+)" });
    }
    const featIdsLower = (character?.feats || []).map((f: any) => String(f?.id || "").toLowerCase());
    if (featIdsLower.includes("boon-energy-resistance")) {
        const fc = character?.proficiencies?.featureChoices || {};
        const pick1 = String(fc["feat:boon-energy-resistance:1"] || "boon-res:fire").replace(/^boon-res:/i, "").toLowerCase();
        const pick2 = String(fc["feat:boon-energy-resistance:2"] || "boon-res:cold").replace(/^boon-res:/i, "").toLowerCase();
        if (pick1) out.push({ type: pick1, source: "Boon of Energy Resistance" });
        if (pick2) out.push({ type: pick2, source: "Boon of Energy Resistance" });
    }
    const isShadowyFormActive = (character?.activeModifiers || []).some(
        (am: any) => String(am?.sourceId || "").toLowerCase() === "shadowy-form"
    );
    if (isShadowyFormActive) {
        out.push({ type: "all (except psychic & radiant)", source: "Shadowy Form (Night Spirit)" });
    }
    const isSuperiorDefenseActive = (character?.activeModifiers || []).some(
        (am: any) => String(am?.sourceId || "").toLowerCase() === "superior-defense"
    );
    if (isSuperiorDefenseActive) {
        out.push({ type: "all (except force)", source: "Superior Defense (Monk Lv 18+)" });
    }
    const equippedInv = character?.inventory || [];
    for (const inv of equippedInv) {
        const it = inv?.item;
        if (!inv?.equipped || (it?.requiresAttunement && !inv?.isAttuned)) continue;
        const explicitRes: string[] = Array.isArray(it?.mechanics?.resistances) ? it.mechanics.resistances : [];
        if (explicitRes.length > 0) {
            for (const r of explicitRes) {
                out.push({ type: String(r).toLowerCase(), source: it.trueName || it.name || it.id });
            }
        } else if (String(it?.id || inv?.itemId || "").toLowerCase() === "armor-vulnerability") {
            out.push({ type: "slashing", source: "Armor of Vulnerability" });
        }
    }

    for (const tr of character?.traits || []) {
        for (const m of tr?.modifiers || []) {
            if (String(m?.type || "").toLowerCase() === "damage_resistance" && m?.target) {
                out.push({ type: String(m.target).toLowerCase(), source: tr.name || tr.id || "Trait" });
            }
        }
    }

    const seen = new Set<string>();
    return out.filter((entry) => {
        const key = `${entry.type}:${entry.source}`;
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
    });
}

export function getAutomaticImmunities(character: any): Array<{ type: string; source: string }> {
    const out: Array<{ type: string; source: string }> = [];
    for (const am of character?.activeModifiers || []) {
        const m = am?.modifier;
        if (String(m?.type || "").toLowerCase() === "damage_immunity" && m?.target) {
            out.push({ type: String(m.target).toLowerCase(), source: am.sourceName || am.sourceId || "Active Effect" });
        }
    }
    const seen = new Set<string>();
    return out.filter((entry) => {
        const key = `${entry.type}:${entry.source}`;
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
    });
}

interface KmpCombatStatsProps {
    className?: string;
}

interface ResolvedSavingThrow {
    ability: string;
    total: number;
    isProficient: boolean;
    hasBonus: boolean;
    advantageState?: string;
}

export function KmpCombatStats({ className }: KmpCombatStatsProps) {
    const { state, viewModel, openRollComposer, executeInstantRoll, editMode } = useKmpCharacter();
    const [editingDefenses, setEditingDefenses] = useState(false);
    const [defenseKind, setDefenseKind] = useState<DefenseKind>("resistance");
    const character = state?.character;
    const saves = (state?.resolvedSavingThrows || []) as ResolvedSavingThrow[];
    const skills = (state?.resolvedSkills || []) as any[];
    const combatStats = state?.resolvedCombatStats;

    if (!character) return null;

    const autoResistances = getAutomaticResistances(character, state?.resolvedConditions || []);
    const autoImmunities = getAutomaticImmunities(character);
    const conditionImmunities: string[] = Array.isArray(combatStats?.conditionImmunities)
        ? combatStats.conditionImmunities
        : [];
    const customResistances: string[] = Array.isArray(character.resistances) ? character.resistances : [];
    const customImmunities: string[] = Array.isArray(character.immunities) ? character.immunities : [];
    const customVulnerabilities: string[] = Array.isArray(character.vulnerabilities) ? character.vulnerabilities : [];
    const hasAnyDefenses =
        autoResistances.length > 0 ||
        autoImmunities.length > 0 ||
        conditionImmunities.length > 0 ||
        customResistances.length > 0 ||
        customImmunities.length > 0 ||
        customVulnerabilities.length > 0;

    const speed = combatStats?.speed ?? state.resolvedRace?.speed ?? character.speed;
    const pb = combatStats?.proficiencyBonus ?? 2;
    const passivePerception = combatStats?.passivePerception ?? 10;
    const passiveInsight = skills.find((s: any) => s.key === "insight")?.passive ?? 10;
    const passiveInvestigation = skills.find((s: any) => s.key === "investigation")?.passive ?? 10;
    const darkvision = combatStats?.darkvision ?? 0;
    const climbSpeed = combatStats?.climbSpeed ?? 0;
    const swimSpeed = combatStats?.swimSpeed ?? 0;
    const flySpeed = combatStats?.flySpeed ?? 0;
    const blindsight = combatStats?.blindsight ?? 0;
    const truesight = combatStats?.truesight ?? 0;
    const extraAttacks = combatStats?.extraAttacks ?? 1;

    const hasTremorsense = (character?.activeModifiers || []).some(
        (am: any) => String(am?.sourceId || "").toLowerCase() === "stonecunning"
    );

    const showDefenseEditor = editingDefenses || editMode;

    return (
        <TooltipProvider delayDuration={200}>
            <div className={cn("space-y-4", className)}>
                {/* Saving Throws: Tap-to-Roll in Play Mode; Tap to Toggle Prof in Edit Mode */}
                {saves.length > 0 && (
                    <div className="space-y-2">
                        <div className="flex items-center justify-between gap-2">
                            <h3 className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                                Saving Throws
                            </h3>
                            {editMode ? (
                                <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-amber-600 dark:text-amber-400">
                                    <Pencil className="w-2.5 h-2.5" /> Tap to toggle prof
                                </span>
                            ) : (
                                <span className="text-[10px] text-muted-foreground/80">Tap to compose · ⚡ Quick</span>
                            )}
                        </div>

                        <div className="grid grid-cols-3 gap-1.5">
                            {saves.map((save) => {
                                const { ability, total, isProficient, hasBonus, advantageState } = save;
                                const isManual = character?.proficiencies?.savingThrows?.[ability] === true;
                                const isClassOrOther = isProficient && !isManual;
                                const modStr = total >= 0 ? `+${total}` : `${total}`;

                                const handleSaveTileClick = () => {
                                    if (editMode) {
                                        viewModel?.toggleSavingThrowProficiency(ability);
                                    } else {
                                        openRollComposer({
                                            rollType: "saving_throw",
                                            targetId: ability,
                                            advantageMode: (advantageState as any) || "NORMAL",
                                            label: `${ability.toUpperCase()} Saving Throw`
                                        });
                                    }
                                };

                                return (
                                    <div
                                        key={ability}
                                        role="button"
                                        tabIndex={0}
                                        onClick={handleSaveTileClick}
                                        onKeyDown={(e) => {
                                            if (e.key === "Enter" || e.key === " ") {
                                                e.preventDefault();
                                                handleSaveTileClick();
                                            }
                                        }}
                                        title={
                                            editMode
                                                ? `Click to toggle ${ability.toUpperCase()} Saving Throw proficiency`
                                                : `Tap to open ${ability.toUpperCase()} Saving Throw in Roll Composer`
                                        }
                                        className={cn(
                                            "group relative flex items-center justify-between gap-1 rounded-lg border px-2 py-2 transition-all select-none cursor-pointer active:scale-[0.98]",
                                            editMode
                                                ? isProficient
                                                    ? "border-amber-500/60 bg-amber-500/10 hover:bg-amber-500/15"
                                                    : "border-dashed border-amber-500/40 bg-background/60 hover:border-amber-500"
                                                : isProficient
                                                  ? "border-indigo-500/35 bg-indigo-500/[0.06] hover:border-indigo-500/60 hover:bg-indigo-500/10"
                                                  : "border-border bg-background/60 hover:border-indigo-500/45 hover:bg-muted/40"
                                        )}
                                    >
                                        <div className="flex items-center gap-1.5 min-w-0">
                                            {isProficient ? (
                                                <span
                                                    className={cn(
                                                        "w-3.5 h-3.5 rounded-full flex items-center justify-center shrink-0",
                                                        isClassOrOther
                                                            ? "bg-indigo-600 text-white"
                                                            : "bg-amber-500 text-white"
                                                    )}
                                                >
                                                    <Check className="w-2.5 h-2.5" strokeWidth={3.5} />
                                                </span>
                                            ) : (
                                                <span className="w-2.5 h-2.5 rounded-full border border-muted-foreground/40 shrink-0 ml-0.5" />
                                            )}
                                            <div className="flex flex-col leading-none min-w-0">
                                                <span className="text-[10px] font-semibold uppercase tracking-wide text-muted-foreground">
                                                    {ability}
                                                </span>
                                                {advantageState === "ADVANTAGE" && (
                                                    <span className="text-[8px] font-bold text-emerald-600 dark:text-emerald-400">
                                                        ADV
                                                    </span>
                                                )}
                                                {advantageState === "DISADVANTAGE" && (
                                                    <span className="text-[8px] font-bold text-red-600 dark:text-red-400">
                                                        DIS
                                                    </span>
                                                )}
                                            </div>
                                        </div>

                                        <div className="flex items-center gap-0.5 shrink-0">
                                            <span
                                                className={cn(
                                                    "text-sm font-bold font-mono tabular-nums",
                                                    isClassOrOther
                                                        ? "text-indigo-700 dark:text-indigo-300"
                                                        : isManual
                                                          ? "text-amber-700 dark:text-amber-300"
                                                          : "text-foreground"
                                                )}
                                            >
                                                {modStr}
                                            </span>
                                            {!editMode && (
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        executeInstantRoll({
                                                            rollType: "saving_throw",
                                                            targetId: ability,
                                                            advantageMode: (advantageState as any) || "NORMAL",
                                                            label: `${ability.toUpperCase()} Saving Throw`
                                                        });
                                                    }}
                                                    title={`Quick Auto-Roll ${ability.toUpperCase()} Save`}
                                                    aria-label={`Quick Auto-Roll ${ability.toUpperCase()} Save`}
                                                    className="p-0.5 rounded text-amber-500/70 opacity-60 sm:opacity-0 group-hover:opacity-100 hover:text-amber-500 hover:bg-muted transition-all"
                                                >
                                                    <Zap className="w-3 h-3" />
                                                </button>
                                            )}
                                        </div>

                                        {hasBonus && (
                                            <span
                                                className="absolute top-1 right-1 w-1.5 h-1.5 rounded-full bg-amber-500"
                                                title="Bonus from Item/Feat"
                                            />
                                        )}
                                    </div>
                                );
                            })}
                        </div>
                    </div>
                )}

                {/* Compact Senses, Passives & Proficiency Ribbon */}
                <div className="pt-3 border-t border-border/70 space-y-1.5">
                    <div className="grid grid-cols-2 gap-1.5">
                        <div className="px-2.5 py-1.5 rounded-lg bg-indigo-500/[0.06] border border-indigo-500/20 flex items-center justify-between">
                            <span className="text-[10px] font-semibold uppercase text-indigo-700 dark:text-indigo-300 flex items-center gap-1">
                                <Award className="w-3 h-3" /> Prof
                            </span>
                            <span className="text-xs font-bold font-mono tabular-nums text-indigo-700 dark:text-indigo-300">
                                +{pb}
                            </span>
                        </div>

                        <div className="px-2.5 py-1.5 rounded-lg bg-muted/50 border border-border/80 flex items-center justify-between">
                            <span className="text-[10px] font-semibold uppercase text-muted-foreground flex items-center gap-1">
                                <Swords className="w-3 h-3" /> Attacks
                            </span>
                            <span className="text-xs font-bold font-mono tabular-nums text-foreground">
                                {extraAttacks}× / Action
                            </span>
                        </div>

                        <div
                            className="px-2.5 py-1.5 rounded-lg bg-muted/50 border border-border/80 flex items-center justify-between"
                            title="Passive Perception"
                        >
                            <span className="text-[10px] font-semibold uppercase text-muted-foreground">
                                Pass. Perc
                            </span>
                            <span className="text-xs font-bold font-mono tabular-nums text-foreground">
                                {passivePerception}
                            </span>
                        </div>

                        <div
                            className="px-2.5 py-1.5 rounded-lg bg-muted/50 border border-border/80 flex items-center justify-between"
                            title="Passive Insight / Investigation"
                        >
                            <span className="text-[10px] font-semibold uppercase text-muted-foreground">
                                Ins / Inv
                            </span>
                            <span className="text-xs font-bold font-mono tabular-nums text-foreground">
                                {passiveInsight} / {passiveInvestigation}
                            </span>
                        </div>
                    </div>

                    {/* Special Senses & Movement Chips */}
                    {(darkvision > 0 || truesight > 0 || blindsight > 0 || hasTremorsense || climbSpeed > 0 || swimSpeed > 0 || flySpeed > 0) && (
                        <div className="flex flex-wrap gap-1.5 pt-0.5">
                            {darkvision > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-muted/60 border border-border/80 text-[10px] font-medium text-muted-foreground">
                                    <Eye className="w-3 h-3" /> Darkvision{" "}
                                    <strong className="font-mono tabular-nums text-foreground">
                                        {darkvision} ft
                                    </strong>
                                </span>
                            )}
                            {truesight > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-purple-500/10 border border-purple-500/25 text-[10px] font-semibold text-purple-700 dark:text-purple-300">
                                    <Eye className="w-3 h-3" /> Truesight {truesight} ft
                                </span>
                            )}
                            {blindsight > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-sky-500/10 border border-sky-500/25 text-[10px] font-semibold text-sky-700 dark:text-sky-300">
                                    <Eye className="w-3 h-3" /> Blindsight {blindsight} ft
                                </span>
                            )}
                            {hasTremorsense && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-amber-500/10 border border-amber-500/25 text-[10px] font-semibold text-amber-700 dark:text-amber-300">
                                    <Eye className="w-3 h-3" /> Tremorsense 60 ft
                                </span>
                            )}
                            {climbSpeed > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-stone-500/10 border border-stone-500/25 text-[10px] font-semibold text-stone-700 dark:text-stone-300">
                                    Climb {climbSpeed} ft
                                </span>
                            )}
                            {swimSpeed > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-cyan-500/10 border border-cyan-500/25 text-[10px] font-semibold text-cyan-700 dark:text-cyan-300">
                                    Swim {swimSpeed} ft
                                </span>
                            )}
                            {flySpeed > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-emerald-500/10 border border-emerald-500/25 text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">
                                    Fly {flySpeed} ft
                                </span>
                            )}
                        </div>
                    )}
                </div>

                {/* Damage Defenses (Resistances, Immunities & Vulnerabilities) */}
                {(hasAnyDefenses || showDefenseEditor) && (
                    <div className="pt-3 border-t border-border/70 space-y-2">
                        <div className="flex items-center justify-between">
                            <span className="text-[10px] font-semibold uppercase text-muted-foreground tracking-wider flex items-center gap-1">
                                <ShieldAlert className="w-3 h-3" /> Damage Defenses
                            </span>
                            {!editMode && (
                                <button
                                    type="button"
                                    onClick={() => setEditingDefenses((prev) => !prev)}
                                    className="text-[10px] font-semibold text-indigo-600 dark:text-indigo-400 hover:underline flex items-center gap-0.5"
                                >
                                    {editingDefenses ? (
                                        "Done"
                                    ) : (
                                        <>
                                            <Plus className="w-2.5 h-2.5" /> Edit
                                        </>
                                    )}
                                </button>
                            )}
                        </div>

                        {hasAnyDefenses && (
                            <div className="flex flex-wrap gap-1">
                                {autoResistances.map((r) => (
                                    <span
                                        key={`auto-${r.type}-${r.source}`}
                                        title={`Automatic Resistance (${r.source})`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-amber-500/10 text-amber-700 dark:text-amber-300 border border-amber-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Res</span>
                                        {r.type}
                                    </span>
                                ))}
                                {autoImmunities.map((im) => (
                                    <span
                                        key={`auto-imm-${im.type}-${im.source}`}
                                        title={`Automatic Immunity (${im.source})`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-purple-500/10 text-purple-700 dark:text-purple-300 border border-purple-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Imm</span>
                                        {im.type}
                                    </span>
                                ))}
                                {conditionImmunities.map((cond) => (
                                    <span
                                        key={`cond-imm-${cond}`}
                                        title={`Automatic Condition Immunity (${cond})`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-teal-500/10 text-teal-700 dark:text-teal-300 border border-teal-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Cond Imm</span>
                                        {cond}
                                    </span>
                                ))}
                                {customResistances.map((t) => (
                                    <button
                                        key={`res-${t}`}
                                        type="button"
                                        onClick={() => viewModel?.toggleDamageDefense(t, "resistance")}
                                        title={`Click to remove ${t} Resistance`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-amber-500/15 text-amber-800 dark:text-amber-200 border border-amber-500/35 hover:bg-amber-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Res</span>
                                        {t}
                                        <X className="w-2.5 h-2.5" />
                                    </button>
                                ))}
                                {customImmunities.map((t) => (
                                    <button
                                        key={`imm-${t}`}
                                        type="button"
                                        onClick={() => viewModel?.toggleDamageDefense(t, "immunity")}
                                        title={`Click to remove ${t} Immunity`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-purple-500/15 text-purple-800 dark:text-purple-200 border border-purple-500/35 hover:bg-purple-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Imm</span>
                                        {t}
                                        <X className="w-2.5 h-2.5" />
                                    </button>
                                ))}
                                {customVulnerabilities.map((t) => (
                                    <button
                                        key={`vuln-${t}`}
                                        type="button"
                                        onClick={() => viewModel?.toggleDamageDefense(t, "vulnerability")}
                                        title={`Click to remove ${t} Vulnerability`}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-semibold capitalize bg-red-500/15 text-red-700 dark:text-red-300 border border-red-500/35 hover:bg-red-500/25"
                                    >
                                        <span className="text-[9px] uppercase opacity-75">Vuln</span>
                                        {t}
                                        <X className="w-2.5 h-2.5" />
                                    </button>
                                ))}
                            </div>
                        )}

                        {showDefenseEditor && (
                            <div className="p-2 rounded-lg bg-muted/50 border border-border space-y-2">
                                <div className="grid grid-cols-3 gap-1">
                                    {(["resistance", "immunity", "vulnerability"] as DefenseKind[]).map((kind) => (
                                        <button
                                            key={kind}
                                            type="button"
                                            onClick={() => setDefenseKind(kind)}
                                            className={cn(
                                                "py-1 px-1.5 rounded text-[10px] font-semibold capitalize transition-colors",
                                                defenseKind === kind
                                                    ? kind === "immunity"
                                                        ? "bg-purple-600 text-white"
                                                        : kind === "vulnerability"
                                                          ? "bg-red-600 text-white"
                                                          : "bg-amber-600 text-white"
                                                    : "bg-background text-muted-foreground border border-border hover:text-foreground"
                                            )}
                                        >
                                            {kind}
                                        </button>
                                    ))}
                                </div>
                                <div className="flex flex-wrap gap-1">
                                    {DAMAGE_TYPES.map((dmg) => {
                                        const activeList =
                                            defenseKind === "immunity"
                                                ? customImmunities
                                                : defenseKind === "vulnerability"
                                                  ? customVulnerabilities
                                                  : customResistances;
                                        const isActive = activeList.some((x) => x.toLowerCase() === dmg);
                                        return (
                                            <button
                                                key={dmg}
                                                type="button"
                                                onClick={() => viewModel?.toggleDamageDefense(dmg, defenseKind)}
                                                className={cn(
                                                    "px-1.5 py-0.5 rounded text-[10px] font-medium capitalize border transition-colors",
                                                    isActive
                                                        ? defenseKind === "immunity"
                                                            ? "bg-purple-600 text-white border-purple-600"
                                                            : defenseKind === "vulnerability"
                                                              ? "bg-red-600 text-white border-red-600"
                                                              : "bg-amber-600 text-white border-amber-600"
                                                        : "bg-background text-muted-foreground border-border hover:border-indigo-400 hover:text-foreground"
                                                )}
                                            >
                                                {dmg}
                                            </button>
                                        );
                                    })}
                                </div>
                            </div>
                        )}
                    </div>
                )}

                {!hasAnyDefenses && !showDefenseEditor && (
                    <div className="pt-2 border-t border-border/70 flex items-center justify-between">
                        <span className="text-[10px] font-semibold uppercase text-muted-foreground tracking-wider flex items-center gap-1">
                            <ShieldAlert className="w-3 h-3" /> Defenses: None
                        </span>
                        <button
                            type="button"
                            onClick={() => setEditingDefenses(true)}
                            className="text-[10px] font-semibold text-indigo-600 dark:text-indigo-400 hover:underline flex items-center gap-0.5"
                        >
                            <Plus className="w-2.5 h-2.5" /> Add
                        </button>
                    </div>
                )}
            </div>
        </TooltipProvider>
    );
}
