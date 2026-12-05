@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.dndcharacter.shared.mechanics

import kotlin.js.JsExport
import kotlin.js.JsName
import kotlin.math.min
import kotlin.math.max

@JsExport
data class RuleModifier(
    val type: String,
    val target: String,
    // Value can be number, boolean, or string in TS. 
    // In Kotlin, we need to handle this. For now, let's use String and parse it, 
    // or separate fields. Using String for interop simplicity, but specific accessors would be better.
    // simpler approach for KMP/JS interop: use separate nullable fields and a helper, 
    // OR just use String and cast/parse in logic.
    val valueStr: String, 
    val condition: String? = null,
    val max: Int? = null
) {
    // Helper to get number value
    fun getNumberValue(): Int = valueStr.toIntOrNull() ?: 0
    
    // Helper to get boolean value
    fun getBooleanValue(): Boolean = valueStr.lowercase() == "true"
}

@JsExport
data class ModifierSource(
    val id: String,
    val name: String,
    val modifiers: Array<RuleModifier>
)

@JsExport
object ModifierCalculator {

    /**
     * Calculates a stat value with modifiers applied.
     * 
     * Priority hierarchy (highest to lowest):
     * - override: Final authority. Highest override value wins.
     * - set: "At least this much." Highest set value wins. Applied if no override.
     * - bonus: Additive. All bonuses stack after set/override resolution.
     * 
     * @param baseValue The base stat value
     * @param statName The stat to calculate (e.g., "str", "ac", "speed")
     * @param sources All modifier sources to consider
     * @param conditionContext Optional condition context for filtering conditional modifiers
     */
    fun calculateStatWithModifiers(
        baseValue: Int, 
        statName: String, 
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext? = null
    ): Int {
        var finalValue = baseValue
        val bonuses = mutableListOf<Int>()
        var setValues = mutableListOf<Int>() // Collect all "set" values
        var overrideValues = mutableListOf<Int>() // Collect all "override" values
        var minMaxCap: Int? = null
        val targetStat = statName.lowercase()

        for (source in sources) {
            for (mod in source.modifiers) {
                if (!mod.target.equals(targetStat, ignoreCase = true)) continue
                
                // Check conditions if context is provided
                if (conditionContext != null && !mod.condition.isNullOrEmpty()) {
                    val condition = org.dndcharacter.shared.model.ModifierCondition.fromKey(mod.condition)
                    if (!ConditionEvaluator.isConditionMet(condition, conditionContext)) {
                        continue // Condition not met, skip this modifier
                    }
                }
                // If no condition context but modifier has condition, skip (conservative)
                if (conditionContext == null && !mod.condition.isNullOrEmpty()) {
                    continue // TODO: Handle conditions when context not available
                }

                when (mod.type) {
                    "override" -> {
                        val v = mod.getNumberValue()
                        overrideValues.add(v)
                    }
                    "set" -> {
                        val v = mod.getNumberValue()
                        setValues.add(v)
                    }
                    "bonus", "ability_increase" -> {
                        val v = mod.getNumberValue()
                        bonuses.add(v)
                        
                        // Handle caps: highest explicit cap wins (e.g. Primal Champion 25 / Epic Boon 30 raises max 20)
                        if (mod.type == "ability_increase" && mod.max != null) {
                            minMaxCap = if (minMaxCap == null) mod.max else max(minMaxCap!!, mod.max)
                        }
                    }
                }
            }
        }

        // Priority resolution: override > set > capped(base + bonuses)
        // Note: override and set magic items (e.g., Belt of Storm Giant Strength set 29) bypass ASI max caps.
        val basePlusBonusesRaw = baseValue + bonuses.sum()
        val basePlusBonusesCapped = if (minMaxCap != null) min(basePlusBonusesRaw, minMaxCap!!) else basePlusBonusesRaw

        finalValue = when {
            overrideValues.isNotEmpty() -> overrideValues.maxOrNull() ?: basePlusBonusesCapped
            setValues.isNotEmpty() -> max(basePlusBonusesCapped, setValues.maxOrNull() ?: baseValue)
            else -> basePlusBonusesCapped
        }

        return finalValue
    }

