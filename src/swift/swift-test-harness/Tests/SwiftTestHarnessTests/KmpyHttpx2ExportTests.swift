import Testing
import KmpyHttpx2

@Suite("KmpyHttpx2ExportTests")
struct KmpyHttpx2ExportTests {
    @Test
    func httpx2UrlAndHeaders() {
        let url = KmpyHttpx2.URL(url: "https://example.com/api?k=v")
        let scheme = url.scheme
        let host = url.host
        let path = url.path
        #expect(scheme == "https")
        #expect(host == "example.com")
        #expect(path == "/api")

        let reason = KmpyHttpx2.Codes.Companion.shared.getReasonPhrase(value: 200)
        #expect(reason == "OK")
    }
}
