package org.dndcharacter.server

import kotlin.math.floor
import kotlin.math.max
import org.dndcharacter.shared.engine.GameEngine
import org.dndcharacter.shared.mechanics.Leveling
import org.dndcharacter.shared.model.*

/**
 * Shared 2024 D&D 5e Character Builder used by both stateless live preview
 * (`POST /api/engine/characters/preview`) and atomic creation (`POST /api/engine/characters`).
 */
object CharacterBuilderService {

    fun buildDraft(req: CreateCharacterRequest, catalog: RulesCatalog): Character {
        val safeLevel = req.level.coerceIn(1, Leveling.MAX_LEVEL)
        val ruleClass = catalog.classes.find { it.id.equals(req.classId, ignoreCase = true) }
        val resolvedSubclass = if (safeLevel >= 3) {
            req.subclassId?.takeIf { it.isNotBlank() }?.let { subReq ->
                catalog.subclasses.find {
                    it.id.equals(subReq, ignoreCase = true) ||
                        (it.classId.equals(req.classId, ignoreCase = true) &&
                            (it.id.endsWith("-$subReq", ignoreCase = true) || it.name.contains(subReq, ignoreCase = true)))
                }
            }
        } else {
            null
        }
        val background = req.backgroundId?.takeIf { it.isNotBlank() }?.let { bgId ->
            catalog.backgrounds.find { it.id.equals(bgId, ignoreCase = true) }
        }

        // Determine if an Epic Boon feat is included (lifts ASI cap from 20 to 30 per 2024 PHB)
        val allRequestedFeatIds = buildList {
            val primaryOriginFeat = req.originFeatId?.takeIf { it.isNotBlank() } ?: background?.originFeatId
            if (!primaryOriginFeat.isNullOrBlank()) add(primaryOriginFeat)
            if (req.raceId.startsWith("human", ignoreCase = true) && !req.humanOriginFeatId.isNullOrBlank()) {
                add(req.humanOriginFeatId)
            }
            req.additionalFeatIds.filter { it.isNotBlank() }.forEach { add(it) }
        }
        val hasEpicBoon = allRequestedFeatIds.any { fId ->
            val rf = catalog.feats.find { it.id.equals(fId, ignoreCase = true) }
            rf?.category.equals("epic_boon", ignoreCase = true) || fId.startsWith("boon-", ignoreCase = true)
        }
        val abilityCap = if (hasEpicBoon) 30 else 20

        fun abilityVal(code: String, defaultVal: Int): Int {
            val base = req.baseAbilities[code] ?: req.baseAbilities[code.lowercase()] ?: defaultVal
            val bgBonus = req.backgroundBonuses[code] ?: req.backgroundBonuses[code.lowercase()] ?: 0
            val asiBonus = req.asiBonuses[code] ?: req.asiBonuses[code.lowercase()] ?: 0
            return (base + bgBonus + asiBonus).coerceIn(1, max(base, abilityCap))
        }

        val strScore = abilityVal("STR", 15)
        val dexScore = abilityVal("DEX", 14)
        val conScore = abilityVal("CON", 13)
        val intScore = abilityVal("INT", 12)
        val wisScore = abilityVal("WIS", 10)
        val chaScore = abilityVal("CHA", 8)

        // Assemble Feats (allowing repeatable feats like Magic Initiate or Skilled)
        val initialFeats = mutableListOf<CharacterFeat>()
        val seenNonRepeatable = mutableSetOf<String>()
        allRequestedFeatIds.forEach { fId ->
            val rf = catalog.feats.find { it.id.equals(fId, ignoreCase = true) } ?: return@forEach
            if (!rf.repeatable && !seenNonRepeatable.add(rf.id.lowercase())) return@forEach
            initialFeats.add(
                CharacterFeat(
                    id = rf.id,
                    name = rf.name,
                    description = rf.description,
                    modifiers = rf.modifiers
                )
            )
        }

        // Species traits (match both direct trait.race prefix and base species prefix)
        val raceLower = req.raceId.lowercase()
        val baseRacePrefix = raceLower.substringBefore("-")
        val initialTraits = catalog.traits
            .filter { tr ->
                val trRace = tr.race?.lowercase() ?: return@filter false
                raceLower == trRace || raceLower.startsWith("$trRace-") || (trRace == baseRacePrefix && raceLower.startsWith(trRace))
            }
            .distinctBy { it.id }
            .map { rt ->
                CharacterTrait(
                    id = rt.id,
                    name = rt.name,
                    description = rt.description,
                    modifiers = rt.modifiers
                )
            }.toTypedArray()

        // True 2024 PHB Species Size: Halfling & Gnome default Small; Human/Aasimar/Tiefling can choose Small or Medium
        val supportsSizeChoice = raceLower.startsWith("human") ||
            raceLower.startsWith("aasimar") ||
            raceLower.startsWith("tiefling")
        val resolvedSize = when {
            supportsSizeChoice && !req.size.isNullOrBlank() ->
                if (req.size.equals("small", ignoreCase = true)) "Small" else "Medium"
            raceLower.startsWith("halfling") || raceLower.startsWith("gnome") -> "Small"
            !req.size.isNullOrBlank() -> req.size
            else -> "Medium"
        }

        // Smart Auto-Equip Starting Inventory (grouped by quantity; respects Monk/Barbarian Unarmored Defense & slot conflicts)
        val rawEquipIds = req.startingEquipmentIds.ifEmpty {
            when (req.classId.lowercase()) {
                "fighter", "paladin" -> listOf("longsword", "shield", "chain-mail")
                "barbarian" -> listOf("greataxe", "handaxe")
                "rogue", "ranger", "bard" -> listOf("rapier", "shortbow", "leather")
                "cleric", "druid" -> listOf("mace", "shield", "scale-mail")
                "wizard", "sorcerer", "warlock" -> listOf("quarterstaff", "dagger")
                "monk" -> listOf("quarterstaff", "shortbow")
                else -> listOf("dagger")
            }
        }
        val itemCounts = LinkedHashMap<String, Int>()
        rawEquipIds.forEach { id ->
            val clean = id.trim()
            if (clean.isNotEmpty()) itemCounts[clean] = (itemCounts[clean] ?: 0) + 1
        }
        val avoidArmor = req.classId.equals("monk", ignoreCase = true) || req.classId.equals("barbarian", ignoreCase = true)
        val avoidShield = req.classId.equals("monk", ignoreCase = true)
        var equippedArmor = false
        var equippedShield = false
        var equippedTwoHanded = false
        var equippedWeapons = 0
        var nextInvId = 1

        val initialInventory = itemCounts.entries.mapNotNull { (itemId, qty) ->
            val item = catalog.items.find { it.id.equals(itemId, ignoreCase = true) } ?: return@mapNotNull null
            val cat = item.category.lowercase()
            val typ = item.type.lowercase()
            val tags = item.tags.map { it.lowercase() }
            val isShield = cat == "shield" || typ.contains("shield") || tags.contains("armor:shield")
            val isArmor = !isShield && (cat == "armor" || typ.contains("armor") || tags.any { it.startsWith("armor:") })
            val isWeapon = cat == "weapon" || typ.contains("weapon") || !item.damageDice.isNullOrBlank()
            val isTwoHanded = item.properties.any { it.equals("two-handed", ignoreCase = true) } || item.slot == "two_handed"

            var shouldEquip = false
            when {
                isShield && !avoidShield && !equippedShield && !equippedTwoHanded -> {
                    shouldEquip = true
                    equippedShield = true
                }
                isArmor && !avoidArmor && !equippedArmor -> {
                    shouldEquip = true
                    equippedArmor = true
                }
                isWeapon && equippedWeapons < 2 -> {
                    if (isTwoHanded) {
                        if (equippedWeapons == 0 && !equippedShield) {
                            shouldEquip = true
                            equippedTwoHanded = true
                            equippedWeapons++
                        }
                    } else if (!equippedTwoHanded) {
                        shouldEquip = true
                        equippedWeapons++
                    }
                }
            }

            CharacterInventoryItem(
                id = nextInvId++,
                characterId = 0,
                itemId = item.id,
                item = item,
                itemName = item.name,
                itemCategory = item.category,
                quantity = qty,
                equipped = shouldEquip,
                isAttuned = false,
                isIdentified = true,
                currentUses = item.uses ?: item.usesMax
            )
        }.toTypedArray()

        // Skills (merge Background skill proficiencies + user-selected class/human skills)
        val skillsMap = LinkedHashMap<String, String>()
        background?.modifiers?.forEach { mod ->
            if (mod.type.equals("skill_proficiency", ignoreCase = true) && !mod.valueString.equals("false", ignoreCase = true)) {
                skillsMap[mod.target.lowercase().replace(" ", "_")] = "proficient"
            }
        }
        req.skillProficiencies.forEach { sk ->
            val key = sk.trim().lowercase().replace(" ", "_")
            if (key.isNotEmpty()) skillsMap[key] = "proficient"
        }

        // Tools (normalize distinct tool proficiency IDs)
        val toolsArray = req.toolProficiencies
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toTypedArray()

        val savesMap = (ruleClass?.savingThrows ?: emptyArray()).associate { it.lowercase() to true }

        // Languages (always include Common + chosen languages)
        val langIds = LinkedHashSet<String>().apply {
            add("common")
            req.languages.forEach { l ->
                val clean = l.trim().lowercase()
                if (clean.isNotEmpty()) add(clean)
            }
        }
        val initialLanguages = langIds.mapIndexed { idx, langId ->
            val ruleLang = catalog.languages.find { it.id.equals(langId, ignoreCase = true) }
            CharacterLanguage(
                id = idx + 1,
                characterId = 0,
                languageId = ruleLang?.id ?: langId,
                languageName = ruleLang?.name ?: langId.replaceFirstChar { it.uppercase() },
                languageScript = ruleLang?.script
            )
        }.toTypedArray()

        // Spells (explicit player picks + granted spell choice slots, OR sensible fallback defaults when omitted)
        val spellList = mutableListOf<CharacterSpell>()
        val seenSpellIds = mutableSetOf<String>()

        // 1. Granted Spell Choice Slots ("choice:<slotId>")
        req.grantedSpellSelections.forEach { (slotId, spellId) ->
            if (slotId.isBlank() || spellId.isBlank()) return@forEach
            val sp = catalog.spells.find { it.id.equals(spellId, ignoreCase = true) } ?: return@forEach
            seenSpellIds.add(sp.id)
            spellList.add(
                CharacterSpell(
                    characterId = 0,
                    spellId = sp.id,
                    spell = sp,
                    spellName = sp.name,
                    spellLevel = sp.level,
                    prepared = true,
                    isRitual = sp.isRitual,
                    source = "choice:$slotId",
                    alwaysPrepared = true
                )
            )
        }

        // 2. Class Spells (selectedSpellIds + preparedSpellIds)
        val explicitSelected = req.selectedSpellIds.map { it.trim() }.filter { it.isNotEmpty() }
        val explicitPreparedSet = req.preparedSpellIds.map { it.trim().lowercase() }.toSet()

        if (explicitSelected.isNotEmpty() || explicitPreparedSet.isNotEmpty()) {
            val allClassSpellIds = LinkedHashSet<String>().apply {
                explicitSelected.forEach { add(it) }
                req.preparedSpellIds.map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
            }
            allClassSpellIds.forEach { spId ->
                val sp = catalog.spells.find { it.id.equals(spId, ignoreCase = true) } ?: return@forEach
                if (!seenSpellIds.add(sp.id)) return@forEach
                val isPrepared = when {
                    sp.level == 0 -> true
                    explicitPreparedSet.isNotEmpty() -> explicitPreparedSet.contains(sp.id.lowercase())
                    else -> true
                }
                spellList.add(
                    CharacterSpell(
                        characterId = 0,
                        spellId = sp.id,
                        spell = sp,
                        spellName = sp.name,
                        spellLevel = sp.level,
                        prepared = isPrepared,
                        isRitual = sp.isRitual,
                        source = "class",
                        alwaysPrepared = false
                    )
                )
            }
        } else {
            // Backward-compatible default starter spells when caller didn't pass explicit spell picks
            val classSpells = catalog.spells.filter { sp ->
                sp.classes.any { c -> c.equals(req.classId, ignoreCase = true) }
            }
            val defaults = classSpells.filter { it.level == 0 }.take(2) + classSpells.filter { it.level == 1 }.take(3)
            defaults.forEach { sp ->
                if (!seenSpellIds.add(sp.id)) return@forEach
                spellList.add(
                    CharacterSpell(
                        characterId = 0,
                        spellId = sp.id,
                        spell = sp,
                        spellName = sp.name,
                        spellLevel = sp.level,
                        prepared = true,
                        isRitual = sp.isRitual,
                        source = "class",
                        alwaysPrepared = false
                    )
                )
            }
        }

        // HP Calculation (Level 1-20 deterministic average OR manual override persisted via hpRolls)
        val hitDie = ruleClass?.hitDie ?: 8
        val conMod = floor((conScore - 10) / 2.0).toInt()
        val charClass = CharacterClass(
            characterId = 0,
            classId = req.classId,
            subclassId = resolvedSubclass?.id,
            level = safeLevel,
            className = ruleClass?.name ?: req.classId,
            subclassName = resolvedSubclass?.name,
            hitDie = hitDie
        )
        val initialHpRolls = if (req.hpMode.equals("manual", ignoreCase = true) && (req.manualHp ?: 0) > 0) {
            // Distribute manual total HP across levels cleanly so deterministic Leveling.calculateMaxHp reproduces it
            val targetTotal = req.manualHp!!.coerceAtLeast(1)
            val totalConContribution = conMod * safeLevel
            val rawDiceTotal = (targetTotal - totalConContribution).coerceAtLeast(safeLevel)
            val perLvlBase = rawDiceTotal / safeLevel
            val remainder = rawDiceTotal % safeLevel
            (1..safeLevel).map { lvl ->
                val rolled = (perLvlBase + if (lvl <= remainder) 1 else 0).coerceIn(1, hitDie)
                HpRollEntry(classId = req.classId, level = lvl, rolled = rolled)
            }.toTypedArray()
        } else {
            emptyArray()
        }

        // 2024 Human "Resourceful" starts with Heroic Inspiration
        val initialInspiration = req.inspiration ?: raceLower.startsWith("human")

        val baseDraft = Character(
            id = 0,
            name = req.name.trim().ifBlank { "Adventurer" },
            raceId = req.raceId,
            backgroundId = req.backgroundId?.takeIf { it.isNotBlank() },
            alignment = req.alignment.ifBlank { "Neutral" },
            xp = 0,
            level = safeLevel,
            str = strScore,
            dex = dexScore,
            con = conScore,
            int = intScore,
            wis = wisScore,
            cha = chaScore,
            hpCurrent = max(1, hitDie + conMod),
            hpMax = max(1, hitDie + conMod),
            hpRolls = initialHpRolls,
            tempHp = 0,
            speed = 30,
            hitDiceCurrent = safeLevel,
            hitDiceMax = safeLevel,
            inspiration = initialInspiration,
            gp = req.startingGp.coerceAtLeast(0),
            size = resolvedSize,
            appearance = req.appearance?.takeIf { it.isNotBlank() },
            backstory = req.backstory?.takeIf { it.isNotBlank() },
            notes = req.notes?.takeIf { it.isNotBlank() },
            imageUrl = req.imageUrl?.takeIf { it.isNotBlank() },
            proficiencies = CharacterProficiencies(
                skills = skillsMap,
                savingThrows = savesMap,
                tools = toolsArray,
                featureChoices = req.featureChoices,
                masteredWeaponIds = req.masteredWeaponIds.distinct().toTypedArray()
            ),
            feats = initialFeats.toTypedArray(),
            traits = initialTraits,
            classes = arrayOf(charClass),
            inventory = initialInventory,
            spells = spellList.toTypedArray(),
            languages = initialLanguages
        )

        val computedMaxHp = if (req.hpMode.equals("manual", ignoreCase = true) && (req.manualHp ?: 0) > 0) {
            req.manualHp!!.coerceAtLeast(1)
        } else {
            GameEngine.resolve(baseDraft, catalog).character.hpMax.coerceAtLeast(1)
        }

        return baseDraft.copy(hpCurrent = computedMaxHp, hpMax = computedMaxHp)
    }
}
