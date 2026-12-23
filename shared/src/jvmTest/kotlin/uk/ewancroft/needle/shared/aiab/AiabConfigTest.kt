package uk.ewancroft.needle.shared.aiab

import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiabConfigTest {
    @Test
    fun isOffWhenNothingIsSet() {
        assertNull(AiabSandbox.fromEnvironment(mapOf(AiabSandbox.STATE to "")))
    }

    @Test
    fun refusesHalfASetUp() {
        for (env in listOf(
            mapOf(AiabSandbox.PROXY to "http://127.0.0.1:8888"),
            mapOf(AiabSandbox.STATE to "relative/state"),
            mapOf(AiabSandbox.STATE to "/nonexistent/needle/state"),
        )) assertFailsWith<IllegalArgumentException> { AiabSandbox.fromEnvironment(env) }
    }

    @Test
    fun keepsPasswordsOutOfAParseFailure() {
        val state = createTempDirectory("needle-state").toFile()
        try {
            state.resolve("manifest.json")
                .writeText("""{"domain":"atmosbox.test","plc":"https://plc.atmosbox.test","pds":[]}""")
            state.resolve("accounts.json").writeText("""{"accounts":{"a":{"password":"made-up" x}}}""")
            val failure = assertFailsWith<IllegalArgumentException> {
                AiabSandbox.fromEnvironment(mapOf(AiabSandbox.STATE to state.absolutePath))
            }
            assertTrue("accounts.json" in failure.message.orEmpty())
            assertFalse("made-up" in failure.stackTraceToString())
        } finally {
            state.deleteRecursively()
        }
    }
}
