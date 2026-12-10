// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_urls.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyRuntimeError
import io.github.kotlinmania.kmpy.lang.PyUrl
import io.github.kotlinmania.kmpy.lang.pyBytesDecode
import io.github.kotlinmania.kmpy.lang.pyRepr
import io.github.kotlinmania.kmpy.lang.pyUrlQuote
import io.github.kotlinmania.idna.decode as idnaDecode
import io.github.kotlinmania.idna.encode as idnaEncode

private val DEFAULT_URL_PORTS: Map<String, Int?> =
    mapOf(
        "ftp" to 21,
        "http" to 80,
        "https" to 443,
        "ws" to 80,
        "wss" to 443,
        "" to null,
    )

private val ORIGIN_DEFAULT_PORTS: Map<String, Int> =
    mapOf(
        "ftp" to 21,
        "http" to 80,
        "https" to 443,
        "ws" to 80,
        "wss" to 443,
    )

internal fun primitiveValueToStr(value: Any?): String =
    when (value) {
        true -> "true"
        false -> "false"
        null -> ""
        else -> value.toString()
    }

private fun percentDecodeUrlComponent(value: String): String {
    if ('%' !in value) return value
    val bytes = mutableListOf<Byte>()
    var i = 0
    while (i < value.length) {
        if (value[i] == '%' && i + 2 < value.length) {
            val hi = value[i + 1].digitToIntOrNull(16)
            val lo = value[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                bytes.add(((hi shl 4) or lo).toByte())
                i += 3
                continue
            }
        }
        val encoded = value[i].toString().encodeToByteArray()
        for (b in encoded) {
            bytes.add(b)
        }
        i += 1
    }
    return bytes.toByteArray().decodeToString()
}

private fun encodeQueryComponent(value: String): String =
    pyUrlQuote(value, safe = "").replace("%20", "+")

private fun encodePathKeepSafe(path: String): String {
    // Preserve already percent-encoded sequences and RFC 3986 path safe characters.
    val safe = "/:@!$&'()*+,;=-._~%"
    return pyUrlQuote(path, safe = safe)
}

private fun encodeHostToAscii(rawHost: String): String {
    if (rawHost.isEmpty()) return ""
    val lower = rawHost.lowercase()
    if (lower.startsWith("[") && lower.endsWith("]")) {
        return lower.substring(1, lower.length - 1)
    }
    val hasNonAscii = lower.any { it.code > 127 }
    return if (hasNonAscii) {
        try {
            pyBytesDecode(idnaEncode(lower, uts46 = true), encoding = "ascii").lowercase()
        } catch (exc: Exception) {
            throw InvalidURL("Invalid IDNA hostname: ${exc.message}")
        }
    } else {
        lower
    }
}

private fun formatNetloc(
    rawHost: String,
    port: Int?,
): String {
    if (rawHost.isEmpty()) return ""
    val hostPart = if (':' in rawHost && !rawHost.startsWith("[")) "[$rawHost]" else rawHost
    return if (port != null) "$hostPart:$port" else hostPart
}

internal data class ParsedUriReference(
    val scheme: String,
    val userinfo: String,
    val host: String,
    val port: Int?,
    val path: String,
    val query: String?,
    val fragment: String?,
) {
    val netloc: String
        get() = formatNetloc(host, port)

    override fun toString(): String {
        val authority =
            buildString {
                if (userinfo.isNotEmpty()) {
                    append(userinfo)
                    append('@')
                }
                append(netloc)
            }
        return buildString {
            if (scheme.isNotEmpty()) {
                append(scheme)
                append(':')
            }
            if (authority.isNotEmpty()) {
                append("//")
                append(authority)
            }
            append(path)
            if (query != null) {
                append('?')
                append(query)
            }
            if (fragment != null) {
                append('#')
                append(fragment)
            }
        }
    }
}

