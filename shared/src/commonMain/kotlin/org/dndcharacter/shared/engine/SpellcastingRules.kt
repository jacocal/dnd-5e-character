package org.dndcharacter.shared.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal object SpellcastingRules {
    /**
     * Synchronizes auto-granted Always-Prepared spells from Subclasses, Species Traits, and Feats.
     * Distinguishes between:
     * 1) Fixed Grants (locked: source = "subclass_fixed" or "species_fixed")
     * 2) Player-Choice Grants (swappable: source = "choice:<slotId>", e.g. Magic Initiate or High Elf Cantrip)
     */
    fun syncAutoGrantedSpells(char: Character, catalog: RulesCatalog): Character {
        val currentSpells = (char.spells?.toList() ?: emptyList()).toMutableList()
        val spellIdsInCatalog = catalog.spells.associateBy { it.id }
        val bg = catalog.backgrounds.find { it.id == char.backgroundId } ?: char.background
        val raceEntry = catalog.races.find { it.id == char.raceId } ?: char.raceEntry

        fun ensureFixedSpellGranted(spellId: String, fixedSource: String) {
            if (!spellIdsInCatalog.containsKey(spellId)) return
            val existingIdx = currentSpells.indexOfFirst { it.spellId == spellId }
            if (existingIdx == -1) {
                val ruleSpell = spellIdsInCatalog[spellId]
                currentSpells.add(
                    CharacterSpell(
                        characterId = char.id,
                        spellId = spellId,
                        prepared = true,
                        isRitual = ruleSpell?.isRitual ?: false,
                        isConcentrating = false,
                        source = fixedSource,
                        alwaysPrepared = true,
                        spell = ruleSpell,
                        spellName = ruleSpell?.name,
                        spellLevel = ruleSpell?.level
                    )
                )
            } else {
                val ex = currentSpells[existingIdx]
                if (!ex.source.startsWith("choice:")) {
                    currentSpells[existingIdx] = ex.copy(
                        prepared = true,
                        source = fixedSource,
                        alwaysPrepared = true
                    )
                }
            }
        }

        // 1. Subclass & Core Class Fixed Always-Prepared Spells (Domain / Oath / Patron / Ranger Favored Enemy / Druid Druidic / Bard Words of Creation / Stars / Shadow / Elements / Wild Heart / GOO / Illusionist)
        char.classes?.forEach { cls ->
            if (cls.classId.equals("ranger", ignoreCase = true) && cls.level >= 1) {
                ensureFixedSpellGranted("hunters-mark", "class_fixed")
            }
            // 2024 PHB Druid Lv 1+ Druidic: Speak with Animals is always prepared
            if (cls.classId.equals("druid", ignoreCase = true) && cls.level >= 1) {
                ensureFixedSpellGranted("speak-with-animals", "class_fixed")
            }
            // 2024 PHB Bard Lv 20 Words of Creation: Power Word Heal & Power Word Kill always prepared
            if (cls.classId.equals("bard", ignoreCase = true) && cls.level >= 20) {
                ensureFixedSpellGranted("power-word-heal", "class_fixed")
                ensureFixedSpellGranted("power-word-kill", "class_fixed")
            }
            if (!cls.subclassId.isNullOrBlank()) {
                val subclass = catalog.subclasses.find { it.id == cls.subclassId }
                subclass?.grantedSpells?.forEach { (unlockLvlStr, spellIds) ->
                    val unlockLvl = unlockLvlStr.toIntOrNull() ?: 99
                    if (cls.level >= unlockLvl) {
                        spellIds.forEach { ensureFixedSpellGranted(it, "subclass_fixed") }
                    }
                }
                // Wild Heart Barbarian (Lv 3+ Animal Speaker, Lv 10+ Nature Speaker)
                if (cls.classId.equals("barbarian", ignoreCase = true) && cls.subclassId!!.contains("wildheart", ignoreCase = true)) {
                    if (cls.level >= 3) {
                        ensureFixedSpellGranted("speak-with-animals", "subclass_fixed")
                        ensureFixedSpellGranted("beast-sense", "subclass_fixed")
                    }
                    if (cls.level >= 10) {
                        ensureFixedSpellGranted("commune-with-nature", "subclass_fixed")
                    }
                }
                // Warrior of Shadow Monk (Lv 3+ Shadow Arts): Always knows Minor Illusion
                if (cls.classId.equals("monk", ignoreCase = true) && cls.level >= 3 && cls.subclassId!!.contains("shadow", ignoreCase = true)) {
                    ensureFixedSpellGranted("minor-illusion", "subclass_fixed")
                }
                // Warrior of the Elements Monk (Lv 3+ Manipulate Elements): Always knows Elementalism
                if (cls.classId.equals("monk", ignoreCase = true) && cls.level >= 3 && cls.subclassId!!.contains("elements", ignoreCase = true)) {
                    ensureFixedSpellGranted("elementalism", "subclass_fixed")
                }
                // Circle of the Land Druid (2024 PHB): Dynamic Terrain Spells (Arid / Polar / Temperate / Tropical), swappable on Long Rest
                if (cls.classId.equals("druid", ignoreCase = true) && cls.level >= 3 && cls.subclassId!!.contains("land", ignoreCase = true)) {
                    val terrainChoice = char.proficiencies?.featureChoices?.get("subclass:druid-land:terrain:3")
                        ?.lowercase() ?: "land-terrain-arid"
                    val terrainSpells = buildList {
                        when (terrainChoice) {
                            "land-terrain-polar" -> {
                                addAll(listOf("ray-of-frost", "fog-cloud", "hold-person"))
                                if (cls.level >= 5) add("sleet-storm")
                                if (cls.level >= 7) add("ice-storm")
                                if (cls.level >= 9) add("cone-of-cold")
                            }
                            "land-terrain-temperate" -> {
                                addAll(listOf("shocking-grasp", "misty-step", "sleep"))
                                if (cls.level >= 5) add("lightning-bolt")
                                if (cls.level >= 7) add("freedom-of-movement")
                                if (cls.level >= 9) add("tree-stride")
                            }
                            "land-terrain-tropical" -> {
                                addAll(listOf("acid-splash", "ray-of-sickness", "web"))
                                if (cls.level >= 5) add("stinking-cloud")
                                if (cls.level >= 7) add("polymorph")
                                if (cls.level >= 9) add("insect-plague")
                            }
                            else -> { // land-terrain-arid
                                addAll(listOf("fire-bolt", "blur", "burning-hands"))
                                if (cls.level >= 5) add("fireball")
                                if (cls.level >= 7) add("blight")
                                if (cls.level >= 9) add("wall-of-stone")
                            }
                        }
                    }
                    val terrainSet = terrainSpells.toSet()
                    currentSpells.removeAll { it.source == "subclass_land_terrain" && it.spellId !in terrainSet }
                    terrainSpells.forEach { ensureFixedSpellGranted(it, "subclass_land_terrain") }
                }
                // Circle of Stars Druid (Lv 3+): Star Map always prepares Guidance & Guiding Bolt
                if (cls.classId.equals("druid", ignoreCase = true) && cls.level >= 3 && cls.subclassId!!.contains("stars", ignoreCase = true)) {
                    ensureFixedSpellGranted("guidance", "subclass_fixed")
                    ensureFixedSpellGranted("guiding-bolt", "subclass_fixed")
                }
                // Great Old One Warlock (Lv 10+): Eldritch Hex always prepares Hex
                if (cls.classId.equals("warlock", ignoreCase = true) && cls.level >= 10 &&
                    (cls.subclassId!!.contains("greatoldone", ignoreCase = true) || cls.subclassId!!.contains("great-old-one", ignoreCase = true))
                ) {
                    ensureFixedSpellGranted("hex", "subclass_fixed")
                }
                // Illusionist Wizard (Lv 3+): Improved Illusions always grants Minor Illusion (Bonus Action)
                if (cls.classId.equals("wizard", ignoreCase = true) && cls.level >= 3 && cls.subclassId!!.contains("illusion", ignoreCase = true)) {
                    ensureFixedSpellGranted("minor-illusion", "subclass_fixed")
                }
            }
        }

        fun ensureBoundChoiceSpell(spellId: String, slotId: String) {
            if (!spellIdsInCatalog.containsKey(spellId)) return
            val slotSource = "choice:$slotId"
            val existingSlotIdx = currentSpells.indexOfFirst { it.source == slotSource }
            if (existingSlotIdx >= 0) {
                val ex = currentSpells[existingSlotIdx]
                if (ex.spellId == spellId && ex.alwaysPrepared && ex.prepared) return
                val ruleSpell = spellIdsInCatalog[spellId]
                currentSpells[existingSlotIdx] = ex.copy(
                    spellId = spellId,
                    prepared = true,
                    alwaysPrepared = true,
                    isRitual = ruleSpell?.isRitual ?: ex.isRitual,
                    spell = ruleSpell,
                    spellName = ruleSpell?.name,
                    spellLevel = ruleSpell?.level
                )
                return
            }
            val existingSpellIdx = currentSpells.indexOfFirst { it.spellId == spellId }
            val ruleSpell = spellIdsInCatalog[spellId]
            if (existingSpellIdx >= 0) {
                val ex = currentSpells[existingSpellIdx]
                if (!ex.source.startsWith("choice:")) {
                    currentSpells[existingSpellIdx] = ex.copy(
                        prepared = true,
                        alwaysPrepared = true,
                        source = slotSource
                    )
                }
            } else {
                currentSpells.add(
                    CharacterSpell(
                        characterId = char.id,
                        spellId = spellId,
                        prepared = true,
                        isRitual = ruleSpell?.isRitual ?: false,
                        isConcentrating = false,
                        source = slotSource,
                        alwaysPrepared = true,
                        spell = ruleSpell,
                        spellName = ruleSpell?.name,
                        spellLevel = ruleSpell?.level
                    )
                )
            }
        }

        // 2. Species Trait Spells (Cantrips as species_fixed; High Elf Lv 1 cantrip is player-choice; Leveled lineage spells get 1/LR Free Cast slots!)
        val charTraitIds = (char.traits?.map { it.id } ?: emptyList()).toSet()
        val isHighElf = char.raceId.equals("elf-high", ignoreCase = true) ||
            char.raceId.equals("high-elf", ignoreCase = true) ||
            charTraitIds.contains("high-elf-lineage") ||
            charTraitIds.contains("high-elf-cantrip")
        catalog.traits.filter {
            charTraitIds.contains(it.id) || (it.race != null && char.raceId.startsWith(it.race))
        }.forEach { trait ->
            trait.grantedSpells.forEach { (unlockLvlStr, spellIds) ->
                val unlockLvl = unlockLvlStr.toIntOrNull() ?: 1
                if (char.level >= unlockLvl) {
                    spellIds.forEach { spId ->
                        val ruleSp = spellIdsInCatalog[spId]
                        if (isHighElf && unlockLvl == 1 && ruleSp?.level == 0) {
                            // High Elf Lv 1 Wizard cantrip is a player-choice slot, not a locked fixed spell
                            val slotKey = "choice:species:high-elf:cantrip:1"
                            if (currentSpells.none { it.source == slotKey }) {
                                val legacyIdx = currentSpells.indexOfFirst { it.spellId == spId && it.source == "species" }
                                if (legacyIdx >= 0) {
                                    currentSpells[legacyIdx] = currentSpells[legacyIdx].copy(source = slotKey, alwaysPrepared = true, prepared = true)
                                }
                            }
                        } else if (ruleSp != null && ruleSp.level >= 1) {
                            // 2024 PHB: Leveled species lineage spells (Faerie Fire, Darkness, Misty Step, Detect Magic, Longstrider, Pass without Trace, Speak with Animals, Tiefling Lv 3/5) are Always Prepared + 1/LR Free Cast
                            ensureBoundChoiceSpell(spId, "species:${trait.id}:$spId")
                        } else {
                            ensureFixedSpellGranted(spId, "species_fixed")
                        }
                    }
                }
            }
        }

        // 3. Feat & Class Bound Free-Cast Grants + Legacy Magic Initiate Migration
        val charFeatIdsLower = (char.feats?.map { it.id.lowercase() } ?: emptyList())
        // Warlock At-Will Invocations (2024 PHB Lv 2+): Mask of Many Faces (Disguise Self) & Misty Visions (Silent Image)
        val chosenFeatureValues = char.proficiencies?.featureChoices?.values?.toSet() ?: emptySet()
        val warlockInvLvl = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }?.level ?: 0
        val wantsDisguiseSelf = warlockInvLvl >= 2 && chosenFeatureValues.contains("inv-mask-of-many-faces")
        val wantsSilentImage = warlockInvLvl >= 2 && chosenFeatureValues.contains("inv-misty-visions")
        currentSpells.removeAll {
            it.source == "invocation_at_will" &&
                ((it.spellId == "disguise-self" && !wantsDisguiseSelf) || (it.spellId == "silent-image" && !wantsSilentImage))
        }
        if (wantsDisguiseSelf) ensureFixedSpellGranted("disguise-self", "invocation_at_will")
        if (wantsSilentImage) ensureFixedSpellGranted("silent-image", "invocation_at_will")

        // Paladin Lv 2+ (2024 PHB): Paladin's Smite always prepares Divine Smite + 1/LR Free Cast
        if (char.classes?.any { it.classId.equals("paladin", ignoreCase = true) && it.level >= 2 } == true) {
            ensureBoundChoiceSpell("divine-smite", "class:paladin:smite:divine-smite")
        }
        // Paladin Lv 5+ (2024 PHB): Faithful Steed always prepares Find Steed + 1/LR Free Cast
        if (char.classes?.any { it.classId.equals("paladin", ignoreCase = true) && it.level >= 5 } == true) {
            ensureBoundChoiceSpell("find-steed", "class:paladin:steed:find-steed")
        }
        // Warlock Lv 9+ (2024 PHB): Contact Patron always prepares Contact Other Plane + 1/LR Free Cast
        if (char.classes?.any { it.classId.equals("warlock", ignoreCase = true) && it.level >= 9 } == true) {
            ensureBoundChoiceSpell("contact-other-plane", "class:warlock:contact-patron:contact-other-plane")
        }
        // Psi Warrior Fighter Lv 18+ (2024 PHB): Telekinetic Master grants Telekinesis + 1/LR Free Cast
        if (char.classes?.any {
                it.classId.equals("fighter", ignoreCase = true) && it.level >= 18 &&
                    (it.subclassId?.contains("psi", ignoreCase = true) == true)
            } == true
        ) {
            ensureBoundChoiceSpell("telekinesis", "subclass:fighter-psi-warrior:telekinetic-master:telekinesis")
        }
        // Illusionist Wizard Lv 6+ (2024 PHB): Phantasmal Creatures always prepares Summon Beast & Summon Fey + 1/LR Free Cast each!
        if (char.classes?.any {
                it.classId.equals("wizard", ignoreCase = true) && it.level >= 6 &&
                    (it.subclassId?.contains("illusion", ignoreCase = true) == true)
            } == true
        ) {
            ensureBoundChoiceSpell("summon-beast", "subclass:wizard-illusionist:phantasmal-creatures:summon-beast")
            ensureBoundChoiceSpell("summon-fey", "subclass:wizard-illusionist:phantasmal-creatures:summon-fey")
        }
        // Glamour Bard Lv 6+ (2024 PHB): Mantle of Majesty always prepares Command + 1/LR Free Cast!
        if (char.classes?.any {
                it.classId.equals("bard", ignoreCase = true) && it.level >= 6 &&
                    (it.subclassId?.contains("glamour", ignoreCase = true) == true)
            } == true
        ) {
            ensureBoundChoiceSpell("command", "subclass:bard-glamour:mantle-of-majesty:command")
        }
        // Fey Wanderer Ranger Lv 11+ (2024 PHB): Fey Reinforcements always prepares Summon Fey + 1/LR Free Cast!
        if (char.classes?.any {
                it.classId.equals("ranger", ignoreCase = true) && it.level >= 11 &&
                    (it.subclassId?.contains("fey", ignoreCase = true) == true)
            } == true
        ) {
            ensureBoundChoiceSpell("summon-fey", "subclass:ranger-fey:fey-reinforcements:summon-fey")
        }
        // Draconic Sorcerer Lv 18+ (2024 PHB): Dragon Companion always prepares Summon Dragon + 1/LR Free Cast!
        if (char.classes?.any {
                it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 18 &&
                    (it.subclassId?.contains("draconic", ignoreCase = true) == true)
            } == true
        ) {
            ensureBoundChoiceSpell("summon-dragon", "subclass:sorcerer-draconic:dragon-companion:summon-dragon")
        }
        // Abjurer Wizard Lv 10+ (2024 PHB): Spell Breaker always prepares Counterspell & Dispel Magic!
        if (char.classes?.any {
                it.classId.equals("wizard", ignoreCase = true) && it.level >= 10 &&
                    (it.subclassId?.contains("abjurer", ignoreCase = true) == true)
            } == true
        ) {
            ensureFixedSpellGranted("counterspell", "subclass_fixed")
            ensureFixedSpellGranted("dispel-magic", "subclass_fixed")
        }
        // Rogue Arcane Trickster Lv 3+ (2024 PHB): Always knows Mage Hand
        if (char.classes?.any {
                it.classId.equals("rogue", ignoreCase = true) && it.level >= 3 &&
                    (it.subclassId?.contains("trickster", ignoreCase = true) == true || it.subclassId?.contains("arcane", ignoreCase = true) == true)
            } == true
        ) {
            ensureFixedSpellGranted("mage-hand", "subclass_fixed")
        }
        if (charFeatIdsLower.contains("fey-touched")) {
            ensureBoundChoiceSpell("misty-step", "feat:fey-touched:misty-step")
        }
        if (charFeatIdsLower.contains("shadow-touched")) {
            ensureBoundChoiceSpell("invisibility", "feat:shadow-touched:invisibility")
        }
        if (charFeatIdsLower.contains("telepathic")) {
            ensureBoundChoiceSpell("detect-thoughts", "feat:telepathic:detect-thoughts")
        }
        if (charFeatIdsLower.contains("telekinetic")) {
            ensureFixedSpellGranted("mage-hand", "feat_fixed")
        }

        // Generic feat.grantedSpells auto-sync (for any other catalog/homebrew feat defining granted_spells)
        val specialSpellFeats = setOf("fey-touched", "shadow-touched", "telepathic", "telekinetic", "magic-initiate", "ritual-caster")
        char.feats?.forEach { cf ->
            if (cf.id.lowercase() in specialSpellFeats) return@forEach
            val rf = catalog.feats.find { it.id.equals(cf.id, ignoreCase = true) }
            rf?.grantedSpells?.forEach { (unlockLvlStr, spellIds) ->
                val unlockLvl = unlockLvlStr.toIntOrNull() ?: 1
                if (char.level >= unlockLvl) {
                    spellIds.forEach { spId -> ensureFixedSpellGranted(spId, "feat_fixed") }
                }
            }
        }

        // Migrate legacy "feat" spells (e.g., from Magic Initiate) into swappable "choice:feat:..." slots
        val hasBgMagicInitiate = bg?.originFeatId == "magic-initiate"
        val hasMagicInitiate = hasBgMagicInitiate || charFeatIdsLower.contains("magic-initiate")
        if (hasMagicInitiate) {
            val miClass = if (hasBgMagicInitiate && !bg?.originFeatClass.isNullOrBlank()) {
                bg!!.originFeatClass!!.lowercase()
            } else {
                "any"
            }
            val c1Slot = "choice:feat:magic-initiate:$miClass:cantrip:1"
            val c2Slot = "choice:feat:magic-initiate:$miClass:cantrip:2"
            val l1Slot = "choice:feat:magic-initiate:$miClass:lvl1:1"

            val legacyFeatSpells = currentSpells.mapIndexedNotNull { idx, sp ->
                if (sp.source == "feat") idx to sp else null
            }
            var cantripAssigned = currentSpells.count { it.source == c1Slot || it.source == c2Slot }
            var lvl1Assigned = currentSpells.count { it.source == l1Slot }

            for ((idx, sp) in legacyFeatSpells) {
                val lvl = sp.spell?.level ?: spellIdsInCatalog[sp.spellId]?.level ?: 0
                if (lvl == 0) {
                    val targetSlot = if (currentSpells.none { it.source == c1Slot }) c1Slot
                    else if (currentSpells.none { it.source == c2Slot }) c2Slot
                    else null
                    if (targetSlot != null) {
                        currentSpells[idx] = sp.copy(source = targetSlot, alwaysPrepared = true, prepared = true)
                        cantripAssigned++
                    }
                } else if (lvl == 1 && lvl1Assigned == 0 && currentSpells.none { it.source == l1Slot }) {
                    currentSpells[idx] = sp.copy(source = l1Slot, alwaysPrepared = true, prepared = true)
                    lvl1Assigned++
                }
            }
        }

        return char.copy(
            spells = currentSpells.toTypedArray(),
            raceEntry = raceEntry ?: char.raceEntry,
            background = bg ?: char.background
        )
    }

    fun buildSpellGrantSlots(
        char: Character,
        catalog: RulesCatalog,
        pb: Int,
        activeChosenFeatureIds: Set<String> = emptySet()
    ): Array<SpellGrantSlot> {
        val slots = mutableListOf<SpellGrantSlot>()
        val bg = catalog.backgrounds.find { it.id == char.backgroundId } ?: char.background
        val currentSpells = char.spells ?: emptyArray()
        val spellMap = catalog.spells.associateBy { it.id }
        val usedFreeMap = char.usedSpellSlots?.slots ?: emptyMap()

        fun addChoiceSlot(
            slotId: String,
            sourceType: String,
            sourceId: String,
            sourceName: String,
            spellClassFilter: String,
            spellLevel: Int,
            grantsFreeCast: Boolean
        ) {
            val bound = currentSpells.find { it.source == "choice:$slotId" }
            val spName = bound?.let { it.spell?.name ?: spellMap[it.spellId]?.name ?: it.spellName ?: it.spellId }
            val freeUsed = (usedFreeMap["free:$slotId"] ?: 0) > 0
            slots.add(
                SpellGrantSlot(
                    slotId = slotId,
                    sourceType = sourceType,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    spellClassFilter = spellClassFilter,
                    spellLevel = spellLevel,
                    selectedSpellId = bound?.spellId,
                    selectedSpellName = spName,
                    grantsFreeCastPerLongRest = grantsFreeCast,
                    freeCastUsed = freeUsed
                )
            )
        }

        // 1. Magic Initiate (Origin Feat or Repeatable Chosen Feat) -> 2 Cantrips + 1 Level 1 Spell (with 1/LR Free Cast) per instance
        val hasBgMagicInitiate = bg?.originFeatId == "magic-initiate"
        val featMiCount = char.feats?.count { it.id.equals("magic-initiate", ignoreCase = true) } ?: 0
        // If background grants Magic Initiate and character also lists it once in feats, treat that first entry as the background origin feat
        val totalMiCount = if (hasBgMagicInitiate) max(1, featMiCount) else featMiCount
        for (miIdx in 1..totalMiCount) {
            val isBgInstance = (miIdx == 1 && hasBgMagicInitiate && !bg?.originFeatClass.isNullOrBlank())
            val miClassKey = if (isBgInstance) bg!!.originFeatClass!!.lowercase() else "any"
            val filterStr = if (isBgInstance) miClassKey else "cleric,druid,wizard"
            val classLabel = if (isBgInstance) {
                miClassKey.replaceFirstChar { it.uppercase() }
            } else {
                "Cleric / Druid / Wizard"
            }
            val prefix = if (miIdx == 1) "feat:magic-initiate:$miClassKey" else "feat:magic-initiate-$miIdx:$miClassKey"
            val suffix = if (totalMiCount > 1) " #$miIdx" else ""
            addChoiceSlot(
                slotId = "$prefix:cantrip:1",
                sourceType = "feat",
                sourceId = "magic-initiate",
                sourceName = "Magic Initiate$suffix ($classLabel) — Cantrip 1",
                spellClassFilter = filterStr,
                spellLevel = 0,
                grantsFreeCast = false
            )
            addChoiceSlot(
                slotId = "$prefix:cantrip:2",
                sourceType = "feat",
                sourceId = "magic-initiate",
                sourceName = "Magic Initiate$suffix ($classLabel) — Cantrip 2",
                spellClassFilter = filterStr,
                spellLevel = 0,
                grantsFreeCast = false
            )
            addChoiceSlot(
                slotId = "$prefix:lvl1:1",
                sourceType = "feat",
                sourceId = "magic-initiate",
                sourceName = "Magic Initiate$suffix ($classLabel) — Level 1 Spell",
                spellClassFilter = filterStr,
                spellLevel = 1,
                grantsFreeCast = true
            )
        }

        // 2. High Elf Species Cantrip Choice + All Leveled Species Lineage 1/LR Free-Cast Grants (2024 PHB)
        val charTraitIds = (char.traits?.map { it.id } ?: emptyList()).toSet()
        if (char.raceId.equals("elf-high", ignoreCase = true) ||
            char.raceId.equals("high-elf", ignoreCase = true) ||
            charTraitIds.contains("high-elf-lineage") ||
            charTraitIds.contains("high-elf-cantrip")
        ) {
            addChoiceSlot(
                slotId = "species:high-elf:cantrip:1",
                sourceType = "species",
                sourceId = "elf-high",
                sourceName = "High Elf Lineage — Wizard Cantrip",
                spellClassFilter = "wizard",
                spellLevel = 0,
                grantsFreeCast = false
            )
        }
        val emittedSpeciesSpellSlots = mutableSetOf<String>()
        catalog.traits.filter {
            charTraitIds.contains(it.id) || (it.race != null && char.raceId.startsWith(it.race))
        }.forEach { trait ->
            trait.grantedSpells.forEach { (unlockLvlStr, spellIds) ->
                val unlockLvl = unlockLvlStr.toIntOrNull() ?: 1
                if (char.level >= unlockLvl) {
                    spellIds.forEach { spId ->
                        val ruleSp = spellMap[spId]
                        if (ruleSp != null && ruleSp.level >= 1 && emittedSpeciesSpellSlots.add(spId)) {
                            addChoiceSlot(
                                slotId = "species:${trait.id}:$spId",
                                sourceType = "species",
                                sourceId = trait.id,
                                sourceName = "${trait.name} — ${ruleSp.name} (Fixed)",
                                spellClassFilter = "fixed:$spId",
                                spellLevel = ruleSp.level,
                                grantsFreeCast = true
                            )
                        }
                    }
                }
            }
        }

        // 2b. Warlock Contact Patron (Lv 9+) & Mystic Arcanum (2024 PHB: 1/Long Rest 6th/7th/8th/9th level Warlock spell at Lv 11/13/15/17)
        val warlockLvl = char.classes?.find { it.classId.equals("warlock", ignoreCase = true) }?.level ?: 0
        if (warlockLvl >= 9) {
            addChoiceSlot(
                slotId = "class:warlock:contact-patron:contact-other-plane",
                sourceType = "class",
                sourceId = "warlock",
                sourceName = "Contact Patron — Contact Other Plane (1/LR Free Cast)",
                spellClassFilter = "fixed:contact-other-plane",
                spellLevel = 5,
                grantsFreeCast = true
            )
        }
        val arcanumUnlocks = listOf(11 to 6, 13 to 7, 15 to 8, 17 to 9)
        for ((reqLvl, spLvl) in arcanumUnlocks) {
            if (warlockLvl >= reqLvl) {
                addChoiceSlot(
                    slotId = "class:warlock:mystic-arcanum:$spLvl",
                    sourceType = "class",
                    sourceId = "warlock",
                    sourceName = "Mystic Arcanum (Level $spLvl Warlock Spell)",
                    spellClassFilter = "warlock",
                    spellLevel = spLvl,
                    grantsFreeCast = true
                )
            }
        }

        // 2c. Wizard School Savant (Lv 3–17), Memorize Spell (Lv 5+), Spell Mastery (Lv 18+), Signature Spells (Lv 20)
        val wizardCls = char.classes?.find { it.classId.equals("wizard", ignoreCase = true) }
        val wizardLvl = wizardCls?.level ?: 0
        val savantSchool = wizardCls?.subclassId?.lowercase()?.let { subId ->
            when {
                subId.contains("abjur") -> "abjuration" to "Abjurer Savant"
                subId.contains("divin") -> "divination" to "Diviner Savant"
                subId.contains("evok") -> "evocation" to "Evoker Savant"
                subId.contains("illus") -> "illusion" to "Illusionist Savant"
                else -> null
            }
        }
        if (wizardLvl >= 3 && savantSchool != null) {
            val (schoolKey, savantLabel) = savantSchool
            val schoolTitle = schoolKey.replaceFirstChar { it.uppercase() }
            addChoiceSlot(
                slotId = "subclass:wizard-savant:3:1",
                sourceType = "subclass",
                sourceId = wizardCls.subclassId ?: "wizard",
                sourceName = "$savantLabel (Lv 3) — Free $schoolTitle Spell #1 (≤ Lv 2)",
                spellClassFilter = "wizard:school:$schoolKey:maxlevel:2",
                spellLevel = -1,
                grantsFreeCast = false
            )
            addChoiceSlot(
                slotId = "subclass:wizard-savant:3:2",
                sourceType = "subclass",
                sourceId = wizardCls.subclassId ?: "wizard",
                sourceName = "$savantLabel (Lv 3) — Free $schoolTitle Spell #2 (≤ Lv 2)",
                spellClassFilter = "wizard:school:$schoolKey:maxlevel:2",
                spellLevel = -1,
                grantsFreeCast = false
            )
            val savantMilestones = listOf(5 to 3, 7 to 4, 9 to 5, 11 to 6, 13 to 7, 15 to 8, 17 to 9)
            for ((reqLvl, maxSpLvl) in savantMilestones) {
                if (wizardLvl >= reqLvl) {
                    addChoiceSlot(
                        slotId = "subclass:wizard-savant:$reqLvl:1",
                        sourceType = "subclass",
                        sourceId = wizardCls.subclassId ?: "wizard",
                        sourceName = "$savantLabel (Lv $reqLvl) — Free $schoolTitle Spell (≤ Lv $maxSpLvl)",
                        spellClassFilter = "wizard:school:$schoolKey:maxlevel:$maxSpLvl",
                        spellLevel = -1,
                        grantsFreeCast = false
                    )
                }
            }
        }
        if (wizardLvl >= 5) {
            val maxWizSpellLvl = ((wizardLvl + 1) / 2).coerceIn(1, 9)
            addChoiceSlot(
                slotId = "class:wizard:memorize-spell:1",
                sourceType = "class",
                sourceId = "wizard",
                sourceName = "Memorize Spell (Wizard Lv 5+ — Extra Prepared, Swappable on Short Rest)",
                spellClassFilter = "wizard:maxlevel:$maxWizSpellLvl",
                spellLevel = -1,
                grantsFreeCast = false
            )
        }
        if (wizardLvl >= 18) {
            addChoiceSlot(
                slotId = "class:wizard:spell-mastery:1",
                sourceType = "class",
                sourceId = "wizard",
                sourceName = "Spell Mastery (Wizard Lv 18+ — Level 1 At-Will)",
                spellClassFilter = "wizard",
                spellLevel = 1,
                grantsFreeCast = true
            )
            addChoiceSlot(
                slotId = "class:wizard:spell-mastery:2",
                sourceType = "class",
                sourceId = "wizard",
                sourceName = "Spell Mastery (Wizard Lv 18+ — Level 2 At-Will)",
                spellClassFilter = "wizard",
                spellLevel = 2,
                grantsFreeCast = true
            )
        }
        if (wizardLvl >= 20) {
            addChoiceSlot(
                slotId = "class:wizard:signature-spell:1",
                sourceType = "class",
                sourceId = "wizard",
                sourceName = "Signature Spells (Wizard Lv 20 — Level 3 Spell 1)",
                spellClassFilter = "wizard",
                spellLevel = 3,
                grantsFreeCast = true
            )
            addChoiceSlot(
                slotId = "class:wizard:signature-spell:2",
                sourceType = "class",
                sourceId = "wizard",
                sourceName = "Signature Spells (Wizard Lv 20 — Level 3 Spell 2)",
                spellClassFilter = "wizard",
                spellLevel = 3,
                grantsFreeCast = true
            )
        }
        val illusionist6PlusSlot = char.classes?.any {
            it.classId.equals("wizard", ignoreCase = true) && it.level >= 6 &&
                (it.subclassId?.contains("illusion", ignoreCase = true) == true)
        } == true
        if (illusionist6PlusSlot) {
            addChoiceSlot(
                slotId = "subclass:wizard-illusionist:phantasmal-creatures:summon-beast",
                sourceType = "subclass",
                sourceId = "wizard-illusionist",
                sourceName = "Phantasmal Creatures — Summon Beast (1/LR Free Cast)",
                spellClassFilter = "fixed:summon-beast",
                spellLevel = 2,
                grantsFreeCast = true
            )
            addChoiceSlot(
                slotId = "subclass:wizard-illusionist:phantasmal-creatures:summon-fey",
                sourceType = "subclass",
                sourceId = "wizard-illusionist",
                sourceName = "Phantasmal Creatures — Summon Fey (1/LR Free Cast)",
                spellClassFilter = "fixed:summon-fey",
                spellLevel = 3,
                grantsFreeCast = true
            )
        }
        val glamourBard6PlusSlot = char.classes?.any {
            it.classId.equals("bard", ignoreCase = true) && it.level >= 6 &&
                (it.subclassId?.contains("glamour", ignoreCase = true) == true)
        } == true
        if (glamourBard6PlusSlot) {
            addChoiceSlot(
                slotId = "subclass:bard-glamour:mantle-of-majesty:command",
                sourceType = "subclass",
                sourceId = "bard-glamour",
                sourceName = "Mantle of Majesty — Command (1/LR Free Cast)",
                spellClassFilter = "fixed:command",
                spellLevel = 1,
                grantsFreeCast = true
            )
        }
        val feyRanger11PlusSlot = char.classes?.any {
            it.classId.equals("ranger", ignoreCase = true) && it.level >= 11 &&
                (it.subclassId?.contains("fey", ignoreCase = true) == true)
        } == true
        if (feyRanger11PlusSlot) {
            addChoiceSlot(
                slotId = "subclass:ranger-fey:fey-reinforcements:summon-fey",
                sourceType = "subclass",
                sourceId = "ranger-fey",
                sourceName = "Fey Reinforcements — Summon Fey (1/LR Free Cast)",
                spellClassFilter = "fixed:summon-fey",
                spellLevel = 3,
                grantsFreeCast = true
            )
        }
        val draconicSorc18PlusSlot = char.classes?.any {
            it.classId.equals("sorcerer", ignoreCase = true) && it.level >= 18 &&
                (it.subclassId?.contains("draconic", ignoreCase = true) == true)
        } == true
        if (draconicSorc18PlusSlot) {
            addChoiceSlot(
                slotId = "subclass:sorcerer-draconic:dragon-companion:summon-dragon",
                sourceType = "subclass",
                sourceId = "sorcerer-draconic",
                sourceName = "Dragon Companion — Summon Dragon (1/LR Free Cast)",
                spellClassFilter = "fixed:summon-dragon",
                spellLevel = 5,
                grantsFreeCast = true
            )
        }
        val psiWarrior18PlusSlot = char.classes?.any {
            it.classId.equals("fighter", ignoreCase = true) && it.level >= 18 &&
                (it.subclassId?.contains("psi", ignoreCase = true) == true)
        } == true
        if (psiWarrior18PlusSlot) {
            addChoiceSlot(
                slotId = "subclass:fighter-psi-warrior:telekinetic-master:telekinesis",
                sourceType = "subclass",
                sourceId = "fighter-psi-warrior",
                sourceName = "Telekinetic Master — Telekinesis (1/LR Free Cast)",
                spellClassFilter = "fixed:telekinesis",
                spellLevel = 5,
                grantsFreeCast = true
            )
        }

        // 2d. Paladin Lv 2+ Paladin's Smite, Blessed Warrior, & Lv 5+ Faithful Steed; Ranger Druidic Warrior
        val paladinLvlForSmite = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
        if (paladinLvlForSmite >= 2 && activeChosenFeatureIds.contains("fs-blessed-warrior")) {
            addChoiceSlot(
                slotId = "class:paladin:blessed-warrior:cantrip:1",
                sourceType = "class",
                sourceId = "paladin",
                sourceName = "Blessed Warrior — Cleric Cantrip 1",
                spellClassFilter = "cleric",
                spellLevel = 0,
                grantsFreeCast = false
            )
            addChoiceSlot(
                slotId = "class:paladin:blessed-warrior:cantrip:2",
                sourceType = "class",
                sourceId = "paladin",
                sourceName = "Blessed Warrior — Cleric Cantrip 2",
                spellClassFilter = "cleric",
                spellLevel = 0,
                grantsFreeCast = false
            )
        }
        val rangerLvlForDw = char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }?.level ?: 0
        if (rangerLvlForDw >= 2 && activeChosenFeatureIds.contains("fs-druidic-warrior")) {
            addChoiceSlot(
                slotId = "class:ranger:druidic-warrior:cantrip:1",
                sourceType = "class",
                sourceId = "ranger",
                sourceName = "Druidic Warrior — Druid Cantrip 1",
                spellClassFilter = "druid",
                spellLevel = 0,
                grantsFreeCast = false
            )
            addChoiceSlot(
                slotId = "class:ranger:druidic-warrior:cantrip:2",
                sourceType = "class",
                sourceId = "ranger",
                sourceName = "Druidic Warrior — Druid Cantrip 2",
                spellClassFilter = "druid",
                spellLevel = 0,
                grantsFreeCast = false
            )
        }
        if (paladinLvlForSmite >= 2) {
            addChoiceSlot(
                slotId = "class:paladin:smite:divine-smite",
                sourceType = "class",
                sourceId = "paladin",
                sourceName = "Paladin's Smite — Divine Smite (Fixed)",
                spellClassFilter = "fixed:divine-smite",
                spellLevel = 1,
                grantsFreeCast = true
            )
        }
        if (paladinLvlForSmite >= 5) {
            addChoiceSlot(
                slotId = "class:paladin:steed:find-steed",
                sourceType = "class",
                sourceId = "paladin",
                sourceName = "Faithful Steed — Find Steed (Fixed 1/LR Free Cast)",
                spellClassFilter = "fixed:find-steed",
                spellLevel = 2,
                grantsFreeCast = true
            )
        }

        // 2d2. Warlock Pact of the Tome (2024 PHB: 3 Cantrips + 2 Level 1 Ritual Spells from any class)
        val hasPactOfTheTome = char.proficiencies?.featureChoices?.values?.any {
            it.equals("inv-pact-of-the-tome", ignoreCase = true)
        } == true
        if (hasPactOfTheTome) {
            for (cIdx in 1..3) {
                addChoiceSlot(
                    slotId = "class:warlock:pact-tome:cantrip:$cIdx",
                    sourceType = "class",
                    sourceId = "warlock",
                    sourceName = "Pact of the Tome — Cantrip $cIdx/3 (Any Class)",
                    spellClassFilter = "any",
                    spellLevel = 0,
                    grantsFreeCast = false
                )
            }
            for (rIdx in 1..2) {
                addChoiceSlot(
                    slotId = "class:warlock:pact-tome:ritual:$rIdx",
                    sourceType = "class",
                    sourceId = "warlock",
                    sourceName = "Pact of the Tome — Level 1 Ritual $rIdx/2 (Any Class)",
                    spellClassFilter = "ritual",
                    spellLevel = 1,
                    grantsFreeCast = false
                )
            }
        }

        // 2e. College of Lore Bard Lv 6+ Magical Discoveries (2024 PHB: 2 Always-Prepared spells/cantrips from Cleric, Druid, or Wizard)
        val loreBardCls = char.classes?.find {
            it.classId.equals("bard", ignoreCase = true) && it.level >= 6 &&
                (it.subclassId?.contains("lore", ignoreCase = true) == true)
        }
        if (loreBardCls != null) {
            val maxBardSpellLvl = ((loreBardCls.level + 1) / 2).coerceIn(1, 9)
            for (mdIdx in 1..2) {
                addChoiceSlot(
                    slotId = "class:bard-lore:magical-discoveries:$mdIdx",
                    sourceType = "subclass",
                    sourceId = "bard-lore",
                    sourceName = "Magical Discoveries (Lore Bard Lv 6+ — Spell $mdIdx/2)",
                    spellClassFilter = "cleric,druid,wizard:anylvl:$maxBardSpellLvl",
                    spellLevel = -1,
                    grantsFreeCast = false
                )
            }
        }

        // 3. Fey Touched / Shadow Touched / Telepathic / Ritual Caster Feat Slots
        if (char.feats?.any { it.id.equals("fey-touched", ignoreCase = true) } == true) {
            addChoiceSlot(
                slotId = "feat:fey-touched:misty-step",
                sourceType = "feat",
                sourceId = "fey-touched",
                sourceName = "Fey-Touched — Misty Step (Fixed)",
                spellClassFilter = "fixed:misty-step",
                spellLevel = 2,
                grantsFreeCast = true
            )
            addChoiceSlot(
                slotId = "feat:fey-touched:lvl1:1",
                sourceType = "feat",
                sourceId = "fey-touched",
                sourceName = "Fey-Touched — Level 1 Divination/Enchantment Spell",
                spellClassFilter = "school:divination,enchantment",
                spellLevel = 1,
                grantsFreeCast = true
            )
        }
        if (char.feats?.any { it.id.equals("shadow-touched", ignoreCase = true) } == true) {
            addChoiceSlot(
                slotId = "feat:shadow-touched:invisibility",
                sourceType = "feat",
                sourceId = "shadow-touched",
                sourceName = "Shadow-Touched — Invisibility (Fixed)",
                spellClassFilter = "fixed:invisibility",
                spellLevel = 2,
                grantsFreeCast = true
            )
            addChoiceSlot(
                slotId = "feat:shadow-touched:lvl1:1",
                sourceType = "feat",
                sourceId = "shadow-touched",
                sourceName = "Shadow-Touched — Level 1 Illusion/Necromancy Spell",
                spellClassFilter = "school:illusion,necromancy",
                spellLevel = 1,
                grantsFreeCast = true
            )
        }
        if (char.feats?.any { it.id.equals("telepathic", ignoreCase = true) } == true) {
            addChoiceSlot(
                slotId = "feat:telepathic:detect-thoughts",
                sourceType = "feat",
                sourceId = "telepathic",
                sourceName = "Telepathic — Detect Thoughts (Fixed)",
                spellClassFilter = "fixed:detect-thoughts",
                spellLevel = 2,
                grantsFreeCast = true
            )
        }
        if (char.feats?.any { it.id.equals("ritual-caster", ignoreCase = true) } == true) {
            val ritualSlots = pb.coerceAtLeast(2)
            for (rIdx in 1..ritualSlots) {
                addChoiceSlot(
                    slotId = "feat:ritual-caster:ritual:$rIdx",
                    sourceType = "feat",
                    sourceId = "ritual-caster",
                    sourceName = "Ritual Caster — Level 1 Ritual Spell $rIdx/$ritualSlots" + (if (rIdx == 1) " (Quick Ritual 1/LR)" else ""),
                    spellClassFilter = "ritual",
                    spellLevel = 1,
                    grantsFreeCast = (rIdx == 1)
                )
            }
        }

        return slots.toTypedArray()
    }


    /**
     * D&D 5e (2024) Total Prepared Spells limit across all spell levels 1-9 combined.
     */
    fun get2024PreparedSpellsCap(classId: String, level: Int, subclassId: String?): Int {
        val l = level.coerceIn(1, 20)
        return when (classId.lowercase()) {
            "bard", "cleric", "druid" -> {
                val table = intArrayOf(0, 4, 5, 6, 7, 9, 10, 11, 12, 14, 15, 16, 16, 17, 17, 18, 18, 19, 20, 21, 22)
                table[l]
            }
            "sorcerer" -> {
                // 2024 PHB Sorcerer Prepared Spells: Lv 1 = 2, Lv 2 = 4, Lv 3 = 6 ... Lv 20 = 22
                val table = intArrayOf(0, 2, 4, 6, 7, 9, 10, 11, 12, 14, 15, 16, 16, 17, 17, 18, 18, 19, 20, 21, 22)
                table[l]
            }
            "wizard" -> {
                // 2024 PHB Wizard Prepared Spells: Lv 14 = 18, Lv 15 = 19, Lv 16 = 20, Lv 17 = 21, Lv 18 = 22, Lv 19 = 24, Lv 20 = 25
                val table = intArrayOf(0, 4, 5, 6, 7, 9, 10, 11, 12, 14, 15, 16, 16, 17, 18, 19, 20, 21, 22, 24, 25)
                table[l]
            }
            "paladin", "ranger" -> {
                val table = intArrayOf(0, 2, 3, 4, 5, 6, 6, 7, 7, 9, 9, 10, 10, 11, 11, 12, 12, 14, 14, 15, 15)
                table[l]
            }
            "warlock" -> {
                val table = intArrayOf(0, 2, 3, 4, 5, 6, 7, 8, 9, 10, 10, 11, 11, 12, 12, 13, 13, 14, 14, 15, 15)
                table[l]
            }
            "fighter" -> {
                if (l >= 3 && subclassId?.contains("eldritch", ignoreCase = true) == true) {
                    val table = intArrayOf(0, 0, 0, 3, 4, 4, 4, 5, 6, 6, 7, 8, 8, 9, 10, 10, 11, 11, 11, 12, 13)
                    table[l]
                } else 0
            }
            "rogue" -> {
                if (l >= 3 && (subclassId?.contains("trickster", ignoreCase = true) == true || subclassId?.contains("arcane", ignoreCase = true) == true)) {
                    val table = intArrayOf(0, 0, 0, 3, 4, 4, 4, 5, 6, 6, 7, 8, 8, 9, 10, 10, 11, 11, 11, 12, 13)
                    table[l]
                } else 0
            }
            else -> 0
        }
    }

    fun get2024CantripsCap(classId: String, level: Int, subclassId: String?): Int {
        val l = level.coerceIn(1, 20)
        return when (classId.lowercase()) {
            "sorcerer" -> if (l >= 10) 6 else if (l >= 4) 5 else 4
            "cleric", "wizard" -> if (l >= 10) 5 else if (l >= 4) 4 else 3
            "bard", "druid", "warlock" -> if (l >= 10) 4 else if (l >= 4) 3 else 2
            "fighter" -> {
                if (l >= 3 && subclassId?.contains("eldritch", ignoreCase = true) == true) {
                    if (l >= 10) 3 else 2
                } else 0
            }
            "rogue" -> {
                // 2024 PHB Arcane Trickster: auto-granted Mage Hand (subclass_fixed) + 2 additional cantrips (3 at Lv 10+)
                // Since knownCantripsCount excludes subclass_fixed spells, cap for player-chosen cantrips is 2 (3 at Lv 10+).
                if (l >= 3 && (subclassId?.contains("trickster", ignoreCase = true) == true || subclassId?.contains("arcane", ignoreCase = true) == true)) {
                    if (l >= 10) 3 else 2
                } else 0
            }
            else -> 0
        }
    }
}
