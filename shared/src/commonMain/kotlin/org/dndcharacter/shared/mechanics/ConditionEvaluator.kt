@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.dndcharacter.shared.mechanics

import kotlin.js.JsExport
import org.dndcharacter.shared.model.Character
import org.dndcharacter.shared.model.InventoryItem
import org.dndcharacter.shared.model.Modifier
import org.dndcharacter.shared.model.ModifierCondition
import org.dndcharacter.shared.model.ActiveModifier

/**
 * Evaluates modifier conditions against character state.
 * Used to filter modifiers that only apply under specific circumstances.
 */
@JsExport
object ConditionEvaluator {
    
    /**
     * Character state context for condition evaluation.
     */
    data class ConditionContext(
        val isWearingArmor: Boolean = false,
        val isWearingHeavyArmor: Boolean = false,
        val isWieldingShield: Boolean = false,
        val isRaging: Boolean = false,
        val isConcentrating: Boolean = false,
        val isIncapacitated: Boolean = false
    ) {
        val isUnarmored: Boolean get() = !isWearingArmor
        val isUnarmoredNoShield: Boolean get() = !isWearingArmor && !isWieldingShield
    }
    
    /**
     * Builds a ConditionContext from character data and resolved items.
     */
    fun buildContext(
        character: Character,
        resolvedItems: Array<InventoryItem>
    ): ConditionContext {
        // Check equipped items for armor and shield (aligned with ArmorClassCalculator)
        val equippedItems = resolvedItems.filter { it.equipped }
        
        val isWearingArmor = equippedItems.any { item ->
            val categoryLower = item.item.category.lowercase()
            val typeLower = item.item.type.lowercase()
            val slotLower = item.item.slot?.lowercase()
            val tags = item.item.tags.map { it.lowercase() }
            
            (categoryLower == "armor" || typeLower.contains("armor") ||
                tags.any { it.startsWith("armor:") && !it.contains("shield") }) &&
                categoryLower != "shield" && !typeLower.contains("shield") && !tags.contains("armor:shield") &&
                (slotLower == null || slotLower == "chest" || slotLower == "armor")
        }

        val isWearingHeavyArmor = equippedItems.any { item ->
            val typeLower = item.item.type.lowercase()
            val tags = item.item.tags.map { it.lowercase() }
            (typeLower.contains("heavy") && typeLower.contains("armor")) || tags.contains("armor:heavy")
        }
        
        val isWieldingShield = equippedItems.any { item ->
            val categoryLower = item.item.category.lowercase()
            val typeLower = item.item.type.lowercase()
            val tags = item.item.tags.map { it.lowercase() }
            
            categoryLower == "shield" || typeLower.contains("shield") || tags.contains("armor:shield")
        }

        val incapacitatingIds = setOf("incapacitated", "paralyzed", "petrified", "stunned", "unconscious")
        val isIncapacitated = character.conditions?.any {
            it.conditionId.lowercase() in incapacitatingIds
        } == true
        
        // 2024 PHB p. 51: Rage cannot be active while wearing Heavy Armor or Incapacitated
        val rawRaging = (character.conditions?.any { 
            it.conditionId.equals("raging", ignoreCase = true) 
        } == true) || (character.activeModifiers?.any {
            it.sourceId.equals("rage", ignoreCase = true)
        } == true)
        val isRaging = rawRaging && !isWearingHeavyArmor && !isIncapacitated
        
        // Check for concentration (any spell with isConcentrating)
        val isConcentrating = !isIncapacitated && (character.spells?.any { 
            it.isConcentrating 
        } == true)
        
        return ConditionContext(
            isWearingArmor = isWearingArmor,
            isWearingHeavyArmor = isWearingHeavyArmor,
            isWieldingShield = isWieldingShield,
            isRaging = isRaging,
            isConcentrating = isConcentrating,
            isIncapacitated = isIncapacitated
        )
    }
    
    /**
     * Checks if a specific condition is met in the given context.
     */
    fun isConditionMet(condition: ModifierCondition, context: ConditionContext): Boolean {
        return when (condition) {
            ModifierCondition.WEARING_ARMOR -> context.isWearingArmor
            ModifierCondition.UNARMORED -> context.isUnarmored
            ModifierCondition.UNARMORED_NO_SHIELD -> context.isUnarmoredNoShield
            ModifierCondition.NO_HEAVY_ARMOR -> !context.isWearingHeavyArmor
            ModifierCondition.WIELDING_SHIELD -> context.isWieldingShield
            ModifierCondition.RAGING -> context.isRaging
            ModifierCondition.CONCENTRATING -> context.isConcentrating
            ModifierCondition.NONE -> true // No condition = always applies
            ModifierCondition.UNKNOWN -> false // Unmodeled prose conditions fail closed
        }
    }
    
    /**
     * Checks if a modifier's condition is met.
     */
    fun isModifierActive(modifier: Modifier, context: ConditionContext): Boolean {
        val condition = modifier.getCondition()
        return isConditionMet(condition, context)
    }
    
    /**
     * Filters a list of modifiers to only those whose conditions are met.
     */
    fun filterActiveModifiers(
        modifiers: Array<Modifier>,
        context: ConditionContext
    ): Array<Modifier> {
        return modifiers.filter { isModifierActive(it, context) }.toTypedArray()
    }
    
    /**
     * Filters active modifiers (from resource activation) by their conditions.
     */
    fun filterActiveResourceModifiers(
        activeModifiers: Array<ActiveModifier>,
        context: ConditionContext
    ): Array<ActiveModifier> {
        return activeModifiers.filter { 
            isModifierActive(it.modifier, context) 
        }.toTypedArray()
    }
}
