package org.dndcharacter.server.ai

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.dndcharacter.server.db.EngineRepository
import org.dndcharacter.shared.engine.GameEngine
import org.dndcharacter.shared.model.*
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
data class LlmConnectionConfig(
    val provider: String = "ollama", // "ollama", "openai-compatible", "gemini", "openai", "anthropic", "openrouter"
    val baseUrl: String = "http://localhost:11434",
    val model: String = "qwen3.5:0.8b",
    val apiKey: String? = null
)

@Serializable
data class AgUiChatMessage(
    val role: String, // "user" | "assistant" | "system"
    val content: String
)

@Serializable
data class AgUiChatRequest(
    val characterId: Int,
    val messages: List<AgUiChatMessage>,
    val targetAc: Int? = null,
    val questId: Int? = null,
    val rawQuestNotes: String? = null,
    val llmConfig: LlmConnectionConfig = LlmConnectionConfig(),
    val requestedHelper: String? = null // optional explicit trigger: "tactical_advisor", "stat_breakdown", "spell_prep", "roll_helper", "quest_advisor", "quest_extractor"
)

@Serializable
data class DmAgUiChatRequest(
    val messages: List<AgUiChatMessage>,
    val partyLevel: Int? = null,
    val requestedHelper: String? = null, // "bulk_item_forge" | "shop_inventory" | "boss_hoard" | "cursed_relics" | "potion_pack"
    val itemCount: Int = 5,
    val llmConfig: LlmConnectionConfig = LlmConnectionConfig()
)

@Serializable
data class DiscoveredModelsResponse(
    val provider: String,
    val baseUrl: String,
    val reachable: Boolean,
    val models: List<String>,
    val error: String? = null
)

// ==================== A2UI Declarative Helper Component Payloads ====================

@Serializable
data class A2UiSurfacePayload(
    val surfaceId: String,
    val componentType: String, // "TacticalActionAdvisorCard" | "RollHelperCard" | "StatBreakdownCard" | "SpellPrepAdvisorCard"
    val title: String,
    val subtitle: String? = null,
    val data: JsonObject
)

@Serializable
data class TacticalOptionItem(
    val id: String,
    val rank: Int,
    val name: String,
    val actionCost: String,
    val category: String,
    val expectedDamage: Double,
    val hitOrSuccessChancePct: Int,
    val summary: String,
    val isConcentration: Boolean = false,
    val recommendedRiders: List<String> = emptyList(),
    val rollRequest: RollRequest
)

