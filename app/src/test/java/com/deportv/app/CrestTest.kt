package com.deportv.app

import com.deportv.app.data.CrestIndex
import com.deportv.app.data.splitMatch
import org.junit.Assert.*
import org.junit.Test

/** Nombres reales tal y como los da ESPN (nov 2026). */
class CrestTest {
    private fun league(vararg teams: Triple<Int, String, String>) = """
        {"sports":[{"leagues":[{"teams":[${teams.joinToString(",") { (id, d, s) ->
            """{"team":{"id":"$id","displayName":"$d","shortDisplayName":"$s","name":"$d","location":"$d",
               "logos":[{"href":"https://a.espncdn.com/i/teamlogos/soccer/500/$id.png"}]}}"""
        }}]}]}]}"""

    private val idx = CrestIndex.build(listOf(
        league(Triple(86, "Real Madrid", "Real Madrid"), Triple(83, "Barcelona", "Barcelona"),
            Triple(1068, "Atlético Madrid", "Atlético"), Triple(93, "Athletic Club", "Athletic"),
            Triple(244, "Real Betis", "Betis"), Triple(85, "Celta Vigo", "Celta Vigo"),
            Triple(90, "Deportivo", "Deportivo"), Triple(96, "Alavés", "Alavés"), Triple(97, "Osasuna", "Osasuna"),
            Triple(87, "Racing Santander", "Racing"), Triple(89, "Real Sociedad", "Real Sociedad")),
        league(Triple(9812, "Girona", "Girona"), Triple(92, "Real Oviedo", "Real Oviedo"),
            Triple(3788, "Sporting Gijón", "Gijón"), Triple(84, "Mallorca", "Mallorca")),
        league(Triple(110, "Internazionale", "Inter Milan"), Triple(132, "Bayern Munich", "Bayern"),
            Triple(160, "Paris Saint-Germain", "PSG"), Triple(2250, "Sporting CP", "Sporting"),
            Triple(437, "FC Porto", "FC Porto"), Triple(382, "Manchester City", "Man City"),
            Triple(367, "Tottenham Hotspur", "Spurs"), Triple(331, "Brighton & Hove Albion", "Brighton"))
    ))

    private fun id(name: String) = idx.find(name)?.substringAfterLast('/')?.removeSuffix(".png")?.toInt()

    @Test fun spanishNames() {
        assertEquals(86, id("Real Madrid CF"))
        assertEquals(83, id("FC Barcelona"))
        assertEquals(83, id("Barça"))
        assertEquals(1068, id("Atlético de Madrid"))
        assertEquals(93, id("Athletic Club"))
        assertEquals(93, id("Athletic Bilbao"))
        assertEquals(244, id("Betis"))
        assertEquals(85, id("RC Celta"))
        assertEquals(85, id("Celta de Vigo"))
        assertEquals(90, id("RC Deportivo"))
        assertEquals(96, id("Deportivo Alavés"))
        assertEquals(97, id("CA Osasuna"))
        assertEquals(92, id("Oviedo"))
        assertEquals(3788, id("Sporting"))           // en un EPG español, Sporting = Gijón
        assertEquals(3788, id("Real Sporting de Gijón"))
        assertEquals(84, id("RCD Mallorca"))
        assertEquals(89, id("Real Sociedad B"))      // filial → mismo escudo
    }

    @Test fun europeanNames() {
        assertEquals(110, id("Inter"))
        assertEquals(110, id("Inter de Milán"))
        assertEquals(132, id("Bayern Múnich"))
        assertEquals(160, id("PSG"))
        assertEquals(160, id("Paris Saint-Germain"))
        assertEquals(2250, id("Sporting de Portugal"))
        assertEquals(437, id("Oporto"))
        assertEquals(382, id("Man City"))
        assertEquals(367, id("Tottenham"))
        assertEquals(331, id("Brighton"))
    }

    @Test fun unknownGivesNull() {
        assertNull(id("Equipo Inventado"))
        assertNull(id("Real"))       // demasiado genérico: mejor sin escudo
        assertNull(id(""))
    }

    @Test fun roundTripCache() {
        val back = CrestIndex.fromJson(idx.toJson())
        assertEquals(idx.size, back.size)
        assertEquals(idx.find("Barça"), back.find("Barça"))
    }

    @Test fun splitsEpgTitles() {
        assertEquals("Real Madrid" to "Girona", splitMatch("LaLiga EA Sports: Real Madrid - Girona (Directo)"))
        assertEquals("FC Barcelona" to "Inter", splitMatch("Champions League: FC Barcelona vs Inter"))
        assertEquals("Atlético de Madrid" to "Athletic Club", splitMatch("Atlético de Madrid - Athletic Club"))
        assertEquals("Celta" to "Oviedo", splitMatch("J14. Celta - Oviedo"))
        assertEquals("Man City" to "Spurs", splitMatch("Premier League | Man City v Spurs"))
        assertNull(splitMatch("Fórmula 1: GP de Qatar"))
    }
}
