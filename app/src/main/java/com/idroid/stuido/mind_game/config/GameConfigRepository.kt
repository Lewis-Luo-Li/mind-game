package com.idroid.stuido.mind_game.config

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import com.idroid.stuido.mind_game.BuildConfig
import com.idroid.stuido.mind_game.core.logic.config.GameConfigParser
import com.idroid.stuido.mind_game.core.logic.config.GameRemoteConfig

class GameConfigRepository(
    private val loadJson: () -> String?,
    private val onError: (String) -> Unit = { Log.w(TAG, it) },
) {
    val config: GameRemoteConfig by lazy { loadConfig() }

    private fun loadConfig(): GameRemoteConfig {
        val json = try {
            loadJson()
        } catch (exception: Exception) {
            return fallback(exception.message ?: "Failed to load game config.")
        } ?: return fallback("Game config is missing.")

        return GameConfigParser.parse(json).fold(
            onSuccess = { it },
            onFailure = { exception ->
                fallback(exception.message ?: "Failed to parse game config.")
            },
        )
    }

    private fun fallback(reason: String): GameRemoteConfig {
        onError(reason)
        return GameRemoteConfig()
    }

    companion object {
        private const val TAG = "GameConfigRepository"
        internal const val REMOTE_CONFIG_KEY_DEBUG = "game_config_v1_debug"
        internal const val REMOTE_CONFIG_KEY_RELEASE = "game_config_v1"
        internal const val FETCH_INTERVAL_DEBUG_SECONDS = 0L
        internal const val FETCH_INTERVAL_RELEASE_SECONDS = 43_200L

        internal fun remoteConfigKey(isDebug: Boolean): String =
            if (isDebug) REMOTE_CONFIG_KEY_DEBUG else REMOTE_CONFIG_KEY_RELEASE

        internal fun minimumFetchIntervalSeconds(isDebug: Boolean): Long =
            if (isDebug) FETCH_INTERVAL_DEBUG_SECONDS else FETCH_INTERVAL_RELEASE_SECONDS

        internal fun fromRemoteJson(
            loadRemoteJson: () -> String?,
            loadAssetJson: () -> String?,
            onError: (String) -> Unit = { Log.w(TAG, it) },
        ): GameConfigRepository = GameConfigRepository(
            loadJson = {
                val remoteJson = loadRemoteJson()
                if (!remoteJson.isNullOrBlank()) remoteJson else loadAssetJson()
            },
            onError = onError,
        )

        fun fromAssets(context: Context): GameConfigRepository = GameConfigRepository(
            loadJson = { readAssetJson(context) },
        )

        fun fromRemoteConfig(context: Context): GameConfigRepository {
            val key = remoteConfigKey(BuildConfig.DEBUG)
            val remoteConfig = Firebase.remoteConfig
            remoteConfig.setConfigSettingsAsync(
                remoteConfigSettings {
                    minimumFetchIntervalInSeconds = minimumFetchIntervalSeconds(BuildConfig.DEBUG)
                },
            )
            remoteConfig.setDefaultsAsync(mapOf(key to ""))
            return fromRemoteJson(
                loadRemoteJson = { remoteConfig.getString(key) },
                loadAssetJson = { readAssetJson(context) },
            )
        }

        private fun readAssetJson(context: Context): String =
            context.assets.open("game_config.json").bufferedReader().use { it.readText() }
    }
}