    fun getProficiencyModifiers(statName: String, sources: Array<ModifierSource>): Boolean {
        val target = statName.lowercase()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "skill_proficiency" && mod.target.equals(target, ignoreCase = true) && mod.getBooleanValue()) return true
                if (mod.type == "proficiency" && mod.target.equals(target, ignoreCase = true)) return true
            }
        }
        return false
    }

    fun getSavingThrowProficiency(ability: String, sources: Array<ModifierSource>): Boolean {
        val target = ability.lowercase()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "saving_throw_proficiency" && 
                    mod.target.equals(target, ignoreCase = true) && 
                    mod.getBooleanValue()) return true
            }
        }
        return false
    }
    
    fun getArmorProficiency(armorType: String, sources: Array<ModifierSource>): Boolean {
        val target = armorType.lowercase()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "armor_proficiency" && 
                    mod.target.equals(target, ignoreCase = true) && 
                    mod.getBooleanValue()) return true
            }
        }
        return false
    }
    
    fun getWeaponProficiency(weaponIdOrCategory: String, sources: Array<ModifierSource>): Boolean {
        val target = weaponIdOrCategory.lowercase()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "weapon_proficiency" && mod.getBooleanValue()) {
                    if (mod.target.equals(target, ignoreCase = true)) return true
                }
            }
        }
        return false
    }
    
    fun getLanguageModifiers(sources: Array<ModifierSource>): Array<String> {
        val list = mutableListOf<String>()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "language" && mod.getBooleanValue()) {
                    list.add(mod.target)
                }
            }
        }
        return list.toTypedArray()
    }
    
    fun getExpertiseModifiers(skillName: String, sources: Array<ModifierSource>): Boolean {
        val target = skillName.lowercase()
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "expertise" && 
                    mod.target.equals(target, ignoreCase = true) && 
                    mod.getBooleanValue()) return true
            }
        }
        return false
    }
    
    fun getHpPerLevelBonus(sources: Array<ModifierSource>): Int {
        var total = 0
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "bonus" && mod.target.equals("hp_per_level", ignoreCase = true)) {
                    total += mod.getNumberValue()
                }
            }
        }
        return total
    }
    
    fun getHpMaxBonus(sources: Array<ModifierSource>): Int {
        var total = 0
        for (source in sources) {
            for (mod in source.modifiers) {
                if (mod.type == "bonus" && mod.target.equals("hp_max", ignoreCase = true)) {
                    total += mod.getNumberValue()
                }
            }
        }
        return total
    }
    
    fun calculateEffectiveMaxHp(baseHpMax: Int, level: Int, sources: Array<ModifierSource>): Int {
        val hpPerLvl = getHpPerLevelBonus(sources)
        val flatBonus = getHpMaxBonus(sources)
        return baseHpMax + (level * hpPerLvl) + flatBonus
    }
    fun getSkillBonus(
        skillName: String,
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext? = null
    ): Int {
        val target = skillName.replace("_", " ").lowercase()
        var total = 0
        for (source in sources) {
            for (mod in source.modifiers) {
                val modTarget = mod.target.replace("_", " ").lowercase()
                if (mod.type == "bonus" && modTarget == target) {
                    if (!mod.condition.isNullOrEmpty()) {
                        if (conditionContext == null) continue
                        val cond = org.dndcharacter.shared.model.ModifierCondition.fromKey(mod.condition)
                        if (!ConditionEvaluator.isConditionMet(cond, conditionContext)) continue
                    }
                    total += mod.getNumberValue()
                }
            }
        }
        return total
    }

    fun getSavingThrowBonus(
        ability: String,
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext? = null
    ): Int {
        val targetAbil = ability.lowercase()
        val targetSave = "${targetAbil}_save"
        var total = 0
        for (source in sources) {
            for (mod in source.modifiers) {
                val t = mod.target.lowercase()
                if (mod.type == "bonus" && (t == targetSave || t == "saving_throws" || t == "all_saving_throws")) {
                    if (!mod.condition.isNullOrEmpty()) {
                        if (conditionContext == null) continue
                        val cond = org.dndcharacter.shared.model.ModifierCondition.fromKey(mod.condition)
                        if (!ConditionEvaluator.isConditionMet(cond, conditionContext)) continue
                    }
                    total += mod.getNumberValue()
                }
            }
        }
        return total
    }

    fun getAttackBonus(
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext?,
        isMelee: Boolean,
        isRanged: Boolean,
        abilityUsed: String,
        excludeSourceId: String? = null
    ): Int {
        val targets = mutableSetOf("attack", "weapon_attack", "attack_roll")
        if (isMelee) targets.add("melee_attack")
        if (isRanged) targets.add("ranged_attack")
        targets.add("${abilityUsed.lowercase()}_attack")
        return sumMatchingBonuses(sources, conditionContext, targets, excludeSourceId)
    }

    fun getWeaponDamageBonus(
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext?,
        isMelee: Boolean,
        isRanged: Boolean,
        abilityUsed: String,
        excludeSourceId: String? = null,
        isThrown: Boolean = false
    ): Int {
        val targets = mutableSetOf("damage", "weapon_damage")
        if (isMelee) targets.add("melee_damage")
        if (isRanged) targets.add("ranged_damage")
        if (isThrown) targets.add("thrown_damage")
        targets.add("${abilityUsed.lowercase()}_damage")
        return sumMatchingBonuses(sources, conditionContext, targets, excludeSourceId)
    }

    fun getSpellDamageBonus(
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext?,
        isCantrip: Boolean,
        damageType: String?,
        school: String?
    ): Int {
        val targets = mutableSetOf("damage", "spell_damage")
        if (isCantrip) targets.add("cantrip_damage")
        if (!damageType.isNullOrBlank()) targets.add("${damageType.lowercase()}_damage")
        if (!school.isNullOrBlank()) targets.add("${school.lowercase()}_damage")
        return sumMatchingBonuses(sources, conditionContext, targets, null)
    }

    fun getSpellHealingBonus(
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext?
    ): Int {
        val targets = setOf("healing", "spell_healing")
        return sumMatchingBonuses(sources, conditionContext, targets, null)
    }

    private fun sumMatchingBonuses(
        sources: Array<ModifierSource>,
        conditionContext: ConditionEvaluator.ConditionContext?,
        targets: Set<String>,
        excludeSourceId: String?
    ): Int {
        var total = 0
        for (source in sources) {
            if (excludeSourceId != null && source.id.equals(excludeSourceId, ignoreCase = true)) continue
            for (mod in source.modifiers) {
                if (mod.type.trim() != "bonus") continue
                val t = mod.target.trim().lowercase()
                if (!targets.contains(t)) continue
                if (!mod.condition.isNullOrEmpty()) {
                    if (conditionContext == null) continue
                    val cond = org.dndcharacter.shared.model.ModifierCondition.fromKey(mod.condition)
                    if (!ConditionEvaluator.isConditionMet(cond, conditionContext)) continue
                }
                total += mod.getNumberValue()
            }
        }
        return total
    }
}
