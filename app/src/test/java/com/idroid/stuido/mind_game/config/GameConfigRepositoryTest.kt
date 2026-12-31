package com.idroid.stuido.mind_game.config

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.DifficultyConfig
import com.idroid.stuido.mind_game.core.logic.config.GameRemoteConfig
import com.idroid.stuido.mind_game.core.logic.config.GameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class GameConfigRepositoryTest {

    @Test
    fun `bundled config preserves current defaults`() {
        val asset = File("src/main/assets/game_config.json").readText()
        val config = GameConfigRepository(loadJson = { asset }).config
        val difficultyConfig = config.toDifficultyConfig()
        val defaults = DifficultyConfig.default()

        assertEquals(defaults.holes, difficultyConfig.holes)
        assertEquals(defaults.maxRetry, difficultyConfig.maxRetry)
        assertEquals("2026-10-15.1", config.configVersion)

        for (spec in BoardSpec.entries) {
            for (difficulty in difficultyConfig.availableDifficulties(spec)) {
                assertEquals(GameRules(3, 3), config.rulesFor("free", spec, difficulty))
                assertEquals(GameRules(3, 3), config.rulesFor("daily", spec, difficulty))
            }
        }
    }

    @Test
    fun `invalid json falls back and reports one error`() {
        var errorCount = 0
        var errorMessage: String? = null
        val repository = GameConfigRepository(
            loadJson = { "not json" },
            onError = {
                errorCount++
                errorMessage = it
            },
        )

        assertEquals(GameRemoteConfig(), repository.config)
        assertEquals(GameRemoteConfig(), repository.config)
        assertEquals(1, errorCount)
        assertNotNull(errorMessage)
    }

    @Test
    fun `missing json falls back to defaults`() {
        val repository = GameConfigRepository(
            loadJson = { null },
            onError = {},
        )

        assertEquals(GameRemoteConfig(), repository.config)
    }

    @Test
    fun `loader exception falls back to defaults`() {
        val repository = GameConfigRepository(
            loadJson = { error("unavailable") },
            onError = {},
        )

        assertEquals(GameRemoteConfig(), repository.config)
    }

    @Test
    fun `remote config uses remote json when non-blank`() {
        val remoteJson = """{"schema_version": 1, "config_version": "remote-2026-12-31.1"}"""
        val assetJson = File("src/main/assets/game_config.json").readText()
        var assetLoaded = false
        val repository = GameConfigRepository.fromRemoteJson(
            loadRemoteJson = { remoteJson },
            loadAssetJson = {
                assetLoaded = true
                assetJson
            },
            onError = {},
        )

        assertEquals("remote-2026-12-31.1", repository.config.configVersion)
        assertEquals(false, assetLoaded)
    }

    @Test
    fun `blank remote config falls back to assets json`() {
        val assetJson = File("src/main/assets/game_config.json").readText()
        val emptyRepo = GameConfigRepository.fromRemoteJson(
            loadRemoteJson = { "" },
            loadAssetJson = { assetJson },
            onError = {},
        )
        val blankRepo = GameConfigRepository.fromRemoteJson(
            loadRemoteJson = { "   \n\t  " },
            loadAssetJson = { assetJson },
            onError = {},
        )

        assertEquals("2026-10-15.1", emptyRepo.config.configVersion)
        assertEquals("2026-10-15.1", blankRepo.config.configVersion)
    }

    @Test
    fun `invalid remote json falls back to default config`() {
        var errorCount = 0
        val assetJson = File("src/main/assets/game_config.json").readText()
        val repository = GameConfigRepository.fromRemoteJson(
            loadRemoteJson = { "{invalid json" },
            loadAssetJson = { assetJson },
            onError = { errorCount++ },
        )

        assertEquals(GameRemoteConfig(), repository.config)
        assertEquals(1, errorCount)
    }

    @Test
    fun `debug and release remote config keys and fetch intervals`() {
        assertEquals("game_config_v1_debug", GameConfigRepository.remoteConfigKey(isDebug = true))
        assertEquals("game_config_v1", GameConfigRepository.remoteConfigKey(isDebug = false))
        assertEquals(0L, GameConfigRepository.minimumFetchIntervalSeconds(isDebug = true))
        assertEquals(43_200L, GameConfigRepository.minimumFetchIntervalSeconds(isDebug = false))
    }
}
