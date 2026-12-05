package org.dndcharacter.shared.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.dndcharacter.shared.mechanics.*
import org.dndcharacter.shared.model.*

internal object CompanionRules {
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
        val spellAtk = primarySpellStat?.attackBonus ?: (pb + 3)
        val wisMod = effModMap["wis"] ?: 2

        val druidCls = char.classes?.find { it.classId == "druid" }
        val druidLvl = druidCls?.level ?: 0
        val isMoonDruid = druidLvl >= 3 && (druidCls?.subclassId?.contains("moon", ignoreCase = true) == true)
        val rangerCls = char.classes?.find { it.classId == "ranger" }
        val isBeastMaster = (rangerCls?.level ?: 0) >= 3 && (rangerCls?.subclassId?.contains("beast", ignoreCase = true) == true)
        val paladinLvl = char.classes?.find { it.classId == "paladin" }?.level ?: 0
        val wizardLvl = char.classes?.find { it.classId == "wizard" }?.level ?: 0
        val hasChainPact = activeChosenFeatureIds.contains("inv-pact-of-the-chain")
        val knownSpellIds = knownSpells.map { it.spell.id }.toSet()

        if (druidLvl >= 2) {
            // 2024 PHB: Standard Druid Wild Shape = Druid Level Temp HP; Circle of the Moon = 3 * Druid Level Temp HP & AC max(base, 13 + WIS)
            val wsTempHp = if (isMoonDruid) 3 * druidLvl else druidLvl
            val moonAcFloor = if (isMoonDruid) 13 + wisMod else 0
            val wsLabel = if (isMoonDruid) "Circle of the Moon Wild Shape: +$wsTempHp Temp HP, AC max(base, 13+WIS)" else "2024 Wild Shape: +$wsTempHp Temp HP"
            forms.add(
                CompanionForm(
                    id = "ws-brown-bear",
                    name = "Wild Shape: Brown Bear",
                    category = "Wild Shape Beast",
                    maxHp = max(22, wsTempHp),
                    armorClass = max(11, moonAcFloor),
                    speed = "40 ft., Climb 30 ft.",
                    attackName = "Multiattack (Bite & Claws)",
                    attackBonus = max(5, spellAtk),
                    damageDice = "2d6",
                    damageBonus = 4,
                    damageType = "slashing",
                    notes = "$wsLabel; Claws inflict Prone."
                )
            )
            forms.add(
                CompanionForm(
                    id = "ws-dire-wolf",
                    name = "Wild Shape: Dire Wolf",
                    category = "Wild Shape Beast",
                    maxHp = max(22, wsTempHp),
                    armorClass = max(14, moonAcFloor),
                    speed = "50 ft.",
                    attackName = "Bite (Pack Tactics & Prone)",
                    attackBonus = max(5, spellAtk),
                    damageDice = "1d10",
                    damageBonus = 3,
                    damageType = "piercing",
                    notes = "$wsLabel; Pack Tactics (Advantage near ally) & knocks target Prone."
                )
            )
            forms.add(
                CompanionForm(
                    id = "ws-giant-spider",
                    name = "Wild Shape: Giant Spider",
                    category = "Wild Shape Beast",
                    maxHp = max(26, wsTempHp),
                    armorClass = max(14, moonAcFloor),
                    speed = "30 ft., Climb 30 ft.",
                    attackName = "Venomous Bite & Web",
                    attackBonus = max(5, spellAtk),
                    damageDice = "1d8",
                    damageBonus = 3,
                    damageType = "piercing",
                    notes = "$wsLabel; +2d6 Poison on hit, Spider Climb, Web Walker, Darkvision 60 ft."
                )
            )
        }

