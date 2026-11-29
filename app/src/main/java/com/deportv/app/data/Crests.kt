package com.deportv.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Escudos de equipos de fútbol a partir de las listas públicas de equipos de ESPN.
 * Se descargan una vez por semana y se guardan en la tele; el emparejado con los nombres
 * del EPG ("Barça", "Atlético de Madrid", "Inter"...) se hace aquí, sin red.
 */
class CrestIndex private constructor(private val byKey: Map<String, String>) {

    val size: Int get() = byKey.size

    /** URL del escudo para un nombre de equipo tal y como viene en el EPG, o null. */
    fun find(teamName: String): String? {
        val n = clean(teamName)
        if (n.isEmpty()) return null
        val stripped = stripAffixes(n)
        // 1º alias en español (intencionados: "Sporting" = Sporting de Gijón en un EPG español)
        for (k in listOf(n, stripped)) ALIASES[k]?.let { a -> byKey[a]?.let { return it } }
        // 2º nombre tal cual o sin "FC", "CF"...
        byKey[n]?.let { return it }
        byKey[stripped]?.let { return it }
        // 3º el nombre del EPG contiene un nombre conocido como palabras completas
        // ("Real Madrid Castilla" → Real Madrid). Mejor sin escudo que con uno equivocado.
        val words = " $stripped "
        ALIASES.entries.filter { (k, _) -> k.length >= 5 && words.contains(" $k ") }
            .maxByOrNull { it.key.length }?.let { (_, a) -> byKey[a]?.let { return it } }
        return byKey.entries
            .filter { (k, _) -> k.length >= 5 && words.contains(" $k ") }
            .maxByOrNull { it.key.length }?.value
    }

    fun toJson(): String = JSONObject(byKey as Map<*, *>).toString()

