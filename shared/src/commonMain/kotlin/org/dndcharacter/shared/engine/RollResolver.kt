@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.dndcharacter.shared.engine

import kotlin.js.JsExport
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import org.dndcharacter.shared.model.*

/**
 * Deterministic & Physical/Simulated Dice Resolver for D&D 5e (2024).
 * Supports multi-skill/rider stacking, critical hit dice doubling,
 * advantage/disadvantage, upcast scaling, cantrip scaling, physical dice input,
 * and the full Causal Trigger Matrix (Feats, Class Features, Species Traits, 2024 Weapon Masteries).
 */
@JsExport
object RollResolver {

    data class DiceSpec(val count: Int, val sides: Int)

    fun parseDice(diceStr: String?): DiceSpec? {
        if (diceStr.isNullOrBlank()) return null
        val match = Regex("""(\d+)d(\d+)""").find(diceStr.trim().lowercase()) ?: return null
        val count = match.groupValues[1].toIntOrNull() ?: return null
        val sides = match.groupValues[2].toIntOrNull() ?: return null
        if (count <= 0 || sides <= 0) return null
        return DiceSpec(count, sides)
    }

    private fun rollDice(
        spec: DiceSpec,
        isCritical: Boolean,
        diceMode: String,
        physicalQueue: MutableList<Int>,
        rerollOnes: Boolean = false,
        triggeredEffects: MutableList<String>? = null,
        rerollSourceLabel: String? = null
    ): IntArray {
        val totalDice = if (isCritical) spec.count * 2 else spec.count
        val results = IntArray(totalDice)
        var rerolledCount = 0
        for (i in 0 until totalDice) {
            if (diceMode.equals("PHYSICAL", ignoreCase = true) && physicalQueue.isNotEmpty()) {
                val raw = physicalQueue.removeAt(0).coerceIn(1, spec.sides)
                results[i] = raw
            } else {
                var r = Random.nextInt(1, spec.sides + 1)
                if (rerollOnes && r == 1 && spec.sides > 1) {
                    r = Random.nextInt(1, spec.sides + 1)
                    rerolledCount++
                }
                results[i] = r
            }
        }
        if (rerolledCount > 0 && triggeredEffects != null && rerollSourceLabel != null) {
            triggeredEffects.add("$rerollSourceLabel: Automatically rerolled $rerolledCount die roll(s) of 1!")
        }
        return results
    }

    private fun rollD20(
        advantageMode: String,
        diceMode: String,
        physicalD20: Array<Int>,
        hasHalflingLucky: Boolean = false,
        triggeredEffects: MutableList<String>? = null,
        overrideNatural20: Boolean = false
    ): Pair<Array<Int>, Int> {
        if (overrideNatural20) {
            triggeredEffects?.add("Stroke of Luck (Rogue Lv 20): Turned d20 roll into a Natural 20!")
            return Pair(arrayOf(20), 20)
        }
        val needTwo = advantageMode.equals("ADVANTAGE", ignoreCase = true) ||
            advantageMode.equals("DISADVANTAGE", ignoreCase = true)

        fun rollSingle(physIdx: Int): Int {
            if (diceMode.equals("PHYSICAL", ignoreCase = true) && physicalD20.size > physIdx) {
                return physicalD20[physIdx].coerceIn(1, 20)
            }
            var r = Random.nextInt(1, 21)
            if (hasHalflingLucky && r == 1) {
                val reroll = Random.nextInt(1, 21)
                triggeredEffects?.add("Halfling Lucky (Species Trait): Natural 1 on d20 automatically rerolled to $reroll!")
                r = reroll
            }
            return r
        }

        val d1 = rollSingle(0)

        if (!needTwo) {
            return Pair(arrayOf(d1), d1)
        }

        if (diceMode.equals("PHYSICAL", ignoreCase = true) && physicalD20.size == 1) {
            return Pair(arrayOf(d1), d1)
        }

        val d2 = rollSingle(1)

        val chosen = if (advantageMode.equals("ADVANTAGE", ignoreCase = true)) {
            max(d1, d2)
        } else {
            min(d1, d2)
        }
        return Pair(arrayOf(d1, d2), chosen)
    }

    fun evaluateRiderDice(rider: CombatRider, char: Character): String? {
        if (!rider.dice.isNullOrBlank()) return rider.dice
        return when (rider.diceFormula) {
            "sneak_attack_d6" -> {
                val rogueLvl = char.classes?.find { it.classId == "rogue" }?.level ?: 1
                val count = ceil(rogueLvl / 2.0).toInt().coerceAtLeast(1)
                "${count}d6"
            }
            "martial_arts_die" -> {
                val monkLvl = char.classes?.find { it.classId == "monk" }?.level ?: 1
                val sides = when {
                    monkLvl >= 17 -> 12
                    monkLvl >= 11 -> 10
                    monkLvl >= 5 -> 8
                    else -> 6
                }
                "1d$sides"
            }
            "bardic_die" -> {
                val bardLvl = char.classes?.find { it.classId == "bard" }?.level ?: 1
                val sides = when {
                    bardLvl >= 15 -> 12
                    bardLvl >= 10 -> 10
                    bardLvl >= 5 -> 8
                    else -> 6
                }
                "1d$sides"
            }
            else -> null
        }
    }

    private fun combineAdvantage(vararg modes: String?): String {
        var hasAdv = false
        var hasDisadv = false
        for (m in modes) {
            when (m?.uppercase()) {
                "ADVANTAGE" -> hasAdv = true
                "DISADVANTAGE" -> hasDisadv = true
            }
        }
        return when {
            hasAdv && hasDisadv -> "NORMAL"
            hasAdv -> "ADVANTAGE"
            hasDisadv -> "DISADVANTAGE"
            else -> "NORMAL"
        }
    }

