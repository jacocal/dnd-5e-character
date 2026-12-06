@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.dndcharacter.shared.engine

import kotlin.js.JsExport
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal val SKILLS_META = listOf(
    Triple("Acrobatics", "acrobatics", "dex"),
    Triple("Animal Handling", "animal_handling", "wis"),
    Triple("Arcana", "arcana", "int"),
    Triple("Athletics", "athletics", "str"),
    Triple("Deception", "deception", "cha"),
    Triple("History", "history", "int"),
    Triple("Insight", "insight", "wis"),
    Triple("Intimidation", "intimidation", "cha"),
    Triple("Investigation", "investigation", "int"),
    Triple("Medicine", "medicine", "wis"),
    Triple("Nature", "nature", "int"),
    Triple("Perception", "perception", "wis"),
    Triple("Performance", "performance", "cha"),
    Triple("Persuasion", "persuasion", "cha"),
    Triple("Religion", "religion", "int"),
    Triple("Sleight of Hand", "sleight_of_hand", "dex"),
    Triple("Stealth", "stealth", "dex"),
    Triple("Survival", "survival", "wis")
)

/**
 * Pure Deterministic D&D 5e (2024) Rules & Command Engine.
 * Zero network I/O. Compiled to JVM (Ktor + JetBrains Koog tools) and JS (Next.js UI).
 */
@JsExport
object GameEngine {

    fun syncAutoGrantedSpells(char: Character, catalog: RulesCatalog): Character =
        SpellcastingRules.syncAutoGrantedSpells(char, catalog)

