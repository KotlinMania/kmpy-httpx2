// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_client.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyRuntimeError

class UseClientDefault

val USE_CLIENT_DEFAULT: UseClientDefault = UseClientDefault()

val USER_AGENT: String = "python-httpx2/$HTTPX_VERSION"

enum class ClientState {
    UNOPENED,
    OPENED,
    CLOSED,
}

fun interface SyncEventHook {
    operator fun invoke(event: Any)
}

fun interface AsyncEventHook {
    suspend operator fun invoke(event: Any)
}

/**
 * Shared configuration and request/redirect construction logic for [Client] and [AsyncClient].
 */
abstract class BaseClient(
    auth: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    var followRedirects: Boolean = false,
    var maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
    baseUrl: Any = "",
    var trustEnv: Boolean = true,
    var defaultEncoding: String = "utf-8",
) {
    protected var state: ClientState = ClientState.UNOPENED
    var baseUrl: URL = enforceTrailingSlash(if (baseUrl is URL) baseUrl else URL(baseUrl))
        set(value) {
            field = enforceTrailingSlash(value)
        }
    var auth: Auth? = buildAuth(auth)
    var headers: Headers =
        Headers(
            mapOf(
                "Accept" to "*/*",
                "Accept-Encoding" to "identity",
                "Connection" to "keep-alive",
                "User-Agent" to USER_AGENT,
            ),
        ).also {
            if (headers != null) {
                it.update(headers)
            }
        }
    var params: QueryParams = QueryParams(params)
    var cookies: Cookies = Cookies(cookies)
    var timeout: Timeout = Timeout.from(timeout)

    val isClosed: Boolean
        get() = state == ClientState.CLOSED

    protected fun enforceTrailingSlash(url: URL): URL {
        if (url.toString().isEmpty()) return url
        return if (url.path.endsWith("/")) url else url.copyWith(path = "${url.path}/")
    }

    protected fun mergeUrl(url: Any): URL {
        val mergeUrl = if (url is URL) url else URL(url)
        return if (baseUrl.toString().isNotEmpty()) baseUrl.join(mergeUrl) else mergeUrl
    }

    protected fun mergeCookies(cookies: Any?): Cookies {
        if (cookies == null && this.cookies.isEmpty()) return Cookies()
        val merged = Cookies(this.cookies)
        if (cookies != null) {
            merged.update(cookies)
        }
        return merged
    }

    protected fun mergeHeaders(headers: Any?): Headers {
        val merged = this.headers.copy()
        if (headers != null) {
            merged.update(headers)
        }
        return merged
    }

    protected fun mergeQueryParams(params: Any?): QueryParams? {
        if (this.params.isEmpty() && params == null) return null
        return this.params.merge(params)
    }

    protected fun buildAuth(auth: Any?): Auth? =
        when (auth) {
            null -> null
            is Auth -> auth
            is Pair<*, *> -> BasicAuth(auth.first.toString(), auth.second.toString())
            else -> null
        }

    protected fun resolveAuth(auth: Any?): Auth? =
        when (auth) {
            is UseClientDefault -> this.auth
            else -> buildAuth(auth)
        }

    protected fun resolveTimeout(timeout: Any?): Timeout =
        when (timeout) {
            is UseClientDefault -> this.timeout
            else -> Timeout.from(timeout)
        }

    protected fun resolveFollowRedirects(followRedirects: Any?): Boolean =
        when (followRedirects) {
            is UseClientDefault -> this.followRedirects
            is Boolean -> followRedirects
            else -> this.followRedirects
        }

    fun buildRequest(
        method: String,
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Request {
        val mergedUrl = mergeUrl(url)
        val mergedHeaders = mergeHeaders(headers)
        val mergedCookies = mergeCookies(cookies)
        val mergedParams = mergeQueryParams(params)
        val resolvedTimeout = resolveTimeout(timeout)
        val mergedExtensions =
            buildMap<String, Any?> {
                if (extensions != null) putAll(extensions)
                if ("timeout" !in this) {
                    put("timeout", resolvedTimeout.asDict())
                }
            }
        return Request(
            method = method,
            url = mergedUrl,
            params = mergedParams,
            headers = mergedHeaders,
            cookies = mergedCookies,
            content = content,
            data = data,
            files = files,
            json = json,
            extensions = mergedExtensions,
        )
    }

    protected fun buildRedirectRequest(
        request: Request,
        response: Response,
    ): Request {
        val location = response.headers["Location"] ?: throw RemoteProtocolError("Redirect response missing Location header")
        val targetUrl = request.url.join(location)
        val method =
            when {
                response.statusCode == Codes.SEE_OTHER.value && request.method != "HEAD" -> "GET"
                response.statusCode in listOf(Codes.MOVED_PERMANENTLY.value, Codes.FOUND.value) && request.method == "POST" -> "GET"
                else -> request.method
            }
        val redirectHeaders = request.headers.copy()
        redirectHeaders["Host"] = hostHeader(targetUrl).decodeToString()
        val sameOrigin =
            request.url.scheme == targetUrl.scheme &&
                request.url.host == targetUrl.host &&
                request.url.port == targetUrl.port
        if (!sameOrigin) {
            redirectHeaders.remove("Authorization")
        }
        val bodyChanged = method != request.method && method == "GET"
        if (bodyChanged) {
            redirectHeaders.remove("Content-Length")
            redirectHeaders.remove("Transfer-Encoding")
            redirectHeaders.remove("Content-Type")
        }
        redirectHeaders.remove("Cookie")
        val nextReq =
            Request(
                method = method,
                url = targetUrl,
                headers = redirectHeaders,
                cookies = cookies,
                stream = if (bodyChanged) ByteStream(ByteArray(0)) else request.stream,
                extensions = request.extensions,
            )
        return nextReq
    }
}

/**
 * Synchronous HTTP client with connection pooling, redirects, cookies, and event hooks.
 */
class Client(
    auth: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    verify: Any = true,
    cert: Any? = null,
    http1: Boolean = true,
    http2: Boolean = false,
    proxy: Any? = null,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    followRedirects: Boolean = false,
    limits: Limits = DEFAULT_LIMITS,
    maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
    eventHooks: Map<String, List<SyncEventHook>>? = null,
    baseUrl: Any = "",
    transport: BaseTransport? = null,
    trustEnv: Boolean = true,
    defaultEncoding: String = "utf-8",
) : BaseClient(
        auth = auth,
        params = params,
        headers = headers,
        cookies = cookies,
        timeout = timeout,
        followRedirects = followRedirects,
        maxRedirects = maxRedirects,
        baseUrl = baseUrl,
        trustEnv = trustEnv,
        defaultEncoding = defaultEncoding,
    ) {
    private val transport: BaseTransport =
        transport ?: HTTPTransport(
            verify = verify,
            cert = cert,
            trustEnv = trustEnv,
            http1 = http1,
            http2 = http2,
            limits = limits,
            proxy = proxy,
        )

    var eventHooks: Map<String, List<SyncEventHook>> =
        mapOf(
            "request" to eventHooks?.get("request")?.toList().orEmpty(),
            "response" to eventHooks?.get("response")?.toList().orEmpty(),
        )

    fun request(
        method: String,
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response {
        val req =
            buildRequest(
                method = method,
                url = url,
                content = content,
                data = data,
                files = files,
                json = json,
                params = params,
                headers = headers,
                cookies = cookies,
                timeout = timeout,
                extensions = extensions,
            )
        return send(req, auth = auth, followRedirects = followRedirects)
    }

    fun get(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "GET",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun options(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "OPTIONS",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun head(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "HEAD",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun post(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "POST",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun put(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "PUT",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun patch(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "PATCH",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun delete(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "DELETE",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    fun send(
        request: Request,
        stream: Boolean = false,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
    ): Response {
        if (state == ClientState.CLOSED) {
            throw PyRuntimeError("Cannot send a request, as the client has been closed.")
        }
        state = ClientState.OPENED
        val follow = resolveFollowRedirects(followRedirects)
        val resolvedAuth = resolveAuth(auth)
        var currentReq = resolvedAuth?.apply(request) ?: request
        val history = mutableListOf<Response>()

        while (true) {
            if (history.size > maxRedirects) {
                throw TooManyRedirects("Exceeded maximum allowed redirects.", request = currentReq)
            }
            val response = sendSingleRequest(currentReq)
            response.history = history.toList()
            if (!response.hasRedirectLocation) {
                if (!stream) {
                    try {
                        response.read()
                    } catch (exc: Throwable) {
                        response.close()
                        throw exc
                    }
                }
                return response
            }
            val nextReq = buildRedirectRequest(currentReq, response)
            response.nextRequest = nextReq
            if (!follow) {
                if (!stream) {
                    try {
                        response.read()
                    } catch (exc: Throwable) {
                        response.close()
                        throw exc
                    }
                }
                return response
            }
            response.read()
            history.add(response)
            currentReq = resolvedAuth?.apply(nextReq) ?: nextReq
        }
    }

    private fun sendSingleRequest(request: Request): Response {
        for (hook in eventHooks["request"].orEmpty()) {
            hook(request)
        }
        val response =
            withRequestContext(request) {
                transport.handleRequest(request)
            }
        response.request = request
        response.defaultEncoding = defaultEncoding
        cookies.extractCookies(response)
        for (hook in eventHooks["response"].orEmpty()) {
            hook(response)
        }
        return response
    }

    fun close() {
        if (state != ClientState.CLOSED) {
            state = ClientState.CLOSED
            transport.close()
        }
    }
}

/**
 * Asynchronous HTTP client with connection pooling, redirects, cookies, and suspend event hooks.
 */
class AsyncClient(
    auth: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    verify: Any = true,
    cert: Any? = null,
    http1: Boolean = true,
    http2: Boolean = false,
    proxy: Any? = null,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    followRedirects: Boolean = false,
    limits: Limits = DEFAULT_LIMITS,
    maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
    eventHooks: Map<String, List<AsyncEventHook>>? = null,
    baseUrl: Any = "",
    transport: AsyncBaseTransport? = null,
    trustEnv: Boolean = true,
    defaultEncoding: String = "utf-8",
) : BaseClient(
        auth = auth,
        params = params,
        headers = headers,
        cookies = cookies,
        timeout = timeout,
        followRedirects = followRedirects,
        maxRedirects = maxRedirects,
        baseUrl = baseUrl,
        trustEnv = trustEnv,
        defaultEncoding = defaultEncoding,
    ) {
    private val transport: AsyncBaseTransport =
        transport ?: AsyncHTTPTransport(
            verify = verify,
            cert = cert,
            trustEnv = trustEnv,
            http1 = http1,
            http2 = http2,
            limits = limits,
            proxy = proxy,
        )

    var eventHooks: Map<String, List<AsyncEventHook>> =
        mapOf(
            "request" to eventHooks?.get("request")?.toList().orEmpty(),
            "response" to eventHooks?.get("response")?.toList().orEmpty(),
        )

    suspend fun request(
        method: String,
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
        kwargs: Map<String, Any?> = emptyMap(),
    ): Response {
        val effectiveTimeout =
            if (timeout is UseClientDefault && kwargs.containsKey("timeout")) {
                kwargs["timeout"]
            } else {
                timeout
            }
        val effectiveFollowRedirects =
            if (followRedirects is UseClientDefault && kwargs.containsKey("follow_redirects")) {
                kwargs["follow_redirects"]
            } else {
                followRedirects
            }
        val req =
            buildRequest(
                method = method,
                url = url,
                content = content,
                data = data,
                files = files,
                json = json,
                params = params,
                headers = headers,
                cookies = cookies,
                timeout = effectiveTimeout,
                extensions = extensions,
            )
        return send(req, auth = auth, followRedirects = effectiveFollowRedirects)
    }

    suspend fun get(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "GET",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun options(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "OPTIONS",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun head(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "HEAD",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun post(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "POST",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun put(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "PUT",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun patch(
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "PATCH",
            url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun delete(
        url: Any,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
    ): Response =
        request(
            "DELETE",
            url,
            params = params,
            headers = headers,
            cookies = cookies,
            auth = auth,
            followRedirects = followRedirects,
            timeout = timeout,
            extensions = extensions,
        )

    suspend fun <T> stream(
        method: String,
        url: Any,
        content: Any? = null,
        data: Any? = null,
        files: Any? = null,
        json: Any? = null,
        params: Any? = null,
        headers: Any? = null,
        cookies: Any? = null,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
        timeout: Any? = USE_CLIENT_DEFAULT,
        extensions: Map<String, Any?>? = null,
        block: suspend (Response) -> T,
    ): T {
        val req =
            buildRequest(
                method = method,
                url = url,
                content = content,
                data = data,
                files = files,
                json = json,
                params = params,
                headers = headers,
                cookies = cookies,
                timeout = timeout,
                extensions = extensions,
            )
        val response = send(req, stream = true, auth = auth, followRedirects = followRedirects)
        try {
            return block(response)
        } finally {
            response.aclose()
        }
    }

    suspend fun send(
        request: Request,
        stream: Boolean = false,
        auth: Any? = USE_CLIENT_DEFAULT,
        followRedirects: Any? = USE_CLIENT_DEFAULT,
    ): Response {
        if (state == ClientState.CLOSED) {
            throw PyRuntimeError("Cannot send a request, as the client has been closed.")
        }
        state = ClientState.OPENED
        val follow = resolveFollowRedirects(followRedirects)
        val resolvedAuth = resolveAuth(auth)
        var currentReq = resolvedAuth?.apply(request) ?: request
        val history = mutableListOf<Response>()

        while (true) {
            if (history.size > maxRedirects) {
                throw TooManyRedirects("Exceeded maximum allowed redirects.", request = currentReq)
            }
            val response = sendSingleRequest(currentReq)
            response.history = history.toList()
            if (!response.hasRedirectLocation) {
                if (!stream) {
                    try {
                        response.aread()
                    } catch (exc: Throwable) {
                        response.aclose()
                        throw exc
                    }
                }
                return response
            }
            val nextReq = buildRedirectRequest(currentReq, response)
            response.nextRequest = nextReq
            if (!follow) {
                if (!stream) {
                    try {
                        response.aread()
                    } catch (exc: Throwable) {
                        response.aclose()
                        throw exc
                    }
                }
                return response
            }
            response.aread()
            history.add(response)
            currentReq = resolvedAuth?.apply(nextReq) ?: nextReq
        }
    }

    private suspend fun sendSingleRequest(request: Request): Response {
        for (hook in eventHooks["request"].orEmpty()) {
            hook(request)
        }
        val response =
            withRequestContext(request) {
                transport.handleAsyncRequest(request)
            }
        response.request = request
        response.defaultEncoding = defaultEncoding
        cookies.extractCookies(response)
        for (hook in eventHooks["response"].orEmpty()) {
            hook(response)
        }
        return response
    }

    suspend fun aclose() {
        if (state != ClientState.CLOSED) {
            state = ClientState.CLOSED
            transport.aclose()
        }
    }
}
