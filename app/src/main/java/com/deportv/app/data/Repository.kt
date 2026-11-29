package com.deportv.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Datos de la app guardados en la tele:
 *  - categories.json / channels.json: lista completa de canales (se renueva como mucho 1 vez al día)
 *  - events.json: eventos deportivos de los próximos 3 días (guía, cada X horas)
 * Al abrir la app se usa lo guardado al instante; las descargas van en segundo plano.
 */
class Repository(private val ctx: Context, val settings: Settings) {

    private val cacheFile = File(ctx.filesDir, "events.json")
    private val catsFile = File(ctx.filesDir, "categories.json")
    private val channelsFile = File(ctx.filesDir, "channels.json")
    private val crestsFile = File(ctx.filesDir, "crests.json")

    data class RefreshResult(val events: List<SportEvent>, val channelCount: Int, val usedFallback: Boolean)

    companion object {
        /** Una sola actualización a la vez (app y tarea en segundo plano comparten proceso). */
        val lock = Mutex()
        const val CHANNELS_MAX_AGE = 24 * 3600_000L
    }

    /** ¿Toca actualizar la guía según el ajuste "cada X horas"? */
    fun epgIsStale(now: Long = System.currentTimeMillis()): Boolean {
        val h = settings.autoRefreshHours
        if (!cacheFile.exists() || !channelsFile.exists()) return true
        if (h <= 0) return false
        return now - settings.lastRefresh > h * 3600_000L
    }

    /**
     * @param forceChannels true = volver a descargar la lista de canales aunque sea reciente
     */
    suspend fun refresh(forceChannels: Boolean = false, progress: (String) -> Unit = {}): RefreshResult = lock.withLock {
        val cfg = settings.config ?: error("Configura tu IPTV primero")
        val client = XtreamClient(cfg)
        val now = System.currentTimeMillis()
        val from = now - 4 * 3600_000L
        val to = now + 3 * 24 * 3600_000L
        val favs = settings.favoriteList

        var all = if (forceChannels || now - settings.lastChannelsRefresh > CHANNELS_MAX_AGE) emptyList() else cachedChannels()
        if (all.isEmpty()) {
            progress("Descargando lista de canales…")
            val cats = client.categories()
            all = client.channels(cats.associate { it.id to it.name })
            withContext(Dispatchers.IO) { saveCategories(cats); saveChannels(all) }
            settings.lastChannelsRefresh = now
        }

        val chosen = settings.categoryIds
        val selected = withContext(Dispatchers.Default) { EventBuilder.selectChannels(all, chosen) }
        val nameByEpg = selected.filter { it.epgId != null }
            .associate { it.epgId!!.lowercase() to it.name }
        val keep: (Program) -> Boolean = { p ->
            Relevance.classify(p.title, p.desc, nameByEpg[p.epgId.lowercase()] ?: "", favs) != null
        }

        progress("Actualizando guía de ${selected.size} canales…")
        var fallback = false
        var programs = try {
            client.epgXmltv(nameByEpg.keys, from, to, keep)
        } catch (e: Exception) {
            null
        }
        if (programs.isNullOrEmpty()) {
            fallback = true
            progress("Probando guía canal a canal…")
            programs = client.epgPerChannel(selected.filter { it.epgId != null }, from, to, keep)
        }

        val progs = programs
        val (events, sorted) = withContext(Dispatchers.Default) {
            val ev = EventBuilder.build(progs, selected, favs, now)
            ev to EventBuilder.rescore(ev, favs, now)
        }
        withContext(Dispatchers.IO) { saveEvents(events) }
        settings.lastRefresh = now
        RefreshResult(sorted, selected.size, fallback)
    }

    suspend fun cached(): List<SportEvent> = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext emptyList()
        try {
            val arr = JSONArray(cacheFile.readText())
            val events = (0 until arr.length()).map { eventFromJson(arr.getJSONObject(it)) }
            EventBuilder.rescore(events, settings.favoriteList, System.currentTimeMillis())
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun cachedCategories(): List<Category> = try {
        val arr = JSONArray(catsFile.readText())
        (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Category(o.getString("id"), o.getString("name")) } }
    } catch (e: Exception) { emptyList() }

