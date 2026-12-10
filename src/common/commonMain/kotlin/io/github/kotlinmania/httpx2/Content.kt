// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_content.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.PyJson
import io.github.kotlinmania.kmpy.lang.PyRuntimeError
import io.github.kotlinmania.kmpy.lang.PyUrl
import io.github.kotlinmania.kmpy.lang.pyBytesJoin
import kotlin.random.Random

/**
 * Synchronous byte stream interface for request and response bodies.
 */
interface SyncByteStream {
    fun iter(): List<ByteArray>

    fun close() {}
}

/**
 * Asynchronous byte stream interface for request and response bodies.
 */
interface AsyncByteStream {
    suspend fun aiter(): List<ByteArray>

    suspend fun aclose() {}
}

/**
 * In-memory byte stream usable in both sync and async modes.
 */
class ByteStream(
    private val streamBytes: ByteArray,
) : SyncByteStream,
    AsyncByteStream {
    override fun iter(): List<ByteArray> =
        if (streamBytes.isEmpty()) emptyList() else listOf(streamBytes)

    override suspend fun aiter(): List<ByteArray> =
        if (streamBytes.isEmpty()) emptyList() else listOf(streamBytes)

    fun asByteArray(): ByteArray = streamBytes
}

/**
 * Placeholder stream attached to deserialized/unattached requests or responses.
 */
class UnattachedStream :
    SyncByteStream,
    AsyncByteStream {
    override fun iter(): List<ByteArray> = throw PyRuntimeError("Cannot iterate over an unattached stream.")

    override suspend fun aiter(): List<ByteArray> = throw PyRuntimeError("Cannot iterate over an unattached stream.")
}

/**
 * Wraps an arbitrary synchronous iterable of [ByteArray] chunks.
 */
class IteratorByteStream(
    private val source: List<ByteArray>,
) : SyncByteStream {
    private var consumed: Boolean = false

    override fun iter(): List<ByteArray> {
        if (consumed) {
            throw StreamConsumed()
        }
        consumed = true
        return source
    }
}

/**
 * Wraps an arbitrary asynchronous chunk producer.
 */
class AsyncIteratorByteStream(
    private val producer: suspend () -> List<ByteArray>,
) : AsyncByteStream {
    private var consumed: Boolean = false

    override suspend fun aiter(): List<ByteArray> {
        if (consumed) {
            throw StreamConsumed()
        }
        consumed = true
        return producer()
    }
}

private fun generateMultipartBoundary(): String {
    val hex = "0123456789abcdef"
    return buildString(32) {
        repeat(32) {
            append(hex[Random.nextInt(16)])
        }
    }
}

private fun encodeMultipartData(
    data: Map<*, *>?,
    files: Any?,
    boundary: String = generateMultipartBoundary(),
): Pair<Map<String, String>, ByteStream> {
    val parts = mutableListOf<ByteArray>()
    val crlf = "\r\n".encodeToByteArray()
    val dashBoundary = "--$boundary\r\n".encodeToByteArray()

    if (data != null) {
        for ((k, v) in data) {
            val name = k.toString()
            val values = if (v is Iterable<*>) v.toList() else listOf(v)
            for (item in values) {
                parts.add(dashBoundary)
                parts.add("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".encodeToByteArray())
                parts.add(primitiveValueToStr(item).encodeToByteArray())
                parts.add(crlf)
            }
        }
    }

    val fileEntries: List<Pair<String, Any?>> =
        when (files) {
            is Map<*, *> -> files.entries.map { (k, v) -> k.toString() to v }
            is Iterable<*> ->
                files.mapNotNull { entry ->
                    when (entry) {
                        is Pair<*, *> -> entry.first.toString() to entry.second
                        is List<*> -> if (entry.size >= 2) entry[0].toString() to entry[1] else null
                        else -> null
                    }
                }
            else -> emptyList()
        }

    for ((fieldName, fileSpec) in fileEntries) {
        var filename: String? = fieldName
        var fileContent: ByteArray
        var contentType: String? = "application/octet-stream"
        when (fileSpec) {
            is ByteArray -> fileContent = fileSpec
            is String -> fileContent = fileSpec.encodeToByteArray()
            is Pair<*, *> -> {
                filename = fileSpec.first?.toString()
                fileContent = toBytesValue(fileSpec.second)
            }
            is Triple<*, *, *> -> {
                filename = fileSpec.first?.toString()
                fileContent = toBytesValue(fileSpec.second)
                contentType = fileSpec.third?.toString()
            }
            is List<*> -> {
                filename = fileSpec.getOrNull(0)?.toString()
                fileContent = toBytesValue(fileSpec.getOrNull(1))
                contentType = fileSpec.getOrNull(2)?.toString() ?: contentType
            }
            else -> fileContent = toBytesValue(fileSpec)
        }
        parts.add(dashBoundary)
        val disp =
            if (filename != null) {
                "Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$filename\"\r\n"
            } else {
                "Content-Disposition: form-data; name=\"$fieldName\"\r\n"
            }
        parts.add(disp.encodeToByteArray())
        if (!contentType.isNullOrEmpty()) {
            parts.add("Content-Type: $contentType\r\n".encodeToByteArray())
        }
        parts.add(crlf)
        parts.add(fileContent)
        parts.add(crlf)
    }

    parts.add("--$boundary--\r\n".encodeToByteArray())
    val body = pyBytesJoin(ByteArray(0), parts)
    val headers =
        mapOf(
            "Content-Length" to body.size.toString(),
            "Content-Type" to "multipart/form-data; boundary=$boundary",
        )
    return headers to ByteStream(body)
}

