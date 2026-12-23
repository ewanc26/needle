package uk.ewancroft.needle.shared.aiab

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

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
}
