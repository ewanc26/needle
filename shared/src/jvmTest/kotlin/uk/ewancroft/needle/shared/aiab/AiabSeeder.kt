package uk.ewancroft.needle.shared.aiab

import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import uk.ewancroft.needle.shared.write.SignedInAccount
import uk.ewancroft.needle.shared.write.WriteException

/**
 * A signed-in sandbox account that can write to permissioned spaces. It signs in
 * with the sandbox's seeded password, which stands in for OAuth here and nowhere
 * else.
 */
internal class SandboxWriter(
    private val sandbox: AiabSandbox,
    val account: SandboxAccount,
) : SignedInAccount {
    override val did: String get() = account.did

    override suspend fun procedure(method: String, input: JsonObject): JsonObject {
        // Nothing has been written if signing in fails, so say the write was not sent.
        fun notSent(cause: Exception) =
            WriteException("could not sign in", outcomeUnknown = false, cause = cause)
        val signedIn = try {
            token
        } catch (e: IllegalStateException) {
            throw notSent(e)
        } catch (e: IOException) {
            throw notSent(e)
        }
        val (status, body) = post(method, signedIn, input)
        if (status != 200) {
            throw WriteException.answered(method, status, body["error"]?.jsonPrimitive?.content)
        }
        return body
    }

    private val token: String by lazy {
        val (status, body) = post(
            "com.atproto.server.createSession", null,
            buildJsonObject {
                put("identifier", account.handle)
                put("password", account.password)
            },
        )
        check(status == 200) { "could not sign in as $account: $status" }
        checkNotNull(body["accessJwt"]) { "$account signed in without a token" }.jsonPrimitive.content
    }

    /** Creates this account's space of [type] with key `self`, or leaves the existing one. */
    fun createSpace(type: String, publicRead: Boolean, publicWrite: Boolean) {
        val (status, body) = post(
            "com.atproto.space.createSpace", token,
            buildJsonObject {
                put("spaceType", type)
                put("skey", "self")
                put(
                    "policy",
                    buildJsonObject {
                        put("\$type", "com.atproto.memberspace.policy")
                        put("publicRead", publicRead)
                        put("publicWrite", publicWrite)
                    },
                )
            },
        )
        val exists = body["error"]?.jsonPrimitive?.content == "SpaceAlreadyExists"
        check(status == 200 || exists) { "could not create $type for $account: $status $body" }
    }

    /** Writes at a fixed key, so that seeding again changes nothing that matters. */
    fun put(space: String, collection: String, rkey: String, record: JsonObjectBuilder.() -> Unit) {
        val (status, body) = post(
            "com.atproto.space.putRecord", token,
            buildJsonObject {
                put("space", space)
                put("repo", account.did)
                put("collection", collection)
                put("rkey", rkey)
                put(
                    "record",
                    buildJsonObject {
                        put("\$type", collection)
                        record()
                    },
                )
            },
        )
        check(status == 200) { "could not write $collection/$rkey for $account: $status $body" }
    }

    private fun post(method: String, bearer: String?, input: JsonObject): Pair<Int, JsonObject> {
        val request = Request.Builder()
            .url("${account.pds}/xrpc/$method")
            .post(input.toString().toRequestBody("application/json".toMediaType()))
            .apply { if (bearer != null) header("authorization", "Bearer $bearer") }
            .build()
        return sandbox.http.newCall(request).execute().use {
            val text = it.body.string().ifBlank { "{}" }
            // As with the state files: a parse error quotes its input, here maybe a session token.
            val body = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            it.code to checkNotNull(body) { "$method answered ${it.code} without a JSON object" }
        }
    }
}
