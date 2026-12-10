// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_decoders.py
package io.github.kotlinmania.httpx2

import io.github.kotlinmania.kmpy.lang.pyBytesDecode
import io.github.kotlinmania.kmpy.lang.pyBytesJoin

const val DEFAULT_MAX_LINE_LENGTH: Int = 1024 * 1024

interface ContentDecoder {
    fun decode(data: ByteArray): List<ByteArray>

    fun flush(): List<ByteArray>
}

class IdentityDecoder : ContentDecoder {
    override fun decode(data: ByteArray): List<ByteArray> = if (data.isEmpty()) emptyList() else listOf(data)

    override fun flush(): List<ByteArray> = emptyList()
}

class MultiDecoder(
    encodings: List<String>,
) : ContentDecoder {
    val children: List<ContentDecoder> =
        encodings
            .asReversed()
            .filter { it.isNotEmpty() && it != "identity" }
            .map { encoding ->
                when (encoding) {
                    "identity" -> IdentityDecoder()
                    else -> IdentityDecoder()
                }
            }

    override fun decode(data: ByteArray): List<ByteArray> {
        var chunks = listOf(data)
        for (child in children) {
            val next = mutableListOf<ByteArray>()
            for (chunk in chunks) {
                next.addAll(child.decode(chunk))
            }
            chunks = next
        }
        return chunks
    }

    override fun flush(): List<ByteArray> {
        var chunks = emptyList<ByteArray>()
        for (child in children) {
            val next = mutableListOf<ByteArray>()
            for (chunk in chunks) {
                next.addAll(child.decode(chunk))
            }
            next.addAll(child.flush())
            chunks = next
        }
        return chunks
    }
}

class ByteChunker(
    private val chunkSize: Int? = null,
) {
    private val buffer: MutableList<ByteArray> = mutableListOf()
    private var bufferSize: Int = 0

    fun decode(content: ByteArray): List<ByteArray> {
        if (chunkSize == null) {
            return if (content.isEmpty()) emptyList() else listOf(content)
        }
        if (content.isEmpty()) return emptyList()
        buffer.add(content)
        bufferSize += content.size
        if (bufferSize < chunkSize) return emptyList()
        val combined = pyBytesJoin(ByteArray(0), buffer)
        buffer.clear()
        bufferSize = 0
        val out = mutableListOf<ByteArray>()
        var offset = 0
        while (offset + chunkSize <= combined.size) {
            out.add(combined.copyOfRange(offset, offset + chunkSize))
            offset += chunkSize
        }
        if (offset < combined.size) {
            val rem = combined.copyOfRange(offset, combined.size)
            buffer.add(rem)
            bufferSize = rem.size
        }
        return out
    }

    fun flush(): List<ByteArray> {
        if (buffer.isEmpty()) return emptyList()
        val combined = pyBytesJoin(ByteArray(0), buffer)
        buffer.clear()
        bufferSize = 0
        return if (combined.isEmpty()) emptyList() else listOf(combined)
    }
}

class TextDecoder(
    private val encoding: String = "utf-8",
) {
    fun decode(data: ByteArray): String =
        if (data.isEmpty()) {
            ""
        } else {
            pyBytesDecode(data, encoding = encoding, errors = "replace")
        }

    fun flush(): String = ""
}

class TextChunker(
    private val chunkSize: Int? = null,
) {
    private val buffer: StringBuilder = StringBuilder()

    fun decode(content: String): List<String> {
        if (chunkSize == null) {
            return if (content.isEmpty()) emptyList() else listOf(content)
        }
        if (content.isEmpty()) return emptyList()
        buffer.append(content)
        val out = mutableListOf<String>()
        while (buffer.length >= chunkSize) {
            out.add(buffer.substring(0, chunkSize))
            buffer.deleteRange(0, chunkSize)
        }
        return out
    }

    fun flush(): List<String> {
        if (buffer.isEmpty()) return emptyList()
        val rem = buffer.toString()
        buffer.clear()
        return listOf(rem)
    }
}

class LineDecoder(
    private val maxLineLength: Int? = DEFAULT_MAX_LINE_LENGTH,
) {
    private val buffer: StringBuilder = StringBuilder()

    fun decode(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        buffer.append(text)
        val lines = mutableListOf<String>()
        var start = 0
        var i = 0
        val len = buffer.length
        while (i < len) {
            val ch = buffer[i]
            if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 == len) {
                    // Wait for potential '\n' in next chunk
                    break
                }
                val line = buffer.substring(start, i)
                checkLineLength(line)
                lines.add(line)
                if (ch == '\r' && i + 1 < len && buffer[i + 1] == '\n') {
                    i += 2
                } else {
                    i += 1
                }
                start = i
            } else {
                i += 1
            }
        }
        if (start > 0) {
            buffer.deleteRange(0, start)
        }
        if (maxLineLength != null && buffer.length > maxLineLength) {
            throw DecodingError("Line exceeded maximum length of $maxLineLength characters.")
        }
        return lines
    }

    fun flush(): List<String> {
        if (buffer.isEmpty()) return emptyList()
        val line = buffer.toString().trimEnd('\r', '\n')
        buffer.clear()
        checkLineLength(line)
        return listOf(line)
    }

    private fun checkLineLength(line: String) {
        if (maxLineLength != null && line.length > maxLineLength) {
            throw DecodingError("Line exceeded maximum length of $maxLineLength characters.")
        }
    }
}
