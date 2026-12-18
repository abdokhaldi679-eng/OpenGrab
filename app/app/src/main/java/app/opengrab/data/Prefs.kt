package app.opengrab.data

import android.content.Context

/** Réglages persistants (SharedPreferences) : URL du backend d'extraction. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("opengrab_prefs", Context.MODE_PRIVATE)

    var backendUrl: String
        get() = sp.getString(KEY_BACKEND, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_BACKEND
        set(value) {
            sp.edit().putString(KEY_BACKEND, normalize(value)).apply()
        }

    companion object {
        const val DEFAULT_BACKEND = "http://10.0.2.2:8000"
        private const val KEY_BACKEND = "backend_url"

        fun normalize(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return DEFAULT_BACKEND
            if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
                value = "http://$value"
            }
            return value.trimEnd('/')
        }
    }
}
