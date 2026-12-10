// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_models.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyJson
import io.github.kotlinmania.kmpy.lang.PyRuntimeError
import io.github.kotlinmania.kmpy.lang.pyBytesDecode
import io.github.kotlinmania.kmpy.lang.pyBytesJoin
import io.github.kotlinmania.kmpy.lang.pyBytesLower
import io.github.kotlinmania.kmpy.lang.pyRepr
import io.github.kotlinmania.kmpy.lang.pyStrEncode

private val SENSITIVE_HEADERS: Set<String> = setOf("authorization", "proxy-authorization")

private fun normalizeHeaderKey(
    key: Any,
    encoding: String?,
): ByteArray =
    when (key) {
        is ByteArray -> key
        is String -> pyStrEncode(key, encoding = encoding ?: "ascii")
        else -> throw IllegalArgumentException("Header key must be String or ByteArray, not ${key::class.simpleName}")
    }

private fun normalizeHeaderValue(
    value: Any,
    encoding: String?,
): ByteArray =
    when (value) {
        is ByteArray -> value
        is String -> pyStrEncode(value, encoding = encoding ?: "ascii")
        else -> throw IllegalArgumentException("Header value must be String or ByteArray, not ${value::class.simpleName}")
    }

private fun parseContentTypeCharset(contentType: String): String? {
    for (part in contentType.split(';').drop(1)) {
        val trimmed = part.trim()
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx > 0) {
            val paramName = trimmed.substring(0, eqIdx).trim().lowercase()
            if (paramName == "charset") {
                return trimmed.substring(eqIdx + 1).trim().trim('"', '\'')
            }
        }
    }
    return null
}

private fun parseHeaderLinks(rawValue: String): List<Map<String, String>> {
    val links = mutableListOf<Map<String, String>>()
    val trimmed = rawValue.trim(' ', '\'', '"')
    if (trimmed.isEmpty()) return links
    for (part in Regex(", *<").split(trimmed)) {
        val semiIdx = part.indexOf(';')
        val urlPart = if (semiIdx >= 0) part.substring(0, semiIdx) else part
        val paramsPart = if (semiIdx >= 0) part.substring(semiIdx + 1) else ""
        val link = linkedMapOf("url" to urlPart.trim('<', '>', ' ', '\'', '"'))
        for (param in paramsPart.split(';')) {
            val eqIdx = param.indexOf('=')
            if (eqIdx < 0) break
            val k = param.substring(0, eqIdx).trim(' ', '\'', '"')
            val v = param.substring(eqIdx + 1).trim(' ', '\'', '"')
            link[k] = v
        }
        links.add(link)
    }
    return links
}

/**
 * Case-insensitive HTTP headers multi-dict.
 */