private fun toBytesValue(value: Any?): ByteArray =
    when (value) {
        null -> ByteArray(0)
        is ByteArray -> value
        is String -> value.encodeToByteArray()
        else -> value.toString().encodeToByteArray()
    }

internal fun encodeRequest(
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    boundary: ByteArray? = null,
): Pair<Map<String, String>, Any> {
    if (content != null) {
        return encodeContent(content)
    }
    if (files != null) {
        val b = boundary?.decodeToString() ?: generateMultipartBoundary()
        return encodeMultipartData(data as? Map<*, *>, files, boundary = b)
    }
    if (data != null) {
        return encodeUrlencodedData(data)
    }
    if (json != null) {
        return encodeJson(json)
    }
    return emptyMap<String, String>() to ByteStream(ByteArray(0))
}

internal fun encodeResponse(
    content: Any? = null,
    text: String? = null,
    html: String? = null,
    json: Any? = null,
): Pair<Map<String, String>, Any> {
    if (content != null) {
        return encodeContent(content)
    }
    if (text != null) {
        val body = text.encodeToByteArray()
        return mapOf(
            "Content-Length" to body.size.toString(),
            "Content-Type" to "text/plain; charset=utf-8",
        ) to ByteStream(body)
    }
    if (html != null) {
        val body = html.encodeToByteArray()
        return mapOf(
            "Content-Length" to body.size.toString(),
            "Content-Type" to "text/html; charset=utf-8",
        ) to ByteStream(body)
    }
    if (json != null) {
        return encodeJson(json)
    }
    return emptyMap<String, String>() to ByteStream(ByteArray(0))
}

private fun encodeContent(body: Any): Pair<Map<String, String>, Any> =
    when (body) {
        is ByteArray -> {
            val headers = if (body.isNotEmpty()) mapOf("Content-Length" to body.size.toString()) else emptyMap()
            headers to ByteStream(body)
        }
        is String -> {
            val encoded = body.encodeToByteArray()
            val headers = if (encoded.isNotEmpty()) mapOf("Content-Length" to encoded.size.toString()) else emptyMap()
            headers to ByteStream(encoded)
        }
        is SyncByteStream -> mapOf("Transfer-Encoding" to "chunked") to body
        is AsyncByteStream -> mapOf("Transfer-Encoding" to "chunked") to body
        is Iterable<*> -> {
            val chunks = body.map { toBytesValue(it) }
            mapOf("Transfer-Encoding" to "chunked") to IteratorByteStream(chunks)
        }
        else -> throw IllegalArgumentException("Unexpected type for 'content', ${body::class.simpleName}")
    }

private fun encodeUrlencodedData(data: Any): Pair<Map<String, String>, ByteStream> {
    val encodedStr =
        when (data) {
            is Map<*, *> -> {
                val flatPairs = mutableListOf<Pair<String, String>>()
                for ((k, v) in data) {
                    val key = k.toString()
                    if (v is Iterable<*>) {
                        v.forEach { flatPairs.add(key to primitiveValueToStr(it)) }
                    } else {
                        flatPairs.add(key to primitiveValueToStr(v))
                    }
                }
                flatPairs.joinToString("&") { (k, v) ->
                    PyUrl.urlencode(mapOf(k to v))
                }
            }
            is String -> data
            is ByteArray -> data.decodeToString()
            else -> throw IllegalArgumentException("Expected mapping for form data, got ${data::class.simpleName}")
        }
    val body = encodedStr.encodeToByteArray()
    val headers =
        mapOf(
            "Content-Length" to body.size.toString(),
            "Content-Type" to "application/x-www-form-urlencoded",
        )
    return headers to ByteStream(body)
}

private fun encodeJson(json: Any?): Pair<Map<String, String>, ByteStream> {
    val body = PyJson.dumps(json).encodeToByteArray()
    val headers =
        mapOf(
            "Content-Length" to body.size.toString(),
            "Content-Type" to "application/json",
        )
    return headers to ByteStream(body)
}
