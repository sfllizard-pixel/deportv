package com.deportv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.deportv.app.data.Channel
import com.deportv.app.data.EventBuilder
import com.deportv.app.data.Program
import kotlinx.coroutines.delay

/** Categoría especial con los canales deportivos detectados automáticamente. */
const val SPORTS_CAT = "__deportes__"
/** Categoría especial con tus canales favoritos. */
const val FAV_CAT = "__favoritos__"

data class CatEntry(val id: String, val name: String, val count: Int)

/**
 * Lista de canales estilo IPTV clásico: categorías a la izquierda, canales a la derecha
 * con lo que echan ahora. OK = ver; en el reproductor ▲▼ cambia al canal anterior/siguiente.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChannelsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val all = vm.channels
    val now = vm.now

    // Agrupado una sola vez por lista de canales
    // Sin repetidos: algunos proveedores repiten el mismo canal y una lista con claves
    // duplicadas cierra la app.
    val grouped = remember(all) { all.groupBy { it.categoryId ?: "" }.mapValues { (_, v) -> v.distinctBy { it.streamId } } }
    val sports = remember(all) { all.filter { EventBuilder.isSportName(it.categoryName) || EventBuilder.isSportName(it.name) }.distinctBy { it.streamId } }
    val cats = remember(all) {
        val order = LinkedHashMap<String, String>()
        all.forEach { c -> val id = c.categoryId ?: ""; if (id !in order) order[id] = c.categoryName.ifBlank { "Sin categoría" } }
        listOf(CatEntry(SPORTS_CAT, "🏆 Deportes", sports.size)) + order.map { (id, name) -> CatEntry("c:$id", name, grouped[id]?.size ?: 0) }
    }

    val favs = vm.favoriteIds
    val favList = remember(favs, all) { vm.favoriteChannels.distinctBy { it.streamId } }
    val allCats = remember(cats, favList.size) { listOf(CatEntry(FAV_CAT, "★ Favoritos", favList.size)) + cats }

    var selected by remember { mutableStateOf(vm.settings.lastCategory?.let { if (it == FAV_CAT || it == SPORTS_CAT || it.startsWith("c:")) it else "c:$it" }
        ?.takeIf { id -> id == FAV_CAT || cats.any { it.id == id } }
        ?: if (vm.favoriteIds.isNotEmpty()) FAV_CAT else SPORTS_CAT) }
    // Al pasar por las categorías la lista de la derecha cambia cuando te paras (no en cada paso)
    var focusedCat by remember { mutableStateOf(selected) }
    LaunchedEffect(focusedCat) {
        if (focusedCat != selected) { delay(220); selected = focusedCat; vm.settings.lastCategory = focusedCat }
    }
    val list = remember(selected, all, favList) {
        when (selected) { FAV_CAT -> favList; SPORTS_CAT -> sports; else -> grouped[selected.removePrefix("c:")].orEmpty() }
    }

    val catState = rememberLazyListState(initialFirstVisibleItemIndex = allCats.indexOfFirst { it.id == selected }.coerceAtLeast(0))
    val chState = rememberLazyListState()
    val selectedCatFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    var selRowAttached by remember { mutableStateOf(false) }
    var focusFirstChannel by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; if (selRowAttached) runCatching { selectedCatFocus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 40.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { vm.screen = Screen.HOME }) { Text("← Inicio") }
            Spacer(Modifier.width(20.dp))
            Text("Canales", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.width(16.dp))
            Text("${allCats.firstOrNull { it.id == selected }?.name ?: ""} · ${list.size} canales  ·  Mantén OK para ★ favorito",
                fontSize = 15.sp, color = Color.White.copy(alpha = .55f), maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(hour(now), fontSize = 20.sp, color = Color.White)
        }
        Spacer(Modifier.height(14.dp))

        if (all.isEmpty()) {
            Text(if (vm.loading) vm.progress.ifEmpty { "Cargando canales…" } else "Aún no hay canales guardados. Pulsa Actualizar en la portada.",
                color = Color.White.copy(alpha = .7f), fontSize = 18.sp)
            return@Column
        }

        Row(Modifier.fillMaxSize()) {
            // ---------- Categorías ----------
            LazyColumn(Modifier.width(270.dp).fillMaxHeight()
                // Al volver desde los canales (←) el foco va a la categoría elegida, no a la más cercana
                .focusProperties { enter = { if (selRowAttached) selectedCatFocus else FocusRequester.Default } }
                .focusGroup()
                .onPreviewKeyEvent { ev ->
                    // Pulsar → con una categoría "pendiente": se aplica YA y el foco va al primer canal
                    // de la lista nueva (antes entraba en la lista vieja justo cuando se cambiaba).
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionRight && focusedCat != selected) {
                        selected = focusedCat; vm.settings.lastCategory = focusedCat
                        focusFirstChannel = true
                        true
                    } else false
                }, state = catState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(allCats, key = { _, c -> c.id }) { _, c ->
                    val isSel = c.id == selected
                    if (isSel) DisposableEffect(Unit) { selRowAttached = true; onDispose { selRowAttached = false } }
                    Surface(
                        onClick = { focusedCat = c.id; selected = c.id; vm.settings.lastCategory = c.id },
                        modifier = Modifier.fillMaxWidth()
                            .then(if (isSel) Modifier.focusRequester(selectedCatFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) focusedCat = c.id },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSel) Accent.copy(alpha = .25f) else Color.Transparent,
                            focusedContainerColor = Accent, contentColor = Color.White, focusedContentColor = Color.Black
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${c.count}", fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.width(16.dp))

            // ---------- Canales ----------
            if (selected == FAV_CAT && list.isEmpty()) {
                Text("Aún no tienes favoritos.\nEntra en una categoría y mantén pulsado OK sobre un canal para añadirlo.",
                    color = Color.White.copy(alpha = .6f), fontSize = 17.sp, modifier = Modifier.padding(16.dp))
            }
            LaunchedEffect(selected) {
                runCatching { chState.scrollToItem(0) }
                if (focusFirstChannel) {
                    withFrameNanos { }
                    if (list.isNotEmpty()) runCatching { firstChannelFocus.requestFocus() }
                    focusFirstChannel = false
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = chState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(list, key = { _, c -> c.streamId }) { i, ch ->
                    ChannelRow(vm, ch, i + 1, now, isFav = ch.streamId in favs,
                        modifier = if (i == 0) Modifier.focusRequester(firstChannelFocus) else Modifier,
                        onLongClick = {
                            val added = vm.toggleFavorite(ch)
                            android.widget.Toast.makeText(ctx, if (added) "★ ${ch.name} añadido a favoritos" else "${ch.name} quitado de favoritos", android.widget.Toast.LENGTH_SHORT).show()
                        }) { playChannelList(ctx, vm.settings, list, i) }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(vm: AppViewModel, ch: Channel, number: Int, now: Long, isFav: Boolean, modifier: Modifier = Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val epg by vm.nowNext(ch.streamId)

    // Ahora/Después: se pide solo para el canal enfocado, tras una pausa corta (no al pasar rápido)
    LaunchedEffect(focused) {
        val e = epg
        val stale = e == null || e.none { System.currentTimeMillis() < it.stop }
        if (focused && stale) { delay(350); vm.loadNowNext(ch) }
    }

    Surface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF151C23), focusedContainerColor = Color(0xFF243140)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(2.dp, Accent)))
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$number", fontSize = 14.sp, color = Color.White.copy(alpha = .45f), modifier = Modifier.width(40.dp))
            Box(Modifier.size(64.dp, 38.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF0E1318)), contentAlignment = Alignment.Center) {
                if (ch.logo != null) AsyncImage(ch.logo, null, Modifier.fillMaxSize().padding(3.dp), contentScale = ContentScale.Fit)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text((if (isFav) "★ " else "") + ch.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = if (isFav) Color(0xFFFFD54F) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val ep = epg
                val cur = ep?.firstOrNull { now in it.start until it.stop } ?: ep?.firstOrNull()
                if (cur != null) {
                    Text("Ahora: ${cur.title}", fontSize = 13.sp, color = Color.White.copy(alpha = .75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (focused) {
                        val pct = ((now - cur.start).toFloat() / (cur.stop - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth(.6f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2A333D))) {
                            Box(Modifier.fillMaxWidth(pct).fillMaxHeight().background(Accent))
                        }
                        val next = ep?.firstOrNull { it.start >= cur.stop }
                        if (next != null) Text("Después (${hour(next.start)}): ${next.title}", fontSize = 12.sp,
                            color = Color.White.copy(alpha = .5f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    }
                } else if (focused && ep != null) {
                    Text("Sin guía", fontSize = 12.sp, color = Color.White.copy(alpha = .4f))
                }
            }
            cur(epg, now)?.let { c -> Text("${hour(c.start)}–${hour(c.stop)}", fontSize = 12.sp, color = Color.White.copy(alpha = .5f)) }
        }
    }
}

private fun cur(epg: List<Program>?, now: Long) = epg?.firstOrNull { now in it.start until it.stop }
