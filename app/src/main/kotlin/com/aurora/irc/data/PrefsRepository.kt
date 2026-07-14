package com.aurora.irc.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** User preferences, with Aurora's colorful light look as the default. */
data class AuroraPrefs(
    val theme: ThemeMode = ThemeMode.LIGHT,
    val amoled: Boolean = false,
    val dynamicColor: Boolean = false,
    // Default OFF: auto-loading images from untrusted IRC messages would leak
    // the user's IP to arbitrary hosts (tracking pixels). Opt-in in Settings.
    val imagePreviews: Boolean = false,
    val highlightKeywords: List<String> = emptyList(),
    val nick: String = "",
    val channel: String = "##aurora-lounge",
    val saslAccount: String = "",
    /** Stored in plaintext DataStore — acceptable for an IRC client, but noted. */
    val saslPassword: String = "",
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("aurora_prefs")

/** DataStore-backed settings. Call [initialize] once from the Application. */
object PrefsRepository {

    private val KEY_THEME = stringPreferencesKey("theme")
    private val KEY_AMOLED = booleanPreferencesKey("amoled")
    private val KEY_DYNAMIC = booleanPreferencesKey("dynamic_color")
    private val KEY_IMAGE_PREVIEWS = booleanPreferencesKey("image_previews")
    private val KEY_HIGHLIGHTS = stringPreferencesKey("highlight_keywords")
    private val KEY_NICK = stringPreferencesKey("nick")
    private val KEY_CHANNEL = stringPreferencesKey("channel")
    private val KEY_SASL_ACCOUNT = stringPreferencesKey("sasl_account")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var store: DataStore<Preferences>? = null

    fun initialize(context: Context) {
        if (store == null) store = context.applicationContext.dataStore
    }

    val flow: Flow<AuroraPrefs>
        get() = store?.data?.map(::fromPreferences) ?: emptyFlow()

    fun setTheme(mode: ThemeMode) = edit { it[KEY_THEME] = mode.name }
    fun setAmoled(enabled: Boolean) = edit { it[KEY_AMOLED] = enabled }
    fun setDynamicColor(enabled: Boolean) = edit { it[KEY_DYNAMIC] = enabled }
    fun setImagePreviews(enabled: Boolean) = edit { it[KEY_IMAGE_PREVIEWS] = enabled }

    fun setHighlightKeywords(keywords: List<String>) = edit {
        it[KEY_HIGHLIGHTS] = keywords.joinToString("\n")
    }

    fun setIdentity(nick: String, channel: String) = edit {
        it[KEY_NICK] = nick
        it[KEY_CHANNEL] = channel
    }

    fun setSasl(account: String, password: String) {
        edit { it[KEY_SASL_ACCOUNT] = account }
        // Password never touches plaintext DataStore — encrypted at rest.
        SecureStore.setSaslPassword(password)
    }

    private fun edit(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        val s = store ?: return
        scope.launch { s.edit { prefs -> transform(prefs) } }
    }

    private fun fromPreferences(prefs: Preferences): AuroraPrefs = AuroraPrefs(
        theme = prefs[KEY_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.LIGHT,
        amoled = prefs[KEY_AMOLED] ?: false,
        dynamicColor = prefs[KEY_DYNAMIC] ?: false,
        imagePreviews = prefs[KEY_IMAGE_PREVIEWS] ?: false,
        highlightKeywords = prefs[KEY_HIGHLIGHTS]?.split("\n")?.filter { it.isNotBlank() }
            ?: emptyList(),
        nick = prefs[KEY_NICK].orEmpty(),
        channel = prefs[KEY_CHANNEL] ?: "##aurora-lounge",
        saslAccount = prefs[KEY_SASL_ACCOUNT].orEmpty(),
        saslPassword = SecureStore.saslPassword(),
    )
}
