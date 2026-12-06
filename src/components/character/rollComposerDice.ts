export interface ParsedDiceSpec {
    count: number;
    sides: number;
    flat: number;
}

export interface PhysicalDiceGroup {
    key: string;
    label: string;
    category: "check_bonus" | "damage" | "healing" | "temp_hp" | "custom";
    count: number;
    sides: number;
    flatBonus?: number;
    damageType?: string;
    isCritDoubled?: boolean;
    applyGwfMin3?: boolean;
    note?: string;
}

export const BONUS_ACTION_SMITE_IDS = new Set([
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

export function parseDiceSpec(raw: string | null | undefined): ParsedDiceSpec | null {
    if (!raw) return null;
    const cleaned = String(raw).replace(/\s+/g, "").toLowerCase();
    const match = cleaned.match(/^(\d*)d(\d+)([+-]\d+)?$/);
    if (!match) return null;
    const count = match[1] ? parseInt(match[1], 10) : 1;
    const sides = parseInt(match[2], 10);
    const flat = match[3] ? parseInt(match[3], 10) : 0;
    if (!count || !sides || count < 1 || sides < 1) return null;
    return { count, sides, flat };
}

export function evaluateRiderDiceClient(rider: any, char: any): string | null {
    if (rider?.dice && String(rider.dice).trim().length > 0) {
        return String(rider.dice).trim();
    }
    const classes: any[] = Array.isArray(char?.classes) ? char.classes : [];
    switch (rider?.diceFormula) {
        case "sneak_attack_d6": {
            const rogueLvl = classes.find((c) => String(c.classId).toLowerCase() === "rogue")?.level ?? 1;
            const count = Math.max(1, Math.ceil(rogueLvl / 2));
            return `${count}d6`;
        }
        case "martial_arts_die": {
            const monkLvl = classes.find((c) => String(c.classId).toLowerCase() === "monk")?.level ?? 1;
            const sides = monkLvl >= 17 ? 12 : monkLvl >= 11 ? 10 : monkLvl >= 5 ? 8 : 6;
            return `1d${sides}`;
        }
        case "bardic_die": {
            const bardLvl = classes.find((c) => String(c.classId).toLowerCase() === "bard")?.level ?? 1;
            const sides = bardLvl >= 15 ? 12 : bardLvl >= 10 ? 10 : bardLvl >= 5 ? 8 : 6;
            return `1d${sides}`;
        }
        default:
            return null;
    }
}

export function getCritThreshold(sheet: any): number {
    const classes: any[] = Array.isArray(sheet?.character?.classes) ? sheet.character.classes : [];
    const champion = classes.find(
        (c) =>
            String(c.classId).toLowerCase() === "fighter" &&
            String(c.subclassId || "").toLowerCase().includes("champion")
    );
    if (champion) {
        if (champion.level >= 15) return 18;
        if (champion.level >= 3) return 19;
    }
    return 20;
}

export function hasGreatWeaponFighting(sheet: any): boolean {
    const featureChoices = sheet?.character?.proficiencies?.featureChoices || {};
    if (Object.values(featureChoices).some((v) => v === "fs-gwf")) return true;
    const feats: any[] = Array.isArray(sheet?.character?.feats) ? sheet.character.feats : [];
    return feats.some(
        (f) =>
            String(f.id || "").toLowerCase().includes("great-weapon-fighting") ||
            String(f.id || "").toLowerCase() === "fighting-style-great-weapon"
    );
}

const CUNNING_STRIKE_COSTS: Record<string, { cost: number; minLvl: number }> = {
    "cunning-poison": { cost: 1, minLvl: 5 },
    "cunning-trip": { cost: 1, minLvl: 5 },
    "cunning-withdraw": { cost: 1, minLvl: 5 },
    "devious-daze": { cost: 2, minLvl: 14 },
    "devious-obscure": { cost: 3, minLvl: 14 },
    "devious-knock-out": { cost: 6, minLvl: 14 }
};

export interface ComputePhysicalDiceParams {
    rollType: string;
    targetId: string;
    matchedAction: any | null;
    sheet: any;
    selectedRiderIds: string[];
    useVersatile: boolean;
    slotLevel: number | null;
    smiteSlotLevel: number | null;
    smiteVsUndeadOrFiend: boolean;
    cunningStrikeIds: string[];
    customDiceFormula: string;
    isLiveCrit: boolean;
    addSpellModToDmg: boolean;
    transmutedElement?: string | null;
}

/**
 * Mirrors RollResolver.kt's exact `physicalQueue` consumption order so every
 * dynamic input box in the composer maps 1:1 to the exact die popped by the engine.
 */
export function computeExpectedPhysicalDiceGroups(params: ComputePhysicalDiceParams): PhysicalDiceGroup[] {
    const {
        rollType,
        targetId,
        matchedAction,
        sheet,
        selectedRiderIds,
        useVersatile,
        slotLevel,
        smiteSlotLevel,
        smiteVsUndeadOrFiend,
        cunningStrikeIds,
        customDiceFormula,
        isLiveCrit,
        addSpellModToDmg,
        transmutedElement
    } = params;

    const groups: PhysicalDiceGroup[] = [];
    const char = sheet?.character || {};
    const availableRiders: any[] = Array.isArray(sheet?.availableRiders) ? sheet.availableRiders : [];
    // Preserve sheet.availableRiders catalog order to match RollResolver.kt line 218!
    const selectedRiders = availableRiders.filter((r) => selectedRiderIds.includes(r.id));
    const rollTypeLower = String(rollType || "").toLowerCase();

    // 1. Check / Attack Bonus Riders (RollResolver.kt L297-336 — consumed FIRST!)
    const allowedD20Applies = new Set<string>(
        rollTypeLower === "skill" || rollTypeLower === "ability_check" || rollTypeLower === "initiative"
            ? ["skill", "d20_test"]
            : rollTypeLower === "saving_throw" ||
                rollTypeLower === "concentration_save" ||
                rollTypeLower === "death_save" ||
                rollTypeLower === "companion_save"
              ? ["save", "attack_and_save", "d20_test"]
              : rollTypeLower === "weapon_attack" || rollTypeLower === "companion_attack"
                ? ["attack_roll", "attack_and_save", "d20_test"]
                : rollTypeLower === "spell" || rollTypeLower === "concentration"
                  ? ["attack_roll", "spell_attack_roll", "attack_and_save", "d20_test"]
                  : ["d20_test"]
    );

    for (const rider of selectedRiders) {
        if (allowedD20Applies.has(rider.appliesTo)) {
            const spec = parseDiceSpec(evaluateRiderDiceClient(rider, char));
            if (spec) {
                groups.push({
                    key: `d20-rider:${rider.id}`,
                    label: rider.name || rider.id,
                    category: "check_bonus",
                    count: spec.count,
                    sides: spec.sides,
                    damageType: "bonus",
                    note: "Added to d20 roll"
                });
            }
        }
    }

    // 2. Action-Specific Dice
    if (rollTypeLower === "weapon_attack") {
        const isUnarmed =
            String(targetId).toLowerCase() === "unarmed-strike" ||
            String(matchedAction?.actionCategory || "").toLowerCase() === "unarmed";
        const props: string[] = Array.isArray(matchedAction?.properties)
            ? matchedAction.properties.map((p: string) => String(p).toLowerCase())
            : [];
        const isRangedRange =
            typeof matchedAction?.range === "string" &&
            !matchedAction.range.startsWith("5") &&
            !matchedAction.range.startsWith("10") &&
            !props.includes("thrown");
        const isMeleeAttack = !isRangedRange;
        const isFinesseOrRanged = props.includes("finesse") || !isMeleeAttack;
        const isHeavyWeapon = props.includes("heavy");
        const isPamButt = String(targetId).toLowerCase().includes("pam-butt");

        const rawBaseDice =
            useVersatile && matchedAction?.versatileDamageDice
                ? matchedAction.versatileDamageDice
                : matchedAction?.baseDamageDice || "1d4";
        const baseSpec = parseDiceSpec(rawBaseDice) || { count: 1, sides: 4, flat: 0 };
        const critBase = isLiveCrit && baseSpec.sides > 1;
        const duelingStrip =
            useVersatile && String(matchedAction?.breakdown || "").includes("Dueling (+2)") ? 2 : 0;
        const baseFlat = (matchedAction?.damageBonus ?? 0) - duelingStrip + baseSpec.flat;
        const baseDmgType = matchedAction?.damageType || "physical";

        const isTwoHandedMelee =
            !isUnarmed && isMeleeAttack && (props.includes("two-handed") || useVersatile);
        const applyGwf = hasGreatWeaponFighting(sheet) && isTwoHandedMelee && baseSpec.sides >= 3;

        groups.push({
            key: "base-weapon",
            label: matchedAction?.name || "Weapon Damage",
            category: "damage",
            count: critBase ? baseSpec.count * 2 : baseSpec.count,
            sides: baseSpec.sides,
            flatBonus: baseFlat,
            damageType: baseDmgType,
            isCritDoubled: critBase,
            applyGwfMin3: applyGwf,
            note: applyGwf
                ? "GWF: 1–2 treated as 3"
                : useVersatile && matchedAction?.versatileDamageDice
                  ? "Versatile 2H grip"
                  : undefined
        });

        // Piercer Feat extra crit die
        const feats: any[] = Array.isArray(char.feats) ? char.feats : [];
        const hasPiercer = feats.some((f) => String(f.id || "").toLowerCase() === "piercer");
        if (hasPiercer && isLiveCrit && baseSpec.sides > 1 && baseDmgType.toLowerCase() === "piercing") {
            groups.push({
                key: "auto:piercer-crit",
                label: "Piercer (Extra Crit Die)",
                category: "damage",
                count: 1,
                sides: baseSpec.sides,
                damageType: "piercing"
            });
        }

        // Paladin Lv 11+ Radiant Strikes
        const classes: any[] = Array.isArray(char.classes) ? char.classes : [];
        const paladinLvl = classes.find((c) => String(c.classId).toLowerCase() === "paladin")?.level ?? 0;
        if (paladinLvl >= 11 && isMeleeAttack) {
            groups.push({
                key: "auto:radiant-strikes",
                label: "Radiant Strikes (Paladin Lv 11+)",
                category: "damage",
                count: isLiveCrit ? 2 : 1,
                sides: 8,
                damageType: "radiant",
                isCritDoubled: isLiveCrit
            });
        }

        // Selected Damage Riders (same order & rules as RollResolver.kt L1091-1235)
        const breakdownStr = String(matchedAction?.breakdown || "");
        let appliedBonusActionSmite = false;

        for (const rider of selectedRiders) {
            if (rider.id === "rider-rage" && breakdownStr.includes("Rage (+")) continue;
            if (rider.id === "rider-gwm" && breakdownStr.includes("GWM (+")) continue;

            const riderEligible =
                rider.appliesTo === "damage" ||
                rider.appliesTo === "attack_damage" ||
                rider.appliesTo === "weapon_damage"
                    ? true
                    : rider.appliesTo === "melee_damage"
                      ? isMeleeAttack
                      : rider.appliesTo === "finesse_or_ranged_damage"
                        ? isFinesseOrRanged
                        : rider.appliesTo === "heavy_weapon_damage"
                          ? isHeavyWeapon && !isPamButt
                          : false;

            if (!riderEligible) continue;

            const rIdLower = String(rider.id || "").toLowerCase();
            if (rIdLower === "rider-stunning-strike" || rIdLower === "rider-giant-hill") continue;

            const isDivineSmite = rIdLower === "rider-divine-smite" || rIdLower === "spell-divine-smite";
            const isSmiteOrStrike = isDivineSmite || BONUS_ACTION_SMITE_IDS.has(rIdLower);
            if (isSmiteOrStrike) {
                if (appliedBonusActionSmite) continue;
                appliedBonusActionSmite = true;
            }

            const baseSmiteSlot = rider.consumesSlotLevel ?? 1;
            const effSmiteSlot = isSmiteOrStrike
                ? Math.max(baseSmiteSlot, smiteSlotLevel ?? baseSmiteSlot)
                : baseSmiteSlot;
            const smiteUpcastExtraDice = isSmiteOrStrike ? Math.max(0, effSmiteSlot - baseSmiteSlot) : 0;
            const undeadExtraDice = isDivineSmite && smiteVsUndeadOrFiend ? 1 : 0;

            const rawSpec = parseDiceSpec(evaluateRiderDiceClient(rider, char));
            if (!rawSpec) continue;

            let diceCount = rawSpec.count;
            if (rIdLower === "rider-sneak-attack" && cunningStrikeIds.length > 0) {
                const rogueLvl = classes.find((c) => String(c.classId).toLowerCase() === "rogue")?.level ?? 0;
                if (rogueLvl >= 5) {
                    const maxEffects = rogueLvl >= 11 ? 2 : 1;
                    let traded = 0;
                    let usedEffects = 0;
                    for (const csId of Array.from(new Set(cunningStrikeIds.map((x) => x.toLowerCase())))) {
                        if (usedEffects >= maxEffects) break;
                        const entry = CUNNING_STRIKE_COSTS[csId];
                        if (entry && rogueLvl >= entry.minLvl && traded + entry.cost <= diceCount) {
                            traded += entry.cost;
                            usedEffects++;
                        }
                    }
                    diceCount = Math.max(0, diceCount - traded);
                }
            } else {
                diceCount += smiteUpcastExtraDice + undeadExtraDice;
            }

            if (diceCount <= 0) continue;

            const cleanBaseName = String(rider.name || rider.id).split("(")[0].trim();
            const label =
                isDivineSmite && undeadExtraDice > 0
                    ? `Divine Smite (Lvl ${effSmiteSlot} vs Fiend/Undead)`
                    : isSmiteOrStrike && effSmiteSlot > baseSmiteSlot
                      ? `${cleanBaseName} (Lvl ${effSmiteSlot})`
                      : cleanBaseName;

            groups.push({
                key: `rider:${rider.id}`,
                label,
                category: "damage",
                count: isLiveCrit ? diceCount * 2 : diceCount,
                sides: rawSpec.sides,
                damageType: rider.damageType && rider.damageType !== "weapon" ? rider.damageType : baseDmgType,
                isCritDoubled: isLiveCrit
            });
        }
    } else if (rollTypeLower === "spell" || rollTypeLower === "concentration") {
        const knownSpell = (sheet?.knownSpells || []).find(
            (ks: any) =>
                String(ks.spell?.id || "").toLowerCase() === String(targetId).toLowerCase() ||
                `conc-${String(ks.spell?.id || "").toLowerCase()}` === String(targetId).toLowerCase()
        );
        const spell = knownSpell?.spell;
        const baseLvl = matchedAction?.spellLevel ?? spell?.level ?? 0;
        const effSlot = slotLevel ?? baseLvl;
        const upcastLevels = baseLvl > 0 ? Math.max(0, effSlot - baseLvl) : 0;
        const isSpellAttack = matchedAction?.toHitBonus != null;
        const critSpell = isLiveCrit && isSpellAttack;
        const spellMod = sheet?.spellcastingStats?.[0]?.modifier ?? 0;

        if (String(targetId).toLowerCase() === "false-life") {
            groups.push({
                key: "spell-temp-hp",
                label: `False Life (Lvl ${Math.max(1, effSlot)})`,
                category: "temp_hp",
                count: 2,
                sides: 4,
                flatBonus: 4 + 5 * upcastLevels,
                damageType: "temp_hp"
            });
        } else if (matchedAction?.healingDice) {
            const hSpec = parseDiceSpec(matchedAction.healingDice);
            if (hSpec) {
                let totalCount = hSpec.count;
                const upcastHealSpec = parseDiceSpec(spell?.mechanics?.upcastHealing || spell?.mechanics?.upcastDice);
                if (upcastLevels > 0 && upcastHealSpec && upcastHealSpec.sides === hSpec.sides) {
                    totalCount += upcastHealSpec.count * upcastLevels;
                }
                groups.push({
                    key: "spell-heal",
                    label: matchedAction.name || "Healing",
                    category: "healing",
                    count: totalCount,
                    sides: hSpec.sides,
                    flatBonus: (matchedAction.healingBonus ?? 0) + hSpec.flat,
                    damageType: "healing"
                });
            }
        } else if (matchedAction?.baseDamageDice) {
            const dSpec = parseDiceSpec(matchedAction.baseDamageDice);
            if (dSpec) {
                let totalCount = dSpec.count;
                const upcastSpec = parseDiceSpec(spell?.mechanics?.upcastDice);
                if (upcastLevels > 0 && upcastSpec && upcastSpec.sides === dSpec.sides) {
                    totalCount += upcastSpec.count * upcastLevels;
                }
                const extraMod = addSpellModToDmg && (matchedAction.damageBonus ?? 0) === 0 ? spellMod : 0;
                const effDmgType =
                    selectedRiderIds.includes("mm-transmuted") && transmutedElement
                        ? transmutedElement
                        : matchedAction.damageType || "force";

                groups.push({
                    key: "spell-damage",
                    label: matchedAction.name || "Spell Damage",
                    category: "damage",
                    count: critSpell ? totalCount * 2 : totalCount,
                    sides: dSpec.sides,
                    flatBonus: (matchedAction.damageBonus ?? 0) + extraMod + dSpec.flat,
                    damageType: effDmgType,
                    isCritDoubled: critSpell
                });
            }

            // Spell damage riders
            for (const rider of selectedRiders) {
                const eligible =
                    rider.appliesTo === "damage" ||
                    rider.appliesTo === "spell_damage" ||
                    (rider.appliesTo === "attack_damage" && isSpellAttack);
                if (!eligible) continue;
                const rSpec = parseDiceSpec(evaluateRiderDiceClient(rider, char));
                if (!rSpec) continue;
                groups.push({
                    key: `rider:${rider.id}`,
                    label: String(rider.name || rider.id).split("(")[0].trim(),
                    category: "damage",
                    count: critSpell ? rSpec.count * 2 : rSpec.count,
                    sides: rSpec.sides,
                    damageType: rider.damageType || matchedAction.damageType || "force",
                    isCritDoubled: critSpell
                });
            }
        }
    } else if (rollTypeLower === "feature") {
        if (matchedAction?.baseDamageDice) {
            const spec = parseDiceSpec(matchedAction.baseDamageDice);
            if (spec) {
                groups.push({
                    key: "feature-damage",
                    label: matchedAction.name || "Feature",
                    category: "damage",
                    count: spec.count,
                    sides: spec.sides,
                    flatBonus: (matchedAction.damageBonus ?? 0) + spec.flat,
                    damageType: matchedAction.damageType || "force"
                });
            }
        }
        if (matchedAction?.healingDice) {
            const hSpec = parseDiceSpec(matchedAction.healingDice);
            if (hSpec) {
                groups.push({
                    key: "feature-heal",
                    label: `${matchedAction.name || "Feature"} (Healing)`,
                    category: "healing",
                    count: hSpec.count,
                    sides: hSpec.sides,
                    flatBonus: (matchedAction.healingBonus ?? 0) + hSpec.flat,
                    damageType: "healing"
                });
            }
        }
    } else if (rollTypeLower === "custom_dice") {
        const spec = parseDiceSpec(customDiceFormula);
        if (spec) {
            groups.push({
                key: "custom-dice",
                label: `Custom Roll (${customDiceFormula})`,
                category: "custom",
                count: Math.min(spec.count, 30),
                sides: spec.sides,
                flatBonus: spec.flat
            });
        }
    } else if (rollTypeLower === "hit_die") {
        const classes: any[] = Array.isArray(char.classes) ? char.classes : [];
        const hitDieSides = classes[0]?.hitDie ?? 8;
        const conMod =
            (sheet?.abilityScores || []).find((a: any) => String(a.ability).toLowerCase() === "con")
                ?.modifier ?? 0;
        groups.push({
            key: "hit-die",
            label: "Hit Die Recovery",
            category: "healing",
            count: 1,
            sides: hitDieSides,
            flatBonus: conMod,
            damageType: "healing"
        });
    }

    return groups;
}

export function getDamageTypeBadgeClass(damageType?: string | null): string {
    switch (String(damageType || "").toLowerCase()) {
        case "fire":
            return "bg-orange-500/15 text-orange-700 dark:text-orange-300 border-orange-500/35";
        case "radiant":
            return "bg-amber-500/15 text-amber-800 dark:text-amber-300 border-amber-500/40";
        case "psychic":
            return "bg-fuchsia-500/15 text-fuchsia-700 dark:text-fuchsia-300 border-fuchsia-500/35";
        case "cold":
            return "bg-cyan-500/15 text-cyan-700 dark:text-cyan-300 border-cyan-500/35";
        case "lightning":
            return "bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/35";
        case "thunder":
            return "bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border-indigo-500/35";
        case "necrotic":
            return "bg-emerald-900/20 text-emerald-700 dark:text-emerald-300 border-emerald-600/40";
        case "poison":
            return "bg-lime-500/15 text-lime-800 dark:text-lime-300 border-lime-500/35";
        case "acid":
            return "bg-yellow-500/15 text-yellow-800 dark:text-yellow-300 border-yellow-500/35";
        case "force":
            return "bg-violet-500/15 text-violet-700 dark:text-violet-300 border-violet-500/35";
        case "healing":
            return "bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/35";
        case "temp_hp":
            return "bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/35";
        case "bonus":
            return "bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border-indigo-500/35";
        default:
            return "bg-muted text-muted-foreground border-border";
    }
}
