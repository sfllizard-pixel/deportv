package com.deportv.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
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
import com.deportv.app.data.CrestIndex
import com.deportv.app.data.Sport
import com.deportv.app.data.SportEvent

data class TvApp(val label: String, val pkg: String, val banner: Drawable?)

fun loadTvApps(ctx: Context): List<TvApp> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
    return pm.queryIntentActivities(i, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map {
            val ai = it.activityInfo
            TvApp(it.loadLabel(pm).toString(), ai.packageName, ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm) ?: ai.loadIcon(pm))
        }
        .sortedBy { it.label.lowercase() }
}

/** Filas de la portada, calculadas de una vez. */
data class HomeRows(
    val hero: SportEvent?, val live: List<SportEvent>, val futbolHoy: List<SportEvent>,
    val motor: List<SportEvent>, val tomorrow: List<SportEvent>, val others: List<SportEvent>
) {
    companion object {
        fun from(events: List<SportEvent>, now: Long): HomeRows {
            val visible = events.filter { !it.isReplay && it.stop > now && it.score > 40 }
            val today = visible.filter { dayIndex(it.start, now) <= 0 || it.isLive(now) }
            return HomeRows(
                hero = today.firstOrNull() ?: visible.firstOrNull(),
                live = visible.filter { it.isLive(now) },
                futbolHoy = today.filter { it.sport == Sport.FUTBOL && !it.isLive(now) }.sortedBy { it.start },
                motor = visible.filter { (it.sport == Sport.F1 || it.sport == Sport.MOTOGP) && dayIndex(it.start, now) <= 2 }.sortedBy { it.start },
                tomorrow = visible.filter { dayIndex(it.start, now) == 1 && it.sport == Sport.FUTBOL }.sortedByDescending { it.score },
                others = today.filter { it.sport !in setOf(Sport.FUTBOL, Sport.F1, Sport.MOTOGP) }
            )
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, listState: LazyListState = rememberLazyListState(), onEvent: (SportEvent) -> Unit) {
    val now = vm.now
    val events = vm.events
    val apps = vm.tvApps

    // Las filas solo se recalculan cuando cambian los eventos o el minuto, no en cada redibujado
    val rows = remember(events, now) { HomeRows.from(events, now) }
    val hero = rows.hero
    val live = rows.live
    val futbolHoy = rows.futbolHoy
    val motor = rows.motor
    val tomorrow = rows.tomorrow
    val others = rows.others
    val favIds = vm.favoriteIds
    val favChannels = remember(favIds, vm.channels) { vm.favoriteChannels.distinctBy { it.streamId } }
    LaunchedEffect(favChannels, now / 600_000) { favChannels.forEach { vm.ensureNowNext(it) } }

    val heroFocus = remember { FocusRequester() }
    val guideFocus = remember { FocusRequester() }
    val channelsFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }

    // Al volver de Programación/Ajustes, el foco vuelve al botón que se pulsó
    LaunchedEffect(Unit) {
        when (vm.returnFocus) {
            Screen.GUIDE -> runCatching { guideFocus.requestFocus() }
            Screen.CHANNELS -> runCatching { channelsFocus.requestFocus() }
            Screen.SETTINGS -> runCatching { settingsFocus.requestFocus() }
            else -> {}
        }
        vm.returnFocus = null
    }

    LazyColumn(Modifier.fillMaxSize().background(Bg), state = listState, contentPadding = PaddingValues(bottom = 40.dp)) {
        item(key = "top") { TopBar(vm, channelsFocus, guideFocus, settingsFocus) }
        if (hero != null) item(key = "hero") {
            Hero(hero, now, vm.crests, Modifier.focusRequester(heroFocus)) { onEvent(hero) }
            // Solo se enfoca la primera vez (o si cambia el evento principal), no al volver
            LaunchedEffect(hero.key) {
                if (vm.heroFocusedKey != hero.key) { vm.heroFocusedKey = hero.key; runCatching { heroFocus.requestFocus() } }
            }
        } else item(key = "empty") {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        vm.loading -> vm.progress
                        vm.error != null -> vm.error!!
                        vm.progress.isNotEmpty() -> vm.progress
                        else -> "No hay eventos. Pulsa Actualizar."
                    }, color = Color.White.copy(alpha = .8f), fontSize = 18.sp
                )
            }
        }
        if (live.size > 1 || (live.size == 1 && live.first() != hero)) item(key = "live") { Row_("🔴 En directo ahora", live, now, vm.crests, onEvent) }
        if (favChannels.isNotEmpty()) item(key = "favs") { FavRow(vm, favChannels, now) }
        if (futbolHoy.isNotEmpty()) item(key = "futbol") { Row_("⚽ Fútbol hoy", futbolHoy, now, vm.crests, onEvent) }
        if (motor.isNotEmpty()) item(key = "motor") { Row_("🏁 Motor: F1 y MotoGP", motor, now, vm.crests, onEvent) }
        if (tomorrow.isNotEmpty()) item(key = "manana") { Row_("📅 Mañana", tomorrow, now, vm.crests, onEvent) }
        if (others.isNotEmpty()) item(key = "otros") { Row_("🏆 Otros deportes hoy", others, now, vm.crests, onEvent) }
        if (apps.isNotEmpty()) item(key = "apps") { AppsRow(apps) }
    }
}

