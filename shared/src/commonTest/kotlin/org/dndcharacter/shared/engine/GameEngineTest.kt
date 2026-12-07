package org.dndcharacter.shared.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

class GameEngineTest {

    private fun sampleCatalog(): RulesCatalog {
        val rogueClass = RuleClass(
            id = "rogue",
            name = "Rogue",
            hitDie = 8,
            savingThrows = arrayOf("DEX", "INT"),
            armorProficiencies = arrayOf("Light"),
            weaponProficiencies = arrayOf("Simple", "Martial"),
            combatRiders = arrayOf(
                CombatRider(
                    id = "rider-sneak-attack",
                    name = "Sneak Attack",
                    diceFormula = "sneak_attack_d6",
                    damageType = "weapon",
                    appliesTo = "finesse_or_ranged_damage"
                )
            )
        )
        val clericClass = RuleClass(
            id = "cleric",
            name = "Cleric",
            hitDie = 8,
            savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "WIS",
            spellcastingType = "full",
            spellPrepMode = "prepared_class_list",
            armorProficiencies = arrayOf("Light", "Medium", "Shields"),
            weaponProficiencies = arrayOf("Simple")
        )
        val lifeSubclass = Subclass(
            id = "cleric-life",
            classId = "cleric",
            name = "Life Domain",
            description = "Healer domain",
            grantedSpells = mapOf("3" to arrayOf("bless", "cure-wounds"))
        )
        val rapier = Item(
            id = "rapier",
            name = "Rapier",
            type = "Martial Melee Weapon",
            category = "weapon",
            slot = "main_hand",
            damageDice = "1d8",
            damageType = "piercing",
            weaponMastery = "Vex",
            properties = arrayOf("finesse"),
            tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val blessSpell = Spell(
            id = "bless",
            name = "Bless",
            level = 1,
            school = "Enchantment",
            isConcentration = true,
            classes = arrayOf("cleric", "paladin"),
            mechanics = SpellMechanics(
                actionType = "buff",
                rider = CombatRider(
                    id = "spell-bless",
                    name = "Bless (+1d4)",
                    dice = "1d4",
                    appliesTo = "attack_and_save"
                )
            )
        )
        val cureWoundsSpell = Spell(
            id = "cure-wounds",
            name = "Cure Wounds",
            level = 1,
            school = "Abjuration",
            classes = arrayOf("cleric", "druid", "bard"),
            mechanics = SpellMechanics(
                actionType = "heal",
                healing = SpellHealingPart(dice = "2d8", addSpellMod = true),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "2d8")
            )
        )
        val drowTrait = RuleTrait(
            id = "drow-lineage",
            name = "Drow Lineage",
            description = "Superior darkvision & innate magic",
            race = "elf-drow",
            modifiers = arrayOf(Modifier(type = "set", target = "darkvision", value = 120))
        )

        return RulesCatalog(
            classes = arrayOf(rogueClass, clericClass),
            subclasses = arrayOf(lifeSubclass),
            items = arrayOf(rapier),
            spells = arrayOf(blessSpell, cureWoundsSpell),
            traits = arrayOf(drowTrait)
        )
    }

    @Test
    fun testAutoGrantedSubclassSpellsAndEffectiveStats() {
        val catalog = sampleCatalog()
        val char = Character(
            id = 1,
            name = "Lyra",
            raceId = "elf-drow",
            level = 3,
            str = 10,
            dex = 18, // +4
            con = 14, // +2
            int = 12, // +1
            wis = 16, // +3
            cha = 10,
            hpCurrent = 24,
            hpMax = 24,
            classes = arrayOf(
                CharacterClass(characterId = 1, classId = "cleric", subclassId = "cleric-life", level = 3, hitDie = 8)
            ),
            traits = arrayOf(CharacterTrait(id = "drow-lineage", name = "Drow Lineage", description = "")),
            inventory = arrayOf(
                CharacterInventoryItem(id = 10, characterId = 1, itemId = "rapier", quantity = 1, equipped = true)
            )
        )

        val sheet = GameEngine.resolve(char, catalog)

        // Subclass level 3 spells ("bless", "cure-wounds") should be auto-granted and alwaysPrepared
        val knownIds = sheet.knownSpells.map { it.spell.id }.toSet()
        assertTrue(knownIds.contains("bless"), "Life Cleric Lvl 3 should auto-receive Bless")
        assertTrue(knownIds.contains("cure-wounds"), "Life Cleric Lvl 3 should auto-receive Cure Wounds")
        assertTrue(sheet.knownSpells.all { it.alwaysPrepared && it.prepared })

        // Darkvision from drow-lineage should be 120 ft
        assertEquals(120, sheet.combatStats.darkvision)
    }

    @Test
    fun testPhysicalDiceAndMultiRiderWeaponAttack() {
        val catalog = sampleCatalog()
        val char = Character(
            id = 2,
            name = "Vax",
            raceId = "elf-drow",
            level = 3,
            str = 10,
            dex = 18, // +4 mod
            con = 14,
            int = 12,
            wis = 14,
            cha = 12,
            hpCurrent = 24,
            hpMax = 24,
            classes = arrayOf(
                CharacterClass(characterId = 2, classId = "rogue", level = 3, hitDie = 8) // Sneak attack = 2d6
            ),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 2, itemId = "rapier", quantity = 1, equipped = true)
            )
        )

        // Physical Roll: d20 = 15, Rapier 1d8 = [7], Sneak Attack 2d6 = [5, 6]
        val rollReq = RollRequest(
            rollType = "weapon_attack",
            targetId = "rapier",
            diceMode = "PHYSICAL",
            advantageMode = "NORMAL",
            physicalD20Rolls = arrayOf(15),
            physicalDamageRolls = arrayOf(7, 5, 6),
            selectedRiderIds = arrayOf("rider-sneak-attack"),
            targetAcOrDc = 18
        )

        val res = GameEngine.dispatch(char, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = rollReq))
        val outcome = res.lastRollOutcome
        assertNotNull(outcome)
        // To Hit: 15 (physical d20) + 4 (DEX) + 2 (PB) = 21 vs AC 18 -> Hit!
        assertEquals(21, outcome.totalD20Result)
        assertEquals(true, outcome.isSuccess)
        // Damage: Rapier (7 + 4 DEX = 11) + Sneak Attack (5 + 6 = 11) = 22 total
        assertEquals(22, outcome.totalDamage)
        assertEquals(2, outcome.damageParts.size)
    }

    @Test
    fun test2024HalfCasterLevel1AndMulticlassSpellSlots() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half", spellPrepMode = "prepared_class_list"),
                RuleClass(id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"), spellcastingAbility = "WIS", spellcastingType = "half", spellPrepMode = "prepared_class_list")
            )
        )
        val lv1Paladin = Character(
            id = 10, name = "Uther", raceId = "human", level = 1,
            hpCurrent = 12, hpMax = 12,
            classes = arrayOf(CharacterClass(characterId = 10, classId = "paladin", level = 1, hitDie = 10))
        )
        val sheet = GameEngine.resolve(lv1Paladin, catalog)
        // 2024 PHB: Level 1 Paladin gets 2 Level 1 spell slots (ECL = ceil(1/2) = 1)
        assertEquals(1, sheet.spellSlots.casterLevel)
        assertEquals(2, sheet.spellSlots.slots[1])
    }

    @Test
    fun test2024ArmorClassRulesDraconicDanceMonkShield() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA")),
                RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA")),
                RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"))
            ),
            items = arrayOf(
                Item(id = "shield", name = "Shield", type = "Shield", category = "armor", slot = "off_hand", armorClass = 2, tags = arrayOf("armor:shield")),
                Item(id = "dagger", name = "Dagger", type = "Simple Melee Weapon", category = "weapon", slot = "off_hand", damageDice = "1d4", properties = arrayOf("light", "finesse"))
            )
        )
        // 1. Draconic Sorcery (2024): 10 + DEX (+2) + CHA (+4) = 16
        val draconic = Character(
            id = 11, name = "Ignis", raceId = "human", level = 3, dex = 14, cha = 18, hpCurrent = 20, hpMax = 20,
            classes = arrayOf(CharacterClass(characterId = 11, classId = "sorcerer", subclassId = "sorcerer-draconic", level = 3, hitDie = 6))
        )
        assertEquals(16, GameEngine.resolve(draconic, catalog).combatStats.armorClass)

        // 2. College of Dance Bard (2024): 10 + DEX (+3) + CHA (+4) = 17, and off-hand Dagger must NOT grant +2 shield AC
        val dancer = Character(
            id = 12, name = "Sera", raceId = "human", level = 3, dex = 16, cha = 18, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 12, classId = "bard", subclassId = "bard-dance", level = 3, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 12, itemId = "dagger", equipped = true))
        )
        assertEquals(17, GameEngine.resolve(dancer, catalog).combatStats.armorClass)

        // 3. Monk wielding a Shield loses Unarmored Defense (falls back to 10 + DEX + 2 Shield = 15, NOT 10 + DEX + WIS + 2 = 19)
        val shieldedMonk = Character(
            id = 13, name = "Kensai", raceId = "human", level = 3, dex = 16, wis = 18, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 13, classId = "monk", level = 3, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 13, itemId = "shield", equipped = true))
        )
        assertEquals(15, GameEngine.resolve(shieldedMonk, catalog).combatStats.armorClass)
    }

    @Test
    fun test2024WeaponProficienciesAndThirdCasterSpellsAndHighElf() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"), weaponProficiencies = arrayOf("Simple", "Martial (Light)")),
                RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"), weaponProficiencies = arrayOf("Simple", "Martial"))
            ),
            subclasses = arrayOf(
                Subclass(id = "fighter-eldritch", classId = "fighter", name = "Eldritch Knight", description = "", spellcastingType = "third")
            ),
            items = arrayOf(
                Item(id = "greatsword", name = "Greatsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "2d6", properties = arrayOf("heavy", "two-handed"), tags = arrayOf("weapon:martial", "weapon:melee")),
                Item(id = "shortsword", name = "Shortsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d6", properties = arrayOf("finesse", "light"), tags = arrayOf("weapon:martial", "weapon:melee"))
            ),
            spells = arrayOf(
                Spell(id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation", classes = arrayOf("wizard")),
                Spell(id = "shield", name = "Shield", level = 1, school = "Abjuration", classes = arrayOf("wizard"))
            )
        )
        // Monk is proficient with Shortsword (Martial Light), NOT Greatsword (Martial Heavy)
        val monk = Character(
            id = 14, name = "Li", raceId = "elf-high", level = 3, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 14, classId = "monk", level = 3, hitDie = 8)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 14, itemId = "greatsword", equipped = false),
                CharacterInventoryItem(id = 2, characterId = 14, itemId = "shortsword", equipped = true)
            )
        )
        val monkSheet = GameEngine.resolve(monk, catalog)
        assertEquals(false, monkSheet.inventoryItems.find { it.item.id == "greatsword" }?.isProficient)
        assertEquals(true, monkSheet.inventoryItems.find { it.item.id == "shortsword" }?.isProficient)
        // High Elf ("elf-high") should expose its swappable Wizard cantrip slot!
        assertTrue(monkSheet.spellGrantSlots.any { it.slotId == "species:high-elf:cantrip:1" })

        // Eldritch Knight should see Wizard spells in availableClassSpells
        val ek = Character(
            id = 15, name = "Aldric", raceId = "human", level = 3, int = 16, hpCurrent = 28, hpMax = 28,
            classes = arrayOf(CharacterClass(characterId = 15, classId = "fighter", subclassId = "fighter-eldritch", level = 3, hitDie = 10))
        )
        val ekSheet = GameEngine.resolve(ek, catalog)
        assertTrue(ekSheet.availableClassSpells.any { it.id == "shield" })
    }

    @Test
    fun test2024ConditionsResistancesExhaustionAndAttunementCap() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
            ),
            spells = arrayOf(
                Spell(id = "bless", name = "Bless", level = 1, school = "Enchantment", isConcentration = true, classes = arrayOf("bard"))
            ),
            items = (1..4).map { idx ->
                Item(id = "ring-$idx", name = "Ring $idx", type = "Ring", category = "magic_item", requiresAttunement = true, isMagical = true)
            }.toTypedArray()
        )
        val tiefling = Character(
            id = 16, name = "Nyx", raceId = "tiefling-abyssal", level = 4, dex = 14, cha = 16,
            hpCurrent = 30, hpMax = 30, exhaustion = 2,
            classes = arrayOf(CharacterClass(characterId = 16, classId = "bard", level = 4, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 16, spellId = "bless", prepared = true, isConcentrating = true)),
            inventory = (1..4).map { idx ->
                CharacterInventoryItem(id = idx, characterId = 16, itemId = "ring-$idx", equipped = true, isAttuned = idx <= 3)
            }.toTypedArray()
        )
        val sheet = GameEngine.resolve(tiefling, catalog)
        // 2024 PHB Initiative: DEX (+2) - Exhaustion (2 * 2 = -4) = -2 (Jack of All Trades applies to Skill Checks only)
        assertEquals(-2, sheet.combatStats.initiative)

        // Tiefling (Abyssal) has Poison resistance (halves 10 -> 5), NOT Fire resistance (takes full 10)
        val poisonRes = GameEngine.dispatch(tiefling, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "poison"))
        assertEquals(25, poisonRes.character.hpCurrent)
        val fireRes = GameEngine.dispatch(tiefling, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "fire"))
        assertEquals(20, fireRes.character.hpCurrent)

        // Applying Incapacitated immediately drops Concentration!
        val incapRes = GameEngine.dispatch(tiefling, catalog, GameCommandPayload(type = "TOGGLE_CONDITION", targetId = "incapacitated"))
        assertEquals(null, incapRes.sheet.concentrationSpellName)

        // Attuning a 4th magic item is blocked by the max-3 attunement limit
        val attuneRes = GameEngine.dispatch(tiefling, catalog, GameCommandPayload(type = "UPDATE_ITEM_STATE", intValue = 4, boolValue2 = true))
        assertEquals(false, attuneRes.character.inventory?.find { it.id == 4 }?.isAttuned)
    }

    @Test
    fun testRolledHpPersistenceAndEpicBoonCap() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))
            ),
            feats = arrayOf(
                RuleFeat(id = "boon-combat-prowess", name = "Boon of Combat Prowess", category = "epic_boon", description = "Epic Boon")
            )
        )
        val fighter = Character(
            id = 20, name = "Garrick", raceId = "human", level = 1,
            str = 20, con = 14, // +2 CON -> Lv 1 HP = 10 + 2 = 12
            hpCurrent = 12, hpMax = 12,
            classes = arrayOf(CharacterClass(characterId = 20, classId = "fighter", level = 1, hitDie = 10))
        )
        // Level up to 2 with a manual rolled die of 10 (+2 CON = +12 HP -> 24 HP total, NOT overwritten by average 20!)
        val leveled = GameEngine.dispatch(
            fighter,
            catalog,
            GameCommandPayload(
                type = "LEVEL_UP",
                levelUpData = LevelUpData(
                    characterId = 20,
                    classId = "fighter",
                    hpIncrease = 12,
                    hpMode = "manual",
                    featId = "boon-combat-prowess",
                    asi = AbilityScoreImprovement(str = 1)
                )
            )
        )
        assertEquals(24, leveled.character.hpMax)
        assertEquals(1, leveled.character.hpRolls.size)
        assertEquals(10, leveled.character.hpRolls[0].rolled)
        // Epic Boon raises STR past 20 to 21!
        assertEquals(21, leveled.character.str)

        // Repeated resolve() calls with Aid (+5 hp_max) must NOT compound hpMax
        val withAid = leveled.character.copy(
            activeModifiers = arrayOf(
                ActiveModifier(sourceId = "aid", sourceName = "Aid", modifier = Modifier(type = "bonus", target = "hp_max", value = 5), expiresOn = "long_rest")
            )
        )
        val r1 = GameEngine.resolve(withAid, catalog)
        val r2 = GameEngine.resolve(r1.character, catalog)
        assertEquals(29, r1.character.hpMax)
        assertEquals(29, r2.character.hpMax)
    }

    @Test
    fun testDamageDefenseToggleAndMulticlassHitDieSelection() {
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON")),
                RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"))
            )
        )
        val multi = Character(
            id = 21, name = "Kael", raceId = "human", level = 3,
            con = 12, // +1 CON
            hpCurrent = 10, hpMax = 25,
            hitDiceCurrent = 3, hitDiceMax = 3,
            classes = arrayOf(
                CharacterClass(characterId = 21, classId = "fighter", level = 2, hitDie = 10, hitDiceUsed = 0),
                CharacterClass(characterId = 21, classId = "wizard", level = 1, hitDie = 6, hitDiceUsed = 0)
            )
        )

        // Toggle fire immunity, verify 12 fire damage deals 0
        val withImm = GameEngine.dispatch(multi, catalog, GameCommandPayload(type = "TOGGLE_DAMAGE_DEFENSE", targetId = "fire", textValue = "immunity"))
        assertTrue(withImm.character.immunities.contains("fire"))
        val fireHit = GameEngine.dispatch(withImm.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 12, damageType = "fire"))
        assertEquals(10, fireHit.character.hpCurrent)

        // Toggle cold vulnerability, verify 4 cold damage deals 8
        val withVuln = GameEngine.dispatch(fireHit.character, catalog, GameCommandPayload(type = "TOGGLE_DAMAGE_DEFENSE", targetId = "cold", textValue = "vulnerability"))
        val coldHit = GameEngine.dispatch(withVuln.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 4, damageType = "cold"))
        assertEquals(2, coldHit.character.hpCurrent)

        // Spend specifically the Wizard Hit Die (targetId = "wizard", manual roll 5 + 1 CON = +6 HP)
        val spent = GameEngine.dispatch(coldHit.character, catalog, GameCommandPayload(type = "SPEND_HIT_DIE", targetId = "wizard", amount = 5))
        assertEquals(8, spent.character.hpCurrent)
        assertEquals(2, spent.character.hitDiceCurrent)
        assertEquals(0, spent.character.classes?.find { it.classId == "fighter" }?.hitDiceUsed)
        assertEquals(1, spent.character.classes?.find { it.classId == "wizard" }?.hitDiceUsed)
    }

    @Test
    fun testOverhauledItemMechanicsAndCharges() {
        val emberSword = Item(
            id = "ember-sword",
            name = "Runed Sword",
            trueName = "Emberbrand Longsword",
            type = "Martial Melee Weapon",
            category = "weapon",
            damageDice = "1d8",
            damageType = "slashing",
            isMagical = true,
            requiresAttunement = true,
            modifiers = arrayOf(
                Modifier(type = "bonus", target = "attack", value = 1),
                Modifier(type = "bonus", target = "damage", value = 1)
            ),
            mechanics = ItemMechanics(
                extraDamage = arrayOf(ItemExtraDamage(dice = "2d6", damageType = "fire", condition = "while lit")),
                resistances = arrayOf("fire"),
                advantageOn = arrayOf("Intimidation")
            )
        )
        val wand = Item(
            id = "wand-bolts",
            name = "Wand of Bolts",
            type = "Wand",
            category = "magic_item",
            isMagical = true,
            uses = 3,
            usesMax = 3,
            mechanics = ItemMechanics(
                grantedSpells = arrayOf(ItemGrantedSpell(spellId = "magic-missile", spellName = "Magic Missile", chargeCost = 1)),
                rechargeRule = "dawn",
                rechargeDice = "all",
                onUseEffects = arrayOf(
                    ItemOnUseEffect(kind = "temp_hp", flatAmount = 8, summary = "+8 Temp HP")
                )
            )
        )
        val catalog = RulesCatalog(
            classes = arrayOf(RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))),
            items = arrayOf(emberSword, wand),
            spells = arrayOf(
                Spell(id = "magic-missile", name = "Magic Missile", level = 1, school = "Evocation", castingTime = "1 Action", range = "120 ft.", description = "Darts of force.")
            )
        )
        val hero = Character(
            id = 22, name = "Lyra", raceId = "human", level = 3,
            str = 16, hpCurrent = 20, hpMax = 30,
            classes = arrayOf(CharacterClass(characterId = 22, classId = "fighter", level = 3, hitDie = 10)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 22, itemId = "ember-sword", quantity = 1, equipped = true, isIdentified = true, isAttuned = true, item = emberSword),
                CharacterInventoryItem(id = 2, characterId = 22, itemId = "wand-bolts", quantity = 1, equipped = true, isIdentified = true, isAttuned = false, currentUses = 3, item = wand)
            )
        )

        val resolved = GameEngine.resolve(hero, catalog)
        // 1. Extra weapon damage rider attached to Emberbrand Longsword
        val swordAction = resolved.actions.find { it.id == "ember-sword" }
        assertNotNull(swordAction)
        assertTrue(swordAction!!.eligibleRiders.any { it.dice == "2d6" && it.damageType == "fire" })

        // 2. Item-granted spell exposed as Combat Action
        assertTrue(resolved.actions.any { it.id == "item-spell-wand-bolts-magic-missile" })

        // 3. Magic item advantage & resistance surfaced in Causal Trigger Matrix
        assertTrue(resolved.activeTriggerMatrix.any { it.id == "item-adv-ember-sword-intimidation" })
        assertTrue(resolved.activeTriggerMatrix.any { it.id == "item-res-ember-sword" })

        // 4. Fire resistance from equipped & attuned item halves 10 fire damage to 5
        val burned = GameEngine.dispatch(hero, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "fire"))
        assertEquals(15, burned.character.hpCurrent)

        // 5. Using charged wand applies structured onUseEffects (+8 temp HP) & decrements currentUses without deleting item
        val usedWand = GameEngine.dispatch(burned.character, catalog, GameCommandPayload(type = "USE_CONSUMABLE_ITEM", intValue = 2))
        assertEquals(8, usedWand.character.tempHp)
        val wandAfter = usedWand.character.inventory?.find { it.id == 2 }
        assertNotNull(wandAfter)
        assertEquals(2, wandAfter!!.currentUses)

        // 6. Long Rest recharges dawn/long_rest charged item back to 3/3
        val rested = GameEngine.dispatch(usedWand.character, catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(3, rested.character.inventory?.find { it.id == 2 }?.currentUses)
    }

    @Test
    fun testFreeCastOptOutHonoredByRollResolver() {
        val witchBolt = Spell(
            id = "witch-bolt",
            name = "Witch Bolt",
            level = 1,
            school = "Evocation",
            castingTime = "1 Action",
            range = "60 ft.",
            isConcentration = true,
            description = "A beam of crackling blue energy.",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "attack",
                attackType = "ranged_spell",
                damage = arrayOf(SpellDamagePart(dice = "2d12", type = "lightning"))
            )
        )
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(
                    id = "wizard",
                    name = "Wizard",
                    hitDie = 6,
                    savingThrows = arrayOf("INT", "WIS"),
                    spellcastingAbility = "INT",
                    spellcastingType = "full",
                    spellPrepMode = "spellbook"
                )
            ),
            backgrounds = arrayOf(
                Background(id = "sage", name = "Sage", originFeatId = "magic-initiate", originFeatClass = "wizard")
            ),
            spells = arrayOf(witchBolt)
        )
        val wizard = Character(
            id = 33,
            name = "Gandalf",
            raceId = "human",
            backgroundId = "sage",
            level = 1,
            int = 16,
            hpCurrent = 8,
            hpMax = 8,
            classes = arrayOf(CharacterClass(characterId = 33, classId = "wizard", level = 1, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(
                    characterId = 33,
                    spellId = "witch-bolt",
                    prepared = true,
                    alwaysPrepared = true,
                    source = "choice:feat:magic-initiate:wizard:lvl1:1",
                    spell = witchBolt
                )
            )
        )

        // 1. Casting with useFreeCast = false MUST spend a Level 1 Spell Slot and preserve the 1/LR Free Cast
        val slotCast = GameEngine.dispatch(
            wizard,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "witch-bolt",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(16),
                    physicalDamageRolls = arrayOf(8, 7),
                    slotLevel = 1,
                    useFreeCast = false
                )
            )
        )
        assertEquals(1, slotCast.lastRollOutcome?.consumedSlotLevel)
        assertNull(slotCast.lastRollOutcome?.consumedFreeCastSlotId)
        assertEquals(1, slotCast.character.usedSpellSlots?.get(1) ?: 0)
        val grantAfterSlotCast = slotCast.sheet.spellGrantSlots.find { it.selectedSpellId == "witch-bolt" }
        assertNotNull(grantAfterSlotCast)
        assertFalse(grantAfterSlotCast!!.freeCastUsed)

        // 2. Casting with useFreeCast = true MUST consume the 1/LR Free Cast and spend 0 additional Spell Slots
        val freeCast = GameEngine.dispatch(
            slotCast.character,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "witch-bolt",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15),
                    physicalDamageRolls = arrayOf(6, 5),
                    slotLevel = 1,
                    useFreeCast = true
                )
            )
        )
        assertNull(freeCast.lastRollOutcome?.consumedSlotLevel)
        assertEquals("feat:magic-initiate:wizard:lvl1:1", freeCast.lastRollOutcome?.consumedFreeCastSlotId)
        assertEquals(1, freeCast.character.usedSpellSlots?.get(1) ?: 0) // still only 1 slot spent from step 1
        val grantAfterFreeCast = freeCast.sheet.spellGrantSlots.find { it.selectedSpellId == "witch-bolt" }
        assertNotNull(grantAfterFreeCast)
        assertTrue(grantAfterFreeCast!!.freeCastUsed)
    }

    @Test
    fun testManualProficiencyAndMagicWeaponMatching() {
        val magicLongsword = Item(
            id = "longsword-plus-1",
            name = "Longsword +1",
            type = "Martial Melee Weapon",
            category = "weapon",
            damageDice = "1d8",
            damageType = "slashing",
            modifiers = arrayOf(
                Modifier(type = "bonus", target = "attack", value = 1),
                Modifier(type = "bonus", target = "damage", value = 1)
            ),
            tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val catalog = RulesCatalog(
            classes = arrayOf(RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), weaponProficiencies = arrayOf("Simple"))),
            items = arrayOf(magicLongsword)
        )
        val wiz = Character(
            id = 40, name = "Elminster", raceId = "human", level = 5, str = 14, hpCurrent = 28, hpMax = 28, // STR +2, PB +3
            classes = arrayOf(CharacterClass(characterId = 40, classId = "wizard", level = 5, hitDie = 6)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 40, itemId = "longsword-plus-1", quantity = 1, equipped = true, item = magicLongsword)
            )
        )
        // Before manual proficiency: not proficient with Longsword +1 -> To-Hit = +2 (STR) + 1 (magic) = +3
        val before = GameEngine.resolve(wiz, catalog)
        val beforeAtk = before.actions.find { it.id == "longsword-plus-1" }!!
        assertFalse(beforeAtk.isProficient)
        assertEquals(3, beforeAtk.toHitBonus)

        // Add manual weapon proficiency "Longsword" -> matches "Longsword +1" -> To-Hit = +2 + 3 (PB) + 1 = +6
        val added = GameEngine.dispatch(wiz, catalog, GameCommandPayload(type = "ADD_PROFICIENCY", targetId = "weapon", textValue = "Longsword"))
        val afterAtk = added.sheet.actions.find { it.id == "longsword-plus-1" }!!
        assertTrue(afterAtk.isProficient)
        assertEquals(6, afterAtk.toHitBonus)

        // Case-insensitive removal works cleanly
        val removed = GameEngine.dispatch(added.character, catalog, GameCommandPayload(type = "REMOVE_PROFICIENCY", targetId = "weapon", textValue = "longsword"))
        assertFalse(removed.sheet.actions.find { it.id == "longsword-plus-1" }!!.isProficient)
    }

    @Test
    fun testFeatSpellGrantsAndMechanicalFeats() {
        val mistyStep = Spell(id = "misty-step", name = "Misty Step", level = 2, school = "Conjuration", castingTime = "1 Bonus Action", range = "Self")
        val invisibility = Spell(id = "invisibility", name = "Invisibility", level = 2, school = "Illusion", castingTime = "1 Action", range = "Touch")
        val mageHand = Spell(id = "mage-hand", name = "Mage Hand", level = 0, school = "Conjuration", castingTime = "1 Action", range = "30 ft.")
        val detectThoughts = Spell(id = "detect-thoughts", name = "Detect Thoughts", level = 2, school = "Divination", castingTime = "1 Action", range = "Self")
        val fireBolt = Spell(
            id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation", castingTime = "1 Action", range = "120 ft.",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "attack",
                attackType = "ranged_spell",
                damage = arrayOf(SpellDamagePart(dice = "1d10", type = "fire")),
                cantripScaling = mapOf("5" to "2d10")
            )
        )
        val longbow = Item(id = "longbow", name = "Longbow", type = "Martial Ranged Weapon", category = "weapon", damageDice = "1d8", damageType = "piercing", properties = arrayOf("ammunition", "heavy", "two-handed"), tags = arrayOf("weapon:martial", "weapon:ranged"))
        val greatsword = Item(id = "greatsword", name = "Greatsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "2d6", damageType = "slashing", properties = arrayOf("heavy", "two-handed"), tags = arrayOf("weapon:martial", "weapon:melee"))
        val scimitar = Item(id = "scimitar", name = "Scimitar", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d6", damageType = "slashing", properties = arrayOf("finesse", "light"), tags = arrayOf("weapon:martial", "weapon:melee"))
        val catalog = RulesCatalog(
            classes = arrayOf(RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"), weaponProficiencies = arrayOf("Simple", "Martial"))),
            feats = arrayOf(
                RuleFeat(id = "fey-touched", name = "Fey-Touched", description = "", grantedSpells = mapOf("1" to arrayOf("misty-step"))),
                RuleFeat(id = "shadow-touched", name = "Shadow-Touched", description = "", grantedSpells = mapOf("1" to arrayOf("invisibility"))),
                RuleFeat(id = "telekinetic", name = "Telekinetic", description = "", grantedSpells = mapOf("1" to arrayOf("mage-hand"))),
                RuleFeat(id = "telepathic", name = "Telepathic", description = "", grantedSpells = mapOf("1" to arrayOf("detect-thoughts"))),
                RuleFeat(id = "ritual-caster", name = "Ritual Caster", description = ""),
                RuleFeat(id = "resilient", name = "Resilient", description = ""),
                RuleFeat(id = "elemental-adept", name = "Elemental Adept", description = ""),
                RuleFeat(id = "dual-wielder", name = "Dual Wielder", description = ""),
                RuleFeat(id = "fighting-style-archery", name = "Archery", description = "", modifiers = arrayOf(Modifier(type = "bonus", target = "ranged_attack", value = 2))),
                RuleFeat(id = "great-weapon-master", name = "Great Weapon Master", description = "", combatRiders = arrayOf(CombatRider(id = "rider-gwm", name = "GWM", formula = "proficiency", appliesTo = "heavy_weapon_damage")))
            ),
            items = arrayOf(longbow, greatsword, scimitar),
            spells = arrayOf(mistyStep, invisibility, mageHand, detectThoughts, fireBolt)
        )
        val hero = Character(
            id = 41, name = "Aegis", raceId = "human", level = 5, // PB +3
            str = 16, dex = 16, int = 16, hpCurrent = 45, hpMax = 45, // +3 mods
            classes = arrayOf(CharacterClass(characterId = 41, classId = "fighter", level = 5, hitDie = 10)),
            feats = arrayOf(
                CharacterFeat(id = "fey-touched", name = "Fey-Touched", description = ""),
                CharacterFeat(id = "shadow-touched", name = "Shadow-Touched", description = ""),
                CharacterFeat(id = "telekinetic", name = "Telekinetic", description = ""),
                CharacterFeat(id = "telepathic", name = "Telepathic", description = ""),
                CharacterFeat(id = "ritual-caster", name = "Ritual Caster", description = ""),
                CharacterFeat(id = "resilient", name = "Resilient", description = ""),
                CharacterFeat(id = "elemental-adept", name = "Elemental Adept", description = ""),
                CharacterFeat(id = "dual-wielder", name = "Dual Wielder", description = ""),
                CharacterFeat(id = "fighting-style-archery", name = "Archery", description = ""),
                CharacterFeat(id = "great-weapon-master", name = "Great Weapon Master", description = "")
            ),
            proficiencies = CharacterProficiencies(
                featureChoices = mapOf(
                    "feat:resilient:save:1" to "resilient-wis",
                    "feat:elemental-adept:element:1" to "elem-adept-fire"
                )
            ),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 41, itemId = "longbow", quantity = 1, equipped = true, item = longbow),
                CharacterInventoryItem(id = 2, characterId = 41, itemId = "greatsword", quantity = 1, equipped = true, item = greatsword),
                CharacterInventoryItem(id = 3, characterId = 41, itemId = "scimitar", quantity = 2, equipped = true, item = scimitar)
            ),
            spells = arrayOf(CharacterSpell(characterId = 41, spellId = "fire-bolt", prepared = true, spell = fireBolt))
        )

        val resolved = GameEngine.resolve(hero, catalog)

        // 1. Auto-granted feat spells & slots (Fey-Touched Misty Step, Shadow-Touched Invisibility, Telepathic Detect Thoughts, Telekinetic Mage Hand, Ritual Caster PB=3 slots)
        assertTrue(resolved.spellGrantSlots.any { it.slotId == "feat:fey-touched:misty-step" && it.selectedSpellId == "misty-step" && it.grantsFreeCastPerLongRest })
        assertTrue(resolved.spellGrantSlots.any { it.slotId == "feat:fey-touched:lvl1:1" && it.spellClassFilter == "school:divination,enchantment" })
        assertTrue(resolved.spellGrantSlots.any { it.slotId == "feat:shadow-touched:invisibility" && it.selectedSpellId == "invisibility" && it.grantsFreeCastPerLongRest })
        assertTrue(resolved.spellGrantSlots.any { it.slotId == "feat:telepathic:detect-thoughts" && it.selectedSpellId == "detect-thoughts" && it.grantsFreeCastPerLongRest })
        assertTrue(resolved.knownSpells.any { it.spell.id == "mage-hand" && it.alwaysPrepared })
        assertEquals(3, resolved.spellGrantSlots.count { it.sourceId == "ritual-caster" })

        // 2. Resilient grants WIS save proficiency
        assertTrue(resolved.savingThrows.find { it.ability == "wis" }!!.isProficient)

        // 3. 2024 PHB Dual Wielder no longer grants +1 AC (unarmored 10 + 3 DEX = 13)
        assertEquals(13, resolved.combatStats.armorClass)
        assertFalse(resolved.combatStats.armorClassBreakdown.contains("Dual Wielder"))

        // 4. Archery feat adds +2 ONCE (DEX +3 + PB +3 + Archery +2 = +8, NOT +10)
        val bowAtk = resolved.actions.find { it.id == "longbow" }!!
        assertEquals(8, bowAtk.toHitBonus)

        // 5. GWM adds +PB (+3) to Greatsword damage and excludes duplicate rider-gwm from eligibleRiders
        val gsAtk = resolved.actions.find { it.id == "greatsword" }!!
        assertEquals(6, gsAtk.damageBonus) // STR +3 + GWM +3
        assertFalse(gsAtk.eligibleRiders.any { it.id == "rider-gwm" })

        // 6. Elemental Adept (Fire) upgrades rolled 1s to 2s on Fire Bolt
        val elemRoll = RollResolver.executeRoll(
            resolved,
            RollRequest(rollType = "spell", targetId = "fire-bolt", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(1, 1))
        )
        assertEquals(4, elemRoll.totalDamage) // two 1s upgraded to 2s -> 4 damage
        assertTrue(elemRoll.triggeredEffects.any { it.contains("Elemental Adept") })
    }

    @Test
    fun testRogueDaggerNickAndTwoWeaponFighting() {
        val dagger = Item(
            id = "dagger",
            name = "Dagger",
            type = "Simple Melee Weapon",
            category = "weapon",
            damageDice = "1d4",
            damageType = "piercing",
            weaponMastery = "Nick",
            range = "20/60",
            properties = arrayOf("finesse", "light", "thrown"),
            tags = arrayOf("weapon:simple", "weapon:melee")
        )
        val sneakRider = CombatRider(
            id = "rider-sneak-attack",
            name = "Sneak Attack",
            diceFormula = "sneak_attack_d6",
            damageType = "weapon",
            appliesTo = "finesse_or_ranged_damage"
        )
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(
                    id = "rogue",
                    name = "Rogue",
                    hitDie = 8,
                    savingThrows = arrayOf("DEX", "INT"),
                    weaponProficiencies = arrayOf("Simple", "Martial (Finesse/Light)"),
                    combatRiders = arrayOf(sneakRider)
                )
            ),
            items = arrayOf(dagger)
        )
        val rogue = Character(
            id = 42, name = "Vex", raceId = "human", level = 3, // PB +2
            dex = 16, hpCurrent = 24, hpMax = 24, // +3 DEX
            classes = arrayOf(CharacterClass(characterId = 42, classId = "rogue", level = 3, hitDie = 8)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 42, itemId = "dagger", quantity = 2, equipped = true, item = dagger)
            )
        )

        val resolved = GameEngine.resolve(rogue, catalog)
        val mainDagger = resolved.actions.find { it.id == "dagger" }
        val nickDagger = resolved.actions.find { it.id == "dagger:nick" }
        assertNotNull(mainDagger)
        assertNotNull(nickDagger)

        // Main Dagger: 1 Action, +5 To-Hit (+3 DEX + 2 PB), 1d4+3 Piercing
        assertEquals("1 Action", mainDagger!!.castingTime)
        assertEquals(5, mainDagger.toHitBonus)
        assertEquals(3, mainDagger.damageBonus)
        assertEquals("Nick", mainDagger.weaponMastery)

        // Nick Extra Attack (without TWF): Part of Attack Action, +5 To-Hit, 1d4+0 Piercing, Sneak Attack eligible!
        assertEquals("Part of Attack Action (Nick)", nickDagger!!.castingTime)
        assertEquals(5, nickDagger.toHitBonus)
        assertEquals(0, nickDagger.damageBonus)
        assertTrue(nickDagger.eligibleRiders.any { it.id == "rider-sneak-attack" })

        // With Two-Weapon Fighting feat, Nick Extra Attack adds +DEX (+3) to damage!
        val twfRogue = rogue.copy(feats = arrayOf(CharacterFeat(id = "fighting-style-two-weapon", name = "Two-Weapon Fighting", description = "")))
        val resolvedTwf = GameEngine.resolve(twfRogue, catalog)
        val nickTwf = resolvedTwf.actions.find { it.id == "dagger:nick" }!!
        assertEquals(3, nickTwf.damageBonus)
    }

    @Test
    fun testWizardMemorizeSpellSlotAndSpellbookPreservation() {
        val fireball = Spell(id = "fireball", name = "Fireball", level = 3, school = "Evocation", castingTime = "1 Action", range = "150 ft.", classes = arrayOf("wizard"))
        val counterspell = Spell(id = "counterspell", name = "Counterspell", level = 3, school = "Abjuration", castingTime = "1 Reaction", range = "60 ft.", classes = arrayOf("wizard"))
        val shield = Spell(id = "shield", name = "Shield", level = 1, school = "Abjuration", castingTime = "1 Reaction", range = "Self", classes = arrayOf("wizard"))
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(
                    id = "wizard", name = "Wizard", hitDie = 6,
                    savingThrows = arrayOf("INT", "WIS"),
                    spellcastingAbility = "INT", spellcastingType = "full", spellPrepMode = "spellbook"
                )
            ),
            spells = arrayOf(fireball, counterspell, shield)
        )
        val wiz5 = Character(
            id = 43, name = "Nim", raceId = "gnome", level = 5, int = 18, hpCurrent = 32, hpMax = 32,
            classes = arrayOf(CharacterClass(characterId = 43, classId = "wizard", level = 5, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(characterId = 43, spellId = "shield", prepared = true, source = "class", spell = shield),
                CharacterSpell(characterId = 43, spellId = "fireball", prepared = false, source = "class", spell = fireball)
            )
        )

        val resolved = GameEngine.resolve(wiz5, catalog)
        val memSlot = resolved.spellGrantSlots.find { it.slotId == "class:wizard:memorize-spell:1" }
        assertNotNull(memSlot)
        assertEquals("wizard:maxlevel:3", memSlot!!.spellClassFilter)
        assertEquals(-1, memSlot.spellLevel)
        assertEquals(1, resolved.preparedSpellsCount) // only Shield counts toward daily cap

        // Selecting Fireball into Memorize Spell makes it Always Prepared at 0 preparation cap cost
        val memorized = GameEngine.dispatch(
            wiz5, catalog,
            GameCommandPayload(type = "SELECT_GRANTED_SPELL", targetId = "class:wizard:memorize-spell:1", secondaryId = "fireball")
        )
        assertEquals(1, memorized.sheet.preparedSpellsCount) // still 1 (Shield), Fireball is free!
        assertTrue(memorized.sheet.knownSpells.any { it.spell.id == "fireball" && it.alwaysPrepared && it.prepared })
        assertEquals("fireball", memorized.sheet.spellGrantSlots.find { it.slotId == "class:wizard:memorize-spell:1" }?.selectedSpellId)

        // Swapping Memorize Spell to Counterspell returns Fireball to the spellbook as an unprepared "class" spell
        val swapped = GameEngine.dispatch(
            memorized.character, catalog,
            GameCommandPayload(type = "SELECT_GRANTED_SPELL", targetId = "class:wizard:memorize-spell:1", secondaryId = "counterspell")
        )
        assertEquals(1, swapped.sheet.preparedSpellsCount)
        assertTrue(swapped.sheet.knownSpells.any { it.spell.id == "counterspell" && it.alwaysPrepared && it.prepared })
        assertTrue(swapped.sheet.knownSpells.any { it.spell.id == "fireball" && !it.alwaysPrepared && !it.prepared && it.source == "class" })
    }

    @Test
    fun testBatch1CoreClassFeatures() {
        val huntersMark = Spell(id = "hunters-mark", name = "Hunter's Mark", level = 1, school = "Divination", castingTime = "1 Bonus Action", range = "90 ft.", classes = arrayOf("ranger"))
        val divineSmite = Spell(id = "divine-smite", name = "Divine Smite", level = 1, school = "Evocation", castingTime = "1 Bonus Action", range = "Self", classes = arrayOf("paladin"))
        val fireball = Spell(id = "fireball", name = "Fireball", level = 3, school = "Evocation", castingTime = "1 Action", range = "150 ft.", classes = arrayOf("wizard"))
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full", spellPrepMode = "spellbook"),
                RuleClass(id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"), spellcastingAbility = "WIS", spellcastingType = "half", spellPrepMode = "prepared"),
                RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half", spellPrepMode = "prepared"),
                RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full", spellPrepMode = "prepared"),
                RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX")),
                RuleClass(id = "barbarian", name = "Barbarian", hitDie = 12, savingThrows = arrayOf("STR", "CON")),
                RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
            ),
            progression = arrayOf(
                RuleClassProgression(
                    classId = "monk", level = 2,
                    features = arrayOf(RuleClassFeature(id = "unarmored-movement", name = "Unarmored Movement", description = "", level = 2, modifiers = arrayOf(Modifier(type = "bonus", target = "speed", value = 10, condition = "unarmored"))))
                )
            ),
            spells = arrayOf(huntersMark, divineSmite, fireball)
        )

        // 1. Wizard Lv 2 Scholar grants Expertise on already-proficient Arcana
        val wiz2 = Character(
            id = 50, name = "ScholarWiz", raceId = "human", level = 2, int = 16, hpCurrent = 14, hpMax = 14,
            classes = arrayOf(CharacterClass(characterId = 50, classId = "wizard", level = 2, hitDie = 6)),
            proficiencies = CharacterProficiencies(
                skills = mapOf("arcana" to "proficient"),
                featureChoices = mapOf("class:wizard:scholar:2" to "feat-skill-upgrade:arcana")
            )
        )
        val wizSheet = GameEngine.resolve(wiz2, catalog)
        assertTrue(wizSheet.featureChoiceSlots.any { it.slotId == "class:wizard:scholar:2" })
        assertTrue(wizSheet.skills.find { it.key == "arcana" }!!.isExpertise)

        // 2. Ranger Lv 1 Favored Enemy auto-prepares Hunter's Mark at 0 prep cost; Gloom Stalker Lv 7 grants WIS save
        val ranger7 = Character(
            id = 51, name = "Strider", raceId = "human", level = 7, wis = 14, hpCurrent = 60, hpMax = 60,
            classes = arrayOf(CharacterClass(characterId = 51, classId = "ranger", subclassId = "ranger-gloom", level = 7, hitDie = 10))
        )
        val rangerSheet = GameEngine.resolve(ranger7, catalog)
        assertTrue(rangerSheet.knownSpells.any { it.spell.id == "hunters-mark" && it.alwaysPrepared })
        assertEquals(0, rangerSheet.preparedSpellsCount)
        assertTrue(rangerSheet.savingThrows.find { it.ability == "wis" }!!.isProficient)

        // 3. Paladin Lv 2 auto-binds Divine Smite with 1/LR Free Cast
        val pal2 = Character(
            id = 52, name = "Uther", raceId = "human", level = 2, cha = 14, hpCurrent = 20, hpMax = 20,
            classes = arrayOf(CharacterClass(characterId = 52, classId = "paladin", level = 2, hitDie = 10))
        )
        val palSheet = GameEngine.resolve(pal2, catalog)
        assertTrue(palSheet.spellGrantSlots.any { it.slotId == "class:paladin:smite:divine-smite" && it.selectedSpellId == "divine-smite" && it.grantsFreeCastPerLongRest })

        // 4. Lore Bard Lv 10 gets Magical Discoveries (2 slots) AND Magical Secrets (Fireball in availableClassSpells)
        val bard10 = Character(
            id = 53, name = "Scanlan", raceId = "human", level = 10, cha = 18, hpCurrent = 70, hpMax = 70,
            classes = arrayOf(CharacterClass(characterId = 53, classId = "bard", subclassId = "bard-lore", level = 10, hitDie = 8))
        )
        val bardSheet = GameEngine.resolve(bard10, catalog)
        assertEquals(2, bardSheet.spellGrantSlots.count { it.slotId.startsWith("class:bard-lore:magical-discoveries:") })
        assertTrue(bardSheet.availableClassSpells.any { it.id == "fireball" })

        // 5. Monk Lv 14: Unarmored Movement scales to +25 ft. (30 + 25 = 55), Martial Arts BA exists, all 6 saves proficient
        val monk14 = Character(
            id = 54, name = "Beau", raceId = "human", level = 14, dex = 18, wis = 16, hpCurrent = 100, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 54, classId = "monk", level = 14, hitDie = 8))
        )
        val monkSheet = GameEngine.resolve(monk14, catalog)
        assertEquals(55, monkSheet.combatStats.speed)
        assertTrue(monkSheet.actions.any { it.id == "unarmed-strike:martial-arts" && it.castingTime == "1 Bonus Action" })
        assertTrue(monkSheet.savingThrows.all { it.isProficient })

        // 6. Barbarian Lv 7 Feral Instinct grants Initiative Advantage; Rogue Lv 15 Slippery Mind grants WIS + CHA saves
        val barb7 = Character(
            id = 55, name = "Grog", raceId = "human", level = 7, dex = 14, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 55, classId = "barbarian", level = 7, hitDie = 12))
        )
        val initRoll = RollResolver.executeRoll(GameEngine.resolve(barb7, catalog), RollRequest(rollType = "initiative", targetId = "initiative", diceMode = "SIMULATED"))
        assertEquals("ADVANTAGE", initRoll.advantageMode)
        assertTrue(initRoll.triggeredEffects.any { it.contains("Feral Instinct") })

        val rogue15 = Character(
            id = 56, name = "Vax", raceId = "human", level = 15, dex = 20, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 56, classId = "rogue", level = 15, hitDie = 8))
        )
        val rogueSheet = GameEngine.resolve(rogue15, catalog)
        assertTrue(rogueSheet.savingThrows.find { it.ability == "wis" }!!.isProficient)
        assertTrue(rogueSheet.savingThrows.find { it.ability == "cha" }!!.isProficient)
    }

    @Test
    fun testBatch2SubclassFeaturesAndResistances() {
        val guidance = Spell(id = "guidance", name = "Guidance", level = 0, school = "Divination", castingTime = "1 Action", range = "Touch")
        val guidingBolt = Spell(id = "guiding-bolt", name = "Guiding Bolt", level = 1, school = "Evocation", castingTime = "1 Action", range = "120 ft.")
        val hex = Spell(id = "hex", name = "Hex", level = 1, school = "Enchantment", castingTime = "1 Bonus Action", range = "90 ft.")
        val longsword = Item(id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d8", damageType = "slashing")
        val catalog = RulesCatalog(
            classes = arrayOf(
                RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS")),
                RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA")),
                RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX")),
                RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT")),
                RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"), weaponProficiencies = arrayOf("Simple", "Martial"))
            ),
            items = arrayOf(longsword),
            spells = arrayOf(guidance, guidingBolt, hex)
        )

        // Stars Druid Lv 3: Guidance + Guiding Bolt always prepared
        val stars = Character(
            id = 60, name = "Keyleth", raceId = "human", level = 3, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 60, classId = "druid", subclassId = "druid-stars", level = 3, hitDie = 8))
        )
        val starsSheet = GameEngine.resolve(stars, catalog)
        assertTrue(starsSheet.knownSpells.any { it.spell.id == "guidance" && it.alwaysPrepared })
        assertTrue(starsSheet.knownSpells.any { it.spell.id == "guiding-bolt" && it.alwaysPrepared })

        // GOO Warlock Lv 10: Hex always prepared + Psychic damage halved
        val goo = Character(
            id = 61, name = "CthulhuFan", raceId = "human", level = 10, hpCurrent = 70, hpMax = 70,
            classes = arrayOf(CharacterClass(characterId = 61, classId = "warlock", subclassId = "warlock-greatoldone", level = 10, hitDie = 8))
        )
        val gooSheet = GameEngine.resolve(goo, catalog)
        assertTrue(gooSheet.knownSpells.any { it.spell.id == "hex" && it.alwaysPrepared })
        val gooHit = GameEngine.dispatch(goo, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "psychic"))
        assertEquals(60, gooHit.character.hpCurrent) // 20 halved to 10!

        // Fiend Warlock Lv 10 Fiendish Resilience: chosen Cold resistance halves Cold damage
        val fiend = Character(
            id = 62, name = "Wyll", raceId = "human", level = 10, hpCurrent = 70, hpMax = 70,
            classes = arrayOf(CharacterClass(characterId = 62, classId = "warlock", subclassId = "warlock-fiend", level = 10, hitDie = 8)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("subclass:warlock-fiend:resilience:10" to "fiend-res:cold"))
        )
        val fiendHit = GameEngine.dispatch(fiend, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "cold"))
        assertEquals(60, fiendHit.character.hpCurrent)

        // Mercy Monk Lv 3 & Assassin Rogue Lv 3 proficiencies
        val mercy = Character(
            id = 63, name = "Mercy", raceId = "human", level = 3, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 63, classId = "monk", subclassId = "monk-mercy", level = 3, hitDie = 8))
        )
        val mercySheet = GameEngine.resolve(mercy, catalog)
        assertTrue(mercySheet.skills.find { it.key == "insight" }!!.isProficient)
        assertTrue(mercySheet.skills.find { it.key == "medicine" }!!.isProficient)
        assertTrue(mercySheet.proficiencies.tools.any { it.name == "Herbalism Kit" })

        val assassin = Character(
            id = 64, name = "Ezio", raceId = "human", level = 3, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 64, classId = "rogue", subclassId = "rogue-assassin", level = 3, hitDie = 8))
        )
        val assassinSheet = GameEngine.resolve(assassin, catalog)
        assertTrue(assassinSheet.proficiencies.tools.any { it.name == "Disguise Kit" })
        assertTrue(assassinSheet.proficiencies.tools.any { it.name == "Poisoner's Kit" })

        // Champion Fighter Lv 3 Remarkable Athlete: Athletics Adv, Initiative Adv, Crit movement trigger
        val champ = Character(
            id = 65, name = "SirCrit", raceId = "human", level = 3, str = 16, hpCurrent = 30, hpMax = 30,
            classes = arrayOf(CharacterClass(characterId = 65, classId = "fighter", subclassId = "fighter-champion", level = 3, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 65, itemId = "longsword", quantity = 1, equipped = true, item = longsword))
        )
        val champSheet = GameEngine.resolve(champ, catalog)
        assertEquals("ADVANTAGE", champSheet.skills.find { it.key == "athletics" }!!.advantageState)
        val champInit = RollResolver.executeRoll(champSheet, RollRequest(rollType = "initiative", targetId = "initiative", diceMode = "SIMULATED"))
        assertEquals("ADVANTAGE", champInit.advantageMode)
        val champCrit = RollResolver.executeRoll(champSheet, RollRequest(rollType = "weapon_attack", targetId = "longsword", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(19), physicalDamageRolls = arrayOf(5, 6)))
        assertTrue(champCrit.isCriticalHit)
        assertTrue(champCrit.triggeredEffects.any { it.contains("Remarkable Athlete") })
    }

    @Test
    fun testBatch3SpeciesLineagesDragonbornGoliathAasimar() {
        val faerieFire = Spell(id = "faerie-fire", name = "Faerie Fire", level = 1, school = "Evocation", castingTime = "1 Action", range = "60 ft.")
        val darkness = Spell(id = "darkness", name = "Darkness", level = 2, school = "Evocation", castingTime = "1 Action", range = "60 ft.")
        val drowTrait = RuleTrait(id = "drow-lineage", name = "Drow Lineage", race = "elf-drow", description = "", grantedSpells = mapOf("3" to arrayOf("faerie-fire"), "5" to arrayOf("darkness")))
        val catalog = RulesCatalog(
            classes = arrayOf(RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))),
            traits = arrayOf(drowTrait),
            spells = arrayOf(faerieFire, darkness)
        )

        // 1. Drow Lv 5 gets 1/LR Free Cast slots for Faerie Fire & Darkness
        val drow = Character(
            id = 70, name = "Drizzt", raceId = "elf-drow", level = 5, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 70, classId = "fighter", level = 5, hitDie = 10))
        )
        val drowSheet = GameEngine.resolve(drow, catalog)
        assertTrue(drowSheet.spellGrantSlots.any { it.selectedSpellId == "faerie-fire" && it.grantsFreeCastPerLongRest })
        assertTrue(drowSheet.spellGrantSlots.any { it.selectedSpellId == "darkness" && it.grantsFreeCastPerLongRest })

        // 2. Dragonborn Lv 5 with chosen Cold ancestry gets Cold Resistance + 2d10 Breath Weapon DEX save action
        val db = Character(
            id = 71, name = "Tiberius", raceId = "dragonborn", level = 5, con = 16, hpCurrent = 45, hpMax = 45, // CON +3, PB +3 -> DC 14
            classes = arrayOf(CharacterClass(characterId = 71, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:dragonborn:ancestry" to "dragon-ancestry-cold"))
        )
        val dbSheet = GameEngine.resolve(db, catalog)
        val breathAct = dbSheet.actions.find { it.id == "species-breath-weapon" }
        assertNotNull(breathAct)
        assertEquals("2d10", breathAct!!.baseDamageDice)
        assertEquals("cold", breathAct.damageType)
        assertEquals(14, breathAct.saveDC)
        val dbColdHit = GameEngine.dispatch(db, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 12, damageType = "cold"))
        assertEquals(39, dbColdHit.character.hpCurrent) // 12 halved to 6
        val breathRoll = RollResolver.executeRoll(dbSheet, RollRequest(rollType = "feature", targetId = "species-breath-weapon", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(7, 8)))
        assertEquals(15, breathRoll.totalDamage)
        assertTrue(breathRoll.consumedResourceIds.contains("breath-weapon"))

        // 3. Goliath Fire's Burn rider & Aasimar Healing Hands + Celestial Revelation
        val goliath = Character(
            id = 72, name = "Kratos", raceId = "goliath", level = 5, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 72, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:goliath:giant-ancestry" to "giant-fire"))
        )
        assertTrue(GameEngine.resolve(goliath, catalog).availableRiders.any { it.id == "rider-giant-fire" && it.dice == "1d10" })

        val aasCatalog = catalog.copy(
            resources = catalog.resources + RuleResource(
                id = "celestial-revelation",
                name = "Celestial Revelation",
                sourceType = "species",
                sourceId = "aasimar",
                rechargeOn = "long",
                maxFormula = "1"
            )
        )
        val aasimar = Character(
            id = 73, name = "Yasha", raceId = "aasimar", level = 5, hpCurrent = 45, hpMax = 45, // PB 3
            classes = arrayOf(CharacterClass(characterId = 73, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:aasimar:revelation" to "aasimar-shroud"))
        )
        val aasSheet = GameEngine.resolve(aasimar, aasCatalog)
        val hhAct = aasSheet.actions.find { it.id == "species-healing-hands" }
        assertNotNull(hhAct)
        assertEquals("3d4", hhAct!!.healingDice)
        // Connected Resource Rule: Celestial Revelation rider is NOT available until USE_RESOURCE("celestial-revelation") is spent!
        assertFalse(aasSheet.availableRiders.any { it.id == "rider-celestial-revelation" })
        val aasActivated = GameEngine.dispatch(aasimar, aasCatalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "celestial-revelation"))
        assertTrue(aasActivated.sheet.availableRiders.any { it.id == "rider-celestial-revelation" && it.damageType == "necrotic" })
        val aasDeactivated = GameEngine.dispatch(aasActivated.character, aasCatalog, GameCommandPayload(type = "DEACTIVATE_EFFECT", targetId = "celestial-revelation"))
        assertFalse(aasDeactivated.sheet.availableRiders.any { it.id == "rider-celestial-revelation" })
        val hhRoll = RollResolver.executeRoll(aasSheet, RollRequest(rollType = "feature", targetId = "species-healing-hands", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(3, 4, 2)))
        assertEquals(9, hhRoll.totalHealing)
        assertTrue(hhRoll.consumedResourceIds.contains("healing-hands"))
    }

    @Test
    fun testBatch4SituationalFeats() {
        val handCrossbow = Item(
            id = "hand-crossbow", name = "Hand Crossbow", type = "Martial Ranged Weapon", category = "weapon",
            damageDice = "1d6", damageType = "piercing", range = "30/120",
            properties = arrayOf("ammunition", "light", "loading"), tags = arrayOf("weapon:martial", "weapon:ranged")
        )
        val catalog = RulesCatalog(
            classes = arrayOf(RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"), weaponProficiencies = arrayOf("Simple", "Martial"))),
            items = arrayOf(handCrossbow)
        )
        val hero = Character(
            id = 80, name = "Percy", raceId = "human", level = 5, dex = 18, hpCurrent = 45, hpMax = 45, // DEX +4, PB +3
            classes = arrayOf(CharacterClass(characterId = 80, classId = "fighter", level = 5, hitDie = 10)),
            feats = arrayOf(
                CharacterFeat(id = "crossbow-expert", name = "Crossbow Expert", description = ""),
                CharacterFeat(id = "shield-master", name = "Shield Master", description = ""),
                CharacterFeat(id = "defensive-duelist", name = "Defensive Duelist", description = "")
            ),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 80, itemId = "hand-crossbow", quantity = 2, equipped = true, item = handCrossbow)
            )
        )
        val sheet = GameEngine.resolve(hero, catalog)
        val cbeOffhand = sheet.actions.find { it.id == "hand-crossbow:cbe-offhand" }
        assertNotNull(cbeOffhand)
        assertEquals("1 Bonus Action", cbeOffhand!!.castingTime)
        assertEquals(7, cbeOffhand.toHitBonus) // DEX +4 + PB +3
        assertEquals(4, cbeOffhand.damageBonus) // full DEX +4 on off-hand per 2024 Crossbow Expert!
        assertEquals(1, sheet.actions.count { it.id.startsWith("hand-crossbow:") && it.castingTime == "1 Bonus Action" })
        assertTrue(sheet.activeTriggerMatrix.any { it.id == "feat-shield-master" })
        assertTrue(sheet.activeTriggerMatrix.any { it.id == "feat-defensive-duelist" })
    }

    @Test
    fun test2024WildShapeCrGatingOverridesAndRevert() {
        val wildShapeRes = RuleResource(
            id = "wild-shape",
            name = "Wild Shape",
            maxFormula = "2",
            rechargeOn = "short",
            classId = "druid",
            unlockLevel = 2
        )
        val druidClass = RuleClass(
            id = "druid",
            name = "Druid",
            hitDie = 8,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "WIS",
            spellcastingType = "full",
            spellPrepMode = "prepared_class_list"
        )
        val moonSub = Subclass(id = "druid-moon", classId = "druid", name = "Circle of the Moon", description = "Moon Druid")
        val catalog = RulesCatalog(
            classes = arrayOf(druidClass),
            subclasses = arrayOf(moonSub),
            resources = arrayOf(wildShapeRes)
        )

        // 1. Standard Druid Lv 2: CR <= 1/4 only (Wolf yes, Brown Bear CR 1 no, Giant Eagle Fly no)
        val stdDruid = Character(
            id = 90, name = "Oakhart", raceId = "human", level = 2,
            str = 10, dex = 12, con = 12, int = 12, wis = 16, cha = 10, hpCurrent = 15, hpMax = 15,
            classes = arrayOf(CharacterClass(characterId = 90, classId = "druid", level = 2, hitDie = 8))
        )
        val stdSheet = GameEngine.resolve(stdDruid, catalog)
        assertTrue(stdSheet.availableCompanions.any { it.id == "ws-wolf" })
        assertFalse(stdSheet.availableCompanions.any { it.id == "ws-brown-bear" })
        assertFalse(stdSheet.availableCompanions.any { it.id == "ws-giant-eagle" })

        // 2. Circle of the Moon Druid Lv 6: CR <= 2 (Brown Bear & Polar Bear yes; Giant Scorpion CR 3 & Giant Eagle Lv 8 Fly no)
        val moonDruid = Character(
            id = 91, name = "Sylvara", raceId = "human", level = 6,
            str = 8, dex = 14, con = 12, int = 12, wis = 18, cha = 10, hpCurrent = 38, hpMax = 38, // WIS +4, CON +1
            classes = arrayOf(CharacterClass(characterId = 91, classId = "druid", subclassId = "druid-moon", level = 6, hitDie = 8))
        )
        val baseSheet = GameEngine.resolve(moonDruid, catalog)
        assertTrue(baseSheet.availableCompanions.any { it.id == "ws-brown-bear" })
        assertTrue(baseSheet.availableCompanions.any { it.id == "ws-polar-bear" })
        assertFalse(baseSheet.availableCompanions.any { it.id == "ws-giant-scorpion" })
        assertFalse(baseSheet.availableCompanions.any { it.id == "ws-giant-eagle" })
        val humanoidMaxHp = baseSheet.character.hpMax

        // Activate Brown Bear (spends 1 Wild Shape charge, grants 3*6 = 18 Temp HP, overrides STR/DEX/CON, AC = max(11, 13+4)=17, Speed 40, Size Large, Moon Lv6 CON Save +WIS)
        val wsResult = GameEngine.dispatch(
            moonDruid,
            catalog,
            GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "ws-brown-bear", boolValue = true)
        )
        val wsSheet = wsResult.sheet
        assertEquals("ws-brown-bear", wsSheet.activeCompanion?.id)
        assertEquals(18, wsSheet.character.tempHp)
        assertEquals(humanoidMaxHp, wsSheet.character.hpMax) // Retains humanoid HP per 2024 PHB!
        assertEquals(17, wsSheet.abilityScores.first { it.ability == "str" }.effectiveValue)
        assertEquals(12, wsSheet.abilityScores.first { it.ability == "dex" }.effectiveValue)
        assertEquals(15, wsSheet.abilityScores.first { it.ability == "con" }.effectiveValue)
        assertEquals(18, wsSheet.abilityScores.first { it.ability == "wis" }.effectiveValue) // Retained WIS
        assertEquals(17, wsSheet.combatStats.armorClass) // Moon Druid 13 + WIS (+4)
        assertEquals(40, wsSheet.combatStats.speed)
        assertEquals("Large", wsSheet.activeCompanion?.sizeCategory)
        assertEquals("Medium", wsSheet.character.size) // Permanent humanoid size preserved!
        // CON save = beast CON (+2) + Moon Lv6 Improved Circle Forms (+4 WIS) = +6
        assertEquals(6, wsSheet.savingThrows.first { it.ability == "con" }.total)
        // Spent 1 Wild Shape resource
        assertEquals(1, wsSheet.trackedResources.first { it.resource.id == "wild-shape" }.used)

        // Secondary attack (Claws) roll resolves cleanly
        val clawsRoll = RollResolver.executeRoll(
            wsSheet,
            RollRequest(rollType = "companion_attack", targetId = "ws-brown-bear:secondary", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(4))
        )
        assertTrue(clawsRoll.title.contains("Claws"))
        assertEquals(7, clawsRoll.totalDamage) // 4 + 3 STR

        // Revert to Humanoid Form restores STR=8, Size=Medium, Speed=30
        val reverted = GameEngine.dispatch(
            wsResult.character,
            catalog,
            GameCommandPayload(type = "SET_COMPANION_FORM", targetId = null)
        ).sheet
        assertNull(reverted.activeCompanion)
        assertEquals(8, reverted.abilityScores.first { it.ability == "str" }.effectiveValue)
        assertEquals("Medium", reverted.character.size)
        assertEquals(30, reverted.combatStats.speed)
    }

    @Test
    fun test2024FindSteedPactOfTheChainAndBeastMasterCompanions() {
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val rangerClass = RuleClass(id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"), spellcastingAbility = "WIS", spellcastingType = "half")
        val beastSub = Subclass(id = "ranger-beast-master", classId = "ranger", name = "Beast Master", description = "Primal Companion")
        val catalog = RulesCatalog(classes = arrayOf(paladinClass, warlockClass, rangerClass), subclasses = arrayOf(beastSub))

        // 1. Paladin Lv 5 Find Steed: Celestial Lv 4 slot -> AC 14, HP 45, Fly 60 ft., radiant
        val paladin = Character(
            id = 92, name = "Aurelia", raceId = "human", level = 5, cha = 16, hpCurrent = 42, hpMax = 42,
            classes = arrayOf(CharacterClass(characterId = 92, classId = "paladin", level = 5, hitDie = 10))
        )
        val steedRes = GameEngine.dispatch(
            paladin,
            catalog,
            GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "steed-otherworldly", textValue = "celestial", intValue = 4)
        )
        val steed = steedRes.sheet.activeCompanion
        assertNotNull(steed)
        assertEquals(14, steed!!.armorClass)
        assertEquals(45, steed.maxHp)
        assertEquals("radiant", steed.damageType)
        assertTrue(steed.speed.contains("Fly 60 ft."))
        assertEquals("Large", steed.sizeCategory)

        // 2. Warlock with Pact of the Chain unlocks all 8 official 2024 special forms
        val warlock = Character(
            id = 93, name = "Morgath", raceId = "human", level = 2, cha = 16, hpCurrent = 16, hpMax = 16,
            classes = arrayOf(CharacterClass(characterId = 93, classId = "warlock", level = 2, hitDie = 8)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("warlock:invocation:1" to "inv-pact-of-the-chain"))
        )
        val warlockSheet = GameEngine.resolve(warlock, catalog)
        val chainIds = warlockSheet.availableCompanions.filter { it.category == "Pact of the Chain" }.map { it.id }.toSet()
        assertEquals(
            setOf("fam-imp", "fam-sphinx-of-wonder", "fam-pseudodragon", "fam-quasit", "fam-sprite", "fam-skeleton", "fam-slaad-tadpole", "fam-venomous-snake"),
            chainIds
        )

        // 3. Beast Master Ranger Lv 5: Primal Companion custom naming + Primal Bond (+3 PB) on companion save roll
        val ranger = Character(
            id = 94, name = "Kaelen", raceId = "human", level = 5, wis = 16, hpCurrent = 40, hpMax = 40, // WIS +3, PB +3
            classes = arrayOf(CharacterClass(characterId = 94, classId = "ranger", subclassId = "ranger-beast-master", level = 5, hitDie = 10))
        )
        val beastSummoned = GameEngine.dispatch(
            ranger,
            catalog,
            GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "bm-beast-land")
        )
        val beastNamed = GameEngine.dispatch(
            beastSummoned.character,
            catalog,
            GameCommandPayload(type = "RENAME_COMPANION", textValue = "Fenrir")
        )
        val beast = beastNamed.sheet.activeCompanion
        assertNotNull(beast)
        assertEquals("Fenrir", beast!!.customName)
        assertEquals(30, beast.maxHp) // 5 + 5*5
        assertEquals(16, beast.armorClass) // 13 + 3 WIS
        val saveRoll = RollResolver.executeRoll(
            beastNamed.sheet,
            RollRequest(rollType = "companion_save", targetId = "bm-beast-land:dex", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(12))
        )
        // Beast of the Land DEX 14 (+2) + Primal Bond PB (+3) = +5 -> 12 + 5 = 17
        assertEquals(17, saveRoll.totalD20Result)
        assertTrue(saveRoll.title.contains("Fenrir"))

        // 4. Mage Hand + Arcane Trickster Legerdemain + Telekinetic Feat -> Invisible 60 ft. spectral hand (0 HP invulnerable)
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
        val tricksterSub = Subclass(id = "rogue-arcane-trickster", classId = "rogue", name = "Arcane Trickster", description = "Mage Hand Legerdemain")
        val mageHandSpell = Spell(id = "mage-hand", name = "Mage Hand", level = 0, school = "Conjuration", range = "30 ft.")
        val mhCatalog = RulesCatalog(classes = arrayOf(rogueClass), subclasses = arrayOf(tricksterSub), spells = arrayOf(mageHandSpell))
        val trickster = Character(
            id = 95, name = "Nyx", raceId = "human", level = 4, dex = 18, int = 16, hpCurrent = 28, hpMax = 28,
            classes = arrayOf(CharacterClass(characterId = 95, classId = "rogue", subclassId = "rogue-arcane-trickster", level = 4, hitDie = 8)),
            feats = arrayOf(CharacterFeat(id = "telekinetic", name = "Telekinetic", description = ""))
        )
        val tricksterSheet = GameEngine.resolve(trickster, mhCatalog)
        val mh = tricksterSheet.availableCompanions.find { it.id == "conjured-mage-hand" }
        assertNotNull(mh)
        assertEquals(0, mh!!.maxHp)
        assertEquals("Tiny", mh.sizeCategory)
        assertEquals(2.5, mh.sizeFt)
        assertTrue(mh.name.contains("Legerdemain"))
        assertTrue(mh.name.contains("60ft"))
        assertTrue(mh.traits.any { it.contains("Invisible") })
        assertTrue(mh.traits.any { it.contains("Bonus Action Control") })

        // 5. Starry Form (Circle of the Stars Lv 10), Trickery Cleric Invoke Duplicity, Spiritual Weapon, Bigby's Hand, Animate Dead & Summon Dragon
        val starsDruidClass = RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "WIS", spellcastingType = "full")
        val starsSub = Subclass(id = "druid-stars", classId = "druid", name = "Circle of the Stars", description = "Starry Form")
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full")
        val trickerySub = Subclass(id = "cleric-trickery", classId = "cleric", name = "Trickery Domain", description = "Invoke Duplicity")
        val wizClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full")
        val wsRes = RuleResource(id = "wild-shape", name = "Wild Shape", maxFormula = "3", rechargeOn = "short", classId = "druid", unlockLevel = 2)
        val swSpell = Spell(id = "spiritual-weapon", name = "Spiritual Weapon", level = 2, school = "Evocation")
        val bigbySpell = Spell(id = "bigbys-hand", name = "Bigby's Hand", level = 5, school = "Evocation")
        val animDeadSpell = Spell(id = "animate-dead", name = "Animate Dead", level = 3, school = "Necromancy")
        val dragonSpell = Spell(id = "summon-dragon", name = "Summon Dragon", level = 5, school = "Conjuration")
        val summonCatalog = RulesCatalog(
            classes = arrayOf(starsDruidClass, clericClass, wizClass),
            subclasses = arrayOf(starsSub, trickerySub),
            resources = arrayOf(wsRes),
            spells = arrayOf(swSpell, bigbySpell, animDeadSpell, dragonSpell)
        )

        val starsDruid = Character(
            id = 96, name = "Astra", raceId = "human", level = 10, str = 10, wis = 18, hpCurrent = 65, hpMax = 65,
            classes = arrayOf(CharacterClass(characterId = 96, classId = "druid", subclassId = "druid-stars", level = 10, hitDie = 8))
        )
        val starryRes = GameEngine.dispatch(starsDruid, summonCatalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "starry-archer", boolValue = true))
        assertEquals("2d8", starryRes.sheet.activeCompanion?.damageDice) // Lv 10 Twinkling Constellations upgrade
        assertEquals(4, starryRes.sheet.activeCompanion?.damageBonus) // +WIS (+4)
        assertEquals(10, starryRes.sheet.abilityScores.first { it.ability == "str" }.effectiveValue) // Starry Form does NOT replace STR
        assertEquals(1, starryRes.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used) // Spent 1 Wild Shape charge

        val trickeryCleric = Character(
            id = 97, name = "Vesper", raceId = "human", level = 5, wis = 16, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 97, classId = "cleric", subclassId = "cleric-trickery", level = 5, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 97, spellId = "spiritual-weapon", prepared = true))
        )
        val swUpcast = GameEngine.dispatch(trickeryCleric, summonCatalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "conjured-spiritual-weapon", intValue = 4))
        assertTrue(swUpcast.sheet.availableCompanions.any { it.id == "cleric-duplicity" })
        assertEquals("3d8", swUpcast.sheet.activeCompanion?.damageDice) // 2024 PHB: 1d8 + (4-2)d8 = 3d8
        assertEquals(3, swUpcast.sheet.activeCompanion?.damageBonus)

        val archmage = Character(
            id = 98, name = "Morden", raceId = "human", level = 11, int = 20, hpCurrent = 72, hpMax = 72,
            classes = arrayOf(CharacterClass(characterId = 98, classId = "wizard", level = 11, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(characterId = 98, spellId = "bigbys-hand", prepared = true),
                CharacterSpell(characterId = 98, spellId = "animate-dead", prepared = true),
                CharacterSpell(characterId = 98, spellId = "summon-dragon", prepared = true)
            )
        )
        val dragonUpcast = GameEngine.dispatch(archmage, summonCatalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "spirit-summon-dragon", intValue = 6))
        val dragon = dragonUpcast.sheet.activeCompanion!!
        assertEquals("Large", dragon.sizeCategory)
        assertEquals(20, dragon.armorClass) // 14 + 6
        assertEquals(60, dragon.maxHp) // 50 + 10*(6-5)
        assertEquals(60, dragon.speedFt)
        assertTrue(dragonUpcast.sheet.availableCompanions.any { it.id == "conjured-bigbys-hand" && it.armorClass == 20 && it.str == 26 && it.maxHp == dragonUpcast.sheet.character.hpMax })
        assertTrue(dragonUpcast.sheet.availableCompanions.any { it.id == "undead-skeleton" })
        assertTrue(dragonUpcast.sheet.availableCompanions.any { it.id == "undead-zombie" })
    }

    @Test
    fun test2024MissedAttacksZeroDamageAndZeroResourceBurn() {
        val greatsword = Item(
            id = "greatsword", name = "Greatsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "2d6", damageType = "slashing", weaponMastery = "Graze",
            properties = arrayOf("heavy", "two-handed"), tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val longsword = Item(
            id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d8", damageType = "slashing",
            properties = arrayOf("versatile"), tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val fireBolt = Spell(
            id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation", classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart("1d10", "fire")))
        )
        val paladinClass = RuleClass(
            id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"),
            weaponProficiencies = arrayOf("Simple", "Martial"), spellcastingAbility = "CHA", spellcastingType = "half"
        )
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val supRes = RuleResource(id = "superiority-dice", name = "Superiority Dice", maxFormula = "4", rechargeOn = "short", classId = "fighter", unlockLevel = 3)
        val catalog = RulesCatalog(
            classes = arrayOf(paladinClass, fighterClass, wizardClass),
            items = arrayOf(greatsword, longsword),
            spells = arrayOf(fireBolt),
            resources = arrayOf(supRes)
        )

        // 1. Paladin + Battle Master misses AC 25 with Divine Smite + Trip Attack selected -> 0 damage, 0 slot/die burned!
        val hero = Character(
            id = 201, name = "Roland", raceId = "human", level = 6, str = 16, cha = 16, hpCurrent = 50, hpMax = 50,
            classes = arrayOf(
                CharacterClass(characterId = 201, classId = "paladin", level = 3, hitDie = 10),
                CharacterClass(characterId = 201, classId = "fighter", subclassId = "fighter-battle-master", level = 3, hitDie = 10)
            ),
            proficiencies = CharacterProficiencies(
                featureChoices = mapOf("subclass:battle-master:maneuver:1" to "man-trip"),
                masteredWeaponIds = arrayOf("greatsword")
            ),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 201, itemId = "longsword", quantity = 1, equipped = true, item = longsword)
            )
        )
        val missRes = GameEngine.dispatch(
            hero,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "longsword",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(5),
                    targetAcOrDc = 25,
                    selectedRiderIds = arrayOf("rider-divine-smite", "man-trip")
                )
            )
        )
        assertEquals(false, missRes.lastRollOutcome?.isSuccess)
        assertEquals(0, missRes.lastRollOutcome?.totalDamage)
        assertNull(missRes.lastRollOutcome?.consumedSlotLevel)
        assertTrue(missRes.lastRollOutcome?.consumedResourceIds?.isEmpty() == true)
        assertEquals(0, missRes.character.usedSpellSlots?.slots?.get("1") ?: 0)
        assertEquals(0, missRes.character.resources?.find { it.resourceId == "superiority-dice" }?.usedUses ?: 0)

        // 2. Graze miss with Divine Smite toggled -> deals only STR mod (+3), burns 0 slots!
        val grazeHero = hero.copy(
            inventory = arrayOf(CharacterInventoryItem(id = 2, characterId = 201, itemId = "greatsword", quantity = 1, equipped = true, item = greatsword))
        )
        val grazeMiss = GameEngine.dispatch(
            grazeHero,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "greatsword",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(4),
                    targetAcOrDc = 25,
                    selectedRiderIds = arrayOf("rider-divine-smite")
                )
            )
        )
        assertEquals(3, grazeMiss.lastRollOutcome?.totalDamage)
        assertNull(grazeMiss.lastRollOutcome?.consumedSlotLevel)

        // 3. Spell attack miss deals 0 damage; Evoker Lv 3 Potent Cantrip deals half on miss!
        val stdWiz = Character(
            id = 202, name = "Ael", raceId = "human", level = 3, int = 16, hpCurrent = 20, hpMax = 20,
            classes = arrayOf(CharacterClass(characterId = 202, classId = "wizard", level = 3, hitDie = 6)),
            spells = arrayOf(CharacterSpell(characterId = 202, spellId = "fire-bolt", prepared = true, spell = fireBolt))
        )
        val wizMiss = RollResolver.executeRoll(
            GameEngine.resolve(stdWiz, catalog),
            RollRequest(rollType = "spell", targetId = "fire-bolt", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2), physicalDamageRolls = arrayOf(8), targetAcOrDc = 20)
        )
        assertEquals(false, wizMiss.isSuccess)
        assertEquals(0, wizMiss.totalDamage)

        val evoker = stdWiz.copy(
            classes = arrayOf(CharacterClass(characterId = 202, classId = "wizard", subclassId = "wizard-evoker", level = 3, hitDie = 6))
        )
        val evokerMiss = RollResolver.executeRoll(
            GameEngine.resolve(evoker, catalog),
            RollRequest(rollType = "spell", targetId = "fire-bolt", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2), physicalDamageRolls = arrayOf(8), targetAcOrDc = 20)
        )
        assertEquals(false, evokerMiss.isSuccess)
        assertEquals(4, evokerMiss.totalDamage)
    }

    @Test
    fun test2024ItemGrantedSpellNoSlotBurnAndChargeCost() {
        val fireball = Spell(
            id = "fireball", name = "Fireball", level = 3, school = "Evocation", classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", saveHalfDamage = true, damage = arrayOf(SpellDamagePart("8d6", "fire")))
        )
        val wandFireballs = Item(
            id = "wand-fireballs", name = "Wand of Fireballs", type = "Wand", category = "magic_item",
            isMagical = true, requiresAttunement = true, usesMax = 7,
            mechanics = ItemMechanics(
                grantedSpells = arrayOf(ItemGrantedSpell(spellId = "fireball", spellName = "Fireball", chargeCost = 1, castAtLevel = 3))
            )
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val catalog = RulesCatalog(classes = arrayOf(wizardClass), spells = arrayOf(fireball), items = arrayOf(wandFireballs))
        val mage = Character(
            id = 203, name = "Alaric", raceId = "human", level = 5, int = 18, hpCurrent = 30, hpMax = 30,
            classes = arrayOf(CharacterClass(characterId = 203, classId = "wizard", level = 5, hitDie = 6)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 203, itemId = "wand-fireballs", quantity = 1, equipped = true, isIdentified = true, isAttuned = true, currentUses = 7, item = wandFireballs)
            )
        )
        val res = GameEngine.dispatch(
            mage,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "item-spell-wand-fireballs-fireball",
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(4, 4, 4, 4, 4, 4, 4, 4)
                )
            )
        )
        assertEquals(32, res.lastRollOutcome?.totalDamage)
        assertEquals(15, res.lastRollOutcome?.saveDC) // 8 + PB 3 + INT 4
        assertNull(res.lastRollOutcome?.consumedSlotLevel)
        assertEquals(0, res.character.usedSpellSlots?.slots?.get("3") ?: 0)
        assertEquals(6, res.character.inventory?.find { it.id == 1 }?.currentUses)
    }

    @Test
    fun test2024ArmorClassHardening() {
        val shieldPlus1 = Item(
            id = "shield-plus-1", name = "Shield, +1", type = "Shield", category = "armor",
            armorClass = 2, tags = arrayOf("armor:shield"),
            modifiers = arrayOf(Modifier(type = "bonus", target = "ac", value = 1))
        )
        val chainMail = Item(
            id = "chain-mail", name = "Chain Mail", type = "Heavy Armor", category = "armor",
            armorClass = 16, strengthRequirement = 13, tags = arrayOf("armor:heavy")
        )
        val plateArmor = Item(
            id = "plate", name = "Plate Armor", type = "Heavy Armor", category = "armor",
            armorClass = 18, strengthRequirement = 15, tags = arrayOf("armor:heavy")
        )
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"),
            armorProficiencies = arrayOf("Light", "Medium", "Heavy", "Shields")
        )
        val monkClass = RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"))
        val defenseFeat = RuleFeat(
            id = "fighting-style-defense", name = "Defense", description = "+1 AC in armor",
            modifiers = arrayOf(Modifier(type = "bonus", target = "ac", value = 1, condition = "wearing_armor"))
        )
        val catalog = RulesCatalog(
            classes = arrayOf(fighterClass, monkClass),
            items = arrayOf(shieldPlus1, chainMail, plateArmor),
            feats = arrayOf(defenseFeat)
        )

        // 1. Mage Armor gives exact 13 + DEX (NOT 16 + DEX) and does NOT stack with Monk Unarmored Defense!
        val monkWithMageArmor = Character(
            id = 204, name = "Kensai", raceId = "human", level = 5, dex = 16, wis = 18, hpCurrent = 35, hpMax = 35, // DEX +3, WIS +4 -> UD = 17, Mage Armor = 16
            classes = arrayOf(CharacterClass(characterId = 204, classId = "monk", level = 5, hitDie = 8)),
            activeModifiers = arrayOf(
                ActiveModifier(sourceId = "mage-armor", sourceName = "Mage Armor", modifier = Modifier(type = "bonus", target = "ac", value = 3, condition = "unarmored"), expiresOn = "long_rest")
            )
        )
        val monkSheet = GameEngine.resolve(monkWithMageArmor, catalog)
        assertEquals(17, monkSheet.combatStats.armorClass) // 10 + 3 DEX + 4 WIS (Mage Armor does NOT add +3 on top!)

        val wizWithMageArmor = Character(
            id = 205, name = "Elara", raceId = "human", level = 3, dex = 14, hpCurrent = 18, hpMax = 18, // DEX +2 -> 13 + 2 = 15
            classes = arrayOf(CharacterClass(characterId = 205, classId = "fighter", level = 1, hitDie = 10)),
            activeModifiers = arrayOf(
                ActiveModifier(sourceId = "mage-armor", sourceName = "Mage Armor", modifier = Modifier(type = "bonus", target = "ac", value = 3, condition = "unarmored"), expiresOn = "long_rest")
            )
        )
        assertEquals(15, GameEngine.resolve(wizWithMageArmor, catalog).combatStats.armorClass)

        // 2. Shield +1 (+3 total, NOT +4) + Defense Fighting Style & Feat deduplicated (+1, NOT +2) + Chain Mail (16) = 20!
        val tank = Character(
            id = 206, name = "Braum", raceId = "human", level = 5, str = 16, dex = 10, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 206, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("fighter:fighting-style:1" to "fs-defense")),
            feats = arrayOf(CharacterFeat(id = "fighting-style-defense", name = "Defense", description = "", modifiers = defenseFeat.modifiers)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 206, itemId = "chain-mail", quantity = 1, equipped = true, item = chainMail),
                CharacterInventoryItem(id = 2, characterId = 206, itemId = "shield-plus-1", quantity = 1, equipped = true, item = shieldPlus1)
            )
        )
        assertEquals(20, GameEngine.resolve(tank, catalog).combatStats.armorClass) // 16 + 2 + 1 + 1 = 20

        // 3. Barkskin AC 17 floor: boosts AC 12 to 17, but does NOT downgrade Plate (18) to 17!
        val barkLow = Character(
            id = 207, name = "Twig", raceId = "human", level = 3, dex = 14, hpCurrent = 20, hpMax = 20,
            classes = arrayOf(CharacterClass(characterId = 207, classId = "fighter", level = 3, hitDie = 10)),
            activeModifiers = arrayOf(ActiveModifier(sourceId = "barkskin", sourceName = "Barkskin", modifier = Modifier(type = "set", target = "ac", value = 17), expiresOn = "long_rest"))
        )
        assertEquals(17, GameEngine.resolve(barkLow, catalog).combatStats.armorClass)

        val barkHigh = barkLow.copy(
            str = 16,
            proficiencies = CharacterProficiencies(featureChoices = mapOf("fighter:fighting-style:1" to "fs-dueling")),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 207, itemId = "plate", quantity = 1, equipped = true, item = plateArmor))
        )
        assertEquals(18, GameEngine.resolve(barkHigh, catalog).combatStats.armorClass)
    }

    @Test
    fun test2024HpZeroUnconsciousConcentrationMassiveDamageAndRests() {
        val bless = Spell(id = "bless", name = "Bless", level = 1, school = "Enchantment", isConcentration = true)
        val aid = Spell(
            id = "aid", name = "Aid", level = 2, school = "Abjuration",
            mechanics = SpellMechanics(
                actionType = "utility",
                appliesModifiers = arrayOf(Modifier(type = "bonus", target = "hp_max", value = 5, duration = "long_rest"))
            )
        )
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full")
        val catalog = RulesCatalog(
            classes = arrayOf(clericClass),
            spells = arrayOf(bless, aid),
            conditions = arrayOf(
                RuleCondition(id = "unconscious", name = "Unconscious", description = "Incapacitated and unaware"),
                RuleCondition(id = "raging", name = "Raging", description = "Barbarian Rage")
            )
        )

        // 1. Concentration Save DC capped at 30 on 100 damage
        val tank = Character(
            id = 208, name = "Aegis", raceId = "human", level = 15, con = 18, hpCurrent = 150, hpMax = 150,
            classes = arrayOf(CharacterClass(characterId = 208, classId = "cleric", level = 15, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 208, spellId = "bless", prepared = true, isConcentrating = true, spell = bless))
        )
        val hugeHit = GameEngine.dispatch(tank, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 100, damageType = "fire"))
        assertEquals(30, hugeHit.concentrationCheckRequiredDc) // Capped at 30 per 2024 PHB!

        // 2. Dropping to 0 HP auto-adds Unconscious, breaks Concentration (no save!) & ends Rage
        val fragile = Character(
            id = 209, name = "Vex", raceId = "human", level = 3, con = 10, hpCurrent = 15, hpMax = 18,
            classes = arrayOf(CharacterClass(characterId = 209, classId = "cleric", level = 3, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 209, spellId = "bless", prepared = true, isConcentrating = true, spell = bless)),
            conditions = arrayOf(CharacterCondition(id = 1, characterId = 209, conditionId = "raging", conditionName = "Raging")),
            activeModifiers = arrayOf(
                ActiveModifier(sourceId = "bless", sourceName = "Bless", modifier = Modifier(type = "bonus", target = "ac", value = 1), expiresOn = "concentration"),
                ActiveModifier(sourceId = "rage", sourceName = "Rage", modifier = Modifier(type = "bonus", target = "str_damage", value = 2), expiresOn = "manual_disable")
            )
        )
        val dropped = GameEngine.dispatch(fragile, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 15, damageType = "force"))
        assertEquals(0, dropped.character.hpCurrent)
        assertNull(dropped.concentrationCheckRequiredDc) // No concentration save at 0 HP!
        assertNull(dropped.sheet.concentrationSpellName)
        assertTrue(dropped.character.conditions?.any { it.conditionId == "unconscious" } == true)
        assertFalse(dropped.character.conditions?.any { it.conditionId == "raging" } == true)
        assertTrue(dropped.character.activeModifiers?.none { it.sourceId == "bless" || it.sourceId == "rage" } == true)

        // 3. Damage at 0 HP adds 1 failure (2 on crit); Long Rest blocked at 0 HP
        val hitAtZero = GameEngine.dispatch(dropped.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 5, damageType = "slashing", boolValue2 = true))
        assertEquals(2, hitAtZero.character.deathSaveFailure)
        val blockedRest = GameEngine.dispatch(hitAtZero.character, catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(0, blockedRest.character.hpCurrent)

        // 4. Healing from 0 HP removes Unconscious and resets death saves
        val healed = GameEngine.dispatch(hitAtZero.character, catalog, GameCommandPayload(type = "HEAL", amount = 6))
        assertEquals(6, healed.character.hpCurrent)
        assertEquals(0, healed.character.deathSaveFailure)
        assertFalse(healed.character.conditions?.any { it.conditionId == "unconscious" } == true)

        // 5. Massive Damage Instant Death overrides Orc Relentless Endurance
        val orc = Character(
            id = 210, name = "Grom", raceId = "orc", level = 2, con = 10, hpCurrent = 10, hpMax = 13,
            classes = arrayOf(CharacterClass(characterId = 210, classId = "cleric", level = 2, hitDie = 8))
        )
        val instantDeath = GameEngine.dispatch(orc, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 30, damageType = "fire"))
        assertEquals(0, instantDeath.character.hpCurrent)
        assertEquals(3, instantDeath.character.deathSaveFailure)

        // 6. SET_TEMP_HP keeps max(existing, new); 0 clears
        val tmp1 = GameEngine.dispatch(healed.character, catalog, GameCommandPayload(type = "SET_TEMP_HP", amount = 12))
        val tmp2 = GameEngine.dispatch(tmp1.character, catalog, GameCommandPayload(type = "SET_TEMP_HP", amount = 5))
        assertEquals(12, tmp2.character.tempHp)
        val tmpClear = GameEngine.dispatch(tmp2.character, catalog, GameCommandPayload(type = "SET_TEMP_HP", amount = 0))
        assertEquals(0, tmpClear.character.tempHp)

        // 7. LONG_REST after Aid resets cleanly to post-rest base hpMax (never exceeding hpMax!)
        val withAid = GameEngine.dispatch(
            healed.character.copy(hpCurrent = 18),
            catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "aid", slotLevel = 2))
        )
        assertEquals(23, withAid.character.hpMax)
        val afterRest = GameEngine.dispatch(withAid.character, catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(18, afterRest.character.hpMax)
        assertEquals(18, afterRest.character.hpCurrent)

        // 8. Exhaustion Level 6 = Death
        val exh6 = GameEngine.dispatch(afterRest.character, catalog, GameCommandPayload(type = "SET_EXHAUSTION", intValue = 6))
        assertEquals(0, exh6.character.hpCurrent)
        assertEquals(3, exh6.character.deathSaveFailure)
    }

    @Test
    fun test2024UpcastingRidersMulticlassThirdCasterAndDeathSaves() {
        val flameStrike = Spell(
            id = "flame-strike", name = "Flame Strike", level = 5, school = "Evocation", classes = arrayOf("cleric"),
            mechanics = SpellMechanics(
                actionType = "save", saveAbility = "DEX", saveHalfDamage = true,
                damage = arrayOf(SpellDamagePart("5d6", "fire"), SpellDamagePart("5d6", "radiant")),
                upcast = SpellUpcastRule(bonusDice = "1d6", perSlotLevel = 1)
            )
        )
        val mageHand = Spell(id = "mage-hand", name = "Mage Hand", level = 0, school = "Conjuration", classes = arrayOf("wizard"))
        val findSteed = Spell(id = "find-steed", name = "Find Steed", level = 2, school = "Conjuration", classes = arrayOf("paladin"))
        val longsword = Item(
            id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d8", versatileDice = "1d10", damageType = "slashing",
            properties = arrayOf("versatile"), tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full", spellPrepMode = "prepared_class_list")
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"), weaponProficiencies = arrayOf("Simple", "Martial"))
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half", spellPrepMode = "prepared_class_list")
        val wizardClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full", spellPrepMode = "spellbook")
        val sorcererClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full", spellPrepMode = "known")
        val fighterClass = RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"), weaponProficiencies = arrayOf("Simple", "Martial"))
        val tricksterSub = Subclass(id = "rogue-trickster", classId = "rogue", name = "Arcane Trickster", description = "Third-caster Rogue")
        val catalog = RulesCatalog(
            classes = arrayOf(clericClass, rogueClass, paladinClass, wizardClass, sorcererClass, fighterClass),
            subclasses = arrayOf(tricksterSub),
            spells = arrayOf(flameStrike, mageHand, findSteed),
            items = arrayOf(longsword)
        )

        // 1. Multi-part Flame Strike upcast from 5 -> 6 adds ONLY +1d6 total (6d6 fire + 5d6 radiant = 11 dice, NOT 12!)
        val cleric = Character(
            id = 211, name = "Sol", raceId = "human", level = 11, wis = 18, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 211, classId = "cleric", level = 11, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 211, spellId = "flame-strike", prepared = true, spell = flameStrike))
        )
        val fsRoll = RollResolver.executeRoll(
            GameEngine.resolve(cleric, catalog),
            RollRequest(
                rollType = "spell",
                targetId = "flame-strike",
                slotLevel = 6,
                diceMode = "PHYSICAL",
                physicalDamageRolls = arrayOf(3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4)
            )
        )
        assertEquals(6, fsRoll.damageParts[0].rolledValues.size)
        assertEquals(5, fsRoll.damageParts[1].rolledValues.size)
        assertEquals(38, fsRoll.totalDamage)

        // 2. Single-class Arcane Trickster ("rogue-trickster") Lv 19 reaches 4th-level slots & auto-grants Mage Hand
        val at19 = Character(
            id = 212, name = "Loki", raceId = "human", level = 19, dex = 20, int = 16, hpCurrent = 110, hpMax = 110,
            classes = arrayOf(CharacterClass(characterId = 212, classId = "rogue", subclassId = "rogue-trickster", level = 19, hitDie = 8))
        )
        val atSheet = GameEngine.resolve(at19, catalog)
        assertEquals(1, atSheet.spellSlots.slots[4]) // ceil(19/3) = 7th caster level -> 4th-level slot!
        assertTrue(atSheet.knownSpells.any { it.spell.id == "mage-hand" && it.alwaysPrepared })
        assertTrue(atSheet.maxCantrips >= 3)

        // 3. Wizard Lv 20 = 25 prepared; Sorcerer Lv 1 = 2 prepared; Paladin Lv 5 auto-grants Find Steed + 1/LR Free Cast
        val wiz20 = Character(id = 213, name = "Merlin", raceId = "human", level = 20, int = 20, hpCurrent = 80, hpMax = 80, classes = arrayOf(CharacterClass(characterId = 213, classId = "wizard", level = 20, hitDie = 6)))
        assertEquals(25, GameEngine.resolve(wiz20, catalog).maxPreparedSpells)
        val sorc1 = Character(id = 214, name = "Pyra", raceId = "human", level = 1, cha = 16, hpCurrent = 8, hpMax = 8, classes = arrayOf(CharacterClass(characterId = 214, classId = "sorcerer", level = 1, hitDie = 6)))
        assertEquals(2, GameEngine.resolve(sorc1, catalog).maxPreparedSpells)
        val pal5 = Character(id = 215, name = "Uther", raceId = "human", level = 5, cha = 16, hpCurrent = 42, hpMax = 42, classes = arrayOf(CharacterClass(characterId = 215, classId = "paladin", level = 5, hitDie = 10)))
        val palSheet = GameEngine.resolve(pal5, catalog)
        assertTrue(palSheet.knownSpells.any { it.spell.id == "find-steed" && it.alwaysPrepared })
        assertTrue(palSheet.spellGrantSlots.any { it.slotId == "class:paladin:steed:find-steed" && it.grantsFreeCastPerLongRest })

        // 4. Multiclass saves come ONLY from starting class (Fighter -> STR/CON, NOT Wizard INT/WIS!)
        val mc = Character(
            id = 216, name = "Eldritch", raceId = "human", level = 4, str = 16, con = 14, int = 16, hpCurrent = 30, hpMax = 30,
            classes = arrayOf(
                CharacterClass(characterId = 216, classId = "fighter", level = 2, hitDie = 10),
                CharacterClass(characterId = 216, classId = "wizard", level = 2, hitDie = 6)
            )
        )
        val mcSheet = GameEngine.resolve(mc, catalog)
        assertTrue(mcSheet.savingThrows.first { it.ability == "str" }.isProficient)
        assertTrue(mcSheet.savingThrows.first { it.ability == "con" }.isProficient)
        assertFalse(mcSheet.savingThrows.first { it.ability == "int" }.isProficient)
        assertFalse(mcSheet.savingThrows.first { it.ability == "wis" }.isProficient)

        // 5. Versatile 2H swing strips Dueling (+2)
        val duelist = Character(
            id = 217, name = "Aragorn", raceId = "human", level = 5, str = 16, hpCurrent = 40, hpMax = 40, // STR +3
            classes = arrayOf(CharacterClass(characterId = 217, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("fighter:fighting-style:1" to "fs-dueling")),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 217, itemId = "longsword", quantity = 1, equipped = true, item = longsword))
        )
        val duelistSheet = GameEngine.resolve(duelist, catalog)
        val oneHand = RollResolver.executeRoll(duelistSheet, RollRequest(rollType = "weapon_attack", targetId = "longsword", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(5)))
        val twoHand = RollResolver.executeRoll(duelistSheet, RollRequest(rollType = "weapon_attack", targetId = "longsword", useVersatileTwoHanded = true, diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(5)))
        assertEquals(10, oneHand.totalDamage) // 5 + 3 STR + 2 Dueling
        assertEquals(8, twoHand.totalDamage)  // 5 + 3 STR (Dueling stripped on 2H swing!)

        // 6. Death Saves: Paladin Lv 6 gets NO self-Aura while unconscious, Exhaustion -2x applies, 2024 Durable grants Advantage
        val dyingPaladin = Character(
            id = 218, name = "Fallen", raceId = "human", level = 6, cha = 18, exhaustion = 1, hpCurrent = 0, hpMax = 50,
            classes = arrayOf(CharacterClass(characterId = 218, classId = "paladin", level = 6, hitDie = 10)),
            feats = arrayOf(CharacterFeat(id = "durable", name = "Durable", description = ""))
        )
        val deathRoll = RollResolver.executeRoll(
            GameEngine.resolve(dyingPaladin, catalog),
            RollRequest(rollType = "death_save", targetId = "death_save", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(8, 11))
        )
        assertEquals("ADVANTAGE", deathRoll.advantageMode)
        assertEquals(11, deathRoll.chosenD20)
        assertEquals(-2, deathRoll.toHitOrCheckModifier) // Exhaustion -2, NO +4 self-Aura!
        assertEquals(9, deathRoll.totalD20Result)
        assertEquals(false, deathRoll.isSuccess)

        // 7. Innate Sorcery adds +1 Sorcerer Save DC (NOT +2 double-count!)
        val sorcActive = sorc1.copy(
            activeModifiers = arrayOf(
                ActiveModifier(sourceId = "innate-sorcery", sourceName = "Innate Sorcery", modifier = Modifier(type = "bonus", target = "spell_save_dc", value = 1), expiresOn = "manual_disable")
            )
        )
        val sorcSheet = GameEngine.resolve(sorcActive, catalog)
        // Base DC = 8 + PB 2 + CHA 3 = 13; +1 Innate Sorcery = 14 (NOT 15!)
        assertEquals(14, sorcSheet.spellcastingStats.first { it.classId == "sorcerer" }.saveDC)

        // 8. ModifierCalculator: Primal Champion max 25 & Belt of Storm Giant Strength set 29 not clamped by ASI max 20!
        val modSources = arrayOf(
            ModifierSource("asi", "ASI", arrayOf(RuleModifier(type = "ability_increase", target = "str", valueStr = "2", max = 20))),
            ModifierSource("primal-champion", "Primal Champion", arrayOf(RuleModifier(type = "ability_increase", target = "str", valueStr = "4", max = 25)))
        )
        assertEquals(24, ModifierCalculator.calculateStatWithModifiers(18, "str", modSources))
        val beltSources = arrayOf(
            ModifierSource("asi", "ASI", arrayOf(RuleModifier(type = "ability_increase", target = "str", valueStr = "2", max = 20))),
            ModifierSource("belt-storm", "Belt of Storm Giant Strength", arrayOf(RuleModifier(type = "set", target = "str", valueStr = "29")))
        )
        assertEquals(29, ModifierCalculator.calculateStatWithModifiers(18, "str", beltSources))
    }

    @Test
    fun testRecurringConcentrationFollowUpActions() {
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val druidClass = RuleClass(
            id = "druid", name = "Druid", hitDie = 8,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "WIS", spellcastingType = "full"
        )
        val witchBolt = Spell(
            id = "witch-bolt", name = "Witch Bolt", level = 1, school = "Evocation",
            castingTime = "1 Action", range = "60 feet", isConcentration = true,
            classes = arrayOf("wizard", "warlock", "sorcerer"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "2d12", type = "lightning")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d12")
            )
        )
        val callLightning = Spell(
            id = "call-lightning", name = "Call Lightning", level = 3, school = "Conjuration",
            castingTime = "1 Action", range = "120 feet", isConcentration = true,
            classes = arrayOf("druid"),
            mechanics = SpellMechanics(
                actionType = "save", saveAbility = "DEX", saveHalfDamage = true,
                damage = arrayOf(SpellDamagePart(dice = "3d10", type = "lightning")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d10")
            )
        )
        val vampiricTouch = Spell(
            id = "vampiric-touch", name = "Vampiric Touch", level = 3, school = "Necromancy",
            castingTime = "1 Action", range = "Self", isConcentration = true,
            classes = arrayOf("wizard", "warlock"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "3d6", type = "necrotic")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d6")
            )
        )
        val auraOfVitality = Spell(
            id = "aura-of-vitality", name = "Aura of Vitality", level = 3, school = "Abjuration",
            castingTime = "1 Action", range = "Self", isConcentration = true,
            classes = arrayOf("druid", "cleric", "paladin"),
            mechanics = SpellMechanics(
                actionType = "heal",
                healing = SpellHealingPart(dice = "2d6", addSpellMod = false)
            )
        )
        // Simulate legacy mis-seeded Moonbeam ("attack" instead of CON save) to verify defensive normalization!
        val legacyMoonbeam = Spell(
            id = "moonbeam", name = "Moonbeam", level = 2, school = "Evocation",
            castingTime = "1 Action", range = "120 feet", isConcentration = true,
            classes = arrayOf("druid"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "2d10", type = "radiant")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d10")
            )
        )

        val catalog = RulesCatalog(
            classes = arrayOf(wizardClass, druidClass),
            spells = arrayOf(witchBolt, callLightning, vampiricTouch, auraOfVitality, legacyMoonbeam)
        )

        // 1. 2024 Witch Bolt: Cast at Lv 2 -> initial 3d12 attack, consumes Lv 2 slot, emits 0-slot 1d12 Bonus Action auto-damage
        val wizard = Character(
            id = 301, name = "Gale", raceId = "human", level = 7, int = 18, con = 14, hpCurrent = 20, hpMax = 44,
            classes = arrayOf(CharacterClass(characterId = 301, classId = "wizard", level = 7, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(characterId = 301, spellId = "witch-bolt", prepared = true, spell = witchBolt),
                CharacterSpell(characterId = 301, spellId = "vampiric-touch", prepared = true, spell = vampiricTouch)
            )
        )
        val castWb = GameEngine.dispatch(
            wizard,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "witch-bolt",
                    slotLevel = 2,
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(16),
                    physicalDamageRolls = arrayOf(10, 8, 9) // 3d12 = 27
                )
            )
        )
        assertEquals(27, castWb.lastRollOutcome?.totalDamage)
        assertEquals(2, castWb.lastRollOutcome?.consumedSlotLevel)
        assertEquals(1, castWb.character.usedSpellSlots?.get(2))
        assertEquals(2, castWb.character.proficiencies?.concentrationSlotLevel)
        assertEquals("Witch Bolt", castWb.sheet.concentrationSpellName)

        // Emitted at index 0 as Active Concentration follow-up action
        val wbFollowUp = castWb.sheet.actions.firstOrNull()
        assertNotNull(wbFollowUp)
        assertEquals("concentration:witch-bolt", wbFollowUp!!.id)
        assertEquals("concentration", wbFollowUp.actionCategory)
        assertEquals("1 Bonus Action", wbFollowUp.castingTime)
        assertEquals("1d12", wbFollowUp.baseDamageDice) // 2024 PHB: recurring bolt is ALWAYS 1d12 even when upcast!
        assertNull(wbFollowUp.toHitBonus) // Automatic damage, no attack roll

        // Trigger Turn 2+ Witch Bolt Bonus Action -> deals 1d12 lightning, consumes 0 slots, keeps Concentration!
        val tickWb = GameEngine.dispatch(
            castWb.character,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "concentration",
                    targetId = "concentration:witch-bolt",
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(11)
                )
            )
        )
        assertEquals(11, tickWb.lastRollOutcome?.totalDamage)
        assertNull(tickWb.lastRollOutcome?.consumedSlotLevel)
        assertEquals(1, tickWb.character.usedSpellSlots?.get(2)) // Unchanged!
        assertEquals("Witch Bolt", tickWb.sheet.concentrationSpellName)

        // Drop Concentration -> follow-up card disappears and concentrationSlotLevel resets to null
        val droppedWb = GameEngine.dispatch(tickWb.character, catalog, GameCommandPayload(type = "SET_CONCENTRATION", targetId = null))
        assertNull(droppedWb.sheet.concentrationSpellName)
        assertNull(droppedWb.character.proficiencies?.concentrationSlotLevel)
        assertFalse(droppedWb.sheet.actions.any { it.id == "concentration:witch-bolt" })

        // 2. Vampiric Touch: Turn 1 cast + Turn 2+ Concentration attack both self-heal floor(dmg / 2) HP!
        val castVt = GameEngine.dispatch(
            wizard,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "vampiric-touch",
                    slotLevel = 3,
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(17),
                    physicalDamageRolls = arrayOf(5, 4, 4) // 13 necrotic -> heals 6 HP (20 -> 26)
                )
            )
        )
        assertEquals(13, castVt.lastRollOutcome?.totalDamage)
        assertEquals(6, castVt.lastRollOutcome?.totalHealing)
        assertEquals(26, castVt.character.hpCurrent)

        val tickVt = GameEngine.dispatch(
            castVt.character,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "concentration",
                    targetId = "concentration:vampiric-touch",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15),
                    physicalDamageRolls = arrayOf(6, 5, 5) // 16 necrotic -> heals 8 HP (26 -> 34) with 0 slots!
                )
            )
        )
        assertEquals(16, tickVt.lastRollOutcome?.totalDamage)
        assertEquals(8, tickVt.lastRollOutcome?.totalHealing)
        assertEquals(34, tickVt.character.hpCurrent)
        assertEquals(1, tickVt.character.usedSpellSlots?.get(3)) // Still only 1 Lv3 slot spent!

        // 3. Upcast Call Lightning (Lv 4 -> 4d10 DEX save half), Aura of Vitality (2d6 heal, 0 slots), and legacy Moonbeam normalization
        val druid = Character(
            id = 302, name = "Halsin", raceId = "human", level = 7, wis = 18, con = 14, hpCurrent = 30, hpMax = 52,
            classes = arrayOf(CharacterClass(characterId = 302, classId = "druid", level = 7, hitDie = 8)),
            spells = arrayOf(
                CharacterSpell(characterId = 302, spellId = "call-lightning", prepared = true, spell = callLightning),
                CharacterSpell(characterId = 302, spellId = "aura-of-vitality", prepared = true, spell = auraOfVitality),
                CharacterSpell(characterId = 302, spellId = "moonbeam", prepared = true, spell = legacyMoonbeam)
            )
        )
        // Verify defensive normalization on legacy Moonbeam immediately!
        val druidSheet = GameEngine.resolve(druid, catalog)
        val moonbeamAct = druidSheet.actions.find { it.id == "moonbeam" }
        assertNotNull(moonbeamAct)
        assertNull(moonbeamAct!!.toHitBonus)
        assertEquals("CON", moonbeamAct.saveAbility)
        assertTrue(moonbeamAct.saveHalfDamage)

        // Upcast Call Lightning at Lv 4 -> follow-up action scales to 4d10!
        val castCl = GameEngine.dispatch(
            druid,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "call-lightning",
                    slotLevel = 4,
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(8, 7, 6, 5)
                )
            )
        )
        val clFollowUp = castCl.sheet.actions.find { it.id == "concentration:call-lightning" }
        assertNotNull(clFollowUp)
        assertEquals("4d10", clFollowUp!!.baseDamageDice)
        assertEquals("DEX", clFollowUp.saveAbility)
        assertTrue(clFollowUp.saveHalfDamage)

        val tickCl = GameEngine.dispatch(
            castCl.character,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "concentration",
                    targetId = "concentration:call-lightning",
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(9, 8, 7, 6) // 30 lightning
                )
            )
        )
        assertEquals(30, tickCl.lastRollOutcome?.totalDamage)
        assertEquals("DEX", tickCl.lastRollOutcome?.saveAbility)
        assertNull(tickCl.lastRollOutcome?.consumedSlotLevel)

        // Aura of Vitality follow-up heals 2d6 with 0 slots consumed
        val castAov = GameEngine.dispatch(
            druid,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "aura-of-vitality", slotLevel = 3, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4, 5))
            )
        )
        assertEquals(39, castAov.character.hpCurrent) // 30 + 9
        val tickAov = GameEngine.dispatch(
            castAov.character,
            catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "concentration", targetId = "concentration:aura-of-vitality", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6))
            )
        )
        assertEquals(11, tickAov.lastRollOutcome?.totalHealing)
        assertEquals(50, tickAov.character.hpCurrent) // 39 + 11
        assertEquals(1, tickAov.character.usedSpellSlots?.get(3)) // Only 1 Lv3 slot spent!
    }

    @Test
    fun testConnectedResourceAndSpellCombatStates() {
        val greataxe = Item(
            id = "greataxe", name = "Greataxe", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d12", damageType = "slashing", properties = arrayOf("heavy", "two-handed"),
            tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val barbClass = RuleClass(
            id = "barbarian", name = "Barbarian", hitDie = 12,
            savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial"),
            combatRiders = arrayOf(
                CombatRider(id = "rider-rage", name = "Rage Damage", formula = "rage_damage", appliesTo = "melee_damage"),
                CombatRider(id = "rider-reckless", name = "Reckless Attack", grantsAdvantage = true, appliesTo = "melee_attack")
            )
        )
        val zealotSub = Subclass(
            id = "barbarian-zealot", classId = "barbarian", name = "Path of the Zealot", description = "Zealot",
            combatRiders = arrayOf(
                CombatRider(id = "rider-divine-fury", name = "Divine Fury", dice = "1d6", formula = "half_class_level", damageType = "radiant", appliesTo = "melee_damage", minLevel = 3)
            )
        )
        val rangerClass = RuleClass(
            id = "ranger", name = "Ranger", hitDie = 10,
            savingThrows = arrayOf("STR", "DEX"),
            weaponProficiencies = arrayOf("Simple", "Martial"),
            spellcastingAbility = "WIS", spellcastingType = "half",
            combatRiders = arrayOf(
                CombatRider(id = "rider-hunters-mark", name = "Hunter's Mark", dice = "1d6", damageType = "force", appliesTo = "weapon_damage")
            )
        )
        val warlockClass = RuleClass(
            id = "warlock", name = "Warlock", hitDie = 8,
            savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "CHA", spellcastingType = "pact"
        )
        val rageRes = RuleResource(
            id = "rage", name = "Rage", classId = "barbarian", rechargeOn = "long", maxFormula = "3",
            onUse = arrayOf(ResourceEffect(type = "bonus", target = "str_damage", formula = "rage_damage", condition = "raging", duration = "manual_disable"))
        )
        val favoredEnemyRes = RuleResource(
            id = "favored-enemy", name = "Favored Enemy (Hunter's Mark)", classId = "ranger", rechargeOn = "long", maxFormula = "2"
        )
        val huntersMarkSpell = Spell(
            id = "hunters-mark", name = "Hunter's Mark", level = 1, school = "Divination",
            isConcentration = true, classes = arrayOf("ranger"),
            mechanics = SpellMechanics(actionType = "buff", rider = CombatRider(id = "spell-hunters-mark", name = "Hunter's Mark (+1d6 Force)", dice = "1d6", damageType = "force", appliesTo = "damage"))
        )
        val hexSpell = Spell(
            id = "hex", name = "Hex", level = 1, school = "Enchantment",
            isConcentration = true, classes = arrayOf("warlock"),
            mechanics = SpellMechanics(actionType = "buff", rider = CombatRider(id = "spell-hex", name = "Hex (+1d6 Necrotic)", dice = "1d6", damageType = "necrotic", appliesTo = "damage"))
        )
        val cmeSpell = Spell(
            id = "conjure-minor-elementals", name = "Conjure Minor Elementals", level = 4, school = "Conjuration",
            isConcentration = true, classes = arrayOf("wizard", "druid"),
            mechanics = SpellMechanics(actionType = "buff", rider = CombatRider(id = "spell-conjure-minor-elementals", name = "Conjure Minor Elementals (+2d8)", dice = "2d8", damageType = "fire", appliesTo = "damage"))
        )
        val bestowCurseSpell = Spell(
            id = "bestow-curse", name = "Bestow Curse", level = 3, school = "Necromancy",
            isConcentration = true, classes = arrayOf("wizard", "cleric"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "WIS", saveHalfDamage = false)
        )

        val catalog = RulesCatalog(
            classes = arrayOf(barbClass, rangerClass, warlockClass),
            subclasses = arrayOf(zealotSub),
            resources = arrayOf(rageRes, favoredEnemyRes),
            conditions = arrayOf(RuleCondition(id = "raging", name = "Raging", description = "Barbarian Rage")),
            items = arrayOf(greataxe),
            spells = arrayOf(huntersMarkSpell, hexSpell, cmeSpell, bestowCurseSpell)
        )

        // 1. Barbarian Lv 9 Zealot: Cannot toggle Raging ON for free; must spend Rage resource; Divine Fury gated on Raging; Brutal Strike strips Reckless Adv!
        val barb = Character(
            id = 310, name = "Karlach", raceId = "tiefling", level = 9, str = 18, hpCurrent = 95, hpMax = 95,
            classes = arrayOf(CharacterClass(characterId = 310, classId = "barbarian", subclassId = "barbarian-zealot", level = 9, hitDie = 12)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 310, itemId = "greataxe", quantity = 1, equipped = true, item = greataxe))
        )
        val preBarbSheet = GameEngine.resolve(barb, catalog)
        assertFalse(preBarbSheet.availableRiders.any { it.id == "rider-rage" }) // Never exposed as free toggle
        assertFalse(preBarbSheet.availableRiders.any { it.id == "rider-divine-fury" }) // Gated on active Rage!

        // Attempting TOGGLE_CONDITION("raging") ON without spending Rage resource MUST be blocked
        val blockedToggle = GameEngine.dispatch(barb, catalog, GameCommandPayload(type = "TOGGLE_CONDITION", targetId = "raging"))
        assertFalse(blockedToggle.sheet.activeConditions.any { it.condition.id == "raging" })

        // Spending USE_RESOURCE("rage") activates Rage, unlocks Zealot Divine Fury, and adds +3 Rage damage
        val ragingBarb = GameEngine.dispatch(barb, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "rage"))
        assertTrue(ragingBarb.sheet.activeConditions.any { it.condition.id == "raging" })
        assertTrue(ragingBarb.sheet.availableRiders.any { it.id == "rider-divine-fury" })
        assertEquals(1, ragingBarb.sheet.trackedResources.first { it.resource.id == "rage" }.used)

        // Brutal Strike + Reckless Attack mutual exclusion: strips Reckless Advantage to NORMAL while still adding +1d10 Brutal Strike!
        val brutalRoll = RollResolver.executeRoll(
            ragingBarb.sheet,
            RollRequest(
                rollType = "weapon_attack",
                targetId = "greataxe",
                selectedRiderIds = arrayOf("rider-reckless", "rider-brutal-strike"),
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(14),
                physicalDamageRolls = arrayOf(8, 7) // 8 greataxe + 4 STR + 3 Rage = 15; + 7 Brutal Strike = 22
            )
        )
        assertEquals("NORMAL", brutalRoll.advantageMode)
        assertEquals(22, brutalRoll.totalDamage)
        assertTrue(brutalRoll.triggeredEffects.any { it.contains("Brutal Strike") })

        // Deactivating Rage manually ends Rage and removes Divine Fury
        val endedRage = GameEngine.dispatch(ragingBarb.character, catalog, GameCommandPayload(type = "DEACTIVATE_EFFECT", targetId = "rage"))
        assertFalse(endedRage.sheet.activeConditions.any { it.condition.id == "raging" })
        assertFalse(endedRage.sheet.availableRiders.any { it.id == "rider-divine-fury" })

        // 2. Ranger Favored Enemy -> activates Concentration on Hunter's Mark and unlocks rider-hunters-mark
        val ranger = Character(
            id = 311, name = "Minsc", raceId = "human", level = 5, str = 16, wis = 14, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 311, classId = "ranger", level = 5, hitDie = 10)),
            spells = arrayOf(CharacterSpell(characterId = 311, spellId = "hunters-mark", prepared = true, spell = huntersMarkSpell))
        )
        assertFalse(GameEngine.resolve(ranger, catalog).availableRiders.any { it.id == "rider-hunters-mark" || it.id == "spell-hunters-mark" })
        val hmUsed = GameEngine.dispatch(ranger, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "favored-enemy"))
        assertEquals("Hunter's Mark", hmUsed.sheet.concentrationSpellName)
        assertEquals(1, hmUsed.character.proficiencies?.concentrationSlotLevel)
        assertTrue(hmUsed.sheet.availableRiders.any { it.id == "rider-hunters-mark" })
        val hmDropped = GameEngine.dispatch(hmUsed.character, catalog, GameCommandPayload(type = "SET_CONCENTRATION", targetId = null))
        assertFalse(hmDropped.sheet.availableRiders.any { it.id == "rider-hunters-mark" })

        // 3. Spell-backed Concentration riders (Hex, upcast Conjure Minor Elementals, Bestow Curse) ONLY appear while concentrating!
        val caster = Character(
            id = 312, name = "Wyll", raceId = "human", level = 11, cha = 18, hpCurrent = 70, hpMax = 70,
            classes = arrayOf(CharacterClass(characterId = 312, classId = "warlock", level = 11, hitDie = 8)),
            spells = arrayOf(
                CharacterSpell(characterId = 312, spellId = "hex", prepared = true, spell = hexSpell),
                CharacterSpell(characterId = 312, spellId = "conjure-minor-elementals", prepared = true, spell = cmeSpell),
                CharacterSpell(characterId = 312, spellId = "bestow-curse", prepared = true, spell = bestowCurseSpell)
            )
        )
        val idleCasterSheet = GameEngine.resolve(caster, catalog)
        assertFalse(idleCasterSheet.availableRiders.any { it.id == "spell-hex" })
        assertFalse(idleCasterSheet.availableRiders.any { it.id == "spell-conjure-minor-elementals" })
        assertFalse(idleCasterSheet.availableRiders.any { it.id == "conc-bestow-curse" })

        // Cast Hex -> spell-hex rider appears!
        val hexCast = GameEngine.dispatch(
            caster, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "hex", usePactSlot = true))
        )
        assertTrue(hexCast.sheet.availableRiders.any { it.id == "spell-hex" })

        // Concentrate on Conjure Minor Elementals at slot Lv 6 -> scales from 2d8 to 4d8!
        val cmeConc = GameEngine.dispatch(
            caster, catalog,
            GameCommandPayload(type = "SET_CONCENTRATION", targetId = "conjure-minor-elementals", intValue = 6)
        )
        val cmeRider = cmeConc.sheet.availableRiders.find { it.id == "spell-conjure-minor-elementals" }
        assertNotNull(cmeRider)
        assertEquals("4d8", cmeRider!!.dice)

        // Concentrate on Bestow Curse -> conc-bestow-curse (+1d8 necrotic) appears!
        val bcConc = GameEngine.dispatch(
            caster, catalog,
            GameCommandPayload(type = "SET_CONCENTRATION", targetId = "bestow-curse")
        )
        assertTrue(bcConc.sheet.availableRiders.any { it.id == "conc-bestow-curse" && it.dice == "1d8" })
    }

    @Test
    fun testConditionAttackAdvantageDisadvantage() {
        val longsword = Item(
            id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d8", damageType = "slashing", tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val fireBolt = Spell(
            id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart(dice = "1d10", type = "fire")))
        )
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10,
            savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val druidClass = RuleClass(
            id = "druid", name = "Druid", hitDie = 8,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "WIS", spellcastingType = "full"
        )
        val condDefs = listOf("blinded", "poisoned", "prone", "restrained", "frightened", "invisible", "grappled").map {
            RuleCondition(id = it, name = it.replaceFirstChar { c -> c.uppercase() }, description = it)
        }.toTypedArray()

        val catalog = RulesCatalog(
            classes = arrayOf(fighterClass, druidClass),
            items = arrayOf(longsword),
            spells = arrayOf(fireBolt),
            conditions = condDefs
        )

        val baseHero = Character(
            id = 401, name = "Lae'zel", raceId = "human", level = 5, str = 16, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 401, classId = "fighter", level = 5, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 401, itemId = "longsword", quantity = 1, equipped = true, item = longsword)),
            spells = arrayOf(CharacterSpell(characterId = 401, spellId = "fire-bolt", prepared = true, spell = fireBolt))
        )

        // 1. Each of Blinded, Poisoned, Prone, Restrained, Frightened imposes DISADVANTAGE on weapon AND spell attacks
        for (condId in listOf("blinded", "poisoned", "prone", "restrained", "frightened")) {
            val afflicted = baseHero.copy(
                conditions = arrayOf(CharacterCondition(id = 1, characterId = 401, conditionId = condId, conditionName = condId))
            )
            val sheet = GameEngine.resolve(afflicted, catalog)
            val wpnRoll = RollResolver.executeRoll(
                sheet,
                RollRequest(rollType = "weapon_attack", targetId = "longsword", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(18, 6), physicalDamageRolls = arrayOf(5))
            )
            assertEquals("DISADVANTAGE", wpnRoll.advantageMode, "$condId must impose DISADVANTAGE on weapon attacks")
            assertEquals(6, wpnRoll.chosenD20)

            val spRoll = RollResolver.executeRoll(
                sheet,
                RollRequest(rollType = "spell", targetId = "fire-bolt", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(19, 4), physicalDamageRolls = arrayOf(7))
            )
            assertEquals("DISADVANTAGE", spRoll.advantageMode, "$condId must impose DISADVANTAGE on spell attacks")
            assertEquals(4, spRoll.chosenD20)
        }

        // 2. Invisible grants ADVANTAGE on attacks; Invisible + Poisoned cancel out to NORMAL (2024 PHB p. 12)
        val invisibleHero = baseHero.copy(
            conditions = arrayOf(CharacterCondition(id = 1, characterId = 401, conditionId = "invisible", conditionName = "Invisible"))
        )
        val invRoll = RollResolver.executeRoll(
            GameEngine.resolve(invisibleHero, catalog),
            RollRequest(rollType = "weapon_attack", targetId = "longsword", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(5, 17), physicalDamageRolls = arrayOf(6))
        )
        assertEquals("ADVANTAGE", invRoll.advantageMode)
        assertEquals(17, invRoll.chosenD20)

        val invAndPoisoned = baseHero.copy(
            conditions = arrayOf(
                CharacterCondition(id = 1, characterId = 401, conditionId = "invisible", conditionName = "Invisible"),
                CharacterCondition(id = 2, characterId = 401, conditionId = "poisoned", conditionName = "Poisoned")
            )
        )
        val cancelledRoll = RollResolver.executeRoll(
            GameEngine.resolve(invAndPoisoned, catalog),
            RollRequest(rollType = "weapon_attack", targetId = "longsword", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(12), physicalDamageRolls = arrayOf(6))
        )
        assertEquals("NORMAL", cancelledRoll.advantageMode)

        // 3. Wild Shape Druid inherits Poisoned Disadvantage on Beast attacks
        val wsDruid = Character(
            id = 402, name = "Jaheira", raceId = "human", level = 4, wis = 16, hpCurrent = 30, hpMax = 30,
            classes = arrayOf(CharacterClass(characterId = 402, classId = "druid", level = 4, hitDie = 8)),
            conditions = arrayOf(CharacterCondition(id = 1, characterId = 402, conditionId = "poisoned", conditionName = "Poisoned")),
            proficiencies = CharacterProficiencies(activeCompanionId = "ws-wolf")
        )
        val wsSheet = GameEngine.resolve(wsDruid, catalog)
        val wsAtk = RollResolver.executeRoll(
            wsSheet,
            RollRequest(rollType = "companion_attack", targetId = "ws-wolf", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(17, 5), physicalDamageRolls = arrayOf(4))
        )
        assertEquals("DISADVANTAGE", wsAtk.advantageMode)
        assertEquals(5, wsAtk.chosenD20)
    }

    @Test
    fun testTempHpAndDefensiveBuffSpells() {
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val clericClass = RuleClass(
            id = "cleric", name = "Cleric", hitDie = 8,
            savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "WIS", spellcastingType = "full"
        )
        // Simulate legacy un-reseeded rows too (empty appliesModifiers / legacy healing on false-life) to prove engine fallbacks!
        val falseLife = Spell(
            id = "false-life", name = "False Life", level = 1, school = "Necromancy",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "buff", healing = SpellHealingPart(dice = "2d4", flatBonus = 4, addSpellMod = false))
        )
        val armorOfAgathys = Spell(
            id = "armor-of-agathys", name = "Armor of Agathys", level = 1, school = "Abjuration",
            classes = arrayOf("wizard", "warlock"),
            mechanics = SpellMechanics(actionType = "buff", damage = arrayOf(SpellDamagePart(dice = "0d0", flatBonus = 5, type = "cold")))
        )
        val heroism = Spell(
            id = "heroism", name = "Heroism", level = 1, school = "Enchantment", isConcentration = true,
            classes = arrayOf("cleric", "paladin", "bard"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val haste = Spell(
            id = "haste", name = "Haste", level = 3, school = "Transmutation", isConcentration = true,
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "save") // Legacy wrong actionType!
        )
        val barkskin = Spell(
            id = "barkskin", name = "Barkskin", level = 2, school = "Transmutation",
            classes = arrayOf("wizard", "druid"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val fireShield = Spell(
            id = "fire-shield", name = "Fire Shield", level = 4, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val longstrider = Spell(
            id = "longstrider", name = "Longstrider", level = 1, school = "Transmutation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val darkvisionSp = Spell(
            id = "darkvision", name = "Darkvision", level = 2, school = "Transmutation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val stoneskin = Spell(
            id = "stone-skin", name = "Stoneskin", level = 4, school = "Transmutation", isConcentration = true,
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val wardingBond = Spell(
            id = "warding-bond", name = "Warding Bond", level = 2, school = "Abjuration",
            classes = arrayOf("cleric"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val mindBlank = Spell(
            id = "mind-blank", name = "Mind Blank", level = 8, school = "Abjuration",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val beaconOfHope = Spell(
            id = "beacon-of-hope", name = "Beacon of Hope", level = 3, school = "Abjuration", isConcentration = true,
            classes = arrayOf("cleric"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val cureWounds = Spell(
            id = "cure-wounds", name = "Cure Wounds", level = 1, school = "Abjuration",
            classes = arrayOf("cleric"),
            mechanics = SpellMechanics(actionType = "heal", healing = SpellHealingPart(dice = "2d8", addSpellMod = true))
        )
        val foresight = Spell(
            id = "foresight", name = "Foresight", level = 9, school = "Divination",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )

        val catalog = RulesCatalog(
            classes = arrayOf(wizardClass, clericClass),
            spells = arrayOf(
                falseLife, armorOfAgathys, heroism, haste, barkskin, fireShield,
                longstrider, darkvisionSp, stoneskin, wardingBond, mindBlank,
                beaconOfHope, cureWounds, foresight
            )
        )

        val wizard = Character(
            id = 410, name = "Elminster", raceId = "human", level = 17, int = 20, dex = 14, con = 14, hpCurrent = 60, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 410, classId = "wizard", level = 17, hitDie = 6)),
            spells = catalog.spells.map { CharacterSpell(characterId = 410, spellId = it.id, prepared = true, spell = it) }.toTypedArray()
        )

        // 1. False Life (Lv 2): grants 2d4 + 4 + 5 Temp HP and NEVER heals real HP!
        val flRes = GameEngine.dispatch(
            wizard, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "false-life", slotLevel = 2, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(3, 4))
            )
        )
        assertEquals(0, flRes.lastRollOutcome?.totalHealing)
        assertEquals(16, flRes.lastRollOutcome?.totalTempHp) // 3+4+4+5
        assertEquals(60, flRes.character.hpCurrent) // Real HP untouched!
        assertEquals(16, flRes.character.tempHp)

        // 2. Armor of Agathys (Lv 3): 15 Temp HP + 15 Cold retaliation, persists on partial hit, auto-expires when Temp HP hits 0!
        val aoaRes = GameEngine.dispatch(
            wizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "armor-of-agathys", slotLevel = 3))
        )
        assertEquals(15, aoaRes.lastRollOutcome?.totalTempHp)
        assertEquals(15, aoaRes.character.tempHp)
        assertTrue(aoaRes.character.activeModifiers?.any { it.sourceId == "armor-of-agathys" && it.modifier.value == 15 } == true)

        val partialHit = GameEngine.dispatch(aoaRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 6, damageType = "slashing"))
        assertEquals(9, partialHit.character.tempHp)
        assertTrue(partialHit.character.activeModifiers?.any { it.sourceId == "armor-of-agathys" } == true)
        assertTrue(partialHit.events.any { it.summary.contains("15 Cold damage") })

        val breakHit = GameEngine.dispatch(partialHit.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 12, damageType = "slashing"))
        assertEquals(0, breakHit.character.tempHp)
        assertFalse(breakHit.character.activeModifiers?.any { it.sourceId == "armor-of-agathys" } == true) // Auto-expired!

        // 3. Haste: +2 AC (12 -> 14), 2x Speed (30 -> 60), ADVANTAGE on DEX save; all revert on drop Concentration!
        val hasteRes = GameEngine.dispatch(
            wizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "haste", slotLevel = 3))
        )
        assertEquals(14, hasteRes.sheet.combatStats.armorClass)
        assertEquals(60, hasteRes.sheet.combatStats.speed)
        assertEquals("ADVANTAGE", hasteRes.sheet.savingThrows.first { it.ability == "dex" }.advantageState)
        val hasteDropped = GameEngine.dispatch(hasteRes.character, catalog, GameCommandPayload(type = "SET_CONCENTRATION", targetId = null))
        assertEquals(12, hasteDropped.sheet.combatStats.armorClass)
        assertEquals(30, hasteDropped.sheet.combatStats.speed)
        assertEquals("NORMAL", hasteDropped.sheet.savingThrows.first { it.ability == "dex" }.advantageState)

        // 4. Barkskin (AC floor 17), Longstrider (+10 ft.), Darkvision (150 ft.)
        val barkRes = GameEngine.dispatch(wizard, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "barkskin", slotLevel = 2)))
        assertEquals(17, barkRes.sheet.combatStats.armorClass)
        val lsRes = GameEngine.dispatch(barkRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "longstrider", slotLevel = 1)))
        assertEquals(40, lsRes.sheet.combatStats.speed)
        val dvRes = GameEngine.dispatch(lsRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "darkvision", slotLevel = 2)))
        assertEquals(150, dvRes.sheet.combatStats.darkvision)

        // 5. Fire Shield: Warm Shield halves Cold; SWITCH_EFFECT_VARIANT to Chill halves Fire!
        val fsRes = GameEngine.dispatch(wizard, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "fire-shield", slotLevel = 4)))
        val coldHitWarm = GameEngine.dispatch(fsRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "cold"))
        assertEquals(50, coldHitWarm.character.hpCurrent) // 20 halved to 10 (60 -> 50)
        val chillRes = GameEngine.dispatch(fsRes.character, catalog, GameCommandPayload(type = "SWITCH_EFFECT_VARIANT", targetId = "fire-shield", textValue = "chill"))
        val fireHitChill = GameEngine.dispatch(chillRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "fire"))
        assertEquals(50, fireHitChill.character.hpCurrent) // 20 halved to 10

        // 6. Stoneskin (halves physical) & Mind Blank (Psychic immunity -> 0 damage) & Foresight (Adv on all D20 Tests)
        val stoneRes = GameEngine.dispatch(wizard, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "stone-skin", slotLevel = 4)))
        val physHit = GameEngine.dispatch(stoneRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "physical"))
        assertEquals(50, physHit.character.hpCurrent)
        val mbRes = GameEngine.dispatch(wizard, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "mind-blank", slotLevel = 8)))
        val psyHit = GameEngine.dispatch(mbRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 30, damageType = "psychic"))
        assertEquals(60, psyHit.character.hpCurrent) // Immune -> 0 dmg!
        val foreRes = GameEngine.dispatch(wizard, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "foresight", slotLevel = 9)))
        assertEquals("ADVANTAGE", foreRes.sheet.savingThrows.first { it.ability == "str" }.advantageState)
        assertEquals("ADVANTAGE", foreRes.sheet.skills.first { it.key == "perception" }.advantageState)

        // 7. Cleric: Heroism (Temp HP + 0-slot follow-up), Warding Bond (+1 AC, +1 saves, Res all), Beacon of Hope (Max healing + Death Save Adv)
        val cleric = Character(
            id = 411, name = "Shadowheart", raceId = "human", level = 5, wis = 18, dex = 12, con = 14, hpCurrent = 15, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 411, classId = "cleric", level = 5, hitDie = 8)),
            spells = arrayOf(
                CharacterSpell(characterId = 411, spellId = "heroism", prepared = true, spell = heroism),
                CharacterSpell(characterId = 411, spellId = "warding-bond", prepared = true, spell = wardingBond),
                CharacterSpell(characterId = 411, spellId = "beacon-of-hope", prepared = true, spell = beaconOfHope),
                CharacterSpell(characterId = 411, spellId = "cure-wounds", prepared = true, spell = cureWounds)
            )
        )
        val heroCast = GameEngine.dispatch(cleric, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "heroism", slotLevel = 1)))
        assertEquals(4, heroCast.character.tempHp) // WIS +4
        assertTrue(heroCast.sheet.actions.any { it.id == "concentration:heroism" })
        val heroTick = GameEngine.dispatch(heroCast.character.copy(tempHp = 0), catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "concentration", targetId = "concentration:heroism")))
        assertEquals(4, heroTick.character.tempHp)
        assertNull(heroTick.lastRollOutcome?.consumedSlotLevel)

        val wbCast = GameEngine.dispatch(cleric, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "warding-bond", slotLevel = 2)))
        assertEquals(12, wbCast.sheet.combatStats.armorClass) // 11 base + 1 Warding Bond
        assertEquals(5, GameEngine.dispatch(wbCast.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "fire")).let { 15 - it.character.hpCurrent })

        val bohCast = GameEngine.dispatch(cleric, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "beacon-of-hope", slotLevel = 3)))
        assertEquals("ADVANTAGE", bohCast.sheet.savingThrows.first { it.ability == "wis" }.advantageState)
        val maxHeal = GameEngine.dispatch(bohCast.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "cure-wounds", slotLevel = 1)))
        // 2d8 maximized = 16 + 4 WIS = 20 HP!
        assertEquals(20, maxHeal.lastRollOutcome?.totalHealing)
        assertEquals(35, maxHeal.character.hpCurrent) // 15 + 20
        val deathSaveBoh = RollResolver.executeRoll(bohCast.sheet, RollRequest(rollType = "death_save", targetId = "death_save", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 15)))
        assertEquals("ADVANTAGE", deathSaveBoh.advantageMode)
        assertEquals(15, deathSaveBoh.chosenD20)
    }

    @Test
    fun testBatch2SmitesCantripsAndConnectedRiders() {
        val longsword = Item(
            id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d8", damageType = "slashing", tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val quarterstaff = Item(
            id = "quarterstaff", name = "Quarterstaff", type = "Simple Melee Weapon", category = "weapon",
            damageDice = "1d6", damageType = "bludgeoning", tags = arrayOf("weapon:simple", "weapon:melee")
        )
        val lightCrossbow = Item(
            id = "light-crossbow", name = "Light Crossbow", type = "Simple Ranged Weapon", category = "weapon",
            damageDice = "1d8", damageType = "piercing", properties = arrayOf("ammunition", "two-handed"),
            tags = arrayOf("weapon:simple", "weapon:ranged")
        )

        val paladinClass = RuleClass(
            id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"),
            weaponProficiencies = arrayOf("Simple", "Martial"), spellcastingAbility = "CHA", spellcastingType = "half",
            combatRiders = arrayOf(
                CombatRider(id = "rider-divine-smite", name = "Divine Smite (Lvl 1 Slot)", dice = "2d8", damageType = "radiant", appliesTo = "melee_damage", consumesSlotLevel = 1),
                CombatRider(id = "rider-divine-smite-2", name = "Divine Smite (Lvl 2 Slot)", dice = "3d8", damageType = "radiant", appliesTo = "melee_damage", consumesSlotLevel = 2)
            )
        )
        val devotionSub = Subclass(
            id = "paladin-devotion", classId = "paladin", name = "Oath of Devotion", description = "",
            combatRiders = arrayOf(CombatRider(id = "rider-sacred-weapon", name = "Sacred Weapon", formula = "cha_mod", appliesTo = "attack_roll"))
        )
        val vengeanceSub = Subclass(
            id = "paladin-vengeance", classId = "paladin", name = "Oath of Vengeance", description = "",
            combatRiders = arrayOf(CombatRider(id = "rider-vow-of-enmity", name = "Vow of Enmity", grantsAdvantage = true, appliesTo = "attack_roll"))
        )
        val druidClass = RuleClass(
            id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"),
            weaponProficiencies = arrayOf("Simple"), spellcastingAbility = "WIS", spellcastingType = "full"
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"),
            weaponProficiencies = arrayOf("Simple"), spellcastingAbility = "INT", spellcastingType = "full"
        )
        val monkClass = RuleClass(
            id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"),
            weaponProficiencies = arrayOf("Simple")
        )
        val mercySub = Subclass(
            id = "monk-mercy", classId = "monk", name = "Warrior of Mercy", description = "",
            combatRiders = arrayOf(CombatRider(id = "rider-hand-of-harm", name = "Hand of Harm", dice = "1d6", formula = "wis_mod", damageType = "necrotic", appliesTo = "damage"))
        )
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val psiSub = Subclass(
            id = "fighter-psi", classId = "fighter", name = "Psi Warrior", description = "",
            combatRiders = arrayOf(CombatRider(id = "rider-psionic-strike", name = "Psionic Strike", dice = "1d8", formula = "int_mod", damageType = "force", appliesTo = "damage"))
        )
        val rogueClass = RuleClass(
            id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"),
            weaponProficiencies = arrayOf("Simple")
        )
        val warlockClass = RuleClass(
            id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "CHA", spellcastingType = "pact"
        )
        val celestialSub = Subclass(id = "warlock-celestial", classId = "warlock", name = "Celestial Patron", description = "")

        val searingSmite = Spell(
            id = "searing-smite", name = "Searing Smite", level = 1, school = "Evocation", classes = arrayOf("paladin"),
            mechanics = SpellMechanics(
                actionType = "attack", // legacy wrong actionType; should normalize to buff (no duplicate card!)
                damage = arrayOf(SpellDamagePart(dice = "1d6", type = "fire")),
                rider = CombatRider(id = "spell-searing-smite", name = "Searing Smite (+1d6 Fire)", dice = "1d6", damageType = "fire", appliesTo = "melee_damage", consumesSlotLevel = 1)
            )
        )
        val divineSmiteSpell = Spell(
            id = "divine-smite", name = "Divine Smite", level = 1, school = "Evocation", classes = arrayOf("paladin"),
            mechanics = SpellMechanics(actionType = "buff", rider = CombatRider(id = "spell-divine-smite", name = "Divine Smite (+2d8 Radiant)", dice = "2d8", damageType = "radiant", appliesTo = "melee_damage", consumesSlotLevel = 1))
        )
        val divineFavor = Spell(
            id = "divine-favor", name = "Divine Favor", level = 1, school = "Transmutation", classes = arrayOf("paladin"),
            mechanics = SpellMechanics(actionType = "buff", rider = CombatRider(id = "spell-divine-favor", name = "Divine Favor (+1d4 Radiant)", dice = "1d4", damageType = "radiant", appliesTo = "damage"))
        )
        val shillelagh = Spell(
            id = "shillelagh", name = "Shillelagh", level = 0, school = "Transmutation", classes = arrayOf("druid"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart(dice = "1d8", type = "force", addSpellMod = true)))
        )
        val trueStrike = Spell(
            id = "true-strike", name = "True Strike", level = 0, school = "Divination", classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart(dice = "1d6", type = "radiant", addSpellMod = true)), cantripScaling = mapOf("5" to "2d6"))
        )

        val catalog = RulesCatalog(
            classes = arrayOf(paladinClass, druidClass, wizardClass, monkClass, fighterClass, rogueClass, warlockClass),
            subclasses = arrayOf(devotionSub, vengeanceSub, mercySub, psiSub, celestialSub),
            items = arrayOf(longsword, quarterstaff, lightCrossbow),
            spells = arrayOf(searingSmite, divineSmiteSpell, divineFavor, shillelagh, trueStrike),
            resources = arrayOf(
                RuleResource(id = "channel-divinity-paladin", classId = "paladin", name = "Channel Divinity", maxFormula = "channel_divinity_paladin", rechargeOn = "long", unlockLevel = 3),
                RuleResource(id = "ki-points", classId = "monk", name = "Focus Points", maxFormula = "level", rechargeOn = "short", unlockLevel = 2),
                RuleResource(id = "psionic-energy-dice-fighter", classId = "fighter", subclassId = "fighter-psi", name = "Psionic Energy Dice", maxFormula = "psionic_energy_dice", rechargeOn = "long", unlockLevel = 3),
                RuleResource(id = "indomitable", classId = "fighter", name = "Indomitable", maxFormula = "indomitable_charges", rechargeOn = "long", unlockLevel = 9),
                RuleResource(id = "stroke-of-luck", classId = "rogue", name = "Stroke of Luck", maxFormula = "1", rechargeOn = "short", unlockLevel = 20),
                RuleResource(id = "healing-light", classId = "warlock", subclassId = "warlock-celestial", name = "Healing Light", maxFormula = "level_plus_1", rechargeOn = "long", unlockLevel = 3),
                RuleResource(id = "luck-points", sourceType = "feat", sourceId = "lucky", name = "Luck Points", maxFormula = "proficiency", rechargeOn = "long", unlockLevel = 1)
            )
        )

        // 1. Paladin: Smite dedup, dynamic Lv 3 + Fiend/Undead (+5d8 Radiant), 1/LR Free Cast, Divine Favor & Sacred Weapon gating
        val paladin = Character(
            id = 501, name = "Minthara", raceId = "human", level = 9, str = 18, cha = 16, con = 14, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 501, classId = "paladin", subclassId = "paladin-devotion", level = 9, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 501, itemId = "longsword", quantity = 1, equipped = true, item = longsword)),
            spells = arrayOf(
                CharacterSpell(characterId = 501, spellId = "searing-smite", prepared = true, spell = searingSmite),
                CharacterSpell(characterId = 501, spellId = "divine-favor", prepared = true, spell = divineFavor)
            )
        )
        val palSheet = GameEngine.resolve(paladin, catalog)
        assertFalse(palSheet.actions.any { it.id == "searing-smite" }) // Deduped: no standalone Smite attack card!
        assertFalse(palSheet.availableRiders.any { it.id == "rider-divine-smite-2" }) // Consolidated into single dynamic Divine Smite!
        assertFalse(palSheet.availableRiders.any { it.id == "spell-divine-favor" }) // Gated until Divine Favor is cast!
        assertFalse(palSheet.availableRiders.any { it.id == "rider-sacred-weapon" }) // Gated until Channel Divinity spent!

        // Upcast Divine Smite at Lv 3 vs Fiend/Undead -> 5d8 Radiant (2+2+1) + consumes Lv 3 slot!
        val bigSmite = GameEngine.dispatch(
            paladin, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "longsword",
                    selectedRiderIds = arrayOf("rider-divine-smite"),
                    smiteSlotLevel = 3,
                    smiteVsUndeadOrFiend = true,
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(16),
                    physicalDamageRolls = arrayOf(5, 6, 7, 5, 4, 8) // 5+4 STR = 9 sword; + 6+7+5+4+8 = 30 smite -> 39 total!
                )
            )
        )
        assertEquals(39, bigSmite.lastRollOutcome?.totalDamage)
        assertEquals(3, bigSmite.lastRollOutcome?.consumedSlotLevel)
        assertEquals(1, bigSmite.character.usedSpellSlots?.get(3))

        // Paladin 1/LR Free Divine Smite at Lv 1 -> 0 slots spent!
        val freeSmite = GameEngine.dispatch(
            paladin, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "longsword",
                    selectedRiderIds = arrayOf("rider-divine-smite"),
                    smiteSlotLevel = 1,
                    useFreeCast = true,
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15),
                    physicalDamageRolls = arrayOf(5, 6, 4) // 9 sword + 10 smite = 19
                )
            )
        )
        assertEquals(19, freeSmite.lastRollOutcome?.totalDamage)
        assertNull(freeSmite.lastRollOutcome?.consumedSlotLevel)
        assertEquals("class:paladin:smite:divine-smite", freeSmite.lastRollOutcome?.consumedFreeCastSlotId)
        assertEquals(1, freeSmite.character.usedSpellSlots?.slots?.get("free:class:paladin:smite:divine-smite"))

        // Cast Divine Favor -> unlocks spell-divine-favor; Spend Channel Divinity -> unlocks rider-sacred-weapon!
        val dfActive = GameEngine.dispatch(paladin, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "divine-favor", slotLevel = 1)))
        assertTrue(dfActive.sheet.availableRiders.any { it.id == "spell-divine-favor" })
        val swActive = GameEngine.dispatch(dfActive.character, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "channel-divinity-paladin"))
        assertTrue(swActive.sheet.availableRiders.any { it.id == "rider-sacred-weapon" })

        // 2. 2024 Shillelagh (Lv 11 Druid -> Quarterstaff becomes WIS + 1d12 Force!)
        val druid = Character(
            id = 502, name = "Halsin", raceId = "human", level = 11, str = 10, wis = 20, con = 14, hpCurrent = 80, hpMax = 80,
            classes = arrayOf(CharacterClass(characterId = 502, classId = "druid", level = 11, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 502, itemId = "quarterstaff", quantity = 1, equipped = true, item = quarterstaff)),
            spells = arrayOf(CharacterSpell(characterId = 502, spellId = "shillelagh", prepared = true, spell = shillelagh))
        )
        val druidIdle = GameEngine.resolve(druid, catalog)
        assertFalse(druidIdle.actions.any { it.id == "shillelagh" }) // Buff, not duplicate attack card
        assertEquals("STR", druidIdle.actions.first { it.id == "quarterstaff" }.attackAbility)
        val shillCast = GameEngine.dispatch(druid, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "shillelagh")))
        val staffAct = shillCast.sheet.actions.first { it.id == "quarterstaff" }
        assertEquals("WIS", staffAct.attackAbility)
        assertEquals("1d12", staffAct.baseDamageDice)
        assertEquals("force", staffAct.damageType)
        assertEquals(5, staffAct.damageBonus) // WIS +5!

        // 3. 2024 True Strike (Lv 5 Wizard with Light Crossbow 1d8 -> 1d8 + 1d6 + INT Radiant!)
        val wizard = Character(
            id = 503, name = "Gale", raceId = "human", level = 5, int = 18, dex = 12, con = 14, hpCurrent = 35, hpMax = 35,
            classes = arrayOf(CharacterClass(characterId = 503, classId = "wizard", level = 5, hitDie = 6)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 503, itemId = "light-crossbow", quantity = 1, equipped = true, item = lightCrossbow)),
            spells = arrayOf(CharacterSpell(characterId = 503, spellId = "true-strike", prepared = true, spell = trueStrike))
        )
        val tsRoll = RollResolver.executeRoll(
            GameEngine.resolve(wizard, catalog),
            RollRequest(rollType = "spell", targetId = "true-strike", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(7, 5))
        )
        // 7 (1d8 Light Crossbow) + 4 (INT) + 5 (Lv 5 extra 1d6 Radiant) = 16 Radiant!
        assertEquals(16, tsRoll.totalDamage)
        assertEquals(2, tsRoll.damageParts.size)

        // 4. Mercy Monk Hand of Harm (consumes ki-points & scales to 1d8 at Lv 5) + Psi Warrior Psionic Strike (consumes psionic-energy-dice-fighter & 1d10 at Lv 11)
        val monk = Character(
            id = 504, name = "Mercy", raceId = "human", level = 5, dex = 18, wis = 16, con = 14, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 504, classId = "monk", subclassId = "monk-mercy", level = 5, hitDie = 8))
        )
        val hohRider = GameEngine.resolve(monk, catalog).availableRiders.first { it.id == "rider-hand-of-harm" }
        assertEquals("ki-points", hohRider.consumesResourceId)
        assertEquals("martial_arts_die", hohRider.diceFormula)

        val psiFighter = Character(
            id = 505, name = "Psi", raceId = "human", level = 11, str = 18, int = 16, con = 14, hpCurrent = 95, hpMax = 95,
            classes = arrayOf(CharacterClass(characterId = 505, classId = "fighter", subclassId = "fighter-psi", level = 11, hitDie = 10)),
            feats = arrayOf(CharacterFeat(id = "lucky", name = "Lucky", description = ""))
        )
        val psiSheet = GameEngine.resolve(psiFighter, catalog)
        val psiRider = psiSheet.availableRiders.first { it.id == "rider-psionic-strike" }
        assertEquals("1d10", psiRider.dice)
        assertEquals("psionic-energy-dice-fighter", psiRider.consumesResourceId)

        // Fighter Indomitable (+11 to save, consumes indomitable) & Lucky (Adv, consumes luck-points)
        val indomSave = GameEngine.dispatch(
            psiFighter, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "saving_throw", targetId = "wis", selectedRiderIds = arrayOf("rider-indomitable", "rider-lucky"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 14))
            )
        )
        assertEquals("ADVANTAGE", indomSave.lastRollOutcome?.advantageMode)
        assertEquals(25, indomSave.lastRollOutcome?.totalD20Result) // 14 d20 + 0 WIS + 11 Fighter Lv
        assertTrue(indomSave.lastRollOutcome?.consumedResourceIds?.contains("indomitable") == true)
        assertTrue(indomSave.lastRollOutcome?.consumedResourceIds?.contains("luck-points") == true)

        // 5. Rogue Lv 20 Stroke of Luck turns a 3 into a Natural 20 & consumes stroke-of-luck!
        val rogue20 = Character(
            id = 506, name = "Astarion", raceId = "human", level = 20, dex = 20, hpCurrent = 120, hpMax = 120,
            classes = arrayOf(CharacterClass(characterId = 506, classId = "rogue", level = 20, hitDie = 8))
        )
        val strokeRoll = GameEngine.dispatch(
            rogue20, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "skill", targetId = "stealth", selectedRiderIds = arrayOf("rider-stroke-of-luck"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(3))
            )
        )
        assertEquals(20, strokeRoll.lastRollOutcome?.chosenD20)
        assertTrue(strokeRoll.lastRollOutcome?.consumedResourceIds?.contains("stroke-of-luck") == true)

        // 6. Celestial Warlock Healing Light rolls 2d6 and heals HP directly!
        val celWarlock = Character(
            id = 507, name = "Celeste", raceId = "human", level = 5, cha = 18, con = 14, hpCurrent = 15, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 507, classId = "warlock", subclassId = "warlock-celestial", level = 5, hitDie = 8))
        )
        val hlUse = GameEngine.dispatch(celWarlock, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "healing-light", amount = 2))
        assertTrue((hlUse.lastRollOutcome?.totalHealing ?: 0) in 2..12)
        assertEquals(15 + (hlUse.lastRollOutcome?.totalHealing ?: 0), hlUse.character.hpCurrent)
        assertEquals(2, hlUse.sheet.trackedResources.first { it.resource.id == "healing-light" }.used)
    }

    @Test
    fun testBatch3MultiBeamSpellsAndOngoingEffects() {
        val warlockClass = RuleClass(
            id = "warlock", name = "Warlock", hitDie = 8,
            savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "CHA", spellcastingType = "pact"
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val paladinClass = RuleClass(
            id = "paladin", name = "Paladin", hitDie = 10,
            savingThrows = arrayOf("WIS", "CHA"),
            spellcastingAbility = "CHA", spellcastingType = "half"
        )
        val rangerClass = RuleClass(
            id = "ranger", name = "Ranger", hitDie = 10,
            savingThrows = arrayOf("STR", "DEX"),
            spellcastingAbility = "WIS", spellcastingType = "half"
        )

        val eldritchBlast = Spell(
            id = "eldritch-blast", name = "Eldritch Blast", level = 0, school = "Evocation",
            classes = arrayOf("warlock"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "1d10", type = "force")),
                cantripScaling = mapOf("5" to "2d10", "11" to "3d10", "17" to "4d10")
            )
        )
        val hexSpell = Spell(
            id = "hex", name = "Hex", level = 1, school = "Enchantment", isConcentration = true,
            classes = arrayOf("warlock"),
            mechanics = SpellMechanics(
                actionType = "buff",
                rider = CombatRider(id = "spell-hex", name = "Hex (+1d6 Necrotic)", dice = "1d6", damageType = "necrotic", appliesTo = "attack_damage")
            )
        )
        val scorchingRay = Spell(
            id = "scorching-ray", name = "Scorching Ray", level = 2, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "6d6", type = "fire")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "2d6")
            )
        )
        val magicMissile = Spell(
            id = "magic-missile", name = "Magic Missile", level = 1, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "auto_damage",
                damage = arrayOf(SpellDamagePart(dice = "3d4", flatBonus = 3, type = "force")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d4", bonusFlat = 1)
            )
        )
        val chromaticOrb = Spell(
            id = "chromatic-orb", name = "Chromatic Orb", level = 1, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "attack",
                damage = arrayOf(SpellDamagePart(dice = "3d8", type = "fire")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d8")
            )
        )
        val dragonsBreath = Spell(
            id = "dragons-breath", name = "Dragon's Breath", level = 2, school = "Transmutation", isConcentration = true,
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val enlargeReduce = Spell(
            id = "enlargereduce", name = "Enlarge/Reduce", level = 2, school = "Transmutation", isConcentration = true,
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val conjureVolleyLegacy = Spell(
            id = "conjure-volley", name = "Conjure Volley", level = 5, school = "Conjuration",
            classes = arrayOf("ranger"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", saveHalfDamage = false) // Legacy missing damage array
        )
        val timeStop = Spell(
            id = "time-stop", name = "Time Stop", level = 9, school = "Transmutation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "utility")
        )
        val blessSpell = Spell(
            id = "bless", name = "Bless", level = 1, school = "Enchantment", isConcentration = true,
            classes = arrayOf("paladin"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val searingSmite = Spell(
            id = "searing-smite", name = "Searing Smite", level = 1, school = "Evocation", isConcentration = false,
            classes = arrayOf("paladin"),
            mechanics = SpellMechanics(
                actionType = "buff",
                rider = CombatRider(id = "spell-searing-smite", name = "Searing Smite (+1d6 Fire)", dice = "1d6", damageType = "fire", appliesTo = "melee_damage", consumesSlotLevel = 1)
            )
        )
        val cordonOfArrows = Spell(
            id = "cordon-of-arrows", name = "Cordon of Arrows", level = 2, school = "Transmutation", isConcentration = false,
            classes = arrayOf("ranger"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", damage = arrayOf(SpellDamagePart(dice = "1d6", type = "piercing")))
        )
        val longsword = Item(id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d8", damageType = "slashing")

        val catalog = RulesCatalog(
            classes = arrayOf(warlockClass, wizardClass, paladinClass, rangerClass),
            items = arrayOf(longsword),
            spells = arrayOf(
                eldritchBlast, hexSpell, scorchingRay, magicMissile, chromaticOrb,
                dragonsBreath, enlargeReduce, conjureVolleyLegacy, timeStop,
                blessSpell, searingSmite, cordonOfArrows
            )
        )

        // 1. Eldritch Blast (Lv 5 Aasimar Warlock with Agonizing Blast + active Hex + active Celestial Revelation)
        val warlock = Character(
            id = 601, name = "Wyll", raceId = "aasimar", level = 5, cha = 18, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 601, classId = "warlock", level = 5, hitDie = 8)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("warlock:inv:2:1" to "inv-agonizing-blast")),
            activeModifiers = arrayOf(
                ActiveModifier("celestial-revelation", "Celestial Revelation", Modifier(type = "state", target = "celestial_revelation", value = 1), "manual_disable")
            ),
            spells = arrayOf(
                CharacterSpell(characterId = 601, spellId = "eldritch-blast", prepared = true, spell = eldritchBlast),
                CharacterSpell(characterId = 601, spellId = "hex", prepared = true, isConcentrating = true, spell = hexSpell)
            )
        )
        val wSheet = GameEngine.resolve(warlock, catalog)
        // Both beams hit vs AC 15 (attack bonus +7: 12+7=19 hit, 14+7=21 hit)
        // Beam 1: d10(6)+4 CHA = 10, Hex d6(4), Celestial Rev +3 PB (1/Turn!)
        // Beam 2: d10(7)+4 CHA = 11, Hex d6(5) (NO 2nd Celestial Rev!)
        val ebBothHit = RollResolver.executeRoll(
            wSheet,
            RollRequest(
                rollType = "spell",
                targetId = "eldritch-blast",
                targetAcOrDc = 15,
                selectedRiderIds = arrayOf("spell-hex", "rider-celestial-revelation"),
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(12, 14),
                physicalDamageRolls = arrayOf(6, 4, 7, 5)
            )
        )
        assertEquals(2, ebBothHit.d20Rolls.size)
        assertEquals(33, ebBothHit.totalDamage) // (6+4) + 4 + 3 + (7+4) + 5
        assertEquals(1, ebBothHit.damageParts.count { it.source.contains("Celestial Revelation") })
        assertEquals(2, ebBothHit.damageParts.count { it.source.contains("Hex") })

        // Beam 1 misses (4+7=11 < 15), Beam 2 hits (14+7=21 >= 15) -> only Beam 2 deals damage!
        val ebOneHit = RollResolver.executeRoll(
            wSheet,
            RollRequest(
                rollType = "spell",
                targetId = "eldritch-blast",
                targetAcOrDc = 15,
                selectedRiderIds = arrayOf("spell-hex", "rider-celestial-revelation"),
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(4, 14),
                physicalDamageRolls = arrayOf(8, 3)
            )
        )
        assertEquals(18, ebOneHit.totalDamage) // (8+4) + 3 + 3
        assertEquals(1, ebOneHit.damageParts.count { it.source.startsWith("Beam 2") })
        assertEquals(0, ebOneHit.damageParts.count { it.source.startsWith("Beam 1") })

        // 2. Scorching Ray (Lv 3 upcast -> 4 independent rays), Magic Missile (Lv 2 -> 4 darts), Chromatic Orb (2024 Leap), Dragon's Breath, Enlarge/Reduce, Time Stop
        val wizard = Character(
            id = 602, name = "Gale", raceId = "human", level = 17, int = 18, str = 10, con = 14, hpCurrent = 100, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 602, classId = "wizard", level = 17, hitDie = 6)),
            spells = arrayOf(scorchingRay, magicMissile, chromaticOrb, dragonsBreath, enlargeReduce, timeStop).map {
                CharacterSpell(characterId = 602, spellId = it.id, prepared = true, spell = it)
            }.toTypedArray()
        )
        val wizSheet = GameEngine.resolve(wizard, catalog)

        // Scorching Ray Lv 3 -> 4 rays; atk bonus +10 (+6 PB + 4 INT); AC 16: d20 [15(Hit), 2(Miss), 20(CRIT), 10(Hit)]
        val srOutcome = RollResolver.executeRoll(
            wizSheet,
            RollRequest(
                rollType = "spell",
                targetId = "scorching-ray",
                slotLevel = 3,
                targetAcOrDc = 16,
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(15, 2, 20, 10),
                physicalDamageRolls = arrayOf(4, 5, 3, 4, 5, 6, 2, 3) // Ray1(2d6)=9, Ray3 CRIT(4d6)=18, Ray4(2d6)=5
            )
        )
        assertEquals(4, srOutcome.d20Rolls.size)
        assertEquals(3, srOutcome.damageParts.size)
        assertEquals(32, srOutcome.totalDamage)
        assertTrue(srOutcome.isCriticalHit)

        // Magic Missile Lv 2 -> 4 separate 1d4+1 Force darts
        val mmOutcome = RollResolver.executeRoll(
            wizSheet,
            RollRequest(
                rollType = "spell",
                targetId = "magic-missile",
                slotLevel = 2,
                diceMode = "PHYSICAL",
                physicalDamageRolls = arrayOf(3, 4, 2, 1)
            )
        )
        assertEquals(4, mmOutcome.damageParts.size)
        assertEquals(14, mmOutcome.totalDamage) // (3+1)+(4+1)+(2+1)+(1+1)

        // Chromatic Orb (2024 Leap): matching dice [6, 6, 3] triggers Leap; distinct [6, 5, 3] does not!
        val coLeap = RollResolver.executeRoll(
            wizSheet,
            RollRequest(
                rollType = "spell",
                targetId = "chromatic-orb",
                slotLevel = 1,
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(15),
                physicalDamageRolls = arrayOf(6, 6, 3)
            )
        )
        assertTrue(coLeap.triggeredEffects.any { it.contains("Chromatic Orb Leap") })
        val coNoLeap = RollResolver.executeRoll(
            wizSheet,
            RollRequest(
                rollType = "spell",
                targetId = "chromatic-orb",
                slotLevel = 1,
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(15),
                physicalDamageRolls = arrayOf(6, 5, 3)
            )
        )
        assertFalse(coNoLeap.triggeredEffects.any { it.contains("Chromatic Orb Leap") })

        // Dragon's Breath: cast -> emits concentration:dragons-breath (fire), SWITCH_EFFECT_VARIANT -> cold!
        val dbCast = GameEngine.dispatch(
            wizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "dragons-breath", slotLevel = 2))
        )
        val dbActionFire = dbCast.sheet.actions.first { it.id == "concentration:dragons-breath" }
        assertEquals("fire", dbActionFire.damageType)
        assertEquals("3d6", dbActionFire.baseDamageDice)
        val dbSwitched = GameEngine.dispatch(
            dbCast.character, catalog,
            GameCommandPayload(type = "SWITCH_EFFECT_VARIANT", targetId = "dragons-breath", textValue = "cold")
        )
        val dbActionCold = dbSwitched.sheet.actions.first { it.id == "concentration:dragons-breath" }
        assertEquals("cold", dbActionCold.damageType)
        val dbFollowUp = GameEngine.dispatch(
            dbSwitched.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "concentration", targetId = "concentration:dragons-breath", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4, 5, 6))
            )
        )
        assertEquals(null, dbFollowUp.lastRollOutcome?.consumedSlotLevel)
        assertEquals("cold", dbFollowUp.lastRollOutcome?.damageParts?.firstOrNull()?.damageType)
        assertEquals(15, dbFollowUp.lastRollOutcome?.totalDamage)

        // Enlarge/Reduce: Enlarge default (+1d4 conc-enlarge rider + STR Adv) -> SWITCH_EFFECT_VARIANT -> Reduce (no conc-enlarge, STR Disadv)!
        val enCast = GameEngine.dispatch(
            wizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "enlargereduce", slotLevel = 2))
        )
        assertTrue(enCast.sheet.availableRiders.any { it.id == "conc-enlarge" })
        assertEquals("ADVANTAGE", enCast.sheet.savingThrows.first { it.ability == "str" }.advantageState)
        assertEquals("ADVANTAGE", enCast.sheet.skills.first { it.key == "athletics" }.advantageState)
        val redSwitch = GameEngine.dispatch(
            enCast.character, catalog,
            GameCommandPayload(type = "SWITCH_EFFECT_VARIANT", targetId = "enlargereduce")
        )
        assertFalse(redSwitch.sheet.availableRiders.any { it.id == "conc-enlarge" })
        assertEquals("DISADVANTAGE", redSwitch.sheet.savingThrows.first { it.ability == "str" }.advantageState)
        assertEquals("DISADVANTAGE", redSwitch.sheet.skills.first { it.key == "athletics" }.advantageState)

        // Time Stop: rolls 1d4+1 extra turns
        val tsOutcome = RollResolver.executeRoll(
            wizSheet,
            RollRequest(rollType = "spell", targetId = "time-stop", slotLevel = 9, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(3))
        )
        assertTrue(tsOutcome.triggeredEffects.any { it.contains("Gained 4 extra turns") })

        // 3. Conjure Volley (legacy empty damage array -> 8d8 Force DEX save half) & Cordon of Arrows (4 -> 3 -> ... -> auto-expire)
        val ranger = Character(
            id = 603, name = "Minsc", raceId = "human", level = 17, wis = 16, con = 14, hpCurrent = 120, hpMax = 120,
            classes = arrayOf(CharacterClass(characterId = 603, classId = "ranger", level = 17, hitDie = 10)),
            spells = arrayOf(
                CharacterSpell(characterId = 603, spellId = "conjure-volley", prepared = true, spell = conjureVolleyLegacy),
                CharacterSpell(characterId = 603, spellId = "cordon-of-arrows", prepared = true, spell = cordonOfArrows)
            )
        )
        val cvOutcome = RollResolver.executeRoll(
            GameEngine.resolve(ranger, catalog),
            RollRequest(
                rollType = "spell",
                targetId = "conjure-volley",
                slotLevel = 5,
                diceMode = "PHYSICAL",
                physicalDamageRolls = arrayOf(5, 5, 5, 5, 5, 5, 5, 5)
            )
        )
        assertEquals(40, cvOutcome.totalDamage)
        assertEquals("force", cvOutcome.damageParts.firstOrNull()?.damageType)
        assertEquals("DEX", cvOutcome.saveAbility)

        val cordonCast = GameEngine.dispatch(
            ranger, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "cordon-of-arrows", slotLevel = 2))
        )
        assertTrue(cordonCast.sheet.actions.any { it.id == "ongoing:cordon-of-arrows" && it.actionCategory == "ongoing" })
        assertEquals(4, cordonCast.character.activeModifiers?.first { it.sourceId == "cordon-of-arrows" }?.modifier?.value)
        var curRanger = cordonCast.character
        for (expectedRem in listOf(3, 2, 1)) {
            val trig = GameEngine.dispatch(
                curRanger, catalog,
                GameCommandPayload(
                    type = "EXECUTE_ROLL",
                    rollRequest = RollRequest(rollType = "concentration", targetId = "ongoing:cordon-of-arrows", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4))
                )
            )
            assertEquals(4, trig.lastRollOutcome?.totalDamage)
            assertEquals(null, trig.lastRollOutcome?.consumedSlotLevel)
            assertEquals(expectedRem, trig.character.activeModifiers?.first { it.sourceId == "cordon-of-arrows" }?.modifier?.value)
            curRanger = trig.character
        }
        val finalArrow = GameEngine.dispatch(
            curRanger, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "concentration", targetId = "ongoing:cordon-of-arrows", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5))
            )
        )
        assertEquals(5, finalArrow.lastRollOutcome?.totalDamage)
        assertFalse(finalArrow.character.activeModifiers?.any { it.sourceId == "cordon-of-arrows" } == true) // Auto-expired at 0 arrows!

        // 4. Non-Concentration Searing Smite Ongoing Burn (Lv 2 -> 2d6 Fire, does NOT touch active Bless Concentration!)
        val paladin = Character(
            id = 604, name = "Minthara", raceId = "human", level = 5, str = 18, cha = 16, con = 14, hpCurrent = 44, hpMax = 44,
            classes = arrayOf(CharacterClass(characterId = 604, classId = "paladin", level = 5, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 604, itemId = "longsword", equipped = true, item = longsword)),
            spells = arrayOf(
                CharacterSpell(characterId = 604, spellId = "bless", prepared = true, isConcentrating = true, spell = blessSpell),
                CharacterSpell(characterId = 604, spellId = "searing-smite", prepared = true, spell = searingSmite)
            )
        )
        val smiteHit = GameEngine.dispatch(
            paladin, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "longsword",
                    targetAcOrDc = 14,
                    selectedRiderIds = arrayOf("spell-searing-smite"),
                    smiteSlotLevel = 2,
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15),
                    physicalDamageRolls = arrayOf(6, 4, 5)
                )
            )
        )
        assertTrue(smiteHit.character.spells?.first { it.spellId == "bless" }?.isConcentrating == true) // Bless Concentration untouched!
        val burnAction = smiteHit.sheet.actions.first { it.id == "ongoing:searing-smite" }
        assertEquals("ongoing", burnAction.actionCategory)
        assertEquals("2d6", burnAction.baseDamageDice)
        val burnTick = GameEngine.dispatch(
            smiteHit.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "concentration", targetId = "ongoing:searing-smite", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6))
            )
        )
        assertEquals(11, burnTick.lastRollOutcome?.totalDamage)
        assertEquals(null, burnTick.lastRollOutcome?.consumedSlotLevel)
        assertTrue(burnTick.character.spells?.first { it.spellId == "bless" }?.isConcentrating == true)
    }

    @Test
    fun testBatch4MonkSorcererRogueSystems() {
        val monkClass = RuleClass(
            id = "monk", name = "Monk", hitDie = 8,
            savingThrows = arrayOf("STR", "DEX")
        )
        val sorcererClass = RuleClass(
            id = "sorcerer", name = "Sorcerer", hitDie = 6,
            savingThrows = arrayOf("CON", "CHA"),
            spellcastingAbility = "CHA", spellcastingType = "full"
        )
        val rogueClass = RuleClass(
            id = "rogue", name = "Rogue", hitDie = 8,
            savingThrows = arrayOf("DEX", "INT"),
            combatRiders = arrayOf(
                CombatRider(
                    id = "rider-sneak-attack",
                    name = "Sneak Attack",
                    diceFormula = "sneak_attack_d6",
                    damageType = "weapon",
                    appliesTo = "finesse_or_ranged_damage",
                    minLevel = 1
                )
            )
        )
        val kiRes = RuleResource(id = "ki-points", name = "Focus Points", rechargeOn = "short", maxFormula = "level", classId = "monk", unlockLevel = 2)
        val spRes = RuleResource(id = "sorcery-points", name = "Sorcery Points", rechargeOn = "long", maxFormula = "level", classId = "sorcerer", unlockLevel = 2)
        val fireball = Spell(
            id = "fireball", name = "Fireball", level = 3, school = "Evocation",
            classes = arrayOf("sorcerer", "wizard"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", saveHalfDamage = true, damage = arrayOf(SpellDamagePart(dice = "8d6", type = "fire")))
        )
        val hasteSpell = Spell(
            id = "haste", name = "Haste", level = 3, school = "Transmutation", isConcentration = true,
            classes = arrayOf("sorcerer", "wizard"),
            mechanics = SpellMechanics(actionType = "buff")
        )
        val shortsword = Item(
            id = "shortsword", name = "Shortsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d6", damageType = "piercing", properties = arrayOf("Finesse", "Light")
        )

        val catalog = RulesCatalog(
            classes = arrayOf(monkClass, sorcererClass, rogueClass),
            resources = arrayOf(kiRes, spRes),
            items = arrayOf(shortsword),
            spells = arrayOf(fireball, hasteSpell)
        )

        // 1. Monk Lv 10: Flurry of Blows (3 Strikes!), Stunning Strike (CON DC 15), Deflect Attacks/Redirect, Patient Defense (+2d8 Temp HP & DEX Save Adv)
        val monk = Character(
            id = 701, name = "Kenshin", raceId = "human", level = 10, dex = 18, wis = 16, con = 14, hpCurrent = 73, hpMax = 73,
            classes = arrayOf(CharacterClass(characterId = 701, classId = "monk", level = 10, hitDie = 8))
        )
        val mSheet = GameEngine.resolve(monk, catalog)
        assertTrue(mSheet.actions.any { it.id == "monk-flurry-of-blows" && it.name.contains("3 Strikes") })
        assertTrue(mSheet.actions.any { it.id == "monk-deflect-attacks" })
        assertTrue(mSheet.actions.any { it.id == "monk-deflect-redirect" })
        assertTrue(mSheet.availableRiders.any { it.id == "rider-stunning-strike" })

        // Flurry of Blows (3 strikes vs AC 16; hit bonus +8: 10->18 Hit, 4->12 Miss, 14->22 Hit) + Stunning Strike (procs once!)
        val flurryRes = GameEngine.dispatch(
            monk, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack",
                    targetId = "monk-flurry-of-blows",
                    targetAcOrDc = 16,
                    selectedRiderIds = arrayOf("rider-stunning-strike"),
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(10, 4, 14),
                    physicalDamageRolls = arrayOf(6, 7)
                )
            )
        )
        assertEquals(3, flurryRes.lastRollOutcome?.d20Rolls?.size)
        assertEquals(21, flurryRes.lastRollOutcome?.totalDamage) // (6+4) + (7+4)
        assertEquals(2, flurryRes.sheet.trackedResources.first { it.resource.id == "ki-points" }.used) // 1 Flurry + 1 Stunning Strike
        assertTrue(flurryRes.lastRollOutcome?.triggeredEffects?.any { it.contains("Stunning Strike") && it.contains("DC 15") } == true)

        // Deflect Attacks (0 Focus: 1d10 + 4 DEX + 10 Monk = 20 reduction) & Deflect Redirect (1 Focus: 2d8 + 4 DEX = 15)
        val deflectRes = GameEngine.dispatch(
            flurryRes.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "feature", targetId = "monk-deflect-attacks", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(6))
            )
        )
        assertEquals(20, deflectRes.lastRollOutcome?.totalDamage)
        assertEquals(2, deflectRes.sheet.trackedResources.first { it.resource.id == "ki-points" }.used) // 0 Focus spent!

        val redirectRes = GameEngine.dispatch(
            deflectRes.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "feature", targetId = "monk-deflect-redirect", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6))
            )
        )
        assertEquals(15, redirectRes.lastRollOutcome?.totalDamage) // 5+6+4
        assertEquals(3, redirectRes.sheet.trackedResources.first { it.resource.id == "ki-points" }.used) // +1 Focus spent!

        // Patient Defense at Lv 10 -> +1 Focus spent, DEX Save ADVANTAGE, and 2d8 Temp HP granted!
        val pdRes = GameEngine.dispatch(
            redirectRes.character, catalog,
            GameCommandPayload(type = "USE_RESOURCE", targetId = "ki-points", textValue = "patient-defense")
        )
        assertEquals(4, pdRes.sheet.trackedResources.first { it.resource.id == "ki-points" }.used)
        assertEquals("ADVANTAGE", pdRes.sheet.savingThrows.first { it.ability == "dex" }.advantageState)
        assertTrue(pdRes.character.tempHp in 2..16)

        // Flurry blocked when 0 Focus points remain!
        val zeroKiMonk = monk.copy(resources = arrayOf(CharacterResource(characterId = 701, resourceId = "ki-points", usedUses = 10)))
        val blockedFlurry = GameEngine.dispatch(
            zeroKiMonk, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "monk-flurry-of-blows"))
        )
        assertEquals(false, blockedFlurry.lastRollOutcome?.isSuccess)
        assertEquals(10, blockedFlurry.sheet.trackedResources.first { it.resource.id == "ki-points" }.used)

        // 2. Sorcerer Lv 10: Flexible Casting (SP <-> Slots, bonus slot vanishes on Long Rest) & Metamagic (Transmuted + Heightened + Extended + SP budget cap)
        val sorcerer = Character(
            id = 702, name = "Aurelia", raceId = "human", level = 10, cha = 18, con = 14, hpCurrent = 62, hpMax = 62,
            classes = arrayOf(CharacterClass(characterId = 702, classId = "sorcerer", level = 10, hitDie = 6)),
            proficiencies = CharacterProficiencies(
                featureChoices = mapOf(
                    "sorcerer:metamagic:1" to "mm-transmuted",
                    "sorcerer:metamagic:2" to "mm-heightened",
                    "sorcerer:metamagic:3" to "mm-extended"
                )
            ),
            spells = arrayOf(
                CharacterSpell(characterId = 702, spellId = "fireball", prepared = true, spell = fireball),
                CharacterSpell(characterId = 702, spellId = "haste", prepared = true, spell = hasteSpell)
            )
        )
        val sorcBaseSheet = GameEngine.resolve(sorcerer, catalog)
        val baseLvl2Slots = sorcBaseSheet.spellSlots.slots[2]

        // Spend 3 SP -> create temporary bonus Lvl 2 slot, which vanishes on LONG_REST!
        val createdSlot = GameEngine.dispatch(
            sorcerer, catalog,
            GameCommandPayload(type = "CONVERT_SORCERY_POINTS", textValue = "to_slot", intValue = 2)
        )
        assertEquals(3, createdSlot.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used) // 7/10 SP left
        assertEquals(baseLvl2Slots + 1, createdSlot.sheet.spellSlots.slots[2])

        // Burn a Lvl 3 slot -> recover +3 SP (used 3 -> 0, back to 10/10 SP!)
        val burnedSlot = GameEngine.dispatch(
            createdSlot.character, catalog,
            GameCommandPayload(type = "CONVERT_SORCERY_POINTS", textValue = "to_sp", intValue = 3)
        )
        assertEquals(0, burnedSlot.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used)
        assertEquals(1, burnedSlot.character.usedSpellSlots?.slots?.get("3"))

        // Long Rest clears temporary bonus Lvl 2 slot cleanly!
        val restedSorc = GameEngine.dispatch(createdSlot.character, catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(baseLvl2Slots, restedSorc.sheet.spellSlots.slots[2])

        // Cast Fireball with Transmuted (Cold, 1 SP) + Heightened (2 SP) -> damageType = "cold", consumes 3 SP!
        val mmFireball = GameEngine.dispatch(
            sorcerer, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "fireball",
                    slotLevel = 3,
                    selectedRiderIds = arrayOf("mm-transmuted", "mm-heightened"),
                    transmutedElement = "cold",
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(4, 4, 4, 4, 4, 4, 4, 4)
                )
            )
        )
        assertEquals(32, mmFireball.lastRollOutcome?.totalDamage)
        assertEquals("cold", mmFireball.lastRollOutcome?.damageParts?.firstOrNull()?.damageType)
        assertEquals(3, mmFireball.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used)
        assertTrue(mmFireball.lastRollOutcome?.triggeredEffects?.any { it.contains("Heightened Spell") } == true)

        // Strict SP cap: with only 1 SP left (9/10 used), Heightened Spell (2 SP) is blocked and spends 0 SP!
        val lowSpSorc = sorcerer.copy(resources = arrayOf(CharacterResource(characterId = 702, resourceId = "sorcery-points", usedUses = 9)))
        val blockedMm = GameEngine.dispatch(
            lowSpSorc, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell",
                    targetId = "fireball",
                    slotLevel = 3,
                    selectedRiderIds = arrayOf("mm-heightened"),
                    diceMode = "PHYSICAL",
                    physicalDamageRolls = arrayOf(3, 3, 3, 3, 3, 3, 3, 3)
                )
            )
        )
        assertEquals(9, blockedMm.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used) // Unchanged!
        assertTrue(blockedMm.lastRollOutcome?.triggeredEffects?.any { it.contains("Insufficient Sorcery Points") } == true)

        // Extended Spell on Concentration Haste -> grants ADVANTAGE on Concentration CON Save!
        val extHaste = GameEngine.dispatch(
            sorcerer, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "haste", slotLevel = 3, selectedRiderIds = arrayOf("mm-extended"))
            )
        )
        val concSave = RollResolver.executeRoll(
            extHaste.sheet,
            RollRequest(rollType = "concentration_save", targetId = "con", targetAcOrDc = 10, diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 15))
        )
        assertEquals("ADVANTAGE", concSave.advantageMode)
        assertEquals(15, concSave.chosenD20)

        // 3. Rogue Lv 14 (7d6 Sneak Attack, max 2 Cunning/Devious effects) & Rogue Lv 5 (3d6 Sneak Attack, max 1 effect)
        val rogue14 = Character(
            id = 703, name = "Vex", raceId = "human", level = 14, dex = 20, con = 14, hpCurrent = 100, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 703, classId = "rogue", level = 14, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 703, itemId = "shortsword", equipped = true, item = shortsword))
        )
        val r14Hit = RollResolver.executeRoll(
            GameEngine.resolve(rogue14, catalog),
            RollRequest(
                rollType = "weapon_attack",
                targetId = "shortsword",
                selectedRiderIds = arrayOf("rider-sneak-attack"),
                cunningStrikeIds = arrayOf("cunning-trip", "devious-daze"), // -1d6 -2d6 = -3d6 -> 4d6 Sneak Attack!
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(14),
                physicalDamageRolls = arrayOf(5, 4, 4, 4, 4) // 1d6(5)+5 weapon + 4d6(16) sneak = 26
            )
        )
        val r14SneakPart = r14Hit.damageParts.first { it.source.contains("Sneak Attack") }
        assertEquals("4d6", r14SneakPart.diceFormula)
        assertEquals(16, r14SneakPart.subtotal)
        assertTrue(r14Hit.triggeredEffects.any { it.contains("Trip") && it.contains("DC 18") })
        assertTrue(r14Hit.triggeredEffects.any { it.contains("Daze") && it.contains("DC 18") })

        val rogue5 = rogue14.copy(
            id = 704, level = 5,
            classes = arrayOf(CharacterClass(characterId = 704, classId = "rogue", level = 5, hitDie = 8))
        )
        val r5Hit = RollResolver.executeRoll(
            GameEngine.resolve(rogue5, catalog),
            RollRequest(
                rollType = "weapon_attack",
                targetId = "shortsword",
                selectedRiderIds = arrayOf("rider-sneak-attack"),
                cunningStrikeIds = arrayOf("cunning-trip", "cunning-poison"), // Max 1 effect at Lv 5 -> only Trip (-1d6 -> 2d6)!
                diceMode = "PHYSICAL",
                physicalD20Rolls = arrayOf(14),
                physicalDamageRolls = arrayOf(4, 5, 5)
            )
        )
        val r5SneakPart = r5Hit.damageParts.first { it.source.contains("Sneak Attack") }
        assertEquals("2d6", r5SneakPart.diceFormula)
        assertTrue(r5Hit.triggeredEffects.any { it.contains("Trip") })
        assertFalse(r5Hit.triggeredEffects.any { it.contains("Poison") })
    }

    @Test
    fun testBatch5AllSubclassSignatureMechanics() {
        val barbClass = RuleClass(id = "barbarian", name = "Barbarian", hitDie = 12, savingThrows = arrayOf("STR", "CON"))
        val monkClass = RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"))
        val palClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
        val sorcClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val wizClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full")
        val clerClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), weaponProficiencies = arrayOf("Simple"), spellcastingAbility = "WIS", spellcastingType = "full")
        val bardClass = RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")

        val resources = arrayOf(
            RuleResource(id = "rage", name = "Rage", rechargeOn = "long", maxFormula = "rage", classId = "barbarian", unlockLevel = 1),
            RuleResource(id = "ki-points", name = "Focus Points", rechargeOn = "short", maxFormula = "level", classId = "monk", unlockLevel = 2),
            RuleResource(id = "channel-divinity-paladin", name = "Channel Divinity", rechargeOn = "short", maxFormula = "channel_divinity_paladin", classId = "paladin", unlockLevel = 3),
            RuleResource(id = "channel-divinity-cleric", name = "Channel Divinity", rechargeOn = "short", maxFormula = "channel_divinity_cleric", classId = "cleric", unlockLevel = 2),
            RuleResource(id = "psionic-energy-dice-rogue", name = "Psionic Energy Dice", rechargeOn = "long", maxFormula = "psionic_energy_dice", classId = "rogue", subclassId = "rogue-soulknife", unlockLevel = 3),
            RuleResource(id = "sorcery-points", name = "Sorcery Points", rechargeOn = "long", maxFormula = "level", classId = "sorcerer", unlockLevel = 2),
            RuleResource(id = "steps-of-the-fey", name = "Steps of the Fey", rechargeOn = "long", maxFormula = "cha_mod", classId = "warlock", subclassId = "warlock-archfey", unlockLevel = 3),
            RuleResource(id = "bardic-inspiration", name = "Bardic Inspiration", rechargeOn = "long", maxFormula = "cha_mod", classId = "bard", unlockLevel = 1)
        )
        val shieldSpell = Spell(id = "shield", name = "Shield", level = 1, school = "Abjuration", classes = arrayOf("wizard"), mechanics = SpellMechanics(actionType = "buff"))
        val phantasmalForce = Spell(id = "phantasmal-force", name = "Phantasmal Force", level = 2, school = "Illusion", range = "60 feet", classes = arrayOf("wizard"), mechanics = SpellMechanics(actionType = "save", saveAbility = "INT", damage = arrayOf(SpellDamagePart("2d8", "psychic"))))
        val minorIllusion = Spell(id = "minor-illusion", name = "Minor Illusion", level = 0, school = "Illusion", castingTime = "1 Action", range = "30 feet", classes = arrayOf("wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val summonBeast = Spell(id = "summon-beast", name = "Summon Beast", level = 2, school = "Conjuration", range = "90 feet", isConcentration = true, classes = arrayOf("druid", "ranger"), mechanics = SpellMechanics(actionType = "utility"))
        val summonFey = Spell(id = "summon-fey", name = "Summon Fey", level = 3, school = "Conjuration", range = "90 feet", isConcentration = true, classes = arrayOf("druid", "ranger", "warlock", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val magicRing1 = Item(id = "ring-1", name = "Ring 1", type = "Ring", category = "wondrous", requiresAttunement = true)
        val magicRing2 = Item(id = "ring-2", name = "Ring 2", type = "Ring", category = "wondrous", requiresAttunement = true)
        val magicRing3 = Item(id = "ring-3", name = "Ring 3", type = "Ring", category = "wondrous", requiresAttunement = true)
        val magicRing4 = Item(id = "ring-4", name = "Ring 4", type = "Ring", category = "wondrous", requiresAttunement = true)
        val mace = Item(id = "mace", name = "Mace", type = "Simple Melee Weapon", category = "weapon", damageDice = "1d6", damageType = "bludgeoning")

        val catalog = RulesCatalog(
            classes = arrayOf(barbClass, monkClass, palClass, rogueClass, sorcClass, warlockClass, wizClass, clerClass, bardClass),
            resources = resources,
            items = arrayOf(magicRing1, magicRing2, magicRing3, magicRing4, mace),
            spells = arrayOf(shieldSpell, phantasmalForce, minorIllusion, summonBeast, summonFey)
        )

        // 1. Wild Heart (Bear) halves Fire while Raging, does NOT halve Psychic; World Tree grants Barbarian Level Temp HP on Rage!
        val wildHeart = Character(
            id = 801, name = "Karlach", raceId = "human", level = 5, str = 18, con = 14, hpCurrent = 45, hpMax = 55,
            classes = arrayOf(CharacterClass(characterId = 801, classId = "barbarian", subclassId = "barbarian-wildheart", level = 5, hitDie = 12)),
            conditions = arrayOf(CharacterCondition(id = 1, characterId = 801, conditionId = "raging", conditionName = "Raging"))
        )
        val fireHit = GameEngine.dispatch(wildHeart, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "fire"))
        assertEquals(35, fireHit.character.hpCurrent) // 20 halved to 10!
        val psyHit = GameEngine.dispatch(wildHeart, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "psychic"))
        assertEquals(25, psyHit.character.hpCurrent) // Full 20!

        val worldTree = Character(
            id = 802, name = "Yggdrasil", raceId = "human", level = 6, str = 18, con = 14, hpCurrent = 60, hpMax = 60,
            classes = arrayOf(CharacterClass(characterId = 802, classId = "barbarian", subclassId = "barbarian-worldtree", level = 6, hitDie = 12))
        )
        val wtRage = GameEngine.dispatch(worldTree, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "rage"))
        assertEquals(6, wtRage.character.tempHp) // Temp HP = Barbarian Level (6)!
        assertTrue(wtRage.sheet.actions.any { it.id == "world-tree-vitality" })

        // 2. Monks: Open Hand (Technique + Wholeness of Body heal), Shadow (+60 ft. Darkvision), Elements (15 ft. reach + element cycle)
        val ohMonk = Character(
            id = 803, name = "Lee", raceId = "human", level = 6, dex = 18, wis = 16, con = 14, hpCurrent = 20, hpMax = 51,
            classes = arrayOf(CharacterClass(characterId = 803, classId = "monk", subclassId = "monk-openhand", level = 6, hitDie = 8))
        )
        val ohFlurry = GameEngine.dispatch(
            ohMonk, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "monk-flurry-of-blows", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15, 15), physicalDamageRolls = arrayOf(5, 5)))
        )
        assertTrue(ohFlurry.lastRollOutcome?.triggeredEffects?.any { it.contains("Open Hand Technique") } == true)
        val ohHeal = GameEngine.dispatch(ohMonk, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "wholeness-of-body"))
        assertTrue((ohHeal.lastRollOutcome?.totalHealing ?: 0) in 4..11) // 1d8 + 3 WIS
        assertEquals(20 + (ohHeal.lastRollOutcome?.totalHealing ?: 0), ohHeal.character.hpCurrent)

        val shadowMonk = ohMonk.copy(id = 804, classes = arrayOf(CharacterClass(characterId = 804, classId = "monk", subclassId = "monk-shadow", level = 6, hitDie = 8)))
        assertEquals(60, GameEngine.resolve(shadowMonk, catalog).combatStats.darkvision)

        val elemMonk = ohMonk.copy(id = 805, classes = arrayOf(CharacterClass(characterId = 805, classId = "monk", subclassId = "monk-elements", level = 6, hitDie = 8)))
        val elemOn = GameEngine.dispatch(elemMonk, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "ki-points", textValue = "elemental-attunement"))
        val elemUnarmed = elemOn.sheet.actions.first { it.id == "unarmed-strike" }
        assertEquals("15 ft.", elemUnarmed.range)
        assertEquals("fire", elemUnarmed.damageType)
        val elemCold = GameEngine.dispatch(elemOn.character, catalog, GameCommandPayload(type = "SWITCH_EFFECT_VARIANT", targetId = "elemental-attunement", textValue = "cold"))
        assertEquals("cold", elemCold.sheet.actions.first { it.id == "unarmed-strike" }.damageType)

        // 3. Paladins: Ancients Lv 7 Aura of Warding (halves Radiant/Necrotic/Psychic) & Glory Lv 7 (+10 ft. Speed & Inspiring Smite)
        val ancientsPal = Character(
            id = 806, name = "Sylvanus", raceId = "human", level = 7, str = 16, cha = 16, con = 14, hpCurrent = 60, hpMax = 66,
            classes = arrayOf(CharacterClass(characterId = 806, classId = "paladin", subclassId = "paladin-ancients", level = 7, hitDie = 10))
        )
        val radHit = GameEngine.dispatch(ancientsPal, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "radiant"))
        assertEquals(50, radHit.character.hpCurrent) // Halved to 10!

        val gloryPal = ancientsPal.copy(id = 807, classes = arrayOf(CharacterClass(characterId = 807, classId = "paladin", subclassId = "paladin-glory", level = 7, hitDie = 10)))
        assertEquals(40, GameEngine.resolve(gloryPal, catalog).combatStats.speed) // 30 + 10 Aura of Alacrity!
        val gloryCd = GameEngine.dispatch(gloryPal, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "channel-divinity-paladin"))
        assertTrue(gloryCd.character.tempHp in 9..23) // 2d8 + 7

        // 4. Rogues: Soulknife Psychic Blades + Psi-Bolstered Knack; Thief Lv 13 4th Attunement Slot!
        val soulknife = Character(
            id = 808, name = "Psylocke", raceId = "human", level = 5, dex = 18, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 808, classId = "rogue", subclassId = "rogue-soulknife", level = 5, hitDie = 8))
        )
        val skSheet = GameEngine.resolve(soulknife, catalog)
        assertTrue(skSheet.actions.any { it.id == "soulknife-psychic-blade" && it.baseDamageDice == "1d6" && it.damageType == "psychic" })
        assertTrue(skSheet.actions.any { it.id == "soulknife-psychic-blade:offhand" && it.baseDamageDice == "1d4" })
        assertTrue(skSheet.availableRiders.any { it.id == "rider-psi-bolstered-knack" && it.dice == "1d8" })

        val thief13 = Character(
            id = 809, name = "Garrett", raceId = "human", level = 13, dex = 20, con = 14, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 809, classId = "rogue", subclassId = "rogue-thief", level = 13, hitDie = 8)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 809, itemId = "ring-1", isAttuned = true, item = magicRing1),
                CharacterInventoryItem(id = 2, characterId = 809, itemId = "ring-2", isAttuned = true, item = magicRing2),
                CharacterInventoryItem(id = 3, characterId = 809, itemId = "ring-3", isAttuned = true, item = magicRing3),
                CharacterInventoryItem(id = 4, characterId = 809, itemId = "ring-4", isAttuned = false, item = magicRing4)
            )
        )
        val attune4 = GameEngine.dispatch(thief13, catalog, GameCommandPayload(type = "UPDATE_ITEM_STATE", intValue = 4, boolValue2 = true))
        assertEquals(4, attune4.character.inventory?.count { it.isAttuned }) // 4/4 allowed for Thief Lv 13+!

        // 5. Clockwork Sorcerer (Bastion of Law 3 SP -> 3d8 ward), Archfey (Steps of the Fey 1d10 Temp HP), Fiend (Dark One's Blessing & Luck)
        val clockwork = Character(
            id = 810, name = "Mechanus", raceId = "human", level = 6, cha = 18, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 810, classId = "sorcerer", subclassId = "sorcerer-clockwork", level = 6, hitDie = 6))
        )
        val bastionOn = GameEngine.dispatch(clockwork, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "sorcery-points", amount = 3, textValue = "bastion-of-law"))
        assertEquals(3, bastionOn.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used)
        assertTrue(bastionOn.sheet.actions.any { it.id == "clockwork-bastion-roll" && it.baseDamageDice == "3d8" })
        val bastionRoll = GameEngine.dispatch(
            bastionOn.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "clockwork-bastion-roll", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6, 7)))
        )
        assertEquals(18, bastionRoll.lastRollOutcome?.totalDamage)
        assertFalse(bastionRoll.character.activeModifiers?.any { it.sourceId == "bastion-of-law" } == true)

        val archfey = Character(
            id = 811, name = "Titania", raceId = "human", level = 5, cha = 18, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 811, classId = "warlock", subclassId = "warlock-archfey", level = 5, hitDie = 8))
        )
        val feyStep = GameEngine.dispatch(archfey, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "steps-of-the-fey"))
        assertTrue(feyStep.character.tempHp in 1..10)

        val fiend = Character(
            id = 812, name = "Mephisto", raceId = "human", level = 6, cha = 18, con = 14, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 812, classId = "warlock", subclassId = "warlock-fiend", level = 6, hitDie = 8))
        )
        val dob = GameEngine.dispatch(fiend, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "fiend-dark-ones-blessing")))
        assertEquals(10, dob.character.tempHp) // 4 CHA + 6 Warlock Lv
        val dolSave = GameEngine.dispatch(
            fiend, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "saving_throw", targetId = "con", selectedRiderIds = arrayOf("rider-dark-ones-own-luck"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(10), physicalDamageRolls = arrayOf(8))
            )
        )
        assertEquals(20, dolSave.lastRollOutcome?.totalD20Result) // 10 d20 + 2 CON + 8 Luck

        // 6. Wizards: Abjurer Arcane Ward (absorbs BEFORE Temp HP & HP, recharges on Abjuration), Diviner Portent (rolls on LR & replaces d20!), Illusionist (+60 ft.)
        val abjurer = Character(
            id = 813, name = "Aegis", raceId = "human", level = 5, int = 18, con = 14, hpCurrent = 32, hpMax = 32, tempHp = 5,
            classes = arrayOf(CharacterClass(characterId = 813, classId = "wizard", subclassId = "wizard-abjurer", level = 5, hitDie = 6)),
            spells = arrayOf(CharacterSpell(characterId = 813, spellId = "shield", prepared = true, spell = shieldSpell))
        )
        // Ward max = 2*5 + 4 INT = 14. Take 16 damage -> Ward absorbs 14 (0 left), Temp HP absorbs 2 (3 left), real HP stays 32!
        val abjHit = GameEngine.dispatch(abjurer, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 16, damageType = "fire"))
        assertEquals(0, abjHit.character.proficiencies?.arcaneWardHp)
        assertEquals(3, abjHit.character.tempHp)
        assertEquals(32, abjHit.character.hpCurrent)
        // Cast Level 2 Abjuration (Shield upcast Lvl 2) -> Ward recharges +4 HP (0 -> 4)!
        val abjRecharge = GameEngine.dispatch(
            abjHit.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "shield", slotLevel = 2))
        )
        assertEquals(4, abjRecharge.character.proficiencies?.arcaneWardHp)

        val diviner = Character(
            id = 814, name = "Oracle", raceId = "human", level = 14, int = 18, con = 14, hpCurrent = 80, hpMax = 80,
            classes = arrayOf(CharacterClass(characterId = 814, classId = "wizard", subclassId = "wizard-diviner", level = 14, hitDie = 6)),
            proficiencies = CharacterProficiencies(portentDice = arrayOf(19, 3, 12))
        )
        val portentRoll = GameEngine.dispatch(
            diviner, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "skill", targetId = "arcana", portentDieIndex = 0, advantageMode = "DISADVANTAGE")
            )
        )
        assertEquals(19, portentRoll.lastRollOutcome?.chosenD20) // Replaced d20 with 19!
        assertEquals(2, portentRoll.character.proficiencies?.portentDice?.size) // Consumed index 0 -> [3, 12]
        assertEquals(listOf(19), portentRoll.character.proficiencies?.portentUsedDice?.toList())

        // Manual physical Portent set, external mark-as-used (e.g. ally/enemy), and undo/restore!
        val manualPortent = GameEngine.dispatch(diviner, catalog, GameCommandPayload(type = "SET_PORTENT_DICE", textValue = "20, 2, 14"))
        assertEquals(listOf(20, 2, 14), manualPortent.character.proficiencies?.portentDice?.toList())
        assertEquals(emptyList<Int>(), manualPortent.character.proficiencies?.portentUsedDice?.toList())

        val usedExternal = GameEngine.dispatch(manualPortent.character, catalog, GameCommandPayload(type = "USE_PORTENT_DIE", intValue = 1, textValue = "Enemy WIS Save"))
        assertEquals(listOf(20, 14), usedExternal.character.proficiencies?.portentDice?.toList())
        assertEquals(listOf(2), usedExternal.character.proficiencies?.portentUsedDice?.toList())

        val undoneExternal = GameEngine.dispatch(usedExternal.character, catalog, GameCommandPayload(type = "RESTORE_PORTENT_DIE", intValue = 0))
        assertEquals(listOf(20, 14, 2), undoneExternal.character.proficiencies?.portentDice?.toList())
        assertEquals(emptyList<Int>(), undoneExternal.character.proficiencies?.portentUsedDice?.toList())

        val divRest = GameEngine.dispatch(portentRoll.character, catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(3, divRest.character.proficiencies?.portentDice?.size) // Greater Portent Lv 14+ rolls 3 dice on Long Rest!
        assertEquals(emptyList<Int>(), divRest.character.proficiencies?.portentUsedDice?.toList())

        val illusionist = Character(
            id = 815, name = "Mirage", raceId = "human", level = 10, int = 18, con = 14, hpCurrent = 62, hpMax = 62,
            classes = arrayOf(CharacterClass(characterId = 815, classId = "wizard", subclassId = "wizard-illusionist", level = 10, hitDie = 6)),
            spells = arrayOf(CharacterSpell(characterId = 815, spellId = "phantasmal-force", prepared = true, spell = phantasmalForce))
        )
        val illSheet = GameEngine.resolve(illusionist, catalog)
        assertEquals("120 ft.", illSheet.actions.first { it.id == "phantasmal-force" }.range)
        val miAction = illSheet.actions.first { it.id == "minor-illusion" }
        assertEquals("1 Bonus Action", miAction.castingTime)
        assertEquals("90 ft.", miAction.range)
        assertTrue(illSheet.spellGrantSlots.any { it.selectedSpellId == "summon-beast" && it.grantsFreeCastPerLongRest && !it.freeCastUsed })
        assertTrue(illSheet.spellGrantSlots.any { it.selectedSpellId == "summon-fey" && it.grantsFreeCastPerLongRest && !it.freeCastUsed })
        assertTrue(illSheet.trackedResources.any { it.resource.id == "illusory-self" && it.max == 1 })
        val freeBeastCast = GameEngine.dispatch(
            illusionist, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "summon-beast", useFreeCast = true))
        )
        assertEquals(null, freeBeastCast.lastRollOutcome?.consumedSlotLevel) // 0 spell slots spent!
        assertTrue(freeBeastCast.sheet.spellGrantSlots.first { it.selectedSpellId == "summon-beast" }.freeCastUsed)

        // 7. Clerics & Bards: War Guided Strike (+10), Trickery Invoke Duplicity (Adv), Glamour Mantle (2x Bardic Die), Lore Cutting Words, Dance Bard Unarmed Die
        val warCleric = Character(
            id = 816, name = "Ares", raceId = "human", level = 5, str = 16, wis = 16, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 816, classId = "cleric", subclassId = "cleric-war", level = 5, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 816, itemId = "mace", equipped = true, item = mace))
        )
        val gsAtk = GameEngine.dispatch(
            warCleric, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "weapon_attack", targetId = "mace", selectedRiderIds = arrayOf("rider-guided-strike"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(8), physicalDamageRolls = arrayOf(4))
            )
        )
        assertEquals(24, gsAtk.lastRollOutcome?.totalD20Result) // 8 d20 + 3 STR + 3 PB + 10 Guided Strike!
        assertEquals(1, gsAtk.sheet.trackedResources.first { it.resource.id == "channel-divinity-cleric" }.used)

        val trickeryCleric = warCleric.copy(id = 817, classes = arrayOf(CharacterClass(characterId = 817, classId = "cleric", subclassId = "cleric-trickery", level = 5, hitDie = 8)))
        val dupOn = GameEngine.dispatch(trickeryCleric, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "channel-divinity-cleric"))
        assertTrue(dupOn.sheet.availableRiders.any { it.id == "rider-invoke-duplicity" && it.grantsAdvantage })

        val glamourBard = Character(
            id = 818, name = "Fey", raceId = "human", level = 5, cha = 18, dex = 16, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 818, classId = "bard", subclassId = "bard-glamour", level = 5, hitDie = 8))
        )
        val mantleRes = GameEngine.dispatch(glamourBard, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "bardic-inspiration", textValue = "mantle-of-inspiration"))
        assertTrue(mantleRes.character.tempHp in 2..16) // 2d8 at Lv 5!

        val loreBard = glamourBard.copy(id = 819, classes = arrayOf(CharacterClass(characterId = 819, classId = "bard", subclassId = "bard-lore", level = 5, hitDie = 8)))
        val cwRes = GameEngine.dispatch(
            loreBard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "bard-cutting-words", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(6)))
        )
        assertEquals(6, cwRes.lastRollOutcome?.totalDamage)
        assertEquals(1, cwRes.sheet.trackedResources.first { it.resource.id == "bardic-inspiration" }.used)

        val danceBard = glamourBard.copy(id = 820, classes = arrayOf(CharacterClass(characterId = 820, classId = "bard", subclassId = "bard-dance", level = 5, hitDie = 8)))
        val danceUnarmed = GameEngine.resolve(danceBard, catalog).actions.first { it.id == "unarmed-strike" }
        assertEquals("1d8", danceUnarmed.baseDamageDice)
        assertEquals("DEX", danceUnarmed.attackAbility)
    }

    @Test
    fun testBatch5bHighTierSubclassMechanics() {
        val bardClass = RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val rangerClass = RuleClass(id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"), spellcastingAbility = "WIS", spellcastingType = "half")
        val sorcererClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val druidClass = RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "WIS", spellcastingType = "full")
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full")
        val wizardClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full")
        val barbarianClass = RuleClass(id = "barbarian", name = "Barbarian", hitDie = 12, savingThrows = arrayOf("STR", "CON"))
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val fighterClass = RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))

        val cdClericRes = RuleResource(id = "channel-divinity-cleric", classId = "cleric", name = "Channel Divinity", maxFormula = "2", rechargeOn = "short", unlockLevel = 2)

        val commandSpell = Spell(id = "command", name = "Command", level = 1, school = "Enchantment", classes = arrayOf("bard", "cleric", "paladin"), mechanics = SpellMechanics(actionType = "save", saveAbility = "WIS"))
        val summonFey = Spell(id = "summon-fey", name = "Summon Fey", level = 3, school = "Conjuration", classes = arrayOf("druid", "ranger", "warlock", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val summonDragon = Spell(id = "summon-dragon", name = "Summon Dragon", level = 5, school = "Conjuration", classes = arrayOf("sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val counterspell = Spell(id = "counterspell", name = "Counterspell", level = 3, school = "Abjuration", classes = arrayOf("sorcerer", "warlock", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val dispelMagic = Spell(id = "dispel-magic", name = "Dispel Magic", level = 3, school = "Abjuration", classes = arrayOf("bard", "cleric", "druid", "paladin", "ranger", "sorcerer", "warlock", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val clairvoyance = Spell(id = "clairvoyance", name = "Clairvoyance", level = 3, school = "Divination", classes = arrayOf("bard", "cleric", "sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "utility"))
        val cureWounds = Spell(
            id = "cure-wounds", name = "Cure Wounds", level = 1, school = "Abjuration", classes = arrayOf("cleric"),
            mechanics = SpellMechanics(actionType = "heal", healing = SpellHealingPart(dice = "2d8", addSpellMod = true), upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "2d8"))
        )
        val fireball = Spell(
            id = "fireball", name = "Fireball", level = 3, school = "Evocation", classes = arrayOf("wizard", "sorcerer"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", saveHalfDamage = true, damage = arrayOf(SpellDamagePart(dice = "8d6", type = "fire")))
        )
        val phantasmalForce = Spell(
            id = "phantasmal-force", name = "Phantasmal Force", level = 2, school = "Illusion", classes = arrayOf("warlock", "wizard"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "INT", damage = arrayOf(SpellDamagePart(dice = "2d8", type = "fire")))
        )

        val catalog = RulesCatalog(
            classes = arrayOf(bardClass, rangerClass, sorcererClass, druidClass, clericClass, wizardClass, barbarianClass, warlockClass, paladinClass, fighterClass),
            resources = arrayOf(cdClericRes),
            spells = arrayOf(commandSpell, summonFey, summonDragon, counterspell, dispelMagic, clairvoyance, cureWounds, fireball, phantasmalForce)
        )

        // 1. Auto-Prepared + 1/LR Free Casts: Glamour Lv 6 Command, Fey Wanderer Lv 11 Summon Fey, Draconic Lv 18 Summon Dragon
        val glamour6 = Character(
            id = 901, name = "Lira", raceId = "human", level = 6, cha = 18, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 901, classId = "bard", subclassId = "bard-glamour", level = 6, hitDie = 8))
        )
        val glamourFreeCast = GameEngine.dispatch(
            glamour6, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "command", useFreeCast = true))
        )
        assertEquals(null, glamourFreeCast.lastRollOutcome?.consumedSlotLevel)
        assertTrue(glamourFreeCast.sheet.spellGrantSlots.first { it.selectedSpellId == "command" }.freeCastUsed)

        val fey11 = Character(
            id = 902, name = "Sylvan", raceId = "human", level = 11, wis = 16, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 902, classId = "ranger", subclassId = "ranger-fey", level = 11, hitDie = 10))
        )
        val feyFreeCast = GameEngine.dispatch(
            fey11, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "summon-fey", useFreeCast = true))
        )
        assertEquals(null, feyFreeCast.lastRollOutcome?.consumedSlotLevel)
        assertTrue(feyFreeCast.sheet.spellGrantSlots.first { it.selectedSpellId == "summon-fey" }.freeCastUsed)

        val draconic18 = Character(
            id = 903, name = "Ignis", raceId = "human", level = 18, cha = 20, hpCurrent = 110, hpMax = 110,
            classes = arrayOf(CharacterClass(characterId = 903, classId = "sorcerer", subclassId = "sorcerer-draconic", level = 18, hitDie = 6))
        )
        val dracFreeCast = GameEngine.dispatch(
            draconic18, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "summon-dragon", useFreeCast = true))
        )
        assertEquals(null, dracFreeCast.lastRollOutcome?.consumedSlotLevel)
        assertTrue(dracFreeCast.sheet.spellGrantSlots.first { it.selectedSpellId == "summon-dragon" }.freeCastUsed)

        // 2. Land Druid Lv 6 Natural Recovery recovers expended spell slots up to ceil(6/2) = 3 levels!
        val landDruid6 = Character(
            id = 904, name = "Moss", raceId = "human", level = 6, wis = 18, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 904, classId = "druid", subclassId = "druid-land", level = 6, hitDie = 8)),
            usedSpellSlots = SpellSlotMap(mapOf("3" to 1, "1" to 2))
        )
        val nrRes = GameEngine.dispatch(landDruid6, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "natural-recovery"))
        assertEquals(0, nrRes.character.usedSpellSlots?.slots?.get("3") ?: 0) // Recovered 1 Level 3 slot (3/3 budget)
        assertEquals(2, nrRes.character.usedSpellSlots?.slots?.get("1") ?: 0) // Level 1 slots untouched
        assertEquals(1, nrRes.sheet.trackedResources.first { it.resource.id == "natural-recovery" }.used)

        // 3. Life Cleric Lv 17: Supreme Healing maximizes healing dice + Blessed Healer note!
        val life17 = Character(
            id = 905, name = "Mercy", raceId = "human", level = 17, wis = 20, hpCurrent = 80, hpMax = 120,
            classes = arrayOf(CharacterClass(characterId = 905, classId = "cleric", subclassId = "cleric-life", level = 17, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 905, spellId = "cure-wounds", prepared = true, spell = cureWounds))
        )
        val cwLife = GameEngine.dispatch(
            life17, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "cure-wounds", slotLevel = 1))
        )
        // 2d8 maxed = 16 + 5 WIS + (2+1) Disciple of Life = 24 HP!
        assertEquals(24, cwLife.lastRollOutcome?.totalHealing)
        assertTrue(cwLife.lastRollOutcome?.triggeredEffects?.any { it.contains("Supreme Healing") } == true)
        assertTrue(cwLife.lastRollOutcome?.triggeredEffects?.any { it.contains("Blessed Healer") } == true)

        // 4. Evoker Lv 14: Overchannel maximizes Fireball 8d6 -> 48 (+5 INT Empowered Evocation = 53) and spends 1 overchannel!
        val evoker14 = Character(
            id = 906, name = "Pyro", raceId = "human", level = 14, int = 20, hpCurrent = 85, hpMax = 85,
            classes = arrayOf(CharacterClass(characterId = 906, classId = "wizard", subclassId = "wizard-evoker", level = 14, hitDie = 6)),
            spells = arrayOf(CharacterSpell(characterId = 906, spellId = "fireball", prepared = true, spell = fireball))
        )
        val ocRes = GameEngine.dispatch(
            evoker14, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "fireball", slotLevel = 3, selectedRiderIds = arrayOf("rider-overchannel"))
            )
        )
        assertEquals(53, ocRes.lastRollOutcome?.totalDamage) // 8*6=48 maxed dice + 5 INT Empowered Evocation!
        assertEquals(1, ocRes.sheet.trackedResources.first { it.resource.id == "overchannel" }.used)
        assertTrue(ocRes.lastRollOutcome?.triggeredEffects?.any { it.contains("Overchannel (Evoker Lv 14+)") } == true)

        // 5. Light Cleric Lv 3: Radiance of the Dawn deals 2d10 + 3 Radiant & spends 1 Channel Divinity!
        val light3 = Character(
            id = 907, name = "Sol", raceId = "human", level = 3, wis = 16, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 907, classId = "cleric", subclassId = "cleric-light", level = 3, hitDie = 8))
        )
        val rodRes = GameEngine.dispatch(
            light3, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "feature", targetId = "light-radiance-of-the-dawn", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(7, 8))
            )
        )
        assertEquals(18, rodRes.lastRollOutcome?.totalDamage) // 7 + 8 + 3 Cleric Lv
        assertEquals(1, rodRes.sheet.trackedResources.first { it.resource.id == "channel-divinity-cleric" }.used)

        // 6. Zealot Barbarian Lv 6: Warrior of the Gods (max 5 d12s) -> spend 2 rolls 2d12 and heals HP!
        val zealot6 = Character(
            id = 908, name = "Valkyrie", raceId = "human", level = 6, str = 18, con = 16, hpCurrent = 30, hpMax = 65,
            classes = arrayOf(CharacterClass(characterId = 908, classId = "barbarian", subclassId = "barbarian-zealot", level = 6, hitDie = 12))
        )
        val wgUse = GameEngine.dispatch(zealot6, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "warrior-of-the-gods", amount = 2))
        val wgTracked = wgUse.sheet.trackedResources.first { it.resource.id == "warrior-of-the-gods" }
        assertEquals(5, wgTracked.max)
        assertEquals(2, wgTracked.used)
        assertTrue((wgUse.lastRollOutcome?.totalHealing ?: 0) in 2..24)
        assertEquals(30 + (wgUse.lastRollOutcome?.totalHealing ?: 0), wgUse.character.hpCurrent)

        // 7. Stars Druid Lv 14: Full of Stars halves physical dmg while in Starry Form + Cosmic Omen adds +1d6!
        val stars14 = Character(
            id = 909, name = "Astra", raceId = "human", level = 14, wis = 20, con = 14, hpCurrent = 100, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 909, classId = "druid", subclassId = "druid-stars", level = 14, hitDie = 8)),
            proficiencies = CharacterProficiencies(activeCompanionId = "starry-archer")
        )
        val starsHit = GameEngine.dispatch(stars14, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "slashing"))
        assertEquals(90, starsHit.character.hpCurrent) // Full of Stars halved 20 -> 10!
        val cosmicRoll = GameEngine.dispatch(
            stars14, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "skill", targetId = "perception", selectedRiderIds = arrayOf("rider-cosmic-omen"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(10), physicalDamageRolls = arrayOf(5))
            )
        )
        assertEquals(20, cosmicRoll.lastRollOutcome?.totalD20Result) // 10 d20 + 5 WIS + 5 Cosmic Omen d6
        assertEquals(1, cosmicRoll.sheet.trackedResources.first { it.resource.id == "cosmic-omen" }.used)

        // 8. GOO Warlock Lv 3: Psychic Spells converts Enchantment/Illusion spell damage to Psychic!
        val goo3 = Character(
            id = 910, name = "Vex", raceId = "human", level = 3, cha = 16, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 910, classId = "warlock", subclassId = "warlock-greatoldone", level = 3, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 910, spellId = "phantasmal-force", prepared = true, spell = phantasmalForce))
        )
        val gooCast = GameEngine.dispatch(
            goo3, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "phantasmal-force", usePactSlot = true, selectedRiderIds = arrayOf("rider-goo-psychic-spells"), diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6))
            )
        )
        assertEquals("psychic", gooCast.lastRollOutcome?.damageParts?.first()?.damageType)
        assertTrue(gooCast.lastRollOutcome?.triggeredEffects?.any { it.contains("Psychic Spells") } == true)

        // 9. Ancients Paladin Lv 15: Undying Sentinel drops to min(hpMax, 3*15=45) instead of 0 HP (1/LR)!
        val ancients15 = Character(
            id = 911, name = "Gawain", raceId = "human", level = 15, cha = 18, con = 16, hpCurrent = 20, hpMax = 135,
            classes = arrayOf(CharacterClass(characterId = 911, classId = "paladin", subclassId = "paladin-ancients", level = 15, hitDie = 10))
        )
        val undyingHit = GameEngine.dispatch(ancients15, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 30, damageType = "slashing"))
        assertEquals(45, undyingHit.character.hpCurrent)
        assertEquals(1, undyingHit.character.usedSpellSlots?.slots?.get("free:undying-sentinel"))
        // Second lethal hit drops to 0 HP (1/LR already used!)
        val secondHit = GameEngine.dispatch(undyingHit.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 50, damageType = "slashing"))
        assertEquals(0, secondHit.character.hpCurrent)

        // 10. Champion Fighter Lv 18: Survivor Death Save Adv (18 -> Nat 20 recovery) & Bloodied Start-of-Turn 5+CON Heal!
        val champ18 = Character(
            id = 912, name = "Leonidas", raceId = "human", level = 18, str = 20, con = 18, hpCurrent = 50, hpMax = 180,
            classes = arrayOf(CharacterClass(characterId = 912, classId = "fighter", subclassId = "fighter-champion", level = 18, hitDie = 10))
        )
        val champDeathSave = GameEngine.dispatch(
            champ18.copy(hpCurrent = 0), catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "death_save", targetId = "death_save", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 18))
            )
        )
        assertEquals("ADVANTAGE", champDeathSave.lastRollOutcome?.advantageMode)
        assertTrue(champDeathSave.lastRollOutcome?.isCriticalHit == true) // 18 counts as Nat 20 for Champion Lv 18!
        assertEquals(1, champDeathSave.character.hpCurrent)
        val champHeal = GameEngine.dispatch(
            champ18, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "champion-survivor-heal"))
        )
        assertEquals(9, champHeal.lastRollOutcome?.totalHealing) // 5 + 4 CON
        assertEquals(59, champHeal.character.hpCurrent)

        // 11. Celestial Warlock Lv 14: Searing Vengeance restores ½ Max HP + 2d8+CHA Radiant AoE (1/LR)!
        val cel14 = Character(
            id = 913, name = "Seraph", raceId = "human", level = 14, cha = 20, con = 14, hpCurrent = 0, hpMax = 101,
            classes = arrayOf(CharacterClass(characterId = 913, classId = "warlock", subclassId = "warlock-celestial", level = 14, hitDie = 8)),
            conditions = arrayOf(CharacterCondition(characterId = 913, conditionId = "unconscious"))
        )
        val svUse = GameEngine.dispatch(
            cel14, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "feature", targetId = "celestial-searing-vengeance", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(6, 7))
            )
        )
        assertEquals(50, svUse.lastRollOutcome?.totalHealing)
        assertEquals(50, svUse.character.hpCurrent) // Revived to ½ Max HP!
        assertEquals(18, svUse.lastRollOutcome?.totalDamage) // 6 + 7 + 5 CHA Radiant AoE
        assertFalse(svUse.character.conditions?.any { it.conditionId == "unconscious" } == true)
        // Second use blocked until Long Rest!
        val svBlocked = GameEngine.dispatch(
            svUse.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "celestial-searing-vengeance"))
        )
        assertEquals(false, svBlocked.lastRollOutcome?.isSuccess)

        // 12. Refund Heads-Ups ONLY: Diviner Lv 6 Expert Divination (no auto-refund!) & Abjurer Lv 10 Spell Breaker!
        val diviner6 = Character(
            id = 914, name = "Seer", raceId = "human", level = 6, int = 18, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 914, classId = "wizard", subclassId = "wizard-diviner", level = 6, hitDie = 6)),
            usedSpellSlots = SpellSlotMap(mapOf("2" to 1)),
            spells = arrayOf(CharacterSpell(characterId = 914, spellId = "clairvoyance", prepared = true, spell = clairvoyance))
        )
        val divCast = GameEngine.dispatch(
            diviner6, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "clairvoyance", slotLevel = 3))
        )
        assertTrue(divCast.lastRollOutcome?.triggeredEffects?.any { it.contains("Expert Divination (Heads-Up)") && it.contains("Level 2") } == true)
        assertEquals(1, divCast.character.usedSpellSlots?.slots?.get("3") ?: 0)
        assertEquals(1, divCast.character.usedSpellSlots?.slots?.get("2") ?: 0) // NOT auto-refunded!

        val abjurer10 = Character(
            id = 915, name = "Aegis", raceId = "human", level = 10, int = 18, hpCurrent = 62, hpMax = 62,
            classes = arrayOf(CharacterClass(characterId = 915, classId = "wizard", subclassId = "wizard-abjurer", level = 10, hitDie = 6))
        )
        val abjSheet = GameEngine.resolve(abjurer10, catalog)
        assertTrue(abjSheet.knownSpells.any { it.spell.id == "counterspell" && it.alwaysPrepared })
        assertTrue(abjSheet.knownSpells.any { it.spell.id == "dispel-magic" && it.alwaysPrepared })
        val abjCounter = GameEngine.dispatch(
            abjurer10, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "counterspell", slotLevel = 3))
        )
        assertTrue(abjCounter.lastRollOutcome?.triggeredEffects?.any { it.contains("Spell Breaker (Heads-Up)") } == true)
    }

    @Test
    fun testBatch6FeatsAndAllEpicBoons() {
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10,
            savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6,
            savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full"
        )
        val warhammer = Item(id = "warhammer", name = "Warhammer", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d8", damageType = "bludgeoning")
        val longbow = Item(id = "longbow", name = "Longbow", type = "Martial Ranged Weapon", category = "weapon", damageDice = "1d8", damageType = "piercing", properties = arrayOf("Ammunition", "Heavy", "Two-Handed"))
        val cureWounds = Spell(
            id = "cure-wounds", name = "Cure Wounds", level = 1, school = "Abjuration", classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "heal", healing = SpellHealingPart(dice = "2d8", addSpellMod = true))
        )
        val scorchingRay = Spell(
            id = "scorching-ray", name = "Scorching Ray", level = 2, school = "Evocation", classes = arrayOf("wizard"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart(dice = "6d6", type = "fire")))
        )
        val catalog = RulesCatalog(
            classes = arrayOf(fighterClass, wizardClass),
            items = arrayOf(warhammer, longbow),
            spells = arrayOf(cureWounds, scorchingRay)
        )

        // 1. 7A & 7B: Interception, Musician (3 instruments), Crafter (3 tools), Crusher, Mage Slayer, Inspiring Leader, Chef, Sharpshooter, Skulker, Sentinel, Grappler, Actor, Athlete
        val featHero = Character(
            id = 1001, name = "Roland", raceId = "human", level = 9, str = 18, dex = 16, con = 14, wis = 16, cha = 14, hpCurrent = 60, hpMax = 76,
            classes = arrayOf(CharacterClass(characterId = 1001, classId = "fighter", level = 9, hitDie = 10)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 1001, itemId = "warhammer", equipped = true, item = warhammer),
                CharacterInventoryItem(id = 2, characterId = 1001, itemId = "longbow", equipped = true, item = longbow)
            ),
            feats = arrayOf(
                CharacterFeat(id = "fighting-style-interception", name = "Interception", description = ""),
                CharacterFeat(id = "fighting-style-protection", name = "Protection", description = ""),
                CharacterFeat(id = "musician", name = "Musician", description = ""),
                CharacterFeat(id = "crafter", name = "Crafter", description = ""),
                CharacterFeat(id = "crusher", name = "Crusher", description = ""),
                CharacterFeat(id = "mage-slayer", name = "Mage Slayer", description = ""),
                CharacterFeat(id = "inspiring-leader", name = "Inspiring Leader", description = ""),
                CharacterFeat(id = "chef", name = "Chef", description = ""),
                CharacterFeat(id = "sharpshooter", name = "Sharpshooter", description = ""),
                CharacterFeat(id = "sentinel", name = "Sentinel", description = ""),
                CharacterFeat(id = "grappler", name = "Grappler", description = ""),
                CharacterFeat(id = "skulker", name = "Skulker", description = ""),
                CharacterFeat(id = "actor", name = "Actor", description = ""),
                CharacterFeat(id = "athlete", name = "Athlete", description = "")
            )
        )
        val featSheet = GameEngine.resolve(featHero, catalog)
        assertEquals(3, featSheet.featureChoiceSlots.count { it.slotId.startsWith("feat:musician:instrument:") })
        assertEquals(3, featSheet.featureChoiceSlots.count { it.slotId.startsWith("feat:crafter:tool:") })
        assertTrue(featSheet.activeTriggerMatrix.any { it.id == "feat-skulker" })
        assertTrue(featSheet.activeTriggerMatrix.any { it.id == "feat-sentinel" })
        assertTrue(featSheet.activeTriggerMatrix.any { it.id == "feat-actor" })
        assertTrue(featSheet.activeTriggerMatrix.any { it.id == "feat-athlete" })
        assertTrue(featSheet.actions.first { it.id == "longbow" }.activeTriggers.any { it.contains("Sharpshooter") })

        // Interception Reaction rolls 1d10 + PB (4 at Lv 9)
        val interceptRes = GameEngine.dispatch(
            featHero, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "feat-interception", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(7)))
        )
        assertEquals(11, interceptRes.lastRollOutcome?.totalDamage) // 7 + 4 PB

        // Crusher Critical Hit logs Advantage banner
        val crusherCrit = GameEngine.dispatch(
            featHero, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "warhammer", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(20), physicalDamageRolls = arrayOf(5, 6)))
        )
        assertTrue(crusherCrit.lastRollOutcome?.triggeredEffects?.any { it.contains("Crusher (Critical Hit)") } == true)

        // Mage Slayer Guarded Mind: auto-succeeds failed WIS save & spends 1/SR; preserves charge on STR save!
        val guardedWis = GameEngine.dispatch(
            featHero, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "saving_throw", targetId = "wis", targetAcOrDc = 25, selectedRiderIds = arrayOf("rider-guarded-mind"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2)))
        )
        assertEquals(true, guardedWis.lastRollOutcome?.isSuccess)
        assertEquals(1, guardedWis.sheet.trackedResources.first { it.resource.id == "mage-slayer-guarded-mind" }.used)
        val guardedStr = GameEngine.dispatch(
            featHero, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "saving_throw", targetId = "str", targetAcOrDc = 25, selectedRiderIds = arrayOf("rider-guarded-mind"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2)))
        )
        assertEquals(false, guardedStr.lastRollOutcome?.isSuccess)
        assertEquals(0, guardedStr.sheet.trackedResources.first { it.resource.id == "mage-slayer-guarded-mind" }.used)

        // Inspiring Leader (+9 Lv + 3 WIS = +12 Temp HP) & Chef Treat (+4 PB Temp HP)
        val ilRes = GameEngine.dispatch(featHero, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "inspiring-leader-bolster"))
        assertEquals(12, ilRes.character.tempHp)
        val chefRes = GameEngine.dispatch(featHero, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "chef-treats"))
        assertEquals(4, chefRes.character.tempHp)

        // 2. 7C: All 11 Epic Boons (Lv 19 Fighter/Wizard test heroes)
        val epicFighter = Character(
            id = 1002, name = "Aurelius", raceId = "human", level = 19, str = 20, dex = 16, con = 18, hpCurrent = 100, hpMax = 200,
            classes = arrayOf(CharacterClass(characterId = 1002, classId = "fighter", level = 19, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 1002, itemId = "warhammer", equipped = true, item = warhammer)),
            conditions = arrayOf(
                CharacterCondition(characterId = 1002, conditionId = "grappled"),
                CharacterCondition(characterId = 1002, conditionId = "restrained")
            ),
            proficiencies = CharacterProficiencies(
                featureChoices = mapOf(
                    "feat:boon-energy-resistance:1" to "boon-res:fire",
                    "feat:boon-energy-resistance:2" to "boon-res:lightning"
                )
            ),
            feats = arrayOf(
                CharacterFeat(id = "boon-combat-prowess", name = "Boon of Combat Prowess", description = ""),
                CharacterFeat(id = "boon-dimensional-travel", name = "Boon of Dimensional Travel", description = ""),
                CharacterFeat(id = "boon-energy-resistance", name = "Boon of Energy Resistance", description = ""),
                CharacterFeat(id = "boon-fate", name = "Boon of Fate", description = ""),
                CharacterFeat(id = "boon-fortitude", name = "Boon of Fortitude", description = ""),
                CharacterFeat(id = "boon-irresistible-offense", name = "Boon of Irresistible Offense", description = ""),
                CharacterFeat(id = "boon-recovery", name = "Boon of Recovery", description = ""),
                CharacterFeat(id = "boon-speed", name = "Boon of Speed", description = ""),
                CharacterFeat(id = "boon-night-spirit", name = "Boon of the Night Spirit", description = ""),
                CharacterFeat(id = "boon-truesight", name = "Boon of Truesight", description = "")
            )
        )
        val epicSheet = GameEngine.resolve(epicFighter, catalog)
        // Boon of Fortitude (+40 Max HP): Lv 19 Fighter (10 + 18*6 = 118) + 19*4 CON (76) + 40 = 234!
        assertEquals(234, epicSheet.character.hpMax)
        assertTrue(epicSheet.activeTriggerMatrix.any { it.id == "epic-boon-truesight" })
        assertTrue(epicSheet.activeTriggerMatrix.any { it.id == "epic-boon-dimensional-travel" })

        // Boon of Speed (+30 ft.) & Escape Artist (strips grappled & restrained so speed jumps from 0 -> 60!)
        assertEquals(0, epicSheet.combatStats.speed) // Grappled/Restrained
        val escapeRes = GameEngine.dispatch(
            epicFighter, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "boon-escape-artist"))
        )
        assertEquals(60, escapeRes.sheet.combatStats.speed) // 30 base + 30 Boon of Speed!
        assertTrue(escapeRes.character.conditions?.isEmpty() == true)

        // Boon of Combat Prowess flips missed attack (d20=2 vs AC 25) into Hit and rolls weapon damage!
        val prowessHit = GameEngine.dispatch(
            escapeRes.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "weapon_attack", targetId = "warhammer", targetAcOrDc = 25, selectedRiderIds = arrayOf("rider-boon-combat-prowess"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2), physicalDamageRolls = arrayOf(6))
            )
        )
        assertEquals(true, prowessHit.lastRollOutcome?.isSuccess)
        assertEquals(11, prowessHit.lastRollOutcome?.totalDamage) // 6 + 5 STR

        // Boon of Irresistible Offense adds +20 (STR score) on Natural 20 attack!
        val irOffCrit = GameEngine.dispatch(
            escapeRes.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "weapon_attack", targetId = "warhammer", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(20), physicalDamageRolls = arrayOf(5, 6))
            )
        )
        assertEquals(36, irOffCrit.lastRollOutcome?.totalDamage) // (5+6+5 STR) + 20 STR score!

        // Boon of Fate adds +2d4 to D20 Test & consumes boon-fate
        val fateRoll = GameEngine.dispatch(
            escapeRes.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "skill", targetId = "athletics", selectedRiderIds = arrayOf("rider-boon-fate"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(10), physicalDamageRolls = arrayOf(3, 4))
            )
        )
        assertEquals(22, fateRoll.lastRollOutcome?.totalD20Result) // 10 d20 + 5 STR + (3+4) 2d4
        assertEquals(1, fateRoll.sheet.trackedResources.first { it.resource.id == "boon-fate" }.used)

        // Boon of Energy Resistance halves Fire & Lightning damage
        val fireHit = GameEngine.dispatch(escapeRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "fire"))
        assertEquals(90, fireHit.character.hpCurrent) // Halved 20 -> 10!

        // Boon of the Night Spirit Shadowy Form toggles resistance to Slashing (halved) but NOT Radiant (full)
        val shadowOn = GameEngine.dispatch(escapeRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "boon-shadowy-form")))
        val shadowSlash = GameEngine.dispatch(shadowOn.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "slashing"))
        assertEquals(90, shadowSlash.character.hpCurrent) // Halved 20 -> 10
        val shadowRad = GameEngine.dispatch(shadowOn.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "radiant"))
        assertEquals(80, shadowRad.character.hpCurrent) // Full 20 Radiant!

        // Boon of Fortitude adds +4 CON mod bonus healing on HEAL & Hit Die!
        val bfHeal = GameEngine.dispatch(escapeRes.character, catalog, GameCommandPayload(type = "HEAL", amount = 10))
        assertEquals(114, bfHeal.character.hpCurrent) // 100 + 10 + 4 CON!

        // Boon of Recovery: Last Stand revives to ½ Max HP (234 / 2 = 117) on dropping to 0 HP (1/LR) + Recover Vitality 3d10 heal!
        val lastStand = GameEngine.dispatch(escapeRes.character.copy(hpCurrent = 20), catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 40, damageType = "necrotic"))
        assertEquals(117, lastStand.character.hpCurrent)
        assertEquals(1, lastStand.character.usedSpellSlots?.slots?.get("free:boon-recovery"))
        val poolUse = GameEngine.dispatch(lastStand.character, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "boon-recovery-pool", amount = 3))
        assertEquals(3, poolUse.sheet.trackedResources.first { it.resource.id == "boon-recovery-pool" }.used)
        assertTrue((poolUse.lastRollOutcome?.totalHealing ?: 0) in 7..34) // 3d10 (3..30) + 4 CON Fortitude!

        // Boon of Spell Recall: Lv 19 Wizard casting Lv 2 spell logs heads-up banner WITHOUT auto-mutating slots!
        val epicWizard = Character(
            id = 1003, name = "Elminster", raceId = "human", level = 19, int = 20, con = 16, hpCurrent = 80, hpMax = 150,
            classes = arrayOf(CharacterClass(characterId = 1003, classId = "wizard", level = 19, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(characterId = 1003, spellId = "scorching-ray", prepared = true, spell = scorchingRay),
                CharacterSpell(characterId = 1003, spellId = "cure-wounds", prepared = true, spell = cureWounds)
            ),
            feats = arrayOf(
                CharacterFeat(id = "boon-spell-recall", name = "Boon of Spell Recall", description = ""),
                CharacterFeat(id = "boon-fortitude", name = "Boon of Fortitude", description = "")
            )
        )
        val recallCast = GameEngine.dispatch(
            epicWizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "scorching-ray", slotLevel = 2))
        )
        assertTrue(recallCast.lastRollOutcome?.triggeredEffects?.any { it.contains("Boon of Spell Recall") } == true)
        assertEquals(1, recallCast.character.usedSpellSlots?.slots?.get("2") ?: 0) // Heads-up only — slot NOT auto-mutated!
        val cwBf = GameEngine.dispatch(
            epicWizard, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "cure-wounds", slotLevel = 1, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4, 5)))
        )
        assertEquals(17, cwBf.lastRollOutcome?.totalHealing) // 4 + 5 + 5 INT + 3 CON Boon of Fortitude!
    }

    @Test
    fun testBatch7SpeciesTraitsMagicItemsAndAmmo() {
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10,
            savingThrows = arrayOf("STR", "CON"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val giantAncestryRes = RuleResource(
            id = "giant-ancestry", sourceType = "species", sourceId = "goliath",
            name = "Giant Ancestry", maxFormula = "proficiency", rechargeOn = "long", unlockLevel = 1
        )
        val celestialRevRes = RuleResource(
            id = "celestial-revelation", sourceType = "species", sourceId = "aasimar",
            name = "Celestial Revelation", maxFormula = "1", rechargeOn = "long", unlockLevel = 3
        )
        val magicMissile = Spell(
            id = "magic-missile", name = "Magic Missile", level = 1, school = "Evocation",
            classes = arrayOf("wizard"),
            mechanics = SpellMechanics(
                actionType = "auto_damage",
                damage = arrayOf(SpellDamagePart(dice = "3d4", flatBonus = 3, type = "force")),
                upcast = SpellUpcastRule(perSlotLevel = 1, bonusDice = "1d4", bonusFlat = 1)
            )
        )
        val longsword = Item(id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "1d8", damageType = "slashing")
        val longbow = Item(id = "longbow", name = "Longbow", type = "Martial Ranged Weapon", category = "weapon", damageDice = "1d8", damageType = "piercing", properties = arrayOf("Ammunition", "Heavy", "Two-Handed"))
        val arrows = Item(id = "arrows", name = "Arrows", type = "Ammunition", category = "ammunition")
        val wandMm = Item(
            id = "wand-magic-missiles", name = "Wand of Magic Missiles", type = "Wondrous Item", category = "magic_item",
            isMagical = true, requiresAttunement = true, uses = 7, usesMax = 7
        ) // Intentionally null mechanics to test BOTH legacy fallback AND variable charge upcasting!
        val armorVuln = Item(
            id = "armor-vulnerability", name = "Ornate Plate Armor", trueName = "Armor of Vulnerability",
            type = "Heavy Armor", category = "armor", armorClass = 18, isMagical = true, isCursed = true, requiresAttunement = true,
            mechanics = ItemMechanics(resistances = arrayOf("slashing"), vulnerabilities = arrayOf("bludgeoning", "piercing"))
        )
        val catalog = RulesCatalog(
            classes = arrayOf(fighterClass),
            resources = arrayOf(giantAncestryRes, celestialRevRes),
            items = arrayOf(longsword, longbow, arrows, wandMm, armorVuln),
            spells = arrayOf(magicMissile)
        )

        // 1. Goliath: Stone's Endurance (1d12+CON), Storm's Thunder (1d8), Cloud's Jaunt (30 ft.), Hill's Tumble (Prone), & Lv 5+ Large Form (+10 ft., 2x carry, STR check Adv)
        val goliathStone = Character(
            id = 1101, name = "Grog", raceId = "goliath", level = 5, str = 18, con = 16, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 1101, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:goliath:giant-ancestry" to "giant-stone"))
        )
        val seRes = GameEngine.dispatch(
            goliathStone, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "species-stones-endurance", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(9)))
        )
        assertEquals(12, seRes.lastRollOutcome?.totalDamage) // 9 + 3 CON
        assertEquals(1, seRes.sheet.trackedResources.first { it.resource.id == "giant-ancestry" }.used)

        val goliathStorm = goliathStone.copy(
            id = 1102, proficiencies = CharacterProficiencies(featureChoices = mapOf("species:goliath:giant-ancestry" to "giant-storm"))
        )
        val stRes = GameEngine.dispatch(
            goliathStorm, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "species-storms-thunder", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(6)))
        )
        assertEquals(6, stRes.lastRollOutcome?.totalDamage)
        assertEquals(1, stRes.sheet.trackedResources.first { it.resource.id == "giant-ancestry" }.used)

        val goliathCloud = goliathStone.copy(
            id = 1103, proficiencies = CharacterProficiencies(featureChoices = mapOf("species:goliath:giant-ancestry" to "giant-cloud"))
        )
        val cjRes = GameEngine.dispatch(
            goliathCloud, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "species-clouds-jaunt"))
        )
        assertTrue(cjRes.lastRollOutcome?.triggeredEffects?.any { it.contains("Teleported up to 30 ft.") } == true)
        assertEquals(1, cjRes.sheet.trackedResources.first { it.resource.id == "giant-ancestry" }.used)

        val goliathHill = goliathStone.copy(
            id = 1104,
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 1104, itemId = "longsword", equipped = true, item = longsword)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:goliath:giant-ancestry" to "giant-hill"))
        )
        val htRes = GameEngine.dispatch(
            goliathHill, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "weapon_attack", targetId = "longsword", selectedRiderIds = arrayOf("rider-giant-hill"), diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(14), physicalDamageRolls = arrayOf(5))
            )
        )
        assertTrue(htRes.lastRollOutcome?.triggeredEffects?.any { it.contains("Hill's Tumble") } == true)
        assertEquals(1, htRes.sheet.trackedResources.first { it.resource.id == "giant-ancestry" }.used)

        // Goliath Lv 5+ Large Form (+10 ft. Speed, 2x carry stacking with Powerful Build, STR Check Advantage)
        val preLfSheet = GameEngine.resolve(goliathStone, catalog)
        val lfActive = GameEngine.dispatch(goliathStone, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "large-form"))
        assertEquals(preLfSheet.combatStats.speed + 10, lfActive.sheet.combatStats.speed)
        assertEquals(preLfSheet.combatStats.maxCarryWeight * 2.0, lfActive.sheet.combatStats.maxCarryWeight)
        assertEquals("ADVANTAGE", lfActive.sheet.skills.first { it.key == "athletics" }.advantageState)
        val lfStrCheck = GameEngine.dispatch(
            lfActive.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "ability_check", targetId = "str", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(5, 16)))
        )
        assertEquals("ADVANTAGE", lfStrCheck.lastRollOutcome?.advantageMode)

        // 2. Dragonborn Lv 5+ Draconic Flight, Aasimar Inner Radiance Aura, Dwarf Stonecunning, Elf Fey Ancestry & Halfling Brave
        val dragonborn5 = Character(
            id = 1105, name = "Draco", raceId = "dragonborn-red", level = 5, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 1105, classId = "fighter", level = 5, hitDie = 10))
        )
        val dfUse = GameEngine.dispatch(dragonborn5, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "draconic-flight"))
        assertTrue(dfUse.character.activeModifiers?.any { it.sourceId == "draconic-flight" } == true)

        val aasimar5 = Character(
            id = 1106, name = "Lumen", raceId = "aasimar", level = 5, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 1106, classId = "fighter", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("species:aasimar:revelation" to "aasimar-radiance")),
            activeModifiers = arrayOf(ActiveModifier("celestial-revelation", "Celestial Revelation", Modifier(type = "state", target = "celestial_revelation", value = 1), "short_rest"))
        )
        val auraRoll = GameEngine.dispatch(
            aasimar5, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "species-inner-radiance-aura"))
        )
        assertEquals(3, auraRoll.lastRollOutcome?.totalDamage) // PB = 3 at Lv 5!

        val dwarf5 = Character(
            id = 1107, name = "Gimli", raceId = "dwarf", level = 5, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 1107, classId = "fighter", level = 5, hitDie = 10))
        )
        val scUse = GameEngine.dispatch(dwarf5, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "stonecunning"))
        assertTrue(scUse.character.activeModifiers?.any { it.sourceId == "stonecunning" } == true)
        assertEquals(3, scUse.sheet.trackedResources.first { it.resource.id == "stonecunning" }.max)

        val elfSheet = GameEngine.resolve(dwarf5.copy(id = 1108, raceId = "elf-high"), catalog)
        assertTrue(elfSheet.activeTriggerMatrix.any { it.id == "trait-elf-fey-ancestry" })
        val halfSheet = GameEngine.resolve(dwarf5.copy(id = 1109, raceId = "halfling"), catalog)
        assertTrue(halfSheet.activeTriggerMatrix.any { it.id == "trait-halfling-brave" })

        // 3. Wand of Magic Missiles: variable 1..7 charge upcast, strict charge gate, & Dawn recharge on Long Rest!
        val wandHero = Character(
            id = 1110, name = "Merlin", raceId = "human", level = 5, hpCurrent = 40, hpMax = 40,
            classes = arrayOf(CharacterClass(characterId = 1110, classId = "fighter", level = 5, hitDie = 10)),
            inventory = arrayOf(
                CharacterInventoryItem(id = 1, characterId = 1110, itemId = "wand-magic-missiles", equipped = true, isAttuned = true, isIdentified = true, currentUses = 7, item = wandMm),
                CharacterInventoryItem(id = 2, characterId = 1110, itemId = "armor-vulnerability", equipped = true, isAttuned = true, isIdentified = true, item = armorVuln),
                CharacterInventoryItem(id = 3, characterId = 1110, itemId = "longbow", equipped = true, item = longbow),
                CharacterInventoryItem(id = 4, characterId = 1110, itemId = "arrows", quantity = 20, item = arrows)
            )
        )
        // Cast with 3 charges -> Level 3 Magic Missile (5 darts), wand drops 7 -> 4 charges!
        val wandCast3 = GameEngine.dispatch(
            wandHero, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "item-spell-wand-magic-missiles-magic-missile", slotLevel = 3, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(2, 3, 4, 1, 2))
            )
        )
        assertEquals(5, wandCast3.lastRollOutcome?.damageParts?.size) // 5 darts!
        assertEquals(17, wandCast3.lastRollOutcome?.totalDamage) // (2+1)+(3+1)+(4+1)+(1+1)+(2+1)
        assertEquals(4, wandCast3.character.inventory?.first { it.itemId == "wand-magic-missiles" }?.currentUses)
        // Strictly block 5-charge cast when only 4 charges remain!
        val wandBlocked = GameEngine.dispatch(
            wandCast3.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "item-spell-wand-magic-missiles-magic-missile", slotLevel = 5))
        )
        assertEquals(false, wandBlocked.lastRollOutcome?.isSuccess)
        assertEquals(4, wandBlocked.character.inventory?.first { it.itemId == "wand-magic-missiles" }?.currentUses)
        // Long Rest recharges 1d6+1 (capped at 7), so 4 -> in 6..7!
        val wandRested = GameEngine.dispatch(wandCast3.character, catalog, GameCommandPayload(type = "LONG_REST"))
        val rechargedUses = wandRested.character.inventory?.first { it.itemId == "wand-magic-missiles" }?.currentUses ?: 0
        assertTrue(rechargedUses in 6..7)

        // 4. Armor of Vulnerability: halves Slashing (20 -> 10) and doubles Bludgeoning/Piercing (10 -> 20)!
        val slashDmg = GameEngine.dispatch(wandHero, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "slashing"))
        assertEquals(30, slashDmg.character.hpCurrent) // 40 - 10
        val bludgDmg = GameEngine.dispatch(wandHero, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "bludgeoning"))
        assertEquals(20, bludgDmg.character.hpCurrent) // 40 - 20!

        // 5. Optional Ranged Ammunition Auto-Decrement: consumeAmmo=true (20 -> 19), consumeAmmo=false (19 -> 19)!
        val shotWithAmmo = GameEngine.dispatch(
            wandHero, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "longbow", consumeAmmo = true, diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(5)))
        )
        assertEquals(19, shotWithAmmo.character.inventory?.first { it.itemId == "arrows" }?.quantity)
        val shotNoAmmo = GameEngine.dispatch(
            shotWithAmmo.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "longbow", consumeAmmo = false, diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(5)))
        )
        assertEquals(19, shotNoAmmo.character.inventory?.first { it.itemId == "arrows" }?.quantity)
    }

    @Test
    fun testBatchAFundamentalsAndSubclassFixes() {
        val rangerClass = RuleClass(
            id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"),
            spellcastingAbility = "WIS", spellcastingType = "half",
            combatRiders = arrayOf(
                CombatRider(id = "rider-hunters-mark", name = "Hunter's Mark", dice = "1d6", damageType = "force", appliesTo = "weapon_damage", minLevel = 1)
            )
        )
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
        val druidClass = RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "WIS", spellcastingType = "full")
        val barbarianClass = RuleClass(id = "barbarian", name = "Barbarian", hitDie = 12, savingThrows = arrayOf("STR", "CON"))
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full")
        val sorcererClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val monkClass = RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"))
        val bardClass = RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val fighterClass = RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))

        val assassinSub = Subclass(
            id = "rogue-assassin", classId = "rogue", name = "Assassin", description = "Assassin",
            combatRiders = arrayOf(
                CombatRider(id = "rider-assassinate", name = "Assassinate", formula = "class_level", damageType = "weapon", appliesTo = "weapon_damage", minLevel = 3)
            )
        )
        val wildShapeRes = RuleResource(id = "wild-shape", classId = "druid", name = "Wild Shape", maxFormula = "4", rechargeOn = "long", unlockLevel = 2)
        val magicCunningRes = RuleResource(id = "magical-cunning", classId = "warlock", name = "Magical Cunning", maxFormula = "1", rechargeOn = "long", unlockLevel = 2)

        val huntersMark = Spell(id = "hunters-mark", name = "Hunter's Mark", level = 1, school = "Divination", isConcentration = true, classes = arrayOf("ranger"))
        val cureWounds = Spell(
            id = "cure-wounds", name = "Cure Wounds", level = 1, school = "Abjuration", classes = arrayOf("druid", "cleric"),
            mechanics = SpellMechanics(actionType = "heal", healing = SpellHealingPart(dice = "2d8", addSpellMod = true))
        )
        val speakAnimals = Spell(id = "speak-with-animals", name = "Speak with Animals", level = 1, school = "Divination", classes = arrayOf("druid"))
        val beastSense = Spell(id = "beast-sense", name = "Beast Sense", level = 2, school = "Divination", classes = arrayOf("druid"))
        val communeNature = Spell(id = "commune-with-nature", name = "Commune with Nature", level = 5, school = "Divination", classes = arrayOf("druid"))
        val minorIllusion = Spell(id = "minor-illusion", name = "Minor Illusion", level = 0, school = "Illusion", classes = arrayOf("wizard"))
        val elementalism = Spell(id = "elementalism", name = "Elementalism", level = 0, school = "Transmutation", classes = arrayOf("druid"))
        val contactOtherPlane = Spell(id = "contact-other-plane", name = "Contact Other Plane", level = 5, school = "Divination", classes = arrayOf("warlock"))
        val pwHeal = Spell(id = "power-word-heal", name = "Power Word Heal", level = 9, school = "Enchantment", classes = arrayOf("bard"))
        val pwKill = Spell(id = "power-word-kill", name = "Power Word Kill", level = 9, school = "Enchantment", classes = arrayOf("bard"))
        val telekinesis = Spell(id = "telekinesis", name = "Telekinesis", level = 5, school = "Transmutation", classes = arrayOf("sorcerer", "wizard"))

        val darkvisionRuleTrait = RuleTrait(
            id = "darkvision-60", name = "Darkvision", description = "60 ft Darkvision", race = "elf",
            modifiers = arrayOf(Modifier(type = "set", target = "darkvision", value = 60))
        )
        val darkvisionCharTrait = CharacterTrait(
            id = "darkvision-60", name = "Darkvision", description = "60 ft Darkvision",
            modifiers = arrayOf(Modifier(type = "set", target = "darkvision", value = 60))
        )

        val catalog = RulesCatalog(
            classes = arrayOf(rangerClass, rogueClass, druidClass, barbarianClass, paladinClass, clericClass, sorcererClass, warlockClass, monkClass, bardClass, fighterClass),
            subclasses = arrayOf(assassinSub),
            resources = arrayOf(wildShapeRes, magicCunningRes),
            traits = arrayOf(darkvisionRuleTrait),
            spells = arrayOf(huntersMark, cureWounds, speakAnimals, beastSense, communeNature, minorIllusion, elementalism, contactOtherPlane, pwHeal, pwKill, telekinesis),
            conditions = arrayOf(
                RuleCondition(id = "frightened", name = "Frightened", description = "Frightened"),
                RuleCondition(id = "charmed", name = "Charmed", description = "Charmed"),
                RuleCondition(id = "poisoned", name = "Poisoned", description = "Poisoned"),
                RuleCondition(id = "incapacitated", name = "Incapacitated", description = "Incapacitated")
            )
        )

        // 1. Speeds & Senses Foundation: Ranger Lv 18 (Climb/Swim + 30 ft Blindsight), Thief Lv 3 (Climb), Sea Druid Lv 6 (Swim), Boon of Truesight (60 ft)
        val ranger20 = Character(
            id = 2001, name = "Strider", raceId = "elf", level = 20, dex = 18, wis = 16, con = 14, hpCurrent = 160, hpMax = 160, exhaustion = 2,
            classes = arrayOf(CharacterClass(characterId = 2001, classId = "ranger", subclassId = "ranger-gloomstalker", level = 20, hitDie = 10)),
            traits = arrayOf(darkvisionCharTrait),
            feats = arrayOf(CharacterFeat(id = "boon-truesight", name = "Boon of Truesight", description = "Truesight 60 ft")),
            spells = arrayOf(CharacterSpell(characterId = 2001, spellId = "hunters-mark", prepared = true, isConcentrating = true, spell = huntersMark))
        )
        val rangerSheet = GameEngine.resolve(ranger20, catalog)
        // With Exhaustion 2, walk speed is 30 - 10 = 20 ft; Roving Climb & Swim match current walk speed (20 ft)
        assertEquals(20, rangerSheet.combatStats.climbSpeed)
        assertEquals(20, rangerSheet.combatStats.swimSpeed)
        assertEquals(30, rangerSheet.combatStats.blindsight)
        assertEquals(60, rangerSheet.combatStats.truesight)
        // Gloom Stalker Umbral Sight: 60 ft Elf Darkvision + 60 ft = 120 ft!
        assertEquals(120, rangerSheet.combatStats.darkvision)
        // Ranger Lv 17 Precise Hunter (Advantage) + Lv 20 Foe Slayer (1d10 die)
        val hmRider = rangerSheet.availableRiders.first { it.id == "rider-hunters-mark" }
        assertEquals("1d10", hmRider.dice)
        assertTrue(hmRider.grantsAdvantage)
        // Ranger Lv 13 Relentless Hunter: Damage does NOT require Concentration check on Hunter's Mark!
        val dmgRanger = GameEngine.dispatch(ranger20, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 24, damageType = "slashing"))
        assertEquals(null, dmgRanger.concentrationCheckRequiredDc)
        // Ranger Lv 10 Tireless: Short Rest reduces Exhaustion from 2 -> 1 (speed & climb/swim rise 20 -> 25 ft)!
        val srRanger = GameEngine.dispatch(ranger20, catalog, GameCommandPayload(type = "SHORT_REST"))
        assertEquals(1, srRanger.character.exhaustion)
        assertEquals(25, srRanger.sheet.combatStats.climbSpeed)
        assertEquals(25, srRanger.sheet.combatStats.swimSpeed)

        // Thief Lv 3 Climb Speed & Sea Druid Lv 6 Swim Speed + Lv 10 Stormborn Thunder Resistance
        val thief3 = Character(
            id = 2002, name = "Garrett", raceId = "human", level = 3, dex = 16, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 2002, classId = "rogue", subclassId = "rogue-thief", level = 3, hitDie = 8))
        )
        assertEquals(30, GameEngine.resolve(thief3, catalog).combatStats.climbSpeed)

        val seaDruid10 = Character(
            id = 2003, name = "Marina", raceId = "human", level = 10, wis = 18, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 2003, classId = "druid", subclassId = "druid-sea", level = 10, hitDie = 8))
        )
        val seaSheet = GameEngine.resolve(seaDruid10, catalog)
        assertEquals(30, seaSheet.combatStats.swimSpeed)
        assertTrue(seaSheet.knownSpells.any { it.spell.id == "speak-with-animals" })
        val thunderDmg = GameEngine.dispatch(seaDruid10, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "thunder"))
        assertEquals(65, thunderDmg.character.hpCurrent) // 75 - 10 (halved by Stormborn Thunder Resistance!)

        // War Cleric Lv 17 Avatar of Battle: Resistance to Bludgeoning/Piercing/Slashing!
        val warCleric17 = Character(
            id = 2004, name = "Ares", raceId = "human", level = 17, wis = 20, hpCurrent = 120, hpMax = 120,
            classes = arrayOf(CharacterClass(characterId = 2004, classId = "cleric", subclassId = "cleric-war", level = 17, hitDie = 8))
        )
        val warBps = GameEngine.dispatch(warCleric17, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "piercing"))
        assertEquals(110, warBps.character.hpCurrent)

        // 2. Condition Immunity Enforcement & Display (Paladin Aura of Courage + Devotion + Land Druid + Berserker + Archfey)
        val devPaladin10 = Character(
            id = 2005, name = "Uther", raceId = "human", level = 10, cha = 18, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 2005, classId = "paladin", subclassId = "paladin-devotion", level = 10, hitDie = 10))
        )
        val palSheet = GameEngine.resolve(devPaladin10, catalog)
        assertTrue(palSheet.combatStats.conditionImmunities.contains("frightened"))
        assertTrue(palSheet.combatStats.conditionImmunities.contains("charmed"))
        val blockedFear = GameEngine.dispatch(devPaladin10, catalog, GameCommandPayload(type = "TOGGLE_CONDITION", targetId = "frightened"))
        assertTrue(blockedFear.character.conditions.isNullOrEmpty())
        val blockedCharm = GameEngine.dispatch(devPaladin10, catalog, GameCommandPayload(type = "TOGGLE_CONDITION", targetId = "charmed"))
        assertTrue(blockedCharm.character.conditions.isNullOrEmpty())
        // While Incapacitated, Paladin Auras deactivate so Frightened CAN be applied
        val incapPal = devPaladin10.copy(conditions = arrayOf(CharacterCondition(id = 1, characterId = 2005, conditionId = "incapacitated")))
        assertFalse(GameEngine.resolve(incapPal, catalog).combatStats.conditionImmunities.contains("frightened"))

        val landDruid10 = Character(
            id = 2006, name = "Bramble", raceId = "human", level = 10, wis = 18, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 2006, classId = "druid", subclassId = "druid-land", level = 10, hitDie = 8))
        )
        val blockedPoison = GameEngine.dispatch(landDruid10, catalog, GameCommandPayload(type = "TOGGLE_CONDITION", targetId = "poisoned"))
        assertTrue(blockedPoison.character.conditions.isNullOrEmpty())

        // 3. Draconic Sorcerer Lv 3+ Resilience (+1 Max HP / Sorcerer Level)
        val baseSorc5 = Character(
            id = 2007, name = "Pyra", raceId = "human", level = 5, con = 14, cha = 18, hpCurrent = 32, hpMax = 32,
            classes = arrayOf(CharacterClass(characterId = 2007, classId = "sorcerer", subclassId = "sorcerer-wild", level = 5, hitDie = 6))
        )
        val dracSorc5 = baseSorc5.copy(classes = arrayOf(CharacterClass(characterId = 2007, classId = "sorcerer", subclassId = "sorcerer-draconic", level = 5, hitDie = 6)))
        val baseMaxHp = GameEngine.resolve(baseSorc5, catalog).character.hpMax
        val dracMaxHp = GameEngine.resolve(dracSorc5, catalog).character.hpMax
        assertEquals(baseMaxHp + 5, dracMaxHp) // +5 HP at Sorcerer Lv 5!

        // 4. Barbarian Lv 2 Danger Sense (DEX Save Adv) & Lv 18 Indomitable Might (STR Floor = STR Score)
        val barb18 = Character(
            id = 2008, name = "Grog", raceId = "human", level = 18, str = 20, dex = 14, con = 18, hpCurrent = 200, hpMax = 200,
            classes = arrayOf(CharacterClass(characterId = 2008, classId = "barbarian", subclassId = "barbarian-berserker", level = 18, hitDie = 12))
        )
        val barbSheet = GameEngine.resolve(barb18, catalog)
        assertEquals("ADVANTAGE", barbSheet.savingThrows.first { it.ability == "dex" }.advantageState)
        // Roll a 1 on Athletics (1 + 5 = 6 < 20 STR score) -> floored to 20!
        val athRoll = GameEngine.dispatch(
            barb18, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "skill", targetId = "athletics", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(1)))
        )
        assertEquals(20, athRoll.lastRollOutcome?.totalD20Result)
        // Roll a 1 on STR saving throw (1 + 5 + 6 = 12 < 20 STR score) -> floored to 20!
        val strSaveRoll = GameEngine.dispatch(
            barb18, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "saving_throw", targetId = "str", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(1)))
        )
        assertEquals(20, strSaveRoll.lastRollOutcome?.totalD20Result)

        // 5. Assassin Rogue Lv 3+: Initiative Advantage + rider-assassinate grantsAdvantage
        val assassin3 = Character(
            id = 2009, name = "Ezio", raceId = "human", level = 3, dex = 18, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 2009, classId = "rogue", subclassId = "rogue-assassin", level = 3, hitDie = 8))
        )
        val assassinSheet = GameEngine.resolve(assassin3, catalog)
        assertTrue(assassinSheet.availableRiders.first { it.id == "rider-assassinate" }.grantsAdvantage)
        val assassinInit = GameEngine.dispatch(
            assassin3, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "initiative", targetId = "initiative", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 17)))
        )
        assertEquals("ADVANTAGE", assassinInit.lastRollOutcome?.advantageMode)
        assertEquals(17, assassinInit.lastRollOutcome?.chosenD20)

        // 6. Stars Druid Lv 10: Twinkling Constellations free switch, Dragon 20 ft Fly + min-10 floor, Chalice 2d8+WIS extra healing!
        val stars10 = Character(
            id = 2010, name = "Orion", raceId = "human", level = 10, wis = 18, con = 14, hpCurrent = 40, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 2010, classId = "druid", subclassId = "druid-stars", level = 10, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 2010, spellId = "cure-wounds", prepared = true, spell = cureWounds))
        )
        // Enter Archer -> spends 1 Wild Shape (0 -> 1)
        val enterArcher = GameEngine.dispatch(stars10, catalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "starry-archer"))
        assertEquals(1, enterArcher.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)
        // Switch Archer -> Dragon at Lv 10 -> FREE (still 1 used!), grants 20 ft Fly Speed!
        val switchDragon = GameEngine.dispatch(enterArcher.character, catalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "starry-dragon"))
        assertEquals(1, switchDragon.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)
        assertEquals(20, switchDragon.sheet.combatStats.flySpeed)
        // Dragon min-10 floor on Concentration CON save and WIS Perception check!
        val dragonConc = GameEngine.dispatch(
            switchDragon.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "concentration_save", targetId = "con", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(3)))
        )
        assertEquals(10, dragonConc.lastRollOutcome?.chosenD20)
        val dragonPerc = GameEngine.dispatch(
            switchDragon.character, catalog,
            GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "skill", targetId = "perception", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2)))
        )
        assertEquals(10, dragonPerc.lastRollOutcome?.chosenD20)
        // Switch Dragon -> Chalice (still free!) and cast Cure Wounds (2d8+4 + Chalice 2d8+4)
        val switchChalice = GameEngine.dispatch(switchDragon.character, catalog, GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "starry-chalice"))
        assertEquals(1, switchChalice.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)
        val chaliceHeal = GameEngine.dispatch(
            switchChalice.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(rollType = "spell", targetId = "cure-wounds", slotLevel = 1, diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 5, 6, 6))
            )
        )
        // Base Cure Wounds: (5+5)+4 = 14; Chalice Lv 10 (2d8+WIS): (6+6)+4 = 16; Total = 30!
        assertEquals(30, chaliceHeal.lastRollOutcome?.totalHealing)
        assertTrue(chaliceHeal.lastRollOutcome?.triggeredEffects?.any { it.contains("Starry Form — Chalice") } == true)

        // 7. Warlock Lv 20 Celestial: Eldritch Master (full Pact recovery) + Celestial Resilience (SR/LR/Magical Cunning Temp HP = Lv + CHA) + Contact Patron Free Cast
        val celWarlock20 = Character(
            id = 2011, name = "Seraph", raceId = "human", level = 20, cha = 20, hpCurrent = 130, hpMax = 130,
            classes = arrayOf(CharacterClass(characterId = 2011, classId = "warlock", subclassId = "warlock-celestial", level = 20, hitDie = 8)),
            usedPactSlots = 4
        )
        val mcRes = GameEngine.dispatch(celWarlock20, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "magical-cunning"))
        assertEquals(0, mcRes.character.usedPactSlots) // Eldritch Master restores ALL 4 Pact slots!
        assertEquals(25, mcRes.character.tempHp) // Celestial Resilience: 20 + 5 CHA = 25 Temp HP!
        val srWarlock = GameEngine.dispatch(celWarlock20.copy(tempHp = 0), catalog, GameCommandPayload(type = "SHORT_REST"))
        assertEquals(25, srWarlock.character.tempHp)
        val lrWarlock = GameEngine.dispatch(celWarlock20.copy(tempHp = 0), catalog, GameCommandPayload(type = "LONG_REST"))
        assertEquals(25, lrWarlock.character.tempHp)
        // Contact Patron auto-grants Contact Other Plane with 1/LR Free Cast slot!
        assertTrue(lrWarlock.sheet.spellGrantSlots.any { it.selectedSpellId == "contact-other-plane" && it.grantsFreeCastPerLongRest })

        // 8. Auto-Granted Spells: Wild Heart (Lv 10), Shadow Monk (Lv 3), Elements Monk (Lv 3), Bard (Lv 20), Psi Warrior (Lv 18)
        val whBarb10 = Character(
            id = 2012, name = "Tusk", raceId = "human", level = 10, hpCurrent = 100, hpMax = 100,
            classes = arrayOf(CharacterClass(characterId = 2012, classId = "barbarian", subclassId = "barbarian-wildheart", level = 10, hitDie = 12))
        )
        val whSpellIds = GameEngine.resolve(whBarb10, catalog).knownSpells.map { it.spell.id }.toSet()
        assertTrue(setOf("speak-with-animals", "beast-sense", "commune-with-nature").all { it in whSpellIds })

        val shadowMonk3 = Character(
            id = 2013, name = "Kage", raceId = "human", level = 3, hpCurrent = 24, hpMax = 24,
            classes = arrayOf(CharacterClass(characterId = 2013, classId = "monk", subclassId = "monk-shadow", level = 3, hitDie = 8))
        )
        assertTrue(GameEngine.resolve(shadowMonk3, catalog).knownSpells.any { it.spell.id == "minor-illusion" })

        val elementsMonk3 = shadowMonk3.copy(id = 2014, classes = arrayOf(CharacterClass(characterId = 2014, classId = "monk", subclassId = "monk-elements", level = 3, hitDie = 8)))
        assertTrue(GameEngine.resolve(elementsMonk3, catalog).knownSpells.any { it.spell.id == "elementalism" })

        val bard20 = Character(
            id = 2015, name = "Orpheus", raceId = "human", level = 20, cha = 20, hpCurrent = 130, hpMax = 130,
            classes = arrayOf(CharacterClass(characterId = 2015, classId = "bard", subclassId = "bard-lore", level = 20, hitDie = 8))
        )
        val bard20Spells = GameEngine.resolve(bard20, catalog).knownSpells.map { it.spell.id }.toSet()
        assertTrue("power-word-heal" in bard20Spells && "power-word-kill" in bard20Spells)

        val psiFighter18 = Character(
            id = 2016, name = "Vader", raceId = "human", level = 18, int = 18, hpCurrent = 160, hpMax = 160,
            classes = arrayOf(CharacterClass(characterId = 2016, classId = "fighter", subclassId = "fighter-psi-warrior", level = 18, hitDie = 10))
        )
        val psiSheet = GameEngine.resolve(psiFighter18, catalog)
        assertTrue(psiSheet.knownSpells.any { it.spell.id == "telekinesis" })
        assertTrue(psiSheet.spellGrantSlots.any { it.selectedSpellId == "telekinesis" && it.grantsFreeCastPerLongRest })
    }

    @Test
    fun testBatchBFeatureChoiceSlotsAndMechanics() {
        val barbarianClass = RuleClass(id = "barbarian", name = "Barbarian", hitDie = 12, savingThrows = arrayOf("STR", "CON"))
        val fighterClass = RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))
        val druidClass = RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "WIS", spellcastingType = "full")
        val sorcererClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val rangerClass = RuleClass(id = "ranger", name = "Ranger", hitDie = 10, savingThrows = arrayOf("STR", "DEX"), spellcastingAbility = "WIS", spellcastingType = "half")
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
        val bardClass = RuleClass(id = "bard", name = "Bard", hitDie = 8, savingThrows = arrayOf("DEX", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")
        val wizardClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full")

        val hunterSub = Subclass(
            id = "ranger-hunter", classId = "ranger", name = "Hunter", description = "Hunter",
            combatRiders = arrayOf(
                CombatRider(id = "rider-colossus-slayer", name = "Colossus Slayer", dice = "1d8", damageType = "weapon", appliesTo = "weapon_damage", minLevel = 3)
            )
        )
        val rageRes = RuleResource(id = "rage", classId = "barbarian", name = "Rage", maxFormula = "4", rechargeOn = "long", unlockLevel = 1)

        val fireBolt = Spell(id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation", classes = arrayOf("sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart("1d10", "fire"))))
        val blur = Spell(id = "blur", name = "Blur", level = 2, school = "Illusion", classes = arrayOf("sorcerer", "wizard"))
        val burningHands = Spell(id = "burning-hands", name = "Burning Hands", level = 1, school = "Evocation", classes = arrayOf("sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", damage = arrayOf(SpellDamagePart("3d6", "fire"))))
        val fireball = Spell(id = "fireball", name = "Fireball", level = 3, school = "Evocation", classes = arrayOf("sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", damage = arrayOf(SpellDamagePart("8d6", "fire"))))
        val lightningBolt = Spell(id = "lightning-bolt", name = "Lightning Bolt", level = 3, school = "Evocation", classes = arrayOf("sorcerer", "wizard"), mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", damage = arrayOf(SpellDamagePart("8d6", "lightning"))))
        val blight = Spell(id = "blight", name = "Blight", level = 4, school = "Necromancy", classes = arrayOf("druid", "sorcerer", "wizard"))
        val wallOfStone = Spell(id = "wall-of-stone", name = "Wall of Stone", level = 5, school = "Evocation", classes = arrayOf("druid", "sorcerer", "wizard"))
        val rayOfFrost = Spell(id = "ray-of-frost", name = "Ray of Frost", level = 0, school = "Evocation", classes = arrayOf("sorcerer", "wizard"))
        val fogCloud = Spell(id = "fog-cloud", name = "Fog Cloud", level = 1, school = "Conjuration", classes = arrayOf("druid", "ranger", "wizard"))
        val holdPerson = Spell(id = "hold-person", name = "Hold Person", level = 2, school = "Enchantment", classes = arrayOf("bard", "cleric", "druid", "wizard"))
        val sleetStorm = Spell(id = "sleet-storm", name = "Sleet Storm", level = 3, school = "Conjuration", classes = arrayOf("druid", "sorcerer", "wizard"))
        val iceStorm = Spell(id = "ice-storm", name = "Ice Storm", level = 4, school = "Evocation", classes = arrayOf("druid", "sorcerer", "wizard"))
        val coneOfCold = Spell(id = "cone-of-cold", name = "Cone of Cold", level = 5, school = "Evocation", classes = arrayOf("druid", "sorcerer", "wizard"))

        val catalog = RulesCatalog(
            classes = arrayOf(barbarianClass, fighterClass, druidClass, sorcererClass, rangerClass, paladinClass, rogueClass, bardClass, wizardClass),
            subclasses = arrayOf(hunterSub),
            resources = arrayOf(rageRes),
            spells = arrayOf(fireBolt, blur, burningHands, fireball, lightningBolt, blight, wallOfStone, rayOfFrost, fogCloud, holdPerson, sleetStorm, iceStorm, coneOfCold)
        )

        // 1. Wild Heart Barbarian Lv 14: Aspect of the Wilds (Owl / Panther / Salmon), Power of the Wilds (Falcon / Ram), & Primal Knowledge STR-substitution!
        val wh14 = Character(
            id = 2101, name = "Korg", raceId = "human", level = 14, str = 20, dex = 12, con = 16, wis = 10, hpCurrent = 140, hpMax = 140,
            classes = arrayOf(CharacterClass(characterId = 2101, classId = "barbarian", subclassId = "barbarian-wildheart", level = 14, hitDie = 12))
        )
        // Select Owl (+60 ft Darkvision), Falcon (Fly while Unarmored Raging), & Primal Knowledge Stealth proficiency
        val whOwl = GameEngine.dispatch(wh14, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:barbarian-wildheart:aspect:6", secondaryId = "wildheart-aspect-owl"))
        assertEquals(60, whOwl.sheet.combatStats.darkvision)
        val whPanther = GameEngine.dispatch(whOwl.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:barbarian-wildheart:aspect:6", secondaryId = "wildheart-aspect-panther"))
        assertEquals(0, whPanther.sheet.combatStats.darkvision)
        assertEquals(30, whPanther.sheet.combatStats.climbSpeed)
        val whSalmon = GameEngine.dispatch(whPanther.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:barbarian-wildheart:aspect:6", secondaryId = "wildheart-aspect-salmon"))
        assertEquals(30, whSalmon.sheet.combatStats.swimSpeed)
        assertEquals(0, whSalmon.sheet.combatStats.climbSpeed)

        val whPrimal = GameEngine.dispatch(whSalmon.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "class:barbarian:primal-knowledge:3", secondaryId = "feat-skill-prof:perception"))
        assertTrue(whPrimal.sheet.skills.first { it.key == "perception" }.isProficient)
        // Pick Falcon (0 Fly outside Rage, 30 ft Fly while Raging unarmored!)
        val whFalcon = GameEngine.dispatch(whPrimal.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:barbarian-wildheart:power:14", secondaryId = "wildheart-power-falcon"))
        assertEquals(0, whFalcon.sheet.combatStats.flySpeed)
        val whRaging = GameEngine.dispatch(whFalcon.character, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "rage"))
        assertEquals(30, whRaging.sheet.combatStats.flySpeed)
        // Primal Knowledge while Raging: Perception uses STR (+5) + PB (+5) = +10 with Advantage instead of WIS (+0)!
        val percSkill = whRaging.sheet.skills.first { it.key == "perception" }
        assertEquals("str", percSkill.ability)
        assertEquals(10, percSkill.total)
        assertEquals("ADVANTAGE", percSkill.advantageState)
        // Switch to Ram while Raging -> rider-wildheart-ram appears!
        val whRam = GameEngine.dispatch(whRaging.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:barbarian-wildheart:power:14", secondaryId = "wildheart-power-ram"))
        assertTrue(whRam.sheet.availableRiders.any { it.id == "rider-wildheart-ram" })

        // 2. Circle of the Land Druid Lv 10: Terrain Selector swaps spells AND Lv 10 Nature's Ward Resistance!
        val land10 = Character(
            id = 2102, name = "Sylva", raceId = "human", level = 10, wis = 18, hpCurrent = 75, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 2102, classId = "druid", subclassId = "druid-land", level = 10, hitDie = 8))
        )
        val aridSheet = GameEngine.resolve(land10, catalog)
        assertTrue(setOf("fire-bolt", "blur", "burning-hands", "fireball", "blight", "wall-of-stone").all { id -> aridSheet.knownSpells.any { it.spell.id == id } })
        val aridFireDmg = GameEngine.dispatch(land10, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "fire"))
        assertEquals(65, aridFireDmg.character.hpCurrent) // Arid Nature's Ward halves Fire!
        // Switch Terrain Arid -> Polar!
        val polarRes = GameEngine.dispatch(land10, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:druid-land:terrain:3", secondaryId = "land-terrain-polar"))
        val polarIds = polarRes.sheet.knownSpells.map { it.spell.id }.toSet()
        assertTrue(setOf("ray-of-frost", "fog-cloud", "hold-person", "sleet-storm", "ice-storm", "cone-of-cold").all { it in polarIds })
        assertFalse("fireball" in polarIds) // Stale Arid spell cleanly removed!
        val polarColdDmg = GameEngine.dispatch(polarRes.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "cold"))
        assertEquals(65, polarColdDmg.character.hpCurrent) // Polar Nature's Ward halves Cold!

        // 3. Draconic Sorcerer Lv 6 Elemental Affinity: chosen element drives BOTH +CHA spell damage AND Resistance!
        val drac6 = Character(
            id = 2103, name = "Volta", raceId = "human", level = 6, cha = 18, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 2103, classId = "sorcerer", subclassId = "sorcerer-draconic", level = 6, hitDie = 6)),
            spells = arrayOf(
                CharacterSpell(characterId = 2103, spellId = "fireball", prepared = true, spell = fireball),
                CharacterSpell(characterId = 2103, spellId = "lightning-bolt", prepared = true, spell = lightningBolt)
            )
        )
        val dracLightning = GameEngine.dispatch(drac6, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:sorcerer-draconic:element:6", secondaryId = "draconic-elem:lightning"))
        val lbAct = dracLightning.sheet.actions.first { it.id == "lightning-bolt" }
        val fbAct = dracLightning.sheet.actions.first { it.id == "fireball" }
        assertEquals(4, lbAct.damageBonus) // +4 CHA on Lightning Bolt!
        assertEquals(0, fbAct.damageBonus) // +0 on Fireball because Lightning was chosen!
        val dracLightDmg = GameEngine.dispatch(dracLightning.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "lightning"))
        assertEquals(35, dracLightDmg.character.hpCurrent) // Lightning Resistance!

        // 4. Hunter Ranger Lv 7: Hunter's Prey (Colossus Slayer vs Horde Breaker) & Defensive Tactics
        val hunter7 = Character(
            id = 2104, name = "Rexxar", raceId = "human", level = 7, dex = 18, wis = 14, hpCurrent = 60, hpMax = 60,
            classes = arrayOf(CharacterClass(characterId = 2104, classId = "ranger", subclassId = "ranger-hunter", level = 7, hitDie = 10))
        )
        val hunterDefaultSheet = GameEngine.resolve(hunter7, catalog)
        assertTrue(hunterDefaultSheet.availableRiders.any { it.id == "rider-colossus-slayer" })
        assertTrue(hunterDefaultSheet.featureChoiceSlots.any { it.slotId == "subclass:ranger-hunter:defense:7" })
        val hunterHorde = GameEngine.dispatch(hunter7, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:ranger-hunter:prey:3", secondaryId = "hunter-horde-breaker"))
        assertFalse(hunterHorde.sheet.availableRiders.any { it.id == "rider-colossus-slayer" })

        // 5. Fey Wanderer Lv 3 skill choice + Paladin Blessed Warrior + Ranger Druidic Warrior
        val fey3 = Character(
            id = 2105, name = "Puck", raceId = "human", level = 3, wis = 16, cha = 14, hpCurrent = 28, hpMax = 28,
            classes = arrayOf(CharacterClass(characterId = 2105, classId = "ranger", subclassId = "ranger-fey", level = 3, hitDie = 10))
        )
        val feySkill = GameEngine.dispatch(fey3, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:ranger-fey:glamour-skill:3", secondaryId = "feat-skill-prof:persuasion"))
        assertTrue(feySkill.sheet.skills.first { it.key == "persuasion" }.isProficient)
        val rangerDw = GameEngine.dispatch(feySkill.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "ranger:fighting-style:1", secondaryId = "fs-druidic-warrior"))
        assertEquals(2, rangerDw.sheet.spellGrantSlots.count { it.slotId.startsWith("class:ranger:druidic-warrior:cantrip:") })

        val pal2 = Character(
            id = 2106, name = "Turalyon", raceId = "human", level = 2, cha = 16, hpCurrent = 20, hpMax = 20,
            classes = arrayOf(CharacterClass(characterId = 2106, classId = "paladin", level = 2, hitDie = 10))
        )
        val palBw = GameEngine.dispatch(pal2, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "paladin:fighting-style:1", secondaryId = "fs-blessed-warrior"))
        assertEquals(2, palBw.sheet.spellGrantSlots.count { it.slotId.startsWith("class:paladin:blessed-warrior:cantrip:") })

        // 6. Champion Fighter Lv 7 Additional Fighting Style + Lv 10 Heroic Warrior; Battle Master Lv 3 Student of War + 20 maneuvers
        val champ7 = Character(
            id = 2107, name = "Achilles", raceId = "human", level = 7, str = 18, hpCurrent = 65, hpMax = 65,
            classes = arrayOf(CharacterClass(characterId = 2107, classId = "fighter", subclassId = "fighter-champion", level = 7, hitDie = 10))
        )
        assertTrue(GameEngine.resolve(champ7, catalog).featureChoiceSlots.any { it.slotId == "fighter:fighting-style:2" && it.unlockLevel == 7 })
        val champ10 = champ7.copy(level = 10, inspiration = false, classes = arrayOf(CharacterClass(characterId = 2107, classId = "fighter", subclassId = "fighter-champion", level = 10, hitDie = 10)))
        val hwRes = GameEngine.dispatch(champ10, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "champion-heroic-warrior")))
        assertTrue(hwRes.character.inspiration)

        val bm3 = Character(
            id = 2108, name = "Hector", raceId = "human", level = 3, str = 16, hpCurrent = 30, hpMax = 30,
            classes = arrayOf(CharacterClass(characterId = 2108, classId = "fighter", subclassId = "fighter-battlemaster", level = 3, hitDie = 10))
        )
        val bmSlot = GameEngine.resolve(bm3, catalog).featureChoiceSlots.first { it.slotId == "fighter:maneuver:1" }
        assertEquals(20, bmSlot.options.size)
        val bmTool = GameEngine.dispatch(bm3, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:fighter-battlemaster:student-tool:3", secondaryId = "tool-art-smith"))
        assertTrue(bmTool.sheet.proficiencies.tools.any { it.name == "Smith's Tools" })
        val bmSkill = GameEngine.dispatch(bmTool.character, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "subclass:fighter-battlemaster:student-skill:3", secondaryId = "feat-skill-prof:history"))
        assertTrue(bmSkill.sheet.skills.first { it.key == "history" }.isProficient)

        // 7. Persistent Expertise Slots (Rogue 4, Bard 4, Ranger 3) + Wizard School Savant SpellGrantSlots
        val rogue6 = Character(
            id = 2109, name = "Vex", raceId = "human", level = 6, dex = 18, hpCurrent = 42, hpMax = 42,
            classes = arrayOf(CharacterClass(characterId = 2109, classId = "rogue", level = 6, hitDie = 8))
        )
        assertEquals(4, GameEngine.resolve(rogue6, catalog).featureChoiceSlots.count { it.slotId.startsWith("class:rogue:expertise:") })
        val rogueExp = GameEngine.dispatch(rogue6, catalog, GameCommandPayload(type = "SELECT_FEATURE_CHOICE", targetId = "class:rogue:expertise:1", secondaryId = "feat-skill-exp:stealth"))
        assertTrue(rogueExp.sheet.skills.first { it.key == "stealth" }.isExpertise)

        val bard9 = Character(
            id = 2110, name = "Scanlan", raceId = "human", level = 9, cha = 18, hpCurrent = 60, hpMax = 60,
            classes = arrayOf(CharacterClass(characterId = 2110, classId = "bard", level = 9, hitDie = 8))
        )
        assertEquals(4, GameEngine.resolve(bard9, catalog).featureChoiceSlots.count { it.slotId.startsWith("class:bard:expertise:") })
        assertEquals(3, GameEngine.resolve(hunter7.copy(level = 9, classes = arrayOf(CharacterClass(characterId = 2104, classId = "ranger", subclassId = "ranger-hunter", level = 9, hitDie = 10))), catalog).featureChoiceSlots.count { it.slotId.startsWith("class:ranger:expertise:") })

        val evoker5 = Character(
            id = 2111, name = "Caleb", raceId = "human", level = 5, int = 18, hpCurrent = 32, hpMax = 32,
            classes = arrayOf(CharacterClass(characterId = 2111, classId = "wizard", subclassId = "wizard-evoker", level = 5, hitDie = 6))
        )
        val savantSlots = GameEngine.resolve(evoker5, catalog).spellGrantSlots.filter { it.slotId.startsWith("subclass:wizard-savant:") }
        assertEquals(3, savantSlots.size) // 2 at Lv 3 (<=2) + 1 at Lv 5 (<=3)!
        assertEquals("wizard:school:evocation:maxlevel:2", savantSlots.first { it.slotId == "subclass:wizard-savant:3:1" }.spellClassFilter)
        assertEquals("wizard:school:evocation:maxlevel:3", savantSlots.first { it.slotId == "subclass:wizard-savant:5:1" }.spellClassFilter)
    }

    @Test
    fun testBatchCActiveActionsInvocationsAndSorcerer() {
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val clericClass = RuleClass(id = "cleric", name = "Cleric", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "WIS", spellcastingType = "full")
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val monkClass = RuleClass(id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"))
        val rogueClass = RuleClass(id = "rogue", name = "Rogue", hitDie = 8, savingThrows = arrayOf("DEX", "INT"))
        val fighterClass = RuleClass(id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"))
        val sorcererClass = RuleClass(id = "sorcerer", name = "Sorcerer", hitDie = 6, savingThrows = arrayOf("CON", "CHA"), spellcastingAbility = "CHA", spellcastingType = "full")

        val toughFeat = RuleFeat(
            id = "tough", name = "Tough", description = "+2 Max HP per level",
            modifiers = arrayOf(Modifier(type = "bonus", target = "hp_per_level", value = 2))
        )
        val eldritchBlast = Spell(
            id = "eldritch-blast", name = "Eldritch Blast", level = 0, school = "Evocation", range = "120 feet", classes = arrayOf("warlock"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart("1d10", "force")))
        )
        val disguiseSelf = Spell(id = "disguise-self", name = "Disguise Self", level = 1, school = "Illusion", classes = arrayOf("bard", "sorcerer", "wizard"))
        val silentImage = Spell(id = "silent-image", name = "Silent Image", level = 1, school = "Illusion", classes = arrayOf("bard", "sorcerer", "wizard"))
        val dagger = Item(id = "dagger", name = "Dagger", type = "Simple Melee Weapon", category = "weapon", damageDice = "1d4", damageType = "piercing", properties = arrayOf("finesse", "light"))

        val cdCleric = RuleResource(id = "channel-divinity-cleric", classId = "cleric", name = "Channel Divinity", maxFormula = "3", rechargeOn = "short", unlockLevel = 2)
        val cdPal = RuleResource(id = "channel-divinity-paladin", classId = "paladin", name = "Channel Divinity", maxFormula = "2", rechargeOn = "short", unlockLevel = 3)
        val lohRes = RuleResource(id = "lay-on-hands", classId = "paladin", name = "Lay on Hands", maxFormula = "level_x5", rechargeOn = "long", unlockLevel = 1)
        val kiRes = RuleResource(id = "ki-points", classId = "monk", name = "Focus Points", maxFormula = "level", rechargeOn = "short", unlockLevel = 2)
        val supRes = RuleResource(id = "superiority-dice", classId = "fighter", name = "Superiority Dice", maxFormula = "4", rechargeOn = "short", unlockLevel = 3)
        val spRes = RuleResource(id = "sorcery-points", classId = "sorcerer", name = "Sorcery Points", maxFormula = "level", rechargeOn = "long", unlockLevel = 2)
        val innateRes = RuleResource(id = "innate-sorcery", classId = "sorcerer", name = "Innate Sorcery", maxFormula = "2", rechargeOn = "long", unlockLevel = 1)

        val catalog = RulesCatalog(
            classes = arrayOf(warlockClass, clericClass, paladinClass, monkClass, rogueClass, fighterClass, sorcererClass),
            feats = arrayOf(toughFeat),
            items = arrayOf(dagger),
            resources = arrayOf(cdCleric, cdPal, lohRes, kiRes, supRes, spRes, innateRes),
            spells = arrayOf(eldritchBlast, disguiseSelf, silentImage)
        )

        // 1. Warlock Invocations: Lv 2 gating + all 6 previously dead invocations wired!
        val warlock1 = Character(
            id = 2201, name = "Vael", raceId = "human", level = 1, cha = 16, hpCurrent = 10, hpMax = 10,
            classes = arrayOf(CharacterClass(characterId = 2201, classId = "warlock", level = 1, hitDie = 8))
        )
        val lv1InvOpts = GameEngine.resolve(warlock1, catalog).featureChoiceSlots.first { it.slotId == "warlock:invocation:1" }.options.map { it.id }.toSet()
        assertFalse("inv-agonizing-blast" in lv1InvOpts)
        assertFalse("inv-fiendish-vigor" in lv1InvOpts)
        assertTrue("inv-lessons-first-ones" in lv1InvOpts && "inv-pact-of-the-blade" in lv1InvOpts)

        val warlock5 = Character(
            id = 2202, name = "Malakor", raceId = "human", level = 5, cha = 18, con = 14, hpCurrent = 38, hpMax = 38,
            classes = arrayOf(CharacterClass(characterId = 2202, classId = "warlock", level = 5, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 2202, spellId = "eldritch-blast", prepared = true, spell = eldritchBlast)),
            proficiencies = CharacterProficiencies(
                featureChoices = mapOf(
                    "warlock:invocation:1" to "inv-fiendish-vigor",
                    "warlock:invocation:2" to "inv-eldritch-spear",
                    "warlock:invocation:3" to "inv-repelling-blast",
                    "warlock:invocation:4" to "inv-mask-of-many-faces",
                    "warlock:invocation:5" to "inv-lessons-first-ones",
                    "warlock:lessons-origin-feat:1" to "lessons-feat:tough"
                )
            )
        )
        val w5Sheet = GameEngine.resolve(warlock5, catalog)
        // Lessons of the First Ones -> Tough grants +10 Max HP at Lv 5! (Base 8+2 + 4*(5+2) = 38, +10 Tough = 48)
        assertEquals(48, w5Sheet.character.hpMax)
        // Eldritch Spear (+150 ft at Lv 5 -> 270 ft.) & Repelling Blast trigger on Eldritch Blast
        val ebAct = w5Sheet.actions.first { it.id == "eldritch-blast" }
        assertEquals("270 ft.", ebAct.range)
        assertTrue(ebAct.activeTriggers.any { it.contains("Repelling Blast") })
        // Mask of Many Faces auto-grants Disguise Self and casts at-will with 0 slots
        assertTrue(w5Sheet.knownSpells.any { it.spell.id == "disguise-self" })
        val maskCast = GameEngine.dispatch(warlock5, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "disguise-self", usePactSlot = true)))
        assertEquals(false, maskCast.lastRollOutcome?.consumedPactSlot)
        // Fiendish Vigor grants 12 Temp HP at will
        val fvRes = GameEngine.dispatch(warlock5, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "warlock-fiendish-vigor")))
        assertEquals(12, fvRes.character.tempHp)

        // 2. Cleric Lv 10 Life Domain & Paladin Lv 14 Glory Actions + Lay on Hands Restoring Touch
        val life10 = Character(
            id = 2203, name = "Aurelia", raceId = "human", level = 10, wis = 18, hpCurrent = 40, hpMax = 75,
            classes = arrayOf(CharacterClass(characterId = 2203, classId = "cleric", subclassId = "cleric-life", level = 10, hitDie = 8))
        )
        val sparkRes = GameEngine.dispatch(life10, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "cleric-divine-spark", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 6))))
        assertEquals(1, sparkRes.sheet.trackedResources.first { it.resource.id == "channel-divinity-cleric" }.used)
        val diRes = GameEngine.dispatch(sparkRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "cleric-divine-intervention")))
        assertEquals(1, diRes.sheet.trackedResources.first { it.resource.id == "divine-intervention" }.used)

        val glory14 = Character(
            id = 2204, name = "Leonidas", raceId = "human", level = 14, str = 18, cha = 18, hpCurrent = 120, hpMax = 120,
            classes = arrayOf(CharacterClass(characterId = 2204, classId = "paladin", subclassId = "paladin-glory", level = 14, hitDie = 10)),
            conditions = arrayOf(CharacterCondition(id = 1, characterId = 2204, conditionId = "blinded"))
        )
        val paRes = GameEngine.dispatch(glory14, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-glory-peerless-athlete")))
        assertEquals("ADVANTAGE", paRes.sheet.skills.first { it.key == "athletics" }.advantageState)
        assertEquals("ADVANTAGE", paRes.sheet.skills.first { it.key == "acrobatics" }.advantageState)
        val cureRes = GameEngine.dispatch(paRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-lay-on-hands-cure")))
        assertTrue(cureRes.character.conditions.isNullOrEmpty()) // Cleared Blinded via Restoring Touch (5 pts)!
        assertEquals(5, cureRes.sheet.trackedResources.first { it.resource.id == "lay-on-hands" }.used)

        // 3. Monk Lv 18 Mercy: Hand of Healing (+Physician's Touch), Self-Restoration, Superior Defense (Resist All except Force)
        val mercy18 = Character(
            id = 2205, name = "Shen", raceId = "human", level = 18, dex = 20, con = 16, wis = 18, hpCurrent = 100, hpMax = 147,
            classes = arrayOf(CharacterClass(characterId = 2205, classId = "monk", subclassId = "monk-mercy", level = 18, hitDie = 8)),
            conditions = arrayOf(
                CharacterCondition(id = 1, characterId = 2205, conditionId = "poisoned"),
                CharacterCondition(id = 2, characterId = 2205, conditionId = "frightened")
            )
        )
        val hhRes = GameEngine.dispatch(mercy18, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "monk-hand-of-healing", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(8))))
        assertEquals(112, hhRes.character.hpCurrent) // 100 + (8 + 4 WIS)
        assertFalse(hhRes.character.conditions?.any { it.conditionId == "poisoned" } == true) // Physician's Touch cleared Poisoned!
        val srMonk = GameEngine.dispatch(hhRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "monk-self-restoration")))
        assertTrue(srMonk.character.conditions.isNullOrEmpty()) // Cleared Frightened!
        val sdOn = GameEngine.dispatch(srMonk.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "monk-superior-defense")))
        assertEquals(4, sdOn.sheet.trackedResources.first { it.resource.id == "ki-points" }.used) // 1 Hand of Healing + 3 Superior Defense
        val fireHit = GameEngine.dispatch(sdOn.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "fire"))
        assertEquals(102, fireHit.character.hpCurrent) // 112 - 10 (halved!)
        val forceHit = GameEngine.dispatch(fireHit.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "force"))
        assertEquals(82, forceHit.character.hpCurrent) // 102 - 20 (NOT resisted!)

        // 4. Rogue Lv 5 Steady Aim & Uncanny Dodge; Battle Master Maneuver Save DC & Rally
        val rogue5 = Character(
            id = 2206, name = "Corvo", raceId = "human", level = 5, dex = 18, hpCurrent = 35, hpMax = 35,
            classes = arrayOf(CharacterClass(characterId = 2206, classId = "rogue", level = 5, hitDie = 8)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 2206, itemId = "dagger", equipped = true, item = dagger))
        )
        val saOn = GameEngine.dispatch(rogue5, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "rogue-steady-aim")))
        val saAtk = GameEngine.dispatch(saOn.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "dagger", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(3, 18), physicalDamageRolls = arrayOf(4))))
        assertEquals("ADVANTAGE", saAtk.lastRollOutcome?.advantageMode)
        assertEquals(18, saAtk.lastRollOutcome?.chosenD20)
        assertFalse(saAtk.character.activeModifiers?.any { it.sourceId == "steady-aim" } == true) // Auto-cleared!
        val udOn = GameEngine.dispatch(rogue5, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "rogue-uncanny-dodge")))
        val udDmg = GameEngine.dispatch(udOn.character, catalog, GameCommandPayload(type = "TAKE_DAMAGE", amount = 20, damageType = "slashing"))
        assertEquals(25, udDmg.character.hpCurrent) // 35 - 10 (Uncanny Dodge halved!)
        assertFalse(udDmg.character.activeModifiers?.any { it.sourceId == "uncanny-dodge" } == true) // Auto-consumed!

        val bm5 = Character(
            id = 2207, name = "Maximus", raceId = "human", level = 5, str = 18, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 2207, classId = "fighter", subclassId = "fighter-battlemaster", level = 5, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("fighter:maneuver:1" to "man-disarming", "fighter:maneuver:2" to "man-rally"))
        )
        val bmSheet = GameEngine.resolve(bm5, catalog)
        assertTrue(bmSheet.availableRiders.any { it.id == "man-disarming" && it.name.contains("STR DC 15") }) // 8 + 3 PB + 4 STR = 15
        assertTrue(bmSheet.availableRiders.any { it.id == "rider-tactical-mind" })
        val rallyRes = GameEngine.dispatch(bm5, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "maneuver-rally", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(6))))
        assertEquals(8, rallyRes.character.tempHp) // 6 + floor(5/2)=2 = 8 Temp HP!

        // 5. Sorcerer Wild Magic (Tides of Chaos + Surge auto-recharge + Bend Luck), Sorcery Incarnate (2 SP), Dragon Wings (60 ft Fly), & Trance of Order (Min-10 d20)!
        val wild7 = Character(
            id = 2208, name = "Chaos", raceId = "human", level = 7, cha = 18, hpCurrent = 45, hpMax = 45,
            classes = arrayOf(CharacterClass(characterId = 2208, classId = "sorcerer", subclassId = "sorcerer-wild", level = 7, hitDie = 6)),
            resources = arrayOf(CharacterResource(characterId = 2208, resourceId = "innate-sorcery", usedUses = 2))
        )
        // Sorcery Incarnate: 0 Innate Sorcery uses left -> spends 2 Sorcery Points instead!
        val siRes = GameEngine.dispatch(wild7, catalog, GameCommandPayload(type = "USE_RESOURCE", targetId = "innate-sorcery"))
        assertTrue(siRes.character.activeModifiers?.any { it.sourceId == "innate-sorcery" } == true)
        assertEquals(2, siRes.sheet.trackedResources.first { it.resource.id == "sorcery-points" }.used)
        // Spend Tides of Chaos on Initiative roll, then Wild Magic Surge auto-triggers AND recharges Tides of Chaos!
        val tocRoll = GameEngine.dispatch(siRes.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "initiative", targetId = "initiative", selectedRiderIds = arrayOf("rider-tides-of-chaos"))))
        assertEquals(1, tocRoll.sheet.trackedResources.first { it.resource.id == "tides-of-chaos" }.used)
        val surgeRes = GameEngine.dispatch(tocRoll.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "sorcerer-wild-magic-surge", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(5), physicalDamageRolls = arrayOf(50))))
        assertTrue(surgeRes.lastRollOutcome?.triggeredEffects?.any { it.contains("Wild Magic Surge TRIGGERED") } == true)
        assertEquals(0, surgeRes.sheet.trackedResources.first { it.resource.id == "tides-of-chaos" }.used) // Recharged!

        val drac14 = Character(
            id = 2209, name = "Ignis", raceId = "human", level = 14, cha = 20, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 2209, classId = "sorcerer", subclassId = "sorcerer-draconic", level = 14, hitDie = 6))
        )
        val dwOn = GameEngine.dispatch(drac14, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "sorcerer-dragon-wings")))
        assertEquals(60, dwOn.sheet.combatStats.flySpeed)

        val clock14 = Character(
            id = 2210, name = "Chronos", raceId = "human", level = 14, cha = 20, hpCurrent = 90, hpMax = 90,
            classes = arrayOf(CharacterClass(characterId = 2210, classId = "sorcerer", subclassId = "sorcerer-clockwork", level = 14, hitDie = 6))
        )
        val toOn = GameEngine.dispatch(clock14, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "sorcerer-trance-of-order")))
        val toInit = GameEngine.dispatch(toOn.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "initiative", targetId = "initiative", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(2))))
        assertEquals(10, toInit.lastRollOutcome?.chosenD20) // Trance of Order floors d20 roll 2 -> 10!
    }

    @Test
    fun testBatchDHighTierCapstonesAndWizardWarlock() {
        val paladinClass = RuleClass(id = "paladin", name = "Paladin", hitDie = 10, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "half")
        val druidClass = RuleClass(id = "druid", name = "Druid", hitDie = 8, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "WIS", spellcastingType = "full")
        val warlockClass = RuleClass(id = "warlock", name = "Warlock", hitDie = 8, savingThrows = arrayOf("WIS", "CHA"), spellcastingAbility = "CHA", spellcastingType = "pact")
        val wizardClass = RuleClass(id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"), spellcastingAbility = "INT", spellcastingType = "full")

        val wsRes = RuleResource(id = "wild-shape", classId = "druid", name = "Wild Shape", maxFormula = "4", rechargeOn = "long", unlockLevel = 2)
        val fireball = Spell(
            id = "fireball", name = "Fireball", level = 3, school = "Evocation", classes = arrayOf("wizard", "sorcerer"),
            mechanics = SpellMechanics(actionType = "save", saveAbility = "DEX", saveHalfDamage = true, damage = arrayOf(SpellDamagePart("8d6", "fire")))
        )
        val summonAb = Spell(
            id = "summon-aberration", name = "Summon Aberration", level = 4, school = "Conjuration", classes = arrayOf("warlock", "wizard"),
            mechanics = SpellMechanics(actionType = "attack", damage = arrayOf(SpellDamagePart("1d8", "psychic")))
        )

        val catalog = RulesCatalog(
            classes = arrayOf(paladinClass, druidClass, warlockClass, wizardClass),
            resources = arrayOf(wsRes),
            spells = arrayOf(fireball, summonAb)
        )

        // 1. Paladin Lv 20 Capstones: Vengeance (60 ft Fly), Glory (CHA Skill Adv), Ancients (+10 HP), Devotion (Holy Nimbus)
        val veng20 = Character(
            id = 2301, name = "Gabriel", raceId = "human", level = 20, str = 20, cha = 20, con = 16, hpCurrent = 180, hpMax = 184,
            classes = arrayOf(CharacterClass(characterId = 2301, classId = "paladin", subclassId = "paladin-vengeance", level = 20, hitDie = 10))
        )
        val angelOn = GameEngine.dispatch(veng20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-vengeance-avenging-angel")))
        assertEquals(60, angelOn.sheet.combatStats.flySpeed)
        assertEquals(1, angelOn.sheet.trackedResources.first { it.resource.id == "paladin-capstone" }.used)

        val glory20 = veng20.copy(id = 2302, classes = arrayOf(CharacterClass(characterId = 2302, classId = "paladin", subclassId = "paladin-glory", level = 20, hitDie = 10)))
        val legendOn = GameEngine.dispatch(glory20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-glory-living-legend")))
        assertEquals("ADVANTAGE", legendOn.sheet.skills.first { it.key == "persuasion" }.advantageState)
        assertEquals("ADVANTAGE", legendOn.sheet.skills.first { it.key == "intimidation" }.advantageState)

        val anc20 = veng20.copy(id = 2303, hpCurrent = 150, classes = arrayOf(CharacterClass(characterId = 2303, classId = "paladin", subclassId = "paladin-ancients", level = 20, hitDie = 10)))
        val elderOn = GameEngine.dispatch(anc20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-ancients-elder-champion")))
        assertEquals(160, elderOn.character.hpCurrent) // +10 HP!

        val dev20 = veng20.copy(id = 2304, classes = arrayOf(CharacterClass(characterId = 2304, classId = "paladin", subclassId = "paladin-devotion", level = 20, hitDie = 10)))
        val nimbusOn = GameEngine.dispatch(dev20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "paladin-devotion-holy-nimbus")))
        assertTrue(nimbusOn.character.activeModifiers?.any { it.sourceId == "holy-nimbus" } == true)

        // 2. Druid Lv 10–20: Sea Wrath of the Sea (+Stormborn Fly), Moon Moonlight Step (Adv on next atk), Archdruid Evergreen WS & Nature Magician
        val sea10 = Character(
            id = 2305, name = "Nereus", raceId = "human", level = 10, wis = 18, con = 14, hpCurrent = 70, hpMax = 73,
            classes = arrayOf(CharacterClass(characterId = 2305, classId = "druid", subclassId = "druid-sea", level = 10, hitDie = 8))
        )
        assertEquals(0, GameEngine.resolve(sea10, catalog).combatStats.flySpeed)
        val wrathOn = GameEngine.dispatch(sea10, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "druid-sea-wrath-of-the-sea", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4, 4, 4, 4))))
        assertEquals(30, wrathOn.sheet.combatStats.flySpeed) // Stormborn Fly Speed activated by Wrath of the Sea!
        assertEquals(1, wrathOn.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)

        val moon20 = Character(
            id = 2306, name = "Selene", raceId = "human", level = 20, wis = 20, con = 14, hpCurrent = 140, hpMax = 143,
            classes = arrayOf(CharacterClass(characterId = 2306, classId = "druid", subclassId = "druid-moon", level = 20, hitDie = 8)),
            resources = arrayOf(CharacterResource(characterId = 2306, resourceId = "wild-shape", usedUses = 4)),
            usedSpellSlots = SpellSlotMap(mapOf("2" to 1))
        )
        // Evergreen Wild Shape: Rolling Initiative with 0 WS remaining regains 1 WS use (4 -> 3)!
        val evergreenInit = GameEngine.dispatch(moon20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "initiative", targetId = "initiative")))
        assertEquals(3, evergreenInit.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)
        // Nature Magician: Convert 1 WS use (3 -> 4) to recover the expended Level 2 spell slot (1 -> 0)!
        val natMag = GameEngine.dispatch(evergreenInit.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "druid-archdruid-nature-magician")))
        assertEquals(0, natMag.character.usedSpellSlots?.slots?.get("2") ?: 0)
        assertEquals(4, natMag.sheet.trackedResources.first { it.resource.id == "wild-shape" }.used)
        // Moonlight Step queues Advantage on next attack and clears after weapon_attack!
        val msStep = GameEngine.dispatch(moon20, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "druid-moon-moonlight-step")))
        val msAtk = GameEngine.dispatch(msStep.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "weapon_attack", targetId = "unarmed-strike", diceMode = "PHYSICAL", physicalD20Rolls = arrayOf(4, 19))))
        assertEquals("ADVANTAGE", msAtk.lastRollOutcome?.advantageMode)
        assertEquals(19, msAtk.lastRollOutcome?.chosenD20)
        assertFalse(msAtk.character.activeModifiers?.any { it.sourceId == "moonlight-step-adv" } == true)

        // 3. Warlock Lv 14 Capstones: Fiend Hurl Through Hell (1/LR then Pact Slot), Archfey Beguiling Reaction, GOO Create Thrall
        val fiend14 = Character(
            id = 2307, name = "Mephisto", raceId = "human", level = 14, cha = 20, con = 14, hpCurrent = 100, hpMax = 101,
            classes = arrayOf(CharacterClass(characterId = 2307, classId = "warlock", subclassId = "warlock-fiend", level = 14, hitDie = 8))
        )
        val hth1 = GameEngine.dispatch(fiend14, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "warlock-fiend-hurl-through-hell", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 5, 5, 5, 5, 5, 5, 5))))
        assertEquals(40, hth1.lastRollOutcome?.totalDamage)
        assertEquals(1, hth1.sheet.trackedResources.first { it.resource.id == "hurl-through-hell" }.used)
        assertEquals(0, hth1.character.usedPactSlots)
        // 2nd use spends 1 Pact Slot!
        val hth2 = GameEngine.dispatch(hth1.character, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "warlock-fiend-hurl-through-hell", diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(4, 4, 4, 4, 4, 4, 4, 4))))
        assertEquals(32, hth2.lastRollOutcome?.totalDamage)
        assertEquals(1, hth2.character.usedPactSlots)

        val goo14 = fiend14.copy(
            id = 2308,
            classes = arrayOf(CharacterClass(characterId = 2308, classId = "warlock", subclassId = "warlock-greatoldone", level = 14, hitDie = 8)),
            spells = arrayOf(CharacterSpell(characterId = 2308, spellId = "summon-aberration", prepared = true, spell = summonAb))
        )
        assertTrue(GameEngine.resolve(goo14, catalog).actions.first { it.id == "summon-aberration" }.activeTriggers.any { it.contains("Create Thrall") })

        // 4. Wizard Lv 10–14: Diviner The Third Eye (120 ft Darkvision), Evoker Overchannel Reuse Necrotic Backlash!
        val div10 = Character(
            id = 2309, name = "Oracle", raceId = "human", level = 10, int = 18, con = 14, hpCurrent = 60, hpMax = 62,
            classes = arrayOf(CharacterClass(characterId = 2309, classId = "wizard", subclassId = "wizard-diviner", level = 10, hitDie = 6))
        )
        val eyeOn = GameEngine.dispatch(div10, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "feature", targetId = "wizard-diviner-third-eye")))
        assertEquals(120, eyeOn.sheet.combatStats.darkvision)

        val evoker14 = Character(
            id = 2310, name = "Ignis", raceId = "human", level = 14, int = 20, con = 14, hpCurrent = 80, hpMax = 86,
            classes = arrayOf(CharacterClass(characterId = 2310, classId = "wizard", subclassId = "wizard-evoker", level = 14, hitDie = 6)),
            spells = arrayOf(CharacterSpell(characterId = 2310, spellId = "fireball", prepared = true, spell = fireball))
        )
        // 1st Overchannel use: free (HP stays 80)
        val oc1 = GameEngine.dispatch(evoker14, catalog, GameCommandPayload(type = "EXECUTE_ROLL", rollRequest = RollRequest(rollType = "spell", targetId = "fireball", slotLevel = 3, selectedRiderIds = arrayOf("rider-overchannel"))))
        assertEquals(53, oc1.lastRollOutcome?.totalDamage)
        assertEquals(80, oc1.character.hpCurrent)
        // 2nd Overchannel reuse: maximizes Fireball (53) AND deals 2 * 3 = 6d12 unresistable Necrotic backlash (6×5 = 30 HP -> 80 - 30 = 50)!
        val oc2 = GameEngine.dispatch(
            oc1.character, catalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "spell", targetId = "fireball", slotLevel = 3,
                    selectedRiderIds = arrayOf("rider-overchannel"),
                    diceMode = "PHYSICAL", physicalDamageRolls = arrayOf(5, 5, 5, 5, 5, 5)
                )
            )
        )
        assertEquals(53, oc2.lastRollOutcome?.totalDamage)
        assertEquals(50, oc2.character.hpCurrent) // 80 - 30 Necrotic backlash!
        assertTrue(oc2.lastRollOutcome?.triggeredEffects?.any { it.contains("Overchannel Backlash: Took 30") } == true)

        // 5. 2024 PHB Smite Exclusivity + Wrathful Smite Slot Consumption
        val smitePalClass = paladinClass.copy(
            combatRiders = arrayOf(
                CombatRider(id = "rider-divine-smite", name = "Divine Smite", dice = "2d8", damageType = "radiant", appliesTo = "melee_damage", consumesSlotLevel = 1, minLevel = 2)
            )
        )
        val wrathfulSmite = Spell(
            id = "wrathful-smite", name = "Wrathful Smite", level = 1, school = "Necromancy", classes = arrayOf("paladin"),
            mechanics = SpellMechanics(
                actionType = "save", saveAbility = "WIS",
                rider = CombatRider(id = "spell-wrathful-smite", name = "Wrathful Smite (+1d6 Psychic)", dice = "1d6", damageType = "psychic", appliesTo = "melee_damage", consumesSlotLevel = 1)
            )
        )
        val divineSmiteSpell = Spell(id = "divine-smite", name = "Divine Smite", level = 1, school = "Evocation", classes = arrayOf("paladin"))
        val greatsword = Item(id = "greatsword", name = "Greatsword", type = "Martial Melee Weapon", category = "weapon", damageDice = "2d6", damageType = "slashing", properties = arrayOf("heavy", "two-handed"))
        val smiteCatalog = catalog.copy(
            classes = arrayOf(smitePalClass),
            items = arrayOf(greatsword),
            spells = arrayOf(wrathfulSmite, divineSmiteSpell)
        )
        val pal3 = Character(
            id = 2311, name = "Skarna", raceId = "human", level = 3, str = 16, cha = 16, con = 14, hpCurrent = 28, hpMax = 28,
            classes = arrayOf(CharacterClass(characterId = 2311, classId = "paladin", subclassId = "paladin-vengeance", level = 3, hitDie = 10)),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 2311, itemId = "greatsword", equipped = true, item = greatsword)),
            spells = arrayOf(CharacterSpell(characterId = 2311, spellId = "wrathful-smite", prepared = true, spell = wrathfulSmite))
        )
        // Trying to stack both Divine Smite + Wrathful Smite on 1 attack only applies 1 Bonus Action Smite!
        val stackedAttempt = GameEngine.dispatch(
            pal3, smiteCatalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack", targetId = "greatsword",
                    selectedRiderIds = arrayOf("rider-divine-smite", "spell-wrathful-smite"),
                    useFreeCast = true, diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(4, 4, 5, 5)
                )
            )
        )
        assertTrue(stackedAttempt.lastRollOutcome?.triggeredEffects?.any { it.contains("Only 1 Bonus Action Smite/Strike") } == true)
        assertFalse(stackedAttempt.lastRollOutcome?.damageParts?.any { it.source.contains("Wrathful Smite") } == true)
        assertEquals(1, stackedAttempt.character.usedSpellSlots?.slots?.get("free:class:paladin:smite:divine-smite"))
        // Casting Wrathful Smite on the next attack consumes a Level 1 spell slot!
        val wrathOnly = GameEngine.dispatch(
            stackedAttempt.character, smiteCatalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack", targetId = "greatsword",
                    selectedRiderIds = arrayOf("spell-wrathful-smite"),
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(4, 4, 5)
                )
            )
        )
        assertEquals(1, wrathOnly.character.usedSpellSlots?.slots?.get("1"))

        // Goliath (Fire Giant) raceId fallback without explicit featureChoices + GWF inline upgrade logging
        val goliathPal = Character(
            id = 2312, name = "Skarna Fire", raceId = "goliath-fire", level = 3, str = 16, cha = 16, con = 14, hpCurrent = 28, hpMax = 28,
            classes = arrayOf(CharacterClass(characterId = 2312, classId = "paladin", subclassId = "paladin-vengeance", level = 3, hitDie = 10)),
            proficiencies = CharacterProficiencies(featureChoices = mapOf("paladin:fighting-style:1" to "fs-gwf")),
            inventory = arrayOf(CharacterInventoryItem(id = 1, characterId = 2312, itemId = "greatsword", equipped = true, item = greatsword))
        )
        val goliathSheet = GameEngine.resolve(goliathPal, smiteCatalog)
        val fireRider = goliathSheet.availableRiders.find { it.id == "rider-giant-fire" }
        assertNotNull(fireRider, "goliath-fire should grant rider-giant-fire even without explicit featureChoices")
        assertEquals("1d10", fireRider.dice)
        assertEquals("giant-ancestry", fireRider.consumesResourceId)

        val gwfRoll = GameEngine.dispatch(
            goliathPal, smiteCatalog,
            GameCommandPayload(
                type = "EXECUTE_ROLL",
                rollRequest = RollRequest(
                    rollType = "weapon_attack", targetId = "greatsword",
                    diceMode = "PHYSICAL",
                    physicalD20Rolls = arrayOf(15), physicalDamageRolls = arrayOf(1, 2)
                )
            )
        )
        assertEquals(9, gwfRoll.lastRollOutcome?.totalDamage) // [1->3 + 2->3] + 3 STR = 9
        assertTrue(
            gwfRoll.lastRollOutcome?.triggeredEffects?.any { it.contains("1→3+2→3") } == true,
            "GWF should log exact raw→3 upgrades: ${gwfRoll.lastRollOutcome?.triggeredEffects?.joinToString()}"
        )

        // 6. Lay on Hands Pool = Paladin Level * 5, exact 1-for-1 HP spend, Ally heal, and full-pool default
        val lohRes = RuleResource(id = "lay-on-hands", classId = "paladin", name = "Lay on Hands", maxFormula = "level_x5", rechargeOn = "long", unlockLevel = 1)
        val lohCatalog = smiteCatalog.copy(resources = arrayOf(lohRes))
        val injuredPal = goliathPal.copy(hpCurrent = 10, hpMax = 28) // Lv 3 -> 15 HP pool
        val lohSheet = GameEngine.resolve(injuredPal, lohCatalog)
        assertEquals(15, lohSheet.trackedResources.first { it.resource.id == "lay-on-hands" }.max)

        // Spend 1 pt on an ally -> pool drops 15 -> 14, self HP stays 10
        val allyHeal = GameEngine.dispatch(
            injuredPal, lohCatalog,
            GameCommandPayload(type = "USE_RESOURCE", targetId = "lay-on-hands", amount = 1, textValue = "ally")
        )
        assertEquals(1, allyHeal.sheet.trackedResources.first { it.resource.id == "lay-on-hands" }.used)
        assertEquals(10, allyHeal.character.hpCurrent)
        assertEquals(1, allyHeal.lastRollOutcome?.totalHealing)

        // Spend default (no amount) on self -> spends full remaining 14 HP pool (not flat 5!) -> HP 10 + 14 = 24
        val fullSelfHeal = GameEngine.dispatch(
            allyHeal.character, lohCatalog,
            GameCommandPayload(type = "USE_RESOURCE", targetId = "lay-on-hands")
        )
        assertEquals(15, fullSelfHeal.sheet.trackedResources.first { it.resource.id == "lay-on-hands" }.used)
        assertEquals(24, fullSelfHeal.character.hpCurrent)
        assertEquals(14, fullSelfHeal.lastRollOutcome?.totalHealing)

        // 7. Bludgeoning, Piercing, Slashing & Physical Damage Defenses
        val bpsHero = goliathPal.copy(
            hpCurrent = 40,
            hpMax = 40,
            resistances = arrayOf("slashing"),
            immunities = arrayOf("piercing"),
            vulnerabilities = arrayOf("bludgeoning")
        )
        val afterSlash = GameEngine.dispatch(
            bpsHero, lohCatalog,
            GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "slashing")
        )
        assertEquals(35, afterSlash.character.hpCurrent) // 10 / 2 = 5

        val afterPierce = GameEngine.dispatch(
            afterSlash.character, lohCatalog,
            GameCommandPayload(type = "TAKE_DAMAGE", amount = 10, damageType = "piercing")
        )
        assertEquals(35, afterPierce.character.hpCurrent) // Immune -> 0

        val afterBludge = GameEngine.dispatch(
            afterPierce.character, lohCatalog,
            GameCommandPayload(type = "TAKE_DAMAGE", amount = 6, damageType = "bludgeoning")
        )
        assertEquals(23, afterBludge.character.hpCurrent) // 6 * 2 = 12

        // Explicit "physical" resistance also halves incoming slashing, piercing, and bludgeoning damage
        val physResHero = goliathPal.copy(hpCurrent = 40, hpMax = 40, resistances = arrayOf("physical"))
        val afterPhysSlash = GameEngine.dispatch(
            physResHero, lohCatalog,
            GameCommandPayload(type = "TAKE_DAMAGE", amount = 12, damageType = "slashing")
        )
        assertEquals(34, afterPhysSlash.character.hpCurrent) // 12 / 2 = 6
    }
}
