package coil3.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NetworkHeadersTest {

    @Test
    fun missingHeaderReturnsNullAndAnEmptyList() {
        val headers = NetworkHeaders.Builder().build()

        assertNull(headers["Accept"])
        assertEquals(emptyList(), headers.getAll("Accept"))
    }

    @Test
    fun getReturnsTheLastValueAndGetAllPreservesOrder() {
        val headers = NetworkHeaders.Builder()
            .add("Accept", "image/png")
            .add("accept", "image/jpeg")
            .build()

        assertEquals("image/jpeg", headers["ACCEPT"])
        assertEquals(listOf("image/png", "image/jpeg"), headers.getAll("Accept"))
    }

    @Test
    fun setReplacesAllValuesForTheSameKey() {
        val headers = NetworkHeaders.Builder()
            .add("Accept", "image/png")
            .add("Accept", "image/jpeg")
            .set("accept", "image/webp")
            .build()

        assertEquals(listOf("image/webp"), headers.getAll("Accept"))
    }

    @Test
    fun setWithMultipleValuesReplacesThePreviousValue() {
        val headers = NetworkHeaders.Builder()
            .set("Accept", "image/webp")
            .set("ACCEPT", listOf("image/png", "image/jpeg"))
            .build()

        assertEquals(listOf("image/png", "image/jpeg"), headers.getAll("Accept"))
    }

    @Test
    fun asMapGroupsValuesByLowercaseKey() {
        val headers = NetworkHeaders.Builder()
            .add("Accept", "image/png")
            .add("Cache-Control", "no-cache")
            .add("accept", "image/jpeg")
            .build()

        assertEquals(
            mapOf(
                "accept" to listOf("image/png", "image/jpeg"),
                "cache-control" to listOf("no-cache"),
            ),
            headers.asMap(),
        )
    }

    @Test
    fun newBuilderPreservesOriginalHeadersWhenAddingToTheSameKey() {
        val original = NetworkHeaders.Builder().add("Accept", "image/png").build()
        val updated = original.newBuilder().add("Accept", "image/jpeg").build()

        assertEquals(listOf("image/png"), original.getAll("Accept"))
        assertEquals(listOf("image/png", "image/jpeg"), updated.getAll("Accept"))
    }

    @Test
    fun reusedBuilderPreservesOriginalHeadersWhenAddingToTheSameKey() {
        val builder = NetworkHeaders.Builder().add("Accept", "image/png")
        val first = builder.build()
        val second = builder.add("Accept", "image/jpeg").build()

        assertEquals(listOf("image/png"), first.getAll("Accept"))
        assertEquals(listOf("image/png", "image/jpeg"), second.getAll("Accept"))
    }
}