class KoogCoPilotService(private val repo: EngineRepository) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(this@KoogCoPilotService.json)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 120_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 120_000
        }
    }

    private data class LlmCallResult(
        val text: String? = null,
        val error: String? = null
    )

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return "http://localhost:11434"
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
    }

    suspend fun getLanDefaultLlmConfig(): JsonObject {
        val envBaseUrl = System.getenv("OLLAMA_BASE_URL")?.trim()?.takeIf { it.isNotBlank() }
            ?: System.getenv("DEFAULT_LLM_BASE_URL")?.trim()?.takeIf { it.isNotBlank() }
            ?: "http://localhost:11434"
        val cleanUrl = normalizeBaseUrl(envBaseUrl)
        val envModel = System.getenv("OLLAMA_MODEL")?.trim()?.takeIf { it.isNotBlank() }
            ?: System.getenv("DEFAULT_LLM_MODEL")?.trim()?.takeIf { it.isNotBlank() }

        val discovered = discoverModels("ollama", cleanUrl, null)
        val nonEmbedModels = discovered.models.filter { !it.contains("embed", ignoreCase = true) }
        val preferredLocal = nonEmbedModels.firstOrNull { !it.endsWith(":cloud", ignoreCase = true) }
            ?: nonEmbedModels.firstOrNull()
        val chosenModel = when {
            envModel != null && (!discovered.reachable || discovered.models.isEmpty() || envModel in discovered.models) -> envModel
            preferredLocal != null -> preferredLocal
            else -> envModel ?: "qwen3.5:0.8b"
        }

        return buildJsonObject {
            put("provider", "ollama")
            put("baseUrl", cleanUrl)
            put("model", chosenModel)
            put("reachable", discovered.reachable)
            put("discoveredModels", buildJsonArray { discovered.models.forEach { add(it) } })
            discovered.error?.let { put("error", it) }
        }
    }

    suspend fun discoverModels(provider: String, baseUrl: String, apiKey: String?): DiscoveredModelsResponse {
        val cleanUrl = normalizeBaseUrl(baseUrl)
        return try {
            when (provider.lowercase()) {
                "ollama" -> {
                    val response = httpClient.get("$cleanUrl/api/tags")
                    if (!response.status.isSuccess()) {
                        return DiscoveredModelsResponse(provider, cleanUrl, false, emptyList(), "HTTP ${response.status.value}")
                    }
                    val body = json.parseToJsonElement(response.bodyAsText()).jsonObject
                    val models = body["models"]?.jsonArray?.mapNotNull {
                        it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                    } ?: emptyList()
                    DiscoveredModelsResponse(provider, cleanUrl, true, models)
                }
                "ollama-cloud" -> {
                    val cloudUrl = if (cleanUrl.contains("localhost") || cleanUrl.contains("127.0.0.1")) {
                        "https://ollama.com"
                    } else {
                        cleanUrl.removeSuffix("/api").removeSuffix("/v1")
                    }
                    val response = httpClient.get("$cloudUrl/api/tags") {
                        if (!apiKey.isNullOrBlank()) {
                            header(HttpHeaders.Authorization, "Bearer $apiKey")
                        }
                    }
                    if (response.status.isSuccess()) {
                        val body = json.parseToJsonElement(response.bodyAsText()).jsonObject
                        val models = body["models"]?.jsonArray?.mapNotNull {
                            it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                                ?: it.jsonObject["model"]?.jsonPrimitive?.contentOrNull
                        } ?: emptyList()
                        if (models.isNotEmpty()) {
                            return DiscoveredModelsResponse(provider, cloudUrl, true, models)
                        }
                    }
                    // Fallback curated Ollama Cloud models if /api/tags is restricted or empty
                    DiscoveredModelsResponse(
                        provider = provider,
                        baseUrl = cloudUrl,
                        reachable = !apiKey.isNullOrBlank(),
                        models = listOf("gpt-oss:120b", "gpt-oss:20b", "qwen3-coder:480b", "deepseek-v3.1:671b", "gemma3:27b"),
                        error = if (apiKey.isNullOrBlank()) "Enter your Ollama Cloud API key from ollama.com/settings/keys" else null
                    )
                }
                "openai-compatible", "lmstudio", "vllm", "llamacpp" -> {
                    val modelsEndpoint = if (cleanUrl.endsWith("/v1")) "$cleanUrl/models" else "$cleanUrl/v1/models"
                    val response = httpClient.get(modelsEndpoint) {
                        if (!apiKey.isNullOrBlank()) {
                            header(HttpHeaders.Authorization, "Bearer $apiKey")
                        }
                    }
                    if (!response.status.isSuccess()) {
                        return DiscoveredModelsResponse(provider, cleanUrl, false, emptyList(), "HTTP ${response.status.value}")
                    }
                    val body = json.parseToJsonElement(response.bodyAsText()).jsonObject
                    val models = body["data"]?.jsonArray?.mapNotNull {
                        it.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                    } ?: emptyList()
                    DiscoveredModelsResponse(provider, cleanUrl, true, models)
                }
                "gemini" -> DiscoveredModelsResponse(
                    provider = "gemini",
                    baseUrl = "https://generativelanguage.googleapis.com",
                    reachable = true,
                    models = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
                )
                "openai" -> DiscoveredModelsResponse(
                    provider = "openai",
                    baseUrl = "https://api.openai.com/v1",
                    reachable = true,
                    models = listOf("gpt-4o", "gpt-4o-mini", "o3-mini")
                )
                "anthropic" -> DiscoveredModelsResponse(
                    provider = "anthropic",
                    baseUrl = "https://api.anthropic.com/v1",
                    reachable = true,
                    models = listOf("claude-3-7-sonnet-latest", "claude-3-5-sonnet-latest", "claude-3-5-haiku-latest")
                )
                "openrouter" -> DiscoveredModelsResponse(
                    provider = "openrouter",
                    baseUrl = "https://openrouter.ai/api/v1",
                    reachable = true,
                    models = listOf("anthropic/claude-3.7-sonnet", "google/gemini-2.5-pro", "openai/gpt-4o", "meta-llama/llama-3.3-70b-instruct")
                )
                else -> DiscoveredModelsResponse(provider, cleanUrl, false, emptyList(), "Unknown provider: $provider")
            }
        } catch (e: Exception) {
            DiscoveredModelsResponse(
                provider = provider,
                baseUrl = cleanUrl,
                reachable = false,
                models = emptyList(),
                error = e.message ?: "Connection failed"
            )
        }
    }

    /**
     * Builds a deterministic Tactical Action Advisor A2UI surface from the character's live ResolvedCharacterSheet.
     */
    fun buildTacticalAdvisorSurface(sheet: ResolvedCharacterSheet, targetAc: Int = 15): A2UiSurfacePayload {
        val options = mutableListOf<TacticalOptionItem>()
        val extraAttacks = max(1, sheet.combatStats.extraAttacks)

        // 1. Evaluate Weapon & Unarmed Actions with eligible riders
        sheet.actions.filter { it.actionCategory == "weapon" || it.actionCategory == "unarmed" }.forEach { atk ->
            val eligibleRiders = atk.eligibleRiders.filter { rider ->
                (rider.consumesSlotLevel == null && rider.consumesResourceId == null) ||
                    rider.id in listOf("sneak-attack", "sneak_attack", "rage-damage", "rage_damage", "hex", "hunters-mark", "hunters_mark", "blessed-strikes", "improved-divine-smite")
            }
            val toHit = atk.toHitBonus ?: 0
            val hitChance = (((21 - (targetAc - toHit)).coerceIn(2, 19)) / 20.0)
            val baseDice = atk.baseDamageDice ?: "1"
            val baseAvg = parseAverageDice(baseDice) + atk.damageBonus
            val riderAvg = eligibleRiders.sumOf { r ->
                val dAvg = parseAverageDice(r.dice ?: "")
                val fAvg = when (r.diceFormula) {
                    "sneak_attack_d6" -> ((sheet.character.level + 1) / 2) * 3.5
                    "martial_arts_die", "bardic_die" -> 4.5
                    else -> 0.0
                }
                val flatAvg = when (r.formula) {
                    "rage_damage" -> if (sheet.character.level >= 16) 4.0 else if (sheet.character.level >= 9) 3.0 else 2.0
                    "proficiency" -> sheet.combatStats.proficiencyBonus.toDouble()
                    else -> 0.0
                }
                dAvg + fAvg + flatAvg
            }
            val totalDpr = (extraAttacks * hitChance * baseAvg) + ((1.0 - (1.0 - hitChance).pow(extraAttacks.toDouble())) * riderAvg)

            options.add(
                TacticalOptionItem(
                    id = "opt-${atk.id}",
                    rank = 0,
                    name = if (extraAttacks > 1 && atk.actionCategory == "weapon") "${atk.name} (${extraAttacks}x Extra Attack)" else atk.name,
                    actionCost = atk.castingTime,
                    category = "Weapon Attack",
                    expectedDamage = (totalDpr * 10.0).roundToInt() / 10.0,
                    hitOrSuccessChancePct = (hitChance * 100).roundToInt(),
                    summary = "${if (toHit >= 0) "+$toHit" else "$toHit"} to hit ($baseDice${if (atk.damageBonus >= 0) "+${atk.damageBonus}" else "${atk.damageBonus}"} ${atk.damageType ?: "physical"})" +
                        if (eligibleRiders.isNotEmpty()) " + ${eligibleRiders.joinToString(", ") { it.name }}" else "",
                    recommendedRiders = eligibleRiders.map { it.name },
                    rollRequest = RollRequest(
                        rollType = "weapon_attack",
                        targetId = atk.id,
                        selectedRiderIds = eligibleRiders.map { it.id }.toTypedArray(),
                        targetAcOrDc = targetAc
                    )
                )
            )
        }

        // 2. Evaluate Cantrips & Prepared/Known Spells
        sheet.actions.filter { it.actionCategory == "cantrip" || it.actionCategory == "spell" }.forEach { spellAtk ->
            val spellLevel = spellAtk.spellLevel ?: 0
            val slotAvailable = spellLevel == 0 || (
                (sheet.spellSlots.slots.getOrElse(spellLevel) { 0 }) > (sheet.character.usedSpellSlots?.get(spellLevel) ?: 0)
            )
            if (slotAvailable) {
                val toHit = spellAtk.toHitBonus ?: 0
                val successChance = if (spellAtk.saveAbility != null && spellAtk.saveDC != null) {
                    (((spellAtk.saveDC!! - 3).coerceIn(2, 19)) / 20.0)
                } else {
                    (((21 - (targetAc - toHit)).coerceIn(2, 19)) / 20.0)
                }
                val dmgDice = spellAtk.baseDamageDice ?: spellAtk.healingDice ?: "0"
                val baseAvg = parseAverageDice(dmgDice) + spellAtk.damageBonus + spellAtk.healingBonus
                val expected = if (spellAtk.saveAbility != null) {
                    val halfOnSave = if (spellAtk.saveHalfDamage) 0.5 else 0.0
                    (successChance * baseAvg) + ((1.0 - successChance) * baseAvg * halfOnSave)
                } else {
                    successChance * baseAvg
                }

                options.add(
                    TacticalOptionItem(
                        id = "opt-${spellAtk.id}",
                        rank = 0,
                        name = spellAtk.name,
                        actionCost = if (spellLevel == 0) "Action (Cantrip)" else "Action (Lv $spellLevel Slot)",
                        category = if (spellLevel == 0) "Cantrip" else "Leveled Spell",
                        expectedDamage = (expected * 10.0).roundToInt() / 10.0,
                        hitOrSuccessChancePct = (successChance * 100).roundToInt(),
                        summary = (if (spellAtk.saveAbility != null) {
                            "DC ${spellAtk.saveDC} ${spellAtk.saveAbility} Save ($dmgDice ${spellAtk.damageType ?: "effect"})"
                        } else {
                            "+$toHit Spell Attack ($dmgDice ${spellAtk.damageType ?: "damage"})"
                        }) + if (spellAtk.isConcentration) " • Concentration" else "",
                        isConcentration = spellAtk.isConcentration,
                        recommendedRiders = emptyList(),
                        rollRequest = RollRequest(
                            rollType = "spell",
                            targetId = spellAtk.id,
                            slotLevel = spellLevel.takeIf { it > 0 },
                            targetAcOrDc = if (spellAtk.saveAbility != null) spellAtk.saveDC else targetAc
                        )
                    )
                )
            }
        }

        val ranked = options
            .sortedByDescending { it.expectedDamage }
            .take(5)
            .mapIndexed { idx, item -> item.copy(rank = idx + 1) }

        val hpRatio = if (sheet.character.hpMax > 0) (sheet.character.hpCurrent * 100) / sheet.character.hpMax else 100
        val tacticalAlert = when {
            hpRatio <= 35 -> "Warning: HP is critically low ($hpRatio%). Prioritize healing, defensive bonus actions, or disengage."
            sheet.concentrationSpellName != null -> "Active Concentration on '${sheet.concentrationSpellName}'. Avoid casting another Concentration spell unless switching."
            else -> "Evaluated ${options.size} available actions against Target AC $targetAc."
        }

        val dataObj = buildJsonObject {
            put("characterName", sheet.character.name)
            put("targetAc", targetAc)
            put("hpPercent", hpRatio)
            put("tacticalAlert", tacticalAlert)
            put("extraAttacks", extraAttacks)
            put("options", json.encodeToJsonElement(ranked))
        }

        return A2UiSurfacePayload(
            surfaceId = "tactical-advisor-${sheet.character.id}",
            componentType = "TacticalActionAdvisorCard",
            title = "Tactical Turn Advisor (vs AC $targetAc)",
            subtitle = tacticalAlert,
            data = dataObj
        )
    }

    /**
     * Builds an A2UI StatBreakdownCard explaining how the character's key stats are derived.
     */
    fun buildStatBreakdownSurface(sheet: ResolvedCharacterSheet): A2UiSurfacePayload {
        val acSources = buildJsonArray {
            add(buildJsonObject {
                put("label", sheet.combatStats.armorClassSource.ifBlank { "Armor Class Formula" })
                put("value", sheet.combatStats.armorClassBreakdown.ifBlank { "${sheet.combatStats.armorClass}" })
            })
        }

        val primarySpellStat = sheet.spellcastingStats.firstOrNull()

        val dataObj = buildJsonObject {
            put("armorClass", sheet.combatStats.armorClass)
            put("acSources", acSources)
            put("initiativeBonus", sheet.combatStats.initiative)
            put("proficiencyBonus", sheet.combatStats.proficiencyBonus)
            put("spellSaveDc", primarySpellStat?.saveDC ?: 0)
            put("spellAttackBonus", primarySpellStat?.attackBonus ?: 0)
            put("spellcastingAbility", primarySpellStat?.ability)
            put("maxHp", sheet.character.hpMax)
            put("currentHp", sheet.character.hpCurrent)
            put("tempHp", sheet.character.tempHp)
            put("speed", sheet.combatStats.speed)
        }

        return A2UiSurfacePayload(
            surfaceId = "stat-breakdown-${sheet.character.id}",
            componentType = "StatBreakdownCard",
            title = "Combat & Stat Derivation Breakdown",
            subtitle = "Live deterministic calculation from equipped gear, abilities, and class rules",
            data = dataObj
        )
    }

    /**
     * Builds an A2UI SpellPrepAdvisorCard helping the player manage Always-Prepared and Prepared spells.
     */
    fun buildSpellPrepAdvisorSurface(sheet: ResolvedCharacterSheet): A2UiSurfacePayload {
        val alwaysPrepared = sheet.knownSpells.filter { it.alwaysPrepared }
        val userPrepared = sheet.knownSpells.filter { it.prepared && !it.alwaysPrepared && it.spell.level > 0 }

        val recommendedToLearnOrPrepare = sheet.availableClassSpells
            .filter { it.level > 0 }
            .filter { candidate -> sheet.knownSpells.none { cs -> cs.spell.id == candidate.id && (cs.prepared || cs.alwaysPrepared) } }
            .take(6)
            .map { sp ->
                buildJsonObject {
                    put("id", sp.id)
                    put("name", sp.name)
                    put("level", sp.level)
                    put("school", sp.school)
                    put("concentration", sp.isConcentration)
                    put("actionType", sp.castingTime)
                    val firstDmg = sp.mechanics?.damage?.firstOrNull()
                    put("damageSummary", if (firstDmg != null) "${firstDmg.dice} ${firstDmg.type}" else "Utility / Control")
                }
            }

        val dataObj = buildJsonObject {
            put("spellPrepMode", sheet.spellPrepMode)
            put("preparedCount", userPrepared.size)
            put("maxPreparedSpells", sheet.maxPreparedSpells)
            put("alwaysPreparedSpells", buildJsonArray {
                alwaysPrepared.forEach { cs ->
                    add(buildJsonObject {
                        put("id", cs.spell.id)
                        put("name", cs.spell.name)
                        put("level", cs.spell.level)
                        put("source", cs.source)
                    })
                }
            })
            put("recommendedSpells", JsonArray(recommendedToLearnOrPrepare))
        }

        return A2UiSurfacePayload(
            surfaceId = "spell-prep-${sheet.character.id}",
            componentType = "SpellPrepAdvisorCard",
            title = "Spell Preparation & Grimoire Advisor",
            subtitle = "Mode: ${sheet.spellPrepMode} • Prepared: ${userPrepared.size} / ${sheet.maxPreparedSpells} (+${alwaysPrepared.size} Always Prepared)",
            data = dataObj
        )
    }

    /**
     * Builds an A2UI RollHelperCard when the user asks about a specific check, save, or attack.
     */
    fun buildRollHelperSurface(sheet: ResolvedCharacterSheet, userQuery: String, targetAc: Int): A2UiSurfacePayload? {
        val q = userQuery.lowercase()
        val matchedSkill = sheet.skills.firstOrNull { q.contains(it.name.lowercase()) }
        if (matchedSkill != null) {
            val req = RollRequest(
                rollType = "skill",
                targetId = matchedSkill.key
            )
            return A2UiSurfacePayload(
                surfaceId = "roll-helper-skill-${matchedSkill.key}",
                componentType = "RollHelperCard",
                title = "${matchedSkill.name} Check Helper",
                subtitle = "Modifier: ${if (matchedSkill.total >= 0) "+${matchedSkill.total}" else "${matchedSkill.total}"}",
                data = buildJsonObject {
                    put("label", "${matchedSkill.name} Check")
                    put("modifier", matchedSkill.total)
                    put("rollRequest", json.encodeToJsonElement(req))
                }
            )
        }

        val matchedAttack = sheet.actions.firstOrNull { q.contains(it.name.lowercase()) }
        if (matchedAttack != null) {
            val req = RollRequest(
                rollType = if (matchedAttack.actionCategory in listOf("spell", "cantrip")) "spell" else "weapon_attack",
                targetId = matchedAttack.id,
                selectedRiderIds = matchedAttack.eligibleRiders
                    .filter { it.consumesSlotLevel == null && it.consumesResourceId == null }
                    .map { it.id }
                    .toTypedArray(),
                targetAcOrDc = targetAc
            )
            val toHit = matchedAttack.toHitBonus ?: 0
            return A2UiSurfacePayload(
                surfaceId = "roll-helper-atk-${matchedAttack.id}",
                componentType = "RollHelperCard",
                title = "${matchedAttack.name} Roll Helper",
                subtitle = "${if (toHit >= 0) "+$toHit" else "$toHit"} to hit • ${matchedAttack.baseDamageDice ?: ""} ${matchedAttack.damageType ?: ""}",
                data = buildJsonObject {
                    put("label", matchedAttack.name)
                    put("modifier", toHit)
                    put("damageDice", matchedAttack.baseDamageDice ?: "")
                    put("rollRequest", json.encodeToJsonElement(req))
                }
            )
        }

        return null
    }

    /**
     * Builds an A2UI QuestTacticalAdvisorCard analyzing active/selected quests (or raw DM session notes)
     * against the character's resolved skills, passive senses, prepared/available spells, and class features.
     */
    fun buildQuestTacticalAdvisorSurface(
        sheet: ResolvedCharacterSheet,
        questId: Int? = null,
        rawNotes: String? = null,
        userQuery: String = ""
    ): A2UiSurfacePayload {
        val allQuests = (sheet.character.quests ?: emptyArray()).toList()
        val targetQuest = questId?.let { id -> allQuests.find { it.id == id } }
            ?: allQuests.firstOrNull { userQuery.contains(it.title, ignoreCase = true) }
            ?: allQuests.firstOrNull { it.status == "active" && it.isTracked }
            ?: allQuests.firstOrNull { it.status == "active" }
            ?: allQuests.firstOrNull()

        val combinedText = buildString {
            if (targetQuest != null) {
                appendLine(targetQuest.title)
                appendLine(targetQuest.description ?: "")
                appendLine(targetQuest.location ?: "")
                appendLine(targetQuest.giver ?: "")
                targetQuest.objectives.filter { !it.isCompleted }.forEach { appendLine(it.description) }
            }
            if (!rawNotes.isNullOrBlank()) appendLine(rawNotes)
            appendLine(userQuery)
        }.lowercase()

        // 1. Match Quest/Objective context to Character's Resolved Skills (with explicit DC extraction if present)
        val skillKeywords = mapOf(
            "arcana" to listOf("arcana", "ward", "rune", "magic", "spell", "sigil", "portal", "relic", "artifact", "ritual"),
            "investigation" to listOf("investigat", "clue", "search", "inspect", "decipher", "examine", "mechanism", "trap", "hidden"),
            "perception" to listOf("percept", "spot", "listen", "ambush", "watch", "sentry", "guard", "patrol", "scout", "look"),
            "insight" to listOf("insight", "question", "interrogat", "motive", "lie", "truth", "sentry", "suspect", "npc"),
            "persuasion" to listOf("persua", "negotiate", "convince", "diploma", "council", "lord", "cleric", "ally", "parley"),
            "intimidation" to listOf("intimidat", "threat", "coerce", "demand", "surrender", "cult"),
            "deception" to listOf("deceiv", "deception", "disguise", "bluff", "infiltrat", "impersonat"),
            "stealth" to listOf("stealth", "sneak", "infiltrat", "shadow", "hide", "unseen", "quiet"),
            "religion" to listOf("relig", "temple", "citadel", "sanctum", "cult", "undead", "crypt", "relic", "shrine", "god", "divine"),
            "history" to listOf("histor", "ancient", "ruin", "dynasty", "lore", "king", "citadel", "tomb"),
            "survival" to listOf("surviv", "track", "trail", "wilderness", "forest", "camp", "hunt", "navigate"),
            "nature" to listOf("natur", "beast", "plant", "venom", "druid", "fey", "elemental"),
            "athletics" to listOf("athlet", "climb", "swim", "jump", "break", "force", "barricade", "grapple", "gate"),
            "acrobatics" to listOf("acrobat", "balance", "ledge", "escape", "dodge"),
            "sleight_of_hand" to listOf("sleight", "lock", "pickpocket", "disarm", "steal"),
            "medicine" to listOf("medicin", "wounded", "heal", "stabilize", "plague", "poison", "autopsy")
        )

        val matchedSkills = sheet.skills
            .map { sk ->
                val kws = skillKeywords[sk.key] ?: listOf(sk.key)
                val keywordHits = kws.count { combinedText.contains(it) }
                val score = (keywordHits * 10) + sk.total + (if (sk.isProficient) 3 else 0) + (if (sk.isExpertise) 3 else 0)
                Triple(sk, keywordHits, score)
            }
            .sortedByDescending { it.third }
            .take(4)
            .map { (sk, hits, _) ->
                val dcRegex = Regex("""${sk.name}\s*(?:dc\s*)?(\d+)""", RegexOption.IGNORE_CASE)
                val explicitDc = dcRegex.find(combinedText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 14
                val reason = when {
                    hits > 0 && sk.isExpertise -> "Expertise + directly matches quest objective keywords"
                    hits > 0 && sk.isProficient -> "Proficient + matches active quest objectives"
                    hits > 0 -> "Matches active quest objective keywords"
                    sk.isExpertise -> "Highest character Expertise skill (+${sk.total}, Passive ${sk.passive})"
                    sk.isProficient -> "Strong proficient character skill (+${sk.total}, Passive ${sk.passive})"
                    else -> "Available check (+${sk.total}, Passive ${sk.passive})"
                }
                buildJsonObject {
                    put("key", sk.key)
                    put("name", sk.name)
                    put("ability", sk.ability.uppercase())
                    put("modifier", sk.total)
                    put("passive", sk.passive)
                    put("isProficient", sk.isProficient)
                    put("isExpertise", sk.isExpertise)
                    put("suggestedDc", explicitDc)
                    put("reason", reason)
                    put(
                        "rollRequest",
                        json.encodeToJsonElement(
                            RollRequest(
                                rollType = "skill",
                                targetId = sk.key,
                                targetAcOrDc = explicitDc
                            )
                        )
                    )
                }
            }

        // 2. Match Quest Themes to Character's Known / Available Spells & Class Features
        val recommendedTools = buildJsonArray {
            // Class features relevant to exploration / quests
            sheet.classFeatures.take(6).forEach { feat ->
                val fName = feat.name.lowercase()
                val fDesc = feat.description.lowercase()
                val isRelevant = fName.contains("divine sense") || fName.contains("lay on hands") ||
                    fName.contains("wild shape") || fName.contains("channel divinity") ||
                    fName.contains("cunning action") || fName.contains("expertise") ||
                    fName.contains("bardic inspiration") || fName.contains("arcane recovery") ||
                    fName.contains("aura") || fDesc.contains("advantage")
                if (isRelevant) {
                    add(buildJsonObject {
                        put("id", feat.id)
                        put("name", feat.name)
                        put("type", "Class Feature")
                        put("prepared", true)
                        put("summary", feat.description.take(120) + if (feat.description.length > 120) "..." else "")
                    })
                }
            }

            // Spells (both currently known/prepared and available class utility/ritual spells)
            val utilityCandidates = (sheet.knownSpells.map { it.spell to (it.prepared || it.alwaysPrepared) } +
                sheet.availableClassSpells
                    .filter { sp -> sheet.knownSpells.none { k -> k.spell.id == sp.id } }
                    .filter { sp -> sp.isRitual || sp.level <= 2 }
                    .take(10)
                    .map { it to false })
                .distinctBy { it.first.id }
                .take(5)

            utilityCandidates.forEach { (sp, isPrep) ->
                add(buildJsonObject {
                    put("id", sp.id)
                    put("name", sp.name)
                    put("type", if (sp.isRitual) "Lvl ${sp.level} Ritual Spell" else if (sp.level == 0) "Cantrip" else "Lvl ${sp.level} Spell")
                    put("prepared", isPrep)
                    put("spellId", sp.id)
                    put("summary", "${sp.castingTime} • ${sp.range} — ${sp.description.take(105)}...")
                })
            }
        }

        // 3. Generate Suggested Tactical Sub-Objectives (or Extract Quest from Raw Session Notes)
        val topSkill1 = sheet.skills.maxByOrNull { it.total }
        val topSkill2 = sheet.skills.sortedByDescending { it.total }.getOrNull(1) ?: topSkill1
        val existingObjSet = (targetQuest?.objectives?.map { it.description.lowercase() } ?: emptyList()).toSet()

        val suggestedObjectives = buildJsonArray {
            if (!rawNotes.isNullOrBlank()) {
                val lines = rawNotes.lines()
                    .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                    .filter { it.length >= 6 }
                if (lines.size >= 2) {
                    lines.take(4).forEach { line ->
                        val hasBracket = line.contains("[") && line.contains("]")
                        val enriched = if (hasBracket) line else "$line [${topSkill1?.name ?: "Perception"} DC 14]"
                        add(enriched)
                    }
                }
            }
            val candidates = listOf(
                "Scout the ${targetQuest?.location ?: "objective perimeter"} for hazards & ambush points [${topSkill1?.name ?: "Perception"} DC 14]",
                "Gather tactical intel from ${targetQuest?.giver ?: "local witnesses"} [${topSkill2?.name ?: "Insight"} DC 13]",
                "Secure a defensible position & verify magical wards before engaging [Arcana DC 14]",
                "Recover proof of completion for ${targetQuest?.giver ?: "the quest giver"} to claim full rewards"
            )
            candidates.filter { cand -> existingObjSet.none { ex -> ex.contains(cand.take(20).lowercase()) } }
                .take(3)
                .forEach { add(it) }
        }

        val extractedQuestObj = if (!rawNotes.isNullOrBlank() || userQuery.contains("extract", ignoreCase = true) || userQuery.contains("create quest", ignoreCase = true)) {
            val cleanNotes = (rawNotes?.takeIf { it.isNotBlank() } ?: userQuery).trim()
            val firstLine = cleanNotes.lines().firstOrNull()?.trim()?.removePrefix("#")?.trim() ?: "New Campaign Quest"
            val autoTitle = if (firstLine.length in 4..65) firstLine else "Investigate: ${firstLine.take(42)}..."
            val lowerN = cleanNotes.lowercase()
            val autoCat = when {
                lowerN.contains("bounty") || lowerN.contains("hunt") || lowerN.contains("contract") -> "bounty"
                lowerN.contains("faction") || lowerN.contains("guild") || lowerN.contains("order") -> "faction"
                lowerN.contains("personal") || lowerN.contains("backstory") || lowerN.contains("oath") -> "personal"
                lowerN.contains("side") || lowerN.contains("rumor") -> "side"
                else -> "main"
            }
            val xpMatch = Regex("""(\d+)\s*xp""", RegexOption.IGNORE_CASE).find(cleanNotes)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: (sheet.character.level * 150)
            val gpMatch = Regex("""(\d+)\s*(?:gp|gold)""", RegexOption.IGNORE_CASE).find(cleanNotes)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: (sheet.character.level * 50)
            buildJsonObject {
                put("title", autoTitle)
                put("description", cleanNotes)
                put("category", autoCat)
                put("giver", targetQuest?.giver ?: "Campaign Contact")
                put("location", targetQuest?.location ?: "Uncharted Sector")
                put("rewardXp", xpMatch)
                put("rewardGp", gpMatch)
                put("objectives", suggestedObjectives)
            }
        } else null

        val uncompletedCount = targetQuest?.objectives?.count { !it.isCompleted } ?: 0
        val totalObjCount = targetQuest?.objectives?.size ?: 0
        val dataObj = buildJsonObject {
            put("questId", targetQuest?.id ?: 0)
            put("questTitle", targetQuest?.title ?: "Campaign Quest & Exploration Advisor")
            put("questCategory", targetQuest?.category ?: "main")
            put("questStatus", targetQuest?.status ?: "active")
            put("questGiver", targetQuest?.giver)
            put("questLocation", targetQuest?.location)
            put("rewardXp", targetQuest?.rewardXp ?: 0)
            put("rewardGp", targetQuest?.rewardGp ?: 0)
            put("rewardNotes", targetQuest?.rewardNotes)
            put("uncompletedObjectivesCount", uncompletedCount)
            put("totalObjectivesCount", totalObjCount)
            put("recommendedSkills", JsonArray(matchedSkills))
            put("recommendedTools", recommendedTools)
            put("suggestedObjectives", suggestedObjectives)
            put(
                "suggestedChronicleEntry",
                "[Tactical Brief] Evaluated '${targetQuest?.title ?: "Active Mission"}': Lead with ${topSkill1?.name ?: "Perception"} (+${topSkill1?.total ?: 0}, Passive ${topSkill1?.passive ?: 10}) and ${topSkill2?.name ?: "Insight"} (+${topSkill2?.total ?: 0}) while keeping ${sheet.combatStats.armorClass} AC ready."
            )
            if (extractedQuestObj != null) {
                put("extractedQuest", extractedQuestObj)
            }
        }

        return A2UiSurfacePayload(
            surfaceId = "quest-advisor-${targetQuest?.id ?: sheet.character.id}-${System.currentTimeMillis() % 10000}",
            componentType = "QuestTacticalAdvisorCard",
            title = if (targetQuest != null) "Quest Strategy: ${targetQuest.title}" else "Campaign Quest & Note Advisor",
            subtitle = if (targetQuest != null) {
                listOfNotNull(
                    targetQuest.category.uppercase(),
                    targetQuest.giver?.let { "Giver: $it" },
                    targetQuest.location,
                    "${totalObjCount - uncompletedCount}/$totalObjCount Objectives"
                ).joinToString(" • ")
            } else {
                "AI Objective Breakdown, Skill Check Mapping & Utility Loadout"
            },
            data = dataObj
        )
    }

    /**
     * Generates the tactical co-pilot response and A2UI helper surfaces, streaming AG-UI events via callback.
     */
    suspend fun streamCoPilotTurn(
        request: AgUiChatRequest,
        emitEvent: suspend (eventType: String, payloadJson: String) -> Unit
    ) {
        val runId = "run-${System.currentTimeMillis()}"
        val msgId = "msg-${System.currentTimeMillis()}"
        emitEvent("RUN_STARTED", buildJsonObject {
            put("type", "RUN_STARTED")
            put("runId", runId)
            put("characterId", request.characterId)
        }.toString())

        val catalog = repo.getRulesCatalog()
        val rawChar = repo.getCharacter(request.characterId)
        if (rawChar == null) {
            emitEvent("RUN_ERROR", buildJsonObject {
                put("type", "RUN_ERROR")
                put("message", "Character #${request.characterId} not found")
            }.toString())
            return
        }

        val sheet = GameEngine.resolve(rawChar, catalog)
        val targetAc = request.targetAc ?: 15
        val primaryClass = sheet.character.classes?.firstOrNull()

        // 1. Emit AG-UI STATE_SNAPSHOT so the client and Co-Pilot share exact character state
        val activeQuestsList = (sheet.character.quests ?: emptyArray()).filter { it.status == "active" }
        emitEvent("STATE_SNAPSHOT", buildJsonObject {
            put("type", "STATE_SNAPSHOT")
            put("characterId", sheet.character.id)
            put("characterName", sheet.character.name)
            put("level", sheet.character.level)
            put("className", primaryClass?.className ?: primaryClass?.classId ?: "Adventurer")
            put("subclassName", primaryClass?.subclassName)
            put("hp", "${sheet.character.hpCurrent}/${sheet.character.hpMax}")
            put("ac", sheet.combatStats.armorClass)
            put("activeConcentration", sheet.concentrationSpellName)
            put("activeQuestsCount", activeQuestsList.size)
            put("trackedQuestTitles", buildJsonArray {
                activeQuestsList.filter { it.isTracked }.forEach { add(it.title) }
            })
        }.toString())

        val lastUserMessage = request.messages.lastOrNull { it.role == "user" }?.content ?: "What is my best tactical action right now?"
        val surfacesToEmit = mutableListOf<A2UiSurfacePayload>()
        val executedToolSummaries = mutableListOf<String>()

        suspend fun runNamedTool(toolName: String, args: JsonObject): String {
            val callId = "tc-${toolName}-${System.currentTimeMillis() % 10000}"
            emitEvent("TOOL_CALL_START", buildJsonObject {
                put("type", "TOOL_CALL_START")
                put("toolCallId", callId)
                put("toolCallName", toolName)
            }.toString())

            val (surface, toolOutput) = executePlayerToolCall(
                toolName = toolName,
                args = args,
                sheet = sheet,
                catalog = catalog,
                request = request,
                defaultTargetAc = targetAc,
                fallbackUserQuery = lastUserMessage
            )
            if (surface != null && surfacesToEmit.none { it.componentType == surface.componentType && it.surfaceId == surface.surfaceId }) {
                surfacesToEmit.add(surface)
            }
            executedToolSummaries.add("$toolName => $toolOutput")

            emitEvent("TOOL_CALL_END", buildJsonObject {
                put("type", "TOOL_CALL_END")
                put("toolCallId", callId)
                put("toolCallName", toolName)
            }.toString())
            return toolOutput
        }

        val providerLower = request.llmConfig.provider.lowercase()
        val supportsNativeTools = providerLower in setOf("ollama", "ollama-cloud", "openai-compatible", "lmstudio", "vllm", "llamacpp", "openai", "openrouter")

        var llmResult = LlmCallResult()

        // Path A: Explicit Quick-Helper Button or Quest Note Extraction requested by the UI
        if (!request.requestedHelper.isNullOrBlank() || !request.rawQuestNotes.isNullOrBlank()) {
            val explicitTool = when {
                request.requestedHelper == "tactical_advisor" -> "show_tactical_advisor"
                request.requestedHelper == "stat_breakdown" -> "show_stat_breakdown"
                request.requestedHelper == "spell_prep" -> "show_spell_prep_advisor"
                request.requestedHelper in listOf("quest_advisor", "quest_extractor") || !request.rawQuestNotes.isNullOrBlank() -> "show_quest_advisor"
                else -> null
            }
            if (explicitTool != null) {
                runNamedTool(explicitTool, buildJsonObject { put("targetAc", targetAc) })
            }
            val systemPrompt = buildSystemPrompt(sheet, targetAc, surfacesToEmit, executedToolSummaries, focusedQuestId = request.questId)
            llmResult = tryCallLlm(request.llmConfig, systemPrompt, request.messages)
        } else if (supportsNativeTools) {
            // Path B: True Model-Driven Tool Calling — the LLM reads the user's message first and decides which (if any) A2UI card tools to invoke!
            val baseSystemPrompt = buildSystemPrompt(sheet, targetAc, emptyList(), emptyList(), allowToolCalling = true, focusedQuestId = request.questId)
            val agentResult = runToolCallingLlmLoop(
                config = request.llmConfig,
                systemPrompt = baseSystemPrompt,
                messages = request.messages,
                tools = playerA2UiToolDefinitions(sheet.spellPrepMode != "none"),
                onToolCall = { name, args -> runNamedTool(name, args) }
            )
            llmResult = agentResult
        } else {
            // Path C: Providers without tool loop configured (Gemini / Anthropic) — direct grounded answer
            val systemPrompt = buildSystemPrompt(sheet, targetAc, surfacesToEmit, executedToolSummaries, focusedQuestId = request.questId)
            llmResult = tryCallLlm(request.llmConfig, systemPrompt, request.messages)
        }

        // Offline fallback: if LLM failed and no explicit tool was already run, only build a deterministic card if the prompt clearly asked for one
        if (llmResult.text == null && surfacesToEmit.isEmpty()) {
            val lowerQuery = lastUserMessage.lowercase()
            when {
                lowerQuery.contains("best turn") || lowerQuery.contains("best action") || lowerQuery.contains("best move") || lowerQuery.contains("dpr") ->
                    runNamedTool("show_tactical_advisor", buildJsonObject { put("targetAc", targetAc) })
                lowerQuery.contains("stat") || lowerQuery.contains("armor class") || lowerQuery.contains("my ac") || lowerQuery.contains("save dc") ->
                    runNamedTool("show_stat_breakdown", buildJsonObject {})
                lowerQuery.contains("prepare") && sheet.spellPrepMode != "none" ->
                    runNamedTool("show_spell_prep_advisor", buildJsonObject {})
                lowerQuery.contains("quest") || lowerQuery.contains("objective") ->
                    runNamedTool("show_quest_advisor", buildJsonObject {})
                else -> buildRollHelperSurface(sheet, lastUserMessage, targetAc)?.let { surfacesToEmit.add(it) }
            }
        }

        // Stream the model's answer FIRST, then emit any A2UI cards it built right underneath (clean reading order, no layout jump!)
        emitEvent("TEXT_MESSAGE_START", buildJsonObject {
            put("type", "TEXT_MESSAGE_START")
            put("messageId", msgId)
            put("role", "assistant")
        }.toString())

        val llmText = llmResult.text
            ?: buildDeterministicTacticalNarrative(sheet, targetAc, surfacesToEmit, request.llmConfig, llmResult.error)

        val chunks = llmText.chunked(80)
        for (chunk in chunks) {
            emitEvent("TEXT_MESSAGE_CONTENT", buildJsonObject {
                put("type", "TEXT_MESSAGE_CONTENT")
                put("messageId", msgId)
                put("delta", chunk)
            }.toString())
        }

        emitEvent("TEXT_MESSAGE_END", buildJsonObject {
            put("type", "TEXT_MESSAGE_END")
            put("messageId", msgId)
        }.toString())

        for (surface in surfacesToEmit) {
            emitEvent("CUSTOM", buildJsonObject {
                put("type", "CUSTOM")
                put("name", "a2ui_surface")
                put("value", json.encodeToJsonElement(surface))
            }.toString())
        }

        emitEvent("RUN_FINISHED", buildJsonObject {
            put("type", "RUN_FINISHED")
            put("runId", runId)
        }.toString())
    }

    private fun playerA2UiToolDefinitions(hasSpellPrep: Boolean): JsonArray = buildJsonArray {
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "show_tactical_advisor")
                put("description", "Compute exact expected DPR and hit/save chances for all available weapons and spells against a target AC, and display the interactive Tactical Action Advisor A2UI card. Call ONLY when the player asks what their best attack, spell, or combat move is on their turn.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("targetAc", buildJsonObject {
                            put("type", "integer")
                            put("description", "Target Armor Class (e.g. 15)")
                        })
                    })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "show_roll_helper")
                put("description", "Display a 1-click Roll Helper A2UI card for a specific skill check, weapon attack, or spell (e.g. Stealth, Perception, Witch Bolt, Quarterstaff). Call ONLY when the player wants to roll or check a specific skill, weapon, or spell.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("targetName", buildJsonObject {
                            put("type", "string")
                            put("description", "Exact name of the skill, weapon, or spell to roll")
                        })
                        put("targetAcOrDc", buildJsonObject {
                            put("type", "integer")
                            put("description", "Optional target AC or DC")
                        })
                    })
                    put("required", buildJsonArray { add("targetName") })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "show_stat_breakdown")
                put("description", "Display the Stat Breakdown A2UI card showing exact AC formula, Initiative, Proficiency Bonus, and Spell Save DC. Call ONLY when the player asks how their stats, AC, or save DC are calculated.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {})
                })
            })
        })
        if (hasSpellPrep) {
            add(buildJsonObject {
                put("type", "function")
                put("function", buildJsonObject {
                    put("name", "show_spell_prep_advisor")
                    put("description", "Display the Spell Preparation Advisor A2UI card listing always-prepared spells and recommended spells to prepare. Call ONLY when the player asks which spells to prepare or swap.")
                    put("parameters", buildJsonObject {
                        put("type", "object")
                        put("properties", buildJsonObject {})
                    })
                })
            })
        }
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "show_quest_advisor")
                put("description", "Analyze active quests and display the Quest Strategy A2UI card with matched skill checks, utility spells, and suggested objectives. Call ONLY when the player asks about quests, clues, objectives, or session notes.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("queryOrNotes", buildJsonObject {
                            put("type", "string")
                            put("description", "Optional quest title or raw notes to analyze")
                        })
                    })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "lookup_srd_rule")
                put("description", "Look up exact 2024 D&D 5e SRD text and rules from the rules catalog for any spell, condition, feat, item, or species trait (including ones NOT on this character sheet). Read-only, displays no card.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("category", buildJsonObject {
                            put("type", "string")
                            put("enum", buildJsonArray {
                                add("spell")
                                add("condition")
                                add("feat")
                                add("item")
                                add("trait")
                                add("any")
                            })
                            put("description", "Category to search in the 2024 SRD catalog")
                        })
                        put("name", buildJsonObject {
                            put("type", "string")
                            put("description", "Name or partial name of the spell, condition, feat, item, or trait (e.g. 'Grappled', 'Counterspell', 'War Caster')")
                        })
                    })
                    put("required", buildJsonArray { add("name") })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "check_battle_map_reach")
                put("description", "Check live Battle Map distances, difficult terrain movement cost (2x), Speed/Dash reachability, Opportunity Attack risk from adjacent enemies, and which weapons/spells are in range. Read-only, displays no card.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("targetName", buildJsonObject {
                            put("type", "string")
                            put("description", "Optional enemy token name to inspect closely; omit to check all visible enemies")
                        })
                    })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "check_rest_and_recovery")
                put("description", "Check remaining Spell/Pact Slots, Hit Dice, Class/Species Resources, Charged Magic Items, and usable Consumables, plus exactly what recovers on a Short Rest vs Long Rest. Read-only, displays no card.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {})
                })
            })
        })
        add(searchDndWebToolDefinition())
    }

    private fun searchDndWebToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", "search_dnd_web")
            put("description", "Search external D&D 5e (2024 & 2014) sources — D&D Beyond, Open5e, Roll20, and official rules references — when lookup_srd_rule does not have an entry or when the user asks for D&D Beyond / non-SRD spells, feats, subclasses, monsters, or rulings. Read-only, displays no card.")
            put("parameters", buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("query", buildJsonObject {
                        put("type", "string")
                        put("description", "Search query, e.g. 'Silvery Barbs 5e', '2024 Rogue Nick weapon mastery', 'Hexblade Warlock'")
                    })
                    put("source", buildJsonObject {
                        put("type", "string")
                        put("enum", buildJsonArray {
                            add("all")
                            add("dndbeyond")
                            add("open5e")
                        })
                        put("description", "Preferred source filter ('dndbeyond' scopes web search to dndbeyond.com, 'open5e' queries Open5e 5e database, 'all' combines both)")
                    })
                    put("category", buildJsonObject {
                        put("type", "string")
                        put("enum", buildJsonArray {
                            add("any")
                            add("spell")
                            add("feat")
                            add("monster")
                            add("item")
                            add("rule")
                        })
                        put("description", "Optional D&D content category to narrow structured lookups")
                    })
                })
                put("required", buildJsonArray { add("query") })
            })
        })
    }

    private suspend fun executePlayerToolCall(
        toolName: String,
        args: JsonObject,
        sheet: ResolvedCharacterSheet,
        catalog: RulesCatalog,
        request: AgUiChatRequest,
        defaultTargetAc: Int,
        fallbackUserQuery: String
    ): Pair<A2UiSurfacePayload?, String> {
        return when (toolName) {
            "show_tactical_advisor" -> {
                val ac = args["targetAc"]?.jsonPrimitive?.intOrNull ?: defaultTargetAc
                val surf = buildTacticalAdvisorSurface(sheet, ac)
                surf to surf.data.toString()
            }
            "show_roll_helper" -> {
                val targetName = args["targetName"]?.jsonPrimitive?.contentOrNull ?: fallbackUserQuery
                val acOrDc = args["targetAcOrDc"]?.jsonPrimitive?.intOrNull ?: defaultTargetAc
                val surf = buildRollHelperSurface(sheet, targetName, acOrDc)
                if (surf != null) surf to surf.data.toString()
                else null to """{"found":false,"message":"No matching skill, weapon, or spell named '$targetName' on this character sheet."}"""
            }
            "show_stat_breakdown" -> {
                val surf = buildStatBreakdownSurface(sheet)
                surf to surf.data.toString()
            }
            "show_spell_prep_advisor" -> {
                if (sheet.spellPrepMode == "none") {
                    null to """{"spellPrepMode":"none","message":"This character does not prepare spells."}"""
                } else {
                    val surf = buildSpellPrepAdvisorSurface(sheet)
                    surf to surf.data.toString()
                }
            }
            "show_quest_advisor" -> {
                val notes = args["queryOrNotes"]?.jsonPrimitive?.contentOrNull
                val surf = buildQuestTacticalAdvisorSurface(
                    sheet = sheet,
                    questId = request.questId,
                    rawNotes = request.rawQuestNotes,
                    userQuery = notes ?: fallbackUserQuery
                )
                surf to surf.data.toString()
            }
            "lookup_srd_rule" -> {
                val category = args["category"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim() ?: "any"
                val nameQuery = args["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: fallbackUserQuery
                null to lookupSrdRuleJson(catalog, category, nameQuery)
            }
            "check_battle_map_reach" -> {
                val targetName = args["targetName"]?.jsonPrimitive?.contentOrNull?.trim()
                null to checkBattleMapReachJson(sheet, targetName)
            }
            "check_rest_and_recovery" -> {
                null to checkRestAndRecoveryJson(sheet, catalog)
            }
            "search_dnd_web" -> {
                val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim() ?: fallbackUserQuery
                val source = args["source"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim() ?: "all"
                val category = args["category"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim() ?: "any"
                null to searchDndWebJson(query, source, category, request.llmConfig)
            }
            else -> null to """{"error":"Unknown tool: $toolName"}"""
        }
    }

    private suspend fun searchDndWebJson(
        rawQuery: String,
        source: String,
        category: String,
        llmConfig: LlmConnectionConfig
    ): String {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            return """{"found":false,"message":"Provide a search query (e.g. spell, feat, subclass, monster, or 2024 rule)."}"""
        }

        val results = mutableListOf<JsonObject>()
        val providersUsed = mutableListOf<String>()
        val encodedQuery = query.encodeURLParameter()
        val dndBeyondSearchUrl = "https://www.dndbeyond.com/search?q=$encodedQuery"

        // Tier 1: Sanctioned Live Web Search APIs (Tavily, Brave Search, or Ollama Cloud Web Search)
        if (source != "open5e") {
            val tavilyKey = System.getenv("TAVILY_API_KEY")?.trim()?.takeIf { it.isNotBlank() }
                ?: System.getenv("WEB_SEARCH_API_KEY")?.trim()?.takeIf {
                    it.isNotBlank() && System.getenv("WEB_SEARCH_PROVIDER").equals("tavily", ignoreCase = true)
                }
            val braveKey = System.getenv("BRAVE_SEARCH_API_KEY")?.trim()?.takeIf { it.isNotBlank() }
                ?: System.getenv("WEB_SEARCH_API_KEY")?.trim()?.takeIf {
                    it.isNotBlank() && System.getenv("WEB_SEARCH_PROVIDER").equals("brave", ignoreCase = true)
                }
            val ollamaCloudKey = llmConfig.apiKey?.trim()?.takeIf {
                it.isNotBlank() && llmConfig.provider.equals("ollama-cloud", ignoreCase = true)
            } ?: System.getenv("OLLAMA_API_KEY")?.trim()?.takeIf { it.isNotBlank() }

            val webQuery = when (source) {
                "dndbeyond" -> "site:dndbeyond.com $query"
                else -> "dnd 5e $query"
            }

            if (tavilyKey != null) {
                try {
                    val domains = if (source == "dndbeyond") listOf("dndbeyond.com")
                    else listOf("dndbeyond.com", "roll20.net", "5esrd.com", "open5e.com")
                    val resp = httpClient.post("https://api.tavily.com/search") {
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject {
                            put("api_key", tavilyKey)
                            put("query", webQuery)
                            put("search_depth", "basic")
                            put("max_results", 4)
                            put("include_domains", buildJsonArray { domains.forEach { add(it) } })
                        }.toString())
                    }
                    if (resp.status.isSuccess()) {
                        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
                        val arr = root["results"]?.jsonArray ?: JsonArray(emptyList())
                        arr.take(4).forEach { el ->
                            val o = el.jsonObject
                            results.add(buildJsonObject {
                                put("source", "web:tavily")
                                put("title", o["title"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("url", o["url"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("snippet", (o["content"]?.jsonPrimitive?.contentOrNull ?: "").take(450))
                            })
                        }
                        if (arr.isNotEmpty()) providersUsed.add("tavily")
                    }
                } catch (_: Exception) { /* fall through cleanly */ }
            }

            if (results.isEmpty() && braveKey != null) {
                try {
                    val resp = httpClient.get("https://api.search.brave.com/res/v1/web/search") {
                        header("X-Subscription-Token", braveKey)
                        header(HttpHeaders.Accept, "application/json")
                        parameter("q", webQuery)
                        parameter("count", 4)
                    }
                    if (resp.status.isSuccess()) {
                        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
                        val arr = root["web"]?.jsonObject?.get("results")?.jsonArray ?: JsonArray(emptyList())
                        arr.take(4).forEach { el ->
                            val o = el.jsonObject
                            results.add(buildJsonObject {
                                put("source", "web:brave")
                                put("title", o["title"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("url", o["url"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("snippet", (o["description"]?.jsonPrimitive?.contentOrNull ?: "").take(450))
                            })
                        }
                        if (arr.isNotEmpty()) providersUsed.add("brave")
                    }
                } catch (_: Exception) { /* fall through cleanly */ }
            }

            if (results.isEmpty() && ollamaCloudKey != null) {
                try {
                    val resp = httpClient.post("https://ollama.com/api/web_search") {
                        header(HttpHeaders.Authorization, "Bearer $ollamaCloudKey")
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject {
                            put("query", webQuery)
                            put("max_results", 4)
                        }.toString())
                    }
                    if (resp.status.isSuccess()) {
                        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
                        val arr = root["results"]?.jsonArray ?: JsonArray(emptyList())
                        arr.take(4).forEach { el ->
                            val o = el.jsonObject
                            results.add(buildJsonObject {
                                put("source", "web:ollama-cloud")
                                put("title", o["title"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("url", o["url"]?.jsonPrimitive?.contentOrNull ?: "")
                                put("snippet", (o["content"]?.jsonPrimitive?.contentOrNull ?: "").take(450))
                            })
                        }
                        if (arr.isNotEmpty()) providersUsed.add("ollama-cloud")
                    }
                } catch (_: Exception) { /* fall through cleanly */ }
            }
        }

        // Tier 2: Open5e Public Structured 5e API (always free, zero-key, clean JSON)
        if (source == "open5e" || results.size < 3) {
            val open5eEndpoints = when (category) {
                "spell" -> listOf("spells")
                "feat" -> listOf("feats")
                "monster" -> listOf("monsters")
                "item" -> listOf("magicitems", "weapons", "armor")
                "rule" -> listOf("sections", "conditions")
                else -> listOf("spells", "feats", "monsters", "magicitems", "sections")
            }
            for (ep in open5eEndpoints) {
                if (results.size >= 6) break
                try {
                    val resp = httpClient.get("https://api.open5e.com/v1/$ep/") {
                        parameter("search", query)
                        parameter("limit", 2)
                    }
                    if (resp.status.isSuccess()) {
                        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
                        val arr = root["results"]?.jsonArray ?: JsonArray(emptyList())
                        arr.take(2).forEach { el ->
                            val o = el.jsonObject
                            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                            val slug = o["slug"]?.jsonPrimitive?.contentOrNull ?: ""
                            val doc = o["document__title"]?.jsonPrimitive?.contentOrNull ?: "Open5e"
                            val snippet = when (ep) {
                                "spells" -> buildString {
                                    val lvl = o["level"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val school = o["school"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val ct = o["casting_time"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val rng = o["range"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val dur = o["duration"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val conc = o["concentration"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val desc = o["desc"]?.jsonPrimitive?.contentOrNull ?: ""
                                    append("$lvl $school | Cast: $ct | Range: $rng | Duration: $dur${if (conc == "yes") " (Conc.)" else ""}. ")
                                    append(desc.replace(Regex("\\s+"), " ").take(360))
                                }
                                "monsters" -> buildString {
                                    val cr = o["challenge_rating"]?.jsonPrimitive?.contentOrNull ?: "?"
                                    val type = o["type"]?.jsonPrimitive?.contentOrNull ?: ""
                                    val ac = o["armor_class"]?.jsonPrimitive?.contentOrNull ?: "?"
                                    val hp = o["hit_points"]?.jsonPrimitive?.contentOrNull ?: "?"
                                    val size = o["size"]?.jsonPrimitive?.contentOrNull ?: ""
                                    append("$size $type | CR $cr | AC $ac | HP $hp")
                                }
                                else -> (o["desc"]?.jsonPrimitive?.contentOrNull ?: o["prerequisite"]?.jsonPrimitive?.contentOrNull ?: "")
                                    .replace(Regex("\\s+"), " ")
                                    .take(400)
                            }
                            results.add(buildJsonObject {
                                put("source", "open5e:$ep ($doc)")
                                put("title", name)
                                put("url", if (slug.isNotBlank()) "https://open5e.com/$ep/$slug" else "https://open5e.com/$ep/")
                                put("snippet", snippet)
                            })
                        }
                        if (arr.isNotEmpty() && !providersUsed.contains("open5e")) providersUsed.add("open5e")
                    }
                } catch (_: Exception) { /* continue to next endpoint */ }
            }
        }

        // Tier 3: Zero-key DuckDuckGo Instant Answer JSON API fallback if nothing returned yet
        if (results.isEmpty()) {
            try {
                val resp = httpClient.get("https://api.duckduckgo.com/") {
                    parameter("q", "dnd 5e $query")
                    parameter("format", "json")
                    parameter("no_html", "1")
                    parameter("skip_disambig", "1")
                }
                if (resp.status.isSuccess()) {
                    val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
                    val abs = root["AbstractText"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    val absUrl = root["AbstractURL"]?.jsonPrimitive?.contentOrNull ?: ""
                    val heading = root["Heading"]?.jsonPrimitive?.contentOrNull ?: query
                    if (abs != null) {
                        results.add(buildJsonObject {
                            put("source", "web:duckduckgo")
                            put("title", heading)
                            put("url", absUrl)
                            put("snippet", abs.take(450))
                        })
                        providersUsed.add("duckduckgo")
                    }
                }
            } catch (_: Exception) { /* ignore network errors cleanly */ }
        }

        return buildJsonObject {
            put("found", results.isNotEmpty())
            put("query", query)
            put("sourceFilter", source)
            put("providersUsed", buildJsonArray { providersUsed.forEach { add(it) } })
            put("dndBeyondReferenceUrl", dndBeyondSearchUrl)
            put("results", buildJsonArray { results.take(5).forEach { add(it) } })
            if (results.isEmpty()) {
                put("hint", "No live web snippet returned. Set TAVILY_API_KEY, BRAVE_SEARCH_API_KEY, or use Ollama Cloud to enable direct D&D Beyond web search results, or open dndBeyondReferenceUrl directly.")
            }
        }.toString()
    }

    private fun lookupSrdRuleJson(catalog: RulesCatalog, category: String, query: String): String {
        val q = query.lowercase().trim()
        if (q.isBlank()) return """{"found":false,"message":"Provide a spell, condition, feat, item, or trait name to look up."}"""

        fun matchScore(id: String, name: String): Int {
            val nl = name.lowercase()
            val il = id.lowercase()
            return when {
                nl == q || il == q -> 100
                nl.startsWith(q) -> 80
                nl.contains(q) || il.contains(q) -> 60
                q.contains(nl) && nl.length >= 4 -> 40
                else -> 0
            }
        }

        val matches = mutableListOf<Pair<Int, JsonObject>>()

        if (category in setOf("any", "spell", "spells")) {
            catalog.spells.forEach { sp ->
                val sc = matchScore(sp.id, sp.name)
                if (sc > 0) {
                    val dur = sp.duration
                    val durStr = when {
                        dur?.value != null && !dur.unit.isNullOrBlank() -> "${dur.value} ${dur.unit}"
                        else -> dur?.type ?: "instant"
                    }
                    val comps = sp.components?.let { c ->
                        buildList {
                            if (c.v) add("V")
                            if (c.s) add("S")
                            if (c.m) add("M${c.material_description?.let { " ($it)" } ?: ""}")
                        }.joinToString(", ")
                    } ?: "—"
                    matches.add(sc to buildJsonObject {
                        put("category", "spell")
                        put("id", sp.id)
                        put("name", sp.name)
                        put("level", sp.level)
                        put("school", sp.school)
                        put("castingTime", sp.castingTime)
                        put("range", sp.range)
                        put("components", comps)
                        put("duration", durStr)
                        put("isConcentration", sp.isConcentration)
                        put("isRitual", sp.isRitual)
                        put("classes", buildJsonArray { sp.classes.forEach { add(it) } })
                        put("description", sp.description.take(900))
                    })
                }
            }
        }

        if (category in setOf("any", "condition", "conditions")) {
            catalog.conditions.forEach { cond ->
                val sc = matchScore(cond.id, cond.name)
                if (sc > 0) {
                    matches.add(sc to buildJsonObject {
                        put("category", "condition")
                        put("id", cond.id)
                        put("name", cond.name)
                        put("description", cond.description.take(900))
                    })
                }
            }
        }

        if (category in setOf("any", "feat", "feats")) {
            catalog.feats.forEach { feat ->
                val sc = matchScore(feat.id, feat.name)
                if (sc > 0) {
                    matches.add(sc to buildJsonObject {
                        put("category", "feat")
                        put("id", feat.id)
                        put("name", feat.name)
                        put("featCategory", feat.category)
                        feat.prerequisites?.let { put("prerequisites", it) }
                        put("description", feat.description.take(900))
                    })
                }
            }
        }

        if (category in setOf("any", "item", "items")) {
            catalog.items.forEach { item ->
                val sc = maxOf(matchScore(item.id, item.name), item.trueName?.let { matchScore(item.id, it) } ?: 0)
                if (sc > 0) {
                    matches.add(sc to buildJsonObject {
                        put("category", "item")
                        put("id", item.id)
                        put("name", item.trueName ?: item.name)
                        put("type", item.type)
                        put("rarity", item.rarity)
                        put("cost", "${item.costAmount} ${item.costCurrency}")
                        item.damageDice?.let { put("damage", "$it ${item.damageType ?: ""}".trim()) }
                        item.armorClass?.let { put("armorClass", it) }
                        put("requiresAttunement", item.requiresAttunement)
                        item.usesMax?.let { put("usesMax", it) }
                        put("badges", buildJsonArray { buildItemEngineBadges(item).forEach { add(it) } })
                        put("description", (item.trueEffect ?: item.description ?: "").take(800))
                    })
                }
            }
        }

        if (category in setOf("any", "trait", "traits")) {
            catalog.traits.forEach { tr ->
                val sc = matchScore(tr.id, tr.name)
                if (sc > 0) {
                    matches.add(sc to buildJsonObject {
                        put("category", "trait")
                        put("id", tr.id)
                        put("name", tr.name)
                        tr.race?.let { put("species", it) }
                        put("description", tr.description.take(900))
                    })
                }
            }
        }

        val top = matches.sortedByDescending { it.first }.take(2).map { it.second }
        if (top.isEmpty()) {
            return buildJsonObject {
                put("found", false)
                put("query", query)
                put("category", category)
                put("message", "No exact 2024 SRD entry found for '$query' in category '$category'.")
            }.toString()
        }
        return buildJsonObject {
            put("found", true)
            put("matches", JsonArray(top))
        }.toString()
    }

    private fun parseActionRangeFt(rangeStr: String): Pair<Int, Int?> {
        val lower = rangeStr.lowercase().trim()
        if (lower.startsWith("self")) return 0 to null
        if (lower.startsWith("touch")) return 5 to null
        val slash = Regex("""(\d+)\s*/\s*(\d+)""").find(lower)
        if (slash != null) {
            return (slash.groupValues[1].toIntOrNull() ?: 5) to slash.groupValues[2].toIntOrNull()
        }
        val single = Regex("""(\d+)""").find(lower)
        if (single != null) {
            return (single.groupValues[1].toIntOrNull() ?: 5) to null
        }
        return 5 to null
    }

    private fun checkBattleMapReachJson(sheet: ResolvedCharacterSheet, targetName: String?): String {
        val mapState = try {
            repo.getBattleMapState()
        } catch (e: Exception) {
            return """{"onMap":false,"message":"Battle map unavailable: ${e.message}"}"""
        }
        val scene = mapState.activeScene
        val myToken = scene.tokens.find { it.characterId == sheet.character.id }
            ?: return buildJsonObject {
                put("onMap", false)
                put("sceneTitle", scene.title)
                put("message", "${sheet.character.name} does not have a token placed on the active battle map '${scene.title}'.")
            }.toString()

        val speedFt = sheet.combatStats.speed
        val dashSpeedFt = speedFt * 2
        val difficultShapes = scene.shapes.filter {
            it.type == "terrain_difficult" || it.type == "terrain_water"
        }

        fun isPointInDifficultTerrain(x: Double, y: Double): Boolean {
            return difficultShapes.any { sh ->
                when {
                    sh.radiusFt != null && sh.radiusFt!! > 0.0 -> {
                        val dx = x - sh.xFt
                        val dy = y - sh.yFt
                        (dx * dx + dy * dy) <= (sh.radiusFt!! * sh.radiusFt!!)
                    }
                    sh.widthFt != null && sh.heightFt != null -> {
                        val minX = kotlin.math.min(sh.xFt, sh.xFt + sh.widthFt!!)
                        val maxX = kotlin.math.max(sh.xFt, sh.xFt + sh.widthFt!!)
                        val minY = kotlin.math.min(sh.yFt, sh.yFt + sh.heightFt!!)
                        val maxY = kotlin.math.max(sh.yFt, sh.yFt + sh.heightFt!!)
                        x in minX..maxX && y in minY..maxY
                    }
                    else -> false
                }
            }
        }

        fun gridDistanceFt(ax: Double, ay: Double, bx: Double, by: Double): Int {
            val dxCells = kotlin.math.abs(bx - ax) / 5.0
            val dyCells = kotlin.math.abs(by - ay) / 5.0
            val diag = kotlin.math.min(dxCells, dyCells)
            val straight = kotlin.math.max(dxCells, dyCells) - diag
            return if (scene.diagonalRule == "5-10-5") {
                ((straight + kotlin.math.floor(diag * 1.5)) * 5.0).roundToInt()
            } else {
                ((straight + diag) * 5.0).roundToInt()
            }
        }

        val allLivingEnemies = scene.tokens.filter {
            it.tokenType == "enemy" && !it.isHidden && it.state != "dead"
        }
        val adjacentEnemies = allLivingEnemies.filter {
            gridDistanceFt(myToken.xFt, myToken.yFt, it.xFt, it.yFt) <= 5
        }
        val targets = if (!targetName.isNullOrBlank()) {
            val filtered = allLivingEnemies.filter {
                it.name.contains(targetName, ignoreCase = true) || it.label.contains(targetName, ignoreCase = true)
            }
            if (filtered.isNotEmpty()) filtered else allLivingEnemies
        } else {
            allLivingEnemies
        }

        val targetDetails = targets.sortedBy { gridDistanceFt(myToken.xFt, myToken.yFt, it.xFt, it.yFt) }.map { en ->
            val straightDistFt = gridDistanceFt(myToken.xFt, myToken.yFt, en.xFt, en.yFt)
            // Sample 10 segments along path to estimate difficult terrain movement penalty (2x cost)
            var difficultSamples = 0
            val samples = 10
            for (s in 1..samples) {
                val t = s.toDouble() / samples.toDouble()
                val sx = myToken.xFt + (en.xFt - myToken.xFt) * t
                val sy = myToken.yFt + (en.yFt - myToken.yFt) * t
                if (isPointInDifficultTerrain(sx, sy)) difficultSamples++
            }
            val difficultPenaltyFt = (((straightDistFt * difficultSamples) / samples) / 5) * 5
            val moveToMeleeFt = (straightDistFt - 5).coerceAtLeast(0)
            val effectiveMoveToMeleeFt = if (moveToMeleeFt == 0) 0 else moveToMeleeFt + difficultPenaltyFt

            val actionsInRangeNow = sheet.actions.filter { atk ->
                val (norm, longR) = parseActionRangeFt(atk.range)
                val maxR = longR ?: norm
                straightDistFt <= maxR && maxR > 0
            }.map { atk ->
                val (norm, longR) = parseActionRangeFt(atk.range)
                if (longR != null && straightDistFt > norm) "${atk.name} (Long Range - Disadvantage)" else atk.name
            }

            buildJsonObject {
                put("name", en.name)
                put("state", en.state)
                put("size", en.sizeCategory)
                put("distanceFt", straightDistFt)
                put("crossesDifficultTerrain", difficultSamples > 0)
                put("movementNeededForMeleeFt", effectiveMoveToMeleeFt)
                put("canReachMeleeWithSpeed", effectiveMoveToMeleeFt <= speedFt)
                put("canReachMeleeWithDash", effectiveMoveToMeleeFt <= dashSpeedFt)
                put("inRangeActionsRightNow", buildJsonArray { actionsInRangeNow.take(8).forEach { add(it) } })
                if (en.conditions.isNotEmpty()) {
                    put("conditions", buildJsonArray { en.conditions.forEach { add(it) } })
                }
            }
        }

        return buildJsonObject {
            put("onMap", true)
            put("sceneTitle", scene.title)
            put("diagonalRule", scene.diagonalRule)
            put("yourPosition", "(${myToken.xFt.toInt()}ft, ${myToken.yFt.toInt()}ft)")
            put("speedFt", speedFt)
            put("dashSpeedFt", dashSpeedFt)
            put("opportunityAttackRisk", adjacentEnemies.isNotEmpty())
            put("adjacentEnemiesWithin5Ft", buildJsonArray { adjacentEnemies.forEach { add(it.name) } })
            put("targets", JsonArray(targetDetails))
        }.toString()
    }

    private fun checkRestAndRecoveryJson(sheet: ResolvedCharacterSheet, catalog: RulesCatalog): String {
        val ch = sheet.character
        val primaryClassId = ch.classes?.firstOrNull()?.classId
        val hitDieFaces = catalog.classes.find { it.id == primaryClassId }?.hitDie ?: 8

        val spellSlotsObj = buildJsonArray {
            (1..9).forEach { lvl ->
                val maxS = sheet.spellSlots.slots.getOrElse(lvl) { 0 }
                if (maxS > 0) {
                    val used = ch.usedSpellSlots?.get(lvl) ?: 0
                    val rem = (maxS - used).coerceAtLeast(0)
                    add(buildJsonObject {
                        put("level", lvl)
                        put("remaining", rem)
                        put("max", maxS)
                        put("recoversOn", "long_rest")
                    })
                }
            }
        }

        val shortRestRecovers = mutableListOf<String>()
        val longRestRecovers = mutableListOf<String>()

        if (ch.hpCurrent < ch.hpMax) {
            shortRestRecovers.add("Spend up to ${ch.hitDiceCurrent} Hit Dice (d$hitDieFaces + CON mod each) to heal")
            longRestRecovers.add("Restore full HP (${ch.hpCurrent}/${ch.hpMax} -> ${ch.hpMax}/${ch.hpMax})")
        }
        val spentHitDice = (ch.hitDiceMax - ch.hitDiceCurrent).coerceAtLeast(0)
        if (spentHitDice > 0) {
            // 2024 PHB: Long Rest restores ALL spent Hit Dice
            longRestRecovers.add("Restore all $spentHitDice spent Hit Dice (${ch.hitDiceCurrent}/${ch.hitDiceMax} -> ${ch.hitDiceMax}/${ch.hitDiceMax})")
        }

        if (sheet.spellSlots.pactSlots > 0) {
            val pactRem = (sheet.spellSlots.pactSlots - ch.usedPactSlots).coerceAtLeast(0)
            if (ch.usedPactSlots > 0) {
                shortRestRecovers.add("Pact Magic Slots (Lv ${sheet.spellSlots.pactSlotLevel}): $pactRem/${sheet.spellSlots.pactSlots} -> full")
                longRestRecovers.add("Pact Magic Slots (Lv ${sheet.spellSlots.pactSlotLevel}): full")
            }
        }

        val totalSpentSpellSlots = (1..9).sumOf { lvl ->
            val maxS = sheet.spellSlots.slots.getOrElse(lvl) { 0 }
            val used = ch.usedSpellSlots?.get(lvl) ?: 0
            used.coerceAtMost(maxS)
        }
        if (totalSpentSpellSlots > 0) {
            longRestRecovers.add("All $totalSpentSpellSlots expended Spell Slots")
        }

        val resourcesArr = buildJsonArray {
            sheet.trackedResources.forEach { tr ->
                val rem = (tr.max - tr.used).coerceAtLeast(0)
                val recOn = tr.resource.rechargeOn.lowercase()
                add(buildJsonObject {
                    put("name", tr.resource.name)
                    put("remaining", rem)
                    put("max", tr.max)
                    put("rechargeOn", recOn)
                    put("partialShortRestRecovery", tr.resource.partialShortRestRecovery)
                })
                if (tr.used > 0) {
                    if (recOn == "short") {
                        shortRestRecovers.add("${tr.resource.name} ($rem/${tr.max} -> ${tr.max}/${tr.max})")
                    } else if (tr.resource.partialShortRestRecovery > 0) {
                        val afterSr = (rem + tr.resource.partialShortRestRecovery).coerceAtMost(tr.max)
                        shortRestRecovers.add("${tr.resource.name}: +${tr.resource.partialShortRestRecovery} ($rem/${tr.max} -> $afterSr/${tr.max})")
                    }
                    longRestRecovers.add("${tr.resource.name} ($rem/${tr.max} -> ${tr.max}/${tr.max})")
                }
            }
        }

        val chargedItemsArr = buildJsonArray {
            sheet.inventoryItems.filter { it.item.usesMax != null && it.item.usesMax!! > 0 }.forEach { inv ->
                val maxU = inv.item.usesMax!!
                val curU = inv.currentUses ?: inv.item.uses ?: maxU
                val rule = inv.item.mechanics?.rechargeRule ?: "dawn"
                val dice = inv.item.mechanics?.rechargeDice ?: "all"
                val label = inv.item.trueName ?: inv.item.name
                add(buildJsonObject {
                    put("name", label)
                    put("chargesRemaining", curU)
                    put("chargesMax", maxU)
                    put("rechargeRule", rule)
                    put("rechargeDice", dice)
                })
                if (curU < maxU) {
                    if (rule == "short_rest") shortRestRecovers.add("$label ($curU/$maxU, recharges $dice)")
                    if (rule in setOf("long_rest", "dawn", "short_rest")) longRestRecovers.add("$label ($curU/$maxU, recharges $dice on $rule)")
                }
            }
        }

        val consumablesArr = buildJsonArray {
            sheet.inventoryItems.filter {
                it.item.category == "consumable" || (it.item.mechanics?.onUseEffects?.isNotEmpty() == true)
            }.forEach { inv ->
                val effects = inv.item.mechanics?.onUseEffects?.mapNotNull { e -> e.summary ?: "${e.kind} ${e.dice ?: e.flatAmount ?: ""}".trim() } ?: emptyList()
                add(buildJsonObject {
                    put("name", if (inv.isIdentified) (inv.item.trueName ?: inv.item.name) else inv.item.name)
                    put("quantity", inv.quantity)
                    put("identified", inv.isIdentified)
                    put("effects", buildJsonArray { effects.forEach { add(it) } })
                })
            }
        }

        return buildJsonObject {
            put("hp", "${ch.hpCurrent}/${ch.hpMax}")
            put("tempHp", ch.tempHp)
            put("hitDice", "${ch.hitDiceCurrent}/${ch.hitDiceMax} (d$hitDieFaces)")
            put("exhaustion", ch.exhaustion)
            put("spellSlots", spellSlotsObj)
            if (sheet.spellSlots.pactSlots > 0) {
                put("pactSlots", "${(sheet.spellSlots.pactSlots - ch.usedPactSlots).coerceAtLeast(0)}/${sheet.spellSlots.pactSlots} (Lv ${sheet.spellSlots.pactSlotLevel})")
            }
            put("resources", resourcesArr)
            put("chargedItems", chargedItemsArr)
            put("consumables", consumablesArr)
            put("shortRestRecovers", buildJsonArray { shortRestRecovers.forEach { add(it) } })
            put("longRestRecovers", buildJsonArray { longRestRecovers.forEach { add(it) } })
        }.toString()
    }

    private suspend fun runToolCallingLlmLoop(
        config: LlmConnectionConfig,
        systemPrompt: String,
        messages: List<AgUiChatMessage>,
        tools: JsonArray,
        onToolCall: suspend (toolName: String, args: JsonObject) -> String
    ): LlmCallResult {
        val cleanUrl = normalizeBaseUrl(config.baseUrl)
        val provider = config.provider.lowercase()
        val isLocalOllama = provider == "ollama"
        val isOllamaCloud = provider == "ollama-cloud"
        val isOllama = isLocalOllama || isOllamaCloud

        return try {
            var modelToUse = config.model.trim().ifBlank { if (isOllamaCloud) "gpt-oss:120b" else "qwen3.5:0.8b" }
            if (isLocalOllama) {
                val discovered = discoverModels("ollama", cleanUrl, null)
                if (discovered.reachable && discovered.models.isNotEmpty() && modelToUse !in discovered.models) {
                    modelToUse = discovered.models.firstOrNull {
                        !it.contains("embed", ignoreCase = true) && !it.endsWith(":cloud", ignoreCase = true)
                    } ?: discovered.models.firstOrNull {
                        !it.contains("embed", ignoreCase = true)
                    } ?: discovered.models.first()
                }
            } else if (provider in listOf("ollama-cloud", "openai", "openrouter") && config.apiKey.isNullOrBlank()) {
                return LlmCallResult(error = "No API key configured for ${config.provider}.")
            }

            val cloudOllamaBase = if (cleanUrl.contains("localhost") || cleanUrl.contains("127.0.0.1")) {
                "https://ollama.com"
            } else {
                cleanUrl.removeSuffix("/api").removeSuffix("/v1")
            }

            val endpoint = when (provider) {
                "ollama" -> "$cleanUrl/api/chat"
                "ollama-cloud" -> "$cloudOllamaBase/api/chat"
                "openai" -> "https://api.openai.com/v1/chat/completions"
                "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
                else -> if (cleanUrl.endsWith("/v1")) "$cleanUrl/chat/completions" else "$cleanUrl/v1/chat/completions"
            }

            val conversation = mutableListOf<JsonObject>()
            conversation.add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
            messages.forEach { m ->
                conversation.add(buildJsonObject {
                    put("role", m.role)
                    put("content", m.content)
                })
            }

            suspend fun postChat(includeTools: Boolean): Pair<JsonObject?, String?> {
                val reqBody = buildJsonObject {
                    put("model", modelToUse)
                    put("stream", false)
                    if (isLocalOllama) {
                        put("think", false)
                        put("options", buildJsonObject {
                            put("num_ctx", 12288)
                            put("num_predict", 2048)
                            put("temperature", 0.3)
                        })
                    }
                    if (includeTools && tools.isNotEmpty()) {
                        put("tools", tools)
                    }
                    put("messages", JsonArray(conversation))
                }
                val resp = httpClient.post(endpoint) {
                    contentType(ContentType.Application.Json)
                    if (!isLocalOllama && !config.apiKey.isNullOrBlank()) {
                        header(HttpHeaders.Authorization, "Bearer ${config.apiKey}")
                    }
                    setBody(reqBody.toString())
                }
                val rawBody = resp.bodyAsText()
                if (!resp.status.isSuccess()) {
                    return null to "HTTP ${resp.status.value}: ${rawBody.take(160)}"
                }
                return json.parseToJsonElement(rawBody).jsonObject to null
            }

            // Round 1: Let the model decide whether to call A2UI tools or answer directly
            val (firstResp, firstErr) = postChat(includeTools = true)
            if (firstResp == null) {
                return LlmCallResult(error = firstErr ?: "Empty LLM response")
            }

            val firstMsg = if (isOllama) {
                firstResp["message"]?.jsonObject
            } else {
                firstResp["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            } ?: return LlmCallResult(error = "Malformed LLM message response")

            val toolCalls = firstMsg["tool_calls"]?.jsonArray
            val prefix = when {
                isLocalOllama -> "*(Connected to Local Ollama model `$modelToUse` at `$cleanUrl` — 0 paid cloud tokens)*\n\n"
                isOllamaCloud -> "*(Connected to Ollama Cloud model `$modelToUse`)*\n\n"
                else -> ""
            }

            if (toolCalls == null || toolCalls.isEmpty()) {
                val directText = firstMsg["content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: firstMsg["thinking"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                return if (directText != null) {
                    LlmCallResult(text = "$prefix$directText")
                } else {
                    LlmCallResult(error = "Model returned an empty reply.")
                }
            }

            // Execute each tool the model chose to call and feed verified KMP results back to the model
            conversation.add(firstMsg)
            for (tcElem in toolCalls.take(3)) {
                val tcObj = tcElem.jsonObject
                val tcId = tcObj["id"]?.jsonPrimitive?.contentOrNull ?: "call-${System.currentTimeMillis() % 10000}"
                val fnObj = tcObj["function"]?.jsonObject ?: continue
                val fnName = fnObj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                val rawArgs = fnObj["arguments"]
                val parsedArgs: JsonObject = when (rawArgs) {
                    is JsonObject -> rawArgs
                    is JsonPrimitive -> runCatching { json.parseToJsonElement(rawArgs.content).jsonObject }.getOrDefault(buildJsonObject {})
                    else -> buildJsonObject {}
                }
                val toolResultJson = onToolCall(fnName, parsedArgs)
                conversation.add(buildJsonObject {
                    put("role", "tool")
                    if (!isOllama) put("tool_call_id", tcId)
                    put("name", fnName)
                    put("content", toolResultJson)
                })
            }

            // Round 2: Model writes its grounded explanation using the exact verified KMP tool outputs
            val (finalResp, finalErr) = postChat(includeTools = false)
            if (finalResp == null) {
                return LlmCallResult(error = finalErr ?: "Tool follow-up failed")
            }
            val finalMsg = if (isOllama) {
                finalResp["message"]?.jsonObject
            } else {
                finalResp["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            }
            val finalText = finalMsg?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: finalMsg?.get("thinking")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

            if (finalText != null) {
                LlmCallResult(text = "$prefix$finalText")
            } else {
                LlmCallResult(error = "Model returned an empty follow-up after tool execution.")
            }
        } catch (e: Exception) {
            println("[KoogCoPilotService] Tool-calling loop failed ($provider @ $cleanUrl): ${e::class.simpleName}: ${e.message}")
            LlmCallResult(error = "${e::class.simpleName}: ${e.message ?: "Request failed"}")
        }
    }

    private fun buildSystemPrompt(
        sheet: ResolvedCharacterSheet,
        targetAc: Int,
        surfaces: List<A2UiSurfacePayload>,
        toolSummaries: List<String> = emptyList(),
        allowToolCalling: Boolean = false,
        focusedQuestId: Int? = null
    ): String {
        val abilitiesSummary = sheet.abilityScores.joinToString(", ") {
            "${it.ability.uppercase()} ${it.effectiveValue} (${if (it.modifier >= 0) "+${it.modifier}" else "${it.modifier}"})"
        }
        val attacksSummary = sheet.actions.joinToString("\n") { atk ->
            val levelTag = when {
                atk.actionCategory == "cantrip" -> "Cantrip"
                atk.spellLevel != null && atk.spellLevel!! > 0 -> "Level ${atk.spellLevel} Spell"
                else -> atk.actionCategory.replaceFirstChar { it.uppercase() }
            }
            val hitOrSave = when {
                atk.saveAbility != null && atk.saveDC != null ->
                    "DC ${atk.saveDC} ${atk.saveAbility} Save${if (atk.saveHalfDamage) " (half on save)" else ""}"
                atk.toHitBonus != null ->
                    "${if (atk.toHitBonus!! >= 0) "+${atk.toHitBonus}" else "${atk.toHitBonus}"} to hit"
                else -> "Auto-hit / Utility"
            }
            val dmgText = when {
                !atk.baseDamageDice.isNullOrBlank() -> {
                    val bonusStr = when {
                        atk.damageBonus > 0 -> "+${atk.damageBonus}"
                        atk.damageBonus < 0 -> "${atk.damageBonus}"
                        else -> ""
                    }
                    "${atk.baseDamageDice}$bonusStr ${atk.damageType ?: ""}".trim()
                }
                !atk.healingDice.isNullOrBlank() -> {
                    val bonusStr = if (atk.healingBonus > 0) "+${atk.healingBonus}" else ""
                    "Heals ${atk.healingDice}$bonusStr"
                }
                else -> "Special effect"
            }
            val flags = buildList {
                if (atk.isConcentration) add("REQUIRES CONCENTRATION")
                if (atk.isRitual) add("Ritual")
                add(atk.castingTime)
                add("Range: ${atk.range}")
            }.joinToString(", ")
            val ridersText = if (atk.eligibleRiders.isNotEmpty()) {
                " | Riders: ${atk.eligibleRiders.joinToString { r -> "${r.name} (${r.dice ?: r.diceFormula ?: r.formula ?: ""})" }}"
            } else ""
            "- ${atk.name} [$levelTag | $flags]: $hitOrSave | $dmgText$ridersText"
        }

        val spellSlotsSummary = (1..9).mapNotNull { lvl ->
            val maxSlots = sheet.spellSlots.slots.getOrElse(lvl) { 0 }
            if (maxSlots <= 0) null
            else {
                val used = sheet.character.usedSpellSlots?.get(lvl) ?: 0
                "Lv$lvl: ${(maxSlots - used).coerceAtLeast(0)}/$maxSlots"
            }
        }.joinToString(", ")

        val preparedSpellsSummary = sheet.knownSpells
            .filter { it.spell.level == 0 || it.prepared || it.alwaysPrepared }
            .joinToString("\n") { ks ->
                val sp = ks.spell
                val dur = sp.duration
                val durStr = when {
                    dur?.value != null && !dur.unit.isNullOrBlank() -> "${dur.value} ${dur.unit}"
                    else -> dur?.type ?: "instant"
                }
                val concFlag = if (sp.isConcentration) "CONCENTRATION: YES" else "Concentration: No"
                val lvlStr = if (sp.level == 0) "Cantrip" else "Lv ${sp.level}"
                val shortDesc = sp.description.replace(Regex("\\s+"), " ").take(130)
                "- ${sp.name} ($lvlStr ${sp.school} | ${sp.castingTime} | Range ${sp.range} | Duration: $durStr | $concFlag): $shortDesc"
            }

        val equippedGearSummary = sheet.inventoryItems
            .filter { it.equipped && it.isIdentified }
            .joinToString("\n") { inv ->
                val it = inv.item
                val extra = buildList {
                    if (it.armorClass != null) add("AC ${it.armorClass}")
                    if (!it.damageDice.isNullOrBlank()) add("${it.damageDice} ${it.damageType ?: ""}".trim())
                    if (it.usesMax != null && it.usesMax!! > 0) add("Charges: ${inv.currentUses ?: it.uses ?: it.usesMax}/${it.usesMax}")
                    it.mechanics?.extraDamage?.forEach { ed -> add("+${ed.dice} ${ed.damageType}") }
                    it.mechanics?.resistances?.takeIf { r -> r.isNotEmpty() }?.let { r -> add("Resist: ${r.joinToString()}") }
                    it.mechanics?.advantageOn?.takeIf { a -> a.isNotEmpty() }?.let { a -> add("Adv: ${a.joinToString()}") }
                    if (it.isCursed) add("CURSED")
                }.joinToString(" • ")
                "- ${it.trueName ?: it.name} (${it.type})${if (extra.isNotBlank()) ": $extra" else ""}"
            }
        val resourcesSummary = sheet.trackedResources.joinToString(", ") {
            "${it.resource.name}: ${it.max - it.used}/${it.max}"
        }
        val recentLogSummary = (sheet.character.events ?: emptyArray()).take(5).joinToString("\n") {
            "- [${it.eventType}] ${it.title}: ${it.summary}"
        }
        val condSummary = sheet.activeConditions.joinToString(", ") { it.condition.name }
        val mapDistancesSummary = try {
            val mapState = repo.getBattleMapState()
            val scene = mapState.activeScene
            val myToken = scene.tokens.find { it.characterId == sheet.character.id && it.tokenType == "player" }
            if (myToken != null) {
                val visibleEnemies = scene.tokens.filter {
                    it.tokenType == "enemy" && !it.isHidden && it.state != "dead"
                }
                if (visibleEnemies.isNotEmpty()) {
                    "Scene '${scene.title}' (${scene.widthFt}x${scene.heightFt} ft, ${scene.diagonalRule} diagonals) — Your Position: (${myToken.xFt.toInt()}ft, ${myToken.yFt.toInt()}ft)\n" +
                        visibleEnemies.joinToString("\n") { en ->
                            val dxCells = kotlin.math.abs(en.xFt - myToken.xFt) / 5.0
                            val dyCells = kotlin.math.abs(en.yFt - myToken.yFt) / 5.0
                            val diag = kotlin.math.min(dxCells, dyCells)
                            val straight = kotlin.math.max(dxCells, dyCells) - diag
                            val distFt = if (scene.diagonalRule == "5-10-5") {
                                ((straight + kotlin.math.floor(diag * 1.5)) * 5.0).roundToInt()
                            } else {
                                ((straight + diag) * 5.0).roundToInt()
                            }
                            "- ${en.name} (${en.sizeCategory}, ${en.state.uppercase()}, AC ${en.ac}): ${distFt} ft. away"
                        }
                } else "On Map '${scene.title}' (No visible living enemy tokens)"
            } else "Character token not placed on active map."
        } catch (_: Exception) {
            "Battle map unavailable."
        }
        val allQuests = sheet.character.quests ?: emptyArray()
        val focusedQuest = focusedQuestId?.let { qid -> allQuests.find { it.id == qid } }
        val focusedQuestSummary = focusedQuest?.let { q ->
            val objs = q.objectives.sortedBy { it.order }.joinToString("\n") { o ->
                "  - ${if (o.isCompleted) "[DONE]" else "[OPEN]"} ${o.description}"
            }
            val recentLogs = q.logs.take(8).joinToString("\n") { l -> "  - ${l.content}" }
            buildString {
                appendLine("FOCUSED QUEST CURRENTLY OPEN BY THE PLAYER:")
                appendLine("- Title: ${q.title} [${q.category.uppercase()} | Status: ${q.status}]")
                appendLine("- Giver: ${q.giver ?: "Unknown"} | Location: ${q.location ?: "Unknown"} | Rewards: +${q.rewardXp} XP / +${q.rewardGp} GP${q.rewardNotes?.let { " ($it)" } ?: ""}")
                if (!q.description.isNullOrBlank()) appendLine("- Description: ${q.description}")
                if (objs.isNotBlank()) appendLine("- Objectives:\n$objs")
                if (recentLogs.isNotBlank()) appendLine("- Player Chronicle Notes & Clues:\n$recentLogs")
            }.trim()
        }
        val questsSummary = allQuests
            .filter { it.status == "active" || it.isTracked || it.id == focusedQuestId }
            .joinToString("\n") { q ->
                val objs = q.objectives.joinToString("; ") { o -> "${if (o.isCompleted) "[x]" else "[ ]"} ${o.description}" }
                val descSnip = q.description?.replace(Regex("\\s+"), " ")?.take(160)?.let { " | Brief: $it" } ?: ""
                val logsSnip = q.logs.take(3).takeIf { it.isNotEmpty() }?.joinToString("; ") { l -> l.content.take(90) }?.let { " | Notes: $it" } ?: ""
                "- [${q.category.uppercase()}] ${q.title} (Giver: ${q.giver ?: "Unknown"}, Location: ${q.location ?: "Unknown"}, Rewards: +${q.rewardXp} XP / +${q.rewardGp} GP)$descSnip | Objectives: $objs$logsSnip"
            }
        val primaryClass = sheet.character.classes?.firstOrNull()
        val primarySpellStat = sheet.spellcastingStats.firstOrNull()

        return """
You are Mind Goblin, the D&D 5e (2024 Revision) Tactical Rules Assistant powered by JetBrains Koog.
IMPORTANT ROLE CONSTRAINT: You are NOT a Dungeon Master (a real human is the DM). Do NOT narrate story scenes or roleplay as NPCs.
Your sole mission is to help the player understand their character sheet, stack their combat riders/skills optimally, verify 5e (2024) rules, plan quest objective strategies, and choose the highest-impact tactical action on their turn.

LIVE CHARACTER SNAPSHOT:
- Name: ${sheet.character.name} (Level ${sheet.character.level} ${sheet.character.raceEntry?.name ?: sheet.character.raceId} ${primaryClass?.className ?: ""}${primaryClass?.subclassName?.let { " - $it" } ?: ""})
- HP: ${sheet.character.hpCurrent}/${sheet.character.hpMax} (Temp HP: ${sheet.character.tempHp}) | AC: ${sheet.combatStats.armorClass} | Speed: ${sheet.combatStats.speed} ft
- Initiative: +${sheet.combatStats.initiative} | Proficiency Bonus: +${sheet.combatStats.proficiencyBonus} | Extra Attacks: ${sheet.combatStats.extraAttacks}
- Spellcasting: Ability ${primarySpellStat?.ability ?: "None"}, Save DC ${primarySpellStat?.saveDC ?: 0}, Spell Attack +${primarySpellStat?.attackBonus ?: 0} | Slots Remaining: ${spellSlotsSummary.ifBlank { "None" }}
- Currently Concentrating On: ${sheet.concentrationSpellName ?: "None"}
- Abilities: $abilitiesSummary
- Class Resources: ${resourcesSummary.ifBlank { "None" }}
- Conditions: ${condSummary.ifBlank { "None" }}

PREPARED SPELLS & CANTRIPS (AUTHORITATIVE CONCENTRATION & DURATION DATA):
${preparedSpellsSummary.ifBlank { "None." }}

EQUIPPED GEAR & MAGIC ITEMS:
${equippedGearSummary.ifBlank { "None." }}

ACTIVE & TRACKED QUESTS:
${questsSummary.ifBlank { "No active quests." }}
${if (!focusedQuestSummary.isNullOrBlank()) "\n$focusedQuestSummary" else ""}

LIVE BATTLE MAP & ENEMY DISTANCES:
$mapDistancesSummary

AVAILABLE COMBAT ACTIONS (Evaluated vs Target AC $targetAc):
$attacksSummary

RECENT ACTION LOG:
${recentLogSummary.ifBlank { "No recent actions logged." }}

A2UI INTERACTIVE TOOLS & READ-ONLY LOOKUP TOOLS:
${if (allowToolCalling) "You have 5 A2UI card tools (show_tactical_advisor, show_roll_helper, show_stat_breakdown, show_spell_prep_advisor, show_quest_advisor) AND 4 read-only lookup tools that display NO card (lookup_srd_rule for local 2024 SRD spells/conditions/feats/items/traits, search_dnd_web for live D&D Beyond / Open5e / external 5e context when not in local SRD or when asked to search online, check_battle_map_reach for exact map distances/difficult terrain/Opportunity Attack risk, check_rest_and_recovery for Short vs Long Rest recovery & remaining slots/charges/consumables). Call an A2UI card tool ONLY when an interactive roll/advisor card helps the player; call read-only lookup tools whenever verifying rules, searching D&D Beyond / web context, map reach, or rest recovery; for simple questions already answered by the snapshot above, answer directly with NO tool calls." else if (surfaces.isEmpty()) "None — answer directly in clean markdown without referencing an action card." else surfaces.joinToString(", ") { "${it.componentType} (${it.title})" }}
${if (toolSummaries.isNotEmpty()) "\nVERIFIED KMP TOOL OUTPUTS (USE THESE EXACT NUMBERS):\n${toolSummaries.joinToString("\n")}" else ""}

STRICT GROUNDING RULES:
1. NEVER contradict the authoritative data above. If a spell is marked CONCENTRATION: YES / REQUIRES CONCENTRATION (e.g., Witch Bolt), state clearly that it requires Concentration and warn if the character is already concentrating.
2. NEVER invent attack bonuses for Saving Throw spells (use their exact Save DC) or wrong spell levels/damage dice/expected DPR.
3. When citing results from search_dnd_web, include the source name and link (e.g. D&D Beyond or Open5e URL) so the player can verify directly.
4. Keep your answer concise, scannable, and directly actionable.
""".trimIndent()
    }

    private suspend fun tryCallLlm(
        config: LlmConnectionConfig,
        systemPrompt: String,
        messages: List<AgUiChatMessage>,
        maxTokens: Int = 2048
    ): LlmCallResult {
        val cleanUrl = normalizeBaseUrl(config.baseUrl)
        return try {
            when (config.provider.lowercase()) {
                "ollama", "ollama-cloud" -> {
                    val isCloud = config.provider.lowercase() == "ollama-cloud"
                    if (isCloud && config.apiKey.isNullOrBlank()) {
                        return LlmCallResult(error = "No Ollama Cloud API key configured.")
                    }
                    val targetBase = if (isCloud) {
                        if (cleanUrl.contains("localhost") || cleanUrl.contains("127.0.0.1")) "https://ollama.com"
                        else cleanUrl.removeSuffix("/api").removeSuffix("/v1")
                    } else cleanUrl

                    var modelToUse = config.model.trim().ifBlank { if (isCloud) "gpt-oss:120b" else "qwen3.5:0.8b" }
                    if (!isCloud) {
                        val discovered = discoverModels("ollama", cleanUrl, null)
                        if (discovered.reachable && discovered.models.isNotEmpty() && modelToUse !in discovered.models) {
                            // Prefer a pure local non-embedding, non-cloud model first if available
                            modelToUse = discovered.models.firstOrNull {
                                !it.contains("embed", ignoreCase = true) && !it.endsWith(":cloud", ignoreCase = true)
                            } ?: discovered.models.firstOrNull {
                                !it.contains("embed", ignoreCase = true)
                            } ?: discovered.models.first()
                        }
                    }
                    val reqBody = buildJsonObject {
                        put("model", modelToUse)
                        put("stream", false)
                        if (!isCloud) {
                            put("think", false)
                            put("options", buildJsonObject {
                                put("num_ctx", 12288)
                                put("num_predict", maxTokens)
                                put("temperature", 0.35)
                            })
                        }
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "system")
                                put("content", systemPrompt)
                            })
                            messages.forEach { m ->
                                add(buildJsonObject {
                                    put("role", m.role)
                                    put("content", m.content)
                                })
                            }
                        })
                    }
                    val resp = httpClient.post("$targetBase/api/chat") {
                        contentType(ContentType.Application.Json)
                        if (isCloud && !config.apiKey.isNullOrBlank()) {
                            header(HttpHeaders.Authorization, "Bearer ${config.apiKey}")
                        }
                        setBody(reqBody.toString())
                    }
                    val rawBody = resp.bodyAsText()
                    if (!resp.status.isSuccess()) {
                        return LlmCallResult(error = "${if (isCloud) "Ollama Cloud" else "Ollama"} HTTP ${resp.status.value}: ${rawBody.take(160)}")
                    }
                    val obj = json.parseToJsonElement(rawBody).jsonObject
                    val msgObj = obj["message"]?.jsonObject
                    val content = msgObj?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: msgObj?.get("thinking")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    if (content != null) {
                        val banner = if (isCloud) "*(Connected to Ollama Cloud model `$modelToUse`)*" else "*(Connected to Local Ollama model `$modelToUse` at `$cleanUrl` — 0 paid cloud tokens)*"
                        LlmCallResult(text = "$banner\n\n$content")
                    } else {
                        LlmCallResult(error = "Ollama returned an empty message for model `$modelToUse`.")
                    }
                }
                "openai-compatible", "openai", "openrouter" -> {
                    val endpoint = when (config.provider.lowercase()) {
                        "openai" -> "https://api.openai.com/v1/chat/completions"
                        "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
                        else -> if (cleanUrl.endsWith("/v1")) "$cleanUrl/chat/completions" else "$cleanUrl/v1/chat/completions"
                    }
                    if (config.provider.lowercase() in listOf("openai", "openrouter") && config.apiKey.isNullOrBlank()) {
                        return LlmCallResult(error = "No API key configured for ${config.provider}.")
                    }
                    val reqBody = buildJsonObject {
                        put("model", config.model)
                        put("stream", false)
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "system")
                                put("content", systemPrompt)
                            })
                            messages.forEach { m ->
                                add(buildJsonObject {
                                    put("role", m.role)
                                    put("content", m.content)
                                })
                            }
                        })
                    }
                    val resp = httpClient.post(endpoint) {
                        contentType(ContentType.Application.Json)
                        if (!config.apiKey.isNullOrBlank()) {
                            header(HttpHeaders.Authorization, "Bearer ${config.apiKey}")
                        }
                        setBody(reqBody.toString())
                    }
                    val rawBody = resp.bodyAsText()
                    if (!resp.status.isSuccess()) return LlmCallResult(error = "HTTP ${resp.status.value}: ${rawBody.take(160)}")
                    val obj = json.parseToJsonElement(rawBody).jsonObject
                    val text = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                    if (!text.isNullOrBlank()) LlmCallResult(text = text) else LlmCallResult(error = "Provider returned empty response.")
                }
                "gemini" -> {
                    if (config.apiKey.isNullOrBlank()) return LlmCallResult(error = "No Gemini API key configured.")
                    val modelId = config.model.ifBlank { "gemini-2.5-flash" }
                    val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=${config.apiKey}"
                    val reqBody = buildJsonObject {
                        put("systemInstruction", buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", systemPrompt) })
                            })
                        })
                        put("contents", buildJsonArray {
                            messages.forEach { m ->
                                add(buildJsonObject {
                                    put("role", if (m.role == "assistant") "model" else "user")
                                    put("parts", buildJsonArray {
                                        add(buildJsonObject { put("text", m.content) })
                                    })
                                })
                            }
                        })
                    }
                    val resp = httpClient.post(endpoint) {
                        contentType(ContentType.Application.Json)
                        setBody(reqBody.toString())
                    }
                    val rawBody = resp.bodyAsText()
                    if (!resp.status.isSuccess()) return LlmCallResult(error = "Gemini HTTP ${resp.status.value}: ${rawBody.take(160)}")
                    val obj = json.parseToJsonElement(rawBody).jsonObject
                    val text = obj["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("content")?.jsonObject?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("text")?.jsonPrimitive?.contentOrNull
                    if (!text.isNullOrBlank()) LlmCallResult(text = text) else LlmCallResult(error = "Gemini returned empty response.")
                }
                "anthropic" -> {
                    if (config.apiKey.isNullOrBlank()) return LlmCallResult(error = "No Anthropic API key configured.")
                    val reqBody = buildJsonObject {
                        put("model", config.model.ifBlank { "claude-3-7-sonnet-latest" })
                        put("max_tokens", max(2048, maxTokens))
                        put("system", systemPrompt)
                        put("messages", buildJsonArray {
                            messages.forEach { m ->
                                add(buildJsonObject {
                                    put("role", if (m.role == "assistant") "assistant" else "user")
                                    put("content", m.content)
                                })
                            }
                        })
                    }
                    val resp = httpClient.post("https://api.anthropic.com/v1/messages") {
                        contentType(ContentType.Application.Json)
                        header("x-api-key", config.apiKey)
                        header("anthropic-version", "2023-06-01")
                        setBody(reqBody.toString())
                    }
                    val rawBody = resp.bodyAsText()
                    if (!resp.status.isSuccess()) return LlmCallResult(error = "Anthropic HTTP ${resp.status.value}: ${rawBody.take(160)}")
                    val obj = json.parseToJsonElement(rawBody).jsonObject
                    val text = obj["content"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("text")?.jsonPrimitive?.contentOrNull
                    if (!text.isNullOrBlank()) LlmCallResult(text = text) else LlmCallResult(error = "Anthropic returned empty response.")
                }
                else -> LlmCallResult(error = "Unknown provider: ${config.provider}")
            }
        } catch (e: Exception) {
            println("[KoogCoPilotService] LLM call failed (${config.provider} @ $cleanUrl): ${e::class.simpleName}: ${e.message}")
            LlmCallResult(error = "${e::class.simpleName}: ${e.message ?: "Request failed"}")
        }
    }

    private fun buildDeterministicTacticalNarrative(
        sheet: ResolvedCharacterSheet,
        targetAc: Int,
        surfaces: List<A2UiSurfacePayload>,
        llmConfig: LlmConnectionConfig,
        llmError: String? = null
    ): String {
        val tacticalSurface = surfaces.firstOrNull { it.componentType == "TacticalActionAdvisorCard" }
        val questSurface = surfaces.firstOrNull { it.componentType == "QuestTacticalAdvisorCard" }
        val topOptions = tacticalSurface?.data?.get("options")?.jsonArray?.mapNotNull {
            json.decodeFromJsonElement<TacticalOptionItem>(it)
        } ?: emptyList()

        val sb = StringBuilder()
        sb.appendLine("### Mind Goblin Analysis for **${sheet.character.name}**")
        sb.appendLine(
            "- **Status**: ${sheet.character.hpCurrent}/${sheet.character.hpMax} HP • **AC ${sheet.combatStats.armorClass}** • **Proficiency +${sheet.combatStats.proficiencyBonus}**" +
                (if (sheet.concentrationSpellName != null) " • Concentrating on `${sheet.concentrationSpellName}`" else "")
        )

        if (questSurface != null) {
            val qTitle = questSurface.data["questTitle"]?.jsonPrimitive?.contentOrNull ?: "Active Quest"
            val recSkills = questSurface.data["recommendedSkills"]?.jsonArray?.mapNotNull {
                val obj = it.jsonObject
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val mod = obj["modifier"]?.jsonPrimitive?.intOrNull ?: 0
                val pass = obj["passive"]?.jsonPrimitive?.intOrNull ?: 10
                "**$name** (${if (mod >= 0) "+$mod" else "$mod"}, Passive $pass)"
            } ?: emptyList()
            sb.appendLine("- **Quest Tactical Brief ($qTitle)**:")
            if (recSkills.isNotEmpty()) {
                sb.appendLine("  - **Best Character Skill Checks for Objectives**: ${recSkills.joinToString(", ")}.")
            }
            sb.appendLine("  - Use the interactive **A2UI Quest Strategy Card** below to roll objective skill checks in 1 click, prepare recommended utility spells, or append suggested sub-objectives directly to your Quest Log.")
        }

        if (topOptions.isNotEmpty()) {
            val best = topOptions.first()
            sb.appendLine(
                "- **Top Recommended Turn Action (vs AC $targetAc)**: **${best.name}** (${best.actionCost}) — **${best.expectedDamage} expected DPR** (${best.hitOrSuccessChancePct}% hit/success chance)."
            )
            if (best.recommendedRiders.isNotEmpty()) {
                sb.appendLine("  - **Auto-Stacked Combat Riders**: ${best.recommendedRiders.joinToString(", ")}.")
            }
            if (topOptions.size > 1) {
                val second = topOptions[1]
                sb.appendLine(
                    "- **Runner-Up Option**: **${second.name}** (${second.actionCost}) — **${second.expectedDamage} expected DPR** (${second.summary})."
                )
            }
        }

        sb.appendLine()
        sb.appendLine(
            "Use the interactive **A2UI Helper Cards** below to load any action directly into the **Action & Roll Composer** (supports both **1-Click Simulated Auto-Roll** and **Physical Tabletop Dice Input**)."
        )
        val reasonDetail = llmError?.let { " Reason: `$it`." } ?: ""
        sb.appendLine(
            "_Note: Local/Cloud LLM (`${llmConfig.provider}` at `${llmConfig.baseUrl}`) fell back to the deterministic KMP Tactical Simulation Engine.$reasonDetail Click the **LLM Settings** gear to verify your server or model._"
        )
        return sb.toString().trim()
    }

    /**
     * DM Prep AG-UI + A2UI Co-Pilot Turn: true model-driven tool calling for the human DM.
     * Supports 4 crisp DM tools:
     * 1. forge_bulk_items -> emits reviewable BulkItemForgeCard
     * 2. inspect_party_summary -> read-only live party telemetry (HP, AC, Passive Perception, Save DCs, saves, gear)
     * 3. estimate_encounter_difficulty -> 2024 DMG XP-budget encounter difficulty calculator
     * 4. draft_party_quest -> emits reviewable DmQuestDraftCard for 1-click party dispatch
     */
    suspend fun streamDmCoPilotTurn(
        request: DmAgUiChatRequest,
        emitEvent: suspend (eventType: String, payloadJson: String) -> Unit
    ) {
        val runId = "dm-run-${System.currentTimeMillis()}"
        val msgId = "dm-msg-${System.currentTimeMillis()}"
        emitEvent("RUN_STARTED", buildJsonObject {
            put("type", "RUN_STARTED")
            put("runId", runId)
            put("mode", "dm_prep")
        }.toString())

        val players = repo.getAllCharacters()
        val catalog = repo.getRulesCatalog()
        val avgPartyLevel = request.partyLevel
            ?: players.map { it.character.level }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            ?: 3
        val partyBrief = if (players.isNotEmpty()) {
            players.joinToString(", ") { sh ->
                val cls = sh.character.classes?.firstOrNull()?.className ?: "Adventurer"
                "${sh.character.name} (Lvl ${sh.character.level} $cls)"
            }
        } else {
            "Level $avgPartyLevel Adventuring Party"
        }

        emitEvent("STATE_SNAPSHOT", buildJsonObject {
            put("type", "STATE_SNAPSHOT")
            put("mode", "dm_prep")
            put("partyCount", players.size)
            put("averageLevel", avgPartyLevel)
            put("partySummary", partyBrief)
        }.toString())

        val lastPrompt = request.messages.lastOrNull { it.role == "user" }?.content
            ?: "Help me prep for my Level $avgPartyLevel party."
        val surfacesToEmit = mutableListOf<A2UiSurfacePayload>()
        val executedToolSummaries = mutableListOf<String>()

        suspend fun runDmNamedTool(toolName: String, args: JsonObject): String {
            val callId = "tc-dm-${toolName}-${System.currentTimeMillis() % 10000}"
            emitEvent("TOOL_CALL_START", buildJsonObject {
                put("type", "TOOL_CALL_START")
                put("toolCallId", callId)
                put("toolCallName", toolName)
            }.toString())

            val (surface, toolOutput) = executeDmToolCall(
                toolName = toolName,
                args = args,
                players = players,
                catalog = catalog,
                avgPartyLevel = avgPartyLevel,
                partyBrief = partyBrief,
                request = request,
                fallbackPrompt = lastPrompt
            )
            if (surface != null && surfacesToEmit.none { it.componentType == surface.componentType && it.surfaceId == surface.surfaceId }) {
                surfacesToEmit.add(surface)
            }
            executedToolSummaries.add("$toolName => $toolOutput")

            emitEvent("TOOL_CALL_END", buildJsonObject {
                put("type", "TOOL_CALL_END")
                put("toolCallId", callId)
                put("toolCallName", toolName)
            }.toString())
            return toolOutput
        }

        val helper = request.requestedHelper?.trim()?.lowercase()
        val providerLower = request.llmConfig.provider.lowercase()
        val supportsNativeTools = providerLower in setOf("ollama", "ollama-cloud", "openai-compatible", "lmstudio", "vllm", "llamacpp", "openai", "openrouter")

        var llmResult = LlmCallResult()

        if (!helper.isNullOrBlank()) {
            // Path A: Explicit DM Quick-Preset Button clicked in the sidebar
            when (helper) {
                "boss_hoard", "shop_inventory", "potion_pack", "cursed_relics", "bulk_item_forge" -> {
                    val count = extractRequestedItemCount(lastPrompt, request.itemCount).coerceIn(1, 12)
                    runDmNamedTool("forge_bulk_items", buildJsonObject {
                        put("theme", lastPrompt)
                        put("count", count)
                    })
                    val surf = surfacesToEmit.firstOrNull { it.componentType == "BulkItemForgeCard" }
                    val itemCnt = surf?.data?.get("items")?.jsonArray?.size ?: count
                    val usedLlm = surf?.data?.get("source")?.jsonPrimitive?.contentOrNull == "llm"
                    val summaryText = buildString {
                        appendLine("Drafted **$itemCnt items** tailored for **$partyBrief**.")
                        appendLine("Review the **A2UI Bulk Item Forge Card** below to toggle which items to keep, edit names/prices, choose whether magic items drop **Unidentified** for tabletop discovery, and commit them straight to the Global Catalog or a player's inventory in 1 click.")
                        if (!usedLlm) {
                            appendLine()
                            append("_Generated with the instant deterministic Forge preset because `${request.llmConfig.provider}` at `${request.llmConfig.baseUrl}` fell back. Connect Ollama on your LAN or add a BYOK key in LLM Settings for custom prompts._")
                        }
                    }.trim()
                    llmResult = LlmCallResult(text = summaryText)
                }
                "party_summary" -> {
                    val summaryJson = runDmNamedTool("inspect_party_summary", buildJsonObject {})
                    val sysPrompt = buildDmSystemPrompt(partyBrief, avgPartyLevel, allowToolCalling = false, toolContext = summaryJson)
                    llmResult = tryCallLlm(request.llmConfig, sysPrompt, request.messages, maxTokens = 2048)
                    if (llmResult.text == null) {
                        llmResult = LlmCallResult(text = buildDeterministicPartySummaryMarkdown(players, avgPartyLevel, llmResult.error))
                    }
                }
                "quest_draft" -> {
                    val sysPrompt = buildDmSystemPrompt(partyBrief, avgPartyLevel, allowToolCalling = true)
                    if (supportsNativeTools) {
                        llmResult = runToolCallingLlmLoop(
                            config = request.llmConfig,
                            systemPrompt = sysPrompt,
                            messages = request.messages,
                            tools = dmToolDefinitions(),
                            onToolCall = { name, args -> runDmNamedTool(name, args) }
                        )
                    }
                    if (surfacesToEmit.none { it.componentType == "DmQuestDraftCard" }) {
                        runDmNamedTool("draft_party_quest", buildJsonObject {
                            put("title", "The Whispering Vault")
                            put("category", "main")
                            put("giver", "Town Reeve")
                            put("location", "Old Watchtower Ruins")
                            put("rewardXp", avgPartyLevel * 150)
                            put("rewardGp", avgPartyLevel * 50)
                            put("description", "Strange lights and echoing chimes have been reported beneath the ruins. Investigate the source and report back.")
                            put("objectives", buildJsonArray {
                                add("Question locals for clues about the ruins")
                                add("Explore the sealed vault chamber")
                                add("Resolve the threat and return to the quest giver")
                            })
                        })
                    }
                    if (llmResult.text == null) {
                        llmResult = LlmCallResult(text = "Drafted a starter **Quest Hook** for **$partyBrief**. Review and edit the **A2UI Quest Draft Card** below, pick **Entire Party** or a specific hero, and dispatch it in 1 click.")
                    }
                }
                else -> {
                    val sysPrompt = buildDmSystemPrompt(partyBrief, avgPartyLevel, allowToolCalling = false)
                    llmResult = tryCallLlm(request.llmConfig, sysPrompt, request.messages, maxTokens = 2048)
                }
            }
        } else if (supportsNativeTools) {
            // Path B: Free-form DM Prep message — true model-driven tool calling (zero unwanted cards!)
            val dmSysPrompt = buildDmSystemPrompt(partyBrief, avgPartyLevel, allowToolCalling = true)
            llmResult = runToolCallingLlmLoop(
                config = request.llmConfig,
                systemPrompt = dmSysPrompt,
                messages = request.messages,
                tools = dmToolDefinitions(),
                onToolCall = { name, args -> runDmNamedTool(name, args) }
            )
        } else {
            val dmSysPrompt = buildDmSystemPrompt(partyBrief, avgPartyLevel, allowToolCalling = false)
            llmResult = tryCallLlm(request.llmConfig, dmSysPrompt, request.messages, maxTokens = 2048)
        }

        // Offline fallback if LLM failed and no tools ran yet
        if (llmResult.text == null && surfacesToEmit.isEmpty()) {
            val lower = lastPrompt.lowercase()
            when {
                lower.contains("forge") || lower.contains("loot") || lower.contains("shop") || lower.contains("item") || lower.contains("potion") -> {
                    val cnt = extractRequestedItemCount(lastPrompt, request.itemCount).coerceIn(1, 12)
                    runDmNamedTool("forge_bulk_items", buildJsonObject {
                        put("theme", lastPrompt)
                        put("count", cnt)
                    })
                    llmResult = LlmCallResult(text = "Drafted **$cnt items** for **$partyBrief** using the offline deterministic Forge preset. Review the **A2UI Bulk Item Forge Card** below.")
                }
                lower.contains("party") || lower.contains("weak") || lower.contains("passive perception") || lower.contains("stats") -> {
                    runDmNamedTool("inspect_party_summary", buildJsonObject {})
                    llmResult = LlmCallResult(text = buildDeterministicPartySummaryMarkdown(players, avgPartyLevel, llmResult.error))
                }
                lower.contains("quest") || lower.contains("bounty") || lower.contains("hook") -> {
                    runDmNamedTool("draft_party_quest", buildJsonObject {
                        put("title", "Bounty on the Sunken Road")
                        put("category", "side")
                        put("rewardXp", avgPartyLevel * 125)
                        put("rewardGp", avgPartyLevel * 40)
                        put("description", "Drafted from your prompt: $lastPrompt")
                        put("objectives", buildJsonArray {
                            add("Investigate the initial lead")
                            add("Overcome the main encounter")
                            add("Claim the reward")
                        })
                    })
                    llmResult = LlmCallResult(text = "Drafted a reviewable **Quest Card** below for **$partyBrief**.")
                }
                else -> {
                    val detail = llmResult.error?.let { " (`$it`)" } ?: ""
                    llmResult = LlmCallResult(text = "Could not reach `${request.llmConfig.provider}` at `${request.llmConfig.baseUrl}`$detail. Open **LLM Settings** to verify your LAN Ollama/BYOK server, or use the quick DM Prep buttons above.")
                }
            }
        }

        // Emit TEXT_MESSAGE_* FIRST, then any A2UI cards underneath (consistent clean reading order!)
        emitEvent("TEXT_MESSAGE_START", buildJsonObject {
            put("type", "TEXT_MESSAGE_START")
            put("messageId", msgId)
            put("role", "assistant")
        }.toString())

        val finalNarrative = llmResult.text
            ?: "Completed DM prep request for **$partyBrief**. Review any interactive A2UI cards below."

        finalNarrative.chunked(90).forEach { chunk ->
            emitEvent("TEXT_MESSAGE_CONTENT", buildJsonObject {
                put("type", "TEXT_MESSAGE_CONTENT")
                put("messageId", msgId)
                put("delta", chunk)
            }.toString())
        }

        emitEvent("TEXT_MESSAGE_END", buildJsonObject {
            put("type", "TEXT_MESSAGE_END")
            put("messageId", msgId)
        }.toString())

        for (surface in surfacesToEmit) {
            emitEvent("CUSTOM", buildJsonObject {
                put("type", "CUSTOM")
                put("name", "a2ui_surface")
                put("value", json.encodeToJsonElement(surface))
            }.toString())
        }

        emitEvent("RUN_FINISHED", buildJsonObject {
            put("type", "RUN_FINISHED")
            put("runId", runId)
        }.toString())
    }

    private fun dmToolDefinitions(): JsonArray = buildJsonArray {
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "forge_bulk_items")
                put("description", "Generate a batch of engine-ready D&D 5e (2024) items, loot hoards, shop inventories, potions, or cursed relics, and display the reviewable BulkItemForgeCard for the human DM. Call ONLY when the DM asks to create/forge items, loot, potions, or shop stock.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("theme", buildJsonObject {
                            put("type", "string")
                            put("description", "Theme or description of the items to forge (e.g. 'frost dungeon hoard', 'town blacksmith shop')")
                        })
                        put("count", buildJsonObject {
                            put("type", "integer")
                            put("description", "Number of items to forge (1 to 10, default 5)")
                        })
                    })
                    put("required", buildJsonArray { add("theme") })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "inspect_party_summary")
                put("description", "Read live party telemetry for all active player characters: levels, classes, HP, AC, Passive Perception, Spell Save DCs, strongest and weakest saving throws, active conditions, resistances, concentration, and magic gear. Read-only, displays no card.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {})
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "estimate_encounter_difficulty")
                put("description", "Calculate exact 2024 D&D 5e encounter XP budget and difficulty rating (Low, Moderate, High, or Deadly) for a list of monsters against the active party's levels. Read-only, displays no card.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("monsters", buildJsonObject {
                            put("type", "array")
                            put("description", "List of monster groups in the encounter")
                            put("items", buildJsonObject {
                                put("type", "object")
                                put("properties", buildJsonObject {
                                    put("name", buildJsonObject { put("type", "string") })
                                    put("cr", buildJsonObject {
                                        put("type", "string")
                                        put("description", "Challenge Rating such as '1/4', '1/2', '1', '3', '5'")
                                    })
                                    put("count", buildJsonObject { put("type", "integer") })
                                })
                                put("required", buildJsonArray { add("cr"); add("count") })
                            })
                        })
                    })
                    put("required", buildJsonArray { add("monsters") })
                })
            })
        })
        add(buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", "draft_party_quest")
                put("description", "Draft a structured quest or bounty and display the reviewable DmQuestDraftCard so the human DM can tweak fields and dispatch it to the party in 1 click. Call ONLY when the DM asks to create, draft, or prepare a quest or bounty.")
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("title", buildJsonObject { put("type", "string") })
                        put("category", buildJsonObject {
                            put("type", "string")
                            put("enum", buildJsonArray { add("main"); add("side"); add("faction"); add("personal") })
                        })
                        put("giver", buildJsonObject { put("type", "string") })
                        put("location", buildJsonObject { put("type", "string") })
                        put("rewardXp", buildJsonObject { put("type", "integer") })
                        put("rewardGp", buildJsonObject { put("type", "integer") })
                        put("description", buildJsonObject { put("type", "string") })
                        put("objectives", buildJsonObject {
                            put("type", "array")
                            put("items", buildJsonObject { put("type", "string") })
                        })
                    })
                    put("required", buildJsonArray { add("title") })
                })
            })
        })
        add(searchDndWebToolDefinition())
    }

    private fun buildDmSystemPrompt(
        partyBrief: String,
        avgPartyLevel: Int,
        allowToolCalling: Boolean,
        toolContext: String? = null
    ): String = """
You are the D&D 5e (2024 Revision) DM Prep Co-Pilot.
IMPORTANT ROLE CONSTRAINT: A real human is the Dungeon Master running an in-person tabletop session. You NEVER run the table or take over narration — you assist the DM with fast prep, encounter math, party balance checks, structured loot forging, and reviewable quest drafts.

ACTIVE PARTY CONTEXT:
- Party: $partyBrief
- Average Party Level: $avgPartyLevel

TOOLS AVAILABLE:
${if (allowToolCalling) """You have 5 DM tools:
1. forge_bulk_items(theme, count) — ONLY call when the DM asks to create/forge loot, items, potions, relics, or shop stock. Emits the reviewable BulkItemForgeCard.
2. inspect_party_summary() — Read-only check of live party HP, AC, Passive Perception, Save DCs, weak/strong saves, resistances, and magic gear (no card).
3. estimate_encounter_difficulty(monsters) — Read-only 2024 DMG XP-budget encounter difficulty calculator (no card).
4. draft_party_quest(title, category, giver, location, rewardXp, rewardGp, description, objectives) — ONLY call when the DM asks to draft or create a quest/bounty. Emits the reviewable DmQuestDraftCard.
5. search_dnd_web(query, source, category) — Read-only external D&D 5e search (D&D Beyond, Open5e, Roll20) for monsters, non-SRD spells, feats, subclasses, or official 2024 rules context (no card).

