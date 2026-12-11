package com.notebelle.sync

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebDavClientTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var serverSocket: ServerSocket
    private lateinit var serverThread: Thread
    private val running = AtomicBoolean(true)
    private lateinit var baseUrl: String
    private val storedFiles = ConcurrentHashMap<String, ByteArray>()
    private val expectedAuth = "Basic " + Base64.getEncoder()
        .encodeToString("alice:secret123".toByteArray(StandardCharsets.UTF_8))

    @Before
    fun setUp() {
        storedFiles.clear()
        running.set(true)
        serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        baseUrl = "http://127.0.0.1:${serverSocket.localPort}/dav/"
        serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching { handleSocket(sock) }
                runCatching { sock.close() }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    @After
    fun tearDown() {
        running.set(false)
        runCatching { serverSocket.close() }
        runCatching { serverThread.join(1000) }
    }

    private fun handleSocket(sock: java.net.Socket) {
        val inp = BufferedInputStream(sock.getInputStream())
        val out = sock.getOutputStream()
        val requestLine = readLineCrLf(inp) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1]
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLineCrLf(inp) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val bodyBytes = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = inp.read(buf, read, contentLength - read)
                if (n <= 0) break
                read += n
            }
            buf
        } else {
            ByteArray(0)
        }

        if (headers["authorization"] != expectedAuth) {
            writeResponse(out, 401, "Unauthorized", "text/plain", ByteArray(0))
            return
        }
        val relName = path.removePrefix("/dav/").trim('/')
        when (method) {
            "PROPFIND" -> {
                val depth = headers["depth"] ?: "1"
                val xml = buildString {
                    append("""<?xml version="1.0" encoding="utf-8"?><d:multistatus xmlns:d="DAV:">""")
                    append("""<d:response><d:href>/dav/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>""")
                    if (depth != "0") {
                        storedFiles.forEach { (name, bytes) ->
                            append("""<d:response><d:href>/dav/$name</d:href><d:propstat><d:prop>""")
                            append("""<d:getcontentlength>${bytes.size}</d:getcontentlength>""")
                            append("""<d:getlastmodified>Sat, 05 Dec 2026 18:00:00 GMT</d:getlastmodified>""")
                            append("""</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>""")
                        }
                    }
                    append("</d:multistatus>")
                }.toByteArray(StandardCharsets.UTF_8)
                writeResponse(out, 207, "Multi-Status", "application/xml; charset=utf-8", xml)
            }
            "PUT" -> {
                storedFiles[relName] = bodyBytes
                writeResponse(out, 201, "Created", "text/plain", ByteArray(0))
            }
            "GET" -> {
                val data = storedFiles[relName]
                if (data == null) {
                    writeResponse(out, 404, "Not Found", "text/plain", ByteArray(0))
                } else {
                    writeResponse(out, 200, "OK", "application/octet-stream", data)
                }
            }
            "DELETE" -> {
                storedFiles.remove(relName)
                writeResponse(out, 204, "No Content", "text/plain", ByteArray(0))
            }
            else -> writeResponse(out, 405, "Method Not Allowed", "text/plain", ByteArray(0))
        }
    }

    private fun readLineCrLf(inp: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var b = inp.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
            b = inp.read()
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun writeResponse(
        out: java.io.OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
    ) {
        val head = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(StandardCharsets.US_ASCII))
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }

    @Test
    fun testConnectionUploadListDownloadDelete() = runTest {
        val client = WebDavClient()
        val goodCfg = WebDavConfig(baseUrl, "alice", "secret123")
        val badCfg = WebDavConfig(baseUrl, "alice", "wrongpw")

        assertTrue(client.testConnection(goodCfg).isSuccess)
        assertTrue(client.testConnection(badCfg).isFailure)

        val payload = ByteArray(150_000) { i -> (i * 31).toByte() }
        val srcFile = File(tmp.root, "VGnotes_cloud_20261205_1900.vgbackup").apply { writeBytes(payload) }
        val uploaded = client.uploadFile(goodCfg, srcFile.name, srcFile)
        assertTrue("Upload fallito: ${uploaded.exceptionOrNull()}", uploaded.isSuccess)

        storedFiles["readme.txt"] = "ciao".toByteArray()

        val listed = client.listBackups(goodCfg).getOrThrow()
        assertEquals(1, listed.size)
        assertEquals(srcFile.name, listed.first().fileName)
        assertEquals(payload.size.toLong(), listed.first().sizeBytes)

        val dstFile = File(tmp.root, "downloaded.vgbackup")
        val dl = client.downloadFile(goodCfg, listed.first(), dstFile)
        assertTrue(dl.isSuccess)
        assertArrayEquals(payload, dstFile.readBytes())

        assertTrue(client.deleteFile(goodCfg, listed.first().fullUrl).isSuccess)
        assertTrue(client.listBackups(goodCfg).getOrThrow().isEmpty())
    }

    @Test
    fun parsePropfindHandlesSynologyAndNextcloudNamespaces() {
        val client = WebDavClient()
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/remote.php/dav/files/luca/VGnotes/VGnotes_cloud_20261204_1000.vgbackup</D:href>
                <D:propstat><D:prop>
                  <D:getcontentlength>1024</D:getcontentlength>
                  <D:getlastmodified>Fri, 04 Dec 2026 10:00:00 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/remote.php/dav/files/luca/VGnotes/VGnotes_cloud_20261205_1800.vgbackup</D:href>
                <D:propstat><D:prop>
                  <D:getcontentlength>4096</D:getcontentlength>
                  <D:getlastmodified>Sat, 05 Dec 2026 18:00:00 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()
        val items = client.parsePropfindXml(xml, "https://cloud.example.com/remote.php/dav/files/luca/VGnotes/")
        assertEquals(2, items.size)
        assertEquals("VGnotes_cloud_20261205_1800.vgbackup", items[0].fileName)
        assertEquals(4096L, items[0].sizeBytes)
        assertEquals("https://cloud.example.com/remote.php/dav/files/luca/VGnotes/VGnotes_cloud_20261205_1800.vgbackup", items[0].fullUrl)
    }
}
