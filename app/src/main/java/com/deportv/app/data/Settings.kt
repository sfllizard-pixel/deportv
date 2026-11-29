package com.deportv.app.data

import android.content.Context

class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("deportv", Context.MODE_PRIVATE)

    var config: XtreamConfig?
        get() {
            val s = p.getString("server", null) ?: return null
            val u = p.getString("user", null) ?: return null
            val pw = p.getString("pass", null) ?: return null
            return XtreamConfig(s, u, pw, p.getString("format", "ts") ?: "ts")
        }
        set(v) {
            p.edit().apply {
                val changed = v == null || p.getString("server", null) != v.server || p.getString("user", null) != v.username
                if (changed) { putLong("lastCh", 0); putLong("last", 0) }
                if (v == null) { remove("server"); remove("user"); remove("pass") }
                else { putString("server", v.server); putString("user", v.username); putString("pass", v.password); putString("format", v.format) }
            }.apply()
        }

    /** Equipos favoritos separados por comas, p.ej. "Barcelona, Girona" */
    var favoriteTeams: String
        get() = p.getString("fav", "") ?: ""
        set(v) = p.edit().putString("fav", v).apply()

    val favoriteList: List<String> get() = favoriteTeams.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** true = reproductor propio; false = VLC/MX u otro externo */
    var internalPlayer: Boolean
        get() = p.getBoolean("internal", true)
        set(v) = p.edit().putBoolean("internal", v).apply()

    /** Categorías elegidas a mano (vacío = detección automática de deportes) */
    var categoryIds: Set<String>
        get() = p.getStringSet("cats", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("cats", v).apply()

    var lastRefresh: Long
        get() = p.getLong("last", 0)
        set(v) = p.edit().putLong("last", v).apply()

    var lastCrests: Long
        get() = p.getLong("lastCrests", 0)
        set(v) = p.edit().putLong("lastCrests", v).apply()

    var lastChannelsRefresh: Long
        get() = p.getLong("lastCh", 0)
        set(v) = p.edit().putLong("lastCh", v).apply()

    /** Cada cuántas horas se actualiza la guía sola (0 = solo a mano). */
    var autoRefreshHours: Int
        get() = p.getInt("autoH", 12)
        set(v) = p.edit().putInt("autoH", v).apply()

    /** Canales favoritos (ids de stream, en el orden en que se añadieron). */
    var favoriteChannels: List<Int>
        get() = (p.getString("favCh", "") ?: "").split(',').mapNotNull { it.trim().toIntOrNull() }
        set(v) = p.edit().putString("favCh", v.joinToString(",")).apply()

    /** Última categoría abierta en la lista de canales. */
    var lastCategory: String?
        get() = p.getString("lastCat", null)
        set(v) = p.edit().putString("lastCat", v).apply()
}
