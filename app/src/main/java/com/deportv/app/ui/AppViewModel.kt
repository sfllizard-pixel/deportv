package com.deportv.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deportv.app.data.Channel
import com.deportv.app.data.EventBuilder
import com.deportv.app.data.Repository
import com.deportv.app.data.Settings
import com.deportv.app.data.SportEvent
import com.deportv.app.update.Updater
import com.deportv.app.work.RefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { SETUP, HOME, CHANNELS, GUIDE, SETTINGS }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)
    val repo = Repository(app, settings)

    var screen by mutableStateOf(if (settings.config == null) Screen.SETUP else Screen.HOME)
    var events by mutableStateOf<List<SportEvent>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var progress by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
    var now by mutableStateOf(System.currentTimeMillis())
        private set
    var tvApps by mutableStateOf<List<TvApp>>(emptyList())
        private set
    /** Escudos de equipos (se descargan 1 vez por semana y se guardan). */
    var crests by mutableStateOf(com.deportv.app.data.CrestIndex.EMPTY)
        private set

    /** Lista completa de canales, guardada en la tele (no se descarga al entrar). */
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    /** Ahora/Después por canal (se pide bajo demanda en la lista de canales). */
    // ---------- Canales favoritos ----------
    var favoriteIds by mutableStateOf(settings.favoriteChannels)
        private set

    /** Canales favoritos en orden (los que siguen existiendo en tu lista). */
    val favoriteChannels: List<Channel>
        get() {
            val byId = channelsById
            return favoriteIds.mapNotNull { byId[it] }
        }
    private var byIdSource: List<Channel>? = null
    private var byIdCache: Map<Int, Channel> = emptyMap()
    private val channelsById: Map<Int, Channel>
        get() {
            if (byIdSource !== channels) { byIdCache = channels.associateBy { it.streamId }; byIdSource = channels }
            return byIdCache
        }

    /** @return true si ha quedado como favorito */
    fun toggleFavorite(ch: Channel): Boolean {
        val cur = favoriteIds
        val added = ch.streamId !in cur
        favoriteIds = if (added) cur + ch.streamId else cur - ch.streamId
        settings.favoriteChannels = favoriteIds
        return added
    }

    // Un estado por canal: al llegar el "ahora" de un canal solo se redibuja su fila, no toda la lista
    private val nowNextStates = HashMap<Int, androidx.compose.runtime.MutableState<List<com.deportv.app.data.Program>?>>()
    private val nowNextLoading = HashSet<Int>()

    fun nowNext(streamId: Int): androidx.compose.runtime.State<List<com.deportv.app.data.Program>?> =
        nowNextStates.getOrPut(streamId) { mutableStateOf(null) }

    /** Pide el ahora/después solo si no lo tenemos o ya ha terminado lo que había. */
    fun ensureNowNext(ch: Channel) {
        val cur = nowNextStates[ch.streamId]?.value
        if (cur == null || cur.none { System.currentTimeMillis() < it.stop }) loadNowNext(ch)
    }

    fun loadNowNext(ch: Channel) {
        if (!nowNextLoading.add(ch.streamId)) return
        viewModelScope.launch {
            try {
                val r = repo.nowNext(ch)
                nowNextStates.getOrPut(ch.streamId) { mutableStateOf(null) }.value = r
            } finally { nowNextLoading.remove(ch.streamId) }
        }
    }

    /** Momento de la guía que tenemos cargada (para notar si la tarea en 2º plano trajo otra). */
    private var loadedRefresh = 0L
    /** Evento de portada que ya recibió el foco inicial (para no robar el foco al volver). */
    var heroFocusedKey: String? = null
    /** Botón de la portada al que devolver el foco al volver atrás. */
    var returnFocus: Screen? = null

    init {
        // Apertura instantánea: lo guardado primero; solo se descarga si toca (o si no hay nada)
        viewModelScope.launch {
            loadedRefresh = settings.lastRefresh
            events = repo.cached()
            channels = withContext(Dispatchers.IO) { repo.cachedChannels() }
            if (settings.config != null && repo.epgIsStale()) refresh(silent = events.isNotEmpty())
        }
        RefreshWorker.schedule(app)
        viewModelScope.launch {
            crests = withContext(Dispatchers.IO) { repo.cachedCrests() }
            if (repo.crestsAreStale()) runCatching { repo.refreshCrests() }.getOrNull()?.let { if (it.size > 0) crests = it }
        }
        checkUpdate()
        // Reloj + recálculo de "en directo" cada minuto (fuera del hilo de la interfaz)
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                reorder(force = true)
            }
        }
        // Apps instaladas (fila "Aplicaciones"): se cargan una sola vez en segundo plano
        viewModelScope.launch {
            tvApps = withContext(Dispatchers.IO) { runCatching { loadTvApps(app) }.getOrDefault(emptyList()) }
        }
    }

    /**
     * @param silent true = en segundo plano sin tapar nada (ya hay datos guardados que enseñar)
     * @param forceChannels true = volver a descargar también la lista de canales
     */
    fun refresh(silent: Boolean = false, forceChannels: Boolean = false) {
        if (loading) return
        viewModelScope.launch {
            loading = true; error = null
            try {
                val r = repo.refresh(forceChannels) { if (!silent) progress = it else progress = "Actualizando guía…" }
                events = r.events
                loadedRefresh = settings.lastRefresh
                channels = withContext(Dispatchers.IO) { repo.cachedChannels() }
                progress = if (r.events.isEmpty())
                    "No se encontraron eventos en ${r.channelCount} canales. Revisa las categorías en Ajustes."
                else ""
            } catch (e: Exception) {
                if (!silent || events.isEmpty()) error = "Error al actualizar: ${e.message}"
                progress = ""
            } finally {
                loading = false
                now = System.currentTimeMillis()
            }
        }
    }

    /** Al volver a la app: si la tarea en segundo plano trajo guía nueva, cargarla del disco. */
    fun onAppResumed() {
        if (!loading && settings.lastRefresh > loadedRefresh) {
            loadedRefresh = settings.lastRefresh
            viewModelScope.launch {
                events = repo.cached()
                channels = withContext(Dispatchers.IO) { repo.cachedChannels() }
                now = System.currentTimeMillis()
            }
        } else reorder()
    }

    // ---------- Actualizaciones ----------
    var update by mutableStateOf<Updater.Release?>(null)
    var updateMsg by mutableStateOf<String?>(null)
    var downloading by mutableStateOf<Int?>(null)
        private set

    fun checkUpdate(manual: Boolean = false) {
        viewModelScope.launch {
            if (manual) updateMsg = "Buscando actualizaciones…"
            try {
                val r = Updater.check()
                update = r
                updateMsg = if (r == null && manual) "Ya tienes la última versión (${Updater.currentVersion})" else null
            } catch (e: Exception) {
                if (manual) updateMsg = "No se pudo comprobar: ${e.message}"
            }
        }
    }

    fun installUpdate() {
        val rel = update ?: return
        val ctx = getApplication<Application>()
        if (!Updater.canInstall(ctx)) {
            updateMsg = "Permite a DeporTV instalar apps (Fuentes desconocidas) y vuelve a pulsar Actualizar"
            Updater.openInstallPermission(ctx)
            return
        }
        viewModelScope.launch {
            try {
                downloading = 0
                val apk = Updater.download(ctx, rel) { downloading = it }
                downloading = null
                Updater.install(ctx, apk)
            } catch (e: Exception) {
                downloading = null
                updateMsg = "Error al descargar: ${e.message}"
            }
        }
    }

    private var lastReorder = 0L

    /**
     * Recalcula el orden en segundo plano. Al volver a la app (onResume) solo se hace si ha
     * pasado más de medio minuto: volver atrás no debe hacer trabajo pesado.
     */
    fun reorder(force: Boolean = false) {
        val t = System.currentTimeMillis()
        if (!force && t - lastReorder < 30_000) return
        lastReorder = t
        val current = events
        val favs = settings.favoriteList
        viewModelScope.launch {
            val sorted = withContext(Dispatchers.Default) { EventBuilder.rescore(current, favs, t) }
            if (events === current) events = sorted
            now = t
        }
    }
}
