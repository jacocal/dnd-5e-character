package org.dndcharacter.shared.engine

import kotlin.math.max
import org.dndcharacter.shared.model.*

internal object CompanionRules {

    private data class BeastSpec(
        val id: String,
        val name: String,
        val cr: Double,
        val crLabel: String,
        val hasFly: Boolean,
        val sizeCategory: String,
        val sizeFt: Double,
        val baseAc: Int,
        val baseHp: Int,
        val speed: String,
        val speedFt: Int,
        val senses: String,
        val darkvisionFt: Int,
        val str: Int,
        val dex: Int,
        val con: Int,
        val int: Int,
        val wis: Int,
        val cha: Int,
        val attackName: String,
        val attackBonus: Int,
        val damageDice: String,
        val damageBonus: Int,
        val damageType: String,
        val secondaryAttackName: String? = null,
        val secondaryAttackBonus: Int? = null,
        val secondaryDamageDice: String? = null,
        val secondaryDamageBonus: Int = 0,
        val secondaryDamageType: String? = null,
        val traits: Array<String> = emptyArray(),
        val specialAction: String? = null,
        val notes: String,
        val skillBonuses: Map<String, Int> = emptyMap()
    )

    private val WILD_SHAPE_BEASTS = listOf(
        BeastSpec(
            id = "ws-cat", name = "Wild Shape: Cat", cr = 0.0, crLabel = "0", hasFly = false,
            sizeCategory = "Tiny", sizeFt = 2.5, baseAc = 12, baseHp = 2,
            speed = "40 ft., Climb 40 ft.", speedFt = 40, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 3, dex = 15, con = 10, int = 3, wis = 12, cha = 7,
            attackName = "Scratch", attackBonus = 0, damageDice = "1d4", damageBonus = -2, damageType = "slashing",
            traits = arrayOf("Jumper", "Stealthy Scout"),
            notes = "Ideal Tiny infiltrator with Climb 40 ft. and Darkvision 60 ft.",
            skillBonuses = mapOf("perception" to 3, "stealth" to 4)
        ),
        BeastSpec(
            id = "ws-wolf", name = "Wild Shape: Wolf", cr = 0.25, crLabel = "1/4", hasFly = false,
            sizeCategory = "Medium", sizeFt = 5.0, baseAc = 12, baseHp = 11,
            speed = "40 ft.", speedFt = 40, senses = "Normal", darkvisionFt = 0,
            str = 14, dex = 15, con = 12, int = 3, wis = 12, cha = 6,
            attackName = "Bite (Auto-Prone)", attackBonus = 4, damageDice = "1d6", damageBonus = 2, damageType = "piercing",
            traits = arrayOf("Pack Tactics"),
            notes = "Pack Tactics (Advantage near an ally); Bite knocks Medium or smaller targets Prone.",
            skillBonuses = mapOf("perception" to 5, "stealth" to 4)
        ),
        BeastSpec(
            id = "ws-panther", name = "Wild Shape: Panther", cr = 0.25, crLabel = "1/4", hasFly = false,
            sizeCategory = "Medium", sizeFt = 5.0, baseAc = 13, baseHp = 13,
            speed = "50 ft., Climb 40 ft.", speedFt = 50, senses = "Normal", darkvisionFt = 0,
            str = 14, dex = 16, con = 10, int = 3, wis = 14, cha = 7,
            attackName = "Rend", attackBonus = 4, damageDice = "1d6", damageBonus = 2, damageType = "slashing",
            traits = arrayOf("Nimble Escape (Bonus Action Disengage/Hide)"),
            specialAction = "Nimble Escape: Disengage or Hide as a Bonus Action.",
            notes = "Fast 50 ft. skirmisher with Climb 40 ft. and Bonus Action Disengage/Hide.",
            skillBonuses = mapOf("perception" to 4, "stealth" to 6)
        ),
        BeastSpec(
            id = "ws-riding-horse", name = "Wild Shape: Riding Horse", cr = 0.25, crLabel = "1/4", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 11, baseHp = 13,
            speed = "60 ft.", speedFt = 60, senses = "Normal", darkvisionFt = 0,
            str = 16, dex = 13, con = 12, int = 2, wis = 11, cha = 7,
            attackName = "Hooves", attackBonus = 5, damageDice = "1d8", damageBonus = 3, damageType = "bludgeoning",
            traits = arrayOf("60 ft. Sprint Mount"),
            notes = "High-speed Large mount form (60 ft. movement)."
        ),
        BeastSpec(
            id = "ws-giant-badger", name = "Wild Shape: Giant Badger", cr = 0.25, crLabel = "1/4", hasFly = false,
            sizeCategory = "Medium", sizeFt = 5.0, baseAc = 13, baseHp = 15,
            speed = "30 ft., Burrow 10 ft.", speedFt = 30, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 13, dex = 10, con = 15, int = 2, wis = 12, cha = 5,
            attackName = "Bite", attackBonus = 3, damageDice = "1d6", damageBonus = 1, damageType = "piercing",
            secondaryAttackName = "Claws", secondaryAttackBonus = 3, secondaryDamageDice = "1d4", secondaryDamageBonus = 1, secondaryDamageType = "slashing",
            traits = arrayOf("Burrow 10 ft.", "Poison Resistance"),
            notes = "Burrowing medium beast with Darkvision 60 ft."
        ),
        BeastSpec(
            id = "ws-black-bear", name = "Wild Shape: Black Bear", cr = 0.5, crLabel = "1/2", hasFly = false,
            sizeCategory = "Medium", sizeFt = 5.0, baseAc = 11, baseHp = 19,
            speed = "30 ft., Climb 30 ft.", speedFt = 30, senses = "Normal", darkvisionFt = 0,
            str = 15, dex = 12, con = 14, int = 2, wis = 12, cha = 7,
            attackName = "Multiattack: Rend", attackBonus = 4, damageDice = "1d6", damageBonus = 2, damageType = "slashing",
            traits = arrayOf("Multiattack (2 Rend attacks)"),
            notes = "Makes two Rend attacks per Action; Climb 30 ft."
        ),
        BeastSpec(
            id = "ws-warhorse", name = "Wild Shape: Warhorse", cr = 0.5, crLabel = "1/2", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 11, baseHp = 19,
            speed = "60 ft.", speedFt = 60, senses = "Normal", darkvisionFt = 0,
            str = 18, dex = 12, con = 13, int = 2, wis = 12, cha = 7,
            attackName = "Hooves (Trampling Charge)", attackBonus = 6, damageDice = "2d4", damageBonus = 4, damageType = "bludgeoning",
            traits = arrayOf("Trampling Charge (20 ft. move → Prone + Bonus Action Hooves)"),
            notes = "Move 20 ft. straight into a hit to knock Large or smaller targets Prone."
        ),
        BeastSpec(
            id = "ws-brown-bear", name = "Wild Shape: Brown Bear", cr = 1.0, crLabel = "1", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 11, baseHp = 22,
            speed = "40 ft., Climb 30 ft.", speedFt = 40, senses = "Normal", darkvisionFt = 0,
            str = 17, dex = 12, con = 15, int = 2, wis = 13, cha = 7,
            attackName = "Bite (Multiattack)", attackBonus = 5, damageDice = "1d8", damageBonus = 3, damageType = "piercing",
            secondaryAttackName = "Claws (Auto-Prone)", secondaryAttackBonus = 5, secondaryDamageDice = "1d4", secondaryDamageBonus = 3, secondaryDamageType = "slashing",
            traits = arrayOf("Multiattack (1 Bite + 1 Claws)", "Claws Auto-Prone"),
            notes = "Multiattack: 1 Bite + 1 Claws; Claws knock Large or smaller targets Prone."
        ),
        BeastSpec(
            id = "ws-dire-wolf", name = "Wild Shape: Dire Wolf", cr = 1.0, crLabel = "1", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 14, baseHp = 22,
            speed = "50 ft.", speedFt = 50, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 17, dex = 15, con = 15, int = 3, wis = 12, cha = 7,
            attackName = "Bite (Pack Tactics & Prone)", attackBonus = 5, damageDice = "1d10", damageBonus = 3, damageType = "piercing",
            traits = arrayOf("Pack Tactics", "Auto-Prone on Hit"),
            notes = "Pack Tactics (Advantage near ally) & knocks Large or smaller targets Prone."
        ),
        BeastSpec(
            id = "ws-giant-spider", name = "Wild Shape: Giant Spider", cr = 1.0, crLabel = "1", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 14, baseHp = 26,
            speed = "30 ft., Climb 30 ft.", speedFt = 30, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 14, dex = 16, con = 12, int = 2, wis = 11, cha = 4,
            attackName = "Bite (+2d6 Poison)", attackBonus = 5, damageDice = "1d8", damageBonus = 3, damageType = "piercing",
            secondaryAttackName = "Web (Recharge 5-6, Restrained)", secondaryAttackBonus = 5, secondaryDamageDice = "2d6", secondaryDamageBonus = 0, secondaryDamageType = "poison",
            traits = arrayOf("Spider Climb", "Web Walker", "Darkvision 60 ft."),
            specialAction = "Web (Recharge 5-6): DEX Save DC 13 or Restrained (30/60 ft.).",
            notes = "Bite adds +2d6 Poison damage; walks freely on ceilings and webs.",
            skillBonuses = mapOf("perception" to 4, "stealth" to 7)
        ),
        BeastSpec(
            id = "ws-lion", name = "Wild Shape: Lion", cr = 1.0, crLabel = "1", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 12, baseHp = 22,
            speed = "50 ft.", speedFt = 50, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 17, dex = 15, con = 11, int = 3, wis = 12, cha = 8,
            attackName = "Multiattack: Rend", attackBonus = 5, damageDice = "1d8", damageBonus = 3, damageType = "slashing",
            traits = arrayOf("Pack Tactics", "Running Leap (25 ft.)", "Multiattack (2 Rend)"),
            specialAction = "Roar (1/Rest): WIS Save DC 11 or Frightened until end of next turn.",
            notes = "Two Rend attacks per turn with Pack Tactics and Frightening Roar."
        ),
        BeastSpec(
            id = "ws-giant-eagle", name = "Wild Shape: Giant Eagle", cr = 1.0, crLabel = "1", hasFly = true,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 13, baseHp = 26,
            speed = "10 ft., Fly 80 ft.", speedFt = 80, senses = "Normal", darkvisionFt = 0,
            str = 16, dex = 17, con = 13, int = 8, wis = 14, cha = 10,
            attackName = "Multiattack: Beak (+1d6 Radiant)", attackBonus = 5, damageDice = "1d6", damageBonus = 3, damageType = "piercing",
            traits = arrayOf("Fly 80 ft.", "Multiattack (2 Beak)"),
            notes = "Unlocked at Druid Lv 8+: 80 ft. Fly speed and two Beak attacks."
        ),
        BeastSpec(
            id = "ws-polar-bear", name = "Wild Shape: Polar Bear", cr = 2.0, crLabel = "2", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 12, baseHp = 42,
            speed = "40 ft., Swim 40 ft.", speedFt = 40, senses = "Normal", darkvisionFt = 0,
            str = 20, dex = 14, con = 16, int = 2, wis = 13, cha = 7,
            attackName = "Multiattack: Rend", attackBonus = 7, damageDice = "1d8", damageBonus = 5, damageType = "slashing",
            traits = arrayOf("Cold Resistance", "Swim 40 ft.", "Multiattack (2 Rend)"),
            notes = "Circle of the Moon Lv 6+ (CR 2): High STR 20, Cold Resistance, 2 Rend attacks."
        ),
        BeastSpec(
            id = "ws-saber-toothed-tiger", name = "Wild Shape: Saber-Toothed Tiger", cr = 2.0, crLabel = "2", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 13, baseHp = 52,
            speed = "40 ft.", speedFt = 40, senses = "Darkvision 60 ft.", darkvisionFt = 60,
            str = 18, dex = 17, con = 15, int = 3, wis = 12, cha = 8,
            attackName = "Multiattack: Rend", attackBonus = 6, damageDice = "2d6", damageBonus = 4, damageType = "slashing",
            traits = arrayOf("Nimble Escape (BA Disengage/Hide)", "Running Leap", "Multiattack (2 Rend)"),
            notes = "Circle of the Moon Lv 6+ (CR 2): Two 2d6+4 Rend attacks + Bonus Action Disengage/Hide."
        ),
        BeastSpec(
            id = "ws-giant-scorpion", name = "Wild Shape: Giant Scorpion", cr = 3.0, crLabel = "3", hasFly = false,
            sizeCategory = "Large", sizeFt = 10.0, baseAc = 15, baseHp = 52,
            speed = "40 ft.", speedFt = 40, senses = "Blindsight 60 ft.", darkvisionFt = 60,
            str = 16, dex = 13, con = 15, int = 1, wis = 9, cha = 3,
            attackName = "Claw (Auto-Grapple)", attackBonus = 5, damageDice = "1d8", damageBonus = 3, damageType = "bludgeoning",
            secondaryAttackName = "Sting (+3d10 Poison)", secondaryAttackBonus = 5, secondaryDamageDice = "1d10", secondaryDamageBonus = 3, secondaryDamageType = "piercing",
            traits = arrayOf("Blindsight 60 ft.", "Multiattack (2 Claws + 1 Sting)"),
            notes = "Circle of the Moon Lv 9+ (CR 3): 2 Claws (Auto-Grapple DC 13) + 1 venomous Sting."
        ),
        BeastSpec(
            id = "ws-elephant", name = "Wild Shape: Elephant", cr = 4.0, crLabel = "4", hasFly = false,
            sizeCategory = "Huge", sizeFt = 15.0, baseAc = 12, baseHp = 76,
            speed = "40 ft.", speedFt = 40, senses = "Normal", darkvisionFt = 0,
            str = 22, dex = 9, con = 17, int = 3, wis = 11, cha = 6,
            attackName = "Multiattack: Gore (Charge → Prone)", attackBonus = 8, damageDice = "2d8", damageBonus = 6, damageType = "piercing",
            secondaryAttackName = "Trample (Prone Target)", secondaryAttackBonus = 8, secondaryDamageDice = "2d10", secondaryDamageBonus = 6, secondaryDamageType = "bludgeoning",
            traits = arrayOf("Huge (15×15 ft.)", "Multiattack (2 Gore)", "Bonus Action Trample"),
            notes = "Circle of the Moon Lv 12+ (CR 4): Huge bruiser with STR 22 and Trample."
        ),
        BeastSpec(
            id = "ws-triceratops", name = "Wild Shape: Triceratops", cr = 5.0, crLabel = "5", hasFly = false,
            sizeCategory = "Huge", sizeFt = 15.0, baseAc = 14, baseHp = 114,
            speed = "50 ft.", speedFt = 50, senses = "Normal", darkvisionFt = 0,
            str = 22, dex = 9, con = 17, int = 2, wis = 11, cha = 5,
            attackName = "Multiattack: Gore (+2d8 Charge & Prone)", attackBonus = 9, damageDice = "2d12", damageBonus = 6, damageType = "piercing",
            traits = arrayOf("Huge (15×15 ft.)", "Multiattack (2 Gore)", "Trampling Charge"),
            notes = "Circle of the Moon Lv 15+ (CR 5): Devastating Huge Gore charge."
        ),
        BeastSpec(
            id = "ws-mammoth", name = "Wild Shape: Mammoth", cr = 6.0, crLabel = "6", hasFly = false,
            sizeCategory = "Huge", sizeFt = 15.0, baseAc = 13, baseHp = 126,
            speed = "50 ft.", speedFt = 50, senses = "Normal", darkvisionFt = 0,
            str = 24, dex = 9, con = 21, int = 3, wis = 11, cha = 6,
            attackName = "Multiattack: Gore (Charge → Prone)", attackBonus = 10, damageDice = "2d10", damageBonus = 7, damageType = "piercing",
            secondaryAttackName = "Trample (Prone Target)", secondaryAttackBonus = 10, secondaryDamageDice = "4d10", secondaryDamageBonus = 7, secondaryDamageType = "bludgeoning",
            traits = arrayOf("Huge (15×15 ft.)", "STR 24 / CON 21", "Multiattack (2 Gore)", "BA Trample"),
            notes = "Circle of the Moon Lv 18+ (CR 6): Apex Huge beast form."
        )
    )

