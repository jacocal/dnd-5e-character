import {
    AbilityKey,
    CreationCatalog,
    WizardDraftState,
    getDefaultSizeForRace,
} from "./creationTypes";

export interface Level1CharacterPreset {
    id: string;
    classId: string;
    title: string;
    roleTag: string;
    tagline: string;
    suggestedName: string;
    raceId: string;
    size?: "Small" | "Medium";
    backgroundId: string;
    alignment: string;
    baseAbilities: Record<AbilityKey, number>;
    primaryBonus: AbilityKey;
    secondaryBonus: AbilityKey;
    humanOriginFeatId?: string;
    humanSkillProficiency?: string;
    classSkills: string[];
    toolProficiencyChoice?: string;
    languages: string[];
    featureChoices?: Record<string, string>;
    masteredWeaponIds?: string[];
    classEquipmentOption: "A" | "B" | "C";
    backgroundEquipmentOption: "A" | "B";
    selectedCantripIds?: string[];
    selectedSpellIds?: string[];
    preparedSpellIds?: string[];
    grantedSpellSelections?: Record<string, string>;
    appearance: string;
    backstory: string;
}

export const LEVEL_1_PRESETS: Level1CharacterPreset[] = [
    {
        id: "preset-barbarian",
        classId: "barbarian",
        title: "Frontline Berserker",
        roleTag: "Tank & Striker",
        tagline: "Goliath Soldier • Greataxe Cleave, Rage & Fire Giant strikes",
        suggestedName: "Krag Stonefury",
        raceId: "goliath-fire",
        backgroundId: "soldier",
        alignment: "Chaotic Good",
        baseAbilities: { str: 15, dex: 13, con: 14, int: 8, wis: 12, cha: 10 },
        primaryBonus: "str",
        secondaryBonus: "con",
        classSkills: ["perception", "survival"],
        toolProficiencyChoice: "gaming-set-dice",
        languages: ["giant", "dwarvish"],
        featureChoices: { "species:goliath:giant-ancestry": "giant-fire" },
        masteredWeaponIds: ["greataxe", "handaxe"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        appearance: "Towering highland warrior with ember-veined tattoos and a notched greataxe.",
        backstory: "A former frontier vanguard who charges headfirst into danger so allies stay standing.",
    },
    {
        id: "preset-bard",
        classId: "bard",
        title: "Charismatic Skald",
        roleTag: "Support & Face",
        tagline: "Halfling Entertainer • Bardic Inspiration, Healing & Control",
        suggestedName: "Pippin Songweaver",
        raceId: "halfling",
        size: "Small",
        backgroundId: "entertainer",
        alignment: "Chaotic Good",
        baseAbilities: { str: 8, dex: 14, con: 13, int: 10, wis: 12, cha: 15 },
        primaryBonus: "cha",
        secondaryBonus: "dex",
        classSkills: ["deception", "persuasion", "perception"],
        toolProficiencyChoice: "musical-instrument-lute",
        languages: ["halfling", "elvish"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["vicious-mockery", "mage-hand"],
        selectedSpellIds: ["healing-word", "dissonant-whispers", "faerie-fire", "tashas-hideous-laughter"],
        preparedSpellIds: ["healing-word", "dissonant-whispers", "faerie-fire", "tashas-hideous-laughter"],
        appearance: "Bright-eyed traveler wearing a feathered cap and a well-loved maple lute.",
        backstory: "Collects legends from every tavern and turns them into magic that bolsters the party.",
    },
    {
        id: "preset-cleric",
        classId: "cleric",
        title: "Shield of Dawn",
        roleTag: "Healer & Tank",
        tagline: "Dwarf Acolyte • Protector Order, Heavy Armor & Bless",
        suggestedName: "Thordak Ironvow",
        raceId: "dwarf",
        backgroundId: "acolyte",
        alignment: "Lawful Good",
        baseAbilities: { str: 13, dex: 8, con: 14, int: 10, wis: 15, cha: 12 },
        primaryBonus: "wis",
        secondaryBonus: "cha",
        classSkills: ["medicine", "persuasion"],
        languages: ["dwarvish", "celestial"],
        featureChoices: { "cleric:divine-order:1": "cleric-protector" },
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["sacred-flame", "guidance", "thaumaturgy"],
        selectedSpellIds: ["cure-wounds", "healing-word", "bless", "guiding-bolt"],
        preparedSpellIds: ["cure-wounds", "healing-word", "bless", "guiding-bolt"],
        appearance: "Braided beard clasped in silver rings, bearing a gleaming sun-etched shield.",
        backstory: "Sworn protector of a mountain temple now walking the roads to mend the wounded.",
    },
    {
        id: "preset-druid",
        classId: "druid",
        title: "Wildlands Warden",
        roleTag: "Controller & Healer",
        tagline: "Wood Elf Guide • Primal Magician, Entangle & Shillelagh",
        suggestedName: "Sylvara Mossbrook",
        raceId: "elf-wood",
        backgroundId: "guide",
        alignment: "Neutral Good",
        baseAbilities: { str: 8, dex: 13, con: 14, int: 12, wis: 15, cha: 10 },
        primaryBonus: "wis",
        secondaryBonus: "con",
        classSkills: ["nature", "perception"],
        languages: ["elvish", "sylvan"],
        featureChoices: { "druid:primal-order:1": "druid-magician" },
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["produce-flame", "guidance", "shillelagh"],
        selectedSpellIds: ["cure-wounds", "entangle", "faerie-fire", "goodberry"],
        preparedSpellIds: ["cure-wounds", "entangle", "faerie-fire", "goodberry"],
        appearance: "Cloaked in woven autumn leaves with a gnarled oak staff blooming with moss.",
        backstory: "Tracks ancient ley lines and guards the balance between wilderness and civilization.",
    },
    {
        id: "preset-fighter",
        classId: "fighter",
        title: "Armored Vanguard",
        roleTag: "All-Round Melee",
        tagline: "Human Soldier • Tough + Savage Attacker, Defense & 3 Masteries",
        suggestedName: "Aldric Vance",
        raceId: "human",
        size: "Medium",
        backgroundId: "soldier",
        alignment: "Lawful Good",
        baseAbilities: { str: 15, dex: 13, con: 14, int: 8, wis: 12, cha: 10 },
        primaryBonus: "str",
        secondaryBonus: "con",
        humanOriginFeatId: "tough",
        humanSkillProficiency: "perception",
        classSkills: ["insight", "survival"],
        toolProficiencyChoice: "gaming-set-dragonchess",
        languages: ["dwarvish", "elvish"],
        featureChoices: { "fighter:fighting-style:1": "fs-defense" },
        masteredWeaponIds: ["greatsword", "flail", "javelin"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        appearance: "Battle-worn chain mail over a crimson tabard, greatsword slung cleanly across the back.",
        backstory: "A disciplined caravan guard who thrives in the thick of melee and keeps watch through the night.",
    },
    {
        id: "preset-monk",
        classId: "monk",
        title: "Wayfarer Striker",
        roleTag: "Mobile Skirmisher",
        tagline: "Orc Sailor • Unarmored Defense, Tavern Brawler & Martial Arts",
        suggestedName: "Kora Swiftfist",
        raceId: "orc",
        backgroundId: "sailor",
        alignment: "Neutral Good",
        baseAbilities: { str: 12, dex: 15, con: 13, int: 8, wis: 14, cha: 10 },
        primaryBonus: "dex",
        secondaryBonus: "wis",
        classSkills: ["athletics", "stealth"],
        languages: ["orc", "giant"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        appearance: "Salt-weathered hand wraps, linen tunic, and an ashwood spear balanced effortlessly.",
        backstory: "Trained aboard storm-tossed ships before taking up a meditative martial discipline.",
    },
    {
        id: "preset-paladin",
        classId: "paladin",
        title: "Oathbound Sentinel",
        roleTag: "Defender & Smite",
        tagline: "Gold Dragonborn Noble • Chain Mail + Shield, Lay on Hands & Breath",
        suggestedName: "Aurelia Sunscale",
        raceId: "dragonborn-gold",
        backgroundId: "noble",
        alignment: "Lawful Good",
        baseAbilities: { str: 15, dex: 10, con: 13, int: 8, wis: 12, cha: 14 },
        primaryBonus: "str",
        secondaryBonus: "cha",
        classSkills: ["athletics", "intimidation"],
        toolProficiencyChoice: "gaming-set-dragonchess",
        languages: ["draconic", "celestial"],
        featureChoices: { "species:dragonborn:ancestry": "dragon-ancestry-fire" },
        masteredWeaponIds: ["longsword", "javelin"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedSpellIds: ["bless", "cure-wounds"],
        preparedSpellIds: ["bless", "cure-wounds"],
        appearance: "Burnished golden scales gleaming beneath polished steel and a sunburst cloak.",
        backstory: "Left her noble house to defend common folk with oath, steel, and dragonfire.",
    },
    {
        id: "preset-ranger",
        classId: "ranger",
        title: "Horizon Tracker",
        roleTag: "Ranged Striker",
        tagline: "High Elf Guide • Longbow + Shortsword, Hunter's Mark & Scouting",
        suggestedName: "Kaelen Windrunner",
        raceId: "elf-high",
        backgroundId: "guide",
        alignment: "Neutral Good",
        baseAbilities: { str: 12, dex: 15, con: 13, int: 10, wis: 14, cha: 8 },
        primaryBonus: "dex",
        secondaryBonus: "wis",
        classSkills: ["athletics", "nature", "perception"],
        languages: ["elvish", "sylvan"],
        masteredWeaponIds: ["longbow", "shortsword"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedSpellIds: ["cure-wounds", "goodberry"],
        preparedSpellIds: ["cure-wounds", "goodberry"],
        appearance: "Forest-green hooded cloak, recurve yew longbow, and twin elven blades.",
        backstory: "An eagle-eyed pathfinder who spots ambushes long before anyone else hears a twig snap.",
    },
    {
        id: "preset-rogue",
        classId: "rogue",
        title: "Shadow Infiltrator",
        roleTag: "Stealth & Burst",
        tagline: "Halfling Criminal • Sneak Attack, Vex/Nick Dual Wield & Alert",
        suggestedName: "Nyx Quickstep",
        raceId: "halfling",
        size: "Small",
        backgroundId: "criminal",
        alignment: "Chaotic Neutral",
        baseAbilities: { str: 8, dex: 15, con: 14, int: 13, wis: 12, cha: 10 },
        primaryBonus: "dex",
        secondaryBonus: "con",
        classSkills: ["acrobatics", "deception", "investigation", "perception"],
        languages: ["halfling", "elvish"],
        masteredWeaponIds: ["shortsword", "dagger"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        appearance: "Charcoal leather coat, silver lockpicks tucked in the sleeve, and an easy smirk.",
        backstory: "Reformed rooftop burglar using sharp instincts and quicker blades to outwit tyrants.",
    },
    {
        id: "preset-sorcerer",
        classId: "sorcerer",
        title: "Arcane Wildfire",
        roleTag: "Blaster Caster",
        tagline: "Infernal Tiefling Charlatan • Innate Sorcery, Sorcerous Burst & Shield",
        suggestedName: "Lyra Emberveil",
        raceId: "tiefling-infernal",
        size: "Medium",
        backgroundId: "charlatan",
        alignment: "Chaotic Good",
        baseAbilities: { str: 8, dex: 13, con: 14, int: 10, wis: 12, cha: 15 },
        primaryBonus: "cha",
        secondaryBonus: "con",
        classSkills: ["arcana", "persuasion"],
        languages: ["infernal", "draconic"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["fire-bolt", "sorcerous-burst", "mage-hand", "prestidigitation"],
        selectedSpellIds: ["shield", "chromatic-orb"],
        preparedSpellIds: ["shield", "chromatic-orb"],
        appearance: "Curved obsidian horns, glowing amber eyes, and sparks dancing across a crystal focus.",
        backstory: "Born with untamed elemental fire in her blood, channeling chaos into dazzling bursts of magic.",
    },
    {
        id: "preset-warlock",
        classId: "warlock",
        title: "Pactborn Occultist",
        roleTag: "Ranged Striker",
        tagline: "Aasimar Merchant • Eldritch Blast + Agonizing Blast & Hex",
        suggestedName: "Morgath Dawnshade",
        raceId: "aasimar-heavenly",
        size: "Medium",
        backgroundId: "merchant",
        alignment: "Neutral",
        baseAbilities: { str: 8, dex: 13, con: 14, int: 10, wis: 12, cha: 15 },
        primaryBonus: "cha",
        secondaryBonus: "con",
        classSkills: ["arcana", "intimidation"],
        languages: ["celestial", "elvish"],
        featureChoices: { "warlock:invocation:1": "inv-agonizing-blast" },
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["eldritch-blast", "mage-hand"],
        selectedSpellIds: ["hex", "armor-of-agathys"],
        preparedSpellIds: ["hex", "armor-of-agathys"],
        appearance: "Star-flecked dark mantle and a floating glass orb humming with otherworldly light.",
        backstory: "Struck a fateful pact at a crossroads bazaar to safeguard an ancient family secret.",
    },
    {
        id: "preset-wizard",
        classId: "wizard",
        title: "Arcane Scholar",
        roleTag: "Utility & Blaster",
        tagline: "Forest Gnome Sage • 6-Spell Grimoire, Find Familiar, Shield & Magic Missile",
        suggestedName: "Bimble Glimmerwick",
        raceId: "gnome-forest",
        size: "Small",
        backgroundId: "sage",
        alignment: "Neutral Good",
        baseAbilities: { str: 8, dex: 13, con: 14, int: 15, wis: 12, cha: 10 },
        primaryBonus: "int",
        secondaryBonus: "con",
        classSkills: ["insight", "investigation"],
        languages: ["gnomish", "elvish"],
        classEquipmentOption: "A",
        backgroundEquipmentOption: "A",
        selectedCantripIds: ["fire-bolt", "mage-hand", "prestidigitation"],
        selectedSpellIds: ["shield", "magic-missile", "mage-armor", "find-familiar", "detect-magic", "sleep"],
        preparedSpellIds: ["shield", "magic-missile", "mage-armor", "sleep"],
        appearance: "Oversized brass spectacles, ink-stained robes, and a leather spellbook bristling with bookmarks.",
        backstory: "Curious academy researcher venturing out to test theories in real dungeons.",
    },
];

/**
 * Converts a Level 1 preset into a safe WizardDraftState verified against the live catalog.
 */
export function buildDraftFromPreset(
    preset: Level1CharacterPreset,
    catalog: CreationCatalog
): WizardDraftState {
    const validRace =
        catalog.races.find((r) => r.id === preset.raceId)?.id ||
        catalog.races.find((r) => r.id.startsWith(preset.raceId.split("-")[0]))?.id ||
        catalog.races[0]?.id ||
        "human";

    const validBg =
        catalog.backgrounds.find((b) => b.id === preset.backgroundId)?.id ||
        catalog.backgrounds[0]?.id ||
        "";

    const validSpellIds = new Set(catalog.spells.map((s) => s.id));
    const validItemIds = new Set(catalog.items.map((i) => i.id));
    const validLangIds = new Set(catalog.languages.map((l) => l.id));
    const validFeatIds = new Set(catalog.feats.map((f) => f.id));

    const safeCantrips = (preset.selectedCantripIds || []).filter((id) => validSpellIds.has(id));
    const safeLeveled = (preset.selectedSpellIds || []).filter((id) => validSpellIds.has(id));
    const safePrepared = (preset.preparedSpellIds || safeLeveled).filter((id) => validSpellIds.has(id));
    const safeMasteries = (preset.masteredWeaponIds || []).filter((id) => validItemIds.has(id));
    const safeLanguages = preset.languages.filter((id) => validLangIds.has(id)).slice(0, 2);
    const safeHumanFeat =
        preset.humanOriginFeatId && validFeatIds.has(preset.humanOriginFeatId)
            ? preset.humanOriginFeatId
            : "";

    return {
        classId: preset.classId,
        level: 1,
        subclassId: "",
        hpMode: "auto",
        manualHp: null,
        asiChoices: {},

        raceId: validRace,
        size: preset.size || getDefaultSizeForRace(validRace),
        backgroundId: validBg,
        humanOriginFeatId: safeHumanFeat,
        humanSkillProficiency: preset.humanSkillProficiency || "",

        abilityMethod: "standard",
        baseAbilities: { ...preset.baseAbilities },
        standardAssignments: { ...preset.baseAbilities },
        rolledValues: [],
        rollAssignments: { str: null, dex: null, con: null, int: null, wis: null, cha: null },
        bonusMode: "2and1",
        primaryBonus: preset.primaryBonus,
        secondaryBonus: preset.secondaryBonus,
        tripleBonus: [],

        classSkills: [...preset.classSkills],
        toolProficiencyChoice: preset.toolProficiencyChoice || "",
        languages: safeLanguages.length > 0 ? safeLanguages : ["elvish", "dwarvish"],
        featureChoices: { ...(preset.featureChoices || {}) },
        masteredWeaponIds: safeMasteries,

        classEquipmentOption: preset.classEquipmentOption,
        backgroundEquipmentOption: preset.backgroundEquipmentOption,
        selectedCantripIds: safeCantrips,
        selectedSpellIds: safeLeveled,
        preparedSpellIds: safePrepared,
        grantedSpellSelections: { ...(preset.grantedSpellSelections || {}) },

        name: preset.suggestedName,
        alignment: preset.alignment,
        imageUrl: null,
        appearance: preset.appearance,
        backstory: preset.backstory,
        notes: "",
    };
}
