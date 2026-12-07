package org.dndcharacter.server.db

import org.dndcharacter.shared.model.*

/**
 * Persistence contract for the Ktor D&D 5e (2024) server.
 * Implemented by [PostgresRepository] in production and by in-memory repositories in API tests.
 */
interface EngineRepository {
    fun invalidateCatalogCache()
    fun getRulesCatalog(forceRefresh: Boolean = false): RulesCatalog
    fun getCharacter(id: Int): Character?
    fun getAllCharacters(includeQuestsAndEvents: Boolean = true, includeArchived: Boolean = false): List<ResolvedCharacterSheet>
    fun setCharacterArchived(id: Int, archived: Boolean): ResolvedCharacterSheet?
    fun saveEngineResult(result: EngineResult): EngineResult
    fun handleQuestCommand(characterId: Int, command: GameCommandPayload): ResolvedCharacterSheet?
    fun createGlobalItem(item: Item): Item
    fun createGlobalItemsBulk(itemsToCreate: List<Item>): List<Item>
    fun createGlobalSpell(spell: Spell): Spell
    fun updateAlignment(characterId: Int, alignment: String): Boolean
    fun createCharacter(draft: Character): Character
    fun importCharacter(rawDraft: Character, nameOverride: String? = null): Pair<ResolvedCharacterSheet, List<String>>
    fun deleteCharacter(id: Int): Boolean
    fun getBattleMapState(connectedClients: Int = 1, latestPing: BattleMapPing? = null): BattleMapStatePayload
    fun handleBattleMapCommand(
        command: BattleMapCommand,
        connectedClients: Int = 1,
        latestPing: BattleMapPing? = null
    ): BattleMapStatePayload
}