    fun cachedChannels(): List<Channel> = try {
        val arr = JSONArray(channelsFile.readText())
        (0 until arr.length()).map { channelFromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }

    // ---------- Escudos ----------

    fun cachedCrests(): CrestIndex = try {
        if (crestsFile.exists()) CrestIndex.fromJson(crestsFile.readText()) else CrestIndex.EMPTY
    } catch (e: Exception) { CrestIndex.EMPTY }

    fun crestsAreStale(now: Long = System.currentTimeMillis()) =
        !crestsFile.exists() || now - settings.lastCrests > 7 * 24 * 3600_000L

    /** Descarga las listas de equipos (una petición por liga) y guarda el índice. */
    suspend fun refreshCrests(): CrestIndex = withContext(Dispatchers.IO) {
        val http = okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
        val bodies = CrestIndex.LEAGUES.mapNotNull { l ->
            try {
                val req = okhttp3.Request.Builder()
                    .url("https://site.api.espn.com/apis/site/v2/sports/soccer/$l/teams")
                    .header("User-Agent", XtreamClient.UA).build()
                http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
            } catch (e: Exception) { null }
        }
        val idx = CrestIndex.build(bodies)
        if (idx.size > 0) {
            crestsFile.writeAtomic(idx.toJson())
            settings.lastCrests = System.currentTimeMillis()
        }
        idx
    }

    /** "Ahora" y "Después" de un canal (para la lista de canales). Petición pequeña, bajo demanda. */
    suspend fun nowNext(ch: Channel): List<Program> {
        val cfg = settings.config ?: return emptyList()
        return try { XtreamClient(cfg).shortEpg(ch, 3) } catch (e: Exception) { emptyList() }
    }

    // ---------- Guardado (escritura atómica: nunca queda un archivo a medias) ----------

    private fun File.writeAtomic(text: String) {
        val tmp = File(parentFile, "$name.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(this)) { delete(); tmp.renameTo(this) }
    }

    private fun saveCategories(cats: List<Category>) {
        val arr = JSONArray()
        cats.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        catsFile.writeAtomic(arr.toString())
    }

    private fun channelJson(c: Channel) = JSONObject().put("id", c.streamId).put("name", c.name).put("logo", c.logo ?: "")
        .put("epg", c.epgId ?: "").put("cat", c.categoryId ?: "").put("catName", c.categoryName)

    private fun channelFromJson(c: JSONObject) = Channel(
        c.getInt("id"), c.getString("name"), c.optString("logo").ifEmpty { null },
        c.optString("epg").ifEmpty { null }, c.optString("cat").ifEmpty { null }, c.optString("catName")
    )

    private fun saveChannels(chs: List<Channel>) {
        val arr = JSONArray()
        chs.forEach { arr.put(channelJson(it)) }
        channelsFile.writeAtomic(arr.toString())
    }

    private fun saveEvents(events: List<SportEvent>) {
        val arr = JSONArray()
        events.forEach { e ->
            val chs = JSONArray()
            e.channels.forEach { chs.put(channelJson(it)) }
            arr.put(JSONObject().put("title", e.title).put("desc", e.desc).put("start", e.start).put("stop", e.stop)
                .put("sport", e.sport.name).put("comp", e.competition ?: "").put("score", e.score)
                .put("replay", e.isReplay).put("channels", chs))
        }
        cacheFile.writeAtomic(arr.toString())
    }

    private fun eventFromJson(o: JSONObject): SportEvent {
        val chs = o.getJSONArray("channels")
        return SportEvent(
            title = o.getString("title"), desc = o.optString("desc"),
            start = o.getLong("start"), stop = o.getLong("stop"),
            sport = Sport.valueOf(o.getString("sport")),
            competition = o.optString("comp").ifEmpty { null },
            score = o.optInt("score"), isReplay = o.optBoolean("replay"),
            channels = (0 until chs.length()).map { i -> channelFromJson(chs.getJSONObject(i)) }
        )
    }
}
