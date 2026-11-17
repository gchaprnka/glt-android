package com.greglocaltime.glt.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceSearchTest {

    @Test
    fun townWithRegionAndCountry() {
        assertEquals(
            PlaceResult("Paris, Île-de-France", "France", 48.86, 2.35),
            placeResult("Paris", "Île-de-France", "Paris", "France", 48.86, 2.35),
        )
    }

    @Test
    fun sameNamedTownsAreToldApartByRegionAndCountry() {
        assertEquals(
            PlaceResult("Paris, Texas", "United States", 33.66, -95.56),
            placeResult("Paris", "Texas", "Paris", "United States", 33.66, -95.56),
        )
    }

    @Test
    fun landmarkWithoutTownUsesItsOwnName() {
        assertEquals(
            PlaceResult("Uluru, Northern Territory", "Australia", -25.34, 131.04),
            placeResult(null, "Northern Territory", "Uluru", "Australia", -25.34, 131.04),
        )
    }

    @Test
    fun countrySearchedDirectlyIsNotRepeated() {
        assertEquals(
            PlaceResult("Iceland", null, 64.96, -19.02),
            placeResult(null, null, null, "Iceland", 64.96, -19.02),
        )
    }

    @Test
    fun namelessOrOutOfRangeIsDropped() {
        assertNull(placeResult(null, null, null, null, 1.0, 1.0))
        assertNull(placeResult("Nowhere", null, null, null, 91.0, 1.0))
    }
}