private fun parseAuthority(
    authority: String,
    scheme: String,
): Triple<String, String, Int?> {
    if (authority.isEmpty()) return Triple("", "", null)
    val atIdx = authority.lastIndexOf('@')
    val userinfo = if (atIdx >= 0) authority.substring(0, atIdx) else ""
    val hostPort = if (atIdx >= 0) authority.substring(atIdx + 1) else authority
    var rawHost: String
    var portStr: String? = null
    if (hostPort.startsWith("[")) {
        val closeIdx = hostPort.indexOf(']')
        if (closeIdx < 0) {
            throw InvalidURL("Invalid IPv6 URL host: $hostPort")
        }
        rawHost = hostPort.substring(1, closeIdx).lowercase()
        val after = hostPort.substring(closeIdx + 1)
        if (after.startsWith(":")) {
            portStr = after.substring(1)
        } else if (after.isNotEmpty()) {
            throw InvalidURL("Invalid port after IPv6 host: $hostPort")
        }
    } else {
        val colonIdx = hostPort.lastIndexOf(':')
        if (colonIdx >= 0) {
            rawHost = encodeHostToAscii(hostPort.substring(0, colonIdx))
            portStr = hostPort.substring(colonIdx + 1)
        } else {
            rawHost = encodeHostToAscii(hostPort)
        }
    }
    var port: Int? = null
    if (!portStr.isNullOrEmpty()) {
        val parsed = portStr.toIntOrNull()
        if (parsed == null || parsed !in 0..65535) {
            throw InvalidURL("Invalid port: '$portStr'")
        }
        port = if (DEFAULT_URL_PORTS[scheme] == parsed) null else parsed
    }
    return Triple(userinfo, rawHost, port)
}

internal fun parseUriReference(rawUrl: String): ParsedUriReference {
    if (rawUrl.isEmpty()) {
        return ParsedUriReference("", "", "", null, "", null, null)
    }
    if (rawUrl.any { it.code < 0x20 || it.code == 0x7F }) {
        throw InvalidURL("Invalid non-printable ASCII character in URL.")
    }
    var rest = rawUrl
    val fragmentIdx = rest.indexOf('#')
    val fragment: String? =
        if (fragmentIdx >= 0) {
            val f = rest.substring(fragmentIdx + 1)
            rest = rest.substring(0, fragmentIdx)
            f
        } else {
            null
        }
    val queryIdx = rest.indexOf('?')
    val query: String? =
        if (queryIdx >= 0) {
            val q = rest.substring(queryIdx + 1)
            rest = rest.substring(0, queryIdx)
            q
        } else {
            null
        }
    var scheme = ""
    val colonIdx = rest.indexOf(':')
    if (colonIdx > 0) {
        val candidate = rest.substring(0, colonIdx)
        val validScheme =
            candidate[0].isLetter() &&
                candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
        if (validScheme) {
            scheme = candidate.lowercase()
            rest = rest.substring(colonIdx + 1)
        }
    }
    var userinfo = ""
    var host = ""
    var port: Int? = null
    var path: String
    if (rest.startsWith("//")) {
        val afterSlashes = rest.substring(2)
        val slashIdx = afterSlashes.indexOf('/')
        val authority = if (slashIdx >= 0) afterSlashes.substring(0, slashIdx) else afterSlashes
        path = if (slashIdx >= 0) afterSlashes.substring(slashIdx) else ""
        val (u, h, p) = parseAuthority(authority, scheme)
        userinfo = u
        host = h
        port = p
    } else {
        path = rest
    }
    if (path.isNotEmpty()) {
        path = encodePathKeepSafe(path)
    }
    return ParsedUriReference(
        scheme = scheme,
        userinfo = userinfo,
        host = host,
        port = port,
        path = path,
        query = query,
        fragment = fragment,
    )
}

private fun normalizeDotSegments(path: String): String {
    if (path.isEmpty()) return ""
    val leadingSlash = path.startsWith("/")
    val trailingSlash = path.endsWith("/") || path.endsWith("/.") || path.endsWith("/..") || path == "." || path == ".."
    val segments = mutableListOf<String>()
    for (seg in path.split('/')) {
        when (seg) {
            "", "." -> Unit
            ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
            else -> segments.add(seg)
        }
    }
    val joined = segments.joinToString("/")
    return buildString {
        if (leadingSlash) append('/')
        append(joined)
        if (trailingSlash && !endsWith('/')) append('/')
    }
}