    private fun resolveOwningClassLevel(rider: CombatRider, char: Character): Int {
        val hint = "${rider.id} ${rider.source} ${rider.name}".lowercase()
        val matchedClass = char.classes?.find { cls ->
            hint.contains(cls.classId.lowercase()) ||
                (cls.subclassId != null && hint.contains(cls.subclassId.lowercase()))
        } ?: when {
            hint.contains("zealot") || hint.contains("divine-fury") || hint.contains("brutal") || hint.contains("rage") ->
                char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }
            hint.contains("indomitable") ->
                char.classes?.find { it.classId.equals("fighter", ignoreCase = true) }
            hint.contains("assassin") || hint.contains("sneak") ->
                char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }
            hint.contains("smite") && !hint.contains("eldritch") ->
                char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }
            else -> null
        }
        return matchedClass?.level ?: char.classes?.maxOfOrNull { it.level } ?: char.level
    }

    fun evaluateRiderFlatBonus(rider: CombatRider, sheet: ResolvedCharacterSheet): Int {
        val char = sheet.character
        val pb = sheet.combatStats.proficiencyBonus
        val getMod = { ab: String ->
            sheet.abilityScores.find { it.ability.equals(ab, ignoreCase = true) }?.modifier ?: 0
        }
        return when (rider.formula) {
            "rage_damage" -> {
                val barbLvl = char.classes?.find { it.classId == "barbarian" }?.level ?: 1
                when {
                    barbLvl >= 16 -> 4
                    barbLvl >= 9 -> 3
                    else -> 2
                }
            }
            "proficiency" -> pb
            "half_class_level" -> {
                val lvl = resolveOwningClassLevel(rider, char)
                max(1, lvl / 2)
            }
            "class_level" -> {
                resolveOwningClassLevel(rider, char)
            }
            "str_mod" -> max(0, getMod("str"))
            "dex_mod" -> max(0, getMod("dex"))
            "con_mod" -> max(0, getMod("con"))
            "int_mod" -> max(0, getMod("int"))
            "wis_mod" -> max(0, getMod("wis"))
            "cha_mod" -> max(0, getMod("cha"))
            "cha_mod_min_1" -> max(1, getMod("cha"))
            "flat_10" -> 10
            else -> 0
        }
    }

    fun executeRoll(sheet: ResolvedCharacterSheet, request: RollRequest): RollOutcome {
        val char = sheet.character
        val physicalQueue = request.physicalDamageRolls.toMutableList()
        val selectedRiders = sheet.availableRiders.filter { request.selectedRiderIds.contains(it.id) }
        val triggeredEffects = mutableListOf<String>()

        // 2024 PHB Clockwork Sorcery Lv 14+ Trance of Order: Treat d20 rolls of 9 or lower as 10 on all D20 Tests
        val isTranceOfOrderActive = char.activeModifiers?.any {
            it.sourceId.equals("trance-of-order", ignoreCase = true) ||
                it.modifier.target.equals("trance_of_order", ignoreCase = true)
        } == true
        // 2024 PHB Diviner Wizard Portent: Replace a d20 roll with a stored Portent die (bypasses Advantage/Disadvantage)
        val activePortentVal: Int? = request.portentDieIndex?.let { idx ->
            char.proficiencies?.portentDice?.getOrNull(idx)?.coerceIn(1, 20)
        }
        var portentUsedOnThisRoll = false
        fun rollD20(
            advantageMode: String,
            diceMode: String,
            physicalD20: Array<Int>,
            hasHalflingLucky: Boolean = false,
            triggeredEffects: MutableList<String>? = null,
            overrideNatural20: Boolean = false
        ): Pair<Array<Int>, Int> {
            if (activePortentVal != null && !portentUsedOnThisRoll) {
                portentUsedOnThisRoll = true
                triggeredEffects?.add("Portent (Diviner Wizard): Replaced d20 roll with pre-rolled Portent die [$activePortentVal]!")
                return Pair(arrayOf(activePortentVal), activePortentVal)
            }
            val (rolls, chosen) = RollResolver.rollD20(advantageMode, diceMode, physicalD20, hasHalflingLucky, triggeredEffects, overrideNatural20)
            if (isTranceOfOrderActive && chosen <= 9) {
                triggeredEffects?.add("Trance of Order (Clockwork Sorcerer Lv 14+): d20 roll of $chosen treated as 10!")
                return Pair(rolls, 10)
            }
            return Pair(rolls, chosen)
        }

        // Detect character traits, feats, and class features for causal triggers
        val hasHalflingLucky = char.raceId.startsWith("halfling", ignoreCase = true) ||
            (char.traits?.any { it.id.contains("lucky", ignoreCase = true) || it.name.equals("Lucky", ignoreCase = true) } == true)
        val rogueLevel = char.classes?.find { it.classId == "rogue" }?.level ?: 0
        val hasReliableTalent = rogueLevel >= 7
        val fighterCls = char.classes?.find { it.classId == "fighter" }
        val isChampion = fighterCls?.subclassId?.contains("champion", ignoreCase = true) == true
        val critThreshold = when {
            isChampion && (fighterCls?.level ?: 0) >= 15 -> 18
            isChampion && (fighterCls?.level ?: 0) >= 3 -> 19
            else -> 20
        }
        val hasSavageAttacker = char.feats?.any { it.id == "savage-attacker" } == true ||
            selectedRiders.any { it.id == "savage-attacker" || it.id == "savage_attacker" }
        val hasTavernBrawler = char.feats?.any { it.id == "tavern-brawler" } == true
        val hasHealerFeat = char.feats?.any { it.id == "healer" } == true
        val hasGwmFeat = char.feats?.any { it.id == "great-weapon-master" } == true
        val isLifeCleric = char.classes?.any {
            it.classId == "cleric" && it.level >= 3 && (it.subclassId?.contains("life", ignoreCase = true) == true)
        } == true

        // Check if any selected rider grants advantage (2024 PHB p. 53: Brutal Strike forgoes Reckless Attack Advantage!)
        val hasBrutalStrike = request.rollType.equals("weapon_attack", ignoreCase = true) &&
            selectedRiders.any { it.id.equals("rider-brutal-strike", ignoreCase = true) }
        val hasReckless = selectedRiders.any { it.id.equals("rider-reckless", ignoreCase = true) }
        if (hasBrutalStrike && hasReckless) {
            triggeredEffects.add("Brutal Strike (Barbarian Lv 9+): Forwent Reckless Attack Advantage to add extra Brutal Strike damage!")
        }
        val advGrantingRiders = selectedRiders.filter { r ->
            if (!r.grantsAdvantage) return@filter false
            if (hasBrutalStrike && r.id.equals("rider-reckless", ignoreCase = true)) return@filter false
            if (!r.consumesResourceId.isNullOrBlank()) {
                val tr = sheet.trackedResources.find { it.resource.id.equals(r.consumesResourceId, ignoreCase = true) }
                if (tr != null && (tr.max - tr.used) <= 0) return@filter false
            }
            true
        }
        val riderAdvMode = if (advGrantingRiders.isNotEmpty()) {
            val advRider = advGrantingRiders.first()
            triggeredEffects.add("${advRider.name}: Granted Advantage on d20 roll!")
            "ADVANTAGE"
        } else "NORMAL"
        val effectiveAdvantage = combineAdvantage(request.advantageMode, riderAdvMode)

        val rollTypeLower = request.rollType.lowercase()
        val allowedD20Applies = when (rollTypeLower) {
            "skill" -> setOf("skill", "d20_test")
            "ability_check", "initiative" -> setOf("skill", "d20_test")
            "saving_throw", "concentration_save", "death_save", "companion_save" -> setOf("save", "attack_and_save", "d20_test")
            "weapon_attack", "companion_attack" -> setOf("attack_roll", "attack_and_save", "d20_test")
            "spell", "concentration" -> setOf("attack_roll", "spell_attack_roll", "attack_and_save", "d20_test")
            else -> setOf("d20_test")
        }

        // Roll check-bonus riders (e.g., Bless +1d4, Guidance +1d4, Bardic Inspiration, Precision Attack, Seeking Spell)
        var riderD20Bonus = 0
        val riderD20Strings = mutableListOf<String>()
        val consumedD20Resources = mutableListOf<String>()
        for (rider in selectedRiders) {
            if (rider.appliesTo in allowedD20Applies) {
                if (!rider.consumesResourceId.isNullOrBlank()) {
                    val tr = sheet.trackedResources.find { it.resource.id.equals(rider.consumesResourceId, ignoreCase = true) }
                    val already = consumedD20Resources.count { it.equals(rider.consumesResourceId, ignoreCase = true) }
                    if (tr != null && (already + 1) > (tr.max - tr.used)) {
                        triggeredEffects.add("Insufficient ${tr.resource.name} for ${rider.name} (0 remaining).")
                        continue
                    }
                }
                val diceStr = evaluateRiderDice(rider, char)
                val spec = parseDice(diceStr)
                val flat = evaluateRiderFlatBonus(rider, sheet)
                var partSum = flat
                if (spec != null) {
                    val rolled = rollDice(spec, isCritical = false, request.diceMode, physicalQueue)
                    partSum += rolled.sum()
                    riderD20Strings.add("${rider.name} [${rolled.joinToString("+")}]")
                } else if (flat != 0) {
                    riderD20Strings.add("${rider.name} (${if (flat >= 0) "+$flat" else "$flat"})")
                }
                riderD20Bonus += partSum
                if (!rider.consumesResourceId.isNullOrBlank()) {
                    consumedD20Resources.add(rider.consumesResourceId)
                }
            }
        }

        val activeCondIdsGlobal = sheet.activeConditions.map { it.condition.id.lowercase() }.toSet()
        val isIncapacitated = activeCondIdsGlobal.any {
            it in setOf("incapacitated", "unconscious", "paralyzed", "stunned", "petrified")
        }
        val hasForesight = char.activeModifiers?.any {
            it.sourceId.equals("foresight", ignoreCase = true) ||
                it.modifier.target.equals("foresight", ignoreCase = true)
        } == true
        val hasBeaconOfHope = char.activeModifiers?.any {
            it.sourceId.equals("beacon-of-hope", ignoreCase = true) ||
                it.modifier.target.equals("beacon_of_hope", ignoreCase = true)
        } == true
        val hasStrokeOfLuck = selectedRiders.any { it.id.equals("rider-stroke-of-luck", ignoreCase = true) }

        fun resolveAttackConditionAdvDisadv(): Pair<String, String> {
            var condAdv = "NORMAL"
            var condDisadv = "NORMAL"
            if (activeCondIdsGlobal.contains("blinded")) {
                triggeredEffects.add("Blinded (Condition): Disadvantage on attack roll!")
                condDisadv = "DISADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("poisoned")) {
                triggeredEffects.add("Poisoned (Condition): Disadvantage on attack roll!")
                condDisadv = "DISADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("prone")) {
                triggeredEffects.add("Prone (Condition): Disadvantage on attack roll!")
                condDisadv = "DISADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("restrained")) {
                triggeredEffects.add("Restrained (Condition): Disadvantage on attack roll!")
                condDisadv = "DISADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("frightened")) {
                triggeredEffects.add("Frightened (Condition): Disadvantage on attack roll (while source of fear is in sight)!")
                condDisadv = "DISADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("invisible")) {
                triggeredEffects.add("Invisible (Condition): Advantage on attack roll!")
                condAdv = "ADVANTAGE"
            }
            if (hasForesight) {
                triggeredEffects.add("Foresight (Spell): Advantage on attack roll!")
                condAdv = "ADVANTAGE"
            }
            if (activeCondIdsGlobal.contains("grappled")) {
                triggeredEffects.add("Grappled (2024 Condition): Disadvantage on attacks against targets other than your grappler.")
            }
            if (activeCondIdsGlobal.contains("charmed")) {
                triggeredEffects.add("Charmed (Condition): You cannot attack the charmer.")
            }
            return Pair(condAdv, condDisadv)
        }

        val isStarryDragonActive = char.proficiencies?.activeCompanionId.equals("starry-dragon", ignoreCase = true)
        val hasIndomitableMight = (char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0) >= 18
        val effectiveStrScore = sheet.abilityScores.find { it.ability.equals("str", ignoreCase = true) }?.effectiveValue ?: char.str

        when (rollTypeLower) {
            "skill" -> {
                val skill = sheet.skills.find {
                    it.key.equals(request.targetId, ignoreCase = true) ||
                        it.name.equals(request.targetId, ignoreCase = true)
                }
                val mod = skill?.total ?: 0
                val title = "${skill?.name ?: request.targetId} Check"
                if (activeCondIdsGlobal.contains("blinded") && skill?.key in setOf("perception", "investigation")) {
                    triggeredEffects.add("Blinded (Condition): Automatically fail checks that require sight!")
                }
                if (activeCondIdsGlobal.contains("deafened") && skill?.key == "perception") {
                    triggeredEffects.add("Deafened (Condition): Automatically fail checks that require hearing!")
                }
                if (hasForesight) {
                    triggeredEffects.add("Foresight (Spell): Advantage on ability check!")
                }
                val adv = combineAdvantage(request.advantageMode, skill?.advantageState, riderAdvMode, if (hasForesight) "ADVANTAGE" else "NORMAL")
                val (d20Rolls, rawChosenD20) = rollD20(adv, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)

                val chosenD20 = when {
                    hasReliableTalent && (skill?.isProficient == true || skill?.isExpertise == true) && rawChosenD20 <= 9 -> {
                        triggeredEffects.add("Reliable Talent (Rogue Lv 7+): Proficient d20 roll of $rawChosenD20 treated as 10!")
                        10
                    }
                    isStarryDragonActive && skill?.ability?.lowercase() in setOf("int", "wis") && rawChosenD20 <= 9 -> {
                        triggeredEffects.add("Starry Form — Dragon: ${skill?.ability?.uppercase()} check d20 roll of $rawChosenD20 treated as 10!")
                        10
                    }
                    else -> rawChosenD20
                }

                val rawTotal = chosenD20 + mod + riderD20Bonus
                val total = if (hasIndomitableMight && skill?.ability.equals("str", ignoreCase = true) && rawTotal < effectiveStrScore) {
                    triggeredEffects.add("Indomitable Might (Barbarian Lv 18+): Replaced STR check total ($rawTotal) with Strength score ($effectiveStrScore)!")
                    effectiveStrScore
                } else {
                    rawTotal
                }
                val success = request.targetAcOrDc?.let { total >= it }
                val riderSuffix = if (riderD20Strings.isNotEmpty()) " + " + riderD20Strings.joinToString(" + ") else ""
                val formula = "d20($chosenD20) ${if (mod >= 0) "+ $mod" else "- ${-mod}"}$riderSuffix = $total"
                val dcText = request.targetAcOrDc?.let { " vs DC $it (${if (success == true) "SUCCESS" else "FAILURE"})" } ?: ""
                return RollOutcome(
                    rollType = "skill",
                    targetId = request.targetId,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = adv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = chosenD20 == 20,
                    isCriticalFail = rawChosenD20 == 1 && chosenD20 == 1,
                    toHitOrCheckModifier = mod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = success,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = formula,
                    summary = "$title: $total ($formula)$dcText"
                )
            }

            "saving_throw", "concentration_save" -> {
                val isConc = request.rollType.equals("concentration_save", ignoreCase = true)
                val targetAb = if (isConc) "con" else request.targetId.lowercase()
                val save = sheet.savingThrows.find { it.ability.equals(targetAb, ignoreCase = true) }
                val mod = save?.total ?: 0
                val title = if (isConc) "Concentration Saving Throw (CON)" else "${targetAb.uppercase()} Saving Throw"
                val hasWarCaster = isConc && (char.feats?.any { it.id.equals("war-caster", ignoreCase = true) } == true)
                val hasEldritchMind = isConc && (char.proficiencies?.featureChoices?.values?.any { it == "inv-eldritch-mind" } == true)
                val hasExtendedConcAdv = isConc && (char.activeModifiers?.any {
                    it.sourceId.equals("extended-spell", ignoreCase = true) ||
                        it.modifier.target.equals("extended_conc_adv", ignoreCase = true)
                } == true)
                val concAdv = when {
                    hasWarCaster -> {
                        triggeredEffects.add("War Caster (Feat): Automatic Advantage on Concentration Saving Throw!")
                        "ADVANTAGE"
                    }
                    hasEldritchMind -> {
                        triggeredEffects.add("Eldritch Mind (Invocation): Automatic Advantage on Concentration Saving Throw!")
                        "ADVANTAGE"
                    }
                    hasExtendedConcAdv -> {
                        triggeredEffects.add("Metamagic — Extended Spell: Automatic Advantage on Concentration Saving Throw!")
                        "ADVANTAGE"
                    }
                    else -> "NORMAL"
                }
                val adv = combineAdvantage(request.advantageMode, save?.advantageState, concAdv, riderAdvMode)

                if (save?.advantageState == "ADVANTAGE" && adv == "ADVANTAGE") {
                    if (char.raceId.startsWith("gnome", ignoreCase = true) && targetAb in listOf("int", "wis", "cha")) {
                        triggeredEffects.add("Gnomish Cunning (Species Trait): Automatic Advantage on ${targetAb.uppercase()} Saving Throw!")
                    }
                    if (targetAb == "dex" && (char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0) >= 2 && !isIncapacitated) {
                        triggeredEffects.add("Danger Sense (Barbarian Lv 2+): Automatic Advantage on DEX Saving Throw!")
                    }
                }
                val paladinLvl = char.classes?.find { it.classId == "paladin" }?.level ?: 0
                if (paladinLvl >= 6 && !isIncapacitated) {
                    val chaMod = max(1, sheet.abilityScores.find { it.ability == "cha" }?.modifier ?: 1)
                    triggeredEffects.add("Aura of Protection (Paladin Lv 6+): +$chaMod bonus included in Saving Throw!")
                }

                val (d20Rolls, rawSaveD20) = rollD20(adv, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)
                val chosenD20 = if (isConc && isStarryDragonActive && rawSaveD20 <= 9) {
                    triggeredEffects.add("Starry Form — Dragon: Concentration save d20 roll of $rawSaveD20 treated as 10!")
                    10
                } else {
                    rawSaveD20
                }
                val rawSaveTotal = if (save?.autoFail == true) 0 else (chosenD20 + mod + riderD20Bonus)
                val total = if (save?.autoFail != true && !isConc && hasIndomitableMight && targetAb == "str" && rawSaveTotal < effectiveStrScore) {
                    triggeredEffects.add("Indomitable Might (Barbarian Lv 18+): Replaced STR save total ($rawSaveTotal) with Strength score ($effectiveStrScore)!")
                    effectiveStrScore
                } else {
                    rawSaveTotal
                }
                val dc = request.targetAcOrDc ?: (if (isConc) 10 else null)
                var success = if (save?.autoFail == true) false else dc?.let { total >= it }
                // Batch 6: Mage Slayer Guarded Mind (1/SR auto-succeed failed INT, WIS, or CHA saving throw)
                val wantsGuardedMind = selectedRiders.any { it.id.equals("rider-guarded-mind", ignoreCase = true) }
                if (wantsGuardedMind) {
                    if (targetAb in setOf("int", "wis", "cha")) {
                        if (consumedD20Resources.any { it.equals("mage-slayer-guarded-mind", ignoreCase = true) }) {
                            success = true
                            triggeredEffects.add("Guarded Mind (Mage Slayer, 1/SR): Automatically succeeded on ${targetAb.uppercase()} Saving Throw!")
                        }
                    } else {
                        consumedD20Resources.removeAll { it.equals("mage-slayer-guarded-mind", ignoreCase = true) }
                        triggeredEffects.add("Guarded Mind (Mage Slayer): Only applies to INT, WIS, or CHA saving throws (charge preserved).")
                    }
                }
                val riderSuffix = if (riderD20Strings.isNotEmpty()) " + " + riderD20Strings.joinToString(" + ") else ""
                val formula = if (save?.autoFail == true) "AUTO-FAIL (Condition)" else "d20($chosenD20) ${if (mod >= 0) "+ $mod" else "- ${-mod}"}$riderSuffix = $total"
                val dcText = dc?.let { " vs DC $it (${if (success == true) "SUCCESS" else "FAILURE"})" }
                    ?: if (wantsGuardedMind && success == true) " (AUTO-SUCCESS — Guarded Mind)" else ""
                return RollOutcome(
                    rollType = request.rollType,
                    targetId = targetAb,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = adv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = chosenD20 == 20,
                    isCriticalFail = chosenD20 == 1 || save?.autoFail == true,
                    toHitOrCheckModifier = mod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    targetAcOrDc = dc,
                    isSuccess = success,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = formula,
                    summary = "$title: $total ($formula)$dcText"
                )
            }

            "ability_check", "initiative" -> {
                val isInit = request.rollType.equals("initiative", ignoreCase = true)
                val ab = if (isInit) "dex" else request.targetId.lowercase()
                val exhPenalty = char.exhaustion * 2 // 2024 PHB: Exhaustion reduces all D20 Tests including Ability Checks & Initiative
                val mod = if (isInit) {
                    sheet.combatStats.initiative // Includes Alert & Exhaustion penalty from GameEngine.resolve (2024 PHB: no Jack of All Trades)
                } else {
                    // 2024 PHB: Jack of All Trades applies to Skill Checks only, NOT raw non-skill Ability Checks
                    val baseAbilMod = sheet.abilityScores.find { it.ability.equals(ab, ignoreCase = true) }?.modifier ?: 0
                    baseAbilMod - exhPenalty
                }
                if (isInit && char.feats?.any { it.id == "alert" } == true) {
                    triggeredEffects.add("Alert (Origin Feat): +${sheet.combatStats.proficiencyBonus} Proficiency Bonus added to Initiative!")
                }
                // 2024 PHB Initiative Conditions: Invisible -> Advantage; Incapacitated / Surprised -> Disadvantage
                val isInvisible = activeCondIdsGlobal.contains("invisible")
                val isSurprisedOrIncap = activeCondIdsGlobal.any {
                    it in setOf("incapacitated", "paralyzed", "stunned", "unconscious", "petrified") ||
                        (!hasForesight && it == "surprised")
                }
                val hasFeralInstinct = (char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0) >= 7
                val hasRemarkableAthlete = char.classes?.any {
                    it.classId.equals("fighter", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("champion", ignoreCase = true) == true)
                } == true
                val hasAssassinateInit = char.classes?.any {
                    it.classId.equals("rogue", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("assassin", ignoreCase = true) == true)
                } == true
                val initAdvSource = if (isInit) {
                    when {
                        hasForesight -> {
                            triggeredEffects.add("Foresight (Spell): Advantage on Initiative roll (and cannot be Surprised)!")
                            "ADVANTAGE"
                        }
                        hasFeralInstinct -> {
                            triggeredEffects.add("Feral Instinct (Barbarian Lv 7+): Advantage on Initiative roll!")
                            "ADVANTAGE"
                        }
                        hasRemarkableAthlete -> {
                            triggeredEffects.add("Remarkable Athlete (Champion Fighter Lv 3+): Advantage on Initiative roll!")
                            "ADVANTAGE"
                        }
                        hasAssassinateInit -> {
                            triggeredEffects.add("Assassinate (Assassin Rogue Lv 3+): Advantage on Initiative roll!")
                            "ADVANTAGE"
                        }
                        isInvisible -> {
                            triggeredEffects.add("Invisible (2024 PHB): Advantage on Initiative roll!")
                            "ADVANTAGE"
                        }
                        else -> "NORMAL"
                    }
                } else if (hasForesight) {
                    triggeredEffects.add("Foresight (Spell): Advantage on ability check!")
                    "ADVANTAGE"
                } else if (ab == "str" && char.activeModifiers?.any {
                        it.sourceId.equals("large-form", ignoreCase = true) ||
                            it.modifier.target.equals("large_form", ignoreCase = true)
                    } == true
                ) {
                    triggeredEffects.add("Large Form (Goliath Lv 5+): Advantage on Strength ability check!")
                    "ADVANTAGE"
                } else "NORMAL"
                val initDisadvSource = if (isInit && isSurprisedOrIncap) {
                    triggeredEffects.add("Surprised / Incapacitated (2024 PHB): Disadvantage on Initiative roll!")
                    "DISADVANTAGE"
                } else "NORMAL"
                val checkAdv = combineAdvantage(request.advantageMode, initAdvSource, initDisadvSource, riderAdvMode)
                if (isInit && initAdvSource == "ADVANTAGE" && initDisadvSource == "DISADVANTAGE") {
                    triggeredEffects.add("Initiative Advantage & Disadvantage cancel out to a straight roll!")
                }
                val title = if (isInit) "Initiative Roll" else "${ab.uppercase()} Ability Check"
                val (d20Rolls, rawCheckD20) = rollD20(checkAdv, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)
                val chosenD20 = if (!isInit && isStarryDragonActive && ab in setOf("int", "wis") && rawCheckD20 <= 9) {
                    triggeredEffects.add("Starry Form — Dragon: ${ab.uppercase()} check d20 roll of $rawCheckD20 treated as 10!")
                    10
                } else {
                    rawCheckD20
                }
                val rawCheckTotal = chosenD20 + mod + riderD20Bonus
                val total = if (!isInit && hasIndomitableMight && ab == "str" && rawCheckTotal < effectiveStrScore) {
                    triggeredEffects.add("Indomitable Might (Barbarian Lv 18+): Replaced STR check total ($rawCheckTotal) with Strength score ($effectiveStrScore)!")
                    effectiveStrScore
                } else {
                    rawCheckTotal
                }
                val success = request.targetAcOrDc?.let { total >= it }
                val riderSuffix = if (riderD20Strings.isNotEmpty()) " + " + riderD20Strings.joinToString(" + ") else ""
                val formula = "d20($chosenD20) ${if (mod >= 0) "+ $mod" else "- ${-mod}"}$riderSuffix = $total"
                return RollOutcome(
                    rollType = request.rollType,
                    targetId = request.targetId,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = checkAdv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = chosenD20 == 20,
                    isCriticalFail = chosenD20 == 1,
                    toHitOrCheckModifier = mod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = success,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = formula,
                    summary = "$title: $total ($formula)"
                )
            }

            "weapon_attack" -> {
                val action = sheet.actions.find { it.id == request.targetId || it.name.equals(request.targetId, ignoreCase = true) }
                val title = action?.name ?: request.targetId
                val hitMod = action?.toHitBonus ?: 0
                val attackAbil = action?.attackAbility ?: "STR"
                val attackAbilMod = sheet.abilityScores.find { it.ability.equals(attackAbil, ignoreCase = true) }?.modifier ?: 0
                val isUnarmed = action?.actionCategory == "unarmed" || action?.id == "unarmed-strike"
                val isThrownAction = request.targetId.endsWith(":thrown")
                val isPamButt = request.targetId.endsWith(":pam-butt")
                val isPureRangedWeapon = (action?.properties?.any { it.equals("ammunition", ignoreCase = true) } == true) ||
                    (action?.name?.lowercase()?.let {
                        it.contains("bow") || it.contains("crossbow") || it.contains("sling") || it.contains("dart") || it.contains("blowgun")
                    } == true)
                val isMeleeAttack = !isThrownAction && !isPureRangedWeapon
                val isFinesseOrRanged = !isMeleeAttack ||
                    (action?.properties?.any { it.equals("finesse", ignoreCase = true) } == true)
                val isHeavyWeapon = action?.properties?.any { it.equals("heavy", ignoreCase = true) } == true

                val armorDisadv = if (sheet.hasArmorPenalty && (attackAbil == "STR" || attackAbil == "DEX")) {
                    triggeredEffects.add("Armor Proficiency Penalty: Disadvantage on $attackAbil attack roll while wearing non-proficient armor!")
                    "DISADVANTAGE"
                } else "NORMAL"
                val hasSteadyAim = char.activeModifiers?.any {
                    it.sourceId.equals("steady-aim", ignoreCase = true) ||
                        it.modifier.target.equals("steady_aim", ignoreCase = true)
                } == true
                val hasMoonlightStepAdv = char.activeModifiers?.any {
                    it.sourceId.equals("moonlight-step-adv", ignoreCase = true) ||
                        it.modifier.target.equals("moonlight_step_adv", ignoreCase = true)
                } == true
                val steadyAimAdv = when {
                    hasSteadyAim -> {
                        triggeredEffects.add("Steady Aim (Rogue Lv 3+): Automatic Advantage on attack roll!")
                        "ADVANTAGE"
                    }
                    hasMoonlightStepAdv -> {
                        triggeredEffects.add("Moonlight Step (Moon Druid Lv 10+): Automatic Advantage on attack roll!")
                        "ADVANTAGE"
                    }
                    else -> "NORMAL"
                }
                val (condAtkAdv, condAtkDisadv) = resolveAttackConditionAdvDisadv()
                val weaponAdv = combineAdvantage(request.advantageMode, armorDisadv, riderAdvMode, steadyAimAdv, condAtkAdv, condAtkDisadv)

                // 2024 PHB Monk Flurry of Blows (Lv 2+: 2 Strikes; Lv 10+ Heightened Focus: 3 Strikes; costs 1 Focus Point)
                if (request.targetId.equals("monk-flurry-of-blows", ignoreCase = true)) {
                    val monkLvl = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 2
                    val strikeCount = if (monkLvl >= 10) 3 else 2
                    val kiTracked = sheet.trackedResources.find { it.resource.id.equals("ki-points", ignoreCase = true) }
                    val kiAvail = kiTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (kiAvail < 1) {
                        triggeredEffects.add("Insufficient Focus Points (0 remaining) for Flurry of Blows!")
                        return RollOutcome(
                            rollType = "weapon_attack",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = weaponAdv,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0 Focus Points remaining",
                            summary = "$title failed: 0 Focus Points remaining."
                        )
                    }

                    val baseDiceStr = action?.baseDamageDice ?: "1d6"
                    val baseSpec = parseDice(baseDiceStr) ?: DiceSpec(1, 6)
                    val baseDmgType = action?.damageType ?: "bludgeoning"
                    val baseFlat = action?.damageBonus ?: 0
                    val damageParts = mutableListOf<DamageBreakdownPart>()
                    val consumedResources = (consumedD20Resources + "ki-points").toMutableList()
                    var kiSpentSoFar = 1
                    val physD20Queue = ArrayDeque<Int>(request.physicalD20Rolls.toList())
                    val allStrikeD20s = mutableListOf<Int>()
                    val strikeSummaries = mutableListOf<String>()
                    val appliedOnceRiders = mutableSetOf<String>()
                    var hitCount = 0
                    var anyCrit = false
                    var firstD20: Int? = null
                    var firstTotal: Int? = null

                    for (s in 1..strikeCount) {
                        val sliceSize = if (weaponAdv == "NORMAL") 1 else 2
                        val strikePhysD20: Array<Int> = if (request.diceMode.equals("PHYSICAL", ignoreCase = true) && physD20Queue.isNotEmpty()) {
                            val taken = mutableListOf<Int>()
                            repeat(sliceSize) { physD20Queue.removeFirstOrNull()?.let { taken.add(it) } }
                            taken.toTypedArray()
                        } else emptyArray()
                        val (sRolls, sD20) = rollD20(weaponAdv, request.diceMode, strikePhysD20, hasHalflingLucky, triggeredEffects, overrideNatural20 = (s == 1 && hasStrokeOfLuck))
                        val sCrit = sD20 >= critThreshold
                        val sFumble = sD20 == 1
                        val sTotal = sD20 + hitMod + (if (s == 1) riderD20Bonus else 0)
                        val sHit = when {
                            sCrit -> true
                            sFumble -> false
                            request.targetAcOrDc != null -> sTotal >= request.targetAcOrDc
                            else -> true
                        }
                        allStrikeD20s.add(sD20)
                        if (sCrit) anyCrit = true
                        if (s == 1) {
                            firstD20 = sD20
                            firstTotal = sTotal
                        }
                        if (sHit) {
                            hitCount++
                            val rolled = rollDice(baseSpec, sCrit && baseSpec.sides > 1, request.diceMode, physicalQueue, rerollOnes = hasTavernBrawler, triggeredEffects = triggeredEffects, rerollSourceLabel = "Tavern Brawler (Feat)").toTypedArray()
                            val sub = (rolled.sum() + baseFlat).coerceAtLeast(0)
                            val shownCount = if (sCrit && baseSpec.sides > 1) baseSpec.count * 2 else baseSpec.count
                            damageParts.add(
                                DamageBreakdownPart(
                                    source = "Flurry Strike $s (${if (sCrit) "CRIT! $sTotal" else "Hit $sTotal"})",
                                    diceFormula = "${shownCount}d${baseSpec.sides}${if (baseFlat != 0) (if (baseFlat > 0) "+$baseFlat" else "$baseFlat") else ""}",
                                    rolledValues = rolled,
                                    flatBonus = baseFlat,
                                    subtotal = sub,
                                    damageType = baseDmgType
                                )
                            )
                            var strikeTotalDmg = sub
                            for (rider in selectedRiders) {
                                if (rider.appliesTo !in setOf("damage", "melee_damage", "attack_damage")) continue
                                val rIdLower = rider.id.lowercase()
                                val isOnce = rIdLower in setOf("rider-stunning-strike", "rider-hand-of-harm", "rider-celestial-revelation", "rider-giant-fire", "rider-giant-frost") ||
                                    !rider.consumesResourceId.isNullOrBlank() ||
                                    rider.name.contains("1/Turn", ignoreCase = true)
                                if (isOnce && !appliedOnceRiders.add(rIdLower)) continue
                                if (rider.consumesResourceId.equals("ki-points", ignoreCase = true) && kiSpentSoFar + 1 > kiAvail) {
                                    triggeredEffects.add("Insufficient Focus Points for ${rider.name} (0 Focus left after Flurry).")
                                    continue
                                }
                                if (rIdLower == "rider-stunning-strike") {
                                    val wisMod = sheet.abilityScores.find { it.ability.equals("wis", ignoreCase = true) }?.modifier ?: 0
                                    val stunDc = 8 + sheet.combatStats.proficiencyBonus + wisMod
                                    triggeredEffects.add("Stunning Strike (1 Focus, 1/Turn): Target makes CON Save DC $stunDc — Fail: Stunned until start of your next turn; Success: Speed halved & next attack against target has Advantage!")
                                    consumedResources.add("ki-points")
                                    kiSpentSoFar++
                                    continue
                                }
                                val rSpec = parseDice(evaluateRiderDice(rider, char))
                                val rFlat = evaluateRiderFlatBonus(rider, sheet)
                                val rRolls = if (rSpec != null) rollDice(rSpec, sCrit, request.diceMode, physicalQueue).toTypedArray() else emptyArray()
                                val rSub = (rRolls.sum() + rFlat).coerceAtLeast(0)
                                if (rSub > 0 || rSpec != null) {
                                    damageParts.add(
                                        DamageBreakdownPart(
                                            source = "${rider.name} (Strike $s)",
                                            diceFormula = listOfNotNull(
                                                rSpec?.let { "${if (sCrit) it.count * 2 else it.count}d${it.sides}" },
                                                if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                            ).joinToString(""),
                                            rolledValues = rRolls,
                                            flatBonus = rFlat,
                                            subtotal = rSub,
                                            damageType = rider.damageType?.takeIf { it != "weapon" } ?: baseDmgType
                                        )
                                    )
                                    strikeTotalDmg += rSub
                                }
                                if (!rider.consumesResourceId.isNullOrBlank()) {
                                    consumedResources.add(rider.consumesResourceId)
                                    if (rider.consumesResourceId.equals("ki-points", ignoreCase = true)) kiSpentSoFar++
                                }
                            }
                            strikeSummaries.add("Strike $s (${if (sCrit) "CRIT $sTotal" else "$sTotal"}): $strikeTotalDmg $baseDmgType")
                        } else {
                            strikeSummaries.add("Strike $s (MISS $sTotal)")
                        }
                    }

                    val totalDamage = damageParts.sumOf { it.subtotal }
                    val flurrySummary = "$hitCount/$strikeCount strikes hit • ${strikeSummaries.joinToString(" • ")}"
                    triggeredEffects.add("Flurry of Blows (1 Focus Point${if (monkLvl >= 10) " • Heightened Focus" else ""}): $flurrySummary")
                    val isOpenHandMonk = char.classes?.any {
                        it.classId.equals("monk", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("openhand", ignoreCase = true) == true)
                    } == true
                    if (isOpenHandMonk && hitCount > 0) {
                        val wisModOh = sheet.abilityScores.find { it.ability.equals("wis", ignoreCase = true) }?.modifier ?: 0
                        val ohDc = 8 + sheet.combatStats.proficiencyBonus + wisModOh
                        triggeredEffects.add("Open Hand Technique (Open Hand Monk): Apply Addle (no OAs), Push (STR Save DC $ohDc, 15 ft.), or Topple (DEX Save DC $ohDc, Prone) on each hitting Flurry strike!")
                    }
                    return RollOutcome(
                        rollType = "weapon_attack",
                        targetId = request.targetId,
                        title = title,
                        diceMode = request.diceMode,
                        advantageMode = weaponAdv,
                        d20Rolls = allStrikeD20s.toTypedArray(),
                        chosenD20 = firstD20,
                        isCriticalHit = anyCrit,
                        isCriticalFail = hitCount == 0 && allStrikeD20s.all { it == 1 },
                        toHitOrCheckModifier = hitMod,
                        riderCheckDiceTotal = riderD20Bonus,
                        totalD20Result = firstTotal,
                        targetAcOrDc = request.targetAcOrDc,
                        isSuccess = hitCount > 0,
                        damageParts = damageParts.toTypedArray(),
                        totalDamage = totalDamage,
                        consumedResourceIds = consumedResources.toTypedArray(),
                        triggeredEffects = triggeredEffects.toTypedArray(),
                        detailedFormula = "$flurrySummary | Total: $totalDamage",
                        summary = "$title: $flurrySummary → $totalDamage damage"
                    )
                }

                val (d20Rolls, chosenD20) = rollD20(weaponAdv, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)
                val isCrit = chosenD20 >= critThreshold
                if (isCrit && chosenD20 < 20) {
                    val critLabel = if (isChampion && (fighterCls?.level ?: 0) >= 15) "Superior Critical" else "Improved Critical"
                    triggeredEffects.add("$critLabel (Champion Fighter): Scored Critical Hit on a $chosenD20!")
                }
                if (isCrit && isChampion && (fighterCls?.level ?: 0) >= 3) {
                    triggeredEffects.add("Remarkable Athlete (Champion Lv 3+): Critical Hit! Immediately move up to half your Speed without provoking Opportunity Attacks.")
                }
                if (isCrit && hasGwmFeat && isMeleeAttack && !isUnarmed) {
                    triggeredEffects.add("Great Weapon Master — Hew (Feat): Critical Hit! You can make 1 Melee Weapon Attack as a Bonus Action!")
                }
                val isFumble = chosenD20 == 1
                val totalAttack = chosenD20 + hitMod + riderD20Bonus
                var isHit = when {
                    isCrit -> true
                    isFumble -> false
                    request.targetAcOrDc != null -> totalAttack >= request.targetAcOrDc
                    else -> true
                }
                // Batch 6: Epic Boon — Boon of Combat Prowess (1/Turn: turn a missed attack roll into a Hit!)
                if (!isHit && selectedRiders.any { it.id.equals("rider-boon-combat-prowess", ignoreCase = true) }) {
                    isHit = true
                    triggeredEffects.add("Boon of Combat Prowess (Epic Boon, 1/Turn): Turned missed attack ($totalAttack) into an automatic HIT!")
                }

                // Damage Roll (Weapon + Riders + Savage Attacker + Tavern Brawler + Piercer + Slasher + Weapon Masteries)
                val damageParts = mutableListOf<DamageBreakdownPart>()
                val useVersatile2H = request.useVersatileTwoHanded && !action?.versatileDamageDice.isNullOrBlank()
                val baseDiceStr = if (useVersatile2H) action?.versatileDamageDice else (action?.baseDamageDice ?: "1d6")
                val baseSpec = parseDice(baseDiceStr) ?: DiceSpec(1, 6)
                val baseDmgType = action?.damageType ?: "physical"

                var consumedSlot: Int? = null
                var consumedPact = false
                var consumedFreeCastSlotId: String? = null
                val consumedResources = consumedD20Resources.toMutableList()
                if (request.targetId.equals("war-priest-strike", ignoreCase = true)) {
                    consumedResources.add("war-priest")
                    triggeredEffects.add("War Priest (War Domain Cleric): Expended 1 War Priest charge for Bonus Action strike!")
                }
                val mastery = action?.weaponMastery

                if (isHit) {
                    val rerollOnes = isUnarmed && hasTavernBrawler
                    val hasGwfStyle = char.proficiencies?.featureChoices?.values?.any { it == "fs-gwf" } == true ||
                        char.feats?.any {
                            it.id.contains("great-weapon-fighting", ignoreCase = true) ||
                                it.id.equals("fighting-style-great-weapon", ignoreCase = true)
                        } == true
                    val isTwoHandedMelee = !isUnarmed && isMeleeAttack &&
                        ((action?.properties?.any { it.equals("two-handed", ignoreCase = true) } == true) || useVersatile2H)
                    val applyGwf = hasGwfStyle && isTwoHandedMelee && baseSpec.sides >= 3
                    // Do not double flat 1-sided dice (e.g. 1d1 Unarmed Strike / Blowgun) on Critical Hits
                    val critDiceForBase = isCrit && baseSpec.sides > 1

                    fun applyGwfToRoll(rolls: IntArray): Pair<IntArray, Int> {
                        if (!applyGwf) return Pair(rolls, 0)
                        var upgraded = 0
                        val mapped = IntArray(rolls.size) { i ->
                            if (rolls[i] == 1 || rolls[i] == 2) {
                                upgraded++
                                3
                            } else rolls[i]
                        }
                        return Pair(mapped, upgraded)
                    }

                    fun formatGwfDice(raw: IntArray, mapped: IntArray): String =
                        raw.indices.joinToString("+") { i ->
                            if (raw[i] != mapped[i]) "${raw[i]}→${mapped[i]}" else "${mapped[i]}"
                        }

                    val (baseRolls, gwfUpgradedCount, gwfDetailSuffix) = if (hasSavageAttacker && !isUnarmed && request.diceMode.equals("SIMULATED", ignoreCase = true)) {
                        val rawA = rollDice(baseSpec, critDiceForBase, request.diceMode, physicalQueue)
                        val (rollA, gwfA) = applyGwfToRoll(rawA)
                        val rawB = rollDice(baseSpec, critDiceForBase, request.diceMode, physicalQueue)
                        val (rollB, gwfB) = applyGwfToRoll(rawB)
                        val keepA = rollA.sum() >= rollB.sum()
                        val chosen = if (keepA) rollA else rollB
                        val totalGwf = gwfA + gwfB
                        triggeredEffects.add(
                            "Savage Attacker (Feat): Rolled [${formatGwfDice(rawA, rollA)}] vs [${formatGwfDice(rawB, rollB)}] → kept higher [${chosen.joinToString("+")}]!"
                        )
                        Triple(chosen.toTypedArray(), totalGwf, if (totalGwf > 0) " across Savage Attacker rolls" else "")
                    } else {
                        val raw = rollDice(
                            baseSpec,
                            critDiceForBase,
                            request.diceMode,
                            physicalQueue,
                            rerollOnes = rerollOnes,
                            triggeredEffects = triggeredEffects,
                            rerollSourceLabel = "Tavern Brawler (Feat)"
                        )
                        val (mapped, upgraded) = applyGwfToRoll(raw)
                        val detail = if (upgraded > 0) " ([${formatGwfDice(raw, mapped)}])" else ""
                        Triple(mapped.toTypedArray(), upgraded, detail)
                    }

                    if (gwfUpgradedCount > 0) {
                        triggeredEffects.add("Great Weapon Fighting (Fighting Style): Upgraded $gwfUpgradedCount die roll(s) of 1 or 2 to 3$gwfDetailSuffix!")
                    }

                    // Strip Dueling (+2) when swinging a Versatile weapon Two-Handed
                    val duelingStrip = if (useVersatile2H && action?.breakdown?.contains("Dueling (+2)") == true) 2 else 0
                    val baseFlat = (action?.damageBonus ?: 0) - duelingStrip
                    val baseSubtotal = (baseRolls.sum() + baseFlat).coerceAtLeast(0)

                    val isRaging = sheet.activeConditions.any { it.condition.id.equals("raging", ignoreCase = true) } ||
                        (char.activeModifiers?.any { it.sourceId.equals("rage", ignoreCase = true) } == true)
                    // 2024 PHB: Rage damage applies to ALL Strength weapon/Unarmed Strike attacks (including Thrown STR weapons)
                    if (isRaging && attackAbil == "STR") {
                        val barbLvl = char.classes?.find { it.classId == "barbarian" }?.level ?: 1
                        val rageDmg = if (barbLvl >= 16) 4 else if (barbLvl >= 9) 3 else 2
                        triggeredEffects.add("Rage (Barbarian): +$rageDmg Rage damage automatically included in STR attack!")
                    }
                    if (hasGwmFeat && isHeavyWeapon && !isPamButt) {
                        triggeredEffects.add("Great Weapon Master (Feat): +${sheet.combatStats.proficiencyBonus} Proficiency Bonus included in Heavy weapon damage!")
                    }

                    val displayedDiceCount = if (critDiceForBase) baseSpec.count * 2 else baseSpec.count
                    damageParts.add(
                        DamageBreakdownPart(
                            source = title + (if (useVersatile2H) " (2H)" else ""),
                            diceFormula = "${displayedDiceCount}d${baseSpec.sides}${if (baseFlat != 0) (if (baseFlat > 0) "+$baseFlat" else "$baseFlat") else ""}",
                            rolledValues = baseRolls,
                            flatBonus = baseFlat,
                            subtotal = baseSubtotal,
                            damageType = baseDmgType
                        )
                    )

                    // Piercer Feat: On a Piercing Critical Hit, roll 1 additional weapon damage die
                    val hasPiercerFeat = char.feats?.any { it.id.equals("piercer", ignoreCase = true) } == true
                    if (hasPiercerFeat && isCrit && baseSpec.sides > 1 && baseDmgType.equals("piercing", ignoreCase = true)) {
                        val extraDie = rollDice(DiceSpec(1, baseSpec.sides), isCritical = false, request.diceMode, physicalQueue).toTypedArray()
                        val extraSum = extraDie.sum()
                        damageParts.add(
                            DamageBreakdownPart(
                                source = "Piercer (Extra Crit Die)",
                                diceFormula = "1d${baseSpec.sides}",
                                rolledValues = extraDie,
                                flatBonus = 0,
                                subtotal = extraSum,
                                damageType = "piercing"
                            )
                        )
                        triggeredEffects.add("Piercer (Feat): Critical Hit with Piercing damage! Added +$extraSum (1d${baseSpec.sides}) extra Piercing damage!")
                    }

                    // Slasher Feat: On Slashing Hit / Critical Hit
                    val hasSlasherFeat = char.feats?.any { it.id.equals("slasher", ignoreCase = true) } == true
                    if (hasSlasherFeat && baseDmgType.equals("slashing", ignoreCase = true)) {
                        triggeredEffects.add(
                            if (isCrit) {
                                "Slasher (Feat): Slashing Critical Hit! Target Speed reduced by 10 ft. AND target has Disadvantage on attack rolls until the start of your next turn."
                            } else {
                                "Slasher (Feat): Slashing Hit! Once per turn, reduce target's Speed by 10 ft. until the start of your next turn."
                            }
                        )
                    }

                    // Batch 6: Crusher Feat (Bludgeoning 5 ft. Push & Critical Hit Advantage)
                    val hasCrusherFeat = char.feats?.any { it.id.equals("crusher", ignoreCase = true) } == true
                    if (hasCrusherFeat && baseDmgType.equals("bludgeoning", ignoreCase = true)) {
                        triggeredEffects.add(
                            if (isCrit) {
                                "Crusher (Critical Hit): Move target 5 ft. AND all attack rolls against the target have Advantage until the start of your next turn!"
                            } else {
                                "Crusher (Feat): Bludgeoning Hit! Once per turn, move the target 5 ft. to an unoccupied space."
                            }
                        )
                    }

                    // Batch 6: Epic Boon — Boon of Irresistible Offense (Ignore B/P/S Res + Nat 20 extra damage = max(STR, DEX) score!)
                    val hasIrresistibleOffense = char.feats?.any { it.id.equals("boon-irresistible-offense", ignoreCase = true) } == true
                    if (hasIrresistibleOffense) {
                        if (baseDmgType.lowercase() in setOf("bludgeoning", "piercing", "slashing")) {
                            triggeredEffects.add("Boon of Irresistible Offense: Your $baseDmgType damage ignores Resistance!")
                        }
                        if (chosenD20 == 20) {
                            val topAbilScore = max(char.str, char.dex)
                            damageParts.add(
                                DamageBreakdownPart(
                                    source = "Boon of Irresistible Offense (Nat 20)",
                                    diceFormula = "+$topAbilScore",
                                    rolledValues = emptyArray(),
                                    flatBonus = topAbilScore,
                                    subtotal = topAbilScore,
                                    damageType = baseDmgType
                                )
                            )
                            triggeredEffects.add("Boon of Irresistible Offense (Natural 20): Added +$topAbilScore extra $baseDmgType damage (STR/DEX score)!")
                        }
                    }

                    // Paladin Level 11+ Radiant Strikes (+1d8 Radiant on every melee weapon / unarmed hit)
                    val paladinLvl = char.classes?.find { it.classId == "paladin" }?.level ?: 0
                    if (paladinLvl >= 11 && isMeleeAttack) {
                        val radRolls = rollDice(DiceSpec(1, 8), isCrit, request.diceMode, physicalQueue).toTypedArray()
                        val radSub = radRolls.sum()
                        damageParts.add(
                            DamageBreakdownPart(
                                source = "Radiant Strikes (Paladin Lv 11+)",
                                diceFormula = if (isCrit) "2d8" else "1d8",
                                rolledValues = radRolls,
                                flatBonus = 0,
                                subtotal = radSub,
                                damageType = "radiant"
                            )
                        )
                        triggeredEffects.add("Radiant Strikes (Paladin Lv 11+): Automatically added +$radSub Radiant damage!")
                    }

                    val breakdownStr = action?.breakdown ?: ""
                    var appliedBonusActionSmite = false
                    for (rider in selectedRiders) {
                        // Avoid double-counting auto-applied weapon damage modifiers
                        if (rider.id == "rider-rage" && breakdownStr.contains("Rage (+")) continue
                        if (rider.id == "rider-gwm" && breakdownStr.contains("GWM (+")) continue

                        val riderEligible = when (rider.appliesTo) {
                            "damage", "attack_damage", "weapon_damage" -> true
                            "melee_damage" -> isMeleeAttack
                            "finesse_or_ranged_damage" -> isFinesseOrRanged
                            "heavy_weapon_damage" -> isHeavyWeapon && !isPamButt
                            else -> false
                        }
                        if (riderEligible) {
                            val rIdLower = rider.id.lowercase()
                            if (rIdLower == "rider-stunning-strike") {
                                val kiTracked = sheet.trackedResources.find { it.resource.id.equals("ki-points", ignoreCase = true) }
                                val kiAvail = kiTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                                val kiAlreadyQueued = consumedResources.count { it.equals("ki-points", ignoreCase = true) }
                                if (kiAlreadyQueued + 1 > kiAvail) {
                                    triggeredEffects.add("Insufficient Focus Points for Stunning Strike (0 Focus remaining).")
                                } else {
                                    val wisMod = sheet.abilityScores.find { it.ability.equals("wis", ignoreCase = true) }?.modifier ?: 0
                                    val stunDc = 8 + sheet.combatStats.proficiencyBonus + wisMod
                                    triggeredEffects.add("Stunning Strike (1 Focus, 1/Turn): Target makes CON Save DC $stunDc — Fail: Stunned until start of your next turn; Success: Speed halved & next attack against target has Advantage!")
                                    consumedResources.add("ki-points")
                                }
                                continue
                            }
                            if (rIdLower == "rider-giant-hill") {
                                val gaTracked = sheet.trackedResources.find { it.resource.id.equals("giant-ancestry", ignoreCase = true) }
                                val gaAvail = gaTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                                val gaQueued = consumedResources.count { it.equals("giant-ancestry", ignoreCase = true) }
                                if (gaQueued + 1 > gaAvail) {
                                    triggeredEffects.add("Insufficient Giant Ancestry charges for Hill's Tumble (0 left).")
                                } else {
                                    triggeredEffects.add("Hill's Tumble (Goliath Giant Ancestry): Automatically knocked Large or smaller target Prone!")
                                    consumedResources.add("giant-ancestry")
                                }
                                continue
                            }
                            if (!rider.consumesResourceId.isNullOrBlank()) {
                                val resTracked = sheet.trackedResources.find { it.resource.id.equals(rider.consumesResourceId, ignoreCase = true) }
                                val resAvail = resTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                                val resQueued = consumedResources.count { it.equals(rider.consumesResourceId, ignoreCase = true) }
                                if (resQueued + 1 > resAvail) {
                                    triggeredEffects.add("Insufficient ${resTracked?.resource?.name ?: rider.consumesResourceId} for ${rider.name} (0 left).")
                                    continue
                                }
                            }
                            val isDivineSmiteRider = rIdLower == "rider-divine-smite" || rIdLower == "spell-divine-smite"
                            val isSmiteOrStrikeSpellRider = isDivineSmiteRider || rIdLower in setOf(
                                "spell-searing-smite", "spell-thunderous-smite", "spell-wrathful-smite",
                                "spell-shining-smite", "spell-blinding-smite", "spell-staggering-smite",
                                "spell-banishing-smite", "spell-ensnaring-strike", "spell-hail-of-thorns",
                                "spell-lightning-arrow"
                            )
                            if (isSmiteOrStrikeSpellRider) {
                                if (appliedBonusActionSmite) {
                                    triggeredEffects.add("2024 PHB: Only 1 Bonus Action Smite/Strike spell can be cast per attack (skipped ${rider.name}).")
                                    continue
                                }
                                appliedBonusActionSmite = true
                            }
                            val baseSmiteSlot = rider.consumesSlotLevel ?: 1
                            val effSmiteSlot = if (isSmiteOrStrikeSpellRider) {
                                (request.smiteSlotLevel ?: baseSmiteSlot).coerceAtLeast(baseSmiteSlot)
                            } else baseSmiteSlot
                            val smiteUpcastExtraDice = if (isSmiteOrStrikeSpellRider) (effSmiteSlot - baseSmiteSlot).coerceAtLeast(0) else 0
                            val undeadExtraDice = if (isDivineSmiteRider && request.smiteVsUndeadOrFiend) 1 else 0

                            val rDiceStr = evaluateRiderDice(rider, char)
                            val rawRSpec = parseDice(rDiceStr)

                            // 2024 PHB Rogue Cunning Strike (Lv 5+, max 1; Lv 11+ max 2) & Devious Strikes (Lv 14+)
                            var cunningTradedDice = 0
                            val appliedCunningNames = mutableListOf<String>()
                            if (rIdLower == "rider-sneak-attack" && rawRSpec != null && request.cunningStrikeIds.isNotEmpty()) {
                                val rogueLvl = char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }?.level ?: 0
                                if (rogueLvl >= 5) {
                                    val dexMod = sheet.abilityScores.find { it.ability.equals("dex", ignoreCase = true) }?.modifier ?: 0
                                    val csDc = 8 + sheet.combatStats.proficiencyBonus + dexMod
                                    val maxEffects = if (rogueLvl >= 11) 2 else 1
                                    for (csId in request.cunningStrikeIds.map { it.lowercase() }.distinct()) {
                                        if (appliedCunningNames.size >= maxEffects) break
                                        val entry: Triple<Int, Int, Pair<String, String>>? = when (csId) {
                                            "cunning-poison" -> {
                                                val isAssassin13Plus = char.classes?.any {
                                                    it.classId.equals("rogue", ignoreCase = true) && it.level >= 13 &&
                                                        (it.subclassId?.contains("assassin", ignoreCase = true) == true)
                                                } == true
                                                val envenomText = if (isAssassin13Plus) {
                                                    "CON Save DC $csDc or Poisoned for 1 min + Envenom Weapons (+2d6 Poison damage ignoring Poison Resistance)"
                                                } else {
                                                    "CON Save DC $csDc or Poisoned for 1 min (save ends each turn)"
                                                }
                                                Triple(1, 5, "Poison" to envenomText)
                                            }
                                            "cunning-trip" -> Triple(1, 5, "Trip" to "DEX Save DC $csDc or knocked Prone (Large or smaller)")
                                            "cunning-withdraw" -> Triple(1, 5, "Withdraw" to "Move up to half your Speed without provoking Opportunity Attacks")
                                            "devious-daze" -> Triple(2, 14, "Daze" to "CON Save DC $csDc or on next turn can only Move, take an Action, OR take a Bonus Action")
                                            "devious-obscure" -> Triple(3, 14, "Obscure" to "DEX Save DC $csDc or Blinded until the end of its next turn")
                                            "devious-knock-out" -> Triple(6, 14, "Knock Out" to "CON Save DC $csDc or Unconscious for 1 min (ends on damage or end-of-turn save)")
                                            else -> null
                                        }
                                        if (entry != null && rogueLvl >= entry.second && cunningTradedDice + entry.first <= rawRSpec.count) {
                                            cunningTradedDice += entry.first
                                            appliedCunningNames.add("${entry.third.first} (-${entry.first}d6)")
                                            triggeredEffects.add("Cunning Strike — ${entry.third.first} (-${entry.first}d6): ${entry.third.second}!")
                                        }
                                    }
                                }
                            }

                            val rSpec = when {
                                rawRSpec != null && cunningTradedDice > 0 -> {
                                    val remDice = (rawRSpec.count - cunningTradedDice).coerceAtLeast(0)
                                    if (remDice > 0) DiceSpec(remDice, rawRSpec.sides) else null
                                }
                                rawRSpec != null && (smiteUpcastExtraDice > 0 || undeadExtraDice > 0) ->
                                    DiceSpec(rawRSpec.count + smiteUpcastExtraDice + undeadExtraDice, rawRSpec.sides)
                                else -> rawRSpec
                            }
                            val rFlat = evaluateRiderFlatBonus(rider, sheet)
                            val rRolls = if (rSpec != null) {
                                rollDice(rSpec, isCrit, request.diceMode, physicalQueue).toTypedArray()
                            } else emptyArray()
                            val rSubtotal = (rRolls.sum() + rFlat).coerceAtLeast(0)
                            val displayRiderSource = when {
                                appliedCunningNames.isNotEmpty() -> "Sneak Attack (${appliedCunningNames.joinToString(", ")})"
                                isDivineSmiteRider && undeadExtraDice > 0 -> "Divine Smite (Lvl $effSmiteSlot vs Fiend/Undead)"
                                isSmiteOrStrikeSpellRider && effSmiteSlot > baseSmiteSlot -> "${rider.name.substringBefore("(").trim()} (Lvl $effSmiteSlot)"
                                else -> rider.name
                            }
                            if (rSubtotal > 0 || rSpec != null) {
                                damageParts.add(
                                    DamageBreakdownPart(
                                        source = displayRiderSource,
                                        diceFormula = listOfNotNull(
                                            rSpec?.let { "${if (isCrit) it.count * 2 else it.count}d${it.sides}" },
                                            if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                        ).joinToString(""),
                                        rolledValues = rRolls,
                                        flatBonus = rFlat,
                                        subtotal = rSubtotal,
                                        damageType = rider.damageType?.takeIf { it != "weapon" } ?: baseDmgType
                                    )
                                )
                                triggeredEffects.add("$displayRiderSource (${rider.source.ifBlank { "Rider" }}): Added +$rSubtotal ${rider.damageType?.takeIf { it != "weapon" } ?: baseDmgType} damage!")
                            }
                            val paladinFreeSmiteSlot = if (isDivineSmiteRider && request.useFreeCast && effSmiteSlot == 1) {
                                sheet.spellGrantSlots.find {
                                    it.slotId == "class:paladin:smite:divine-smite" && it.grantsFreeCastPerLongRest && !it.freeCastUsed
                                }
                            } else null
                            if (rider.id == "inv-eldritch-smite") {
                                consumedPact = true
                            } else if (paladinFreeSmiteSlot != null) {
                                consumedFreeCastSlotId = paladinFreeSmiteSlot.slotId
                                triggeredEffects.add("Paladin's Smite (2024 PHB): Used 1/Long Rest Free Cast Divine Smite (0 Spell Slots expended)!")
                            } else if (rider.consumesSlotLevel != null) {
                                consumedSlot = effSmiteSlot
                            }
                            if (!rider.consumesResourceId.isNullOrBlank()) consumedResources.add(rider.consumesResourceId)
                        }
                    }
                }

                // 2024 Weapon Mastery Causal Triggers
                if (!mastery.isNullOrBlank()) {
                    if (mastery.equals("Nick", ignoreCase = true)) {
                        // 2024 PHB: Nick triggers on attacking with a Light weapon regardless of hit or miss
                        if (request.targetId.endsWith(":nick")) {
                            triggeredEffects.add("Weapon Mastery — Nick: Resolved extra Light weapon attack as part of your Attack action (Bonus Action still available!).")
                        } else {
                            triggeredEffects.add("Weapon Mastery — Nick: Make your Light weapon extra attack as part of this Attack action instead of a Bonus Action (once per turn).")
                        }
                    } else if (!isHit && mastery.equals("Graze", ignoreCase = true)) {
                        val grazeDmg = max(0, attackAbilMod)
                        if (grazeDmg > 0) {
                            damageParts.add(
                                DamageBreakdownPart(
                                    source = "$title (Graze Mastery on Miss)",
                                    diceFormula = "+$grazeDmg",
                                    rolledValues = emptyArray(),
                                    flatBonus = grazeDmg,
                                    subtotal = grazeDmg,
                                    damageType = baseDmgType
                                )
                            )
                        }
                        triggeredEffects.add("Weapon Mastery — Graze: Even on a miss, dealt $grazeDmg $baseDmgType damage ($attackAbil mod)!")
                    } else if (isHit) {
                        when (mastery.lowercase()) {
                            "vex" -> triggeredEffects.add("Weapon Mastery — Vex: Hit! You have Advantage on your next attack roll against this target before the end of your next turn.")
                            "topple" -> {
                                val toppleDc = 8 + sheet.combatStats.proficiencyBonus + attackAbilMod
                                triggeredEffects.add("Weapon Mastery — Topple: Hit! Target must succeed on a DC $toppleDc CON Save or fall Prone.")
                            }
                            "sap" -> triggeredEffects.add("Weapon Mastery — Sap: Hit! Target has Disadvantage on its next attack roll before the start of your next turn.")
                            "push" -> triggeredEffects.add("Weapon Mastery — Push: Hit! You can push the target up to 10 ft. straight away (Large or smaller).")
                            "slow" -> triggeredEffects.add("Weapon Mastery — Slow: Hit! Target's Speed is reduced by 10 ft. until the start of your next turn.")
                            "cleave" -> triggeredEffects.add("Weapon Mastery — Cleave: Hit! Make a melee attack against a second creature within 5 ft. (weapon dice damage).")
                            "graze" -> triggeredEffects.add("Weapon Mastery — Graze: Active (deals ${max(0, attackAbilMod)} $attackAbil mod damage on missed attacks).")
                        }
                    }
                }

                val totalDamage = damageParts.sumOf { it.subtotal }
                val dmgBreakdownStr = if (damageParts.isEmpty()) "0 (Miss)" else damageParts.joinToString(" + ") { part ->
                    val rollsText = if (part.rolledValues.isNotEmpty()) "[${part.rolledValues.joinToString("+")}]" else ""
                    val flatText = if (part.flatBonus != 0) (if (part.flatBonus > 0) "+${part.flatBonus}" else "${part.flatBonus}") else ""
                    "${part.source}: $rollsText$flatText (${part.subtotal} ${part.damageType})"
                }
                val hitLabel = if (isCrit) "CRITICAL HIT!" else if (isFumble) "CRITICAL MISS!" else if (!isHit) "MISS ($totalAttack)" else "To Hit: $totalAttack"

                return RollOutcome(
                    rollType = "weapon_attack",
                    targetId = request.targetId,
                    title = "$title Attack",
                    diceMode = request.diceMode,
                    advantageMode = weaponAdv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = isCrit,
                    isCriticalFail = isFumble,
                    toHitOrCheckModifier = hitMod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = totalAttack,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = isHit,
                    damageParts = damageParts.toTypedArray(),
                    totalDamage = totalDamage,
                    consumedSlotLevel = consumedSlot,
                    consumedPactSlot = consumedPact,
                    consumedFreeCastSlotId = consumedFreeCastSlotId,
                    consumedResourceIds = consumedResources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "$hitLabel | Damage: $totalDamage ($dmgBreakdownStr)",
                    summary = "$title: $hitLabel → $totalDamage damage ($dmgBreakdownStr)"
                )
            }

            "spell" -> {
                val matchedAction = sheet.actions.find { it.id == request.targetId }
                val isItemSpell = request.targetId.startsWith("item-spell-")
                val isWandMagicMissiles = request.targetId.equals("item-spell-wand-magic-missiles-magic-missile", ignoreCase = true)
                val itemGrantedSpellId = if (isItemSpell) {
                    char.inventory?.firstNotNullOfOrNull { inv ->
                        val itemIdForMatch = inv.item?.id ?: inv.itemId
                        inv.item?.mechanics?.grantedSpells?.find { gs ->
                            "item-spell-$itemIdForMatch-${gs.spellId}" == request.targetId
                        }?.spellId
                    } ?: if (isWandMagicMissiles) "magic-missile" else null
                } else null
                val lookupSpellId = itemGrantedSpellId ?: request.targetId
                val knownSpell = sheet.knownSpells.find { it.spell.id == lookupSpellId }
                    ?: sheet.availableClassSpells.find { it.id == lookupSpellId }?.let { KnownSpell(spell = it, prepared = true) }
                val spell = knownSpell?.spell
                val title = matchedAction?.name ?: spell?.name ?: request.targetId
                val baseLevel = matchedAction?.spellLevel ?: spell?.level ?: 0
                val matchingGrantSlot = if (!isItemSpell) {
                    sheet.spellGrantSlots.find {
                        it.selectedSpellId == spell?.id && it.grantsFreeCastPerLongRest && !it.freeCastUsed
                    }
                } else null
                val starMapTracked = if (!isItemSpell && spell?.id.equals("guiding-bolt", ignoreCase = true)) {
                    sheet.trackedResources.find { it.resource.id.equals("starry-form", ignoreCase = true) && it.used < it.max }
                } else null
                val usedGrantFreeCast = !isItemSpell && request.useFreeCast && matchingGrantSlot != null
                val usedStarMapFreeCast = !isItemSpell && request.useFreeCast && !usedGrantFreeCast && starMapTracked != null
                if (usedStarMapFreeCast) {
                    consumedD20Resources.add("starry-form")
                    triggeredEffects.add("Star Map (Circle of the Stars): Cast Guiding Bolt without expending a Spell Slot (1 Star Map charge spent)!")
                }
                val isAtWillInvocationSpell = !isItemSpell && knownSpell?.source.equals("invocation_at_will", ignoreCase = true)
                if (isAtWillInvocationSpell) {
                    triggeredEffects.add("Eldritch Invocation (At-Will): Cast ${spell?.name ?: request.targetId} without expending a Spell Slot!")
                }
                val usedFreeCast = usedGrantFreeCast || usedStarMapFreeCast || isAtWillInvocationSpell
                val castSlotLevel = when {
                    baseLevel <= 0 -> 0
                    isWandMagicMissiles -> (request.slotLevel ?: 1).coerceIn(1, 7)
                    isItemSpell || usedFreeCast -> baseLevel
                    else -> (request.slotLevel ?: baseLevel).coerceAtLeast(baseLevel)
                }
                if (isWandMagicMissiles) {
                    val wandInv = sheet.inventoryItems.find { it.item.id.equals("wand-magic-missiles", ignoreCase = true) }
                    val wandCurr = wandInv?.currentUses ?: wandInv?.item?.uses ?: wandInv?.item?.usesMax ?: 0
                    if (wandCurr < castSlotLevel) {
                        triggeredEffects.add("Insufficient Wand of Magic Missiles charges ($wandCurr remaining, $castSlotLevel required for Level $castSlotLevel cast)!")
                        return RollOutcome(
                            rollType = "spell",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "Insufficient Wand Charges ($wandCurr/$castSlotLevel)",
                            summary = "$title failed: requires $castSlotLevel charge(s), only $wandCurr remaining."
                        )
                    }
                    triggeredEffects.add("Wand of Magic Missiles: Expended $castSlotLevel charge(s) to fire ${2 + castSlotLevel} Magic Missile darts!")
                }
                val upcastLevels = if (baseLevel > 0 && (!isItemSpell || isWandMagicMissiles)) (castSlotLevel - baseLevel).coerceAtLeast(0) else 0
                val primaryCastStat = spell?.let { sp ->
                    sheet.spellcastingStats.find { stat ->
                        sp.classes.any { c -> c.equals(stat.classId, ignoreCase = true) } ||
                            (stat.classId in listOf("fighter", "rogue") && sp.classes.any { c -> c.equals("wizard", ignoreCase = true) })
                    }
                } ?: sheet.spellcastingStats.firstOrNull()
                val highestMentalMod = listOf("int", "wis", "cha").maxOf { ab ->
                    sheet.abilityScores.find { it.ability.equals(ab, ignoreCase = true) }?.modifier ?: 0
                }
                val spellAbil = primaryCastStat?.ability ?: matchedAction?.attackAbility ?: "INT"
                val pb = sheet.combatStats.proficiencyBonus
                val spellMod = primaryCastStat?.modifier ?: highestMentalMod
                val spellAtkBonus = matchedAction?.toHitBonus ?: primaryCastStat?.attackBonus ?: (pb + spellMod)
                val spellSaveDc = matchedAction?.saveDC ?: primaryCastStat?.saveDC ?: (8 + pb + spellMod)

                val mech = spell?.mechanics
                val normMech = spell?.let { CombatRules.normalizeSpellActionMechanics(it.id, mech) }
                val actionType = normMech?.actionType
                    ?: mech?.actionType
                    ?: (if (matchedAction?.toHitBonus != null) "attack" else if (matchedAction?.saveDC != null) "save" else if (!matchedAction?.healingDice.isNullOrBlank()) "heal" else "utility")
                val resolvedSaveAbility = normMech?.saveAbility ?: mech?.saveAbility ?: matchedAction?.saveAbility
                val resolvedSaveHalf = normMech?.saveHalfDamage ?: mech?.saveHalfDamage ?: matchedAction?.saveHalfDamage ?: false
                val resolvedConcentration = spell?.isConcentration ?: matchedAction?.isConcentration ?: false

                val isInnateSorcery = sheet.activeConditions.any { it.condition.id.equals("innate-sorcery", ignoreCase = true) } ||
                    (char.activeModifiers?.any { it.sourceId.equals("innate-sorcery", ignoreCase = true) } == true)
                val isSorcererSpell = spell?.classes?.any { it.equals("sorcerer", ignoreCase = true) } == true
                val innateAdv = if (isInnateSorcery && isSorcererSpell && actionType == "attack") {
                    triggeredEffects.add("Innate Sorcery (Sorcerer): Granted Advantage on Sorcerer spell attack roll & +1 Spell Save DC!")
                    "ADVANTAGE"
                } else "NORMAL"
                val (spellCondAdv, spellCondDisadv) = if (actionType == "attack") {
                    resolveAttackConditionAdvDisadv()
                } else {
                    Pair("NORMAL", "NORMAL")
                }
                val spellAdvantage = combineAdvantage(request.advantageMode, innateAdv, riderAdvMode, spellCondAdv, spellCondDisadv)

                val spellIdLower = (spell?.id ?: lookupSpellId).lowercase()
                val isMultiBeamAttack = actionType == "attack" && spellIdLower in setOf("eldritch-blast", "scorching-ray", "steel-wind-strike")
                val isMagicMissile = spellIdLower == "magic-missile"
                val isTimeStop = spellIdLower == "time-stop"

                var d20Rolls: Array<Int> = emptyArray()
                var chosenD20: Int? = null
                var isCrit = false
                var isFumble = false
                var totalAttack: Int? = null
                var isSpellHit: Boolean? = null
                var multiBeamSummaryText: String? = null
                var timeStopExtraTurns: Int? = null

                val wizardCls = char.classes?.find { it.classId == "wizard" }
                val isEvokerPotentCantrip = (wizardCls?.level ?: 0) >= 3 &&
                    (wizardCls?.subclassId?.contains("evoker", ignoreCase = true) == true) &&
                    baseLevel == 0

                val damageParts = mutableListOf<DamageBreakdownPart>()
                var totalHealing = 0
                var totalTempHp = 0
                val isTempHpOnlySpell = spellIdLower in setOf("false-life", "armor-of-agathys", "power-word-fortify", "heroism")

                val elemAdeptElements = char.proficiencies?.featureChoices?.values
                    ?.filter { it.startsWith("elem-adept-") }
                    ?.map { it.removePrefix("elem-adept-").lowercase() }
                    ?.toSet() ?: emptySet()

                if (isMultiBeamAttack) {
                    val beamCount = when (spellIdLower) {
                        "eldritch-blast" -> when {
                            char.level >= 17 -> 4
                            char.level >= 11 -> 3
                            char.level >= 5 -> 2
                            else -> 1
                        }
                        "scorching-ray" -> 3 + upcastLevels
                        "steel-wind-strike" -> 5
                        else -> 1
                    }
                    val beamDice = when (spellIdLower) {
                        "eldritch-blast" -> DiceSpec(1, 10)
                        "scorching-ray" -> DiceSpec(2, 6)
                        "steel-wind-strike" -> DiceSpec(6, 10)
                        else -> DiceSpec(1, 10)
                    }
                    val beamDmgType = when (spellIdLower) {
                        "scorching-ray" -> "fire"
                        else -> "force"
                    }
                    val beamLabel = when (spellIdLower) {
                        "scorching-ray" -> "Ray"
                        "steel-wind-strike" -> "Strike"
                        else -> "Beam"
                    }
                    val oncePerTurnRiderIds = setOf("rider-celestial-revelation", "rider-giant-fire", "rider-giant-frost")
                    val appliedOncePerTurnRiders = mutableSetOf<String>()
                    val physicalD20Queue = ArrayDeque<Int>(request.physicalD20Rolls?.toList() ?: emptyList())
                    val allBeamChosenD20s = mutableListOf<Int>()
                    val beamSummaries = mutableListOf<String>()
                    var hitCount = 0
                    var anyCrit = false

                    val baseFlatFromAction = matchedAction?.damageBonus ?: 0
                    val manualSpellModBonus = if (request.addSpellcastingModToDamage) {
                        triggeredEffects.add("Spellcasting Ability Modifier ($spellAbil): Added +$spellMod to spell damage!")
                        spellMod
                    } else 0
                    val totalFlatPerHit = baseFlatFromAction + manualSpellModBonus

                    for (b in 1..beamCount) {
                        val sliceSize = if (spellAdvantage == "NORMAL") 1 else 2
                        val beamPhysD20: Array<Int> = if (request.diceMode.equals("PHYSICAL", ignoreCase = true) && physicalD20Queue.isNotEmpty()) {
                            val taken = mutableListOf<Int>()
                            repeat(sliceSize) {
                                physicalD20Queue.removeFirstOrNull()?.let { taken.add(it) }
                            }
                            taken.toTypedArray()
                        } else emptyArray()

                        val pair = rollD20(
                            spellAdvantage,
                            request.diceMode,
                            beamPhysD20,
                            hasHalflingLucky,
                            triggeredEffects,
                            overrideNatural20 = (b == 1 && hasStrokeOfLuck)
                        )
                        val bD20 = pair.second
                        val bCrit = bD20 == 20
                        val bFumble = bD20 == 1
                        val bTotal = bD20 + spellAtkBonus + (if (b == 1) riderD20Bonus else 0)
                        val bHit = when {
                            bCrit -> true
                            bFumble -> false
                            request.targetAcOrDc != null -> bTotal >= request.targetAcOrDc
                            else -> true
                        }
                        allBeamChosenD20s.add(bD20)
                        if (bCrit) anyCrit = true
                        if (b == 1) {
                            chosenD20 = bD20
                            totalAttack = bTotal
                        }

                        if (bHit) {
                            hitCount++
                            val rollsMut = rollDice(beamDice, bCrit, request.diceMode, physicalQueue).toMutableList()
                            if (elemAdeptElements.contains(beamDmgType) && beamDice.sides >= 2) {
                                var upgraded = 0
                                for (i in rollsMut.indices) {
                                    if (rollsMut[i] == 1) {
                                        rollsMut[i] = 2
                                        upgraded++
                                    }
                                }
                                if (upgraded > 0) {
                                    triggeredEffects.add("Elemental Adept (${beamDmgType.replaceFirstChar { it.uppercase() }}): Upgraded $upgraded rolled 1(s) to 2(s) on $beamLabel $b!")
                                }
                            }
                            val rolled = rollsMut.toTypedArray()
                            // Agonizing Blast applies to EVERY hitting Eldritch Blast beam; single-roll class bonuses (e.g. Draconic Elemental Affinity on Scorching Ray) apply on the first hitting ray
                            val beamFlat = if (spellIdLower == "eldritch-blast") {
                                totalFlatPerHit
                            } else {
                                if (hitCount == 1) totalFlatPerHit else 0
                            }
                            val beamBaseSub = (rolled.sum() + beamFlat).coerceAtLeast(0)
                            val shownCount = if (bCrit) beamDice.count * 2 else beamDice.count
                            damageParts.add(
                                DamageBreakdownPart(
                                    source = "$beamLabel $b (${if (bCrit) "CRIT! $bTotal" else "Hit $bTotal"})",
                                    diceFormula = "${shownCount}d${beamDice.sides}${if (beamFlat != 0) (if (beamFlat > 0) "+$beamFlat" else "$beamFlat") else ""}",
                                    rolledValues = rolled,
                                    flatBonus = beamFlat,
                                    subtotal = beamBaseSub,
                                    damageType = beamDmgType
                                )
                            )
                            var thisBeamTotal = beamBaseSub

                            // Apply eligible riders: per-hit riders (Hex, Conjure Minor Elementals, Bestow Curse) proc on EVERY hitting beam; 1/Turn riders proc ONLY on the first hitting beam!
                            for (rider in selectedRiders) {
                                if (rider.id.startsWith("mm-", ignoreCase = true)) continue
                                val riderEligible = when (rider.appliesTo) {
                                    "damage", "spell_damage" -> true
                                    "cantrip_damage" -> baseLevel == 0
                                    "attack_damage" -> true
                                    else -> false
                                }
                                if (!riderEligible) continue
                                val rIdLower = rider.id.lowercase()
                                val isOncePerTurn = rIdLower in oncePerTurnRiderIds ||
                                    !rider.consumesResourceId.isNullOrBlank() ||
                                    rider.name.contains("1/Turn", ignoreCase = true)
                                if (isOncePerTurn && !appliedOncePerTurnRiders.add(rIdLower)) continue

                                val rDiceStr = evaluateRiderDice(rider, char)
                                val rSpec = parseDice(rDiceStr)
                                val rFlat = evaluateRiderFlatBonus(rider, sheet)
                                val rRolls = if (rSpec != null) rollDice(rSpec, bCrit, request.diceMode, physicalQueue).toTypedArray() else emptyArray()
                                val rSub = (rRolls.sum() + rFlat).coerceAtLeast(0)
                                if (rSub > 0) {
                                    damageParts.add(
                                        DamageBreakdownPart(
                                            source = if (isOncePerTurn) "${rider.name} ($beamLabel $b • 1/Turn)" else "${rider.name} ($beamLabel $b)",
                                            diceFormula = listOfNotNull(
                                                rSpec?.let { "${if (bCrit) it.count * 2 else it.count}d${it.sides}" },
                                                if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                            ).joinToString(""),
                                            rolledValues = rRolls,
                                            flatBonus = rFlat,
                                            subtotal = rSub,
                                            damageType = rider.damageType ?: beamDmgType
                                        )
                                    )
                                    thisBeamTotal += rSub
                                }
                                if (!rider.consumesResourceId.isNullOrBlank()) {
                                    consumedD20Resources.add(rider.consumesResourceId)
                                }
                            }
                            beamSummaries.add("$beamLabel $b (${if (bCrit) "CRIT $bTotal" else "$bTotal"}): $thisBeamTotal $beamDmgType")
                        } else {
                            beamSummaries.add("$beamLabel $b (MISS $bTotal)")
                        }
                    }

                    d20Rolls = allBeamChosenD20s.toTypedArray()
                    isCrit = anyCrit
                    isFumble = hitCount == 0 && allBeamChosenD20s.all { it == 1 }
                    isSpellHit = hitCount > 0
                    val plural = "${beamLabel.lowercase()}s"
                    multiBeamSummaryText = "$hitCount/$beamCount $plural hit • ${beamSummaries.joinToString(" • ")}"
                    triggeredEffects.add("$title: $multiBeamSummaryText")
                } else if (actionType == "attack") {
                    val pair = rollD20(spellAdvantage, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)
                    d20Rolls = pair.first
                    chosenD20 = pair.second
                    isCrit = chosenD20 == 20
                    isFumble = chosenD20 == 1
                    totalAttack = chosenD20 + spellAtkBonus + riderD20Bonus
                    isSpellHit = when {
                        isCrit -> true
                        isFumble -> false
                        request.targetAcOrDc != null -> totalAttack >= request.targetAcOrDc
                        else -> true
                    }
                }

                val isMissedAttack = actionType == "attack" && isSpellHit == false

                if (isItemSpell) {
                    triggeredEffects.add("Magic Item Spell ($title): Cast via item charges (0 caster Spell Slots expended)!")
                }

                if (isTimeStop) {
                    val tsRolled = rollDice(DiceSpec(1, 4), isCritical = false, request.diceMode, physicalQueue)
                    val extraTurns = tsRolled.sum() + 1
                    timeStopExtraTurns = extraTurns
                    triggeredEffects.add("Time Stop: Rolled 1d4+1 [${tsRolled.joinToString("+")}]+1 → Gained $extraTurns extra turns immediately!")
                }

                // Log any auto-included class/subclass/item spell damage triggers from matchedAction
                if (!isMissedAttack) {
                    matchedAction?.activeTriggers?.filter {
                        it.contains("Agonizing Blast") ||
                            it.contains("Empowered Evocation") ||
                            it.contains("Elemental Affinity") ||
                            it.contains("Radiant Soul") ||
                            it.contains("Potent Spellcasting") ||
                            it.contains("Active/Item Spell Dmg Mod") ||
                            it.contains("Mod included in Damage")
                    }?.forEach { trig ->
                        triggeredEffects.add("Spell Damage Modifier ($trig): Automatically applied!")
                    }
                }

                // Per-Dart Magic Missile (3 + upcast darts of 1d4+1 Force each)
                if (isMagicMissile) {
                    val dartCount = 3 + upcastLevels
                    val rawSeedFlat = mech?.damage?.firstOrNull()?.flatBonus ?: 0
                    val extraGlobalFlat = if (matchedAction != null && !isItemSpell) {
                        (matchedAction.damageBonus - rawSeedFlat).coerceAtLeast(0)
                    } else 0
                    val manualSpellModBonus = if (request.addSpellcastingModToDamage) {
                        triggeredEffects.add("Spellcasting Ability Modifier ($spellAbil): Added +$spellMod to spell damage!")
                        spellMod
                    } else 0
                    for (d in 1..dartCount) {
                        val dartRoll = rollDice(DiceSpec(1, 4), isCritical = false, request.diceMode, physicalQueue).toTypedArray()
                        val flat = 1 + (if (d == 1) extraGlobalFlat + manualSpellModBonus else 0)
                        val sub = dartRoll.sum() + flat
                        damageParts.add(
                            DamageBreakdownPart(
                                source = "Magic Missile — Dart $d",
                                diceFormula = "1d4+$flat",
                                rolledValues = dartRoll,
                                flatBonus = flat,
                                subtotal = sub,
                                damageType = "force"
                            )
                        )
                    }
                    triggeredEffects.add("Magic Missile (Lvl $castSlotLevel): Fired $dartCount auto-hit Force darts (${damageParts.sumOf { it.subtotal }} total Force damage)!")
                }

                // Damage Calculation (Base + Cantrip Scaling + Upcast Scaling + Class/Item/Active Modifiers + Optional SpellMod Toggle + Riders)
                if (!isMultiBeamAttack && !isMagicMissile && !isTimeStop && !isTempHpOnlySpell && (!isMissedAttack || isEvokerPotentCantrip)) {
                    val isTrueStrike = spellIdLower == "true-strike"
                    val effectiveDamageList: List<SpellDamagePart> = if (isTrueStrike) {
                        val weaponDice = matchedAction?.baseDamageDice ?: "1d6"
                        val extraRadDice = when {
                            char.level >= 17 -> "3d6"
                            char.level >= 11 -> "2d6"
                            char.level >= 5 -> "1d6"
                            else -> null
                        }
                        buildList {
                            add(SpellDamagePart(dice = weaponDice, type = "radiant", flatBonus = 0, addSpellMod = true))
                            if (extraRadDice != null) {
                                add(SpellDamagePart(dice = extraRadDice, type = "radiant", flatBonus = 0, addSpellMod = false))
                            }
                        }
                    } else {
                        mech?.damage?.toList()?.takeIf { it.isNotEmpty() }
                            ?: when (spellIdLower) {
                                "conjure-volley" -> listOf(SpellDamagePart(dice = "8d8", type = "force"))
                                "glyph-of-warding" -> listOf(SpellDamagePart(dice = "5d8", type = "elemental"))
                                else -> null
                            }
                            ?: matchedAction?.baseDamageDice?.let { diceStr ->
                                listOf(
                                    SpellDamagePart(
                                        dice = diceStr,
                                        type = matchedAction.damageType ?: "force",
                                        flatBonus = matchedAction.damageBonus,
                                        addSpellMod = false
                                    )
                                )
                            }
                            ?: emptyList()
                    }

                    val perSlot = max(1, mech?.upcast?.perSlotLevel ?: 1)
                    val upcastSteps = if (upcastLevels > 0) upcastLevels / perSlot else 0
                    val effectiveUpcastDiceStr = mech?.upcast?.bonusDice?.takeIf { it.isNotBlank() }
                        ?: if (spellIdLower == "glyph-of-warding") "1d8" else null
                    val upcastSpec = if (upcastSteps > 0 && !effectiveUpcastDiceStr.isNullOrBlank()) parseDice(effectiveUpcastDiceStr) else null
                    val upcastFlatOnce = if (upcastSteps > 0) (mech?.upcast?.bonusFlat ?: 0) * upcastSteps else 0
                    var upcastDiceApplied = false

                    // Batch 5b + Batch 4: Evoker Lv 14+ Overchannel (1st use/LR free; 2nd+ reuse deals (1+reuse)*slotLevel d12 unresistable Necrotic backlash!)
                    val wantsOverchannel = selectedRiders.any { it.id.equals("rider-overchannel", ignoreCase = true) }
                    val isEvoker14Plus = char.classes?.any {
                        it.classId.equals("wizard", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("evoker", ignoreCase = true) == true)
                    } == true
                    val overchannelTracked = sheet.trackedResources.find { it.resource.id.equals("overchannel", ignoreCase = true) }
                    val priorOverchannelUses = overchannelTracked?.used ?: 0
                    val isWizardSpellOrUnscoped = spell?.classes?.isEmpty() != false || spell.classes.any { it.equals("wizard", ignoreCase = true) }
                    val applyOverchannel = wantsOverchannel && isEvoker14Plus && baseLevel in 1..5 && castSlotLevel in 1..5 &&
                        isWizardSpellOrUnscoped && !isMissedAttack && effectiveDamageList.isNotEmpty()
                    if (applyOverchannel) {
                        consumedD20Resources.add("overchannel")
                        if (priorOverchannelUses == 0) {
                            triggeredEffects.add("Overchannel (Evoker Lv 14+): Maximized all spell damage dice!")
                        } else {
                            val backlashCount = (priorOverchannelUses + 1) * castSlotLevel
                            val backlashRolls = rollDice(DiceSpec(backlashCount, 12), isCritical = false, request.diceMode, physicalQueue)
                            val backlashDmg = backlashRolls.sum()
                            triggeredEffects.add("Overchannel (Evoker Lv 14+): Maximized all spell damage dice!")
                            triggeredEffects.add("Overchannel Backlash: Took $backlashDmg unresistable Necrotic self-damage (${backlashCount}d12 [${backlashRolls.joinToString("+")}])!")
                        }
                    } else if (wantsOverchannel && !isMissedAttack) {
                        triggeredEffects.add("Overchannel unavailable (requires Evoker Lv 14+ and Level 1–5 Wizard damage spell).")
                    }

                    effectiveDamageList.forEachIndexed { idx, dmgPart ->
                        val scaledDiceStr = if (!isTrueStrike && baseLevel == 0 && mech != null && mech.cantripScaling.isNotEmpty()) {
                            when {
                                char.level >= 17 -> mech.cantripScaling["17"] ?: dmgPart.dice
                                char.level >= 11 -> mech.cantripScaling["11"] ?: dmgPart.dice
                                char.level >= 5 -> mech.cantripScaling["5"] ?: dmgPart.dice
                                else -> dmgPart.dice
                            }
                        } else {
                            dmgPart.dice
                        }

                        val baseSpec = parseDice(scaledDiceStr)
                        if (baseSpec != null) {
                            // Apply upcast bonus dice ONCE (on primary part idx == 0 when sides match, or as a separate part below)
                            val addUpcastHere = idx == 0 && upcastSpec != null && upcastSpec.sides == baseSpec.sides
                            val upcastBonusDiceCount = if (addUpcastHere) {
                                upcastDiceApplied = true
                                upcastSpec!!.count * upcastSteps
                            } else 0
                            val combinedSpec = DiceSpec(baseSpec.count + upcastBonusDiceCount, baseSpec.sides)
                            val initialRolls = if (applyOverchannel) {
                                MutableList(if (isCrit) combinedSpec.count * 2 else combinedSpec.count) { combinedSpec.sides }
                            } else {
                                rollDice(combinedSpec, isCrit, request.diceMode, physicalQueue).toMutableList()
                            }

                            // Sorcerous Burst (5e 2024): Exploding d8s when rolling an 8 (up to spellMod extra dice)
                            if (spell?.id == "sorcerous-burst" && combinedSpec.sides == 8 && request.diceMode.equals("SIMULATED", ignoreCase = true)) {
                                val maxExtra = max(1, spellMod)
                                var eightCount = initialRolls.count { it == 8 }
                                var extraRolled = 0
                                val extraValues = mutableListOf<Int>()
                                while (eightCount > 0 && extraRolled < maxExtra) {
                                    val ex = Random.nextInt(1, 9)
                                    initialRolls.add(ex)
                                    extraValues.add(ex)
                                    extraRolled++
                                    eightCount--
                                    if (ex == 8) eightCount++
                                }
                                if (extraValues.isNotEmpty()) {
                                    triggeredEffects.add("Sorcerous Burst (Exploding d8s): Rolled 8(s)! Added ${extraValues.size} extra d8 [${extraValues.joinToString("+")}]!")
                                }
                            }

                            // Elemental Adept (Feat): Treat rolled 1s on matching elemental spell damage dice as 2s
                            val elemAdeptElements = char.proficiencies?.featureChoices?.values
                                ?.filter { it.startsWith("elem-adept-") }
                                ?.map { it.removePrefix("elem-adept-").lowercase() }
                                ?.toSet() ?: emptySet()
                            val matchesElemAdept = elemAdeptElements.contains(dmgPart.type.lowercase())
                            if (matchesElemAdept && combinedSpec.sides >= 2) {
                                var upgraded = 0
                                for (i in initialRolls.indices) {
                                    if (initialRolls[i] == 1) {
                                        initialRolls[i] = 2
                                        upgraded++
                                    }
                                }
                                if (upgraded > 0) {
                                    triggeredEffects.add("Elemental Adept (${dmgPart.type.replaceFirstChar { it.uppercase() }}): Treated $upgraded rolled 1(s) as 2(s) and ignores Resistance!")
                                } else {
                                    triggeredEffects.add("Elemental Adept (${dmgPart.type.replaceFirstChar { it.uppercase() }}): Spells ignore Resistance to ${dmgPart.type} damage.")
                                }
                            }

                            val rolled = initialRolls.toTypedArray()

                            // 2024 PHB Chromatic Orb: If any two rolled damage dice show the same number, the orb leaps to another target within 30 ft.!
                            if (spellIdLower == "chromatic-orb" && idx == 0 && !isMissedAttack && rolled.size >= 2 && rolled.size != rolled.distinct().size) {
                                val maxLeaps = max(1, castSlotLevel)
                                triggeredEffects.add("Chromatic Orb Leap (2024 PHB): Matching dice rolled [${rolled.joinToString(", ")}]! The orb leaps to another target within 30 ft. (up to $maxLeaps leap(s))!")
                            }
                            val inherentSpellMod = dmgPart.addSpellMod ||
                                (idx == 0 && spell?.id in setOf("true-strike", "shillelagh", "flame-blade", "spiritual-weapon"))

                            // For primary damage part, matchedAction.damageBonus already includes flatBonus + inherentSpellMod + modSources + class features
                            val baseActionDmgMod = if (idx == 0 && matchedAction != null) {
                                matchedAction.damageBonus
                            } else {
                                dmgPart.flatBonus + (if (inherentSpellMod) spellMod else 0)
                            }
                            val manualSpellModBonus = if (idx == 0 && request.addSpellcastingModToDamage && !inherentSpellMod) {
                                triggeredEffects.add("Spellcasting Ability Modifier ($spellAbil): Added +$spellMod to spell damage!")
                                spellMod
                            } else 0

                            val flat = baseActionDmgMod + (if (idx == 0) upcastFlatOnce else 0) + manualSpellModBonus
                            var sub = (rolled.sum() + flat).coerceAtLeast(0)

                            if (isEvokerPotentCantrip && isMissedAttack) {
                                sub = (sub / 2).coerceAtLeast(0)
                                triggeredEffects.add("Potent Cantrip (Evoker Wizard): Even on a missed attack roll, target takes half damage ($sub)!")
                            }

                            damageParts.add(
                                DamageBreakdownPart(
                                    source = if (upcastLevels > 0 && idx == 0) "$title (Lvl $castSlotLevel)" else title,
                                    diceFormula = "${if (isCrit) combinedSpec.count * 2 else combinedSpec.count}d${combinedSpec.sides}${if (flat != 0) (if (flat > 0) "+$flat" else "$flat") else ""}",
                                    rolledValues = rolled,
                                    flatBonus = flat,
                                    subtotal = sub,
                                    damageType = dmgPart.type
                                )
                            )
                        }
                    }

                    // If upcast bonusDice had a different die size than primary damage part (e.g., 2d8 + 4d6 upcasting +1d8), add as its own part once
                    if (!upcastDiceApplied && upcastSpec != null && upcastSteps > 0) {
                        val upSpecCombined = DiceSpec(upcastSpec.count * upcastSteps, upcastSpec.sides)
                        val upRolled = if (applyOverchannel) {
                            Array(if (isCrit) upSpecCombined.count * 2 else upSpecCombined.count) { upSpecCombined.sides }
                        } else {
                            rollDice(upSpecCombined, isCrit, request.diceMode, physicalQueue).toTypedArray()
                        }
                        val upSub = upRolled.sum().coerceAtLeast(0)
                        val upType = effectiveDamageList.firstOrNull()?.type ?: "force"
                        damageParts.add(
                            DamageBreakdownPart(
                                source = "$title (Upcast Lvl $castSlotLevel)",
                                diceFormula = "${if (isCrit) upSpecCombined.count * 2 else upSpecCombined.count}d${upSpecCombined.sides}",
                                rolledValues = upRolled,
                                flatBonus = 0,
                                subtotal = upSub,
                                damageType = upType
                            )
                        )
                    }

                    // Batch 5b: GOO Warlock Lv 3+ Psychic Spells (convert Enchantment/Illusion spell damage to Psychic)
                    val wantsPsychicSpells = selectedRiders.any { it.id.equals("rider-goo-psychic-spells", ignoreCase = true) }
                    val isGooWarlock3Plus = char.classes?.any {
                        it.classId.equals("warlock", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("greatoldone", ignoreCase = true) == true)
                    } == true
                    val isEnchOrIllSpell = spell?.school.equals("Enchantment", ignoreCase = true) || spell?.school.equals("Illusion", ignoreCase = true)
                    if (wantsPsychicSpells && isGooWarlock3Plus && isEnchOrIllSpell && damageParts.isNotEmpty()) {
                        for (i in damageParts.indices) {
                            damageParts[i] = damageParts[i].copy(damageType = "psychic")
                        }
                        triggeredEffects.add("Psychic Spells (GOO Warlock): Converted damage to Psychic (no V/S components)!")
                    }

                    // Spell Damage Riders (only on hit/save/auto-hit; skip on missed spell attack & Metamagic/special spell riders handled above/below)
                    if (!isMissedAttack) {
                        for (rider in selectedRiders) {
                            if (rider.id.startsWith("mm-", ignoreCase = true) ||
                                rider.id in setOf("rider-overchannel", "rider-goo-psychic-spells")
                            ) continue
                            val riderEligible = when (rider.appliesTo) {
                                "damage", "spell_damage" -> true
                                "cantrip_damage" -> baseLevel == 0
                                "attack_damage" -> actionType == "attack"
                                else -> false
                            }
                            if (riderEligible) {
                                val rDiceStr = evaluateRiderDice(rider, char)
                                val rSpec = parseDice(rDiceStr)
                                val rFlat = evaluateRiderFlatBonus(rider, sheet)
                                val rRolls = if (rSpec != null) rollDice(rSpec, isCrit, request.diceMode, physicalQueue).toTypedArray() else emptyArray()
                                val rSub = (rRolls.sum() + rFlat).coerceAtLeast(0)
                                if (rSub > 0) {
                                    damageParts.add(
                                        DamageBreakdownPart(
                                            source = rider.name,
                                            diceFormula = listOfNotNull(
                                                rSpec?.let { "${if (isCrit) it.count * 2 else it.count}d${it.sides}" },
                                                if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                            ).joinToString(""),
                                            rolledValues = rRolls,
                                            flatBonus = rFlat,
                                            subtotal = rSub,
                                            damageType = rider.damageType ?: (damageParts.firstOrNull()?.damageType ?: "force")
                                        )
                                    )
                                    triggeredEffects.add("${rider.name}: Added +$rSub damage to spell!")
                                }
                                if (!rider.consumesResourceId.isNullOrBlank()) {
                                    consumedD20Resources.add(rider.consumesResourceId)
                                }
                            }
                        }
                    }
                }

                // 2024 Sorcerer Metamagic Options (strict SP budget enforcement across all 10 options!)
                val selectedMmRiders = selectedRiders.filter { it.id.startsWith("mm-", ignoreCase = true) }
                if (selectedMmRiders.isNotEmpty()) {
                    val spTracked = sheet.trackedResources.find { it.resource.id.equals("sorcery-points", ignoreCase = true) }
                    val spAvail = spTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    var spSpent = consumedD20Resources.count { it.equals("sorcery-points", ignoreCase = true) }
                    val chaModSorc = max(1, sheet.abilityScores.find { it.ability.equals("cha", ignoreCase = true) }?.modifier ?: 1)
                    val elementalTypes = setOf("acid", "cold", "fire", "lightning", "poison", "thunder", "elemental")

                    for (mm in selectedMmRiders) {
                        val mmId = mm.id.lowercase()
                        if (mmId == "mm-seeking") continue // Already resolved & SP-counted in pre-roll d20 Adv loop
                        val spCost = if (mmId == "mm-quickened" || mmId == "mm-heightened") 2 else 1
                        if (spSpent + spCost > spAvail) {
                            triggeredEffects.add("Insufficient Sorcery Points for ${mm.name} (requires $spCost SP, only ${(spAvail - spSpent).coerceAtLeast(0)} SP remaining).")
                            continue
                        }
                        repeat(spCost) { consumedD20Resources.add("sorcery-points") }
                        spSpent += spCost

                        when (mmId) {
                            "mm-transmuted" -> {
                                val targetElem = (request.transmutedElement ?: "fire").lowercase()
                                    .takeIf { it in setOf("acid", "cold", "fire", "lightning", "poison", "thunder") } ?: "fire"
                                val elemLabel = targetElem.replaceFirstChar { it.uppercase() }
                                var swappedAny = false
                                for (i in damageParts.indices) {
                                    if (damageParts[i].damageType.lowercase() in elementalTypes) {
                                        damageParts[i] = damageParts[i].copy(damageType = targetElem)
                                        swappedAny = true
                                    }
                                }
                                triggeredEffects.add(
                                    if (swappedAny) "Metamagic — Transmuted Spell (1 SP): Changed elemental damage type to $elemLabel!"
                                    else "Metamagic — Transmuted Spell (1 SP): Selected $elemLabel damage."
                                )
                            }
                            "mm-empowered" -> {
                                if (request.diceMode.equals("SIMULATED", ignoreCase = true) && damageParts.isNotEmpty()) {
                                    var rerollsLeft = chaModSorc
                                    val rerollNotes = mutableListOf<String>()
                                    for (i in damageParts.indices) {
                                        if (rerollsLeft <= 0) break
                                        val p = damageParts[i]
                                        val pSpec = parseDice(p.diceFormula)
                                        val sides = pSpec?.sides ?: continue
                                        if (sides < 4 || p.rolledValues.isEmpty()) continue
                                        val threshold = (sides / 2)
                                        val mutableVals = p.rolledValues.copyOf()
                                        val lowIndices = mutableVals.indices
                                            .filter { mutableVals[it] <= threshold }
                                            .sortedBy { mutableVals[it] }
                                        var changed = false
                                        for (idx in lowIndices) {
                                            if (rerollsLeft <= 0) break
                                            val oldV = mutableVals[idx]
                                            val newV = Random.nextInt(1, sides + 1)
                                            mutableVals[idx] = newV
                                            rerollNotes.add("$oldV→$newV")
                                            rerollsLeft--
                                            changed = true
                                        }
                                        if (changed) {
                                            damageParts[i] = p.copy(
                                                rolledValues = mutableVals,
                                                subtotal = (mutableVals.sum() + p.flatBonus).coerceAtLeast(0)
                                            )
                                        }
                                    }
                                    if (rerollNotes.isNotEmpty()) {
                                        triggeredEffects.add("Metamagic — Empowered Spell (1 SP): Rerolled ${rerollNotes.size} lowest damage dice [${rerollNotes.joinToString(", ")}]!")
                                    } else {
                                        triggeredEffects.add("Metamagic — Empowered Spell (1 SP): Ready to reroll up to $chaModSorc damage dice (all rolls already above average).")
                                    }
                                } else {
                                    triggeredEffects.add("Metamagic — Empowered Spell (1 SP): Reroll up to $chaModSorc spell damage dice and use the new rolls.")
                                }
                            }
                            "mm-quickened" -> triggeredEffects.add("Metamagic — Quickened Spell (2 SP): Changed casting time to 1 Bonus Action (cannot expend another spell slot this turn).")
                            "mm-twinned" -> triggeredEffects.add("Metamagic — Twinned Spell (1 SP): Spell targets +1 additional creature!")
                            "mm-heightened" -> triggeredEffects.add("Metamagic — Heightened Spell (2 SP): Chosen target has Disadvantage on saving throws against this spell!")
                            "mm-subtle" -> triggeredEffects.add("Metamagic — Subtle Spell (1 SP): Cast without Verbal, Somatic, or Material components.")
                            "mm-careful" -> triggeredEffects.add("Metamagic — Careful Spell (1 SP): Up to $chaModSorc chosen allies automatically succeed on the save and take 0 damage (2024 PHB)!")
                            "mm-distant" -> triggeredEffects.add("Metamagic — Distant Spell (1 SP): Doubled spell range (or Touch → 30 ft.)!")
                            "mm-extended" -> triggeredEffects.add("Metamagic — Extended Spell (1 SP): Doubled spell duration${if (resolvedConcentration) " & granted Advantage on Concentration CON saves!" else "!"}")
                        }
                    }
                }

                // Temporary HP Spells (2024 PHB: Grant Temp HP, NEVER heal real HP!)
                when (spellIdLower) {
                    "false-life" -> {
                        val flRolled = rollDice(DiceSpec(2, 4), isCritical = false, request.diceMode, physicalQueue)
                        val flBonus = 4 + (5 * upcastLevels)
                        totalTempHp = max(1, flRolled.sum() + flBonus)
                        triggeredEffects.add("False Life (Lvl $castSlotLevel): Rolled 2d4 [${flRolled.joinToString("+")}] + $flBonus → Granted +$totalTempHp Temporary HP!")
                    }
                    "armor-of-agathys" -> {
                        totalTempHp = 5 * max(1, castSlotLevel)
                        triggeredEffects.add("Armor of Agathys (Lvl $castSlotLevel): Granted +$totalTempHp Temporary HP & $totalTempHp Cold melee retaliation while Temp HP persists!")
                    }
                    "power-word-fortify" -> {
                        totalTempHp = 120
                        triggeredEffects.add("Power Word Fortify: Granted 120 Temporary HP pool!")
                    }
                    "heroism" -> {
                        totalTempHp = max(1, spellMod)
                        triggeredEffects.add("Heroism: Granted +$totalTempHp Temporary HP ($spellAbil mod) & immune to Frightened while concentrating!")
                    }
                }

                // Healing Calculation (+ Healer Feat reroll 1s + Beacon of Hope Max Dice + globalSpellHeal + Life Cleric Disciple of Life)
                val effectiveHealPart: SpellHealingPart? = if (isTempHpOnlySpell) null else (
                    mech?.healing ?: matchedAction?.healingDice?.let { hDice ->
                        SpellHealingPart(dice = hDice, flatBonus = matchedAction.healingBonus, addSpellMod = false)
                    }
                    )
                effectiveHealPart?.let { healPart ->
                    val baseSpec = parseDice(healPart.dice)
                    val perSlotHeal = max(1, mech?.upcast?.perSlotLevel ?: 1)
                    val upcastHealSteps = if (upcastLevels > 0) upcastLevels / perSlotHeal else 0
                    val upcastDiceCount = if (upcastHealSteps > 0 && !mech?.upcast?.bonusDice.isNullOrBlank()) {
                        val upSpec = parseDice(mech?.upcast?.bonusDice)
                        (upSpec?.count ?: 0) * upcastHealSteps
                    } else 0
                    val upcastFlat = if (upcastHealSteps > 0) (mech?.upcast?.bonusFlat ?: 0) * upcastHealSteps else 0
                    val inherentSpellModOnHeal = healPart.addSpellMod ||
                        spell?.id in setOf("cure-wounds", "healing-word", "mass-cure-wounds", "mass-healing-word")
                    // Extract globalSpellHeal (items/active buffs) from matchedAction.healingBonus without double-counting Disciple of Life
                    val globalSpellHeal = if (matchedAction != null && mech?.healing != null && !isItemSpell) {
                        val baseActionDisciple = if (isLifeCleric && baseLevel > 0) (2 + baseLevel) else 0
                        matchedAction.healingBonus - healPart.flatBonus - (if (inherentSpellModOnHeal) spellMod else 0) - baseActionDisciple
                    } else 0
                    // 2024 PHB Disciple of Life, Blessed Healer (Lv 6+), & Supreme Healing (Lv 17+)
                    val lifeClericLvl = char.classes?.find {
                        it.classId.equals("cleric", ignoreCase = true) && it.subclassId?.contains("life", ignoreCase = true) == true
                    }?.level ?: 0
                    val discipleBonus = if (isLifeCleric && baseLevel > 0 && !usedFreeCast && !isItemSpell && !request.isRitualCast) {
                        val b = 2 + castSlotLevel
                        triggeredEffects.add("Disciple of Life (Life Domain Cleric): Added +$b bonus HP to healing spell!")
                        if (lifeClericLvl >= 6) {
                            triggeredEffects.add("Blessed Healer (Life Cleric Lv 6+): You also regain +$b HP when healing another creature!")
                        }
                        b
                    } else 0
                    val flat = healPart.flatBonus + upcastFlat + (if (inherentSpellModOnHeal) spellMod else 0) + globalSpellHeal + discipleBonus
                    val rolled = if (baseSpec != null) {
                        val combined = DiceSpec(baseSpec.count + upcastDiceCount, baseSpec.sides)
                        if (lifeClericLvl >= 17) {
                            triggeredEffects.add("Supreme Healing (Life Cleric Lv 17+): Maximized all healing spell dice (${combined.count}×${combined.sides})!")
                            Array(combined.count) { combined.sides }
                        } else if (hasBeaconOfHope) {
                            triggeredEffects.add("Beacon of Hope (Spell): Maximized all healing dice (${combined.count}×${combined.sides})!")
                            Array(combined.count) { combined.sides }
                        } else {
                            rollDice(
                                combined,
                                isCritical = false,
                                request.diceMode,
                                physicalQueue,
                                rerollOnes = hasHealerFeat,
                                triggeredEffects = triggeredEffects,
                                rerollSourceLabel = "Healer (Origin Feat)"
                            ).toTypedArray()
                        }
                    } else emptyArray()
                    totalHealing = max(1, rolled.sum() + flat)
                    // 2024 PHB Circle of Stars Druid (Starry Form: Chalice): Casting a healing spell using a spell slot restores an extra 1d8 + WIS (2d8 + WIS at Lv 10+)
                    val isStarryChaliceActive = char.proficiencies?.activeCompanionId.equals("starry-chalice", ignoreCase = true)
                    if (isStarryChaliceActive && baseLevel > 0 && !usedFreeCast && !isItemSpell && !request.isRitualCast) {
                        val druidLvlChalice = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }?.level ?: 0
                        val chaliceCount = if (druidLvlChalice >= 10) 2 else 1
                        val wisModChalice = sheet.abilityScores.find { it.ability.equals("wis", ignoreCase = true) }?.modifier ?: 0
                        val chaliceRolled = rollDice(
                            DiceSpec(chaliceCount, 8),
                            isCritical = false,
                            request.diceMode,
                            physicalQueue
                        )
                        val chaliceHeal = max(1, chaliceRolled.sum() + wisModChalice)
                        totalHealing += chaliceHeal
                        triggeredEffects.add(
                            "Starry Form — Chalice (${chaliceCount}d8 + WIS): Bonus healing +$chaliceHeal HP [${chaliceRolled.joinToString("+")}] ${if (wisModChalice >= 0) "+ $wisModChalice" else "- ${-wisModChalice}"}!"
                        )
                    }
                    if (char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true) {
                        val bfConBonus = max(1, sheet.abilityScores.find { it.ability.equals("con", ignoreCase = true) }?.modifier ?: 0)
                        totalHealing += bfConBonus
                        triggeredEffects.add("Boon of Fortitude (Fortified Self): Added +$bfConBonus (CON mod) bonus healing!")
                    }
                }

                // Consume 1/Long Rest Free Cast ONLY when explicitly requested via request.useFreeCast
                val consumedFreeSlotId = if (usedGrantFreeCast) {
                    triggeredEffects.add("${matchingGrantSlot!!.sourceName}: Used 1/Long Rest Free Cast (0 Spell Slots expended)!")
                    matchingGrantSlot.slotId
                } else null

                val totalDamage = damageParts.sumOf { it.subtotal }
                if (spell?.id.equals("vampiric-touch", ignoreCase = true) && totalDamage > 0 && !isMissedAttack && totalHealing == 0) {
                    totalHealing = totalDamage / 2
                    if (totalHealing > 0) {
                        triggeredEffects.add("Vampiric Touch (Life Drain): Self-healed +$totalHealing HP (half of $totalDamage Necrotic damage)!")
                    }
                }
                val consumedSlot = if (baseLevel > 0 && !isItemSpell && !request.isRitualCast && !request.usePactSlot && !usedFreeCast) castSlotLevel else null
                val consumedPact = baseLevel > 0 && !isItemSpell && !request.isRitualCast && request.usePactSlot && !usedFreeCast

                // Batch 5b Refund Heads-Up Banners ONLY (no automatic spell slot mutations!)
                val isDiviner6Plus = char.classes?.any {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("diviner", ignoreCase = true) == true)
                } == true
                if (isDiviner6Plus && spell?.school.equals("Divination", ignoreCase = true) &&
                    (consumedSlot != null || consumedPact) && castSlotLevel >= 2
                ) {
                    val maxRecoverLvl = (castSlotLevel - 1).coerceAtMost(5)
                    triggeredEffects.add("Expert Divination (Heads-Up): You may manually recover 1 expended spell slot of Level $maxRecoverLvl or lower!")
                }
                val isAbjurer10Plus = char.classes?.any {
                    it.classId.equals("wizard", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("abjurer", ignoreCase = true) == true)
                } == true
                if (isAbjurer10Plus && spellIdLower in setOf("counterspell", "dispel-magic")) {
                    triggeredEffects.add("Spell Breaker (Heads-Up): Add +$pb (PB) to ability checks; if Counterspell fails, its slot is not expended (restore manually if needed)!")
                }
                // Batch 6: Epic Boon — Boon of Spell Recall (Heads-Up Banner Only on Lv 1–4 Spell Casts)
                val hasBoonSpellRecall = char.feats?.any { it.id.equals("boon-spell-recall", ignoreCase = true) } == true
                if (hasBoonSpellRecall && (consumedSlot != null || consumedPact) && castSlotLevel in 1..4) {
                    val recallD4 = Random.nextInt(1, 5)
                    if (recallD4 == castSlotLevel) {
                        triggeredEffects.add("Boon of Spell Recall (Heads-Up): Rolled d4($recallD4) == Spell Level $castSlotLevel! This slot is NOT expended (restore manually if desired)!")
                    } else {
                        triggeredEffects.add("Boon of Spell Recall: Rolled d4($recallD4) vs Spell Level $castSlotLevel (slot expended normally).")
                    }
                }
                val summaryParts = mutableListOf<String>()
                summaryParts.add(
                    if (baseLevel > 0) {
                        val tag = when {
                            isItemSpell -> " Item Cast"
                            usedFreeCast -> " Free Cast"
                            request.isRitualCast -> " Ritual"
                            else -> ""
                        }
                        "Cast $title (Lvl $castSlotLevel$tag)"
                    } else {
                        "Cast $title (Cantrip)"
                    }
                )
                if (multiBeamSummaryText != null) {
                    summaryParts.add(multiBeamSummaryText)
                } else if (totalAttack != null) {
                    val riderText = if (riderD20Strings.isNotEmpty()) " + ${riderD20Strings.joinToString(" + ")}" else ""
                    val hitFormula = "d20($chosenD20) + $spellAtkBonus [$spellAbil ${if (spellMod >= 0) "+$spellMod" else "$spellMod"}, PB +$pb]$riderText = $totalAttack"
                    val hitPrefix = when {
                        isCrit -> "CRITICAL HIT ($hitFormula)"
                        isMissedAttack -> "MISS ($hitFormula)"
                        else -> "Spell Attack: $hitFormula"
                    }
                    summaryParts.add(hitPrefix)
                }
                if (timeStopExtraTurns != null) {
                    summaryParts.add("Extra Turns: $timeStopExtraTurns")
                }
                if (resolvedSaveAbility != null) {
                    summaryParts.add("Target Save: DC $spellSaveDc $resolvedSaveAbility [8 + $spellAbil ${if (spellMod >= 0) "+$spellMod" else "$spellMod"} + PB +$pb]${if (resolvedSaveHalf || isEvokerPotentCantrip) " (Half on save)" else ""}")
                }
                if (totalDamage > 0) {
                    val dmgDetail = damageParts.joinToString(" + ") { p ->
                        val rStr = if (p.rolledValues.isNotEmpty()) "[${p.rolledValues.joinToString("+")}]" else ""
                        val fStr = if (p.flatBonus != 0) (if (p.flatBonus > 0) "+${p.flatBonus}" else "${p.flatBonus}") else ""
                        "$rStr$fStr (${p.subtotal} ${p.damageType})"
                    }
                    summaryParts.add("Damage: $totalDamage ($dmgDetail)")
                }
                if (totalHealing > 0) summaryParts.add("Healing: $totalHealing HP")
                if (totalTempHp > 0) summaryParts.add("Temp HP: +$totalTempHp")
                if (resolvedConcentration) summaryParts.add("Concentrating on $title")

                return RollOutcome(
                    rollType = "spell",
                    targetId = request.targetId,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = spellAdvantage,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = isCrit,
                    isCriticalFail = isFumble,
                    toHitOrCheckModifier = if (actionType == "attack") spellAtkBonus else 0,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = totalAttack,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = isSpellHit,
                    saveAbility = resolvedSaveAbility,
                    saveDC = if (resolvedSaveAbility != null) spellSaveDc else null,
                    damageParts = damageParts.toTypedArray(),
                    totalDamage = totalDamage,
                    totalHealing = totalHealing,
                    totalTempHp = totalTempHp,
                    consumedSlotLevel = consumedSlot,
                    consumedPactSlot = consumedPact,
                    consumedFreeCastSlotId = consumedFreeSlotId,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    appliedCondition = mech?.appliesCondition,
                    concentrationSpellId = if (resolvedConcentration) (spell?.id ?: lookupSpellId) else null,
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = summaryParts.joinToString(" • "),
                    summary = summaryParts.joinToString(" • ")
                )
            }

            "concentration", "ongoing" -> {
                val isOngoing = request.rollType == "ongoing" || request.targetId.startsWith("ongoing:")
                val spellId = request.targetId.removePrefix("concentration:").removePrefix("ongoing:")
                val matchedAction = sheet.actions.find {
                    it.id == request.targetId ||
                        it.id == "concentration:$spellId" ||
                        it.id == "ongoing:$spellId"
                }
                val knownSpell = sheet.knownSpells.find { it.spell.id.equals(spellId, ignoreCase = true) }
                val spell = knownSpell?.spell
                val spec = if (isOngoing) null else CombatRules.resolveConcentrationFollowUpSpec(spellId)
                val baseLevel = spell?.level ?: matchedAction?.spellLevel ?: 1
                val castSlotLevel = if (isOngoing) {
                    matchedAction?.spellLevel ?: baseLevel
                } else {
                    (char.proficiencies?.concentrationSlotLevel ?: matchedAction?.spellLevel ?: baseLevel)
                        .coerceAtLeast(baseLevel)
                }
                val title = matchedAction?.name ?: if (isOngoing) "${spell?.name ?: spellId} (Ongoing)" else "${spell?.name ?: spellId} (Concentration)"

                val primaryCastStat = spell?.let { sp ->
                    sheet.spellcastingStats.find { stat ->
                        sp.classes.any { c -> c.equals(stat.classId, ignoreCase = true) } ||
                            (stat.classId in listOf("fighter", "rogue") && sp.classes.any { c -> c.equals("wizard", ignoreCase = true) })
                    }
                } ?: sheet.spellcastingStats.firstOrNull()
                val highestMentalMod = listOf("int", "wis", "cha").maxOf { ab ->
                    sheet.abilityScores.find { it.ability.equals(ab, ignoreCase = true) }?.modifier ?: 0
                }
                val spellAbil = primaryCastStat?.ability ?: matchedAction?.attackAbility ?: "INT"
                val pb = sheet.combatStats.proficiencyBonus
                val spellMod = primaryCastStat?.modifier ?: highestMentalMod
                val spellAtkBonus = matchedAction?.toHitBonus ?: primaryCastStat?.attackBonus ?: (pb + spellMod)
                val spellSaveDc = matchedAction?.saveDC ?: primaryCastStat?.saveDC ?: (8 + pb + spellMod)

                val actionType = spec?.actionType
                    ?: (if (matchedAction?.toHitBonus != null) "attack" else if (matchedAction?.saveDC != null) "save" else if (!matchedAction?.healingDice.isNullOrBlank()) "heal" else "auto_damage")
                val resolvedSaveAbility = spec?.saveAbility ?: matchedAction?.saveAbility
                val resolvedSaveHalf = spec?.saveHalfDamage ?: matchedAction?.saveHalfDamage ?: false

                val isInnateSorcery = sheet.activeConditions.any { it.condition.id.equals("innate-sorcery", ignoreCase = true) } ||
                    (char.activeModifiers?.any { it.sourceId.equals("innate-sorcery", ignoreCase = true) } == true)
                val isSorcererSpell = spell?.classes?.any { it.equals("sorcerer", ignoreCase = true) } == true
                val innateAdv = if (isInnateSorcery && isSorcererSpell && actionType == "attack") {
                    triggeredEffects.add("Innate Sorcery (Sorcerer): Granted Advantage on Sorcerer spell attack roll & +1 Spell Save DC!")
                    "ADVANTAGE"
                } else "NORMAL"
                val (concCondAdv, concCondDisadv) = if (actionType == "attack") {
                    resolveAttackConditionAdvDisadv()
                } else {
                    Pair("NORMAL", "NORMAL")
                }
                val concAdvantage = combineAdvantage(request.advantageMode, innateAdv, riderAdvMode, concCondAdv, concCondDisadv)

                var d20Rolls: Array<Int> = emptyArray()
                var chosenD20: Int? = null
                var isCrit = false
                var isFumble = false
                var totalAttack: Int? = null
                var isHit: Boolean? = null

                if (actionType == "attack") {
                    val pair = rollD20(concAdvantage, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects)
                    d20Rolls = pair.first
                    chosenD20 = pair.second
                    isCrit = chosenD20 == 20
                    isFumble = chosenD20 == 1
                    totalAttack = chosenD20 + spellAtkBonus + riderD20Bonus
                    isHit = when {
                        isCrit -> true
                        isFumble -> false
                        request.targetAcOrDc != null -> totalAttack >= request.targetAcOrDc
                        else -> true
                    }
                }

                val isMissedAttack = actionType == "attack" && isHit == false
                val damageParts = mutableListOf<DamageBreakdownPart>()
                var totalHealing = 0
                var totalTempHp = 0

                if (isOngoing) {
                    triggeredEffects.add("Ongoing Effect (${matchedAction?.castingTime ?: "Ongoing"}): 0 Spell Slots expended; active Concentration untouched.")
                } else {
                    triggeredEffects.add("Active Concentration (${spec?.castingTime ?: matchedAction?.castingTime ?: "Ongoing"}): 0 Spell Slots expended; Concentration maintained.")
                }

                if (!isMissedAttack && actionType != "heal" && actionType != "temp_hp") {
                    val diceStr = if (spec != null) {
                        CombatRules.scaleConcentrationDice(spec, baseLevel, castSlotLevel)
                    } else {
                        matchedAction?.baseDamageDice ?: when (spellId.lowercase()) {
                            "searing-smite" -> "${castSlotLevel.coerceAtLeast(1)}d6"
                            "mordenkainens-faithful-hound" -> "4d8"
                            "cordon-of-arrows" -> "1d6"
                            else -> null
                        }
                    }
                    val dmgType = if (!isOngoing && spellId.equals("dragons-breath", ignoreCase = true)) {
                        char.activeModifiers?.find {
                            it.sourceId.equals("dragons-breath", ignoreCase = true) ||
                                it.modifier.target.equals("dragons_breath_element", ignoreCase = true)
                        }?.modifier?.valueString?.lowercase() ?: spec?.damageType ?: "fire"
                    } else {
                        spec?.damageType ?: matchedAction?.damageType ?: when (spellId.lowercase()) {
                            "searing-smite" -> "fire"
                            "mordenkainens-faithful-hound", "cordon-of-arrows" -> "piercing"
                            else -> "force"
                        }
                    }
                    val baseSpec = parseDice(diceStr)
                    if (baseSpec != null) {
                        val rollsMut = rollDice(baseSpec, isCrit && actionType == "attack", request.diceMode, physicalQueue).toMutableList()
                        // Elemental Adept (Feat): Treat rolled 1s on matching elemental damage dice as 2s
                        val elemAdeptElements = char.proficiencies?.featureChoices?.values
                            ?.filter { it.startsWith("elem-adept-") }
                            ?.map { it.removePrefix("elem-adept-").lowercase() }
                            ?.toSet() ?: emptySet()
                        if (elemAdeptElements.contains(dmgType.lowercase()) && baseSpec.sides >= 2) {
                            var upgraded = 0
                            for (i in rollsMut.indices) {
                                if (rollsMut[i] == 1) {
                                    rollsMut[i] = 2
                                    upgraded++
                                }
                            }
                            if (upgraded > 0) {
                                triggeredEffects.add("Elemental Adept (${dmgType.replaceFirstChar { it.uppercase() }}): Treated $upgraded rolled 1(s) as 2(s)!")
                            }
                        }
                        val rolled = rollsMut.toTypedArray()
                        val flat = if (spec != null) {
                            (if (spec.addSpellMod) spellMod else 0)
                        } else {
                            matchedAction?.damageBonus ?: 0
                        }
                        val sub = (rolled.sum() + flat).coerceAtLeast(0)
                        val diceCountShown = if (isCrit && actionType == "attack") baseSpec.count * 2 else baseSpec.count
                        damageParts.add(
                            DamageBreakdownPart(
                                source = title,
                                diceFormula = "${diceCountShown}d${baseSpec.sides}${if (flat != 0) (if (flat > 0) "+$flat" else "$flat") else ""}",
                                rolledValues = rolled,
                                flatBonus = flat,
                                subtotal = sub,
                                damageType = dmgType
                            )
                        )
                    }

                    // Eligible Spell / Attack Riders on hit/save/auto-damage
                    for (rider in selectedRiders) {
                        val riderEligible = when (rider.appliesTo) {
                            "damage", "spell_damage" -> true
                            "attack_damage" -> actionType == "attack"
                            else -> false
                        }
                        if (riderEligible) {
                            val rDiceStr = evaluateRiderDice(rider, char)
                            val rSpec = parseDice(rDiceStr)
                            val rFlat = evaluateRiderFlatBonus(rider, sheet)
                            val rRolls = if (rSpec != null) rollDice(rSpec, isCrit && actionType == "attack", request.diceMode, physicalQueue).toTypedArray() else emptyArray()
                            val rSub = (rRolls.sum() + rFlat).coerceAtLeast(0)
                            if (rSub > 0) {
                                damageParts.add(
                                    DamageBreakdownPart(
                                        source = rider.name,
                                        diceFormula = listOfNotNull(
                                            rSpec?.let { "${if (isCrit && actionType == "attack") it.count * 2 else it.count}d${it.sides}" },
                                            if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                        ).joinToString(""),
                                        rolledValues = rRolls,
                                        flatBonus = rFlat,
                                        subtotal = rSub,
                                        damageType = rider.damageType ?: dmgType
                                    )
                                )
                                triggeredEffects.add("${rider.name}: Added +$rSub damage!")
                            }
                            if (!rider.consumesResourceId.isNullOrBlank()) {
                                consumedD20Resources.add(rider.consumesResourceId)
                            }
                        }
                    }
                }

                val totalDamage = damageParts.sumOf { it.subtotal }

                // Self-Heal half damage (Vampiric Touch)
                if (spec?.selfHealHalfDamage == true && totalDamage > 0 && !isMissedAttack) {
                    totalHealing = totalDamage / 2
                    if (totalHealing > 0) {
                        triggeredEffects.add("Vampiric Touch (Life Drain): Self-healed +$totalHealing HP (half of $totalDamage Necrotic damage)!")
                    }
                }

                // Direct Healing (Aura of Vitality) & Temp HP (Heroism)
                val healDiceStr = spec?.healingDice ?: matchedAction?.healingDice
                if (actionType == "heal" && !healDiceStr.isNullOrBlank()) {
                    val hSpec = parseDice(healDiceStr)
                    if (hSpec != null) {
                        val rolled = if (hasBeaconOfHope) {
                            triggeredEffects.add("Beacon of Hope (Spell): Maximized all healing dice (${hSpec.count}×${hSpec.sides})!")
                            Array(hSpec.count) { hSpec.sides }
                        } else {
                            rollDice(
                                hSpec,
                                isCritical = false,
                                request.diceMode,
                                physicalQueue,
                                rerollOnes = hasHealerFeat,
                                triggeredEffects = triggeredEffects,
                                rerollSourceLabel = "Healer (Origin Feat)"
                            ).toTypedArray()
                        }
                        totalHealing = max(1, rolled.sum() + (matchedAction?.healingBonus ?: 0))
                        triggeredEffects.add("$title: Restored +$totalHealing HP ([${rolled.joinToString("+")}])!")
                    }
                }
                if (actionType == "temp_hp") {
                    totalTempHp = max(1, spellMod)
                    triggeredEffects.add("$title: Granted +$totalTempHp Temporary HP ($spellAbil mod)!")
                }

                val summaryParts = mutableListOf<String>()
                summaryParts.add("$title (0 Slots)")
                if (totalAttack != null) {
                    val riderText = if (riderD20Strings.isNotEmpty()) " + ${riderD20Strings.joinToString(" + ")}" else ""
                    val hitFormula = "d20($chosenD20) + $spellAtkBonus [$spellAbil]$riderText = $totalAttack"
                    summaryParts.add(
                        when {
                            isCrit -> "CRITICAL HIT ($hitFormula)"
                            isMissedAttack -> "MISS ($hitFormula)"
                            else -> "Spell Attack: $hitFormula"
                        }
                    )
                }
                if (resolvedSaveAbility != null) {
                    summaryParts.add("Target Save: DC $spellSaveDc $resolvedSaveAbility${if (resolvedSaveHalf) " (Half on save)" else ""}")
                }
                if (totalDamage > 0) {
                    val dmgDetail = damageParts.joinToString(" + ") { p ->
                        val rStr = if (p.rolledValues.isNotEmpty()) "[${p.rolledValues.joinToString("+")}]" else ""
                        val fStr = if (p.flatBonus != 0) (if (p.flatBonus > 0) "+${p.flatBonus}" else "${p.flatBonus}") else ""
                        "$rStr$fStr (${p.subtotal} ${p.damageType})"
                    }
                    summaryParts.add("Damage: $totalDamage ($dmgDetail)")
                }
                if (totalHealing > 0) summaryParts.add("Healing: +$totalHealing HP")
                if (totalTempHp > 0) summaryParts.add("Temp HP: +$totalTempHp")

                return RollOutcome(
                    rollType = if (isOngoing) "ongoing" else "concentration",
                    targetId = request.targetId,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = concAdvantage,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = isCrit,
                    isCriticalFail = isFumble,
                    toHitOrCheckModifier = if (actionType == "attack") spellAtkBonus else 0,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = totalAttack,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = isHit,
                    saveAbility = resolvedSaveAbility,
                    saveDC = if (resolvedSaveAbility != null) spellSaveDc else null,
                    damageParts = damageParts.toTypedArray(),
                    totalDamage = totalDamage,
                    totalHealing = totalHealing,
                    totalTempHp = totalTempHp,
                    consumedSlotLevel = null,
                    consumedPactSlot = false,
                    consumedFreeCastSlotId = null,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    concentrationSpellId = null,
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = summaryParts.joinToString(" • "),
                    summary = summaryParts.joinToString(" • ")
                )
            }

            "death_save" -> {
                // 2024 PHB: Paladin's own Aura of Protection is inactive while Unconscious/Incapacitated at 0 HP!
                // Monk Lv 14 Disciplined Survivor grants proficiency in ALL saving throws (including Death Saves).
                // Exhaustion (-2 x level) applies to ALL D20 Tests (including Death Saves).
                // 2024 Durable Feat grants Advantage on Death Saving Throws.
                val monkLvl = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0
                val disciplinedBonus = if (monkLvl >= 14) {
                    val pb = sheet.combatStats.proficiencyBonus
                    triggeredEffects.add("Disciplined Survivor (Monk Lv 14+): +$pb Proficiency Bonus applied to Death Saving Throw!")
                    pb
                } else 0
                val exhPenalty = char.exhaustion * 2
                if (exhPenalty > 0) {
                    triggeredEffects.add("Exhaustion (Lv ${char.exhaustion}): -$exhPenalty penalty applied to Death Saving Throw!")
                }
                val hasDurableFeat = char.feats?.any { it.id.equals("durable", ignoreCase = true) } == true
                val durableAdv = if (hasDurableFeat) {
                    triggeredEffects.add("Durable (2024 Feat): Advantage on Death Saving Throw!")
                    "ADVANTAGE"
                } else "NORMAL"
                val beaconDeathAdv = if (hasBeaconOfHope) {
                    triggeredEffects.add("Beacon of Hope (Spell): Advantage on Death Saving Throw!")
                    "ADVANTAGE"
                } else "NORMAL"
                val foresightDeathAdv = if (hasForesight) {
                    triggeredEffects.add("Foresight (Spell): Advantage on Death Saving Throw!")
                    "ADVANTAGE"
                } else "NORMAL"
                val isChampion18Plus = char.classes?.any {
                    it.classId.equals("fighter", ignoreCase = true) && it.level >= 18 && (it.subclassId?.contains("champion", ignoreCase = true) == true)
                } == true
                val survivorDeathAdv = if (isChampion18Plus) {
                    triggeredEffects.add("Survivor (Champion Lv 18+): Advantage on Death Saving Throw (18–20 counts as a Natural 20)!")
                    "ADVANTAGE"
                } else "NORMAL"
                val deathAdv = combineAdvantage(request.advantageMode, durableAdv, beaconDeathAdv, foresightDeathAdv, survivorDeathAdv, riderAdvMode)

                val deathMod = disciplinedBonus - exhPenalty
                val (d20Rolls, chosenD20) = rollD20(deathAdv, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects, hasStrokeOfLuck)
                val total = chosenD20 + deathMod + riderD20Bonus
                val isNat20 = chosenD20 == 20 || (isChampion18Plus && chosenD20 >= 18)
                val isNat1 = chosenD20 == 1
                val isPass = isNat20 || (!isNat1 && total >= 10)

                when {
                    isNat20 -> triggeredEffects.add("CRITICAL RECOVERY (Natural 20)! You immediately regain 1 HP and wake up!")
                    isNat1 -> triggeredEffects.add("CRITICAL FAILURE (Natural 1)! Counts as 2 Death Save Failures!")
                    isPass -> triggeredEffects.add("Death Save Success ($total vs DC 10)! (+1 Success)")
                    else -> triggeredEffects.add("Death Save Failure ($total vs DC 10)! (+1 Failure)")
                }

                val riderSuffix = if (riderD20Strings.isNotEmpty()) " + ${riderD20Strings.joinToString(" + ")}" else ""
                val modSuffix = when {
                    deathMod > 0 -> " + $deathMod"
                    deathMod < 0 -> " - ${-deathMod}"
                    else -> ""
                }
                val formula = "d20($chosenD20)$modSuffix$riderSuffix = $total vs DC 10"
                val statusLabel = when {
                    isNat20 -> "NAT 20 — REGAIN 1 HP!"
                    isNat1 -> "NAT 1 — 2 FAILURES!"
                    isPass -> "SUCCESS (+1)"
                    else -> "FAILURE (+1)"
                }

                return RollOutcome(
                    rollType = "death_save",
                    targetId = "death_save",
                    title = "Death Saving Throw",
                    diceMode = request.diceMode,
                    advantageMode = deathAdv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = isNat20,
                    isCriticalFail = isNat1,
                    toHitOrCheckModifier = deathMod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    targetAcOrDc = 10,
                    isSuccess = isPass,
                    totalHealing = if (isNat20) 1 else 0,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "$formula ($statusLabel)",
                    summary = "Death Saving Throw: $total ($formula) → $statusLabel"
                )
            }

            "feature" -> {
                val action = sheet.actions.find { it.id == request.targetId || it.name.equals(request.targetId, ignoreCase = true) }
                val title = action?.name ?: request.targetId
                val damageParts = mutableListOf<DamageBreakdownPart>()
                var totalHealing = 0
                var totalTempHp = 0
                val consumedResources = mutableListOf<String>()
                if (request.targetId == "species-breath-weapon") consumedResources.add("breath-weapon")
                if (request.targetId == "species-healing-hands") consumedResources.add("healing-hands")
                fun requireFeatureResource(resId: String, amount: Int, label: String): RollOutcome? {
                    val tr = sheet.trackedResources.find { it.resource.id.equals(resId, ignoreCase = true) }
                    val avail = tr?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (avail < amount) {
                        triggeredEffects.add("Insufficient $label ($avail remaining, $amount required) for $title!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "$avail/$amount $label remaining",
                            summary = "$title failed: insufficient $label ($avail remaining, $amount required)."
                        )
                    }
                    repeat(amount) { consumedResources.add(resId) }
                    return null
                }

                if (request.targetId in setOf("cleric-divine-spark", "cleric-turn-undead", "cleric-life-preserve-life")) {
                    requireFeatureResource("channel-divinity-cleric", 1, "Channel Divinity")?.let { return it }
                    when (request.targetId) {
                        "cleric-divine-spark" -> triggeredEffects.add("Divine Spark (1 Channel Divinity): Apply rolled total as Healing OR Necrotic/Radiant damage (CON Save half)!")
                        "cleric-turn-undead" -> triggeredEffects.add("Turn Undead (1 Channel Divinity): Undead failing WIS Save are Frightened & Incapacitated (and take Sear Undead Radiant damage at Lv 5+)!")
                        "cleric-life-preserve-life" -> {
                            val clericLvlPl = char.classes?.find { it.classId.equals("cleric", ignoreCase = true) }?.level ?: char.level
                            totalHealing = clericLvlPl * 5
                            triggeredEffects.add("Preserve Life (Life Cleric, 1 Channel Divinity): Restores up to $totalHealing HP pool (5 × Cleric Lv) among Bloodied allies within 30 ft.!")
                        }
                    }
                }
                if (request.targetId == "cleric-divine-intervention") {
                    requireFeatureResource("divine-intervention", 1, "Divine Intervention")?.let { return it }
                    triggeredEffects.add("Divine Intervention (Cleric Lv 10+, 1/LR): Cast any Cleric spell of Level 5 or lower without a spell slot or Material components!")
                }
                if (request.targetId in setOf("paladin-divine-sense", "paladin-abjure-foes", "paladin-ancients-natures-wrath", "paladin-glory-peerless-athlete")) {
                    requireFeatureResource("channel-divinity-paladin", 1, "Channel Divinity")?.let { return it }
                    when (request.targetId) {
                        "paladin-divine-sense" -> triggeredEffects.add("Divine Sense (1 Channel Divinity): Detect Celestials, Fiends, and Undead within 60 ft. for 10 minutes!")
                        "paladin-abjure-foes" -> triggeredEffects.add("Abjure Foes (1 Channel Divinity): Targets failing WIS Save are Frightened and limited to 1 Move/Action/BA per turn!")
                        "paladin-ancients-natures-wrath" -> triggeredEffects.add("Nature's Wrath (1 Channel Divinity): Creatures within 15 ft. failing STR Save are Restrained!")
                        "paladin-glory-peerless-athlete" -> triggeredEffects.add("Peerless Athlete (1 Channel Divinity): Activated 1-hour Advantage on Athletics & Acrobatics checks (+10 ft. jump)!")
                    }
                }
                if (request.targetId == "paladin-lay-on-hands-cure") {
                    requireFeatureResource("lay-on-hands", 5, "Lay on Hands")?.let { return it }
                    val palLvlCure = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
                    triggeredEffects.add(
                        if (palLvlCure >= 14) "Lay on Hands — Restoring Touch (5 pts): Cleared Poisoned/Blinded/Charmed/Deafened/Frightened/Paralyzed/Stunned!"
                        else "Lay on Hands (5 pts): Cleared the Poisoned condition!"
                    )
                }

                if (request.targetId == "warlock-fiend-hurl-through-hell") {
                    val hthTracked = sheet.trackedResources.find { it.resource.id.equals("hurl-through-hell", ignoreCase = true) }
                    if (hthTracked != null && hthTracked.used < hthTracked.max) {
                        consumedResources.add("hurl-through-hell")
                        triggeredEffects.add("Hurl Through Hell (Fiend Lv 14+, 1/LR): CHA Save or banished through the Lower Planes taking 8d10 Psychic damage!")
                    } else {
                        val pactAvail = (sheet.spellSlots.pactSlots - char.usedPactSlots).coerceAtLeast(0)
                        if (pactAvail >= 1) {
                            triggeredEffects.add("Hurl Through Hell (Fiend Lv 14+, 1 Pact Slot): Expended 1 Pact Magic slot → CHA Save vs 8d10 Psychic damage!")
                        } else {
                            requireFeatureResource("hurl-through-hell", 1, "Hurl Through Hell (or Pact Slot)")?.let { return it }
                        }
                    }
                }
                if (request.targetId == "warlock-archfey-beguiling-reaction") {
                    triggeredEffects.add("Beguiling Defenses (Archfey Lv 10+, Reaction): WIS Save vs 2d10 Psychic damage!")
                }
                if (request.targetId == "wizard-abjurer-projected-ward") {
                    triggeredEffects.add("Projected Ward (Abjurer Lv 6+, Reaction): Projected Arcane Ward to absorb ally damage within 30 ft.!")
                }
                if (request.targetId == "wizard-diviner-third-eye") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("the-third-eye", ignoreCase = true) } == true
                    if (!wasOn) {
                        requireFeatureResource("the-third-eye", 1, "The Third Eye")?.let { return it }
                        triggeredEffects.add("The Third Eye (Diviner Lv 10+, 1/SR): Activated 120 ft. Darkvision (or Greater Comprehension / See Invisibility) until next Rest!")
                    } else {
                        triggeredEffects.add("The Third Eye: Ended.")
                    }
                }
                if (request.targetId == "wizard-illusionist-illusory-reality") {
                    triggeredEffects.add("Illusory Reality (Illusionist Lv 14+, Bonus Action): Made one inanimate nonmagical Illusion object real for 1 minute!")
                }

                if (request.targetId in setOf("paladin-devotion-holy-nimbus", "paladin-glory-living-legend", "paladin-ancients-elder-champion", "paladin-vengeance-avenging-angel")) {
                    val modSrc = when (request.targetId) {
                        "paladin-devotion-holy-nimbus" -> "holy-nimbus"
                        "paladin-glory-living-legend" -> "living-legend"
                        "paladin-ancients-elder-champion" -> "elder-champion"
                        else -> "avenging-angel"
                    }
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals(modSrc, ignoreCase = true) } == true
                    if (!wasOn) {
                        requireFeatureResource("paladin-capstone", 1, "Paladin Lv 20 Capstone")?.let { return it }
                        when (request.targetId) {
                            "paladin-devotion-holy-nimbus" -> triggeredEffects.add("Holy Nimbus (Devotion Lv 20): Activated 30 ft. bright sunlight aura (PB+CHA Radiant/turn & Adv on saves vs Fiends/Undead)!")
                            "paladin-glory-living-legend" -> triggeredEffects.add("Living Legend (Glory Lv 20): Activated 10-min Advantage on all CHA checks, 1/turn Miss→Hit, and Reaction Save Reroll!")
                            "paladin-ancients-elder-champion" -> {
                                totalHealing = 10
                                triggeredEffects.add("Elder Champion (Ancients Lv 20): Activated! Regained +10 HP, 1-Action Paladin spells are Bonus Actions, and enemies have Save Disadvantage!")
                            }
                            "paladin-vengeance-avenging-angel" -> triggeredEffects.add("Avenging Angel (Vengeance Lv 20): Sprouted wings (60 ft. Fly Speed) & 30 ft. Frighten Aura!")
                        }
                    } else {
                        triggeredEffects.add("$title: Ended.")
                    }
                }
                if (request.targetId == "druid-sea-wrath-of-the-sea") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("wrath-of-the-sea", ignoreCase = true) } == true
                    if (!wasOn) {
                        requireFeatureResource("wild-shape", 1, "Wild Shape")?.let { return it }
                        triggeredEffects.add("Wrath of the Sea (1 Wild Shape): Activated 10-minute oceanic emanation (grants Stormborn Fly Speed at Druid Lv 10+)!")
                    } else {
                        triggeredEffects.add("Wrath of the Sea (Bonus Action Lash): Target makes CON Save or takes Cold damage & pushed 15 ft.!")
                    }
                }
                if (request.targetId == "druid-moon-moonlight-step") {
                    requireFeatureResource("moonlight-step", 1, "Moonlight Step")?.let { return it }
                    triggeredEffects.add("Moonlight Step (Moon Druid Lv 10+): Teleported 30 ft. and queued Advantage on your next attack roll!")
                }
                if (request.targetId == "druid-archdruid-nature-magician") {
                    requireFeatureResource("nature-magician", 1, "Nature Magician")?.let { return it }
                    requireFeatureResource("wild-shape", 1, "Wild Shape")?.let { return it }
                    triggeredEffects.add("Nature Magician (Archdruid Lv 20): Converted 1 Wild Shape use to recover an expended Level 1–2 Spell Slot!")
                }

                if (request.targetId == "sorcerer-wild-magic-surge") {
                    val tidesTracked = sheet.trackedResources.find { it.resource.id.equals("tides-of-chaos", ignoreCase = true) }
                    val tidesExpended = tidesTracked != null && tidesTracked.used > 0
                    val checkRoll = if (request.diceMode.equals("PHYSICAL", ignoreCase = true) && request.physicalD20Rolls.isNotEmpty()) {
                        request.physicalD20Rolls[0].coerceIn(1, 20)
                    } else {
                        Random.nextInt(1, 21)
                    }
                    // 2024 PHB: Wild Magic Surge triggers on a 20 on 1d20 (or automatically if Tides of Chaos is expended)
                    val surgeTriggered = tidesExpended || checkRoll == 20
                    if (surgeTriggered) {
                        val d100 = if (request.diceMode.equals("PHYSICAL", ignoreCase = true) && physicalQueue.isNotEmpty()) {
                            physicalQueue.removeAt(0).coerceIn(1, 100)
                        } else {
                            Random.nextInt(1, 101)
                        }
                        val surgeDesc = when (d100) {
                            in 1..4 -> "Roll on Wild Magic Surge table at start of each turn for 1 minute"
                            in 5..8 -> "A creature within 30 ft. becomes a potted plant or spectral butterfly appears"
                            in 9..12 -> "Cast Magic Missile as a 5th-level spell"
                            in 13..16 -> "Height changes randomly by 1d10 inches"
                            in 17..20 -> "Cast Confusion centered on yourself"
                            in 21..24 -> "Regain 5 HP at the start of each turn for 1 minute"
                            in 25..28 -> "Grow a beard of feathers until you sneeze"
                            in 29..32 -> "Cast Grease centered on yourself"
                            in 33..36 -> "Creatures have Disadvantage on saving throws against your next spell this minute"
                            in 37..40 -> "Skin turns vibrant blue (Remove Curse ends)"
                            in 41..44 -> "Third eye appears on forehead (Advantage on Perception for 1 min)"
                            in 45..48 -> "Spells with 1 Action casting time become 1 Bonus Action for 1 minute"
                            in 49..52 -> "Teleport up to 60 ft. to an unoccupied space you can see"
                            in 53..56 -> "Transported to Astral Plane until end of next turn"
                            in 57..60 -> "Maximize damage of your next damaging spell within 1 minute"
                            in 61..64 -> "Age changes by 1d10 years"
                            in 65..68 -> "1d6 Flumphs appear within 60 ft. for 1 minute"
                            in 69..72 -> "Regain 2d10 Hit Points"
                            in 73..76 -> "Turn into a potted plant until start of next turn"
                            in 77..80 -> "For 1 minute, teleport up to 20 ft. as a Bonus Action each turn"
                            in 81..84 -> "Cast Levitate on yourself"
                            in 85..88 -> "Unicorn appears within 5 ft. for 1 minute"
                            in 89..92 -> "Can't speak for 1 minute; pink bubbles float out instead"
                            in 93..96 -> "Spectral shield floats nearby (+2 AC & Magic Missile immunity for 1 min)"
                            else -> "Regain all expended Sorcery Points!"
                        }
                        triggeredEffects.add(
                            "Wild Magic Surge TRIGGERED (${if (tidesExpended) "Tides of Chaos Auto-Surge" else "d20 = 20"})! Rolled d100 = $d100: $surgeDesc" +
                                if (tidesExpended) " • Recharged Tides of Chaos!" else ""
                        )
                    } else {
                        triggeredEffects.add("Wild Magic Surge Check: Rolled d20 = $checkRoll (Surge triggers on 20 or when Tides of Chaos is expended) — No Surge.")
                    }
                }
                if (request.targetId == "sorcerer-bend-luck") {
                    requireFeatureResource("sorcery-points", 1, "Sorcery Points")?.let { return it }
                    triggeredEffects.add("Bend Luck (Wild Magic Lv 6+, 1 Sorcery Point): Apply rolled 1d4 as a bonus or penalty to another creature's D20 Test!")
                }
                if (request.targetId == "sorcerer-dragon-wings") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("dragon-wings", ignoreCase = true) } == true
                    if (!wasOn) {
                        val dwTracked = sheet.trackedResources.find { it.resource.id.equals("dragon-wings", ignoreCase = true) }
                        if (dwTracked != null && dwTracked.used < dwTracked.max) {
                            consumedResources.add("dragon-wings")
                            triggeredEffects.add("Dragon Wings (Draconic Lv 14+, 1/LR): Sprouted wings gaining 60 ft. Fly Speed for 1 hour!")
                        } else {
                            requireFeatureResource("sorcery-points", 3, "Sorcery Points")?.let { return it }
                            triggeredEffects.add("Dragon Wings (Draconic Lv 14+, 3 Sorcery Points): Sprouted wings gaining 60 ft. Fly Speed for 1 hour!")
                        }
                    } else {
                        triggeredEffects.add("Dragon Wings: Dismissed.")
                    }
                }
                if (request.targetId == "sorcerer-trance-of-order") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("trance-of-order", ignoreCase = true) } == true
                    if (!wasOn) {
                        val toTracked = sheet.trackedResources.find { it.resource.id.equals("trance-of-order", ignoreCase = true) }
                        if (toTracked != null && toTracked.used < toTracked.max) {
                            consumedResources.add("trance-of-order")
                            triggeredEffects.add("Trance of Order (Clockwork Lv 14+, 1/LR): Activated 1-minute d20 floor (1..9 → 10) & anti-Advantage!")
                        } else {
                            requireFeatureResource("sorcery-points", 5, "Sorcery Points")?.let { return it }
                            triggeredEffects.add("Trance of Order (Clockwork Lv 14+, 5 Sorcery Points): Activated 1-minute d20 floor (1..9 → 10) & anti-Advantage!")
                        }
                    } else {
                        triggeredEffects.add("Trance of Order: Ended.")
                    }
                }

                if (request.targetId == "monk-slow-fall") {
                    val monkLvlSf = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: char.level
                    val red = monkLvlSf * 5
                    triggeredEffects.add("Slow Fall (Monk Lv $monkLvlSf, Reaction): Reduced incoming falling damage by $red HP!")
                }
                if (request.targetId == "monk-self-restoration") {
                    triggeredEffects.add("Self-Restoration (Monk Lv 10+, 0 Focus): Removed Charmed, Frightened, and Poisoned conditions!")
                }
                if (request.targetId == "monk-superior-defense") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("superior-defense", ignoreCase = true) } == true
                    if (!wasOn) {
                        requireFeatureResource("ki-points", 3, "Focus Points")?.let { return it }
                        triggeredEffects.add("Superior Defense (Monk Lv 18+, 3 Focus): Activated 1-minute Resistance to all damage except Force!")
                    } else {
                        triggeredEffects.add("Superior Defense: Ended.")
                    }
                }
                if (request.targetId == "monk-hand-of-healing") {
                    requireFeatureResource("ki-points", 1, "Focus Points")?.let { return it }
                    val monkLvlHh = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 3
                    triggeredEffects.add(
                        if (monkLvlHh >= 6) "Hand of Healing + Physician's Touch (1 Focus): Restored HP & cleared Blinded/Deafened/Paralyzed/Poisoned/Stunned!"
                        else "Hand of Healing (Mercy Monk, 1 Focus): Restored HP!"
                    )
                }
                if (request.targetId == "monk-elemental-burst") {
                    requireFeatureResource("ki-points", 2, "Focus Points")?.let { return it }
                    triggeredEffects.add("Elemental Burst (Warrior of the Elements, 2 Focus): 20 ft. sphere within 120 ft. — DEX Save (half damage)!")
                }
                if (request.targetId == "monk-quivering-palm") {
                    requireFeatureResource("ki-points", 4, "Focus Points")?.let { return it }
                    triggeredEffects.add("Quivering Palm (Open Hand Lv 17+, 4 Focus): CON Save vs 10d12 Force damage (half on save)!")
                }
                if (request.targetId == "rogue-cunning-action") {
                    triggeredEffects.add("Cunning Action (Rogue Lv 2+, Bonus Action): Took Dash, Disengage, or Hide!")
                }
                if (request.targetId == "rogue-steady-aim") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("steady-aim", ignoreCase = true) } == true
                    triggeredEffects.add(
                        if (wasOn) "Steady Aim: Cancelled."
                        else "Steady Aim (Rogue Lv 3+, Bonus Action): Speed 0 this turn → Advantage on your next attack roll!"
                    )
                }
                if (request.targetId == "rogue-uncanny-dodge") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("uncanny-dodge", ignoreCase = true) } == true
                    triggeredEffects.add(
                        if (wasOn) "Uncanny Dodge: Cancelled."
                        else "Uncanny Dodge (Rogue Lv 5+, Reaction): Halving the next incoming attack damage!"
                    )
                }
                if (request.targetId in setOf("maneuver-parry", "maneuver-rally", "maneuver-evasive-footwork", "maneuver-bait-and-switch", "maneuver-commanders-strike")) {
                    requireFeatureResource("superiority-dice", 1, "Superiority Dice")?.let { return it }
                    when (request.targetId) {
                        "maneuver-parry" -> triggeredEffects.add("Maneuver — Parry (1 Superiority Die): Reduced incoming melee damage by rolled Superiority Die + DEX!")
                        "maneuver-rally" -> triggeredEffects.add("Maneuver — Rally (1 Superiority Die): Granted rolled Superiority Die + ½ Fighter Lv Temporary HP to ally/self!")
                        "maneuver-evasive-footwork" -> triggeredEffects.add("Maneuver — Evasive Footwork (1 Superiority Die): Disengaged & added rolled Superiority Die to AC until next turn!")
                        "maneuver-bait-and-switch" -> triggeredEffects.add("Maneuver — Bait and Switch (1 Superiority Die): Swapped spaces with adjacent ally & added rolled Superiority Die to AC!")
                        "maneuver-commanders-strike" -> triggeredEffects.add("Maneuver — Commander's Strike (1 Superiority Die): Ally makes a Reaction weapon attack adding rolled Superiority Die to damage!")
                    }
                }

                if (request.targetId == "monk-deflect-redirect" || request.targetId == "shadow-arts-darkness") {
                    val kiTracked = sheet.trackedResources.find { it.resource.id.equals("ki-points", ignoreCase = true) }
                    val kiAvail = kiTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (kiAvail < 1) {
                        triggeredEffects.add("Insufficient Focus Points (0 remaining) for $title!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0 Focus Points remaining",
                            summary = "$title failed: 0 Focus Points remaining."
                        )
                    }
                    consumedResources.add("ki-points")
                    if (request.targetId == "shadow-arts-darkness") {
                        triggeredEffects.add("Shadow Arts: Darkness (1 Focus): Cast 15-ft. Sphere of Darkness without components — you can see through your own Darkness!")
                    }
                }
                if (request.targetId == "bard-cutting-words") {
                    val biTracked = sheet.trackedResources.find { it.resource.id.equals("bardic-inspiration", ignoreCase = true) }
                    val biAvail = biTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (biAvail < 1) {
                        triggeredEffects.add("Insufficient Bardic Inspiration (0 remaining) for Cutting Words!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0 Bardic Inspiration remaining",
                            summary = "$title failed: 0 Bardic Inspiration remaining."
                        )
                    }
                    consumedResources.add("bardic-inspiration")
                }
                if (request.targetId == "light-radiance-of-the-dawn") {
                    val cdTracked = sheet.trackedResources.find { it.resource.id.equals("channel-divinity-cleric", ignoreCase = true) }
                    val cdAvail = cdTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (cdAvail < 1) {
                        triggeredEffects.add("Insufficient Channel Divinity (0 remaining) for Radiance of the Dawn!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0 Channel Divinity remaining",
                            summary = "$title failed: 0 Channel Divinity remaining."
                        )
                    }
                    consumedResources.add("channel-divinity-cleric")
                }
                if (request.targetId == "celestial-searing-vengeance") {
                    val svUsed = (char.usedSpellSlots?.slots?.get("free:searing-vengeance") ?: 0) > 0
                    if (svUsed) {
                        triggeredEffects.add("Searing Vengeance has already been used this Long Rest!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0/1 Searing Vengeance remaining (Long Rest)",
                            summary = "$title unavailable: already used this Long Rest."
                        )
                    }
                    totalHealing = max(1, char.hpMax / 2)
                    triggeredEffects.add("Searing Vengeance (Celestial Lv 14+, 1/LR): Regained +$totalHealing HP (½ Max HP), stood up, and unleashed Radiant AoE (Blinding enemies within 30 ft.)!")
                }
                if (request.targetId == "warlock-fiendish-vigor") {
                    totalTempHp = 12
                    triggeredEffects.add("Fiendish Vigor (Eldritch Invocation, At-Will): Cast False Life for maximum roll → Granted 12 Temporary HP!")
                }
                if (request.targetId == "champion-heroic-warrior") {
                    triggeredEffects.add("Heroic Warrior (Champion Lv 10+): Granted yourself Heroic Inspiration at the start of your turn!")
                }
                if (request.targetId == "champion-survivor-heal") {
                    val bloodiedCap = char.hpMax / 2
                    if (char.hpCurrent in 1..bloodiedCap) {
                        val conModSurv = sheet.abilityScores.find { it.ability.equals("con", ignoreCase = true) }?.modifier ?: 0
                        totalHealing = max(1, action?.healingBonus ?: (5 + conModSurv))
                        triggeredEffects.add("Survivor: Heroic Rally (Champion Lv 18+): Bloodied (${char.hpCurrent}/${char.hpMax} HP) → Regained +$totalHealing HP (5 + CON)!")
                    } else {
                        triggeredEffects.add("Survivor: Heroic Rally requires being Bloodied (1 to $bloodiedCap HP; currently ${char.hpCurrent}/${char.hpMax} HP).")
                    }
                }
                if (request.targetId == "boon-escape-artist") {
                    triggeredEffects.add("Boon of Speed — Escape Artist (Bonus Action): Took the Disengage action and ended Grappled & Restrained conditions!")
                }
                if (request.targetId == "boon-shadowy-form") {
                    val wasOn = char.activeModifiers?.any { it.sourceId.equals("shadowy-form", ignoreCase = true) } == true
                    triggeredEffects.add(
                        if (wasOn) "Boon of the Night Spirit: Ended Shadowy Form."
                        else "Boon of the Night Spirit — Shadowy Form (Bonus Action): Invisible in Dim Light/Darkness + Resistance to all damage except Psychic & Radiant!"
                    )
                }
                if (request.targetId in setOf("species-stones-endurance", "species-storms-thunder", "species-clouds-jaunt")) {
                    val gaTracked = sheet.trackedResources.find { it.resource.id.equals("giant-ancestry", ignoreCase = true) }
                    val gaAvail = gaTracked?.let { (it.max - it.used).coerceAtLeast(0) } ?: Int.MAX_VALUE
                    if (gaAvail < 1) {
                        triggeredEffects.add("Insufficient Giant Ancestry uses (0 remaining) for $title!")
                        return RollOutcome(
                            rollType = "feature",
                            targetId = request.targetId,
                            title = title,
                            diceMode = request.diceMode,
                            advantageMode = effectiveAdvantage,
                            isSuccess = false,
                            triggeredEffects = triggeredEffects.toTypedArray(),
                            detailedFormula = "0 Giant Ancestry uses remaining",
                            summary = "$title failed: 0 Giant Ancestry uses remaining."
                        )
                    }
                    consumedResources.add("giant-ancestry")
                    if (request.targetId == "species-clouds-jaunt") {
                        triggeredEffects.add("Cloud's Jaunt (Goliath Giant Ancestry): Teleported up to 30 ft. to an unoccupied space you can see!")
                    }
                }
                if (request.targetId == "species-inner-radiance-aura") {
                    val auraDmg = sheet.combatStats.proficiencyBonus
                    damageParts.add(
                        DamageBreakdownPart(
                            source = "Inner Radiance Aura (10 ft.)",
                            diceFormula = "+$auraDmg",
                            rolledValues = emptyArray(),
                            flatBonus = auraDmg,
                            subtotal = auraDmg,
                            damageType = "radiant"
                        )
                    )
                    triggeredEffects.add("Inner Radiance (Aasimar Celestial Revelation): Dealt $auraDmg Radiant damage to every creature within 10 ft. at the end of your turn!")
                }
                if (request.targetId == "fiend-dark-ones-blessing") {
                    totalTempHp = max(1, action?.damageBonus ?: 1)
                    triggeredEffects.add("Dark One's Blessing (Fiend Patron): Granted +$totalTempHp Temporary HP upon reducing an enemy within 10 ft. to 0 HP!")
                }

                if (!action?.baseDamageDice.isNullOrBlank()) {
                    val spec = parseDice(action!!.baseDamageDice)
                    if (spec != null) {
                        val rolled = rollDice(spec, isCritical = false, request.diceMode, physicalQueue).toTypedArray()
                        val flat = action.damageBonus
                        val sub = max(1, rolled.sum() + flat)
                        val dType = action.damageType ?: "fire"
                        if (request.targetId == "world-tree-vitality" || request.targetId == "maneuver-rally") {
                            totalTempHp = sub
                            if (request.targetId == "world-tree-vitality") {
                                triggeredEffects.add("Vitality of the Tree (World Tree Barbarian): Rolled ${spec.count}d${spec.sides} [${rolled.joinToString("+")}] → Granted +$sub Temporary HP to an ally within 10 ft.!")
                            }
                        } else {
                            damageParts.add(
                                DamageBreakdownPart(
                                    source = title,
                                    diceFormula = "${spec.count}d${spec.sides}${if (flat != 0) (if (flat > 0) "+$flat" else "$flat") else ""}",
                                    rolledValues = rolled,
                                    flatBonus = flat,
                                    subtotal = sub,
                                    damageType = dType
                                )
                            )
                            if (request.targetId == "monk-deflect-attacks") {
                                val dexMod = sheet.abilityScores.find { it.ability.equals("dex", ignoreCase = true) }?.modifier ?: 0
                                val deflectDc = 8 + sheet.combatStats.proficiencyBonus + dexMod
                                triggeredEffects.add("$title (0 Focus): Reduced incoming attack damage by $sub ([${rolled.joinToString("+")}] + $flat)! If reduced to 0, spend 1 Focus for Deflect Redirect (DEX Save DC $deflectDc).")
                            } else if (request.targetId == "clockwork-bastion-roll") {
                                triggeredEffects.add("Bastion of Law (Clockwork Sorcerer): Rolled ${spec.count}d${spec.sides} [${rolled.joinToString("+")}] → Reduced incoming damage by $sub! Ward expended.")
                            } else if (request.targetId == "bard-cutting-words") {
                                triggeredEffects.add("Cutting Words (College of Lore, 1 Bardic Inspiration): Subtracted -$sub ([${rolled.joinToString("+")}]) from target's attack roll, ability check, or damage roll!")
                            } else if (request.targetId == "feat-interception") {
                                triggeredEffects.add("Interception (Fighting Style Reaction): Reduced incoming damage to adjacent ally by $sub ([${rolled.joinToString("+")}] + $flat PB)!")
                            } else if (request.targetId == "species-stones-endurance") {
                                triggeredEffects.add("Stone's Endurance (Goliath Reaction): Reduced incoming damage by $sub ([${rolled.joinToString("+")}] + $flat CON)!")
                            } else if (request.targetId == "species-storms-thunder") {
                                triggeredEffects.add("Storm's Thunder (Goliath Reaction): Dealt $sub Thunder damage ([${rolled.joinToString("+")}]) to attacker within 60 ft.!")
                            } else if (action.saveAbility != null && action.saveDC != null) {
                                triggeredEffects.add("$title: Target makes DC ${action.saveDC} ${action.saveAbility} Save (${if (action.saveHalfDamage) "half on success" else "negates on success"}). Rolled $sub $dType damage!")
                            }
                        }
                    }
                }
                if (!action?.healingDice.isNullOrBlank()) {
                    val hSpec = parseDice(action!!.healingDice)
                    if (hSpec != null) {
                        val rolled = rollDice(hSpec, isCritical = false, request.diceMode, physicalQueue).toTypedArray()
                        totalHealing = max(1, rolled.sum() + action.healingBonus)
                        triggeredEffects.add("$title: Restored +$totalHealing HP ([${rolled.joinToString("+")}])!")
                    }
                }
                val totalDamage = damageParts.sumOf { it.subtotal }
                val summary = when {
                    totalHealing > 0 && totalDamage > 0 -> "$title: Restored +$totalHealing HP & dealt $totalDamage ${action?.damageType ?: ""} damage"
                    totalTempHp > 0 -> "$title: Granted +$totalTempHp Temporary HP"
                    totalDamage > 0 -> "$title: $totalDamage ${action?.damageType ?: ""} damage${action?.saveDC?.let { " (DC $it ${action.saveAbility} Save)" } ?: ""}"
                    totalHealing > 0 -> "$title: Restored +$totalHealing HP"
                    else -> "$title activated!"
                }
                return RollOutcome(
                    rollType = "feature",
                    targetId = request.targetId,
                    title = title,
                    diceMode = request.diceMode,
                    advantageMode = effectiveAdvantage,
                    damageParts = damageParts.toTypedArray(),
                    totalDamage = totalDamage,
                    totalHealing = totalHealing,
                    totalTempHp = totalTempHp,
                    consumedResourceIds = consumedResources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = summary,
                    summary = summary
                )
            }

            "companion_attack" -> {
                val isSecondary = request.targetId.endsWith(":secondary")
                val baseId = request.targetId.removeSuffix(":secondary")
                val comp = sheet.availableCompanions.find { it.id == baseId } ?: sheet.activeCompanion
                val isWildShape = comp?.isWildShape == true
                val compName = comp?.customName?.takeIf { it.isNotBlank() } ?: comp?.name ?: "Companion"
                val useSec = isSecondary && comp?.secondaryAttackName != null && !comp.secondaryDamageDice.isNullOrBlank()
                val atkName = if (useSec) comp!!.secondaryAttackName!! else (comp?.attackName ?: "Strike")
                val baseHitMod = if (useSec) (comp!!.secondaryAttackBonus ?: comp.attackBonus) else (comp?.attackBonus ?: 4)
                val exhPenalty = if (isWildShape) char.exhaustion * 2 else 0
                val hitMod = baseHitMod - exhPenalty
                val dmgDiceStr = (if (useSec) comp!!.secondaryDamageDice else comp?.damageDice)?.takeIf { it.isNotBlank() } ?: "1d8"
                val dmgFlat = if (useSec) comp!!.secondaryDamageBonus else (comp?.damageBonus ?: 2)
                val dmgType = if (useSec) (comp!!.secondaryDamageType ?: "physical") else (comp?.damageType ?: "physical")

                val (wsCondAdv, wsCondDisadv) = if (isWildShape) {
                    resolveAttackConditionAdvDisadv()
                } else {
                    Pair("NORMAL", "NORMAL")
                }
                val compAdv = combineAdvantage(request.advantageMode, riderAdvMode, wsCondAdv, wsCondDisadv)

                val (d20Rolls, chosenD20) = rollD20(
                    compAdv,
                    request.diceMode,
                    request.physicalD20Rolls,
                    hasHalflingLucky = isWildShape && hasHalflingLucky,
                    triggeredEffects = triggeredEffects
                )
                val isCrit = chosenD20 == 20
                val isFumble = chosenD20 == 1
                val totalAttack = chosenD20 + hitMod + riderD20Bonus
                var isHit = when {
                    isCrit -> true
                    isFumble -> false
                    request.targetAcOrDc != null -> totalAttack >= request.targetAcOrDc
                    else -> true
                }
                // Batch 6: Epic Boon — Boon of Combat Prowess (1/Turn: turn a missed attack roll into a Hit!)
                if (!isHit && selectedRiders.any { it.id.equals("rider-boon-combat-prowess", ignoreCase = true) }) {
                    isHit = true
                    triggeredEffects.add("Boon of Combat Prowess (Epic Boon, 1/Turn): Turned missed attack ($totalAttack) into an automatic HIT!")
                }

                val damageParts = mutableListOf<DamageBreakdownPart>()
                val consumedResources = consumedD20Resources.toMutableList()

                if (isHit) {
                    val spec = parseDice(dmgDiceStr) ?: DiceSpec(1, 8)
                    val critDice = isCrit && spec.sides > 1
                    val rolled = rollDice(spec, critDice, request.diceMode, physicalQueue).toTypedArray()
                    val sub = (rolled.sum() + dmgFlat).coerceAtLeast(0)
                    val flatFmt = if (dmgFlat != 0) (if (dmgFlat > 0) "+$dmgFlat" else "$dmgFlat") else ""
                    damageParts.add(
                        DamageBreakdownPart(
                            source = "$compName — $atkName",
                            diceFormula = "${if (critDice) "${spec.count * 2}d${spec.sides}" else dmgDiceStr}$flatFmt",
                            rolledValues = rolled,
                            flatBonus = dmgFlat,
                            subtotal = sub,
                            damageType = dmgType
                        )
                    )

                    // Apply selected damage riders (e.g., Druid Lv 7/15 Primal Strike, Hex, Hunter's Mark on Wild Shape / Companion attacks)
                    for (rider in selectedRiders) {
                        val riderEligible = if (isWildShape) {
                            rider.appliesTo in listOf("damage", "attack_damage", "weapon_damage", "melee_damage")
                        } else {
                            rider.appliesTo in listOf("damage", "attack_damage")
                        }
                        if (riderEligible) {
                            val rDiceStr = evaluateRiderDice(rider, char)
                            val rSpec = parseDice(rDiceStr)
                            val rFlat = evaluateRiderFlatBonus(rider, sheet)
                            val rRolls = if (rSpec != null) rollDice(rSpec, isCrit, request.diceMode, physicalQueue).toTypedArray() else emptyArray()
                            val rSub = (rRolls.sum() + rFlat).coerceAtLeast(0)
                            if (rSub > 0 || rSpec != null) {
                                val rType = rider.damageType?.takeIf { it != "weapon" } ?: dmgType
                                damageParts.add(
                                    DamageBreakdownPart(
                                        source = rider.name,
                                        diceFormula = listOfNotNull(
                                            rSpec?.let { "${if (isCrit) it.count * 2 else it.count}d${it.sides}" },
                                            if (rFlat != 0) (if (rFlat > 0) "+$rFlat" else "$rFlat") else null
                                        ).joinToString(""),
                                        rolledValues = rRolls,
                                        flatBonus = rFlat,
                                        subtotal = rSub,
                                        damageType = rType
                                    )
                                )
                                triggeredEffects.add("${rider.name}: Added +$rSub $rType damage!")
                            }
                            if (!rider.consumesResourceId.isNullOrBlank()) consumedResources.add(rider.consumesResourceId)
                        }
                    }
                }

                val totalDamage = damageParts.sumOf { it.subtotal }
                val hitSign = if (hitMod >= 0) "+ $hitMod" else "- ${-hitMod}"
                val hitText = when {
                    isCrit -> "CRITICAL HIT ($totalAttack)"
                    isFumble -> "CRITICAL MISS ($totalAttack)"
                    !isHit -> "MISS (d20($chosenD20) $hitSign = $totalAttack)"
                    else -> "To Hit: d20($chosenD20) $hitSign = $totalAttack"
                }
                val dmgDetailStr = if (damageParts.isEmpty()) "0 (Miss)" else damageParts.joinToString(" + ") { p ->
                    val rText = if (p.rolledValues.isNotEmpty()) "[${p.rolledValues.joinToString("+")}]" else ""
                    val fText = if (p.flatBonus != 0) (if (p.flatBonus > 0) "+${p.flatBonus}" else "${p.flatBonus}") else ""
                    "$rText$fText ${p.damageType}"
                }
                return RollOutcome(
                    rollType = "companion_attack",
                    targetId = request.targetId,
                    title = "$compName: $atkName",
                    diceMode = request.diceMode,
                    advantageMode = compAdv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = isCrit,
                    isCriticalFail = isFumble,
                    toHitOrCheckModifier = hitMod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = totalAttack,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = isHit,
                    damageParts = damageParts.toTypedArray(),
                    totalDamage = totalDamage,
                    consumedResourceIds = consumedResources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "$hitText • Damage: $totalDamage ($dmgDetailStr)",
                    summary = "$compName ($atkName): $hitText → $totalDamage $dmgType damage"
                )
            }

            "companion_check", "companion_save" -> {
                val parts = request.targetId.split(":")
                val compId = parts.getOrNull(0) ?: ""
                val ab = (parts.getOrNull(1) ?: "dex").lowercase()
                val comp = sheet.availableCompanions.find { it.id == compId } ?: sheet.activeCompanion
                val isWildShape = comp?.isWildShape == true
                val compName = comp?.customName?.takeIf { it.isNotBlank() } ?: comp?.name ?: "Companion"
                val isSave = request.rollType.equals("companion_save", ignoreCase = true)
                val kindLabel = if (isSave) "${ab.uppercase()} Save" else "${ab.uppercase()} Check"

                val totalMod: Int
                val modBreakdown: String
                val rollAdv: String
                val autoFail: Boolean

                if (isWildShape) {
                    // 2024 PHB Wild Shape: Use resolved Druid sheet saves/checks (retains INT/WIS/CHA, proficiencies, Moon Lv 6 +WIS CON save, Exhaustion)
                    if (isSave) {
                        val save = sheet.savingThrows.find { it.ability.equals(ab, ignoreCase = true) }
                        totalMod = save?.total ?: 0
                        modBreakdown = "Wild Shape Save (${if (totalMod >= 0) "+$totalMod" else "$totalMod"})"
                        rollAdv = combineAdvantage(request.advantageMode, save?.advantageState, riderAdvMode)
                        autoFail = save?.autoFail == true
                    } else {
                        val abMod = sheet.abilityScores.find { it.ability.equals(ab, ignoreCase = true) }?.modifier ?: 0
                        val exhPen = char.exhaustion * 2
                        totalMod = abMod - exhPen
                        modBreakdown = if (exhPen > 0) "$abMod - $exhPen (Exhaustion)" else "$abMod"
                        rollAdv = effectiveAdvantage
                        autoFail = false
                    }
                } else {
                    val score = when (ab) {
                        "str" -> comp?.str ?: 10
                        "dex" -> comp?.dex ?: 10
                        "con" -> comp?.con ?: 10
                        "int" -> comp?.int ?: 10
                        "wis" -> comp?.wis ?: 10
                        "cha" -> comp?.cha ?: 10
                        else -> 10
                    }
                    val baseMod = floor((score - 10) / 2.0).toInt()
                    val bondBonus = comp?.primalBondBonus ?: 0
                    totalMod = baseMod + bondBonus
                    if (bondBonus > 0) {
                        triggeredEffects.add("Primal Bond (+$bondBonus PB)")
                    }
                    modBreakdown = if (bondBonus > 0) "$baseMod + $bondBonus (Primal Bond)" else "$baseMod"
                    rollAdv = effectiveAdvantage
                    autoFail = false
                }

                val (d20Rolls, chosenD20) = rollD20(
                    rollAdv,
                    request.diceMode,
                    request.physicalD20Rolls,
                    hasHalflingLucky = isWildShape && hasHalflingLucky,
                    triggeredEffects = triggeredEffects
                )
                val total = if (autoFail) 0 else (chosenD20 + totalMod + riderD20Bonus)
                val sign = if (totalMod >= 0) "+" else ""
                val isSuccess = if (autoFail) false else request.targetAcOrDc?.let { total >= it }
                return RollOutcome(
                    rollType = request.rollType,
                    targetId = request.targetId,
                    title = "$compName: $kindLabel",
                    diceMode = request.diceMode,
                    advantageMode = rollAdv,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    isCriticalHit = chosenD20 == 20,
                    isCriticalFail = chosenD20 == 1 || autoFail,
                    toHitOrCheckModifier = totalMod,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    targetAcOrDc = request.targetAcOrDc,
                    isSuccess = isSuccess,
                    consumedResourceIds = consumedD20Resources.toTypedArray(),
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = if (autoFail) "AUTO-FAIL (Condition)" else "d20($chosenD20) ${sign}$totalMod [$modBreakdown] = $total",
                    summary = "$compName $kindLabel: $total (d20 $chosenD20 ${sign}$totalMod)"
                )
            }

            "custom_dice" -> {
                val expr = request.targetId.trim().lowercase().ifBlank { "1d20" }
                val match = Regex("""(\d+)d(\d+)(?:\s*([+-])\s*(\d+))?""").find(expr)
                val count = (match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 50)
                val sides = (match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 20).coerceIn(2, 1000)
                val sign = if (match?.groupValues?.getOrNull(3) == "-") -1 else 1
                val flat = (match?.groupValues?.getOrNull(4)?.toIntOrNull() ?: 0) * sign

                val rolled = rollDice(DiceSpec(count, sides), isCritical = false, request.diceMode, physicalQueue).toTypedArray()
                val total = rolled.sum() + flat + riderD20Bonus
                val flatStr = if (flat != 0) (if (flat > 0) "+$flat" else "$flat") else ""
                val formulaStr = "${count}d${sides}$flatStr"
                val part = DamageBreakdownPart(
                    source = "Dice Tray ($formulaStr)",
                    diceFormula = formulaStr,
                    rolledValues = rolled,
                    flatBonus = flat,
                    subtotal = total,
                    damageType = "total"
                )
                return RollOutcome(
                    rollType = "custom_dice",
                    targetId = formulaStr,
                    title = "Custom Roll: $formulaStr",
                    diceMode = request.diceMode,
                    advantageMode = "NORMAL",
                    d20Rolls = if (sides == 20) rolled else emptyArray(),
                    chosenD20 = if (sides == 20) rolled.firstOrNull() else null,
                    isCriticalHit = sides == 20 && count == 1 && rolled.firstOrNull() == 20,
                    isCriticalFail = sides == 20 && count == 1 && rolled.firstOrNull() == 1,
                    toHitOrCheckModifier = flat,
                    riderCheckDiceTotal = riderD20Bonus,
                    totalD20Result = total,
                    damageParts = arrayOf(part),
                    totalDamage = total,
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "$formulaStr → [${rolled.joinToString(" + ")}]$flatStr = $total",
                    summary = "Rolled $formulaStr: $total ([${rolled.joinToString("+")}]$flatStr)"
                )
            }

            "hit_die" -> {
                val matchedCls = char.classes?.find {
                    it.classId.equals(request.targetId, ignoreCase = true) && it.hitDiceUsed < it.level
                } ?: char.classes?.find { it.hitDiceUsed < it.level }
                    ?: char.classes?.find { it.classId.equals(request.targetId, ignoreCase = true) }
                    ?: char.classes?.firstOrNull()
                val hdSides = matchedCls?.hitDie ?: 8
                val clsName = matchedCls?.className ?: matchedCls?.classId?.replaceFirstChar { it.uppercase() } ?: "Class"
                val conMod = sheet.abilityScores.find { it.ability.equals("con", ignoreCase = true) }?.modifier ?: 0

                val rolledArr = rollDice(
                    DiceSpec(1, hdSides),
                    isCritical = false,
                    diceMode = request.diceMode,
                    physicalQueue = physicalQueue,
                    rerollOnes = hasHealerFeat,
                    triggeredEffects = triggeredEffects,
                    rerollSourceLabel = "Healer (Feat)"
                )
                // 2024 PHB: Durable no longer imposes a 2x CON Hit Die minimum (instead grants Death Save Advantage + BA Hit Die spend)
                val rawDie = rolledArr.firstOrNull() ?: ((hdSides / 2) + 1)

                val hasBoonFortitudeHd = char.feats?.any { it.id.equals("boon-fortitude", ignoreCase = true) } == true
                val bfBonusHd = if (hasBoonFortitudeHd) max(1, conMod) else 0
                val healed = max(1, rawDie + conMod + bfBonusHd)
                if (bfBonusHd > 0) {
                    triggeredEffects.add("Boon of Fortitude (Fortified Self): Added +$bfBonusHd (CON mod) extra HP to Hit Die recovery!")
                }
                val conStr = if (conMod >= 0) "+$conMod" else "$conMod"
                val formulaStr = "1d$hdSides$conStr"
                val part = DamageBreakdownPart(
                    source = "$clsName Hit Die (1d$hdSides)",
                    diceFormula = formulaStr,
                    rolledValues = arrayOf(rawDie),
                    flatBonus = conMod,
                    subtotal = healed,
                    damageType = "healing"
                )
                val newHpPreview = (char.hpCurrent + healed).coerceAtMost(char.hpMax)
                triggeredEffects.add("Automatic HP Recovery: Restored +$healed HP (${char.hpCurrent} → $newHpPreview / ${char.hpMax} HP)!")

                return RollOutcome(
                    rollType = "hit_die",
                    targetId = matchedCls?.classId ?: "hit_die",
                    title = "Spend $clsName Hit Die (1d$hdSides)",
                    diceMode = request.diceMode,
                    advantageMode = "NORMAL",
                    d20Rolls = arrayOf(rawDie),
                    chosenD20 = rawDie,
                    isCriticalHit = rawDie == hdSides,
                    isCriticalFail = rawDie == 1,
                    toHitOrCheckModifier = conMod,
                    totalD20Result = healed,
                    damageParts = arrayOf(part),
                    totalDamage = 0,
                    totalHealing = healed,
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "1d$hdSides [$rawDie] ${if (conMod >= 0) "+ $conMod" else "- ${-conMod}"} (CON) = +$healed HP",
                    summary = "Spent $clsName Hit Die (1d$hdSides): Rolled [$rawDie] $conStr (CON) → Restored +$healed HP ($newHpPreview/${char.hpMax} HP)"
                )
            }

            else -> {
                val (d20Rolls, chosenD20) = rollD20(effectiveAdvantage, request.diceMode, request.physicalD20Rolls, hasHalflingLucky, triggeredEffects)
                return RollOutcome(
                    rollType = request.rollType,
                    targetId = request.targetId,
                    title = "d20 Roll",
                    diceMode = request.diceMode,
                    advantageMode = effectiveAdvantage,
                    d20Rolls = d20Rolls,
                    chosenD20 = chosenD20,
                    totalD20Result = chosenD20,
                    triggeredEffects = triggeredEffects.toTypedArray(),
                    detailedFormula = "d20($chosenD20)",
                    summary = "Rolled d20: $chosenD20"
                )
            }
        }
    }
}
