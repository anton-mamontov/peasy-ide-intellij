package io.github.antonmamontov.peasy.rules

import io.github.antonmamontov.peasy.rules.WordChange.ADDED
import io.github.antonmamontov.peasy.rules.WordChange.REMOVED
import io.github.antonmamontov.peasy.rules.WordChange.SAME
import org.junit.Assert.assertEquals
import org.junit.Test

class PWordDiffTest {
    @Test
    fun `marks the replaced words and keeps the rest of the sentence`() {
        assertEquals(
            listOf(
                WordSegment(SAME, "An order must belong to one"),
                WordSegment(REMOVED, " Shipment"),
                WordSegment(ADDED, " Parcel"),
                WordSegment(SAME, "."),
            ),
            wordDiff("An order must belong to one Shipment.", "An order must belong to one Parcel."),
        )
    }

    @Test
    fun `puts removed words before added ones in every hunk`() {
        assertEquals(
            listOf(
                WordSegment(REMOVED, "Packing"),
                WordSegment(ADDED, "Parcel creation"),
                WordSegment(SAME, " must attach all orders."),
            ),
            wordDiff("Packing must attach all orders.", "Parcel creation must attach all orders."),
        )
    }

    @Test
    fun `names a rewording by its replaced, added and removed words`() {
        assertEquals("Shipment → Parcel", rewording("An order must belong to one Shipment.", "An order must belong to one Parcel."))
        assertEquals("Packing → Parcel creation", rewording("Packing must attach all orders.", "Parcel creation must attach all orders."))
        assertEquals("+ still", rewording("An order must ship.", "An order must still ship."))
        assertEquals("− also", rewording("A fee must also close.", "A fee must close."))
        assertEquals("order → parcel, Shipment → Route", rewording("The order joins a Shipment.", "The parcel joins a Route."))
        assertEquals("", rewording("Same words.", "Same words."))
    }

    private fun rewording(before: String, after: String): String = rewordingOf(wordDiff(before, after))
}
