// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_transports/mock.py
package io.github.kotlinmania.httpx2

/**
 * In-memory transport for testing sync and async HTTP clients without network I/O.
 */
class MockTransport private constructor(
    private val syncHandler: ((Request) -> Response)?,
    private val asyncHandler: (suspend (Request) -> Response)?,
) : BaseTransport,
    AsyncBaseTransport {
    constructor(handler: (Request) -> Response) : this(syncHandler = handler, asyncHandler = null)

    override fun handleRequest(request: Request): Response {
        request.read()
        val handler =
            syncHandler
                ?: throw IllegalStateException("Cannot use an async handler in a sync Client")
        return handler(request)
    }

    override suspend fun handleAsyncRequest(request: Request): Response {
        request.aread()
        return when {
            asyncHandler != null -> asyncHandler.invoke(request)
            syncHandler != null -> syncHandler.invoke(request)
            else -> throw IllegalStateException("No handler configured on MockTransport")
        }
    }

    companion object {
        fun async(handler: suspend (Request) -> Response): MockTransport =
            MockTransport(syncHandler = null, asyncHandler = handler)
    }
}