    /**
     * Resolves the entire character sheet deterministically from Character + RulesCatalog.
     */
    fun resolve(rawCharacter: Character, catalog: RulesCatalog): ResolvedCharacterSheet {
        val totalLevel = (rawCharacter.classes?.sumOf { it.level } ?: rawCharacter.level).coerceAtLeast(1)
        // Synthesize Origin Feats granted via Warlock "Lessons of the First Ones" invocation before resolving spells/stats/resources
        val lessonsOriginFeatIds = rawCharacter.proficiencies?.featureChoices?.entries
            ?.filter { it.key.startsWith("warlock:lessons-origin-feat:") && it.value.startsWith("lessons-feat:") }
            ?.map { it.value.removePrefix("lessons-feat:").lowercase() }
            ?: emptyList()
        val withLessonsFeats = if (lessonsOriginFeatIds.isNotEmpty()) {
            val existingFeats = (rawCharacter.feats?.toList() ?: emptyList()).toMutableList()
            val existingIdsLower = existingFeats.map { it.id.lowercase() }.toMutableSet()
            lessonsOriginFeatIds.forEach { fid ->
                if (fid in setOf("magic-initiate", "skilled") || existingIdsLower.add(fid)) {
                    val ruleFeat = catalog.feats.find { it.id.equals(fid, ignoreCase = true) }
                    existingFeats.add(
                        CharacterFeat(
                            id = fid,
                            name = ruleFeat?.name ?: fid.split("-").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } },
                            description = ruleFeat?.description ?: "Origin Feat granted by Lessons of the First Ones.",
                            modifiers = ruleFeat?.modifiers ?: emptyArray()
                        )
                    )
                }
            }
            rawCharacter.copy(level = totalLevel, feats = existingFeats.toTypedArray())
        } else {
            rawCharacter.copy(level = totalLevel)
        }
        val char = SpellcastingRules.syncAutoGrantedSpells(withLessonsFeats, catalog)
        val itemMap = catalog.items.associateBy { it.id }
        val spellMap = catalog.spells.associateBy { it.id }
        val conditionMap = catalog.conditions.associateBy { it.id }
        val resourceMap = catalog.resources.associateBy { it.id }
        val classMap = catalog.classes.associateBy { it.id }
        val subclassMap = catalog.subclasses.associateBy { it.id }
        val featMap = catalog.feats.associateBy { it.id }
        val traitMap = catalog.traits.associateBy { it.id }

        val pb = Leveling.calculateProficiencyBonus(totalLevel)

        // 1. Resolve Inventory (preliminary, proficiency filled after proficiencies resolved)
        val prelimInventory = (char.inventory ?: emptyArray()).map { joinItem ->
            val ruleItem = joinItem.item ?: itemMap[joinItem.itemId] ?: Item(
                id = joinItem.itemId,
                name = joinItem.itemName ?: joinItem.itemId,
                type = "gear",
                category = joinItem.itemCategory ?: "misc"
            )
            InventoryItem(
                item = ruleItem,
                quantity = joinItem.quantity,
                equipped = joinItem.equipped,
                isIdentified = joinItem.isIdentified,
                isAttuned = joinItem.isAttuned,
                currentUses = joinItem.currentUses,
                instanceId = joinItem.id
            )
        }.toTypedArray()

        // 2. Resolve Class Features & Progression
        val classFeatures = mutableListOf<RuleClassFeature>()
        var maxExtraAttacks = 1
        var maxCantrips = 0
        var maxPreparedSpells = 0
        val pendingGrants = mutableListOf<SkillGrant>()

        char.classes?.forEach { cls ->
            val progRows = catalog.progression.filter {
                it.classId == cls.classId &&
                    it.level <= cls.level &&
                    (it.subclassId == null || it.subclassId == cls.subclassId)
            }.sortedBy { it.level }

            progRows.forEach { row ->
                row.features.forEach { feat ->
                    classFeatures.add(feat.copy(level = row.level, classId = cls.classId, subclassId = row.subclassId))
                }
                if (row.extraAttacks > maxExtraAttacks) maxExtraAttacks = row.extraAttacks
                if (row.subclassId == null && row.level == cls.level) {
                    val use2024Table = cls.classId.lowercase() in setOf("wizard", "sorcerer", "rogue", "fighter")
                    val rowCantrips = if (use2024Table || row.cantripsKnown <= 0) {
                        SpellcastingRules.get2024CantripsCap(cls.classId, cls.level, cls.subclassId)
                    } else row.cantripsKnown
                    val rowPrepared = if (use2024Table || row.spellsKnown <= 0) {
                        SpellcastingRules.get2024PreparedSpellsCap(cls.classId, cls.level, cls.subclassId)
                    } else row.spellsKnown
                    maxCantrips += rowCantrips
                    maxPreparedSpells += rowPrepared
                }
                row.skillGrants?.let { pendingGrants.add(it) }
            }
            if (progRows.none { it.subclassId == null && it.level == cls.level }) {
                maxCantrips += SpellcastingRules.get2024CantripsCap(cls.classId, cls.level, cls.subclassId)
                maxPreparedSpells += SpellcastingRules.get2024PreparedSpellsCap(cls.classId, cls.level, cls.subclassId)
            }
        }
        val distinctFeatures = classFeatures.distinctBy { "${it.classId}:${it.name}" }.sortedWith(compareBy({ it.level }, { it.name })).toTypedArray()
        val featureChoiceSlots = FeatureChoiceRules.buildFeatureChoiceSlots(char)
        val activeChosenFeatureIds = featureChoiceSlots.mapNotNull { it.selectedOptionId }.toSet()
        if (activeChosenFeatureIds.contains("cleric-thaumaturge")) maxCantrips += 1
        if (activeChosenFeatureIds.contains("druid-magician")) maxCantrips += 1
        val warlockLevel = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }?.level ?: 0
        if (activeChosenFeatureIds.contains("inv-thirsting-blade") && warlockLevel >= 5 && maxExtraAttacks < 2) maxExtraAttacks = 2
        if (activeChosenFeatureIds.contains("inv-devouring-blade") &&
            warlockLevel >= 12 &&
            maxExtraAttacks < 3
        ) {
            maxExtraAttacks = 3
        }
        val isValorBard6 = char.classes?.any {
            it.classId == "bard" && it.level >= 6 && (it.subclassId?.contains("valor", ignoreCase = true) == true)
        } == true
        if (isValorBard6 && maxExtraAttacks < 2) maxExtraAttacks = 2

        // 3. Build Condition Context & Collect Modifier Sources
        val conditionContext = ConditionEvaluator.buildContext(char, prelimInventory)
        val modSources = CombatRules.buildModifierSources(char, prelimInventory, distinctFeatures, catalog, includeActive = true, activeChosenFeatureIds = activeChosenFeatureIds)

        // 4. Resolve Base Effective Ability Scores (with ConditionContext applied)
        val baseAbilityScores = listOf("str", "dex", "con", "int", "wis", "cha").map { ab ->
            val baseStat = when (ab) {
                "str" -> char.str
                "dex" -> char.dex
                "con" -> char.con
                "int" -> char.int
                "wis" -> char.wis
                "cha" -> char.cha
                else -> 10
            }
            val effective = ModifierCalculator.calculateStatWithModifiers(baseStat, ab, modSources, conditionContext)
            val mod = floor((effective - 10) / 2.0).toInt()
            ResolvedAbilityScore(ability = ab, baseValue = baseStat, effectiveValue = effective, modifier = mod)
        }.toTypedArray()

        val baseModMap = baseAbilityScores.associate { it.ability.lowercase() to it.modifier }
        val baseScoreMap = baseAbilityScores.associate { it.ability.lowercase() to it.effectiveValue }
        val baseEffChar = char.copy(
            str = baseScoreMap["str"] ?: char.str,
            dex = baseScoreMap["dex"] ?: char.dex,
            con = baseScoreMap["con"] ?: char.con,
            int = baseScoreMap["int"] ?: char.int,
            wis = baseScoreMap["wis"] ?: char.wis,
            cha = baseScoreMap["cha"] ?: char.cha
        )

        // 4b. Check Active 2024 Druid Wild Shape Transformation (replaces physical STR/DEX/CON, AC, Speed, Size; retains HP & INT/WIS/CHA)
        val baseWisMod = baseModMap["wis"] ?: 0
        val activeWildShape = CompanionRules.resolveActiveWildShape(char, baseWisMod, pb + baseWisMod)

        val abilityScores = if (activeWildShape != null) {
            baseAbilityScores.map { score ->
                when (score.ability.lowercase()) {
                    "str" -> score.copy(
                        effectiveValue = activeWildShape.str,
                        modifier = floor((activeWildShape.str - 10) / 2.0).toInt()
                    )
                    "dex" -> score.copy(
                        effectiveValue = activeWildShape.dex,
                        modifier = floor((activeWildShape.dex - 10) / 2.0).toInt()
                    )
                    "con" -> score.copy(
                        effectiveValue = activeWildShape.con,
                        modifier = floor((activeWildShape.con - 10) / 2.0).toInt()
                    )
                    else -> score // 2024 PHB: Retain your own INT, WIS, CHA
                }
            }.toTypedArray()
        } else {
            baseAbilityScores
        }

        val effModMap = abilityScores.associate { it.ability.lowercase() to it.modifier }
        val effScoreMap = abilityScores.associate { it.ability.lowercase() to it.effectiveValue }
        val effChar = char.copy(
            str = effScoreMap["str"] ?: char.str,
            dex = effScoreMap["dex"] ?: char.dex,
            con = effScoreMap["con"] ?: char.con,
            int = effScoreMap["int"] ?: char.int,
            wis = effScoreMap["wis"] ?: char.wis,
            cha = effScoreMap["cha"] ?: char.cha
        )
        val formulaContext = FormulaEvaluator.buildContext(effChar)

        // 5. Resolve Proficiencies & 2024 Weapon Mastery Loadout
        val resolvedProfs = CombatRules.resolveProficiencies(char, prelimInventory, catalog, activeChosenFeatureIds)
        val resolvedInventory = prelimInventory.map { inv ->
            inv.copy(isProficient = CombatRules.checkItemProficiency(inv.item, resolvedProfs))
        }.toTypedArray()
        // 2024 PHB: Equipment merges into Wild Shape form and imposes no armor penalties while transformed
        val hasArmorPenalty = activeWildShape == null && resolvedInventory.any {
            it.equipped && (it.item.category.equals("armor", ignoreCase = true) || it.item.type.lowercase().contains("armor") || it.item.type.lowercase().contains("shield")) && !it.isProficient
        }
        val weaponMasteryLimit = FeatureChoiceRules.calculateWeaponMasteryLimit(char)
        val proficientWeaponIds = resolvedInventory
            .filter { it.isProficient && !it.item.weaponMastery.isNullOrBlank() }
            .map { it.item.id }
            .toSet()
        val storedMasteredIds = (char.proficiencies?.masteredWeaponIds ?: emptyArray())
            .filter { proficientWeaponIds.isEmpty() || proficientWeaponIds.contains(it) }
        val masteredWeaponIds: Array<String> = if (weaponMasteryLimit <= 0) {
            emptyArray()
        } else if (storedMasteredIds.isNotEmpty()) {
            storedMasteredIds.take(weaponMasteryLimit).toTypedArray()
        } else {
            resolvedInventory
                .filter { it.isProficient && !it.item.weaponMastery.isNullOrBlank() }
                .map { it.item.id }
                .distinct()
                .take(weaponMasteryLimit)
                .toTypedArray()
        }
        val masteredWeaponIdSet = masteredWeaponIds.toSet()

        // 6. Active Conditions
        val activeConditions = (char.conditions ?: emptyArray()).map { jc ->
            val ruleCond = jc.condition ?: conditionMap[jc.conditionId] ?: RuleCondition(
                id = jc.conditionId,
                name = jc.conditionName ?: jc.conditionId,
                description = ""
            )
            ActiveCondition(
                condition = ruleCond,
                duration = jc.duration,
                isPermanent = jc.isPermanent ?: false,
                source = jc.source
            )
        }.toTypedArray()
        val activeCondIds = activeConditions.map { it.condition.id.lowercase() }.toSet()
        val isPoisoned = activeCondIds.contains("poisoned")
        val isFrightened = activeCondIds.contains("frightened")
        val isParalyzedOrStunnedOrUnconscious = activeCondIds.any { it in listOf("paralyzed", "stunned", "unconscious", "petrified") }
        val isIncapacitated = isParalyzedOrStunnedOrUnconscious || activeCondIds.contains("incapacitated")
        val isRestrained = activeCondIds.contains("restrained")
        val isGrappled = activeCondIds.contains("grappled")
        val isRaging = conditionContext.isRaging

        // 7. Resolve Skills (using Effective Ability Scores, Wild Shape beast proficiencies, Fey Wanderer Otherworldly Glamour & Condition Adv/Disadv Cancellation)
        val stealthDisadvFromArmor = activeWildShape == null && resolvedInventory.any { it.equipped && it.item.stealthDisadvantage }
        val isFeyWanderer = char.classes?.any {
            it.classId == "ranger" && it.level >= 3 && (it.subclassId?.contains("fey", ignoreCase = true) == true)
        } == true
        val feyGlamourBonus = if (isFeyWanderer) max(1, effModMap["wis"] ?: 0) else 0
        val wisSkillBonus = max(1, effModMap["wis"] ?: 0)
        val hasThaumaturge = activeChosenFeatureIds.contains("cleric-thaumaturge")
        val hasDruidMagician = activeChosenFeatureIds.contains("druid-magician")
        val hasBoonOfSkill = char.feats?.any { it.id.equals("boon-skill", ignoreCase = true) } == true
        val hasJackOfAllTrades = (char.classes?.find { it.classId == "bard" }?.level ?: 0) >= 2
        val isMercyMonk3Plus = char.classes?.any {
            it.classId.equals("monk", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("mercy", ignoreCase = true) == true)
        } == true
        val isChampionFighter3Plus = char.classes?.any {
            it.classId.equals("fighter", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("champion", ignoreCase = true) == true)
        } == true
        val isBarbarian3Plus = (char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0) >= 3
        val primalKnowledgeSkills = setOf("acrobatics", "intimidation", "perception", "stealth", "survival")
        val featSkillProfKeys = activeChosenFeatureIds
            .filter { it.startsWith("feat-skill-prof:") }
            .map { it.removePrefix("feat-skill-prof:").lowercase() }
            .toSet()
        val featSkillExpKeys = activeChosenFeatureIds
            .filter { it.startsWith("feat-skill-exp:") }
            .map { it.removePrefix("feat-skill-exp:").lowercase() }
            .toSet()
        val featSkillUpgradeKeys = activeChosenFeatureIds
            .filter { it.startsWith("feat-skill-upgrade:") }
            .map { it.removePrefix("feat-skill-upgrade:").lowercase() }
            .toSet()

        val skills = SKILLS_META.map { (name, key, baseAbility) ->
            val baseAbilityMod = effModMap[baseAbility] ?: 0
            val strSkillMod = effModMap["str"] ?: 0
            // 2024 PHB Barbarian Lv 3+ Primal Knowledge: While Raging, can make Acrobatics/Intimidation/Perception/Stealth/Survival checks as Strength checks
            val usesPrimalStr = isBarbarian3Plus && isRaging && key in primalKnowledgeSkills && strSkillMod > baseAbilityMod
            val ability = if (usesPrimalStr) "str" else baseAbility
            val abilityMod = if (usesPrimalStr) strSkillMod else baseAbilityMod
            val skillVal = char.proficiencies?.skills?.entries?.find {
                it.key.equals(name, ignoreCase = true) || it.key.equals(key, ignoreCase = true)
            }?.value
            val manualProf = skillVal == "proficient" || skillVal == "expertise" || skillVal == "true"
            val modProf = ModifierCalculator.getProficiencyModifiers(key, modSources) || ModifierCalculator.getProficiencyModifiers(name, modSources)
            val subclassSkillProf = isMercyMonk3Plus && (key == "insight" || key == "medicine")
            val baseProficient = manualProf || modProf || hasBoonOfSkill || subclassSkillProf || featSkillProfKeys.contains(key)
            val isUpgrade = featSkillUpgradeKeys.contains(key)
            val isProficient = baseProficient || isUpgrade || featSkillExpKeys.contains(key)

            val manualExp = skillVal == "expertise"
            val modExp = ModifierCalculator.getExpertiseModifiers(key, modSources) || ModifierCalculator.getExpertiseModifiers(name, modSources)
            val isExpertise = manualExp || modExp || featSkillExpKeys.contains(key) || (isUpgrade && baseProficient)

            val orderBonus = when {
                hasThaumaturge && (key == "arcana" || key == "religion") -> wisSkillBonus
                hasDruidMagician && (key == "arcana" || key == "nature") -> wisSkillBonus
                else -> 0
            }
            val bonus = ModifierCalculator.getSkillBonus(key, modSources, conditionContext) + (if (ability == "cha") feyGlamourBonus else 0) + orderBonus
            val exhPenalty = char.exhaustion * 2 // 2024 rules: -2 per Exhaustion level to all d20 tests
            var total = abilityMod + bonus - exhPenalty
            if (isExpertise) total += (pb * 2)
            else if (isProficient) total += pb
            else if (hasJackOfAllTrades) total += (pb / 2) // 2024 PHB: Bard Lv 2 Jack of All Trades (+floor(PB/2)) on non-proficient skills

            // 2024 PHB Wild Shape: Retain your skill proficiencies AND use the beast's stat-block skill bonus if higher
            if (activeWildShape != null) {
                val beastSkill = CompanionRules.getBeastSkillBonus(activeWildShape.id, key)
                if (beastSkill != null) {
                    val beastTotal = beastSkill - exhPenalty
                    if (beastTotal > total) total = beastTotal
                }
            }

            // 2024 PHB p. 12: Advantage and Disadvantage cancel out to NORMAL
            val hasForesightBuff = char.activeModifiers?.any {
                it.sourceId.equals("foresight", ignoreCase = true) ||
                    it.modifier.target.equals("foresight", ignoreCase = true)
            } == true
            val hasEnlargeStrAdv = char.activeModifiers?.any {
                it.modifier.target.equals("enlarge_str_adv", ignoreCase = true) ||
                    it.sourceId.equals("large-form", ignoreCase = true) ||
                    it.modifier.target.equals("large_form", ignoreCase = true)
            } == true
            val hasReduceStrDisadv = char.activeModifiers?.any {
                it.modifier.target.equals("reduce_str_disadv", ignoreCase = true)
            } == true
            val hasDisadv = isPoisoned || isFrightened || (key == "stealth" && stealthDisadvFromArmor) ||
                (hasArmorPenalty && (ability == "str" || ability == "dex")) ||
                (hasReduceStrDisadv && ability == "str")
            val hasPeerlessAthleteAdv = (key == "athletics" || key == "acrobatics") && char.activeModifiers?.any {
                it.sourceId.equals("peerless-athlete", ignoreCase = true) ||
                    it.modifier.target.equals("peerless_athlete", ignoreCase = true)
            } == true
            val hasLivingLegendChaAdv = ability == "cha" && char.activeModifiers?.any {
                it.sourceId.equals("living-legend", ignoreCase = true) ||
                    it.modifier.target.equals("living_legend", ignoreCase = true)
            } == true
            val hasAdv = (isRaging && ability == "str") || (isChampionFighter3Plus && key == "athletics") ||
                hasForesightBuff || (hasEnlargeStrAdv && ability == "str") || hasPeerlessAthleteAdv || hasLivingLegendChaAdv
            val advState = when {
                hasAdv && hasDisadv -> "NORMAL"
                hasDisadv -> "DISADVANTAGE"
                hasAdv -> "ADVANTAGE"
                else -> "NORMAL"
            }
            val passiveAdj = when (advState) {
                "ADVANTAGE" -> 5
                "DISADVANTAGE" -> -5
                else -> 0
            }

            ResolvedSkill(
                name = name,
                key = key,
                ability = ability,
                total = total,
                isProficient = isProficient,
                isExpertise = isExpertise,
                hasBonus = bonus != 0,
                passive = 10 + total + passiveAdj,
                advantageState = advState
            )
        }.toTypedArray()

        // 8. Resolve Saving Throws (2024 PHB: Starting class only for multiclass saving throw proficiencies!)
        val startingClassSaves = char.classes?.firstOrNull()?.let { firstCls ->
            classMap[firstCls.classId]?.savingThrows?.map { it.lowercase() }
        } ?: emptyList()
        val classSaves = startingClassSaves.toMutableSet()
        val isMonk14Plus = (char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0) >= 14
        val isRogue15Plus = (char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }?.level ?: 0) >= 15
        val isGloomStalker7Plus = char.classes?.any {
            it.classId.equals("ranger", ignoreCase = true) && it.level >= 7 && (it.subclassId?.contains("gloom", ignoreCase = true) == true)
        } == true
        if (isMonk14Plus) {
            classSaves.addAll(listOf("str", "dex", "con", "int", "wis", "cha"))
        }
        if (isRogue15Plus) {
            classSaves.add("wis")
            classSaves.add("cha")
        }
        if (isGloomStalker7Plus) {
            classSaves.add("wis")
        }
        val resilientSaves = activeChosenFeatureIds
            .filter { it.startsWith("resilient-") || it.startsWith("iron-mind-") }
            .map { it.removePrefix("resilient-").removePrefix("iron-mind-").lowercase() }
            .toSet()
        val paladinLevel = char.classes?.find { it.classId == "paladin" }?.level ?: 0
        // 2024 PHB p. 112: Aura of Protection is inactive while you have the Incapacitated condition
        val auraOfProtectionBonus = if (paladinLevel >= 6 && !isIncapacitated) max(1, effModMap["cha"] ?: 0) else 0
        val hasGnomishCunning = char.raceId.startsWith("gnome", ignoreCase = true) ||
            (char.traits?.any { it.id.contains("gnomish-cunning", ignoreCase = true) || it.name.contains("Gnomish Cunning", ignoreCase = true) } == true)

        val isMoonDruid6Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("moon", ignoreCase = true) == true)
        } == true
        val barbarianLvlForSaves = char.classes?.find { it.classId.equals("barbarian", ignoreCase = true) }?.level ?: 0

        val savingThrows = listOf("str", "dex", "con", "int", "wis", "cha").map { ab ->
            val abilityMod = effModMap[ab] ?: 0
            val explicitOverride = char.proficiencies?.savingThrows?.entries?.find {
                it.key.equals(ab, ignoreCase = true)
            }?.value
            val modProf = ModifierCalculator.getSavingThrowProficiency(ab, modSources)
            val isProficient = explicitOverride ?: (modProf || classSaves.contains(ab) || resilientSaves.contains(ab))
            // 2024 PHB Circle of the Moon Lv 6 (Improved Circle Forms): Add WIS modifier to CON saves while Wild Shaped
            val moonConBonus = if (activeWildShape != null && isMoonDruid6Plus && ab == "con") max(0, baseWisMod) else 0
            val bonus = ModifierCalculator.getSavingThrowBonus(ab, modSources, conditionContext) + auraOfProtectionBonus + moonConBonus
            val exhPenalty = char.exhaustion * 2
            var total = abilityMod + bonus - exhPenalty
            if (isProficient) total += pb

            val autoFail = isParalyzedOrStunnedOrUnconscious && (ab == "str" || ab == "dex")
            val hasBuffSaveAdv = char.activeModifiers?.any { am ->
                am.sourceId.equals("foresight", ignoreCase = true) ||
                    am.modifier.target.equals("foresight", ignoreCase = true) ||
                    (am.modifier.type.equals("save_advantage", ignoreCase = true) &&
                        (am.modifier.target.equals(ab, ignoreCase = true) || am.modifier.target.equals("all", ignoreCase = true)))
            } == true
            val hasEnlargeSaveAdv = ab == "str" && char.activeModifiers?.any {
                it.modifier.target.equals("enlarge_str_adv", ignoreCase = true)
            } == true
            val hasPatientDefenseAdv = ab == "dex" && char.activeModifiers?.any {
                it.sourceId.equals("patient-defense", ignoreCase = true) ||
                    it.modifier.target.equals("patient_defense", ignoreCase = true)
            } == true
            val hasReduceSaveDisadv = ab == "str" && char.activeModifiers?.any {
                it.modifier.target.equals("reduce_str_disadv", ignoreCase = true)
            } == true
            val hasSaveDisadv = (isRestrained && ab == "dex") || (hasArmorPenalty && (ab == "str" || ab == "dex")) || hasReduceSaveDisadv
            // 2024 PHB Barbarian Lv 2+ Danger Sense: Advantage on DEX saving throws unless Incapacitated
            val hasDangerSenseAdv = ab == "dex" && barbarianLvlForSaves >= 2 && !isIncapacitated
            val hasSaveAdv = (isRaging && ab == "str") || (hasGnomishCunning && ab in listOf("int", "wis", "cha")) || hasDangerSenseAdv || hasBuffSaveAdv || hasEnlargeSaveAdv || hasPatientDefenseAdv
            val advState = when {
                hasSaveAdv && hasSaveDisadv -> "NORMAL"
                hasSaveDisadv -> "DISADVANTAGE"
                hasSaveAdv -> "ADVANTAGE"
                else -> "NORMAL"
            }

            ResolvedSavingThrow(
                ability = ab,
                total = total,
                isProficient = isProficient,
                hasBonus = bonus != 0,
                advantageState = advState,
                autoFail = autoFail
            )
        }.toTypedArray()

        // 9. Resolve Spell Slots & Spellcasting Stats (from DB Class & Subclass rules)
        val classSpellInfos = (char.classes ?: emptyArray()).map { cls ->
            val ruleClass = classMap[cls.classId]
            val sub = cls.subclassId?.let { subclassMap[it] }
            val isThirdCasterSub = cls.subclassId?.contains("eldritch", ignoreCase = true) == true ||
                cls.subclassId?.contains("trickster", ignoreCase = true) == true ||
                cls.subclassId?.contains("arcane", ignoreCase = true) == true
            val effectiveType = sub?.spellcastingType?.takeIf { it.isNotBlank() && it != "none" }
                ?: (if (isThirdCasterSub) "third" else null)
                ?: ruleClass?.spellcastingType
                ?: "none"
            ClassSpellcastingInfo(classId = cls.classId, level = cls.level, spellcastingType = effectiveType)
        }.toTypedArray()
        val baseSpellSlots = SpellSlotCalculator.calculate(classSpellInfos)
        val mergedSlots = baseSpellSlots.slots.copyOf()
        for (lvl in 1..5) {
            val bonusCount = char.usedSpellSlots?.slots?.get("bonus:$lvl") ?: 0
            if (bonusCount > 0) mergedSlots[lvl] += bonusCount
        }
        val spellSlots = baseSpellSlots.copy(slots = mergedSlots)

        val isInnateSorceryActive = activeCondIds.contains("innate-sorcery") ||
            (char.activeModifiers?.any { it.sourceId.equals("innate-sorcery", ignoreCase = true) } == true)

        val spellcastingStats = (char.classes ?: emptyArray()).mapNotNull { cls ->
            val ruleClass = classMap[cls.classId]
            val sub = cls.subclassId?.let { subclassMap[it] }
            val effectiveType = sub?.spellcastingType?.takeIf { it.isNotBlank() && it != "none" }
                ?: ruleClass?.spellcastingType
                ?: "none"
            if (effectiveType == "none") return@mapNotNull null
            val ability = (ruleClass?.spellcastingAbility ?: if (cls.classId in listOf("fighter", "rogue")) "INT" else null)?.lowercase() ?: return@mapNotNull null
            val mod = effModMap[ability] ?: 0
            // Exclude innate-sorcery from generic spell_save_dc bonuses so it applies ONLY once and ONLY to Sorcerer DC!
            val nonInnateModSources = modSources.filterNot { it.id.equals("innate-sorcery", ignoreCase = true) }.toTypedArray()
            val dcBonus = ModifierCalculator.calculateStatWithModifiers(0, "spell_save_dc", nonInnateModSources, conditionContext) +
                (if (cls.classId.equals("sorcerer", ignoreCase = true) && isInnateSorceryActive) 1 else 0)
            val atkBonus = ModifierCalculator.calculateStatWithModifiers(0, "spell_attack", modSources, conditionContext)
            ResolvedSpellcastingStats(
                classId = cls.classId,
                className = ruleClass?.name ?: cls.className ?: cls.classId,
                ability = ability.uppercase(),
                modifier = mod,
                saveDC = 8 + pb + mod + dcBonus,
                attackBonus = pb + mod + atkBonus - (char.exhaustion * 2)
            )
        }.toTypedArray()

        // 10. Resolve Spells & Available Class Spell List
        val knownSpells = (char.spells ?: emptyArray()).map { js ->
            val ruleSpell = js.spell ?: spellMap[js.spellId] ?: Spell(
                id = js.spellId,
                name = js.spellName ?: js.spellId,
                level = js.spellLevel ?: 0
            )
            KnownSpell(
                spell = ruleSpell,
                prepared = js.prepared || js.alwaysPrepared || ruleSpell.level == 0,
                isRitual = js.isRitual || ruleSpell.isRitual,
                isConcentrating = js.isConcentrating,
                source = js.source,
                alwaysPrepared = js.alwaysPrepared
            )
        }.sortedWith(compareBy({ it.spell.level }, { it.spell.name })).toTypedArray()

        val primaryClass = char.classes?.firstOrNull()?.let { classMap[it.classId] }
        val spellPrepMode = primaryClass?.spellPrepMode ?: "none"
        // 2024 PHB Multiclass Spellcasting p. 45: Determine preparable spell levels for each class individually!
        val classMaxSpellLevelMap = mutableMapOf<String, Int>()
        char.classes?.forEach { cls ->
            val ruleClass = classMap[cls.classId]
            val sub = cls.subclassId?.let { subclassMap[it] }
            val isThirdCaster = cls.level >= 3 && (
                cls.subclassId?.contains("eldritch", ignoreCase = true) == true ||
                    cls.subclassId?.contains("trickster", ignoreCase = true) == true ||
                    cls.subclassId?.contains("arcane", ignoreCase = true) == true ||
                    sub?.spellcastingType == "third"
                )
            val effType = when {
                isThirdCaster -> "third"
                !sub?.spellcastingType.isNullOrBlank() && sub?.spellcastingType != "none" -> sub!!.spellcastingType!!
                else -> ruleClass?.spellcastingType ?: "none"
            }
            val maxSpLvl = when (effType) {
                "full" -> ((cls.level + 1) / 2).coerceIn(1, 9)
                "half", "artificer" -> ((ceil(cls.level / 2.0).toInt() + 1) / 2).coerceIn(1, 5)
                "third" -> if (cls.level >= 19) 4 else if (cls.level >= 13) 3 else if (cls.level >= 7) 2 else if (cls.level >= 3) 1 else 0
                "pact" -> if (cls.level >= 9) 5 else ((cls.level + 1) / 2).coerceIn(1, 5) // 6th-9th via Mystic Arcanum slots
                else -> 0
            }
            if (maxSpLvl > 0) {
                val listKey = if (isThirdCaster) "wizard" else cls.classId.lowercase()
                classMaxSpellLevelMap[listKey] = max(classMaxSpellLevelMap[listKey] ?: 0, maxSpLvl)
                if (cls.classId.equals("bard", ignoreCase = true) && cls.level >= 10) {
                    listOf("cleric", "druid", "wizard").forEach { msList ->
                        classMaxSpellLevelMap[msList] = max(classMaxSpellLevelMap[msList] ?: 0, maxSpLvl)
                    }
                }
            }
        }
        val availableClassSpells = catalog.spells.filter { sp ->
            sp.classes.any { spCls ->
                val cap = classMaxSpellLevelMap[spCls.lowercase()] ?: 0
                cap > 0 && sp.level <= cap
            }
        }.sortedWith(compareBy({ it.level }, { it.name })).toTypedArray()

        val spellGrantSlots = SpellcastingRules.buildSpellGrantSlots(char, catalog, pb, activeChosenFeatureIds)
        // Only count non-granted class cantrips & non-always-prepared leveled spells against class preparation caps!
        val knownCantripsCount = knownSpells.count {
            it.spell.level == 0 && !it.alwaysPrepared && !it.source.startsWith("choice:") && !it.source.endsWith("_fixed")
        }
        val preparedCount = knownSpells.count {
            it.spell.level > 0 && it.prepared && !it.alwaysPrepared && !it.source.startsWith("choice:") && !it.source.endsWith("_fixed")
        }

        // 11. Resolve Tracked Resources (Class, Subclass, Species, and Feat resources with full 2024 Level Scaling)
        val existingResourceUsage = (char.resources ?: emptyArray()).associateBy { it.resourceId }
        val trackedResources = mutableListOf<TrackedResource>()
        val addedResourceIds = mutableSetOf<String>()

        fun computeResourceMax(res: RuleResource, refLevel: Int): Int {
            return when {
                res.id == "rage" -> CombatRules.getRageCharges(refLevel)
                res.id == "action-surge" || res.maxFormula == "action_surge_charges" -> if (refLevel >= 17) 2 else 1
                res.id == "second-wind" || res.maxFormula == "second_wind_charges" -> if (refLevel >= 10) 4 else if (refLevel >= 4) 3 else 2
                res.id == "channel-divinity-cleric" || res.maxFormula == "channel_divinity_cleric" -> if (refLevel >= 18) 4 else if (refLevel >= 6) 3 else 2
                res.id == "channel-divinity-paladin" || res.maxFormula == "channel_divinity_paladin" -> if (refLevel >= 11) 3 else 2
                res.id == "wild-shape" || res.maxFormula == "wild_shape_charges" -> if (refLevel >= 17) 4 else if (refLevel >= 6) 3 else 2
                res.id == "indomitable" || res.maxFormula == "indomitable_charges" -> if (refLevel >= 17) 3 else if (refLevel >= 13) 2 else 1
                res.id == "superiority-dice" || res.maxFormula == "superiority_dice" -> if (refLevel >= 15) 6 else if (refLevel >= 7) 5 else 4
                res.maxFormula == "psionic_energy_dice" -> if (refLevel >= 17) 12 else if (refLevel >= 13) 10 else if (refLevel >= 9) 8 else if (refLevel >= 5) 6 else 4
                res.id == "favored-enemy" || res.maxFormula == "favored_enemy_charges" -> if (refLevel >= 17) 6 else if (refLevel >= 13) 5 else if (refLevel >= 9) 4 else if (refLevel >= 5) 3 else 2
                res.maxFormula == "proficiency" -> pb
                res.maxFormula == "level" -> refLevel
                res.maxFormula == "level_plus_1" -> refLevel + 1
                res.maxFormula == "level_x5" -> refLevel * 5
                res.maxFormula == "cha_mod" -> max(1, effModMap["cha"] ?: 0)
                res.maxFormula == "wis_mod" -> max(1, effModMap["wis"] ?: 0)
                res.maxFormula == "int_mod" -> max(1, effModMap["int"] ?: 0)
                else -> FormulaEvaluator.evaluate(res.maxFormula, formulaContext) ?: res.maxFormula.toIntOrNull() ?: 1
            }
        }

        // 11a. Class & Subclass Resources
        char.classes?.forEach { cls ->
            catalog.resources.filter { res ->
                res.classId == cls.classId &&
                    cls.level >= res.unlockLevel &&
                    (res.subclassId == null || res.subclassId.equals(cls.subclassId, ignoreCase = true)) &&
                    (res.id != "superiority-dice" || cls.subclassId?.contains("battle", ignoreCase = true) == true)
            }.forEach { res ->
                if (addedResourceIds.add(res.id)) {
                    val l = cls.level
                    val maxUses = computeResourceMax(res, l)
                    val used = existingResourceUsage[res.id]?.usedUses ?: 0
                    val effectiveRes = when {
                        res.id == "bardic-inspiration" && l >= 5 -> res.copy(rechargeOn = "short")
                        res.id == "warding-flare" && l >= 6 -> res.copy(rechargeOn = "short")
                        else -> res
                    }
                    trackedResources.add(TrackedResource(resource = effectiveRes, used = used, max = maxUses))
                }
            }
            // 2024 PHB Gloom Stalker Lv 3+: Dreadful Strike / Dread Ambusher (WIS mod, min 1 uses per Long Rest)
            if (cls.classId.equals("ranger", ignoreCase = true) && cls.level >= 3 &&
                cls.subclassId?.contains("gloom", ignoreCase = true) == true &&
                addedResourceIds.add("dread-ambusher")
            ) {
                val maxUses = max(1, effModMap["wis"] ?: 0)
                val used = existingResourceUsage["dread-ambusher"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "dread-ambusher",
                            classId = "ranger",
                            subclassId = cls.subclassId,
                            name = "Dreadful Strike (Gloom Stalker)",
                            description = "2024 PHB: Add +2d6 Psychic (+2d8 at Lv 11) to a weapon hit (WIS mod/Long Rest).",
                            maxFormula = "wis_mod",
                            rechargeOn = "long",
                            unlockLevel = 3
                        ),
                        used = used,
                        max = maxUses
                    )
                )
            }
            // 2024 PHB Open Hand Monk Lv 6+: Wholeness of Body (WIS mod / Long Rest)
            if (cls.classId.equals("monk", ignoreCase = true) && cls.level >= 6 &&
                cls.subclassId?.contains("openhand", ignoreCase = true) == true &&
                addedResourceIds.add("wholeness-of-body")
            ) {
                val maxUses = max(1, effModMap["wis"] ?: 0)
                val used = existingResourceUsage["wholeness-of-body"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "wholeness-of-body",
                            classId = "monk",
                            subclassId = cls.subclassId,
                            name = "Wholeness of Body",
                            description = "2024 PHB: Bonus Action heal for 1 Martial Arts Die + WIS modifier (WIS mod/Long Rest).",
                            maxFormula = "wis_mod",
                            rechargeOn = "long",
                            unlockLevel = 6
                        ),
                        used = used,
                        max = maxUses
                    )
                )
            }
            // 2024 PHB Clockwork Sorcerer Lv 3+: Restore Balance (PB / Long Rest)
            if (cls.classId.equals("sorcerer", ignoreCase = true) && cls.level >= 3 &&
                cls.subclassId?.contains("clockwork", ignoreCase = true) == true &&
                addedResourceIds.add("restore-balance")
            ) {
                val used = existingResourceUsage["restore-balance"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "restore-balance",
                            classId = "sorcerer",
                            subclassId = cls.subclassId,
                            name = "Restore Balance",
                            description = "2024 PHB: Reaction to prevent a creature within 60 ft. from having Advantage or Disadvantage on a d20 Test (PB/Long Rest).",
                            maxFormula = "proficiency",
                            rechargeOn = "long",
                            unlockLevel = 3
                        ),
                        used = used,
                        max = pb
                    )
                )
            }
            // 2024 PHB Fiend Warlock Lv 6+: Dark One's Own Luck (CHA mod / Long Rest)
            if (cls.classId.equals("warlock", ignoreCase = true) && cls.level >= 6 &&
                cls.subclassId?.contains("fiend", ignoreCase = true) == true &&
                addedResourceIds.add("dark-ones-own-luck")
            ) {
                val maxUses = max(1, effModMap["cha"] ?: 0)
                val used = existingResourceUsage["dark-ones-own-luck"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "dark-ones-own-luck",
                            classId = "warlock",
                            subclassId = cls.subclassId,
                            name = "Dark One's Own Luck",
                            description = "2024 PHB: Add +1d10 to an Ability Check or Saving Throw (CHA mod/Long Rest).",
                            maxFormula = "cha_mod",
                            rechargeOn = "long",
                            unlockLevel = 6
                        ),
                        used = used,
                        max = maxUses
                    )
                )
            }
            // 2024 PHB Illusionist Wizard Lv 10+: Illusory Self (1/Short Rest Reaction to force an attack to miss)
            if (cls.classId.equals("wizard", ignoreCase = true) && cls.level >= 10 &&
                cls.subclassId?.contains("illusion", ignoreCase = true) == true &&
                addedResourceIds.add("illusory-self")
            ) {
                val used = existingResourceUsage["illusory-self"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "illusory-self",
                            classId = "wizard",
                            subclassId = cls.subclassId,
                            name = "Illusory Self",
                            description = "2024 PHB: Reaction when hit by an attack to interpose an illusory duplicate and make the attack automatically miss (1/Short Rest, or spend a Lv 2+ spell slot).",
                            maxFormula = "1",
                            rechargeOn = "short",
                            unlockLevel = 10
                        ),
                        used = used,
                        max = 1
                    )
                )
            }
            // 2024 PHB Land Druid Lv 6+: Natural Recovery (1/Long Rest Short-Rest slot recovery up to ceil(druidLvl / 2) levels, max Lv 5)
            if (cls.classId.equals("druid", ignoreCase = true) && cls.level >= 6 &&
                cls.subclassId?.contains("land", ignoreCase = true) == true &&
                addedResourceIds.add("natural-recovery")
            ) {
                val used = existingResourceUsage["natural-recovery"]?.usedUses ?: 0
                val maxRecLvls = (cls.level + 1) / 2
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "natural-recovery",
                            classId = "druid",
                            subclassId = cls.subclassId,
                            name = "Natural Recovery",
                            description = "2024 PHB: Once per Long Rest on a Short Rest, recover expended spell slots with combined level up to $maxRecLvls (none higher than Level 5).",
                            maxFormula = "1",
                            rechargeOn = "long",
                            unlockLevel = 6
                        ),
                        used = used,
                        max = 1
                    )
                )
            }
            // 2024 PHB Zealot Barbarian Lv 3+: Warrior of the Gods (4/5/6/7 d12 healing dice per Long Rest)
            if (cls.classId.equals("barbarian", ignoreCase = true) && cls.level >= 3 &&
                cls.subclassId?.contains("zealot", ignoreCase = true) == true &&
                addedResourceIds.add("warrior-of-the-gods")
            ) {
                val maxDice = when {
                    cls.level >= 17 -> 7
                    cls.level >= 12 -> 6
                    cls.level >= 6 -> 5
                    else -> 4
                }
                val used = existingResourceUsage["warrior-of-the-gods"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "warrior-of-the-gods",
                            classId = "barbarian",
                            subclassId = cls.subclassId,
                            name = "Warrior of the Gods",
                            description = "2024 PHB: Bonus Action to spend any number of d12 dice from this pool ($maxDice d12s/Long Rest) and regain HP equal to the roll.",
                            maxFormula = maxDice.toString(),
                            rechargeOn = "long",
                            unlockLevel = 3
                        ),
                        used = used,
                        max = maxDice
                    )
                )
            }
            // 2024 PHB Stars Druid Lv 6+: Cosmic Omen (PB uses per Long Rest — Weal/Woe ±1d6)
            if (cls.classId.equals("druid", ignoreCase = true) && cls.level >= 6 &&
                cls.subclassId?.contains("stars", ignoreCase = true) == true &&
                addedResourceIds.add("cosmic-omen")
            ) {
                val used = existingResourceUsage["cosmic-omen"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "cosmic-omen",
                            classId = "druid",
                            subclassId = cls.subclassId,
                            name = "Cosmic Omen",
                            description = "2024 PHB: Reaction to add +1d6 (Weal) or subtract -1d6 (Woe) on a D20 Test within 30 ft. (PB/Long Rest).",
                            maxFormula = "proficiency",
                            rechargeOn = "long",
                            unlockLevel = 6
                        ),
                        used = used,
                        max = pb
                    )
                )
            }
            // 2024 PHB Evoker Wizard Lv 14+: Overchannel (1/Long Rest free max damage on a Lv 1–5 Wizard spell)
            if (cls.classId.equals("wizard", ignoreCase = true) && cls.level >= 14 &&
                cls.subclassId?.contains("evoker", ignoreCase = true) == true &&
                addedResourceIds.add("overchannel")
            ) {
                val used = existingResourceUsage["overchannel"]?.usedUses ?: 0
                trackedResources.add(
                    TrackedResource(
                        resource = RuleResource(
                            id = "overchannel",
                            classId = "wizard",
                            subclassId = cls.subclassId,
                            name = "Overchannel",
                            description = "2024 PHB: Maximize all rolled damage dice of a Level 1–5 Wizard spell (1/Long Rest without necrotic backlash).",
                            maxFormula = "1",
                            rechargeOn = "long",
                            unlockLevel = 14
                        ),
                        used = used,
                        max = 1
                    )
                )
            }
        }

        // 11b. Species & Feat Resources (2024 PHB: Dragonborn Breath Weapon, Goliath Giant Ancestry, Orc Adrenaline Rush, Aasimar, Lucky feat)
        val charFeatIds = (char.feats?.map { it.id.lowercase() } ?: emptyList()).toSet()
        catalog.resources.filter { res ->
            res.sourceType == "species" || res.sourceType == "feat"
        }.forEach { res ->
            val srcId = (res.sourceId ?: "").lowercase()
            val matches = when (res.sourceType) {
                "species" -> srcId.isNotBlank() && char.raceId.lowercase().startsWith(srcId) && totalLevel >= res.unlockLevel
                "feat" -> srcId.isNotBlank() && charFeatIds.contains(srcId) && totalLevel >= res.unlockLevel
                else -> false
            }
            if (matches && addedResourceIds.add(res.id)) {
                val maxUses = computeResourceMax(res, totalLevel)
                val used = existingResourceUsage[res.id]?.usedUses ?: 0
                trackedResources.add(TrackedResource(resource = res, used = used, max = maxUses))
            }
        }
        // Batch 6 Synthetic Feat & Epic Boon Resources
        if (charFeatIds.contains("mage-slayer") && addedResourceIds.add("mage-slayer-guarded-mind")) {
            val used = existingResourceUsage["mage-slayer-guarded-mind"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "mage-slayer-guarded-mind",
                        sourceType = "feat",
                        sourceId = "mage-slayer",
                        name = "Guarded Mind (Mage Slayer)",
                        description = "2024 PHB: If you fail an INT, WIS, or CHA saving throw, cause yourself to succeed instead (1/Short or Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "short",
                        unlockLevel = 4
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        if (charFeatIds.contains("inspiring-leader") && addedResourceIds.add("inspiring-leader-bolster")) {
            val used = existingResourceUsage["inspiring-leader-bolster"]?.usedUses ?: 0
            val ilMod = max(effModMap["cha"] ?: 0, effModMap["wis"] ?: 0)
            val ilTemp = max(1, totalLevel + ilMod)
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "inspiring-leader-bolster",
                        sourceType = "feat",
                        sourceId = "inspiring-leader",
                        name = "Inspiring Leader (+$ilTemp Temp HP)",
                        description = "2024 PHB: After a Short or Long Rest, bolster yourself and up to 6 allies with $ilTemp Temporary HP (Level + WIS/CHA mod).",
                        maxFormula = "1",
                        rechargeOn = "short",
                        unlockLevel = 4
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        if (charFeatIds.contains("chef") && addedResourceIds.add("chef-treats")) {
            val used = existingResourceUsage["chef-treats"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "chef-treats",
                        sourceType = "feat",
                        sourceId = "chef",
                        name = "Chef's Bolstering Treats (+$pb Temp HP)",
                        description = "2024 PHB: Craft $pb treats per Long Rest (Bonus Action to eat for +$pb Temp HP). Allies also heal +1d8 extra HP when spending Hit Dice on a Short Rest.",
                        maxFormula = "proficiency",
                        rechargeOn = "long",
                        unlockLevel = 4
                    ),
                    used = used,
                    max = pb
                )
            )
        }
        if (charFeatIds.contains("boon-fate") && addedResourceIds.add("boon-fate")) {
            val used = existingResourceUsage["boon-fate"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "boon-fate",
                        sourceType = "feat",
                        sourceId = "boon-fate",
                        name = "Boon of Fate (±2d4 D20 Test)",
                        description = "2024 PHB Epic Boon: Add or subtract 2d4 to any D20 Test within 60 ft. (recharges on Initiative or Short/Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "short",
                        unlockLevel = 19
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        if (charFeatIds.contains("boon-recovery") && addedResourceIds.add("boon-recovery-pool")) {
            val used = existingResourceUsage["boon-recovery-pool"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "boon-recovery-pool",
                        sourceType = "feat",
                        sourceId = "boon-recovery",
                        name = "Recover Vitality (Boon of Recovery • d10 Pool)",
                        description = "2024 PHB Epic Boon: Bonus Action to spend any number of d10s (10d10/Long Rest) to regain HP. Also grants Last Stand (1/LR revive at ½ Max HP when dropping to 0 HP).",
                        maxFormula = "10",
                        rechargeOn = "long",
                        unlockLevel = 19
                    ),
                    used = used,
                    max = 10
                )
            )
        }
        // Batch 4 Synthetic High-Tier Capstone Resources (Paladin Lv 20 Capstone, Moon Druid Moonlight Step, Archdruid Nature Magician, Fiend Hurl Through Hell, Diviner Third Eye)
        val palClsCap = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }
        if ((palClsCap?.level ?: 0) >= 20 && !palClsCap?.subclassId.isNullOrBlank() && addedResourceIds.add("paladin-capstone")) {
            val used = existingResourceUsage["paladin-capstone"]?.usedUses ?: 0
            val capName = when {
                palClsCap!!.subclassId!!.contains("devotion", ignoreCase = true) -> "Holy Nimbus (Paladin Lv 20)"
                palClsCap.subclassId!!.contains("glory", ignoreCase = true) -> "Living Legend (Paladin Lv 20)"
                palClsCap.subclassId!!.contains("ancients", ignoreCase = true) -> "Elder Champion (Paladin Lv 20)"
                palClsCap.subclassId!!.contains("vengeance", ignoreCase = true) -> "Avenging Angel (Paladin Lv 20)"
                else -> "Sacred Oath Capstone (Paladin Lv 20)"
            }
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "paladin-capstone",
                        sourceType = "subclass",
                        sourceId = palClsCap.subclassId!!,
                        name = capName,
                        description = "2024 PHB Paladin Lv 20 Capstone (1/Long Rest, or expend a 5th-level Spell Slot to restore).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 20
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isMoonDruid10PlusRes = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("moon", ignoreCase = true) == true)
        } == true
        if (isMoonDruid10PlusRes && addedResourceIds.add("moonlight-step")) {
            val used = existingResourceUsage["moonlight-step"]?.usedUses ?: 0
            val wisMax = max(1, effModMap["wis"] ?: 1)
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "moonlight-step",
                        sourceType = "subclass",
                        sourceId = "druid-moon",
                        name = "Moonlight Step (30 ft. Teleport + Adv)",
                        description = "2024 PHB Moon Druid Lv 10+: Bonus Action teleport 30 ft. + Advantage on next attack roll (WIS mod/Long Rest, or spend a Level 2+ slot).",
                        maxFormula = "wis_mod",
                        rechargeOn = "long",
                        unlockLevel = 10
                    ),
                    used = used,
                    max = wisMax
                )
            )
        }
        val druidLvlCap = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }?.level ?: 0
        if (druidLvlCap >= 20 && addedResourceIds.add("nature-magician")) {
            val used = existingResourceUsage["nature-magician"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "nature-magician",
                        sourceType = "class",
                        sourceId = "druid",
                        name = "Nature Magician (Archdruid Lv 20)",
                        description = "2024 PHB Archdruid: Convert Wild Shape uses into a Spell Slot of level 2 × uses converted (1/Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 20
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isFiendWarlock14Plus = char.classes?.any {
            it.classId.equals("warlock", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("fiend", ignoreCase = true) == true)
        } == true
        if (isFiendWarlock14Plus && addedResourceIds.add("hurl-through-hell")) {
            val used = existingResourceUsage["hurl-through-hell"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "hurl-through-hell",
                        sourceType = "subclass",
                        sourceId = "warlock-fiend",
                        name = "Hurl Through Hell (8d10 Psychic)",
                        description = "2024 PHB Fiend Warlock Lv 14+: On hit, CHA Save vs 8d10 Psychic damage & banishment until end of next turn (1/Long Rest, or spend 1 Pact Slot).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 14
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isDiviner10Plus = char.classes?.any {
            it.classId.equals("wizard", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("diviner", ignoreCase = true) == true)
        } == true
        if (isDiviner10Plus && addedResourceIds.add("the-third-eye")) {
            val used = existingResourceUsage["the-third-eye"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "the-third-eye",
                        sourceType = "subclass",
                        sourceId = "wizard-diviner",
                        name = "The Third Eye (Diviner Lv 10+)",
                        description = "2024 PHB Diviner Lv 10+: Bonus Action — gain 120 ft. Darkvision, Greater Comprehension, or See Invisibility until next Rest (1/Short or Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "short",
                        unlockLevel = 10
                    ),
                    used = used,
                    max = 1
                )
            )
        }

        // Batch 3 Synthetic Class/Subclass Tracked Resources (Cleric Lv 10 Divine Intervention, Wild Magic Tides of Chaos, Draconic Lv 14 Dragon Wings, Clockwork Lv 14 Trance of Order)
        val clericLvlForSyn = char.classes?.find { it.classId.equals("cleric", ignoreCase = true) }?.level ?: 0
        if (clericLvlForSyn >= 10 && addedResourceIds.add("divine-intervention")) {
            val used = existingResourceUsage["divine-intervention"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "divine-intervention",
                        sourceType = "class",
                        sourceId = "cleric",
                        name = "Divine Intervention",
                        description = "2024 PHB Cleric Lv 10+: 1/Long Rest Magic Action — cast any Cleric spell of Level 5 or lower (not a Reaction) without expending a Spell Slot or Material components.",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 10
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isWildMagicSorc = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("wild", ignoreCase = true) == true)
        } == true
        if (isWildMagicSorc && addedResourceIds.add("tides-of-chaos")) {
            val used = existingResourceUsage["tides-of-chaos"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "tides-of-chaos",
                        sourceType = "subclass",
                        sourceId = "sorcerer-wild",
                        name = "Tides of Chaos",
                        description = "2024 PHB Wild Magic Lv 3+: Gain Advantage on one D20 Test (1/Long Rest, or immediately recharged when you trigger a Wild Magic Surge).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 3
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isDraconicSorc14Plus = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("draconic", ignoreCase = true) == true)
        } == true
        if (isDraconicSorc14Plus && addedResourceIds.add("dragon-wings")) {
            val used = existingResourceUsage["dragon-wings"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "dragon-wings",
                        sourceType = "subclass",
                        sourceId = "sorcerer-draconic",
                        name = "Dragon Wings (60 ft. Fly)",
                        description = "2024 PHB Draconic Sorcery Lv 14+: Bonus Action for 1 hour — sprout dragon wings with 60 ft. Fly Speed (1/Long Rest, or spend 3 Sorcery Points).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 14
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        val isClockworkSorc14Plus = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 14 && (it.subclassId?.contains("clockwork", ignoreCase = true) == true)
        } == true
        if (isClockworkSorc14Plus && addedResourceIds.add("trance-of-order")) {
            val used = existingResourceUsage["trance-of-order"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "trance-of-order",
                        sourceType = "subclass",
                        sourceId = "sorcerer-clockwork",
                        name = "Trance of Order (Min-10 d20)",
                        description = "2024 PHB Clockwork Sorcery Lv 14+: Bonus Action for 1 min — treat d20 rolls of 9 or lower as 10 on all D20 Tests, and attacks against you can't benefit from Advantage (1/Long Rest, or spend 5 Sorcery Points).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 14
                    ),
                    used = used,
                    max = 1
                )
            )
        }

        // Batch 7 Synthetic Species Active Resources (Goliath Large Form Lv 5+, Dragonborn Draconic Flight Lv 5+, Dwarf Stonecunning)
        val raceIdLowerForRes = char.raceId.lowercase()
        val traitIdsLowerForRes = (char.traits?.map { it.id.lowercase() } ?: emptyList()).toSet()
        if ((raceIdLowerForRes.startsWith("goliath") || traitIdsLowerForRes.contains("large-form")) &&
            totalLevel >= 5 && addedResourceIds.add("large-form")
        ) {
            val used = existingResourceUsage["large-form"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "large-form",
                        sourceType = "species",
                        sourceId = "goliath",
                        name = "Large Form (Goliath Lv 5+)",
                        description = "2024 PHB: Bonus Action for 10 min — become Large (2× carry), gain Advantage on STR checks, and +10 ft. Speed (1/Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 5
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        if ((raceIdLowerForRes.startsWith("dragonborn") || traitIdsLowerForRes.contains("draconic-flight")) &&
            totalLevel >= 5 && addedResourceIds.add("draconic-flight")
        ) {
            val used = existingResourceUsage["draconic-flight"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "draconic-flight",
                        sourceType = "species",
                        sourceId = "dragonborn",
                        name = "Draconic Flight (Dragonborn Lv 5+)",
                        description = "2024 PHB: Bonus Action for 10 min — sprout spectral wings gaining a Fly Speed equal to your Walking Speed (1/Long Rest).",
                        maxFormula = "1",
                        rechargeOn = "long",
                        unlockLevel = 5
                    ),
                    used = used,
                    max = 1
                )
            )
        }
        if ((raceIdLowerForRes.startsWith("dwarf") || traitIdsLowerForRes.contains("stonecunning")) &&
            addedResourceIds.add("stonecunning")
        ) {
            val used = existingResourceUsage["stonecunning"]?.usedUses ?: 0
            trackedResources.add(
                TrackedResource(
                    resource = RuleResource(
                        id = "stonecunning",
                        sourceType = "species",
                        sourceId = "dwarf",
                        name = "Stonecunning (60 ft. Tremorsense)",
                        description = "2024 PHB: Bonus Action for 10 min — gain 60 ft. Tremorsense on stone surfaces (PB/Long Rest).",
                        maxFormula = "proficiency",
                        rechargeOn = "long",
                        unlockLevel = 1
                    ),
                    used = used,
                    max = pb
                )
            )
        }

        // 12. Resolve Combat Stats (AC, Initiative, Speed, Darkvision, Encumbrance)
        val acResult = ArmorClassCalculator.calculateArmorClass(effChar, resolvedInventory, modSources, conditionContext)
        val dexMod = effModMap["dex"] ?: 0
        val initModBonus = ModifierCalculator.calculateStatWithModifiers(0, "initiative", modSources, conditionContext)
        // Alert feat already has { type: 'bonus', target: 'initiative', value: 'proficiency' } in 11-feats.json; avoid double-adding!
        val hasAlertFeat = char.feats?.any { it.id == "alert" } == true
        val alertAlreadyInMods = modSources.any { src ->
            src.id == "alert" && src.modifiers.any { it.target.equals("initiative", ignoreCase = true) }
        }
        val alertProfBonus = if (hasAlertFeat && !alertAlreadyInMods) pb else 0
        val isGloomStalker = char.classes?.any {
            it.classId == "ranger" && it.level >= 3 && (it.subclassId?.contains("gloom", ignoreCase = true) == true)
        } == true
        val gloomInitBonus = if (isGloomStalker) max(0, effModMap["wis"] ?: 0) else 0
        // 2024 PHB p. 60: Jack of All Trades applies ONLY to skill proficiency checks, NOT Initiative
        val initExhPenalty = char.exhaustion * 2 // 2024 PHB: Initiative is a D20 Test, reduced by Exhaustion!
        val initiative = dexMod + char.initiativeBonus + initModBonus + alertProfBonus + gloomInitBonus - initExhPenalty

        val baseRaceSpeed = RaceLogic.resolve(char).speed
        // 2024 PHB Monk Unarmored Movement: Lv 2 (+10), Lv 6 (+15), Lv 10 (+20), Lv 14 (+25), Lv 18 (+30) — NO armor AND NO shield!
        val monkLvlForSpeed = char.classes?.find { it.classId.equals("monk", ignoreCase = true) }?.level ?: 0
        val effectiveUnarmoredNoShield = if (activeWildShape != null) true else (!conditionContext.isWearingArmor && !conditionContext.isWieldingShield)
        val effectiveNoHeavyArmor = if (activeWildShape != null) true else !conditionContext.isWearingHeavyArmor
        val extraMonkSpeed = if (monkLvlForSpeed >= 6 && effectiveUnarmoredNoShield) {
            when {
                monkLvlForSpeed >= 18 -> 20
                monkLvlForSpeed >= 14 -> 15
                monkLvlForSpeed >= 10 -> 10
                else -> 5
            }
        } else 0
        // Filter seed speed modifiers whose conditions aren't met (e.g., Monk Lv 2 Unarmored Movement with Shield, Barbarian Fast Movement / Ranger Roving in Heavy Armor)
        val filteredSpeedSources = modSources.map { src ->
            val srcNameLower = src.name.lowercase()
            val blocked = when {
                srcNameLower.contains("unarmored movement") && !effectiveUnarmoredNoShield -> true
                (srcNameLower.contains("fast movement") || srcNameLower.contains("roving")) && !effectiveNoHeavyArmor -> true
                else -> false
            }
            if (blocked) src.copy(modifiers = src.modifiers.filterNot { it.target.equals("speed", ignoreCase = true) }.toTypedArray()) else src
        }.toTypedArray()
        val speedCtx = if (activeWildShape != null) {
            conditionContext.copy(isWearingArmor = false, isWearingHeavyArmor = false, isWieldingShield = false)
        } else conditionContext
        // 2024 PHB p. 219: Wearing Heavy Armor without meeting its STR requirement reduces Speed by 10 ft.
        val heavyArmorStrPenalty = if (activeWildShape == null && resolvedInventory.any { inv ->
                inv.equipped && (inv.item.strengthRequirement ?: 0) > (effScoreMap["str"] ?: 10)
            }
        ) 10 else 0
        val isGloryPaladin7Plus = char.classes?.any {
            it.classId.equals("paladin", ignoreCase = true) && it.level >= 7 && (it.subclassId?.contains("glory", ignoreCase = true) == true)
        } == true
        val gloryAuraSpeed = if (isGloryPaladin7Plus && !isIncapacitated) 10 else 0
        val hasBoonSpeed = charFeatIds.contains("boon-speed")
        val boonSpeedInMods = filteredSpeedSources.any { src ->
            src.id.equals("boon-speed", ignoreCase = true) && src.modifiers.any { it.target.equals("speed", ignoreCase = true) }
        }
        val boonSpeedFallback = if (hasBoonSpeed && !boonSpeedInMods) 30 else 0
        val isLargeFormActive = char.activeModifiers?.any {
            it.sourceId.equals("large-form", ignoreCase = true) ||
                it.modifier.target.equals("large_form", ignoreCase = true)
        } == true
        val largeFormSpeedBonus = if (isLargeFormActive) 10 else 0
        val rawSpeedBase = if (activeWildShape != null) {
            ModifierCalculator.calculateStatWithModifiers(activeWildShape.speedFt, "speed", filteredSpeedSources, speedCtx) + extraMonkSpeed + gloryAuraSpeed + boonSpeedFallback + largeFormSpeedBonus
        } else {
            ModifierCalculator.calculateStatWithModifiers(baseRaceSpeed, "speed", filteredSpeedSources, speedCtx) + extraMonkSpeed + gloryAuraSpeed + boonSpeedFallback + largeFormSpeedBonus - heavyArmorStrPenalty
        }
        val speedMultiplier = (char.activeModifiers ?: emptyArray())
            .filter { it.modifier.type.equals("speed_multiplier", ignoreCase = true) }
            .mapNotNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() }
            .filter { it > 1 }
            .maxOrNull() ?: 1
        val rawSpeed = rawSpeedBase * speedMultiplier
        val speed = if (isGrappled || isRestrained || isParalyzedOrStunnedOrUnconscious || char.exhaustion >= 6) {
            0
        } else {
            max(0, rawSpeed - (char.exhaustion * 5))
        }

        val humanoidDarkvision = CombatRules.calculateDarkvision(char, resolvedInventory, catalog, activeChosenFeatureIds)
        val darkvision = if (activeWildShape != null) max(humanoidDarkvision, activeWildShape.darkvisionFt) else humanoidDarkvision
        val currentWeight = resolvedInventory.sumOf {
            if (it.item.fixedWeight) it.item.weightAmount else it.item.weightAmount * it.quantity
        }
        val strScore = effScoreMap["str"] ?: 10
        val effectiveSizeCat = activeWildShape?.sizeCategory
            ?: if (isLargeFormActive) "Large" else char.size
        val sizeCarryMult = when (effectiveSizeCat.lowercase()) {
            "tiny" -> 0.5
            "large" -> 2.0
            "huge" -> 4.0
            "gargantuan" -> 8.0
            else -> 1.0
        }
        val hasPowerfulBuild = char.raceId.startsWith("goliath", ignoreCase = true) ||
            (char.traits?.any { it.id.contains("powerful-build", ignoreCase = true) } == true)
        val powerfulBuildMultiplier = if (hasPowerfulBuild) 2.0 else 1.0
        val maxCarryWeight = strScore * 15.0 * sizeCarryMult * powerfulBuildMultiplier
        val passivePerception = skills.find { it.key == "perception" }?.passive ?: (10 + (effModMap["wis"] ?: 0))

        // 2024 PHB Wild Shape AC: Retain Unarmored Defense (using beast STR/DEX/CON + Druid WIS) & active AC spells (Shield, Shield of Faith, Barkskin, Mage Armor)
        val wsAcResult = if (activeWildShape != null) {
            val wsUnarmoredCtx = conditionContext.copy(isWearingArmor = false, isWearingHeavyArmor = false, isWieldingShield = false)
            val equippedItemIds = resolvedInventory.filter { it.equipped }.map { it.item.id }.toSet()
            val wsSpellAndFeatureSources = modSources.filter { src ->
                src.id !in equippedItemIds // Equipment merges into beast form
            }.toTypedArray()
            val wsUnarmoredRes = ArmorClassCalculator.calculateArmorClass(effChar, emptyArray(), wsSpellAndFeatureSources, wsUnarmoredCtx)
            // Also compute beast base AC + active bonus AC spells + Barkskin set floor
            var beastTotal = activeWildShape.armorClass
            var beastBreak = "${activeWildShape.name} (${activeWildShape.armorClass})"
            wsSpellAndFeatureSources.forEach { src ->
                if (src.id.equals("mage-armor", ignoreCase = true) || src.id.equals("inv-armor-of-shadows", ignoreCase = true)) return@forEach
                src.modifiers.forEach { mod ->
                    if (mod.target.equals("ac", ignoreCase = true) && mod.type.equals("bonus", ignoreCase = true)) {
                        if (!mod.condition.isNullOrEmpty() && !ConditionEvaluator.isConditionMet(ModifierCondition.fromKey(mod.condition), wsUnarmoredCtx)) return@forEach
                        val b = mod.valueStr.toIntOrNull() ?: 0
                        if (b != 0) {
                            beastTotal += b
                            beastBreak += " + $b (${src.name})"
                        }
                    }
                }
            }
            wsSpellAndFeatureSources.forEach { src ->
                src.modifiers.forEach { mod ->
                    if (mod.target.equals("ac", ignoreCase = true) && mod.type.equals("set", ignoreCase = true)) {
                        if (!mod.condition.isNullOrEmpty() && !ConditionEvaluator.isConditionMet(ModifierCondition.fromKey(mod.condition), wsUnarmoredCtx)) return@forEach
                        val s = mod.valueStr.toIntOrNull() ?: 0
                        if (s > beastTotal) {
                            beastTotal = s
                            beastBreak = "$s (${src.name} AC Floor)"
                        }
                    }
                }
            }
            if (wsUnarmoredRes.value > beastTotal) wsUnarmoredRes else AcCalculationResult(beastTotal, activeWildShape.name, beastBreak)
        } else null

        val effectiveAcValue = when {
            wsAcResult != null -> wsAcResult.value
            char.armorClass != null -> char.armorClass
            else -> acResult.value
        }
        val effectiveAcSource = wsAcResult?.source ?: acResult.source
        val effectiveAcBreakdown = wsAcResult?.breakdown ?: acResult.breakdown

        // 2024 PHB Special Movement Speeds (Climb, Swim, Fly), Senses (Blindsight, Truesight), & Condition Immunities
        val rangerLvlForMobility = char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }?.level ?: 0
        val isThief3Plus = char.classes?.any {
            it.classId.equals("rogue", ignoreCase = true) && it.level >= 3 && (it.subclassId?.contains("thief", ignoreCase = true) == true)
        } == true
        val isSeaDruid6Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 6 && (it.subclassId?.contains("sea", ignoreCase = true) == true)
        } == true
        val isSeaDruid10Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("sea", ignoreCase = true) == true)
        } == true
        val isStarsDruid10Plus = char.classes?.any {
            it.classId.equals("druid", ignoreCase = true) && it.level >= 10 && (it.subclassId?.contains("stars", ignoreCase = true) == true)
        } == true
        val activeCompIdLower = char.proficiencies?.activeCompanionId?.lowercase() ?: ""
        val activeModsList = char.activeModifiers ?: emptyArray()
        val isDraconicFlightActive = activeModsList.any { it.sourceId.equals("draconic-flight", ignoreCase = true) }
        val isWrathOfSeaActive = activeModsList.any { it.sourceId.equals("wrath-of-the-sea", ignoreCase = true) }
        val isFlySpellActive = activeModsList.any { it.sourceId.equals("fly", ignoreCase = true) } ||
            knownSpells.any { it.isConcentrating && it.spell.id.equals("fly", ignoreCase = true) }
        val activeClimbModMax = activeModsList
            .filter { it.modifier.type.equals("climb_speed", ignoreCase = true) }
            .maxOfOrNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: speed } ?: 0
        val activeSwimModMax = activeModsList
            .filter { it.modifier.type.equals("swim_speed", ignoreCase = true) }
            .maxOfOrNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: speed } ?: 0
        val activeFlyModMax = activeModsList
            .filter { it.modifier.type.equals("fly_speed", ignoreCase = true) }
            .maxOfOrNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: speed } ?: 0

        val hasWildHeartPanther = activeChosenFeatureIds.contains("wildheart-aspect-panther")
        val hasWildHeartSalmon = activeChosenFeatureIds.contains("wildheart-aspect-salmon")
        val hasWildHeartFalcon = activeChosenFeatureIds.contains("wildheart-power-falcon")

        val climbSpeed = if (speed == 0) 0 else maxOf(
            0,
            if (rangerLvlForMobility >= 6 && effectiveNoHeavyArmor) speed else 0,
            if (isThief3Plus) speed else 0,
            if (hasWildHeartPanther) speed else 0,
            activeClimbModMax
        )
        val swimSpeed = if (speed == 0) 0 else maxOf(
            0,
            if (rangerLvlForMobility >= 6 && effectiveNoHeavyArmor) speed else 0,
            if (isSeaDruid6Plus) speed else 0,
            if (hasWildHeartSalmon) speed else 0,
            activeSwimModMax
        )
        val flySpeed = if (speed == 0) 0 else maxOf(
            0,
            if (isDraconicFlightActive) speed else 0,
            if (isSeaDruid10Plus && isWrathOfSeaActive) speed else 0,
            if (isStarsDruid10Plus && activeCompIdLower == "starry-dragon") 20 else 0,
            if (hasWildHeartFalcon && isRaging && !conditionContext.isWearingArmor) speed else 0,
            if (isFlySpellActive) 60 else 0,
            activeFlyModMax
        )
        val hasBlindFighting = charFeatIds.contains("skulker") ||
            charFeatIds.contains("fighting-style-blind-fighting") ||
            activeChosenFeatureIds.contains("fs-blind-fighting")
        val activeBlindsightMod = activeModsList
            .filter { it.modifier.type.equals("blindsight", ignoreCase = true) }
            .maxOfOrNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: 0 } ?: 0
        val blindsight = maxOf(
            0,
            if (rangerLvlForMobility >= 18) 30 else 0, // 2024 PHB Ranger Lv 18 Feral Senses
            if (hasBlindFighting) 10 else 0,
            activeBlindsightMod
        )
        val activeTruesightMod = activeModsList
            .filter { it.modifier.type.equals("truesight", ignoreCase = true) }
            .maxOfOrNull { it.modifier.value ?: it.modifier.valueString?.toIntOrNull() ?: 0 } ?: 0
        val truesight = maxOf(
            0,
            if (charFeatIds.contains("boon-truesight")) 60 else 0,
            if (activeChosenFeatureIds.contains("inv-witch-sight")) 30 else 0,
            activeTruesightMod
        )
        val conditionImmunities = CombatRules.resolveConditionImmunities(char).keys.toTypedArray()

        val combatStats = ResolvedCombatStats(
            armorClass = effectiveAcValue,
            armorClassBreakdown = effectiveAcBreakdown,
            armorClassSource = effectiveAcSource,
            initiative = initiative,
            speed = speed,
            proficiencyBonus = pb,
            passivePerception = passivePerception,
            extraAttacks = maxExtraAttacks,
            darkvision = darkvision,
            climbSpeed = climbSpeed,
            swimSpeed = swimSpeed,
            flySpeed = flySpeed,
            blindsight = blindsight,
            truesight = truesight,
            conditionImmunities = conditionImmunities,
            currentWeight = currentWeight,
            maxCarryWeight = maxCarryWeight
        )

        // 13. Collect Available Combat Riders, Causal Trigger Matrix, Companion Forms & Build Action Catalog
        val availableRiders = CombatRules.collectAvailableRiders(char, knownSpells, catalog, activeChosenFeatureIds)
        val activeTriggerMatrix = CombatRules.buildCausalTriggerMatrix(
            char,
            resolvedInventory,
            distinctFeatures,
            availableRiders,
            catalog,
            masteredWeaponIdSet,
            activeChosenFeatureIds
        )
        val availableCompanions = CompanionRules.buildAvailableCompanions(
            char,
            knownSpells,
            spellcastingStats,
            effModMap,
            pb,
            activeChosenFeatureIds
        )
        val activeCompanion = availableCompanions.find { it.id == char.proficiencies?.activeCompanionId }
        val companionHpCurrent = if (activeCompanion != null) {
            (char.proficiencies?.companionHpCurrent ?: activeCompanion.maxHp).coerceIn(0, activeCompanion.maxHp)
        } else 0

        val actions = CombatRules.buildActionCatalog(
            char = effChar,
            effModMap = effModMap,
            pb = pb,
            inventory = resolvedInventory,
            knownSpells = knownSpells,
            spellcastingStats = spellcastingStats,
            availableRiders = availableRiders,
            spellGrantSlots = spellGrantSlots,
            modSources = modSources,
            conditionContext = conditionContext,
            catalog = catalog,
            masteredWeaponIds = masteredWeaponIdSet,
            activeChosenFeatureIds = activeChosenFeatureIds
        )

        // 2024 PHB: Wild Shape retains your own Hit Points (calculated from humanoid CON, not beast CON)
        // Keep syncedChar.size as the character's permanent humanoid size; activeWildShape.sizeCategory holds the beast form size.
        val effectiveMaxHp = CombatRules.calculateEffectiveMaxHp(baseEffChar, resolvedInventory, distinctFeatures, catalog)
        val syncedChar = char.copy(
            level = totalLevel,
            hpMax = effectiveMaxHp,
            hpCurrent = char.hpCurrent.coerceIn(0, max(effectiveMaxHp, char.hpCurrent))
        )

        return ResolvedCharacterSheet(
            character = syncedChar,
            abilityScores = abilityScores,
            combatStats = combatStats,
            skills = skills,
            savingThrows = savingThrows,
            spellcastingStats = spellcastingStats,
            spellSlots = spellSlots,
            knownCantripsCount = knownCantripsCount,
            preparedSpellsCount = preparedCount,
            maxPreparedSpells = maxPreparedSpells,
            maxCantrips = maxCantrips,
            spellPrepMode = spellPrepMode,
            spellGrantSlots = spellGrantSlots,
            inventoryItems = resolvedInventory,
            knownSpells = knownSpells,
            availableClassSpells = availableClassSpells,
            activeConditions = activeConditions,
            trackedResources = trackedResources.toTypedArray(),
            classFeatures = distinctFeatures,
            proficiencies = resolvedProfs,
            actions = actions,
            availableRiders = availableRiders,
            activeTriggerMatrix = activeTriggerMatrix,
            featureChoiceSlots = featureChoiceSlots,
            weaponMasteryLimit = weaponMasteryLimit,
            masteredWeaponIds = masteredWeaponIds,
            availableCompanions = availableCompanions,
            activeCompanion = activeCompanion,
            companionHpCurrent = companionHpCurrent,
            pendingSkillGrants = pendingGrants.toTypedArray(),
            hasArmorPenalty = hasArmorPenalty,
            canLevelUp = Leveling.canLevelUp(char.classes ?: emptyArray(), char.xp),
            nextLevelXp = Leveling.getXpForLevel((totalLevel + 1).coerceAtMost(20)),
            concentrationSpellName = knownSpells.find { it.isConcentrating }?.spell?.name
        )
    }


    fun dispatch(rawCharacter: Character, catalog: RulesCatalog, command: GameCommandPayload): EngineResult =
        CommandDispatcher.dispatch(rawCharacter, catalog, command)
}
