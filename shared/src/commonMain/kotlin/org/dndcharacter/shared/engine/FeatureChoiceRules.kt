package org.dndcharacter.shared.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal object FeatureChoiceRules {
    private val FIGHTING_STYLE_OPTIONS = arrayOf(
        FeatureChoiceOption("fs-defense", "Defense", "While wearing Light, Medium, or Heavy armor, you gain a +1 bonus to Armor Class.", "+1 AC while wearing armor"),
        FeatureChoiceOption("fs-dueling", "Dueling", "When wielding a melee weapon in one hand and no other weapons, gain a +2 bonus to damage rolls with that weapon.", "+2 Damage with 1H melee weapon"),
        FeatureChoiceOption("fs-archery", "Archery", "You gain a +2 bonus to attack rolls you make with Ranged weapons.", "+2 To-Hit with Ranged weapons"),
        FeatureChoiceOption("fs-gwf", "Great Weapon Fighting", "When you roll a 1 or 2 on a damage die for a Two-Handed or Versatile (2H) melee weapon, treat the die as a 3.", "Min 3 on 2H melee damage dice"),
        FeatureChoiceOption("fs-twf", "Two-Weapon Fighting", "Add your ability modifier to the damage of your extra Light weapon attack.", "+Ability Mod on off-hand Light attack"),
        FeatureChoiceOption("fs-thrown", "Thrown Weapon Fighting", "Whenever you hit with a Ranged attack using a Thrown weapon, gain a +2 bonus to the damage roll.", "+2 Damage with Thrown weapons"),
        FeatureChoiceOption("fs-unarmed", "Unarmed Fighting", "Unarmed Strikes deal 1d6 + STR (1d8 + STR if no weapons or shield equipped) Bludgeoning damage.", "1d6 / 1d8 Unarmed Strike die"),
        FeatureChoiceOption("fs-interception", "Interception", "Reaction: Reduce damage dealt to an adjacent ally by 1d10 + Proficiency Bonus while wielding a shield or weapon.", "Reaction: -1d10-PB ally damage"),
        FeatureChoiceOption("fs-protection", "Protection", "Reaction: Impose Disadvantage on attack rolls against an adjacent ally while wielding a shield.", "Reaction: Disadvantage vs ally"),
        FeatureChoiceOption("fs-blind-fighting", "Blind Fighting", "You have Blindsight with a range of 10 feet.", "10 ft. Blindsight")
    )

    private val PALADIN_FIGHTING_STYLE_OPTIONS = FIGHTING_STYLE_OPTIONS + arrayOf(
        FeatureChoiceOption(
            "fs-blessed-warrior",
            "Blessed Warrior",
            "Learn two Cleric cantrips of your choice (using Charisma as your spellcasting ability); swappable on Paladin level-up.",
            "+2 Cleric Cantrips (CHA)"
        )
    )

    private val RANGER_FIGHTING_STYLE_OPTIONS = FIGHTING_STYLE_OPTIONS + arrayOf(
        FeatureChoiceOption(
            "fs-druidic-warrior",
            "Druidic Warrior",
            "Learn two Druid cantrips of your choice (using Wisdom as your spellcasting ability); swappable on Ranger level-up.",
            "+2 Druid Cantrips (WIS)"
        )
    )

    internal val ARTISAN_TOOL_OPTIONS = arrayOf(
        FeatureChoiceOption("tool-art-alchemist", "Alchemist's Supplies", "Gain proficiency with Alchemist's Supplies.", "Tool: Alchemist's Supplies"),
        FeatureChoiceOption("tool-art-brewer", "Brewer's Supplies", "Gain proficiency with Brewer's Supplies.", "Tool: Brewer's Supplies"),
        FeatureChoiceOption("tool-art-calligrapher", "Calligrapher's Supplies", "Gain proficiency with Calligrapher's Supplies.", "Tool: Calligrapher's Supplies"),
        FeatureChoiceOption("tool-art-carpenter", "Carpenter's Tools", "Gain proficiency with Carpenter's Tools.", "Tool: Carpenter's Tools"),
        FeatureChoiceOption("tool-art-cartographer", "Cartographer's Tools", "Gain proficiency with Cartographer's Tools.", "Tool: Cartographer's Tools"),
        FeatureChoiceOption("tool-art-cobbler", "Cobbler's Tools", "Gain proficiency with Cobbler's Tools.", "Tool: Cobbler's Tools"),
        FeatureChoiceOption("tool-art-cook", "Cook's Utensils", "Gain proficiency with Cook's Utensils.", "Tool: Cook's Utensils"),
        FeatureChoiceOption("tool-art-glassblower", "Glassblower's Tools", "Gain proficiency with Glassblower's Tools.", "Tool: Glassblower's Tools"),
        FeatureChoiceOption("tool-art-jeweler", "Jeweler's Tools", "Gain proficiency with Jeweler's Tools.", "Tool: Jeweler's Tools"),
        FeatureChoiceOption("tool-art-leatherworker", "Leatherworker's Tools", "Gain proficiency with Leatherworker's Tools.", "Tool: Leatherworker's Tools"),
        FeatureChoiceOption("tool-art-mason", "Mason's Tools", "Gain proficiency with Mason's Tools.", "Tool: Mason's Tools"),
        FeatureChoiceOption("tool-art-painter", "Painter's Supplies", "Gain proficiency with Painter's Supplies.", "Tool: Painter's Supplies"),
        FeatureChoiceOption("tool-art-potter", "Potter's Tools", "Gain proficiency with Potter's Tools.", "Tool: Potter's Tools"),
        FeatureChoiceOption("tool-art-smith", "Smith's Tools", "Gain proficiency with Smith's Tools.", "Tool: Smith's Tools"),
        FeatureChoiceOption("tool-art-tinker", "Tinker's Tools", "Gain proficiency with Tinker's Tools.", "Tool: Tinker's Tools"),
        FeatureChoiceOption("tool-art-weaver", "Weaver's Tools", "Gain proficiency with Weaver's Tools.", "Tool: Weaver's Tools"),
        FeatureChoiceOption("tool-art-woodcarver", "Woodcarver's Tools", "Gain proficiency with Woodcarver's Tools.", "Tool: Woodcarver's Tools")
    )

    internal val INSTRUMENT_TOOL_OPTIONS = arrayOf(
        FeatureChoiceOption("tool-inst-bagpipes", "Bagpipes", "Musical Instrument proficiency (Musician).", "Instrument: Bagpipes"),
        FeatureChoiceOption("tool-inst-drum", "Drum", "Musical Instrument proficiency (Musician).", "Instrument: Drum"),
        FeatureChoiceOption("tool-inst-dulcimer", "Dulcimer", "Musical Instrument proficiency (Musician).", "Instrument: Dulcimer"),
        FeatureChoiceOption("tool-inst-flute", "Flute", "Musical Instrument proficiency (Musician).", "Instrument: Flute"),
        FeatureChoiceOption("tool-inst-horn", "Horn", "Musical Instrument proficiency (Musician).", "Instrument: Horn"),
        FeatureChoiceOption("tool-inst-lute", "Lute", "Musical Instrument proficiency (Musician).", "Instrument: Lute"),
        FeatureChoiceOption("tool-inst-lyre", "Lyre", "Musical Instrument proficiency (Musician).", "Instrument: Lyre"),
        FeatureChoiceOption("tool-inst-pan-flute", "Pan Flute", "Musical Instrument proficiency (Musician).", "Instrument: Pan Flute"),
        FeatureChoiceOption("tool-inst-shawm", "Shawm", "Musical Instrument proficiency (Musician).", "Instrument: Shawm"),
        FeatureChoiceOption("tool-inst-viol", "Viol", "Musical Instrument proficiency (Musician).", "Instrument: Viol")
    )

    internal val TOOL_CHOICE_NAME_MAP: Map<String, String> =
        (ARTISAN_TOOL_OPTIONS + INSTRUMENT_TOOL_OPTIONS).associate { it.id to it.name }

    private val ELDRITCH_INVOCATION_OPTIONS = arrayOf(
        FeatureChoiceOption("inv-agonizing-blast", "Agonizing Blast", "Add your Charisma modifier to the damage rolls of your Warlock damaging cantrips.", "+CHA Mod to Warlock Cantrip Damage"),
        FeatureChoiceOption("inv-pact-of-the-blade", "Pact of the Blade", "Conjure or bond a melee Pact weapon and use your Charisma modifier for its attack and damage rolls.", "Use CHA for melee weapon Hit & Dmg"),
        FeatureChoiceOption("inv-devils-sight", "Devil's Sight", "You can see normally in Dim Light and Darkness—both magical and nonmagical—within 120 feet.", "120 ft. Magical & Normal Darkvision"),
        FeatureChoiceOption("inv-armor-of-shadows", "Armor of Shadows", "Cast Mage Armor on yourself at will without expending a spell slot (AC 13 + DEX while Unarmored).", "+3 Unarmored AC (Mage Armor at will)"),
        FeatureChoiceOption("inv-fiendish-vigor", "Fiendish Vigor", "Cast False Life on yourself at will for maximum roll (12 Temporary HP).", "At-will 12 Temp HP"),
        FeatureChoiceOption("inv-repelling-blast", "Repelling Blast", "When you hit a Large or smaller creature with a Warlock attack cantrip, push it up to 10 ft. straight away.", "Push 10 ft. on Cantrip Hit"),
        FeatureChoiceOption("inv-eldritch-spear", "Eldritch Spear", "Increases the range of your Warlock damaging cantrips by +(30 × Warlock Level) feet.", "+30×Lvl ft. Cantrip Range"),
        FeatureChoiceOption("inv-pact-of-the-chain", "Pact of the Chain", "Learn Find Familiar (Magic Action) and summon special 2024 forms (Imp, Sphinx of Wonder, Pseudodragon, Quasit, Skeleton, Slaad Tadpole, Sprite, Venomous Snake) that can attack.", "Unlocks 8 Chain Familiar Forms"),
        FeatureChoiceOption("inv-pact-of-the-tome", "Pact of the Tome", "Conjure a Book of Shadows granting 3 cantrips and 2 Level 1 ritual spells from any class list.", "Book of Shadows Cantrips & Rituals"),
        FeatureChoiceOption("inv-eldritch-mind", "Eldritch Mind", "You have Advantage on Constitution saving throws that you make to maintain Concentration.", "Advantage on Concentration Saves"),
        FeatureChoiceOption("inv-lessons-first-ones", "Lessons of the First Ones (Lv 2+)", "You gain an Origin feat of your choice (Repeatable).", "+1 Origin Feat"),
        FeatureChoiceOption("inv-mask-of-many-faces", "Mask of Many Faces (Lv 2+)", "You can cast Disguise Self without expending a spell slot.", "At-will Disguise Self"),
        FeatureChoiceOption("inv-misty-visions", "Misty Visions (Lv 2+)", "You can cast Silent Image without expending a spell slot.", "At-will Silent Image"),
        FeatureChoiceOption("inv-thirsting-blade", "Thirsting Blade (Lv 5+)", "You gain Extra Attack with your Pact weapon (attack twice instead of once).", "Extra Attack (2 attacks)"),
        FeatureChoiceOption("inv-eldritch-smite", "Eldritch Smite (Lv 5+)", "Once per turn on a Pact weapon hit, expend a Pact Magic slot to deal +1d8 + 1d8/slot Force damage and knock Huge or smaller target Prone.", "+Force Smite & Prone"),
        FeatureChoiceOption("inv-lifedrinker", "Lifedrinker (Lv 9+)", "Once per turn when you hit with your Pact weapon, deal extra +1d6 Necrotic, Psychic, or Radiant damage.", "+1d6 Pact Weapon Damage Rider"),
        FeatureChoiceOption("inv-devouring-blade", "Devouring Blade (Lv 12+)", "The Extra Attack of your Thirsting Blade invocation confers two extra attacks rather than one (3 total).", "Extra Attack (3 attacks)")
    )

    private val METAMAGIC_OPTIONS = arrayOf(
        FeatureChoiceOption("mm-empowered", "Empowered Spell (1 SP)", "Reroll up to your CHA modifier of spell damage dice and must use the new rolls.", "Reroll lowest spell damage dice"),
        FeatureChoiceOption("mm-quickened", "Quickened Spell (2 SP)", "Change a 1 Action spell's casting time to 1 Bonus Action.", "Cast 1 Action spell as Bonus Action"),
        FeatureChoiceOption("mm-twinned", "Twinned Spell (1 SP)", "Spend 1 Sorcery Point to upcast a spell by 1 level to target an additional creature.", "Target +1 creature for 1 SP"),
        FeatureChoiceOption("mm-heightened", "Heightened Spell (2 SP)", "One target of your spell has Disadvantage on saving throws against the spell.", "Target has Disadvantage on Save"),
        FeatureChoiceOption("mm-seeking", "Seeking Spell (1 SP)", "If you miss with a spell attack roll, spend 1 SP to reroll the d20.", "Advantage / Reroll on Spell Attack"),
        FeatureChoiceOption("mm-subtle", "Subtle Spell (1 SP)", "Cast a spell without Verbal, Somatic, or Material components.", "No V/S/M components required"),
        FeatureChoiceOption("mm-careful", "Careful Spell (1 SP)", "Up to CHA modifier creatures automatically succeed on their save against your spell and take 0 damage.", "Protect allies from AoE spell"),
        FeatureChoiceOption("mm-transmuted", "Transmuted Spell (1 SP)", "Change an elemental spell's damage type to Acid, Cold, Fire, Lightning, Poison, or Thunder.", "Change Elemental Damage Type"),
        FeatureChoiceOption("mm-distant", "Distant Spell (1 SP)", "Double a spell's range (or change Touch range to 30 ft.).", "2× Spell Range"),
        FeatureChoiceOption("mm-extended", "Extended Spell (1 SP)", "Double a spell's duration and gain Advantage on Concentration saves to maintain it.", "2× Duration + Adv on Conc. Saves")
    )

    private val MANEUVER_OPTIONS = arrayOf(
        FeatureChoiceOption("man-precision", "Precision Attack", "Expend 1 Superiority Die and add it (+1d8/1d10/1d12) to a weapon attack roll.", "+Superiority Die to Attack Roll"),
        FeatureChoiceOption("man-trip", "Trip Attack", "Add Superiority Die to weapon damage and force Large or smaller target to pass a STR Save or fall Prone.", "+Superiority Die Dmg + Prone"),
        FeatureChoiceOption("man-menacing", "Menacing Attack", "Add Superiority Die to weapon damage and force target to pass a WIS Save or become Frightened.", "+Superiority Die Dmg + Frightened"),
        FeatureChoiceOption("man-pushing", "Pushing Attack", "Add Superiority Die to weapon damage and push Large or smaller target up to 15 ft. away on STR Save fail.", "+Superiority Die Dmg + Push 15 ft."),
        FeatureChoiceOption("man-riposte", "Riposte", "When a creature misses you with a melee attack, use Reaction to attack and add Superiority Die to damage.", "Reaction Attack + Superiority Die Dmg"),
        FeatureChoiceOption("man-feinting", "Feinting Attack", "Bonus Action: Gain Advantage on your next attack roll against adjacent target and add Superiority Die to damage.", "Advantage + Superiority Die Dmg"),
        FeatureChoiceOption("man-disarming", "Disarming Attack", "Add Superiority Die to weapon damage and force target to pass a STR Save or drop one held item.", "+Superiority Die Dmg + Disarm"),
        FeatureChoiceOption("man-goading", "Goading Attack", "Add Superiority Die to weapon damage; target has Disadvantage on attacks against others on WIS Save fail.", "+Superiority Die Dmg + Taunt"),
        FeatureChoiceOption("man-ambush", "Ambush", "Add Superiority Die to a Stealth check or Initiative roll.", "+Superiority Die to Stealth/Init"),
        FeatureChoiceOption("man-bait-and-switch", "Bait and Switch", "Swap places with a willing ally within 5 ft. and add Superiority Die to your or their AC until next turn.", "Swap + Superiority Die AC"),
        FeatureChoiceOption("man-commanders-strike", "Commander's Strike", "Forego one attack to let an ally make a Reaction weapon attack adding your Superiority Die to damage.", "Ally Reaction Attack + Die"),
        FeatureChoiceOption("man-evasive-footwork", "Evasive Footwork", "Bonus Action: Roll Superiority Die and add to AC until the start of your next turn.", "Bonus Action +Die to AC"),
        FeatureChoiceOption("man-lunging-attack", "Lunging Attack", "Bonus Action Dash + add Superiority Die to melee weapon damage if you move 5+ ft.", "BA Dash + Superiority Die Dmg"),
        FeatureChoiceOption("man-parry", "Parry", "Reaction: Reduce melee damage taken by Superiority Die + DEX modifier.", "Reaction Damage Reduction"),
        FeatureChoiceOption("man-sweeping-attack", "Sweeping Attack", "On a melee hit, deal Superiority Die damage to a second creature within 5 ft.", "Cleave Superiority Die Dmg"),
        FeatureChoiceOption("man-tactical-assessment", "Tactical Assessment", "Add Superiority Die to an Investigation, History, or Insight check.", "+Superiority Die to Knowledge Check"),
        FeatureChoiceOption("man-commanding-presence", "Commanding Presence", "Add Superiority Die to an Intimidation, Performance, or Persuasion check.", "+Superiority Die to Social Check"),
        FeatureChoiceOption("man-distracting-strike", "Distracting Strike", "Add Superiority Die to damage; the next attack roll against the target by an ally has Advantage.", "+Superiority Die Dmg + Ally Adv"),
        FeatureChoiceOption("man-maneuvering-attack", "Maneuvering Attack", "Add Superiority Die to damage and let an ally move half their Speed as a Reaction without Opportunity Attacks.", "+Superiority Die Dmg + Ally Move"),
        FeatureChoiceOption("man-rally", "Rally", "Bonus Action: Bolster an ally within 30 ft. with Temporary HP equal to Superiority Die + half your Fighter level.", "BA Ally Temp HP (Die + ½ Lv)")
    )

    fun buildFeatureChoiceSlots(char: Character): Array<FeatureChoiceSlot> {
        val slots = mutableListOf<FeatureChoiceSlot>()
        val selectedMap = char.proficiencies?.featureChoices ?: emptyMap()

        fun addSlot(slotId: String, category: String, sourceClass: String, unlockLevel: Int, options: Array<FeatureChoiceOption>, defaultOptionId: String? = null) {
            val chosenId = selectedMap[slotId] ?: defaultOptionId
            val opt = options.find { it.id == chosenId }
            slots.add(
                FeatureChoiceSlot(
                    slotId = slotId,
                    category = category,
                    sourceClass = sourceClass,
                    unlockLevel = unlockLevel,
                    selectedOptionId = opt?.id,
                    selectedOptionName = opt?.name,
                    selectedOptionSummary = opt?.effectSummary,
                    options = options
                )
            )
        }

        val allSkillProfOptions = SKILLS_META.map { (name, key, ab) ->
            FeatureChoiceOption("feat-skill-prof:$key", name, "Gain proficiency in $name (${ab.uppercase()}).", "$name Proficiency")
        }.toTypedArray()
        val allSkillExpOptions = SKILLS_META.map { (name, key, ab) ->
            FeatureChoiceOption("feat-skill-exp:$key", name, "Gain Expertise (2× PB) in $name (${ab.uppercase()}).", "$name Expertise")
        }.toTypedArray()

        char.classes?.forEach { cls ->
            val lvl = cls.level
            when (cls.classId.lowercase()) {
                "barbarian" -> {
                    if (lvl >= 3) {
                        val barbSkillKeys = setOf("animal_handling", "athletics", "intimidation", "nature", "perception", "survival")
                        val barbSkillOptions = SKILLS_META
                            .filter { it.second in barbSkillKeys }
                            .map { (name, key, ab) ->
                                FeatureChoiceOption(
                                    "feat-skill-prof:$key",
                                    name,
                                    "Primal Knowledge: Gain proficiency in $name (${ab.uppercase()}). While Raging, you can use STR for Acrobatics, Intimidation, Perception, Stealth, and Survival.",
                                    "$name Proficiency"
                                )
                            }.toTypedArray()
                        addSlot("class:barbarian:primal-knowledge:3", "Primal Knowledge — Bonus Skill", "Barbarian", 3, barbSkillOptions)
                    }
                }
                "fighter" -> {
                    addSlot("fighter:fighting-style:1", "Fighting Style", "Fighter", 1, FIGHTING_STYLE_OPTIONS, "fs-defense")
                    // 2024 PHB: Champion Fighter Additional Fighting Style unlocks at Level 7
                    if (cls.subclassId?.contains("champion", ignoreCase = true) == true && lvl >= 7) {
                        addSlot("fighter:fighting-style:2", "Additional Fighting Style (Champion)", "Fighter (Champion)", 7, FIGHTING_STYLE_OPTIONS)
                    }
                    if (cls.subclassId?.contains("battle", ignoreCase = true) == true && lvl >= 3) {
                        val manCount = if (lvl >= 15) 9 else if (lvl >= 10) 7 else if (lvl >= 7) 5 else 3
                        val defaults = listOf("man-precision", "man-trip", "man-menacing", "man-riposte", "man-pushing")
                        for (i in 1..manCount) {
                            val unlock = if (i <= 3) 3 else if (i <= 5) 7 else if (i <= 7) 10 else 15
                            addSlot("fighter:maneuver:$i", "Battle Master Maneuver #$i", "Fighter (Battle Master)", unlock, MANEUVER_OPTIONS, defaults.getOrNull(i - 1))
                        }
                        // 2024 PHB Battle Master Lv 3 Student of War: 1 Artisan's Tool + 1 Fighter skill proficiency
                        addSlot("subclass:fighter-battlemaster:student-tool:3", "Student of War — Artisan's Tool", "Fighter (Battle Master)", 3, ARTISAN_TOOL_OPTIONS)
                        val fighterSkillKeys = setOf("acrobatics", "animal_handling", "athletics", "history", "insight", "intimidation", "persuasion", "perception", "survival")
                        val fighterSkillOptions = SKILLS_META
                            .filter { it.second in fighterSkillKeys }
                            .map { (name, key, ab) ->
                                FeatureChoiceOption("feat-skill-prof:$key", name, "Student of War: Gain proficiency in $name (${ab.uppercase()}).", "$name Proficiency")
                            }.toTypedArray()
                        addSlot("subclass:fighter-battlemaster:student-skill:3", "Student of War — Bonus Skill", "Fighter (Battle Master)", 3, fighterSkillOptions)
                    }
                }
                "paladin" -> {
                    if (lvl >= 2) {
                        addSlot("paladin:fighting-style:1", "Fighting Style", "Paladin", 2, PALADIN_FIGHTING_STYLE_OPTIONS, "fs-defense")
                    }
                }
                "ranger" -> {
                    if (lvl >= 2) {
                        addSlot("ranger:fighting-style:1", "Fighting Style", "Ranger", 2, RANGER_FIGHTING_STYLE_OPTIONS, "fs-archery")
                        addSlot("class:ranger:expertise:1", "Deft Explorer — Expertise #1", "Ranger", 2, allSkillExpOptions)
                    }
                    if (lvl >= 9) {
                        addSlot("class:ranger:expertise:2", "Expertise — Skill #2", "Ranger", 9, allSkillExpOptions)
                        addSlot("class:ranger:expertise:3", "Expertise — Skill #3", "Ranger", 9, allSkillExpOptions)
                    }
                }
                "rogue" -> {
                    addSlot("class:rogue:expertise:1", "Expertise — Skill #1", "Rogue", 1, allSkillExpOptions)
                    addSlot("class:rogue:expertise:2", "Expertise — Skill #2", "Rogue", 1, allSkillExpOptions)
                    if (lvl >= 6) {
                        addSlot("class:rogue:expertise:3", "Expertise — Skill #3", "Rogue", 6, allSkillExpOptions)
                        addSlot("class:rogue:expertise:4", "Expertise — Skill #4", "Rogue", 6, allSkillExpOptions)
                    }
                }
                "bard" -> {
                    if (lvl >= 2) {
                        addSlot("class:bard:expertise:1", "Expertise — Skill #1", "Bard", 2, allSkillExpOptions)
                        addSlot("class:bard:expertise:2", "Expertise — Skill #2", "Bard", 2, allSkillExpOptions)
                    }
                    if (lvl >= 9) {
                        addSlot("class:bard:expertise:3", "Expertise — Skill #3", "Bard", 9, allSkillExpOptions)
                        addSlot("class:bard:expertise:4", "Expertise — Skill #4", "Bard", 9, allSkillExpOptions)
                    }
                }
                "warlock" -> {
                    val invCount = when {
                        lvl >= 18 -> 10
                        lvl >= 15 -> 9
                        lvl >= 12 -> 8
                        lvl >= 9 -> 7
                        lvl >= 7 -> 6
                        lvl >= 5 -> 5
                        lvl >= 2 -> 3
                        else -> 1
                    }
                    val eligibleInvocations = ELDRITCH_INVOCATION_OPTIONS.filter { opt ->
                        when (opt.id) {
                            // 2024 PHB: Lv 1 eligible are Pact of the Blade/Chain/Tome, Armor of Shadows, Eldritch Mind, Lessons of the First Ones
                            "inv-agonizing-blast", "inv-devils-sight", "inv-eldritch-spear",
                            "inv-fiendish-vigor", "inv-mask-of-many-faces", "inv-misty-visions",
                            "inv-repelling-blast" -> lvl >= 2
                            "inv-thirsting-blade", "inv-eldritch-smite" -> lvl >= 5
                            "inv-lifedrinker" -> lvl >= 9
                            "inv-devouring-blade" -> lvl >= 12
                            else -> true
                        }
                    }.toTypedArray()
                    val defaults = if (lvl >= 2) {
                        listOf("inv-agonizing-blast", "inv-pact-of-the-blade", "inv-devils-sight", "inv-armor-of-shadows", "inv-thirsting-blade")
                    } else {
                        listOf("inv-pact-of-the-blade")
                    }
                    var lessonsCount = 0
                    for (i in 1..invCount) {
                        val unlock = if (i == 1) 1 else if (i <= 3) 2 else if (i <= 5) 5 else if (i == 6) 7 else if (i == 7) 9 else if (i == 8) 12 else if (i == 9) 15 else 18
                        val slotKey = "warlock:invocation:$i"
                        val defOpt = defaults.getOrNull(i - 1)?.takeIf { id -> eligibleInvocations.any { it.id == id } }
                        addSlot(slotKey, "Eldritch Invocation #$i", "Warlock", unlock, eligibleInvocations, defOpt)
                        if ((selectedMap[slotKey] ?: defOpt) == "inv-lessons-first-ones") {
                            lessonsCount++
                        }
                    }
                    if (lessonsCount > 0) {
                        val originFeatOptions = arrayOf(
                            FeatureChoiceOption("lessons-feat:alert", "Alert", "Origin Feat: Add PB to Initiative and swap Initiative with a willing ally.", "+PB Initiative & Swap"),
                            FeatureChoiceOption("lessons-feat:crafter", "Crafter", "Origin Feat: Gain 3 Artisan's Tools proficiencies & 20% discount on nonmagical gear.", "3 Artisan's Tools & Fast Crafting"),
                            FeatureChoiceOption("lessons-feat:healer", "Healer", "Origin Feat: Reroll 1s on healing dice & Battle Medic action.", "Reroll 1s on Healing Dice"),
                            FeatureChoiceOption("lessons-feat:lucky", "Lucky", "Origin Feat: Gain PB Luck Points per Long Rest for Advantage or enemy Disadvantage.", "PB Luck Points / LR"),
                            FeatureChoiceOption("lessons-feat:magic-initiate", "Magic Initiate", "Origin Feat: Learn 2 Cantrips and 1 Level 1 Spell (1/LR Free Cast).", "2 Cantrips + 1 Lv 1 Spell"),
                            FeatureChoiceOption("lessons-feat:musician", "Musician", "Origin Feat: Gain 3 Musical Instrument proficiencies & grant Heroic Inspiration on Rest.", "3 Instruments & Inspiring Song"),
                            FeatureChoiceOption("lessons-feat:savage-attacker", "Savage Attacker", "Origin Feat: Once per turn, roll weapon damage dice twice and use either roll.", "Reroll Weapon Damage (1/Turn)"),
                            FeatureChoiceOption("lessons-feat:skilled", "Skilled", "Origin Feat: Gain proficiency in 3 skills or tools.", "+3 Skill Proficiencies"),
                            FeatureChoiceOption("lessons-feat:tavern-brawler", "Tavern Brawler", "Origin Feat: Enhanced Unarmed Strike (1d4 + STR, reroll 1s, 5 ft. push).", "1d4 Unarmed + Reroll 1s + Push"),
                            FeatureChoiceOption("lessons-feat:tough", "Tough", "Origin Feat: Gain +2 Max HP per character level.", "+2 Max HP / Level")
                        )
                        for (lIdx in 1..lessonsCount) {
                            val tag = if (lessonsCount > 1) " #$lIdx" else ""
                            addSlot(
                                "warlock:lessons-origin-feat:$lIdx",
                                "Lessons of the First Ones$tag — Origin Feat",
                                "Warlock (Invocation)",
                                1,
                                originFeatOptions
                            )
                        }
                    }
                }
                "sorcerer" -> {
                    if (lvl >= 2) {
                        val mmCount = if (lvl >= 17) 6 else if (lvl >= 10) 4 else 2
                        val defaults = listOf("mm-quickened", "mm-empowered", "mm-twinned", "mm-heightened", "mm-subtle", "mm-seeking")
                        for (i in 1..mmCount) {
                            val unlock = if (i <= 2) 2 else if (i <= 4) 10 else 17
                            addSlot("sorcerer:metamagic:$i", "Metamagic Option #$i", "Sorcerer", unlock, METAMAGIC_OPTIONS, defaults.getOrNull(i - 1))
                        }
                    }
                }
                "cleric" -> {
                    addSlot(
                        "cleric:divine-order:1",
                        "Divine Order",
                        "Cleric",
                        1,
                        arrayOf(
                            FeatureChoiceOption("cleric-protector", "Protector", "Trained for battle: Gain proficiency with Heavy Armor and Martial Weapons.", "Heavy Armor & Martial Weapons"),
                            FeatureChoiceOption("cleric-thaumaturge", "Thaumaturge", "Learn +1 extra Cleric Cantrip and add your Wisdom modifier (+WIS) to Arcana and Religion checks.", "+1 Cantrip & +WIS to Arcana/Religion")
                        ),
                        "cleric-protector"
                    )
                    if (lvl >= 7) {
                        addSlot(
                            "cleric:blessed-strikes:7",
                            "Blessed Strikes",
                            "Cleric",
                            7,
                            arrayOf(
                                FeatureChoiceOption("cleric-divine-strike", "Divine Strike", "Once per turn on a weapon hit, deal extra +1d8 (+2d8 at Lv 14) Radiant or Necrotic damage.", "+1d8 Weapon Damage Rider"),
                                FeatureChoiceOption("cleric-potent-spellcasting", "Potent Spellcasting", "Add your Wisdom modifier (+WIS) to the damage you deal with any Cleric cantrip.", "+WIS Mod to Cleric Cantrip Damage")
                            ),
                            "cleric-potent-spellcasting"
                        )
                    }
                }
                "wizard" -> {
                    if (lvl >= 2) {
                        addSlot(
                            "class:wizard:scholar:2",
                            "Scholar (Expertise)",
                            "Wizard",
                            2,
                            arrayOf(
                                FeatureChoiceOption("feat-skill-upgrade:arcana", "Arcana", "Gain Expertise (or Proficiency) in Arcana.", "Arcana Expertise"),
                                FeatureChoiceOption("feat-skill-upgrade:history", "History", "Gain Expertise (or Proficiency) in History.", "History Expertise"),
                                FeatureChoiceOption("feat-skill-upgrade:investigation", "Investigation", "Gain Expertise (or Proficiency) in Investigation.", "Investigation Expertise"),
                                FeatureChoiceOption("feat-skill-upgrade:medicine", "Medicine", "Gain Expertise (or Proficiency) in Medicine.", "Medicine Expertise"),
                                FeatureChoiceOption("feat-skill-upgrade:nature", "Nature", "Gain Expertise (or Proficiency) in Nature.", "Nature Expertise"),
                                FeatureChoiceOption("feat-skill-upgrade:religion", "Religion", "Gain Expertise (or Proficiency) in Religion.", "Religion Expertise")
                            )
                        )
                    }
                }
                "druid" -> {
                    addSlot(
                        "druid:primal-order:1",
                        "Primal Order",
                        "Druid",
                        1,
                        arrayOf(
                            FeatureChoiceOption("druid-warden", "Warden", "Trained for battle: Gain proficiency with Medium Armor and Martial Weapons.", "Medium Armor & Martial Weapons"),
                            FeatureChoiceOption("druid-magician", "Magician", "Learn +1 extra Druid Cantrip and add your Wisdom modifier (+WIS) to Arcana and Nature checks.", "+1 Cantrip & +WIS to Arcana/Nature")
                        ),
                        "druid-magician"
                    )
                    if (lvl >= 7) {
                        addSlot(
                            "druid:elemental-fury:7",
                            "Elemental Fury",
                            "Druid",
                            7,
                            arrayOf(
                                FeatureChoiceOption("druid-primal-strike", "Primal Strike", "Once per turn on a weapon or Beast-form hit, deal extra +1d8 (+2d8 at Lv 15) Cold, Fire, Lightning, or Thunder damage.", "+1d8 Weapon/Beast Damage Rider"),
                                FeatureChoiceOption("druid-potent-spellcasting", "Potent Spellcasting", "Add your Wisdom modifier (+WIS) to the damage you deal with any Druid cantrip.", "+WIS Mod to Druid Cantrip Damage")
                            ),
                            "druid-potent-spellcasting"
                        )
                    }
                }
            }
        }

        // Subclass Sub-Choices (Wild Heart, Land Druid, Hunter, Fey Wanderer, Draconic Sorcerer, Lore Bard, Fiend Warlock, Gloom Stalker)
        val wildHeartLvl = char.classes?.find {
            it.classId.equals("barbarian", ignoreCase = true) && (it.subclassId?.contains("wildheart", ignoreCase = true) == true)
        }?.level ?: 0
        if (wildHeartLvl >= 3) {
            addSlot(
                "subclass:barbarian-wildheart:rage:3",
                "Rage of the Wilds (Wild Heart)",
                "Barbarian (Path of the Wild Heart)",
                3,
                arrayOf(
                    FeatureChoiceOption(
                        "wildheart-bear",
                        "Bear (Damage Resistance)",
                        "While Raging, you have Resistance to every damage type except Force, Necrotic, Psychic, and Radiant.",
                        "Resist all except Force/Necrotic/Psychic/Radiant while Raging"
                    ),
                    FeatureChoiceOption(
                        "wildheart-eagle",
                        "Eagle (Bonus Action Mobility)",
                        "While Raging, you can take both the Disengage and Dash actions as a single Bonus Action.",
                        "BA Dash + Disengage while Raging"
                    ),
                    FeatureChoiceOption(
                        "wildheart-wolf",
                        "Wolf (Pack Tactics Aura)",
                        "While Raging, your allies have Advantage on melee attack rolls against any enemy within 5 ft. of you.",
                        "Allies gain Melee Advantage within 5 ft."
                    )
                ),
                "wildheart-bear"
            )
        }
        if (wildHeartLvl >= 6) {
            addSlot(
                "subclass:barbarian-wildheart:aspect:6",
                "Aspect of the Wilds (Swap on LR)",
                "Barbarian (Path of the Wild Heart)",
                6,
                arrayOf(
                    FeatureChoiceOption(
                        "wildheart-aspect-owl",
                        "Owl (+60 ft. Darkvision)",
                        "You have Darkvision with a range of 60 feet. If you already have Darkvision, its range increases by 60 feet.",
                        "+60 ft. Darkvision"
                    ),
                    FeatureChoiceOption(
                        "wildheart-aspect-panther",
                        "Panther (Climb Speed)",
                        "You have a Climb Speed equal to your Speed.",
                        "Climb Speed = Walk Speed"
                    ),
                    FeatureChoiceOption(
                        "wildheart-aspect-salmon",
                        "Salmon (Swim Speed)",
                        "You have a Swim Speed equal to your Speed.",
                        "Swim Speed = Walk Speed"
                    )
                )
            )
        }
        if (wildHeartLvl >= 14) {
            addSlot(
                "subclass:barbarian-wildheart:power:14",
                "Power of the Wilds (Swap on LR)",
                "Barbarian (Path of the Wild Heart)",
                14,
                arrayOf(
                    FeatureChoiceOption(
                        "wildheart-power-falcon",
                        "Falcon (Fly While Raging)",
                        "While your Rage is active, you have a Fly Speed equal to your Speed if you aren't wearing any armor.",
                        "Fly Speed = Walk Speed (Unarmored Rage)"
                    ),
                    FeatureChoiceOption(
                        "wildheart-power-lion",
                        "Lion (Protective Roar Aura)",
                        "While your Rage is active, any of your enemies within 5 feet of you have Disadvantage on attack rolls against targets other than you or another Barbarian with this option.",
                        "5 ft. Aura: Enemies Disadv vs Allies"
                    ),
                    FeatureChoiceOption(
                        "wildheart-power-ram",
                        "Ram (Knock Prone on Hit)",
                        "While your Rage is active, you can cause a Large or smaller creature to have the Prone condition when you hit it with a melee attack.",
                        "Melee Hit Knocks Large/Smaller Prone"
                    )
                )
            )
        }

        val landDruidLvl = char.classes?.find {
            it.classId.equals("druid", ignoreCase = true) && (it.subclassId?.contains("land", ignoreCase = true) == true)
        }?.level ?: 0
        if (landDruidLvl >= 3) {
            addSlot(
                "subclass:druid-land:terrain:3",
                "Circle of the Land Terrain (Swap on LR)",
                "Druid (Circle of the Land)",
                3,
                arrayOf(
                    FeatureChoiceOption(
                        "land-terrain-arid",
                        "Arid Land (Fire)",
                        "Spells: Fire Bolt, Blur, Burning Hands (Lv 3), Fireball (Lv 5), Blight (Lv 7), Wall of Stone (Lv 9). Lv 10 Nature's Ward: Fire Resistance.",
                        "Arid Spells • Lv 10 Fire Resistance"
                    ),
                    FeatureChoiceOption(
                        "land-terrain-polar",
                        "Polar Land (Cold)",
                        "Spells: Ray of Frost, Fog Cloud, Hold Person (Lv 3), Sleet Storm (Lv 5), Ice Storm (Lv 7), Cone of Cold (Lv 9). Lv 10 Nature's Ward: Cold Resistance.",
                        "Polar Spells • Lv 10 Cold Resistance"
                    ),
                    FeatureChoiceOption(
                        "land-terrain-temperate",
                        "Temperate Land (Lightning)",
                        "Spells: Shocking Grasp, Misty Step, Sleep (Lv 3), Lightning Bolt (Lv 5), Freedom of Movement (Lv 7), Tree Stride (Lv 9). Lv 10 Nature's Ward: Lightning Resistance.",
                        "Temperate Spells • Lv 10 Lightning Resistance"
                    ),
                    FeatureChoiceOption(
                        "land-terrain-tropical",
                        "Tropical Land (Poison)",
                        "Spells: Acid Splash, Ray of Sickness, Web (Lv 3), Stinking Cloud (Lv 5), Polymorph (Lv 7), Insect Plague (Lv 9). Lv 10 Nature's Ward: Poison Resistance.",
                        "Tropical Spells • Lv 10 Poison Resistance"
                    )
                ),
                "land-terrain-arid"
            )
        }

        val hunterRangerLvl = char.classes?.find {
            it.classId.equals("ranger", ignoreCase = true) && (it.subclassId?.contains("hunter", ignoreCase = true) == true)
        }?.level ?: 0
        if (hunterRangerLvl >= 3) {
            addSlot(
                "subclass:ranger-hunter:prey:3",
                "Hunter's Prey (Swap on Rest)",
                "Ranger (Hunter)",
                3,
                arrayOf(
                    FeatureChoiceOption(
                        "hunter-colossus-slayer",
                        "Colossus Slayer",
                        "Once per turn when you hit a creature with a weapon, deal an extra +1d8 damage if the target is missing any Hit Points.",
                        "+1d8 Weapon Damage vs Wounded (1/Turn)"
                    ),
                    FeatureChoiceOption(
                        "hunter-horde-breaker",
                        "Horde Breaker",
                        "Once on each of your turns when you make a weapon attack, make another attack with the same weapon against a different creature within 5 ft. of the original target.",
                        "Extra Attack vs Adjacent Target (1/Turn)"
                    )
                ),
                "hunter-colossus-slayer"
            )
        }
        if (hunterRangerLvl >= 7) {
            addSlot(
                "subclass:ranger-hunter:defense:7",
                "Defensive Tactics (Swap on Rest)",
                "Ranger (Hunter)",
                7,
                arrayOf(
                    FeatureChoiceOption(
                        "hunter-escape-horde",
                        "Escape the Horde",
                        "Opportunity Attacks have Disadvantage against you.",
                        "Opportunity Attacks vs You Have Disadv"
                    ),
                    FeatureChoiceOption(
                        "hunter-multiattack-defense",
                        "Multiattack Defense",
                        "When a creature hits you with an attack roll, that creature has Disadvantage on all other attack rolls against you this turn.",
                        "Attacker Has Disadv After First Hit"
                    )
                ),
                "hunter-multiattack-defense"
            )
        }

        val isFeyWanderer3Plus = char.classes?.any {
            it.classId.equals("ranger", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("fey", ignoreCase = true) == true)
        } == true
        if (isFeyWanderer3Plus) {
            addSlot(
                "subclass:ranger-fey:glamour-skill:3",
                "Otherworldly Glamour — Bonus Skill",
                "Ranger (Fey Wanderer)",
                3,
                arrayOf(
                    FeatureChoiceOption("feat-skill-prof:deception", "Deception", "Gain proficiency in Deception (CHA).", "Deception Proficiency"),
                    FeatureChoiceOption("feat-skill-prof:performance", "Performance", "Gain proficiency in Performance (CHA).", "Performance Proficiency"),
                    FeatureChoiceOption("feat-skill-prof:persuasion", "Persuasion", "Gain proficiency in Persuasion (CHA).", "Persuasion Proficiency")
                )
            )
        }

        val isDraconicSorc6Plus = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("draconic", ignoreCase = true) == true)
        } == true
        if (isDraconicSorc6Plus) {
            val draconicElems = listOf("acid", "cold", "fire", "lightning", "poison")
            addSlot(
                "subclass:sorcerer-draconic:element:6",
                "Elemental Affinity (Damage & Resistance)",
                "Sorcerer (Draconic Sorcery)",
                6,
                draconicElems.map { dt ->
                    val label = dt.replaceFirstChar { it.uppercase() }
                    FeatureChoiceOption(
                        "draconic-elem:$dt",
                        label,
                        "Gain Resistance to $label damage and add your Charisma modifier (+CHA) to one damage roll of any spell you cast that deals $label damage.",
                        "$label Resistance & +CHA Spell Dmg"
                    )
                }.toTypedArray(),
                "draconic-elem:fire"
            )
        }

        val isLoreBard3Plus = char.classes?.any {
            it.classId.equals("bard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("lore", ignoreCase = true) == true)
        } == true
        if (isLoreBard3Plus) {
            for (pick in 1..3) {
                addSlot(
                    "subclass:bard-lore:bonus-skill:$pick",
                    "Bonus Proficiencies (Lore Bard) — Skill $pick/3",
                    "Bard (College of Lore)",
                    3,
                    allSkillProfOptions
                )
            }
        }

        val isFiendWarlock10Plus = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("fiend", ignoreCase = true) == true)
        } == true
        if (isFiendWarlock10Plus) {
            val resTypes = listOf("acid", "bludgeoning", "cold", "fire", "lightning", "necrotic", "piercing", "poison", "psychic", "radiant", "slashing", "thunder")
            addSlot(
                "subclass:warlock-fiend:resilience:10",
                "Fiendish Resilience (Damage Resistance)",
                "Warlock (Fiend Patron)",
                10,
                resTypes.map { dt ->
                    val label = dt.replaceFirstChar { it.uppercase() }
                    FeatureChoiceOption("fiend-res:$dt", label, "Gain Resistance to $label damage (changeable on Short or Long Rest).", "$label Resistance")
                }.toTypedArray(),
                "fiend-res:fire"
            )
        }

        val isGloomStalker7PlusChoice = char.classes?.any {
            it.classId.equals("ranger", ignoreCase = true) && it.level >= 7 && (it.subclassId?.contains("gloom", ignoreCase = true) == true)
        } == true
        val startingClassId = char.classes?.firstOrNull()?.classId?.lowercase()
        val hasMonk14OrRogue15 = (char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0) >= 14 ||
            (char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }?.level ?: 0) >= 15
        val hasResilientWis = char.proficiencies?.featureChoices?.values?.any { it.equals("resilient-wis", ignoreCase = true) } == true
        val alreadyHasWisSave = startingClassId in setOf("cleric", "druid", "paladin", "warlock", "wizard") ||
            hasMonk14OrRogue15 ||
            hasResilientWis ||
            char.proficiencies?.savingThrows?.entries?.any { it.key.equals("wis", ignoreCase = true) && it.value } == true
        if (isGloomStalker7PlusChoice && alreadyHasWisSave) {
            addSlot(
                "subclass:ranger-gloom:iron-mind:7",
                "Iron Mind — Alternate Saving Throw",
                "Ranger (Gloom Stalker)",
                7,
                arrayOf(
                    FeatureChoiceOption("iron-mind-int", "Intelligence Saving Throw", "Since you already have Wisdom save proficiency, gain Intelligence save proficiency.", "INT Save Proficiency"),
                    FeatureChoiceOption("iron-mind-cha", "Charisma Saving Throw", "Since you already have Wisdom save proficiency, gain Charisma save proficiency.", "CHA Save Proficiency")
                )
            )
        }

        // Species Sub-Choices (Dragonborn Draconic Ancestry, Goliath Giant Ancestry, Aasimar Celestial Revelation)
        val raceIdLower = char.raceId.lowercase()
        val charTraitIdsLower = (char.traits?.map { it.id.lowercase() } ?: emptyList()).toSet()
        if (raceIdLower.startsWith("dragonborn") || charTraitIdsLower.contains("draconic-ancestry")) {
            val defaultDragonOpt = when {
                raceIdLower.startsWith("dragonborn-black") || raceIdLower.startsWith("dragonborn-copper") -> "dragon-ancestry-acid"
                raceIdLower.startsWith("dragonborn-blue") || raceIdLower.startsWith("dragonborn-bronze") -> "dragon-ancestry-lightning"
                raceIdLower.startsWith("dragonborn-green") -> "dragon-ancestry-poison"
                raceIdLower.startsWith("dragonborn-silver") || raceIdLower.startsWith("dragonborn-white") -> "dragon-ancestry-cold"
                else -> "dragon-ancestry-fire"
            }
            addSlot(
                "species:dragonborn:ancestry",
                "Draconic Ancestry (Element & Resistance)",
                "Species: Dragonborn",
                1,
                arrayOf(
                    FeatureChoiceOption("dragon-ancestry-acid", "Black / Copper (Acid)", "Acid Breath Weapon & Acid Damage Resistance.", "Acid Breath & Resistance"),
                    FeatureChoiceOption("dragon-ancestry-cold", "Silver / White (Cold)", "Cold Breath Weapon & Cold Damage Resistance.", "Cold Breath & Resistance"),
                    FeatureChoiceOption("dragon-ancestry-fire", "Brass / Gold / Red (Fire)", "Fire Breath Weapon & Fire Damage Resistance.", "Fire Breath & Resistance"),
                    FeatureChoiceOption("dragon-ancestry-lightning", "Blue / Bronze (Lightning)", "Lightning Breath Weapon & Lightning Damage Resistance.", "Lightning Breath & Resistance"),
                    FeatureChoiceOption("dragon-ancestry-poison", "Green (Poison)", "Poison Breath Weapon & Poison Damage Resistance.", "Poison Breath & Resistance")
                ),
                defaultDragonOpt
            )
        }
        if (raceIdLower.startsWith("goliath") || charTraitIdsLower.contains("giant-ancestry")) {
            addSlot(
                "species:goliath:giant-ancestry",
                "Giant Ancestry (PB / Long Rest)",
                "Species: Goliath",
                1,
                arrayOf(
                    FeatureChoiceOption("giant-cloud", "Cloud's Jaunt (Cloud Giant)", "Bonus Action: Teleport up to 30 ft. to an unoccupied space you can see.", "BA 30 ft. Teleport"),
                    FeatureChoiceOption("giant-fire", "Fire's Burn (Fire Giant)", "When you hit with an attack roll, deal an extra +1d10 Fire damage.", "+1d10 Fire Damage Rider"),
                    FeatureChoiceOption("giant-frost", "Frost's Chill (Frost Giant)", "When you hit with an attack roll, deal +1d6 Cold damage and reduce target Speed by 10 ft.", "+1d6 Cold & -10 ft. Speed"),
                    FeatureChoiceOption("giant-hill", "Hill's Tumble (Hill Giant)", "When you hit a Large or smaller creature with an attack roll, knock it Prone.", "Auto-Prone on Hit"),
                    FeatureChoiceOption("giant-stone", "Stone's Endurance (Stone Giant)", "Reaction when taking damage: Roll 1d12 + CON mod and reduce damage taken by the total.", "Reaction -1d12-CON Damage"),
                    FeatureChoiceOption("giant-storm", "Storm's Thunder (Storm Giant)", "Reaction when damaged by a creature within 60 ft.: Deal 1d8 Thunder damage to it.", "Reaction 1d8 Thunder")
                )
            )
        }
        if ((raceIdLower.startsWith("aasimar") || charTraitIdsLower.contains("celestial-revelation")) && char.level >= 3) {
            addSlot(
                "species:aasimar:revelation",
                "Celestial Revelation (Active Form — Switchable on Activation)",
                "Species: Aasimar",
                3,
                arrayOf(
                    FeatureChoiceOption("aasimar-wings", "Heavenly Wings", "Gain 30 ft. Fly Speed and deal +PB Radiant damage once per turn on a hit or spell.", "30 ft. Fly & +PB Radiant"),
                    FeatureChoiceOption("aasimar-radiance", "Inner Radiance", "Shed 10 ft. Bright Light, deal PB Radiant aura damage at end of turn, and +PB Radiant once per turn.", "Radiant Aura & +PB Radiant"),
                    FeatureChoiceOption("aasimar-shroud", "Necrotic Shroud", "Nearby enemies make CHA save or become Frightened; deal +PB Necrotic damage once per turn.", "Frighten & +PB Necrotic")
                ),
                "aasimar-wings"
            )
        }

        // Feat Sub-Choices (Resilient, Elemental Adept, Observant, Keen Mind, Skill Expert, Skilled)
        val resilientCount = char.feats?.count { it.id.equals("resilient", ignoreCase = true) } ?: 0
        val saveOptions = arrayOf(
            FeatureChoiceOption("resilient-str", "Strength Saving Throw", "Gain proficiency in Strength saving throws.", "STR Save Proficiency"),
            FeatureChoiceOption("resilient-dex", "Dexterity Saving Throw", "Gain proficiency in Dexterity saving throws.", "DEX Save Proficiency"),
            FeatureChoiceOption("resilient-con", "Constitution Saving Throw", "Gain proficiency in Constitution saving throws.", "CON Save Proficiency"),
            FeatureChoiceOption("resilient-int", "Intelligence Saving Throw", "Gain proficiency in Intelligence saving throws.", "INT Save Proficiency"),
            FeatureChoiceOption("resilient-wis", "Wisdom Saving Throw", "Gain proficiency in Wisdom saving throws.", "WIS Save Proficiency"),
            FeatureChoiceOption("resilient-cha", "Charisma Saving Throw", "Gain proficiency in Charisma saving throws.", "CHA Save Proficiency")
        )
        for (i in 1..resilientCount) {
            val suffix = if (resilientCount > 1) " #$i" else ""
            addSlot(
                "feat:resilient:save:$i",
                "Resilient$suffix — Saving Throw",
                "Feat: Resilient",
                4,
                saveOptions
            )
        }

        val elemAdeptCount = char.feats?.count { it.id.equals("elemental-adept", ignoreCase = true) } ?: 0
        val elemOptions = arrayOf(
            FeatureChoiceOption("elem-adept-acid", "Acid", "Your Acid spells ignore Resistance and treat 1s on damage dice as 2s.", "Acid: Ignore Resistance, 1→2"),
            FeatureChoiceOption("elem-adept-cold", "Cold", "Your Cold spells ignore Resistance and treat 1s on damage dice as 2s.", "Cold: Ignore Resistance, 1→2"),
            FeatureChoiceOption("elem-adept-fire", "Fire", "Your Fire spells ignore Resistance and treat 1s on damage dice as 2s.", "Fire: Ignore Resistance, 1→2"),
            FeatureChoiceOption("elem-adept-lightning", "Lightning", "Your Lightning spells ignore Resistance and treat 1s on damage dice as 2s.", "Lightning: Ignore Resistance, 1→2"),
            FeatureChoiceOption("elem-adept-thunder", "Thunder", "Your Thunder spells ignore Resistance and treat 1s on damage dice as 2s.", "Thunder: Ignore Resistance, 1→2")
        )
        for (i in 1..elemAdeptCount) {
            val suffix = if (elemAdeptCount > 1) " #$i" else ""
            addSlot(
                "feat:elemental-adept:element:$i",
                "Elemental Adept$suffix — Damage Type",
                "Feat: Elemental Adept",
                4,
                elemOptions
            )
        }

        if (char.feats?.any { it.id.equals("observant", ignoreCase = true) } == true) {
            addSlot(
                "feat:observant:skill",
                "Observant — Keen Observer Skill",
                "Feat: Observant",
                4,
                arrayOf(
                    FeatureChoiceOption("feat-skill-upgrade:insight", "Insight", "Gain Proficiency in Insight (or Expertise if already proficient).", "Insight Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:investigation", "Investigation", "Gain Proficiency in Investigation (or Expertise if already proficient).", "Investigation Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:perception", "Perception", "Gain Proficiency in Perception (or Expertise if already proficient).", "Perception Prof/Expertise")
                )
            )
        }

        if (char.feats?.any { it.id.equals("keen-mind", ignoreCase = true) } == true) {
            addSlot(
                "feat:keen-mind:skill",
                "Keen Mind — Lore Skill",
                "Feat: Keen Mind",
                4,
                arrayOf(
                    FeatureChoiceOption("feat-skill-upgrade:arcana", "Arcana", "Gain Proficiency in Arcana (or Expertise if already proficient).", "Arcana Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:history", "History", "Gain Proficiency in History (or Expertise if already proficient).", "History Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:investigation", "Investigation", "Gain Proficiency in Investigation (or Expertise if already proficient).", "Investigation Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:nature", "Nature", "Gain Proficiency in Nature (or Expertise if already proficient).", "Nature Prof/Expertise"),
                    FeatureChoiceOption("feat-skill-upgrade:religion", "Religion", "Gain Proficiency in Religion (or Expertise if already proficient).", "Religion Prof/Expertise")
                )
            )
        }

        if (char.feats?.any { it.id.equals("skill-expert", ignoreCase = true) } == true) {
            addSlot("feat:skill-expert:prof", "Skill Expert — Skill Proficiency", "Feat: Skill Expert", 4, allSkillProfOptions)
            addSlot("feat:skill-expert:exp", "Skill Expert — Skill Expertise", "Feat: Skill Expert", 4, allSkillExpOptions)
        }

        val skilledCount = char.feats?.count { it.id.equals("skilled", ignoreCase = true) } ?: 0
        for (sIdx in 1..skilledCount) {
            val tag = if (skilledCount > 1) " #$sIdx" else ""
            for (pick in 1..3) {
                addSlot(
                    "feat:skilled:$sIdx:skill:$pick",
                    "Skilled$tag — Skill $pick/3",
                    "Feat: Skilled",
                    1,
                    allSkillProfOptions
                )
            }
        }

        if (char.feats?.any { it.id.equals("musician", ignoreCase = true) } == true) {
            for (pick in 1..3) {
                addSlot(
                    "feat:musician:instrument:$pick",
                    "Musician — Musical Instrument $pick/3",
                    "Feat: Musician",
                    1,
                    INSTRUMENT_TOOL_OPTIONS
                )
            }
        }

        if (char.feats?.any { it.id.equals("crafter", ignoreCase = true) } == true) {
            for (pick in 1..3) {
                addSlot(
                    "feat:crafter:tool:$pick",
                    "Crafter — Artisan's Tool $pick/3",
                    "Feat: Crafter",
                    1,
                    ARTISAN_TOOL_OPTIONS
                )
            }
        }

        if (char.feats?.any { it.id.equals("boon-energy-resistance", ignoreCase = true) } == true) {
            val energyResOptions = arrayOf(
                FeatureChoiceOption("boon-res:acid", "Acid Resistance", "Gain Resistance to Acid damage (swappable on Long Rest).", "Resistance: Acid"),
                FeatureChoiceOption("boon-res:cold", "Cold Resistance", "Gain Resistance to Cold damage (swappable on Long Rest).", "Resistance: Cold"),
                FeatureChoiceOption("boon-res:fire", "Fire Resistance", "Gain Resistance to Fire damage (swappable on Long Rest).", "Resistance: Fire"),
                FeatureChoiceOption("boon-res:lightning", "Lightning Resistance", "Gain Resistance to Lightning damage (swappable on Long Rest).", "Resistance: Lightning"),
                FeatureChoiceOption("boon-res:necrotic", "Necrotic Resistance", "Gain Resistance to Necrotic damage (swappable on Long Rest).", "Resistance: Necrotic"),
                FeatureChoiceOption("boon-res:poison", "Poison Resistance", "Gain Resistance to Poison damage (swappable on Long Rest).", "Resistance: Poison"),
                FeatureChoiceOption("boon-res:psychic", "Psychic Resistance", "Gain Resistance to Psychic damage (swappable on Long Rest).", "Resistance: Psychic"),
                FeatureChoiceOption("boon-res:radiant", "Radiant Resistance", "Gain Resistance to Radiant damage (swappable on Long Rest).", "Resistance: Radiant"),
                FeatureChoiceOption("boon-res:thunder", "Thunder Resistance", "Gain Resistance to Thunder damage (swappable on Long Rest).", "Resistance: Thunder")
            )
            addSlot(
                "feat:boon-energy-resistance:1",
                "Boon of Energy Resistance — Type 1/2 (Swap on LR)",
                "Epic Boon: Energy Resistance",
                19,
                energyResOptions,
                "boon-res:fire"
            )
            addSlot(
                "feat:boon-energy-resistance:2",
                "Boon of Energy Resistance — Type 2/2 (Swap on LR)",
                "Epic Boon: Energy Resistance",
                19,
                energyResOptions,
                "boon-res:cold"
            )
        }

        return slots.toTypedArray()
    }

    /**
     * D&D 5e (2024) Weapon Mastery Limit by Class & Level (+ Weapon Master Feat).
     * Non-martial classes (Wizard, Sorcerer, Warlock, Cleric, Druid, Bard, Monk) have 0 Weapon Masteries unless they take Weapon Master.
     */
    fun calculateWeaponMasteryLimit(char: Character): Int {
        var total = 0
        char.classes?.forEach { cls ->
            val l = cls.level
            total += when (cls.classId.lowercase()) {
                "fighter" -> if (l >= 16) 6 else if (l >= 10) 5 else if (l >= 4) 4 else 3
                "barbarian" -> if (l >= 10) 4 else if (l >= 4) 3 else 2
                "paladin", "ranger", "rogue" -> 2
                else -> 0
            }
        }
        if (char.feats?.any { it.id.contains("weapon-master", ignoreCase = true) } == true) {
            total += 1
        }
        return total
    }

}
