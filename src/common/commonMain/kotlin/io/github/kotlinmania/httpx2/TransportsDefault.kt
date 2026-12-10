// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_transports/default.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.httpcore2.kmasync.AsyncConnectionPool
import io.github.kotlinmania.httpcore2.kmasync.AsyncHTTPProxy
import io.github.kotlinmania.httpcore2.kmasync.AsyncRequestInterface
import io.github.kotlinmania.httpcore2.kmbackends.AsyncNetworkBackend
import io.github.kotlinmania.httpcore2.kmbackends.NetworkBackend
import io.github.kotlinmania.httpcore2.kmsync.ConnectionPool
import io.github.kotlinmania.httpcore2.kmsync.HTTPProxy
import io.github.kotlinmania.httpcore2.kmsync.RequestInterface
import io.github.kotlinmania.httpcore2.ConnectError as HttpcoreConnectError
import io.github.kotlinmania.httpcore2.ConnectTimeout as HttpcoreConnectTimeout
import io.github.kotlinmania.httpcore2.LocalProtocolError as HttpcoreLocalProtocolError
import io.github.kotlinmania.httpcore2.NetworkError as HttpcoreNetworkError
import io.github.kotlinmania.httpcore2.PoolTimeout as HttpcorePoolTimeout
import io.github.kotlinmania.httpcore2.ProtocolError as HttpcoreProtocolError
import io.github.kotlinmania.httpcore2.ProxyError as HttpcoreProxyError
import io.github.kotlinmania.httpcore2.ReadError as HttpcoreReadError
import io.github.kotlinmania.httpcore2.ReadTimeout as HttpcoreReadTimeout
import io.github.kotlinmania.httpcore2.RemoteProtocolError as HttpcoreRemoteProtocolError
import io.github.kotlinmania.httpcore2.Request as HttpcoreRequest
import io.github.kotlinmania.httpcore2.Response as HttpcoreResponse
import io.github.kotlinmania.httpcore2.TimeoutException as HttpcoreTimeoutException
import io.github.kotlinmania.httpcore2.URL as HttpcoreURL
import io.github.kotlinmania.httpcore2.UnsupportedProtocol as HttpcoreUnsupportedProtocol
import io.github.kotlinmania.httpcore2.WriteError as HttpcoreWriteError
import io.github.kotlinmania.httpcore2.WriteTimeout as HttpcoreWriteTimeout

