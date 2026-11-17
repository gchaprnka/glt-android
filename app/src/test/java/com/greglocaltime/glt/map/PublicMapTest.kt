package com.greglocaltime.glt.map

import com.greglocaltime.glt.location.formatPlaceName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicMapTest {

    @Test
    fun roundsToTenthLikeJs() {
        assertEquals(39.3, PublicMap.roundCoordinate(39.29), 0.0)
        assertEquals(-76.6, PublicMap.roundCoordinate(-76.61), 0.0)
        assertEquals(-33.9, PublicMap.roundCoordinate(-33.8688), 0.0)
        // JS Math.round: halves go up, also for negatives (-0.25 * 10 = -2.5 → -2).
        assertEquals(-0.2, PublicMap.roundCoordinate(-0.25), 0.0)
        assertEquals(0.3, PublicMap.roundCoordinate(0.25), 0.0)
    }

    @Test
    fun dueAtMostOnceAnHour() {
        val t = 1_000_000_000L
        assertTrue(PublicMap.isDue(t, null))
        assertFalse(PublicMap.isDue(t + 3_599_999, t))
        assertTrue(PublicMap.isDue(t + 3_600_000, t))
        assertTrue(PublicMap.isDue(t - 1, t)) // clock went backwards
    }

    @Test
    fun placeNameFormat() {
        assertEquals("Sydney, New South Wales", formatPlaceName("Sydney", "New South Wales"))
        assertEquals("Singapore", formatPlaceName("Singapore", "Singapore"))
        assertEquals("Reykjavík", formatPlaceName(" Reykjavík ", null))
        assertNull(formatPlaceName(null, "Maryland"))
        assertNull(formatPlaceName("  ", "Maryland"))
    }

    @Test
    fun parsesFirestoreVisitsPage() {
        val page = parseVisitsPage(
            """
            {"documents": [
              {"name": "a", "fields": {"lat": {"doubleValue": 39.3}, "lon": {"doubleValue": -76.6},
                "city": {"stringValue": "Baltimore, Maryland"}}},
              {"name": "b", "fields": {"lat": {"integerValue": "51"}, "lon": {"doubleValue": 0}}},
              {"name": "c", "fields": {"lat": {"doubleValue": 12.0}}},
              {"name": "d", "fields": {"lat": {"doubleValue": "NaN"}, "lon": {"doubleValue": 1}}},
              {"name": "e", "fields": {"lat": {"doubleValue": 95}, "lon": {"doubleValue": 1}}},
              {"name": "f"}
            ],
            "nextPageToken": "abc"}
            """.trimIndent(),
        )
        assertEquals(
            listOf(MapPoint(39.3, -76.6, "Baltimore, Maryland"), MapPoint(51.0, 0.0, "")),
            page.points,
        )
        assertEquals("abc", page.nextPageToken)
    }

    @Test
    fun parsesEmptyLastPage() {
        val page = parseVisitsPage("{}")
        assertTrue(page.points.isEmpty())
        assertNull(page.nextPageToken)
    }
}