    /**
     * Resolves an active 2024 Wild Shape form BEFORE computing sheet ability scores, AC, speed, and saves.
     * Returns null if the character is not currently in a Wild Shape form.
     */
    fun resolveActiveWildShape(
        char: Character,
        baseWisMod: Int,
        spellAtk: Int
    ): CompanionForm? {
        val activeId = char.proficiencies?.activeCompanionId ?: return null
        if (!activeId.startsWith("ws-")) return null
        val druidCls = char.classes?.find { it.classId.equals("druid", ignoreCase = true) } ?: return null
        val druidLvl = druidCls.level
        if (druidLvl < 2) return null
        val isMoonDruid = druidLvl >= 3 && (druidCls.subclassId?.contains("moon", ignoreCase = true) == true)
        val maxCr = maxWildShapeCr(druidLvl, isMoonDruid)
        val canFly = druidLvl >= 8
        val spec = WILD_SHAPE_BEASTS.find { it.id == activeId && it.cr <= maxCr && (!it.hasFly || canFly) } ?: return null
        return buildWildShapeForm(spec, druidLvl, isMoonDruid, baseWisMod, spellAtk)
    }

    fun maxWildShapeCr(druidLvl: Int, isMoonDruid: Boolean): Double {
        if (druidLvl < 2) return -1.0
        if (isMoonDruid) return max(1, druidLvl / 3).toDouble()
        return when {
            druidLvl >= 8 -> 1.0
            druidLvl >= 4 -> 0.5
            else -> 0.25
        }
    }

    fun getBeastSkillBonus(formId: String, skillKey: String): Int? =
        WILD_SHAPE_BEASTS.find { it.id == formId }?.skillBonuses?.get(skillKey.lowercase())

    private fun buildWildShapeForm(
        spec: BeastSpec,
        druidLvl: Int,
        isMoonDruid: Boolean,
        wisMod: Int,
        @Suppress("UNUSED_PARAMETER") spellAtk: Int
    ): CompanionForm {
        // 2024 PHB: Standard Druid Temp HP = Druid Level; Circle of the Moon = 3 * Druid Level & AC max(beast, 13 + WIS)
        // Beast forms use the beast statblock's own attack bonus (2024 PHB does NOT substitute spellAtk).
        val wsTempHp = if (isMoonDruid) 3 * druidLvl else druidLvl
        val effectiveAc = if (isMoonDruid) max(spec.baseAc, 13 + wisMod) else spec.baseAc
        val effectiveAtk = spec.attackBonus
        val effectiveSecAtk = spec.secondaryAttackBonus
        val wsLabel = if (isMoonDruid) {
            "2024 Circle of the Moon: +$wsTempHp Temp HP, AC max(${spec.baseAc}, 13+WIS=$effectiveAc)${if (druidLvl >= 6) ", +WIS to CON Saves" else ""}"
        } else {
            "2024 Wild Shape: +$wsTempHp Temp HP (Retain your own HP & INT/WIS/CHA)"
        }
        return CompanionForm(
            id = spec.id,
            name = spec.name,
            category = "Wild Shape Beast",
            maxHp = wsTempHp,
            armorClass = effectiveAc,
            speed = spec.speed,
            attackName = spec.attackName,
            attackBonus = effectiveAtk,
            damageDice = spec.damageDice,
            damageBonus = spec.damageBonus,
            damageType = spec.damageType,
            notes = "$wsLabel. ${spec.notes}",
            isWildShape = true,
            challengeRating = spec.crLabel,
            sizeCategory = spec.sizeCategory,
            sizeFt = spec.sizeFt,
            speedFt = spec.speedFt,
            senses = spec.senses,
            str = spec.str,
            dex = spec.dex,
            con = spec.con,
            int = spec.int,
            wis = spec.wis,
            cha = spec.cha,
            traits = spec.traits,
            secondaryAttackName = spec.secondaryAttackName,
            secondaryAttackBonus = effectiveSecAtk,
            secondaryDamageDice = spec.secondaryDamageDice,
            secondaryDamageBonus = spec.secondaryDamageBonus,
            secondaryDamageType = spec.secondaryDamageType,
            specialAction = spec.specialAction,
            tempHpGrant = wsTempHp,
            darkvisionFt = spec.darkvisionFt
        )
    }

