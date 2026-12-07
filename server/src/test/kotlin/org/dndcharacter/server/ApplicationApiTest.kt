package org.dndcharacter.server

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.dndcharacter.shared.model.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class ApplicationApiTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    @Test
    fun `health and rules endpoints return catalog and ok status`() = testApplication {
        val repo = InMemoryEngineRepository()
        application { configureDndServer(repo, port = 8081) }

        val healthRes = client.get("/api/engine/health")
        assertEquals(HttpStatusCode.OK, healthRes.status)
        val healthJson = json.parseToJsonElement(healthRes.bodyAsText()).jsonObject
        assertEquals("ok", healthJson["status"]?.jsonPrimitive?.content)

        val rulesRes = client.get("/api/engine/rules")
        assertEquals(HttpStatusCode.OK, rulesRes.status)
        val catalog = json.decodeFromString<RulesCatalog>(rulesRes.bodyAsText())
        assertTrue(catalog.classes.any { it.id == "druid" })
        assertTrue(catalog.items.any { it.id == "dagger" })
    }

    @Test
    fun `character lifecycle commands avatar export and lossless import`() = testApplication {
        val repo = InMemoryEngineRepository()
        application { configureDndServer(repo, port = 8081) }

        // 1. Create a Lv 3 Circle of the Moon Druid
        val createReq = CreateCharacterRequest(
            name = "Sylvara",
            raceId = "human",
            classId = "druid",
            subclassId = "druid-moon",
            level = 3,
            baseAbilities = mapOf("STR" to 10, "DEX" to 14, "CON" to 14, "INT" to 10, "WIS" to 16, "CHA" to 12),
            startingEquipmentIds = listOf("dagger")
        )
        val createRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(createReq))
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val createdSheet = json.decodeFromString<ResolvedCharacterSheet>(createRes.bodyAsText())
        val charId = createdSheet.character.id
        assertEquals("Sylvara", createdSheet.character.name)
        assertTrue(createdSheet.availableCompanions.isNotEmpty())

        // 2. Dispatch UPDATE_AVATAR & TAKE_DAMAGE
        val avatarDataUrl = "data:image/webp;base64,UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAfQ//73v/+BiOh/AAA="
        val avatarRes = client.post("/api/engine/characters/$charId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "UPDATE_AVATAR", textValue = avatarDataUrl)))
        }
        assertEquals(HttpStatusCode.OK, avatarRes.status)
        val avatarResult = json.decodeFromString<EngineResult>(avatarRes.bodyAsText())
        assertEquals(avatarDataUrl, avatarResult.character.imageUrl)

        val dmgRes = client.post("/api/engine/characters/$charId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "TAKE_DAMAGE", amount = 5, damageType = "slashing")))
        }
        assertEquals(HttpStatusCode.OK, dmgRes.status)
        val dmgResult = json.decodeFromString<EngineResult>(dmgRes.bodyAsText())
        assertEquals(createdSheet.character.hpCurrent - 5, dmgResult.character.hpCurrent)

        // 3. Export & Import round-trip with unknown item warning safety
        val exportRes = client.get("/api/engine/characters/$charId/export")
        assertEquals(HttpStatusCode.OK, exportRes.status)
        val bundle = json.decodeFromString<CharacterExportBundle>(exportRes.bodyAsText())
        assertEquals("Sylvara", bundle.character.name)
        assertEquals(avatarDataUrl, bundle.character.imageUrl)

        val tamperedBundle = bundle.copy(
            character = bundle.character.copy(
                inventory = (bundle.character.inventory ?: emptyArray()) + CharacterInventoryItem(
                    id = 999,
                    characterId = charId,
                    itemId = "non-existent-relic",
                    quantity = 1
                )
            )
        )
        val importRes = client.post("/api/engine/characters/import") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(tamperedBundle))
        }
        assertEquals(HttpStatusCode.Created, importRes.status)
        val imported = json.decodeFromString<CharacterImportResponse>(importRes.bodyAsText())
        assertNotEquals(charId, imported.importedId)
        assertEquals("Sylvara", imported.sheet.character.name)
        assertTrue(imported.warnings.any { it.contains("non-existent-relic") })

        // 4. Delete imported clone and verify 404 on subsequent GET
        val deleteRes = client.delete("/api/engine/characters/${imported.importedId}")
        assertEquals(HttpStatusCode.OK, deleteRes.status)
        val missingRes = client.get("/api/engine/characters/${imported.importedId}")
        assertEquals(HttpStatusCode.NotFound, missingRes.status)
    }

    @Test
    fun `dm bulk items alignment and battle map token sync work end to end`() = testApplication {
        val repo = InMemoryEngineRepository()
        application { configureDndServer(repo, port = 8081) }

        val createRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateCharacterRequest(
                        name = "Alden",
                        raceId = "human",
                        classId = "wizard",
                        level = 2
                    )
                )
            )
        }
        val aldenId = json.decodeFromString<ResolvedCharacterSheet>(createRes.bodyAsText()).character.id

        // Bulk item creation + assignment to Alden
        val magicWand = Item(
            id = "wand-of-sparks",
            name = "Wand of Sparks",
            type = "Wand",
            category = "gear",
            isMagical = true
        )
        val bulkRes = client.post("/api/engine/dm/items/bulk") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BulkCreateItemsRequest(
                        items = listOf(magicWand),
                        assignToCharacterIds = listOf(aldenId)
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Created, bulkRes.status)
        val bulkPayload = json.decodeFromString<BulkCreateItemsResponse>(bulkRes.bodyAsText())
        assertEquals(1, bulkPayload.assignedCharactersCount)

        // Verify Alden received the item
        val aldenAfter = json.decodeFromString<ResolvedCharacterSheet>(
            client.get("/api/engine/characters/$aldenId").bodyAsText()
        )
        assertTrue(aldenAfter.character.inventory?.any { it.itemId == "wand-of-sparks" } == true)

        // Update alignment via DM endpoint
        val alignRes = client.post("/api/engine/dm/alignment") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateAlignmentRequest(characterId = aldenId, alignment = "Chaotic Good")))
        }
        assertEquals(HttpStatusCode.OK, alignRes.status)
        val aligned = json.decodeFromString<ResolvedCharacterSheet>(
            client.get("/api/engine/characters/$aldenId").bodyAsText()
        )
        assertEquals("Chaotic Good", aligned.character.alignment)

        // Sync party tokens to Battle Map & move Alden's token
        val syncRes = client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(BattleMapCommand(type = "SYNC_PARTY_TOKENS")))
        }
        assertEquals(HttpStatusCode.OK, syncRes.status)
        val mapAfterSync = json.decodeFromString<BattleMapStatePayload>(syncRes.bodyAsText())
        assertTrue(mapAfterSync.activeScene.tokens.any { it.id == "char-$aldenId" })

        val moveRes = client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BattleMapCommand(type = "MOVE_TOKEN", tokenId = "char-$aldenId", xFt = 45.0, yFt = 35.0)
                )
            )
        }
        assertEquals(HttpStatusCode.OK, moveRes.status)
        val movedToken = json.decodeFromString<BattleMapStatePayload>(moveRes.bodyAsText())
            .activeScene.tokens.first { it.id == "char-$aldenId" }
        assertEquals(45.0, movedToken.xFt)
        assertEquals(35.0, movedToken.yFt)
    }

    @Test
    fun `live SSE broadcast flows emit real-time sheet and map updates on DM actions`() = testApplication {
        val repo = InMemoryEngineRepository()
        val sheetFlow = MutableSharedFlow<ResolvedCharacterSheet>(replay = 8, extraBufferCapacity = 16)
        val mapFlow = MutableSharedFlow<BattleMapStatePayload>(replay = 8, extraBufferCapacity = 16)
        application {
            configureDndServer(
                repo = repo,
                port = 8081,
                battleMapFlow = mapFlow,
                characterUpdateFlow = sheetFlow,
                connectedMapClients = AtomicInteger(1)
            )
        }

        // Invalid SSE stream ID returns 400
        val badStream = client.get("/api/engine/characters/not-an-id/stream")
        assertEquals(HttpStatusCode.BadRequest, badStream.status)

        val createRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateCharacterRequest(name = "Lyra", raceId = "human", classId = "wizard", level = 1)
                )
            )
        }
        val lyraId = json.decodeFromString<ResolvedCharacterSheet>(createRes.bodyAsText()).character.id

        // 1. DM awards XP -> characterUpdateFlow broadcasts updated sheet live
        val xpRes = client.post("/api/engine/characters/$lyraId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "ADD_XP", amount = 350)))
        }
        assertEquals(HttpStatusCode.OK, xpRes.status)
        assertTrue(
            sheetFlow.replayCache.any { it.character.id == lyraId && it.character.xp == 350 },
            "Expected live sheet_update broadcast with XP = 350"
        )

        // 2. Avatar update -> both characterUpdateFlow and battleMapFlow broadcast live
        val avatarUrl = "data:image/webp;base64,AAAA"
        val avatarRes = client.post("/api/engine/characters/$lyraId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "UPDATE_AVATAR", textValue = avatarUrl)))
        }
        assertEquals(HttpStatusCode.OK, avatarRes.status)
        assertTrue(
            sheetFlow.replayCache.any { it.character.id == lyraId && it.character.imageUrl == avatarUrl },
            "Expected live sheet_update broadcast with updated avatar"
        )
        assertTrue(mapFlow.replayCache.isNotEmpty(), "Expected live battleMapFlow broadcast after avatar update")
    }

    @Test
    fun `wild shape morphs druid hero token while familiars spawn rename and despawn linked companion tokens`() = testApplication {
        val repo = InMemoryEngineRepository()
        val mapFlow = MutableSharedFlow<BattleMapStatePayload>(replay = 8, extraBufferCapacity = 16)
        application {
            configureDndServer(repo = repo, port = 8081, battleMapFlow = mapFlow)
        }

        val druidId = json.decodeFromString<ResolvedCharacterSheet>(
            client.post("/api/engine/characters") {
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateCharacterRequest(
                            name = "Sylvara",
                            raceId = "human",
                            classId = "druid",
                            subclassId = "druid-moon",
                            level = 3,
                            baseAbilities = mapOf("STR" to 10, "DEX" to 14, "CON" to 14, "INT" to 10, "WIS" to 16, "CHA" to 12)
                        )
                    )
                )
            }.bodyAsText()
        ).character.id

        val wizardId = json.decodeFromString<ResolvedCharacterSheet>(
            client.post("/api/engine/characters") {
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateCharacterRequest(name = "Alden", raceId = "human", classId = "wizard", level = 2)
                    )
                )
            }.bodyAsText()
        ).character.id

        // Place party tokens on map
        client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(BattleMapCommand(type = "SYNC_PARTY_TOKENS")))
        }

        // 1. Sylvara enters Wild Shape: Brown Bear -> char-<druidId> morphs to Large (10 ft.), NO comp-<druidId> duplicate!
        val wsRes = client.post("/api/engine/characters/$druidId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "ws-brown-bear")))
        }
        assertEquals(HttpStatusCode.OK, wsRes.status)

        val mapAfterWs = json.decodeFromString<BattleMapStatePayload>(client.get("/api/engine/battlemap").bodyAsText())
        val druidTok = mapAfterWs.activeScene.tokens.first { it.id == "char-$druidId" }
        assertEquals("Large", druidTok.sizeCategory)
        assertEquals(10.0, druidTok.sizeFt)
        assertEquals(16, druidTok.ac) // Moon 13 + WIS (+3)
        assertEquals(40, druidTok.speedFt)
        assertTrue(druidTok.name.contains("Brown Bear"))
        assertFalse(mapAfterWs.activeScene.tokens.any { it.id == "comp-$druidId" }, "Wild Shape must morph hero token, not duplicate companion token")

        // Revert Wild Shape -> char-<druidId> returns to Medium (5 ft.)
        client.post("/api/engine/characters/$druidId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "SET_COMPANION_FORM", targetId = null)))
        }
        val mapAfterRevert = json.decodeFromString<BattleMapStatePayload>(client.get("/api/engine/battlemap").bodyAsText())
        val revertedTok = mapAfterRevert.activeScene.tokens.first { it.id == "char-$druidId" }
        assertEquals("Medium", revertedTok.sizeCategory)
        assertEquals(5.0, revertedTok.sizeFt)
        assertEquals("Sylvara", revertedTok.name)

        // 2. Alden summons Owl Familiar & renames it "Archimedes" -> spawns linked Tiny comp-<wizardId> token!
        client.post("/api/engine/characters/$wizardId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "SET_COMPANION_FORM", targetId = "fam-owl")))
        }
        client.post("/api/engine/characters/$wizardId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "RENAME_COMPANION", textValue = "Archimedes")))
        }
        val mapWithOwl = json.decodeFromString<BattleMapStatePayload>(client.get("/api/engine/battlemap").bodyAsText())
        val owlTok = mapWithOwl.activeScene.tokens.find { it.id == "comp-$wizardId" }
        assertNotNull(owlTok, "Expected linked comp-$wizardId token on Battle Map")
        assertEquals("Archimedes (Alden)", owlTok!!.name)
        assertEquals("Tiny", owlTok.sizeCategory)
        assertEquals(2.5, owlTok.sizeFt)
        assertEquals(60, owlTok.speedFt)
        assertEquals("alive", owlTok.state)

        // Owl drops to 0 HP -> Battle Map companion token immediately reflects dead state
        client.post("/api/engine/characters/$wizardId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "UPDATE_COMPANION_HP", amount = -5)))
        }
        val mapOwlDown = json.decodeFromString<BattleMapStatePayload>(client.get("/api/engine/battlemap").bodyAsText())
        assertEquals("dead", mapOwlDown.activeScene.tokens.first { it.id == "comp-$wizardId" }.state)

        // Dismiss Owl -> comp-<wizardId> removed from map
        client.post("/api/engine/characters/$wizardId/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GameCommandPayload(type = "SET_COMPANION_FORM", targetId = null)))
        }
        val mapDismissed = json.decodeFromString<BattleMapStatePayload>(client.get("/api/engine/battlemap").bodyAsText())
        assertFalse(mapDismissed.activeScene.tokens.any { it.id == "comp-$wizardId" })
        assertTrue(mapFlow.replayCache.isNotEmpty(), "Expected live battleMapFlow SSE broadcasts on companion changes")
    }

    @Test
    fun `character creation preview and level 1 to 20 builder honor 2024 rules without side effects`() = testApplication {
        val monkClass = RuleClass(
            id = "monk", name = "Monk", hitDie = 8, savingThrows = arrayOf("STR", "DEX"),
            weaponProficiencies = arrayOf("Simple", "Martial (Light)")
        )
        val fighterClass = RuleClass(
            id = "fighter", name = "Fighter", hitDie = 10, savingThrows = arrayOf("STR", "CON"),
            armorProficiencies = arrayOf("Light", "Medium", "Heavy", "Shields"),
            weaponProficiencies = arrayOf("Simple", "Martial")
        )
        val wizardClass = RuleClass(
            id = "wizard", name = "Wizard", hitDie = 6, savingThrows = arrayOf("INT", "WIS"),
            spellcastingAbility = "INT", spellcastingType = "full", spellPrepMode = "spellbook",
            weaponProficiencies = arrayOf("Simple")
        )
        val battleMaster = Subclass(
            id = "fighter-battle-master", classId = "fighter", name = "Battle Master",
            description = "Master of combat maneuvers"
        )
        val leatherArmor = Item(
            id = "leather", name = "Leather Armor", type = "Light Armor", category = "armor",
            armorClass = 11, tags = arrayOf("armor:light")
        )
        val longsword = Item(
            id = "longsword", name = "Longsword", type = "Martial Melee Weapon", category = "weapon",
            damageDice = "1d8", versatileDice = "1d10", damageType = "slashing", weaponMastery = "Sap",
            properties = arrayOf("versatile"), tags = arrayOf("weapon:martial", "weapon:melee")
        )
        val alertFeat = RuleFeat(id = "alert", name = "Alert", category = "origin", description = "+PB Init")
        val toughFeat = RuleFeat(
            id = "tough", name = "Tough", category = "origin", description = "+2 HP/level",
            modifiers = arrayOf(Modifier(type = "bonus", target = "hp_per_level", value = 2))
        )
        val fireBolt = Spell(id = "fire-bolt", name = "Fire Bolt", level = 0, school = "Evocation", classes = arrayOf("wizard"))
        val mageHand = Spell(id = "mage-hand", name = "Mage Hand", level = 0, school = "Conjuration", classes = arrayOf("wizard"))
        val shieldSpell = Spell(id = "shield", name = "Shield", level = 1, school = "Abjuration", classes = arrayOf("wizard"))
        val sleepSpell = Spell(id = "sleep", name = "Sleep", level = 1, school = "Enchantment", classes = arrayOf("wizard"))
        val richCatalog = RulesCatalog(
            classes = arrayOf(monkClass, fighterClass, wizardClass),
            subclasses = arrayOf(battleMaster),
            races = arrayOf(RaceEntry(id = "human", name = "Human"), RaceEntry(id = "halfling", name = "Halfling")),
            feats = arrayOf(alertFeat, toughFeat),
            items = arrayOf(leatherArmor, longsword),
            spells = arrayOf(fireBolt, mageHand, shieldSpell, sleepSpell)
        )
        val repo = InMemoryEngineRepository(initialCatalog = richCatalog)
        application { configureDndServer(repo, port = 8081) }

        // 1. Stateless preview returns resolved Lv 5 Fighter sheet with 0 DB writes
        val fighterReq = CreateCharacterRequest(
            name = "Kael",
            raceId = "human",
            classId = "fighter",
            subclassId = "fighter-battle-master",
            level = 5,
            baseAbilities = mapOf("STR" to 15, "DEX" to 14, "CON" to 14, "INT" to 10, "WIS" to 12, "CHA" to 8),
            backgroundBonuses = mapOf("STR" to 2, "CON" to 1),
            asiBonuses = mapOf("STR" to 2),
            originFeatId = "alert",
            humanOriginFeatId = "tough",
            skillProficiencies = listOf("athletics", "perception"),
            featureChoices = mapOf("fighter:fighting-style:1" to "fs-dueling", "subclass:battle-master:maneuver:1" to "man-trip"),
            masteredWeaponIds = listOf("longsword"),
            startingEquipmentIds = listOf("longsword"),
            startingGp = 75,
            imageUrl = "data:image/webp;base64,AA==",
            backstory = "Veteran captain."
        )
        val previewRes = client.post("/api/engine/characters/preview") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(fighterReq))
        }
        assertEquals(HttpStatusCode.OK, previewRes.status)
        val previewSheet = json.decodeFromString<ResolvedCharacterSheet>(previewRes.bodyAsText())
        assertEquals(0, repo.getAllCharacters().size, "Preview must NOT persist characters to DB")
        assertEquals(19, previewSheet.abilityScores.first { it.ability == "str" }.effectiveValue) // 15 + 2 BG + 2 ASI
        assertTrue(previewSheet.weaponMasteryLimit >= 3)
        assertTrue(previewSheet.featureChoiceSlots.isNotEmpty())

        // Persist the Lv 5 Fighter and verify all fields saved cleanly
        val createdFighterRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(fighterReq))
        }
        assertEquals(HttpStatusCode.Created, createdFighterRes.status)
        val createdFighter = json.decodeFromString<ResolvedCharacterSheet>(createdFighterRes.bodyAsText())
        assertEquals(5, createdFighter.character.level)
        assertEquals(75, createdFighter.character.gp)
        assertEquals("data:image/webp;base64,AA==", createdFighter.character.imageUrl)
        assertEquals("Veteran captain.", createdFighter.character.backstory)
        assertTrue(createdFighter.character.inspiration, "2024 Human Resourceful starts with Heroic Inspiration")
        assertTrue(createdFighter.masteredWeaponIds.contains("longsword"))
        // Lv 5 Fighter (d10: 10 + 4*6 = 34) + CON 15 (+2 * 5 = 10) + Tough (+2 * 5 = 10) = 54 HP
        assertEquals(54, createdFighter.character.hpMax)

        // 2. Lv 1 Halfling Monk: Size == "Small" and smart auto-equip does NOT equip armor (preserving Unarmored Defense AC 16!)
        val halflingMonkRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateCharacterRequest(
                        name = "Pip",
                        raceId = "halfling",
                        classId = "monk",
                        level = 1,
                        baseAbilities = mapOf("STR" to 8, "DEX" to 16, "CON" to 14, "INT" to 10, "WIS" to 16, "CHA" to 10),
                        startingEquipmentIds = listOf("leather")
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Created, halflingMonkRes.status)
        val monkSheet = json.decodeFromString<ResolvedCharacterSheet>(halflingMonkRes.bodyAsText())
        assertEquals("Small", monkSheet.character.size)
        assertEquals(16, monkSheet.combatStats.armorClass) // 10 + 3 DEX + 3 WIS Unarmored Defense!
        assertEquals(false, monkSheet.character.inventory?.firstOrNull()?.equipped)

        // 3. Lv 1 Human Wizard: explicit spellbook vs prepared split
        val wizRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateCharacterRequest(
                        name = "Lyra",
                        raceId = "human",
                        classId = "wizard",
                        level = 1,
                        selectedSpellIds = listOf("fire-bolt", "mage-hand", "shield", "sleep"),
                        preparedSpellIds = listOf("fire-bolt", "mage-hand", "shield")
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Created, wizRes.status)
        val wizSheet = json.decodeFromString<ResolvedCharacterSheet>(wizRes.bodyAsText())
        assertTrue(wizSheet.knownSpells.any { it.spell.id == "shield" && it.prepared })
        assertTrue(wizSheet.knownSpells.any { it.spell.id == "sleep" && !it.prepared })
    }

    @Test
    fun testArchiveAndRestoreExcludesFromDmAndBattleMap() = testApplication {
        val repo = InMemoryEngineRepository()
        application { configureDndServer(repo, port = 8081) }

        val createRes = client.post("/api/engine/characters") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateCharacterRequest(name = "Retired Hero", raceId = "human", classId = "fighter", level = 3)))
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val created = json.decodeFromString<ResolvedCharacterSheet>(createRes.bodyAsText())
        val heroId = created.character.id

        // Sync party tokens onto Battle Map -> hero token appears
        val syncBefore = client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(BattleMapCommand(type = "SYNC_PARTY_TOKENS")))
        }
        val mapBefore = json.decodeFromString<BattleMapStatePayload>(syncBefore.bodyAsText())
        assertTrue(mapBefore.activeScene.tokens.any { it.characterId == heroId })

        // Archive character -> removed from DM players, default characters, AND Battle Map!
        val archiveRes = client.post("/api/engine/characters/$heroId/archive") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ArchiveCharacterRequest(archived = true)))
        }
        assertEquals(HttpStatusCode.OK, archiveRes.status)
        val archivedSheet = json.decodeFromString<ResolvedCharacterSheet>(archiveRes.bodyAsText())
        assertTrue(archivedSheet.character.isArchived)

        val dmPlayersAfterArchive = json.decodeFromString<List<ResolvedCharacterSheet>>(
            client.get("/api/engine/dm/players").bodyAsText()
        )
        assertTrue(dmPlayersAfterArchive.none { it.character.id == heroId }, "Archived hero must not appear in DM Control Center")

        val activeChars = json.decodeFromString<List<ResolvedCharacterSheet>>(
            client.get("/api/engine/characters").bodyAsText()
        )
        assertTrue(activeChars.none { it.character.id == heroId }, "Archived hero must not appear in default active characters list")

        val allCharsInclArchived = json.decodeFromString<List<ResolvedCharacterSheet>>(
            client.get("/api/engine/characters?includeArchived=true").bodyAsText()
        )
        assertTrue(allCharsInclArchived.any { it.character.id == heroId && it.character.isArchived })

        // Battle Map must immediately drop the archived hero's token and SYNC_PARTY_TOKENS must not re-add it
        val syncWhileArchived = client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(BattleMapCommand(type = "SYNC_PARTY_TOKENS")))
        }
        val mapWhileArchived = json.decodeFromString<BattleMapStatePayload>(syncWhileArchived.bodyAsText())
        assertTrue(
            mapWhileArchived.activeScene.tokens.none { it.characterId == heroId },
            "Archived hero must not be available on the Battle Map"
        )

        // Restore character -> back in DM Control Center, active characters, and Battle Map sync!
        val restoreRes = client.post("/api/engine/characters/$heroId/archive") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ArchiveCharacterRequest(archived = false)))
        }
        assertEquals(HttpStatusCode.OK, restoreRes.status)
        val restoredSheet = json.decodeFromString<ResolvedCharacterSheet>(restoreRes.bodyAsText())
        assertFalse(restoredSheet.character.isArchived)

        val dmPlayersAfterRestore = json.decodeFromString<List<ResolvedCharacterSheet>>(
            client.get("/api/engine/dm/players").bodyAsText()
        )
        assertTrue(dmPlayersAfterRestore.any { it.character.id == heroId })

        val syncAfterRestore = client.post("/api/engine/battlemap/commands") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(BattleMapCommand(type = "SYNC_PARTY_TOKENS")))
        }
        val mapAfterRestore = json.decodeFromString<BattleMapStatePayload>(syncAfterRestore.bodyAsText())
        assertTrue(mapAfterRestore.activeScene.tokens.any { it.characterId == heroId })
    }
}
