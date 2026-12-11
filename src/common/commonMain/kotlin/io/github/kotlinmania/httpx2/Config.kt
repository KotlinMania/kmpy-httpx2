// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_config.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.httpcore2.defaultSslContext
import io.github.kotlinmania.kmpy.lang.pyRepr
import io.github.kotlinmania.opensslsys.SSL_VERIFY_NONE
import io.github.kotlinmania.rustls.enums.ProtocolVersion
import io.github.kotlinmania.truststore.PROTOCOL_TLS_CLIENT
import io.github.kotlinmania.truststore.SSLContext
import io.github.kotlinmania.truststore.createDefaultContext

class UnsetType

val UNSET: UnsetType = UnsetType()

fun createSslContext(
    verify: Any = true,
    cert: Any? = null,
    trustEnv: Boolean = true,
): SSLContext {
    val ctx: SSLContext =
        when (verify) {
            true -> defaultSslContext(kmTrustEnv = trustEnv)
            false -> {
                SSLContext(PROTOCOL_TLS_CLIENT).also {
                    it.checkHostname = false
                    it.verifyMode = SSL_VERIFY_NONE
                    it.minimumVersion = ProtocolVersion.Tlsv12
                    it.maximumVersion = ProtocolVersion.Tlsv13
                }
            }
            is String -> {
                if (cert != null) {
                    throw IllegalArgumentException(
                        "`verify=<str>` cannot be combined with `cert=...`. " +
                            "Build an `ssl.SSLContext` and pass it as `verify=<ctx>`.",
                    )
                }
                createDefaultContext(cafile = verify)
            }
            is SSLContext -> verify
            else -> throw IllegalArgumentException("Unsupported verify parameter: ${verify::class.simpleName}")
        }
    if (cert != null) {
        when (cert) {
            is String -> ctx.loadCertChain(cert)
            is List<*> -> {
                val certfile = cert.getOrNull(0) as? String ?: throw IllegalArgumentException("Invalid cert tuple")
                val keyfile = cert.getOrNull(1) as? String
                val password = cert.getOrNull(2) as? String
                ctx.loadCertChain(certfile, keyfile = keyfile, password = password)
            }
            is Pair<*, *> -> {
                val certfile = cert.first as? String ?: throw IllegalArgumentException("Invalid cert pair")
                val keyfile = cert.second as? String
                ctx.loadCertChain(certfile, keyfile = keyfile)
            }
        }
    }
    return ctx
}

/**
 * Timeout configuration for connect, read, write, and pool operations.
 */
data class Timeout(
    val connect: Double?,
    val read: Double?,
    val write: Double?,
    val pool: Double?,
) {
    constructor(timeout: Double?) : this(
        connect = timeout,
        read = timeout,
        write = timeout,
        pool = timeout,
    )

    fun asDict(): Map<String, Double?> =
        mapOf(
            "connect" to connect,
            "read" to read,
            "write" to write,
            "pool" to pool,
        )

    fun repr(): String {
        val distinct = setOf(connect, read, write, pool)
        if (distinct.size == 1) {
            return "Timeout(timeout=$connect)"
        }
        return "Timeout(connect=$connect, read=$read, write=$write, pool=$pool)"
    }

    companion object {
        fun from(value: Any?): Timeout =
            when (value) {
                is Timeout -> value
                null -> Timeout(null)
                is Number -> Timeout(value.toDouble())
                is List<*> -> {
                    val c = (value.getOrNull(0) as? Number)?.toDouble()
                    val r = (value.getOrNull(1) as? Number)?.toDouble()
                    val w = (value.getOrNull(2) as? Number)?.toDouble()
                    val p = (value.getOrNull(3) as? Number)?.toDouble()
                    Timeout(connect = c, read = r, write = w, pool = p)
                }
                else -> throw IllegalArgumentException("Invalid timeout: ${value::class.simpleName}")
            }
    }
}

/**
 * Configuration for connection pool limits.
 */
data class Limits(
    val maxConnections: Int? = null,
    val maxKeepaliveConnections: Int? = null,
    val keepaliveExpiry: Double? = 5.0,
)

/**
 * Proxy configuration.
 */
class Proxy(
    url: Any,
    val sslContext: SSLContext? = null,
    auth: Any? = null,
    headers: Any? = null,
) {
    val url: URL
    val auth: Pair<String, String>?
    val headers: Headers = Headers(headers)

    init {
        var parsedUrl = if (url is URL) url else URL(url)
        if (parsedUrl.scheme !in listOf("http", "https", "socks5", "socks5h")) {
            throw IllegalArgumentException("Unknown scheme for proxy URL ${parsedUrl.repr()}")
        }
        var resolvedAuth: Pair<String, String>? =
            when (auth) {
                null -> null
                is Pair<*, *> -> auth.first.toString() to auth.second.toString()
                is List<*> ->
                    if (auth.size >= 2) auth[0].toString() to auth[1].toString() else null
                else -> throw IllegalArgumentException("Proxy auth must be a (username, password) pair")
            }
        if (parsedUrl.username.isNotEmpty() || parsedUrl.password.isNotEmpty()) {
            resolvedAuth = parsedUrl.username to parsedUrl.password
            parsedUrl = parsedUrl.copyWith(clearUserinfo = true)
        }
        this.url = parsedUrl
        this.auth = resolvedAuth
    }

    val rawAuth: List<ByteArray>?
        get() = auth?.let { (u, p) -> listOf(u.encodeToByteArray(), p.encodeToByteArray()) }

    fun repr(): String {
        val maskedAuth = auth?.let { (u, _) -> "($u, ********)" }
        val authPart = if (maskedAuth != null) ", auth=$maskedAuth" else ""
        val headersPart = if (headers.isNotEmpty()) ", headers=$headers" else ""
        return "Proxy(${pyRepr(url.toString())}$authPart$headersPart)"
    }
}

val DEFAULT_TIMEOUT_CONFIG: Timeout = Timeout(5.0)
val DEFAULT_LIMITS: Limits = Limits(maxConnections = 100, maxKeepaliveConnections = 20)
const val DEFAULT_MAX_REDIRECTS: Int = 20
const val DEFAULT_MAX_EVENT_SIZE_BYTES: Int = 1024 * 1024
const val DEFAULT_MAX_MESSAGE_SIZE_BYTES: Int = 65_536
const val DEFAULT_QUEUE_SIZE: Int = 512
const val DEFAULT_KEEPALIVE_PING_INTERVAL_SECONDS: Double = 20.0
const val DEFAULT_KEEPALIVE_PING_TIMEOUT_SECONDS: Double = 20.0