        if (isBeastMaster) {
            val rLvl = rangerCls?.level ?: 3
            val beastAc = 13 + max(0, wisMod) // 2024 PHB: 13 + WIS mod
            forms.add(
                CompanionForm(
                    id = "bm-beast-land",
                    name = "Primal Companion: Beast of the Land",
                    category = "Primal Companion",
                    maxHp = 5 + (5 * rLvl),
                    armorClass = beastAc,
                    speed = "40 ft., Climb 40 ft.",
                    attackName = "Beast's Strike (Charge +1d6 & Prone)",
                    attackBonus = spellAtk,
                    damageDice = "1d8",
                    damageBonus = 2 + max(1, wisMod),
                    damageType = "slashing",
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
                    attackName = "Binding Strike (Auto-Grapple)",
                    attackBonus = spellAtk,
                    damageDice = "1d6",
                    damageBonus = 2 + max(1, wisMod),
                    damageType = "piercing",
                    notes = "Amphibious; hit automatically Grapples target (escape DC = Spell Save DC). Primal Bond: +$pb to checks & saves."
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
                    attackName = "Beast's Strike (Flyby)",
                    attackBonus = spellAtk,
                    damageDice = "1d4",
                    damageBonus = 3 + max(1, wisMod),
                    damageType = "slashing",
                    notes = "Flyby: Doesn't provoke Opportunity Attacks when flying out of an enemy's reach. Primal Bond: +$pb to checks & saves."
                )
            )
        }

        if (paladinLvl >= 5 || knownSpellIds.contains("find-steed")) {
            forms.add(
                CompanionForm(
                    id = "steed-otherworldly",
                    name = "Otherworldly Steed (Find Steed)",
                    category = "Find Steed",
                    maxHp = 25,
                    armorClass = 12 + pb,
                    speed = "60 ft.",
                    attackName = "Otherworldly Slam",
                    attackBonus = spellAtk,
                    damageDice = "1d8",
                    damageBonus = 2,
                    damageType = "radiant",
                    notes = "Celestial/Fey/Fiend Mount; Fey Step (60 ft. Bonus Action teleport 1/Long Rest)."
                )
            )
        }

        if (wizardLvl >= 1 || hasChainPact || knownSpellIds.contains("find-familiar")) {
            forms.add(
                CompanionForm(
                    id = "fam-owl",
                    name = "Familiar: Owl (Flyby & Help)",
                    category = "Familiar",
                    maxHp = 3,
                    armorClass = 11,
                    speed = "5 ft., Fly 60 ft.",
                    attackName = "Talons / Help Action (Grant Advantage)",
                    attackBonus = spellAtk,
                    damageDice = "1d4",
                    damageBonus = 1,
                    damageType = "slashing",
                    notes = "Flyby + Help Action: Swoops in to grant you Advantage on your next attack roll without provoking OA."
                )
            )
        }
        if (hasChainPact) {
            forms.add(
                CompanionForm(
                    id = "fam-imp",
                    name = "Pact of the Chain: Imp Familiar",
                    category = "Familiar",
                    maxHp = 21,
                    armorClass = 13,
                    speed = "20 ft., Fly 40 ft.",
                    attackName = "Venomous Sting",
                    attackBonus = spellAtk,
                    damageDice = "3d6",
                    damageBonus = 3,
                    damageType = "poison",
                    notes = "Invisibility at will, Devil's Sight (120 ft.), Magic Resistance, Fire Immunity."
                )
            )
        }

        knownSpells.filter { it.spell.id.startsWith("summon-") && it.prepared }.forEach { ks ->
            val sp = ks.spell
            val firstDmg = sp.mechanics?.damage?.firstOrNull()
            forms.add(
                CompanionForm(
                    id = "spirit-${sp.id}",
                    name = "Summoned Spirit (${sp.name})",
                    category = "Summoned Spirit",
                    maxHp = 20 + (10 * sp.level),
                    armorClass = 11 + sp.level + pb,
                    speed = "40 ft.",
                    attackName = "${sp.name} Strike",
                    attackBonus = spellAtk,
                    damageDice = firstDmg?.dice ?: "1d8",
                    damageBonus = (firstDmg?.flatBonus ?: 3) + sp.level,
                    damageType = firstDmg?.type ?: "force",
                    notes = "Requires Concentration; attacks ${max(1, sp.level / 2)} time(s) per turn on your initiative."
                )
            )
        }

        return forms.toTypedArray()
    }

}
