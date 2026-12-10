// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_auth.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyBase64
import io.github.kotlinmania.kmpy.lang.pyBytesDecode

/**
 * Base class for HTTP authentication schemes.
 */
open class Auth {
    open val requiresRequestBody: Boolean = false
    open val requiresResponseBody: Boolean = false

    open fun apply(request: Request): Request = request
}

/**
 * HTTP Basic authentication (`Authorization: Basic <base64>`).
 */
class BasicAuth(
    username: Any,
    password: Any,
) : Auth() {
    private val authHeader: String = buildAuthHeader(username, password)

    override fun apply(request: Request): Request {
        request.headers["Authorization"] = authHeader
        return request
    }

    private fun buildAuthHeader(
        username: Any,
        password: Any,
    ): String {
        val userBytes = if (username is ByteArray) username else username.toString().encodeToByteArray()
        val passBytes = if (password is ByteArray) password else password.toString().encodeToByteArray()
        val combined = userBytes + ":".encodeToByteArray() + passBytes
        val token = pyBytesDecode(PyBase64.b64encode(combined), encoding = "ascii")
        return "Basic $token"
    }
}

/**
 * Function-based authentication scheme.
 */
class FunctionAuth(
    private val func: (Request) -> Request,
) : Auth() {
    override fun apply(request: Request): Request = func(request)
}
