package org.dndcharacter.server

import org.dndcharacter.server.db.EngineRepository
import org.dndcharacter.shared.engine.GameEngine
import org.dndcharacter.shared.model.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure in-memory [EngineRepository] used by Ktor API integration tests.
 * Never touches PostgreSQL.
 */
class InMemoryEngineRepository(
    initialCatalog: RulesCatalog = defaultTestCatalog()
) : EngineRepository {

    private var catalog: RulesCatalog = initialCatalog
    private val characters = ConcurrentHashMap<Int, Character>()
    private val nextCharId = AtomicInteger(1)
    private val nextInvId = AtomicInteger(100)
    private val nextEventId = AtomicInteger(1000)

    private var activeScene = BattleMapScene(
        id = "scene-1",
        title = "Test Tavern",
        isActive = true,
        widthFt = 100,
        heightFt = 80,
        cellSizeFt = 5,
        tokens = emptyArray()
    )

    override fun invalidateCatalogCache() {
        // No-op in memory
    }

    override fun getRulesCatalog(forceRefresh: Boolean): RulesCatalog = catalog

    override fun getCharacter(id: Int): Character? = characters[id]

    override fun getAllCharacters(includeQuestsAndEvents: Boolean): List<ResolvedCharacterSheet> =
        characters.values.sortedBy { it.id }.map { GameEngine.resolve(it, catalog) }

    override fun saveEngineResult(result: EngineResult): EngineResult {
        val current = characters[result.character.id]
        val mergedEvents = ((current?.events?.toList() ?: emptyList()) + result.events.map { ev ->
            ev.copy(id = if (ev.id <= 0) nextEventId.getAndIncrement() else ev.id)
        }).takeLast(100).toTypedArray()

        val savedChar = result.character.copy(events = mergedEvents)
        characters[savedChar.id] = savedChar
        val resolved = GameEngine.resolve(savedChar, catalog)
        return result.copy(character = savedChar, sheet = resolved)
    }

    override fun handleQuestCommand(characterId: Int, command: GameCommandPayload): ResolvedCharacterSheet? {
        val existing = characters[characterId] ?: return null
        val updated = existing.copy(
            quests = when (command.type.uppercase()) {
                "ADD_QUEST" -> {
                    val q = Quest(
                        id = nextEventId.getAndIncrement(),
                        characterId = characterId,
                        title = command.textValue ?: "Untitled Quest",
                        description = command.textValue2 ?: "",
                        status = "active",
                        isTracked = true,
                        createdAt = "2026-01-01T00:00:00Z",
                        updatedAt = "2026-01-01T00:00:00Z",
                        objectives = emptyArray(),
                        logs = emptyArray()
                    )
                    ((existing.quests?.toList() ?: emptyList()) + q).toTypedArray()
                }
                else -> existing.quests
            }
        )
        characters[characterId] = updated
        return GameEngine.resolve(updated, catalog)
    }

    override fun createGlobalItem(item: Item): Item {
        val updated = catalog.items.filterNot { it.id == item.id } + item
        catalog = catalog.copy(items = updated.toTypedArray())
        return item
    }

    override fun createGlobalItemsBulk(itemsToCreate: List<Item>): List<Item> =
        itemsToCreate.map { createGlobalItem(it) }

    override fun createGlobalSpell(spell: Spell): Spell {
        val updated = catalog.spells.filterNot { it.id == spell.id } + spell
        catalog = catalog.copy(spells = updated.toTypedArray())
        return spell
    }

    override fun updateAlignment(characterId: Int, alignment: String): Boolean {
        val existing = characters[characterId] ?: return false
        characters[characterId] = existing.copy(alignment = alignment)
        return true
    }

    override fun createCharacter(draft: Character): Character {
        val assignedId = nextCharId.getAndIncrement()
        val invWithIds = draft.inventory?.map { entry ->
            entry.copy(id = nextInvId.getAndIncrement(), characterId = assignedId)
        }?.toTypedArray()
        val saved = draft.copy(id = assignedId, inventory = invWithIds)
        characters[assignedId] = saved
        return saved
    }

    override fun importCharacter(
        rawDraft: Character,
        nameOverride: String?
    ): Pair<ResolvedCharacterSheet, List<String>> {
        val warnings = mutableListOf<String>()
        val itemIds = catalog.items.map { it.id }.toSet()
        val spellIds = catalog.spells.map { it.id }.toSet()

        val validInv = (rawDraft.inventory ?: emptyArray()).filter { entry ->
            val ok = entry.itemId in itemIds
            if (!ok) warnings.add("Skipped unknown item '${entry.itemId}'")
            ok
        }.toTypedArray()

        val validSpells = (rawDraft.spells ?: emptyArray()).filter { sp ->
            val ok = sp.spellId in spellIds
            if (!ok) warnings.add("Skipped unknown spell '${sp.spellId}'")
            ok
        }.toTypedArray()

        val created = createCharacter(
            rawDraft.copy(
                id = 0,
                name = nameOverride?.takeIf { it.isNotBlank() } ?: rawDraft.name,
                inventory = validInv,
                spells = validSpells
            )
        )
        return GameEngine.resolve(created, catalog) to warnings
    }

    override fun deleteCharacter(id: Int): Boolean = characters.remove(id) != null

    override fun getBattleMapState(connectedClients: Int, latestPing: BattleMapPing?): BattleMapStatePayload {
        val syncedTokens = activeScene.tokens.map { tk ->
            val cid = tk.characterId
            val char = if (cid != null) characters[cid] else null
            if (char != null && tk.id == "char-$cid") {
                val sheet = GameEngine.resolve(char, catalog)
                tk.copy(
                    ac = sheet.combatStats.armorClass,
                    speedFt = sheet.combatStats.speed,
                    imageUrl = char.imageUrl ?: tk.imageUrl
                )
            } else tk
        }.toTypedArray()
        activeScene = activeScene.copy(tokens = syncedTokens, lastPing = latestPing ?: activeScene.lastPing)
        return BattleMapStatePayload(
            activeScene = activeScene,
            scenes = arrayOf(
                BattleMapSceneSummary(
                    id = activeScene.id,
                    title = activeScene.title,
                    isActive = true,
                    widthFt = activeScene.widthFt,
                    heightFt = activeScene.heightFt,
                    cellSizeFt = activeScene.cellSizeFt
                )
            ),
            connectedClients = connectedClients
        )
    }

    override fun handleBattleMapCommand(
        command: BattleMapCommand,
        connectedClients: Int,
        latestPing: BattleMapPing?
    ): BattleMapStatePayload {
        when (command.type.uppercase()) {
            "SYNC_PARTY_TOKENS" -> {
                val tokens = activeScene.tokens.toMutableList()
                characters.values.sortedBy { it.id }.forEachIndexed { idx, c ->
                    val sheet = GameEngine.resolve(c, catalog)
                    val tokId = "char-${c.id}"
                    val existingIdx = tokens.indexOfFirst { it.id == tokId }
                    val token = BattleMapToken(
                        id = tokId,
                        characterId = c.id,
                        name = c.name,
                        label = c.name.take(2).uppercase(),
                        tokenType = "player",
                        sizeCategory = c.size,
                        sizeFt = 5.0,
                        xFt = 20.0 + (idx * 10.0),
                        yFt = 20.0,
                        color = "#3b82f6",
                        speedFt = sheet.combatStats.speed,
                        ac = sheet.combatStats.armorClass,
                        imageUrl = c.imageUrl
                    )
                    if (existingIdx >= 0) tokens[existingIdx] = tokens[existingIdx].copy(
                        ac = token.ac,
                        speedFt = token.speedFt,
                        imageUrl = token.imageUrl
                    ) else tokens.add(token)
                }
                activeScene = activeScene.copy(tokens = tokens.toTypedArray())
            }
            "MOVE_TOKEN" -> {
                val tId = command.tokenId
                if (tId != null) {
                    activeScene = activeScene.copy(
                        tokens = activeScene.tokens.map { tk ->
                            if (tk.id == tId) tk.copy(
                                xFt = command.xFt ?: tk.xFt,
                                yFt = command.yFt ?: tk.yFt
                            ) else tk
                        }.toTypedArray()
                    )
                }
            }
            "SET_TOKEN_INITIATIVE" -> {
                val tId = command.tokenId
                if (tId != null) {
                    activeScene = activeScene.copy(
                        tokens = activeScene.tokens.map { tk ->
                            if (tk.id == tId) tk.copy(initiativeRoll = command.intValue) else tk
                        }.toTypedArray()
                    )
                }
            }
        }
        return getBattleMapState(connectedClients, latestPing)
    }

    companion object {
        fun defaultTestCatalog(): RulesCatalog {
            val druid = RuleClass(
                id = "druid",
                name = "Druid",
                hitDie = 8,
                savingThrows = arrayOf("INT", "WIS"),
                spellcastingAbility = "WIS",
                spellcastingType = "full",
                spellPrepMode = "prepared_class_list",
                armorProficiencies = arrayOf("Light", "Shields"),
                weaponProficiencies = arrayOf("Simple")
            )
            val wizard = RuleClass(
                id = "wizard",
                name = "Wizard",
                hitDie = 6,
                savingThrows = arrayOf("INT", "WIS"),
                spellcastingAbility = "INT",
                spellcastingType = "full",
                spellPrepMode = "spellbook",
                weaponProficiencies = arrayOf("Simple")
            )
            val moonDruid = Subclass(
                id = "druid-moon",
                classId = "druid",
                name = "Circle of the Moon",
                description = "Shapeshifting guardian of the wilds."
            )
            val human = RaceEntry(
                id = "human",
                name = "Human"
            )
            val dagger = Item(
                id = "dagger",
                name = "Dagger",
                type = "Simple Melee Weapon",
                category = "weapon",
                slot = "main_hand",
                damageDice = "1d4",
                damageType = "piercing",
                weaponMastery = "Nick",
                properties = arrayOf("finesse", "light", "thrown"),
                tags = arrayOf("weapon:simple", "weapon:melee")
            )
            val findFamiliar = Spell(
                id = "find-familiar",
                name = "Find Familiar",
                level = 1,
                school = "Conjuration",
                isRitual = true,
                classes = arrayOf("wizard")
            )
            return RulesCatalog(
                classes = arrayOf(druid, wizard),
                subclasses = arrayOf(moonDruid),
                races = arrayOf(human),
                items = arrayOf(dagger),
                spells = arrayOf(findFamiliar)
            )
        }
    }
}
