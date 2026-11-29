package com.deportv.app.data

/** Lógica pura (sin Android) para poder probarla con tests. */
object EventBuilder {

    private val sportWords = listOf(
        "deporte", "deportes", "sport", "sports", "dazn", "laliga", "la liga", "liga", "futbol", "football",
        "f1", "formula", "motogp", "moto", "eurosport", "movistar", "m+", "gol", "champions", "campeones",
        "bein", "espn", "tnt", "sky sport", "canal+", "teledeporte", "esport3", "real madrid", "barca",
        "ppv", "events", "eventos", "nba", "acb", "tenis", "golf"
    )

    private val sportPattern = Regex("(?:^|[^a-z0-9])(?:" + sportWords.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?:$|[^a-z0-9])")
    private val rFhd = Regex("fhd|1080")
    private val rHd = Regex("(^|[^a-z])hd($|[^a-z])|720")
    private val r4k = Regex("4k|uhd")
    private val rSd = Regex("(^|[^a-z])sd($|[^a-z])")
    private val rLive = Regex("\\((d|directo|en directo|live)\\)|\\b(directo|en directo|live)\\b")
    private val rNonAlnum = Regex("[^a-z0-9]+")

    fun isSportName(name: String): Boolean = sportPattern.containsMatchIn(Relevance.norm(name))

    fun selectChannels(all: List<Channel>, chosenCategories: Set<String>): List<Channel> =
        if (chosenCategories.isNotEmpty()) all.filter { it.categoryId in chosenCategories }
        else all.filter { isSportName(it.categoryName) || isSportName(it.name) }

    /** Orden de preferencia de calidad para el canal por defecto: FHD > HD > 4K > resto. */
    fun qualityRank(name: String): Int {
        val n = Relevance.norm(name)
        return when {
            rFhd.containsMatchIn(n) -> 0
            rHd.containsMatchIn(n) -> 1
            r4k.containsMatchIn(n) -> 2
            rSd.containsMatchIn(n) -> 4
            else -> 3
        }
    }

    private fun cleanTitle(t: String) = Relevance.norm(t)
        .replace(rLive, "")
        .replace(rNonAlnum, " ").trim()

    fun build(
        programs: List<Program>,
        channels: List<Channel>,
        favorites: List<String>,
        now: Long
    ): List<SportEvent> {
        val byEpg = channels.filter { it.epgId != null }.groupBy { it.epgId!!.lowercase() }
        val groups = LinkedHashMap<String, MutableList<Pair<Program, Channel>>>()
        for (p in programs) {
            val chs = byEpg[p.epgId.lowercase()] ?: continue
            val key = cleanTitle(p.title) + "|" + p.start
            val list = groups.getOrPut(key) { mutableListOf() }
            chs.forEach { list.add(p to it) }
        }
        return groups.values.mapNotNull { items ->
            val (p, firstCh) = items.first()
            val r = Relevance.classify(p.title, p.desc, firstCh.name, favorites, p.start, p.stop, now) ?: return@mapNotNull null
            SportEvent(
                title = p.title, desc = p.desc, start = p.start, stop = items.maxOf { it.first.stop },
                sport = r.sport, competition = r.competition, score = r.score, isReplay = r.isReplay,
                channels = items.map { it.second }.distinctBy { it.streamId }.sortedBy { qualityRank(it.name) }
            )
        }
    }

    /** Clasificación sin la parte horaria, guardada por evento: solo cambia si cambian los favoritos. */
    private val memo = java.util.concurrent.ConcurrentHashMap<String, Relevance.Result>()
    private val NONE = Relevance.Result(Sport.OTRO, null, Int.MIN_VALUE, false)
    @Volatile private var memoFavs: List<String> = emptyList()

    /** Recalcula la puntuación (directo/próximo cambia con la hora). Rápido: usa la caché. */
    fun rescore(events: List<SportEvent>, favorites: List<String>, now: Long): List<SportEvent> {
        if (favorites != memoFavs || memo.size > 5000) { memo.clear(); memoFavs = favorites }
        return events.mapNotNull { e ->
            val chName = e.channels.firstOrNull()?.name ?: ""
            val base = memo.getOrPut(e.title + "\u0000" + e.desc + "\u0000" + chName) {
                Relevance.classify(e.title, e.desc, chName, favorites) ?: NONE
            }
            if (base === NONE) return@mapNotNull null
            e.copy(score = base.score + Relevance.timeBonus(e.start, e.stop, now),
                sport = base.sport, competition = base.competition, isReplay = base.isReplay)
        }.sortedByDescending { it.score }
    }
}