    fun buildAvailableCompanions(
        char: Character,
        knownSpells: Array<KnownSpell>,
        spellcastingStats: Array<ResolvedSpellcastingStats>,
        effModMap: Map<String, Int>,
        pb: Int,
        activeChosenFeatureIds: Set<String>
    ): Array<CompanionForm> {
        val forms = mutableListOf<CompanionForm>()
        val primarySpellStat = spellcastingStats.firstOrNull()
        // Summoned creatures are NOT penalized by the caster's Exhaustion! Add back exhaustion*2 cleanly.
        val casterExhRestore = char.exhaustion * 2
        fun classSpellAtk(classId: String?): Int {
            val st = classId?.let { cid -> spellcastingStats.find { it.classId.equals(cid, ignoreCase = true) } } ?: primarySpellStat
            return (st?.attackBonus?.plus(casterExhRestore)) ?: (pb + 3)
        }
        fun classSpellMod(classId: String?): Int {
            val st = classId?.let { cid -> spellcastingStats.find { it.classId.equals(cid, ignoreCase = true) } } ?: primarySpellStat
            return st?.let { effModMap[it.ability.lowercase()] } ?: (effModMap["wis"] ?: 3)
        }
        val spellAtk = classSpellAtk(null)
        val spellMod = classSpellMod(null)
        val druidSpellAtk = classSpellAtk("druid")
        val rangerSpellAtk = classSpellAtk("ranger")
        val paladinSpellAtk = classSpellAtk("paladin")
        val wisMod = effModMap["wis"] ?: 2

        val customName = char.proficiencies?.companionCustomName?.takeIf { it.isNotBlank() }
        val activeId = char.proficiencies?.activeCompanionId
        val selectedVariant = char.proficiencies?.companionVariant?.lowercase()
        val selectedUpcast = (char.proficiencies?.companionUpcastLevel ?: 2).coerceIn(2, 9)

        val druidCls = char.classes?.find { it.classId.equals("druid", ignoreCase = true) }
        val druidLvl = druidCls?.level ?: 0
        val isMoonDruid = druidLvl >= 3 && (druidCls?.subclassId?.contains("moon", ignoreCase = true) == true)
        val isStarsDruid = druidLvl >= 3 && (druidCls?.subclassId?.contains("stars", ignoreCase = true) == true)
        val clericCls = char.classes?.find { it.classId.equals("cleric", ignoreCase = true) }
        val isTrickeryCleric = (clericCls?.level ?: 0) >= 3 && (clericCls?.subclassId?.contains("trickery", ignoreCase = true) == true)
        val rangerCls = char.classes?.find { it.classId.equals("ranger", ignoreCase = true) }
        val isBeastMaster = (rangerCls?.level ?: 0) >= 3 && (rangerCls?.subclassId?.contains("beast", ignoreCase = true) == true)
        val paladinLvl = char.classes?.find { it.classId.equals("paladin", ignoreCase = true) }?.level ?: 0
        val wizardLvl = char.classes?.find { it.classId.equals("wizard", ignoreCase = true) }?.level ?: 0
        val rogueCls = char.classes?.find { it.classId.equals("rogue", ignoreCase = true) }
        val isArcaneTrickster = (rogueCls?.level ?: 0) >= 3 && (rogueCls?.subclassId?.contains("arcane", ignoreCase = true) == true || rogueCls?.subclassId?.contains("trickster", ignoreCase = true) == true)
        val hasTelekinetic = char.feats?.any { it.id.equals("telekinetic", ignoreCase = true) } == true
        val hasChainPact = activeChosenFeatureIds.contains("inv-pact-of-the-chain")
        val knownSpellIds = knownSpells.map { it.spell.id.lowercase() }.toSet()
        val preparedSpellIds = knownSpells.filter { it.prepared || it.alwaysPrepared }.map { it.spell.id.lowercase() }.toSet()
        // 2024 PHB: Only Wizards (Ritual Adept) can cast unprepared ritual spells from their spellbook!
        val activeSpellIds = knownSpellIds.filter { id ->
            id in preparedSpellIds || (wizardLvl >= 1 && knownSpells.any { it.spell.id.equals(id, ignoreCase = true) && it.spell.isRitual })
        }.toSet()

        // 1. Druid Wild Shape (2024 PHB CR-gated Beast Roster)
        if (druidLvl >= 2) {
            val maxCr = maxWildShapeCr(druidLvl, isMoonDruid)
            val canFly = druidLvl >= 8
            WILD_SHAPE_BEASTS
                .filter { it.cr <= maxCr && (!it.hasFly || canFly) }
                .forEach { spec ->
                    forms.add(buildWildShapeForm(spec, druidLvl, isMoonDruid, wisMod, spellAtk))
                }
        }

        // 1b. Druid Circle of the Stars — Starry Form (Lv 3+, Twinkling Constellations at Lv 10+: Fly 20 ft. Hover on Dragon ONLY)
        if (isStarsDruid) {
            val starDice = if (druidLvl >= 10) "2d8" else "1d8"
            val dragonFlyNote = if (druidLvl >= 10) " • Twinkling Constellations: Fly 20 ft. (Hover)" else ""
            forms.addAll(
                listOf(
                    CompanionForm(
                        id = "starry-archer",
                        name = "Starry Form: Archer",
                        category = "Starry Form",
                        maxHp = 0,
                        armorClass = 0,
                        speed = "Your Speed",
                        speedFt = 30,
                        sizeCategory = char.size,
                        sizeFt = 5.0,
                        senses = "Bright Light 10 ft. / Dim +10 ft.",
                        attackName = "Luminous Arrow (Bonus Action, 60 ft.)",
                        attackBonus = druidSpellAtk,
                        damageDice = starDice,
                        damageBonus = max(1, wisMod),
                        damageType = "radiant",
                        traits = arrayOf("Spends 1 Wild Shape Charge", "10-Minute Duration (No Conc)", "Bonus Action Ranged Spell Attack (60 ft.)"),
                        specialAction = "When you activate and as a Bonus Action on each turn, fire a luminous arrow (+$druidSpellAtk, $starDice + ${max(1, wisMod)} Radiant).",
                        notes = "2024 Circle of the Stars: Retain your own body, stats, and spellcasting."
                    ),
                    CompanionForm(
                        id = "starry-chalice",
                        name = "Starry Form: Chalice",
                        category = "Starry Form",
                        maxHp = 0,
                        armorClass = 0,
                        speed = "Your Speed",
                        speedFt = 30,
                        sizeCategory = char.size,
                        sizeFt = 5.0,
                        senses = "Bright Light 10 ft. / Dim +10 ft.",
                        attackName = "Chalice Healing Bonus ($starDice + ${max(1, wisMod)} HP)",
                        attackBonus = 0,
                        damageDice = "",
                        damageBonus = 0,
                        damageType = "",
                        traits = arrayOf("Spends 1 Wild Shape Charge", "10-Minute Duration (No Conc)", "Triggers on Healing Spell Cast"),
                        specialAction = "Whenever you cast a leveled spell that restores HP, heal yourself or another creature within 30 ft. for an extra $starDice + ${max(1, wisMod)} HP.",
                        notes = "2024 Circle of the Stars: Massive healing multiplier."
                    ),
                    CompanionForm(
                        id = "starry-dragon",
                        name = "Starry Form: Dragon",
                        category = "Starry Form",
                        maxHp = 0,
                        armorClass = 0,
                        speed = if (druidLvl >= 10) "Your Speed, Fly 20 ft. (Hover)" else "Your Speed",
                        speedFt = 30,
                        sizeCategory = char.size,
                        sizeFt = 5.0,
                        senses = "Bright Light 10 ft. / Dim +10 ft.",
                        attackName = "Reliable Concentration & Knowledge (Min Roll 10)",
                        attackBonus = 0,
                        damageDice = "",
                        damageBonus = 0,
                        damageType = "",
                        traits = arrayOf("Spends 1 Wild Shape Charge", "Min 10 on INT/WIS Checks & Concentration Saves", if (druidLvl >= 10) "Fly 20 ft. (Hover)" else "Unbreakable Concentration"),
                        specialAction = "Treat any d20 roll of 9 or lower as a 10 on INT/WIS checks and Constitution saves to maintain Concentration.",
                        notes = "2024 Circle of the Stars: Near-unbreakable Concentration$dragonFlyNote."
                    )
                )
            )
        }

        // 1c. Cleric Trickery Domain — Invoke Duplicity (Lv 3+)
        if (isTrickeryCleric) {
            forms.add(
                CompanionForm(
                    id = "cleric-duplicity",
                    name = "Invoke Duplicity (Illusory Duplicate)",
                    category = "Subclass Summon",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "30 ft. (Bonus Action Move, 120 ft. Max Range)",
                    speedFt = 30,
                    sizeCategory = char.size,
                    sizeFt = 5.0,
                    senses = "Cast Spells from Duplicate's Space",
                    attackName = "Distract (Grant Advantage within 5 ft.)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("Uses Channel Divinity", "1-Minute Duration (No Concentration in 2024!)", "Advantage on Attacks when Adjacent", "Remote Spellcasting Origin"),
                    specialAction = "Bonus Action: Move the illusion up to 30 ft. (within 120 ft.). You have Advantage on attack rolls against targets within 5 ft. of both you and the illusion, and you can cast spells as though in its space.",
                    notes = "2024 Trickery Domain: No longer requires Concentration! Teleport/swap places at Lv 6 (Trickster's Transposition)."
                )
            )
        }

        // 2. Ranger Beast Master Primal Companion (2024 PHB)
        if (isBeastMaster) {
            val rLvl = rangerCls?.level ?: 3
            val beastAc = 13 + max(0, wisMod)
            forms.add(
                CompanionForm(
                    id = "bm-beast-land",
                    name = "Primal Companion: Beast of the Land",
                    category = "Primal Companion",
                    maxHp = 5 + (5 * rLvl),
                    armorClass = beastAc,
                    speed = "40 ft., Climb 40 ft.",
                    speedFt = 40,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Darkvision 60 ft.",
                    darkvisionFt = 60,
                    str = 14, dex = 14, con = 15, int = 8, wis = 14, cha = 11,
                    primalBondBonus = pb,
                    attackName = "Beast's Strike (Charge +1d6 & Prone)",
                    attackBonus = rangerSpellAtk,
                    damageDice = "1d8",
                    damageBonus = 2 + max(1, wisMod),
                    damageType = "slashing",
                    traits = arrayOf("Primal Bond (+$pb to all Checks & Saves)", "Charge (+1d6 & Prone after 20 ft. move)"),
                    specialAction = "Command with your Bonus Action (or sacrifice one Attack).",
                    notes = "Primal Bond: Add +$pb (PB) to all ability checks and saving throws the Beast makes."
                )
            )
            forms.add(
                CompanionForm(
                    id = "bm-beast-sea",
                    name = "Primal Companion: Beast of the Sea",
                    category = "Primal Companion",
                    maxHp = 5 + (5 * rLvl),
                    armorClass = beastAc,
                    speed = "5 ft., Swim 60 ft.",
                    speedFt = 60,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Darkvision 60 ft.",
                    darkvisionFt = 60,
                    str = 14, dex = 14, con = 15, int = 8, wis = 14, cha = 11,
                    primalBondBonus = pb,
                    attackName = "Binding Strike (Auto-Grapple)",
                    attackBonus = rangerSpellAtk,
                    damageDice = "1d6",
                    damageBonus = 2 + max(1, wisMod),
                    damageType = "piercing",
                    traits = arrayOf("Amphibious", "Primal Bond (+$pb to all Checks & Saves)", "Auto-Grapple on Hit"),
                    specialAction = "Hit automatically Grapples target (escape DC = Spell Save DC).",
                    notes = "Amphibious; hit automatically Grapples target. Primal Bond: +$pb to checks & saves."
                )
            )
            forms.add(
                CompanionForm(
                    id = "bm-beast-sky",
                    name = "Primal Companion: Beast of the Sky",
                    category = "Primal Companion",
                    maxHp = 4 + (4 * rLvl),
                    armorClass = beastAc,
                    speed = "10 ft., Fly 60 ft.",
                    speedFt = 60,
                    sizeCategory = "Small",
                    sizeFt = 5.0,
                    senses = "Darkvision 60 ft.",
                    darkvisionFt = 60,
                    str = 6, dex = 16, con = 13, int = 8, wis = 14, cha = 11,
                    primalBondBonus = pb,
                    attackName = "Beast's Strike (Flyby)",
                    attackBonus = rangerSpellAtk,
                    damageDice = "1d4",
                    damageBonus = 3 + max(1, wisMod),
                    damageType = "slashing",
                    traits = arrayOf("Flyby", "Fly 60 ft.", "Primal Bond (+$pb to all Checks & Saves)"),
                    specialAction = "Flyby: Doesn't provoke Opportunity Attacks when flying out of reach.",
                    notes = "Flyby + 60 ft. Fly speed. Primal Bond: +$pb to checks & saves."
                )
            )
        }

        // 3. Paladin Find Steed — 2024 PHB Otherworldly Steed (Celestial / Fey / Fiend + Slot Scaling)
        if (paladinLvl >= 5 || knownSpellIds.contains("find-steed")) {
            val steedVariant = when (selectedVariant) {
                "celestial", "fey", "fiend" -> selectedVariant
                else -> "fey"
            }
            val slotLvl = selectedUpcast.coerceIn(2, 9)
            val steedAc = 10 + slotLvl
            val steedHp = 5 + (10 * slotLvl)
            val canSteedFly = slotLvl >= 4
            val steedSpeedStr = if (canSteedFly) "60 ft., Fly 60 ft." else "60 ft."
            val (variantLabel, dmgType, variantAction) = when (steedVariant) {
                "celestial" -> Triple(
                    "Celestial",
                    "radiant",
                    "Healing Touch (1/LR): Bonus Action restore 2d8 + $slotLvl HP to a creature within 5 ft."
                )
                "fiend" -> Triple(
                    "Fiend",
                    "necrotic",
                    "Fell Glare (1/LR): Bonus Action target within 60 ft. makes WIS Save or is Frightened."
                )
                else -> Triple(
                    "Fey",
                    "psychic",
                    "Fey Step (1/LR): Bonus Action teleport steed (and rider) up to 60 ft."
                )
            }
            forms.add(
                CompanionForm(
                    id = "steed-otherworldly",
                    name = "Otherworldly Steed ($variantLabel • Lv $slotLvl)",
                    category = "Find Steed",
                    maxHp = steedHp,
                    armorClass = steedAc,
                    speed = steedSpeedStr,
                    speedFt = 60,
                    sizeCategory = "Large",
                    sizeFt = 10.0,
                    senses = "Normal",
                    str = 18, dex = 12, con = 14, int = 6, wis = 12, cha = 8,
                    attackName = "Otherworldly Slam",
                    attackBonus = paladinSpellAtk,
                    damageDice = "1d8",
                    damageBonus = slotLvl,
                    damageType = dmgType,
                    traits = arrayOf(
                        "Large $variantLabel Mount",
                        "Life Bond (Shares Healing Spells)",
                        if (canSteedFly) "Fly 60 ft. (Lv 4+ Slot)" else "60 ft. Speed (Fly at Lv 4+ Slot)"
                    ),
                    specialAction = variantAction,
                    variant = steedVariant,
                    upcastLevel = slotLvl,
                    notes = "2024 Find Steed (Slot Lv $slotLvl): AC 10+$slotLvl, HP 5+10×$slotLvl. $variantAction"
                )
            )
        }

        // 4. Find Familiar (Standard CR 0 Familiars)
        if (wizardLvl >= 1 || hasChainPact || activeSpellIds.contains("find-familiar")) {
            val standardFamiliars = listOf(
                CompanionForm(
                    id = "fam-owl", name = "Familiar: Owl", category = "Familiar",
                    maxHp = 1, armorClass = 11, speed = "5 ft., Fly 60 ft.", speedFt = 60,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 120 ft.", darkvisionFt = 120,
                    str = 3, dex = 13, con = 8, int = 2, wis = 12, cha = 7,
                    attackName = "Talons / Help Action", attackBonus = 3, damageDice = "1d4", damageBonus = 0, damageType = "slashing",
                    traits = arrayOf("Flyby", "Keen Sight & Hearing", "Darkvision 120 ft."),
                    specialAction = "Help Action: Swoops in to grant Advantage on an ally's next attack without provoking OA.",
                    notes = "2024 Find Familiar: Cannot take Attack action (unless Pact of the Chain); excels at Flyby Help & scouting."
                ),
                CompanionForm(
                    id = "fam-cat", name = "Familiar: Cat", category = "Familiar",
                    maxHp = 2, armorClass = 12, speed = "40 ft., Climb 40 ft.", speedFt = 40,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                    str = 3, dex = 15, con = 10, int = 3, wis = 12, cha = 7,
                    attackName = "Scratch / Help Action", attackBonus = 0, damageDice = "1d4", damageBonus = 0, damageType = "slashing",
                    traits = arrayOf("Jumper", "Climb 40 ft.", "Darkvision 60 ft."),
                    specialAction = "Help Action & urban stealth scouting.",
                    notes = "Inconspicuous urban familiar with Climb 40 ft. and Darkvision 60 ft."
                ),
                CompanionForm(
                    id = "fam-raven", name = "Familiar: Raven", category = "Familiar",
                    maxHp = 2, armorClass = 12, speed = "10 ft., Fly 50 ft.", speedFt = 50,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Normal",
                    str = 2, dex = 14, con = 8, int = 2, wis = 12, cha = 6,
                    attackName = "Beak / Mimicry", attackBonus = 4, damageDice = "1d4", damageBonus = 0, damageType = "piercing",
                    traits = arrayOf("Mimicry", "Fly 50 ft."),
                    specialAction = "Mimicry: Imitates voices and sounds for distractions (Insight DC 10).",
                    notes = "Aerial messenger and scout with sound Mimicry."
                ),
                CompanionForm(
                    id = "fam-hawk", name = "Familiar: Hawk", category = "Familiar",
                    maxHp = 1, armorClass = 13, speed = "10 ft., Fly 60 ft.", speedFt = 60,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Normal",
                    str = 5, dex = 16, con = 8, int = 2, wis = 14, cha = 6,
                    attackName = "Talons / Help Action", attackBonus = 5, damageDice = "1d4", damageBonus = 0, damageType = "slashing",
                    traits = arrayOf("Keen Sight", "Fly 60 ft."),
                    specialAction = "Aerial reconnaissance with Advantage on sight Perception.",
                    notes = "Long-range daytime aerial scout."
                ),
                CompanionForm(
                    id = "fam-bat", name = "Familiar: Bat", category = "Familiar",
                    maxHp = 1, armorClass = 12, speed = "5 ft., Fly 30 ft.", speedFt = 30,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Blindsight 60 ft.", darkvisionFt = 60,
                    str = 2, dex = 15, con = 8, int = 2, wis = 12, cha = 4,
                    attackName = "Bite / Help Action", attackBonus = 0, damageDice = "1d4", damageBonus = 0, damageType = "piercing",
                    traits = arrayOf("Blindsight 60 ft.", "Fly 30 ft."),
                    specialAction = "Detects invisible creatures & darkness traps via Blindsight 60 ft.",
                    notes = "Blindsight 60 ft. lets you perceive invisible foes through your familiar's senses."
                ),
                CompanionForm(
                    id = "fam-spider", name = "Familiar: Spider", category = "Familiar",
                    maxHp = 1, armorClass = 12, speed = "20 ft., Climb 20 ft.", speedFt = 20,
                    sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 30 ft.", darkvisionFt = 30,
                    str = 2, dex = 14, con = 8, int = 1, wis = 10, cha = 2,
                    attackName = "Bite / Help Action", attackBonus = 4, damageDice = "1d4", damageBonus = 0, damageType = "poison",
                    traits = arrayOf("Spider Climb", "Web Walker"),
                    specialAction = "Slips under doors and scouts ceilings undetected.",
                    notes = "Tiny infiltration scout with Spider Climb."
                ),
                CompanionForm(
                    id = "fam-octopus", name = "Familiar: Octopus", category = "Familiar",
                    maxHp = 3, armorClass = 12, speed = "5 ft., Swim 30 ft.", speedFt = 30,
                    sizeCategory = "Small", sizeFt = 5.0, senses = "Darkvision 30 ft.", darkvisionFt = 30,
                    str = 4, dex = 15, con = 11, int = 3, wis = 10, cha = 4,
                    attackName = "Tentacles / Ink Cloud", attackBonus = 4, damageDice = "1d4", damageBonus = 0, damageType = "bludgeoning",
                    traits = arrayOf("Underwater Camouflage", "Water Breathing"),
                    specialAction = "Ink Cloud (Reaction): 5 ft. Heavily Obscured cloud underwater + Swim.",
                    notes = "Aquatic scout with underwater camouflage and Ink Cloud."
                )
            )
            forms.addAll(standardFamiliars)
        }

        // 5. 2024 Pact of the Chain — Complete 8 Official Special Forms
        if (hasChainPact) {
            forms.addAll(
                listOf(
                    CompanionForm(
                        id = "fam-imp", name = "Pact of the Chain: Imp", category = "Pact of the Chain",
                        maxHp = 21, armorClass = 13, speed = "20 ft., Fly 40 ft.", speedFt = 40,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 120 ft. (Devil's Sight)", darkvisionFt = 120,
                        str = 6, dex = 17, con = 13, int = 11, wis = 12, cha = 14,
                        attackName = "Sting (+2d6 Poison)", attackBonus = 5, damageDice = "1d6", damageBonus = 3, damageType = "piercing",
                        secondaryAttackName = "Sting Poison Rider", secondaryAttackBonus = 5, secondaryDamageDice = "2d6", secondaryDamageBonus = 0, secondaryDamageType = "poison",
                        traits = arrayOf("Devil's Sight 120 ft.", "Magic Resistance", "Invisibility (At Will)", "Shape-Shift", "Fire/Poison Immunity"),
                        specialAction = "Invisibility at will; Warlock can forgo 1 attack to let Imp attack via Reaction.",
                        notes = "2024 Pact of the Chain: Invisibility, Devil's Sight 120 ft., Magic Resistance, Sting 1d6+3 + 2d6 Poison."
                    ),
                    CompanionForm(
                        id = "fam-sphinx-of-wonder", name = "Pact of the Chain: Sphinx of Wonder", category = "Pact of the Chain",
                        maxHp = 24, armorClass = 13, speed = "20 ft., Fly 40 ft.", speedFt = 40,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                        str = 6, dex = 17, con = 13, int = 15, wis = 12, cha = 11,
                        attackName = "Rend (+2d6 Radiant)", attackBonus = 5, damageDice = "1d4", damageBonus = 3, damageType = "slashing",
                        secondaryAttackName = "Radiant Bonus", secondaryAttackBonus = 5, secondaryDamageDice = "2d6", secondaryDamageBonus = 0, secondaryDamageType = "radiant",
                        traits = arrayOf("Magic Resistance", "Burst of Ingenuity (2/Day)", "Necrotic/Psychic/Radiant Resistance"),
                        specialAction = "Burst of Ingenuity (Reaction, 2/Day): Add +2 to an ability check or saving throw within 30 ft.",
                        notes = "2024 PHB Celestial Familiar: Grants +2 Burst of Ingenuity (2/day) & deals Radiant Rend."
                    ),
                    CompanionForm(
                        id = "fam-pseudodragon", name = "Pact of the Chain: Pseudodragon", category = "Pact of the Chain",
                        maxHp = 10, armorClass = 14, speed = "15 ft., Fly 60 ft.", speedFt = 60,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Blindsight 10 ft., Darkvision 60 ft.", darkvisionFt = 60,
                        str = 6, dex = 15, con = 13, int = 10, wis = 12, cha = 10,
                        attackName = "Bite", attackBonus = 4, damageDice = "1d4", damageBonus = 2, damageType = "piercing",
                        secondaryAttackName = "Sting (CON Save → Poisoned / Unconscious)", secondaryAttackBonus = 4, secondaryDamageDice = "1d4", secondaryDamageBonus = 2, secondaryDamageType = "poison",
                        traits = arrayOf("Magic Resistance", "Blindsight 10 ft.", "Fly 60 ft.", "Limited Telepathy 100 ft."),
                        specialAction = "Sting: Target makes CON save (your Spell Save DC) or is Poisoned (Unconscious if failed by 5+).",
                        notes = "2024 Pact of the Chain: Sting uses your Warlock Spell Save DC to Poison or knock foes Unconscious."
                    ),
                    CompanionForm(
                        id = "fam-quasit", name = "Pact of the Chain: Quasit", category = "Pact of the Chain",
                        maxHp = 25, armorClass = 13, speed = "40 ft.", speedFt = 40,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 120 ft.", darkvisionFt = 120,
                        str = 5, dex = 17, con = 10, int = 7, wis = 10, cha = 10,
                        attackName = "Rend (Auto-Poisoned)", attackBonus = 5, damageDice = "1d4", damageBonus = 3, damageType = "slashing",
                        traits = arrayOf("Magic Resistance", "Invisibility (At Will)", "Shape-Shift", "Scare (1/Day)"),
                        specialAction = "Scare (1/Day): WIS Save (your Spell Save DC) or Frightened for 1 minute.",
                        notes = "2024 Pact of the Chain: Rend inflicts Poisoned; Scare & Invisibility."
                    ),
                    CompanionForm(
                        id = "fam-sprite", name = "Pact of the Chain: Sprite", category = "Pact of the Chain",
                        maxHp = 10, armorClass = 15, speed = "10 ft., Fly 40 ft.", speedFt = 40,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Normal",
                        str = 3, dex = 18, con = 10, int = 14, wis = 13, cha = 11,
                        attackName = "Enchanting Bow (40/160 ft., Charmed)", attackBonus = 6, damageDice = "1d4", damageBonus = 0, damageType = "piercing",
                        secondaryAttackName = "Needle Sword", secondaryAttackBonus = 6, secondaryDamageDice = "1d4", secondaryDamageBonus = 4, secondaryDamageType = "piercing",
                        traits = arrayOf("Invisibility (At Will)", "Heart Sight", "Fly 40 ft."),
                        specialAction = "Heart Sight: Touch a creature to sense its emotional state and alignment (CHA Save).",
                        notes = "2024 Pact of the Chain: Ranged Charmed bow, Heart Sight, and at-will Invisibility."
                    ),
                    CompanionForm(
                        id = "fam-skeleton", name = "Pact of the Chain: Skeleton", category = "Pact of the Chain",
                        maxHp = 13, armorClass = 14, speed = "30 ft.", speedFt = 30,
                        sizeCategory = "Medium", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                        str = 10, dex = 16, con = 15, int = 6, wis = 8, cha = 5,
                        attackName = "Shortsword", attackBonus = 5, damageDice = "1d6", damageBonus = 3, damageType = "piercing",
                        secondaryAttackName = "Shortbow (80/320 ft.)", secondaryAttackBonus = 5, secondaryDamageDice = "1d6", secondaryDamageBonus = 3, secondaryDamageType = "piercing",
                        traits = arrayOf("Undead", "Poison Immunity", "Bludgeoning Vulnerability", "Darkvision 60 ft."),
                        specialAction = "Medium humanoid undead capable of wielding weapons and triggering flanking.",
                        notes = "2024 Pact of the Chain: Medium undead skirmisher with melee Shortsword and ranged Shortbow."
                    ),
                    CompanionForm(
                        id = "fam-slaad-tadpole", name = "Pact of the Chain: Slaad Tadpole", category = "Pact of the Chain",
                        maxHp = 7, armorClass = 12, speed = "30 ft., Burrow 10 ft.", speedFt = 30,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                        str = 7, dex = 15, con = 10, int = 3, wis = 5, cha = 3,
                        attackName = "Bite", attackBonus = 4, damageDice = "1d6", damageBonus = 2, damageType = "piercing",
                        traits = arrayOf("Magic Resistance", "Burrow 10 ft.", "Elemental Resistances"),
                        specialAction = "Burrow 10 ft. with Acid/Cold/Fire/Lightning/Thunder resistance.",
                        notes = "2024 Pact of the Chain: Aberration familiar with Magic Resistance and Burrow speed."
                    ),
                    CompanionForm(
                        id = "fam-venomous-snake", name = "Pact of the Chain: Venomous Snake", category = "Pact of the Chain",
                        maxHp = 5, armorClass = 12, speed = "30 ft., Swim 30 ft.", speedFt = 30,
                        sizeCategory = "Tiny", sizeFt = 2.5, senses = "Blindsight 10 ft.", darkvisionFt = 10,
                        str = 2, dex = 15, con = 11, int = 1, wis = 10, cha = 3,
                        attackName = "Bite (+1d6 Poison)", attackBonus = 4, damageDice = "1d4", damageBonus = 2, damageType = "piercing",
                        secondaryAttackName = "Venom Rider", secondaryAttackBonus = 4, secondaryDamageDice = "1d6", secondaryDamageBonus = 0, secondaryDamageType = "poison",
                        traits = arrayOf("Blindsight 10 ft.", "Swim 30 ft."),
                        specialAction = "Fast venomous ambush familiar.",
                        notes = "2024 Pact of the Chain: Tiny venomous beast with Blindsight 10 ft."
                    )
                )
            )
        }

        // 6. Conjured Utility — Mage Hand (with 2024 Arcane Trickster Legerdemain & Telekinetic Feat upgrades)
        val knowsMageHand = knownSpellIds.contains("mage-hand") || isArcaneTrickster || hasTelekinetic
        if (knowsMageHand) {
            val alreadyKnewBeforeTelekinetic = isArcaneTrickster ||
                knownSpells.any { it.spell.id.equals("mage-hand", ignoreCase = true) && it.source != "feat_fixed" }
            val rangeFt = if (hasTelekinetic && alreadyKnewBeforeTelekinetic) 60 else 30
            val isInvisible = isArcaneTrickster || hasTelekinetic
            val traitsList = mutableListOf(
                "Spectral Hand (Max 10 lb.)",
                "Tether Range: $rangeFt ft.",
                "Cannot Attack or Activate Magic Items"
            )
            if (isInvisible) traitsList.add("Invisible")
            if (hasTelekinetic) traitsList.add("No V/S Components (Telekinetic)")
            if (isArcaneTrickster) {
                traitsList.add("Bonus Action Control (Legerdemain)")
                traitsList.add("Sleight of Hand & Thieves' Tools at Range")
            }
            val controlSummary = buildString {
                if (isArcaneTrickster) {
                    append("Mage Hand Legerdemain: Control as a Bonus Action; stow/retrieve objects or use Thieves' Tools (Sleight of Hand) up to $rangeFt ft. away.")
                } else {
                    append("Magic Action: Move up to 30 ft. and manipulate an object, open an unlocked door/container, or pour a vial within $rangeFt ft.")
                }
                if (hasTelekinetic) {
                    append(" Telekinetic: Invisible, cast without V/S components.")
                }
            }
            val titleSuffix = when {
                isArcaneTrickster && hasTelekinetic -> " (Legerdemain • Invisible • ${rangeFt}ft)"
                isArcaneTrickster -> " (Legerdemain • Invisible)"
                hasTelekinetic -> " (Telekinetic • Invisible • ${rangeFt}ft)"
                else -> " (30 ft.)"
            }
            forms.add(
                CompanionForm(
                    id = "conjured-mage-hand",
                    name = "Mage Hand$titleSuffix",
                    category = "Spectral Utility",
                    maxHp = 0, // Invulnerable spectral effect, not a creature
                    armorClass = 0,
                    speed = "Fly 30 ft. (Tether $rangeFt ft.)",
                    speedFt = 30,
                    sizeCategory = "Tiny",
                    sizeFt = 2.5,
                    senses = "Uses Your Senses",
                    str = 2, dex = 10, con = 10, int = 10, wis = 10, cha = 10,
                    attackName = if (isArcaneTrickster) "Legerdemain (Sleight of Hand / Thieves' Tools)" else "Manipulate Object (Up to 10 lb.)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = traitsList.toTypedArray(),
                    specialAction = controlSummary,
                    notes = "1-minute duration (no Concentration). Vanishes if more than $rangeFt ft. away from you or if you cast Mage Hand again."
                )
            )
        }

        // 6b. Iconic Movable Spectral, Utility & Undead Spells
        if ("spiritual-weapon" in preparedSpellIds) {
            val slotLvl = selectedUpcast.coerceIn(2, 9)
            val diceCount = 1 + (slotLvl - 2) // 2024 PHB: +1d8 per slot level above 2nd!
            forms.add(
                CompanionForm(
                    id = "conjured-spiritual-weapon",
                    name = "Spiritual Weapon (Lv $slotLvl)",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "Fly 20 ft. (Bonus Action)",
                    speedFt = 20,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Uses Your Senses",
                    attackName = "Spectral Strike (Bonus Action)",
                    attackBonus = spellAtk,
                    damageDice = "${diceCount}d8",
                    damageBonus = spellMod,
                    damageType = "force",
                    traits = arrayOf("Concentration (2024 PHB)", "Bonus Action Move 20 ft. + Attack", "Upcast +1d8/Slot"),
                    specialAction = "Bonus Action: Move weapon up to 20 ft. and make a melee spell attack (+$spellAtk, ${diceCount}d8 + $spellMod Force).",
                    upcastLevel = slotLvl,
                    notes = "2024 PHB: Invulnerable floating force weapon; deals ${diceCount}d8 + $spellMod Force at slot level $slotLvl."
                )
            )
        }

        if ("flaming-sphere" in preparedSpellIds) {
            val slotLvl = selectedUpcast.coerceIn(2, 9)
            val diceCount = 2 + (slotLvl - 2)
            forms.add(
                CompanionForm(
                    id = "conjured-flaming-sphere",
                    name = "Flaming Sphere (Lv $slotLvl)",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "30 ft. (Bonus Action Ram)",
                    speedFt = 30,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Bright Light 20 ft. / Dim +20 ft.",
                    attackName = "Fiery Ram (DEX Save, ${diceCount}d6 Fire)",
                    attackBonus = spellAtk,
                    damageDice = "${diceCount}d6",
                    damageBonus = 0,
                    damageType = "fire",
                    traits = arrayOf("Concentration", "5 ft. Diameter Sphere", "Bonus Action Move 30 ft.", "End-of-Turn Burn within 5 ft."),
                    specialAction = "Bonus Action: Move up to 30 ft. and ram a creature (DEX Save vs Spell Save DC for ${diceCount}d6 Fire, half on success).",
                    upcastLevel = slotLvl,
                    notes = "Creatures ending their turn within 5 ft. of the sphere also make the DEX save."
                )
            )
        }

        if ("bigbys-hand" in preparedSpellIds) {
            val slotLvl = selectedUpcast.coerceIn(5, 9)
            val fistDice = 4 + (2 * (slotLvl - 5))
            val crushDice = 2 + (2 * (slotLvl - 5))
            forms.add(
                CompanionForm(
                    id = "conjured-bigbys-hand",
                    name = "Bigby's Hand (Lv $slotLvl)",
                    category = "Spectral Utility",
                    maxHp = max(1, char.hpMax), // 2024 PHB: HP equals your Hit Point Maximum!
                    armorClass = 20,
                    speed = "Fly 60 ft. (Bonus Action)",
                    speedFt = 60,
                    sizeCategory = "Large",
                    sizeFt = 10.0,
                    senses = "Uses Your Senses",
                    str = 26, dex = 10, con = 10, int = 10, wis = 10, cha = 10,
                    attackName = "Clenched Fist (Force)",
                    attackBonus = spellAtk,
                    damageDice = "${fistDice}d8",
                    damageBonus = 0,
                    damageType = "force",
                    secondaryAttackName = "Grasping Hand (Crush Grappled Target)",
                    secondaryAttackBonus = spellAtk,
                    secondaryDamageDice = "${crushDice}d6",
                    secondaryDamageBonus = spellMod,
                    secondaryDamageType = "bludgeoning",
                    traits = arrayOf("Large (10×10 ft.)", "AC 20 • HP = Your Max HP", "STR 26 (+8)", "Concentration", "4 Modes (Clenched/Forceful/Grasping/Interposing)"),
                    specialAction = "Bonus Action: Move 60 ft. and use Clenched Fist (${fistDice}d8 Force), Forceful Hand (shove), Grasping Hand (grapple & ${crushDice}d6+$spellMod), or Interposing Hand (Half Cover).",
                    upcastLevel = slotLvl,
                    notes = "2024 PHB: Large object with AC 20, your Max HP (${char.hpMax}), and STR 26 (+8)."
                )
            )
        }

        if ("unseen-servant" in activeSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-unseen-servant",
                    name = "Unseen Servant",
                    category = "Spectral Utility",
                    maxHp = 1,
                    armorClass = 10,
                    speed = "15 ft. (Bonus Action, 60 ft. Tether)",
                    speedFt = 15,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Uses Your Commands",
                    str = 2, dex = 10, con = 10, int = 1, wis = 10, cha = 1,
                    attackName = "Simple Task (Fetch, Pour, Open Door, Set Trap)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("Invisible", "1-Hour Ritual (No Concentration)", "Cannot Attack", "60 ft. Tether"),
                    specialAction = "Bonus Action: Command servant to move 15 ft. and interact with an object (up to 30 lb. drag/lift).",
                    notes = "Invisible mindless shapeless force; vanishes if it drops to 0 HP or moves >60 ft. away."
                )
            )
        }