private fun resolveRelativeUrl(
    base: URL,
    ref: URL,
): URL {
    if (ref.scheme.isNotEmpty()) {
        return ref
    }
    if (ref.rawHost.isNotEmpty()) {
        return ref.copyWith(scheme = base.scheme)
    }
    val refRawPathOnly = ref.uriReference.path
    if (refRawPathOnly.isEmpty()) {
        val newQuery = ref.uriReference.query ?: base.uriReference.query
        val newFragment = ref.uriReference.fragment
        return base.copyWith(
            query = newQuery?.encodeToByteArray(),
            fragment = newFragment,
            clearQuery = newQuery == null,
            clearFragment = newFragment == null,
        )
    }
    val mergedPath =
        if (refRawPathOnly.startsWith("/")) {
            normalizeDotSegments(refRawPathOnly)
        } else {
            val basePath = base.uriReference.path
            val dir =
                if (basePath.isEmpty()) {
                    "/"
                } else {
                    val lastSlash = basePath.lastIndexOf('/')
                    if (lastSlash >= 0) basePath.substring(0, lastSlash + 1) else "/"
                }
            normalizeDotSegments(dir + refRawPathOnly)
        }
    return URL(
        ParsedUriReference(
            scheme = base.uriReference.scheme,
            userinfo = base.uriReference.userinfo,
            host = base.uriReference.host,
            port = base.uriReference.port,
            path = mergedPath,
            query = ref.uriReference.query,
            fragment = ref.uriReference.fragment,
        ),
    )
}

/**
 * Represents a parsed and normalized URL.
 */
class URL internal constructor(
    internal val uriReference: ParsedUriReference,
) {
    constructor(url: String) : this(parseUriReference(url))

    constructor(url: Any = "") : this(
        when (url) {
            is URL -> url.uriReference
            is String -> parseUriReference(url)
            is ByteArray -> parseUriReference(pyBytesDecode(url, encoding = "ascii"))
            else -> throw IllegalArgumentException("Invalid type for url. Expected String or URL, got ${url::class.simpleName}")
        },
    )

    val scheme: String
        get() = uriReference.scheme

    val rawScheme: ByteArray
        get() = uriReference.scheme.encodeToByteArray()

    val userinfo: ByteArray
        get() = uriReference.userinfo.encodeToByteArray()

    val username: String
        get() = percentDecodeUrlComponent(uriReference.userinfo.substringBefore(':'))

    val password: String
        get() {
            val ui = uriReference.userinfo
            return if (':' in ui) percentDecodeUrlComponent(ui.substringAfter(':')) else ""
        }

    val host: String
        get() {
            val raw = uriReference.host
            return if ("xn--" in raw) idnaDecode(raw, display = true) else raw
        }

    val rawHost: ByteArray
        get() = uriReference.host.encodeToByteArray()

    val port: Int?
        get() = uriReference.port

    val netloc: ByteArray
        get() = uriReference.netloc.encodeToByteArray()

    val path: String
        get() = percentDecodeUrlComponent(uriReference.path.ifEmpty { "/" })

    val query: ByteArray
        get() = (uriReference.query.orEmpty()).encodeToByteArray()

    val params: QueryParams
        get() = QueryParams(uriReference.query)

    val rawPath: ByteArray
        get() {
            val basePath = uriReference.path.ifEmpty { "/" }
            val combined = if (uriReference.query != null) "$basePath?${uriReference.query}" else basePath
            return combined.encodeToByteArray()
        }

    val fragment: String
        get() = percentDecodeUrlComponent(uriReference.fragment.orEmpty())

    val isAbsoluteUrl: Boolean
        get() = uriReference.scheme.isNotEmpty() && uriReference.host.isNotEmpty()

    val isRelativeUrl: Boolean
        get() = !isAbsoluteUrl

    val origin: Origin
        get() = Origin(this)

    fun copyWith(
        scheme: String? = null,
        username: String? = null,
        password: String? = null,
        clearUserinfo: Boolean = false,
        host: String? = null,
        port: Int? = null,
        clearPort: Boolean = false,
        path: String? = null,
        rawPath: ByteArray? = null,
        query: ByteArray? = null,
        clearQuery: Boolean = false,
        params: Any? = null,
        fragment: String? = null,
        clearFragment: Boolean = false,
    ): URL {
        val newScheme = (scheme ?: uriReference.scheme).lowercase()
        val newUserinfo =
            when {
                clearUserinfo -> ""
                username != null || password != null -> {
                    val u = pyUrlQuote(username ?: this.username, safe = "")
                    val p = pyUrlQuote(password ?: this.password, safe = "")
                    if (p.isNotEmpty()) "$u:$p" else u
                }
                else -> uriReference.userinfo
            }
        val newHost = if (host != null) encodeHostToAscii(host) else uriReference.host
        val rawPort =
            when {
                clearPort -> null
                port != null -> port
                else -> uriReference.port
            }
        val newPort = if (rawPort != null && DEFAULT_URL_PORTS[newScheme] == rawPort) null else rawPort
        var newPath = if (path != null) encodePathKeepSafe(path) else uriReference.path
        var newQuery =
            when {
                clearQuery -> null
                params != null -> {
                    val qp = QueryParams(params)
                    if (qp.isEmpty()) null else qp.toString()
                }
                query != null -> pyBytesDecode(query, encoding = "ascii")
                else -> uriReference.query
            }
        if (rawPath != null) {
            val decoded = pyBytesDecode(rawPath, encoding = "ascii")
            val qIdx = decoded.indexOf('?')
            if (qIdx >= 0) {
                newPath = decoded.substring(0, qIdx)
                newQuery = decoded.substring(qIdx + 1)
            } else {
                newPath = decoded
                newQuery = null
            }
        }
        val newFragment =
            when {
                clearFragment -> null
                fragment != null -> pyUrlQuote(fragment, safe = "/?:@!$&'()*+,;=-._~%")
                else -> uriReference.fragment
            }
        return URL(
            ParsedUriReference(
                scheme = newScheme,
                userinfo = newUserinfo,
                host = newHost,
                port = newPort,
                path = newPath,
                query = newQuery,
                fragment = newFragment,
            ),
        )
    }

    fun copySetParam(
        key: String,
        value: Any? = null,
    ): URL = copyWith(params = params.set(key, value))

    fun copyAddParam(
        key: String,
        value: Any? = null,
    ): URL = copyWith(params = params.add(key, value))

    fun copyRemoveParam(key: String): URL = copyWith(params = params.remove(key))

    fun copyMergeParams(params: Any?): URL = copyWith(params = this.params.merge(params))

    fun join(url: Any): URL {
        val other = if (url is URL) url else URL(url)
        return resolveRelativeUrl(this, other)
    }

    override fun hashCode(): Int = toString().hashCode()

    override fun equals(other: Any?): Boolean =
        when (other) {
            is URL -> toString() == other.toString()
            is String -> toString() == URL(other).toString()
            else -> false
        }

    override fun toString(): String = uriReference.toString()

    fun repr(): String {
        val maskedUserinfo =
            if (':' in uriReference.userinfo) {
                "${uriReference.userinfo.substringBefore(':')}:[secure]"
            } else {
                uriReference.userinfo
            }
        val authority =
            buildString {
                if (maskedUserinfo.isNotEmpty()) {
                    append(maskedUserinfo)
                    append('@')
                }
                append(uriReference.netloc)
            }
        val masked =
            buildString {
                if (scheme.isNotEmpty()) {
                    append(scheme)
                    append(':')
                }
                if (authority.isNotEmpty()) {
                    append("//")
                    append(authority)
                }
                append(uriReference.path)
                if (uriReference.query != null) {
                    append('?')
                    append(uriReference.query)
                }
                if (uriReference.fragment != null) {
                    append('#')
                    append(uriReference.fragment)
                }
            }
        return "URL(${pyRepr(masked)})"
    }
}