internal inline fun <T> mapHttpcoreExceptions(block: () -> T): T =
    try {
        block()
    } catch (exc: HttpcoreConnectTimeout) {
        throw ConnectTimeout(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreReadTimeout) {
        throw ReadTimeout(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreWriteTimeout) {
        throw WriteTimeout(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcorePoolTimeout) {
        throw PoolTimeout(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreTimeoutException) {
        throw TimeoutException(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreConnectError) {
        throw ConnectError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreReadError) {
        throw ReadError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreWriteError) {
        throw WriteError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreNetworkError) {
        throw NetworkError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreProxyError) {
        throw ProxyError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreUnsupportedProtocol) {
        throw UnsupportedProtocol(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreLocalProtocolError) {
        throw LocalProtocolError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreRemoteProtocolError) {
        throw RemoteProtocolError(exc.message.orEmpty(), cause = exc)
    } catch (exc: HttpcoreProtocolError) {
        throw ProtocolError(exc.message.orEmpty(), cause = exc)
    }

class ResponseStream(
    private val httpcoreResponse: HttpcoreResponse,
) : SyncByteStream {
    override fun iter(): List<ByteArray> =
        mapHttpcoreExceptions {
            val chunks = mutableListOf<ByteArray>()
            for (part in httpcoreResponse.iterStream()) {
                chunks.add(part)
            }
            chunks
        }

    override fun close() {
        mapHttpcoreExceptions {
            httpcoreResponse.close()
        }
    }
}

class AsyncResponseStream(
    private val httpcoreResponse: HttpcoreResponse,
) : AsyncByteStream {
    override suspend fun aiter(): List<ByteArray> =
        mapHttpcoreExceptions {
            httpcoreResponse.aiterStream().toList()
        }

    override suspend fun aclose() {
        mapHttpcoreExceptions {
            httpcoreResponse.aclose()
        }
    }
}

/**
 * Default synchronous HTTP transport backed by `kmpy-httpcore2` [ConnectionPool] / [HTTPProxy].
 */
class HTTPTransport(
    verify: Any = true,
    cert: Any? = null,
    trustEnv: Boolean = true,
    http1: Boolean = true,
    http2: Boolean = false,
    limits: Limits = DEFAULT_LIMITS,
    proxy: Any? = null,
    uds: String? = null,
    localAddress: String? = null,
    retries: Int = 0,
    socketOptions: List<Any>? = null,
    networkBackend: NetworkBackend? = null,
) : BaseTransport {
    private val pool: RequestInterface

    init {
        val parsedProxy: Proxy? =
            when (proxy) {
                null -> null
                is Proxy -> proxy
                is String, is URL -> Proxy(url = proxy)
                else -> throw IllegalArgumentException("Unsupported proxy type: ${proxy::class.simpleName}")
            }
        val sslContext = createSslContext(verify = verify, cert = cert, trustEnv = trustEnv)
        pool =
            if (parsedProxy == null) {
                ConnectionPool(
                    sslContext = sslContext,
                    maxConnections = limits.maxConnections,
                    maxKeepaliveConnections = limits.maxKeepaliveConnections,
                    keepaliveExpiry = limits.keepaliveExpiry,
                    http1 = http1,
                    http2 = http2,
                    uds = uds,
                    localAddress = localAddress,
                    retries = retries,
                    socketOptions = socketOptions,
                    networkBackend = networkBackend,
                )
            } else if (parsedProxy.url.scheme in listOf("http", "https")) {
                HTTPProxy(
                    proxyUrl =
                        HttpcoreURL(
                            scheme = parsedProxy.url.rawScheme,
                            host = parsedProxy.url.rawHost,
                            port = parsedProxy.url.port,
                            target = parsedProxy.url.rawPath,
                        ),
                    proxyAuth = parsedProxy.rawAuth,
                    proxyHeaders = parsedProxy.headers.raw,
                    sslContext = sslContext,
                    proxySslContext = parsedProxy.sslContext,
                    maxConnections = limits.maxConnections,
                    maxKeepaliveConnections = limits.maxKeepaliveConnections,
                    keepaliveExpiry = limits.keepaliveExpiry,
                    http1 = http1,
                    http2 = http2,
                    uds = uds,
                    localAddress = localAddress,
                    retries = retries,
                    socketOptions = socketOptions,
                    networkBackend = networkBackend,
                )
            } else {
                throw IllegalArgumentException(
                    "Proxy protocol must be either 'http' or 'https', got '${parsedProxy.url.scheme}'.",
                )
            }
    }

    override fun handleRequest(request: Request): Response {
        val bodyBytes = request.read()
        val req =
            HttpcoreRequest(
                method = request.method,
                url =
                    HttpcoreURL(
                        scheme = request.url.rawScheme,
                        host = request.url.rawHost,
                        port = request.url.port,
                        target = request.url.rawPath,
                    ),
                headers = request.headers.raw,
                content = bodyBytes,
                extensions = request.extensions.toMutableMap(),
            )
        val resp =
            mapHttpcoreExceptions {
                pool.handleRequest(req)
            }
        return Response(
            statusCode = resp.status,
            headers = resp.headers,
            stream = ResponseStream(resp),
            extensions = resp.extensions,
        )
    }

    override fun close() {
        mapHttpcoreExceptions {
            when (val p = pool) {
                is ConnectionPool -> p.close()
                else -> Unit
            }
        }
    }
}

/**
 * Default asynchronous HTTP transport backed by `kmpy-httpcore2` [AsyncConnectionPool] / [AsyncHTTPProxy].
 */
class AsyncHTTPTransport(
    verify: Any = true,
    cert: Any? = null,
    trustEnv: Boolean = true,
    http1: Boolean = true,
    http2: Boolean = false,
    limits: Limits = DEFAULT_LIMITS,
    proxy: Any? = null,
    uds: String? = null,
    localAddress: String? = null,
    retries: Int = 0,
    socketOptions: List<Any>? = null,
    networkBackend: AsyncNetworkBackend? = null,
) : AsyncBaseTransport {
    private val pool: AsyncRequestInterface

    init {
        val parsedProxy: Proxy? =
            when (proxy) {
                null -> null
                is Proxy -> proxy
                is String, is URL -> Proxy(url = proxy)
                else -> throw IllegalArgumentException("Unsupported proxy type: ${proxy::class.simpleName}")
            }
        val sslContext = createSslContext(verify = verify, cert = cert, trustEnv = trustEnv)
        pool =
            if (parsedProxy == null) {
                AsyncConnectionPool(
                    sslContext = sslContext,
                    maxConnections = limits.maxConnections,
                    maxKeepaliveConnections = limits.maxKeepaliveConnections,
                    keepaliveExpiry = limits.keepaliveExpiry,
                    http1 = http1,
                    http2 = http2,
                    uds = uds,
                    localAddress = localAddress,
                    retries = retries,
                    socketOptions = socketOptions,
                    networkBackend = networkBackend,
                )
            } else if (parsedProxy.url.scheme in listOf("http", "https")) {
                AsyncHTTPProxy(
                    proxyUrl =
                        HttpcoreURL(
                            scheme = parsedProxy.url.rawScheme,
                            host = parsedProxy.url.rawHost,
                            port = parsedProxy.url.port,
                            target = parsedProxy.url.rawPath,
                        ),
                    proxyAuth = parsedProxy.rawAuth,
                    proxyHeaders = parsedProxy.headers.raw,
                    sslContext = sslContext,
                    proxySslContext = parsedProxy.sslContext,
                    maxConnections = limits.maxConnections,
                    maxKeepaliveConnections = limits.maxKeepaliveConnections,
                    keepaliveExpiry = limits.keepaliveExpiry,
                    http1 = http1,
                    http2 = http2,
                    uds = uds,
                    localAddress = localAddress,
                    retries = retries,
                    socketOptions = socketOptions,
                    networkBackend = networkBackend,
                )
            } else {
                throw IllegalArgumentException(
                    "Proxy protocol must be either 'http' or 'https', got '${parsedProxy.url.scheme}'.",
                )
            }
    }

    override suspend fun handleAsyncRequest(request: Request): Response {
        val bodyBytes = request.aread()
        val req =
            HttpcoreRequest(
                method = request.method,
                url =
                    HttpcoreURL(
                        scheme = request.url.rawScheme,
                        host = request.url.rawHost,
                        port = request.url.port,
                        target = request.url.rawPath,
                    ),
                headers = request.headers.raw,
                content = bodyBytes,
                extensions = request.extensions.toMutableMap(),
            )
        val resp =
            mapHttpcoreExceptions {
                pool.handleAsyncRequest(req)
            }
        return Response(
            statusCode = resp.status,
            headers = resp.headers,
            stream = AsyncResponseStream(resp),
            extensions = resp.extensions,
        )
    }

    override suspend fun aclose() {
        mapHttpcoreExceptions {
            when (val p = pool) {
                is AsyncConnectionPool -> p.aclose()
                else -> Unit
            }
        }
    }
}
