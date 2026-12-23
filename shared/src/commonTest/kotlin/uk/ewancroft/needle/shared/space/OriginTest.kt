package uk.ewancroft.needle.shared.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OriginTest {
    @Test
    fun acceptsAPublicHttpsOrigin() {
        assertEquals("https://pds.example.com", safeOrigin("https://pds.example.com/"))
        assertEquals("https://pds.example.com:8443", safeOrigin("https://pds.example.com:8443"))
    }

    @Test
    fun refusesAnythingElse() {
        for (endpoint in listOf(
            "http://pds.example.com", "https://localhost", "https://127.0.0.1", "https://[::1]",
            "https://10.0.0.1", "https://router.local", "https://user@pds.example.com",
            "https://pds.example.com/path", "https://pds.example.com?x=1", "file:///etc/passwd", "",
        )) assertNull(safeOrigin(endpoint), endpoint)
    }
}