class Headers(
    headers: Any? = null,
    encoding: String? = null,
) {
    private val backingList: MutableList<Triple<ByteArray, ByteArray, ByteArray>> = mutableListOf()
    private var backingEncoding: String? = encoding

    init {
        when (headers) {
            null -> Unit
            is Headers -> {
                for (item in headers.backingList) {
                    backingList.add(item)
                }
            }
            is Map<*, *> -> {
                for ((k, v) in headers) {
                    if (k != null && v != null) {
                        val bk = normalizeHeaderKey(k, encoding)
                        val bv = normalizeHeaderValue(v, encoding)
                        backingList.add(Triple(bk, pyBytesLower(bk), bv))
                    }
                }
            }
            is Iterable<*> -> {
                for (entry in headers) {
                    val (rawK, rawV) =
                        when (entry) {
                            is Pair<*, *> -> entry.first to entry.second
                            is List<*> -> if (entry.size >= 2) entry[0] to entry[1] else null to null
                            else -> null to null
                        }
                    if (rawK != null && rawV != null) {
                        val bk = normalizeHeaderKey(rawK, encoding)
                        val bv = normalizeHeaderValue(rawV, encoding)
                        backingList.add(Triple(bk, pyBytesLower(bk), bv))
                    }
                }
            }
        }
    }

    var encoding: String
        get() {
            val existing = backingEncoding
            if (existing != null) return existing
            val detected =
                run {
                    var result = "iso-8859-1"
                    for (candidate in listOf("ascii", "utf-8")) {
                        val ok =
                            backingList.all { (k, _, v) ->
                                try {
                                    pyBytesDecode(k, encoding = candidate)
                                    pyBytesDecode(v, encoding = candidate)
                                    true
                                } catch (_: Exception) {
                                    false
                                }
                            }
                        if (ok) {
                            result = candidate
                            break
                        }
                    }
                    result
                }
            backingEncoding = detected
            return detected
        }
        set(value) {
            backingEncoding = value
        }

    val raw: List<List<ByteArray>>
        get() = backingList.map { (rawKey, _, value) -> listOf(rawKey, value) }

    val size: Int
        get() = keys.size

    val keys: Set<String>
        get() = backingList.mapTo(LinkedHashSet()) { (_, lowerKey, _) -> pyBytesDecode(lowerKey, encoding = encoding) }

    val values: List<String>
        get() = asMergedMap().values.toList()

    fun toMap(): Map<String, String> = asMergedMap().toMap()

    fun items(): List<Pair<String, String>> = asMergedMap().map { (k, v) -> k to v }

    fun isEmpty(): Boolean = backingList.isEmpty()

    fun isNotEmpty(): Boolean = backingList.isNotEmpty()

    operator fun contains(key: String): Boolean = containsKey(key)

    fun containsKey(key: String): Boolean {
        val target = key.lowercase().encodeToByteArray()
        return backingList.any { (_, lowerKey, _) -> lowerKey.contentEquals(target) }
    }

    fun containsValue(value: String): Boolean = asMergedMap().containsValue(value)

    operator fun get(key: String): String? {
        val target = key.lowercase().encodeToByteArray()
        val matches =
            backingList
                .filter { (_, lowerKey, _) -> lowerKey.contentEquals(target) }
                .map { (_, _, v) -> pyBytesDecode(v, encoding = encoding) }
        return if (matches.isEmpty()) null else matches.joinToString(", ")
    }

    fun get(
        key: String,
        default: String?,
    ): String? = get(key) ?: default

    fun getList(
        key: String,
        splitCommas: Boolean = false,
    ): List<String> {
        val target = key.lowercase().encodeToByteArray()
        val values =
            backingList
                .filter { (_, lowerKey, _) -> lowerKey.contentEquals(target) }
                .map { (_, _, v) -> pyBytesDecode(v, encoding = encoding) }
        if (!splitCommas) return values
        return values.flatMap { v -> v.split(',').map { it.trim() } }
    }

    fun multiItems(): List<Pair<String, String>> =
        backingList.map { (_, lowerKey, value) ->
            pyBytesDecode(lowerKey, encoding = encoding) to pyBytesDecode(value, encoding = encoding)
        }

    operator fun set(
        key: String,
        value: String,
    ) {
        put(key, value)
    }

    fun put(
        key: String,
        value: String,
    ): String? {
        val prev = get(key)
        val bk = normalizeHeaderKey(key, encoding)
        val lower = pyBytesLower(bk)
        val bv = normalizeHeaderValue(value, encoding)
        val firstIdx = backingList.indexOfFirst { (_, lk, _) -> lk.contentEquals(lower) }
        backingList.removeAll { (_, lk, _) -> lk.contentEquals(lower) }
        if (firstIdx >= 0) {
            backingList.add(firstIdx, Triple(bk, lower, bv))
        } else {
            backingList.add(Triple(bk, lower, bv))
        }
        return prev
    }

    fun remove(key: String): String? {
        val prev = get(key)
        val target = key.lowercase().encodeToByteArray()
        backingList.removeAll { (_, lk, _) -> lk.contentEquals(target) }
        return prev
    }

    fun putAll(from: Map<out String, String>) {
        for ((k, v) in from) {
            put(k, v)
        }
    }

    fun clear() {
        backingList.clear()
    }

    fun setDefault(
        key: String,
        default: String,
    ): String {
        val existing = get(key)
        if (existing != null) return existing
        put(key, default)
        return default
    }

    fun update(headers: Any?) {
        val other = Headers(headers)
        val seen = mutableSetOf<String>()
        for ((rawKey, lowerKey, value) in other.backingList) {
            val lowerStr = pyBytesDecode(lowerKey, encoding = other.encoding)
            if (seen.add(lowerStr)) {
                backingList.removeAll { (_, lk, _) -> lk.contentEquals(lowerKey) }
            }
            backingList.add(Triple(rawKey, lowerKey, value))
        }
    }

    fun copy(): Headers = Headers(this, encoding = backingEncoding)

    private fun asMergedMap(): MutableMap<String, String> {
        val map = LinkedHashMap<String, String>()
        for ((_, lowerKey, value) in backingList) {
            val k = pyBytesDecode(lowerKey, encoding = encoding)
            val v = pyBytesDecode(value, encoding = encoding)
            val existing = map[k]
            map[k] = if (existing != null) "$existing, $v" else v
        }
        return map
    }

    override fun equals(other: Any?): Boolean {
        val otherHeaders =
            when (other) {
                is Headers -> other
                is Map<*, *> -> Headers(other)
                else -> return false
            }
        val selfItems = multiItems().sortedWith(compareBy({ it.first }, { it.second }))
        val otherItems = otherHeaders.multiItems().sortedWith(compareBy({ it.first }, { it.second }))
        return selfItems == otherItems
    }

    override fun hashCode(): Int = multiItems().sortedWith(compareBy({ it.first }, { it.second })).hashCode()

    override fun toString(): String {
        val masked =
            multiItems().map { (k, v) ->
                val displayVal = if (k in SENSITIVE_HEADERS) "[secure]" else v
                "${pyRepr(k)}: ${pyRepr(displayVal)}"
            }
        return "Headers({${masked.joinToString(", ")}})"
    }
}

