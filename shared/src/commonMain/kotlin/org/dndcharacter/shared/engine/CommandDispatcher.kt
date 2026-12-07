package org.dndcharacter.shared.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal object CommandDispatcher {
    /**
     * Dispatches a deterministic command against Character + RulesCatalog,
     * returning the updated Character, freshly resolved sheet, and new events.
     */
    fun dispatch(rawCharacter: Character, catalog: RulesCatalog, command: GameCommandPayload): EngineResult {
        val preSheet = GameEngine.resolve(rawCharacter, catalog)
        return DispatchSession(preSheet.character, preSheet, catalog).execute(command)
    }

    private class DispatchSession(
        var char: Character,
        val preSheet: ResolvedCharacterSheet,
        val catalog: RulesCatalog
    ) {
        val emittedEvents = mutableListOf<CharacterEvent>()
        var rollOutcome: RollOutcome? = null
        var concDcRequired: Int? = null

        private fun logEvent(type: String, title: String, summary: String) {
            val evt = CharacterEvent(
                id = 0,
                characterId = char.id,
                eventType = type,
                title = title,
                summary = summary
            )
            emittedEvents.add(evt)
        }

        private fun clearUnconsciousIfRevived(c: Character, prevHp: Int, nextHp: Int): Character {
            if (prevHp == 0 && nextHp > 0) {
                val cleanedConds = (c.conditions ?: emptyArray()).filterNot {
                    it.conditionId.equals("unconscious", ignoreCase = true)
                }.toTypedArray()
                return c.copy(
                    hpCurrent = nextHp,
                    conditions = cleanedConds,
                    deathSaveSuccess = 0,
                    deathSaveFailure = 0
                )
            }
            return c.copy(hpCurrent = nextHp)
        }

        private fun ensureCondition(c: Character, condId: String): Character {
            val existing = c.conditions ?: emptyArray()
            if (existing.any { it.conditionId.equals(condId, ignoreCase = true) }) return c
            val ruleCond = catalog.conditions.find { it.id.equals(condId, ignoreCase = true) }
            val added = CharacterCondition(
                id = 0,
                characterId = c.id,
                conditionId = condId,
                condition = ruleCond,
                conditionName = ruleCond?.name ?: condId.replaceFirstChar { it.uppercase() }
            )
            return c.copy(conditions = existing + added)
        }

        private fun dropConcentrationAndRage(c: Character, dropConc: Boolean = true, dropRage: Boolean = true): Character {
            var next = c
            if (dropConc) {
                val clearedSpells = (next.spells ?: emptyArray()).map { it.copy(isConcentrating = false) }.toTypedArray()
                val clearedMods = (next.activeModifiers ?: emptyArray()).filterNot {
                    it.getExpiration() == ExpirationTrigger.CONCENTRATION
                }.toTypedArray()
                val clearedProfs = if (next.proficiencies?.concentrationSlotLevel != null) {
                    next.proficiencies!!.copy(concentrationSlotLevel = null)
                } else {
                    next.proficiencies
                }
                next = next.copy(spells = clearedSpells, activeModifiers = clearedMods, proficiencies = clearedProfs)
            }
            if (dropRage) {
                val clearedConds = (next.conditions ?: emptyArray()).filterNot {
                    it.conditionId.equals("raging", ignoreCase = true)
                }.toTypedArray()
                val clearedMods = (next.activeModifiers ?: emptyArray()).filterNot {
                    it.sourceId.equals("rage", ignoreCase = true)
                }.toTypedArray()
                next = next.copy(conditions = clearedConds, activeModifiers = clearedMods)
            }
            return next
        }

        private fun hasHeavyArmorEquipped(inv: Array<CharacterInventoryItem>?): Boolean {
            return (inv ?: emptyArray()).any { entry ->
                if (!entry.equipped) return@any false
                val rItem = entry.item ?: catalog.items.find { it.id == entry.itemId }
                rItem != null && (
                    rItem.type.contains("heavy", ignoreCase = true) ||
                        rItem.tags.any { t -> t.equals("armor:heavy", ignoreCase = true) }
                    )
            }
        }

        fun execute(command: GameCommandPayload): EngineResult {
            val type = command.type.uppercase()
            val early = dispatchCombatAndRests(type, command)
                ?: dispatchResourcesAndEffects(type, command)
                ?: dispatchSpellsInventoryAndChar(type, command)
            if (early != null) return early

            val allEvents = (emittedEvents + (char.events?.toList() ?: emptyList())).take(50).toTypedArray()
            val finalChar = char.copy(events = allEvents)
            val postSheet = GameEngine.resolve(finalChar, catalog)

            return EngineResult(
                character = postSheet.character,
                sheet = postSheet,
                events = emittedEvents.toTypedArray(),
                lastRollOutcome = rollOutcome,
                concentrationCheckRequiredDc = concDcRequired
            )
        }

        private fun dispatchCombatAndRests(type: String, command: GameCommandPayload): EngineResult? {
            when (type) {
            "EXECUTE_ROLL" -> {
                val req = command.rollRequest ?: return EngineResult(char, preSheet)
                val outcome = RollResolver.executeRoll(preSheet, req)
                rollOutcome = outcome

                // 1. Consume Spell Slot, Pact Slot, Item Charges, Portent Die, or 1/Long Rest Free Cast if applicable
                if (req.portentDieIndex != null && outcome.triggeredEffects.any { it.contains("Portent (Diviner Wizard)", ignoreCase = true) }) {
                    val curDice = (char.proficiencies?.portentDice ?: emptyArray()).toMutableList()
                    if (req.portentDieIndex in curDice.indices) {
                        val spentVal = curDice.removeAt(req.portentDieIndex)
                        val curUsed = (char.proficiencies?.portentUsedDice ?: emptyArray()).toMutableList()
                        curUsed.add(spentVal)
                        val nextProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                            portentDice = curDice.toTypedArray(),
                            portentUsedDice = curUsed.toTypedArray()
                        )
                        char = char.copy(proficiencies = nextProfs)
                    }
                }
                if (req.rollType == "feature" && req.targetId.equals("clockwork-bastion-roll", ignoreCase = true)) {
                    val withoutWard = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("bastion-of-law", ignoreCase = true) ||
                            it.modifier.target.equals("bastion_of_law", ignoreCase = true)
                    }.toTypedArray()
                    char = char.copy(activeModifiers = withoutWard)
                }
                if (req.rollType == "feature" && req.targetId.equals("fiend-dark-ones-blessing", ignoreCase = true) && outcome.totalTempHp > 0) {
                    char = char.copy(tempHp = max(char.tempHp, outcome.totalTempHp))
                }
                if (req.rollType == "feature" && req.targetId.equals("warlock-fiendish-vigor", ignoreCase = true) && outcome.totalTempHp > 0) {
                    char = char.copy(tempHp = max(char.tempHp, outcome.totalTempHp))
                }
                if (req.rollType == "feature" && req.targetId.equals("celestial-searing-vengeance", ignoreCase = true) && outcome.totalHealing > 0) {
                    val updatedSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    updatedSlots["free:searing-vengeance"] = 1
                    char = char.copy(usedSpellSlots = SpellSlotMap(updatedSlots))
                }
                // Clear Rogue Steady Aim & Moon Druid Moonlight Step Advantage once a weapon attack is rolled
                if (req.rollType == "weapon_attack" && (char.activeModifiers?.any {
                        it.sourceId.equals("steady-aim", ignoreCase = true) ||
                            it.sourceId.equals("moonlight-step-adv", ignoreCase = true)
                    } == true)
                ) {
                    val clearedAtkAdv = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("steady-aim", ignoreCase = true) ||
                            it.sourceId.equals("moonlight-step-adv", ignoreCase = true)
                    }.toTypedArray()
                    char = char.copy(activeModifiers = clearedAtkAdv)
                }
                // 2024 PHB Druid Lv 20 Archdruid (Evergreen Wild Shape): Regain 1 Wild Shape use if rolling Initiative with 0 remaining!
                if (req.rollType.equals("initiative", ignoreCase = true)) {
                    val druidLvlInit = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }?.level ?: 0
                    if (druidLvlInit >= 20) {
                        val wsTr = preSheet.trackedResources.find { it.resource.id.equals("wild-shape", ignoreCase = true) }
                        if (wsTr != null && wsTr.used >= wsTr.max && wsTr.max > 0) {
                            val updatedWs = (char.resources?.toList() ?: emptyList()).map { r ->
                                if (r.resourceId.equals("wild-shape", ignoreCase = true)) r.copy(usedUses = (r.usedUses - 1).coerceAtLeast(0)) else r
                            }
                            char = char.copy(resources = updatedWs.toTypedArray())
                            logEvent("resource", "Archdruid: Evergreen Wild Shape", "Rolled Initiative with 0 Wild Shape uses left → Regained 1 Wild Shape use!")
                        }
                    }
                }
                // Apply Evoker Lv 14+ Overchannel Reuse unresistable Necrotic self-damage backlash!
                if (req.rollType == "spell") {
                    val backlashLine = outcome.triggeredEffects.find { it.startsWith("Overchannel Backlash: Took ", ignoreCase = true) }
                    val backlashAmt = backlashLine?.let {
                        Regex("""Overchannel Backlash: Took (\d+) """).find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    } ?: 0
                    if (backlashAmt > 0) {
                        val afterBacklashHp = (char.hpCurrent - backlashAmt).coerceAtLeast(0)
                        char = char.copy(hpCurrent = afterBacklashHp)
                        logEvent("damage", "Overchannel Backlash (-$backlashAmt HP)", "Took $backlashAmt unresistable Necrotic self-damage (HP: $afterBacklashHp/${char.hpMax})")
                    }
                }
                if (req.rollType == "feature" && req.targetId.equals("warlock-fiend-hurl-through-hell", ignoreCase = true) &&
                    outcome.triggeredEffects.any { it.contains("1 Pact Slot", ignoreCase = true) }
                ) {
                    char = char.copy(usedPactSlots = char.usedPactSlots + 1)
                }
                if (req.rollType == "feature" && req.targetId.equals("wizard-diviner-third-eye", ignoreCase = true) && outcome.isSuccess != false) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("the-third-eye", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("the-third-eye", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "the-third-eye",
                            sourceName = "The Third Eye",
                            modifier = Modifier(type = "set", target = "darkvision", value = 120, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId in setOf("paladin-devotion-holy-nimbus", "paladin-glory-living-legend", "paladin-ancients-elder-champion", "paladin-vengeance-avenging-angel") && outcome.isSuccess != false) {
                    val (srcId, srcName, mod) = when (req.targetId) {
                        "paladin-devotion-holy-nimbus" -> Triple("holy-nimbus", "Holy Nimbus", Modifier(type = "state", target = "holy_nimbus", value = 1, duration = "short_rest"))
                        "paladin-glory-living-legend" -> Triple("living-legend", "Living Legend", Modifier(type = "state", target = "living_legend", value = 1, duration = "short_rest"))
                        "paladin-ancients-elder-champion" -> Triple("elder-champion", "Elder Champion", Modifier(type = "state", target = "elder_champion", value = 1, duration = "short_rest"))
                        else -> Triple("avenging-angel", "Avenging Angel", Modifier(type = "fly_speed", target = "fly_speed", value = 60, duration = "short_rest"))
                    }
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals(srcId, ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals(srcId, ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = srcId,
                            sourceName = srcName,
                            modifier = mod,
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("druid-sea-wrath-of-the-sea", ignoreCase = true) && outcome.isSuccess != false) {
                    if (char.activeModifiers?.none { it.sourceId.equals("wrath-of-the-sea", ignoreCase = true) } != false) {
                        val nextMods = (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "wrath-of-the-sea",
                            sourceName = "Wrath of the Sea",
                            modifier = Modifier(type = "state", target = "wrath_of_the_sea", value = 1, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                        char = char.copy(activeModifiers = nextMods.toTypedArray())
                    }
                }
                if (req.rollType == "feature" && req.targetId.equals("druid-moon-moonlight-step", ignoreCase = true) && outcome.isSuccess != false) {
                    val nextMods = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("moonlight-step-adv", ignoreCase = true)
                    } + ActiveModifier(
                        sourceId = "moonlight-step-adv",
                        sourceName = "Moonlight Step (Adv)",
                        modifier = Modifier(type = "state", target = "moonlight_step_adv", value = 1, duration = "short_rest"),
                        expiresOn = "short_rest"
                    )
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("druid-archdruid-nature-magician", ignoreCase = true) && outcome.isSuccess != false) {
                    val slotsMap = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    for (lvl in listOf(2, 1)) {
                        val k = lvl.toString()
                        if ((slotsMap[k] ?: 0) > 0) {
                            slotsMap[k] = (slotsMap[k] ?: 0) - 1
                            break
                        }
                    }
                    char = char.copy(usedSpellSlots = SpellSlotMap(slotsMap))
                }
                if (req.rollType == "feature" && req.targetId.equals("monk-self-restoration", ignoreCase = true)) {
                    val cleared = (char.conditions ?: emptyArray()).filterNot {
                        it.conditionId.lowercase() in setOf("charmed", "frightened", "poisoned")
                    }.toTypedArray()
                    char = char.copy(conditions = cleared)
                }
                if (req.rollType == "feature" && req.targetId.equals("monk-hand-of-healing", ignoreCase = true) && outcome.isSuccess != false) {
                    val monkLvlPt = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0
                    if (monkLvlPt >= 6) {
                        val cleared = (char.conditions ?: emptyArray()).filterNot {
                            it.conditionId.lowercase() in setOf("blinded", "deafened", "paralyzed", "poisoned", "stunned")
                        }.toTypedArray()
                        char = char.copy(conditions = cleared)
                    }
                }
                if (req.rollType == "feature" && req.targetId.equals("monk-superior-defense", ignoreCase = true) && outcome.isSuccess != false) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("superior-defense", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("superior-defense", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "superior-defense",
                            sourceName = "Superior Defense",
                            modifier = Modifier(type = "state", target = "superior_defense", value = 1, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("rogue-steady-aim", ignoreCase = true)) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("steady-aim", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("steady-aim", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "steady-aim",
                            sourceName = "Steady Aim",
                            modifier = Modifier(type = "state", target = "steady_aim", value = 1, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("rogue-uncanny-dodge", ignoreCase = true)) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("uncanny-dodge", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("uncanny-dodge", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "uncanny-dodge",
                            sourceName = "Uncanny Dodge",
                            modifier = Modifier(type = "state", target = "uncanny_dodge", value = 1, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("sorcerer-wild-magic-surge", ignoreCase = true) &&
                    outcome.triggeredEffects.any { it.contains("Wild Magic Surge TRIGGERED", ignoreCase = true) }
                ) {
                    // Recharge Tides of Chaos when a Wild Magic Surge triggers!
                    val resList = (char.resources?.toList() ?: emptyList()).map { res ->
                        if (res.resourceId.equals("tides-of-chaos", ignoreCase = true)) res.copy(usedUses = 0) else res
                    }
                    char = char.copy(resources = resList.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("sorcerer-dragon-wings", ignoreCase = true) && outcome.isSuccess != false) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("dragon-wings", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("dragon-wings", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "dragon-wings",
                            sourceName = "Dragon Wings",
                            modifier = Modifier(type = "fly_speed", target = "fly_speed", value = 60, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("sorcerer-trance-of-order", ignoreCase = true) && outcome.isSuccess != false) {
                    val existing = (char.activeModifiers ?: emptyArray()).any { it.sourceId.equals("trance-of-order", ignoreCase = true) }
                    val nextMods = if (existing) {
                        (char.activeModifiers ?: emptyArray()).filterNot { it.sourceId.equals("trance-of-order", ignoreCase = true) }
                    } else {
                        (char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "trance-of-order",
                            sourceName = "Trance of Order",
                            modifier = Modifier(type = "state", target = "trance_of_order", value = 1, duration = "short_rest"),
                            expiresOn = "short_rest"
                        )
                    }
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("maneuver-rally", ignoreCase = true) && outcome.isSuccess != false && outcome.totalTempHp > 0) {
                    char = char.copy(tempHp = max(char.tempHp, outcome.totalTempHp))
                }
                if (req.rollType == "feature" && req.targetId.equals("paladin-glory-peerless-athlete", ignoreCase = true) && outcome.isSuccess != false) {
                    val nextMods = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("peerless-athlete", ignoreCase = true)
                    } + ActiveModifier(
                        sourceId = "peerless-athlete",
                        sourceName = "Peerless Athlete",
                        modifier = Modifier(type = "state", target = "peerless_athlete", value = 1, duration = "short_rest"),
                        expiresOn = "short_rest"
                    )
                    char = char.copy(activeModifiers = nextMods.toTypedArray())
                }
                if (req.rollType == "feature" && req.targetId.equals("paladin-lay-on-hands-cure", ignoreCase = true) && outcome.isSuccess != false) {
                    val palLvlCure = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
                    val curable = if (palLvlCure >= 14) {
                        setOf("poisoned", "blinded", "charmed", "deafened", "frightened", "paralyzed", "stunned")
                    } else {
                        setOf("poisoned")
                    }
                    val cleared = (char.conditions ?: emptyArray()).filterNot { it.conditionId.lowercase() in curable }.toTypedArray()
                    char = char.copy(conditions = cleared)
                }
                if (req.rollType == "feature" && req.targetId.equals("champion-heroic-warrior", ignoreCase = true)) {
                    char = char.copy(inspiration = true)
                }
                if (req.rollType == "feature" && req.targetId.equals("boon-escape-artist", ignoreCase = true)) {
                    val clearedConds = (char.conditions ?: emptyArray()).filterNot {
                        it.conditionId.equals("grappled", ignoreCase = true) ||
                            it.conditionId.equals("restrained", ignoreCase = true)
                    }.toTypedArray()
                    char = char.copy(conditions = clearedConds)
                }
                if (req.rollType == "feature" && req.targetId.equals("boon-shadowy-form", ignoreCase = true)) {
                    val existingShadow = (char.activeModifiers ?: emptyArray()).any {
                        it.sourceId.equals("shadowy-form", ignoreCase = true)
                    }
                    val nextMods = if (existingShadow) {
                        (char.activeModifiers ?: emptyArray()).filterNot {
                            it.sourceId.equals("shadowy-form", ignoreCase = true)
                        }.toTypedArray()
                    } else {
                        ((char.activeModifiers ?: emptyArray()).toList() + ActiveModifier(
                            sourceId = "shadowy-form",
                            sourceName = "Shadowy Form (Night Spirit)",
                            modifier = Modifier(type = "state", target = "shadowy_form", value = 1, duration = "manual_disable"),
                            expiresOn = "manual_disable"
                        )).toTypedArray()
                    }
                    char = char.copy(activeModifiers = nextMods)
                }
                if (req.rollType == "weapon_attack" && outcome.isSuccess == true &&
                    req.selectedRiderIds.any { it.equals("spell-searing-smite", ignoreCase = true) }
                ) {
                    // 2024 PHB Searing Smite: Non-concentration ongoing burn (Nd6 Fire at start of target's turn, CON save)
                    val effBurnSlot = (req.smiteSlotLevel ?: outcome.consumedSlotLevel ?: 1).coerceAtLeast(1)
                    val withoutOldBurn = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("searing-smite-burn", ignoreCase = true)
                    }
                    val burnMod = ActiveModifier(
                        sourceId = "searing-smite-burn",
                        sourceName = "Searing Smite Burn (Lvl $effBurnSlot)",
                        modifier = Modifier(type = "state", target = "searing_smite_burn", value = effBurnSlot, duration = "manual_disable"),
                        expiresOn = "manual_disable"
                    )
                    char = char.copy(activeModifiers = (withoutOldBurn + burnMod).toTypedArray())
                }
                if ((req.rollType == "concentration" || req.rollType == "ongoing") &&
                    req.targetId.removePrefix("ongoing:").equals("cordon-of-arrows", ignoreCase = true)
                ) {
                    val currentMods = (char.activeModifiers ?: emptyArray()).toList()
                    val cordonMod = currentMods.find {
                        it.sourceId.equals("cordon-of-arrows", ignoreCase = true) ||
                            it.modifier.target.equals("cordon_arrows_remaining", ignoreCase = true)
                    }
                    if (cordonMod != null) {
                        val remaining = (cordonMod.modifier.value ?: 1) - 1
                        val others = currentMods.filterNot {
                            it.sourceId.equals("cordon-of-arrows", ignoreCase = true) ||
                                it.modifier.target.equals("cordon_arrows_remaining", ignoreCase = true)
                        }
                        if (remaining <= 0) {
                            char = char.copy(activeModifiers = others.toTypedArray())
                        } else {
                            val updatedCordon = cordonMod.copy(
                                sourceName = "Cordon of Arrows ($remaining left)",
                                modifier = cordonMod.modifier.copy(value = remaining)
                            )
                            char = char.copy(activeModifiers = (others + updatedCordon).toTypedArray())
                        }
                    }
                }
                if (outcome.consumedFreeCastSlotId != null) {
                    // 2024 PHB Wizard Lv 18 Spell Mastery is At-Will (does NOT consume a 1/LR counter)
                    if (!outcome.consumedFreeCastSlotId.startsWith("class:wizard:spell-mastery:")) {
                        val freeKey = "free:${outcome.consumedFreeCastSlotId}"
                        val currentSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                        currentSlots[freeKey] = 1
                        char = char.copy(usedSpellSlots = SpellSlotMap(currentSlots))
                    }
                }
                if (outcome.consumedSlotLevel != null && outcome.consumedSlotLevel > 0) {
                    val lvlKey = outcome.consumedSlotLevel.toString()
                    val currentSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    currentSlots[lvlKey] = (currentSlots[lvlKey] ?: 0) + 1
                    char = char.copy(usedSpellSlots = SpellSlotMap(currentSlots))
                }
                if (outcome.consumedPactSlot) {
                    char = char.copy(usedPactSlots = char.usedPactSlots + 1)
                }

                // Deduct charges for item-granted spells ("item-spell-<itemId>-<spellId>")
                if (req.rollType == "spell" && req.targetId.startsWith("item-spell-") && outcome.isSuccess != false) {
                    val isWandMm = req.targetId.equals("item-spell-wand-magic-missiles-magic-missile", ignoreCase = true)
                    val invList = (char.inventory?.toList() ?: emptyList()).toMutableList()
                    for (i in invList.indices) {
                        val entry = invList[i]
                        val rItem = entry.item ?: catalog.items.find { it.id == entry.itemId }
                        val matchedGs = rItem?.mechanics?.grantedSpells?.find { gs ->
                            "item-spell-${rItem.id}-${gs.spellId}" == req.targetId
                        } ?: if (isWandMm && rItem?.id.equals("wand-magic-missiles", ignoreCase = true)) {
                            ItemGrantedSpell(spellId = "magic-missile", chargeCost = 1, castAtLevel = 1)
                        } else null
                        if (matchedGs != null && (rItem?.usesMax ?: 0) > 0) {
                            val cost = if (isWandMm) (req.slotLevel ?: 1).coerceIn(1, 7) else matchedGs.chargeCost
                            val curr = entry.currentUses ?: rItem?.uses ?: rItem?.usesMax ?: 0
                            invList[i] = entry.copy(currentUses = (curr - cost).coerceAtLeast(0))
                            char = char.copy(inventory = invList.toTypedArray())
                            break
                        }
                    }
                }
                // Optional Ranged Ammunition Auto-Decrement (opt-in via req.consumeAmmo)
                if (req.rollType == "weapon_attack" && req.consumeAmmo) {
                    val baseTargetId = req.targetId.substringBefore("#").substringBefore(":")
                    val wpnEntry = preSheet.inventoryItems.find {
                        it.item.id.equals(baseTargetId, ignoreCase = true) || it.item.name.equals(baseTargetId, ignoreCase = true)
                    }
                    val wpnLower = "${wpnEntry?.item?.id ?: baseTargetId} ${wpnEntry?.item?.name ?: ""}".lowercase()
                    val preferredAmmoId = when {
                        wpnLower.contains("crossbow") -> "bolts"
                        wpnLower.contains("pistol") || wpnLower.contains("musket") || wpnLower.contains("firearm") -> "bullets-firearm"
                        wpnLower.contains("sling") -> "bullets-sling"
                        else -> "arrows"
                    }
                    val invList = (char.inventory?.toList() ?: emptyList()).toMutableList()
                    val ammoIdx = invList.indexOfFirst {
                        it.itemId.equals(preferredAmmoId, ignoreCase = true) ||
                            it.item?.id.equals(preferredAmmoId, ignoreCase = true) ||
                            (it.item?.category.equals("ammunition", ignoreCase = true) && it.itemId.contains(preferredAmmoId.removeSuffix("s"), ignoreCase = true))
                    }
                    if (ammoIdx >= 0) {
                        val ammoEntry = invList[ammoIdx]
                        val ammoName = ammoEntry.item?.name ?: ammoEntry.itemName ?: preferredAmmoId
                        val nextQty = ammoEntry.quantity - 1
                        if (nextQty <= 0) {
                            invList.removeAt(ammoIdx)
                            logEvent("resource", "Expended Last $ammoName", "0 $ammoName remaining in inventory.")
                        } else {
                            invList[ammoIdx] = ammoEntry.copy(quantity = nextQty)
                            logEvent("resource", "Used 1 $ammoName", "$nextQty $ammoName remaining.")
                        }
                        char = char.copy(inventory = invList.toTypedArray())
                    } else {
                        logEvent("resource", "No Ammunition Found ($preferredAmmoId)", "Attack rolled, but no matching ammunition was found in inventory.")
                    }
                }

                // 2. Consume Class Resources if applicable
                if (outcome.consumedResourceIds.isNotEmpty()) {
                    val currentRes = (char.resources?.toList() ?: emptyList()).toMutableList()
                    outcome.consumedResourceIds.forEach { rId ->
                        val idx = currentRes.indexOfFirst { it.resourceId == rId }
                        if (idx >= 0) {
                            currentRes[idx] = currentRes[idx].copy(usedUses = currentRes[idx].usedUses + 1)
                        } else {
                            currentRes.add(CharacterResource(characterId = char.id, resourceId = rId, usedUses = 1))
                        }
                    }
                    char = char.copy(resources = currentRes.toTypedArray())
                }

                // 3. Apply Self-Healing & Temporary HP if spell/concentration/feature heals or grants Temp HP, Hit Die is rolled, or Death Save outcomes
                if (outcome.totalHealing > 0 && (req.rollType == "spell" || req.rollType == "concentration" || req.rollType == "feature")) {
                    val prevHp = char.hpCurrent
                    val newHp = (char.hpCurrent + outcome.totalHealing).coerceAtMost(char.hpMax)
                    char = clearUnconsciousIfRevived(char, prevHp, newHp)
                }
                if (outcome.totalTempHp > 0 && (req.rollType == "spell" || req.rollType == "concentration")) {
                    // 2024 PHB: Temp HP does not stack; keep the higher value
                    char = char.copy(tempHp = max(char.tempHp, outcome.totalTempHp))
                }
                if (req.rollType.equals("hit_die", ignoreCase = true)) {
                    if (char.hitDiceCurrent > 0) {
                        val prevHp = char.hpCurrent
                        val newHp = (char.hpCurrent + outcome.totalHealing).coerceAtMost(char.hpMax)
                        val updatedClasses = CombatRules.incrementClassHitDiceUsed(char.classes, req.targetId)
                        char = clearUnconsciousIfRevived(
                            char.copy(
                                classes = updatedClasses,
                                hitDiceCurrent = (char.hitDiceCurrent - 1).coerceAtLeast(0)
                            ),
                            prevHp,
                            newHp
                        )
                    }
                }
                if (req.rollType.equals("death_save", ignoreCase = true)) {
                    when {
                        outcome.isCriticalHit -> {
                            val prevHp = char.hpCurrent
                            char = clearUnconsciousIfRevived(char, prevHp, max(1, prevHp))
                        }
                        outcome.isCriticalFail -> {
                            char = char.copy(deathSaveFailure = (char.deathSaveFailure + 2).coerceAtMost(3))
                        }
                        outcome.isSuccess == true -> {
                            char = char.copy(deathSaveSuccess = (char.deathSaveSuccess + 1).coerceAtMost(3))
                        }
                        else -> {
                            char = char.copy(deathSaveFailure = (char.deathSaveFailure + 1).coerceAtMost(3))
                        }
                    }
                }

                // 4. Update Concentration if spell requires concentration & Apply Buff Spell Modifiers
                if (outcome.concentrationSpellId != null) {
                    val updatedSpells = (char.spells ?: emptyArray()).map { sp ->
                        sp.copy(isConcentrating = sp.spellId == outcome.concentrationSpellId)
                    }.toTypedArray()
                    val cleanedActive = (char.activeModifiers ?: emptyArray()).filter {
                        it.getExpiration() != ExpirationTrigger.CONCENTRATION || it.sourceId == outcome.concentrationSpellId
                    }.toMutableList()
                    val castSlotLvl = when {
                        outcome.consumedSlotLevel != null && outcome.consumedSlotLevel > 0 -> outcome.consumedSlotLevel
                        outcome.consumedPactSlot -> preSheet.spellSlots.pactSlotLevel.coerceAtLeast(1)
                        req.slotLevel != null && req.slotLevel > 0 -> req.slotLevel
                        else -> preSheet.knownSpells.find { it.spell.id == outcome.concentrationSpellId }?.spell?.level
                            ?: catalog.spells.find { it.id == outcome.concentrationSpellId }?.level
                            ?: 1
                    }
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(concentrationSlotLevel = castSlotLvl)
                    if (req.rollType == "spell" &&
                        req.selectedRiderIds.any { it.equals("mm-extended", ignoreCase = true) } &&
                        outcome.triggeredEffects.any { it.contains("Extended Spell", ignoreCase = true) }
                    ) {
                        cleanedActive.removeAll { it.sourceId.equals("extended-spell", ignoreCase = true) }
                        cleanedActive.add(
                            ActiveModifier(
                                sourceId = "extended-spell",
                                sourceName = "Extended Spell",
                                modifier = Modifier(type = "state", target = "extended_conc_adv", value = 1, duration = "concentration"),
                                expiresOn = "concentration"
                            )
                        )
                    }
                    char = char.copy(
                        spells = updatedSpells,
                        activeModifiers = cleanedActive.toTypedArray(),
                        proficiencies = updatedProfs
                    )
                }

                if (req.rollType == "spell") {
                    val itemSpellId = if (req.targetId.startsWith("item-spell-")) {
                        char.inventory?.firstNotNullOfOrNull { entry ->
                            val rItem = entry.item ?: catalog.items.find { it.id == entry.itemId }
                            rItem?.mechanics?.grantedSpells?.find { gs ->
                                "item-spell-${rItem.id}-${gs.spellId}" == req.targetId
                            }?.spellId
                        }
                    } else null
                    val lookupId = itemSpellId ?: req.targetId
                    val castSpell = preSheet.knownSpells.find { it.spell.id == lookupId }?.spell
                        ?: catalog.spells.find { it.id == lookupId }
                    if (castSpell != null) {
                        val baseLvl = castSpell.level
                        val castLvl = if (baseLvl > 0) (req.slotLevel ?: baseLvl).coerceAtLeast(baseLvl) else 0
                        val spellIdLower = castSpell.id.lowercase()

                        // 2024 PHB Abjurer Wizard Lv 3+ Arcane Ward: Casting any Abjuration spell with a spell slot recharges +2 × Slot Level Ward HP!
                        val abjurerCls = char.classes?.find {
                            it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("abjurer", ignoreCase = true) == true)
                        }
                        val spentSlotForWard = when {
                            outcome.consumedSlotLevel != null && outcome.consumedSlotLevel > 0 -> outcome.consumedSlotLevel
                            outcome.consumedPactSlot -> preSheet.spellSlots.pactSlotLevel.coerceAtLeast(1)
                            else -> 0
                        }
                        if (abjurerCls != null && castSpell.school.equals("Abjuration", ignoreCase = true) && spentSlotForWard > 0) {
                            val intModW = max(0, preSheet.abilityScores.find { it.ability == "int" }?.modifier ?: 0)
                            val wardMax = (abjurerCls.level * 2) + intModW
                            val curWard = (char.proficiencies?.arcaneWardHp ?: wardMax).coerceIn(0, wardMax)
                            val nextWard = (curWard + (2 * spentSlotForWard)).coerceAtMost(wardMax)
                            val updatedProfsWard = (char.proficiencies ?: CharacterProficiencies()).copy(arcaneWardHp = nextWard)
                            char = char.copy(proficiencies = updatedProfsWard)
                        }

                        // Defensive canonical 2024 buff modifiers so even existing un-reseeded DB rows apply full mechanics
                        val fallbackMods: Array<Modifier>? = when (spellIdLower) {
                            "armor-of-agathys" -> arrayOf(
                                Modifier(type = "state", target = "armor_of_agathys_retaliation", value = 5 * max(1, castLvl), duration = "manual_disable")
                            )
                            "divine-favor" -> arrayOf(
                                Modifier(type = "state", target = "divine_favor", value = 1, duration = "manual_disable")
                            )
                            "shillelagh" -> arrayOf(
                                Modifier(type = "state", target = "shillelagh", value = 1, duration = "manual_disable")
                            )
                            "haste" -> arrayOf(
                                Modifier(type = "bonus", target = "ac", value = 2, duration = "concentration"),
                                Modifier(type = "speed_multiplier", target = "speed", value = 2, duration = "concentration"),
                                Modifier(type = "save_advantage", target = "dex", value = 1, duration = "concentration")
                            )
                            "barkskin" -> arrayOf(
                                Modifier(type = "set", target = "ac", value = 17, duration = "manual_disable")
                            )
                            "fire-shield" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "cold", value = 1, duration = "manual_disable"),
                                Modifier(type = "state", target = "fire_shield_warm", value = 1, duration = "manual_disable")
                            )
                            "longstrider" -> arrayOf(
                                Modifier(type = "bonus", target = "speed", value = 10, duration = "long_rest")
                            )
                            "fly" -> arrayOf(
                                Modifier(type = "set", target = "fly_speed", value = 60, duration = "concentration")
                            )
                            "darkvision" -> arrayOf(
                                Modifier(type = "set", target = "darkvision", value = 150, duration = "long_rest")
                            )
                            "blade-ward" -> arrayOf(
                                Modifier(type = "state", target = "blade_ward", value = 1, duration = "concentration")
                            )
                            "blur" -> arrayOf(
                                Modifier(type = "state", target = "blur", value = 1, duration = "concentration")
                            )
                            "mirror-image" -> arrayOf(
                                Modifier(type = "state", target = "mirror_image", value = 3, duration = "manual_disable")
                            )
                            "sanctuary" -> arrayOf(
                                Modifier(type = "state", target = "sanctuary", value = 1, duration = "manual_disable")
                            )
                            "protection-from-evil-and-good" -> arrayOf(
                                Modifier(type = "state", target = "protection_evil_good", value = 1, duration = "concentration")
                            )
                            "protection-from-poison" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "poison", value = 1, duration = "long_rest")
                            )
                            "protection-from-energy" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "fire", value = 1, duration = "concentration")
                            )
                            "stone-skin" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "bludgeoning", value = 1, duration = "concentration"),
                                Modifier(type = "damage_resistance", target = "piercing", value = 1, duration = "concentration"),
                                Modifier(type = "damage_resistance", target = "slashing", value = 1, duration = "concentration")
                            )
                            "warding-bond" -> arrayOf(
                                Modifier(type = "bonus", target = "ac", value = 1, duration = "long_rest"),
                                Modifier(type = "bonus", target = "all_saving_throws", value = 1, duration = "long_rest"),
                                Modifier(type = "damage_resistance", target = "all", value = 1, duration = "long_rest")
                            )
                            "aura-of-life" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "necrotic", value = 1, duration = "concentration")
                            )
                            "aura-of-purity" -> arrayOf(
                                Modifier(type = "state", target = "aura_of_purity", value = 1, duration = "concentration")
                            )
                            "beacon-of-hope" -> arrayOf(
                                Modifier(type = "save_advantage", target = "wis", value = 1, duration = "concentration"),
                                Modifier(type = "state", target = "beacon_of_hope", value = 1, duration = "concentration")
                            )
                            "holy-aura" -> arrayOf(
                                Modifier(type = "save_advantage", target = "all", value = 1, duration = "concentration")
                            )
                            "mind-blank" -> arrayOf(
                                Modifier(type = "damage_immunity", target = "psychic", value = 1, duration = "long_rest")
                            )
                            "foresight" -> arrayOf(
                                Modifier(type = "state", target = "foresight", value = 1, duration = "long_rest")
                            )
                            "feign-death" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "physical", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "fire", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "cold", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "lightning", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "acid", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "poison", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "necrotic", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "radiant", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "thunder", value = 1, duration = "manual_disable"),
                                Modifier(type = "damage_resistance", target = "force", value = 1, duration = "manual_disable")
                            )
                            "gaseous-form" -> arrayOf(
                                Modifier(type = "damage_resistance", target = "physical", value = 1, duration = "concentration"),
                                Modifier(type = "set", target = "fly_speed", value = 10, duration = "concentration")
                            )
                            "dragons-breath" -> arrayOf(
                                Modifier(type = "state", target = "dragons_breath_element", valueString = "fire", duration = "concentration")
                            )
                            "enlargereduce" -> arrayOf(
                                Modifier(type = "state", target = "enlarge_str_adv", value = 1, duration = "concentration")
                            )
                            "bane" -> arrayOf(
                                Modifier(type = "state", target = "bane_debuff", value = 1, duration = "concentration")
                            )
                            "regenerate" -> arrayOf(
                                Modifier(type = "state", target = "regenerate_tick", value = 1, duration = "manual_disable")
                            )
                            "mordenkainens-faithful-hound" -> arrayOf(
                                Modifier(type = "state", target = "faithful_hound", value = 1, duration = "manual_disable")
                            )
                            "cordon-of-arrows" -> {
                                val upLvls = (castLvl - 2).coerceAtLeast(0)
                                arrayOf(
                                    Modifier(type = "state", target = "cordon_arrows_remaining", value = 4 + (2 * upLvls), duration = "manual_disable")
                                )
                            }
                            "heroes-feast" -> {
                                val feastOut = RollResolver.executeRoll(
                                    preSheet,
                                    RollRequest(
                                        rollType = "custom_dice",
                                        targetId = "2d10",
                                        diceMode = req.diceMode,
                                        physicalDamageRolls = req.physicalDamageRolls
                                    )
                                )
                                val feastHp = max(2, feastOut.totalDamage)
                                arrayOf(
                                    Modifier(type = "bonus", target = "hp_max", value = feastHp, duration = "long_rest"),
                                    Modifier(type = "damage_immunity", target = "poison", value = 1, duration = "long_rest")
                                )
                            }
                            else -> null
                        }

                        val rawSeedMods = castSpell.mechanics?.appliesModifiers
                        // Always use dynamic fallback for armor-of-agathys, heroes-feast, & cordon-of-arrows (upcast/rolled scaling)
                        val appliedMods = when {
                            spellIdLower in setOf("armor-of-agathys", "heroes-feast", "cordon-of-arrows") -> fallbackMods
                            !rawSeedMods.isNullOrEmpty() -> rawSeedMods
                            else -> fallbackMods
                        }
                        if (!appliedMods.isNullOrEmpty()) {
                            val upLevels = (castLvl - baseLvl).coerceAtLeast(0)
                            val upFlat = upLevels * (castSpell.mechanics?.upcast?.bonusFlat ?: 0)
                            val activeList = (char.activeModifiers ?: emptyArray())
                                .filter { it.sourceId != castSpell.id }
                                .toMutableList()
                            var hpMaxBoost = 0
                            appliedMods.forEach { m ->
                                val cleanType = m.type.trim()
                                val cleanTarget = m.target.trim()
                                val baseVal = m.value ?: m.valueString?.toIntOrNull() ?: 0
                                val effectiveVal = if (cleanTarget.equals("hp_max", ignoreCase = true) && spellIdLower != "heroes-feast") {
                                    baseVal + upFlat
                                } else {
                                    baseVal
                                }
                                if (cleanTarget.equals("hp_max", ignoreCase = true) && effectiveVal > 0) {
                                    hpMaxBoost += effectiveVal
                                }
                                val displaySourceName = when (spellIdLower) {
                                    "dragons-breath" -> "Dragon's Breath (Fire)"
                                    "enlargereduce" -> "Enlarge"
                                    "cordon-of-arrows" -> "Cordon of Arrows ($effectiveVal left)"
                                    else -> castSpell.name
                                }
                                activeList.add(
                                    ActiveModifier(
                                        sourceId = castSpell.id,
                                        sourceName = displaySourceName,
                                        modifier = m.copy(type = cleanType, target = cleanTarget, value = effectiveVal),
                                        expiresOn = m.duration ?: (if (castSpell.isConcentration) "concentration" else "long_rest")
                                    )
                                )
                            }
                            char = char.copy(
                                activeModifiers = activeList.toTypedArray(),
                                hpCurrent = if (hpMaxBoost > 0) char.hpCurrent + hpMaxBoost else char.hpCurrent
                            )
                        }
                    }
                }

                val evtType = when (req.rollType) {
                    "weapon_attack" -> "attack"
                    "spell", "concentration", "ongoing" -> "spell_cast"
                    else -> "roll"
                }
                logEvent(evtType, outcome.title, outcome.summary)
            }

            "TAKE_DAMAGE" -> {
                val rawInputDmg = (command.amount ?: 0).coerceAtLeast(0)
                val dmgType = (command.damageType ?: "physical").lowercase()
                val isPhysicalDmg = dmgType in listOf("physical", "bludgeoning", "piercing", "slashing")
                // 2024 PHB Heavy Armor Master: applies to B/P/S damage from attacks (boolValue == false marks non-attack damage)
                val isAttackDamage = command.boolValue != false
                val isCriticalHitDamage = command.boolValue2 == true
                val hasHeavyArmorMaster = char.feats?.any { it.id.equals("heavy-armor-master", ignoreCase = true) } == true
                val wearingHeavyArmor = hasHeavyArmorEquipped(char.inventory)
                val hamReduction = if (hasHeavyArmorMaster && wearingHeavyArmor && isPhysicalDmg && isAttackDamage && rawInputDmg > 0) {
                    preSheet.combatStats.proficiencyBonus
                } else 0
                val afterHamDmg = (rawInputDmg - hamReduction).coerceAtLeast(0)

                val isRaging = !wearingHeavyArmor && (
                    preSheet.activeConditions.any { it.condition.id.equals("raging", ignoreCase = true) } ||
                        (char.activeModifiers?.any { it.sourceId == "rage" } == true)
                    )
                val isPetrified = preSheet.activeConditions.any { it.condition.id.equals("petrified", ignoreCase = true) }
                val isDwarf = char.raceId.startsWith("dwarf", ignoreCase = true) ||
                    (char.traits?.any { it.id.contains("dwarven-resilience", ignoreCase = true) } == true)
                val isAasimar = char.raceId.startsWith("aasimar", ignoreCase = true) ||
                    (char.traits?.any { it.id.contains("celestial-resistance", ignoreCase = true) } == true)
                val raceIdLower = char.raceId.lowercase()
                val dragonbornAncestryChoice = preSheet.featureChoiceSlots
                    .find { it.slotId == "species:dragonborn:ancestry" }?.selectedOptionId
                    ?.removePrefix("dragon-ancestry-")?.lowercase()
                val dragonbornElement = when {
                    raceIdLower.startsWith("dragonborn-black") || raceIdLower.startsWith("dragonborn-copper") -> "acid"
                    raceIdLower.startsWith("dragonborn-blue") || raceIdLower.startsWith("dragonborn-bronze") -> "lightning"
                    raceIdLower.startsWith("dragonborn-brass") || raceIdLower.startsWith("dragonborn-gold") || raceIdLower.startsWith("dragonborn-red") -> "fire"
                    raceIdLower.startsWith("dragonborn-green") -> "poison"
                    raceIdLower.startsWith("dragonborn-silver") || raceIdLower.startsWith("dragonborn-white") -> "cold"
                    dragonbornAncestryChoice != null -> dragonbornAncestryChoice
                    else -> null
                }
                val tieflingElement = when {
                    raceIdLower.startsWith("tiefling-abyssal") -> "poison"
                    raceIdLower.startsWith("tiefling-chthonic") -> "necrotic"
                    raceIdLower.startsWith("tiefling-infernal") || raceIdLower == "tiefling" -> "fire"
                    else -> null
                }
                val fiendResChoice = preSheet.featureChoiceSlots
                    .find { it.slotId == "subclass:warlock-fiend:resilience:10" }?.selectedOptionId
                    ?.removePrefix("fiend-res:")?.lowercase()
                val boonEnergyResChoices = preSheet.featureChoiceSlots
                    .filter { it.slotId.startsWith("feat:boon-energy-resistance:") }
                    .mapNotNull { it.selectedOptionId?.removePrefix("boon-res:")?.lowercase() }
                    .toSet()
                val isShadowyFormActive = char.activeModifiers?.any {
                    it.sourceId.equals("shadowy-form", ignoreCase = true) ||
                        it.modifier.target.equals("shadowy_form", ignoreCase = true)
                } == true
                val isSuperiorDefenseActive = char.activeModifiers?.any {
                    it.sourceId.equals("superior-defense", ignoreCase = true) ||
                        it.modifier.target.equals("superior_defense", ignoreCase = true)
                } == true
                val isUncannyDodgeActive = char.activeModifiers?.any {
                    it.sourceId.equals("uncanny-dodge", ignoreCase = true) ||
                        it.modifier.target.equals("uncanny_dodge", ignoreCase = true)
                } == true
                val isIncapacitatedForAura = preSheet.activeConditions.any {
                    it.condition.id.lowercase() in setOf("incapacitated", "unconscious", "paralyzed", "stunned", "petrified")
                }
                val wildHeartPick = preSheet.featureChoiceSlots
                    .find { it.slotId == "subclass:barbarian-wildheart:rage:3" }?.selectedOptionId ?: "wildheart-bear"
                val draconicElemChoice = preSheet.featureChoiceSlots
                    .find { it.slotId == "subclass:sorcerer-draconic:element:6" }?.selectedOptionId
                    ?.removePrefix("draconic-elem:")?.lowercase()
                val landTerrainChoice = preSheet.featureChoiceSlots
                    .find { it.slotId == "subclass:druid-land:terrain:3" }?.selectedOptionId?.lowercase()
                val landTerrainResist = when (landTerrainChoice) {
                    "land-terrain-polar" -> "cold"
                    "land-terrain-temperate" -> "lightning"
                    "land-terrain-tropical" -> "poison"
                    "land-terrain-arid" -> "fire"
                    else -> null
                }
                val subclassResistReason = run {
                    val classes = char.classes ?: emptyArray()
                    when {
                        isRaging && wildHeartPick == "wildheart-bear" &&
                            dmgType !in setOf("force", "necrotic", "psychic", "radiant") &&
                            classes.any { it.classId == "barbarian" && it.level >= 3 && it.subclassId?.contains("wildheart", ignoreCase = true) == true } ->
                            "Wild Heart — Bear Rage Resistance"
                        !isIncapacitatedForAura && dmgType in setOf("necrotic", "psychic", "radiant") &&
                            classes.any { it.classId == "paladin" && it.level >= 7 && it.subclassId?.contains("ancients", ignoreCase = true) == true } ->
                            "Aura of Warding (Oath of the Ancients Lv 7+)"
                        dmgType == "psychic" && classes.any { it.classId == "sorcerer" && it.level >= 6 && it.subclassId?.contains("aberrant", ignoreCase = true) == true } ->
                            "Psychic Defenses (Aberrant Sorcerer Lv 6+)"
                        draconicElemChoice != null && dmgType == draconicElemChoice &&
                            classes.any { it.classId == "sorcerer" && it.level >= 6 && it.subclassId?.contains("draconic", ignoreCase = true) == true } ->
                            "Elemental Affinity (Draconic Sorcerer Lv 6+: ${draconicElemChoice.replaceFirstChar { it.uppercase() }})"
                        landTerrainResist != null && dmgType == landTerrainResist &&
                            classes.any { it.classId == "druid" && it.level >= 10 && it.subclassId?.contains("land", ignoreCase = true) == true } ->
                            "Nature's Ward (Land Druid Lv 10+: ${landTerrainResist.replaceFirstChar { it.uppercase() }})"
                        dmgType == "radiant" && classes.any { it.classId == "warlock" && it.level >= 6 && it.subclassId?.contains("celestial", ignoreCase = true) == true } ->
                            "Radiant Soul (Celestial Warlock Lv 6+)"
                        dmgType == "psychic" && classes.any { it.classId == "warlock" && it.level >= 10 && (it.subclassId?.contains("greatoldone", ignoreCase = true) == true || it.subclassId?.contains("great-old-one", ignoreCase = true) == true) } ->
                            "Thought Shield (Great Old One Warlock Lv 10+)"
                        dmgType == "psychic" && classes.any { it.classId == "fighter" && it.level >= 10 && it.subclassId?.contains("psi", ignoreCase = true) == true } ->
                            "Guarded Mind (Psi Warrior Lv 10+)"
                        (dmgType == "cold" || dmgType == "lightning" || dmgType == "thunder") && classes.any { it.classId == "druid" && it.level >= 10 && it.subclassId?.contains("sea", ignoreCase = true) == true } ->
                            "Stormborn (Circle of the Sea Druid Lv 10+)"
                        isPhysicalDmg && classes.any { it.classId == "cleric" && it.level >= 17 && it.subclassId?.contains("war", ignoreCase = true) == true } ->
                            "Avatar of Battle (War Domain Cleric Lv 17+)"
                        isPhysicalDmg && char.proficiencies?.activeCompanionId?.startsWith("starry-", ignoreCase = true) == true &&
                            classes.any { it.classId == "druid" && it.level >= 14 && it.subclassId?.contains("stars", ignoreCase = true) == true } ->
                            "Full of Stars (Circle of the Stars Lv 14+)"
                        fiendResChoice != null && dmgType == fiendResChoice ->
                            "Fiendish Resilience (${fiendResChoice.replaceFirstChar { it.uppercase() }} Resistance)"
                        dmgType in boonEnergyResChoices ->
                            "Boon of Energy Resistance (${dmgType.replaceFirstChar { it.uppercase() }})"
                        isShadowyFormActive && dmgType !in setOf("psychic", "radiant") ->
                            "Shadowy Form (Boon of the Night Spirit)"
                        isSuperiorDefenseActive && dmgType != "force" ->
                            "Superior Defense (Monk Lv 18+: Resist All except Force)"
                        else -> null
                    }
                }

                // Collect dynamic damage resistances/immunities/vulnerabilities from explicit character fields, gear, activeModifiers, traits, feats & races
                val activeEquippedGear = preSheet.inventoryItems.filter {
                    it.equipped && (!it.item.requiresAttunement || it.isAttuned)
                }
                val itemImmunitySource = activeEquippedGear.firstOrNull { inv ->
                    inv.item.mechanics?.immunities?.any { it.equals(dmgType, ignoreCase = true) || it.equals("all", ignoreCase = true) } == true
                }
                val itemResistanceSource = activeEquippedGear.firstOrNull { inv ->
                    val explicitRes = inv.item.mechanics?.resistances
                    if (!explicitRes.isNullOrEmpty()) {
                        explicitRes.any { it.equals(dmgType, ignoreCase = true) || it.equals("all", ignoreCase = true) }
                    } else {
                        inv.item.id.equals("armor-vulnerability", ignoreCase = true) && dmgType == "slashing"
                    }
                }
                val itemVulnerabilitySource = activeEquippedGear.firstOrNull { inv ->
                    val explicitVuln = inv.item.mechanics?.vulnerabilities
                    if (!explicitVuln.isNullOrEmpty()) {
                        explicitVuln.any { it.equals(dmgType, ignoreCase = true) || it.equals("all", ignoreCase = true) }
                    } else {
                        inv.item.id.equals("armor-vulnerability", ignoreCase = true) && dmgType in setOf("bludgeoning", "piercing")
                    }
                }
                val dynamicModifiers = buildList<Modifier> {
                    (char.activeModifiers ?: emptyArray()).forEach { add(it.modifier) }
                    (char.traits ?: emptyArray()).forEach { tr ->
                        (tr.modifiers ?: catalog.traits.find { it.id == tr.id }?.modifiers ?: emptyArray()).forEach { add(it) }
                    }
                    (char.feats ?: emptyArray()).forEach { ft ->
                        (ft.modifiers ?: catalog.feats.find { it.id == ft.id }?.modifiers ?: emptyArray()).forEach { add(it) }
                    }
                    catalog.races.find { it.id.equals(char.raceId, ignoreCase = true) }?.modifiers?.forEach { add(it) }
                }
                val dynamicImmMatch = dynamicModifiers.any { m ->
                    m.type.equals("damage_immunity", ignoreCase = true) &&
                        (m.target.equals(dmgType, ignoreCase = true) || m.target.equals("all", ignoreCase = true))
                }
                val dynamicResMatch = dynamicModifiers.any { m ->
                    m.type.equals("damage_resistance", ignoreCase = true) && (
                        m.target.equals(dmgType, ignoreCase = true) ||
                            m.target.equals("all", ignoreCase = true) ||
                            (isPhysicalDmg && m.target.equals("physical", ignoreCase = true)) ||
                            (dmgType == "physical" && m.target.lowercase() in setOf("bludgeoning", "piercing", "slashing"))
                        )
                }
                val hasExplicitImmunity = itemImmunitySource != null || dynamicImmMatch ||
                    char.immunities.any { it.equals(dmgType, ignoreCase = true) || it.equals("all", ignoreCase = true) }
                val hasExplicitResistance = itemResistanceSource != null || dynamicResMatch ||
                    char.resistances.any { it.equals(dmgType, ignoreCase = true) || it.equals("all", ignoreCase = true) }
                val hasExplicitVulnerability = itemVulnerabilitySource != null ||
                    char.vulnerabilities.any { it.equals(dmgType, ignoreCase = true) }

                val resistReason = when {
                    itemImmunitySource != null -> "Item Immunity (${itemImmunitySource.item.name})"
                    hasExplicitImmunity -> "Damage Immunity"
                    isPetrified -> "Petrified (Resistance to All Damage)"
                    isRaging && isPhysicalDmg -> "Rage Resistance"
                    isDwarf && dmgType == "poison" -> "Dwarven Resilience (Poison Resistance)"
                    isAasimar && (dmgType == "necrotic" || dmgType == "radiant") -> "Celestial Resistance (${dmgType.replaceFirstChar { it.uppercase() }})"
                    tieflingElement != null && dmgType == tieflingElement -> "Fiendish Legacy (${tieflingElement.replaceFirstChar { it.uppercase() }} Resistance)"
                    dragonbornElement != null && dmgType == dragonbornElement -> "Draconic Resistance (${dragonbornElement.replaceFirstChar { it.uppercase() }} Resistance)"
                    subclassResistReason != null -> subclassResistReason
                    itemResistanceSource != null -> "Item Resistance (${itemResistanceSource.item.name})"
                    hasExplicitResistance -> "Damage Resistance (${dmgType.replaceFirstChar { it.uppercase() }})"
                    else -> null
                }
                val rawDmg = when {
                    hasExplicitImmunity -> 0
                    else -> {
                        var dmg = afterHamDmg
                        if (resistReason != null && dmg > 0) dmg /= 2
                        if (hasExplicitVulnerability && dmg > 0) dmg *= 2
                        if (isUncannyDodgeActive && dmg > 0) dmg /= 2
                        dmg
                    }
                }
                if (isUncannyDodgeActive) {
                    val withoutUd = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("uncanny-dodge", ignoreCase = true)
                    }.toTypedArray()
                    char = char.copy(activeModifiers = withoutUd)
                }

                var remaining = rawDmg
                // 2024 PHB Abjurer Wizard Arcane Ward absorbs incoming damage BEFORE Temp HP and HP!
                val abjurerForDmg = char.classes?.find {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("abjurer", ignoreCase = true) == true)
                }
                var wardAbsorbed = 0
                var wardAfter: Int? = null
                var wardMaxForLog = 0
                if (abjurerForDmg != null && remaining > 0) {
                    val intModWard = max(0, preSheet.abilityScores.find { it.ability == "int" }?.modifier ?: 0)
                    wardMaxForLog = (abjurerForDmg.level * 2) + intModWard
                    val curWard = (char.proficiencies?.arcaneWardHp ?: wardMaxForLog).coerceIn(0, wardMaxForLog)
                    if (curWard > 0) {
                        wardAbsorbed = min(remaining, curWard)
                        val nextWard = curWard - wardAbsorbed
                        wardAfter = nextWard
                        remaining -= wardAbsorbed
                        char = char.copy(
                            proficiencies = (char.proficiencies ?: CharacterProficiencies()).copy(arcaneWardHp = nextWard)
                        )
                    }
                }
                var newTemp = char.tempHp
                if (newTemp > 0) {
                    val absorbed = min(remaining, newTemp)
                    newTemp -= absorbed
                    remaining -= absorbed
                }

                val prevHp = char.hpCurrent
                // 2024 PHB Massive Damage Instant Death: leftover damage after reaching 0 HP >= HP Max
                val massiveDamageDeath = char.hpMax > 0 && remaining > 0 && (remaining - prevHp) >= char.hpMax
                var newHp = (prevHp - remaining).coerceAtLeast(0)
                var addedDeathFailures = 0
                var droppedToZero = false

                // Epic Boon: Boon of Recovery — Last Stand (1/LR: regain ½ Max HP instead of dropping to 0 HP; blocked by Massive Damage)
                val hasBoonRecovery = char.feats?.any { it.id.equals("boon-recovery", ignoreCase = true) } == true
                val boonRecoveryUsed = (char.usedSpellSlots?.slots?.get("free:boon-recovery") ?: 0) > 0
                var boonRecoveryTriggered = false
                if (!massiveDamageDeath && newHp == 0 && prevHp > 0 && hasBoonRecovery && !boonRecoveryUsed) {
                    newHp = max(1, char.hpMax / 2)
                    boonRecoveryTriggered = true
                    val updatedSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    updatedSlots["free:boon-recovery"] = 1
                    char = char.copy(usedSpellSlots = SpellSlotMap(updatedSlots))
                }

                // Oath of the Ancients Paladin Lv 15+ Undying Sentinel (Drop to min(hpMax, 3 × Paladin Lv) instead of 0 HP, 1/LR; blocked by Massive Damage)
                val ancientsPaladin15 = char.classes?.find {
                    it.classId.equals("paladin", ignoreCase = true) && it.level >= 15 && (it.subclassId?.contains("ancients", ignoreCase = true) == true)
                }
                val undyingUsed = (char.usedSpellSlots?.slots?.get("free:undying-sentinel") ?: 0) > 0
                var undyingTriggered = false
                if (!massiveDamageDeath && newHp == 0 && prevHp > 0 && ancientsPaladin15 != null && !undyingUsed) {
                    newHp = min(char.hpMax, ancientsPaladin15.level * 3).coerceAtLeast(1)
                    undyingTriggered = true
                    val updatedSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    updatedSlots["free:undying-sentinel"] = 1
                    char = char.copy(usedSpellSlots = SpellSlotMap(updatedSlots))
                }

                // Orc / Half-Orc Relentless Endurance (Drop to 1 HP instead of 0 HP once per Long Rest; blocked by Massive Damage Instant Death per 2024 PHB p. 195)
                val hasRelentlessEndurance = char.raceId.contains("orc", ignoreCase = true) ||
                    (char.traits?.any { it.id.contains("relentless-endurance", ignoreCase = true) } == true)
                val relentlessUsed = (char.usedSpellSlots?.slots?.get("free:relentless-endurance") ?: 0) > 0
                var relentlessTriggered = false
                if (!massiveDamageDeath && newHp == 0 && prevHp > 0 && hasRelentlessEndurance && !relentlessUsed) {
                    newHp = 1
                    relentlessTriggered = true
                    val updatedSlots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                    updatedSlots["free:relentless-endurance"] = 1
                    char = char.copy(usedSpellSlots = SpellSlotMap(updatedSlots))
                }

                val aegisMod = char.activeModifiers?.find { it.sourceId.equals("armor-of-agathys", ignoreCase = true) }
                val fireShieldMods = (char.activeModifiers ?: emptyArray()).filter { it.sourceId.equals("fire-shield", ignoreCase = true) }
                var aegisExpired = false
                if (aegisMod != null && newTemp == 0) {
                    val withoutAegis = (char.activeModifiers ?: emptyArray()).filterNot {
                        it.sourceId.equals("armor-of-agathys", ignoreCase = true)
                    }.toTypedArray()
                    char = char.copy(hpCurrent = newHp, tempHp = newTemp, activeModifiers = withoutAegis)
                    aegisExpired = true
                } else {
                    char = char.copy(hpCurrent = newHp, tempHp = newTemp)
                }

                if (massiveDamageDeath) {
                    char = dropConcentrationAndRage(char, dropConc = true, dropRage = true)
                    char = ensureCondition(char, "unconscious").copy(deathSaveFailure = 3)
                } else if (prevHp == 0 && remaining > 0) {
                    // 2024 PHB: Taking damage at 0 HP inflicts 1 Death Save failure (2 on a Critical Hit)
                    addedDeathFailures = if (isCriticalHitDamage) 2 else 1
                    char = char.copy(deathSaveFailure = (char.deathSaveFailure + addedDeathFailures).coerceAtMost(3))
                } else if (prevHp > 0 && newHp == 0) {
                    // Dropping to 0 HP automatically applies Unconscious, breaks Concentration (no save!) & ends Rage
                    droppedToZero = true
                    char = dropConcentrationAndRage(char, dropConc = true, dropRage = true)
                    char = ensureCondition(char, "unconscious")
                }

                val extraNotes = buildList {
                    if (wardAbsorbed > 0) add("Arcane Ward absorbed $wardAbsorbed dmg (${wardAfter ?: 0}/$wardMaxForLog left)")
                    if (hamReduction > 0) add("Heavy Armor Master (-$hamReduction dmg)")
                    if (hasExplicitImmunity) {
                        add("Damage Immunity negated $afterHamDmg → 0")
                    } else {
                        if (resistReason != null) add("$resistReason halved damage")
                        if (hasExplicitVulnerability) add("Vulnerability (${dmgType.replaceFirstChar { it.uppercase() }}) doubled damage")
                    }
                    if (aegisMod != null && isAttackDamage && rawDmg > 0) {
                        val retDmg = aegisMod.modifier.value ?: 5
                        add("Armor of Agathys: Melee attacker takes $retDmg Cold damage!")
                    }
                    if (aegisExpired) add("Armor of Agathys ended (Temp HP depleted)")
                    if (fireShieldMods.isNotEmpty() && isAttackDamage && rawDmg > 0) {
                        val isChill = fireShieldMods.any {
                            it.modifier.target.equals("fire_shield_chill", ignoreCase = true) ||
                                (it.modifier.type.equals("damage_resistance", ignoreCase = true) && it.modifier.target.equals("fire", ignoreCase = true))
                        }
                        add("Fire Shield: Melee attacker within 5 ft. takes 2d8 ${if (isChill) "Cold" else "Fire"} damage!")
                    }
                    if (boonRecoveryTriggered) add("Boon of Recovery — Last Stand Triggered ($newHp HP instead of 0)!")
                    if (undyingTriggered) add("Undying Sentinel Triggered ($newHp HP instead of 0)!")
                    if (relentlessTriggered) add("Relentless Endurance Triggered (1 HP instead of 0)!")
                    if (massiveDamageDeath) add("MASSIVE DAMAGE — INSTANT DEATH (3/3 Death Save Failures)!")
                    if (addedDeathFailures > 0) add("Damage at 0 HP: +$addedDeathFailures Death Save Failure(s) (${char.deathSaveFailure}/3)!")
                    if (droppedToZero) add("Dropped to 0 HP: Unconscious (Concentration & Rage ended)")
                }.joinToString(" • ")

                // Check if concentrating on a spell -> trigger Concentration Save DC = min(30, max(10, damage / 2)) ONLY when still > 0 HP
                // 2024 PHB Ranger Lv 13+ Relentless Hunter: Taking damage can't break Concentration on Hunter's Mark
                val concSpell = preSheet.knownSpells.find { it.isConcentrating }
                val isRelentlessHunterProtected = concSpell?.spell?.id.equals("hunters-mark", ignoreCase = true) &&
                    (char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }?.level ?: 0) >= 13
                if (concSpell != null && rawDmg > 0 && newHp > 0 && !massiveDamageDeath && !isRelentlessHunterProtected) {
                    concDcRequired = min(30, max(10, rawDmg / 2))
                    logEvent(
                        "damage",
                        "Took $rawDmg Damage (Concentration Check!)",
                        "HP: ${char.hpCurrent}/${char.hpMax}. ${if (extraNotes.isNotEmpty()) "$extraNotes. " else ""}Concentrating on ${concSpell.spell.name}: DC $concDcRequired CON Save required!"
                    )
                } else {
                    val relentlessNote = if (isRelentlessHunterProtected && rawDmg > 0 && newHp > 0 && !massiveDamageDeath) {
                        " • Relentless Hunter (Ranger Lv 13+): Concentration on Hunter's Mark unbroken!"
                    } else ""
                    logEvent(
                        "damage",
                        if (massiveDamageDeath) "Took $rawDmg Damage (Instant Death!)" else "Took $rawDmg Damage",
                        "HP: ${char.hpCurrent}/${char.hpMax} (Temp HP: $newTemp)${if (extraNotes.isNotEmpty()) " • $extraNotes" else ""}$relentlessNote"
                    )
                }
            }

            "HEAL" -> {
                val baseHealAmt = (command.amount ?: 0).coerceAtLeast(0)
                val hasBoonFortitude = char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true
                val bfBonus = if (hasBoonFortitude && baseHealAmt > 0) {
                    max(1, preSheet.abilityScores.find { it.ability == "con" }?.modifier ?: 0)
                } else 0
                val healAmt = baseHealAmt + bfBonus
                val prevHp = char.hpCurrent
                val newHp = (char.hpCurrent + healAmt).coerceAtMost(char.hpMax)
                char = clearUnconsciousIfRevived(char, prevHp, newHp)
                val bfNote = if (bfBonus > 0) " (incl. +$bfBonus Boon of Fortitude)" else ""
                logEvent("heal", "Healed $healAmt HP", "HP restored to ${char.hpCurrent}/${char.hpMax}$bfNote")
            }

            "SET_TEMP_HP" -> {
                val amt = (command.amount ?: 0).coerceAtLeast(0)
                // 2024 PHB: Temp HP does not stack; keep the higher value unless clearing (0) or explicit override (boolValue == true)
                val nextTemp = if (amt == 0 || command.boolValue == true) amt else max(char.tempHp, amt)
                char = char.copy(tempHp = nextTemp)
                logEvent("heal", "Temporary HP Set", "Temporary HP is now $nextTemp")
            }

            "SET_DEATH_SAVES" -> {
                val s = (command.intValue ?: char.deathSaveSuccess).coerceIn(0, 3)
                val f = (command.intValue2 ?: char.deathSaveFailure).coerceIn(0, 3)
                char = char.copy(deathSaveSuccess = s, deathSaveFailure = f)
                logEvent("roll", "Death Saves Updated", "Successes: $s/3, Failures: $f/3")
            }

            "TOGGLE_DAMAGE_DEFENSE" -> {
                val dmgType = command.targetId?.trim()?.lowercase()
                val kind = command.textValue?.trim()?.lowercase() ?: "resistance"
                if (!dmgType.isNullOrBlank()) {
                    fun toggleIn(arr: Array<String>, value: String): Pair<Array<String>, Boolean> {
                        val exists = arr.any { it.equals(value, ignoreCase = true) }
                        val updated = if (exists) {
                            arr.filterNot { it.equals(value, ignoreCase = true) }.toTypedArray()
                        } else {
                            (arr.toList() + value).distinctBy { it.lowercase() }.toTypedArray()
                        }
                        return updated to !exists
                    }
                    val (added, label) = when (kind) {
                        "immunity" -> {
                            val (next, isAdded) = toggleIn(char.immunities, dmgType)
                            char = char.copy(immunities = next)
                            isAdded to "Immunity"
                        }
                        "vulnerability" -> {
                            val (next, isAdded) = toggleIn(char.vulnerabilities, dmgType)
                            char = char.copy(vulnerabilities = next)
                            isAdded to "Vulnerability"
                        }
                        else -> {
                            val (next, isAdded) = toggleIn(char.resistances, dmgType)
                            char = char.copy(resistances = next)
                            isAdded to "Resistance"
                        }
                    }
                    val typeLabel = dmgType.replaceFirstChar { it.uppercase() }
                    logEvent(
                        "condition",
                        "${if (added) "Added" else "Removed"} $typeLabel $label",
                        "Damage $label to $typeLabel is now ${if (added) "active" else "inactive"}."
                    )
                }
            }

            "SPEND_HIT_DIE" -> {
                if (char.hitDiceCurrent > 0) {
                    val targetClsId = command.targetId ?: char.classes?.firstOrNull()?.classId ?: "hit_die"
                    val outcome = if (command.amount != null && command.amount > 0) {
                        RollResolver.executeRoll(
                            preSheet,
                            RollRequest(
                                rollType = "hit_die",
                                targetId = targetClsId,
                                diceMode = "PHYSICAL",
                                physicalDamageRolls = arrayOf(command.amount)
                            )
                        )
                    } else {
                        RollResolver.executeRoll(
                            preSheet,
                            RollRequest(
                                rollType = "hit_die",
                                targetId = targetClsId,
                                diceMode = "SIMULATED"
                            )
                        )
                    }
                    rollOutcome = outcome
                    val healed = outcome.totalHealing
                    val prevHp = char.hpCurrent
                    val newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                    val updatedClasses = CombatRules.incrementClassHitDiceUsed(char.classes, targetClsId)
                    char = clearUnconsciousIfRevived(
                        char.copy(
                            classes = updatedClasses,
                            hitDiceCurrent = (char.hitDiceCurrent - 1).coerceAtLeast(0)
                        ),
                        prevHp,
                        newHp
                    )
                    logEvent(
                        "heal",
                        "Rolled Hit Die (+$healed HP)",
                        "${outcome.detailedFormula} • HP: $newHp/${char.hpMax} (${char.hitDiceCurrent}/${char.hitDiceMax} Hit Dice left)"
                    )
                }
            }

            "SHORT_REST" -> {
                val bardLvl = char.classes?.find { it.classId == "bard" }?.level ?: 0
                val lightClericLvl = char.classes?.find {
                    it.classId == "cleric" && it.subclassId?.contains("light", ignoreCase = true) == true
                }?.level ?: 0
                val shortRestResIds = catalog.resources
                    .filter { it.rechargeOn.equals("short", ignoreCase = true) }
                    .map { it.id }
                    .toMutableSet()
                if (bardLvl >= 5) {
                    shortRestResIds.add("bardic-inspiration") // 2024 Font of Inspiration (Lv 5+)
                }
                if (lightClericLvl >= 6) {
                    shortRestResIds.add("warding-flare") // 2024 Improved Warding Flare (Lv 6+)
                }
                // 2024 PHB Partial Short Rest Recovery: Recover 1 expended use of Rage, Second Wind, Wild Shape, Cleric/Paladin Channel Divinity, Psionic Energy Dice, or any resource declaring partialShortRestRecovery > 0
                val defaultPartialRecoveryIds = setOf(
                    "rage", "second-wind", "wild-shape",
                    "channel-divinity-cleric", "channel-divinity-paladin",
                    "psionic-energy-dice-fighter", "psionic-energy-dice-rogue"
                )
                val catalogPartialMap = catalog.resources
                    .filter { it.partialShortRestRecovery > 0 }
                    .associate { it.id to it.partialShortRestRecovery }

                val newResources = (char.resources ?: emptyArray()).map { res ->
                    val partialRecover = catalogPartialMap[res.resourceId]
                        ?: (if (defaultPartialRecoveryIds.contains(res.resourceId)) 1 else 0)
                    when {
                        shortRestResIds.contains(res.resourceId) -> res.copy(usedUses = 0)
                        partialRecover > 0 -> res.copy(usedUses = (res.usedUses - partialRecover).coerceAtLeast(0))
                        else -> res
                    }
                }.toTypedArray()
                // Expire short-rest buffs AND short-duration combat buffs (Rage, Innate Sorcery, Celestial Revelation, Divine Favor, Shillelagh, Channel Divinity weapon states, Searing Smite Burn)
                val shortDurationIds = setOf(
                    "rage", "innate-sorcery", "celestial-revelation",
                    "divine-favor", "shillelagh", "sacred-weapon", "vow-of-enmity",
                    "searing-smite-burn", "patient-defense", "step-of-the-wind",
                    "elemental-attunement", "invoke-duplicity"
                )
                val remainingActive = (char.activeModifiers ?: emptyArray()).filterNot {
                    it.getExpiration() == ExpirationTrigger.SHORT_REST ||
                        it.sourceId.lowercase() in shortDurationIds
                }.toTypedArray()
                val remainingConds = (char.conditions ?: emptyArray()).filterNot {
                    it.conditionId.equals("raging", ignoreCase = true)
                }.toTypedArray()
                // 2024 PHB Wizard Lv 20 Signature Spells recharge on Short Rest as well as Long Rest
                val updatedUsedSlots = (char.usedSpellSlots?.slots ?: emptyMap())
                    .filterKeys { !it.startsWith("free:class:wizard:signature-spell:") }
                val rechargedInv = (char.inventory ?: emptyArray()).map { inv ->
                    val rItem = inv.item ?: catalog.items.find { it.id == inv.itemId }
                    val maxU = rItem?.usesMax
                    val rule = rItem?.mechanics?.rechargeRule?.lowercase()
                    if (maxU != null && maxU > 0 && rule == "short_rest") {
                        inv.copy(currentUses = maxU)
                    } else inv
                }.toTypedArray()
                // 2024 PHB Ranger Lv 10+ Tireless: Decrease Exhaustion level by 1 on a Short Rest
                val rangerLvlSr = char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }?.level ?: 0
                val nextExhSr = if (rangerLvlSr >= 10 && char.exhaustion > 0) (char.exhaustion - 1).coerceAtLeast(0) else char.exhaustion
                // 2024 PHB Celestial Warlock Lv 10+ Celestial Resilience: Gain Warlock Level + CHA mod Temp HP on Short Rest
                val celestialWarlockSrLvl = char.classes?.find {
                    it.classId.equals("warlock", ignoreCase = true) && it.level >= 10 &&
                        (it.subclassId?.contains("celestial", ignoreCase = true) == true)
                }?.level ?: 0
                val celestialResilienceSrTemp = if (celestialWarlockSrLvl >= 10) {
                    val chaModSr = preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 0
                    (celestialWarlockSrLvl + chaModSr).coerceAtLeast(1)
                } else 0
                val nextTempHpSr = if (celestialResilienceSrTemp > 0) max(char.tempHp, celestialResilienceSrTemp) else char.tempHp
                char = char.copy(
                    usedSpellSlots = SpellSlotMap(updatedUsedSlots),
                    usedPactSlots = 0,
                    resources = newResources,
                    activeModifiers = remainingActive,
                    conditions = remainingConds,
                    inventory = rechargedInv,
                    exhaustion = nextExhSr,
                    tempHp = nextTempHpSr
                )
                val srExtras = buildList {
                    if (rangerLvlSr >= 10 && nextExhSr < preSheet.character.exhaustion) add("Tireless: Exhaustion reduced to $nextExhSr")
                    if (celestialResilienceSrTemp > 0) add("Celestial Resilience: +$celestialResilienceSrTemp Temp HP (now $nextTempHpSr)")
                }.joinToString(" • ")
                logEvent(
                    "rest",
                    "Completed Short Rest (2024 Rules)",
                    "Recovered Pact Magic slots, Short Rest resources & charged gear, and +1 use of Rage / Second Wind / Wild Shape / Channel Divinity / Psionic Dice." +
                        if (srExtras.isNotEmpty()) " • $srExtras" else ""
                )
            }

            "LONG_REST" -> {
                // 2024 PHB: A creature must have at least 1 HP (and < 6 Exhaustion) to gain the benefits of a Long Rest (DM override via boolValue == true)
                if ((char.hpCurrent == 0 || char.exhaustion >= 6) && command.boolValue != true) {
                    logEvent(
                        "rest",
                        "Cannot Complete Long Rest",
                        if (char.exhaustion >= 6) "Character has Exhaustion Level 6 (Dead)." else "Character must have at least 1 HP to benefit from a Long Rest."
                    )
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }
                val newResources = (char.resources ?: emptyArray()).map { it.copy(usedUses = 0) }.toTypedArray()
                val resetClasses = (char.classes ?: emptyArray()).map { it.copy(hitDiceUsed = 0) }.toTypedArray()
                val clearedSpells = (char.spells ?: emptyArray()).map { it.copy(isConcentrating = false) }.toTypedArray()
                val longRestClearedIds = setOf(
                    "rage", "innate-sorcery", "celestial-revelation",
                    "divine-favor", "shillelagh", "sacred-weapon", "vow-of-enmity",
                    "searing-smite-burn", "regenerate", "mordenkainens-faithful-hound", "cordon-of-arrows",
                    "patient-defense", "step-of-the-wind",
                    "elemental-attunement", "invoke-duplicity", "bastion-of-law"
                )
                val remainingActive = (char.activeModifiers ?: emptyArray()).filterNot {
                    val exp = it.getExpiration()
                    exp == ExpirationTrigger.LONG_REST ||
                        exp == ExpirationTrigger.SHORT_REST ||
                        exp == ExpirationTrigger.CONCENTRATION ||
                        it.sourceId.lowercase() in longRestClearedIds
                }.toTypedArray()
                val remainingConds = (char.conditions ?: emptyArray()).filterNot {
                    it.conditionId.equals("raging", ignoreCase = true)
                }.toTypedArray()
                val rechargedInv = (char.inventory ?: emptyArray()).map { inv ->
                    val rItem = inv.item ?: catalog.items.find { it.id == inv.itemId }
                    val maxU = rItem?.usesMax
                    val isWandMm = rItem?.id.equals("wand-magic-missiles", ignoreCase = true)
                    val rule = rItem?.mechanics?.rechargeRule?.lowercase() ?: if (isWandMm) "dawn" else null
                    if (maxU != null && maxU > 0 && (rule == "dawn" || rule == "long_rest" || rule == "short_rest")) {
                        val rechargeExpr = rItem.mechanics?.rechargeDice?.trim()?.lowercase()
                            ?: if (isWandMm) "1d6+1" else null
                        val nextUses = if (rechargeExpr.isNullOrBlank() || rechargeExpr == "all") {
                            maxU
                        } else {
                            val rOut = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = rechargeExpr, diceMode = "SIMULATED")
                            )
                            ((inv.currentUses ?: 0) + max(1, rOut.totalDamage)).coerceAtMost(maxU)
                        }
                        inv.copy(currentUses = nextUses)
                    } else inv
                }.toTypedArray()
                val newExh = (char.exhaustion - 1).coerceAtLeast(0)
                // 2024 Human "Resourceful" Trait: Automatically gain Heroic Inspiration when finishing a Long Rest!
                val isHumanResourceful = char.raceId.startsWith("human", ignoreCase = true) ||
                    (char.traits?.any { it.id.contains("resourceful", ignoreCase = true) } == true)
                val nextInspiration = if (isHumanResourceful) true else char.inspiration
                val totalLvlForHd = resetClasses.sumOf { it.level }.takeIf { it > 0 } ?: char.level.coerceAtLeast(1)

                // Recompute post-rest effective Max HP AFTER expiring Long Rest buffs (e.g., Aid) so hpCurrent never exceeds post-rest hpMax
                val abjurerRestCls = char.classes?.find {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("abjurer", ignoreCase = true) == true)
                }
                val divinerRestCls = char.classes?.find {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("diviner", ignoreCase = true) == true)
                }
                val restoredWardHp = if (abjurerRestCls != null) {
                    val intModR = max(0, preSheet.abilityScores.find { it.ability == "int" }?.modifier ?: 0)
                    (abjurerRestCls.level * 2) + intModR
                } else char.proficiencies?.arcaneWardHp
                val rolledPortentDice = if (divinerRestCls != null) {
                    val pCount = if (divinerRestCls.level >= 14) 3 else 2
                    Array(pCount) { Random.nextInt(1, 21) }
                } else (char.proficiencies?.portentDice ?: emptyArray())
                val clearedRestProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                    concentrationSlotLevel = null,
                    arcaneWardHp = restoredWardHp,
                    portentDice = rolledPortentDice,
                    portentUsedDice = if (divinerRestCls != null) emptyArray() else (char.proficiencies?.portentUsedDice ?: emptyArray())
                )
                // 2024 PHB Celestial Warlock Lv 10+ Celestial Resilience: Gain Warlock Level + CHA mod Temp HP on Long Rest
                val celestialWarlockLrLvl = char.classes?.find {
                    it.classId.equals("warlock", ignoreCase = true) && it.level >= 10 &&
                        (it.subclassId?.contains("celestial", ignoreCase = true) == true)
                }?.level ?: 0
                val postRestTempHp = if (celestialWarlockLrLvl >= 10) {
                    val chaModLr = preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 0
                    (celestialWarlockLrLvl + chaModLr).coerceAtLeast(1)
                } else 0
                val restedDraft = char.copy(
                    classes = resetClasses,
                    spells = clearedSpells,
                    proficiencies = clearedRestProfs,
                    tempHp = postRestTempHp,
                    hitDiceMax = totalLvlForHd,
                    hitDiceCurrent = totalLvlForHd,
                    deathSaveSuccess = 0,
                    deathSaveFailure = 0,
                    exhaustion = newExh,
                    inspiration = nextInspiration,
                    usedSpellSlots = SpellSlotMap(emptyMap()),
                    usedPactSlots = 0,
                    resources = newResources,
                    activeModifiers = remainingActive,
                    conditions = remainingConds,
                    inventory = rechargedInv
                )
                val postRestMaxHp = GameEngine.resolve(restedDraft, catalog).character.hpMax
                char = restedDraft.copy(hpCurrent = postRestMaxHp, hpMax = postRestMaxHp)
                logEvent(
                    "rest",
                    "Completed Long Rest (2024 Rules)",
                    "Restored full HP ($postRestMaxHp), all $totalLvlForHd Hit Dice, Spell Slots, Charged Gear & Class Resources${if (isHumanResourceful) " • Human Resourceful: Gained Heroic Inspiration!" else ""}."
                )
            }
            }
            return null
        }

        private fun dispatchResourcesAndEffects(type: String, command: GameCommandPayload): EngineResult? {
            when (type) {
            "USE_RESOURCE" -> {
                val resId = command.targetId ?: return EngineResult(char, preSheet)
                val tracked = preSheet.trackedResources.find { it.resource.id == resId } ?: return EngineResult(char, preSheet)
                // 2024 PHB: Barbarian cannot enter Rage while wearing Heavy Armor
                if (resId == "rage" && hasHeavyArmorEquipped(char.inventory)) {
                    logEvent("resource", "Cannot Rage in Heavy Armor", "2024 PHB: You cannot enter Rage while wearing Heavy Armor.")
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }
                // 2024 PHB Sorcerer Lv 7+ Sorcery Incarnate: If Innate Sorcery has 0 charges left, spend 2 Sorcery Points to activate it!
                if (resId == "innate-sorcery" && tracked.used >= tracked.max) {
                    val sorcLvlSi = char.classes?.find { it.classId.equals("sorcerer", ignoreCase = true) }?.level ?: 0
                    val spTracked = preSheet.trackedResources.find { it.resource.id.equals("sorcery-points", ignoreCase = true) }
                    val spAvail = spTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: 0
                    if (sorcLvlSi >= 7 && spAvail >= 2) {
                        val spList = (char.resources?.toList() ?: emptyList()).toMutableList()
                        val spIdx = spList.indexOfFirst { it.resourceId.equals("sorcery-points", ignoreCase = true) }
                        if (spIdx >= 0) {
                            spList[spIdx] = spList[spIdx].copy(usedUses = spList[spIdx].usedUses + 2)
                        } else {
                            spList.add(CharacterResource(characterId = char.id, resourceId = "sorcery-points", usedUses = 2))
                        }
                        val nextMods = (char.activeModifiers ?: emptyArray()).toMutableList()
                        if (nextMods.none { it.sourceId == "innate-sorcery" }) {
                            nextMods.add(
                                ActiveModifier(
                                    sourceId = "innate-sorcery",
                                    sourceName = "Innate Sorcery",
                                    modifier = Modifier(type = "bonus", target = "spell_save_dc", value = 1, duration = "manual_disable"),
                                    expiresOn = "manual_disable"
                                )
                            )
                        }
                        char = char.copy(resources = spList.toTypedArray(), activeModifiers = nextMods.toTypedArray())
                        val apothNote = if (sorcLvlSi >= 20) " • Arcane Apotheosis: 1 free Metamagic/turn!" else ""
                        logEvent(
                            "resource",
                            "Sorcery Incarnate: Activated Innate Sorcery (2 SP)",
                            "Spent 2 Sorcery Points → Active: +1 Sorcerer Spell Save DC & Advantage on Sorcerer Spell Attacks!$apothNote"
                        )
                        return EngineResult(char, GameEngine.resolve(char, catalog), emittedEvents.toTypedArray())
                    }
                }
                if (tracked.used < tracked.max) {
                    val currentList = (char.resources?.toList() ?: emptyList()).toMutableList()
                    val idx = currentList.indexOfFirst { it.resourceId == resId }
                    val spendAmount = when (resId) {
                        "lay-on-hands" -> {
                            val isCure = command.textValue?.trim()?.lowercase()?.startsWith("cure:") == true
                            val defaultAmt = if (isCure) 5 else (tracked.max - tracked.used)
                            min(command.amount ?: defaultAmt, tracked.max - tracked.used).coerceAtLeast(1)
                        }
                        "healing-light" -> {
                            val chaModMax = max(1, preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 1)
                            min(min(command.amount ?: 1, chaModMax), tracked.max - tracked.used).coerceAtLeast(1)
                        }
                        else -> min(command.amount ?: 1, tracked.max - tracked.used).coerceAtLeast(1)
                    }

                    if (idx >= 0) {
                        currentList[idx] = currentList[idx].copy(usedUses = currentList[idx].usedUses + spendAmount)
                    } else {
                        currentList.add(CharacterResource(characterId = char.id, resourceId = resId, usedUses = spendAmount))
                    }

                    // Activate onUse modifiers if any
                    val onUse = tracked.resource.onUse
                    val activeMods = (char.activeModifiers?.toList() ?: emptyList()).toMutableList()
                    val formulaCtx = FormulaEvaluator.buildContext(char)
                    if (!onUse.isNullOrEmpty() && activeMods.none { it.sourceId == resId }) {
                        onUse.forEach { effect ->
                            val effectiveFormula = if (resId == "rage" && effect.target == "str_damage") "rage_damage" else effect.formula
                            val modVal = when {
                                !effectiveFormula.isNullOrBlank() -> {
                                    if (effectiveFormula.contains("class_level")) {
                                        val clsLvl = char.classes?.find { it.classId == tracked.resource.classId }?.level ?: char.level
                                        clsLvl
                                    } else {
                                        FormulaEvaluator.evaluate(effectiveFormula, formulaCtx) ?: 1
                                    }
                                }
                                effect.value == true -> 1
                                else -> 0
                            }
                            activeMods.add(
                                ActiveModifier(
                                    sourceId = resId,
                                    sourceName = tracked.resource.name,
                                    modifier = Modifier(
                                        type = effect.type.trim(),
                                        target = (effect.target ?: effect.type).trim(),
                                        value = modVal,
                                        condition = effect.condition,
                                        duration = effect.duration
                                    ),
                                    expiresOn = effect.duration ?: "manual_disable"
                                )
                            )
                        }
                    }

                    // Keep Rage Resource and Raging Condition 100% synchronized
                    var updatedConditions = char.conditions ?: emptyArray()
                    if (resId == "rage" && updatedConditions.none { it.conditionId.equals("raging", ignoreCase = true) }) {
                        val ruleCond = catalog.conditions.find { it.id.equals("raging", ignoreCase = true) }
                        updatedConditions = updatedConditions + CharacterCondition(
                            id = 0,
                            characterId = char.id,
                            conditionId = "raging",
                            condition = ruleCond,
                            conditionName = ruleCond?.name ?: "Raging"
                        )
                    }

                    // Execute Automatic Mechanical Effects for Healing / Slot Recovery / Buff Class Resources
                    val prevHp = char.hpCurrent
                    var newHp = char.hpCurrent
                    var newTempHp = char.tempHp
                    var newUsedPact = char.usedPactSlots
                    var newUsedSlots = char.usedSpellSlots
                    var updatedSpellsForResource = char.spells
                    var updatedProfsForResource = char.proficiencies
                    var extraEffectSummary = "${tracked.max - tracked.used - spendAmount}/${tracked.max} uses remaining."

                    when (resId) {
                        "rage" -> {
                            val wtCls = char.classes?.find {
                                it.classId.equals("barbarian", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("worldtree", ignoreCase = true) == true)
                            }
                            if (wtCls != null) {
                                newTempHp = max(char.tempHp, wtCls.level)
                                extraEffectSummary = "Vitality of the Tree (World Tree): Granted +${wtCls.level} Temp HP (Barbarian Level)! • $extraEffectSummary"
                            }
                        }
                        "wholeness-of-body" -> {
                            val monkLvl = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: char.level
                            val maSides = if (monkLvl >= 17) 12 else if (monkLvl >= 11) 10 else if (monkLvl >= 5) 8 else 6
                            val wisModWb = max(1, preSheet.abilityScores.find { it.ability == "wis" }?.modifier ?: 1)
                            val wbOut = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "1d$maSides+$wisModWb", diceMode = "SIMULATED")
                            )
                            val healed = max(1, wbOut.totalDamage)
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            rollOutcome = wbOut.copy(
                                title = "Wholeness of Body (1d$maSides + $wisModWb)",
                                totalDamage = 0,
                                totalHealing = healed,
                                summary = "Wholeness of Body: Rolled ${wbOut.detailedFormula} → Restored +$healed HP ($newHp/${char.hpMax} HP)"
                            )
                            extraEffectSummary = "Restored +$healed HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                        }
                        "second-wind" -> {
                            val fighterLvl = char.classes?.find { it.classId == "fighter" }?.level ?: char.level
                            val swOutcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "1d10+$fighterLvl", diceMode = "SIMULATED")
                            )
                            val healed = max(1, swOutcome.totalDamage)
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            rollOutcome = swOutcome.copy(
                                title = "Second Wind (1d10 + $fighterLvl)",
                                totalHealing = healed,
                                summary = "Second Wind: Rolled ${swOutcome.detailedFormula} → Restored +$healed HP ($newHp/${char.hpMax} HP)"
                            )
                            extraEffectSummary = "Rolled ${swOutcome.detailedFormula} → Restored +$healed HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                        }
                        "uncanny-metabolism" -> {
                            val monkLvl = char.classes?.find { it.classId == "monk" }?.level ?: char.level
                            val maSides = if (monkLvl >= 17) 12 else if (monkLvl >= 11) 10 else if (monkLvl >= 5) 8 else 6
                            val umOutcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "1d$maSides+$monkLvl", diceMode = "SIMULATED")
                            )
                            val healed = max(1, umOutcome.totalDamage)
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            // Restore all expended Ki/Focus points!
                            val kiIdx = currentList.indexOfFirst { it.resourceId == "ki-points" }
                            if (kiIdx >= 0) {
                                currentList[kiIdx] = currentList[kiIdx].copy(usedUses = 0)
                            }
                            rollOutcome = umOutcome.copy(
                                title = "Uncanny Metabolism (1d$maSides + $monkLvl)",
                                totalHealing = healed,
                                summary = "Uncanny Metabolism: Restored all Focus/Ki Points & healed +$healed HP ($newHp/${char.hpMax} HP)!"
                            )
                            extraEffectSummary = "Restored all Focus/Ki Points & healed +$healed HP ($newHp/${char.hpMax} HP)!"
                        }
                        "lay-on-hands" -> {
                            val rawText = command.textValue?.trim()?.lowercase()
                            val cureTarget = rawText?.takeIf { it.startsWith("cure:") }?.removePrefix("cure:")
                            val isAllyHeal = rawText == "ally"
                            val remAfter = (tracked.max - (tracked.used + spendAmount)).coerceAtLeast(0)
                            if (cureTarget != null) {
                                val palLvlLoh = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
                                val curableSet = if (palLvlLoh >= 14) {
                                    setOf("poisoned", "blinded", "charmed", "deafened", "frightened", "paralyzed", "stunned")
                                } else {
                                    setOf("poisoned")
                                }
                                if (cureTarget in curableSet && spendAmount >= 5) {
                                    val filteredConds = (char.conditions ?: emptyArray()).filterNot {
                                        it.conditionId.equals(cureTarget, ignoreCase = true)
                                    }.toTypedArray()
                                    char = char.copy(conditions = filteredConds)
                                    val label = cureTarget.replaceFirstChar { it.uppercase() }
                                    val msg = "Lay on Hands: Cured $label ($spendAmount pts • $remAfter/${tracked.max} HP left)"
                                    rollOutcome = RollOutcome(
                                        rollType = "feature",
                                        targetId = "lay-on-hands",
                                        title = "Lay on Hands (Cure $label)",
                                        diceMode = "FIXED",
                                        advantageMode = "NORMAL",
                                        summary = msg,
                                        detailedFormula = msg
                                    )
                                    extraEffectSummary = "Cured $label condition ($spendAmount Lay on Hands pts) • $extraEffectSummary"
                                } else {
                                    extraEffectSummary = "Need 5 Lay on Hands pts (and Lv 14+ Restoring Touch for non-Poisoned conditions) • $extraEffectSummary"
                                }
                            } else if (isAllyHeal) {
                                val msg = "Lay on Hands (Ally): Restored +$spendAmount HP to touched ally ($remAfter/${tracked.max} HP left)"
                                rollOutcome = RollOutcome(
                                    rollType = "feature",
                                    targetId = "lay-on-hands",
                                    title = "Lay on Hands (Ally)",
                                    diceMode = "FIXED",
                                    advantageMode = "NORMAL",
                                    totalHealing = spendAmount,
                                    summary = msg,
                                    detailedFormula = msg
                                )
                                extraEffectSummary = "Restored +$spendAmount HP to ally ($remAfter/${tracked.max} pool left) • $extraEffectSummary"
                            } else {
                                newHp = (char.hpCurrent + spendAmount).coerceAtMost(char.hpMax)
                                val msg = "Lay on Hands: Restored +$spendAmount HP ($newHp/${char.hpMax} HP • $remAfter/${tracked.max} pool left)"
                                rollOutcome = RollOutcome(
                                    rollType = "feature",
                                    targetId = "lay-on-hands",
                                    title = "Lay on Hands",
                                    diceMode = "FIXED",
                                    advantageMode = "NORMAL",
                                    totalHealing = spendAmount,
                                    summary = msg,
                                    detailedFormula = msg
                                )
                                extraEffectSummary = "Restored +$spendAmount HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                            }
                        }
                        "magical-cunning" -> {
                            val warlockMcCls = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }
                            val warlockMcLvl = warlockMcCls?.level ?: 0
                            val maxPact = preSheet.spellSlots.pactSlots.coerceAtLeast(1)
                            // 2024 PHB Warlock Lv 20 Eldritch Master: Magical Cunning restores ALL expended Pact Magic slots!
                            val rec = if (warlockMcLvl >= 20) maxPact else ceil(maxPact / 2.0).toInt().coerceAtLeast(1)
                            newUsedPact = if (warlockMcLvl >= 20) 0 else (char.usedPactSlots - rec).coerceAtLeast(0)
                            val baseNote = if (warlockMcLvl >= 20) {
                                "Eldritch Master (Lv 20): Recovered all Pact Magic Slots!"
                            } else {
                                "Recovered $rec Pact Magic Slot(s)!"
                            }
                            // 2024 PHB Celestial Warlock Lv 10+ Celestial Resilience also triggers on Magical Cunning!
                            if (warlockMcLvl >= 10 && warlockMcCls?.subclassId?.contains("celestial", ignoreCase = true) == true) {
                                val chaModMc = preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 0
                                val celTemp = (warlockMcLvl + chaModMc).coerceAtLeast(1)
                                newTempHp = max(newTempHp, celTemp)
                                extraEffectSummary = "$baseNote • Celestial Resilience: +$celTemp Temp HP (now $newTempHp)!"
                            } else {
                                extraEffectSummary = baseNote
                            }
                        }
                        "sorcerous-restoration" -> {
                            // 2024 PHB Sorcerer Lv 5+: Regain expended Sorcery Points up to floor(Sorcerer level / 2)
                            val sorcLvl = char.classes?.find { it.classId == "sorcerer" }?.level ?: char.level
                            val rec = (sorcLvl / 2).coerceAtLeast(1)
                            val spIdx = currentList.indexOfFirst { it.resourceId == "sorcery-points" }
                            if (spIdx >= 0) {
                                currentList[spIdx] = currentList[spIdx].copy(usedUses = (currentList[spIdx].usedUses - rec).coerceAtLeast(0))
                            }
                            extraEffectSummary = "Restored up to $rec Sorcery Point(s)!"
                        }
                        "adrenaline-rush" -> {
                            // 2024 PHB Orc Adrenaline Rush: Dash as Bonus Action & gain Temp HP equal to PB
                            val pbGrant = preSheet.combatStats.proficiencyBonus
                            newTempHp = max(char.tempHp, pbGrant)
                            extraEffectSummary = "Dashed & gained $pbGrant Temp HP (now $newTempHp Temp HP) • $extraEffectSummary"
                        }
                        "arcane-recovery", "natural-recovery" -> {
                            val recoveryClassId = if (resId == "natural-recovery") "druid" else "wizard"
                            val recLvl = char.classes?.find { it.classId.equals(recoveryClassId, ignoreCase = true) }?.level ?: char.level
                            var budget = ceil(recLvl / 2.0).toInt().coerceAtLeast(1)
                            val slotsMap = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                            val recoveredLevels = mutableListOf<Int>()
                            for (lvl in 5 downTo 1) {
                                val k = lvl.toString()
                                while ((slotsMap[k] ?: 0) > 0 && budget >= lvl) {
                                    slotsMap[k] = (slotsMap[k] ?: 0) - 1
                                    budget -= lvl
                                    recoveredLevels.add(lvl)
                                }
                            }
                            newUsedSlots = SpellSlotMap(slotsMap)
                            extraEffectSummary = if (recoveredLevels.isNotEmpty()) {
                                "Recovered Spell Slot(s): Level ${recoveredLevels.joinToString(", ")}"
                            } else "All Spell Slots already full!"
                        }
                        "ki-points" -> {
                            val monkLvl = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: char.level
                            val maSides = if (monkLvl >= 17) 12 else if (monkLvl >= 11) 10 else if (monkLvl >= 5) 8 else 6
                            when (command.textValue?.lowercase()) {
                                "patient-defense" -> {
                                    activeMods.removeAll { it.sourceId.equals("patient-defense", ignoreCase = true) }
                                    activeMods.add(
                                        ActiveModifier(
                                            sourceId = "patient-defense",
                                            sourceName = "Patient Defense",
                                            modifier = Modifier(type = "state", target = "patient_defense", value = 1, duration = "manual_disable"),
                                            expiresOn = "manual_disable"
                                        )
                                    )
                                    if (monkLvl >= 10) {
                                        // 2024 PHB Lv 10 Heightened Focus: Patient Defense also grants 2 × Martial Arts Die Temp HP!
                                        val pdOut = RollResolver.executeRoll(
                                            preSheet,
                                            RollRequest(rollType = "custom_dice", targetId = "2d$maSides", diceMode = "SIMULATED")
                                        )
                                        val grant = max(2, pdOut.totalDamage)
                                        newTempHp = max(char.tempHp, grant)
                                        rollOutcome = pdOut.copy(
                                            title = "Patient Defense — Heightened Focus (2d$maSides Temp HP)",
                                            totalDamage = 0,
                                            totalTempHp = grant,
                                            summary = "Patient Defense (1 Focus): Disengage + Dodge + Granted +$grant Temp HP (2d$maSides)! • $extraEffectSummary"
                                        )
                                        extraEffectSummary = "Disengage + Dodge (Adv DEX Saves) + Heightened Focus: +$grant Temp HP (2d$maSides)! • $extraEffectSummary"
                                    } else {
                                        extraEffectSummary = "Disengage + Dodge (Attackers Disadv, Adv DEX Saves until next turn) • $extraEffectSummary"
                                    }
                                }
                                "step-of-the-wind" -> {
                                    activeMods.removeAll { it.sourceId.equals("step-of-the-wind", ignoreCase = true) }
                                    activeMods.add(
                                        ActiveModifier(
                                            sourceId = "step-of-the-wind",
                                            sourceName = "Step of the Wind",
                                            modifier = Modifier(type = "state", target = "step_of_the_wind", value = 1, duration = "manual_disable"),
                                            expiresOn = "manual_disable"
                                        )
                                    )
                                    val carryNote = if (monkLvl >= 10) " & can carry a willing creature (Heightened Focus)" else ""
                                    extraEffectSummary = "Disengage + Dash + 2× Jump Distance$carryNote • $extraEffectSummary"
                                }
                                "elemental-attunement" -> {
                                    activeMods.removeAll { it.sourceId.equals("elemental-attunement", ignoreCase = true) }
                                    activeMods.add(
                                        ActiveModifier(
                                            sourceId = "elemental-attunement",
                                            sourceName = "Elemental Attunement (Fire)",
                                            modifier = Modifier(type = "state", target = "elemental_attunement", value = 1, valueString = "fire", duration = "manual_disable"),
                                            expiresOn = "manual_disable"
                                        )
                                    )
                                    extraEffectSummary = "Elemental Attunement Active (10 min): Unarmed reach 15 ft., elemental damage & 10-ft. Push/Pull! • $extraEffectSummary"
                                }
                            }
                        }
                        "sorcery-points" -> {
                            if (command.textValue.equals("bastion-of-law", ignoreCase = true)) {
                                val wardDice = spendAmount.coerceIn(1, 5)
                                activeMods.removeAll { it.sourceId.equals("bastion-of-law", ignoreCase = true) }
                                activeMods.add(
                                    ActiveModifier(
                                        sourceId = "bastion-of-law",
                                        sourceName = "Bastion of Law (${wardDice}d8)",
                                        modifier = Modifier(type = "state", target = "bastion_of_law", value = wardDice, duration = "long_rest"),
                                        expiresOn = "long_rest"
                                    )
                                )
                                extraEffectSummary = "Bastion of Law Ward created (${wardDice}d8 damage reduction Reaction)! • $extraEffectSummary"
                            }
                        }
                        "steps-of-the-fey" -> {
                            val sfOut = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "1d10", diceMode = "SIMULATED")
                            )
                            val grant = max(1, sfOut.totalDamage)
                            newTempHp = max(char.tempHp, grant)
                            rollOutcome = sfOut.copy(
                                title = "Steps of the Fey — Refreshing Step (1d10 Temp HP)",
                                totalDamage = 0,
                                totalTempHp = grant,
                                summary = "Steps of the Fey (Misty Step): Granted +$grant Temp HP (Refreshing Step) — or choose Taunting / Disappearing / Dreadful Step! • $extraEffectSummary"
                            )
                            extraEffectSummary = "Teleported 30 ft. (Misty Step) + Refreshing Step +$grant Temp HP! • $extraEffectSummary"
                        }
                        "bardic-inspiration" -> {
                            if (command.textValue.equals("mantle-of-inspiration", ignoreCase = true)) {
                                val bardLvl = char.classes?.find { it.classId.equals("bard", ignoreCase = true) }?.level ?: char.level
                                val bSides = if (bardLvl >= 15) 12 else if (bardLvl >= 10) 10 else if (bardLvl >= 5) 8 else 6
                                val miOut = RollResolver.executeRoll(
                                    preSheet,
                                    RollRequest(rollType = "custom_dice", targetId = "2d$bSides", diceMode = "SIMULATED")
                                )
                                val grant = max(2, miOut.totalDamage)
                                newTempHp = max(char.tempHp, grant)
                                rollOutcome = miOut.copy(
                                    title = "Mantle of Inspiration (2d$bSides Temp HP)",
                                    totalDamage = 0,
                                    totalTempHp = grant,
                                    summary = "Mantle of Inspiration (Glamour Bard): Rolled 2d$bSides → Granted +$grant Temp HP & free Reaction movement to allies! • $extraEffectSummary"
                                )
                                extraEffectSummary = "Mantle of Inspiration: +$grant Temp HP (2d$bSides) & allies can move up to Speed without OAs! • $extraEffectSummary"
                            }
                        }
                        "innate-sorcery" -> {
                            if (activeMods.none { it.sourceId == "innate-sorcery" }) {
                                activeMods.add(
                                    ActiveModifier(
                                        sourceId = "innate-sorcery",
                                        sourceName = "Innate Sorcery",
                                        modifier = Modifier(type = "bonus", target = "spell_save_dc", value = 1, duration = "manual_disable"),
                                        expiresOn = "manual_disable"
                                    )
                                )
                            }
                            val sorcLvlIs = char.classes?.find { it.classId.equals("sorcerer", ignoreCase = true) }?.level ?: 0
                            val apothSuffix = if (sorcLvlIs >= 20) " • Arcane Apotheosis: 1 free Metamagic/turn!" else ""
                            extraEffectSummary = "Active: +1 Sorcerer Spell Save DC & Advantage on Sorcerer Spell Attacks!$apothSuffix"
                        }
                        "celestial-revelation" -> {
                            if (activeMods.none { it.sourceId.equals("celestial-revelation", ignoreCase = true) }) {
                                activeMods.add(
                                    ActiveModifier(
                                        sourceId = "celestial-revelation",
                                        sourceName = "Celestial Revelation",
                                        modifier = Modifier(type = "state", target = "celestial_revelation", value = 1, duration = "manual_disable"),
                                        expiresOn = "manual_disable"
                                    )
                                )
                            }
                            extraEffectSummary = "Active: Once per turn, add +${preSheet.combatStats.proficiencyBonus} Radiant/Necrotic damage on a hit! • $extraEffectSummary"
                        }
                        "favored-enemy" -> {
                            // 2024 PHB Ranger Favored Enemy: Cast Hunter's Mark without expending a Spell Slot (enters Concentration at Level 1)
                            val hmRule = catalog.spells.find { it.id.equals("hunters-mark", ignoreCase = true) }
                            val baseSpells = (updatedSpellsForResource?.toList() ?: emptyList()).map { sp ->
                                sp.copy(isConcentrating = sp.spellId.equals("hunters-mark", ignoreCase = true))
                            }.toMutableList()
                            if (baseSpells.none { it.spellId.equals("hunters-mark", ignoreCase = true) }) {
                                baseSpells.add(
                                    CharacterSpell(
                                        characterId = char.id,
                                        spellId = "hunters-mark",
                                        prepared = true,
                                        isRitual = false,
                                        isConcentrating = true,
                                        source = "class_fixed",
                                        alwaysPrepared = true,
                                        spell = hmRule,
                                        spellName = hmRule?.name ?: "Hunter's Mark",
                                        spellLevel = 1
                                    )
                                )
                            }
                            activeMods.removeAll { it.getExpiration() == ExpirationTrigger.CONCENTRATION }
                            updatedSpellsForResource = baseSpells.toTypedArray()
                            updatedProfsForResource = (updatedProfsForResource ?: CharacterProficiencies()).copy(concentrationSlotLevel = 1)
                            extraEffectSummary = "Cast Hunter's Mark (0 Spell Slots, Concentrating • +1d6 Force on hits) • $extraEffectSummary"
                        }
                        "channel-divinity-paladin" -> {
                            val palSub = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.subclassId?.lowercase() ?: ""
                            when {
                                palSub.contains("devotion") -> {
                                    if (activeMods.none { it.sourceId.equals("sacred-weapon", ignoreCase = true) }) {
                                        val chaMin1 = max(1, preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 1)
                                        activeMods.add(
                                            ActiveModifier(
                                                sourceId = "sacred-weapon",
                                                sourceName = "Sacred Weapon",
                                                modifier = Modifier(type = "state", target = "sacred_weapon", value = chaMin1, duration = "manual_disable"),
                                                expiresOn = "manual_disable"
                                            )
                                        )
                                    }
                                    extraEffectSummary = "Activated Sacred Weapon (+CHA min +1 to weapon attack rolls, 10 min) • $extraEffectSummary"
                                }
                                palSub.contains("vengeance") -> {
                                    if (activeMods.none { it.sourceId.equals("vow-of-enmity", ignoreCase = true) }) {
                                        activeMods.add(
                                            ActiveModifier(
                                                sourceId = "vow-of-enmity",
                                                sourceName = "Vow of Enmity",
                                                modifier = Modifier(type = "state", target = "vow_of_enmity", value = 1, duration = "manual_disable"),
                                                expiresOn = "manual_disable"
                                            )
                                        )
                                    }
                                    extraEffectSummary = "Activated Vow of Enmity (Advantage on attacks against marked target) • $extraEffectSummary"
                                }
                                palSub.contains("glory") -> {
                                    val palLvl = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: char.level
                                    val isOut = RollResolver.executeRoll(
                                        preSheet,
                                        RollRequest(rollType = "custom_dice", targetId = "2d8+$palLvl", diceMode = "SIMULATED")
                                    )
                                    val grant = max(2, isOut.totalDamage)
                                    newTempHp = max(char.tempHp, grant)
                                    rollOutcome = isOut.copy(
                                        title = "Inspiring Smite (2d8 + $palLvl Temp HP)",
                                        totalDamage = 0,
                                        totalTempHp = grant,
                                        summary = "Inspiring Smite (Oath of Glory): Rolled ${isOut.detailedFormula} → Granted +$grant Temp HP! • $extraEffectSummary"
                                    )
                                    extraEffectSummary = "Inspiring Smite: +$grant Temp HP (2d8 + $palLvl) distributed among you/allies within 30 ft.! • $extraEffectSummary"
                                }
                            }
                        }
                        "channel-divinity-cleric" -> {
                            val clerSub = char.classes?.find { it.classId.equals("cleric", ignoreCase = true) }?.subclassId?.lowercase() ?: ""
                            if (clerSub.contains("trickery")) {
                                activeMods.removeAll { it.sourceId.equals("invoke-duplicity", ignoreCase = true) }
                                activeMods.add(
                                    ActiveModifier(
                                        sourceId = "invoke-duplicity",
                                        sourceName = "Invoke Duplicity",
                                        modifier = Modifier(type = "state", target = "invoke_duplicity", value = 1, duration = "manual_disable"),
                                        expiresOn = "manual_disable"
                                    )
                                )
                                extraEffectSummary = "Activated Invoke Duplicity (Advantage on attacks vs enemies within 5 ft. of illusion)! • $extraEffectSummary"
                            }
                        }
                        "healing-light" -> {
                            val hlOutcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "${spendAmount}d6", diceMode = "SIMULATED")
                            )
                            val healed = max(1, hlOutcome.totalDamage)
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            rollOutcome = hlOutcome.copy(
                                title = "Healing Light (${spendAmount}d6)",
                                totalDamage = 0,
                                totalHealing = healed,
                                summary = "Healing Light (${spendAmount}d6): Rolled ${hlOutcome.detailedFormula} → Restored +$healed HP ($newHp/${char.hpMax} HP)"
                            )
                            extraEffectSummary = "Rolled ${spendAmount}d6 → Restored +$healed HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                        }
                        "warrior-of-the-gods" -> {
                            val wgOutcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "${spendAmount}d12", diceMode = "SIMULATED")
                            )
                            val healed = max(1, wgOutcome.totalDamage)
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            rollOutcome = wgOutcome.copy(
                                title = "Warrior of the Gods (${spendAmount}d12)",
                                totalDamage = 0,
                                totalHealing = healed,
                                summary = "Warrior of the Gods (${spendAmount}d12): Rolled ${wgOutcome.detailedFormula} → Restored +$healed HP ($newHp/${char.hpMax} HP)"
                            )
                            extraEffectSummary = "Rolled ${spendAmount}d12 → Restored +$healed HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                        }
                        "inspiring-leader-bolster" -> {
                            val chaModIl = preSheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 0
                            val wisModIl = preSheet.abilityScores.find { it.ability == "wis" }?.modifier ?: 0
                            val grant = max(1, char.level + max(chaModIl, wisModIl))
                            newTempHp = max(char.tempHp, grant)
                            extraEffectSummary = "Bolstered self & up to 6 allies with +$grant Temp HP (now $newTempHp Temp HP) • $extraEffectSummary"
                        }
                        "chef-treats" -> {
                            val pbChef = preSheet.combatStats.proficiencyBonus
                            newTempHp = max(char.tempHp, pbChef)
                            extraEffectSummary = "Ate Chef's Bolstering Treat for +$pbChef Temp HP (now $newTempHp Temp HP) • $extraEffectSummary"
                        }
                        "boon-recovery-pool" -> {
                            val brOutcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(rollType = "custom_dice", targetId = "${spendAmount}d10", diceMode = "SIMULATED")
                            )
                            val bfBonusBr = if (char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true) {
                                max(1, preSheet.abilityScores.find { it.ability == "con" }?.modifier ?: 0)
                            } else 0
                            val healed = max(1, brOutcome.totalDamage) + bfBonusBr
                            newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            val bfTag = if (bfBonusBr > 0) " (+$bfBonusBr Fortitude)" else ""
                            rollOutcome = brOutcome.copy(
                                title = "Recover Vitality (${spendAmount}d10)",
                                totalDamage = 0,
                                totalHealing = healed,
                                summary = "Recover Vitality (${spendAmount}d10): Rolled ${brOutcome.detailedFormula}$bfTag → Restored +$healed HP ($newHp/${char.hpMax} HP)"
                            )
                            extraEffectSummary = "Rolled ${spendAmount}d10$bfTag → Restored +$healed HP ($newHp/${char.hpMax} HP) • $extraEffectSummary"
                        }
                        "large-form" -> {
                            activeMods.removeAll { it.sourceId.equals("large-form", ignoreCase = true) }
                            activeMods.add(
                                ActiveModifier(
                                    sourceId = "large-form",
                                    sourceName = "Large Form (Goliath)",
                                    modifier = Modifier(type = "state", target = "large_form", value = 1, duration = "short_rest"),
                                    expiresOn = "short_rest"
                                )
                            )
                            extraEffectSummary = "Activated Large Form (Size Large, 2× carry, +10 ft. Speed, Advantage on STR checks for 10 min)! • $extraEffectSummary"
                        }
                        "draconic-flight" -> {
                            activeMods.removeAll { it.sourceId.equals("draconic-flight", ignoreCase = true) }
                            activeMods.add(
                                ActiveModifier(
                                    sourceId = "draconic-flight",
                                    sourceName = "Draconic Flight (Dragonborn)",
                                    modifier = Modifier(type = "state", target = "draconic_flight", value = 1, duration = "short_rest"),
                                    expiresOn = "short_rest"
                                )
                            )
                            extraEffectSummary = "Activated Draconic Flight (Fly Speed = Walking Speed for 10 min)! • $extraEffectSummary"
                        }
                        "stonecunning" -> {
                            activeMods.removeAll { it.sourceId.equals("stonecunning", ignoreCase = true) }
                            activeMods.add(
                                ActiveModifier(
                                    sourceId = "stonecunning",
                                    sourceName = "Stonecunning (60 ft. Tremorsense)",
                                    modifier = Modifier(type = "state", target = "stonecunning", value = 60, duration = "short_rest"),
                                    expiresOn = "short_rest"
                                )
                            )
                            extraEffectSummary = "Activated Stonecunning (60 ft. Tremorsense on stone surfaces for 10 min)! • $extraEffectSummary"
                        }
                    }

                    char = clearUnconsciousIfRevived(
                        char.copy(
                            tempHp = newTempHp,
                            usedPactSlots = newUsedPact,
                            usedSpellSlots = newUsedSlots,
                            resources = currentList.toTypedArray(),
                            activeModifiers = activeMods.toTypedArray(),
                            conditions = updatedConditions,
                            spells = updatedSpellsForResource,
                            proficiencies = updatedProfsForResource
                        ),
                        prevHp,
                        newHp
                    )
                    logEvent("resource", "Used ${tracked.resource.name}", extraEffectSummary)
                }
            }

            "RESTORE_RESOURCE" -> {
                val resId = command.targetId ?: return EngineResult(char, preSheet)
                val change = command.amount ?: 1
                val currentList = (char.resources?.toList() ?: emptyList()).map {
                    if (it.resourceId == resId) it.copy(usedUses = (it.usedUses - change).coerceAtLeast(0)) else it
                }.toTypedArray()
                char = char.copy(resources = currentList)
            }

            "DEACTIVATE_EFFECT" -> {
                val sourceId = command.targetId ?: return EngineResult(char, preSheet)
                val remaining = (char.activeModifiers ?: emptyArray()).filter { it.sourceId != sourceId }.toTypedArray()
                val updatedConditions = if (sourceId.equals("rage", ignoreCase = true)) {
                    (char.conditions ?: emptyArray()).filter { !it.conditionId.equals("raging", ignoreCase = true) }.toTypedArray()
                } else {
                    char.conditions
                }
                char = char.copy(activeModifiers = remaining, conditions = updatedConditions)
                logEvent("resource", "Deactivated Effect", "Ended active effect: $sourceId")
            }

            "CONVERT_SORCERY_POINTS" -> {
                val direction = command.textValue?.trim()?.lowercase() ?: "to_slot"
                val slotLvl = command.intValue ?: command.amount ?: 1
                val sorcLvl = char.classes?.find { it.classId.equals("sorcerer", ignoreCase = true) }?.level ?: 0
                val spTracked = preSheet.trackedResources.find { it.resource.id.equals("sorcery-points", ignoreCase = true) }
                if (spTracked == null || sorcLvl < 2) {
                    logEvent("resource", "Flexible Casting Unavailable", "Requires Sorcerer Level 2+ with Font of Magic.")
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }
                val currentResList = (char.resources?.toList() ?: emptyList()).toMutableList()
                val spIdx = currentResList.indexOfFirst { it.resourceId.equals("sorcery-points", ignoreCase = true) }
                val currentSpUsed = if (spIdx >= 0) currentResList[spIdx].usedUses else spTracked.used
                val currentSpAvail = (spTracked.max - currentSpUsed).coerceAtLeast(0)
                val currentSlotsMap = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()

                when (direction) {
                    "to_sp" -> {
                        if (slotLvl !in 1..9) {
                            logEvent("resource", "Invalid Spell Slot Level", "Spell slot level must be between 1 and 9.")
                            return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                        }
                        val maxForLvl = preSheet.spellSlots.slots.getOrElse(slotLvl) { 0 }
                        val usedForLvl = currentSlotsMap[slotLvl.toString()] ?: 0
                        if (usedForLvl >= maxForLvl) {
                            logEvent("resource", "No Level $slotLvl Slot Available", "You have no remaining Level $slotLvl spell slots to convert into Sorcery Points.")
                            return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                        }
                        currentSlotsMap[slotLvl.toString()] = usedForLvl + 1
                        val nextSpUsed = (currentSpUsed - slotLvl).coerceAtLeast(0)
                        val gainedSp = currentSpUsed - nextSpUsed
                        if (spIdx >= 0) {
                            currentResList[spIdx] = currentResList[spIdx].copy(usedUses = nextSpUsed)
                        } else {
                            currentResList.add(CharacterResource(characterId = char.id, resourceId = "sorcery-points", usedUses = nextSpUsed))
                        }
                        char = char.copy(
                            usedSpellSlots = SpellSlotMap(currentSlotsMap),
                            resources = currentResList.toTypedArray()
                        )
                        val nextAvail = (spTracked.max - nextSpUsed).coerceAtLeast(0)
                        logEvent(
                            "resource",
                            "Flexible Casting: Lvl $slotLvl Slot → +$gainedSp SP",
                            "Expended 1 Level $slotLvl spell slot → Sorcery Points now $nextAvail/${spTracked.max} (capped at max per 2024 PHB)."
                        )
                    }
                    "to_slot" -> {
                        // 2024 PHB Font of Magic Table (p. 140): Lvl 1=2 SP, Lvl 2=3 SP, Lvl 3=5 SP, Lvl 4=6 SP, Lvl 5=7 SP
                        val spCost = when (slotLvl) {
                            1 -> 2
                            2 -> 3
                            3 -> 5
                            4 -> 6
                            5 -> 7
                            else -> null
                        }
                        val minSorcLvl = when (slotLvl) {
                            1 -> 2
                            2 -> 3
                            3 -> 5
                            4 -> 7
                            5 -> 9
                            else -> 99
                        }
                        if (spCost == null) {
                            logEvent("resource", "Invalid Flexible Casting Slot Level", "Flexible Casting can only create Level 1–5 spell slots.")
                            return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                        }
                        if (sorcLvl < minSorcLvl) {
                            logEvent("resource", "Sorcerer Level Too Low", "Creating a Level $slotLvl spell slot requires Sorcerer Level $minSorcLvl+ (currently Level $sorcLvl).")
                            return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                        }
                        if (currentSpAvail < spCost) {
                            logEvent("resource", "Insufficient Sorcery Points", "Creating a Level $slotLvl slot requires $spCost SP (only $currentSpAvail SP remaining).")
                            return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                        }
                        val nextSpUsed = currentSpUsed + spCost
                        if (spIdx >= 0) {
                            currentResList[spIdx] = currentResList[spIdx].copy(usedUses = nextSpUsed)
                        } else {
                            currentResList.add(CharacterResource(characterId = char.id, resourceId = "sorcery-points", usedUses = nextSpUsed))
                        }
                        val usedForLvl = currentSlotsMap[slotLvl.toString()] ?: 0
                        val createdBonus: Boolean
                        if (usedForLvl > 0) {
                            currentSlotsMap[slotLvl.toString()] = usedForLvl - 1
                            createdBonus = false
                        } else {
                            val bonusKey = "bonus:$slotLvl"
                            currentSlotsMap[bonusKey] = (currentSlotsMap[bonusKey] ?: 0) + 1
                            createdBonus = true
                        }
                        char = char.copy(
                            usedSpellSlots = SpellSlotMap(currentSlotsMap),
                            resources = currentResList.toTypedArray()
                        )
                        val nextAvail = (spTracked.max - nextSpUsed).coerceAtLeast(0)
                        logEvent(
                            "resource",
                            "Flexible Casting: $spCost SP → Lvl $slotLvl Slot",
                            "Spent $spCost Sorcery Points ($nextAvail/${spTracked.max} SP left) → ${if (createdBonus) "Created temporary Level $slotLvl slot (vanishes on Long Rest)" else "Restored Level $slotLvl spell slot"}."
                        )
                    }
                }
            }

            "SWITCH_EFFECT_VARIANT" -> {
                val sourceId = (command.targetId ?: return EngineResult(char, preSheet)).lowercase()
                val currentMods = (char.activeModifiers ?: emptyArray()).toList()
                val others = currentMods.filterNot { it.sourceId.equals(sourceId, ignoreCase = true) }
                when (sourceId) {
                    "fire-shield" -> {
                        val currentlyChill = currentMods.any {
                            it.sourceId.equals("fire-shield", ignoreCase = true) &&
                                (it.modifier.target.equals("fire_shield_chill", ignoreCase = true) ||
                                    (it.modifier.type.equals("damage_resistance", ignoreCase = true) && it.modifier.target.equals("fire", ignoreCase = true)))
                        }
                        val nextChill = when (command.textValue?.lowercase()) {
                            "chill" -> true
                            "warm" -> false
                            else -> !currentlyChill
                        }
                        val nextMods = if (nextChill) {
                            listOf(
                                ActiveModifier("fire-shield", "Fire Shield (Chill)", Modifier(type = "damage_resistance", target = "fire", value = 1, duration = "manual_disable"), "manual_disable"),
                                ActiveModifier("fire-shield", "Fire Shield (Chill)", Modifier(type = "state", target = "fire_shield_chill", value = 1, duration = "manual_disable"), "manual_disable")
                            )
                        } else {
                            listOf(
                                ActiveModifier("fire-shield", "Fire Shield (Warm)", Modifier(type = "damage_resistance", target = "cold", value = 1, duration = "manual_disable"), "manual_disable"),
                                ActiveModifier("fire-shield", "Fire Shield (Warm)", Modifier(type = "state", target = "fire_shield_warm", value = 1, duration = "manual_disable"), "manual_disable")
                            )
                        }
                        char = char.copy(activeModifiers = (others + nextMods).toTypedArray())
                        logEvent(
                            "spell_cast",
                            "Switched Fire Shield Variant",
                            if (nextChill) "Chill Shield: Fire Resistance + 2d8 Cold melee retaliation" else "Warm Shield: Cold Resistance + 2d8 Fire melee retaliation"
                        )
                    }
                    "protection-from-energy" -> {
                        val cycle = listOf("fire", "cold", "lightning", "acid", "thunder")
                        val currElem = currentMods.find {
                            it.sourceId.equals("protection-from-energy", ignoreCase = true) &&
                                it.modifier.type.equals("damage_resistance", ignoreCase = true)
                        }?.modifier?.target?.lowercase()
                        val requested = command.textValue?.lowercase()?.takeIf { it in cycle }
                        val nextElem = requested ?: cycle[((cycle.indexOf(currElem) + 1) % cycle.size)]
                        val elemLabel = nextElem.replaceFirstChar { it.uppercase() }
                        val nextMod = ActiveModifier(
                            "protection-from-energy",
                            "Protection from Energy ($elemLabel)",
                            Modifier(type = "damage_resistance", target = nextElem, value = 1, duration = "concentration"),
                            "concentration"
                        )
                        char = char.copy(activeModifiers = (others + nextMod).toTypedArray())
                        logEvent("spell_cast", "Switched Protection from Energy", "Resistance changed to $elemLabel damage")
                    }
                    "dragons-breath" -> {
                        val cycle = listOf("fire", "cold", "lightning", "acid", "poison")
                        val currElem = currentMods.find {
                            it.sourceId.equals("dragons-breath", ignoreCase = true) ||
                                it.modifier.target.equals("dragons_breath_element", ignoreCase = true)
                        }?.modifier?.valueString?.lowercase()
                        val requested = command.textValue?.lowercase()?.takeIf { it in cycle }
                        val nextElem = requested ?: cycle[((cycle.indexOf(currElem) + 1) % cycle.size)]
                        val elemLabel = nextElem.replaceFirstChar { it.uppercase() }
                        val nextMod = ActiveModifier(
                            "dragons-breath",
                            "Dragon's Breath ($elemLabel)",
                            Modifier(type = "state", target = "dragons_breath_element", valueString = nextElem, duration = "concentration"),
                            "concentration"
                        )
                        char = char.copy(activeModifiers = (others + nextMod).toTypedArray())
                        logEvent("spell_cast", "Switched Dragon's Breath Element", "Breath damage changed to $elemLabel (15-ft. Cone, DEX Save)")
                    }
                    "enlargereduce" -> {
                        val currentlyReduce = currentMods.any {
                            it.sourceId.equals("enlargereduce", ignoreCase = true) &&
                                it.modifier.target.equals("reduce_str_disadv", ignoreCase = true)
                        }
                        val nextReduce = when (command.textValue?.lowercase()) {
                            "reduce" -> true
                            "enlarge" -> false
                            else -> !currentlyReduce
                        }
                        val nextMod = if (nextReduce) {
                            ActiveModifier(
                                "enlargereduce",
                                "Reduce",
                                Modifier(type = "state", target = "reduce_str_disadv", value = 1, duration = "concentration"),
                                "concentration"
                            )
                        } else {
                            ActiveModifier(
                                "enlargereduce",
                                "Enlarge",
                                Modifier(type = "state", target = "enlarge_str_adv", value = 1, duration = "concentration"),
                                "concentration"
                            )
                        }
                        char = char.copy(activeModifiers = (others + nextMod).toTypedArray())
                        logEvent(
                            "spell_cast",
                            "Switched Enlarge/Reduce Variant",
                            if (nextReduce) "Reduce: Size -1, Disadvantage on STR checks & saves (-1d4 weapon damage)" else "Enlarge: Size +1, Advantage on STR checks & saves (+1d4 weapon damage)"
                        )
                    }
                    "elemental-attunement" -> {
                        val cycle = listOf("acid", "cold", "fire", "lightning", "thunder")
                        val currElem = currentMods.find {
                            it.sourceId.equals("elemental-attunement", ignoreCase = true) ||
                                it.modifier.target.equals("elemental_attunement", ignoreCase = true)
                        }?.modifier?.valueString?.lowercase()
                        val requested = command.textValue?.lowercase()?.takeIf { it in cycle }
                        val nextElem = requested ?: cycle[((cycle.indexOf(currElem) + 1) % cycle.size)]
                        val elemLabel = nextElem.replaceFirstChar { it.uppercase() }
                        val nextMod = ActiveModifier(
                            "elemental-attunement",
                            "Elemental Attunement ($elemLabel)",
                            Modifier(type = "state", target = "elemental_attunement", value = 1, valueString = nextElem, duration = "manual_disable"),
                            "manual_disable"
                        )
                        char = char.copy(activeModifiers = (others + nextMod).toTypedArray())
                        logEvent("resource", "Switched Elemental Attunement", "Unarmed Strike elemental damage changed to $elemLabel (15 ft. reach)")
                    }
                }
            }

            "ROLL_PORTENT_DICE" -> {
                val divinerCls = char.classes?.find {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("diviner", ignoreCase = true) == true)
                }
                if (divinerCls != null) {
                    val count = if (divinerCls.level >= 14) 3 else 2
                    val rolled = Array(count) { Random.nextInt(1, 21) }
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                        portentDice = rolled,
                        portentUsedDice = emptyArray()
                    )
                    char = char.copy(proficiencies = updatedProfs)
                    logEvent("roll", "Rolled Diviner Portent Dice", "Stored ${count} Portent dice: [${rolled.joinToString(", ")}]. Use them in the Roll Composer or mark them spent on ally/enemy rolls!")
                }
            }

            "SET_PORTENT_DICE" -> {
                val divinerCls = char.classes?.find {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("diviner", ignoreCase = true) == true)
                }
                if (divinerCls != null) {
                    val maxCount = if (divinerCls.level >= 14) 3 else 2
                    val parsed = (command.textValue ?: "")
                        .split(",")
                        .mapNotNull { it.trim().toIntOrNull()?.coerceIn(1, 20) }
                        .take(maxCount)
                        .toTypedArray()
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                        portentDice = parsed,
                        portentUsedDice = emptyArray()
                    )
                    char = char.copy(proficiencies = updatedProfs)
                    logEvent("roll", "Set Diviner Portent Dice", "Stored physical Portent dice: [${parsed.joinToString(", ")}].")
                }
            }

            "USE_PORTENT_DIE" -> {
                val idx = command.intValue ?: return EngineResult(char, preSheet)
                val curDice = (char.proficiencies?.portentDice ?: emptyArray()).toMutableList()
                if (idx in curDice.indices) {
                    val spentVal = curDice.removeAt(idx)
                    val curUsed = (char.proficiencies?.portentUsedDice ?: emptyArray()).toMutableList()
                    curUsed.add(spentVal)
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                        portentDice = curDice.toTypedArray(),
                        portentUsedDice = curUsed.toTypedArray()
                    )
                    char = char.copy(proficiencies = updatedProfs)
                    val note = command.textValue?.takeIf { it.isNotBlank() } ?: "Replaced a d20 roll at the table"
                    logEvent("resource", "Used Portent Die [$spentVal]", "$note (${curDice.size} Portent ${if (curDice.size == 1) "die" else "dice"} remaining)")
                }
            }

            "RESTORE_PORTENT_DIE" -> {
                val idx = command.intValue ?: return EngineResult(char, preSheet)
                val curUsed = (char.proficiencies?.portentUsedDice ?: emptyArray()).toMutableList()
                if (idx in curUsed.indices) {
                    val restoredVal = curUsed.removeAt(idx)
                    val curDice = (char.proficiencies?.portentDice ?: emptyArray()).toMutableList()
                    curDice.add(restoredVal)
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                        portentDice = curDice.toTypedArray(),
                        portentUsedDice = curUsed.toTypedArray()
                    )
                    char = char.copy(proficiencies = updatedProfs)
                    logEvent("resource", "Restored Portent Die [$restoredVal]", "Moved Portent die [$restoredVal] back to available pool")
                }
            }

            "TOGGLE_CONDITION" -> {
                val condId = command.targetId ?: return EngineResult(char, preSheet)
                val current = (char.conditions?.toList() ?: emptyList())
                val exists = current.any { it.conditionId.equals(condId, ignoreCase = true) }
                val ruleCond = catalog.conditions.find { it.id.equals(condId, ignoreCase = true) }

                // Connected Resource Rule: Characters with a tracked Rage resource must spend a Rage charge via USE_RESOURCE("rage") to enter Rage
                // (Turning Raging OFF manually remains allowed!)
                if (!exists && condId.equals("raging", ignoreCase = true) &&
                    preSheet.trackedResources.any { it.resource.id.equals("rage", ignoreCase = true) }
                ) {
                    logEvent("condition", "Use Rage Resource to Enter Rage", "Use the Rage resource to enter Rage (cannot toggle ON without spending a use).")
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }

                // 2024 PHB: Cannot Rage while wearing Heavy Armor
                if (!exists && condId.equals("raging", ignoreCase = true) && hasHeavyArmorEquipped(char.inventory)) {
                    logEvent("condition", "Cannot Rage in Heavy Armor", "2024 PHB: You cannot enter Rage while wearing Heavy Armor.")
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }

                // 2024 PHB Condition Immunity Enforcement (Aura of Courage, Aura of Devotion, Mindless Rage, Nature's Ward, Beguiling Defenses, Heroism)
                if (!exists) {
                    val immunitySource = CombatRules.resolveConditionImmunities(char)[condId.lowercase()]
                    if (immunitySource != null) {
                        val condDisplayName = ruleCond?.name ?: condId.replaceFirstChar { it.uppercase() }
                        logEvent("condition", "Immune to $condDisplayName", "$immunitySource grants Immunity to the $condDisplayName condition.")
                        return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                    }
                }

                val updated = if (exists) {
                    current.filter { !it.conditionId.equals(condId, ignoreCase = true) }
                } else {
                    current + CharacterCondition(
                        id = 0,
                        characterId = char.id,
                        conditionId = condId,
                        condition = ruleCond,
                        conditionName = ruleCond?.name ?: condId
                    )
                }.toMutableList()

                // Sync Raging Condition with Rage Active Modifiers
                val activeMods = (char.activeModifiers?.toList() ?: emptyList()).toMutableList()
                if (condId.equals("raging", ignoreCase = true)) {
                    if (exists) {
                        activeMods.removeAll { it.sourceId.equals("rage", ignoreCase = true) }
                    } else if (activeMods.none { it.sourceId.equals("rage", ignoreCase = true) }) {
                        val formulaCtx = FormulaEvaluator.buildContext(char)
                        val rageDmg = FormulaEvaluator.evaluate("rage_damage", formulaCtx) ?: 2
                        activeMods.add(
                            ActiveModifier(
                                sourceId = "rage",
                                sourceName = "Rage",
                                modifier = Modifier(type = "bonus", target = "str_damage", value = rageDmg, condition = "raging", duration = "manual_disable"),
                                expiresOn = "manual_disable"
                            )
                        )
                    }
                }

                // Sync Exhaustion condition badge with char.exhaustion level (0 <-> 1)
                var nextExhaustion = char.exhaustion
                if (condId.equals("exhaustion", ignoreCase = true)) {
                    nextExhaustion = if (exists) 0 else max(1, char.exhaustion)
                }

                // 2024 PHB: Incapacitated (and Paralyzed/Stunned/Unconscious/Petrified) immediately breaks BOTH Concentration AND Rage!
                val breaksConcAndRage = !exists && condId.lowercase() in setOf(
                    "incapacitated", "paralyzed", "stunned", "unconscious", "petrified"
                )
                var updatedSpells = char.spells
                var updatedProfs = char.proficiencies
                if (breaksConcAndRage) {
                    updatedSpells = (char.spells ?: emptyArray()).map { it.copy(isConcentrating = false) }.toTypedArray()
                    activeMods.removeAll {
                        it.getExpiration() == ExpirationTrigger.CONCENTRATION ||
                            it.sourceId.equals("rage", ignoreCase = true)
                    }
                    updated.removeAll { it.conditionId.equals("raging", ignoreCase = true) }
                    if (updatedProfs?.concentrationSlotLevel != null) {
                        updatedProfs = updatedProfs.copy(concentrationSlotLevel = null)
                    }
                }

                char = char.copy(
                    conditions = updated.toTypedArray(),
                    activeModifiers = activeMods.toTypedArray(),
                    spells = updatedSpells,
                    proficiencies = updatedProfs,
                    exhaustion = nextExhaustion
                )
                val concNote = if (breaksConcAndRage && preSheet.concentrationSpellName != null) {
                    " • Lost Concentration on ${preSheet.concentrationSpellName}!"
                } else ""
                logEvent("condition", "${if (exists) "Removed" else "Applied"} Condition: ${ruleCond?.name ?: condId}", (ruleCond?.description ?: "") + concNote)
            }

            "SET_EXHAUSTION" -> {
                val lvl = (command.intValue ?: 0).coerceIn(0, 6)
                char = char.copy(exhaustion = lvl)
                if (lvl >= 6) {
                    // 2024 PHB: Exhaustion Level 6 = Death
                    char = dropConcentrationAndRage(char, dropConc = true, dropRage = true)
                    char = ensureCondition(char, "unconscious").copy(hpCurrent = 0, deathSaveFailure = 3)
                    logEvent("condition", "Exhaustion Level 6 — Death!", "2024 PHB: Reaching Exhaustion Level 6 kills the character (0 HP, 3/3 Death Save Failures).")
                } else {
                    logEvent("condition", "Exhaustion Level $lvl", "d20 Tests penalty: -${lvl * 2}, Speed penalty: -${lvl * 5} ft.")
                }
            }

            "TOGGLE_INSPIRATION" -> {
                char = char.copy(inspiration = !char.inspiration)
                logEvent("resource", if (char.inspiration) "Gained Heroic Inspiration" else "Spent Heroic Inspiration", "")
            }
            }
            return null
        }

        private fun dispatchSpellsInventoryAndChar(type: String, command: GameCommandPayload): EngineResult? {
            when (type) {
            "CONSUME_SPELL_SLOT" -> {
                val lvl = (command.intValue ?: 1).coerceIn(1, 9).toString()
                val slots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                slots[lvl] = (slots[lvl] ?: 0) + 1
                char = char.copy(usedSpellSlots = SpellSlotMap(slots))
            }

            "RESTORE_SPELL_SLOT" -> {
                val lvl = (command.intValue ?: 1).coerceIn(1, 9).toString()
                val slots = (char.usedSpellSlots?.slots ?: emptyMap()).toMutableMap()
                val curr = slots[lvl] ?: 0
                if (curr > 0) slots[lvl] = curr - 1
                char = char.copy(usedSpellSlots = SpellSlotMap(slots))
            }

            "CONSUME_PACT_SLOT" -> {
                char = char.copy(usedPactSlots = char.usedPactSlots + 1)
            }

            "RESTORE_PACT_SLOT" -> {
                char = char.copy(usedPactSlots = (char.usedPactSlots - 1).coerceAtLeast(0))
            }

            "PREPARE_SPELL" -> {
                val spellId = command.targetId ?: return EngineResult(char, preSheet)
                val prep = command.boolValue ?: true
                val current = (char.spells?.toList() ?: emptyList()).toMutableList()
                val idx = current.indexOfFirst { it.spellId == spellId }
                val ruleSpell = catalog.spells.find { it.id == spellId } ?: current.getOrNull(idx)?.spell
                val spellLvl = ruleSpell?.level ?: current.getOrNull(idx)?.spellLevel ?: 1

                // Enforce Total Prepared Spells limit across all levels 1-9 combined (not per level!)
                if (prep && spellLvl > 0 && preSheet.maxPreparedSpells > 0 && preSheet.preparedSpellsCount >= preSheet.maxPreparedSpells) {
                    val alreadyPrep = idx >= 0 && current[idx].prepared
                    if (!alreadyPrep) {
                        logEvent(
                            "spell_cast",
                            "Preparation Limit Reached (${preSheet.maxPreparedSpells}/${preSheet.maxPreparedSpells})",
                            "Unprepare one of your currently prepared leveled spells before preparing ${ruleSpell?.name ?: spellId}."
                        )
                        return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                    }
                }

                if (idx >= 0) {
                    if (!current[idx].alwaysPrepared && !current[idx].source.endsWith("_fixed") && !current[idx].source.startsWith("choice:")) {
                        current[idx] = current[idx].copy(prepared = prep)
                    }
                } else if (ruleSpell != null) {
                    current.add(
                        CharacterSpell(
                            characterId = char.id,
                            spellId = spellId,
                            prepared = prep,
                            isRitual = ruleSpell.isRitual,
                            source = "class",
                            alwaysPrepared = false,
                            spell = ruleSpell,
                            spellName = ruleSpell.name,
                            spellLevel = ruleSpell.level
                        )
                    )
                }
                char = char.copy(spells = current.toTypedArray())
            }

            "LEARN_SPELL" -> {
                // Adding a spell to Spellbook / Known list != Preparing it!
                // Cantrips (level 0) are active when learned (respecting maxCantrips); leveled spells (level > 0) are added with prepared = false.
                val spellId = command.targetId ?: return EngineResult(char, preSheet)
                val source = command.textValue ?: "class"
                val current = (char.spells?.toList() ?: emptyList()).toMutableList()
                if (current.none { it.spellId == spellId }) {
                    val ruleSpell = catalog.spells.find { it.id == spellId }
                    val lvl = ruleSpell?.level ?: 0
                    if (lvl == 0 && preSheet.maxCantrips > 0 && preSheet.knownCantripsCount >= preSheet.maxCantrips && !source.startsWith("choice:")) {
                        logEvent(
                            "spell_cast",
                            "Cantrip Limit Reached (${preSheet.maxCantrips}/${preSheet.maxCantrips})",
                            "Forget an existing class cantrip before learning ${ruleSpell?.name ?: spellId}."
                        )
                        return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                    }
                    current.add(
                        CharacterSpell(
                            characterId = char.id,
                            spellId = spellId,
                            prepared = (lvl == 0), // Leveled spells start Unprepared when added!
                            isRitual = ruleSpell?.isRitual ?: false,
                            source = source,
                            alwaysPrepared = false,
                            spell = ruleSpell,
                            spellName = ruleSpell?.name ?: spellId,
                            spellLevel = lvl
                        )
                    )
                    char = char.copy(spells = current.toTypedArray())
                    logEvent(
                        "spell_cast",
                        if (lvl == 0) "Learned Cantrip: ${ruleSpell?.name ?: spellId}" else "Added to Spellbook: ${ruleSpell?.name ?: spellId}",
                        if (lvl == 0) "Cantrip ready to cast" else "Added as Unprepared — click Prepare to add to today's prepared pool (${preSheet.preparedSpellsCount}/${preSheet.maxPreparedSpells})"
                    )
                }
            }

            "SELECT_GRANTED_SPELL" -> {
                // Player-Choice Grant Slot (e.g. Magic Initiate, High Elf, Fey/Shadow Touched, Ritual Caster, Wizard Memorize Spell)
                val slotId = command.targetId ?: return EngineResult(char, preSheet)
                val newSpellId = command.secondaryId ?: command.textValue
                val choiceSource = "choice:$slotId"
                val isWizardSpellbookSlot = slotId.startsWith("class:wizard:")
                val current = (char.spells?.toList() ?: emptyList()).mapNotNull { sp ->
                    if (sp.source != choiceSource) {
                        sp
                    } else if (isWizardSpellbookSlot && sp.spellId != newSpellId) {
                        // Swapping Wizard Memorize Spell / Spell Mastery returns the old spell to the Spellbook instead of deleting it!
                        sp.copy(source = "class", alwaysPrepared = false, prepared = false)
                    } else {
                        null
                    }
                }.toMutableList()
                if (!newSpellId.isNullOrBlank()) {
                    val ruleSpell = catalog.spells.find { it.id == newSpellId }
                    if (ruleSpell != null) {
                        // If the character already had that spell as a normal class spell, upgrade/replace it with the granted choice slot
                        current.removeAll { it.spellId == newSpellId && !it.source.endsWith("_fixed") }
                        current.add(
                            CharacterSpell(
                                characterId = char.id,
                                spellId = ruleSpell.id,
                                prepared = true,
                                isRitual = ruleSpell.isRitual,
                                isConcentrating = false,
                                source = choiceSource,
                                alwaysPrepared = true,
                                spell = ruleSpell,
                                spellName = ruleSpell.name,
                                spellLevel = ruleSpell.level
                            )
                        )
                        logEvent("spell_cast", "Selected Granted Spell: ${ruleSpell.name}", "Bound to $slotId (Always Prepared)")
                    }
                }
                char = char.copy(spells = current.toTypedArray())
            }

            "FORGET_SPELL" -> {
                // Only fixed subclass/species grants ("subclass_fixed", "species_fixed") are truly locked!
                // Player-choice grants ("choice:...") and class/spellbook spells can be removed/changed.
                val spellId = command.targetId ?: return EngineResult(char, preSheet)
                val current = (char.spells ?: emptyArray()).filter {
                    it.spellId != spellId || it.source.endsWith("_fixed")
                }.toTypedArray()
                char = char.copy(spells = current)
            }

            "TOGGLE_RITUAL" -> {
                val spellId = command.targetId ?: return EngineResult(char, preSheet)
                val isRit = command.boolValue ?: false
                val current = (char.spells ?: emptyArray()).map {
                    if (it.spellId == spellId) it.copy(isRitual = isRit) else it
                }.toTypedArray()
                char = char.copy(spells = current)
            }

            "SET_CONCENTRATION" -> {
                val spellId = command.targetId // null clears concentration
                val current = (char.spells ?: emptyArray()).map {
                    if (spellId != null && it.spellId == spellId) {
                        it.copy(isConcentrating = !it.isConcentrating)
                    } else {
                        it.copy(isConcentrating = false)
                    }
                }.toTypedArray()
                val activeConcSpell = current.find { it.isConcentrating }
                val activeConcSpellId = activeConcSpell?.spellId
                val cleanedActive = (char.activeModifiers ?: emptyArray()).filterNot {
                    it.getExpiration() == ExpirationTrigger.CONCENTRATION && it.sourceId != activeConcSpellId
                }.toTypedArray()
                val nextConcSlotLvl = if (activeConcSpell != null) {
                    val baseLvl = activeConcSpell.spell?.level
                        ?: catalog.spells.find { it.id == activeConcSpell.spellId }?.level
                        ?: activeConcSpell.spellLevel
                        ?: 1
                    (command.intValue ?: baseLvl).coerceAtLeast(baseLvl)
                } else null
                val updatedProfs = if (nextConcSlotLvl != null || char.proficiencies?.concentrationSlotLevel != null) {
                    (char.proficiencies ?: CharacterProficiencies()).copy(concentrationSlotLevel = nextConcSlotLvl)
                } else char.proficiencies
                char = char.copy(spells = current, activeModifiers = cleanedActive, proficiencies = updatedProfs)
            }

            "ADD_ITEM" -> {
                val itemId = command.targetId ?: return EngineResult(char, preSheet)
                val qty = (command.amount ?: command.intValue ?: 1).coerceAtLeast(1)
                val ruleItem = catalog.items.find { it.id == itemId }
                val explicitIdentified = command.boolValue
                val resolvedIdentified = explicitIdentified ?: !(ruleItem?.isMagical ?: false)
                val current = (char.inventory?.toList() ?: emptyList()).toMutableList()
                val existingIdx = current.indexOfFirst { it.itemId == itemId && !it.equipped && it.isIdentified == resolvedIdentified }
                if (existingIdx >= 0 && ruleItem?.isMagical != true && (ruleItem?.usesMax == null || ruleItem.usesMax <= 0)) {
                    val ex = current[existingIdx]
                    current[existingIdx] = ex.copy(quantity = ex.quantity + qty)
                } else {
                    val nextTempId = (current.maxOfOrNull { it.id } ?: 0) + 1
                    current.add(
                        CharacterInventoryItem(
                            id = nextTempId,
                            characterId = char.id,
                            itemId = itemId,
                            quantity = qty,
                            equipped = false,
                            isIdentified = resolvedIdentified,
                            isAttuned = false,
                            currentUses = ruleItem?.uses ?: ruleItem?.usesMax,
                            item = ruleItem,
                            itemName = ruleItem?.name ?: itemId,
                            itemCategory = ruleItem?.category ?: "misc"
                        )
                    )
                }
                char = char.copy(inventory = current.toTypedArray())
                val displayName = if (!resolvedIdentified && ruleItem?.isMagical == true) "${ruleItem.name} (Unidentified)" else (ruleItem?.trueName ?: ruleItem?.name ?: itemId)
                logEvent("resource", "Added Item: $displayName x$qty", "")
            }

            "REMOVE_ITEM" -> {
                val invId = command.intValue ?: return EngineResult(char, preSheet)
                val current = (char.inventory ?: emptyArray()).filter { it.id != invId }.toTypedArray()
                char = char.copy(inventory = current)
            }

            "UPDATE_ITEM_STATE" -> {
                val invId = command.intValue ?: return EngineResult(char, preSheet)
                val equip = command.boolValue
                val attune = command.boolValue2
                val identify = command.boolValue3
                val qty = command.amount ?: command.intValue2

                val current = (char.inventory?.toList() ?: emptyList()).toMutableList()
                val targetIdx = current.indexOfFirst { it.id == invId }
                if (targetIdx >= 0) {
                    val target = current[targetIdx]
                    val ruleItem = target.item ?: catalog.items.find { it.id == target.itemId }

                    if (qty != null && qty <= 0) {
                        current.removeAt(targetIdx)
                    } else {
                        // Auto-unequip conflicting slots if equipping
                        if (equip == true && !ruleItem?.slot.isNullOrBlank()) {
                            val slot = ruleItem!!.slot!!
                            for (i in current.indices) {
                                if (i == targetIdx || !current[i].equipped) continue
                                val otherRule = current[i].item ?: catalog.items.find { it.id == current[i].itemId }
                                val otherSlot = otherRule?.slot
                                val conflict = (otherSlot == slot) ||
                                    (slot == "two_handed" && (otherSlot == "main_hand" || otherSlot == "off_hand")) ||
                                    ((slot == "main_hand" || slot == "off_hand") && otherSlot == "two_handed")
                                if (conflict) {
                                    current[i] = current[i].copy(equipped = false)
                                }
                            }
                        }
                        // Enforce D&D 5e Attunement Limit (Max 3 attuned items; Thief Rogue Lv 13+ Use Magic Device raises limit to 4!)
                        if (attune == true && !target.isAttuned) {
                            val isThief13Plus = char.classes?.any {
                                it.classId.equals("rogue", ignoreCase = true) && it.level >= 13 && (it.subclassId?.contains("thief", ignoreCase = true) == true)
                            } == true
                            val maxAttune = if (isThief13Plus) 4 else 3
                            val currentlyAttunedCount = current.count { it.isAttuned }
                            if (currentlyAttunedCount >= maxAttune) {
                                logEvent(
                                    "resource",
                                    "Attunement Limit Reached ($maxAttune/$maxAttune)",
                                    "Unattune an existing magic item before attuning to ${ruleItem?.name ?: target.itemId}."
                                )
                                return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                            }
                        }
                        current[targetIdx] = target.copy(
                            equipped = equip ?: target.equipped,
                            isAttuned = attune ?: target.isAttuned,
                            isIdentified = identify ?: target.isIdentified,
                            quantity = qty ?: target.quantity
                        )
                    }
                    char = char.copy(inventory = current.toTypedArray())
                    // 2024 PHB: Equipping Heavy Armor immediately ends Rage
                    if (equip == true && hasHeavyArmorEquipped(char.inventory)) {
                        char = dropConcentrationAndRage(char, dropConc = false, dropRage = true)
                    }
                }
            }

            "UPDATE_CURRENCY" -> {
                char = char.copy(
                    cp = command.cp ?: char.cp,
                    sp = command.sp ?: char.sp,
                    ep = command.ep ?: char.ep,
                    gp = command.gp ?: char.gp,
                    pp = command.pp ?: char.pp
                )
            }

            "UPDATE_SKILL" -> {
                val skill = command.targetId ?: return EngineResult(char, preSheet)
                val prof = (command.textValue ?: "proficient").lowercase()
                val skillKey = skill.lowercase().replace(" ", "_")
                val currentSkills = (char.proficiencies?.skills ?: emptyMap()).toMutableMap()
                currentSkills.keys.toList().filter {
                    it.equals(skill, ignoreCase = true) || it.lowercase().replace(" ", "_") == skillKey
                }.forEach { currentSkills.remove(it) }
                if (prof != "none") {
                    currentSkills[skill] = prof
                }
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(skills = currentSkills)
                char = char.copy(proficiencies = updatedProfs)
            }

            "TOGGLE_SAVING_THROW" -> {
                val ab = (command.targetId ?: command.secondaryId ?: return EngineResult(char, preSheet)).lowercase()
                val currentlyProficient = preSheet.savingThrows.find { it.ability.equals(ab, ignoreCase = true) }?.isProficient ?: false
                val nextProf = command.boolValue ?: !currentlyProficient
                val currentSaves = (char.proficiencies?.savingThrows ?: emptyMap()).toMutableMap()
                currentSaves.keys.toList().filter { it.equals(ab, ignoreCase = true) }.forEach { currentSaves.remove(it) }
                currentSaves[ab] = nextProf
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(savingThrows = currentSaves)
                char = char.copy(proficiencies = updatedProfs)
            }

            "ADD_PROFICIENCY" -> {
                val pType = (command.targetId ?: "tool").lowercase()
                if (pType == "saving_throw") {
                    val ab = (command.secondaryId ?: command.textValue ?: return EngineResult(char, preSheet)).lowercase()
                    val currentlyProficient = preSheet.savingThrows.find { it.ability.equals(ab, ignoreCase = true) }?.isProficient ?: false
                    val nextProf = command.boolValue ?: !currentlyProficient
                    val currentSaves = (char.proficiencies?.savingThrows ?: emptyMap()).toMutableMap()
                    currentSaves.keys.toList().filter { it.equals(ab, ignoreCase = true) }.forEach { currentSaves.remove(it) }
                    currentSaves[ab] = nextProf
                    val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(savingThrows = currentSaves)
                    char = char.copy(proficiencies = updatedProfs)
                } else {
                    val pVal = command.textValue?.trim()?.takeIf { it.isNotBlank() } ?: return EngineResult(char, preSheet)
                    val manual = char.manualProficiencies ?: ManualProficiencies()
                    fun appendDistinctIgnoreCase(existing: Array<String>, value: String): Array<String> {
                        return if (existing.any { it.equals(value, ignoreCase = true) }) existing else (existing.toList() + value).toTypedArray()
                    }
                    val updated = when (pType) {
                        "armor" -> manual.copy(armor = appendDistinctIgnoreCase(manual.armor, pVal))
                        "weapon" -> manual.copy(weapons = appendDistinctIgnoreCase(manual.weapons, pVal))
                        else -> manual.copy(tools = appendDistinctIgnoreCase(manual.tools, pVal))
                    }
                    char = char.copy(manualProficiencies = updated)
                }
            }

            "REMOVE_PROFICIENCY" -> {
                val pType = (command.targetId ?: "tool").lowercase()
                val pVal = command.textValue?.trim() ?: return EngineResult(char, preSheet)
                val manual = char.manualProficiencies ?: ManualProficiencies()
                val updated = when (pType) {
                    "armor" -> manual.copy(armor = manual.armor.filterNot { it.equals(pVal, ignoreCase = true) }.toTypedArray())
                    "weapon" -> manual.copy(weapons = manual.weapons.filterNot { it.equals(pVal, ignoreCase = true) }.toTypedArray())
                    else -> manual.copy(tools = manual.tools.filterNot { it.equals(pVal, ignoreCase = true) }.toTypedArray())
                }
                char = char.copy(manualProficiencies = updated)
            }

            "ADD_LANGUAGE" -> {
                val langId = (command.targetId ?: return EngineResult(char, preSheet)).lowercase()
                val ruleLang = catalog.languages.find { it.id == langId }
                val current = (char.languages?.toList() ?: emptyList())
                if (current.none { it.languageId == langId }) {
                    val updated = current + CharacterLanguage(
                        id = 0,
                        characterId = char.id,
                        languageId = langId,
                        languageName = ruleLang?.name ?: langId.replaceFirstChar { it.uppercase() },
                        languageScript = ruleLang?.script
                    )
                    char = char.copy(languages = updated.toTypedArray())
                }
            }

            "REMOVE_LANGUAGE" -> {
                val langId = (command.targetId ?: return EngineResult(char, preSheet)).lowercase()
                val updated = (char.languages ?: emptyArray()).filter { it.languageId != langId }.toTypedArray()
                char = char.copy(languages = updated)
            }

            "UPDATE_BIO" -> {
                char = char.copy(
                    size = command.textValue ?: char.size,
                    appearance = command.textValue2 ?: char.appearance,
                    backstory = command.textValue3 ?: char.backstory,
                    notes = command.secondaryId ?: char.notes
                )
            }

            "UPDATE_AVATAR" -> {
                val rawImg = command.textValue?.trim()?.takeIf { it.isNotBlank() }
                char = char.copy(imageUrl = rawImg)
                logEvent("bio", if (rawImg != null) "Updated Character Icon" else "Removed Character Icon", "")
            }

            "ADD_XP" -> {
                val delta = command.amount ?: 0
                val newXp = (char.xp + delta).coerceAtLeast(0)
                char = char.copy(xp = newXp)
                logEvent("level_up", "Gained $delta XP", "Total XP: $newXp")
            }

            "SET_LEVEL" -> {
                val requestedLvl = (command.intValue ?: command.amount ?: char.level).coerceIn(1, Leveling.MAX_LEVEL)
                val currentClasses = (char.classes?.toList() ?: emptyList()).toMutableList()
                if (currentClasses.isNotEmpty()) {
                    val otherLevels = currentClasses.drop(1).sumOf { it.level }
                    val primaryCap = (Leveling.MAX_LEVEL - otherLevels).coerceAtLeast(1)
                    val primaryLvl = requestedLvl.coerceIn(1, primaryCap)
                    currentClasses[0] = currentClasses[0].copy(
                        level = primaryLvl,
                        hitDiceUsed = currentClasses[0].hitDiceUsed.coerceAtMost(primaryLvl)
                    )
                }
                val syncedTotal = if (currentClasses.isNotEmpty()) currentClasses.sumOf { it.level } else requestedLvl
                char = char.copy(
                    level = syncedTotal,
                    classes = currentClasses.toTypedArray(),
                    hitDiceMax = syncedTotal,
                    hitDiceCurrent = char.hitDiceCurrent.coerceAtMost(syncedTotal)
                )
            }

            "LEVEL_UP" -> {
                val data = command.levelUpData ?: return EngineResult(char, preSheet)
                val preTotalLevel = (char.classes?.sumOf { it.level } ?: char.level)
                if (preTotalLevel >= Leveling.MAX_LEVEL) {
                    logEvent("level_up", "Maximum Level Reached (20)", "Characters cannot advance beyond Level ${Leveling.MAX_LEVEL}.")
                    return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                }
                val currentClasses = (char.classes?.toList() ?: emptyList()).toMutableList()
                val existingIdx = currentClasses.indexOfFirst { it.classId == data.classId }
                val ruleClass = catalog.classes.find { it.id == data.classId }
                val sub = data.subclassId?.let { sId -> catalog.subclasses.find { it.id == sId } }

                val newClassLevel = if (existingIdx >= 0) {
                    val ex = currentClasses[existingIdx]
                    val nextLvl = ex.level + 1
                    currentClasses[existingIdx] = ex.copy(
                        level = nextLvl,
                        subclassId = data.subclassId ?: ex.subclassId,
                        subclassName = sub?.name ?: ex.subclassName
                    )
                    nextLvl
                } else {
                    currentClasses.add(
                        CharacterClass(
                            characterId = char.id,
                            classId = data.classId,
                            subclassId = data.subclassId,
                            level = 1,
                            className = ruleClass?.name ?: data.classId,
                            subclassName = sub?.name,
                            hitDie = ruleClass?.hitDie ?: 8
                        )
                    )
                    1
                }

                val newTotalLevel = currentClasses.sumOf { it.level }
                val ruleFeat = data.featId?.takeIf { it.isNotBlank() }?.let { fId ->
                    catalog.feats.find { it.id == fId }
                }
                // 2024 PHB: Epic Boons can increase ability scores up to 30; General Feats & ASIs cap at 20
                val abilityCap = if (ruleFeat?.category.equals("epic_boon", ignoreCase = true) ||
                    data.featId?.startsWith("boon-", ignoreCase = true) == true
                ) 30 else 20

                val asi = data.asi
                val newStr = (char.str + (asi?.str ?: 0)).coerceAtMost(max(char.str, abilityCap))
                val newDex = (char.dex + (asi?.dex ?: 0)).coerceAtMost(max(char.dex, abilityCap))
                val newCon = (char.con + (asi?.con ?: 0)).coerceAtMost(max(char.con, abilityCap))
                val newInt = (char.int + (asi?.int ?: 0)).coerceAtMost(max(char.int, abilityCap))
                val newWis = (char.wis + (asi?.wis ?: 0)).coerceAtMost(max(char.wis, abilityCap))
                val newCha = (char.cha + (asi?.cha ?: 0)).coerceAtMost(max(char.cha, abilityCap))

                val currentFeats = (char.feats?.toList() ?: emptyList()).toMutableList()
                if (ruleFeat != null && (ruleFeat.repeatable || currentFeats.none { it.id == ruleFeat.id })) {
                    currentFeats.add(
                        CharacterFeat(
                            id = ruleFeat.id,
                            name = ruleFeat.name,
                            description = ruleFeat.description,
                            modifiers = ruleFeat.modifiers
                        )
                    )
                }

                // Persist per-level raw Hit Die roll using POST-ASI CON mod so custom rolled HP survives deterministic Max HP recomputation
                val hd = ruleClass?.hitDie ?: 8
                val newConMod = floor((newCon - 10) / 2.0).toInt()
                val rawRolledDie = if (data.hpMode.equals("manual", ignoreCase = true)) {
                    (data.hpIncrease - newConMod).coerceIn(1, hd)
                } else {
                    if (newTotalLevel == 1) hd else (hd / 2) + 1
                }
                val updatedHpRolls = (char.hpRolls.filterNot {
                    it.classId.equals(data.classId, ignoreCase = true) && it.level == newClassLevel
                } + HpRollEntry(classId = data.classId, level = newClassLevel, rolled = rawRolledDie)).toTypedArray()

                val draftLeveled = char.copy(
                    level = newTotalLevel,
                    classes = currentClasses.toTypedArray(),
                    str = newStr,
                    dex = newDex,
                    con = newCon,
                    int = newInt,
                    wis = newWis,
                    cha = newCha,
                    hpRolls = updatedHpRolls,
                    hitDiceMax = newTotalLevel,
                    hitDiceCurrent = (char.hitDiceCurrent + 1).coerceAtMost(newTotalLevel),
                    feats = currentFeats.toTypedArray()
                )
                // Recompute deterministic post-level Max HP so retroactive CON ASI / Tough / Boon of Fortitude HP increases also raise hpCurrent!
                val postMaxHp = GameEngine.resolve(draftLeveled, catalog).character.hpMax
                val actualHpIncrease = max(1, postMaxHp - preSheet.character.hpMax)

                char = draftLeveled.copy(
                    hpMax = postMaxHp,
                    hpCurrent = (char.hpCurrent + actualHpIncrease).coerceAtMost(postMaxHp)
                )
                logEvent("level_up", "Leveled Up to Level $newTotalLevel!", "Advanced in ${ruleClass?.name ?: data.classId} (+$actualHpIncrease HP)")
            }

            "SELECT_FEATURE_CHOICE" -> {
                val slotId = command.targetId ?: return EngineResult(char, preSheet)
                val optId = command.secondaryId ?: command.textValue ?: return EngineResult(char, preSheet)
                val currentChoices = (char.proficiencies?.featureChoices ?: emptyMap()).toMutableMap()
                currentChoices[slotId] = optId
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(featureChoices = currentChoices)
                char = char.copy(proficiencies = updatedProfs)
                val matchedSlot = preSheet.featureChoiceSlots.find { it.slotId == slotId }
                val matchedOpt = matchedSlot?.options?.find { it.id == optId }
                logEvent(
                    "level_up",
                    "Selected ${matchedSlot?.category ?: "Feature Choice"}: ${matchedOpt?.name ?: optId}",
                    matchedOpt?.effectSummary ?: ""
                )
            }

            "TOGGLE_WEAPON_MASTERY" -> {
                val weaponId = command.targetId ?: return EngineResult(char, preSheet)
                val limit = preSheet.weaponMasteryLimit
                if (limit <= 0) return EngineResult(char, preSheet)
                val currentMastered = preSheet.masteredWeaponIds.toMutableList()
                if (currentMastered.contains(weaponId)) {
                    currentMastered.remove(weaponId)
                } else {
                    val matchedInv = preSheet.inventoryItems.find { it.item.id == weaponId }
                    if (matchedInv != null && !matchedInv.isProficient) {
                        logEvent(
                            "resource",
                            "Weapon Mastery Requires Proficiency",
                            "You must be proficient with ${matchedInv.item.name} to use its ${matchedInv.item.weaponMastery ?: "Weapon"} Mastery."
                        )
                        return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                    }
                    if (currentMastered.size >= limit) {
                        currentMastered.removeAt(0)
                    }
                    currentMastered.add(weaponId)
                }
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                    masteredWeaponIds = currentMastered.toTypedArray()
                )
                char = char.copy(proficiencies = updatedProfs)
                val ruleWeapon = catalog.items.find { it.id == weaponId }
                logEvent(
                    "resource",
                    "Updated Weapon Mastery Loadout (${currentMastered.size}/$limit)",
                    "Active Masteries: ${currentMastered.joinToString(", ") { id -> catalog.items.find { it.id == id }?.let { "${it.name} (${it.weaponMastery})" } ?: id }}"
                )
            }

            "SET_COMPANION_FORM" -> {
                val formId = command.targetId?.takeIf { it.isNotBlank() }
                val nextVariant = command.textValue?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
                    ?: char.proficiencies?.companionVariant
                val nextUpcast = command.intValue?.coerceIn(2, 9)
                    ?: char.proficiencies?.companionUpcastLevel

                // Recompute available forms with requested variant/upcast so HP & stats reflect it immediately
                val previewProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                    companionVariant = if (formId != null) nextVariant else null,
                    companionUpcastLevel = if (formId != null) nextUpcast else null
                )
                val previewSheet = if (command.textValue != null || command.intValue != null) {
                    GameEngine.resolve(char.copy(proficiencies = previewProfs), catalog)
                } else {
                    preSheet
                }

                val matchedForm = formId?.let { id -> previewSheet.availableCompanions.find { it.id == id } }
                val wasAlreadyThisForm = preSheet.activeCompanion?.id == matchedForm?.id
                val preservedCustomName = if (matchedForm != null && !matchedForm.isWildShape && wasAlreadyThisForm) {
                    char.proficiencies?.companionCustomName
                } else if (matchedForm != null && !matchedForm.isWildShape) {
                    char.proficiencies?.companionCustomName
                } else {
                    null
                }

                val updatedProfs = previewProfs.copy(
                    activeCompanionId = matchedForm?.id,
                    companionHpCurrent = if (matchedForm != null) {
                        if (wasAlreadyThisForm) {
                            preSheet.companionHpCurrent.coerceIn(0, matchedForm.maxHp)
                        } else {
                            matchedForm.maxHp
                        }
                    } else null,
                    companionCustomName = preservedCustomName
                )

                val isWildShape = matchedForm?.isWildShape == true
                val isStarryForm = matchedForm?.id?.startsWith("starry-") == true
                val newTempHp = if (isWildShape && !wasAlreadyThisForm) {
                    max(char.tempHp, matchedForm!!.tempHpGrant)
                } else {
                    char.tempHp
                }

                // Optionally spend 1 Wild Shape charge when entering a new Wild Shape OR Starry Form (default true)
                // 2024 PHB Circle of Stars Lv 10+ Twinkling Constellations: Switching between Starry Form constellations is FREE!
                var updatedResources = char.resources
                var spentChargeNote = ""
                val wasStarryForm = preSheet.activeCompanion?.id?.startsWith("starry-", ignoreCase = true) == true
                val isStarsDruid10Plus = char.classes?.any {
                    it.classId.equals("druid", ignoreCase = true) && it.level >= 10 &&
                        (it.subclassId?.contains("stars", ignoreCase = true) == true)
                } == true
                val isFreeConstellationSwitch = isStarryForm && wasStarryForm && !wasAlreadyThisForm && isStarsDruid10Plus
                val shouldSpendCharge = (isWildShape || isStarryForm) && !wasAlreadyThisForm && !isFreeConstellationSwitch && (command.boolValue != false)
                if (isFreeConstellationSwitch) {
                    spentChargeNote = " • Twinkling Constellations (Lv 10+): Free constellation switch!"
                } else if (shouldSpendCharge) {
                    val wsTracked = preSheet.trackedResources.find {
                        it.resource.id.equals("wild-shape", ignoreCase = true) ||
                            it.resource.name.contains("wild shape", ignoreCase = true)
                    }
                    if (wsTracked != null && wsTracked.used < wsTracked.max) {
                        val resList = (char.resources?.toList() ?: emptyList()).toMutableList()
                        val rIdx = resList.indexOfFirst { it.resourceId == wsTracked.resource.id }
                        if (rIdx >= 0) {
                            resList[rIdx] = resList[rIdx].copy(usedUses = resList[rIdx].usedUses + 1)
                        } else {
                            resList.add(CharacterResource(characterId = char.id, resourceId = wsTracked.resource.id, usedUses = 1))
                        }
                        updatedResources = resList.toTypedArray()
                        spentChargeNote = " • Spent 1 Wild Shape (${wsTracked.max - wsTracked.used - 1}/${wsTracked.max} left)"
                    }
                }

                char = char.copy(
                    proficiencies = updatedProfs,
                    tempHp = newTempHp,
                    resources = updatedResources
                )
                if (matchedForm != null) {
                    if (isWildShape) {
                        logEvent(
                            "resource",
                            "Transformed into ${matchedForm.name}",
                            "+${matchedForm.tempHpGrant} Temp HP • AC ${matchedForm.armorClass} • Speed ${matchedForm.speed} • Size ${matchedForm.sizeCategory}$spentChargeNote"
                        )
                    } else {
                        logEvent(
                            "resource",
                            "Summoned ${matchedForm.category}: ${matchedForm.customName ?: matchedForm.name}",
                            "HP ${matchedForm.maxHp} • AC ${matchedForm.armorClass} • ${matchedForm.attackName} (+${matchedForm.attackBonus}, ${matchedForm.damageDice}+${matchedForm.damageBonus})$spentChargeNote"
                        )
                    }
                } else {
                    val prev = preSheet.activeCompanion
                    logEvent(
                        "resource",
                        if (prev?.isWildShape == true) "Reverted from ${prev.name} to Humanoid Form" else "Dismissed Companion",
                        ""
                    )
                }
            }

            "RENAME_COMPANION" -> {
                val activeComp = preSheet.activeCompanion ?: return EngineResult(char, preSheet)
                val cleanName = command.textValue?.trim()?.take(40)?.takeIf { it.isNotBlank() }
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                    companionCustomName = cleanName
                )
                char = char.copy(proficiencies = updatedProfs)
                logEvent(
                    "resource",
                    if (cleanName != null) "Named Companion \"$cleanName\"" else "Cleared Companion Custom Name",
                    activeComp.name
                )
            }

            "UPDATE_COMPANION_HP" -> {
                val activeComp = preSheet.activeCompanion ?: return EngineResult(char, preSheet)
                val delta = command.amount ?: command.intValue ?: 0
                val nextHp = (preSheet.companionHpCurrent + delta).coerceIn(0, activeComp.maxHp)
                val updatedProfs = (char.proficiencies ?: CharacterProficiencies()).copy(
                    companionHpCurrent = nextHp
                )
                char = char.copy(proficiencies = updatedProfs)
                logEvent(
                    if (delta >= 0) "heal" else "damage",
                    "${activeComp.name}: ${if (delta >= 0) "+$delta HP" else "$delta HP"}",
                    "Companion HP: $nextHp / ${activeComp.maxHp}${if (nextHp == 0) " (Form Dropped to 0 HP!)" else ""}"
                )
            }

            "USE_CONSUMABLE_ITEM" -> {
                val invId = command.intValue ?: return EngineResult(char, preSheet)
                val currentInv = (char.inventory?.toList() ?: emptyList()).toMutableList()
                val idx = currentInv.indexOfFirst { it.id == invId }
                if (idx >= 0) {
                    val entry = currentInv[idx]
                    val ruleItem = entry.item ?: catalog.items.find { it.id == entry.itemId }
                    val itemName = if (!entry.isIdentified && ruleItem?.isMagical == true) {
                        ruleItem.name
                    } else {
                        ruleItem?.trueName ?: ruleItem?.name ?: entry.itemName ?: entry.itemId
                    }
                    val maxCharges = ruleItem?.usesMax
                    val isChargedGear = maxCharges != null && maxCharges > 0
                    val currentCharges = entry.currentUses ?: ruleItem?.uses ?: maxCharges ?: 0

                    if (isChargedGear && currentCharges <= 0) {
                        logEvent("resource", "$itemName has 0 charges left", "Rest or wait until recharge to restore charges.")
                        return EngineResult(char, preSheet, emittedEvents.toTypedArray())
                    }

                    val structuredEffects = ruleItem?.mechanics?.onUseEffects ?: emptyArray()
                    val summaryParts = mutableListOf<String>()

                    if (structuredEffects.isNotEmpty()) {
                        structuredEffects.forEach { eff ->
                            when (eff.kind.lowercase()) {
                                "heal" -> {
                                    val expr = eff.dice?.takeIf { it.isNotBlank() }
                                    val bfBonusItem = if (char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true) {
                                        max(1, preSheet.abilityScores.find { it.ability == "con" }?.modifier ?: 0)
                                    } else 0
                                    val healed = if (expr != null) {
                                        val out = RollResolver.executeRoll(
                                            preSheet,
                                            RollRequest(rollType = "custom_dice", targetId = expr, diceMode = "SIMULATED")
                                        )
                                        val tot = max(1, out.totalDamage + (eff.flatAmount ?: 0)) + bfBonusItem
                                        rollOutcome = out.copy(title = "Used $itemName", totalHealing = tot)
                                        tot
                                    } else {
                                        max(1, eff.flatAmount ?: 5) + bfBonusItem
                                    }
                                    val prevHp = char.hpCurrent
                                    val newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                                    char = clearUnconsciousIfRevived(char, prevHp, newHp)
                                    summaryParts.add("Restored +$healed HP ($newHp/${char.hpMax})")
                                }
                                "temp_hp" -> {
                                    val expr = eff.dice?.takeIf { it.isNotBlank() }
                                    val granted = if (expr != null) {
                                        val out = RollResolver.executeRoll(
                                            preSheet,
                                            RollRequest(rollType = "custom_dice", targetId = expr, diceMode = "SIMULATED")
                                        )
                                        rollOutcome = out.copy(title = "Used $itemName")
                                        max(1, out.totalDamage + (eff.flatAmount ?: 0))
                                    } else {
                                        max(1, eff.flatAmount ?: 5)
                                    }
                                    val nextTemp = max(char.tempHp, granted)
                                    char = char.copy(tempHp = nextTemp)
                                    summaryParts.add("Gained $granted Temp HP (now $nextTemp)")
                                }
                                "apply_modifier" -> {
                                    val mod = eff.modifier
                                    if (mod != null) {
                                        val exp = eff.duration ?: mod.duration ?: "short_rest"
                                        val nextActive = (char.activeModifiers?.toList() ?: emptyList()) + ActiveModifier(
                                            sourceId = "item-${ruleItem?.id ?: entry.itemId}",
                                            sourceName = itemName,
                                            modifier = mod,
                                            expiresOn = exp
                                        )
                                        char = char.copy(activeModifiers = nextActive.toTypedArray())
                                        summaryParts.add(eff.summary ?: "Active buff: ${mod.type} ${mod.target} ${mod.value ?: mod.valueString ?: ""}")
                                    }
                                }
                                "remove_condition" -> {
                                    val condName = eff.conditionName?.trim()
                                    if (!condName.isNullOrBlank()) {
                                        val nextConds = (char.conditions ?: emptyArray()).filterNot {
                                            it.conditionId.equals(condName, ignoreCase = true) ||
                                                it.conditionName?.equals(condName, ignoreCase = true) == true
                                        }.toTypedArray()
                                        char = char.copy(conditions = nextConds)
                                        summaryParts.add("Cleared $condName")
                                    }
                                }
                                "damage_action" -> {
                                    val expr = eff.dice?.takeIf { it.isNotBlank() } ?: "1d6"
                                    val out = RollResolver.executeRoll(
                                        preSheet,
                                        RollRequest(rollType = "custom_dice", targetId = expr, diceMode = "SIMULATED")
                                    )
                                    val dmg = max(1, out.totalDamage + (eff.flatAmount ?: 0))
                                    val saveNote = if (!eff.saveAbility.isNullOrBlank() && eff.saveDc != null) {
                                        " (${eff.saveAbility} DC ${eff.saveDc})"
                                    } else ""
                                    rollOutcome = out.copy(
                                        title = "Activated $itemName",
                                        totalDamage = dmg,
                                        summary = "$itemName dealt $dmg ${eff.damageType ?: "damage"}$saveNote (${out.detailedFormula})"
                                    )
                                    summaryParts.add("$dmg ${eff.damageType ?: "damage"}$saveNote")
                                }
                                else -> {
                                    summaryParts.add(eff.summary ?: ruleItem?.description ?: "Activated")
                                }
                            }
                        }
                        logEvent("resource", "Activated $itemName", summaryParts.joinToString(" • "))
                    } else {
                        val idLower = entry.itemId.lowercase()
                        val nameLower = itemName.lowercase()
                        val descLower = (ruleItem?.description ?: "").lowercase()

                        // Detect Healing Potion formula (5e 2024: Healing 2d4+2, Greater 4d4+4, Superior 8d4+8, Supreme 10d4+20)
                        val healFormula: Pair<String, Int>? = when {
                            idLower.contains("supreme") || nameLower.contains("supreme") -> "10d4" to 20
                            idLower.contains("superior") || nameLower.contains("superior") -> "8d4" to 8
                            idLower.contains("greater") || nameLower.contains("greater") -> "4d4" to 4
                            idLower.contains("healing") || nameLower.contains("healing") || descLower.contains("regain") || descLower.contains("restore") -> {
                                val m = Regex("""(\d+d\d+)\s*(?:\+\s*(\d+))?""").find(descLower)
                                if (m != null) {
                                    m.groupValues[1] to (m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0)
                                } else "2d4" to 2
                            }
                            else -> null
                        }

                        if (healFormula != null) {
                            val (diceStr, flat) = healFormula
                            val outcome = RollResolver.executeRoll(
                                preSheet,
                                RollRequest(
                                    rollType = "custom_dice",
                                    targetId = if (flat > 0) "$diceStr+$flat" else diceStr,
                                    diceMode = "SIMULATED"
                                )
                            )
                            val bfBonusPot = if (char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true) {
                                max(1, preSheet.abilityScores.find { it.ability == "con" }?.modifier ?: 0)
                            } else 0
                            val healed = max(1, outcome.totalDamage) + bfBonusPot
                            val prevHp = char.hpCurrent
                            val newHp = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                            char = clearUnconsciousIfRevived(char, prevHp, newHp)
                            rollOutcome = outcome.copy(
                                title = "Used $itemName",
                                totalHealing = healed,
                                summary = "Used $itemName → Restored +$healed HP (${outcome.detailedFormula}) • HP: $newHp/${char.hpMax}"
                            )
                            logEvent("heal", "Used $itemName (+$healed HP)", "Rolled ${outcome.detailedFormula} • HP restored to $newHp/${char.hpMax}")
                        } else {
                            logEvent("resource", "Used $itemName", ruleItem?.trueEffect ?: ruleItem?.description ?: "")
                        }
                    }

                    // Charged items decrement charges (staying in inventory if rechargeable!); single-use consumables decrement quantity
                    val rechargeRule = ruleItem?.mechanics?.rechargeRule?.lowercase()
                    if (isChargedGear) {
                        val remaining = (currentCharges - 1).coerceAtLeast(0)
                        if (remaining == 0 && rechargeRule == "none") {
                            if (entry.quantity > 1) {
                                currentInv[idx] = entry.copy(quantity = entry.quantity - 1, currentUses = maxCharges)
                            } else {
                                currentInv.removeAt(idx)
                            }
                        } else {
                            currentInv[idx] = entry.copy(currentUses = remaining)
                        }
                    } else {
                        if (entry.quantity > 1) {
                            currentInv[idx] = entry.copy(quantity = entry.quantity - 1)
                        } else {
                            currentInv.removeAt(idx)
                        }
                    }
                    char = char.copy(inventory = currentInv.toTypedArray())
                }
            }
            }
            return null
        }
    }
}
