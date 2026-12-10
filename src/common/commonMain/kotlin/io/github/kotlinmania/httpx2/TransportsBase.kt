// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_transports/base.py
package io.github.kotlinmania.httpx2

/**
 * Base interface for synchronous HTTP transports.
 */
interface BaseTransport {
    fun handleRequest(request: Request): Response

    fun close() {}
}

/**
 * Base interface for asynchronous HTTP transports.
 */
interface AsyncBaseTransport {
    suspend fun handleAsyncRequest(request: Request): Response

    suspend fun aclose() {}
}