/**
 * Simple HTTP cookie jar with domain/path scoping.
 */
class Cookies(
    cookies: Any? = null,
) {
    private data class StoredCookie(
        val name: String,
        var value: String,
        val domain: String,
        val path: String,
    )

    private val store: MutableList<StoredCookie> = mutableListOf()

    init {
        when (cookies) {
            null -> Unit
            is Cookies -> store.addAll(cookies.store.map { it.copy() })
            is Map<*, *> -> {
                for ((k, v) in cookies) {
                    if (k != null && v != null) {
                        set(k.toString(), v.toString())
                    }
                }
            }
        }
    }

    fun set(
        name: String,
        value: String,
        domain: String = "",
        path: String = "/",
    ) {
        val existing = store.firstOrNull { it.name == name && it.domain == domain && it.path == path }
        if (existing != null) {
            existing.value = value
        } else {
            store.add(StoredCookie(name = name, value = value, domain = domain, path = path))
        }
    }

    fun get(
        name: String,
        default: String? = null,
        domain: String? = null,
        path: String? = null,
    ): String? {
        val matches =
            store.filter { cookie ->
                cookie.name == name &&
                    (domain == null || cookie.domain == domain) &&
                    (path == null || cookie.path == path)
            }
        if (matches.size > 1) {
            throw CookieConflict("Multiple cookies exist with name=$name")
        }
        return matches.firstOrNull()?.value ?: default
    }

    fun delete(
        name: String,
        domain: String? = null,
        path: String? = null,
    ) {
        store.removeAll { cookie ->
            cookie.name == name &&
                (domain == null || cookie.domain == domain) &&
                (path == null || cookie.path == path)
        }
    }

    fun extractCookies(response: Response) {
        val requestHost =
            response.backingRequest
                ?.url
                ?.host
                .orEmpty()
        for (rawHeader in response.headers.getList("set-cookie")) {
            val segments = rawHeader.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            if (segments.isEmpty()) continue
            val first = segments[0]
            val eqIdx = first.indexOf('=')
            if (eqIdx <= 0) continue
            val name = first.substring(0, eqIdx).trim()
            val value = first.substring(eqIdx + 1).trim()
            var domain = requestHost
            var path = "/"
            for (attr in segments.drop(1)) {
                val aEq = attr.indexOf('=')
                if (aEq > 0) {
                    val attrName = attr.substring(0, aEq).trim().lowercase()
                    val attrVal = attr.substring(aEq + 1).trim()
                    when (attrName) {
                        "domain" -> domain = attrVal.trimStart('.').lowercase()
                        "path" -> path = attrVal
                    }
                }
            }
            set(name, value, domain = domain, path = path)
        }
    }

    fun setCookieHeader(request: Request) {
        if ("cookie" in request.headers) return
        val reqHost = request.url.host.lowercase()
        val reqPath = request.url.path
        val matching =
            store.filter { cookie ->
                val domainOk =
                    cookie.domain.isEmpty() ||
                        reqHost == cookie.domain ||
                        reqHost.endsWith(".${cookie.domain}")
                val pathOk = reqPath.startsWith(cookie.path)
                domainOk && pathOk
            }
        if (matching.isNotEmpty()) {
            request.headers["Cookie"] = matching.joinToString("; ") { "${it.name}=${it.value}" }
        }
    }

    fun update(other: Any?) {
        val parsed = Cookies(other)
        for (c in parsed.store) {
            set(c.name, c.value, domain = c.domain, path = c.path)
        }
    }

    val size: Int
        get() = store.size

    val keys: Set<String>
        get() = store.mapTo(LinkedHashSet()) { it.name }

    val values: List<String>
        get() = store.map { it.value }

    fun toMap(): Map<String, String> = store.associateTo(LinkedHashMap()) { it.name to it.value }

    fun items(): List<Pair<String, String>> = store.map { it.name to it.value }

    fun isEmpty(): Boolean = store.isEmpty()

    fun isNotEmpty(): Boolean = store.isNotEmpty()

    operator fun contains(key: String): Boolean = containsKey(key)

    fun containsKey(key: String): Boolean = store.any { it.name == key }

    fun containsValue(value: String): Boolean = store.any { it.value == value }

    operator fun get(key: String): String? = get(name = key, default = null)

    operator fun set(
        key: String,
        value: String,
    ) {
        set(name = key, value = value)
    }

    fun put(
        key: String,
        value: String,
    ): String? {
        val prev = store.firstOrNull { it.name == key }?.value
        set(key, value)
        return prev
    }

    fun remove(key: String): String? {
        val prev = store.firstOrNull { it.name == key }?.value
        delete(key)
        return prev
    }

    fun putAll(from: Map<out String, String>) {
        for ((k, v) in from) {
            set(k, v)
        }
    }

    fun clear() {
        store.clear()
    }
}

