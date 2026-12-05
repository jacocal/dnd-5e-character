export type AbilityKey = "str" | "dex" | "con" | "int" | "wis" | "cha";
export type AbilityMethod = "pointbuy" | "standard" | "roll" | "manual";

export const ABILITIES: AbilityKey[] = ["str", "dex", "con", "int", "wis", "cha"];

export const ABILITY_LABELS: Record<AbilityKey, string> = {
    str: "Strength",
    dex: "Dexterity",
    con: "Constitution",
    int: "Intelligence",
    wis: "Wisdom",
    cha: "Charisma",
};

export const ALL_SKILLS = [
    "acrobatics", "animal_handling", "arcana", "athletics", "deception", "history",
    "insight", "intimidation", "investigation", "medicine", "nature", "perception",
    "performance", "persuasion", "religion", "sleight_of_hand", "stealth", "survival",
] as const;

export const ALIGNMENTS = [
    "Lawful Good",
    "Neutral Good",
    "Chaotic Good",
    "Lawful Neutral",
    "Neutral",
    "Chaotic Neutral",
    "Lawful Evil",
    "Neutral Evil",
    "Chaotic Evil",
] as const;

export function formatLabel(key: string): string {
    return key
        .replace(/[_-]+/g, " ")
        .split(" ")
        .filter(Boolean)
        .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
        .join(" ");
}

export function getAbilityMod(score: number): number {
    return Math.floor((score - 10) / 2);
}

export function formatSigned(n: number): string {
    return n >= 0 ? `+${n}` : `${n}`;
}

export function getAsiLevelsForClass(classId: string, level: number): number[] {
    const id = classId.toLowerCase();
    const milestones =
        id === "fighter"
            ? [4, 6, 8, 12, 14, 16, 19]
            : id === "rogue"
                ? [4, 8, 10, 12, 16, 19]
                : [4, 8, 12, 16, 19];
    return milestones.filter((m) => m <= level);
}

export function getWizardSpellbookLimit(level: number): number {
    return 6 + Math.max(0, level - 1) * 2;
}

export function supportsSizeChoiceForRace(raceId: string): boolean {
    const r = raceId.toLowerCase();
    return r.startsWith("human") || r.startsWith("aasimar") || r.startsWith("tiefling");
}

export function getDefaultSizeForRace(raceId: string): "Small" | "Medium" {
    const r = raceId.toLowerCase();
    return r.startsWith("halfling") || r.startsWith("gnome") ? "Small" : "Medium";
}

export interface CreationClassOption {
    id: string;
    name: string;
    hitDie: number;
    savingThrows: string[];
    spellcastingAbility: string | null;
    spellcastingType: string;
    spellPrepMode: string;
    proficiencies: { armor?: string[]; weapons?: string[]; tools?: string[] } | null;
    skillOptions: { choose: number; from: string[] } | null;
    startingEquipmentOptions: {
        A: { items: string[]; gp: number };
        B: { items: string[]; gp: number };
        C?: { items: string[]; gp: number };
    } | null;
}

export interface CreationSubclassOption {
    id: string;
    classId: string;
    name: string;
    description: string;
    spellcastingType: string | null;
    grantedSpells: Record<string, string[]> | null;
}

export interface CreationRaceOption {
    id: string;
    name: string;
    description: string;
    traitOptions: string[] | null;
    modifiers: { type: string; target: string; value?: number | string | boolean }[] | null;
}

export interface CreationTraitOption {
    id: string;
    name: string;
    description: string;
    race: string | null;
}

export interface CreationBackgroundOption {
    id: string;
    name: string;
    description: string;
    abilityOptions: string[] | null;
    modifiers: { type: string; target: string; value: boolean | number | string }[] | null;
    originFeatId: string | null;
    originFeatClass: string | null;
    toolProficiencies: {
        fixed?: string[];
        choice?: { count: number; category: string };
    } | null;
    startingEquipmentOptions: {
        A: { items: string[]; gp: number };
        B: { items: string[]; gp: number };
    } | null;
}