        if ("tensers-floating-disk" in activeSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-floating-disk",
                    name = "Tenser's Floating Disk",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "Follows Within 20 ft. (Hover 3 ft.)",
                    speedFt = 30,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "None",
                    attackName = "Carry Cargo (Up to 500 lb.)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("1-Hour Ritual (No Concentration)", "500 lb. Capacity", "Auto-Follows 20 ft. Behind"),
                    specialAction = "Holds up to 500 lb. of loot, gear, or an incapacitated ally; hovers 3 ft. off the ground.",
                    notes = "Automatically follows you if you move more than 20 ft. away (vanishes if >100 ft. away)."
                )
            )
        }

        if ("phantom-steed" in activeSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-phantom-steed",
                    name = "Phantom Steed",
                    category = "Spectral Utility",
                    maxHp = 13,
                    armorClass = 10,
                    speed = "100 ft. (10 mph / 13 mph Fast)",
                    speedFt = 100,
                    sizeCategory = "Large",
                    sizeFt = 10.0,
                    senses = "Normal",
                    str = 16, dex = 10, con = 12, int = 2, wis = 11, cha = 7,
                    attackName = "Dash Mount (200 ft. per Turn!)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("Large Mount (10×10 ft.)", "1-Hour Ritual (No Concentration)", "100 ft. Speed", "1-Min Fade on Damage"),
                    specialAction = "Cannot attack, but can Dash/Disengage with 100 ft. base speed; fades over 1 minute if damaged.",
                    notes = "2024 Ritual Mount: Fastest non-flying mount in the game (100 ft. speed)."
                )
            )
        }

        if ("arcane-eye" in preparedSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-arcane-eye",
                    name = "Arcane Eye",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "Fly 30 ft. (1 Action)",
                    speedFt = 30,
                    sizeCategory = "Tiny",
                    sizeFt = 2.5,
                    senses = "Darkvision 30 ft. (All Directions)",
                    darkvisionFt = 30,
                    attackName = "Remote Dungeon Scouting (No Max Distance)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("Invisible", "Concentration (1 Hour)", "Squeezes Through 1-Inch Gaps", "Unlimited Range"),
                    specialAction = "Action: Move the invisible eye up to 30 ft. in any direction; see through its Darkvision 30 ft.",
                    notes = "Blocked by solid barriers, but slips through 1-inch keyholes and cracks."
                )
            )
        }

        if ("guardian-of-faith" in preparedSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-guardian-of-faith",
                    name = "Guardian of Faith",
                    category = "Spectral Utility",
                    maxHp = 60, // Tracks its 60-damage radiant pool!
                    armorClass = 0,
                    speed = "0 ft. (Stationary Sentry)",
                    speedFt = 0,
                    sizeCategory = "Large",
                    sizeFt = 10.0,
                    senses = "10 ft. Trigger Aura",
                    attackName = "Radiant Ward (DEX Save → 20 Radiant, Half on Save)",
                    attackBonus = 0,
                    damageDice = "",
                    damageBonus = 0,
                    damageType = "",
                    traits = arrayOf("Large (10×10 ft.)", "8-Hour Duration (No Concentration)", "60 Damage Pool Tracked as HP"),
                    specialAction = "Hostile creatures moving within 10 ft. for the first time on a turn take 20 Radiant (DEX Save half); deduct damage dealt from the 60 pool.",
                    notes = "Vanishes once it has dealt 60 total Radiant damage."
                )
            )
        }

        if ("mordenkainens-faithful-hound" in preparedSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-faithful-hound",
                    name = "Mordenkainen's Faithful Hound",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "30 ft. (2024 Action to Move)",
                    speedFt = 30,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Truesight 30 ft.",
                    darkvisionFt = 30,
                    attackName = "Phantom Bite (DEX Save / Spell Attack)",
                    attackBonus = spellAtk,
                    damageDice = "4d8",
                    damageBonus = 0,
                    damageType = "force",
                    traits = arrayOf("Invisible", "Truesight 30 ft.", "8-Hour Duration (No Concentration)", "Alarm Bark"),
                    specialAction = "Barks loudly when a Small+ creature comes within 30 ft. (sees invisible/ethereal); bites hostile foes within 5 ft. for 4d8 Force.",
                    notes = "2024 PHB: Invulnerable invisible watchdog with Truesight 30 ft."
                )
            )
        }

        if ("mordenkainens-sword" in preparedSpellIds) {
            forms.add(
                CompanionForm(
                    id = "conjured-mordenkainens-sword",
                    name = "Mordenkainen's Sword",
                    category = "Spectral Utility",
                    maxHp = 0,
                    armorClass = 0,
                    speed = "Fly 30 ft. (Bonus Action)",
                    speedFt = 30,
                    sizeCategory = "Medium",
                    sizeFt = 5.0,
                    senses = "Uses Your Senses",
                    attackName = "Force Slash (Bonus Action)",
                    attackBonus = spellAtk,
                    damageDice = "4d12",
                    damageBonus = spellMod,
                    damageType = "force",
                    traits = arrayOf("Concentration (1 Minute)", "Bonus Action Fly 30 ft. + Attack", "2024 PHB Buffed 4d12 + Mod"),
                    specialAction = "Bonus Action: Move sword up to 30 ft. and make a melee spell attack (+$spellAtk, 4d12 + $spellMod Force).",
                    notes = "2024 PHB: High-tier invulnerable floating force blade."
                )
            )
        }

        if ("animate-dead" in preparedSpellIds) {
            forms.addAll(
                listOf(
                    CompanionForm(
                        id = "undead-skeleton",
                        name = "Animate Dead: Skeleton",
                        category = "Animated Undead",
                        maxHp = 13,
                        armorClass = 14,
                        speed = "30 ft.",
                        speedFt = 30,
                        sizeCategory = "Medium",
                        sizeFt = 5.0,
                        senses = "Darkvision 60 ft.",
                        darkvisionFt = 60,
                        str = 10, dex = 16, con = 15, int = 6, wis = 8, cha = 5,
                        attackName = "Shortsword",
                        attackBonus = 5,
                        damageDice = "1d6",
                        damageBonus = 3,
                        damageType = "piercing",
                        secondaryAttackName = "Shortbow (80/320 ft.)",
                        secondaryAttackBonus = 5,
                        secondaryDamageDice = "1d6",
                        secondaryDamageBonus = 3,
                        secondaryDamageType = "piercing",
                        traits = arrayOf("24-Hour Control (No Concentration)", "Bonus Action Command", "Poison Immunity", "Bludgeoning Vulnerability"),
                        specialAction = "Bonus Action: Command all skeletons/zombies within 60 ft.",
                        notes = "Recast Animate Dead before 24 hours to reassert control over up to 4 undead."
                    ),
                    CompanionForm(
                        id = "undead-zombie",
                        name = "Animate Dead: Zombie",
                        category = "Animated Undead",
                        maxHp = 15,
                        armorClass = 8,
                        speed = "20 ft.",
                        speedFt = 20,
                        sizeCategory = "Medium",
                        sizeFt = 5.0,
                        senses = "Darkvision 60 ft.",
                        darkvisionFt = 60,
                        str = 13, dex = 6, con = 16, int = 3, wis = 6, cha = 5,
                        attackName = "Slam",
                        attackBonus = 3,
                        damageDice = "1d8",
                        damageBonus = 1,
                        damageType = "bludgeoning",
                        traits = arrayOf("Undead Fortitude (CON Save DC 5+dmg → Drop to 1 HP)", "24-Hour Control (No Conc)", "Poison Immunity"),
                        specialAction = "Undead Fortitude: If non-radiant/non-crit damage drops Zombie to 0 HP, CON save DC (5 + dmg) to stay at 1 HP.",
                        notes = "Durable frontline undead minion controlled via Bonus Action."
                    )
                )
            )
        }

        // 7. Prepared 2024 Summon Spells (Official 2024 PHB Statblocks & Slot Scaling)
        knownSpells.filter { it.spell.id.startsWith("summon-") && (it.prepared || it.alwaysPrepared) }.forEach { ks ->
            val sp = ks.spell
            val castLvl = max(sp.level, selectedUpcast).coerceIn(sp.level, 9)
            val attacksPerTurn = max(1, castLvl / 2)
            forms.add(build2024SummonSpiritForm(sp, castLvl, attacksPerTurn, spellAtk))
        }

        // Attach user's custom name onto the currently active companion (if not Wild Shape or Starry Form)
        return forms.map { form ->
            if (form.id == activeId && !form.isWildShape && !form.id.startsWith("starry-") && customName != null) {
                form.copy(customName = customName)
            } else form
        }.toTypedArray()
    }

    private fun build2024SummonSpiritForm(
        sp: Spell,
        castLvl: Int,
        attacksPerTurn: Int,
        spellAtk: Int
    ): CompanionForm {
        val id = sp.id.lowercase()
        val firstDmg = sp.mechanics?.damage?.firstOrNull()
        return when (id) {
            "summon-beast" -> CompanionForm(
                id = "spirit-$id", name = "Bestial Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 30 + 5 * (castLvl - 2), armorClass = 11 + castLvl,
                speed = "30 ft. (Air: Fly 60 ft. / Land: Climb 30 ft. / Water: Swim 30 ft.)", speedFt = 30,
                sizeCategory = "Small", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 18, dex = 11, con = 16, int = 4, wis = 14, cha = 5,
                attackName = "Rend ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d8", damageBonus = 4 + castLvl, damageType = "piercing",
                traits = arrayOf("Concentration (1 Hour)", "Pack Tactics (Land/Water)", "Flyby (Air, 20 HP base)", "Multiattack ($attacksPerTurn/turn)"),
                specialAction = "Choose Air (Fly 60 ft., Flyby), Land (Climb 30 ft., Pack Tactics), or Water (Swim 30 ft., Pack Tactics).",
                upcastLevel = castLvl,
                notes = "2024 Summon Beast (Slot Lv $castLvl): AC 11+$castLvl, HP 30+5×(${castLvl - 2}) [20 base for Air]."
            )
            "summon-fey" -> CompanionForm(
                id = "spirit-$id", name = "Fey Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 30 + 10 * (castLvl - 3), armorClass = 12 + castLvl,
                speed = "40 ft.", speedFt = 40,
                sizeCategory = "Small", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 13, dex = 16, con = 14, int = 14, wis = 11, cha = 16,
                attackName = "Fey Blade ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "2d6", damageBonus = 3 + castLvl, damageType = "force",
                traits = arrayOf("Concentration (1 Hour)", "Bonus Action Fey Step (30 ft. Teleport)", "Multiattack ($attacksPerTurn/turn)"),
                specialAction = "Fey Step (Bonus Action): Teleport 30 ft. + Mood effect — Fuming (Advantage), Mirthful (WIS Save Charmed), or Tricksy (5 ft. Magical Darkness).",
                upcastLevel = castLvl,
                notes = "2024 Summon Fey (Slot Lv $castLvl): AC 12+$castLvl, HP 30+10×(${castLvl - 3}), Force damage."
            )
            "summon-undead" -> CompanionForm(
                id = "spirit-$id", name = "Undead Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 30 + 10 * (castLvl - 3), armorClass = 11 + castLvl,
                speed = "30 ft. (Ghostly: Fly 40 ft. Hover)", speedFt = 30,
                sizeCategory = "Medium", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 12, dex = 16, con = 15, int = 4, wis = 10, cha = 9,
                attackName = "Deathly Touch / Rotting Claw ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d8", damageBonus = 3 + castLvl, damageType = "necrotic",
                secondaryAttackName = "Skeletal Grave Bolt (150 ft. Ranged)", secondaryAttackBonus = spellAtk,
                secondaryDamageDice = "2d4", secondaryDamageBonus = 3 + castLvl, secondaryDamageType = "necrotic",
                traits = arrayOf("Concentration (1 Hour)", "Necrotic/Poison Immunity", "Ghostly (Frightened) / Putrid (Paralyzed) / Skeletal (150 ft. Bolt)"),
                specialAction = "Ghostly (Incorporeal + Frightened), Putrid (Poison aura + Paralyze on Poisoned target), or Skeletal (20 base HP, 150 ft. Grave Bolt).",
                upcastLevel = castLvl,
                notes = "2024 Summon Undead (Slot Lv $castLvl): AC 11+$castLvl, HP 30+10×(${castLvl - 3}) [20 base for Skeletal]."
            )
            "summon-aberration" -> CompanionForm(
                id = "spirit-$id", name = "Aberrant Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 40 + 10 * (castLvl - 4), armorClass = 11 + castLvl,
                speed = "30 ft. (Beholderkin: Fly 30 ft. Hover)", speedFt = 30,
                sizeCategory = "Medium", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 16, dex = 10, con = 15, int = 16, wis = 10, cha = 6,
                attackName = "Eye Ray (150 ft.) / Claws ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d8", damageBonus = 3 + castLvl, damageType = "psychic",
                traits = arrayOf("Concentration (1 Hour)", "Psychic Immunity", "Beholderkin (150 ft. Fly) / Slaad (Regen 5) / Star Spawn (2d6 Whispering Aura)"),
                specialAction = "Choose Beholderkin (150 ft. Psychic Eye Ray), Slaad (Regeneration 5 HP + anti-heal Claws), or Star Spawn (Psychic Slam + Whispering Aura).",
                upcastLevel = castLvl,
                notes = "2024 Summon Aberration (Slot Lv $castLvl): AC 11+$castLvl, HP 40+10×(${castLvl - 4})."
            )
            "summon-construct" -> CompanionForm(
                id = "spirit-$id", name = "Construct Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 40 + 15 * (castLvl - 4), armorClass = 13 + castLvl,
                speed = "30 ft.", speedFt = 30,
                sizeCategory = "Medium", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 18, dex = 10, con = 18, int = 14, wis = 11, cha = 5,
                attackName = "Slam ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d8", damageBonus = 4 + castLvl, damageType = "bludgeoning",
                traits = arrayOf("Concentration (1 Hour)", "Poison Immunity", "Clay (Berserk Reaction) / Metal (1d10 Heated Body) / Stone (Slowing Aura)"),
                specialAction = "Clay (Reaction Slam when hit), Metal (1d10 Fire to melee attackers), or Stone (WIS Save halves speed & blocks Reactions).",
                upcastLevel = castLvl,
                notes = "2024 Summon Construct (Slot Lv $castLvl): High AC 13+$castLvl, HP 40+15×(${castLvl - 4})."
            )
            "summon-elemental" -> CompanionForm(
                id = "spirit-$id", name = "Elemental Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 50 + 10 * (castLvl - 4), armorClass = 11 + castLvl,
                speed = "40 ft. (Air: Fly 40 / Earth: Burrow 40 / Water: Swim 40)", speedFt = 40,
                sizeCategory = "Medium", sizeFt = 5.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 18, dex = 15, con = 17, int = 4, wis = 10, cha = 16,
                attackName = "Slam ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d10", damageBonus = 4 + castLvl, damageType = "bludgeoning",
                traits = arrayOf("Concentration (1 Hour)", "Amorphous Form (Air/Fire/Water)", "Elemental Immunities", "Multiattack ($attacksPerTurn/turn)"),
                specialAction = "Air (Fly 40 ft. Hover), Earth (Burrow 40 ft.), Fire (Fire damage & Immunity), or Water (Swim 40 ft.).",
                upcastLevel = castLvl,
                notes = "2024 Summon Elemental (Slot Lv $castLvl): AC 11+$castLvl, HP 50+10×(${castLvl - 4})."
            )
            "summon-celestial" -> CompanionForm(
                id = "spirit-$id", name = "Celestial Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 40 + 10 * (castLvl - 5), armorClass = 11 + castLvl,
                speed = "30 ft., Fly 40 ft.", speedFt = 40,
                sizeCategory = "Large", sizeFt = 10.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 16, dex = 14, con = 16, int = 10, wis = 14, cha = 16,
                attackName = "Radiant Bow (150/600 ft.) / Radiant Mace ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "2d6", damageBonus = 2 + castLvl, damageType = "radiant",
                traits = arrayOf("Large (10×10 ft.)", "Fly 40 ft.", "Concentration (1 Hour)", "Avenger (Bow) / Defender (+2 AC & +1d10 Temp HP on Mace)"),
                specialAction = "Healing Touch (1/Day): Restore 2d8 + $castLvl HP to a creature within 5 ft.",
                upcastLevel = castLvl,
                notes = "2024 Summon Celestial (Slot Lv $castLvl): AC 11+$castLvl (+2 Defender), HP 40+10×(${castLvl - 5})."
            )
            "summon-dragon" -> CompanionForm(
                id = "spirit-$id", name = "Draconic Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 50 + 10 * (castLvl - 5), armorClass = 14 + castLvl,
                speed = "30 ft., Fly 60 ft., Swim 30 ft.", speedFt = 60,
                sizeCategory = "Large", sizeFt = 10.0, senses = "Blindsight 30 ft., Darkvision 60 ft.", darkvisionFt = 60,
                str = 19, dex = 14, con = 17, int = 10, wis = 14, cha = 14,
                attackName = "Rend ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "1d6", damageBonus = 4 + castLvl, damageType = "piercing",
                secondaryAttackName = "Breath Weapon (30 ft. Cone, DEX Save)", secondaryAttackBonus = spellAtk,
                secondaryDamageDice = "2d6", secondaryDamageBonus = 0, secondaryDamageType = "fire",
                traits = arrayOf("Large (10×10 ft.)", "Fly 60 ft. • Swim 30 ft.", "Blindsight 30 ft.", "Shared Resistances (Grants Caster 1 Elemental Resistance)", "Multiattack ($attacksPerTurn Rend + Breath)"),
                specialAction = "Multiattack makes $attacksPerTurn Rend attack(s) AND uses its 30 ft. Cone Breath Weapon (2d6 Acid/Cold/Fire/Lightning/Poison, DEX Save half).",
                upcastLevel = castLvl,
                notes = "2024 Summon Dragon (Slot Lv $castLvl): AC 14+$castLvl, HP 50+10×(${castLvl - 5}), Shared Resistance!"
            )
            "summon-fiend" -> CompanionForm(
                id = "spirit-$id", name = "Fiendish Spirit (Lv $castLvl)", category = "Summoned Spirit",
                maxHp = 50 + 15 * (castLvl - 6), armorClass = 12 + castLvl,
                speed = "40 ft. (Devil: Fly 60 ft. / Demon: Climb 40 ft.)", speedFt = 40,
                sizeCategory = "Large", sizeFt = 10.0, senses = "Darkvision 60 ft.", darkvisionFt = 60,
                str = 13, dex = 16, con = 15, int = 10, wis = 10, cha = 16,
                attackName = "Hurl Flame (150 ft.) / Bite / Claws ($attacksPerTurn×/turn)", attackBonus = spellAtk,
                damageDice = "2d6", damageBonus = 3 + castLvl, damageType = "fire",
                traits = arrayOf("Large (10×10 ft.)", "Magic Resistance", "Concentration (1 Hour)", "Demon (Death Throes) / Devil (Fly 60 & Devil's Sight) / Yugoloth (30 ft. Teleport)"),
                specialAction = "Demon (2d10+$castLvl Death Throes), Devil (Fly 60 ft. + 150 ft. Hurl Flame, 40 base HP), or Yugoloth (30 ft. teleport after each Claw).",
                upcastLevel = castLvl,
                notes = "2024 Summon Fiend (Slot Lv $castLvl): AC 12+$castLvl, HP 50+15×(${castLvl - 6}) [40 base for Devil], Magic Resistance."
            )
            else -> CompanionForm(
                id = "spirit-$id",
                name = "Summoned Spirit (${sp.name} • Lv $castLvl)",
                category = "Summoned Spirit",
                maxHp = 20 + (10 * castLvl),
                armorClass = 11 + castLvl,
                speed = "40 ft.",
                speedFt = 40,
                sizeCategory = "Medium",
                sizeFt = 5.0,
                senses = "Darkvision 60 ft.",
                darkvisionFt = 60,
                str = 16, dex = 14, con = 16, int = 10, wis = 12, cha = 12,
                attackName = "${sp.name} Strike ($attacksPerTurn×/turn)",
                attackBonus = spellAtk,
                damageDice = firstDmg?.dice ?: "1d8",
                damageBonus = (firstDmg?.flatBonus ?: 3) + castLvl,
                damageType = firstDmg?.type ?: "force",
                traits = arrayOf("Concentration", "Multiattack ($attacksPerTurn/turn)"),
                specialAction = "Acts immediately after your turn; makes $attacksPerTurn attack(s) per turn.",
                upcastLevel = castLvl,
                notes = "Requires Concentration; attacks $attacksPerTurn time(s) per turn on your initiative."
            )
        }
    }
}
