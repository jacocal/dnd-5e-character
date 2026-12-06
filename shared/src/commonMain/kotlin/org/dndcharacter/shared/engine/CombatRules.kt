package org.dndcharacter.shared.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal object CombatRules {

    internal data class ConcentrationFollowUpSpec(
        val spellId: String,
        val actionType: String, // "auto_damage", "save", "attack", "heal"
        val castingTime: String,
        val baseDice: String? = null,
        val damageType: String? = null,
        val addSpellMod: Boolean = false,
        val saveAbility: String? = null,
        val saveHalfDamage: Boolean = false,
        val upcastBonusDice: String? = null, // null = recurring tick does NOT scale on upcast (e.g. 2024 Witch Bolt)
        val upcastPerSlot: Int = 1,
        val healingDice: String? = null,
        val selfHealHalfDamage: Boolean = false,
        val triggerSummary: String = ""
    )

    internal data class NormalizedSpellMechanics(
        val actionType: String,
        val saveAbility: String?,
        val saveHalfDamage: Boolean
    )

    private val concentrationSpecs: Map<String, ConcentrationFollowUpSpec> = listOf(
        // Auto-Damage (0 slots)
        ConcentrationFollowUpSpec("witch-bolt", "auto_damage", "1 Bonus Action", baseDice = "1d12", damageType = "lightning", upcastBonusDice = null, triggerSummary = "Automatic 1d12 Lightning to tethered target (no attack roll, 0 slots)"),
        ConcentrationFollowUpSpec("heat-metal", "auto_damage", "1 Bonus Action", baseDice = "2d8", damageType = "fire", upcastBonusDice = "1d8", triggerSummary = "Automatic Fire damage; target CON save or drop/disadvantage (0 slots)"),
        ConcentrationFollowUpSpec("cloud-of-daggers", "auto_damage", "On Enter / End Turn", baseDice = "4d4", damageType = "slashing", upcastBonusDice = "2d4", triggerSummary = "Automatic Slashing damage when entering or ending turn in cube (0 slots)"),
        ConcentrationFollowUpSpec("spike-growth", "auto_damage", "Per 5 ft. Moved", baseDice = "2d4", damageType = "piercing", upcastBonusDice = null, triggerSummary = "Automatic 2d4 Piercing per 5 ft. moved in area (0 slots)"),
        ConcentrationFollowUpSpec("hunger-of-hadar", "auto_damage", "Start / End of Turn", baseDice = "2d6", damageType = "cold", upcastBonusDice = null, triggerSummary = "2d6 Cold at start of turn (auto) or 2d6 Acid at end of turn (DEX save) (0 slots)"),

        // Save-Based (0 slots)
        ConcentrationFollowUpSpec("call-lightning", "save", "1 Magic Action", baseDice = "3d10", damageType = "lightning", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d10", triggerSummary = "Call another bolt: DEX Save (half on success; +1d10 outdoors in storm) (0 slots)"),
        ConcentrationFollowUpSpec("moonbeam", "save", "1 Magic Action (Move)", baseDice = "2d10", damageType = "radiant", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = "1d10", triggerSummary = "Move beam 60 ft.: CON Save (half on success; Shapechangers Disadv) (0 slots)"),
        ConcentrationFollowUpSpec("flaming-sphere", "save", "1 Bonus Action", baseDice = "2d6", damageType = "fire", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d6", triggerSummary = "Move/ram sphere 30 ft.: DEX Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("sunbeam", "save", "1 Magic Action", baseDice = "6d8", damageType = "radiant", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "60-ft. line of radiance: CON Save (half + Blinded on fail) (0 slots)"),
        ConcentrationFollowUpSpec("spirit-guardians", "save", "On Enter / End Turn", baseDice = "3d8", damageType = "radiant", saveAbility = "WIS", saveHalfDamage = true, upcastBonusDice = "1d8", triggerSummary = "15-ft. Emanation: WIS Save (half on success, Speed halved) (0 slots)"),
        ConcentrationFollowUpSpec("wall-of-fire", "save", "Enter / End Turn", baseDice = "5d8", damageType = "fire", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d8", triggerSummary = "DEX Save when passing through or ending turn within 10 ft. (0 slots)"),
        ConcentrationFollowUpSpec("blade-barrier", "save", "Enter / End Turn", baseDice = "6d10", damageType = "slashing", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "DEX Save (half on success) when entering or ending turn in wall (0 slots)"),
        ConcentrationFollowUpSpec("cloud-kill", "save", "Enter / End Turn", baseDice = "5d8", damageType = "poison", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = "1d8", triggerSummary = "CON Save (half on success) in toxic cloud (0 slots)"),
        ConcentrationFollowUpSpec("cloudkill", "save", "Enter / End Turn", baseDice = "5d8", damageType = "poison", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = "1d8", triggerSummary = "CON Save (half on success) in toxic cloud (0 slots)"),
        ConcentrationFollowUpSpec("conjure-animals", "save", "Enter / End Turn", baseDice = "3d10", damageType = "slashing", saveAbility = "DEX", saveHalfDamage = false, upcastBonusDice = "1d10", triggerSummary = "Spectral Pack: DEX Save or take Slashing damage (0 slots)"),
        ConcentrationFollowUpSpec("insect-plague", "save", "Enter / End Turn", baseDice = "4d10", damageType = "piercing", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = "1d10", triggerSummary = "Swarming Locusts: CON Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("incendiary-cloud", "save", "Enter / End Turn", baseDice = "10d8", damageType = "fire", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "Burning Cloud: DEX Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("evards-black-tentacles", "save", "Enter / End Turn", baseDice = "3d6", damageType = "bludgeoning", saveAbility = "STR", saveHalfDamage = false, upcastBonusDice = null, triggerSummary = "STR Save or Restrained + 3d6 Bludgeoning (0 slots)"),
        ConcentrationFollowUpSpec("phantasmal-killer", "save", "End of Target's Turn", baseDice = "4d10", damageType = "psychic", saveAbility = "WIS", saveHalfDamage = true, upcastBonusDice = "1d10", triggerSummary = "WIS Save (half on success; spell ends on save) (0 slots)"),
        ConcentrationFollowUpSpec("phantasmal-force", "save", "End of Target's Turn", baseDice = "2d8", damageType = "psychic", saveAbility = "INT", saveHalfDamage = false, upcastBonusDice = null, triggerSummary = "2024 PHB: 2d8 Psychic damage each turn from phantasm (0 slots)"),
        ConcentrationFollowUpSpec("yolandes-regal-presence", "save", "Enter / End Turn", baseDice = "4d6", damageType = "psychic", saveAbility = "WIS", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "10-ft. Emanation: WIS Save (half on success, Prone + Push 10 ft. on fail) (0 slots)"),
        ConcentrationFollowUpSpec("wall-of-ice", "save", "Enter / End Turn", baseDice = "5d6", damageType = "cold", saveAbility = "CON", saveHalfDamage = true, upcastBonusDice = "1d6", triggerSummary = "Frigid Air: CON Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("wall-of-thorns", "save", "Enter / End Turn", baseDice = "7d8", damageType = "slashing", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d8", triggerSummary = "Thorns Passage: DEX Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("weird", "save", "End of Target's Turn", baseDice = "4d10", damageType = "psychic", saveAbility = "WIS", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "Nightmare Terror: WIS Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("tsunami", "save", "Start of Your Turn", baseDice = "5d10", damageType = "bludgeoning", saveAbility = "STR", saveHalfDamage = true, upcastBonusDice = null, triggerSummary = "Crashing Wall: STR Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("delayed-blast-fireball", "save", "Release / End Conc.", baseDice = "12d6", damageType = "fire", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d6", triggerSummary = "Detonate bead (+1d6 per round held): DEX Save (half on success) (0 slots)"),
        ConcentrationFollowUpSpec("ensnaring-strike", "save", "Start of Target's Turn", baseDice = "1d6", damageType = "piercing", saveAbility = "STR", saveHalfDamage = false, upcastBonusDice = "1d6", triggerSummary = "Restrained target takes Piercing damage at start of turn (0 slots)"),
        ConcentrationFollowUpSpec("dragons-breath", "save", "1 Magic Action", baseDice = "3d6", damageType = "fire", saveAbility = "DEX", saveHalfDamage = true, upcastBonusDice = "1d6", triggerSummary = "15-ft. Cone: DEX Save (half on success; switch element on Active Effects pill) (0 slots)"),

        // Spell Attack (0 slots)
        ConcentrationFollowUpSpec("spiritual-weapon", "attack", "1 Bonus Action", baseDice = "1d8", damageType = "force", addSpellMod = true, upcastBonusDice = "1d8", triggerSummary = "Move 20 ft. & make Melee Spell Attack (0 slots)"),
        ConcentrationFollowUpSpec("mordenkainens-sword", "attack", "1 Bonus Action", baseDice = "4d12", damageType = "force", addSpellMod = true, upcastBonusDice = null, triggerSummary = "Move 30 ft. & make Melee Spell Attack (4d12 + Spell Mod Force, 0 slots)"),
        ConcentrationFollowUpSpec("flame-blade", "attack", "1 Magic Action", baseDice = "3d6", damageType = "fire", addSpellMod = true, upcastBonusDice = "1d6", triggerSummary = "Melee Spell Attack with fiery scimitar (3d6 + Spell Mod Fire, 0 slots)"),
        ConcentrationFollowUpSpec("vampiric-touch", "attack", "1 Magic Action", baseDice = "3d6", damageType = "necrotic", upcastBonusDice = "1d6", selfHealHalfDamage = true, triggerSummary = "Melee Spell Attack + Self-Heal half Necrotic damage dealt (0 slots)"),
        ConcentrationFollowUpSpec("bigbys-hand", "attack", "1 Bonus Action", baseDice = "4d8", damageType = "force", upcastBonusDice = "2d8", triggerSummary = "Clenched Fist Melee Spell Attack (0 slots)"),
        ConcentrationFollowUpSpec("alter-self", "attack", "1 Action", baseDice = "1d6", damageType = "bludgeoning", addSpellMod = true, upcastBonusDice = null, triggerSummary = "Natural Weapons melee strike (1d6 + Spell Mod, 0 slots)"),

        // Healing & Temp HP (0 slots)
        ConcentrationFollowUpSpec("aura-of-vitality", "heal", "1 Bonus Action", healingDice = "2d6", triggerSummary = "Heal one creature within 30 ft. for 2d6 HP (0 slots)"),
        ConcentrationFollowUpSpec("heroism", "temp_hp", "Start of Turn", addSpellMod = true, triggerSummary = "Gain Temporary HP equal to your Spellcasting Mod & immune to Frightened (0 slots)")
    ).associateBy { it.spellId }

    fun resolveConcentrationFollowUpSpec(spellId: String): ConcentrationFollowUpSpec? =
        concentrationSpecs[spellId.lowercase()]

    fun scaleConcentrationDice(spec: ConcentrationFollowUpSpec, baseSpellLevel: Int, castSlotLevel: Int): String? {
        val baseStr = spec.baseDice ?: return null
        val upStr = spec.upcastBonusDice ?: return baseStr
        val extraLevels = (castSlotLevel - baseSpellLevel).coerceAtLeast(0)
        val steps = extraLevels / max(1, spec.upcastPerSlot)
        if (steps <= 0) return baseStr
        val baseParsed = RollResolver.parseDice(baseStr) ?: return baseStr
        val upParsed = RollResolver.parseDice(upStr) ?: return baseStr
        return if (baseParsed.sides == upParsed.sides) {
            "${baseParsed.count + (upParsed.count * steps)}d${baseParsed.sides}"
        } else {
            baseStr
        }
    }

    /**
     * Defensive normalization for ongoing/AoE spells whose seed JSON or existing DB rows
     * were mis-tagged with actionType="attack" instead of "save", "auto_damage", or "buff".
     */
    fun normalizeSpellActionMechanics(spellId: String, mech: SpellMechanics?): NormalizedSpellMechanics {
        val override = when (spellId.lowercase()) {
            "heat-metal", "cloud-of-daggers", "spike-growth", "hunger-of-hadar" ->
                NormalizedSpellMechanics("auto_damage", null, false)
            "moonbeam", "insect-plague", "cloud-kill", "cloudkill", "wall-of-ice" ->
                NormalizedSpellMechanics("save", "CON", true)
            "flaming-sphere", "wall-of-fire", "incendiary-cloud", "wall-of-thorns", "delayed-blast-fireball",
            "conjure-volley", "glyph-of-warding" ->
                NormalizedSpellMechanics("save", "DEX", true)
            "mordenkainens-faithful-hound", "cordon-of-arrows" ->
                NormalizedSpellMechanics("save", "DEX", false)
            "color-spray" ->
                NormalizedSpellMechanics("save", "CON", false)
            "sleep" ->
                NormalizedSpellMechanics("save", "WIS", false)
            "evards-black-tentacles" ->
                NormalizedSpellMechanics("save", "STR", false)
            "tsunami", "wind-wall" ->
                NormalizedSpellMechanics("save", "STR", true)
            "phantasmal-force" ->
                NormalizedSpellMechanics("save", "INT", false)
            "yolandes-regal-presence", "weird" ->
                NormalizedSpellMechanics("save", "WIS", true)
            "bestow-curse" ->
                NormalizedSpellMechanics("save", "WIS", false)
            "fount-of-moonlight", "crusaders-mantle",
            "haste", "barkskin", "fire-shield", "longstrider", "darkvision",
            "false-life", "armor-of-agathys", "power-word-fortify", "heroism",
            "heroes-feast", "mind-blank", "foresight", "warding-bond",
            "protection-from-poison", "feign-death", "mirror-image", "sanctuary",
            "searing-smite", "shining-smite", "blinding-smite", "staggering-smite",
            "thunderous-smite", "wrathful-smite", "banishing-smite",
            "ensnaring-strike", "hail-of-thorns", "lightning-arrow", "shillelagh" ->
                NormalizedSpellMechanics("buff", null, false)
            else -> null
        }
        if (override != null) return override
        return NormalizedSpellMechanics(
            actionType = mech?.actionType ?: "utility",
            saveAbility = mech?.saveAbility,
            saveHalfDamage = mech?.saveHalfDamage ?: false
        )
    }

    fun incrementClassHitDiceUsed(classes: Array<CharacterClass>?, targetClassId: String?): Array<CharacterClass>? {
        if (classes.isNullOrEmpty()) return classes
        val list = classes.toMutableList()
        val preferredIdx = if (!targetClassId.isNullOrBlank()) {
            list.indexOfFirst { it.classId.equals(targetClassId, ignoreCase = true) && it.hitDiceUsed < it.level }
        } else -1
        val fallbackIdx = if (preferredIdx >= 0) preferredIdx else list.indexOfFirst { it.hitDiceUsed < it.level }
        if (fallbackIdx >= 0) {
            list[fallbackIdx] = list[fallbackIdx].copy(hitDiceUsed = (list[fallbackIdx].hitDiceUsed + 1).coerceAtMost(list[fallbackIdx].level))
        }
        return list.toTypedArray()
    }

    fun getRageCharges(level: Int): Int = when (level) {
        in 1..2 -> 2
        in 3..5 -> 3
        in 6..11 -> 4
        in 12..16 -> 5
        in 17..20 -> 6 // 2024 PHB: Barbarian caps at 6 Rages at Lv 17-20
        else -> 2
    }

    fun buildModifierSources(
        char: Character,
        inventory: Array<InventoryItem>,
        classFeatures: Array<RuleClassFeature>,
        catalog: RulesCatalog,
        includeActive: Boolean,
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Array<ModifierSource> {
        val sources = mutableListOf<ModifierSource>()
        val formulaCtx = FormulaEvaluator.buildContext(char)

        fun toRuleMod(m: Modifier): RuleModifier {
            val evaluatedVal: String = when {
                !m.formula.isNullOrBlank() -> (FormulaEvaluator.evaluate(m.formula, formulaCtx) ?: m.value ?: 0).toString()
                m.value != null -> m.value.toString()
                !m.valueString.isNullOrBlank() -> {
                    val tokenVal = FormulaEvaluator.evaluate(m.valueString, formulaCtx)
                    tokenVal?.toString() ?: m.valueString
                }
                else -> "0"
            }
            return RuleModifier(m.type.trim(), m.target.trim(), evaluatedVal, m.condition, m.max)
        }

        // 0. Selected Class Feature Sub-Choices (Defense Fighting Style +1 AC in armor, Armor of Shadows +3 AC unarmored)
        val hasDefenseFeat = char.feats?.any { it.id.equals("fighting-style-defense", ignoreCase = true) } == true
        if (activeChosenFeatureIds.contains("fs-defense") && !hasDefenseFeat) {
            sources.add(
                ModifierSource(
                    "fs-defense",
                    "Fighting Style: Defense",
                    arrayOf(RuleModifier("bonus", "ac", "1", "wearing_armor", null))
                )
            )
        }
        if (activeChosenFeatureIds.contains("inv-armor-of-shadows")) {
            sources.add(
                ModifierSource(
                    "inv-armor-of-shadows",
                    "Eldritch Invocation: Armor of Shadows",
                    arrayOf(RuleModifier("bonus", "ac", "3", "unarmored", null))
                )
            )
        }

        // 1. Equipped Items (respecting attunement)
        inventory.forEach { inv ->
            if (inv.equipped && inv.item.modifiers.isNotEmpty() && (!inv.item.requiresAttunement || inv.isAttuned)) {
                val mods = inv.item.modifiers.map { toRuleMod(it) }.toTypedArray()
                sources.add(ModifierSource(inv.item.id, inv.item.name, mods))
            }
        }

        // 2. Race
        val race = catalog.races.find { it.id == char.raceId } ?: char.raceEntry
        race?.modifiers?.let { mods ->
            val rMods = mods.map { toRuleMod(it) }.toTypedArray()
            sources.add(ModifierSource(race.id, race.name, rMods))
        }

        // 3. Feats
        char.feats?.forEach { charFeat ->
            val ruleFeat = catalog.feats.find { it.id == charFeat.id }
            val modsToUse = ruleFeat?.modifiers ?: charFeat.modifiers
            if (!modsToUse.isNullOrEmpty()) {
                val rMods = modsToUse.map { toRuleMod(it) }.toTypedArray()
                sources.add(ModifierSource(charFeat.id, charFeat.name, rMods))
            }
        }

        // 4. Traits
        char.traits?.forEach { charTrait ->
            val ruleTrait = catalog.traits.find { it.id == charTrait.id }
            val modsToUse = ruleTrait?.modifiers ?: charTrait.modifiers
            if (!modsToUse.isNullOrEmpty()) {
                val rMods = modsToUse.map { toRuleMod(it) }.toTypedArray()
                sources.add(ModifierSource(charTrait.id, charTrait.name, rMods))
            }
        }

        // 5. Background
        val bg = catalog.backgrounds.find { it.id == char.backgroundId } ?: char.background
        bg?.modifiers?.let { mods ->
            val rMods = mods.map { toRuleMod(it) }.toTypedArray()
            sources.add(ModifierSource(bg.id, bg.name, rMods))
        }

        // 6. Class Features
        classFeatures.forEach { feat ->
            if (!feat.modifiers.isNullOrEmpty()) {
                val rMods = feat.modifiers.map { toRuleMod(it) }.toTypedArray()
                sources.add(ModifierSource(feat.id, feat.name, rMods))
            }
        }

        // 7. Active Resource / Spell Modifiers
        if (includeActive) {
            char.activeModifiers?.forEach { activeMod ->
                val rMod = toRuleMod(activeMod.modifier)
                sources.add(ModifierSource(activeMod.sourceId, activeMod.sourceName, arrayOf(rMod)))
            }
        }

        return sources.toTypedArray()
    }

    fun calculateEffectiveMaxHp(
        char: Character,
        inventory: Array<InventoryItem>,
        classFeatures: Array<RuleClassFeature>,
        catalog: RulesCatalog
    ): Int {
        val classMap = catalog.classes.associateBy { it.id }
        val conMod = floor((char.con - 10) / 2.0).toInt()
        val rollLookup = char.hpRolls.associateBy { "${it.classId.lowercase()}:${it.level}" }
        var baseHp = 0
        var isFirst = true
        char.classes?.forEach { cls ->
            val hd = cls.hitDie ?: classMap[cls.classId]?.hitDie ?: 8
            for (lvl in 1..cls.level) {
                val explicitRoll = rollLookup["${cls.classId.lowercase()}:$lvl"]?.rolled
                val levelGain = if (explicitRoll != null) {
                    max(1, explicitRoll + conMod)
                } else if (isFirst) {
                    max(1, hd + conMod)
                } else {
                    max(1, (hd / 2) + 1 + conMod)
                }
                baseHp += levelGain
                isFirst = false
            }
        }
        val staticSources = buildModifierSources(char, inventory, classFeatures, catalog, includeActive = false)
            .filter { !it.name.contains("Wild Shape", ignoreCase = true) }
            .toTypedArray()
        val hpPerLevel = ModifierCalculator.getHpPerLevelBonus(staticSources)
        val flatBonus = ModifierCalculator.getHpMaxBonus(staticSources)
        val hasBoonFortitude = char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true
        val boonFortitudeInMods = staticSources.any { src ->
            src.id.equals("boon-fortitude", ignoreCase = true) && src.modifiers.any { it.target.equals("hp_max", ignoreCase = true) }
        }
        val boonFortitudeFallback = if (hasBoonFortitude && !boonFortitudeInMods) 40 else 0
        // 2024 PHB Draconic Resilience (Draconic Sorcerer Lv 3+): +1 Max HP per Sorcerer level
        val draconicSorcLevel = char.classes?.find {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 3 &&
                (it.subclassId?.contains("draconic", ignoreCase = true) == true)
        }?.level ?: 0
        val totalLevel = (char.classes?.sumOf { it.level } ?: char.level).coerceAtLeast(1)
        // Compute deterministically from class hit dice + CON + static bonuses (Tough, Dwarven Toughness, Boon of Fortitude, Draconic Resilience)
        // so active buffs like Aid never compound/ratchet hpMax across repeated resolve() calls.
        val baseline = if (baseHp > 0) {
            (baseHp + (hpPerLevel * totalLevel) + flatBonus + boonFortitudeFallback + draconicSorcLevel).coerceAtLeast(1)
        } else {
            (char.hpMax + boonFortitudeFallback).coerceAtLeast(1)
        }

        val activeBonus = (char.activeModifiers ?: emptyArray())
            .filter { it.modifier.target.equals("hp_max", ignoreCase = true) && it.modifier.type.equals("bonus", ignoreCase = true) }
            .sumOf { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: 0 }

        return (baseline + activeBonus).coerceAtLeast(1)
    }

    fun calculateDarkvision(
        char: Character,
        inventory: Array<InventoryItem>,
        catalog: RulesCatalog,
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Int {
        val allMods = mutableListOf<Modifier>()
        if (activeChosenFeatureIds.contains("inv-devils-sight")) {
            allMods.add(Modifier(type = "set", target = "darkvision", value = 120))
        }
        val race = catalog.races.find { it.id == char.raceId } ?: char.raceEntry
        race?.modifiers?.let { allMods.addAll(it) }
        char.traits?.forEach { ct ->
            val rt = catalog.traits.find { it.id == ct.id }
            (rt?.modifiers ?: ct.modifiers)?.let { allMods.addAll(it) }
        }
        char.feats?.forEach { cf ->
            val rf = catalog.feats.find { it.id == cf.id }
            (rf?.modifiers ?: cf.modifiers)?.let { allMods.addAll(it) }
        }
        inventory.filter { it.equipped && (!it.item.requiresAttunement || it.isAttuned) }.forEach { allMods.addAll(it.item.modifiers) }
        char.activeModifiers?.forEach { allMods.add(it.modifier) }

        val dvMods = allMods.filter { it.target.equals("darkvision", ignoreCase = true) }
        val maxSet = dvMods.filter { it.type == "set" }.maxOfOrNull { it.value ?: it.valueString?.toIntOrNull() ?: 0 } ?: 0
        val bonus = dvMods.filter { it.type == "bonus" }.sumOf { it.value ?: it.valueString?.toIntOrNull() ?: 0 }
        val baseDv = maxSet + bonus
        // 2024 PHB Warrior of Shadow Monk Lv 3+: Shadow Arts grants 60 ft. Darkvision (or +60 ft. if you already have Darkvision)
        val isShadowMonk3Plus = char.classes?.any {
            it.classId.equals("monk", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("shadow", ignoreCase = true) == true)
        } == true
        // 2024 PHB Gloom Stalker Ranger Lv 3+: Umbral Sight grants 60 ft. Darkvision (or +60 ft. if you already have Darkvision)
        val isGloomStalker3Plus = char.classes?.any {
            it.classId.equals("ranger", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("gloom", ignoreCase = true) == true)
        } == true
        // 2024 PHB Wild Heart Barbarian Lv 6+ Aspect of the Wilds (Owl): 60 ft. Darkvision (or +60 ft. if you already have Darkvision)
        val hasWildHeartOwl = activeChosenFeatureIds.contains("wildheart-aspect-owl")
        var totalDv = baseDv
        if (isShadowMonk3Plus) totalDv += 60
        if (isGloomStalker3Plus) totalDv += 60
        if (hasWildHeartOwl) totalDv += 60
        return totalDv
    }

    /**
     * Resolves active Condition Immunities and their human-readable source labels (2024 PHB).
     * Shared by GameEngine.resolve (for UI display on ResolvedCombatStats) and CommandDispatcher (TOGGLE_CONDITION enforcement).
     */
    fun resolveConditionImmunities(char: Character): Map<String, String> {
        val immunities = linkedMapOf<String, String>()
        val condIdsLower = (char.conditions ?: emptyArray()).map { it.conditionId.lowercase() }.toSet()
        val isIncapacitated = condIdsLower.any {
            it in setOf("incapacitated", "paralyzed", "stunned", "unconscious", "petrified")
        }
        val isRaging = condIdsLower.contains("raging") ||
            (char.activeModifiers?.any { it.sourceId.equals("rage", ignoreCase = true) } == true)

        val paladinLvl = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
        val isDevotionPaladin7Plus = char.classes?.any {
            it.classId.equals("paladin", ignoreCase = true) && it.level >= 7 &&
                (it.subclassId?.contains("devotion", ignoreCase = true) == true)
        } == true
        val isBerserker6Plus = char.classes?.any {
            it.classId.equals("barbarian", ignoreCase = true) && it.level >= 6 &&
                (it.subclassId?.contains("berserker", ignoreCase = true) == true)
        } == true
        val isLandDruid10Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 10 &&
                (it.subclassId?.contains("land", ignoreCase = true) == true)
        } == true
        val isArchfey10Plus = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 10 &&
                (it.subclassId?.contains("archfey", ignoreCase = true) == true)
        } == true
        val isHeroismConc = char.spells?.any {
            it.isConcentrating && it.spellId.equals("heroism", ignoreCase = true)
        } == true

        if (paladinLvl >= 10 && !isIncapacitated) {
            immunities["frightened"] = "Aura of Courage (Paladin Lv 10+)"
        }
        if (isDevotionPaladin7Plus && !isIncapacitated) {
            immunities["charmed"] = "Aura of Devotion (Devotion Paladin Lv 7+)"
        }
        if (isBerserker6Plus && isRaging) {
            if (!immunities.containsKey("charmed")) immunities["charmed"] = "Mindless Rage (Berserker Lv 6+)"
            if (!immunities.containsKey("frightened")) immunities["frightened"] = "Mindless Rage (Berserker Lv 6+)"
        }
        if (isLandDruid10Plus) {
            immunities["poisoned"] = "Nature's Ward (Land Druid Lv 10+)"
        }
        if (isArchfey10Plus) {
            if (!immunities.containsKey("charmed")) immunities["charmed"] = "Beguiling Defenses (Archfey Warlock Lv 10+)"
        }
        if (isHeroismConc) {
            if (!immunities.containsKey("frightened")) immunities["frightened"] = "Heroism (Concentration)"
        }
        char.activeModifiers?.forEach { am ->
            if (am.modifier.type.equals("condition_immunity", ignoreCase = true) && am.modifier.target.isNotBlank()) {
                val key = am.modifier.target.lowercase()
                if (!immunities.containsKey(key)) immunities[key] = am.sourceName.ifBlank { am.sourceId }
            }
        }
        return immunities
    }

    fun resolveProficiencies(
        char: Character,
        inventory: Array<InventoryItem>,
        catalog: RulesCatalog,
        activeChosenFeatureIds: Set<String> = emptySet()
    ): ResolvedProficiencies {
        val armorList = mutableListOf<ResolvedProficiency>()
        val weaponList = mutableListOf<ResolvedProficiency>()
        val toolList = mutableListOf<ResolvedProficiency>()

        char.manualProficiencies?.armor?.forEach { armorList.add(ResolvedProficiency(it, "Manual", "Armor")) }
        char.manualProficiencies?.weapons?.forEach { weaponList.add(ResolvedProficiency(it, "Manual", "Weapon")) }
        char.manualProficiencies?.tools?.forEach { toolList.add(ResolvedProficiency(it, "Manual", "Tool")) }
        char.proficiencies?.tools?.forEach { toolList.add(ResolvedProficiency(it, "Background", "Tool")) }

        if (activeChosenFeatureIds.contains("cleric-protector")) {
            armorList.add(ResolvedProficiency("Heavy", "Divine Order: Protector", "Armor"))
            weaponList.add(ResolvedProficiency("Martial", "Divine Order: Protector", "Weapon"))
        }
        if (activeChosenFeatureIds.contains("druid-warden")) {
            armorList.add(ResolvedProficiency("Medium", "Primal Order: Warden", "Armor"))
            weaponList.add(ResolvedProficiency("Martial", "Primal Order: Warden", "Weapon"))
        }
        // 2024 PHB: College of Valor Bard (Lv 3+) gains Medium Armor, Shields, and Martial Weapons
        if (char.classes?.any { it.classId == "bard" && it.level >= 3 && (it.subclassId?.contains("valor", ignoreCase = true) == true) } == true) {
            armorList.add(ResolvedProficiency("Medium", "Subclass: College of Valor", "Armor"))
            armorList.add(ResolvedProficiency("Shields", "Subclass: College of Valor", "Armor"))
            weaponList.add(ResolvedProficiency("Martial", "Subclass: College of Valor", "Weapon"))
        }
        // Way of Mercy Monk (Lv 3+): Implements of Mercy grants Herbalism Kit proficiency
        if (char.classes?.any { it.classId == "monk" && it.level >= 3 && (it.subclassId?.contains("mercy", ignoreCase = true) == true) } == true) {
            toolList.add(ResolvedProficiency("Herbalism Kit", "Subclass: Way of Mercy", "Tool"))
        }
        // Assassin Rogue (Lv 3+): Assassin's Tools grants Disguise Kit & Poisoner's Kit proficiencies
        if (char.classes?.any { it.classId == "rogue" && it.level >= 3 && (it.subclassId?.contains("assassin", ignoreCase = true) == true) } == true) {
            toolList.add(ResolvedProficiency("Disguise Kit", "Subclass: Assassin", "Tool"))
            toolList.add(ResolvedProficiency("Poisoner's Kit", "Subclass: Assassin", "Tool"))
        }
        // Chosen Tool Proficiencies from Feature Choices (Crafter, Musician, Battle Master Student of War)
        activeChosenFeatureIds.forEach { chosenId ->
            val toolName = FeatureChoiceRules.TOOL_CHOICE_NAME_MAP[chosenId]
            if (toolName != null) {
                val srcLabel = if (chosenId.startsWith("tool-inst-")) "Feature Choice (Instrument)" else "Feature Choice (Artisan's Tool)"
                toolList.add(ResolvedProficiency(toolName, srcLabel, "Tool"))
            }
        }
        // Grant armor/weapon/tool proficiencies from feats (e.g., Lightly/Moderately/Heavily Armored, Martial Weapon Training, Poisoner)
        char.feats?.forEach { cf ->
            val rf = catalog.feats.find { it.id == cf.id }
            (rf?.modifiers ?: cf.modifiers)?.forEach { mod ->
                val enabled = (mod.value != null && mod.value != 0) || mod.valueString.equals("true", ignoreCase = true)
                if (enabled) {
                    val src = "Feat: ${cf.name}"
                    when (mod.type) {
                        "armor_proficiency" -> armorList.add(ResolvedProficiency(mod.target, src, "Armor"))
                        "weapon_proficiency" -> weaponList.add(ResolvedProficiency(mod.target, src, "Weapon"))
                        "tool_proficiency" -> toolList.add(ResolvedProficiency(mod.target, src, "Tool"))
                    }
                }
            }
        }

        char.classes?.forEach { cls ->
            val ruleClass = catalog.classes.find { it.id == cls.classId }
            if (ruleClass != null) {
                val src = "Class: ${ruleClass.name}"
                ruleClass.armorProficiencies.forEach { armorList.add(ResolvedProficiency(it, src, "Armor")) }
                ruleClass.weaponProficiencies.forEach { weaponList.add(ResolvedProficiency(it, src, "Weapon")) }
                ruleClass.toolProficiencies.forEach { toolList.add(ResolvedProficiency(it, src, "Tool")) }
            }
        }

        inventory.filter { it.equipped && (!it.item.requiresAttunement || it.isAttuned) }.forEach { inv ->
            val src = "Item: ${inv.item.name}"
            inv.item.modifiers.forEach { mod ->
                val enabled = (mod.value != null && mod.value != 0) || mod.valueString.equals("true", ignoreCase = true)
                if (enabled) {
                    when (mod.type) {
                        "armor_proficiency" -> armorList.add(ResolvedProficiency(mod.target, src, "Armor"))
                        "weapon_proficiency" -> weaponList.add(ResolvedProficiency(mod.target, src, "Weapon"))
                        "tool_proficiency" -> toolList.add(ResolvedProficiency(mod.target, src, "Tool"))
                    }
                }
            }
        }

        return ResolvedProficiencies(
            armor = armorList.distinctBy { it.name.lowercase() }.toTypedArray(),
            weapons = weaponList.distinctBy { it.name.lowercase() }.toTypedArray(),
            tools = toolList.distinctBy { it.name.lowercase() }.toTypedArray()
        )
    }

    fun matchesSpecificProficiencyName(itemName: String, profName: String): Boolean {
        val normItem = itemName.lowercase().trim()
        val normProf = profName.lowercase().trim().removeSuffix("s").trim()
        if (normProf.length < 3) return false
        if (normItem == normProf || normItem.removeSuffix("s") == normProf) return true
        // Word-boundary match so "Longsword" matches "Longsword +1" or "Flame Tongue Longsword" without false substrings
        val regex = Regex("""\b${Regex.escape(normProf)}s?\b""")
        return regex.containsMatchIn(normItem)
    }

    fun checkItemProficiency(item: Item, profs: ResolvedProficiencies): Boolean {
        val nameLower = item.name.lowercase()
        val trueNameLower = (item.trueName ?: "").lowercase()
        val typeLower = item.type.lowercase()
        val catLower = item.category.lowercase()
        val tags = item.tags.map { it.lowercase() }

        if (catLower == "armor" || catLower == "shield" || typeLower.contains("armor") || typeLower.contains("shield")) {
            if (profs.armor.any {
                    it.name.equals("all armor", ignoreCase = true) ||
                        matchesSpecificProficiencyName(nameLower, it.name) ||
                        (trueNameLower.isNotBlank() && matchesSpecificProficiencyName(trueNameLower, it.name))
                }
            ) return true
            if ((tags.contains("armor:light") || typeLower.contains("light")) && profs.armor.any { it.name.lowercase().startsWith("light") }) return true
            if ((tags.contains("armor:medium") || typeLower.contains("medium")) && profs.armor.any { it.name.lowercase().startsWith("medium") }) return true
            if ((tags.contains("armor:heavy") || typeLower.contains("heavy")) && profs.armor.any { it.name.lowercase().startsWith("heavy") }) return true
            if ((catLower == "shield" || tags.contains("armor:shield") || typeLower.contains("shield")) && profs.armor.any { it.name.lowercase().startsWith("shield") }) return true
            return false
        }

        if (catLower == "weapon" || typeLower.contains("weapon")) {
            if (profs.weapons.any {
                    it.name.equals("all weapons", ignoreCase = true) ||
                        matchesSpecificProficiencyName(nameLower, it.name) ||
                        (trueNameLower.isNotBlank() && matchesSpecificProficiencyName(trueNameLower, it.name))
                }
            ) return true
            val props = item.properties.map { it.lowercase() }
            val isSimple = tags.contains("weapon:simple") || typeLower.contains("simple")
            val isMartial = tags.contains("weapon:martial") || typeLower.contains("martial")
            if (isSimple && profs.weapons.any { it.name.lowercase().startsWith("simple") }) return true
            if (isMartial) {
                // Full Martial proficiency (exclude restricted strings like "Martial (Light)" or "Martial (Finesse/Light)")
                val hasFullMartial = profs.weapons.any {
                    val n = it.name.lowercase().trim()
                    n == "martial" || n == "martial weapons"
                }
                if (hasFullMartial) return true
                // 2024 Monk: "Martial (Light)" — only Martial Melee weapons with the Light property
                val hasMartialLight = profs.weapons.any {
                    val n = it.name.lowercase()
                    n.contains("martial") && n.contains("light") && !n.contains("finesse")
                }
                // 2024 Monk: Simple weapons + Martial weapons with the Light property (includes Hand Crossbow)
                if (hasMartialLight && props.contains("light")) return true
                // 2024 Rogue: "Martial (Finesse/Light)" — only Martial weapons with Finesse or Light property
                val hasMartialFinesseOrLight = profs.weapons.any {
                    val n = it.name.lowercase()
                    n.contains("martial") && n.contains("finesse")
                }
                if (hasMartialFinesseOrLight && (props.contains("finesse") || props.contains("light"))) return true
            }
            return false
        }

        return true
    }

    fun collectAvailableRiders(
        char: Character,
        knownSpells: Array<KnownSpell>,
        catalog: RulesCatalog,
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Array<CombatRider> {
        val riders = mutableListOf<CombatRider>()

        // Active state flags for strictly connected rider gating
        val isRaging = (char.conditions?.any { it.conditionId.equals("raging", ignoreCase = true) } == true) ||
            (char.activeModifiers?.any { it.sourceId.equals("rage", ignoreCase = true) } == true)
        val isCelestialRevelationActive = char.activeModifiers?.any {
            it.sourceId.equals("celestial-revelation", ignoreCase = true)
        } == true
        val isDivineFavorActive = char.activeModifiers?.any {
            it.sourceId.equals("divine-favor", ignoreCase = true)
        } == true
        val isSacredWeaponActive = char.activeModifiers?.any {
            it.sourceId.equals("sacred-weapon", ignoreCase = true)
        } == true
        val isVowOfEnmityActive = char.activeModifiers?.any {
            it.sourceId.equals("vow-of-enmity", ignoreCase = true)
        } == true
        val activeConcSpell = knownSpells.find { it.isConcentrating }
        val activeConcSpellId = activeConcSpell?.spell?.id?.lowercase()
        val concSlotLevel = (char.proficiencies?.concentrationSlotLevel ?: activeConcSpell?.spell?.level ?: 1)
            .coerceAtLeast(activeConcSpell?.spell?.level ?: 1)

        // 1. Class Riders (filtering mutually exclusive Cleric Blessed Strikes, Battle Master generic duplicate & active-state-gated riders)
        val clericLvlForRiders = char.classes?.find { it.classId.equals("cleric", ignoreCase = true) }?.level ?: 0
        val fighterLvl = char.classes?.find { it.classId.equals("fighter", ignoreCase = true) }?.level ?: 0
        val barbarianLvl = char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0
        val warlockLvl = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }?.level ?: 0
        val rogueLvl = char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }?.level ?: 0
        val rangerLvl = char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }?.level ?: 0
        val supDie = if (fighterLvl >= 18) "1d12" else if (fighterLvl >= 10) "1d10" else "1d8"
        val hasClericDivineStrike = activeChosenFeatureIds.contains("cleric-divine-strike")
        val hasSpecificManeuvers = activeChosenFeatureIds.any { it.startsWith("man-") }
        char.classes?.forEach { cls ->
            val ruleClass = catalog.classes.find { it.id == cls.classId }
            ruleClass?.combatRiders?.filter { cls.level >= it.minLevel }?.forEach { rider ->
                // Rage damage is auto-applied to STR weapon & unarmed attacks while Raging; never expose as a free toggleable rider
                if (rider.id.equals("rider-rage", ignoreCase = true)) return@forEach
                // Consolidate fixed Lv 2 Divine Smite into single dynamic upcastable Divine Smite rider
                if (rider.id.equals("rider-divine-smite-2", ignoreCase = true)) return@forEach
                // Hunter's Mark class rider ONLY appears while actively concentrating on Hunter's Mark
                if (rider.id.equals("rider-hunters-mark", ignoreCase = true) && activeConcSpellId != "hunters-mark") return@forEach

                when {
                    rider.id.equals("rider-hunters-mark", ignoreCase = true) -> {
                        // 2024 PHB Ranger Lv 17 Precise Hunter (Advantage) & Lv 20 Foe Slayer (1d6 -> 1d10)
                        val hmDice = if (rangerLvl >= 20) "1d10" else (rider.dice ?: "1d6")
                        val hmAdv = rangerLvl >= 17
                        val hmLabel = if (hmAdv) "Hunter's Mark (+$hmDice Force & Adv)" else "Hunter's Mark (+$hmDice Force)"
                        riders.add(
                            rider.copy(
                                name = hmLabel,
                                dice = hmDice,
                                grantsAdvantage = hmAdv,
                                source = "Class: ${ruleClass.name}"
                            )
                        )
                    }
                    rider.id.equals("rider-divine-strike", ignoreCase = true) -> {
                        // 2024 PHB Blessed Strikes: Mutually exclusive with Potent Spellcasting; scales to 2d8 at Cleric Lv 14
                        if (!hasClericDivineStrike) return@forEach
                        val upgradedDie = if (clericLvlForRiders >= 14) "2d8" else "1d8"
                        riders.add(
                            rider.copy(
                                name = "Blessed Strikes: Divine Strike (+$upgradedDie Radiant/Necrotic)",
                                dice = upgradedDie,
                                source = "Class: ${ruleClass.name}"
                            )
                        )
                    }
                    rider.id.equals("rider-divine-smite", ignoreCase = true) -> {
                        riders.add(
                            rider.copy(
                                name = "Divine Smite (+2d8+ Radiant)",
                                dice = "2d8",
                                damageType = "radiant",
                                appliesTo = "melee_damage",
                                consumesSlotLevel = 1,
                                source = "Class: ${ruleClass.name}"
                            )
                        )
                    }
                    rider.id.equals("rider-bardic-inspiration", ignoreCase = true) -> {
                        riders.add(
                            rider.copy(
                                consumesResourceId = "bardic-inspiration",
                                source = "Class: ${ruleClass.name}"
                            )
                        )
                    }
                    else -> {
                        riders.add(rider.copy(source = "Class: ${ruleClass.name}"))
                    }
                }
            }
            if (!cls.subclassId.isNullOrBlank()) {
                val sub = catalog.subclasses.find { it.id == cls.subclassId }
                sub?.combatRiders?.filter { cls.level >= it.minLevel }?.forEach { rider ->
                    if (rider.id.equals("rider-maneuver", ignoreCase = true) && hasSpecificManeuvers) return@forEach
                    // Rage-gated Barbarian subclass riders (Zealot Divine Fury, Berserker Frenzy) require active Rage
                    if ((rider.id.equals("rider-divine-fury", ignoreCase = true) || rider.id.equals("rider-frenzy", ignoreCase = true)) && !isRaging) {
                        return@forEach
                    }
                    // Channel Divinity-gated Paladin subclass riders require USE_RESOURCE("channel-divinity-paladin")
                    if (rider.id.equals("rider-sacred-weapon", ignoreCase = true) && !isSacredWeaponActive) return@forEach
                    if (rider.id.equals("rider-vow-of-enmity", ignoreCase = true) && !isVowOfEnmityActive) return@forEach
                    // 2024 PHB Hunter Ranger Lv 3 Hunter's Prey: Colossus Slayer only appears when selected (not Horde Breaker)
                    if (rider.id.equals("rider-colossus-slayer", ignoreCase = true) && activeChosenFeatureIds.contains("hunter-horde-breaker")) return@forEach

                    val resolvedSubRider = when (rider.id.lowercase()) {
                        "rider-assassinate" -> rider.copy(
                            name = "Assassinate (+Rogue Lv & Round-1 Adv)",
                            grantsAdvantage = true,
                            source = "Subclass: ${sub.name}"
                        )
                        "rider-sacred-weapon" -> rider.copy(
                            formula = "cha_mod_min_1",
                            source = "Subclass: ${sub.name}"
                        )
                        "rider-frenzy" -> {
                            val frenzyDice = if (cls.level >= 16) "4d6" else if (cls.level >= 9) "3d6" else "2d6"
                            rider.copy(
                                name = "Frenzy (+$frenzyDice while Raging & Reckless)",
                                dice = frenzyDice,
                                source = "Subclass: ${sub.name}"
                            )
                        }
                        "rider-hand-of-harm" -> rider.copy(
                            name = "Hand of Harm (+Martial Arts Die + WIS Necrotic)",
                            dice = null,
                            diceFormula = "martial_arts_die",
                            formula = "wis_mod",
                            consumesResourceId = "ki-points",
                            source = "Subclass: ${sub.name}"
                        )
                        "rider-psionic-strike" -> {
                            val psiDie = if (cls.level >= 17) "1d12" else if (cls.level >= 11) "1d10" else if (cls.level >= 5) "1d8" else "1d6"
                            rider.copy(
                                name = "Psionic Strike (+$psiDie + INT Force)",
                                dice = psiDie,
                                formula = "int_mod",
                                consumesResourceId = "psionic-energy-dice-fighter",
                                source = "Subclass: ${sub.name}"
                            )
                        }
                        "rider-dreadful-strikes" -> {
                            val dsDie = if (cls.level >= 11) "1d6" else "1d4"
                            rider.copy(
                                name = "Dreadful Strikes (+$dsDie Psychic)",
                                dice = dsDie,
                                source = "Subclass: ${sub.name}"
                            )
                        }
                        "rider-dread-ambusher" -> {
                            val daDice = if (cls.level >= 11) "2d8" else "2d6"
                            rider.copy(
                                name = "Dreadful Strike (+$daDice Psychic)",
                                dice = daDice,
                                consumesResourceId = "dread-ambusher",
                                source = "Subclass: ${sub.name}"
                            )
                        }
                        "rider-maneuver" -> rider.copy(
                            name = "Combat Superiority Maneuver (+$supDie)",
                            dice = supDie,
                            consumesResourceId = "superiority-dice",
                            source = "Subclass: ${sub.name}"
                        )
                        else -> rider.copy(source = "Subclass: ${sub.name}")
                    }
                    riders.add(resolvedSubRider)
                }
            }
        }

        // 1b. Selected Feature Choice & 2024 Core Class / Feat Utility Riders
        if (isRaging && activeChosenFeatureIds.contains("wildheart-power-ram")) {
            riders.add(
                CombatRider(
                    id = "rider-wildheart-ram",
                    name = "Power of the Wilds: Ram (Knock Target Prone)",
                    source = "Subclass: Path of the Wild Heart",
                    appliesTo = "melee_damage",
                    description = "While Raging, knocking a Large or smaller creature Prone on melee hit"
                )
            )
        }
        val isWildMagicSorcRider = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("wild", ignoreCase = true) == true)
        } == true
        if (isWildMagicSorcRider) {
            riders.add(
                CombatRider(
                    id = "rider-tides-of-chaos",
                    name = "Tides of Chaos (Gain Advantage, Recharges on Surge)",
                    source = "Subclass: Wild Magic Sorcery",
                    grantsAdvantage = true,
                    appliesTo = "d20_test",
                    consumesResourceId = "tides-of-chaos"
                )
            )
        }
        if (fighterLvl >= 2) {
            riders.add(
                CombatRider(
                    id = "rider-tactical-mind",
                    name = "Tactical Mind (+1d10 to Failed Ability Check)",
                    source = "Class: Fighter",
                    dice = "1d10",
                    appliesTo = "ability_check",
                    consumesResourceId = "second-wind"
                )
            )
        }
        if (fighterLvl >= 9) {
            riders.add(
                CombatRider(
                    id = "rider-indomitable",
                    name = "Indomitable (+$fighterLvl to Saving Throw)",
                    source = "Class: Fighter",
                    formula = "class_level",
                    appliesTo = "save",
                    consumesResourceId = "indomitable"
                )
            )
        }
        if (rogueLvl >= 20) {
            riders.add(
                CombatRider(
                    id = "rider-stroke-of-luck",
                    name = "Stroke of Luck (Turn d20 into 20)",
                    source = "Class: Rogue",
                    appliesTo = "d20_test",
                    consumesResourceId = "stroke-of-luck"
                )
            )
        }
        if (char.feats?.any { it.id.equals("lucky", ignoreCase = true) } == true) {
            riders.add(
                CombatRider(
                    id = "rider-lucky",
                    name = "Lucky (Spend Luck Point for Advantage)",
                    source = "Feat: Lucky",
                    grantsAdvantage = true,
                    appliesTo = "d20_test",
                    consumesResourceId = "luck-points"
                )
            )
        }
        val bmStrMod = floor((char.str - 10) / 2.0).toInt()
        val bmDexMod = floor((char.dex - 10) / 2.0).toInt()
        val bmPb = Leveling.calculateProficiencyBonus((char.classes?.sumOf { it.level } ?: char.level).coerceAtLeast(1))
        val manDc = 8 + bmPb + max(bmStrMod, bmDexMod)
        if (activeChosenFeatureIds.contains("man-precision")) {
            riders.add(CombatRider("man-precision", "Maneuver: Precision Attack (+$supDie To-Hit)", "Fighter (Battle Master)", dice = supDie, appliesTo = "attack_roll", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-trip")) {
            riders.add(CombatRider("man-trip", "Maneuver: Trip Attack (+$supDie, STR DC $manDc Prone)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-menacing")) {
            riders.add(CombatRider("man-menacing", "Maneuver: Menacing Attack (+$supDie, WIS DC $manDc Frightened)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-pushing")) {
            riders.add(CombatRider("man-pushing", "Maneuver: Pushing Attack (+$supDie, STR DC $manDc Push 15 ft.)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-feinting")) {
            riders.add(CombatRider("man-feinting", "Maneuver: Feinting Attack (Adv + $supDie)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", grantsAdvantage = true, consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-disarming")) {
            riders.add(CombatRider("man-disarming", "Maneuver: Disarming Attack (+$supDie, STR DC $manDc Disarm)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-goading")) {
            riders.add(CombatRider("man-goading", "Maneuver: Goading Attack (+$supDie, WIS DC $manDc Taunt)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-distracting-strike")) {
            riders.add(CombatRider("man-distracting-strike", "Maneuver: Distracting Strike (+$supDie, Next Ally Adv)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-maneuvering-attack")) {
            riders.add(CombatRider("man-maneuvering-attack", "Maneuver: Maneuvering Attack (+$supDie, Ally ½ Move)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "weapon_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-lunging-attack")) {
            riders.add(CombatRider("man-lunging-attack", "Maneuver: Lunging Attack (+$supDie after BA Dash)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "melee_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-sweeping-attack")) {
            riders.add(CombatRider("man-sweeping-attack", "Maneuver: Sweeping Attack (+$supDie Cleave 5 ft.)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "melee_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-riposte")) {
            riders.add(CombatRider("man-riposte", "Maneuver: Riposte (Reaction Attack +$supDie)", "Fighter (Battle Master)", dice = supDie, damageType = "weapon", appliesTo = "melee_damage", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-ambush")) {
            riders.add(CombatRider("man-ambush", "Maneuver: Ambush (+$supDie to Stealth / Initiative)", "Fighter (Battle Master)", dice = supDie, appliesTo = "d20_test", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-tactical-assessment")) {
            riders.add(CombatRider("man-tactical-assessment", "Maneuver: Tactical Assessment (+$supDie Inv/Hist/Ins)", "Fighter (Battle Master)", dice = supDie, appliesTo = "ability_check", consumesResourceId = "superiority-dice"))
        }
        if (activeChosenFeatureIds.contains("man-commanding-presence")) {
            riders.add(CombatRider("man-commanding-presence", "Maneuver: Commanding Presence (+$supDie Intim/Perf/Pers)", "Fighter (Battle Master)", dice = supDie, appliesTo = "ability_check", consumesResourceId = "superiority-dice"))
        }
        if (barbarianLvl >= 9) {
            val brutalDice = if (barbarianLvl >= 17) "2d10" else "1d10"
            riders.add(CombatRider("rider-brutal-strike", "Brutal Strike (+$brutalDice, Forgo Reckless Adv)", "Class: Barbarian", dice = brutalDice, damageType = "weapon", appliesTo = "weapon_damage"))
        }
        if (activeChosenFeatureIds.contains("inv-eldritch-smite") && warlockLvl >= 5) {
            val pactSlotLvl = if (warlockLvl >= 9) 5 else ((warlockLvl + 1) / 2).coerceIn(1, 5)
            val smiteDice = "${1 + pactSlotLvl}d8"
            riders.add(CombatRider("inv-eldritch-smite", "Eldritch Smite (+$smiteDice Force & Prone)", "Eldritch Invocation", dice = smiteDice, damageType = "force", appliesTo = "weapon_damage", consumesSlotLevel = pactSlotLvl))
        }
        if (activeChosenFeatureIds.contains("inv-lifedrinker") && warlockLvl >= 9) {
            riders.add(CombatRider("inv-lifedrinker", "Lifedrinker (+1d6 Necrotic/Radiant)", "Eldritch Invocation", dice = "1d6", damageType = "necrotic", appliesTo = "melee_damage"))
        }
        if (activeChosenFeatureIds.contains("druid-primal-strike")) {
            val druidLvl = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }?.level ?: 7
            val pDie = if (druidLvl >= 15) "2d8" else "1d8"
            riders.add(CombatRider("druid-primal-strike", "Elemental Fury: Primal Strike (+$pDie Elemental)", "Class: Druid", dice = pDie, damageType = "fire", appliesTo = "weapon_damage"))
        }
        val monkLvlForRiders = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0
        if (monkLvlForRiders >= 5) {
            val pbForRiders = Leveling.calculateProficiencyBonus(char.level.coerceAtLeast(1))
            val wisModForRiders = floor((char.wis - 10) / 2.0).toInt()
            val stunDc = 8 + pbForRiders + wisModForRiders
            riders.add(
                CombatRider(
                    id = "rider-stunning-strike",
                    name = "Stunning Strike (1 Focus • CON DC $stunDc, 1/Turn)",
                    source = "Class: Monk",
                    appliesTo = "melee_damage",
                    consumesResourceId = "ki-points"
                )
            )
        }
        if (activeChosenFeatureIds.contains("mm-empowered")) {
            riders.add(CombatRider("mm-empowered", "Metamagic: Empowered Spell (1 SP • Reroll Lowest Dice)", "Class: Sorcerer", appliesTo = "spell_damage", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-quickened")) {
            riders.add(CombatRider("mm-quickened", "Metamagic: Quickened Spell (2 SP • Bonus Action)", "Class: Sorcerer", appliesTo = "spell_cast", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-twinned")) {
            riders.add(CombatRider("mm-twinned", "Metamagic: Twinned Spell (1 SP • +1 Target)", "Class: Sorcerer", appliesTo = "spell_cast", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-heightened")) {
            riders.add(CombatRider("mm-heightened", "Metamagic: Heightened Spell (2 SP • Save Disadv)", "Class: Sorcerer", appliesTo = "spell_save", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-seeking")) {
            riders.add(CombatRider("mm-seeking", "Metamagic: Seeking Spell (1 SP • Reroll Spell Attack)", "Class: Sorcerer", grantsAdvantage = true, appliesTo = "spell_attack_roll", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-subtle")) {
            riders.add(CombatRider("mm-subtle", "Metamagic: Subtle Spell (1 SP • No V/S/M)", "Class: Sorcerer", appliesTo = "spell_cast", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-careful")) {
            riders.add(CombatRider("mm-careful", "Metamagic: Careful Spell (1 SP • Allies 0 Dmg)", "Class: Sorcerer", appliesTo = "spell_save", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-transmuted")) {
            riders.add(CombatRider("mm-transmuted", "Metamagic: Transmuted Spell (1 SP • Swap Element)", "Class: Sorcerer", appliesTo = "spell_damage", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-distant")) {
            riders.add(CombatRider("mm-distant", "Metamagic: Distant Spell (1 SP • 2× Range)", "Class: Sorcerer", appliesTo = "spell_cast", consumesResourceId = "sorcery-points"))
        }
        if (activeChosenFeatureIds.contains("mm-extended")) {
            riders.add(CombatRider("mm-extended", "Metamagic: Extended Spell (1 SP • 2× Dur. + Conc. Adv)", "Class: Sorcerer", appliesTo = "spell_cast", consumesResourceId = "sorcery-points"))
        }
        // Batch 5 Subclass Riders: Soulknife Psi-Bolstered Knack, Fiend Dark One's Own Luck, War Cleric Guided Strike, Trickery Cleric Invoke Duplicity
        val soulknifeCls = char.classes?.find { it.classId.equals("rogue", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("soulknife", ignoreCase = true) == true) }
        if (soulknifeCls != null) {
            val psiDie = if (soulknifeCls.level >= 17) "1d12" else if (soulknifeCls.level >= 11) "1d10" else if (soulknifeCls.level >= 5) "1d8" else "1d6"
            riders.add(
                CombatRider(
                    id = "rider-psi-bolstered-knack",
                    name = "Psi-Bolstered Knack (+$psiDie Skill Check)",
                    source = "Subclass: Soulknife",
                    dice = psiDie,
                    appliesTo = "skill",
                    consumesResourceId = "psionic-energy-dice-rogue"
                )
            )
        }
        val fiendWarlock6Plus = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("fiend", ignoreCase = true) == true)
        } == true
        if (fiendWarlock6Plus) {
            riders.add(
                CombatRider(
                    id = "rider-dark-ones-own-luck",
                    name = "Dark One's Own Luck (+1d10 Check/Save)",
                    source = "Subclass: Fiend Patron",
                    dice = "1d10",
                    appliesTo = "d20_test",
                    consumesResourceId = "dark-ones-own-luck"
                )
            )
        }
        val isWarCleric3PlusForRiders = char.classes?.any {
            it.classId.equals("cleric", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("war", ignoreCase = true) == true)
        } == true
        if (isWarCleric3PlusForRiders) {
            riders.add(
                CombatRider(
                    id = "rider-guided-strike",
                    name = "Guided Strike (+10 To-Hit • Channel Divinity)",
                    source = "Subclass: War Domain",
                    formula = "flat_10",
                    appliesTo = "attack_roll",
                    consumesResourceId = "channel-divinity-cleric"
                )
            )
        }
        val isInvokeDuplicityActive = char.activeModifiers?.any {
            it.sourceId.equals("invoke-duplicity", ignoreCase = true) ||
                it.modifier.target.equals("invoke_duplicity", ignoreCase = true)
        } == true
        if (isInvokeDuplicityActive) {
            riders.add(
                CombatRider(
                    id = "rider-invoke-duplicity",
                    name = "Invoke Duplicity (Advantage vs Target within 5 ft. of Illusion)",
                    source = "Subclass: Trickery Domain",
                    grantsAdvantage = true,
                    appliesTo = "attack_roll"
                )
            )
        }
        // Batch 5b Subclass Riders: Evoker Overchannel, Stars Druid Cosmic Omen, GOO Warlock Psychic Spells
        val isEvoker14PlusForRiders = char.classes?.any {
            it.classId.equals("wizard", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("evoker", ignoreCase = true) == true)
        } == true
        if (isEvoker14PlusForRiders) {
            riders.add(
                CombatRider(
                    id = "rider-overchannel",
                    name = "Overchannel (1/LR Free • Maximize Lv 1–5 Spell Dice)",
                    source = "Subclass: Evoker",
                    appliesTo = "spell_damage",
                    consumesResourceId = "overchannel"
                )
            )
        }
        val isStarsDruid6PlusForRiders = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("stars", ignoreCase = true) == true)
        } == true
        if (isStarsDruid6PlusForRiders) {
            riders.add(
                CombatRider(
                    id = "rider-cosmic-omen",
                    name = "Cosmic Omen: Weal (+1d6 D20 Test)",
                    source = "Subclass: Circle of the Stars",
                    dice = "1d6",
                    appliesTo = "d20_test",
                    consumesResourceId = "cosmic-omen"
                )
            )
        }
        val isGooWarlock3PlusForRiders = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("greatoldone", ignoreCase = true) == true)
        } == true
        if (isGooWarlock3PlusForRiders) {
            riders.add(
                CombatRider(
                    id = "rider-goo-psychic-spells",
                    name = "Psychic Spells (Convert Enchantment/Illusion Damage to Psychic)",
                    source = "Subclass: Great Old One Patron",
                    damageType = "psychic",
                    appliesTo = "spell_damage"
                )
            )
        }
        val hasExplicitGiantChoice = activeChosenFeatureIds.contains("giant-fire") ||
            activeChosenFeatureIds.contains("giant-frost") ||
            activeChosenFeatureIds.contains("giant-hill") ||
            activeChosenFeatureIds.contains("giant-stone") ||
            activeChosenFeatureIds.contains("giant-storm") ||
            activeChosenFeatureIds.contains("giant-cloud")
        val hasGoliathFire = activeChosenFeatureIds.contains("giant-fire") ||
            (!hasExplicitGiantChoice && (char.raceId.equals("goliath-fire", ignoreCase = true) ||
                char.traits?.any { it.id.equals("fires-burn", ignoreCase = true) } == true))
        val hasGoliathFrost = activeChosenFeatureIds.contains("giant-frost") ||
            (!hasExplicitGiantChoice && (char.raceId.equals("goliath-frost", ignoreCase = true) ||
                char.traits?.any { it.id.equals("frosts-chill", ignoreCase = true) } == true))
        val hasGoliathHill = activeChosenFeatureIds.contains("giant-hill") ||
            (!hasExplicitGiantChoice && (char.raceId.equals("goliath-hill", ignoreCase = true) ||
                char.traits?.any { it.id.equals("hills-tumble", ignoreCase = true) } == true))
        val hasGoliathChoice = hasExplicitGiantChoice || hasGoliathFire || hasGoliathFrost || hasGoliathHill
        if (hasGoliathFire) {
            riders.add(CombatRider("rider-giant-fire", "Giant Ancestry: Fire's Burn (+1d10 Fire)", "Species: Goliath", dice = "1d10", damageType = "fire", appliesTo = "attack_damage", consumesResourceId = "giant-ancestry"))
        }
        if (hasGoliathFrost) {
            riders.add(CombatRider("rider-giant-frost", "Giant Ancestry: Frost's Chill (+1d6 Cold & -10 ft.)", "Species: Goliath", dice = "1d6", damageType = "cold", appliesTo = "attack_damage", consumesResourceId = "giant-ancestry"))
        }
        if (hasGoliathHill) {
            riders.add(CombatRider("rider-giant-hill", "Giant Ancestry: Hill's Tumble (Auto-Prone Large or Smaller)", "Species: Goliath", appliesTo = "attack_damage", consumesResourceId = "giant-ancestry"))
        }
        val hasAasimarRevelation = (char.raceId.startsWith("aasimar", ignoreCase = true) || char.traits?.any { it.id.equals("celestial-revelation", ignoreCase = true) } == true) && char.level >= 3
        if (hasAasimarRevelation && isCelestialRevelationActive) {
            val isShroud = activeChosenFeatureIds.contains("aasimar-shroud")
            val revType = if (isShroud) "necrotic" else "radiant"
            val revLabel = revType.replaceFirstChar { it.uppercase() }
            riders.add(CombatRider("rider-celestial-revelation", "Celestial Revelation (+PB $revLabel, 1/Turn)", "Species: Aasimar", formula = "proficiency", damageType = revType, appliesTo = "damage"))
        }

        // 2. Feat Riders
        val charFeatIdsForRiders = (char.feats?.map { it.id.lowercase() } ?: emptyList()).toSet()
        char.feats?.forEach { cf ->
            val rf = catalog.feats.find { it.id == cf.id }
            rf?.combatRiders?.forEach {
                riders.add(it.copy(source = "Feat: ${rf.name}"))
            }
        }
        if (charFeatIdsForRiders.contains("charger") && riders.none { it.id.equals("rider-charger", ignoreCase = true) }) {
            riders.add(
                CombatRider(
                    id = "rider-charger",
                    name = "Charge Attack (+1d8)",
                    source = "Feat: Charger",
                    dice = "1d8",
                    damageType = "weapon",
                    appliesTo = "melee_damage"
                )
            )
        }
        if (charFeatIdsForRiders.contains("mage-slayer")) {
            riders.add(
                CombatRider(
                    id = "rider-guarded-mind",
                    name = "Guarded Mind (1/SR: Auto-Succeed INT/WIS/CHA Save)",
                    source = "Feat: Mage Slayer",
                    appliesTo = "save",
                    consumesResourceId = "mage-slayer-guarded-mind"
                )
            )
        }
        if (charFeatIdsForRiders.contains("boon-fate")) {
            riders.add(
                CombatRider(
                    id = "rider-boon-fate",
                    name = "Boon of Fate (+2d4 D20 Test)",
                    source = "Epic Boon: Fate",
                    dice = "2d4",
                    appliesTo = "d20_test",
                    consumesResourceId = "boon-fate"
                )
            )
        }
        if (charFeatIdsForRiders.contains("boon-combat-prowess")) {
            riders.add(
                CombatRider(
                    id = "rider-boon-combat-prowess",
                    name = "Boon of Combat Prowess (1/Turn: Turn Missed Attack into Hit)",
                    source = "Epic Boon: Combat Prowess",
                    appliesTo = "attack_roll"
                )
            )
        }

        // 3. Trait Riders (deduplicate against chosen Goliath / Aasimar riders)
        char.traits?.forEach { ct ->
            val rt = catalog.traits.find { it.id == ct.id }
            rt?.combatRiders?.forEach { tr ->
                if (hasGoliathChoice && (tr.id.contains("fires-burn", ignoreCase = true) || tr.id.contains("frosts-chill", ignoreCase = true))) return@forEach
                if (hasAasimarRevelation && (tr.id.contains("heavenly-wings", ignoreCase = true) || tr.id.contains("necrotic-shroud", ignoreCase = true) || tr.id.contains("radiant-soul", ignoreCase = true))) return@forEach
                riders.add(tr.copy(source = "Trait: ${rt.name}"))
            }
        }

        // 4. Active / Prepared Spell Riders (deduplicate against class Hunter's Mark & Divine Smite; gate leveled Concentration buff riders on active Concentration!)
        val hasClassHuntersMark = riders.any { it.id.equals("rider-hunters-mark", ignoreCase = true) }
        val hasClassDivineSmite = riders.any { it.id.equals("rider-divine-smite", ignoreCase = true) }
        knownSpells.filter { it.prepared || it.isConcentrating }.forEach { ks ->
            ks.spell.mechanics?.rider?.let { spRider ->
                if (spRider.id.equals("spell-hunters-mark", ignoreCase = true) && hasClassHuntersMark) return@let
                if (spRider.id.equals("spell-divine-smite", ignoreCase = true)) {
                    if (hasClassDivineSmite) return@let
                    // Ensure spell Divine Smite enforces melee/unarmed & consumes a Level 1+ spell slot!
                    riders.add(
                        spRider.copy(
                            source = "Spell: ${ks.spell.name}",
                            appliesTo = "melee_damage",
                            consumesSlotLevel = spRider.consumesSlotLevel ?: 1
                        )
                    )
                    return@let
                }
                // Connected Non-Concentration Buff Rule: Divine Favor (1 min) ONLY appears after casting Divine Favor!
                if (spRider.id.equals("spell-divine-favor", ignoreCase = true) && !isDivineFavorActive) {
                    return@let
                }
                // Connected Concentration Rule: Leveled Concentration buffs without a per-attack slot cost (Hex, Hunter's Mark,
                // Bless, Conjure Minor Elementals, Fount of Moonlight, Crusader's Mantle, Elemental Weapon) ONLY appear while concentrating!
                if (ks.spell.level > 0 && ks.spell.isConcentration && spRider.consumesSlotLevel == null && !ks.isConcentrating) {
                    return@let
                }
                // Dynamic upcast scaling for active Concentration damage riders
                val resolvedRider = when (ks.spell.id.lowercase()) {
                    "hunters-mark" -> {
                        val hmDice = if (rangerLvl >= 20) "1d10" else (spRider.dice ?: "1d6")
                        val hmAdv = rangerLvl >= 17
                        val hmLabel = if (hmAdv) "Hunter's Mark (+$hmDice Force & Adv)" else "Hunter's Mark (+$hmDice Force)"
                        spRider.copy(
                            name = hmLabel,
                            dice = hmDice,
                            grantsAdvantage = hmAdv,
                            source = "Spell: ${ks.spell.name}"
                        )
                    }
                    "conjure-minor-elementals" -> {
                        val upLevels = (concSlotLevel - 4).coerceAtLeast(0)
                        val scaledDice = "${2 + upLevels}d8"
                        spRider.copy(
                            name = "Conjure Minor Elementals (+$scaledDice Elemental)",
                            dice = scaledDice,
                            source = "Spell: ${ks.spell.name}"
                        )
                    }
                    "elemental-weapon" -> {
                        val scaledDice = when {
                            concSlotLevel >= 7 -> "3d4"
                            concSlotLevel >= 5 -> "2d4"
                            else -> "1d4"
                        }
                        spRider.copy(
                            name = "Elemental Weapon (+$scaledDice Elemental)",
                            dice = scaledDice,
                            source = "Spell: ${ks.spell.name}"
                        )
                    }
                    else -> spRider.copy(source = "Spell: ${ks.spell.name}")
                }
                riders.add(resolvedRider)
            }
        }

        // 4b. Active Concentration spells that grant an on-hit rider but aren't seeded with mechanics.rider
        if (activeConcSpellId == "bestow-curse") {
            riders.add(
                CombatRider(
                    id = "conc-bestow-curse",
                    name = "Bestow Curse (+1d8 Necrotic)",
                    source = "Spell: Bestow Curse",
                    dice = "1d8",
                    damageType = "necrotic",
                    appliesTo = "damage"
                )
            )
        }
        val isReduceVariant = char.activeModifiers?.any {
            it.sourceId.equals("enlargereduce", ignoreCase = true) &&
                it.modifier.target.equals("reduce_str_disadv", ignoreCase = true)
        } == true
        if (activeConcSpellId == "enlargereduce" && !isReduceVariant) {
            riders.add(
                CombatRider(
                    id = "conc-enlarge",
                    name = "Enlarge (+1d4 Weapon Damage)",
                    source = "Spell: Enlarge/Reduce",
                    dice = "1d4",
                    damageType = "weapon",
                    appliesTo = "weapon_damage"
                )
            )
        }

        return riders.distinctBy { it.id }.toTypedArray()
    }

    fun buildCausalTriggerMatrix(
        char: Character,
        inventory: Array<InventoryItem>,
        classFeatures: Array<RuleClassFeature>,
        availableRiders: Array<CombatRider>,
        catalog: RulesCatalog,
        masteredWeaponIds: Set<String> = emptySet(),
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Array<CausalTriggerInfo> {
        val triggers = mutableListOf<CausalTriggerInfo>()

        // 1. Equipped Weapon Masteries (2024 Rules — requires proficiency AND being in masteredWeaponIds!)
        inventory.filter { it.equipped && it.isProficient && !it.item.weaponMastery.isNullOrBlank() && masteredWeaponIds.contains(it.item.id) }.forEach { inv ->
            val m = inv.item.weaponMastery!!
            val effect = when (m.lowercase()) {
                "graze" -> "On a missed attack roll, automatically deals damage equal to your Attack Ability Modifier (min 0)."
                "vex" -> "On a hit, grants you Advantage on your next attack roll against that target before the end of your next turn."
                "topple" -> "On a hit, forces target to make a CON Save (DC 8 + PB + Attack Mod) or fall Prone."
                "sap" -> "On a hit, target has Disadvantage on its next attack roll before the start of your next turn."
                "push" -> "On a hit, pushes target up to 10 ft. straight away (Large or smaller)."
                "slow" -> "On a hit, reduces target's Speed by 10 ft. until the start of your next turn."
                "nick" -> "When attacking with a Light weapon, allows your extra Light attack as part of the Attack action instead of a Bonus Action (1/turn)."
                "cleave" -> "On a melee hit, once per turn make an attack against a second creature within 5 ft. and within reach (weapon dice only, no positive ability mod)."
                else -> "Triggers 2024 Weapon Mastery effect on attack."
            }
            triggers.add(
                CausalTriggerInfo(
                    id = "mastery-${inv.item.id}",
                    sourceType = "Weapon Mastery",
                    sourceName = "${inv.item.name} ($m)",
                    triggerCondition = when {
                        m.equals("Graze", ignoreCase = true) -> "On Weapon Miss"
                        m.equals("Nick", ignoreCase = true) -> "On Light Weapon Attack"
                        else -> "On Weapon Hit"
                    },
                    effectSummary = effect
                )
            )
        }

        // 1b. Equipped & Attuned Magic Item Mechanics (Resistances, Immunities, Advantage, Extra Damage, Granted Spells)
        inventory.filter { it.equipped && (!it.item.requiresAttunement || it.isAttuned) && it.item.mechanics != null }.forEach { inv ->
            val mech = inv.item.mechanics!!
            val itemName = if (!inv.isIdentified && inv.item.isMagical) inv.item.name else (inv.item.trueName ?: inv.item.name)
            mech.advantageOn.forEach { adv ->
                triggers.add(
                    CausalTriggerInfo(
                        id = "item-adv-${inv.item.id}-${adv.lowercase()}",
                        sourceType = "Magic Item",
                        sourceName = itemName,
                        triggerCondition = "On $adv",
                        effectSummary = "Grants Advantage on $adv while equipped."
                    )
                )
            }
            if (mech.resistances.isNotEmpty()) {
                triggers.add(
                    CausalTriggerInfo(
                        id = "item-res-${inv.item.id}",
                        sourceType = "Magic Item",
                        sourceName = itemName,
                        triggerCondition = "When Taking Damage",
                        effectSummary = "Damage Resistance: ${mech.resistances.joinToString(", ")}"
                    )
                )
            }
            if (mech.immunities.isNotEmpty()) {
                triggers.add(
                    CausalTriggerInfo(
                        id = "item-imm-${inv.item.id}",
                        sourceType = "Magic Item",
                        sourceName = itemName,
                        triggerCondition = "When Taking Damage",
                        effectSummary = "Damage Immunity: ${mech.immunities.joinToString(", ")}"
                    )
                )
            }
        }

        // 2. Feat Triggers
        char.feats?.forEach { cf ->
            when (cf.id) {
                "savage-attacker" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-savage-attacker",
                        sourceType = "Feat",
                        sourceName = "Savage Attacker",
                        triggerCondition = "On Weapon Damage Roll",
                        effectSummary = "Automatically rolls weapon damage dice twice and uses the higher total."
                    )
                )
                "great-weapon-master" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-gwm",
                        sourceType = "Feat",
                        sourceName = "Great Weapon Master",
                        triggerCondition = "On Heavy Weapon Attack / Critical Hit",
                        effectSummary = "Adds +Proficiency Bonus to Heavy weapon damage, and triggers Hew (1 Bonus Action Melee Attack) on a Critical Hit."
                    )
                )
                "alert" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-alert",
                        sourceType = "Feat",
                        sourceName = "Alert",
                        triggerCondition = "On Initiative Roll",
                        effectSummary = "Automatically adds +Proficiency Bonus to Initiative."
                    )
                )
                "healer" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-healer",
                        sourceType = "Feat",
                        sourceName = "Healer",
                        triggerCondition = "On Healing Dice Roll",
                        effectSummary = "Automatically rerolls any 1s rolled on healing dice."
                    )
                )
                "tavern-brawler" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-tavern-brawler",
                        sourceType = "Feat",
                        sourceName = "Tavern Brawler",
                        triggerCondition = "On Unarmed Strike",
                        effectSummary = "Upgrades Unarmed Strike damage die to 1d4 + STR and automatically rerolls 1s on damage."
                    )
                )
                "tough" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-tough",
                        sourceType = "Feat",
                        sourceName = "Tough",
                        triggerCondition = "Passive / On Level Up",
                        effectSummary = "Automatically increases Maximum HP by +2 per character level (+${char.level * 2} HP)."
                    )
                )
                "magic-initiate" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-magic-initiate",
                        sourceType = "Feat",
                        sourceName = "Magic Initiate",
                        triggerCondition = "On Casting Chosen Level 1 Spell",
                        effectSummary = "Grants 2 swappable Cantrips + 1 Level 1 Spell with 1 Free Cast per Long Rest (0 spell slots expended)."
                    )
                )
                "war-caster" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-war-caster",
                        sourceType = "Feat",
                        sourceName = "War Caster",
                        triggerCondition = "On Concentration CON Saving Throw",
                        effectSummary = "Automatically grants Advantage on Constitution saving throws made to maintain Concentration."
                    )
                )
                "heavy-armor-master" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-heavy-armor-master",
                        sourceType = "Feat",
                        sourceName = "Heavy Armor Master",
                        triggerCondition = "On Taking Physical Damage in Heavy Armor",
                        effectSummary = "Automatically reduces incoming Bludgeoning, Piercing, and Slashing damage by your Proficiency Bonus."
                    )
                )
                "fey-touched" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-fey-touched",
                        sourceType = "Feat",
                        sourceName = "Fey-Touched",
                        triggerCondition = "Always Prepared (1/LR Free Cast)",
                        effectSummary = "Auto-prepares Misty Step + 1 chosen Level 1 Divination/Enchantment spell, each castable once per Long Rest without a spell slot."
                    )
                )
                "shadow-touched" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-shadow-touched",
                        sourceType = "Feat",
                        sourceName = "Shadow-Touched",
                        triggerCondition = "Always Prepared (1/LR Free Cast)",
                        effectSummary = "Auto-prepares Invisibility + 1 chosen Level 1 Illusion/Necromancy spell, each castable once per Long Rest without a spell slot."
                    )
                )
                "ritual-caster" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-ritual-caster",
                        sourceType = "Feat",
                        sourceName = "Ritual Caster",
                        triggerCondition = "Always Prepared Rituals",
                        effectSummary = "Prepares Level 1 Ritual spells equal to your Proficiency Bonus (0 prep cost) + Quick Ritual 1/Long Rest."
                    )
                )
                "telekinetic" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-telekinetic",
                        sourceType = "Feat",
                        sourceName = "Telekinetic",
                        triggerCondition = "Bonus Action / Cantrip",
                        effectSummary = "Grants invisible Mage Hand (+30 ft. range) and a Bonus Action Telekinetic Shove (STR save)."
                    )
                )
                "telepathic" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-telepathic",
                        sourceType = "Feat",
                        sourceName = "Telepathic",
                        triggerCondition = "Always Prepared (1/LR Free Cast)",
                        effectSummary = "60 ft. telepathy and auto-prepares Detect Thoughts with 1 Free Cast per Long Rest."
                    )
                )
                "dual-wielder" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-dual-wielder",
                        sourceType = "Feat",
                        sourceName = "Dual Wielder",
                        triggerCondition = "After Attacking with a Light Weapon",
                        effectSummary = "Enhanced Dual Wielding (2024): Make a Bonus Action attack with a different non-Two-Handed melee weapon; draw/stow two weapons at once."
                    )
                )
                "piercer" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-piercer",
                        sourceType = "Feat",
                        sourceName = "Piercer",
                        triggerCondition = "On Piercing Hit / Critical Hit",
                        effectSummary = "Once per turn reroll 1 Piercing damage die; automatically adds +1 extra weapon damage die on Piercing Critical Hits."
                    )
                )
                "slasher" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-slasher",
                        sourceType = "Feat",
                        sourceName = "Slasher",
                        triggerCondition = "On Slashing Hit / Critical Hit",
                        effectSummary = "Reduces target Speed by 10 ft. on a Slashing hit; Critical Hits impose Disadvantage on target's attacks until your next turn."
                    )
                )
                "elemental-adept" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-elemental-adept",
                        sourceType = "Feat",
                        sourceName = "Elemental Adept",
                        triggerCondition = "On Chosen Elemental Spell Damage",
                        effectSummary = "Spells of your chosen element ignore Resistance and automatically treat rolled 1s on damage dice as 2s."
                    )
                )
                "spell-sniper" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-spell-sniper",
                        sourceType = "Feat",
                        sourceName = "Spell Sniper",
                        triggerCondition = "On Spell Attack Roll",
                        effectSummary = "2024 PHB: Ignores Half/Three-Quarters Cover, no Disadvantage in melee, and increases range by +60 ft. (for spells with range >= 10 ft.)."
                    )
                )
                "polearm-master" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-polearm-master",
                        sourceType = "Feat",
                        sourceName = "Polearm Master",
                        triggerCondition = "With Equipped Polearm",
                        effectSummary = "Adds a Bonus Action 1d4 Bludgeoning Butt-Strike and grants Reaction attacks when enemies enter your reach."
                    )
                )
                "fighting-style-blind-fighting" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-blind-fighting",
                        sourceType = "Fighting Style",
                        sourceName = "Blind Fighting",
                        triggerCondition = "Passive Sense",
                        effectSummary = "You have Blindsight out to 10 feet."
                    )
                )
                "crossbow-expert" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-crossbow-expert",
                        sourceType = "Feat",
                        sourceName = "Crossbow Expert",
                        triggerCondition = "With Crossbows / Light Crossbow Off-Hand",
                        effectSummary = "Ignores Loading, no Disadvantage firing in melee, and adds your ability modifier to off-hand Light/Hand Crossbow Bonus Action damage."
                    )
                )
                "shield-master" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-shield-master",
                        sourceType = "Feat",
                        sourceName = "Shield Master",
                        triggerCondition = "With Equipped Shield / On DEX Save",
                        effectSummary = "Shield Bash (Prone or Push 5 ft. on melee hit) and Interpose Shield (Reaction: take 0 damage on successful DEX saves for half)."
                    )
                )
                "defensive-duelist" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-defensive-duelist",
                        sourceType = "Feat",
                        sourceName = "Defensive Duelist",
                        triggerCondition = "Reaction When Hit by Melee Attack",
                        effectSummary = "While holding a Finesse weapon, use your Reaction to add +Proficiency Bonus to AC against melee attacks until the start of your next turn."
                    )
                )
                "fighting-style-interception" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-fs-interception",
                        sourceType = "Fighting Style",
                        sourceName = "Interception",
                        triggerCondition = "Reaction When Adjacent Ally Is Hit",
                        effectSummary = "Reduce damage dealt to an ally within 5 ft. by 1d10 + Proficiency Bonus (use the Interception action roller)."
                    )
                )
                "fighting-style-protection" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-fs-protection",
                        sourceType = "Fighting Style",
                        sourceName = "Protection",
                        triggerCondition = "Reaction When Adjacent Ally Is Attacked (Shield)",
                        effectSummary = "Impose Disadvantage on attack rolls against an ally within 5 ft. until the start of your next turn while wielding a Shield."
                    )
                )
                "musician" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-musician",
                        sourceType = "Origin Feat",
                        sourceName = "Musician (Encouraging Song)",
                        triggerCondition = "After Short or Long Rest",
                        effectSummary = "Play a musical instrument to grant Heroic Inspiration to a number of allies equal to your Proficiency Bonus."
                    )
                )
                "crafter" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-crafter",
                        sourceType = "Origin Feat",
                        sourceName = "Crafter (Discount & Fast Crafting)",
                        triggerCondition = "Shopping / Long Rest Crafting",
                        effectSummary = "20% discount on nonmagical items and craft one adventuring gear item after a Long Rest (lasts until your next Long Rest)."
                    )
                )
                "crusher" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-crusher",
                        sourceType = "Feat",
                        sourceName = "Crusher",
                        triggerCondition = "On Bludgeoning Hit / Critical Hit",
                        effectSummary = "Move a creature 5 ft. on a Bludgeoning hit (1/turn); Critical Hits grant Advantage on all attacks against the target until the start of your next turn."
                    )
                )
                "mage-slayer" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-mage-slayer",
                        sourceType = "Feat",
                        sourceName = "Mage Slayer",
                        triggerCondition = "Concentration Breaker / Guarded Mind (1/SR)",
                        effectSummary = "Creatures you damage have Disadvantage on Concentration saves; 1/Short Rest auto-succeed a failed INT, WIS, or CHA saving throw."
                    )
                )
                "inspiring-leader" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-inspiring-leader",
                        sourceType = "Feat",
                        sourceName = "Inspiring Leader",
                        triggerCondition = "After Short or Long Rest",
                        effectSummary = "Grant yourself and up to 6 allies Temporary HP equal to Character Level + WIS or CHA modifier."
                    )
                )
                "chef" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-chef",
                        sourceType = "Feat",
                        sourceName = "Chef",
                        triggerCondition = "Short Rest Meal / Bonus Action Treats",
                        effectSummary = "Allies regain +1d8 extra HP when spending Hit Dice on a Short Rest; craft PB treats per Long Rest (+PB Temp HP each)."
                    )
                )
                "sharpshooter" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-sharpshooter",
                        sourceType = "Feat",
                        sourceName = "Sharpshooter",
                        triggerCondition = "On Ranged Weapon Attacks",
                        effectSummary = "Ignores Half and Three-Quarters Cover; no Disadvantage at long range or when firing within 5 ft. of an enemy."
                    )
                )
                "sentinel" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-sentinel",
                        sourceType = "Feat",
                        sourceName = "Sentinel",
                        triggerCondition = "Opportunity Attacks (Reaction)",
                        effectSummary = "Reaction attack when an adjacent enemy Disengages or attacks an ally; Opportunity Attack hits reduce target Speed to 0."
                    )
                )
                "grappler" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-grappler",
                        sourceType = "Feat",
                        sourceName = "Grappler",
                        triggerCondition = "Unarmed Strike / While Grappling",
                        effectSummary = "Punch & Grab (damage + Grapple on 1 Unarmed hit 1/turn), Advantage on attacks against grappled targets, and full Speed while dragging."
                    )
                )
                "skulker" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-skulker",
                        sourceType = "Feat",
                        sourceName = "Skulker",
                        triggerCondition = "10 ft. Blindsight / Stealth & Ranged Misses",
                        effectSummary = "Gain 10 ft. Blindsight, Advantage on Stealth checks to Hide during combat, and missed ranged attacks don't reveal your location."
                    )
                )
                "mounted-combatant" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-mounted-combatant",
                        sourceType = "Feat",
                        sourceName = "Mounted Combatant",
                        triggerCondition = "While Mounted",
                        effectSummary = "Advantage on melee attacks vs unmounted creatures smaller than your mount; redirect attacks targeting your mount and grant mount Evasion on DEX saves."
                    )
                )
                "actor" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-actor",
                        sourceType = "Feat",
                        sourceName = "Actor",
                        triggerCondition = "While Disguised / Mimicking",
                        effectSummary = "Advantage on Deception and Performance checks to pass yourself off as someone else, and mimic voices/sounds heard for 1 minute."
                    )
                )
                "athlete" -> triggers.add(
                    CausalTriggerInfo(
                        id = "feat-athlete",
                        sourceType = "Feat",
                        sourceName = "Athlete",
                        triggerCondition = "Climbing / Standing / Jumping",
                        effectSummary = "Climb Speed equal to Walking Speed, stand from Prone using only 5 ft. of movement, and running jumps need only 5 ft. of movement."
                    )
                )
                "boon-combat-prowess" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-combat-prowess",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Combat Prowess",
                        triggerCondition = "On Missed Attack Roll (1/Turn)",
                        effectSummary = "Select the Combat Prowess rider to turn any missed attack roll into an automatic Hit once per turn."
                    )
                )
                "boon-dimensional-travel" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-dimensional-travel",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Dimensional Travel",
                        triggerCondition = "Immediately After Attack or Magic Action",
                        effectSummary = "Teleport up to 30 ft. to an unoccupied space you can see immediately after taking the Attack or Magic action."
                    )
                )
                "boon-energy-resistance" -> {
                    val picks = activeChosenFeatureIds.filter { it.startsWith("boon-res:") }
                        .map { it.removePrefix("boon-res:").replaceFirstChar { c -> c.uppercase() } }
                        .ifEmpty { listOf("Fire", "Cold") }
                    triggers.add(
                        CausalTriggerInfo(
                            id = "epic-boon-energy-resistance",
                            sourceType = "Epic Boon",
                            sourceName = "Boon of Energy Resistance",
                            triggerCondition = "Passive / Reaction Redirect (Swappable on LR)",
                            effectSummary = "Automatic Resistance to ${picks.joinToString(" & ")} damage; Reaction when taking chosen damage to redirect 2d12 + CON energy damage within 60 ft."
                        )
                    )
                }
                "boon-fate" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-fate",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Fate",
                        triggerCondition = "On Any D20 Test (1/Initiative or Rest)",
                        effectSummary = "Add or subtract 2d4 to any D20 Test within 60 ft. (select the Boon of Fate rider in the Roll Composer)."
                    )
                )
                "boon-fortitude" -> {
                    val conModBf = max(1, floor((char.con - 10) / 2.0).toInt())
                    triggers.add(
                        CausalTriggerInfo(
                            id = "epic-boon-fortitude",
                            sourceType = "Epic Boon",
                            sourceName = "Boon of Fortitude",
                            triggerCondition = "Max HP (+40) & On Regaining HP",
                            effectSummary = "+40 Maximum HP and automatically adds +$conModBf (CON mod) extra HP whenever you regain Hit Points."
                        )
                    )
                }
                "boon-irresistible-offense" -> {
                    val topScore = max(char.str, char.dex)
                    triggers.add(
                        CausalTriggerInfo(
                            id = "epic-boon-irresistible-offense",
                            sourceType = "Epic Boon",
                            sourceName = "Boon of Irresistible Offense",
                            triggerCondition = "B/P/S Attacks & Natural 20 Attack Rolls",
                            effectSummary = "Your Bludgeoning, Piercing, and Slashing damage ignores Resistance; rolling a Natural 20 automatically adds +$topScore (STR/DEX score) extra damage."
                        )
                    )
                }
                "boon-recovery" -> {
                    val brUsed = (char.usedSpellSlots?.slots?.get("free:boon-recovery") ?: 0) > 0
                    triggers.add(
                        CausalTriggerInfo(
                            id = "epic-boon-recovery",
                            sourceType = "Epic Boon",
                            sourceName = "Boon of Recovery (Last Stand + 10d10 Pool)",
                            triggerCondition = "On Dropping to 0 HP (1/LR) / Bonus Action Pool",
                            effectSummary = if (brUsed) "Last Stand used this Long Rest. 10d10 Recover Vitality pool tracked in Resources."
                            else "Last Stand Ready: Dropping to 0 HP automatically restores ${max(1, char.hpMax / 2)} HP (½ Max HP) instead of 0! Plus 10d10 heal pool.",
                            isActive = !brUsed
                        )
                    )
                }
                "boon-speed" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-speed",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Speed",
                        triggerCondition = "Passive (+30 ft.) & Bonus Action Escape Artist",
                        effectSummary = "+30 ft. Speed and Bonus Action Escape Artist to Disengage and automatically end Grappled & Restrained."
                    )
                )
                "boon-spell-recall" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-spell-recall",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Spell Recall",
                        triggerCondition = "On Casting a Level 1–4 Spell",
                        effectSummary = "Automatically rolls 1d4 on Level 1–4 spell casts and logs a heads-up reminder whenever d4 matches the spell level (slot not expended)."
                    )
                )
                "boon-night-spirit" -> {
                    val shadowyOn = char.activeModifiers?.any { it.sourceId.equals("shadowy-form", ignoreCase = true) } == true
                    triggers.add(
                        CausalTriggerInfo(
                            id = "epic-boon-night-spirit",
                            sourceType = "Epic Boon",
                            sourceName = "Boon of the Night Spirit",
                            triggerCondition = "Dim Light / Darkness (Shadowy Form)",
                            effectSummary = "Bonus Action to become Invisible in Dim Light/Darkness and gain automatic Resistance to all damage except Psychic & Radiant.",
                            isActive = shadowyOn
                        )
                    )
                }
                "boon-truesight" -> triggers.add(
                    CausalTriggerInfo(
                        id = "epic-boon-truesight",
                        sourceType = "Epic Boon",
                        sourceName = "Boon of Truesight",
                        triggerCondition = "Passive Sense",
                        effectSummary = "You have Truesight out to 60 feet (see in darkness, invisibility, illusions, and into the Ethereal Plane)."
                    )
                )
            }
        }
        if (activeChosenFeatureIds.contains("fs-protection") && triggers.none { it.id == "feat-fs-protection" }) {
            triggers.add(
                CausalTriggerInfo(
                    id = "feat-fs-protection",
                    sourceType = "Fighting Style",
                    sourceName = "Protection",
                    triggerCondition = "Reaction When Adjacent Ally Is Attacked (Shield)",
                    effectSummary = "Impose Disadvantage on attack rolls against an ally within 5 ft. until the start of your next turn while wielding a Shield."
                )
            )
        }

        // 3. Species Trait Triggers
        val raceId = char.raceId.lowercase()
        val traitIds = (char.traits?.map { it.id.lowercase() } ?: emptyList()).toSet()
        if (raceId.startsWith("halfling") || traitIds.any { it.contains("lucky") }) {
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-halfling-lucky",
                    sourceType = "Species Trait",
                    sourceName = "Halfling Lucky",
                    triggerCondition = "On Natural 1 (Any d20 Test)",
                    effectSummary = "Automatically rerolls any Natural 1 rolled on an Attack, Ability Check, or Saving Throw."
                )
            )
        }
        if (raceId.startsWith("halfling") || traitIds.contains("brave")) {
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-halfling-brave",
                    sourceType = "Species Trait",
                    sourceName = "Brave (Halfling)",
                    triggerCondition = "On Saving Throws vs Frightened",
                    effectSummary = "You have Advantage on Saving Throws you make to avoid or end the Frightened condition."
                )
            )
        }
        if (raceId.startsWith("elf") || traitIds.contains("fey-ancestry")) {
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-elf-fey-ancestry",
                    sourceType = "Species Trait",
                    sourceName = "Fey Ancestry (Elf)",
                    triggerCondition = "On Saving Throws vs Charmed",
                    effectSummary = "You have Advantage on Saving Throws you make to avoid or end the Charmed condition, and magic can't put you to sleep."
                )
            )
        }
        if (raceId.startsWith("dwarf") || traitIds.contains("stonecunning")) {
            val scActive = char.activeModifiers?.any { it.sourceId.equals("stonecunning", ignoreCase = true) } == true
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-dwarf-stonecunning",
                    sourceType = "Species Trait",
                    sourceName = "Stonecunning (Dwarf)",
                    triggerCondition = "Bonus Action (PB/Long Rest)",
                    effectSummary = if (scActive) "ACTIVE: 60 ft. Tremorsense on stone surfaces (10 min)." else "Activate in Resources to gain 60 ft. Tremorsense on stone surfaces for 10 minutes (PB/LR).",
                    isActive = scActive
                )
            )
        }
        if ((raceId.startsWith("goliath") || traitIds.contains("large-form")) && char.level >= 5) {
            val lfActive = char.activeModifiers?.any { it.sourceId.equals("large-form", ignoreCase = true) } == true
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-goliath-large-form",
                    sourceType = "Species Trait",
                    sourceName = "Large Form (Goliath Lv 5+)",
                    triggerCondition = "Bonus Action (1/Long Rest)",
                    effectSummary = if (lfActive) "ACTIVE: Size Large (2× carry), +10 ft. Speed, and Advantage on STR checks." else "Activate in Resources to become Large (+10 ft. Speed, STR check Advantage, 2× carry) for 10 min (1/LR).",
                    isActive = lfActive
                )
            )
        }
        if ((raceId.startsWith("dragonborn") || traitIds.contains("draconic-flight")) && char.level >= 5) {
            val dfActive = char.activeModifiers?.any { it.sourceId.equals("draconic-flight", ignoreCase = true) } == true
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-dragonborn-flight",
                    sourceType = "Species Trait",
                    sourceName = "Draconic Flight (Dragonborn Lv 5+)",
                    triggerCondition = "Bonus Action (1/Long Rest)",
                    effectSummary = if (dfActive) "ACTIVE: Spectral wings grant Fly Speed equal to your Walking Speed." else "Activate in Resources to sprout spectral wings (Fly Speed = Walking Speed) for 10 min (1/LR).",
                    isActive = dfActive
                )
            )
        }
        if ((raceId.startsWith("aasimar") || traitIds.contains("inner-radiance")) && char.level >= 3 && activeChosenFeatureIds.contains("aasimar-radiance")) {
            val crActive = char.activeModifiers?.any { it.sourceId.equals("celestial-revelation", ignoreCase = true) } == true
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-aasimar-inner-radiance",
                    sourceType = "Species Trait",
                    sourceName = "Inner Radiance (Aasimar)",
                    triggerCondition = "End of Turn While Celestial Revelation Active",
                    effectSummary = "Shed 10 ft. Bright Light and deal Radiant damage equal to your Proficiency Bonus to every creature within 10 ft. (use Inner Radiance Aura action).",
                    isActive = crActive
                )
            )
        }
        if (raceId.startsWith("gnome") || traitIds.any { it.contains("gnomish-cunning") }) {
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-gnomish-cunning",
                    sourceType = "Species Trait",
                    sourceName = "Gnomish Cunning",
                    triggerCondition = "On INT / WIS / CHA Saving Throw",
                    effectSummary = "Automatically grants Advantage on Intelligence, Wisdom, and Charisma saving throws."
                )
            )
        }
        if (raceId.startsWith("dwarf") || traitIds.any { it.contains("dwarven-resilience") }) {
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-dwarven-resilience",
                    sourceType = "Species Trait",
                    sourceName = "Dwarven Resilience",
                    triggerCondition = "On Taking Poison Damage",
                    effectSummary = "Automatically halves incoming Poison damage and grants Advantage against the Poisoned condition."
                )
            )
        }
        if (raceId.contains("orc") || traitIds.any { it.contains("relentless-endurance") }) {
            val used = (char.usedSpellSlots?.slots?.get("free:relentless-endurance") ?: 0) > 0
            triggers.add(
                CausalTriggerInfo(
                    id = "trait-relentless-endurance",
                    sourceType = "Species Trait",
                    sourceName = "Relentless Endurance",
                    triggerCondition = "On Dropping to 0 HP (1/Long Rest)",
                    effectSummary = if (used) "Used this Long Rest." else "Ready: Automatically drops you to 1 HP instead of 0 HP when taking lethal damage.",
                    isActive = !used
                )
            )
        }

        // 4. Class & Subclass Feature Triggers
        char.classes?.forEach { cls ->
            when (cls.classId) {
                "paladin" -> {
                    if (cls.level >= 2) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "class-divine-smite",
                                sourceType = "Class Feature",
                                sourceName = "Divine Smite",
                                triggerCondition = "On Melee Weapon Hit",
                                effectSummary = "Stackable Combat Rider: Expend a spell slot to add +2d8 (+1d8/slot level) Radiant damage (doubled on Critical Hit)."
                            )
                        )
                    }
                    if (cls.level >= 6) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "class-aura-of-protection",
                                sourceType = "Class Feature",
                                sourceName = "Aura of Protection",
                                triggerCondition = "On Any Saving Throw",
                                effectSummary = "Automatically adds your Charisma modifier (min +1) to all 6 Saving Throws and Concentration checks."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("ancients", ignoreCase = true) == true && cls.level >= 7) {
                        triggers.add(CausalTriggerInfo("subclass-aura-warding", "Class Feature", "Aura of Warding (Ancients Lv 7+)", "Passive Aura (10 ft.)", "You and allies in your aura have Resistance to Necrotic, Psychic, and Radiant damage."))
                    }
                    if (cls.subclassId?.contains("ancients", ignoreCase = true) == true && cls.level >= 15) {
                        val usUsed = (char.usedSpellSlots?.slots?.get("free:undying-sentinel") ?: 0) > 0
                        val usHeal = min(char.hpMax, cls.level * 3)
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-undying-sentinel",
                                sourceType = "Class Feature",
                                sourceName = "Undying Sentinel (Ancients Lv 15+)",
                                triggerCondition = "On Dropping to 0 HP (1/Long Rest)",
                                effectSummary = if (usUsed) "Used this Long Rest." else "Ready: Automatically drop to $usHeal HP (3× Paladin Lv) instead of 0 HP when reduced to 0 HP.",
                                isActive = !usUsed
                            )
                        )
                    }
                    if (cls.subclassId?.contains("glory", ignoreCase = true) == true && cls.level >= 7) {
                        triggers.add(CausalTriggerInfo("subclass-aura-alacrity", "Class Feature", "Aura of Alacrity (Glory Lv 7+)", "Passive Aura", "Your Speed increases by +10 ft. automatically while not Incapacitated."))
                    }
                    if (cls.subclassId?.contains("devotion", ignoreCase = true) == true && cls.level >= 7) {
                        triggers.add(CausalTriggerInfo("subclass-aura-devotion", "Class Feature", "Aura of Devotion (Devotion Lv 7+)", "Passive Aura (10 ft.)", "You and allies in your aura have Immunity to the Charmed condition."))
                    }
                    if (cls.subclassId?.contains("vengeance", ignoreCase = true) == true && cls.level >= 7) {
                        triggers.add(CausalTriggerInfo("subclass-relentless-avenger", "Class Feature", "Relentless Avenger (Vengeance Lv 7+)", "On Opportunity Attack Hit", "Target's Speed becomes 0 until end of turn, and you can move up to half your Speed without provoking OAs."))
                    }
                }
                "rogue" -> {
                    triggers.add(
                        CausalTriggerInfo(
                            id = "class-sneak-attack",
                            sourceType = "Class Feature",
                            sourceName = "Sneak Attack (${ceil(cls.level / 2.0).toInt()}d6)",
                            triggerCondition = "On Finesse or Ranged Weapon Hit",
                            effectSummary = "Stackable Combat Rider: Adds +${ceil(cls.level / 2.0).toInt()}d6 damage once per turn (doubled on Critical Hit)."
                        )
                    )
                    if (cls.level >= 7) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "class-reliable-talent",
                                sourceType = "Class Feature",
                                sourceName = "Reliable Talent",
                                triggerCondition = "On Proficient Skill / Tool Check",
                                effectSummary = "Any d20 roll of 9 or lower on a proficient skill check is automatically elevated to 10."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("thief", ignoreCase = true) == true && cls.level >= 3) {
                        triggers.add(CausalTriggerInfo("subclass-thief-fast-hands", "Class Feature", "Fast Hands & Second-Story Work (Thief)", "Bonus Action / Climb", "Use Cunning Action for Sleight of Hand or Magic/Utilize actions; gain Climb Speed = Walking Speed."))
                        if (cls.level >= 13) {
                            triggers.add(CausalTriggerInfo("subclass-thief-umd", "Class Feature", "Use Magic Device (Thief Lv 13+)", "Attunement & Scrolls", "You can attune to up to 4 magic items simultaneously (4/4 Attunement cap)."))
                        }
                    }
                }
                "barbarian" -> {
                    val isRaging = (char.activeModifiers?.any { it.sourceId == "rage" } == true)
                    triggers.add(
                        CausalTriggerInfo(
                            id = "class-rage",
                            sourceType = "Class Feature",
                            sourceName = "Rage",
                            triggerCondition = "While Raging (Melee Attacks / Physical Damage / STR Tests)",
                            effectSummary = "Grants Advantage on STR Checks & Saves, halves Bludgeoning/Piercing/Slashing damage, and adds Rage Damage rider.",
                            isActive = isRaging
                        )
                    )
                    if (cls.subclassId?.contains("wildheart", ignoreCase = true) == true && cls.level >= 3) {
                        val whPick = activeChosenFeatureIds.find { it.startsWith("wildheart-") } ?: "wildheart-bear"
                        val whSummary = when (whPick) {
                            "wildheart-eagle" -> "While Raging, take Disengage and Dash as a single Bonus Action."
                            "wildheart-wolf" -> "While Raging, allies have Advantage on melee attacks against enemies within 5 ft. of you."
                            else -> "Bear (2024 PHB): While Raging, Resistance to all damage types except Force, Necrotic, Psychic, and Radiant."
                        }
                        triggers.add(CausalTriggerInfo("subclass-wildheart", "Class Feature", "Rage of the Wilds (Wild Heart)", "While Raging", whSummary))
                    }
                    if (cls.subclassId?.contains("worldtree", ignoreCase = true) == true && cls.level >= 3) {
                        triggers.add(CausalTriggerInfo("subclass-worldtree", "Class Feature", "Vitality of the Tree (World Tree)", "On Entering Rage / Start of Turn", "Entering Rage grants ${cls.level} Temp HP; at start of each turn while Raging, grant an ally Temp HP (d6s = Rage Dmg Bonus)."))
                    }
                }
                "fighter" -> {
                    if (cls.subclassId?.contains("champion", ignoreCase = true) == true && cls.level >= 3) {
                        val range = if (cls.level >= 15) "18–20" else "19–20"
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-improved-critical",
                                sourceType = "Class Feature",
                                sourceName = "Improved Critical (Champion)",
                                triggerCondition = "On Weapon Attack d20 Roll ($range)",
                                effectSummary = "Weapon attacks automatically score a Critical Hit (doubling all damage dice) on a roll of $range."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("champion", ignoreCase = true) == true && cls.level >= 18) {
                        val conModTr = floor((char.con - 10) / 2.0).toInt()
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-survivor",
                                sourceType = "Class Feature",
                                sourceName = "Survivor (Champion Lv 18+)",
                                triggerCondition = "Death Saves & Start of Turn (≤ ½ HP)",
                                effectSummary = "Automatic Advantage on Death Saving Throws (18–20 counts as 20), and regain ${max(1, 5 + conModTr)} HP (5 + CON) at the start of each turn while Bloodied."
                            )
                        )
                    }
                }
                "cleric" -> {
                    if (cls.subclassId?.contains("life", ignoreCase = true) == true && cls.level >= 3) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-disciple-of-life",
                                sourceType = "Class Feature",
                                sourceName = "Disciple of Life (Life Domain)",
                                triggerCondition = "On Casting a Leveled Healing Spell",
                                effectSummary = "Automatically adds +(2 + Spell Slot Level) bonus HP to any leveled healing spell."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("life", ignoreCase = true) == true && cls.level >= 6) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-blessed-healer",
                                sourceType = "Class Feature",
                                sourceName = "Blessed Healer (Life Domain Lv 6+)",
                                triggerCondition = "On Healing Another Creature with a Spell",
                                effectSummary = "You also regain +(2 + Spell Slot Level) HP whenever you cast a leveled healing spell on another creature."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("life", ignoreCase = true) == true && cls.level >= 17) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-supreme-healing",
                                sourceType = "Class Feature",
                                sourceName = "Supreme Healing (Life Domain Lv 17+)",
                                triggerCondition = "On Casting Any Healing Spell",
                                effectSummary = "Automatically uses the maximum possible value for every healing die rolled by your spells."
                            )
                        )
                    }
                    if (cls.subclassId?.contains("war", ignoreCase = true) == true && cls.level >= 3) {
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-guided-strike",
                                sourceType = "Class Feature",
                                sourceName = "Guided Strike (War Domain)",
                                triggerCondition = "On Missed Attack Roll (Channel Divinity)",
                                effectSummary = "Spend 1 Channel Divinity to add +10 to an attack roll."
                            )
                        )
                    }
                }
                "druid" -> {
                    if (cls.subclassId?.contains("stars", ignoreCase = true) == true && cls.level >= 14) {
                        val inStarryForm = char.proficiencies?.activeCompanionId?.startsWith("starry-", ignoreCase = true) == true
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-full-of-stars",
                                sourceType = "Class Feature",
                                sourceName = "Full of Stars (Circle of the Stars Lv 14+)",
                                triggerCondition = "While in Starry Form",
                                effectSummary = "Automatically gain Resistance to Bludgeoning, Piercing, and Slashing damage while your Starry Form is active.",
                                isActive = inStarryForm
                            )
                        )
                    }
                }
                "warlock" -> {
                    if (cls.subclassId?.contains("archfey", ignoreCase = true) == true && cls.level >= 10) {
                        triggers.add(CausalTriggerInfo("subclass-beguiling-defenses", "Class Feature", "Beguiling Defenses (Archfey Lv 10+)", "Passive / Reaction", "Immune to the Charmed condition; can turn charm attempts back on the caster."))
                    }
                    if (cls.subclassId?.contains("greatoldone", ignoreCase = true) == true && cls.level >= 3) {
                        triggers.add(CausalTriggerInfo("subclass-psychic-spells", "Class Feature", "Psychic Spells (Great Old One Lv 3+)", "On Enchantment/Illusion Spells", "Cast Enchantment/Illusion Warlock spells without V/S components and optionally convert their damage type to Psychic."))
                    }
                    if (cls.subclassId?.contains("celestial", ignoreCase = true) == true && cls.level >= 14) {
                        val svUsed = (char.usedSpellSlots?.slots?.get("free:searing-vengeance") ?: 0) > 0
                        triggers.add(
                            CausalTriggerInfo(
                                id = "subclass-searing-vengeance",
                                sourceType = "Class Feature",
                                sourceName = "Searing Vengeance (Celestial Lv 14+)",
                                triggerCondition = "Start of Death Save (1/Long Rest)",
                                effectSummary = if (svUsed) "Used this Long Rest." else "Ready: Regain ${max(1, char.hpMax / 2)} HP (½ Max HP) and deal 2d8 + CHA Radiant AoE (Blinding enemies within 30 ft.).",
                                isActive = !svUsed
                            )
                        )
                    }
                }
                "wizard" -> {
                    if (cls.subclassId?.contains("abjurer", ignoreCase = true) == true && cls.level >= 3) {
                        val intModTr = floor((char.int - 10) / 2.0).toInt()
                        val wardMax = (cls.level * 2) + max(0, intModTr)
                        val curWard = (char.proficiencies?.arcaneWardHp ?: wardMax).coerceIn(0, wardMax)
                        triggers.add(CausalTriggerInfo("subclass-arcane-ward", "Class Feature", "Arcane Ward (Abjurer)", "When Taking Damage / Casting Abjuration", "Ward ($curWard/$wardMax HP) absorbs incoming damage before Temp HP/HP and recharges +2×Slot Level on leveled Abjuration casts."))
                        if (cls.level >= 10) {
                            triggers.add(CausalTriggerInfo("subclass-spell-breaker", "Class Feature", "Spell Breaker (Abjurer Lv 10+)", "Counterspell & Dispel Magic", "Counterspell & Dispel Magic are always prepared; add PB to ability checks with them, and failed Counterspell doesn't expend its slot (heads-up reminder)."))
                        }
                        if (cls.level >= 14) {
                            triggers.add(CausalTriggerInfo("subclass-spell-resistance", "Class Feature", "Spell Resistance (Abjurer Lv 14+)", "Against All Spells", "Advantage on Saving Throws against spells and Resistance to the damage of spells."))
                        }
                    }
                    if (cls.subclassId?.contains("diviner", ignoreCase = true) == true && cls.level >= 3) {
                        val pDice = char.proficiencies?.portentDice ?: emptyArray()
                        val diceStr = if (pDice.isNotEmpty()) "[${pDice.joinToString(", ")}]" else "None (Roll on Long Rest)"
                        triggers.add(CausalTriggerInfo("subclass-portent", "Class Feature", "Portent (Diviner)", "Replace Any d20 Roll", "Stored Portent Dice: $diceStr. Select in Roll Composer to replace any d20 test."))
                        if (cls.level >= 6) {
                            triggers.add(CausalTriggerInfo("subclass-expert-divination", "Class Feature", "Expert Divination (Diviner Lv 6+)", "On Casting Lv 2+ Divination Spell", "Logs a heads-up reminder to manually recover 1 expended spell slot of a lower level (up to Level 5)."))
                        }
                    }
                    if (cls.subclassId?.contains("evoker", ignoreCase = true) == true && cls.level >= 14) {
                        triggers.add(CausalTriggerInfo("subclass-overchannel", "Class Feature", "Overchannel (Evoker Lv 14+)", "On Lv 1–5 Wizard Damage Spell (1/LR)", "Select the Overchannel rider to maximize all rolled damage dice of a Level 1–5 Wizard spell."))
                    }
                    if (cls.subclassId?.contains("illusion", ignoreCase = true) == true && cls.level >= 3) {
                        val lv6Note = if (cls.level >= 6) " Lv 6 Phantasmal Creatures: Summon Beast & Summon Fey always prepared (1/LR Free Cast each)." else ""
                        val lv10Note = if (cls.level >= 10) " Lv 10 Illusory Self: 1/SR Reaction to turn a hit into a miss." else ""
                        triggers.add(CausalTriggerInfo("subclass-improved-illusions", "Class Feature", "Improved Illusions (Illusionist)", "On Illusion Spells", "No Verbal components on Illusion spells, +60 ft. range on Illusion spells (10+ ft.), and Bonus Action Minor Illusion.$lv6Note$lv10Note"))
                    }
                }
            }
        }

        // 5. Active Spell Riders (Bless, Guidance, Hex, Hunter's Mark)
        availableRiders.filter { it.source.startsWith("Spell:") }.forEach { spRider ->
            triggers.add(
                CausalTriggerInfo(
                    id = "spell-rider-${spRider.id}",
                    sourceType = "Active Spell",
                    sourceName = spRider.name,
                    triggerCondition = "On ${spRider.appliesTo.replace("_", " ")}",
                    effectSummary = "Available in Action Composer: Adds ${spRider.dice ?: spRider.formula ?: ""} ${spRider.damageType ?: "bonus"}."
                )
            )
        }

        return triggers.toTypedArray()
    }

    fun buildActionCatalog(
        char: Character,
        effModMap: Map<String, Int>,
        pb: Int,
        inventory: Array<InventoryItem>,
        knownSpells: Array<KnownSpell>,
        spellcastingStats: Array<ResolvedSpellcastingStats>,
        availableRiders: Array<CombatRider>,
        spellGrantSlots: Array<SpellGrantSlot>,
        modSources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext,
        catalog: RulesCatalog,
        masteredWeaponIds: Set<String> = emptySet(),
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Array<ResolvedAttackAction> {
        val actions = mutableListOf<ResolvedAttackAction>()
        val strMod = effModMap["str"] ?: 0
        val dexMod = effModMap["dex"] ?: 0
        val intMod = effModMap["int"] ?: 0
        val wisMod = effModMap["wis"] ?: 0
        val chaMod = effModMap["cha"] ?: 0
        val exhPenalty = char.exhaustion * 2

        val hasSavageAttacker = char.feats?.any { it.id == "savage-attacker" } == true
        val hasGwm = char.feats?.any { it.id == "great-weapon-master" } == true
        val hasHalflingLucky = char.raceId.startsWith("halfling", ignoreCase = true)
        val isChampion = char.classes?.any { it.classId == "fighter" && it.level >= 3 && it.subclassId?.contains("champion", ignoreCase = true) == true } == true

        val barbarianLvl = char.classes?.find { it.classId == "barbarian" }?.level ?: 0
        val monkLvl = char.classes?.find { it.classId == "monk" }?.level ?: 0
        val isMonk = monkLvl > 0
        val paladinLvl = char.classes?.find { it.classId == "paladin" }?.level ?: 0
        val warlockLvl = char.classes?.find { it.classId == "warlock" }?.level ?: 0
        val wizardCls = char.classes?.find { it.classId == "wizard" }
        val wizardLvl = wizardCls?.level ?: 0
        val isEvoker = wizardCls?.subclassId?.contains("evoker", ignoreCase = true) == true
        val sorcererCls = char.classes?.find { it.classId == "sorcerer" }
        val sorcererLvl = sorcererCls?.level ?: 0
        val isDraconicSorcerer = sorcererCls?.subclassId?.contains("draconic", ignoreCase = true) == true
        val isCelestialWarlock = char.classes?.any { it.classId == "warlock" && it.subclassId?.contains("celestial", ignoreCase = true) == true } == true
        val clericLvl = char.classes?.find { it.classId == "cleric" }?.level ?: 0
        val druidLvl = char.classes?.find { it.classId == "druid" }?.level ?: 0

        val isRaging = conditionContext.isRaging
        val rageBonusValue = when {
            barbarianLvl >= 16 -> 4
            barbarianLvl >= 9 -> 3
            else -> 2
        }
        val activeRageHasStrDmgMod = char.activeModifiers?.any {
            it.sourceId.equals("rage", ignoreCase = true) && it.modifier.target.equals("str_damage", ignoreCase = true)
        } == true

        val hasDuelingStyle = activeChosenFeatureIds.contains("fs-dueling") || char.feats?.any { it.id.contains("dueling", ignoreCase = true) } == true
        val hasArcheryFeat = char.feats?.any { it.id.equals("fighting-style-archery", ignoreCase = true) } == true
        val hasArcheryChoiceOnly = activeChosenFeatureIds.contains("fs-archery") && !hasArcheryFeat
        val hasGwfStyle = activeChosenFeatureIds.contains("fs-gwf") || char.feats?.any {
            it.id.contains("great-weapon-fighting", ignoreCase = true) || it.id.equals("fighting-style-great-weapon", ignoreCase = true)
        } == true
        val hasUnarmedFightingStyle = activeChosenFeatureIds.contains("fs-unarmed") || char.feats?.any {
            it.id.equals("fighting-style-unarmed", ignoreCase = true)
        } == true
        val hasTwfStyle = activeChosenFeatureIds.contains("fs-twf") || char.feats?.any {
            it.id.equals("fighting-style-two-weapon", ignoreCase = true)
        } == true
        val hasThrownFeat = char.feats?.any { it.id.equals("fighting-style-thrown", ignoreCase = true) } == true
        val hasThrownStyle = activeChosenFeatureIds.contains("fs-thrown") || hasThrownFeat
        val hasThrownChoiceOnly = activeChosenFeatureIds.contains("fs-thrown") && !hasThrownFeat
        val hasDualWielder = char.feats?.any { it.id.equals("dual-wielder", ignoreCase = true) } == true
        val hasPolearmMaster = char.feats?.any { it.id.equals("polearm-master", ignoreCase = true) } == true
        val hasCrossbowExpert = char.feats?.any { it.id.equals("crossbow-expert", ignoreCase = true) } == true
        val hasPiercer = char.feats?.any { it.id.equals("piercer", ignoreCase = true) } == true
        val hasSlasher = char.feats?.any { it.id.equals("slasher", ignoreCase = true) } == true
        val hasSpellSniper = char.feats?.any { it.id.equals("spell-sniper", ignoreCase = true) } == true
        val hasPactOfTheBlade = activeChosenFeatureIds.contains("inv-pact-of-the-blade")

        val monkMartialArtsDieSides = when {
            monkLvl >= 17 -> 12
            monkLvl >= 11 -> 10
            monkLvl >= 5 -> 8
            monkLvl >= 1 -> 6
            else -> 0
        }

        // 0. Active Concentration Recurring Follow-Up Action (0-Slot Turn-2+ Trigger at TOP of Attacks list)
        val activeConcKnownSpell = knownSpells.find { it.isConcentrating }
        if (activeConcKnownSpell != null) {
            val sp = activeConcKnownSpell.spell
            val spec = resolveConcentrationFollowUpSpec(sp.id)
            if (spec != null) {
                val matchedCastStat = spellcastingStats.find { stat ->
                    sp.classes.any { c -> c.equals(stat.classId, ignoreCase = true) } ||
                        (stat.classId in listOf("fighter", "rogue") && sp.classes.any { c -> c.equals("wizard", ignoreCase = true) })
                } ?: spellcastingStats.firstOrNull()
                val spellAbilName = matchedCastStat?.ability ?: "INT"
                val spellToHit = matchedCastStat?.attackBonus ?: (pb + 3)
                val spellDc = matchedCastStat?.saveDC ?: (8 + pb + 3)
                val spellMod = matchedCastStat?.modifier ?: 3
                val castSlotLvl = (char.proficiencies?.concentrationSlotLevel ?: sp.level).coerceAtLeast(sp.level)
                val scaledDice = scaleConcentrationDice(spec, sp.level, castSlotLvl)
                val concDmgBonus = if (spec.addSpellMod) spellMod else 0
                val effectiveConcDmgType = if (sp.id.equals("dragons-breath", ignoreCase = true)) {
                    char.activeModifiers?.find {
                        it.sourceId.equals("dragons-breath", ignoreCase = true) ||
                            it.modifier.target.equals("dragons_breath_element", ignoreCase = true)
                    }?.modifier?.valueString?.lowercase() ?: spec.damageType ?: "fire"
                } else {
                    spec.damageType
                }

                val concEligibleRiders = availableRiders.filter { r ->
                    if (r.id in setOf("rider-agonizing-blast", "rider-empowered-evocation", "rider-elemental-affinity")) return@filter false
                    when (r.appliesTo) {
                        "spell_damage", "damage" -> scaledDice != null
                        "attack_damage", "attack_roll", "spell_attack_roll", "attack_and_save" -> spec.actionType == "attack"
                        else -> false
                    }
                }.toTypedArray()

                val upcastTag = if (castSlotLvl > sp.level) " • Cast at Lvl $castSlotLvl" else ""
                val concTriggers = buildList {
                    add("Active Concentration (0 Spell Slots$upcastTag)")
                    if (spec.triggerSummary.isNotBlank()) add(spec.triggerSummary)
                    if (spec.addSpellMod) add("+$spellMod $spellAbilName Mod included in Damage")
                    if (spec.selfHealHalfDamage) add("Self-Heal: Regain HP equal to half Necrotic damage dealt")
                }.toTypedArray()

                val concBreakdown = when (spec.actionType) {
                    "attack" -> "Active Conc. (0 Slots) • Spell Attack +$spellToHit ($spellAbilName) • Dmg: ${scaledDice ?: ""}${if (concDmgBonus > 0) "+$concDmgBonus" else ""} ${effectiveConcDmgType ?: ""}${if (spec.selfHealHalfDamage) " + Half Self-Heal" else ""}"
                    "save" -> "Active Conc. (0 Slots) • Save DC $spellDc ${spec.saveAbility ?: "DEX"}${if (spec.saveHalfDamage) " (Half)" else ""} • Dmg: ${scaledDice ?: ""} ${effectiveConcDmgType ?: ""}"
                    "heal" -> "Active Conc. (0 Slots) • Heal: ${spec.healingDice ?: "2d6"} HP"
                    "temp_hp" -> "Active Conc. (0 Slots) • Temp HP: +${max(1, spellMod)} ($spellAbilName Mod)"
                    else -> "Active Conc. (0 Slots) • Auto-Hit • Dmg: ${scaledDice ?: ""} ${effectiveConcDmgType ?: ""}"
                }

                val concDisplayName = if (sp.id.equals("dragons-breath", ignoreCase = true)) {
                    "${sp.name} (${effectiveConcDmgType?.replaceFirstChar { it.uppercase() } ?: "Fire"})"
                } else if (sp.id.equals("alter-self", ignoreCase = true)) {
                    "Alter Self: Natural Weapons"
                } else {
                    "${sp.name} (Concentration)"
                }

                actions.add(
                    ResolvedAttackAction(
                        id = "concentration:${sp.id}",
                        name = concDisplayName,
                        actionCategory = "concentration",
                        castingTime = spec.castingTime,
                        range = sp.range,
                        isProficient = true,
                        attackAbility = spellAbilName,
                        toHitBonus = if (spec.actionType == "attack") spellToHit else null,
                        saveAbility = spec.saveAbility,
                        saveDC = if (spec.saveAbility != null) spellDc else null,
                        saveHalfDamage = spec.saveHalfDamage,
                        baseDamageDice = scaledDice,
                        damageBonus = concDmgBonus,
                        damageType = effectiveConcDmgType,
                        healingDice = spec.healingDice,
                        healingBonus = 0,
                        spellLevel = castSlotLvl,
                        isConcentration = true,
                        isRitual = false,
                        eligibleRiders = concEligibleRiders,
                        activeTriggers = concTriggers,
                        freeCastAvailable = true,
                        breakdown = concBreakdown
                    )
                )
            }
        }

        // 0b. Active Non-Concentration Ongoing Spell Actions (0-Slot Triggers without touching Concentration)
        val ongoingPrimarySpellStat = spellcastingStats.firstOrNull()
        val ongoingSpellAbil = ongoingPrimarySpellStat?.ability ?: "CHA"
        val ongoingSpellDc = ongoingPrimarySpellStat?.saveDC ?: (8 + pb + maxOf(chaMod, wisMod, intMod))

        val searingSmiteBurnMod = char.activeModifiers?.find {
            it.sourceId.equals("searing-smite-burn", ignoreCase = true) ||
                it.modifier.target.equals("searing_smite_burn", ignoreCase = true)
        }
        if (searingSmiteBurnMod != null) {
            val burnSlot = (searingSmiteBurnMod.modifier.value ?: 1).coerceAtLeast(1)
            val burnDice = "${burnSlot}d6"
            val smiteCastStat = spellcastingStats.find { it.classId.equals("paladin", ignoreCase = true) } ?: ongoingPrimarySpellStat
            val smiteDc = smiteCastStat?.saveDC ?: ongoingSpellDc
            val smiteAbil = smiteCastStat?.ability ?: ongoingSpellAbil
            actions.add(
                ResolvedAttackAction(
                    id = "ongoing:searing-smite",
                    name = "Searing Smite — Ongoing Burn",
                    actionCategory = "ongoing",
                    castingTime = "Start of Target's Turn",
                    range = "Ongoing",
                    isProficient = true,
                    attackAbility = smiteAbil,
                    saveAbility = "CON",
                    saveDC = smiteDc,
                    saveHalfDamage = false,
                    baseDamageDice = burnDice,
                    damageBonus = 0,
                    damageType = "fire",
                    spellLevel = burnSlot,
                    isConcentration = false,
                    isRitual = false,
                    activeTriggers = arrayOf(
                        "Ongoing Effect (0 Spell Slots • Non-Concentration • Lvl $burnSlot)",
                        "Target takes $burnDice Fire damage at start of its turn, then makes CON Save DC $smiteDc to extinguish"
                    ),
                    freeCastAvailable = true,
                    breakdown = "Ongoing Burn (0 Slots) • Save DC $smiteDc CON • Dmg: $burnDice Fire"
                )
            )
        }

        val faithfulHoundMod = char.activeModifiers?.find {
            it.sourceId.equals("mordenkainens-faithful-hound", ignoreCase = true) ||
                it.modifier.target.equals("faithful_hound", ignoreCase = true)
        }
        if (faithfulHoundMod != null) {
            val houndStat = spellcastingStats.find { it.classId.equals("wizard", ignoreCase = true) } ?: ongoingPrimarySpellStat
            val houndDc = houndStat?.saveDC ?: ongoingSpellDc
            val houndAbil = houndStat?.ability ?: ongoingSpellAbil
            actions.add(
                ResolvedAttackAction(
                    id = "ongoing:mordenkainens-faithful-hound",
                    name = "Faithful Hound — Bite",
                    actionCategory = "ongoing",
                    castingTime = "Start of Your Turn",
                    range = "30 ft.",
                    isProficient = true,
                    attackAbility = houndAbil,
                    saveAbility = "DEX",
                    saveDC = houndDc,
                    saveHalfDamage = false,
                    baseDamageDice = "4d8",
                    damageBonus = 0,
                    damageType = "piercing",
                    spellLevel = 4,
                    isConcentration = false,
                    isRitual = false,
                    activeTriggers = arrayOf(
                        "Ongoing Effect (0 Spell Slots • 8 hr Non-Concentration)",
                        "Phantom hound bites enemy within 5 ft.: DEX Save DC $houndDc or 4d8 Piercing"
                    ),
                    freeCastAvailable = true,
                    breakdown = "Ongoing Hound (0 Slots) • Save DC $houndDc DEX • Dmg: 4d8 Piercing"
                )
            )
        }

        val cordonArrowsMod = char.activeModifiers?.find {
            it.sourceId.equals("cordon-of-arrows", ignoreCase = true) ||
                it.modifier.target.equals("cordon_arrows_remaining", ignoreCase = true)
        }
        if (cordonArrowsMod != null) {
            val arrowsLeft = (cordonArrowsMod.modifier.value ?: 4).coerceAtLeast(1)
            val cordonStat = spellcastingStats.find { it.classId.equals("ranger", ignoreCase = true) } ?: ongoingPrimarySpellStat
            val cordonDc = cordonStat?.saveDC ?: ongoingSpellDc
            val cordonAbil = cordonStat?.ability ?: ongoingSpellAbil
            actions.add(
                ResolvedAttackAction(
                    id = "ongoing:cordon-of-arrows",
                    name = "Cordon of Arrows — Trap ($arrowsLeft left)",
                    actionCategory = "ongoing",
                    castingTime = "On Enemy Approach",
                    range = "30 ft.",
                    isProficient = true,
                    attackAbility = cordonAbil,
                    saveAbility = "DEX",
                    saveDC = cordonDc,
                    saveHalfDamage = false,
                    baseDamageDice = "1d6",
                    damageBonus = 0,
                    damageType = "piercing",
                    spellLevel = 2,
                    isConcentration = false,
                    isRitual = false,
                    activeTriggers = arrayOf(
                        "Ongoing Effect (0 Spell Slots • $arrowsLeft arrow${if (arrowsLeft == 1) "" else "s"} remaining)",
                        "Fires when enemy enters 30 ft.: DEX Save DC $cordonDc or 1d6 Piercing (consumes 1 arrow)"
                    ),
                    freeCastAvailable = true,
                    breakdown = "Ongoing Trap (0 Slots, $arrowsLeft left) • Save DC $cordonDc DEX • Dmg: 1d6 Piercing"
                )
            )
        }

        // 1. Equipped Weapons
        val equippedWeapons = inventory.filter {
            it.equipped && (it.item.category.equals("weapon", ignoreCase = true) || it.item.type.lowercase().contains("weapon"))
        }
        val totalLightWeaponCount = equippedWeapons
            .filter { inv -> inv.item.properties.any { it.equals("light", ignoreCase = true) } }
            .sumOf { it.quantity.coerceAtLeast(1) }
        val totalOneHandedMeleeCount = equippedWeapons
            .filter { inv ->
                !inv.item.type.lowercase().contains("ranged") &&
                    inv.item.properties.none { it.equals("two-handed", ignoreCase = true) }
            }
            .sumOf { it.quantity.coerceAtLeast(1) }
        // Count unique equipped weapon entries for Dueling (so holding a stack of 4 Javelins doesn't break Dueling!)
        val totalEquippedWeaponHands = equippedWeapons.size
        val isMonkMartialArtsActive = isMonk && !conditionContext.isWearingArmor && !conditionContext.isWieldingShield
        val seenActionIds = mutableSetOf<String>()
        val emittedOffhandIds = mutableSetOf<String>()
        val emittedThrownIds = mutableSetOf<String>()
        val emittedPamIds = mutableSetOf<String>()
        val isShillelaghActive = char.activeModifiers?.any { it.sourceId.equals("shillelagh", ignoreCase = true) } == true
        val primarySpellStatForWeapons = spellcastingStats.firstOrNull()
        val shillelaghDie = when {
            char.level >= 17 -> "2d6"
            char.level >= 11 -> "1d12"
            char.level >= 5 -> "1d10"
            else -> "1d8"
        }

        equippedWeapons.forEach { inv ->
            val item = inv.item
            val props = item.properties.map { it.lowercase() }
            val isFinesse = props.contains("finesse") || (item.description?.lowercase()?.contains("finesse") == true)
            val isRanged = item.type.lowercase().contains("ranged") || (item.tags.any { it.equals("weapon:ranged", ignoreCase = true) })
            val isThrown = props.contains("thrown")
            val isHeavy = props.contains("heavy")
            val isTwoHanded = props.contains("two-handed")
            val isLight = props.contains("light")
            val isSimple = item.type.lowercase().contains("simple") || item.tags.any { it.equals("weapon:simple", ignoreCase = true) }

            // 2024 PHB Shillelagh: Applies to Club or Quarterstaff (not Greatclub) while active!
            val itemIdAndNameLower = "${item.id} ${item.name}".lowercase()
            val isShillelaghWeapon = isShillelaghActive && !isRanged && !itemIdAndNameLower.contains("greatclub") &&
                (itemIdAndNameLower.contains("club") || itemIdAndNameLower.contains("quarterstaff"))

            // 2024 Monk Weapon rule (PHB p. 101): No armor, no shield; any Simple Melee weapon (including Greatclub) OR Martial Melee weapon with Light property
            val isMonkWeapon = isMonkMartialArtsActive && !isRanged && !isHeavy && (isSimple || isLight)

            val useShillelaghSpellAbil = isShillelaghWeapon && primarySpellStatForWeapons != null
            val useCha = !useShillelaghSpellAbil && hasPactOfTheBlade && !isRanged && chaMod > max(strMod, if (isFinesse || isMonkWeapon) dexMod else -10)
            // Finesse allows STR or DEX on both Melee AND Ranged weapons (e.g., Dart!)
            val useDex = !useShillelaghSpellAbil && !useCha && (if (isFinesse) dexMod >= strMod else (isRanged || (isMonkWeapon && dexMod > strMod)))
            val abil = when {
                useShillelaghSpellAbil -> primarySpellStatForWeapons!!.ability
                useCha -> "CHA"
                useDex -> "DEX"
                else -> "STR"
            }
            val abilMod = when {
                useShillelaghSpellAbil -> primarySpellStatForWeapons!!.modifier
                useCha -> chaMod
                useDex -> dexMod
                else -> strMod
            }
            val activeMastery = item.weaponMastery?.takeIf { it.isNotBlank() && inv.isProficient && masteredWeaponIds.contains(item.id) }

            val itemHitBonus = item.modifiers.filter { it.type.trim() == "bonus" && (it.target.trim() == "attack" || it.target.trim() == "weapon_attack") }
                .sumOf { it.value ?: it.valueString?.toIntOrNull() ?: 0 }
            val itemDmgBonus = item.modifiers.filter { it.type.trim() == "bonus" && (it.target.trim() == "damage" || it.target.trim() == "weapon_damage") }
                .sumOf { it.value ?: it.valueString?.toIntOrNull() ?: 0 }

            val globalHitBonus = ModifierCalculator.getAttackBonus(
                modSources,
                conditionContext,
                isMelee = !isRanged,
                isRanged = isRanged,
                abilityUsed = abil,
                excludeSourceId = item.id
            ) + (if (hasArcheryChoiceOnly && isRanged) 2 else 0)

            var globalDmgBonus = ModifierCalculator.getWeaponDamageBonus(
                modSources,
                conditionContext,
                isMelee = !isRanged,
                isRanged = isRanged,
                abilityUsed = abil,
                excludeSourceId = item.id,
                isThrown = isRanged && isThrown
            ) + (if (hasThrownChoiceOnly && isRanged && isThrown) 2 else 0)
            // 2024 PHB Rage: Applies to ANY Strength weapon or Unarmed Strike attack (including Thrown STR weapons!)
            val rageApplied = isRaging && abil == "STR"
            if (rageApplied && !activeRageHasStrDmgMod) {
                globalDmgBonus += rageBonusValue
            }
            // Great Weapon Master (2024): +PB damage on Heavy weapons (Attack Action)
            val gwmBonus = if (hasGwm && isHeavy) pb else 0
            // Dueling Fighting Style: +2 damage on single one-handed melee weapon (no other weapon in hand)
            val duelingBonus = if (hasDuelingStyle && !isRanged && !isTwoHanded && totalEquippedWeaponHands == 1) 2 else 0

            val toHit = abilMod + (if (inv.isProficient) pb else 0) + itemHitBonus + globalHitBonus - exhPenalty
            val dmgBonus = abilMod + itemDmgBonus + globalDmgBonus + gwmBonus + duelingBonus

            // Upgrade Monk weapon base die AND Versatile die if Martial Arts die is larger (Lv 11+: 1d10/1d12 > 1d8!), or Shillelagh scaling die
            val rawWeaponDice = item.damageDice ?: "1d6"
            val rawSpec = RollResolver.parseDice(rawWeaponDice)
            val effectiveDamageDice = when {
                isShillelaghWeapon -> shillelaghDie
                isMonkWeapon && rawSpec != null && rawSpec.count == 1 && monkMartialArtsDieSides > rawSpec.sides -> "1d$monkMartialArtsDieSides"
                else -> rawWeaponDice
            }
            val effectiveVersatileDice = if (isShillelaghWeapon) {
                null
            } else {
                item.versatileDice?.let { vd ->
                    val vSpec = RollResolver.parseDice(vd)
                    if (isMonkWeapon && vSpec != null && vSpec.count == 1 && monkMartialArtsDieSides > vSpec.sides) {
                        "1d$monkMartialArtsDieSides"
                    } else vd
                }
            }
            val effectiveDamageType = if (isShillelaghWeapon) "force" else (item.damageType ?: "physical")

            // Attach any structured extraDamage from item.mechanics (e.g. Flame Tongue +2d6 fire) as weapon riders!
            val itemExtraRiders = if (!inv.item.requiresAttunement || inv.isAttuned) {
                (item.mechanics?.extraDamage ?: emptyArray()).mapIndexed { edIdx, ed ->
                    CombatRider(
                        id = "item-extra-${item.id}-$edIdx",
                        name = "${item.trueName ?: item.name}: +${ed.dice} ${ed.damageType}" +
                            (ed.condition?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                        source = item.trueName ?: item.name,
                        dice = ed.dice,
                        damageType = ed.damageType,
                        appliesTo = "weapon_damage",
                        description = "Magic weapon bonus damage (+${ed.dice} ${ed.damageType}${ed.condition?.let { ", $it" } ?: ""})"
                    )
                }
            } else emptyList()

            // Exclude rider-rage and rider-gwm when already auto-applied in base damageBonus to prevent double-counting
            val eligibleRiders = (itemExtraRiders + availableRiders.filter { r ->
                if (r.id == "rider-rage" && rageApplied) return@filter false
                if (r.id == "rider-gwm" && gwmBonus > 0) return@filter false
                when (r.appliesTo) {
                    "damage", "weapon_damage", "attack_damage", "attack_roll", "attack_and_save", "d20_test" -> true
                    "melee_damage", "melee_attack" -> !isRanged
                    "finesse_or_ranged_damage" -> isFinesse || isRanged
                    "heavy_weapon_damage" -> isHeavy
                    else -> false
                }
            }).toTypedArray()

            val dmgTypeLower = (item.damageType ?: "physical").lowercase()
            val fighterLvlForCrit = char.classes?.find { it.classId.equals("fighter", ignoreCase = true) }?.level ?: 0
            val weaponTriggers = buildList {
                activeMastery?.let { add("Mastery: $it") }
                itemExtraRiders.forEach { r -> add("Item Bonus: ${r.dice} ${r.damageType}") }
                if (isShillelaghWeapon) add("Shillelagh Active ($abil + $shillelaghDie Force)")
                if (useCha) add("Pact of the Blade (Using CHA)")
                if (hasGwfStyle && !isRanged && (isTwoHanded || !item.versatileDice.isNullOrBlank())) add("Style: Great Weapon Fighting (Min 3 on Dice)")
                if (rageApplied) add("Rage Active (+$rageBonusValue STR Dmg)")
                if (isMonkWeapon && effectiveDamageDice != rawWeaponDice) add("Martial Arts Die ($effectiveDamageDice)")
                if (hasSavageAttacker) add("Feat: Savage Attacker (Reroll Dmg)")
                if (hasGwm && isHeavy) add("Feat: Great Weapon Master (+$pb Dmg / Hew on Crit)")
                if (hasPiercer && dmgTypeLower == "piercing") add("Feat: Piercer (+1 Crit Die & Reroll 1 Die/Turn)")
                if (hasSlasher && dmgTypeLower == "slashing") add("Feat: Slasher (-10 ft. Speed / Crit Disadv)")
                if (char.feats?.any { it.id.equals("crusher", ignoreCase = true) } == true && dmgTypeLower == "bludgeoning") {
                    add("Feat: Crusher (5 ft. Push / Crit Grants Adv vs Target)")
                }
                if (char.feats?.any { it.id.equals("sharpshooter", ignoreCase = true) } == true && isRanged) {
                    add("Feat: Sharpshooter (Ignore Cover, No Long-Range/Melee Disadv)")
                }
                if (char.feats?.any { it.id.equals("boon-irresistible-offense", ignoreCase = true) } == true) {
                    val topScore = max(char.str, char.dex)
                    add("Epic Boon: Irresistible Offense (Ignore B/P/S Res • Nat 20 +$topScore Dmg)")
                }
                if (paladinLvl >= 11 && !isRanged) add("Feature: Radiant Strikes (+1d8 Radiant)")
                if (isChampion) add(if (fighterLvlForCrit >= 15) "Feature: Superior Critical (18-20)" else "Feature: Improved Critical (19-20)")
                if (hasHalflingLucky) add("Trait: Halfling Lucky (Reroll Nat 1)")
                eligibleRiders.forEach { r -> add("${r.name} (${r.dice ?: r.diceFormula ?: r.formula ?: "Rider"})") }
            }.toTypedArray()

            val dmgModParts = buildList {
                add("$abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})")
                if (itemDmgBonus != 0) add("Item (+$itemDmgBonus)")
                if (rageApplied) add("Rage (+$rageBonusValue)")
                val otherGlobalDmg = globalDmgBonus - (if (rageApplied) rageBonusValue else 0)
                if (otherGlobalDmg != 0) add("Mods (${if (otherGlobalDmg > 0) "+$otherGlobalDmg" else "$otherGlobalDmg"})")
                if (gwmBonus > 0) add("GWM (+$gwmBonus)")
                if (duelingBonus > 0) add("Dueling (+$duelingBonus)")
            }.joinToString(" + ")

            val weaponDisplayName = if (!inv.isIdentified && item.isMagical) item.name else (item.trueName ?: item.name)
            val baseActionId = if (seenActionIds.add(item.id)) item.id else "${item.id}#${inv.instanceId}"

            actions.add(
                ResolvedAttackAction(
                    id = baseActionId,
                    name = weaponDisplayName,
                    actionCategory = "weapon",
                    castingTime = "1 Action",
                    range = item.range ?: (if (isRanged) "80/320 ft." else if (props.contains("reach")) "10 ft." else "5 ft."),
                    isProficient = inv.isProficient,
                    attackAbility = abil,
                    toHitBonus = toHit,
                    baseDamageDice = effectiveDamageDice,
                    versatileDamageDice = effectiveVersatileDice,
                    damageBonus = dmgBonus,
                    damageType = effectiveDamageType,
                    weaponMastery = activeMastery,
                    properties = item.properties,
                    eligibleRiders = eligibleRiders,
                    activeTriggers = weaponTriggers,
                    breakdown = "Hit: $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})${if (inv.isProficient) " + PB (+$pb)" else " (Not Proficient)"}${if (itemHitBonus + globalHitBonus != 0) " + Mods (+${itemHitBonus + globalHitBonus})" else ""} • Dmg: $effectiveDamageDice + [$dmgModParts]"
                )
            )

            // 1b. Light Off-Hand / Nick / Dual Wielder / Crossbow Expert Extra Attack (2024 PHB unified Light framework)
            val isLightCrossbow = isRanged && isLight && (item.id.contains("crossbow", ignoreCase = true) || item.name.contains("crossbow", ignoreCase = true))
            val isNickActive = isLight && activeMastery.equals("Nick", ignoreCase = true) && totalLightWeaponCount >= 2
            val canDualWieldLight = isLight && !conditionContext.isWieldingShield && totalLightWeaponCount >= 2
            // 2024 PHB Dual Wielder: Requires attacking with a Light weapon first, then Bonus Action attack with a different non-Two-Handed melee weapon
            val canDualWieldEnhanced = !isRanged && !isTwoHanded && hasDualWielder && !conditionContext.isWieldingShield && totalLightWeaponCount >= 1 && totalOneHandedMeleeCount >= 2
            val isCbeLightOffhand = hasCrossbowExpert && isLightCrossbow && totalLightWeaponCount >= 2
            if ((canDualWieldLight || canDualWieldEnhanced || isCbeLightOffhand) && emittedOffhandIds.add(item.id)) {
                val addFullAbilMod = hasTwfStyle || isCbeLightOffhand
                val offhandAbilDmg = if (addFullAbilMod) abilMod else min(0, abilMod)
                val offhandDmgBonus = offhandAbilDmg + itemDmgBonus + globalDmgBonus
                val offhandId = when {
                    isNickActive -> "${item.id}:nick"
                    isCbeLightOffhand -> "${item.id}:cbe-offhand"
                    else -> "${item.id}:offhand"
                }
                val offhandName = when {
                    isNickActive -> "$weaponDisplayName (Nick Extra Attack)"
                    isCbeLightOffhand -> "$weaponDisplayName (Crossbow Expert Off-Hand)"
                    canDualWieldLight -> "$weaponDisplayName (Off-Hand Light)"
                    else -> "$weaponDisplayName (Dual Wielder Off-Hand)"
                }
                val offhandCastingTime = if (isNickActive) "Part of Attack Action (Nick)" else "1 Bonus Action"
                val offhandTriggers = buildList {
                    if (isNickActive) add("Mastery: Nick (Extra Light Attack inside Attack Action — saves Bonus Action)")
                    else if (isCbeLightOffhand) add("Feat: Crossbow Expert (Light Extra Attack + Full $abil Mod)")
                    else if (canDualWieldLight) add("Property: Light (Bonus Action Extra Attack)")
                    else add("Feat: Dual Wielder (Enhanced Dual Wielding Bonus Action)")
                    if (hasTwfStyle) add("Style: Two-Weapon Fighting (+$abilMod $abil to Off-Hand Dmg)")
                    else if (!isCbeLightOffhand && abilMod > 0) add("Off-Hand Rule: No +$abil Mod on Damage (needs Two-Weapon Fighting)")
                    itemExtraRiders.forEach { r -> add("Item Bonus: ${r.dice} ${r.damageType}") }
                    if (rageApplied) add("Rage Active (+$rageBonusValue STR Dmg)")
                    if (hasPiercer && dmgTypeLower == "piercing") add("Feat: Piercer (+1 Crit Die & Reroll 1 Die/Turn)")
                    if (hasSlasher && dmgTypeLower == "slashing") add("Feat: Slasher (-10 ft. Speed / Crit Disadv)")
                    eligibleRiders.forEach { r -> add("${r.name} (${r.dice ?: r.diceFormula ?: r.formula ?: "Rider"})") }
                }.toTypedArray()
                val offhandDmgParts = buildList {
                    if (isCbeLightOffhand) add("CBE $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})")
                    else if (hasTwfStyle) add("TWF $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})")
                    else if (offhandAbilDmg < 0) add("$abil ($offhandAbilDmg)")
                    else add("No $abil Mod (Off-Hand)")
                    if (itemDmgBonus != 0) add("Item (+$itemDmgBonus)")
                    if (rageApplied) add("Rage (+$rageBonusValue)")
                    val otherGlobalDmg = globalDmgBonus - (if (rageApplied) rageBonusValue else 0)
                    if (otherGlobalDmg != 0) add("Mods (${if (otherGlobalDmg > 0) "+$otherGlobalDmg" else "$otherGlobalDmg"})")
                }.joinToString(" + ")

                actions.add(
                    ResolvedAttackAction(
                        id = offhandId,
                        name = offhandName,
                        actionCategory = "weapon",
                        castingTime = offhandCastingTime,
                        range = item.range ?: (if (isRanged) "30/120 ft." else "5 ft."),
                        isProficient = inv.isProficient,
                        attackAbility = abil,
                        toHitBonus = toHit,
                        baseDamageDice = effectiveDamageDice,
                        damageBonus = offhandDmgBonus,
                        damageType = item.damageType ?: "physical",
                        weaponMastery = activeMastery,
                        properties = item.properties,
                        eligibleRiders = eligibleRiders,
                        activeTriggers = offhandTriggers,
                        breakdown = "Hit: $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})${if (inv.isProficient) " + PB (+$pb)" else " (Not Proficient)"} • Dmg: $effectiveDamageDice + [$offhandDmgParts]"
                    )
                )
            }

            // 1c. Thrown Attack variant for melee Thrown weapons (2024 Rage applies to STR thrown attacks; Thrown Fighting adds +2)
            if (isThrown && !isRanged && emittedThrownIds.add(item.id)) {
                val thrownHitBonus = ModifierCalculator.getAttackBonus(
                    modSources,
                    conditionContext,
                    isMelee = false,
                    isRanged = true,
                    abilityUsed = abil,
                    excludeSourceId = item.id
                )
                val thrownToHit = abilMod + (if (inv.isProficient) pb else 0) + itemHitBonus + thrownHitBonus - exhPenalty
                var thrownGlobalDmg = ModifierCalculator.getWeaponDamageBonus(
                    modSources,
                    conditionContext,
                    isMelee = false,
                    isRanged = true,
                    abilityUsed = abil,
                    excludeSourceId = item.id,
                    isThrown = true
                ) + (if (hasThrownChoiceOnly) 2 else 0)
                if (rageApplied && !activeRageHasStrDmgMod) {
                    thrownGlobalDmg += rageBonusValue
                }
                val thrownDmgBonus = abilMod + itemDmgBonus + thrownGlobalDmg
                val thrownRiders = (itemExtraRiders + availableRiders.filter { r ->
                    if (r.id == "rider-rage" && rageApplied) return@filter false
                    when (r.appliesTo) {
                        "damage", "weapon_damage", "attack_damage", "attack_roll", "attack_and_save", "d20_test" -> true
                        "finesse_or_ranged_damage" -> isFinesse || isRanged
                        else -> false
                    }
                }).toTypedArray()
                val thrownTriggers = buildList {
                    activeMastery?.let { add("Mastery: $it") }
                    if (hasThrownStyle) add("Style: Thrown Weapon Fighting (+2 Thrown Dmg)")
                    if (rageApplied) add("Rage Active (+$rageBonusValue STR Thrown Dmg)")
                    if (hasPiercer && dmgTypeLower == "piercing") add("Feat: Piercer (+1 Crit Die)")
                    if (hasSlasher && dmgTypeLower == "slashing") add("Feat: Slasher (-10 ft. Speed)")
                }.toTypedArray()
                actions.add(
                    ResolvedAttackAction(
                        id = "${item.id}:thrown",
                        name = "$weaponDisplayName (Thrown)",
                        actionCategory = "weapon",
                        castingTime = "1 Action",
                        range = item.range ?: "20/60 ft.",
                        isProficient = inv.isProficient,
                        attackAbility = abil,
                        toHitBonus = thrownToHit,
                        baseDamageDice = effectiveDamageDice,
                        damageBonus = thrownDmgBonus,
                        damageType = item.damageType ?: "physical",
                        weaponMastery = activeMastery,
                        properties = item.properties,
                        eligibleRiders = thrownRiders,
                        activeTriggers = thrownTriggers,
                        breakdown = "Thrown Hit: $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})${if (inv.isProficient) " + PB (+$pb)" else ""} • Dmg: $effectiveDamageDice + $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})${if (hasThrownStyle) " + Thrown (+2)" else ""}${if (rageApplied) " + Rage (+$rageBonusValue)" else ""}"
                    )
                )
            }

            // 1d. Polearm Master Bonus Action Butt-Strike (2024 PHB: Quarterstaff, Spear, or Heavy + Reach including Lance)
            val isPolearm = hasPolearmMaster && !isRanged && (
                (isHeavy && props.contains("reach")) ||
                    listOf("glaive", "halberd", "quarterstaff", "pike", "spear", "lance").any {
                        item.id.contains(it, ignoreCase = true) || item.name.contains(it, ignoreCase = true)
                    }
                )
            if (isPolearm && emittedPamIds.add(item.id)) {
                val pamDmgBonus = abilMod + itemDmgBonus + globalDmgBonus + duelingBonus
                val pamDmgParts = buildList {
                    add("$abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})")
                    if (itemDmgBonus != 0) add("Item (+$itemDmgBonus)")
                    if (rageApplied) add("Rage (+$rageBonusValue)")
                    val otherGlobalDmg = globalDmgBonus - (if (rageApplied) rageBonusValue else 0)
                    if (otherGlobalDmg != 0) add("Mods (${if (otherGlobalDmg > 0) "+$otherGlobalDmg" else "$otherGlobalDmg"})")
                    if (duelingBonus > 0) add("Dueling (+$duelingBonus)")
                }.joinToString(" + ")
                actions.add(
                    ResolvedAttackAction(
                        id = "${item.id}:pam-butt",
                        name = "$weaponDisplayName (Butt-Strike)",
                        actionCategory = "weapon",
                        castingTime = "1 Bonus Action",
                        range = if (props.contains("reach")) "10 ft." else "5 ft.",
                        isProficient = inv.isProficient,
                        attackAbility = abil,
                        toHitBonus = toHit,
                        baseDamageDice = "1d4",
                        damageBonus = pamDmgBonus,
                        damageType = "bludgeoning",
                        weaponMastery = activeMastery,
                        properties = item.properties,
                        eligibleRiders = eligibleRiders,
                        activeTriggers = arrayOf("Feat: Polearm Master (Bonus Action 1d4 Bludgeoning Butt-Strike)"),
                        breakdown = "PAM Hit: $abil (${if (abilMod >= 0) "+$abilMod" else "$abilMod"})${if (inv.isProficient) " + PB (+$pb)" else ""} • Dmg: 1d4 + [$pamDmgParts]"
                    )
                )
            }
        }

        // 1e. War Domain Cleric (Lv 3+) War Priest Bonus Action Strike (consumes 1 war-priest charge)
        val isWarCleric3Plus = char.classes?.any {
            it.classId.equals("cleric", ignoreCase = true) && it.level >= 3 && it.subclassId?.contains("war", ignoreCase = true) == true
        } == true
        if (isWarCleric3Plus) {
            val primaryWpnAct = actions.firstOrNull { it.actionCategory == "weapon" && !it.id.contains(":") }
            if (primaryWpnAct != null) {
                actions.add(
                    primaryWpnAct.copy(
                        id = "war-priest-strike",
                        name = "${primaryWpnAct.name} (War Priest)",
                        castingTime = "1 Bonus Action",
                        activeTriggers = (primaryWpnAct.activeTriggers.toList() + "War Priest (Spends 1 War Priest charge)").distinct().toTypedArray(),
                        breakdown = "War Priest Bonus Strike • ${primaryWpnAct.breakdown}"
                    )
                )
            }
        }

        // 1f. Soulknife Rogue (Lv 3+) Psychic Blades (1d6 Psychic Finesse/Thrown 60 ft. Vex + 1d4 Bonus Action Offhand)
        val isSoulknife3Plus = char.classes?.any {
            it.classId.equals("rogue", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("soulknife", ignoreCase = true) == true)
        } == true
        if (isSoulknife3Plus) {
            val pbAbil = if (dexMod >= strMod) "DEX" else "STR"
            val pbAbilMod = if (pbAbil == "DEX") dexMod else strMod
            val pbToHit = pbAbilMod + pb - exhPenalty
            val pbRiders = availableRiders.filter { r ->
                r.appliesTo in listOf("damage", "weapon_damage", "melee_damage", "finesse_or_ranged_damage", "attack_damage", "attack_roll", "attack_and_save", "d20_test")
            }.toTypedArray()
            actions.add(
                ResolvedAttackAction(
                    id = "soulknife-psychic-blade",
                    name = "Psychic Blade",
                    actionCategory = "weapon",
                    castingTime = "1 Action",
                    range = "5 ft. / 60 ft. Thrown",
                    isProficient = true,
                    attackAbility = pbAbil,
                    toHitBonus = pbToHit,
                    baseDamageDice = "1d6",
                    damageBonus = pbAbilMod,
                    damageType = "psychic",
                    weaponMastery = "Vex",
                    properties = arrayOf("Finesse", "Thrown"),
                    eligibleRiders = pbRiders,
                    activeTriggers = arrayOf("Subclass: Soulknife (Psionic Energy Blade • Vex Mastery • Leaves no mark)"),
                    breakdown = "Hit: $pbAbil (${if (pbAbilMod >= 0) "+$pbAbilMod" else "$pbAbilMod"}) + PB (+$pb) • Dmg: 1d6 + $pbAbil Psychic"
                )
            )
            actions.add(
                ResolvedAttackAction(
                    id = "soulknife-psychic-blade:offhand",
                    name = "Psychic Blade (Bonus Strike)",
                    actionCategory = "weapon",
                    castingTime = "1 Bonus Action",
                    range = "5 ft. / 60 ft. Thrown",
                    isProficient = true,
                    attackAbility = pbAbil,
                    toHitBonus = pbToHit,
                    baseDamageDice = "1d4",
                    damageBonus = pbAbilMod,
                    damageType = "psychic",
                    weaponMastery = "Vex",
                    properties = arrayOf("Finesse", "Thrown"),
                    eligibleRiders = pbRiders,
                    activeTriggers = arrayOf("Subclass: Soulknife (Bonus Action 1d4 + $pbAbil Psychic Blade after attacking with Psychic Blade)"),
                    breakdown = "Bonus Hit: $pbAbil (${if (pbAbilMod >= 0) "+$pbAbilMod" else "$pbAbilMod"}) + PB (+$pb) • Dmg: 1d4 + $pbAbil Psychic"
                )
            )
        }

        // 2. Always include Unarmed Strike (Monk Martial Arts, Elements Monk Attunement, Dance Bard Dazzling Footwork, Unarmed Fighting!)
        val hasTavernBrawler = char.feats?.any { it.id == "tavern-brawler" } == true
        val danceBardCls = char.classes?.find {
            it.classId.equals("bard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("dance", ignoreCase = true) == true)
        }
        val danceBardDieSides = if (danceBardCls != null) {
            when {
                danceBardCls.level >= 15 -> 12
                danceBardCls.level >= 10 -> 10
                danceBardCls.level >= 5 -> 8
                else -> 6
            }
        } else 0
        val elemAttuneMod = char.activeModifiers?.find {
            it.sourceId.equals("elemental-attunement", ignoreCase = true) ||
                it.modifier.target.equals("elemental_attunement", ignoreCase = true)
        }
        val elemAttuneType = elemAttuneMod?.modifier?.valueString?.lowercase()
        val unarmedRange = if (elemAttuneMod != null) "15 ft." else "5 ft."
        val unarmedDmgType = elemAttuneType ?: "bludgeoning"

        val unarmedAbil = if ((isMonkMartialArtsActive || danceBardCls != null) && dexMod > strMod) "DEX" else "STR"
        val unarmedMod = if (unarmedAbil == "DEX") dexMod else strMod
        val unarmedFightingDieSides = if (hasUnarmedFightingStyle) {
            if (equippedWeapons.isEmpty() && !conditionContext.isWieldingShield) 8 else 6
        } else 0
        val bestUnarmedSides = maxOf(
            if (isMonkMartialArtsActive) monkMartialArtsDieSides else 0,
            danceBardDieSides,
            unarmedFightingDieSides,
            if (hasTavernBrawler) 4 else 0,
            1
        )
        val unarmedDice = "1d$bestUnarmedSides"
        val unarmedRageApplied = isRaging && unarmedAbil == "STR"
        var unarmedGlobalDmg = ModifierCalculator.getWeaponDamageBonus(
            modSources,
            conditionContext,
            isMelee = true,
            isRanged = false,
            abilityUsed = unarmedAbil
        )
        if (unarmedRageApplied && !activeRageHasStrDmgMod) {
            unarmedGlobalDmg += rageBonusValue
        }
        val unarmedGlobalHit = ModifierCalculator.getAttackBonus(
            modSources,
            conditionContext,
            isMelee = true,
            isRanged = false,
            abilityUsed = unarmedAbil
        )
        val unarmedTriggers = buildList {
            if (isMonkMartialArtsActive) add("Feature: Martial Arts ($unarmedDice)")
            if (danceBardCls != null) add("Subclass: College of Dance — Dazzling Footwork (1d$danceBardDieSides + DEX)")
            if (elemAttuneMod != null) {
                val eLbl = unarmedDmgType.replaceFirstChar { it.uppercase() }
                add("Elemental Attunement: 15 ft. Reach, $eLbl Dmg, STR Save DC ${8 + pb + wisMod} or Push/Pull 10 ft.")
            }
            if (unarmedRageApplied) add("Rage Active (+$rageBonusValue STR Dmg)")
            if (hasTavernBrawler) add("Feat: Tavern Brawler (1d4 + Reroll 1s)")
            if (paladinLvl >= 11) add("Feature: Radiant Strikes (+1d8 Radiant)")
            if (monkLvl >= 6) add("Empowered Strikes (Monk Lv 6+): May deal Force or Bludgeoning damage")
            if (hasHalflingLucky) add("Trait: Halfling Lucky (Reroll Nat 1)")
        }.toTypedArray()

        actions.add(
            ResolvedAttackAction(
                id = "unarmed-strike",
                name = if (elemAttuneMod != null) "Unarmed Strike (${unarmedDmgType.replaceFirstChar { it.uppercase() }})" else "Unarmed Strike",
                actionCategory = "unarmed",
                castingTime = "1 Action",
                range = unarmedRange,
                isProficient = true,
                attackAbility = unarmedAbil,
                toHitBonus = unarmedMod + pb + unarmedGlobalHit - exhPenalty,
                baseDamageDice = unarmedDice,
                damageBonus = unarmedMod + unarmedGlobalDmg,
                damageType = unarmedDmgType,
                eligibleRiders = availableRiders.filter {
                    if (it.id == "rider-rage" && unarmedRageApplied) return@filter false
                    it.appliesTo in listOf("damage", "melee_damage", "attack_damage", "attack_roll", "attack_and_save")
                }.toTypedArray(),
                activeTriggers = unarmedTriggers,
                breakdown = "Hit: $unarmedAbil (${if (unarmedMod >= 0) "+$unarmedMod" else "$unarmedMod"}) + PB (+$pb) • Dmg: $unarmedDice + $unarmedAbil (${if (unarmedMod >= 0) "+$unarmedMod" else "$unarmedMod"})${if (unarmedRageApplied) " + Rage (+$rageBonusValue)" else ""}"
            )
        )
        if (isMonkMartialArtsActive) {
            actions.add(
                ResolvedAttackAction(
                    id = "unarmed-strike:martial-arts",
                    name = "Unarmed Strike (Martial Arts)",
                    actionCategory = "unarmed",
                    castingTime = "1 Bonus Action",
                    range = unarmedRange,
                    isProficient = true,
                    attackAbility = unarmedAbil,
                    toHitBonus = unarmedMod + pb + unarmedGlobalHit - exhPenalty,
                    baseDamageDice = unarmedDice,
                    damageBonus = unarmedMod + unarmedGlobalDmg,
                    damageType = unarmedDmgType,
                    eligibleRiders = availableRiders.filter {
                        if (it.id == "rider-rage" && unarmedRageApplied) return@filter false
                        it.appliesTo in listOf("damage", "melee_damage", "attack_damage", "attack_roll", "attack_and_save")
                    }.toTypedArray(),
                    activeTriggers = (unarmedTriggers.toList() + "Feature: Martial Arts Bonus Action Strike").distinct().toTypedArray(),
                    breakdown = "Bonus Action Hit: $unarmedAbil (${if (unarmedMod >= 0) "+$unarmedMod" else "$unarmedMod"}) + PB (+$pb) • Dmg: $unarmedDice + $unarmedAbil (${if (unarmedMod >= 0) "+$unarmedMod" else "$unarmedMod"})"
                )
            )
            if (monkLvl >= 2) {
                val flurryStrikes = if (monkLvl >= 10) 3 else 2
                val heightenedTag = if (monkLvl >= 10) " (Heightened Focus: 3 Strikes!)" else ""
                actions.add(
                    ResolvedAttackAction(
                        id = "monk-flurry-of-blows",
                        name = "Flurry of Blows ($flurryStrikes Strikes • 1 Focus)",
                        actionCategory = "unarmed",
                        castingTime = "1 Bonus Action",
                        range = unarmedRange,
                        isProficient = true,
                        attackAbility = unarmedAbil,
                        toHitBonus = unarmedMod + pb + unarmedGlobalHit - exhPenalty,
                        baseDamageDice = unarmedDice,
                        damageBonus = unarmedMod + unarmedGlobalDmg,
                        damageType = unarmedDmgType,
                        eligibleRiders = availableRiders.filter {
                            if (it.id == "rider-rage" && unarmedRageApplied) return@filter false
                            it.appliesTo in listOf("damage", "melee_damage", "attack_damage", "attack_roll", "attack_and_save")
                        }.toTypedArray(),
                        activeTriggers = (unarmedTriggers.toList() + "Focus Action (1 Focus Point): Make $flurryStrikes independent Unarmed Strikes$heightenedTag").distinct().toTypedArray(),
                        breakdown = "1 Focus • $flurryStrikes× Unarmed Strikes (+${unarmedMod + pb + unarmedGlobalHit - exhPenalty} to hit, $unarmedDice${if (unarmedMod + unarmedGlobalDmg >= 0) "+${unarmedMod + unarmedGlobalDmg}" else "${unarmedMod + unarmedGlobalDmg}"} each)"
                    )
                )
            }
        }
        if (monkLvl >= 3) {
            val deflectBonus = dexMod + monkLvl
            val deflectScope = if (monkLvl >= 13) "ANY damage type (Deflect Energy)" else "Bludgeoning, Piercing, or Slashing"
            val deflectDc = 8 + pb + dexMod
            val maSides = max(6, monkMartialArtsDieSides)
            actions.add(
                ResolvedAttackAction(
                    id = "monk-deflect-attacks",
                    name = if (monkLvl >= 13) "Deflect Energy (Reaction)" else "Deflect Attacks (Reaction)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "Self",
                    isProficient = true,
                    attackAbility = "DEX",
                    baseDamageDice = "1d10",
                    damageBonus = deflectBonus,
                    damageType = "reduction",
                    activeTriggers = arrayOf(
                        "2024 Monk Lv $monkLvl (0 Focus): Reduce incoming $deflectScope attack damage by 1d10 + DEX ($dexMod) + Monk Lv ($monkLvl)",
                        "If reduced to 0, spend 1 Focus to use Deflect Redirect (DEX Save DC $deflectDc, 2d$maSides + DEX)"
                    ),
                    breakdown = "Reaction (0 Focus) • Damage Reduction: 1d10 + $deflectBonus (DEX $dexMod + Monk $monkLvl)"
                )
            )
            actions.add(
                ResolvedAttackAction(
                    id = "monk-deflect-redirect",
                    name = "Deflect Redirect (1 Focus)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "5 ft. / 60 ft.",
                    isProficient = true,
                    attackAbility = "DEX",
                    saveAbility = "DEX",
                    saveDC = deflectDc,
                    saveHalfDamage = false,
                    baseDamageDice = "2d$maSides",
                    damageBonus = dexMod,
                    damageType = "force",
                    activeTriggers = arrayOf(
                        "2024 Monk Lv $monkLvl (1 Focus): After reducing an attack to 0 damage with Deflect Attacks, redirect at a target (DEX Save DC $deflectDc or 2d$maSides + DEX)"
                    ),
                    breakdown = "Reaction (1 Focus) • Save DC $deflectDc DEX • Dmg: 2d$maSides${if (dexMod >= 0) "+$dexMod" else "$dexMod"}"
                )
            )
        }

        // 3. Prepared Combat & Healing Spells + Cantrips
        val primarySpellStat = spellcastingStats.firstOrNull()
        val hasHealerFeat = char.feats?.any { it.id == "healer" } == true
        val isLifeCleric = char.classes?.any { it.classId == "cleric" && it.level >= 3 && it.subclassId?.contains("life", ignoreCase = true) == true } == true
        val hasAgonizingBlastChoice = activeChosenFeatureIds.contains("inv-agonizing-blast")
        val hasClericPotentChoice = activeChosenFeatureIds.contains("cleric-potent-spellcasting")
        val hasDruidPotentChoice = activeChosenFeatureIds.contains("druid-potent-spellcasting")

        val isStarsDruid3Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 3 && it.subclassId?.contains("star", ignoreCase = true) == true
        } == true
        val starMapUsed = char.resources?.find { it.resourceId.equals("starry-form", ignoreCase = true) }?.usedUses ?: 0
        val starMapMax = max(1, wisMod)

        knownSpells.filter { it.spell.level == 0 || it.prepared }.forEach { ks ->
            val sp = ks.spell
            if (sp.id.equals("shillelagh", ignoreCase = true)) return@forEach
            val mech = sp.mechanics
            val normMech = normalizeSpellActionMechanics(sp.id, mech)
            val actType = normMech.actionType
            val resolvedSaveAbil = normMech.saveAbility
            val resolvedSaveHalf = normMech.saveHalfDamage
            if (actType in listOf("attack", "save", "auto_damage", "heal") || sp.level == 0) {
                // Multiclass-aware spellcasting stat lookup: match the spell's class list to the character's caster classes
                val matchedCastStat = spellcastingStats.find { stat ->
                    sp.classes.any { c -> c.equals(stat.classId, ignoreCase = true) } ||
                        (stat.classId in listOf("fighter", "rogue") && sp.classes.any { c -> c.equals("wizard", ignoreCase = true) })
                } ?: primarySpellStat
                val spellAbilName = matchedCastStat?.ability ?: "INT"
                val spellToHit = matchedCastStat?.attackBonus ?: (pb + 3)
                val spellDc = matchedCastStat?.saveDC ?: (8 + pb + 3)
                val spellMod = matchedCastStat?.modifier ?: 3

                // 2024 PHB True Strike: uses equipped weapon base dice + Spellcasting Mod as Radiant + extra 1d6/2d6/3d6 at Lv 5/11/17!
                val isTrueStrike = sp.id.equals("true-strike", ignoreCase = true)
                val trueStrikeWeapon = if (isTrueStrike) equippedWeapons.firstOrNull()?.item else null
                val trueStrikeExtraDice = if (isTrueStrike) {
                    when {
                        char.level >= 17 -> "3d6"
                        char.level >= 11 -> "2d6"
                        char.level >= 5 -> "1d6"
                        else -> null
                    }
                } else null

                val firstDmg = mech?.damage?.firstOrNull() ?: when (sp.id.lowercase()) {
                    "conjure-volley" -> SpellDamagePart(dice = "8d8", type = "force")
                    "glyph-of-warding" -> SpellDamagePart(dice = "5d8", type = "elemental")
                    else -> null
                }
                val scaledDice = when {
                    isTrueStrike -> trueStrikeWeapon?.damageDice ?: firstDmg?.dice ?: "1d6"
                    sp.level == 0 && firstDmg != null && !mech?.cantripScaling.isNullOrEmpty() -> {
                        when {
                            char.level >= 17 -> mech?.cantripScaling?.get("17") ?: firstDmg.dice
                            char.level >= 11 -> mech?.cantripScaling?.get("11") ?: firstDmg.dice
                            char.level >= 5 -> mech?.cantripScaling?.get("5") ?: firstDmg.dice
                            else -> firstDmg.dice
                        }
                    }
                    else -> firstDmg?.dice
                }

                // Global Spell Damage & Healing Modifiers from modSources (Items, Active Buffs, Feats, Class Features)
                val globalSpellDmg = if (firstDmg != null) {
                    ModifierCalculator.getSpellDamageBonus(
                        modSources,
                        conditionContext,
                        isCantrip = sp.level == 0,
                        damageType = firstDmg.type,
                        school = sp.school
                    )
                } else 0
                val globalSpellHeal = if (mech?.healing != null) {
                    ModifierCalculator.getSpellHealingBonus(modSources, conditionContext)
                } else 0

                // Automatic Class & Subclass Spell Damage Modifiers (strictly gated on chosen 2024 options!)
                val autoAgonizingBlast = hasAgonizingBlastChoice && warlockLvl >= 2 && sp.level == 0 && firstDmg != null && sp.classes.any { it.equals("warlock", ignoreCase = true) }
                val autoEmpoweredEvocation = isEvoker && wizardLvl >= 10 && firstDmg != null && sp.school.equals("Evocation", ignoreCase = true) && sp.classes.any { it.equals("wizard", ignoreCase = true) }
                val chosenDraconicElem = activeChosenFeatureIds
                    .firstOrNull { it.startsWith("draconic-elem:", ignoreCase = true) }
                    ?.removePrefix("draconic-elem:")
                    ?.lowercase()
                    ?: "fire"
                val autoElementalAffinity = isDraconicSorcerer && sorcererLvl >= 6 && firstDmg != null &&
                    firstDmg.type.equals(chosenDraconicElem, ignoreCase = true)
                val autoRadiantSoul = isCelestialWarlock && warlockLvl >= 6 && firstDmg != null &&
                    firstDmg.type.lowercase() in listOf("radiant", "fire")
                val autoPotentSpellcasting = firstDmg != null && sp.level == 0 && (
                    (hasClericPotentChoice && clericLvl >= 7 && sp.classes.any { it.equals("cleric", ignoreCase = true) }) ||
                        (hasDruidPotentChoice && druidLvl >= 7 && sp.classes.any { it.equals("druid", ignoreCase = true) })
                    )

                var classFeatureSpellDmg = 0
                val classFeatureDmgLabels = mutableListOf<String>()
                if (autoAgonizingBlast && chaMod > 0) {
                    classFeatureSpellDmg += chaMod
                    classFeatureDmgLabels.add("Agonizing Blast +$chaMod CHA")
                }
                if (autoEmpoweredEvocation && intMod > 0) {
                    classFeatureSpellDmg += intMod
                    classFeatureDmgLabels.add("Empowered Evocation +$intMod INT")
                }
                if (autoElementalAffinity && chaMod > 0) {
                    classFeatureSpellDmg += chaMod
                    classFeatureDmgLabels.add("Elemental Affinity +$chaMod CHA")
                }
                if (autoRadiantSoul && chaMod > 0) {
                    classFeatureSpellDmg += chaMod
                    classFeatureDmgLabels.add("Radiant Soul +$chaMod CHA")
                }
                if (autoPotentSpellcasting && wisMod > 0) {
                    classFeatureSpellDmg += wisMod
                    classFeatureDmgLabels.add("Potent Spellcasting +$wisMod WIS")
                }

                val inherentSpellModOnDmg = firstDmg?.addSpellMod == true ||
                    sp.id in setOf("true-strike", "shillelagh", "flame-blade", "spiritual-weapon")
                val inherentSpellModOnHeal = mech?.healing?.addSpellMod == true ||
                    sp.id in setOf("cure-wounds", "healing-word", "mass-cure-wounds", "mass-healing-word")

                val totalSpellDmgBonus = (firstDmg?.flatBonus ?: 0) +
                    (if (inherentSpellModOnDmg) spellMod else 0) +
                    globalSpellDmg +
                    classFeatureSpellDmg

                val totalSpellHealBonus = (mech?.healing?.flatBonus ?: 0) +
                    (if (inherentSpellModOnHeal) spellMod else 0) +
                    globalSpellHeal +
                    (if (isLifeCleric && sp.level > 0 && mech?.healing != null) (2 + sp.level) else 0)

                // Always exclude the 3 auto-evaluated class riders from manual rider checkboxes; allow Hex/Celestial Revelation/Goliath/Seeking Spell!
                val isEnchantmentOrIllusion = sp.school.equals("Enchantment", ignoreCase = true) || sp.school.equals("Illusion", ignoreCase = true)
                val isWizardSpellOrUnscoped = sp.classes.isEmpty() || sp.classes.any { it.equals("wizard", ignoreCase = true) }
                val eligibleRiders = availableRiders.filter { r ->
                    if (r.id in setOf("rider-agonizing-blast", "rider-empowered-evocation", "rider-elemental-affinity")) return@filter false
                    if (r.id == "rider-overchannel" && !(sp.level in 1..5 && isWizardSpellOrUnscoped)) return@filter false
                    if (r.id == "rider-goo-psychic-spells" && !isEnchantmentOrIllusion) return@filter false
                    when (r.appliesTo) {
                        "spell_cast" -> true
                        "spell_save" -> resolvedSaveAbil != null
                        "spell_damage", "damage" -> firstDmg != null
                        "cantrip_damage" -> sp.level == 0 && firstDmg != null
                        "attack_damage", "attack_roll", "spell_attack_roll", "attack_and_save" -> actType == "attack"
                        else -> false
                    }
                }.toTypedArray()

                val grantSlot = spellGrantSlots.find { it.selectedSpellId == sp.id }
                val starMapFreeAvail = isStarsDruid3Plus && sp.id.equals("guiding-bolt", ignoreCase = true) && starMapUsed < starMapMax
                val freeCastAvail = (grantSlot != null && grantSlot.grantsFreeCastPerLongRest && !grantSlot.freeCastUsed) || starMapFreeAvail

                // 2024 PHB Spell Sniper (+60 ft. on attack spells >= 10 ft.) & Illusionist Improved Illusions (+60 ft. on Illusion spells)
                val isIllusionist3Plus = wizardLvl >= 3 && wizardCls?.subclassId?.contains("illusion", ignoreCase = true) == true
                val isGooWarlock3Plus = char.classes?.any {
                    it.classId.equals("warlock", ignoreCase = true) && it.level >= 3 && it.subclassId?.contains("greatoldone", ignoreCase = true) == true
                } == true
                val isDiviner6Plus = wizardLvl >= 6 && wizardCls?.subclassId?.contains("diviner", ignoreCase = true) == true
                val isAbjurer10Plus = wizardLvl >= 10 && wizardCls?.subclassId?.contains("abjurer", ignoreCase = true) == true
                val isPhantasmalSummon = isIllusionist3Plus && wizardLvl >= 6 && sp.id.lowercase() in setOf("summon-beast", "summon-fey")
                val isIllusionSpellEffective = sp.school.equals("Illusion", ignoreCase = true) || isPhantasmalSummon
                val isWarlockSpell = sp.classes.any { it.equals("warlock", ignoreCase = true) }
                val hasEldritchSpear = activeChosenFeatureIds.contains("inv-eldritch-spear")
                val hasRepellingBlast = activeChosenFeatureIds.contains("inv-repelling-blast")
                val eldritchSpearBonusFt = if (hasEldritchSpear && warlockLvl >= 2 && sp.level == 0 && firstDmg != null && isWarlockSpell) {
                    30 * warlockLvl
                } else 0
                val illusionBonusFt = if (isIllusionist3Plus && isIllusionSpellEffective) 60 else 0
                val sniperBonusFt = if (actType == "attack" && hasSpellSniper) 60 else 0
                val totalBonusRangeFt = illusionBonusFt + sniperBonusFt + eldritchSpearBonusFt
                val effectiveSpellRange = if (totalBonusRangeFt > 0) {
                    val m = Regex("""^(\d+)\s*(ft\.?|feet)""", RegexOption.IGNORE_CASE).find(sp.range.trim())
                    val baseFt = m?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (baseFt != null && baseFt >= 10) "${baseFt + totalBonusRangeFt} ft." else sp.range
                } else sp.range
                val effectiveSpellCastingTime = if (isIllusionist3Plus && sp.id.equals("minor-illusion", ignoreCase = true)) {
                    "1 Bonus Action"
                } else sp.castingTime

                val spellTriggers = buildList {
                    if (eldritchSpearBonusFt > 0) {
                        add("Eldritch Spear: +$eldritchSpearBonusFt ft. cantrip range")
                    }
                    if (hasRepellingBlast && warlockLvl >= 2 && sp.level == 0 && actType == "attack" && isWarlockSpell) {
                        add("Repelling Blast: Push Large or smaller target 10 ft. straight away on hit")
                    }
                    if (ks.source.equals("invocation_at_will", ignoreCase = true)) {
                        add("Eldritch Invocation (At-Will): Cast without expending a spell slot")
                    }
                    if (isIllusionist3Plus && isIllusionSpellEffective) {
                        add("Improved Illusions: No Verbal (V) component required${if (sp.id.equals("minor-illusion", ignoreCase = true)) " • Bonus Action Cast" else ""}")
                    }
                    if (isGooWarlock3Plus && isEnchantmentOrIllusion) {
                        add("Psychic Spells: Cast Enchantment/Illusion Warlock spells without V/S components")
                    }
                    if (isDiviner6Plus && sp.level >= 2 && sp.school.equals("Divination", ignoreCase = true)) {
                        add("Expert Divination (Heads-Up): Recover 1 lower-level slot (up to Lv 5) manually")
                    }
                    if (isAbjurer10Plus && sp.id.lowercase() in setOf("counterspell", "dispel-magic")) {
                        add("Spell Breaker (Heads-Up): Add +$pb (PB) to ability checks; failed Counterspell doesn't expend slot")
                    }
                    if (isGooWarlock3Plus && warlockLvl >= 14 && sp.id.equals("summon-aberration", ignoreCase = true)) {
                        val thrallTemp = warlockLvl + max(0, chaMod)
                        add("Create Thrall (GOO Lv 14+): 0 Concentration (1 min), +$thrallTemp Temp HP, & +${max(1, chaMod)} Psychic vs Hexed target")
                    }
                    if (grantSlot != null && grantSlot.grantsFreeCastPerLongRest && !grantSlot.freeCastUsed) {
                        add("${grantSlot.sourceName}: 1/LR Free Cast Ready")
                    } else if (starMapFreeAvail) {
                        add("Star Map: Free Guiding Bolt (${starMapMax - starMapUsed}/$starMapMax charges left)")
                    }
                    if (isTrueStrike) {
                        val wpnLabel = trueStrikeWeapon?.name ?: "Weapon"
                        add("2024 True Strike: $wpnLabel ($scaledDice)${if (trueStrikeExtraDice != null) " + $trueStrikeExtraDice Radiant" else ""} using $spellAbilName")
                    }
                    if (inherentSpellModOnDmg) add("+$spellMod $spellAbilName Mod included in Damage")
                    classFeatureDmgLabels.forEach { add(it) }
                    if (globalSpellDmg != 0) add("Active/Item Spell Dmg Mod (+$globalSpellDmg)")
                    if (isEvoker && wizardLvl >= 3 && sp.level == 0 && firstDmg != null) add("Potent Cantrip (Half Dmg on Miss/Save)")
                    if (sp.id == "sorcerous-burst") add("Exploding d8s on rolled 8s")
                    if (sp.id == "eldritch-blast") {
                        val ebBeams = when {
                            char.level >= 17 -> 4
                            char.level >= 11 -> 3
                            char.level >= 5 -> 2
                            else -> 1
                        }
                        if (ebBeams > 1) add("Multi-Beam: $ebBeams independent Spell Attacks (1d10 each)")
                    }
                    if (sp.id == "scorching-ray") add("Multi-Ray: 3+ independent Spell Attacks (2d6 Fire each, +1 ray/upcast)")
                    if (sp.id == "steel-wind-strike") add("Multi-Attack: 5 independent Melee Spell Attacks (6d10 Force each)")
                    if (sp.id == "magic-missile") add("Multi-Dart: 3+ Auto-Hit Darts (1d4+1 Force each, +1 dart/upcast)")
                    if (sp.id == "chromatic-orb") add("2024 Leap: Matching d8 damage dice bounce to another target within 30 ft.")
                    if (actType == "heal" && hasHealerFeat) add("Feat: Healer (Reroll 1s)")
                    if (actType == "attack" && hasSpellSniper) add("Feat: Spell Sniper (Ignore Cover, No Melee Disadv, +60 ft. Range)")
                    if (actType == "heal" && isLifeCleric && sp.level > 0) add("Feature: Disciple of Life (+${2 + sp.level} HP)")
                    if (actType == "heal" && isLifeCleric && clericLvl >= 6 && sp.level > 0) add("Feature: Blessed Healer (You also regain +${2 + sp.level} HP)")
                    if (actType == "heal" && isLifeCleric && clericLvl >= 17) add("Feature: Supreme Healing (All Healing Dice Maximized)")
                    eligibleRiders.forEach { r -> add("${r.name} (${r.dice ?: r.formula ?: "Rider"})") }
                }.toTypedArray()

                val breakdownStr = when {
                    actType == "attack" -> "Spell Attack +$spellToHit ($spellAbilName ${if (spellMod >= 0) "+$spellMod" else "$spellMod"}, PB +$pb)${if (scaledDice != null) " • Dmg: $scaledDice${if (totalSpellDmgBonus > 0) "+$totalSpellDmgBonus" else ""}" else ""}"
                    resolvedSaveAbil != null -> "Save DC $spellDc $resolvedSaveAbil (8 + $spellAbilName ${if (spellMod >= 0) "+$spellMod" else "$spellMod"} + PB +$pb)${if (scaledDice != null) " • Dmg: $scaledDice${if (totalSpellDmgBonus > 0) "+$totalSpellDmgBonus" else ""}" else ""}"
                    scaledDice != null -> "Auto-Hit • Dmg: $scaledDice${if (totalSpellDmgBonus > 0) "+$totalSpellDmgBonus" else ""}"
                    mech?.healing != null -> "Heal: ${mech.healing.dice}${if (totalSpellHealBonus > 0) "+$totalSpellHealBonus" else ""}"
                    else -> sp.school
                }

                actions.add(
                    ResolvedAttackAction(
                        id = sp.id,
                        name = sp.name,
                        actionCategory = if (sp.level == 0) "cantrip" else "spell",
                        castingTime = effectiveSpellCastingTime,
                        range = effectiveSpellRange,
                        isProficient = true,
                        attackAbility = spellAbilName,
                        toHitBonus = if (actType == "attack") spellToHit else null,
                        saveAbility = resolvedSaveAbil,
                        saveDC = if (resolvedSaveAbil != null) spellDc else null,
                        saveHalfDamage = resolvedSaveHalf || (isEvoker && wizardLvl >= 3 && sp.level == 0 && firstDmg != null),
                        baseDamageDice = scaledDice,
                        damageBonus = totalSpellDmgBonus,
                        damageType = firstDmg?.type,
                        healingDice = mech?.healing?.dice,
                        healingBonus = totalSpellHealBonus,
                        spellLevel = sp.level,
                        isConcentration = sp.isConcentration,
                        isRitual = sp.isRitual,
                        eligibleRiders = eligibleRiders,
                        activeTriggers = spellTriggers,
                        freeCastAvailable = freeCastAvail,
                        grantSlotId = grantSlot?.slotId,
                        breakdown = breakdownStr
                    )
                )
            }
        }

        // 4. Item-Granted Spells (Wands, Staves, Rings, Boots with mechanics.grantedSpells + Wand of Magic Missiles fallback)
        val spellById = catalog.spells.associateBy { it.id }
        inventory.filter { inv ->
            val hasSpells = !(inv.item.mechanics?.grantedSpells.isNullOrEmpty()) ||
                inv.item.id.equals("wand-magic-missiles", ignoreCase = true)
            inv.equipped && (!inv.item.requiresAttunement || inv.isAttuned) &&
                inv.isIdentified && hasSpells
        }.forEach { inv ->
            val itemName = inv.item.trueName ?: inv.item.name
            val currCharges = inv.currentUses ?: inv.item.uses ?: inv.item.usesMax ?: 0
            val maxCharges = inv.item.usesMax
            val effectiveGrantedSpells = inv.item.mechanics?.grantedSpells?.takeIf { it.isNotEmpty() }
                ?: if (inv.item.id.equals("wand-magic-missiles", ignoreCase = true)) {
                    arrayOf(ItemGrantedSpell(spellId = "magic-missile", spellName = "Magic Missile", chargeCost = 1, castAtLevel = 1))
                } else emptyArray()
            effectiveGrantedSpells.forEach { gs ->
                val sp = spellById[gs.spellId]
                val spellName = gs.spellName ?: sp?.name ?: gs.spellId
                val mech = sp?.mechanics
                val firstDmg = mech?.damage?.firstOrNull()
                val spellDc = primarySpellStat?.saveDC ?: (8 + pb + 3)
                val spellToHit = primarySpellStat?.attackBonus ?: (pb + 3)
                val chargeTag = if (maxCharges != null && maxCharges > 0) " [$currCharges/$maxCharges chg]" else ""
                val isWandMm = inv.item.id.equals("wand-magic-missiles", ignoreCase = true) && gs.spellId.equals("magic-missile", ignoreCase = true)
                actions.add(
                    ResolvedAttackAction(
                        id = "item-spell-${inv.item.id}-${gs.spellId}",
                        name = "$spellName ($itemName)$chargeTag",
                        actionCategory = "spell",
                        castingTime = sp?.castingTime ?: "1 Action",
                        range = sp?.range ?: "120 ft.",
                        isProficient = true,
                        attackAbility = primarySpellStat?.ability ?: "INT",
                        toHitBonus = if (mech?.actionType == "attack") spellToHit else null,
                        saveAbility = mech?.saveAbility,
                        saveDC = if (mech?.saveAbility != null) spellDc else null,
                        saveHalfDamage = mech?.saveHalfDamage ?: false,
                        baseDamageDice = firstDmg?.dice ?: if (isWandMm) "3d4" else null,
                        damageBonus = firstDmg?.flatBonus ?: if (isWandMm) 3 else 0,
                        damageType = firstDmg?.type ?: if (isWandMm) "force" else null,
                        healingDice = mech?.healing?.dice,
                        healingBonus = mech?.healing?.flatBonus ?: 0,
                        spellLevel = gs.castAtLevel ?: sp?.level ?: 1,
                        isConcentration = sp?.isConcentration ?: false,
                        isRitual = false,
                        activeTriggers = arrayOf(
                            if (isWandMm) "Magic Item: $itemName (Spend 1–7 charges: Slot Level = Charges, fires 2+Charges darts of 1d4+1 Force)"
                            else "Magic Item: $itemName (Cost: ${gs.chargeCost} charge${if (gs.chargeCost == 1) "" else "s"})"
                        ),
                        freeCastAvailable = true,
                        breakdown = if (isWandMm) "Cast via $itemName • 1–7 charges (+1 dart/charge)$chargeTag"
                        else "Cast via $itemName • Cost: ${gs.chargeCost} charge${if (gs.chargeCost == 1) "" else "s"}$chargeTag"
                    )
                )
            }
        }

        // 5. Species Combat & Healing Feature Actions (Dragonborn Breath Weapon, Aasimar Healing Hands)
        val raceLowerForActions = char.raceId.lowercase()
        val traitIdsForActions = (char.traits?.map { it.id.lowercase() } ?: emptyList()).toSet()
        if (raceLowerForActions.startsWith("dragonborn") || traitIdsForActions.contains("breath-weapon")) {
            val chosenDragonElem = activeChosenFeatureIds
                .find { it.startsWith("dragon-ancestry-") }
                ?.removePrefix("dragon-ancestry-")
                ?.lowercase()
            val breathElem = when {
                raceLowerForActions.startsWith("dragonborn-black") || raceLowerForActions.startsWith("dragonborn-copper") -> "acid"
                raceLowerForActions.startsWith("dragonborn-blue") || raceLowerForActions.startsWith("dragonborn-bronze") -> "lightning"
                raceLowerForActions.startsWith("dragonborn-brass") || raceLowerForActions.startsWith("dragonborn-gold") || raceLowerForActions.startsWith("dragonborn-red") -> "fire"
                raceLowerForActions.startsWith("dragonborn-green") -> "poison"
                raceLowerForActions.startsWith("dragonborn-silver") || raceLowerForActions.startsWith("dragonborn-white") -> "cold"
                chosenDragonElem != null -> chosenDragonElem
                else -> "fire"
            }
            val breathDice = when {
                char.level >= 17 -> "4d10"
                char.level >= 11 -> "3d10"
                char.level >= 5 -> "2d10"
                else -> "1d10"
            }
            val conMod = effModMap["con"] ?: 0
            val breathDc = 8 + pb + conMod
            val elemLabel = breathElem.replaceFirstChar { it.uppercase() }
            actions.add(
                ResolvedAttackAction(
                    id = "species-breath-weapon",
                    name = "Breath Weapon ($elemLabel)",
                    actionCategory = "feature",
                    castingTime = "1 Attack (Replace)",
                    range = "15 ft. Cone / 30 ft. Line",
                    isProficient = true,
                    attackAbility = "CON",
                    saveAbility = "DEX",
                    saveDC = breathDc,
                    saveHalfDamage = true,
                    baseDamageDice = breathDice,
                    damageBonus = 0,
                    damageType = breathElem,
                    activeTriggers = arrayOf("Species: Dragonborn (PB/LR • Replaces 1 Attack • Half Dmg on DEX Save)"),
                    breakdown = "Save DC $breathDc DEX (8 + CON ${if (conMod >= 0) "+$conMod" else "$conMod"} + PB +$pb) • Dmg: $breathDice $elemLabel"
                )
            )
        }
        if (raceLowerForActions.startsWith("aasimar") || traitIdsForActions.contains("healing-hands")) {
            val healDice = "${pb}d4"
            actions.add(
                ResolvedAttackAction(
                    id = "species-healing-hands",
                    name = "Healing Hands",
                    actionCategory = "feature",
                    castingTime = "1 Magic Action",
                    range = "Touch",
                    isProficient = true,
                    healingDice = healDice,
                    healingBonus = 0,
                    activeTriggers = arrayOf("Species: Aasimar (1/Long Rest • Restores ${pb}d4 HP)"),
                    breakdown = "Heal: $healDice HP (1/Long Rest)"
                )
            )
        }
        val isCelestialRevActiveAct = char.activeModifiers?.any {
            it.sourceId.equals("celestial-revelation", ignoreCase = true) ||
                it.modifier.target.equals("celestial_revelation", ignoreCase = true)
        } == true
        if ((raceLowerForActions.startsWith("aasimar") || traitIdsForActions.contains("inner-radiance")) &&
            char.level >= 3 && isCelestialRevActiveAct &&
            (activeChosenFeatureIds.contains("aasimar-radiance") || raceLowerForActions == "aasimar-radiance" || traitIdsForActions.contains("inner-radiance"))
        ) {
            actions.add(
                ResolvedAttackAction(
                    id = "species-inner-radiance-aura",
                    name = "Inner Radiance Aura (+$pb Radiant AoE)",
                    actionCategory = "feature",
                    castingTime = "End of Turn (10 ft. Emanation)",
                    range = "10 ft.",
                    isProficient = true,
                    damageBonus = pb,
                    damageType = "radiant",
                    activeTriggers = arrayOf("Species: Aasimar (Inner Radiance) — At the end of each turn while Celestial Revelation is active, deal $pb Radiant damage to each creature within 10 ft."),
                    breakdown = "End of Turn Aura • $pb Radiant Damage (10 ft. Emanation)"
                )
            )
        }
        // Batch 7 Goliath Giant Ancestry Active Actions (Stone's Endurance, Storm's Thunder, Cloud's Jaunt)
        val conModSpecies = effModMap["con"] ?: 0
        if (activeChosenFeatureIds.contains("giant-stone") || raceLowerForActions == "goliath-stone" || traitIdsForActions.contains("stones-endurance")) {
            actions.add(
                ResolvedAttackAction(
                    id = "species-stones-endurance",
                    name = "Stone's Endurance (Reduce Dmg 1d12${if (conModSpecies >= 0) "+$conModSpecies" else "$conModSpecies"})",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "Self",
                    isProficient = true,
                    baseDamageDice = "1d12",
                    damageBonus = conModSpecies,
                    damageType = "reduction",
                    activeTriggers = arrayOf("Species: Goliath (1 Giant Ancestry) — Reaction when taking damage to reduce damage by 1d12 + CON ($conModSpecies)"),
                    breakdown = "1 Giant Ancestry • Damage Reduction: 1d12${if (conModSpecies >= 0) "+$conModSpecies" else "$conModSpecies"}"
                )
            )
        }
        if (activeChosenFeatureIds.contains("giant-storm") || raceLowerForActions == "goliath-storm" || traitIdsForActions.contains("storms-thunder")) {
            actions.add(
                ResolvedAttackAction(
                    id = "species-storms-thunder",
                    name = "Storm's Thunder (Reaction 1d8 Thunder)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "60 ft.",
                    isProficient = true,
                    baseDamageDice = "1d8",
                    damageBonus = 0,
                    damageType = "thunder",
                    activeTriggers = arrayOf("Species: Goliath (1 Giant Ancestry) — Reaction when damaged by a creature within 60 ft. to deal 1d8 Thunder damage"),
                    breakdown = "1 Giant Ancestry • Reaction Retaliation: 1d8 Thunder"
                )
            )
        }
        if (activeChosenFeatureIds.contains("giant-cloud") || raceLowerForActions == "goliath-cloud" || traitIdsForActions.contains("clouds-jaunt")) {
            actions.add(
                ResolvedAttackAction(
                    id = "species-clouds-jaunt",
                    name = "Cloud's Jaunt (30 ft. Teleport)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "30 ft.",
                    isProficient = true,
                    activeTriggers = arrayOf("Species: Goliath (1 Giant Ancestry) — Bonus Action teleport up to 30 ft. to an unoccupied space you can see"),
                    breakdown = "1 Giant Ancestry • Bonus Action 30 ft. Teleport"
                )
            )
        }

        // 5b. Subclass Signature Feature Actions (World Tree Vitality, Shadow Arts Darkness, Fiend Dark One's Blessing, Clockwork Bastion of Law, Lore Cutting Words)
        val isWorldTree3Plus = char.classes?.any {
            it.classId.equals("barbarian", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("worldtree", ignoreCase = true) == true)
        } == true
        if (isWorldTree3Plus && isRaging) {
            val wtDice = "${rageBonusValue}d6"
            actions.add(
                ResolvedAttackAction(
                    id = "world-tree-vitality",
                    name = "Vitality of the Tree (Ally Temp HP)",
                    actionCategory = "feature",
                    castingTime = "Start of Turn (While Raging)",
                    range = "10 ft.",
                    isProficient = true,
                    baseDamageDice = wtDice,
                    damageType = "temp_hp",
                    activeTriggers = arrayOf("Subclass: World Tree Barbarian — Grant an ally within 10 ft. $wtDice Temp HP at the start of your turn while Raging"),
                    breakdown = "Temp HP: $wtDice (0 cost while Raging)"
                )
            )
        }
        val isShadowMonk3Plus = char.classes?.any {
            it.classId.equals("monk", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("shadow", ignoreCase = true) == true)
        } == true
        if (isShadowMonk3Plus) {
            actions.add(
                ResolvedAttackAction(
                    id = "shadow-arts-darkness",
                    name = "Shadow Arts: Darkness (1 Focus)",
                    actionCategory = "feature",
                    castingTime = "1 Magic Action",
                    range = "60 ft.",
                    isProficient = true,
                    isConcentration = true,
                    activeTriggers = arrayOf("Subclass: Warrior of Shadow (1 Focus) — Cast Darkness without components; you can see inside your own Darkness!"),
                    breakdown = "1 Focus • Darkness (15-ft. Sphere, You See Through)"
                )
            )
        }
        val fiendCls = char.classes?.find {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("fiend", ignoreCase = true) == true)
        }
        if (fiendCls != null) {
            val blessingTemp = max(1, chaMod) + fiendCls.level
            actions.add(
                ResolvedAttackAction(
                    id = "fiend-dark-ones-blessing",
                    name = "Dark One's Blessing (+$blessingTemp Temp HP)",
                    actionCategory = "feature",
                    castingTime = "On Enemy Reduced to 0 HP",
                    range = "10 ft.",
                    isProficient = true,
                    damageBonus = blessingTemp,
                    damageType = "temp_hp",
                    activeTriggers = arrayOf("Subclass: Fiend Patron — Gain $blessingTemp Temp HP (CHA + Warlock Level) when an enemy within 10 ft. drops to 0 HP"),
                    breakdown = "Temp HP: +$blessingTemp (CHA ${max(1, chaMod)} + Warlock ${fiendCls.level})"
                )
            )
        }
        val bastionMod = char.activeModifiers?.find {
            it.sourceId.equals("bastion-of-law", ignoreCase = true) ||
                it.modifier.target.equals("bastion_of_law", ignoreCase = true)
        }
        if (bastionMod != null) {
            val wardDiceCount = (bastionMod.modifier.value ?: 1).coerceIn(1, 5)
            actions.add(
                ResolvedAttackAction(
                    id = "clockwork-bastion-roll",
                    name = "Bastion of Law Ward (${wardDiceCount}d8 Reduction)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction (On Taking Damage)",
                    range = "30 ft.",
                    isProficient = true,
                    baseDamageDice = "${wardDiceCount}d8",
                    damageType = "reduction",
                    activeTriggers = arrayOf("Subclass: Clockwork Sorcerer — Roll ${wardDiceCount}d8 to reduce incoming damage (consumes active ward)"),
                    breakdown = "Reaction • Damage Reduction: ${wardDiceCount}d8"
                )
            )
        }
        val loreBardCls = char.classes?.find {
            it.classId.equals("bard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("lore", ignoreCase = true) == true)
        }
        if (loreBardCls != null) {
            val bSides = if (loreBardCls.level >= 15) 12 else if (loreBardCls.level >= 10) 10 else if (loreBardCls.level >= 5) 8 else 6
            actions.add(
                ResolvedAttackAction(
                    id = "bard-cutting-words",
                    name = "Cutting Words (-1d$bSides Reaction)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "60 ft.",
                    isProficient = true,
                    baseDamageDice = "1d$bSides",
                    damageType = "penalty",
                    activeTriggers = arrayOf("Subclass: College of Lore (1 Bardic Inspiration) — Subtract 1d$bSides from an enemy's attack roll, ability check, or damage roll"),
                    breakdown = "1 Bardic Insp. • Enemy Roll Penalty: -1d$bSides"
                )
            )
        }
        // Batch 5b Feature Actions: Light Cleric Radiance of the Dawn, Celestial Searing Vengeance, Champion Survivor Heal
        val lightClericCls = char.classes?.find {
            it.classId.equals("cleric", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("light", ignoreCase = true) == true)
        }
        if (lightClericCls != null) {
            val clericDc = spellcastingStats.find { it.classId.equals("cleric", ignoreCase = true) }?.saveDC ?: (8 + pb + wisMod)
            actions.add(
                ResolvedAttackAction(
                    id = "light-radiance-of-the-dawn",
                    name = "Radiance of the Dawn (2d10+${lightClericCls.level} Radiant)",
                    actionCategory = "feature",
                    castingTime = "1 Magic Action",
                    range = "30 ft. Emanation",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "CON",
                    saveDC = clericDc,
                    saveHalfDamage = true,
                    baseDamageDice = "2d10",
                    damageBonus = lightClericCls.level,
                    damageType = "radiant",
                    activeTriggers = arrayOf("Subclass: Light Domain (1 Channel Divinity) — Dispels Darkness within 30 ft. and deals 2d10 + ${lightClericCls.level} Radiant (CON Save DC $clericDc, half on save)"),
                    breakdown = "1 Channel Divinity • Save DC $clericDc CON • Dmg: 2d10+${lightClericCls.level} Radiant"
                )
            )
        }
        val celestialLock14Plus = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("celestial", ignoreCase = true) == true)
        } == true
        if (celestialLock14Plus) {
            val svUsed = (char.usedSpellSlots?.slots?.get("free:searing-vengeance") ?: 0) > 0
            val svHeal = max(1, char.hpMax / 2)
            actions.add(
                ResolvedAttackAction(
                    id = "celestial-searing-vengeance",
                    name = "Searing Vengeance${if (svUsed) " (Used)" else " (+$svHeal HP & 2d8+${max(0, chaMod)} Radiant)"}",
                    actionCategory = "feature",
                    castingTime = "Start of Death Save (1/LR)",
                    range = "30 ft.",
                    isProficient = true,
                    attackAbility = "CHA",
                    baseDamageDice = "2d8",
                    damageBonus = max(0, chaMod),
                    damageType = "radiant",
                    healingBonus = svHeal,
                    activeTriggers = arrayOf(
                        if (svUsed) "Subclass: Celestial Patron (Lv 14+) — Used this Long Rest"
                        else "Subclass: Celestial Patron (Lv 14+, 1/LR Ready) — Regain $svHeal HP (½ Max HP), stand up, and deal 2d8 + ${max(0, chaMod)} Radiant AoE (Blinds enemies within 30 ft.)"
                    ),
                    breakdown = "1/Long Rest • Heal: +$svHeal HP • AoE Dmg: 2d8+${max(0, chaMod)} Radiant"
                )
            )
        }
        // Batch 4 Warlock Lv 10–14 Capstones & Wizard Lv 6–14 Feature Actions
        val warlockClsCap = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }
        val warlockLvlCapAct = warlockClsCap?.level ?: 0
        val warlockSubCapLower = warlockClsCap?.subclassId?.lowercase() ?: ""
        val warlockDcAct = 8 + pb + chaMod
        if (warlockLvlCapAct >= 14 && warlockSubCapLower.contains("fiend")) {
            actions.add(
                ResolvedAttackAction(
                    id = "warlock-fiend-hurl-through-hell",
                    name = "Hurl Through Hell (8d10 Psychic + Banish)",
                    actionCategory = "feature",
                    castingTime = "On Attack Hit",
                    range = "Target Hit",
                    isProficient = true,
                    attackAbility = "CHA",
                    saveAbility = "CHA",
                    saveDC = warlockDcAct,
                    saveHalfDamage = false,
                    baseDamageDice = "8d10",
                    damageType = "psychic",
                    activeTriggers = arrayOf("Fiend Patron Lv 14+ (1/LR or 1 Pact Slot): On hit, target makes CHA Save DC $warlockDcAct or vanishes through the Lower Planes and takes 8d10 Psychic damage (non-Fiends)"),
                    breakdown = "1/LR (or 1 Pact Slot) • Save DC $warlockDcAct CHA • 8d10 Psychic + 1-Round Banish"
                )
            )
        }
        if (warlockLvlCapAct >= 10 && warlockSubCapLower.contains("archfey")) {
            actions.add(
                ResolvedAttackAction(
                    id = "warlock-archfey-beguiling-reaction",
                    name = "Beguiling Defenses: Rebound (2d10 Psychic)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "60 ft.",
                    isProficient = true,
                    attackAbility = "CHA",
                    saveAbility = "WIS",
                    saveDC = warlockDcAct,
                    saveHalfDamage = false,
                    baseDamageDice = "2d10",
                    damageType = "psychic",
                    activeTriggers = arrayOf("Archfey Patron Lv 10+ (Reaction): When a creature hits you with an attack, halve damage & force WIS Save DC $warlockDcAct vs 2d10 Psychic damage (or rebound Charm/Fear)"),
                    breakdown = "Reaction • Save DC $warlockDcAct WIS • 2d10 Psychic"
                )
            )
        }
        val wizClsCap = char.classes?.find { it.classId.equals("wizard", ignoreCase = true) }
        val wizLvlCapAct = wizClsCap?.level ?: 0
        val wizSubCapLower = wizClsCap?.subclassId?.lowercase() ?: ""
        if (wizLvlCapAct >= 6 && wizSubCapLower.contains("abjur")) {
            actions.add(
                ResolvedAttackAction(
                    id = "wizard-abjurer-projected-ward",
                    name = "Projected Ward (Ally Damage → Arcane Ward)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "30 ft.",
                    isProficient = true,
                    activeTriggers = arrayOf("Abjurer Lv 6+ (Reaction): When a creature within 30 ft. takes damage, project your Arcane Ward to absorb the damage instead"),
                    breakdown = "Reaction (30 ft.) • Absorb Ally Damage with Arcane Ward"
                )
            )
        }
        if (wizLvlCapAct >= 10 && wizSubCapLower.contains("divin")) {
            val eyeOn = char.activeModifiers?.any { it.sourceId.equals("the-third-eye", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "wizard-diviner-third-eye",
                    name = if (eyeOn) "End The Third Eye" else "The Third Eye (120 ft. Darkvision / See Invisibility)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Diviner Lv 10+ (1/SR): Gain 120 ft. Darkvision, Greater Comprehension (read any language), or See Invisibility until your next Rest"),
                    breakdown = if (eyeOn) "Active (120 ft. Darkvision) • Click to end" else "1/SR • 120 ft. Darkvision / See Invisibility"
                )
            )
        }
        if (wizLvlCapAct >= 14 && wizSubCapLower.contains("illus")) {
            actions.add(
                ResolvedAttackAction(
                    id = "wizard-illusionist-illusory-reality",
                    name = "Illusory Reality (Make Illusion Object Real)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Illusion Spell",
                    isProficient = true,
                    activeTriggers = arrayOf("Illusionist Lv 14+ (Bonus Action): Choose one inanimate, nonmagical object that is part of an Illusion spell you cast and make it real for 1 minute (cannot directly deal damage)"),
                    breakdown = "Bonus Action • Nonmagical Illusion Object Becomes Real (1 min)"
                )
            )
        }

        // Batch 4 Paladin Lv 20 Capstones & Druid Lv 3–20 Features (Wrath of the Sea, Moonlight Step, Archdruid Nature Magician)
        val palClsCap4 = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }
        if ((palClsCap4?.level ?: 0) >= 20) {
            val palSubCap = palClsCap4?.subclassId?.lowercase() ?: ""
            when {
                palSubCap.contains("devotion") -> {
                    val on = char.activeModifiers?.any { it.sourceId.equals("holy-nimbus", ignoreCase = true) } == true
                    val auraRad = pb + max(0, chaMod)
                    actions.add(
                        ResolvedAttackAction(
                            id = "paladin-devotion-holy-nimbus",
                            name = if (on) "End Holy Nimbus" else "Holy Nimbus (30 ft. Sunlight • $auraRad Radiant Aura)",
                            actionCategory = "feature",
                            castingTime = "1 Bonus Action",
                            range = "30 ft. Emanation",
                            isProficient = true,
                            damageBonus = auraRad,
                            damageType = "radiant",
                            activeTriggers = arrayOf("Oath of Devotion Lv 20 (1/LR): 10 min bright sunlight 30 ft., enemies starting turn take $auraRad (PB+CHA) Radiant damage, Advantage on saves vs Fiends & Undead"),
                            breakdown = if (on) "Active ($auraRad Radiant Aura) • Click to end" else "1/LR (or 5th Slot) • 30 ft. Sunlight + $auraRad Radiant/Turn"
                        )
                    )
                }
                palSubCap.contains("glory") -> {
                    val on = char.activeModifiers?.any { it.sourceId.equals("living-legend", ignoreCase = true) } == true
                    actions.add(
                        ResolvedAttackAction(
                            id = "paladin-glory-living-legend",
                            name = if (on) "End Living Legend" else "Living Legend (CHA Adv • Turn Miss→Hit • Save Reroll)",
                            actionCategory = "feature",
                            castingTime = "1 Bonus Action",
                            range = "Self",
                            isProficient = true,
                            activeTriggers = arrayOf("Oath of Glory Lv 20 (1/LR): 10 min Advantage on all CHA checks, 1/turn turn a missed weapon attack into a hit, Reaction reroll a failed saving throw"),
                            breakdown = if (on) "Active (CHA Adv) • Click to end" else "1/LR (or 5th Slot) • CHA Adv + Auto-Hit + Save Reroll"
                        )
                    )
                }
                palSubCap.contains("ancients") -> {
                    val on = char.activeModifiers?.any { it.sourceId.equals("elder-champion", ignoreCase = true) } == true
                    actions.add(
                        ResolvedAttackAction(
                            id = "paladin-ancients-elder-champion",
                            name = if (on) "End Elder Champion" else "Elder Champion (+10 HP/Turn • BA Paladin Spells)",
                            actionCategory = "feature",
                            castingTime = "1 Bonus Action",
                            range = "Self",
                            isProficient = true,
                            healingBonus = 10,
                            activeTriggers = arrayOf("Oath of the Ancients Lv 20 (1/LR): 1 min — regain 10 HP at start of each turn, cast 1-Action Paladin spells as Bonus Action, enemies in 10 ft. have Disadvantage on saves vs your spells"),
                            breakdown = if (on) "Active (+10 HP/Turn) • Click to end" else "1/LR (or 5th Slot) • +10 HP/Turn + BA Spells + Enemy Save Disadv"
                        )
                    )
                }
                palSubCap.contains("vengeance") -> {
                    val on = char.activeModifiers?.any { it.sourceId.equals("avenging-angel", ignoreCase = true) } == true
                    actions.add(
                        ResolvedAttackAction(
                            id = "paladin-vengeance-avenging-angel",
                            name = if (on) "Dismiss Avenging Angel" else "Avenging Angel (60 ft. Fly • 30 ft. Frighten Aura)",
                            actionCategory = "feature",
                            castingTime = "1 Bonus Action",
                            range = "30 ft. Aura",
                            isProficient = true,
                            activeTriggers = arrayOf("Oath of Vengeance Lv 20 (1/LR): 10 min — 60 ft. Fly Speed, enemies entering/starting turn in 30 ft. make WIS Save or become Frightened & you have Advantage on attacks against them"),
                            breakdown = if (on) "Active (60 ft. Fly) • Click to dismiss" else "1/LR (or 5th Slot) • 60 ft. Fly Speed + Frighten Aura"
                        )
                    )
                }
            }
        }

        val druidClsCap = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }
        val druidLvlCapAct = druidClsCap?.level ?: 0
        val druidSubCapLower = druidClsCap?.subclassId?.lowercase() ?: ""
        val druidDcAct = 8 + pb + wisMod
        if (druidLvlCapAct >= 3 && druidSubCapLower.contains("sea")) {
            val wrathOn = char.activeModifiers?.any { it.sourceId.equals("wrath-of-the-sea", ignoreCase = true) } == true
            val wrathDice = "${max(1, wisMod)}d6"
            val auraFt = if (druidLvlCapAct >= 6) 10 else 5
            val flyNote = if (druidLvlCapAct >= 10) " + Stormborn Fly Speed" else ""
            actions.add(
                ResolvedAttackAction(
                    id = "druid-sea-wrath-of-the-sea",
                    name = if (wrathOn) "Wrath of the Sea: Lash ($wrathDice Cold)" else "Wrath of the Sea ($auraFt ft. Aura • $wrathDice Cold)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "$auraFt ft. Emanation",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "CON",
                    saveDC = druidDcAct,
                    saveHalfDamage = false,
                    baseDamageDice = wrathDice,
                    damageType = "cold",
                    activeTriggers = arrayOf("Circle of the Sea (1 Wild Shape to activate, 10 min$flyNote): Bonus Action — 1 creature in $auraFt ft. makes CON Save DC $druidDcAct or takes $wrathDice Cold damage & pushed 15 ft."),
                    breakdown = if (wrathOn) "Active (0 WS Lash) • CON DC $druidDcAct • $wrathDice Cold + 15 ft. Push" else "1 Wild Shape • Activate $auraFt ft. Aura$flyNote + $wrathDice Cold"
                )
            )
        }
        if (druidLvlCapAct >= 10 && druidSubCapLower.contains("moon")) {
            actions.add(
                ResolvedAttackAction(
                    id = "druid-moon-moonlight-step",
                    name = "Moonlight Step (30 ft. Teleport + Adv)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "30 ft.",
                    isProficient = true,
                    activeTriggers = arrayOf("Circle of the Moon Lv 10+ (WIS/LR): Teleport up to 30 ft. to an unoccupied space and gain Advantage on your next attack roll before end of turn"),
                    breakdown = "1 Moonlight Step • 30 ft. Teleport + Next Attack Advantage"
                )
            )
        }
        if (druidLvlCapAct >= 20) {
            actions.add(
                ResolvedAttackAction(
                    id = "druid-archdruid-nature-magician",
                    name = "Nature Magician (Convert Wild Shape → Spell Slot)",
                    actionCategory = "feature",
                    castingTime = "Free (1/Long Rest)",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Archdruid Lv 20 (1/LR): Convert 1 Wild Shape use into recovering an expended Level 1–2 Spell Slot (or 2× uses for higher slot levels)"),
                    breakdown = "1/LR + 1 Wild Shape • Recover Expended Spell Slot (≤ Lv 2)"
                )
            )
        }

        // Batch 3 Sorcerer Active Actions (Wild Magic Surge, Bend Luck, Draconic Dragon Wings, Clockwork Trance of Order)
        val sorcClsAct = char.classes?.find { it.classId.equals("sorcerer", ignoreCase = true) }
        val sorcLvlAct = sorcClsAct?.level ?: 0
        val sorcSubLower = sorcClsAct?.subclassId?.lowercase() ?: ""
        if (sorcLvlAct >= 3 && sorcSubLower.contains("wild")) {
            actions.add(
                ResolvedAttackAction(
                    id = "sorcerer-wild-magic-surge",
                    name = "Wild Magic Surge (1d20 Check / 1d100 Surge)",
                    actionCategory = "feature",
                    castingTime = "After Sorcerer Spell",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Wild Magic Sorcery (Lv 3+): Roll 1d20 — on a 1 (or if Tides of Chaos is expended), roll 1d100 Wild Magic Surge and recharge Tides of Chaos!"),
                    breakdown = "1d20 Check (20 → 1d100 Surge + Recharge Tides of Chaos)"
                )
            )
            if (sorcLvlAct >= 6) {
                actions.add(
                    ResolvedAttackAction(
                        id = "sorcerer-bend-luck",
                        name = "Bend Luck (1 SP: ±1d4 to D20 Test)",
                        actionCategory = "feature",
                        castingTime = "1 Reaction",
                        range = "Sight",
                        isProficient = true,
                        baseDamageDice = "1d4",
                        damageType = "modifier",
                        activeTriggers = arrayOf("Wild Magic Sorcery (Lv 6+, 1 Sorcery Point): Reaction — Roll 1d4 and add or subtract it from another creature's D20 Test"),
                        breakdown = "1 Sorcery Point (Reaction) • ±1d4 to D20 Test"
                    )
                )
            }
        }
        if (sorcLvlAct >= 14 && sorcSubLower.contains("draconic")) {
            val wingsOn = char.activeModifiers?.any { it.sourceId.equals("dragon-wings", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "sorcerer-dragon-wings",
                    name = if (wingsOn) "Dismiss Dragon Wings" else "Dragon Wings (60 ft. Fly • 1/LR or 3 SP)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Draconic Sorcery (Lv 14+): Sprout dragon wings gaining 60 ft. Fly Speed for 1 hour (1/Long Rest, or spend 3 Sorcery Points)"),
                    breakdown = if (wingsOn) "Active (60 ft. Fly) • Click to dismiss" else "1/LR or 3 SP • 60 ft. Fly Speed (1 hr)"
                )
            )
        }
        if (sorcLvlAct >= 14 && sorcSubLower.contains("clockwork")) {
            val tranceOn = char.activeModifiers?.any { it.sourceId.equals("trance-of-order", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "sorcerer-trance-of-order",
                    name = if (tranceOn) "End Trance of Order" else "Trance of Order (Min-10 d20 • 1/LR or 5 SP)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Clockwork Sorcery (Lv 14+): For 1 min, treat d20 rolls of 9 or lower as 10 on all D20 Tests, and attacks against you can't benefit from Advantage (1/LR or 5 SP)"),
                    breakdown = if (tranceOn) "Active (Min-10 d20) • Click to end" else "1/LR or 5 SP • Min-10 on all d20 Rolls (1 min)"
                )
            )
        }

        // Batch 3 Monk Active Actions (Slow Fall, Self-Restoration, Superior Defense, Mercy Hand of Healing, Elements Elemental Burst, Open Hand Quivering Palm)
        if (monkLvl >= 4) {
            val sfReduce = monkLvl * 5
            actions.add(
                ResolvedAttackAction(
                    id = "monk-slow-fall",
                    name = "Slow Fall (Reduce Fall Dmg -$sfReduce)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Monk Lv $monkLvl (0 Focus): Reduce any falling damage you take by $sfReduce (5 × Monk Lv)"),
                    breakdown = "Reaction (0 Focus) • -$sfReduce Fall Damage"
                )
            )
        }
        if (monkLvl >= 10) {
            actions.add(
                ResolvedAttackAction(
                    id = "monk-self-restoration",
                    name = "Self-Restoration (Clear Charmed/Frightened/Poisoned)",
                    actionCategory = "feature",
                    castingTime = "End of Turn",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Monk Lv 10+ (0 Focus): At the end of each of your turns, remove Charmed, Frightened, or Poisoned from yourself"),
                    breakdown = "0 Focus • Clears Charmed / Frightened / Poisoned"
                )
            )
        }
        if (monkLvl >= 18) {
            val supDefOn = char.activeModifiers?.any { it.sourceId.equals("superior-defense", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "monk-superior-defense",
                    name = if (supDefOn) "End Superior Defense" else "Superior Defense (3 Focus: Resist All but Force)",
                    actionCategory = "feature",
                    castingTime = "Start of Turn",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Monk Lv 18+ (3 Focus): For 1 minute, gain Resistance to all damage types except Force"),
                    breakdown = if (supDefOn) "Active • Click to end" else "3 Focus • 1 min Resistance to All except Force"
                )
            )
        }
        val monkSubLower = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.subclassId?.lowercase() ?: ""
        val monkMaDie = when {
            monkLvl >= 17 -> "1d12"
            monkLvl >= 11 -> "1d10"
            monkLvl >= 5 -> "1d8"
            else -> "1d6"
        }
        val monkDcAct = 8 + pb + wisMod
        if (monkLvl >= 3 && monkSubLower.contains("mercy")) {
            val physNote = if (monkLvl >= 6) " + Physician's Touch (also clears Blinded/Deafened/Paralyzed/Poisoned/Stunned)" else ""
            actions.add(
                ResolvedAttackAction(
                    id = "monk-hand-of-healing",
                    name = "Hand of Healing ($monkMaDie+${max(0, wisMod)} HP)",
                    actionCategory = "feature",
                    castingTime = "1 Action / Unarmed",
                    range = "Touch",
                    isProficient = true,
                    healingDice = monkMaDie,
                    healingBonus = max(0, wisMod),
                    activeTriggers = arrayOf("Warrior of Mercy (1 Focus): Restore $monkMaDie+$wisMod HP$physNote"),
                    breakdown = "1 Focus • Heal: $monkMaDie+${max(0, wisMod)} HP"
                )
            )
        }
        if (monkLvl >= 6 && monkSubLower.contains("elements")) {
            val burstSides = monkMaDie.substringAfter("d")
            val burstDice = "3d$burstSides"
            actions.add(
                ResolvedAttackAction(
                    id = "monk-elemental-burst",
                    name = "Elemental Burst ($burstDice Elemental AoE)",
                    actionCategory = "feature",
                    castingTime = "1 Action",
                    range = "120 ft. (20 ft. Sphere)",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "DEX",
                    saveDC = monkDcAct,
                    saveHalfDamage = true,
                    baseDamageDice = burstDice,
                    damageType = "fire",
                    activeTriggers = arrayOf("Warrior of the Elements (2 Focus): 20 ft. sphere within 120 ft., DEX Save DC $monkDcAct vs $burstDice Acid/Cold/Fire/Lightning/Thunder (half on save)"),
                    breakdown = "2 Focus • Save DC $monkDcAct DEX (Half) • Dmg: $burstDice Elemental"
                )
            )
        }
        if (monkLvl >= 17 && monkSubLower.contains("open")) {
            actions.add(
                ResolvedAttackAction(
                    id = "monk-quivering-palm",
                    name = "Quivering Palm (10d12 Force)",
                    actionCategory = "feature",
                    castingTime = "1 Action (On Hit)",
                    range = "Touch",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "CON",
                    saveDC = monkDcAct,
                    saveHalfDamage = true,
                    baseDamageDice = "10d12",
                    damageType = "force",
                    activeTriggers = arrayOf("Warrior of the Open Hand (4 Focus): Target makes CON Save DC $monkDcAct taking 10d12 Force damage (half on save)"),
                    breakdown = "4 Focus • Save DC $monkDcAct CON (Half) • Dmg: 10d12 Force"
                )
            )
        }

        // Batch 3 Rogue Active Actions (Cunning Action, Steady Aim, Uncanny Dodge)
        val rogueLvlAct = char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }?.level ?: 0
        if (rogueLvlAct >= 2) {
            actions.add(
                ResolvedAttackAction(
                    id = "rogue-cunning-action",
                    name = "Cunning Action (Dash / Disengage / Hide)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Rogue Lv 2+: Take the Dash, Disengage, or Hide action as a Bonus Action"),
                    breakdown = "Bonus Action • Dash / Disengage / Hide"
                )
            )
        }
        if (rogueLvlAct >= 3) {
            val steadyOn = char.activeModifiers?.any { it.sourceId.equals("steady-aim", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "rogue-steady-aim",
                    name = if (steadyOn) "Cancel Steady Aim" else "Steady Aim (Adv on Next Attack)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Rogue Lv 3+: Bonus Action (0 ft. movement this turn) — Gain Advantage on your next attack roll this turn"),
                    breakdown = if (steadyOn) "Active • Advantage queued for next attack" else "Bonus Action (Speed 0) • Advantage on Next Attack"
                )
            )
        }
        if (rogueLvlAct >= 5) {
            val udOn = char.activeModifiers?.any { it.sourceId.equals("uncanny-dodge", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "rogue-uncanny-dodge",
                    name = if (udOn) "Cancel Uncanny Dodge" else "Uncanny Dodge (Halve Next Hit)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Rogue Lv 5+: Reaction when an attacker you can see hits you — Halve the attack's damage against you"),
                    breakdown = if (udOn) "Active • Next incoming damage will be halved" else "Reaction • Halve Incoming Attack Damage"
                )
            )
        }

        // Batch 3 Battle Master Active Maneuver Feature Actions (Parry, Rally, Evasive Footwork, Bait and Switch, Commander's Strike)
        val fighterLvlAct = char.classes?.find { it.classId.equals("fighter", ignoreCase = true) }?.level ?: 0
        val bmSupDie = if (fighterLvlAct >= 18) "1d12" else if (fighterLvlAct >= 10) "1d10" else "1d8"
        if (activeChosenFeatureIds.contains("man-parry")) {
            actions.add(
                ResolvedAttackAction(
                    id = "maneuver-parry",
                    name = "Maneuver: Parry (-$bmSupDie+${max(0, dexMod)} Dmg)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "Self",
                    isProficient = true,
                    baseDamageDice = bmSupDie,
                    damageBonus = max(0, dexMod),
                    damageType = "reduction",
                    activeTriggers = arrayOf("Battle Master (1 Superiority Die): Reaction when hit by a melee attack — Reduce damage by $bmSupDie + DEX ($dexMod)"),
                    breakdown = "1 Superiority Die • Reduce Melee Damage by $bmSupDie+${max(0, dexMod)}"
                )
            )
        }
        if (activeChosenFeatureIds.contains("man-rally")) {
            val halfFtr = max(1, fighterLvlAct / 2)
            actions.add(
                ResolvedAttackAction(
                    id = "maneuver-rally",
                    name = "Maneuver: Rally ($bmSupDie+$halfFtr Temp HP)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "30 ft.",
                    isProficient = true,
                    baseDamageDice = bmSupDie,
                    damageBonus = halfFtr,
                    activeTriggers = arrayOf("Battle Master (1 Superiority Die): Bonus Action — Bolster an ally within 30 ft. with $bmSupDie + $halfFtr (½ Fighter Lv) Temporary HP"),
                    breakdown = "1 Superiority Die • Temp HP: $bmSupDie+$halfFtr"
                )
            )
        }
        if (activeChosenFeatureIds.contains("man-evasive-footwork")) {
            actions.add(
                ResolvedAttackAction(
                    id = "maneuver-evasive-footwork",
                    name = "Maneuver: Evasive Footwork (+$bmSupDie AC)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    baseDamageDice = bmSupDie,
                    activeTriggers = arrayOf("Battle Master (1 Superiority Die): Bonus Action Disengage + roll $bmSupDie and add to your AC until start of your next turn"),
                    breakdown = "1 Superiority Die • BA Disengage & +$bmSupDie AC"
                )
            )
        }
        if (activeChosenFeatureIds.contains("man-bait-and-switch")) {
            actions.add(
                ResolvedAttackAction(
                    id = "maneuver-bait-and-switch",
                    name = "Maneuver: Bait and Switch (Swap +$bmSupDie AC)",
                    actionCategory = "feature",
                    castingTime = "On Move (5 ft.)",
                    range = "5 ft.",
                    isProficient = true,
                    baseDamageDice = bmSupDie,
                    activeTriggers = arrayOf("Battle Master (1 Superiority Die): Swap spaces with a willing ally within 5 ft. and add $bmSupDie to your or their AC until your next turn"),
                    breakdown = "1 Superiority Die • Swap & +$bmSupDie AC"
                )
            )
        }
        if (activeChosenFeatureIds.contains("man-commanders-strike")) {
            actions.add(
                ResolvedAttackAction(
                    id = "maneuver-commanders-strike",
                    name = "Maneuver: Commander's Strike (+$bmSupDie Ally Hit)",
                    actionCategory = "feature",
                    castingTime = "1 Attack + BA",
                    range = "60 ft.",
                    isProficient = true,
                    baseDamageDice = bmSupDie,
                    damageType = "weapon",
                    activeTriggers = arrayOf("Battle Master (1 Superiority Die): Forego 1 attack so an ally within 60 ft. makes a Reaction weapon attack adding $bmSupDie to damage"),
                    breakdown = "1 Superiority Die • Ally Reaction Attack +$bmSupDie"
                )
            )
        }

        // Batch 3 Cleric Channel Divinity & Divine Intervention Actions
        if (clericLvl >= 2) {
            val clericDc = 8 + pb + wisMod
            val sparkDice = when {
                clericLvl >= 18 -> "4d8"
                clericLvl >= 13 -> "3d8"
                clericLvl >= 7 -> "2d8"
                else -> "1d8"
            }
            actions.add(
                ResolvedAttackAction(
                    id = "cleric-divine-spark",
                    name = "Divine Spark ($sparkDice+${max(0, wisMod)} Heal / Dmg)",
                    actionCategory = "feature",
                    castingTime = "1 Action",
                    range = "30 ft.",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "CON",
                    saveDC = clericDc,
                    saveHalfDamage = true,
                    baseDamageDice = sparkDice,
                    damageBonus = max(0, wisMod),
                    damageType = "radiant",
                    healingDice = sparkDice,
                    healingBonus = max(0, wisMod),
                    activeTriggers = arrayOf("Channel Divinity (1 use): Restore $sparkDice+$wisMod HP to a creature within 30 ft., OR force CON Save DC $clericDc vs Necrotic/Radiant damage (half on save)"),
                    breakdown = "1 Channel Divinity • Heal/Dmg: $sparkDice+${max(0, wisMod)} (CON DC $clericDc)"
                )
            )
            val searDice = if (clericLvl >= 5) "${max(1, wisMod)}d8" else null
            actions.add(
                ResolvedAttackAction(
                    id = "cleric-turn-undead",
                    name = if (clericLvl >= 5) "Turn & Sear Undead (${searDice} Radiant)" else "Turn Undead (WIS DC $clericDc)",
                    actionCategory = "feature",
                    castingTime = "1 Action",
                    range = "30 ft. Emanation",
                    isProficient = true,
                    attackAbility = "WIS",
                    saveAbility = "WIS",
                    saveDC = clericDc,
                    saveHalfDamage = false,
                    baseDamageDice = searDice,
                    damageType = if (searDice != null) "radiant" else null,
                    activeTriggers = arrayOf(
                        if (clericLvl >= 5) "Channel Divinity (1 use): Undead within 30 ft. make WIS Save DC $clericDc or become Frightened & Incapacitated and take $searDice Radiant (Sear Undead)"
                        else "Channel Divinity (1 use): Undead within 30 ft. make WIS Save DC $clericDc or become Frightened & Incapacitated for 1 min"
                    ),
                    breakdown = "1 Channel Divinity • Save DC $clericDc WIS${if (searDice != null) " • Sear Undead: $searDice Radiant" else ""}"
                )
            )
            if (isLifeCleric && clericLvl >= 3) {
                val preservePool = clericLvl * 5
                actions.add(
                    ResolvedAttackAction(
                        id = "cleric-life-preserve-life",
                        name = "Preserve Life ($preservePool HP Pool)",
                        actionCategory = "feature",
                        castingTime = "1 Action",
                        range = "30 ft.",
                        isProficient = true,
                        healingBonus = preservePool,
                        activeTriggers = arrayOf("Life Domain Channel Divinity (1 use): Distribute up to $preservePool HP (5 × Cleric Lv) among Bloodied creatures within 30 ft. (up to ½ Max HP each)"),
                        breakdown = "1 Channel Divinity • Heal Pool: $preservePool HP (up to ½ Max HP)"
                    )
                )
            }
            if (clericLvl >= 10) {
                actions.add(
                    ResolvedAttackAction(
                        id = "cleric-divine-intervention",
                        name = "Divine Intervention (Free ≤ Lv 5 Spell)",
                        actionCategory = "feature",
                        castingTime = "1 Action",
                        range = "Special",
                        isProficient = true,
                        activeTriggers = arrayOf("Cleric Lv 10+ (1/LR): Cast any Cleric spell of Level 5 or lower (not a Reaction) without expending a Spell Slot or Material components"),
                        breakdown = "1/Long Rest • Free ≤ Lv 5 Cleric Spell (0 Slots, No Material Cost)"
                    )
                )
            }
        }

        // Batch 3 Paladin Channel Divinity & Lay on Hands Condition Curing Actions
        val paladinClsAct = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }
        val paladinLvlAct = paladinClsAct?.level ?: 0
        if (paladinLvlAct >= 1) {
            val restTouchNote = if (paladinLvlAct >= 14) {
                "Lay on Hands (5 pts, BA): Remove Poisoned, OR Restoring Touch (Lv 14+): Blinded, Charmed, Deafened, Frightened, Paralyzed, or Stunned"
            } else {
                "Lay on Hands (5 pts, BA): Remove the Poisoned condition from a creature you touch"
            }
            actions.add(
                ResolvedAttackAction(
                    id = "paladin-lay-on-hands-cure",
                    name = if (paladinLvlAct >= 14) "Lay on Hands: Restoring Touch (5 pts)" else "Lay on Hands: Cure Poisoned (5 pts)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Touch",
                    isProficient = true,
                    activeTriggers = arrayOf(restTouchNote),
                    breakdown = "5 Lay on Hands pts • Remove Condition"
                )
            )
        }
        if (paladinLvlAct >= 3) {
            val palDc = 8 + pb + chaMod
            val palSubLower = paladinClsAct?.subclassId?.lowercase() ?: ""
            actions.add(
                ResolvedAttackAction(
                    id = "paladin-divine-sense",
                    name = "Divine Sense (60 ft. Detect)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "60 ft.",
                    isProficient = true,
                    activeTriggers = arrayOf("Channel Divinity (1 use): For 10 min, detect the location and type of any Celestial, Fiend, or Undead within 60 ft."),
                    breakdown = "1 Channel Divinity • 60 ft. Celestial/Fiend/Undead Sense (10 min)"
                )
            )
            if (paladinLvlAct >= 9) {
                actions.add(
                    ResolvedAttackAction(
                        id = "paladin-abjure-foes",
                        name = "Abjure Foes (Up to ${max(1, chaMod)} Targets)",
                        actionCategory = "feature",
                        castingTime = "1 Action",
                        range = "60 ft.",
                        isProficient = true,
                        attackAbility = "CHA",
                        saveAbility = "WIS",
                        saveDC = palDc,
                        saveHalfDamage = false,
                        activeTriggers = arrayOf("Channel Divinity (1 use): Up to ${max(1, chaMod)} creatures within 60 ft. make WIS Save DC $palDc or are Frightened & restricted to 1 Move/Action/BA per turn"),
                        breakdown = "1 Channel Divinity • Save DC $palDc WIS (${max(1, chaMod)} targets)"
                    )
                )
            }
            if (palSubLower.contains("ancients")) {
                actions.add(
                    ResolvedAttackAction(
                        id = "paladin-ancients-natures-wrath",
                        name = "Nature's Wrath (15 ft. Restrain)",
                        actionCategory = "feature",
                        castingTime = "1 Action",
                        range = "15 ft.",
                        isProficient = true,
                        attackAbility = "CHA",
                        saveAbility = "STR",
                        saveDC = palDc,
                        saveHalfDamage = false,
                        activeTriggers = arrayOf("Oath of the Ancients Channel Divinity (1 use): Creatures within 15 ft. make STR Save DC $palDc or become Restrained by spectral vines"),
                        breakdown = "1 Channel Divinity • Save DC $palDc STR (Restrained)"
                    )
                )
            }
            if (palSubLower.contains("glory")) {
                actions.add(
                    ResolvedAttackAction(
                        id = "paladin-glory-peerless-athlete",
                        name = "Peerless Athlete (Athletics/Acrobatics Adv)",
                        actionCategory = "feature",
                        castingTime = "1 Bonus Action",
                        range = "Self",
                        isProficient = true,
                        activeTriggers = arrayOf("Oath of Glory Channel Divinity (1 use): For 1 hour, gain Advantage on Athletics & Acrobatics checks and +10 ft. jump distance"),
                        breakdown = "1 Channel Divinity • 1 hr Athletics/Acrobatics Advantage"
                    )
                )
            }
        }

        // Warlock Lv 2+ Fiendish Vigor (At-Will False Life for max 12 Temp HP)
        if (warlockLvl >= 2 && activeChosenFeatureIds.contains("inv-fiendish-vigor")) {
            actions.add(
                ResolvedAttackAction(
                    id = "warlock-fiendish-vigor",
                    name = "Fiendish Vigor (At-Will: 12 Temp HP)",
                    actionCategory = "feature",
                    castingTime = "1 Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Eldritch Invocation: Cast False Life on yourself without expending a slot and automatically gain maximum 12 Temporary HP"),
                    breakdown = "At-Will (0 Slots) • Grants 12 Temporary HP"
                )
            )
        }
        val isChampion10Plus = char.classes?.any {
            it.classId.equals("fighter", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("champion", ignoreCase = true) == true)
        } == true
        if (isChampion10Plus) {
            actions.add(
                ResolvedAttackAction(
                    id = "champion-heroic-warrior",
                    name = "Heroic Warrior (Gain Heroic Inspiration)",
                    actionCategory = "feature",
                    castingTime = "Start of Turn (In Combat)",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Subclass: Champion (Lv 10+) — At the start of your turn in combat, if you don't have Heroic Inspiration, give yourself Heroic Inspiration"),
                    breakdown = "0 Cost (Start of Turn) • Grants Heroic Inspiration"
                )
            )
        }
        val isChampion18Plus = char.classes?.any {
            it.classId.equals("fighter", ignoreCase = true) && it.level >= 18 && (it.subclassId?.contains("champion", ignoreCase = true) == true)
        } == true
        if (isChampion18Plus) {
            val conModAct = effModMap["con"] ?: 0
            val survHeal = max(1, 5 + conModAct)
            actions.add(
                ResolvedAttackAction(
                    id = "champion-survivor-heal",
                    name = "Survivor: Heroic Rally (+$survHeal HP)",
                    actionCategory = "feature",
                    castingTime = "Start of Turn (≤ ½ HP)",
                    range = "Self",
                    isProficient = true,
                    healingBonus = survHeal,
                    activeTriggers = arrayOf("Subclass: Champion (Lv 18+) — At the start of each turn when Bloodied (1 to ${char.hpMax / 2} HP), automatically regain $survHeal HP (5 + CON)"),
                    breakdown = "0 Cost (When ≤ ${char.hpMax / 2} HP) • Heal: +$survHeal HP"
                )
            )
        }
        // Batch 6 Feat & Epic Boon Actions: Interception, Boon of Speed Escape Artist, Boon of the Night Spirit Shadowy Form
        val hasInterception = activeChosenFeatureIds.contains("fs-interception") ||
            (char.feats?.any { it.id.equals("fighting-style-interception", ignoreCase = true) } == true)
        if (hasInterception) {
            actions.add(
                ResolvedAttackAction(
                    id = "feat-interception",
                    name = "Interception (Reduce Ally Dmg 1d10+$pb)",
                    actionCategory = "feature",
                    castingTime = "1 Reaction",
                    range = "5 ft.",
                    isProficient = true,
                    baseDamageDice = "1d10",
                    damageBonus = pb,
                    damageType = "reduction",
                    activeTriggers = arrayOf("Fighting Style: Interception — Reduce damage dealt to an ally within 5 ft. by 1d10 + $pb (PB)"),
                    breakdown = "Reaction • Ally Damage Reduction: 1d10 + $pb"
                )
            )
        }
        if (char.feats?.any { it.id.equals("boon-speed", ignoreCase = true) } == true) {
            actions.add(
                ResolvedAttackAction(
                    id = "boon-escape-artist",
                    name = "Escape Artist (BA Disengage & End Grapple)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Epic Boon: Boon of Speed — Take the Disengage action and automatically end the Grappled & Restrained conditions"),
                    breakdown = "Bonus Action • Disengage + Auto-Clear Grappled/Restrained"
                )
            )
        }
        if (char.feats?.any { it.id.equals("boon-night-spirit", ignoreCase = true) } == true) {
            val shadowyOn = char.activeModifiers?.any { it.sourceId.equals("shadowy-form", ignoreCase = true) } == true
            actions.add(
                ResolvedAttackAction(
                    id = "boon-shadowy-form",
                    name = if (shadowyOn) "Shadowy Form (Active — Click to End)" else "Shadowy Form (BA Shadow Resistance)",
                    actionCategory = "feature",
                    castingTime = "1 Bonus Action",
                    range = "Self",
                    isProficient = true,
                    activeTriggers = arrayOf("Epic Boon: Boon of the Night Spirit — Become Invisible in Dim Light/Darkness and gain Resistance to all damage except Psychic & Radiant"),
                    breakdown = if (shadowyOn) "ACTIVE • Invisible + Res All (Except Psychic/Radiant)" else "Bonus Action • Toggle Shadowy Form"
                )
            )
        }

        return actions.toTypedArray()
    }
}