export interface CreationFeatOption {
    id: string;
    name: string;
    description: string;
    category: string;
    repeatable: boolean;
    prerequisites: string | null;
}

export interface CreationSpellOption {
    id: string;
    name: string;
    level: number;
    school: string;
    castingTime: string;
    range: string;
    isRitual: boolean;
    isConcentration: boolean;
    description: string;
    classes: string[];
}

export interface CreationItemOption {
    id: string;
    name: string;
    type: string;
    category: string;
    damageDice: string | null;
    weaponMastery: string | null;
    properties: string[] | null;
    armorClass: number | null;
    tags: string[];
}

export interface CreationLanguageOption {
    id: string;
    name: string;
    type: string;
}

export interface CreationCatalog {
    classes: CreationClassOption[];
    subclasses: CreationSubclassOption[];
    races: CreationRaceOption[];
    traits: CreationTraitOption[];
    backgrounds: CreationBackgroundOption[];
    feats: CreationFeatOption[];
    spells: CreationSpellOption[];
    items: CreationItemOption[];
    languages: CreationLanguageOption[];
}

export interface AsiChoiceEntry {
    mode: "asi" | "feat";
    ability1?: AbilityKey;
    ability2?: AbilityKey;
    featId?: string;
}

export interface WizardDraftState {
    // Step 1: Class & Level
    classId: string;
    level: number;
    subclassId: string;
    hpMode: "auto" | "manual";
    manualHp: number | null;
    asiChoices: Record<number, AsiChoiceEntry>;

    // Step 2: Species & Background
    raceId: string;
    size: "Small" | "Medium";
    backgroundId: string;
    humanOriginFeatId: string;
    humanSkillProficiency: string;

    // Step 3: Ability Scores
    abilityMethod: AbilityMethod;
    baseAbilities: Record<AbilityKey, number>;
    standardAssignments: Record<AbilityKey, number | null>;
    rolledValues: number[];
    rollAssignments: Record<AbilityKey, number | null>;
    bonusMode: "2and1" | "triple1";
    primaryBonus: AbilityKey | null;
    secondaryBonus: AbilityKey | null;
    tripleBonus: AbilityKey[];

    // Step 4: Proficiencies, Features & Languages
    classSkills: string[];
    toolProficiencyChoice: string;
    languages: string[];
    featureChoices: Record<string, string>;
    masteredWeaponIds: string[];

    // Step 5: Spells & Equipment
    classEquipmentOption: "A" | "B" | "C";
    backgroundEquipmentOption: "A" | "B";
    selectedCantripIds: string[];
    selectedSpellIds: string[];
    preparedSpellIds: string[];
    grantedSpellSelections: Record<string, string>;

    // Step 6: Identity & Review
    name: string;
    alignment: string;
    imageUrl: string | null;
    appearance: string;
    backstory: string;
    notes: string;
}

export interface PreviewFeatureChoiceSlot {
    slotId: string;
    category: string;
    sourceName: string;
    unlockLevel: number;
    selectedOptionId?: string | null;
    options: {
        id: string;
        name: string;
        description: string;
        effectSummary: string;
    }[];
}

export interface PreviewSpellGrantSlot {
    slotId: string;
    sourceType: string;
    sourceId: string;
    sourceName: string;
    spellClassFilter: string;
    spellLevel: number;
    grantsFreeCastPerLongRest: boolean;
    selectedSpellId?: string | null;
    isChoice: boolean;
}