/**
 * An HTTP request.
 */
class Request(
    method: String,
    url: Any,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    stream: Any? = null,
    extensions: Map<String, Any?>? = null,
) {
    val method: String = method.uppercase()
    val url: URL =
        run {
            val base = if (url is URL) url else URL(url)
            if (params != null) base.copyMergeParams(params) else base
        }
    var headers: Headers = Headers(headers)
    var extensions: Map<String, Any?> = extensions?.toMap().orEmpty()
    var stream: Any
    private var cachedContent: ByteArray? = null

    init {
        if (cookies != null) {
            Cookies(cookies).setCookieHeader(this)
        }
        if (stream == null) {
            val (contentHeaders, encodedStream) =
                encodeRequest(
                    content = content,
                    data = data,
                    files = files,
                    json = json,
                )
            prepareHeaders(contentHeaders)
            this.stream = encodedStream
            if (encodedStream is ByteStream) {
                read()
            }
        } else {
            this.stream = stream
        }
    }

    private fun prepareHeaders(defaultHeaders: Map<String, String>) {
        for ((key, value) in defaultHeaders) {
            if (key.lowercase() == "content-length" && "Transfer-Encoding" in headers) continue
            if (key.lowercase() == "transfer-encoding" && "Content-Length" in headers) continue
            headers.setDefault(key, value)
        }
        val autoHeaders = mutableListOf<Pair<ByteArray, ByteArray>>()
        val hasHost = "Host" in headers
        val hasContentLength = "Content-Length" in headers || "Transfer-Encoding" in headers
        if (!hasHost && url.host.isNotEmpty()) {
            autoHeaders.add("Host".encodeToByteArray() to hostHeader(url))
        }
        if (!hasContentLength && method in listOf("POST", "PUT", "PATCH", "QUERY")) {
            autoHeaders.add("Content-Length".encodeToByteArray() to "0".encodeToByteArray())
        }
        if (autoHeaders.isNotEmpty()) {
            val combined = autoHeaders + headers.raw.map { it[0] to it[1] }
            headers = Headers(combined)
        }
    }

    val content: ByteArray
        get() = cachedContent ?: throw RequestNotRead()

    fun read(): ByteArray {
        val existing = cachedContent
        if (existing != null) return existing
        val bytes =
            when (val s = stream) {
                is ByteStream -> s.asByteArray()
                is SyncByteStream -> pyBytesJoin(ByteArray(0), s.iter())
                is Iterable<*> -> pyBytesJoin(ByteArray(0), s.map { it as ByteArray })
                else -> throw RequestNotRead()
            }
        cachedContent = bytes
        if (stream !is ByteStream) {
            stream = ByteStream(bytes)
        }
        return bytes
    }

    suspend fun aread(): ByteArray {
        val existing = cachedContent
        if (existing != null) return existing
        val bytes =
            when (val s = stream) {
                is ByteStream -> s.asByteArray()
                is AsyncByteStream -> pyBytesJoin(ByteArray(0), s.aiter())
                is SyncByteStream -> pyBytesJoin(ByteArray(0), s.iter())
                is Iterable<*> -> pyBytesJoin(ByteArray(0), s.map { it as ByteArray })
                else -> throw RequestNotRead()
            }
        cachedContent = bytes
        if (stream !is ByteStream) {
            stream = ByteStream(bytes)
        }
        return bytes
    }

    override fun toString(): String = "<Request(${pyRepr(method)}, ${pyRepr(url.toString())})>"
}

