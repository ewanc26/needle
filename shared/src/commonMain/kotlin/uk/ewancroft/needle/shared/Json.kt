package uk.ewancroft.needle.shared

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal fun JsonElement?.asObject() = this as? JsonObject

internal fun JsonElement?.asArray(): List<JsonElement> = (this as? JsonArray).orEmpty()

internal fun JsonElement?.asString() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** As [asString], for the space package. */
internal fun JsonElement?.asText() = asString()

internal fun JsonElement?.asInt() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