export interface PreviewResolvedSheet {
    character: {
        id: number;
        name: string;
        level: number;
        size: string;
        hpCurrent: number;
        hpMax: number;
        gp: number;
        inspiration: boolean;
    };
    abilityScores: {
        ability: string;
        baseValue: number;
        effectiveValue: number;
        modifier: number;
    }[];
    savingThrows: {
        ability: string;
        total: number;
        isProficient: boolean;
    }[];
    combatStats: {
        armorClass: number;
        armorClassSource: string;
        armorClassBreakdown: string;
        initiative: number;
        speed: number;
        proficiencyBonus: number;
        passivePerception: number;
        darkvisionFt: number;
    };
    spellcastingStats: {
        classId: string;
        ability: string;
        saveDC: number;
        attackBonus: number;
    }[];
    spellSlots: {
        casterLevel: number;
        slots: number[];
        pactSlots: number;
        pactSlotLevel: number;
    };
    maxCantrips: number;
    maxPreparedSpells: number;
    spellPrepMode: string;
    availableClassSpells: CreationSpellOption[];
    spellGrantSlots: PreviewSpellGrantSlot[];
    featureChoiceSlots: PreviewFeatureChoiceSlot[];
    weaponMasteryLimit: number;
    masteredWeaponIds: string[];
    actions: {
        id: string;
        name: string;
        actionCategory: string;
        toHitBonus?: number | null;
        baseDamageDice?: string | null;
        damageBonus: number;
        damageType?: string | null;
    }[];
    resolvedProficiencies?: {
        armor: string[];
        weapons: string[];
        tools: string[];
    };
}

export interface ValidationIssue {
    step: number;
    severity: "error" | "warning";
    message: string;
}

export const RECOMMENDED_SPELLS_BY_CLASS: Record<string, { cantrips: string[]; leveled: string[] }> = {
    wizard: {
        cantrips: ["fire-bolt", "mage-hand", "prestidigitation", "ray-of-frost", "minor-illusion"],
        leveled: ["shield", "magic-missile", "mage-armor", "find-familiar", "detect-magic", "sleep", "misty-step", "web", "fireball", "counterspell", "polymorph", "wall-of-force"],
    },
    sorcerer: {
        cantrips: ["fire-bolt", "sorcerous-burst", "mage-hand", "prestidigitation", "mind-sliver"],
        leveled: ["shield", "magic-missile", "chromatic-orb", "mage-armor", "misty-step", "web", "fireball", "counterspell", "haste", "polymorph"],
    },
    warlock: {
        cantrips: ["eldritch-blast", "mage-hand", "minor-illusion", "prestidigitation"],
        leveled: ["hex", "armor-of-agathys", "hellish-rebuke", "misty-step", "hold-person", "hunger-of-hadar", "counterspell", "hypnotic-pattern", "dimension-door"],
    },
    cleric: {
        cantrips: ["sacred-flame", "guidance", "thaumaturgy", "toll-the-dead", "spare-the-dying"],
        leveled: ["cure-wounds", "healing-word", "bless", "guiding-bolt", "shield-of-faith", "spiritual-weapon", "aid", "spirit-guardians", "revivify", "banishment"],
    },
    druid: {
        cantrips: ["produce-flame", "guidance", "shillelagh", "starry-wisp", "thorn-whip"],
        leveled: ["cure-wounds", "healing-word", "entangle", "faerie-fire", "goodberry", "pass-without-trace", "moonbeam", "conjure-animals", "call-lightning", "polymorph"],
    },
    bard: {
        cantrips: ["vicious-mockery", "mage-hand", "minor-illusion", "prestidigitation"],
        leveled: ["healing-word", "dissonant-whispers", "faerie-fire", "tashas-hideous-laughter", "invisibility", "shatter", "hypnotic-pattern", "dispel-magic", "polymorph"],
    },
    paladin: {
        cantrips: [],
        leveled: ["bless", "cure-wounds", "shield-of-faith", "wrathful-smite", "aid", "lesser-restoration", "revivify", "aura-of-vitality"],
    },
    ranger: {
        cantrips: [],
        leveled: ["cure-wounds", "goodberry", "entangle", "zephyr-strike", "pass-without-trace", "spike-growth", "conjure-animals", "revivify"],
    },
    fighter: {
        cantrips: ["fire-bolt", "booming-blade", "mage-hand"],
        leveled: ["shield", "absorb-elements", "magic-missile", "misty-step", "blur", "haste", "counterspell"],
    },
    rogue: {
        cantrips: ["mage-hand", "minor-illusion", "booming-blade", "prestidigitation"],
        leveled: ["find-familiar", "disguise-self", "silvery-barbs", "sleep", "invisibility", "mirror-image", "hypnotic-pattern"],
    },
};