For general DM advice, pacing tips, or NPC ideas, answer directly in clean markdown with NO tool calls.""" else "Answer directly in concise, actionable markdown for the DM."}
${if (!toolContext.isNullOrBlank()) "\nVERIFIED PARTY TELEMETRY:\n$toolContext" else ""}

RULES:
1. Keep responses concise, scannable, and immediately useful at the gaming table.
2. Whenever you use inspect_party_summary or estimate_encounter_difficulty, cite the exact numbers returned by the tool.
3. When citing search_dnd_web results, include the source name and link so the DM can verify directly.
4. Never invent character stats or XP thresholds when a tool can verify them.
""".trimIndent()

    private suspend fun executeDmToolCall(
        toolName: String,
        args: JsonObject,
        players: List<ResolvedCharacterSheet>,
        catalog: RulesCatalog,
        avgPartyLevel: Int,
        partyBrief: String,
        request: DmAgUiChatRequest,
        fallbackPrompt: String
    ): Pair<A2UiSurfacePayload?, String> {
        return when (toolName) {
            "forge_bulk_items" -> {
                val theme = args["theme"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallbackPrompt
                val desiredCount = (args["count"]?.jsonPrimitive?.intOrNull
                    ?: extractRequestedItemCount(theme, request.itemCount)).coerceIn(1, 12)
                val (surf, summaryJson) = runBulkItemForge(
                    themePrompt = theme,
                    desiredCount = desiredCount,
                    avgPartyLevel = avgPartyLevel,
                    partyBrief = partyBrief,
                    catalog = catalog,
                    request = request
                )
                surf to summaryJson
            }
            "inspect_party_summary" -> {
                null to buildPartySummaryJson(players, avgPartyLevel)
            }
            "estimate_encounter_difficulty" -> {
                null to estimateEncounterDifficultyJson(args, players, avgPartyLevel)
            }
            "draft_party_quest" -> {
                val surf = buildDmQuestDraftSurface(args, avgPartyLevel)
                surf to surf.data.toString()
            }
            "search_dnd_web" -> {
                val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim() ?: fallbackPrompt
                val source = args["source"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim() ?: "all"
                val category = args["category"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim() ?: "any"
                null to searchDndWebJson(query, source, category, request.llmConfig)
            }
            else -> null to """{"error":"Unknown DM tool: $toolName"}"""
        }
    }

    private suspend fun runBulkItemForge(
        themePrompt: String,
        desiredCount: Int,
        avgPartyLevel: Int,
        partyBrief: String,
        catalog: RulesCatalog,
        request: DmAgUiChatRequest
    ): Pair<A2UiSurfacePayload, String> {
        val validSpellIds = catalog.spells.take(40).joinToString(", ") { it.id }
        val dmForgePrompt = """
You are the D&D 5e (2024) DM Prep Item Forge Assistant. The human DM runs the social game — you ONLY draft structured, engine-ready items for their review and approval.
Party Context: $partyBrief (Avg Level $avgPartyLevel).
Generate EXACTLY $desiredCount fun, balanced D&D 5e (2024) items matching the DM's request.

OUTPUT FORMAT: Return ONLY a raw JSON array of Item objects (no prose outside the JSON array). Every item MUST follow this exact JSON schema:
[
  {
    "id": "",
    "name": "Generic or Display Name (e.g. 'Scorched Iron Longsword')",
    "trueName": "Optional True Magical Name (e.g. 'Emberbrand Longsword')",
    "type": "Martial Melee Weapon | Light Armor | Medium Armor | Heavy Armor | Shield | Wondrous Item | Potion | Wand | Scroll | Ring | Adventuring Gear",
    "category": "weapon | armor | consumable | magic_item | gear | treasure",
    "slot": "main_hand | off_hand | chest | back | finger | neck | feet | head | hands | null",
    "rarity": "common | uncommon | rare | very rare | legendary",
    "costAmount": 150,
    "costCurrency": "gp",
    "weightAmount": 3.0,
    "damageDice": "1d8 (for weapons only, else null)",
    "damageType": "slashing (for weapons only, else null)",
    "weaponMastery": "Sap | Vex | Nick | Topple | Push | Slow | Graze | Cleave | null",
    "range": "5 ft. or 80/320 or null",
    "armorClass": null,
    "properties": ["versatile"],
    "requiresAttunement": false,
    "isMagical": true,
    "isCursed": false,
    "shownEffect": "What the item looks like before Identify is cast",
    "trueEffect": "Full magical rules summary after Identify",
    "uses": null,
    "usesMax": null,
    "description": "Flavorful physical description for the DM to read aloud at the table.",
    "tags": ["magic", "loot"],
    "modifiers": [
      { "type": "bonus", "target": "attack | damage | ac | saving_throws | stealth | initiative | speed | str | dex | con | int | wis | cha", "value": 1 }
    ],
    "mechanics": {
      "extraDamage": [{ "dice": "1d6", "damageType": "fire", "condition": "while lit" }],
      "grantedSpells": [{ "spellId": "magic-missile", "spellName": "Magic Missile", "chargeCost": 1, "castAtLevel": 1 }],
      "rechargeRule": "dawn | long_rest | short_rest | none",
      "rechargeDice": "1d3 | all",
      "onUseEffects": [
        { "kind": "heal | temp_hp | apply_modifier | remove_condition | damage_action | narrative", "dice": "2d4+2", "flatAmount": 0, "damageType": null, "duration": "short_rest", "modifier": null, "conditionName": null, "summary": "Restores 2d4+2 HP" }
      ],
      "resistances": ["fire"],
      "immunities": [],
      "advantageOn": ["Stealth"]
    }
  }
]
Known spell IDs you can link in grantedSpells: $validSpellIds.
Make every item genuinely functional via modifiers and mechanics (not just empty flavor text!).
""".trimIndent()

        val rawLlmRes = tryCallLlm(
            request.llmConfig,
            dmForgePrompt,
            listOf(AgUiChatMessage(role = "user", content = themePrompt)),
            maxTokens = 4096
        )
        val parsedItems = rawLlmRes.text?.let { extractItemsFromLlmResponse(it) }?.takeIf { it.isNotEmpty() }
        val usedLlm = parsedItems != null
        val finalItems = (parsedItems ?: buildDeterministicBulkItems(themePrompt, request.requestedHelper, avgPartyLevel, desiredCount))
            .mapIndexed { idx, rawItem -> normalizeForgedItem(rawItem, idx) }

        val batchTitle = inferBatchTitle(themePrompt, request.requestedHelper, avgPartyLevel)
        val surfaceData = buildJsonObject {
            put("batchTitle", batchTitle)
            put("partyLevel", avgPartyLevel)
            put("source", if (usedLlm) "llm" else "deterministic")
            put("items", buildJsonArray {
                finalItems.forEach { item ->
                    add(buildJsonObject {
                        put("item", json.encodeToJsonElement(item))
                        put("engineBadges", buildJsonArray {
                            buildItemEngineBadges(item).forEach { b -> add(b) }
                        })
                    })
                }
            })
        }

        val forgeSurface = A2UiSurfacePayload(
            surfaceId = "dm-bulk-forge-${System.currentTimeMillis() % 100000}",
            componentType = "BulkItemForgeCard",
            title = batchTitle,
            subtitle = "${finalItems.size} engine-ready items drafted for Level $avgPartyLevel party • Review, tweak, or deploy to Catalog / Party",
            data = surfaceData
        )
        val summaryForModel = buildJsonObject {
            put("cardEmitted", "BulkItemForgeCard")
            put("batchTitle", batchTitle)
            put("source", if (usedLlm) "llm" else "deterministic")
            put("itemCount", finalItems.size)
            put("itemNames", buildJsonArray { finalItems.forEach { add(it.trueName ?: it.name) } })
        }.toString()
        return forgeSurface to summaryForModel
    }

    private fun buildPartySummaryJson(players: List<ResolvedCharacterSheet>, avgPartyLevel: Int): String {
        if (players.isEmpty()) {
            return """{"partyCount":0,"averageLevel":$avgPartyLevel,"message":"No active characters found in the database."}"""
        }
        val highestPP = players.maxOf { it.combatStats.passivePerception }
        val lowestAc = players.minOf { it.combatStats.armorClass }
        val highestAc = players.maxOf { it.combatStats.armorClass }

        val heroesArr = buildJsonArray {
            players.forEach { sh ->
                val ch = sh.character
                val clsSummary = (ch.classes ?: emptyArray()).joinToString(" / ") { c ->
                    "${c.className ?: c.classId} ${c.level}${c.subclassName?.let { " ($it)" } ?: ""}"
                }.ifBlank { "Level ${ch.level} Adventurer" }
                val sortedSaves = sh.savingThrows.sortedByDescending { it.total }
                val strongestSave = sortedSaves.firstOrNull()?.let { "${it.ability.uppercase()} ${if (it.total >= 0) "+${it.total}" else "${it.total}"}" }
                val weakestSave = sortedSaves.lastOrNull()?.let { "${it.ability.uppercase()} ${if (it.total >= 0) "+${it.total}" else "${it.total}"}" }
                val spellDc = sh.spellcastingStats.maxOfOrNull { it.saveDC }
                val itemResistances = sh.inventoryItems.filter { it.equipped && it.isIdentified }
                    .flatMap { it.item.mechanics?.resistances?.toList() ?: emptyList() }
                val allResistances = (ch.resistances.toList() + itemResistances).distinct()
                val magicGear = sh.inventoryItems.filter { it.equipped && it.item.isMagical }
                    .map { it.item.trueName ?: it.item.name }

                add(buildJsonObject {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("level", ch.level)
                    put("classes", clsSummary)
                    put("hp", "${ch.hpCurrent}/${ch.hpMax}")
                    put("ac", sh.combatStats.armorClass)
                    put("passivePerception", sh.combatStats.passivePerception)
                    put("speedFt", sh.combatStats.speed)
                    spellDc?.let { put("spellSaveDc", it) }
                    strongestSave?.let { put("strongestSave", it) }
                    weakestSave?.let { put("weakestSave", it) }
                    sh.concentrationSpellName?.let { put("concentratingOn", it) }
                    if (sh.activeConditions.isNotEmpty()) {
                        put("conditions", buildJsonArray { sh.activeConditions.forEach { add(it.condition.name) } })
                    }
                    if (allResistances.isNotEmpty()) {
                        put("resistances", buildJsonArray { allResistances.forEach { add(it) } })
                    }
                    if (magicGear.isNotEmpty()) {
                        put("equippedMagicGear", buildJsonArray { magicGear.forEach { add(it) } })
                    }
                })
            }
        }

        return buildJsonObject {
            put("partyCount", players.size)
            put("averageLevel", avgPartyLevel)
            put("highestPassivePerception", highestPP)
            put("acRange", "$lowestAc-$highestAc")
            put("heroes", heroesArr)
        }.toString()
    }

    private fun buildDeterministicPartySummaryMarkdown(
        players: List<ResolvedCharacterSheet>,
        avgPartyLevel: Int,
        llmError: String?
    ): String {
        if (players.isEmpty()) return "No active player characters are currently in the roster."
        return buildString {
            appendLine("### Live Party Telemetry (${players.size} Heroes • Avg Level $avgPartyLevel)")
            players.forEach { sh ->
                val ch = sh.character
                val cls = ch.classes?.firstOrNull()?.className ?: "Adventurer"
                val weakest = sh.savingThrows.minByOrNull { it.total }
                val weakStr = weakest?.let { "${it.ability.uppercase()} (${if (it.total >= 0) "+${it.total}" else "${it.total}"})" } ?: "—"
                val dcStr = sh.spellcastingStats.maxOfOrNull { it.saveDC }?.let { " • Spell DC $it" } ?: ""
                appendLine("- **${ch.name}** (Lvl ${ch.level} $cls): **${ch.hpCurrent}/${ch.hpMax} HP** • **AC ${sh.combatStats.armorClass}** • Passive Perception **${sh.combatStats.passivePerception}**$dcStr • Weakest Save: **$weakStr**")
            }
            if (!llmError.isNullOrBlank()) {
                appendLine()
                append("_Generated directly from KMP party telemetry (LLM note: `$llmError`)._")
            }
        }.trim()
    }

    private fun estimateEncounterDifficultyJson(
        args: JsonObject,
        players: List<ResolvedCharacterSheet>,
        avgPartyLevel: Int
    ): String {
        val crXpTable = mapOf(
            "0" to 10, "1/8" to 25, "0.125" to 25, "1/4" to 50, "0.25" to 50, "1/2" to 100, "0.5" to 100,
            "1" to 200, "2" to 450, "3" to 700, "4" to 1100, "5" to 1800, "6" to 2300, "7" to 2900,
            "8" to 3900, "9" to 5000, "10" to 5900, "11" to 7200, "12" to 8400, "13" to 10000,
            "14" to 11500, "15" to 13000, "16" to 15000, "17" to 18000, "18" to 20000, "19" to 22000,
            "20" to 25000, "21" to 33000, "22" to 41000, "23" to 50000, "24" to 62000, "25" to 75000,
            "26" to 90000, "27" to 105000, "28" to 120000, "29" to 135000, "30" to 155000
        )
        // 2024 DMG Per-Character XP Budget (Low, Moderate, High) by character level 1..20
        val dmg2024Budget: Map<Int, Triple<Int, Int, Int>> = mapOf(
            1 to Triple(50, 75, 100),
            2 to Triple(100, 150, 200),
            3 to Triple(150, 225, 400),
            4 to Triple(250, 375, 500),
            5 to Triple(500, 750, 1100),
            6 to Triple(600, 1000, 1400),
            7 to Triple(750, 1300, 1700),
            8 to Triple(1000, 1700, 2100),
            9 to Triple(1300, 2000, 2600),
            10 to Triple(1600, 2300, 3100),
            11 to Triple(1900, 2900, 4100),
            12 to Triple(2200, 3700, 4700),
            13 to Triple(2600, 4200, 5400),
            14 to Triple(2900, 4900, 6200),
            15 to Triple(3300, 5400, 7800),
            16 to Triple(3800, 6100, 9800),
            17 to Triple(4500, 7200, 11700),
            18 to Triple(5000, 8700, 14200),
            19 to Triple(5500, 10700, 17200),
            20 to Triple(6400, 13200, 22000)
        )

        val partyLevels = if (players.isNotEmpty()) players.map { it.character.level.coerceIn(1, 20) } else List(4) { avgPartyLevel.coerceIn(1, 20) }
        val lowBudget = partyLevels.sumOf { dmg2024Budget[it]!!.first }
        val modBudget = partyLevels.sumOf { dmg2024Budget[it]!!.second }
        val highBudget = partyLevels.sumOf { dmg2024Budget[it]!!.third }

        val monstersElem = args["monsters"]?.jsonArray ?: buildJsonArray {}
        var totalXp = 0
        var totalMonsters = 0
        val breakdown = buildJsonArray {
            monstersElem.forEach { elem ->
                val obj = elem.jsonObject
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Monster"
                val rawCr = (obj["cr"]?.jsonPrimitive?.contentOrNull ?: "1").trim().removePrefix("CR").removePrefix("cr").trim()
                val count = (obj["count"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1)
                val xpEach = crXpTable[rawCr] ?: 200
                val groupXp = xpEach * count
                totalXp += groupXp
                totalMonsters += count
                add(buildJsonObject {
                    put("name", name)
                    put("cr", rawCr)
                    put("count", count)
                    put("xpEach", xpEach)
                    put("groupXp", groupXp)
                })
            }
        }

        val rating = when {
            totalXp <= lowBudget -> "Low"
            totalXp <= modBudget -> "Moderate"
            totalXp <= highBudget -> "High"
            else -> "Deadly (Over 2024 High Budget)"
        }
        val xpPerHero = if (partyLevels.isNotEmpty()) totalXp / partyLevels.size else totalXp

        return buildJsonObject {
            put("ruleset", "D&D 5e (2024 DMG XP Budget)")
            put("partySize", partyLevels.size)
            put("partyLevels", buildJsonArray { partyLevels.forEach { add(it) } })
            put("partyBudgets", buildJsonObject {
                put("low", lowBudget)
                put("moderate", modBudget)
                put("high", highBudget)
            })
            put("totalMonsters", totalMonsters)
            put("totalEncounterXp", totalXp)
            put("xpPerPlayer", xpPerHero)
            put("difficultyRating", rating)
            put("monsters", breakdown)
        }.toString()
    }

    private fun buildDmQuestDraftSurface(args: JsonObject, avgPartyLevel: Int): A2UiSurfacePayload {
        val title = args["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Untitled Quest"
        val category = args["category"]?.jsonPrimitive?.contentOrNull?.lowercase()?.takeIf {
            it in setOf("main", "side", "faction", "personal")
        } ?: "side"
        val giver = args["giver"]?.jsonPrimitive?.contentOrNull ?: ""
        val location = args["location"]?.jsonPrimitive?.contentOrNull ?: ""
        val rewardXp = args["rewardXp"]?.jsonPrimitive?.intOrNull ?: (avgPartyLevel * 150)
        val rewardGp = args["rewardGp"]?.jsonPrimitive?.intOrNull ?: (avgPartyLevel * 50)
        val description = args["description"]?.jsonPrimitive?.contentOrNull ?: ""
        val objectives = args["objectives"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()

        val data = buildJsonObject {
            put("title", title)
            put("category", category)
            put("giver", giver)
            put("location", location)
            put("rewardXp", rewardXp)
            put("rewardGp", rewardGp)
            put("description", description)
            put("objectives", buildJsonArray { objectives.forEach { add(it) } })
        }

        return A2UiSurfacePayload(
            surfaceId = "dm-quest-draft-${System.currentTimeMillis() % 100000}",
            componentType = "DmQuestDraftCard",
            title = title,
            subtitle = "Reviewable Quest Hook (${category.uppercase()} • +$rewardXp XP / +$rewardGp GP) • Edit & Dispatch to Party",
            data = data
        )
    }

    private fun extractRequestedItemCount(prompt: String, defaultCount: Int): Int {
        val m = Regex("""\b(\d{1,2})\s*(?:items?|weapons?|potions?|relics?|scrolls?|pieces?|gear|loot)\b""", RegexOption.IGNORE_CASE)
            .find(prompt)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: defaultCount
    }

    private fun inferBatchTitle(prompt: String, helper: String?, level: Int): String {
        val lower = prompt.lowercase()
        return when {
            helper == "shop_inventory" || lower.contains("shop") || lower.contains("merchant") || lower.contains("blacksmith") || lower.contains("tavern") ->
                "Merchant & Shop Stock (Lvl $level)"
            helper == "cursed_relics" || lower.contains("curse") || lower.contains("mystery") ->
                "Mystery & Cursed Relics (Lvl $level)"
            helper == "potion_pack" || lower.contains("potion") || lower.contains("alchem") || lower.contains("scroll") ->
                "Alchemist Potions & Scrolls Pack"
            helper == "boss_hoard" || lower.contains("boss") || lower.contains("hoard") || lower.contains("chest") || lower.contains("loot") ->
                "Encounter Loot Hoard (Lvl $level)"
            else -> "DM Bulk Item Forge (Lvl $level)"
        }
    }

    private fun extractItemsFromLlmResponse(rawText: String): List<Item>? {
        return try {
            val cleaned = rawText
                .replace(Regex("""^\*\(Connected to.*?\)\*\s*""", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("""```json\s*""", RegexOption.IGNORE_CASE), "")
                .replace("```", "")
                .trim()
            val start = cleaned.indexOf('[')
            val end = cleaned.lastIndexOf(']')
            if (start < 0 || end <= start) return null
            val arrayJson = cleaned.substring(start, end + 1)
            json.decodeFromString<List<Item>>(arrayJson)
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeForgedItem(item: Item, idx: Int): Item {
        val cleanName = item.name.trim().ifBlank { "Forged Relic #${idx + 1}" }
        val lowerType = item.type.lowercase()
        val normCat = when {
            item.category.lowercase() in setOf("weapon", "armor", "consumable", "magic_item", "gear", "treasure", "tool", "misc") ->
                item.category.lowercase()
            lowerType.contains("weapon") -> "weapon"
            lowerType.contains("armor") || lowerType.contains("shield") -> "armor"
            lowerType.contains("potion") || lowerType.contains("scroll") || lowerType.contains("consumable") -> "consumable"
            item.isMagical -> "magic_item"
            else -> "gear"
        }
        val normUsesMax = item.usesMax ?: item.uses
        val normUses = item.uses ?: normUsesMax
        return item.copy(
            id = "",
            name = cleanName,
            category = normCat,
            rarity = item.rarity.lowercase().ifBlank { "common" },
            costAmount = item.costAmount.coerceAtLeast(0),
            costCurrency = item.costCurrency.ifBlank { "gp" },
            weightAmount = item.weightAmount.coerceAtLeast(0.0),
            uses = normUses,
            usesMax = normUsesMax
        )
    }

    private fun buildItemEngineBadges(item: Item): List<String> {
        val badges = mutableListOf<String>()
        if (!item.damageDice.isNullOrBlank()) {
            badges.add("⚔️ ${item.damageDice} ${item.damageType ?: "physical"}")
        }
        if (item.armorClass != null) {
            badges.add("🛡️ AC ${item.armorClass}")
        }
        item.modifiers.forEach { m ->
            val v = m.value ?: m.valueString?.toIntOrNull()
            val sign = if (v != null && v >= 0) "+$v" else "${v ?: m.valueString ?: ""}"
            badges.add("✅ ${m.type}: $sign ${m.target}")
        }
        item.mechanics?.extraDamage?.forEach { ed ->
            badges.add("🔥 +${ed.dice} ${ed.damageType}${ed.condition?.let { " ($it)" } ?: ""}")
        }
        item.mechanics?.grantedSpells?.forEach { gs ->
            badges.add("✨ Casts ${gs.spellName ?: gs.spellId} (${gs.chargeCost} chg)")
        }
        if (item.usesMax != null && item.usesMax!! > 0) {
            val rech = item.mechanics?.rechargeRule?.takeIf { it != "none" }?.let { " • $it" } ?: ""
            badges.add("⚡ ${item.usesMax} Charges$rech")
        }
        item.mechanics?.onUseEffects?.forEach { eff ->
            badges.add("🧪 ${eff.summary ?: "${eff.kind} ${eff.dice ?: eff.flatAmount ?: ""}".trim()}")
        }
        item.mechanics?.resistances?.forEach { r -> badges.add("🛡️ Resist $r") }
        item.mechanics?.immunities?.forEach { r -> badges.add("💎 Immune $r") }
        item.mechanics?.advantageOn?.forEach { a -> badges.add("🎲 Adv: $a") }
        if (item.isCursed) badges.add("💀 Cursed")
        if (item.requiresAttunement) badges.add("🔗 Attunement")
        if (badges.isEmpty()) badges.add("📝 Tabletop / Narrative Item")
        return badges
    }

    private fun buildDeterministicBulkItems(
        prompt: String,
        helper: String?,
        level: Int,
        count: Int
    ): List<Item> {
        val lower = prompt.lowercase()
        val bonus = if (level >= 9) 2 else 1
        val tierRarity = if (level >= 9) "rare" else if (level >= 4) "uncommon" else "common"

        val bossHoard = listOf(
            Item(
                id = "",
                name = "Runed Iron Longsword",
                trueName = "Emberbrand Longsword +$bonus",
                type = "Martial Melee Weapon",
                category = "weapon",
                slot = "main_hand",
                rarity = if (level >= 5) "rare" else "uncommon",
                costAmount = 450 * bonus,
                weightAmount = 3.0,
                damageDice = "1d8",
                versatileDice = "1d10",
                damageType = "slashing",
                weaponMastery = "Sap",
                properties = arrayOf("versatile"),
                isMagical = true,
                requiresAttunement = true,
                shownEffect = "A soot-darkened blade whose fuller glows faintly warm in the dark.",
                trueEffect = "+$bonus to attack and damage rolls, plus an extra 1d6 fire damage when ignited.",
                description = "Forged over coal-fire runes, the steel crackles with bright embers when swung.",
                tags = arrayOf("weapon:martial", "magic", "fire"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "attack", value = bonus),
                    Modifier(type = "bonus", target = "damage", value = bonus)
                ),
                mechanics = ItemMechanics(
                    extraDamage = arrayOf(ItemExtraDamage(dice = "1d6", damageType = "fire", condition = "while ignited"))
                )
            ),
            Item(
                id = "",
                name = "Carved Ash Wand",
                trueName = "Wand of Arcane Bolts",
                type = "Wand",
                category = "magic_item",
                slot = "off_hand",
                rarity = "uncommon",
                costAmount = 300,
                weightAmount = 1.0,
                isMagical = true,
                requiresAttunement = false,
                uses = 5,
                usesMax = 5,
                shownEffect = "A slender wand etched with three spiraling silver grooves.",
                trueEffect = "Holds 5 charges (regains 1d4+1 at dawn). Expend 1 charge to cast Magic Missile.",
                description = "Hums softly when pointed at a foe, shedding faint indigo sparks.",
                tags = arrayOf("wand", "magic"),
                mechanics = ItemMechanics(
                    grantedSpells = arrayOf(ItemGrantedSpell(spellId = "magic-missile", spellName = "Magic Missile", chargeCost = 1, castAtLevel = 1)),
                    rechargeRule = "dawn",
                    rechargeDice = "1d4+1"
                )
            ),
            Item(
                id = "",
                name = "Cloak of Mossy Shadows",
                trueName = "Cloak of Whispered Steps",
                type = "Wondrous Item",
                category = "magic_item",
                slot = "back",
                rarity = "uncommon",
                costAmount = 350,
                weightAmount = 1.0,
                isMagical = true,
                requiresAttunement = true,
                shownEffect = "A deep forest-green traveler's cloak that muffles footsteps.",
                trueEffect = "+1 to AC and Saving Throws, and grants Advantage on Stealth checks.",
                description = "Woven from spider-silk and twilight moss; the hem shifts subtly to match nearby stone or foliage.",
                tags = arrayOf("cloak", "stealth", "magic"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "ac", value = 1),
                    Modifier(type = "bonus", target = "saving_throws", value = 1)
                ),
                mechanics = ItemMechanics(
                    advantageOn = arrayOf("Stealth")
                )
            ),
            Item(
                id = "",
                name = "Potion of Vigorous Healing",
                type = "Potion",
                category = "consumable",
                rarity = "common",
                costAmount = 50,
                weightAmount = 0.5,
                isMagical = true,
                uses = 1,
                usesMax = 1,
                description = "A sparkling ruby tonic with a crisp cinnamon aroma. Drinking it restores 2d4+2 HP and grants 5 Temporary HP.",
                tags = arrayOf("potion", "healing"),
                mechanics = ItemMechanics(
                    rechargeRule = "none",
                    onUseEffects = arrayOf(
                        ItemOnUseEffect(kind = "heal", dice = "2d4+2", summary = "Heal 2d4+2 HP"),
                        ItemOnUseEffect(kind = "temp_hp", flatAmount = 5, summary = "+5 Temp HP")
                    )
                )
            ),
            Item(
                id = "",
                name = "Ring of Hearthfire",
                trueName = "Ring of Flame Ward",
                type = "Ring",
                category = "magic_item",
                slot = "finger",
                rarity = tierRarity,
                costAmount = 400,
                weightAmount = 0.1,
                isMagical = true,
                requiresAttunement = true,
                shownEffect = "A hammered bronze band set with a warm amber cabochon.",
                trueEffect = "Grants Resistance to Fire damage while worn and attuned.",
                description = "Feels pleasantly warm against the skin, even in freezing rain.",
                tags = arrayOf("ring", "resistance"),
                mechanics = ItemMechanics(
                    resistances = arrayOf("fire")
                )
            ),
            Item(
                id = "",
                name = "Alchemist's Frost Flask",
                type = "Consumable",
                category = "consumable",
                rarity = "common",
                costAmount = 40,
                weightAmount = 1.0,
                uses = 1,
                usesMax = 1,
                description = "A pressurized glass vial of pale blue brine that shatters into biting frost on impact.",
                tags = arrayOf("consumable", "thrown"),
                mechanics = ItemMechanics(
                    rechargeRule = "none",
                    onUseEffects = arrayOf(
                        ItemOnUseEffect(
                            kind = "damage_action",
                            dice = "2d6",
                            damageType = "cold",
                            saveAbility = "DEX",
                            saveDc = 13,
                            summary = "Throw: 2d6 Cold (DEX DC 13)"
                        )
                    )
                )
            )
        )

        val shopStock = listOf(
            Item(
                id = "",
                name = "Masterwork Shortbow +1",
                type = "Simple Ranged Weapon",
                category = "weapon",
                slot = "main_hand",
                rarity = "uncommon",
                costAmount = 220,
                weightAmount = 2.0,
                damageDice = "1d6",
                damageType = "piercing",
                weaponMastery = "Vex",
                range = "80/320",
                properties = arrayOf("ammunition", "two-handed"),
                isMagical = true,
                description = "Laminated yew limbs strung with braided sinew for uncanny accuracy.",
                tags = arrayOf("weapon:ranged", "shop"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "attack", value = 1),
                    Modifier(type = "bonus", target = "damage", value = 1)
                )
            ),
            Item(
                id = "",
                name = "Reinforced Buckler of Deflection",
                type = "Shield",
                category = "armor",
                slot = "off_hand",
                rarity = "uncommon",
                costAmount = 250,
                weightAmount = 5.0,
                armorClass = 2,
                isMagical = true,
                description = "A polished steel buckler inscribed with warding chevrons (+1 bonus AC on top of shield).",
                tags = arrayOf("shield", "shop"),
                modifiers = arrayOf(Modifier(type = "bonus", target = "ac", value = 1))
            ),
            Item(
                id = "",
                name = "Elixir of Heroic Grit",
                type = "Potion",
                category = "consumable",
                rarity = "uncommon",
                costAmount = 75,
                weightAmount = 0.5,
                isMagical = true,
                uses = 1,
                usesMax = 1,
                description = "A golden honey-spiced draught that steadies nerves before a dangerous battle.",
                tags = arrayOf("potion", "shop"),
                mechanics = ItemMechanics(
                    rechargeRule = "none",
                    onUseEffects = arrayOf(
                        ItemOnUseEffect(kind = "temp_hp", flatAmount = 10, summary = "+10 Temp HP"),
                        ItemOnUseEffect(
                            kind = "apply_modifier",
                            duration = "short_rest",
                            modifier = Modifier(type = "bonus", target = "saving_throws", value = 2, duration = "short_rest"),
                            summary = "+2 Saving Throws until Short Rest"
                        )
                    )
                )
            ),
            Item(
                id = "",
                name = "Boots of the Fleet Courier",
                type = "Wondrous Item",
                category = "magic_item",
                slot = "feet",
                rarity = "uncommon",
                costAmount = 280,
                weightAmount = 1.5,
                isMagical = true,
                requiresAttunement = false,
                uses = 2,
                usesMax = 2,
                description = "Supple leather boots stamped with tiny silver wings. Increases Speed by +5 ft and casts Misty Step (2/long rest).",
                tags = arrayOf("boots", "shop"),
                modifiers = arrayOf(Modifier(type = "bonus", target = "speed", value = 5)),
                mechanics = ItemMechanics(
                    grantedSpells = arrayOf(ItemGrantedSpell(spellId = "misty-step", spellName = "Misty Step", chargeCost = 1, castAtLevel = 2)),
                    rechargeRule = "long_rest",
                    rechargeDice = "all"
                )
            ),
            Item(
                id = "",
                name = "Antitoxin & Panacea Vial",
                type = "Potion",
                category = "consumable",
                rarity = "common",
                costAmount = 45,
                weightAmount = 0.5,
                uses = 1,
                usesMax = 1,
                description = "Bitter herbal distillate that purges venom and restores a spark of vitality.",
                tags = arrayOf("potion", "shop"),
                mechanics = ItemMechanics(
                    rechargeRule = "none",
                    onUseEffects = arrayOf(
                        ItemOnUseEffect(kind = "remove_condition", conditionName = "Poisoned", summary = "Cures Poisoned"),
                        ItemOnUseEffect(kind = "heal", dice = "1d4+2", summary = "Heal 1d4+2 HP")
                    )
                )
            ),
            Item(
                id = "",
                name = "Scout's Goggles of Twilight",
                type = "Wondrous Item",
                category = "magic_item",
                slot = "head",
                rarity = "uncommon",
                costAmount = 200,
                weightAmount = 0.5,
                isMagical = true,
                description = "Brass-rimmed smoked glass lenses that sharpen vision in dim caverns (+2 Initiative, +2 Perception).",
                tags = arrayOf("goggles", "shop"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "initiative", value = 2),
                    Modifier(type = "bonus", target = "perception", value = 2)
                )
            )
        )

        val cursedRelics = listOf(
            Item(
                id = "",
                name = "Ornate Silver Dagger",
                trueName = "Dagger of Greedy Whispers",
                type = "Simple Melee Weapon",
                category = "weapon",
                slot = "main_hand",
                rarity = "rare",
                costAmount = 500,
                weightAmount = 1.0,
                damageDice = "1d4",
                damageType = "piercing",
                weaponMastery = "Nick",
                properties = arrayOf("finesse", "light", "thrown"),
                isMagical = true,
                isCursed = true,
                requiresAttunement = true,
                shownEffect = "A razor-sharp silver dagger that feels remarkably balanced (+2 to hit & damage).",
                trueEffect = "+2 dagger with +1d6 necrotic damage, but CURSED: cannot be willingly unequipped and whispers greedy urges near gold.",
                description = "Tiny tarnished faces appear in the silver reflections only by candlelight.",
                tags = arrayOf("cursed", "weapon:simple", "mystery"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "attack", value = 2),
                    Modifier(type = "bonus", target = "damage", value = 2)
                ),
                mechanics = ItemMechanics(
                    extraDamage = arrayOf(ItemExtraDamage(dice = "1d6", damageType = "necrotic", condition = "cursed bite"))
                )
            ),
            Item(
                id = "",
                name = "Obsidian Signet Ring",
                trueName = "Ring of Reckless Fortitude",
                type = "Ring",
                category = "magic_item",
                slot = "finger",
                rarity = "uncommon",
                costAmount = 320,
                weightAmount = 0.1,
                isMagical = true,
                isCursed = true,
                requiresAttunement = true,
                shownEffect = "A cold volcanic-glass ring that grants fierce resilience (+2 AC, Necrotic Resistance).",
                trueEffect = "Grants +2 AC and Necrotic Resistance, but CURSED: reduces Initiative by -2 and refuses to slip off until Remove Curse is cast.",
                description = "Its matte black stone drinks in torchlight.",
                tags = arrayOf("cursed", "ring", "mystery"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "ac", value = 2),
                    Modifier(type = "bonus", target = "initiative", value = -2)
                ),
                mechanics = ItemMechanics(resistances = arrayOf("necrotic"))
            ),
            Item(
                id = "",
                name = "Velvet Gambler's Amulet",
                trueName = "Amulet of Loaded Fate",
                type = "Wondrous Item",
                category = "magic_item",
                slot = "neck",
                rarity = "uncommon",
                costAmount = 260,
                weightAmount = 0.2,
                isMagical = true,
                isCursed = true,
                requiresAttunement = true,
                shownEffect = "A lucky brass coin pendant granting +2 to Persuasion and Sleight of Hand.",
                trueEffect = "Grants +2 Persuasion & Sleight of Hand and Advantage on Deception, but CURSED: imposes -1 on Wisdom saves.",
                description = "A weighted brass coin suspended on faded crimson cord.",
                tags = arrayOf("cursed", "amulet", "social"),
                modifiers = arrayOf(
                    Modifier(type = "bonus", target = "persuasion", value = 2),
                    Modifier(type = "bonus", target = "sleight_of_hand", value = 2),
                    Modifier(type = "bonus", target = "wis_save", value = -1)
                ),
                mechanics = ItemMechanics(advantageOn = arrayOf("Deception"))
            )
        )

        val pool = when {
            helper == "shop_inventory" || lower.contains("shop") || lower.contains("merchant") || lower.contains("blacksmith") ->
                shopStock + bossHoard
            helper == "cursed_relics" || lower.contains("curse") || lower.contains("mystery") ->
                cursedRelics + bossHoard
            helper == "potion_pack" || lower.contains("potion") || lower.contains("alchem") || lower.contains("consumable") ->
                (bossHoard + shopStock).filter { it.category == "consumable" || it.usesMax != null } + bossHoard
            else -> bossHoard + shopStock
        }
        return pool.take(count)
    }

    private fun parseAverageDice(formula: String): Double {
        if (formula.isBlank()) return 0.0
        val regex = Regex("""(\d+)d(\d+)""", RegexOption.IGNORE_CASE)
        val match = regex.find(formula) ?: return formula.toDoubleOrNull() ?: 0.0
        val count = match.groupValues[1].toIntOrNull() ?: 1
        val sides = match.groupValues[2].toIntOrNull() ?: 6
        return count * ((sides + 1) / 2.0)
    }
}
