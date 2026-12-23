package uk.ewancroft.redthat.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ClientMetadataScopeAlignmentTest {
    @Test
    fun draftMetadataDeclaresTheSharedScopes() {
        // Gradle runs this from shared/.
        val draft = File("../website/oauth/client-metadata.draft.json").readText()
        val scope = Json.parseToJsonElement(draft).jsonObject.getValue("scope").jsonPrimitive.content
        assertEquals(RedthatOAuth.scope, scope)
    }
}