/**
 * The scheme, host, and effective port of an absolute URL (RFC 9110 §4.3.1).
 */
data class Origin(
    val scheme: String,
    val host: String,
    val port: Int?,
) {
    constructor(url: URL) : this(
        scheme =
            if (url.isRelativeUrl) {
                throw IllegalArgumentException("URL must be absolute to have an origin")
            } else {
                url.scheme
            },
        host = url.host,
        port = url.port ?: ORIGIN_DEFAULT_PORTS[url.scheme],
    )

    constructor(url: String) : this(URL(url))
}

/**
 * Immutable URL query parameters multi-dict.
 */
class QueryParams private constructor(
    private val backingDict: Map<String, List<String>>,
) {
    constructor(value: Any? = null) : this(parseQueryParamsInput(value))

    val size: Int
        get() = backingDict.size

    val keys: Set<String>
        get() = backingDict.keys

    val values: List<String>
        get() = backingDict.values.map { it.first() }

    fun toMap(): Map<String, String> = backingDict.mapValues { (_, v) -> v.first() }

    fun items(): List<Pair<String, String>> = backingDict.map { (k, v) -> k to v.first() }

    fun isEmpty(): Boolean = backingDict.isEmpty()

    fun isNotEmpty(): Boolean = backingDict.isNotEmpty()

    operator fun contains(key: String): Boolean = containsKey(key)

    fun containsKey(key: String): Boolean = key in backingDict

    fun containsValue(value: String): Boolean = backingDict.values.any { it.first() == value }

    operator fun get(key: String): String? = backingDict[key]?.firstOrNull()

    fun get(
        key: String,
        default: String?,
    ): String? = backingDict[key]?.firstOrNull() ?: default

    fun getList(key: String): List<String> = backingDict[key]?.toList().orEmpty()

    fun multiItems(): List<Pair<String, String>> =
        buildList {
            for ((k, vs) in backingDict) {
                for (v in vs) {
                    add(k to v)
                }
            }
        }

    fun set(
        key: String,
        value: Any? = null,
    ): QueryParams {
        val next = LinkedHashMap(backingDict)
        next[key] = listOf(primitiveValueToStr(value))
        return QueryParams(next)
    }

    fun add(
        key: String,
        value: Any? = null,
    ): QueryParams {
        val next = LinkedHashMap(backingDict)
        next[key] = getList(key) + primitiveValueToStr(value)
        return QueryParams(next)
    }

    fun remove(key: String): QueryParams {
        val next = LinkedHashMap(backingDict)
        next.remove(key)
        return QueryParams(next)
    }

    fun merge(params: Any? = null): QueryParams {
        val other = QueryParams(params)
        val next = LinkedHashMap(backingDict)
        next.putAll(other.backingDict)
        return QueryParams(next)
    }

    fun update(params: Any? = null): Nothing = throw PyRuntimeError("QueryParams are immutable since 0.18.0. Use `q = q.merge(...)` to create an updated copy.")

    override fun hashCode(): Int = toString().hashCode()

    override fun equals(other: Any?): Boolean {
        if (other !is QueryParams) return false
        return multiItems().sortedWith(compareBy({ it.first }, { it.second })) ==
            other.multiItems().sortedWith(compareBy({ it.first }, { it.second }))
    }

    override fun toString(): String =
        multiItems().joinToString("&") { (k, v) ->
            "${encodeQueryComponent(k)}=${encodeQueryComponent(v)}"
        }

    fun repr(): String = "QueryParams(${pyRepr(toString())})"

    companion object {
        private fun parseQueryParamsInput(value: Any?): Map<String, List<String>> {
            val result = LinkedHashMap<String, MutableList<String>>()
            when (value) {
                null -> Unit
                is QueryParams -> {
                    for ((k, v) in value.backingDict) {
                        result[k] = v.toMutableList()
                    }
                }
                is String -> {
                    for ((k, v) in PyUrl.parseQsl(value, keepBlankValues = true)) {
                        result.getOrPut(k) { mutableListOf() }.add(v)
                    }
                }
                is ByteArray -> {
                    val str = pyBytesDecode(value, encoding = "ascii")
                    for ((k, v) in PyUrl.parseQsl(str, keepBlankValues = true)) {
                        result.getOrPut(k) { mutableListOf() }.add(v)
                    }
                }
                is Map<*, *> -> {
                    for ((rawKey, rawVal) in value) {
                        val key = rawKey.toString()
                        val list = result.getOrPut(key) { mutableListOf() }
                        when (rawVal) {
                            is Iterable<*> -> rawVal.forEach { list.add(primitiveValueToStr(it)) }
                            else -> list.add(primitiveValueToStr(rawVal))
                        }
                    }
                }
                is Iterable<*> -> {
                    for (item in value) {
                        when (item) {
                            is Pair<*, *> -> {
                                result.getOrPut(item.first.toString()) { mutableListOf() }.add(primitiveValueToStr(item.second))
                            }
                            is List<*> -> {
                                if (item.size >= 2) {
                                    result.getOrPut(item[0].toString()) { mutableListOf() }.add(primitiveValueToStr(item[1]))
                                }
                            }
                        }
                    }
                }
            }
            return result
        }
    }
}

fun hostHeader(url: URL): ByteArray {
    val netloc = url.netloc
    val str = pyBytesDecode(netloc, encoding = "ascii")
    if (str.startsWith("[")) {
        val bracketIdx = str.indexOf(']')
        if (bracketIdx >= 0) {
            val host = str.substring(0, bracketIdx).substringBefore('%')
            val suffix = str.substring(bracketIdx)
            return (host + suffix).encodeToByteArray()
        }
    }
    return netloc
}
