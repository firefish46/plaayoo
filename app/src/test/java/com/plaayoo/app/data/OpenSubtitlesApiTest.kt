package com.plaayoo.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Runs the OpenSubtitles client against a local fake of the API. */
class OpenSubtitlesApiTest {
    private lateinit var server: ServerSocket
    private val requests = mutableListOf<String>()
    private var lastApiKey: String? = null
    private var lastBody: String? = null
    private var downloadBody: String? = null
    private var searchStatus = 200
    private val base get() = "http://127.0.0.1:${server.localPort}"

    /** A minimal HTTP/1.1 server (one request per connection) — enough for HttpURLConnection. */
    @Before fun start() {
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { s ->
                    val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val requestLine = input.readLine() ?: return@use
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = input.readLine() ?: break
                        if (line.isEmpty()) break
                        val i = line.indexOf(':')
                        if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
                    }
                    val length = headers["content-length"]?.toIntOrNull() ?: 0
                    val body = CharArray(length).also { var r = 0; while (r < length) { val n = input.read(it, r, length - r); if (n < 0) break; r += n } }
                    val (method, target) = requestLine.split(' ').let { it[0] to it[1] }
                    requests += "$method $target"
                    lastApiKey = headers["api-key"]
                    lastBody = String(body)
                    if (method == "POST") downloadBody = lastBody
                    val path = target.substringBefore('?')
                    val (code, resp) = when (path) {
                        "/api/v1/subtitles" -> searchStatus to (if (searchStatus == 200) SEARCH_JSON else """{"message":"Invalid API key"}""")
                        "/api/v1/download" -> 200 to """{"link":"$base/files/sub.srt","file_name":"sub.srt","remaining":4}"""
                        "/files/sub.srt" -> 200 to "1\n00:00:01,000 --> 00:00:02,000\nHello\n"
                        else -> 404 to "{}"
                    }
                    val bytes = resp.toByteArray()
                    val out = s.getOutputStream()
                    out.write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }
        OpenSubtitles.BASE = "$base/api/v1"
    }

    @After fun stop() = server.close()

    @Test fun searchSendsKeyAndSortedParamsAndParsesResults() = runBlocking {
        val results = OpenSubtitles.search("KEY123", "The Movie 2019", listOf("en", "bn"), "8e245d9679d31e12")
        assertEquals("KEY123", lastApiKey)
        val q = requests.single()
        // Sorted, lowercase parameters (the API redirects otherwise).
        assertTrue(q, q.contains("?languages=bn,en&moviehash=8e245d9679d31e12&order_by=download_count&order_direction=desc&query=the%20movie%202019"))
        assertEquals(2, results.size)
        // Exact hash matches come first, even with fewer downloads.
        assertEquals(222L, results[0].fileId)
        assertTrue(results[0].exactMatch)
        assertEquals("bn", results[0].language)
        assertEquals(111L, results[1].fileId)
        assertEquals(5000, results[1].downloads)
    }

    @Test fun downloadRequestsSrtAndSavesFile() = runBlocking {
        val dir = createTempDir()
        val r = SubtitleResult(111, "The.Movie.2019.1080p", "en", 5000, exactMatch = false, hearingImpaired = false)
        val file = OpenSubtitles.download(dir, "KEY123", "", "", r)
        assertTrue(requests.any { it.startsWith("POST /api/v1/download") })
        val sent = downloadBody.orEmpty()
        assertTrue(sent, sent.contains("\"file_id\":111") && sent.contains("\"sub_format\":\"srt\""))
        assertTrue(file.name.endsWith(".srt"))
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nHello\n", file.readText())
    }

    @Test fun badKeyGivesReadableError() = runBlocking {
        searchStatus = 401
        try {
            OpenSubtitles.search("BAD", "x", listOf("en"), null)
            fail("expected an error")
        } catch (e: SubtitleApiException) {
            assertEquals("The API key was refused. Check it in Settings.", e.message)
        }
    }

    private fun createTempDir(): File = File.createTempFile("subs", "").apply { delete(); mkdirs(); deleteOnExit() }

    companion object {
        private val SEARCH_JSON = """
            {"total_count":2,"data":[
              {"id":"1","type":"subtitle","attributes":{"language":"en","download_count":5000,"hearing_impaired":false,
                "moviehash_match":false,"release":"The.Movie.2019.1080p.WEB","files":[{"file_id":111,"file_name":"a.srt"}]}},
              {"id":"2","type":"subtitle","attributes":{"language":"bn","download_count":40,"hearing_impaired":true,
                "moviehash_match":true,"release":"The.Movie.2019.BluRay","files":[{"file_id":222,"file_name":"b.srt"}]}}
            ]}
        """.trimIndent()
    }
}