/**
 * An HTTP response.
 */
class Response(
    val statusCode: Int,
    headers: Any? = null,
    content: Any? = null,
    text: String? = null,
    html: String? = null,
    json: Any? = null,
    stream: Any? = null,
    request: Request? = null,
    extensions: Map<String, Any?>? = null,
    history: List<Response>? = null,
    var defaultEncoding: String = "utf-8",
) {
    val headers: Headers = Headers(headers)
    internal var backingRequest: Request? = request
    var nextRequest: Request? = null
    val extensions: Map<String, Any?> = extensions?.toMap().orEmpty()
    var history: List<Response> = history?.toList().orEmpty()
    var isClosed: Boolean = false
        internal set
    var isStreamConsumed: Boolean = false
        internal set
    var stream: Any
    private var cachedContent: ByteArray? = null
    private var cachedText: String? = null
    private var cachedEncoding: String? = null
    private var cachedDecoder: ContentDecoder? = null
    private var cachedCookies: Cookies? = null
    var numBytesDownloaded: Int = 0
        private set

    /**
     * Customizable JSON decoder hook used by [json] (supports Teams SDK `wrapResponseJson`).
     */
    var jsonDecoder: (Map<String, Any?>) -> Any? = { _ -> PyJson.loads(this.content) }

    init {
        if (stream == null) {
            val (contentHeaders, encodedStream) =
                encodeResponse(
                    content = content,
                    text = text,
                    html = html,
                    json = json,
                )
            prepareHeaders(contentHeaders)
            this.stream = encodedStream
            if (encodedStream is ByteStream) {
                read()
            }
        } else {
            this.stream = stream
        }
    }

    private fun prepareHeaders(defaultHeaders: Map<String, String>) {
        for ((key, value) in defaultHeaders) {
            if (key.lowercase() == "transfer-encoding" && "content-length" in headers) continue
            headers.setDefault(key, value)
        }
    }

    var request: Request
        get() = backingRequest ?: throw PyRuntimeError("The request instance has not been set on this response.")
        set(value) {
            backingRequest = value
        }

    val httpVersion: String
        get() {
            val raw = extensions["http_version"] as? ByteArray ?: return "HTTP/1.1"
            return pyBytesDecode(raw, encoding = "ascii", errors = "ignore")
        }

    val reasonPhrase: String
        get() {
            val raw = extensions["reason_phrase"] as? ByteArray
            return if (raw != null) {
                pyBytesDecode(raw, encoding = "ascii", errors = "ignore")
            } else {
                Codes.getReasonPhrase(statusCode)
            }
        }

    val url: URL
        get() = request.url

    val content: ByteArray
        get() = cachedContent ?: throw ResponseNotRead()

    val text: String
        get() {
            val existing = cachedText
            if (existing != null) return existing
            val bytes = content
            val decoded =
                if (bytes.isEmpty()) {
                    ""
                } else {
                    val dec = TextDecoder(encoding = encoding)
                    dec.decode(bytes) + dec.flush()
                }
            cachedText = decoded
            return decoded
        }

    var encoding: String
        get() {
            val existing = cachedEncoding
            if (existing != null) return existing
            val resolved = charsetEncoding ?: defaultEncoding
            cachedEncoding = resolved
            return resolved
        }
        set(value) {
            if (cachedText != null) {
                throw IllegalArgumentException("Setting encoding after `text` has been accessed is not allowed.")
            }
            cachedEncoding = value
        }

    val charsetEncoding: String?
        get() {
            val contentType = headers["Content-Type"] ?: return null
            return parseContentTypeCharset(contentType)
        }

    private fun getContentDecoder(): ContentDecoder {
        val existing = cachedDecoder
        if (existing != null) return existing
        val values = headers.getList("content-encoding", splitCommas = true).map { it.trim().lowercase() }
        val nonIdentity = values.filter { it.isNotEmpty() && it != "identity" }
        val decoder: ContentDecoder =
            if (nonIdentity.isEmpty()) {
                IdentityDecoder()
            } else {
                val multi = MultiDecoder(nonIdentity)
                if (multi.children.size == 1) multi.children[0] else multi
            }
        cachedDecoder = decoder
        return decoder
    }

    val isInformational: Boolean
        get() = Codes.isInformational(statusCode)

    val isSuccess: Boolean
        get() = Codes.isSuccess(statusCode)

    val isRedirect: Boolean
        get() = Codes.isRedirect(statusCode)

    val isClientError: Boolean
        get() = Codes.isClientError(statusCode)

    val isServerError: Boolean
        get() = Codes.isServerError(statusCode)

    val isError: Boolean
        get() = Codes.isError(statusCode)

    val hasRedirectLocation: Boolean
        get() =
            statusCode in
                listOf(
                    Codes.MOVED_PERMANENTLY.value,
                    Codes.FOUND.value,
                    Codes.SEE_OTHER.value,
                    Codes.TEMPORARY_REDIRECT.value,
                    Codes.PERMANENT_REDIRECT.value,
                ) && "Location" in headers

    fun raiseForStatus(): Response {
        val req =
            backingRequest
                ?: throw PyRuntimeError(
                    "Cannot call `raise_for_status` as the request instance has not been set on this response.",
                )
        if (isSuccess) return this
        val errorType =
            when (statusCode / 100) {
                1 -> "Informational response"
                3 -> "Redirect response"
                4 -> "Client error"
                5 -> "Server error"
                else -> "Invalid status code"
            }
        val message =
            if (hasRedirectLocation) {
                "$errorType '$statusCode $reasonPhrase' for url '${req.url}'\n" +
                    "Redirect location: '${headers["location"]}'\n" +
                    "For more information check: https://developer.mozilla.org/en-US/docs/Web/HTTP/Status/$statusCode"
            } else {
                "$errorType '$statusCode $reasonPhrase' for url '${req.url}'\n" +
                    "For more information check: https://developer.mozilla.org/en-US/docs/Web/HTTP/Status/$statusCode"
            }
        throw HTTPStatusError(message, request = req, response = this)
    }

    fun json(kwargs: Map<String, Any?> = emptyMap()): Any? = jsonDecoder(kwargs)

    val cookies: Cookies
        get() {
            val existing = cachedCookies
            if (existing != null) return existing
            val jar = Cookies()
            jar.extractCookies(this)
            cachedCookies = jar
            return jar
        }

    val links: Map<String, Map<String, String>>
        get() {
            val header = headers["link"] ?: return emptyMap()
            return buildMap {
                for (link in parseHeaderLinks(header)) {
                    val key = link["rel"] ?: link["url"] ?: continue
                    put(key, link)
                }
            }
        }

    fun read(): ByteArray {
        val existing = cachedContent
        if (existing != null) return existing
        val bytes = pyBytesJoin(ByteArray(0), iterBytes().toList())
        cachedContent = bytes
        return bytes
    }

    fun iterBytes(chunkSize: Int? = null): List<ByteArray> {
        val existing = cachedContent
        if (existing != null) {
            val size = chunkSize ?: existing.size
            if (existing.isEmpty()) return emptyList()
            val step = maxOf(size, 1)
            return buildList {
                var i = 0
                while (i < existing.size) {
                    add(existing.copyOfRange(i, minOf(i + step, existing.size)))
                    i += step
                }
            }
        }
        val decoder = getContentDecoder()
        val chunker = ByteChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            buildList {
                for (rawBytes in iterRaw()) {
                    for (decoded in decoder.decode(rawBytes)) {
                        addAll(chunker.decode(decoded))
                    }
                }
                for (decoded in decoder.flush()) {
                    addAll(chunker.decode(decoded))
                }
                addAll(chunker.flush())
            }
        }
    }

    fun iterText(chunkSize: Int? = null): List<String> {
        val decoder = TextDecoder(encoding = encoding)
        val chunker = TextChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            buildList {
                for (chunk in iterBytes()) {
                    addAll(chunker.decode(decoder.decode(chunk)))
                }
                addAll(chunker.decode(decoder.flush()))
                addAll(chunker.flush())
            }
        }
    }

    fun iterLines(maxLineLength: Int? = DEFAULT_MAX_LINE_LENGTH): List<String> {
        val decoder = LineDecoder(maxLineLength)
        return withRequestContext(backingRequest) {
            buildList {
                for (chunk in iterText()) {
                    addAll(decoder.decode(chunk))
                }
                addAll(decoder.flush())
            }
        }
    }

    fun iterRaw(chunkSize: Int? = null): List<ByteArray> {
        if (isStreamConsumed) throw StreamConsumed()
        if (isClosed) throw StreamClosed()
        val syncStream =
            stream as? SyncByteStream
                ?: throw PyRuntimeError("Attempted to iterate synchronously over an async response stream.")
        isStreamConsumed = true
        val chunker = ByteChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            try {
                buildList {
                    for (rawChunk in syncStream.iter()) {
                        numBytesDownloaded += rawChunk.size
                        addAll(chunker.decode(rawChunk))
                    }
                    addAll(chunker.flush())
                }
            } finally {
                close()
            }
        }
    }

    fun close() {
        if (!isClosed) {
            isClosed = true
            val syncStream = stream as? SyncByteStream
            syncStream?.close()
        }
    }

    suspend fun aread(): ByteArray {
        val existing = cachedContent
        if (existing != null) return existing
        val bytes = pyBytesJoin(ByteArray(0), aiterBytes())
        cachedContent = bytes
        return bytes
    }

    suspend fun aiterBytes(chunkSize: Int? = null): List<ByteArray> {
        val existing = cachedContent
        if (existing != null) {
            return iterBytes(chunkSize)
        }
        val decoder = getContentDecoder()
        val chunker = ByteChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            buildList {
                for (rawBytes in aiterRaw()) {
                    for (decoded in decoder.decode(rawBytes)) {
                        addAll(chunker.decode(decoded))
                    }
                }
                for (decoded in decoder.flush()) {
                    addAll(chunker.decode(decoded))
                }
                addAll(chunker.flush())
            }
        }
    }

    suspend fun aiterText(chunkSize: Int? = null): List<String> {
        val decoder = TextDecoder(encoding = encoding)
        val chunker = TextChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            buildList {
                for (chunk in aiterBytes()) {
                    addAll(chunker.decode(decoder.decode(chunk)))
                }
                addAll(chunker.decode(decoder.flush()))
                addAll(chunker.flush())
            }
        }
    }

    suspend fun aiterLines(maxLineLength: Int? = DEFAULT_MAX_LINE_LENGTH): List<String> {
        val decoder = LineDecoder(maxLineLength)
        return withRequestContext(backingRequest) {
            buildList {
                for (chunk in aiterText()) {
                    addAll(decoder.decode(chunk))
                }
                addAll(decoder.flush())
            }
        }
    }

    suspend fun aiterRaw(chunkSize: Int? = null): List<ByteArray> {
        if (isStreamConsumed) throw StreamConsumed()
        if (isClosed) throw StreamClosed()
        isStreamConsumed = true
        val chunker = ByteChunker(chunkSize = chunkSize)
        return withRequestContext(backingRequest) {
            try {
                val rawChunks: List<ByteArray> =
                    when (val s = stream) {
                        is AsyncByteStream -> s.aiter()
                        is SyncByteStream -> s.iter()
                        else -> throw PyRuntimeError("Unsupported response stream type: ${s::class.simpleName}")
                    }
                buildList {
                    for (rawChunk in rawChunks) {
                        numBytesDownloaded += rawChunk.size
                        addAll(chunker.decode(rawChunk))
                    }
                    addAll(chunker.flush())
                }
            } finally {
                aclose()
            }
        }
    }

    suspend fun aclose() {
        if (!isClosed) {
            isClosed = true
            when (val s = stream) {
                is AsyncByteStream -> s.aclose()
                is SyncByteStream -> s.close()
                else -> Unit
            }
        }
    }

    override fun toString(): String = "<Response [$statusCode $reasonPhrase]>"
}
