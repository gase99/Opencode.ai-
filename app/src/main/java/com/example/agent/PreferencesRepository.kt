package com.example.agent

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.agentDataStore: DataStore<Preferences> by preferencesDataStore(name = "agent_keys_prefs")

data class StoredCredentials(
    val openCodeKey: String = "",
    val geminiKey: String = "",
    val gitHubToken: String = "",
    val activeSessionId: String = "",
    val selectedProvider: LlmProvider = LlmProvider.GEMINI,
    val selectedModelId: String = "gemini-4-hydrogen",
)

/**
 * ذخیره‌سازی امن و محلی کلیدها و تنظیمات کاربر با استفاده از Jetpack DataStore.
 */
class PreferencesRepository(private val context: Context) {

    private object Keys {
        val OPENCODE_KEY = stringPreferencesKey("opencode_api_key")
        val GEMINI_KEY = stringPreferencesKey("gemini_api_key")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val ACTIVE_SESSION_ID = stringPreferencesKey("active_session_id")
        val SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
    }

    val credentialsFlow: Flow<StoredCredentials> = context.agentDataStore.data.map { prefs ->
        val providerName = prefs[Keys.SELECTED_PROVIDER] ?: LlmProvider.GEMINI.name
        val provider = runCatching { LlmProvider.valueOf(providerName) }.getOrDefault(LlmProvider.GEMINI)
        StoredCredentials(
            openCodeKey = prefs[Keys.OPENCODE_KEY].orEmpty(),
            geminiKey = prefs[Keys.GEMINI_KEY].orEmpty(),
            gitHubToken = prefs[Keys.GITHUB_TOKEN].orEmpty(),
            activeSessionId = prefs[Keys.ACTIVE_SESSION_ID].orEmpty(),
            selectedProvider = provider,
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: "gemini-4-hydrogen",
        )
    }

    suspend fun saveKeys(openCodeKey: String, geminiKey: String, gitHubToken: String) {
        context.agentDataStore.edit { prefs ->
            prefs[Keys.OPENCODE_KEY] = openCodeKey.trim()
            prefs[Keys.GEMINI_KEY] = geminiKey.trim()
            prefs[Keys.GITHUB_TOKEN] = gitHubToken.trim()
        }
    }

    suspend fun saveSelection(provider: LlmProvider, modelId: String) {
        context.agentDataStore.edit { prefs ->
            prefs[Keys.SELECTED_PROVIDER] = provider.name
            prefs[Keys.SELECTED_MODEL_ID] = modelId
        }
    }

    suspend fun saveActiveSessionId(sessionId: String) {
        context.agentDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SESSION_ID] = sessionId
        }
    }

    suspend fun clearAllKeys() {
        context.agentDataStore.edit { prefs ->
            prefs.remove(Keys.OPENCODE_KEY)
            prefs.remove(Keys.GEMINI_KEY)
            prefs.remove(Keys.GITHUB_TOKEN)
        }
    }
}
