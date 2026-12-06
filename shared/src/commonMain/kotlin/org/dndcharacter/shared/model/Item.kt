@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.dndcharacter.shared.model

import kotlinx.serialization.Serializable
import kotlin.js.JsExport

@Serializable
@JsExport
data class ItemExtraDamage(
    val dice: String, // e.g., "2d6", "1d8"
    val damageType: String, // e.g., "fire", "radiant", "cold"
    val condition: String? = null // e.g., "vs undead", "while lit"
)

@Serializable
@JsExport
data class ItemGrantedSpell(
    val spellId: String,
    val spellName: String? = null,
    val chargeCost: Int = 1,
    val castAtLevel: Int? = null
)

@Serializable
@JsExport
data class ItemOnUseEffect(
    val kind: String, // "heal" | "temp_hp" | "apply_modifier" | "remove_condition" | "damage_action" | "narrative"
    val dice: String? = null, // e.g., "2d4+2", "1d10"
    val flatAmount: Int? = null,
    val damageType: String? = null,
    val saveAbility: String? = null,
    val saveDc: Int? = null,
    val modifier: Modifier? = null,
    val duration: String? = null, // "short_rest" | "long_rest" | "manual_disable"
    val conditionName: String? = null,
    val summary: String? = null
)

@Serializable
@JsExport
data class ItemMechanics(
    val extraDamage: Array<ItemExtraDamage> = emptyArray(),
    val grantedSpells: Array<ItemGrantedSpell> = emptyArray(),
    val rechargeRule: String? = null, // "dawn" | "long_rest" | "short_rest" | "none"
    val rechargeDice: String? = null, // e.g., "1d6+1", "all"
    val onUseEffects: Array<ItemOnUseEffect> = emptyArray(),
    val resistances: Array<String> = emptyArray(),
    val immunities: Array<String> = emptyArray(),
    val vulnerabilities: Array<String> = emptyArray(),
    val advantageOn: Array<String> = emptyArray() // e.g., "stealth", "initiative", "saving_throws"
)

@Serializable
@JsExport
data class Item(
    val id: String,
    val name: String,
    val type: String = "gear", // weapon, armor, gear
    
    // Cost
    val costAmount: Int = 0,
    val costCurrency: String = "gp",
    
    // Weight
    val weightAmount: Double = 0.0,
    val weightUnit: String = "lb",
    val fixedWeight: Boolean = false,
    
    // Stats
    val category: String = "misc",
    val slot: String? = null,
    val armorClass: Int? = null,
    val strengthRequirement: Int? = null,
    val stealthDisadvantage: Boolean = false,
    
    val damageDice: String? = null,
    val versatileDice: String? = null,
    val damageType: String? = null,
    val weaponMastery: String? = null,
    val range: String? = null,
    
    val properties: Array<String> = emptyArray(),
    val rarity: String = "common",
    val requiresAttunement: Boolean = false,
    
    // Magic
    val isMagical: Boolean = false,
    val isCursed: Boolean = false,
    val trueName: String? = null,
    val shownEffect: String? = null,
    val trueEffect: String? = null,
    
    // Consumable / Charges
    val uses: Int? = null,
    val usesMax: Int? = null,
    
    // Description
    val description: String? = null,
    val tags: Array<String> = emptyArray(),
    
    // Modifiers & Structured Mechanics
    val modifiers: Array<Modifier> = emptyArray(),
    val mechanics: ItemMechanics? = null
)
