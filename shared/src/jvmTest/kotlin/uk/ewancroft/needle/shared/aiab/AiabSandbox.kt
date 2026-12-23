package uk.ewancroft.needle.shared.aiab

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import uk.ewancroft.needle.shared.space.CircleReader
import uk.ewancroft.needle.shared.space.Endpoints

/** A seeded sandbox account. Its password is never printed. */
internal class SandboxAccount(
    val handle: String,
    val did: String,
    val pds: String,
    val password: String,
) {
    override fun toString() = handle
}

/**
 * A local Atmosphere in a Box network, described by its workspace's `state/`
 * directory. This is test code: no app carries a custom trust anchor or proxy.
 */
internal class AiabSandbox private constructor(
    private val domain: String,
    val endpoints: Endpoints,
    val accounts: List<SandboxAccount>,
    private val proxy: URI,
    private val caFile: File,
) {
    /** Hosts outside the sandbox that something tried to reach. Should stay empty. */
    val refusedHosts = CopyOnWriteArrayList<String>()

    /** Reaches sandbox names only, through the proxy, trusting only the sandbox CA. */
    val http: OkHttpClient by lazy {
        val trust = trustOnly(caFile)
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxy.host, proxy.port)))
            .sslSocketFactory(tls.socketFactory, trust)
            .followRedirects(false)
            .addInterceptor { chain ->
                val host = chain.request().url.host
                if (!inSandbox(host)) {
                    refusedHosts += host
                    throw IOException("refusing $host, which is not in the sandbox")
                }
                chain.proceed(chain.request())
            }
            .build()
    }

    fun reader() = CircleReader(HttpClient(OkHttp) { engine { preconfigured = http } }, endpoints)

    private fun inSandbox(host: String) = host == domain || host.endsWith(".$domain")

    private fun trustOnly(file: File): X509TrustManager {
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
        val certificate = file.inputStream().use {
            CertificateFactory.getInstance("X.509").generateCertificate(it)
        }
        store.setCertificateEntry("sandbox", certificate)
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(store)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
    }

    companion object {
        const val STATE = "NEEDLE_AIAB_STATE"
        const val PROXY = "NEEDLE_AIAB_PROXY"
        const val PLC_URL = "NEEDLE_AIAB_PLC_URL"
        const val RESOLVER_URL = "NEEDLE_AIAB_RESOLVER_URL"
        const val CA_FILE = "NEEDLE_AIAB_CA_FILE"

        /**
         * Null when no sandbox is asked for. Anything half set up is an error, so
         * that a broken configuration never passes as a skip.
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): AiabSandbox? {
            val set = listOf(STATE, PROXY, PLC_URL, RESOLVER_URL, CA_FILE)
                .filter { !env[it].isNullOrBlank() }
            if (set.isEmpty()) return null
            val state = File(requireNotNull(env[STATE]?.ifBlank { null }) { "$set set without $STATE" })
            require(state.isAbsolute && state.isDirectory) { "$STATE must be an absolute path to state/" }

            val manifest = readObject(state.resolve("manifest.json"))
            val domain = manifest.text("domain")
            // `.test` is reserved, so nothing real can be written to by mistake.
            require(domain.endsWith(".test")) { "sandbox domain must end in .test" }
            val pdsUrls = manifest.getValue("pds").jsonArray
                .associate { it.jsonObject.text("id") to it.jsonObject.text("url") }
            val accounts = readObject(state.resolve("accounts.json")).getValue("accounts").jsonObject
                .values.map { it.jsonObject }
                .map {
                    SandboxAccount(
                        it.text("handle"), it.text("did"),
                        pdsUrls.getValue(it.text("pds")), it.text("password"),
                    )
                }
                .sortedBy { it.handle }

            val caFile = env[CA_FILE]?.ifBlank { null }?.let(::File) ?: state.resolve("ca/root.crt")
            require(caFile.isFile) { "no CA certificate at $caFile" }
            val endpoints = Endpoints(
                plcDirectory = env[PLC_URL]?.ifBlank { null } ?: manifest.text("plc"),
                handleResolver = env[RESOLVER_URL]?.ifBlank { null } ?: pdsUrls.values.first(),
            )
            val proxy = URI(env[PROXY]?.ifBlank { null } ?: "http://127.0.0.1:8888")
            require(proxy.host != null && proxy.port > 0) { "$PROXY must be http://host:port" }
            return AiabSandbox(domain, endpoints, accounts, proxy, caFile)
        }

        private fun readObject(file: File): JsonObject {
            require(file.isFile) { "missing $file: has `aiab create` and `aiab seed` been run?" }
            // A parse error quotes its input, which in accounts.json holds passwords,
            // so neither its message nor the error itself is passed on.
            val text = file.readText()
            return requireNotNull(
                runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull(),
            ) { "$file is not a readable JSON object" }
        }

        private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    }
}