@Composable
private fun TopBar(vm: AppViewModel, channelsFocus: FocusRequester, guideFocus: FocusRequester, settingsFocus: FocusRequester) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("DeporTV", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Accent)
        Spacer(Modifier.width(24.dp))
        Text(hour(vm.now), fontSize = 22.sp, color = Color.White)
        if (vm.loading) {
            Spacer(Modifier.width(24.dp))
            Text(vm.progress, fontSize = 14.sp, color = Color.White.copy(alpha = .6f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = { vm.returnFocus = Screen.CHANNELS; vm.screen = Screen.CHANNELS }, modifier = Modifier.focusRequester(channelsFocus)) { Text("📺 Canales") }
        Spacer(Modifier.width(12.dp))
        Button(onClick = { vm.returnFocus = Screen.GUIDE; vm.screen = Screen.GUIDE }, modifier = Modifier.focusRequester(guideFocus)) { Text("📋 Programación") }
        Spacer(Modifier.width(12.dp))
        Button(onClick = { vm.refresh() }, enabled = !vm.loading) { Text(if (vm.loading) "Actualizando…" else "⟳") }
        Spacer(Modifier.width(12.dp))
        Button(onClick = { vm.returnFocus = Screen.SETTINGS; vm.screen = Screen.SETTINGS }, modifier = Modifier.focusRequester(settingsFocus)) { Text("⚙ Ajustes") }
    }
}

@Composable
private fun Hero(e: SportEvent, now: Long, crests: CrestIndex, modifier: Modifier, onClick: () -> Unit) {
    val teams = remember(e.title) { splitTeams(e.title) }
    val logos = if (teams != null) rememberCrests(e, teams, crests) else null to null
    val bothCrests = logos.first != null && logos.second != null
    Card(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 48.dp).fillMaxWidth().height(250.dp),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        border = CardDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White)))
    ) {
        val bg = remember(e.sport) { Brush.horizontalGradient(sportColors(e.sport)) }
        Box(Modifier.fillMaxSize().background(bg)) {
            if (bothCrests) {
                // Escudos grandes: local · VS · visitante
                Row(Modifier.align(Alignment.CenterEnd).padding(end = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(logos.first, teams!!.first, Modifier.size(120.dp), contentScale = ContentScale.Fit)
                    Text("VS", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White.copy(alpha = .6f),
                        modifier = Modifier.padding(horizontal = 22.dp))
                    AsyncImage(logos.second, teams.second, Modifier.size(120.dp), contentScale = ContentScale.Fit)
                }
            } else e.channels.firstOrNull()?.logo?.let {
                AsyncImage(it, null, Modifier.align(Alignment.CenterEnd).padding(40.dp).size(220.dp, 130.dp), contentScale = ContentScale.Fit, alpha = .9f)
            }
            Column(Modifier.fillMaxHeight().padding(32.dp), verticalArrangement = Arrangement.Center) {
                Text((e.competition ?: e.sport.label).uppercase(), color = Color.White.copy(alpha = .85f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Text(teams?.let { "${it.first}  vs  ${it.second}" } ?: e.title, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(if (bothCrests) .55f else .7f))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (e.isLive(now)) LiveBadge() else Text(whenLabel(e, now), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(16.dp))
                    Text(e.channels.joinToString(" · ") { it.name }.take(80), color = Color.White.copy(alpha = .75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(if (bothCrests) .5f else .65f))
                }
                Spacer(Modifier.height(10.dp))
                Text("Pulsa OK para ver", color = Color.White.copy(alpha = .55f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Row_(title: String, events: List<SportEvent>, now: Long, crests: CrestIndex, onEvent: (SportEvent) -> Unit) {
    Column(Modifier.padding(top = 28.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(events, key = { it.key }) { e -> EventCard(e, now, crests) { onEvent(e) } }
        }
    }
}

@Composable
private fun FavRow(vm: AppViewModel, favs: List<Channel>, now: Long) {
    val ctx = LocalContext.current
    Column(Modifier.padding(top = 28.dp)) {
        Text("★ Tus canales", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F), modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            itemsIndexed(favs, key = { _, c -> c.streamId }) { i, ch ->
                val epg by vm.nowNext(ch.streamId)
                val cur = epg?.firstOrNull { now in it.start until it.stop }
                Card(
                    onClick = { playChannelList(ctx, vm.settings, favs, i) },
                    modifier = Modifier.size(220.dp, 124.dp),
                    scale = CardDefaults.scale(focusedScale = 1.08f),
                    border = CardDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White)))
                ) {
                    Column(Modifier.fillMaxSize().background(Color(0xFF1A222B)).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.CenterStart) {
                            if (ch.logo != null) AsyncImage(ch.logo, null, Modifier.size(80.dp, 44.dp), contentScale = ContentScale.Fit)
                        }
                        Column {
                            Text(ch.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cur?.title ?: " ", fontSize = 12.sp, color = Color.White.copy(alpha = .65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsRow(apps: List<TvApp>) {
    val ctx = LocalContext.current
    Column(Modifier.padding(top = 28.dp)) {
        Text("📺 Aplicaciones", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(apps, key = { it.pkg }) { a ->
                Card(onClick = {
                    ctx.packageManager.getLeanbackLaunchIntentForPackage(a.pkg)?.let { ctx.startActivity(it) }
                }, modifier = Modifier.size(200.dp, 112.dp)) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1E262F)), contentAlignment = Alignment.Center) {
                        if (a.banner != null) AsyncImage(a.banner, a.label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else Text(a.label, color = Color.White)
                    }
                }
            }
        }
    }
}
