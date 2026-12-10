// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_exceptions.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyRuntimeError

/**
 * Base class for [RequestError] and [HTTPStatusError].
 */
open class HTTPError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    internal var backingRequest: Request? = null

    var request: Request
        get() = backingRequest ?: throw PyRuntimeError("The .request property has not been set.")
        set(value) {
            backingRequest = value
        }
}

/**
 * Base class for all exceptions that may occur when issuing a `.request()`.
 */
open class RequestError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : HTTPError(message, cause) {
    init {
        backingRequest = request
    }
}

/**
 * Base class for all exceptions that occur at the level of the Transport API.
 */
open class TransportError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : RequestError(message, request = request, cause = cause)

// Timeout exceptions...

open class TimeoutException(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TransportError(message, request = request, cause = cause)

class ConnectTimeout(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TimeoutException(message, request = request, cause = cause)

class ReadTimeout(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TimeoutException(message, request = request, cause = cause)

class WriteTimeout(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TimeoutException(message, request = request, cause = cause)

class PoolTimeout(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TimeoutException(message, request = request, cause = cause)

// Core networking exceptions...

open class NetworkError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TransportError(message, request = request, cause = cause)

class ReadError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : NetworkError(message, request = request, cause = cause)

class WriteError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : NetworkError(message, request = request, cause = cause)

class ConnectError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : NetworkError(message, request = request, cause = cause)

class CloseError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : NetworkError(message, request = request, cause = cause)

// Other transport exceptions...

class ProxyError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TransportError(message, request = request, cause = cause)

class UnsupportedProtocol(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TransportError(message, request = request, cause = cause)

open class ProtocolError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : TransportError(message, request = request, cause = cause)

class LocalProtocolError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : ProtocolError(message, request = request, cause = cause)

class RemoteProtocolError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : ProtocolError(message, request = request, cause = cause)

// Other request exceptions...

class DecodingError(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : RequestError(message, request = request, cause = cause)

class TooManyRedirects(
    message: String,
    request: Request? = null,
    cause: Throwable? = null,
) : RequestError(message, request = request, cause = cause)

// Client errors

class HTTPStatusError(
    message: String,
    request: Request,
    val response: Response,
) : HTTPError(message) {
    init {
        this.request = request
    }
}

class InvalidURL(
    message: String,
) : Exception(message)

class CookieConflict(
    message: String,
) : Exception(message)

// Stream exceptions...

open class StreamError(
    message: String,
) : PyRuntimeError(message)

class StreamConsumed :
    StreamError(
        "Attempted to read or stream some content, but the content has " +
            "already been streamed. For requests, this could be due to passing " +
            "a generator as request content, and then receiving a redirect " +
            "response or a secondary request as part of an authentication flow." +
            "For responses, this could be due to attempting to stream the response " +
            "content more than once.",
    )

class StreamClosed : StreamError("Attempted to read or stream content, but the stream has been closed.")

class ResponseNotRead : StreamError("Attempted to access streaming response content, without having called `read()`.")

class RequestNotRead : StreamError("Attempted to access streaming request content, without having called `read()`.")

inline fun <T> withRequestContext(
    request: Request?,
    block: () -> T,
): T =
    try {
        block()
    } catch (exc: RequestError) {
        if (request != null) {
            exc.request = request
        }
        throw exc
    }
