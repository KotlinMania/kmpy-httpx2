package io.github.kotlinmania.httpx2

import io.github.kotlinmania.httpcore2.kmbackends.AsyncMockBackend
import io.github.kotlinmania.httpcore2.kmbackends.MockBackend
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Httpx2Test {
    @Test
    fun urlParsingIdnaAndQueryParams() {
        val url = URL("HTTPS://EXAMPLE.COM:443/v3/conversations?a=1&b=two#frag")
        assertEquals("https", url.scheme)
        assertEquals("example.com", url.host)
        assertNull(url.port)
        assertEquals("/v3/conversations", url.path)
        assertEquals("frag", url.fragment)
        assertEquals("1", url.params["a"])
        assertEquals("two", url.params["b"])
        assertEquals(Origin("https", "example.com", 443), url.origin)

        val joined = URL("https://api.example.com/v1/").join("users/42?active=true")
        assertEquals("https://api.example.com/v1/users/42?active=true", joined.toString())

        val idnaUrl = URL("https://m\u00FCller.de/path")
        assertEquals("xn--mller-kva.de", idnaUrl.rawHost.decodeToString())
        assertEquals("m\u00FCller.de", idnaUrl.host)

        val qp = QueryParams("a=1&a=2&b=3").add("b", "4").set("c", true)
        assertEquals(listOf("1", "2"), qp.getList("a"))
        assertEquals(listOf("3", "4"), qp.getList("b"))
        assertEquals("true", qp["c"])
    }

    @Test
    fun headersCaseInsensitiveAndMultiValued() {
        val headers = Headers(listOf("X-Test" to "one", "x-test" to "two", "Authorization" to "Bearer secret"))
        assertEquals("one, two", headers["x-test"])
        assertEquals(listOf("one", "two"), headers.getList("X-Test"))
        assertTrue("authorization" in headers)
        assertFalse("secret" in headers.toString())
        assertTrue("[secure]" in headers.toString())
    }

    @Test
    fun requestEncodingJsonFormAndMultipart() {
        val jsonReq = Request("post", "https://example.com/api", json = mapOf("hello" to "world"))
        assertEquals("POST", jsonReq.method)
        assertEquals("application/json", jsonReq.headers["content-type"])
        assertEquals("""{"hello":"world"}""", jsonReq.content.decodeToString())
        assertEquals("example.com", jsonReq.headers["host"])

        val formReq =
            Request(
                "POST",
                "https://example.com/token",
                data = mapOf("grant_type" to "client_credentials", "scope" to "https://api.botframework.com/.default"),
            )
        assertEquals("application/x-www-form-urlencoded", formReq.headers["content-type"])
        assertTrue("grant_type=client_credentials" in formReq.content.decodeToString())

        val mpReq =
            Request(
                "POST",
                "https://example.com/upload",
                data = mapOf("note" to "hi"),
                files = mapOf("file" to Triple("test.txt", "abc".encodeToByteArray(), "text/plain")),
            )
        assertTrue(mpReq.headers["content-type"].orEmpty().startsWith("multipart/form-data; boundary="))
        val bodyText = mpReq.content.decodeToString()
        assertTrue("name=\"note\"" in bodyText)
        assertTrue("filename=\"test.txt\"" in bodyText)
        assertTrue("abc" in bodyText)
    }

    @Test
    fun asyncClientMockTransportHooksRedirectsAndStatusError() =
        runTest {
            val hookEvents = mutableListOf<String>()
            val transport =
                MockTransport.async { req ->
                    when (req.url.path) {
                        "/v1/redirect" ->
                            Response(
                                statusCode = 302,
                                headers = mapOf("Location" to "/v1/target", "Set-Cookie" to "sid=abc123; Path=/"),
                            )
                        "/v1/target" -> {
                            val cookieHeader = req.headers["cookie"].orEmpty()
                            Response(
                                statusCode = 200,
                                json = mapOf("ok" to true, "cookie" to cookieHeader, "q" to req.url.params["k"]),
                            )
                        }
                        "/v1/fail" -> Response(statusCode = 404, text = "Not here")
                        else -> Response(statusCode = 500)
                    }
                }
            val client =
                AsyncClient(
                    baseUrl = "https://api.teams.test/v1/",
                    headers = mapOf("X-Sdk" to "kmpy"),
                    transport = transport,
                    followRedirects = true,
                    eventHooks =
                        mapOf(
                            "request" to
                                listOf(
                                    AsyncEventHook { arg ->
                                        val r = arg as Request
                                        hookEvents.add("req:${r.method}:${r.url.path}")
                                    },
                                ),
                            "response" to
                                listOf(
                                    AsyncEventHook { arg ->
                                        val resp = arg as Response
                                        hookEvents.add("resp:${resp.statusCode}")
                                    },
                                ),
                        ),
                )

            val resp = client.get("redirect", params = mapOf("k" to "v"))
            assertTrue(resp.isSuccess)
            assertEquals(1, resp.history.size)
            assertEquals(302, resp.history[0].statusCode)
            @Suppress("UNCHECKED_CAST")
            val payload = resp.json() as Map<String, Any?>
            assertEquals(true, payload["ok"])
            assertEquals("sid=abc123", payload["cookie"])
            assertEquals(
                listOf("req:GET:/v1/redirect", "resp:302", "req:GET:/v1/target", "resp:200"),
                hookEvents,
            )

            val failResp = client.get("fail")
            assertTrue(failResp.isClientError)
            assertTrue(failResp.isError)
            assertEquals("Not Found", failResp.reasonPhrase)
            assertFailsWith<HTTPStatusError> {
                failResp.raiseForStatus()
            }
            client.aclose()
        }

    @Test
    fun syncAndAsyncHttpTransportOverHttpcore2WireProtocol() =
        runTest {
            val rawHttpResponse =
                listOf(
                    "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 17\r\n\r\n{\"status\":\"good\"}".encodeToByteArray(),
                )
            val syncTransport = HTTPTransport(networkBackend = MockBackend(rawHttpResponse))
            val syncClient = Client(transport = syncTransport)
            val syncResp = syncClient.get("http://example.com/health")
            assertEquals(200, syncResp.statusCode)
            assertEquals("OK", syncResp.reasonPhrase)
            @Suppress("UNCHECKED_CAST")
            val syncBody = syncResp.json() as Map<String, Any?>
            assertEquals("good", syncBody["status"])
            syncClient.close()

            val asyncTransport = AsyncHTTPTransport(networkBackend = AsyncMockBackend(rawHttpResponse))
            val asyncClient = AsyncClient(transport = asyncTransport)
            val asyncResp = asyncClient.get("http://example.com/health")
            assertEquals(200, asyncResp.statusCode)
            @Suppress("UNCHECKED_CAST")
            val asyncBody = asyncResp.json() as Map<String, Any?>
            assertEquals("good", asyncBody["status"])
            asyncClient.aclose()
        }
}
