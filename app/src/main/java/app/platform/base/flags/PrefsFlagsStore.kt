package app.platform.base.flags

import android.content.SharedPreferences

/** Кэш включённых флагов в SharedPreferences: приложение работает по нему без сети и при старте. */
class PrefsFlagsStore(private val prefs: SharedPreferences) : FlagsStore {

    override fun load(): String? = prefs.getString(KEY_CACHE, null)

    override fun save(text: String) {
        prefs.edit().putString(KEY_CACHE, text).apply()
    }

    private companion object {
        const val KEY_CACHE = "cache"
    }
}
