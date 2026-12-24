package com.androidworkspace.service

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class WebDevServerManagerTest {

    companion object {
        private lateinit var sharedAppRoot: File
        private lateinit var sharedFilesDir: File
        private lateinit var sharedCacheDir: File
        private lateinit var sharedContext: Context

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            sharedAppRoot = Files.createTempDirectory("webdev-manager-test").toFile()
            sharedFilesDir = File(sharedAppRoot, "files").apply { mkdirs() }
            sharedCacheDir = File(sharedAppRoot, "cache").apply { mkdirs() }
            val appInfo = ApplicationInfo().apply {
                nativeLibraryDir = File(sharedAppRoot, "lib").apply { mkdirs() }.absolutePath
            }
            sharedContext = object : ContextWrapper(null) {
                override fun getFilesDir(): File = sharedFilesDir
                override fun getCacheDir(): File = sharedCacheDir
                override fun getApplicationInfo(): ApplicationInfo = appInfo
                override fun getApplicationContext(): Context = this
            }
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            WebDevServerManager.getInstance(sharedContext).stopServer()
            sharedAppRoot.deleteRecursively()
        }
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun manager(): WebDevServerManager = WebDevServerManager.getInstance(sharedContext)

    @After
    fun tearDown() {
        manager().stopServer()
        manager().clearLogs()
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue("Condition was not met within ${timeoutMs}ms (state=${manager().state.value})", predicate())
    }

    private data class RawHttpResponse(
        val statusCode: Int,
        val headers: Map<String, String>,
        val body: String
    )

    private fun sendRawHttpRequest(port: Int, requestLine: String): RawHttpResponse {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 3_000)
            socket.soTimeout = 3_000
            val out = socket.getOutputStream()
            out.write("$requestLine\r\nHost: 127.0.0.1:$port\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
            out.flush()

            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val statusLine = reader.readLine() ?: error("Empty HTTP response")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: error("Malformed HTTP status line: $statusLine")

            val headers = linkedMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    val key = line.substring(0, colonIdx).trim().lowercase()
                    val value = line.substring(colonIdx + 1).trim()
                    headers[key] = value
                }
            }
            val body = reader.readText()
            return RawHttpResponse(statusCode, headers, body)
        }
    }

    // -------------------------------------------------------------------------
    // Project Detection Tests
    // -------------------------------------------------------------------------

    @Test
    fun detectProject_staticIndexHtml() {
        val ws = tempFolder.newFolder("static_site")
        File(ws, "index.html").writeText("<h1>Hello</h1>")

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.STATIC, detected.kind)
        assertFalse(detected.kind.isDynamic)
        assertEquals("index.html", detected.entryHint)
        assertEquals("index.html", detected.entryFile)
        assertEquals(ws.canonicalPath, detected.projectRootPath)
        assertEquals(".", detected.relativeLabel)
    }

    @Test
    fun detectProject_staticOtherHtmlWhenNoIndex() {
        val ws = tempFolder.newFolder("static_about")
        File(ws, "about.html").writeText("<h1>About</h1>")

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.STATIC, detected.kind)
        assertEquals("about.html", detected.entryHint)
        assertEquals("about.html", detected.entryFile)
        assertEquals(ws.canonicalPath, detected.projectRootPath)
        assertEquals(".", detected.relativeLabel)
    }

    @Test
    fun detectProject_fallbackDirectoryIndex() {
        val ws = tempFolder.newFolder("empty_ws")

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.STATIC, detected.kind)
        assertEquals("Built-in static server", detected.command)
        assertEquals("No index.html found", detected.entryHint)
        assertEquals(ws.canonicalPath, detected.projectRootPath)
        assertEquals(".", detected.relativeLabel)
        assertNull(detected.entryFile)
    }

    @Test
    fun detectRunnableProjectOrNull_returnsNullOnNonWebFolder() {
        val ws = tempFolder.newFolder("kotlin_only")
        File(ws, "Main.kt").writeText("fun main() { println(\"hi\") }")
        File(ws, "README.md").writeText("# Notes")
        File(ws, "build.gradle.kts").writeText("plugins {}")
        File(ws, "main.py").writeText("print('not a web server')")

        assertNull(manager().detectRunnableProjectOrNull(ws.absolutePath))
        assertNull(manager().detectRunnableProjectOrNull(File(ws, "does_not_exist").absolutePath))
    }

    @Test
    fun scanRunnableProjects_returnsEmptyListOnNonWebFolders() {
        val ws = tempFolder.newFolder("non_web_repo")
        val srcDir = File(ws, "src/main/kotlin").apply { mkdirs() }
        File(srcDir, "App.kt").writeText("class App")
        val docsDir = File(ws, "docs").apply { mkdirs() }
        File(docsDir, "notes.txt").writeText("plain text")

        val scanned = manager().scanRunnableProjects(ws.absolutePath)
        assertTrue(scanned.isEmpty())
    }

    @Test
    fun scanRunnableProjects_findsMultipleSubProjectsAndSkipsIgnoredDirs() {
        val ws = tempFolder.newFolder("multi_project_ws")

        val frontend = File(ws, "frontend").apply { mkdirs() }
        File(frontend, "package.json").writeText(
            """
            {
              "name": "frontend",
              "scripts": { "dev": "vite" },
              "devDependencies": { "vite": "^5.4.0" }
            }
            """.trimIndent()
        )
        File(frontend, "node_modules/pkg").apply { mkdirs() }.let {
            File(it, "index.html").writeText("should be skipped")
        }
        File(frontend, "dist").apply { mkdirs() }.let {
            File(it, "index.html").writeText("should be skipped")
        }
        File(frontend, "assets/demo").apply { mkdirs() }.let {
            File(it, "index.html").writeText("should be skipped")
        }

        val landing = File(ws, "landing").apply { mkdirs() }
        File(landing, "index.html").writeText("<h1>Landing</h1>")

        val api = File(ws, "api").apply { mkdirs() }
        File(api, "app.py").writeText(
            """
            from flask import Flask
            app = Flask(__name__)
            """.trimIndent()
        )

        val demosPortfolio = File(ws, "demos/portfolio").apply { mkdirs() }
        File(demosPortfolio, "portfolio.html").writeText("<h1>Portfolio</h1>")

        File(ws, ".hidden_site").apply { mkdirs() }.let {
            File(it, "index.html").writeText("should be skipped")
        }
        File(ws, "build").apply { mkdirs() }.let {
            File(it, "index.html").writeText("should be skipped")
        }

        val scanned = manager().scanRunnableProjects(ws.absolutePath)
        assertEquals(4, scanned.size)

        val byLabel = scanned.associateBy { it.relativeLabel }
        assertEquals(setOf("api", "frontend", "landing", "demos/portfolio"), byLabel.keys)

        val frontendProj = byLabel.getValue("frontend")
        assertEquals(WebProjectKind.VITE, frontendProj.kind)
        assertEquals(frontend.canonicalPath, frontendProj.projectRootPath)

        val landingProj = byLabel.getValue("landing")
        assertEquals(WebProjectKind.STATIC, landingProj.kind)
        assertEquals(landing.canonicalPath, landingProj.projectRootPath)
        assertEquals("index.html", landingProj.entryFile)

        val apiProj = byLabel.getValue("api")
        assertEquals(WebProjectKind.PYTHON_FLASK, apiProj.kind)
        assertEquals(api.canonicalPath, apiProj.projectRootPath)

        val portfolioProj = byLabel.getValue("demos/portfolio")
        assertEquals(WebProjectKind.STATIC, portfolioProj.kind)
        assertEquals(demosPortfolio.canonicalPath, portfolioProj.projectRootPath)
        assertEquals("portfolio.html", portfolioProj.entryFile)

        val shallowScan = manager().scanRunnableProjects(ws.absolutePath, maxDepth = 1)
        assertEquals(setOf("api", "frontend", "landing"), shallowScan.map { it.relativeLabel }.toSet())
    }

    @Test
    fun detectProject_vite() {
        val ws = tempFolder.newFolder("vite_app")
        File(ws, "package.json").writeText(
            """
            {
              "name": "vite-demo",
              "scripts": { "dev": "vite", "build": "vite build" },
              "devDependencies": { "vite": "^5.4.0" }
            }
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.VITE, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(5173, detected.defaultPort)
        assertTrue(detected.command.contains("npm run dev"))
    }

    @Test
    fun detectProject_nextjs() {
        val ws = tempFolder.newFolder("next_app")
        File(ws, "package.json").writeText(
            """
            {
              "name": "next-demo",
              "scripts": { "dev": "next dev", "start": "next start" },
              "dependencies": { "next": "14.2.0", "react": "18.3.1" }
            }
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.NEXTJS, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(3000, detected.defaultPort)
        assertTrue(detected.command.contains("npm run dev"))
    }

    @Test
    fun detectProject_nodeGeneric() {
        val ws = tempFolder.newFolder("node_app")
        File(ws, "package.json").writeText(
            """
            {
              "name": "express-api",
              "scripts": { "start": "node server.js" },
              "dependencies": { "express": "^4.19.0" }
            }
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.NODE, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(3000, detected.defaultPort)
        assertEquals("npm start", detected.command)
    }

    @Test
    fun detectProject_django() {
        val ws = tempFolder.newFolder("django_app")
        File(ws, "manage.py").writeText("#!/usr/bin/env python\nimport sys\n")

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.PYTHON_DJANGO, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(8000, detected.defaultPort)
        assertEquals("manage.py", detected.entryHint)
        assertTrue(detected.command.contains("manage.py runserver"))
    }

    @Test
    fun detectProject_flask() {
        val ws = tempFolder.newFolder("flask_app")
        File(ws, "app.py").writeText(
            """
            from flask import Flask
            app = Flask(__name__)
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.PYTHON_FLASK, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(5000, detected.defaultPort)
        assertEquals("app.py", detected.entryHint)
        assertTrue(detected.command.contains("flask"))
    }

    @Test
    fun detectProject_fastapi() {
        val ws = tempFolder.newFolder("fastapi_app")
        File(ws, "main.py").writeText(
            """
            from fastapi import FastAPI
            api = FastAPI()
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.PYTHON_FASTAPI, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals(8000, detected.defaultPort)
        assertEquals("main.py", detected.entryHint)
        assertTrue(detected.command.contains("uvicorn main:api"))
    }

    @Test
    fun detectProject_pythonHttp() {
        val ws = tempFolder.newFolder("py_http")
        File(ws, "server.py").writeText(
            """
            from http.server import SimpleHTTPRequestHandler, HTTPServer
            """.trimIndent()
        )

        val detected = manager().detectProject(ws.absolutePath)
        assertEquals(WebProjectKind.PYTHON_HTTP, detected.kind)
        assertTrue(detected.kind.isDynamic)
        assertEquals("server.py", detected.entryHint)
    }

    // -------------------------------------------------------------------------
    // Static HTTP Server Tests (127.0.0.1, MIME types, directory listing, reload)
    // -------------------------------------------------------------------------

    @Test
    fun staticServer_servesIndexAssetsMimeTypesDirectoryListingAndStop() {
        val ws = tempFolder.newFolder("live_site")
        File(ws, "index.html").writeText("<html><body>Hello Live</body></html>")
        File(ws, "style.css").writeText("body { color: #fff; }")
        File(ws, "app.mjs").writeText("console.log('ok');")
        File(ws, "data.json").writeText("{\"ok\":true}")
        File(ws, "logo.svg").writeText("<svg></svg>")
        File(ws, "notes.txt").writeText("plain text")

        val subDir = File(ws, "sub").apply { mkdirs() }
        File(subDir, "page.html").writeText("<p>Subpage</p>")

        val mgr = manager()
        mgr.startServer(ws.absolutePath, "Live Site")

        waitUntil { mgr.state.value.status == WebServerStatus.RUNNING }

        val runningState = mgr.state.value
        assertEquals("Live Site", runningState.workspaceName)
        assertEquals(WebProjectKind.STATIC, runningState.projectKind)
        assertTrue(runningState.port > 0)
        assertEquals("http://127.0.0.1:${runningState.port}", runningState.url)
        assertNull(runningState.errorMessage)

        val baseUrl = runningState.url!!

        // 1. Root index.html + Cache-Control: no-store
        val rootConn = (URL("$baseUrl/").openConnection() as HttpURLConnection).apply {
            connectTimeout = 3000
            readTimeout = 3000
        }
        assertEquals(200, rootConn.responseCode)
        assertEquals("no-store", rootConn.getHeaderField("Cache-Control"))
        assertTrue(rootConn.contentType.startsWith("text/html"))
        assertEquals("<html><body>Hello Live</body></html>", rootConn.inputStream.bufferedReader().readText())
        rootConn.disconnect()

        // 2. MIME types check
        val mimeChecks = listOf(
            "/style.css" to "text/css",
            "/app.mjs" to "application/javascript",
            "/data.json" to "application/json",
            "/logo.svg" to "image/svg+xml",
            "/notes.txt" to "text/plain"
        )
        for ((path, expectedPrefix) in mimeChecks) {
            val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection)
            assertEquals("Expected 200 for $path", 200, conn.responseCode)
            assertTrue("Expected $expectedPrefix for $path but got ${conn.contentType}", conn.contentType.startsWith(expectedPrefix))
            assertEquals("no-store", conn.getHeaderField("Cache-Control"))
            conn.disconnect()
        }

        // 3. Directory listing when no index.html in /sub/
        val dirResp = sendRawHttpRequest(runningState.port, "GET /sub/ HTTP/1.1")
        assertEquals(200, dirResp.statusCode)
        assertTrue(dirResp.headers["content-type"]?.startsWith("text/html") == true)
        assertTrue(dirResp.body.contains("Index of /sub/"))
        assertTrue(dirResp.body.contains("page.html"))

        // 4. HEAD request returns 200 with empty body
        val headResp = sendRawHttpRequest(runningState.port, "HEAD /index.html HTTP/1.1")
        assertEquals(200, headResp.statusCode)
        assertTrue(headResp.body.isEmpty())

        // 5. Missing file returns 404
        val notFoundResp = sendRawHttpRequest(runningState.port, "GET /does-not-exist.html HTTP/1.1")
        assertEquals(404, notFoundResp.statusCode)

        // 6. notifyFileSaved increments reloadNonce only for matching workspace
        assertEquals(0L, mgr.state.value.reloadNonce)
        mgr.notifyFileSaved("/some/other/workspace")
        assertEquals(0L, mgr.state.value.reloadNonce)
        mgr.notifyFileSaved(ws.absolutePath)
        assertEquals(1L, mgr.state.value.reloadNonce)

        // 7. stopServer transitions to IDLE and closes listening socket
        val boundPort = runningState.port
        mgr.stopServer()
        assertEquals(WebServerStatus.IDLE, mgr.state.value.status)
        assertNull(mgr.state.value.url)
        assertEquals(0, mgr.state.value.port)

        val connectAfterStopSucceeded = runCatching {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", boundPort), 500) }
        }.isSuccess
        assertFalse("Socket should be closed after stopServer()", connectAfterStopSucceeded)
    }

    @Test
    fun startServer_withEntryRelativePath_setsUrlAndRejectsTraversal() {
        val ws = tempFolder.newFolder("entry_path_site")
        File(ws, "about.html").writeText("<h1>About Page</h1>")

        val mgr = manager()
        mgr.startServer(ws.absolutePath, "Entry Site", entryRelativePath = "about.html")
        waitUntil { mgr.state.value.status == WebServerStatus.RUNNING }

        val runningState = mgr.state.value
        assertEquals("http://127.0.0.1:${runningState.port}/about.html", runningState.url)

        val conn = (URL(runningState.url!!).openConnection() as HttpURLConnection).apply {
            connectTimeout = 3000
            readTimeout = 3000
        }
        assertEquals(200, conn.responseCode)
        assertEquals("<h1>About Page</h1>", conn.inputStream.bufferedReader().readText())
        conn.disconnect()

        mgr.startServer(ws.absolutePath, "Unsafe Entry", entryRelativePath = "../secret.html")
        assertEquals(WebServerStatus.ERROR, mgr.state.value.status)
        assertNull(mgr.state.value.url)
    }

    // -------------------------------------------------------------------------
    // Path Traversal & Symlink Escape Security Tests
    // -------------------------------------------------------------------------

    @Test
    fun staticServer_blocksPathTraversalSymlinkEscapeAndSensitiveSegments() {
        val outsideDir = tempFolder.newFolder("outside")
        val secretFile = File(outsideDir, "secret.txt").apply { writeText("TOP_SECRET_VALUE") }

        val ws = tempFolder.newFolder("secure_site")
        File(ws, "index.html").writeText("<h1>Safe</h1>")
        File(ws, "sub").mkdirs()
        File(ws, ".git").mkdirs()
        File(ws, ".git/config").writeText("[core]\nsecret=1")

        val symlinkTarget = File(ws, "escape_link.txt")
        Files.createSymbolicLink(symlinkTarget.toPath(), secretFile.toPath())

        val mgr = manager()
        mgr.startServer(ws.absolutePath, "Secure Site")
        waitUntil { mgr.state.value.status == WebServerStatus.RUNNING }

        val port = mgr.state.value.port

        val maliciousRequests = listOf(
            "GET /../outside/secret.txt HTTP/1.1",
            "GET /%2e%2e/outside/secret.txt HTTP/1.1",
            "GET /sub/../../outside/secret.txt HTTP/1.1",
            "GET /..\\outside\\secret.txt HTTP/1.1",
            "GET /escape_link.txt HTTP/1.1",
            "GET /.git/config HTTP/1.1"
        )

        for (req in maliciousRequests) {
            val resp = sendRawHttpRequest(port, req)
            assertEquals("Expected 403 Forbidden for $req", 403, resp.statusCode)
            assertFalse("Response must never leak secret for $req", resp.body.contains("TOP_SECRET_VALUE"))
        }
    }

    // -------------------------------------------------------------------------
    // Dynamic Server Graceful Errors & Port Log Parsing Tests
    // -------------------------------------------------------------------------

    @Test
    fun dynamicServer_failsGracefullyWhenAlpineNotInstalled() {
        val ws = tempFolder.newFolder("vite_no_alpine")
        File(ws, "package.json").writeText(
            """
            {
              "name": "vite-demo",
              "scripts": { "dev": "vite" },
              "devDependencies": { "vite": "^5.0.0" }
            }
            """.trimIndent()
        )

        val mgr = manager()
        mgr.startServer(ws.absolutePath, "Vite Demo")

        waitUntil { mgr.state.value.status == WebServerStatus.ERROR }
        val err = mgr.state.value.errorMessage
        assertNotNull(err)
        assertTrue(err!!.contains("Alpine", ignoreCase = true))
    }

    @Test
    fun parseListeningPort_extractsDevServerPortsAndIgnoresTimestamps() {
        val mgr = manager()
        assertEquals(5173, mgr.parseListeningPort("  ➜  Local:   http://localhost:5173/"))
        assertEquals(3000, mgr.parseListeningPort("  - Local:        http://localhost:3000"))
        assertEquals(5000, mgr.parseListeningPort(" * Running on http://127.0.0.1:5000"))
        assertEquals(8000, mgr.parseListeningPort("INFO:     Uvicorn running on http://127.0.0.1:8000 (Press CTRL+C to quit)"))
        assertEquals(8000, mgr.parseListeningPort("Serving HTTP on 0.0.0.0 port 8000 (http://0.0.0.0:8000/) ..."))
        assertEquals(4200, mgr.parseListeningPort("\u001B[32mServer listening on :4200\u001B[0m"))
        assertNull(mgr.parseListeningPort("[12:34:56] Compiling TypeScript modules..."))
    }

    @Test
    fun parseListeningPort_ignoresAddressInUseAndEaddrinuseErrors() {
        val mgr = manager()
        assertNull(mgr.parseListeningPort("Error: listen EADDRINUSE: address already in use 127.0.0.1:5173"))
        assertNull(mgr.parseListeningPort("OSError: [Errno 98] Address already in use (http://127.0.0.1:8000)"))
    }

    @Test
    fun mimeTypeForExtension_supportsModernWebAssets() {
        val mgr = manager()
        assertEquals("application/javascript; charset=utf-8", mgr.mimeTypeForExtension("cjs"))
        assertEquals("application/json; charset=utf-8", mgr.mimeTypeForExtension(".map"))
        assertEquals("application/manifest+json; charset=utf-8", mgr.mimeTypeForExtension("webmanifest"))
        assertEquals("image/avif", mgr.mimeTypeForExtension("avif"))
    }
}