    companion object {
        val EMPTY = CrestIndex(emptyMap())

        /** Ligas de ESPN de las que se sacan escudos. */
        val LEAGUES = listOf(
            "esp.1", "esp.2", "uefa.champions", "uefa.europa", "uefa.europa.conf",
            "eng.1", "ita.1", "ger.1", "fra.1", "por.1", "ned.1", "ksa.1", "esp.copa_del_rey"
        )

        fun fromJson(s: String): CrestIndex = try {
            val o = JSONObject(s)
            CrestIndex(o.keys().asSequence().associateWith { o.getString(it) })
        } catch (e: Exception) { EMPTY }

        /** Construye el índice a partir de las respuestas de /teams de varias ligas. */
        fun build(responses: List<String>): CrestIndex {
            val map = HashMap<String, String>()
            for (r in responses) {
                val teams = try {
                    JSONObject(r).getJSONArray("sports").getJSONObject(0)
                        .getJSONArray("leagues").getJSONObject(0).getJSONArray("teams")
                } catch (e: Exception) { continue }
                for (i in 0 until teams.length()) {
                    val t = teams.getJSONObject(i).optJSONObject("team") ?: continue
                    val logo = firstLogo(t.optJSONArray("logos")) ?: continue
                    listOf("displayName", "shortDisplayName", "name", "location", "nickname")
                        .mapNotNull { t.optString(it).takeIf { v -> v.isNotBlank() } }
                        .forEach { name ->
                            val k = clean(name)
                            if (k.length >= 3) map.putIfAbsent(k, logo)
                            val s = stripAffixes(k)
                            if (s.length >= 3) map.putIfAbsent(s, logo)
                        }
                }
            }
            return CrestIndex(map)
        }

        private fun firstLogo(a: JSONArray?): String? {
            if (a == null || a.length() == 0) return null
            return a.getJSONObject(0).optString("href").takeIf { it.startsWith("http") }
        }

        private val nonAlnum = Regex("[^a-z0-9 ]+")
        private val spaces = Regex("\\s+")
        private val tags = Regex("\\((?:[^)]*)\\)|\\[[^]]*]")

        fun clean(s: String): String = Relevance.norm(s)
            .replace(tags, " ")
            .replace('-', ' ').replace('.', ' ').replace('\'', ' ')
            .replace(nonAlnum, " ")
            .replace(spaces, " ").trim()

        private val PREFIXES = listOf("fc ", "cf ", "cd ", "ud ", "sd ", "rcd ", "rc ", "ca ", "afc ", "ac ", "as ", "ssc ", "sl ", "sc ", "club ", "real club ", "1 fc ", "vfb ", "vfl ", "tsg ", "rb ", "ogc ", "losc ")
        private val SUFFIXES = listOf(" fc", " cf", " cd", " ud", " sad", " club", " calcio", " sc", " ac")

        fun stripAffixes(n: String): String {
            var s = n
            for (p in PREFIXES) if (s.startsWith(p) && s.length > p.length + 2) { s = s.removePrefix(p); break }
            for (x in SUFFIXES) if (s.endsWith(x) && s.length > x.length + 2) { s = s.removeSuffix(x); break }
            return s.trim()
        }

        /** Cómo se llaman en los EPG españoles → cómo los llama ESPN (ya normalizado). */
        val ALIASES: Map<String, String> = mapOf(
            // España
            "barca" to "barcelona", "atletico" to "atletico madrid", "atletico de madrid" to "atletico madrid",
            "at madrid" to "atletico madrid", "atl madrid" to "atletico madrid",
            "athletic" to "athletic club", "athletic bilbao" to "athletic club", "ath bilbao" to "athletic club",
            "betis" to "real betis", "celta" to "celta vigo", "celta de vigo" to "celta vigo",
            "rayo" to "rayo vallecano", "espanol" to "espanyol", "deportivo alaves" to "alaves",
            "deportivo la coruna" to "deportivo", "depor" to "deportivo", "rc deportivo" to "deportivo",
            "sporting" to "sporting gijon", "sporting de gijon" to "sporting gijon", "real sporting" to "sporting gijon", "real sporting de gijon" to "sporting gijon",
            "racing" to "racing santander", "racing de santander" to "racing santander",
            "oviedo" to "real oviedo", "valladolid" to "real valladolid", "sociedad" to "real sociedad",
            "almeria" to "almeria", "andorra" to "fc andorra", "sabadell" to "cd sabadell",
            // Europa
            "inter" to "internazionale", "inter de milan" to "internazionale", "inter milan" to "internazionale",
            "milan" to "ac milan", "juve" to "juventus", "roma" to "as roma",
            "bayern" to "bayern munich", "bayern munchen" to "bayern munich", "bayern de munich" to "bayern munich",
            "dortmund" to "borussia dortmund", "leverkusen" to "bayer leverkusen", "leipzig" to "rb leipzig",
            "stuttgart" to "vfb stuttgart",
            "psg" to "paris saint germain", "paris sg" to "paris saint germain", "paris saint germain" to "paris saint germain",
            "olympique de marsella" to "marseille", "marsella" to "marseille", "olympique de lyon" to "lyon",
            "man city" to "manchester city", "man united" to "manchester united", "man utd" to "manchester united",
            "tottenham" to "tottenham hotspur", "spurs" to "tottenham hotspur", "newcastle" to "newcastle united",
            "brighton" to "brighton hove albion", "bournemouth" to "afc bournemouth", "nottingham" to "nottingham forest",
            "oporto" to "porto", "fc oporto" to "porto", "sporting de portugal" to "sporting cp", "sporting de lisboa" to "sporting cp",
            "psv eindhoven" to "psv eindhoven", "feyenoord" to "feyenoord rotterdam", "brujas" to "club brugge", "brugge" to "club brugge",
            "shakhtar" to "shakhtar donetsk", "slavia praga" to "slavia prague", "galatasaray" to "galatasaray"
        )
    }
}

private val matchTags = Regex("\\((?:d|directo|en directo|live|en vivo|r)\\)", RegexOption.IGNORE_CASE)
private val matchSep = Regex("\\s(?:-|–|vs\\.?|v)\\s", RegexOption.IGNORE_CASE)
private val roundPrefix = Regex("^(?:j(?:ornada)?\\s*\\d+\\s*[.:-]?|\\d+\\s*ª?\\s*jornada\\s*[.:-]?)\\s*", RegexOption.IGNORE_CASE)

/** "LaLiga EA Sports: Real Madrid - Girona (Directo)" → ("Real Madrid", "Girona"). null si no es un partido. */
fun splitMatch(title: String): Pair<String, String>? {
    val clean = title.replace(matchTags, "").trim()
    val parts = clean.split(matchSep)
    if (parts.size != 2) return null
    val a = parts[0].substringAfterLast(':').substringAfterLast('|').trim().replace(roundPrefix, "").trim()
    val b = parts[1].split(" (", " | ", ", ", " · ").first().trim()
    if (a.isEmpty() || b.isEmpty()) return null
    return a to b
}
