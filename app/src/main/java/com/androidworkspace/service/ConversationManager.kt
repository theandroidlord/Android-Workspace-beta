package com.androidworkspace.service

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.text.format.DateUtils
import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.ConversationItem
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

internal data class ConversationSummaryMeta(
    val title: String = "",
    val agentName: String = "",
    val parentConversationId: String = "",
    val nestingDepth: Int = 0
)

/**
 * Discovers historical conversations on disk across Antigravity, OpenCode, and Codex,
 * extracts metadata, persists app-managed transcript mirrors for external CLI engines,
 * generates Markdown export transcripts, and manages session deletion.
 */
class ConversationManager(private val context: Context) {

    private val homeDir = File(context.filesDir, "home")
    private val cliDir = File(homeDir, ".gemini/antigravity-cli")
    private val brainDir = File(cliDir, "brain")
    private val summariesDbFile = File(cliDir, "conversation_summaries.db")

    // Inside PRoot (ProotRunner.kt), HOME=/root maps to filesDir/alpine/root on the host.
    private val alpineRootDir = File(context.filesDir, "alpine/root")
    private val openCodeDataDir = File(alpineRootDir, ".local/share/opencode")
    private val openCodeDbFile = File(openCodeDataDir, "opencode.db")
    private val openCodeStorageDir = File(openCodeDataDir, "storage")
    private val openCodeProjectDir = File(openCodeDataDir, "project")
    private val codexSessionsDir = File(alpineRootDir, ".codex/sessions")

    // App-managed transcript mirrors for OpenCode/Codex so chat history is always available
    // even if upstream CLI storage schemas drift or SQLite WAL isn't checkpointed yet.
    private val externalHistoryDir = File(context.filesDir, "external_conversations")
    private val tombstonesFile = File(externalHistoryDir, "deleted_ids.json")

    private fun relativeTime(lastMod: Long): String {
        if (lastMod <= 0L) return ""
        return DateUtils.getRelativeTimeSpanString(
            lastMod,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        )?.toString() ?: ""
    }

    /**
     * Scans Antigravity, OpenCode, and Codex storage (plus app-managed mirrors) and returns
     * top-level user conversations ordered by most recent.
     */
    suspend fun getConversations(): List<ConversationItem> = withContext(Dispatchers.IO) {
        val tombstones = loadTombstones(tombstonesFile)
        val agyItems = loadConversationsFromDir(
            brainDir = brainDir,
            summaries = readSummaryMetadata(summariesDbFile),
            relativeTimeFormatter = ::relativeTime
        )

        val openCodeNative = buildList {
            addAll(readOpenCodeDbConversations(openCodeDbFile, ::relativeTime))
            addAll(loadOpenCodeLegacyConversations(openCodeStorageDir, openCodeProjectDir, ::relativeTime))
        }
        val openCodeMirror = loadExternalConversationsFromDir(
            rootDir = externalHistoryDir,
            engine = EngineType.OPENCODE,
            relativeTimeFormatter = ::relativeTime
        )
        val openCodeItems = mergeConversationLists(
            nativeItems = openCodeNative,
            mirrorItems = openCodeMirror,
            engine = EngineType.OPENCODE,
            tombstones = tombstones
        )

        val codexNative = loadCodexConversationsFromDir(
            sessionsDir = codexSessionsDir,
            relativeTimeFormatter = ::relativeTime
        )
        val codexMirror = loadExternalConversationsFromDir(
            rootDir = externalHistoryDir,
            engine = EngineType.CODEX,
            relativeTimeFormatter = ::relativeTime
        )
        val codexItems = mergeConversationLists(
            nativeItems = codexNative,
            mirrorItems = codexMirror,
            engine = EngineType.CODEX,
            tombstones = tombstones
        )

        (agyItems + openCodeItems + codexItems)
            .sortedByDescending { it.lastModified }
    }

    /**
     * Resolves which engine owns [conversationId], checking Antigravity brain storage,
     * app-managed mirrors, Codex rollout files, and OpenCode native storage.
     */
    suspend fun resolveConversationEngine(conversationId: String): EngineType? = withContext(Dispatchers.IO) {
        if (!isValidConversationId(conversationId)) return@withContext null
        val trimmed = conversationId.trim()
        val tombstones = loadTombstones(tombstonesFile)

        if (resolveConversationDir(trimmed)?.let { resolveTranscriptFile(it) } != null) {
            return@withContext EngineType.AGY
        }
        if (!isTombstoned(tombstones, EngineType.OPENCODE, trimmed) &&
            resolveExternalTranscriptFile(externalHistoryDir, EngineType.OPENCODE, trimmed)?.exists() == true
        ) {
            return@withContext EngineType.OPENCODE
        }
        if (!isTombstoned(tombstones, EngineType.CODEX, trimmed) &&
            resolveExternalTranscriptFile(externalHistoryDir, EngineType.CODEX, trimmed)?.exists() == true
        ) {
            return@withContext EngineType.CODEX
        }
        if (!isTombstoned(tombstones, EngineType.COPILOT, trimmed) &&
            resolveExternalTranscriptFile(externalHistoryDir, EngineType.COPILOT, trimmed)?.exists() == true
        ) {
            return@withContext EngineType.COPILOT
        }
        if (trimmed.startsWith("ses_") && !isTombstoned(tombstones, EngineType.OPENCODE, trimmed)) {
            if (hasOpenCodeSessionOnDisk(trimmed)) {
                return@withContext EngineType.OPENCODE
            }
        }
        if (!isTombstoned(tombstones, EngineType.CODEX, trimmed) &&
            findCodexRolloutFile(codexSessionsDir, trimmed) != null
        ) {
            return@withContext EngineType.CODEX
        }
        if (!isTombstoned(tombstones, EngineType.OPENCODE, trimmed) &&
            hasOpenCodeSessionOnDisk(trimmed)
        ) {
            return@withContext EngineType.OPENCODE
        }
        if (trimmed.startsWith("ses_")) EngineType.OPENCODE else null
    }

    private fun hasOpenCodeSessionOnDisk(sessionId: String): Boolean {
        if (findOpenCodeLegacySessionFile(openCodeStorageDir, openCodeProjectDir, sessionId) != null) {
            return true
        }
        return withOpenCodeDbSnapshot(openCodeDbFile, context.cacheDir) { db ->
            val cols = getTableColumns(db, "session")
            if ("id" !in cols) return@withOpenCodeDbSnapshot false
            db.rawQuery("SELECT 1 FROM session WHERE id = ? LIMIT 1", arrayOf(sessionId))?.use { c ->
                c.moveToFirst()
            } ?: false
        } ?: false
    }

    /**
     * Persists an app-managed transcript mirror for an OpenCode or Codex conversation so it
     * reliably appears in chat history and can be reopened/exported across restarts.
     */
    suspend fun saveExternalConversation(
        engine: EngineType,
        conversationId: String,
        messages: List<ChatMessage>,
        titleOverride: String? = null,
        model: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!engine.isExternalCli || !isValidConversationId(conversationId)) return@withContext false
        val saved = saveExternalTranscript(
            rootDir = externalHistoryDir,
            engine = engine,
            conversationId = conversationId,
            messages = messages,
            titleOverride = titleOverride,
            model = model
        )
        if (saved) {
            removeTombstone(tombstonesFile, engine, conversationId.trim())
        }
        saved
    }

    private fun readSummaryMetadata(dbFile: File): Map<String, ConversationSummaryMeta> {
        if (!dbFile.exists() || !dbFile.isFile) return emptyMap()
        val result = mutableMapOf<String, ConversationSummaryMeta>()
        try {
            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            ) ?: return emptyMap()
            db.use { database ->
                database.rawQuery(
                    "SELECT conversation_id, title, agent_name, parent_conversation_id, nesting_depth FROM conversation_summaries",
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex("conversation_id")
                    val titleIdx = cursor.getColumnIndex("title")
                    val agentIdx = cursor.getColumnIndex("agent_name")
                    val parentIdx = cursor.getColumnIndex("parent_conversation_id")
                    val depthIdx = cursor.getColumnIndex("nesting_depth")
                    while (cursor.moveToNext()) {
                        val convId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        if (convId.isBlank()) continue
                        result[convId] = ConversationSummaryMeta(
                            title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "",
                            agentName = if (agentIdx >= 0) cursor.getString(agentIdx).orEmpty() else "",
                            parentConversationId = if (parentIdx >= 0) cursor.getString(parentIdx).orEmpty() else "",
                            nestingDepth = if (depthIdx >= 0) cursor.getInt(depthIdx) else 0
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            // DB may be locked by active CLI process or unavailable in JVM tests; fall back to filesystem checks.
        }
        return result
    }

    private fun getTableColumns(db: SQLiteDatabase, tableName: String): Set<String> {
        val cols = mutableSetOf<String>()
        runCatching {
            db.rawQuery("PRAGMA table_info($tableName)", null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) {
                        val name = cursor.getString(nameIdx)?.trim()?.lowercase().orEmpty()
                        if (name.isNotEmpty()) cols.add(name)
                    }
                }
            }
        }
        return cols
    }

    private fun <T> withOpenCodeDbSnapshot(
        dbFile: File,
        cacheDir: File,
        block: (SQLiteDatabase) -> T
    ): T? {
        if (!dbFile.exists() || !dbFile.isFile || dbFile.length() == 0L) return null
        val walFile = File(dbFile.absolutePath + "-wal")
        val shmFile = File(dbFile.absolutePath + "-shm")
        val hasWal = walFile.exists() && walFile.isFile && walFile.length() > 0L

        if (hasWal && dbFile.length() <= MAX_OPENCODE_DB_SNAPSHOT_BYTES && walFile.length() <= MAX_OPENCODE_DB_SNAPSHOT_BYTES) {
            val snapDir = File(cacheDir, "opencode_db_snap_${System.nanoTime()}")
            try {
                if (!snapDir.mkdirs()) return null
                val snapDb = File(snapDir, dbFile.name)
                Files.copy(dbFile.toPath(), snapDb.toPath(), StandardCopyOption.REPLACE_EXISTING)
                Files.copy(walFile.toPath(), File(snapDir, walFile.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                if (shmFile.exists() && shmFile.isFile) {
                    runCatching {
                        Files.copy(shmFile.toPath(), File(snapDir, shmFile.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
                val db = SQLiteDatabase.openDatabase(
                    snapDb.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                ) ?: return null
                return db.use { block(it) }
            } catch (_: Throwable) {
                // Fall back to direct read-only open below
            } finally {
                runCatching { snapDir.deleteRecursively() }
            }
        }

        return try {
            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            ) ?: return null
            db.use { block(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readOpenCodeDbConversations(
        dbFile: File,
        relativeTimeFormatter: (Long) -> String
    ): List<ConversationItem> {
        return withOpenCodeDbSnapshot(dbFile, context.cacheDir) { db ->
            val sessionCols = getTableColumns(db, "session")
            if ("id" !in sessionCols) return@withOpenCodeDbSnapshot emptyList()

            val msgCols = getTableColumns(db, "message")
            val msgCounts = mutableMapOf<String, Int>()
            val firstUserPromptBySession = mutableMapOf<String, String>()
            if ("session_id" in msgCols) {
                runCatching {
                    if ("data" in msgCols) {
                        val orderedQuery = if ("time_created" in msgCols) {
                            "SELECT session_id, data FROM message ORDER BY time_created ASC, id ASC"
                        } else {
                            "SELECT session_id, data FROM message ORDER BY id ASC"
                        }
                        db.rawQuery(orderedQuery, null)?.use { orderedCursor ->
                            while (orderedCursor.moveToNext()) {
                                val sid = orderedCursor.getString(0).orEmpty().trim()
                                if (sid.isEmpty()) continue
                                val dataStr = orderedCursor.getString(1).orEmpty()
                                msgCounts[sid] = (msgCounts[sid] ?: 0) + 1
                                if (sid !in firstUserPromptBySession) {
                                    val obj = runCatching { JSONObject(dataStr) }.getOrNull()
                                    val role = obj?.optString("role", "")?.lowercase().orEmpty()
                                    if (role == "user") {
                                        val text = extractOpenCodeTextFromJson(obj)
                                        if (text.isNotBlank()) {
                                            firstUserPromptBySession[sid] = text
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        db.rawQuery("SELECT session_id, COUNT(*) FROM message GROUP BY session_id", null)?.use { cursor ->
                            while (cursor.moveToNext()) {
                                val sid = cursor.getString(0).orEmpty().trim()
                                if (sid.isNotEmpty()) {
                                    msgCounts[sid] = cursor.getInt(1)
                                }
                            }
                        }
                    }
                }
            }

            // If message.data didn't inline user text, grab first user text part from `part` table
            val partCols = getTableColumns(db, "part")
            if ("session_id" in partCols && "data" in partCols && "message_id" in partCols) {
                runCatching {
                    val userMsgIds = mutableMapOf<String, String>()
                    if ("session_id" in msgCols && "id" in msgCols && "data" in msgCols) {
                        val order = if ("time_created" in msgCols) "ORDER BY time_created ASC, id ASC" else "ORDER BY id ASC"
                        db.rawQuery("SELECT id, session_id, data FROM message $order", null)?.use { mc ->
                            while (mc.moveToNext()) {
                                val mid = mc.getString(0).orEmpty().trim()
                                val sid = mc.getString(1).orEmpty().trim()
                                if (sid.isEmpty() || mid.isEmpty() || sid in firstUserPromptBySession || sid in userMsgIds) continue
                                val role = runCatching { JSONObject(mc.getString(2).orEmpty()).optString("role", "") }.getOrNull()?.lowercase().orEmpty()
                                if (role == "user") {
                                    userMsgIds[sid] = mid
                                }
                            }
                        }
                    }
                    for ((sid, mid) in userMsgIds) {
                        val partOrder = if ("time_created" in partCols) "ORDER BY time_created ASC, id ASC" else "ORDER BY id ASC"
                        db.rawQuery("SELECT data FROM part WHERE message_id = ? $partOrder", arrayOf(mid))?.use { pc ->
                            while (pc.moveToNext()) {
                                val pObj = runCatching { JSONObject(pc.getString(0).orEmpty()) }.getOrNull() ?: continue
                                if (pObj.optString("type", "").lowercase() == "text") {
                                    val txt = pObj.optString("text", "").trim()
                                    if (txt.isNotEmpty()) {
                                        firstUserPromptBySession[sid] = txt
                                        break
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val selectCols = buildList {
                add("id")
                if ("title" in sessionCols) add("title")
                if ("parent_id" in sessionCols) add("parent_id")
                if ("time_updated" in sessionCols) add("time_updated")
                if ("time_created" in sessionCols) add("time_created")
                if ("time_archived" in sessionCols) add("time_archived")
            }
            val items = mutableListOf<ConversationItem>()
            val orderClause = when {
                "time_updated" in sessionCols -> "ORDER BY time_updated DESC"
                "time_created" in sessionCols -> "ORDER BY time_created DESC"
                else -> ""
            }
            db.rawQuery("SELECT ${selectCols.joinToString(", ")} FROM session $orderClause", null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex("id")
                val titleIdx = cursor.getColumnIndex("title")
                val parentIdx = cursor.getColumnIndex("parent_id")
                val updatedIdx = cursor.getColumnIndex("time_updated")
                val createdIdx = cursor.getColumnIndex("time_created")
                val archivedIdx = cursor.getColumnIndex("time_archived")
                while (cursor.moveToNext()) {
                    val sid = if (idIdx >= 0) cursor.getString(idIdx).orEmpty().trim() else ""
                    if (!isValidConversationId(sid)) continue
                    val parentId = if (parentIdx >= 0) cursor.getString(parentIdx).orEmpty().trim() else ""
                    if (parentId.isNotEmpty()) continue
                    val archivedAt = if (archivedIdx >= 0 && !cursor.isNull(archivedIdx)) cursor.getLong(archivedIdx) else 0L
                    if (archivedAt > 0L) continue

                    val dbTitle = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty().trim() else ""
                    val rawUpdated = if (updatedIdx >= 0 && !cursor.isNull(updatedIdx)) cursor.getLong(updatedIdx) else 0L
                    val rawCreated = if (createdIdx >= 0 && !cursor.isNull(createdIdx)) cursor.getLong(createdIdx) else 0L
                    val lastMod = normalizeEpochMillis(if (rawUpdated > 0L) rawUpdated else rawCreated)
                        .let { if (it > 0L) it else dbFile.lastModified() }
                    val firstPrompt = firstUserPromptBySession[sid].orEmpty()
                    val turnCount = msgCounts[sid] ?: 0
                    val title = truncateTitle(
                        when {
                            dbTitle.isNotEmpty() -> dbTitle
                            firstPrompt.isNotBlank() -> firstPrompt
                            else -> "OpenCode ${sid.take(8)}"
                        }
                    )
                    items.add(
                        ConversationItem(
                            id = sid,
                            title = title,
                            lastModified = lastMod,
                            relativeTime = relativeTimeFormatter(lastMod),
                            turnCount = turnCount,
                            firstUserPrompt = firstPrompt,
                            transcriptPath = dbFile.absolutePath,
                            engine = EngineType.OPENCODE
                        )
                    )
                }
            }
            items
        }.orEmpty()
    }

    private fun readOpenCodeDbMessages(dbFile: File, sessionId: String): List<ChatMessage> {
        return withOpenCodeDbSnapshot(dbFile, context.cacheDir) { db ->
            val msgCols = getTableColumns(db, "message")
            if ("id" !in msgCols || "session_id" !in msgCols || "data" !in msgCols) {
                return@withOpenCodeDbSnapshot emptyList()
            }
            val partCols = getTableColumns(db, "part")
            val hasPartsTable = "id" in partCols && "message_id" in partCols && "data" in partCols

            val partsByMsgId = mutableMapOf<String, MutableList<JSONObject>>()
            if (hasPartsTable && "session_id" in partCols) {
                val pOrder = if ("time_created" in partCols) "ORDER BY time_created ASC, id ASC" else "ORDER BY id ASC"
                runCatching {
                    db.rawQuery(
                        "SELECT message_id, data FROM part WHERE session_id = ? $pOrder",
                        arrayOf(sessionId)
                    )?.use { pc ->
                        while (pc.moveToNext()) {
                            val mid = pc.getString(0).orEmpty().trim()
                            val pObj = runCatching { JSONObject(pc.getString(1).orEmpty()) }.getOrNull() ?: continue
                            if (mid.isNotEmpty()) {
                                partsByMsgId.getOrPut(mid) { mutableListOf() }.add(pObj)
                            }
                        }
                    }
                }
            }

            val mOrder = if ("time_created" in msgCols) "ORDER BY time_created ASC, id ASC" else "ORDER BY id ASC"
            val hasTimeCreated = "time_created" in msgCols
            val selectSql = if (hasTimeCreated) {
                "SELECT id, data, time_created FROM message WHERE session_id = ? $mOrder"
            } else {
                "SELECT id, data FROM message WHERE session_id = ? $mOrder"
            }

            val rawMessages = mutableListOf<Triple<String, JSONObject, Long>>()
            runCatching {
                db.rawQuery(selectSql, arrayOf(sessionId))?.use { mc ->
                    while (mc.moveToNext()) {
                        val mid = mc.getString(0).orEmpty().trim()
                        val mObj = runCatching { JSONObject(mc.getString(1).orEmpty()) }.getOrNull() ?: continue
                        val ts = if (hasTimeCreated && !mc.isNull(2)) normalizeEpochMillis(mc.getLong(2)) else 0L
                        rawMessages.add(Triple(mid, mObj, ts))
                    }
                }
            }

            if (hasPartsTable && "session_id" !in partCols) {
                val pOrder = if ("time_created" in partCols) "ORDER BY time_created ASC, id ASC" else "ORDER BY id ASC"
                for ((mid, _, _) in rawMessages) {
                    if (mid.isEmpty()) continue
                    runCatching {
                        db.rawQuery("SELECT data FROM part WHERE message_id = ? $pOrder", arrayOf(mid))?.use { pc ->
                            while (pc.moveToNext()) {
                                val pObj = runCatching { JSONObject(pc.getString(0).orEmpty()) }.getOrNull() ?: continue
                                partsByMsgId.getOrPut(mid) { mutableListOf() }.add(pObj)
                            }
                        }
                    }
                }
            }

            buildOpenCodeMessagesFromParts(rawMessages, partsByMsgId)
        }.orEmpty()
    }

    /**
     * Validates [conversationId] against traversal / path separator injection and
     * verifies canonical containment strictly inside [brainDir].
     */
    private fun resolveConversationDir(conversationId: String): File? {
        if (!isValidConversationId(conversationId)) return null
        return try {
            val canonicalBrain = brainDir.canonicalFile
            val dir = File(brainDir, conversationId)
            if (Files.isSymbolicLink(dir.toPath())) {
                return null
            }
            val canonicalDir = dir.canonicalFile
            val brainPath = canonicalBrain.toPath()
            val dirPath = canonicalDir.toPath()
            if (!dirPath.startsWith(brainPath) || canonicalDir == canonicalBrain || canonicalDir.parentFile != canonicalBrain) {
                return null
            }
            canonicalDir
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts a conversation transcript into formatted Markdown text for export or sharing.
     */
    suspend fun exportTranscriptMarkdown(
        conversationId: String,
        engine: EngineType? = null
    ): String = withContext(Dispatchers.IO) {
        val resolvedEngine = engine ?: resolveConversationEngine(conversationId) ?: EngineType.AGY
        if (resolvedEngine.isExternalCli) {
            val messages = loadConversationMessages(conversationId, resolvedEngine)
            if (messages.isEmpty()) {
                return@withContext "# Conversation $conversationId\n\nNo transcript found."
            }
            return@withContext formatMessagesAsMarkdown(
                conversationId = conversationId,
                engine = resolvedEngine,
                messages = messages
            )
        }

        val dir = resolveConversationDir(conversationId)
            ?: return@withContext "# Conversation\n\nNo transcript found."
        val transcriptFile = resolveTranscriptFile(dir)
            ?: return@withContext "# Conversation $conversationId\n\nNo transcript found."

        val sb = StringBuilder()
        sb.append("# Android Workspace Conversation Transcript\n")
        sb.append("**ID:** `$conversationId`  \n")
        sb.append("**Exported:** ${java.util.Date()}\n\n---\n\n")

        try {
            transcriptFile.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    try {
                        val obj = JSONObject(line)
                        val type = obj.optString("type")
                        val content = obj.optString("content")

                        when (type) {
                            "USER_INPUT" -> {
                                sb.append("### 👤 User\n\n")
                                sb.append(cleanUserPrompt(content))
                                sb.append("\n\n---\n\n")
                            }
                            "PLANNER_RESPONSE" -> {
                                sb.append("### 🤖 Android Workspace Agent\n\n")
                                sb.append(content.trim())
                                sb.append("\n\n---\n\n")
                            }
                        }
                    } catch (_: Exception) {
                        continue
                    }
                }
            }
        } catch (e: Exception) {
            sb.append("\n\n*Error reading full transcript: ${e.message}*")
        }

        sb.toString()
    }

    /**
     * Loads historical messages from disk for a specific conversation across any engine.
     */
    suspend fun loadConversationMessages(
        conversationId: String,
        engine: EngineType? = null
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (!isValidConversationId(conversationId)) return@withContext emptyList()
        val resolvedEngine = engine ?: resolveConversationEngine(conversationId) ?: EngineType.AGY
        when (resolvedEngine) {
            EngineType.AGY -> {
                val dir = resolveConversationDir(conversationId) ?: return@withContext emptyList()
                val transcriptFile = resolveTranscriptFile(dir) ?: return@withContext emptyList()
                parseTranscriptMessages(transcriptFile)
            }
            EngineType.OPENCODE -> {
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.OPENCODE, conversationId)
                val mirrorMessages = if (mirrorFile?.exists() == true) parseExternalTranscriptMessages(mirrorFile) else emptyList()
                val dbMessages = readOpenCodeDbMessages(openCodeDbFile, conversationId)
                val legacyMessages = if (dbMessages.isEmpty()) {
                    loadOpenCodeLegacyMessages(openCodeStorageDir, openCodeProjectDir, conversationId)
                } else {
                    emptyList()
                }
                val nativeMessages = if (dbMessages.isNotEmpty()) dbMessages else legacyMessages
                if (mirrorMessages.size >= nativeMessages.size && mirrorMessages.isNotEmpty()) {
                    mirrorMessages
                } else {
                    nativeMessages.ifEmpty { mirrorMessages }
                }
            }
            EngineType.CODEX -> {
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.CODEX, conversationId)
                val mirrorMessages = if (mirrorFile?.exists() == true) parseExternalTranscriptMessages(mirrorFile) else emptyList()
                val rolloutFile = findCodexRolloutFile(codexSessionsDir, conversationId)
                val nativeMessages = if (rolloutFile != null) parseCodexRolloutMessages(rolloutFile) else emptyList()
                if (mirrorMessages.size >= nativeMessages.size && mirrorMessages.isNotEmpty()) {
                    mirrorMessages
                } else {
                    nativeMessages.ifEmpty { mirrorMessages }
                }
            }
            EngineType.COPILOT -> {
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.COPILOT, conversationId)
                if (mirrorFile?.exists() == true) parseExternalTranscriptMessages(mirrorFile) else emptyList()
            }
        }
    }

    /**
     * Returns (byteLength, lastModifiedMs) for the conversation's transcript file, or null if absent.
     */
    suspend fun getTranscriptFingerprint(conversationId: String): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(conversationId) ?: return@withContext null
        val transcriptFile = resolveTranscriptFile(dir) ?: return@withContext null
        transcriptFile.length() to transcriptFile.lastModified()
    }

    /**
     * Finds the most recently updated conversation directory whose transcript was modified at or after [sinceMs].
     */
    suspend fun findLatestConversationIdSince(sinceMs: Long): String? = withContext(Dispatchers.IO) {
        if (!brainDir.exists() || !brainDir.isDirectory) return@withContext null
        val dirs = brainDir.listFiles()?.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
            ?: return@withContext null
        var bestId: String? = null
        var bestModified = sinceMs - 1L
        for (dir in dirs) {
            val transcript = resolveTranscriptFile(dir) ?: continue
            val modified = transcript.lastModified()
            if (modified > bestModified) {
                bestModified = modified
                bestId = dir.name
            }
        }
        bestId
    }

    /**
     * Recursively deletes a conversation and its artifacts from disk.
     * For OpenCode/Codex native records that may live inside a CLI-managed SQLite DB,
     * also records a tombstone so the deleted session does not reappear.
     */
    suspend fun deleteConversation(
        conversationId: String,
        engine: EngineType? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isValidConversationId(conversationId)) return@withContext false
        val trimmed = conversationId.trim()
        val resolvedEngine = engine ?: resolveConversationEngine(trimmed) ?: EngineType.AGY
        when (resolvedEngine) {
            EngineType.AGY -> {
                val dir = resolveConversationDir(trimmed) ?: return@withContext false
                if (dir.exists()) dir.deleteRecursively() else false
            }
            EngineType.OPENCODE -> {
                var removed = false
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.OPENCODE, trimmed)
                if (mirrorFile?.exists() == true) {
                    removed = mirrorFile.delete() || removed
                }
                val legacyFile = findOpenCodeLegacySessionFile(openCodeStorageDir, openCodeProjectDir, trimmed)
                if (legacyFile != null && legacyFile.exists()) {
                    removed = legacyFile.delete() || removed
                }
                val existedInDb = hasOpenCodeSessionOnDisk(trimmed)
                addTombstone(tombstonesFile, EngineType.OPENCODE, trimmed)
                removed || existedInDb
            }
            EngineType.CODEX -> {
                var removed = false
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.CODEX, trimmed)
                if (mirrorFile?.exists() == true) {
                    removed = mirrorFile.delete() || removed
                }
                val rolloutFile = findCodexRolloutFile(codexSessionsDir, trimmed)
                val hadRollout = rolloutFile != null && rolloutFile.exists()
                if (hadRollout) {
                    removed = rolloutFile!!.delete() || removed
                }
                addTombstone(tombstonesFile, EngineType.CODEX, trimmed)
                removed || hadRollout
            }
            EngineType.COPILOT -> {
                var removed = false
                val mirrorFile = resolveExternalTranscriptFile(externalHistoryDir, EngineType.COPILOT, trimmed)
                if (mirrorFile?.exists() == true) {
                    removed = mirrorFile.delete() || removed
                }
                addTombstone(tombstonesFile, EngineType.COPILOT, trimmed)
                removed
            }
        }
    }

    /**
     * Computes total storage size occupied by conversation transcripts and scratch data.
     */
    suspend fun getStorageUsageBytes(): Long = withContext(Dispatchers.IO) {
        var total = 0L
        if (brainDir.exists()) {
            total += brainDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        if (externalHistoryDir.exists()) {
            total += externalHistoryDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        total
    }

    companion object {
        private const val MAX_CONVERSATION_ID_LEN = 256
        private const val MAX_OPENCODE_DB_SNAPSHOT_BYTES = 64L * 1024L * 1024L
        private const val MAX_SCAN_DEPTH = 6
        private val SAFE_CONVERSATION_ID_REGEX = Regex("^[A-Za-z0-9._-]+$")
        private val CODEX_UUID_REGEX = Regex(
            """([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"""
        )

        internal fun isValidConversationId(conversationId: String): Boolean {
            if (conversationId.isBlank()) return false
            val trimmed = conversationId.trim()
            if (trimmed != conversationId) return false
            if (trimmed.isEmpty() || trimmed.length > MAX_CONVERSATION_ID_LEN) return false
            if (trimmed == "." || trimmed == ".." || trimmed.startsWith("-") || trimmed.contains("..")) return false
            return SAFE_CONVERSATION_ID_REGEX.matches(trimmed)
        }

        private fun truncateTitle(raw: String): String {
            val singleLine = raw.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
                .ifEmpty { raw.trim() }
            return if (singleLine.length > 60) singleLine.take(57) + "..." else singleLine
        }

        private fun normalizeEpochMillis(raw: Long): Long {
            if (raw <= 0L) return 0L
            return if (raw < 10_000_000_000L) raw * 1000L else raw
        }

        private fun tombstoneKey(engine: EngineType, id: String): String = "${engine.id}:$id"

        internal fun loadTombstones(file: File): Set<String> {
            if (!file.exists() || !file.isFile) return emptySet()
            return runCatching {
                val arr = JSONArray(file.readText())
                buildSet {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            }.getOrDefault(emptySet())
        }

        private fun saveTombstones(file: File, keys: Set<String>) {
            runCatching {
                file.parentFile?.mkdirs()
                val arr = JSONArray()
                keys.sorted().forEach { arr.put(it) }
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(arr.toString())
                    tmp.delete()
                }
            }
        }

        internal fun addTombstone(file: File, engine: EngineType, id: String) {
            val updated = loadTombstones(file) + tombstoneKey(engine, id)
            saveTombstones(file, updated)
        }

        internal fun removeTombstone(file: File, engine: EngineType, id: String) {
            val existing = loadTombstones(file)
            val key = tombstoneKey(engine, id)
            if (key in existing) {
                saveTombstones(file, existing - key)
            }
        }

        private fun isTombstoned(tombstones: Set<String>, engine: EngineType, id: String): Boolean {
            return tombstoneKey(engine, id) in tombstones
        }

        internal fun mergeConversationLists(
            nativeItems: List<ConversationItem>,
            mirrorItems: List<ConversationItem>,
            engine: EngineType,
            tombstones: Set<String>
        ): List<ConversationItem> {
            val merged = linkedMapOf<String, ConversationItem>()
            for (item in nativeItems + mirrorItems) {
                if (isTombstoned(tombstones, engine, item.id)) continue
                val existing = merged[item.id]
                if (existing == null) {
                    merged[item.id] = item.copy(engine = engine)
                } else {
                    val newestMod = maxOf(existing.lastModified, item.lastModified)
                    val bestTurns = maxOf(existing.turnCount, item.turnCount)
                    val existingIsFallback = existing.title.startsWith("OpenCode ") ||
                        existing.title.startsWith("Codex ") ||
                        existing.title.startsWith("Conversation ")
                    val itemIsFallback = item.title.startsWith("OpenCode ") ||
                        item.title.startsWith("Codex ") ||
                        item.title.startsWith("Conversation ")
                    val bestTitle = when {
                        !itemIsFallback && existingIsFallback -> item.title
                        itemIsFallback && !existingIsFallback -> existing.title
                        item.lastModified >= existing.lastModified -> item.title
                        else -> existing.title
                    }
                    val bestPrompt = item.firstUserPrompt.ifBlank { existing.firstUserPrompt }
                    val bestRel = if (item.lastModified >= existing.lastModified) item.relativeTime else existing.relativeTime
                    val bestPath = if (item.lastModified >= existing.lastModified) item.transcriptPath else existing.transcriptPath
                    merged[item.id] = existing.copy(
                        title = bestTitle,
                        lastModified = newestMod,
                        relativeTime = bestRel.ifBlank { existing.relativeTime },
                        turnCount = bestTurns,
                        firstUserPrompt = bestPrompt,
                        transcriptPath = bestPath,
                        engine = engine
                    )
                }
            }
            return merged.values.sortedByDescending { it.lastModified }
        }

        private fun resolveExternalTranscriptFile(
            rootDir: File,
            engine: EngineType,
            conversationId: String
        ): File? {
            if (!engine.isExternalCli || !isValidConversationId(conversationId)) return null
            return try {
                val engineDir = File(rootDir, engine.id)
                val target = File(engineDir, "${conversationId.trim()}.jsonl")
                if (Files.isSymbolicLink(target.toPath())) return null
                val canonicalDir = engineDir.canonicalFile.toPath()
                val canonicalTarget = target.canonicalFile
                if (!canonicalTarget.toPath().startsWith(canonicalDir) || canonicalTarget.parentFile != engineDir.canonicalFile) {
                    return null
                }
                canonicalTarget
            } catch (_: Exception) {
                null
            }
        }

        internal fun saveExternalTranscript(
            rootDir: File,
            engine: EngineType,
            conversationId: String,
            messages: List<ChatMessage>,
            titleOverride: String? = null,
            model: String? = null,
            nowMs: Long = System.currentTimeMillis()
        ): Boolean {
            if (!engine.isExternalCli || !isValidConversationId(conversationId)) return false
            val persistable = messages.filter {
                it is ChatMessage.User || it is ChatMessage.Agent || it is ChatMessage.Tool
            }
            val turnCount = persistable.count { it is ChatMessage.User || it is ChatMessage.Agent }
            if (turnCount == 0) return false

            val targetFile = resolveExternalTranscriptFile(rootDir, engine, conversationId) ?: return false
            targetFile.parentFile?.mkdirs()

            val existingMeta = if (targetFile.exists()) readExternalMeta(targetFile) else null
            val firstPrompt = persistable
                .filterIsInstance<ChatMessage.User>()
                .firstOrNull { it.content.isNotBlank() }
                ?.content
                ?.trim()
                .orEmpty()
                .ifBlank { existingMeta?.optString("first_prompt", "").orEmpty() }
            val resolvedTitle = truncateTitle(
                when {
                    !titleOverride.isNullOrBlank() -> titleOverride
                    !existingMeta?.optString("title", "").isNullOrBlank() -> existingMeta!!.optString("title")
                    firstPrompt.isNotBlank() -> firstPrompt
                    else -> "${engine.displayName} ${conversationId.trim().take(8)}"
                }
            )
            val createdAt = existingMeta?.optLong("created_at", 0L)?.takeIf { it > 0L } ?: nowMs

            val sb = StringBuilder()
            val meta = JSONObject().apply {
                put("type", "META")
                put("engine", engine.id)
                put("id", conversationId.trim())
                put("title", resolvedTitle)
                put("created_at", createdAt)
                put("updated_at", nowMs)
                put("turn_count", turnCount)
                put("first_prompt", firstPrompt)
                if (!model.isNullOrBlank()) put("model", model)
            }
            sb.append(meta.toString()).append('\n')

            for (msg in persistable) {
                val obj = JSONObject()
                when (msg) {
                    is ChatMessage.User -> {
                        obj.put("type", "USER_INPUT")
                        obj.put("id", msg.id)
                        obj.put("timestamp", msg.timestamp)
                        obj.put("content", msg.content)
                    }
                    is ChatMessage.Agent -> {
                        obj.put("type", "PLANNER_RESPONSE")
                        obj.put("id", msg.id)
                        obj.put("timestamp", msg.timestamp)
                        obj.put("content", msg.content)
                        if (!msg.thinking.isNullOrBlank()) obj.put("thinking", msg.thinking)
                        if (!msg.modelTier.isNullOrBlank()) obj.put("model", msg.modelTier)
                        if (msg.durationSeconds > 0.0) obj.put("duration", msg.durationSeconds)
                        msg.usage?.let { u ->
                            obj.put("usage", JSONObject().apply {
                                put("input", u.inputTokens)
                                put("output", u.outputTokens)
                                put("thinking", u.thinkingTokens)
                                put("total", u.totalTokens)
                            })
                        }
                    }
                    is ChatMessage.Tool -> {
                        val tc = msg.toolCall
                        obj.put("type", "TOOL_CALL")
                        obj.put("id", msg.id)
                        obj.put("timestamp", msg.timestamp)
                        obj.put("step_index", tc.stepIndex)
                        obj.put("tool_name", tc.toolName)
                        obj.put("params", tc.parametersJson)
                        obj.put("output", tc.output)
                        obj.put("duration", tc.durationSeconds)
                        obj.put("is_error", tc.isError)
                    }
                    else -> continue
                }
                sb.append(obj.toString()).append('\n')
            }

            return try {
                val tmp = File(targetFile.parentFile, "${targetFile.name}.${System.nanoTime()}.tmp")
                tmp.writeText(sb.toString())
                if (!tmp.renameTo(targetFile)) {
                    targetFile.writeText(sb.toString())
                    tmp.delete()
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun readExternalMeta(file: File): JSONObject? {
            return runCatching {
                file.bufferedReader().use { reader ->
                    val first = reader.readLine()?.trim().orEmpty()
                    if (first.startsWith("{")) {
                        val obj = JSONObject(first)
                        if (obj.optString("type") == "META") obj else null
                    } else null
                }
            }.getOrNull()
        }

        internal fun loadExternalConversationsFromDir(
            rootDir: File,
            engine: EngineType,
            relativeTimeFormatter: (Long) -> String = { "" }
        ): List<ConversationItem> {
            val engineDir = File(rootDir, engine.id)
            if (!engineDir.exists() || !engineDir.isDirectory) return emptyList()
            val files = engineDir.listFiles { f ->
                f.isFile && f.extension.equals("jsonl", ignoreCase = true) && !Files.isSymbolicLink(f.toPath())
            } ?: return emptyList()

            val items = mutableListOf<ConversationItem>()
            for (file in files) {
                val convId = file.nameWithoutExtension.trim()
                if (!isValidConversationId(convId)) continue
                val meta = readExternalMeta(file)
                val metaTitle = meta?.optString("title", "")?.trim().orEmpty()
                val firstPrompt = meta?.optString("first_prompt", "")?.trim().orEmpty()
                val turnCount = meta?.optInt("turn_count", 0) ?: 0
                val updatedAt = meta?.optLong("updated_at", 0L)?.takeIf { it > 0L } ?: file.lastModified()
                if (turnCount <= 0 && meta == null) continue
                val title = truncateTitle(
                    when {
                        metaTitle.isNotEmpty() -> metaTitle
                        firstPrompt.isNotEmpty() -> firstPrompt
                        else -> "${engine.displayName} ${convId.take(8)}"
                    }
                )
                items.add(
                    ConversationItem(
                        id = convId,
                        title = title,
                        lastModified = updatedAt,
                        relativeTime = relativeTimeFormatter(updatedAt),
                        turnCount = turnCount,
                        firstUserPrompt = firstPrompt,
                        transcriptPath = file.absolutePath,
                        engine = engine
                    )
                )
            }
            return items.sortedByDescending { it.lastModified }
        }

        internal fun parseExternalTranscriptMessages(file: File): List<ChatMessage> {
            if (!file.exists() || !file.isFile || file.length() == 0L) return emptyList()
            val messages = mutableListOf<ChatMessage>()
            val usedIds = HashSet<String>()
            fun uniqueId(base: String): String {
                if (usedIds.add(base)) return base
                var i = 2
                while (!usedIds.add("$base-$i")) i++
                return "$base-$i"
            }

            runCatching {
                file.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank()) continue
                        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        val type = obj.optString("type")
                        val ts = obj.optLong("timestamp", System.currentTimeMillis())
                        when (type) {
                            "USER_INPUT" -> {
                                val content = obj.optString("content")
                                if (content.isNotBlank()) {
                                    messages.add(
                                        ChatMessage.User(
                                            id = uniqueId(obj.optString("id").ifBlank { "user-${messages.size}" }),
                                            timestamp = ts,
                                            content = content
                                        )
                                    )
                                }
                            }
                            "PLANNER_RESPONSE" -> {
                                val content = obj.optString("content")
                                val thinking = obj.optString("thinking").ifBlank { null }
                                if (content.isNotBlank() || !thinking.isNullOrBlank()) {
                                    val usageObj = obj.optJSONObject("usage")
                                    val usage = usageObj?.let {
                                        TokenUsage(
                                            inputTokens = it.optInt("input", 0),
                                            outputTokens = it.optInt("output", 0),
                                            thinkingTokens = it.optInt("thinking", 0),
                                            totalTokens = it.optInt("total", 0)
                                        )
                                    }
                                    messages.add(
                                        ChatMessage.Agent(
                                            id = uniqueId(obj.optString("id").ifBlank { "agent-${messages.size}" }),
                                            timestamp = ts,
                                            content = content,
                                            isStreaming = false,
                                            durationSeconds = obj.optDouble("duration", 0.0).let { if (it.isNaN()) 0.0 else it },
                                            usage = usage,
                                            modelTier = obj.optString("model").ifBlank { null },
                                            thinking = thinking,
                                            isThinking = false
                                        )
                                    )
                                }
                            }
                            "TOOL_CALL" -> {
                                val toolName = obj.optString("tool_name", "tool")
                                messages.add(
                                    ChatMessage.Tool(
                                        id = uniqueId(obj.optString("id").ifBlank { "tool-${messages.size}" }),
                                        timestamp = ts,
                                        toolCall = ToolCall(
                                            stepIndex = obj.optInt("step_index", messages.size),
                                            toolName = toolName,
                                            parametersJson = obj.optString("params", ""),
                                            output = obj.optString("output", ""),
                                            isExecuting = false,
                                            durationSeconds = obj.optDouble("duration", 0.0).let { if (it.isNaN()) 0.0 else it },
                                            isError = obj.optBoolean("is_error", false)
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
            }
            return messages
        }

        internal fun findCodexRolloutFile(sessionsDir: File, threadId: String): File? {
            if (!sessionsDir.exists() || !sessionsDir.isDirectory || !isValidConversationId(threadId)) return null
            var match: File? = null
            var matchTime = -1L
            for (file in listJsonlFiles(sessionsDir, MAX_SCAN_DEPTH)) {
                val id = extractCodexThreadId(file) ?: continue
                if (id == threadId && file.lastModified() >= matchTime) {
                    match = file
                    matchTime = file.lastModified()
                }
            }
            return match
        }

        private fun listJsonlFiles(dir: File, maxDepth: Int): List<File> {
            val result = mutableListOf<File>()
            fun walk(current: File, depth: Int) {
                if (depth > maxDepth || !current.isDirectory || Files.isSymbolicLink(current.toPath())) return
                val children = current.listFiles() ?: return
                for (child in children) {
                    if (Files.isSymbolicLink(child.toPath())) continue
                    if (child.isDirectory) {
                        walk(child, depth + 1)
                    } else if (child.isFile && child.extension.equals("jsonl", ignoreCase = true) && child.length() > 0L) {
                        result.add(child)
                    }
                }
            }
            walk(dir, 0)
            return result
        }

        private fun extractCodexThreadId(file: File): String? {
            runCatching {
                file.bufferedReader().useLines { lines ->
                    for (line in lines.take(5)) {
                        if (line.isBlank()) continue
                        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        if (obj.optString("type") == "session_meta") {
                            val id = obj.optJSONObject("payload")?.optString("id", "")?.trim().orEmpty()
                            if (isValidConversationId(id)) return id
                        }
                    }
                }
            }
            val uuidMatch = CODEX_UUID_REGEX.findAll(file.nameWithoutExtension).lastOrNull()?.value
            return uuidMatch?.takeIf { isValidConversationId(it) }
        }

        private fun isCodexBoilerplateBlock(text: String): Boolean {
            val t = text.trim()
            return t.isEmpty() ||
                t.startsWith("<environment_context>", ignoreCase = true) ||
                t.startsWith("<permissions instructions>", ignoreCase = true) ||
                t.startsWith("<user_instructions>", ignoreCase = true) ||
                t.startsWith("<INSTRUCTIONS>", ignoreCase = true) ||
                t.startsWith("<collaboration_mode>", ignoreCase = true) ||
                t.startsWith("# AGENTS.md", ignoreCase = true)
        }

        private fun parseIsoOrEpochMillis(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            raw.toLongOrNull()?.let { return normalizeEpochMillis(it) }
            return runCatching { Instant.parse(raw.trim()).toEpochMilli() }.getOrDefault(0L)
        }

        private fun appendDedupedMessage(list: MutableList<ChatMessage>, msg: ChatMessage) {
            val prev = list.lastOrNull()
            if (prev is ChatMessage.User && msg is ChatMessage.User && prev.content.trim() == msg.content.trim()) {
                return
            }
            if (prev is ChatMessage.Agent && msg is ChatMessage.Agent && prev.content.trim() == msg.content.trim()) {
                return
            }
            list.add(msg)
        }

        internal fun parseCodexRolloutMessages(rolloutFile: File): List<ChatMessage> {
            if (!rolloutFile.exists() || !rolloutFile.isFile || rolloutFile.length() == 0L) return emptyList()
            val messages = mutableListOf<ChatMessage>()
            val toolIndexByCallId = mutableMapOf<String, Int>()
            val usedIds = HashSet<String>()
            fun uniqueId(base: String): String {
                if (usedIds.add(base)) return base
                var i = 2
                while (!usedIds.add("$base-$i")) i++
                return "$base-$i"
            }

            runCatching {
                rolloutFile.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank()) continue
                        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        val type = obj.optString("type")
                        val payload = obj.optJSONObject("payload") ?: continue
                        val ts = parseIsoOrEpochMillis(obj.optString("timestamp", ""))
                            .let { if (it > 0L) it else rolloutFile.lastModified() }

                        when (type) {
                            "event_msg" -> {
                                when (payload.optString("type")) {
                                    "user_message" -> {
                                        val text = payload.optString("message", "")
                                            .ifBlank { payload.optString("text", "") }
                                            .trim()
                                        if (text.isNotEmpty() && !isCodexBoilerplateBlock(text)) {
                                            appendDedupedMessage(
                                                messages,
                                                ChatMessage.User(
                                                    id = uniqueId("codex-user-${messages.size}"),
                                                    timestamp = ts,
                                                    content = text
                                                )
                                            )
                                        }
                                    }
                                    "agent_message" -> {
                                        val text = payload.optString("message", "")
                                            .ifBlank { payload.optString("text", "") }
                                            .trim()
                                        if (text.isNotEmpty()) {
                                            appendDedupedMessage(
                                                messages,
                                                ChatMessage.Agent(
                                                    id = uniqueId("codex-agent-${messages.size}"),
                                                    timestamp = ts,
                                                    content = text,
                                                    isStreaming = false
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            "response_item" -> {
                                when (payload.optString("type")) {
                                    "message" -> {
                                        val role = payload.optString("role", "").lowercase()
                                        val contentArr = payload.optJSONArray("content")
                                        val parts = mutableListOf<String>()
                                        if (contentArr != null) {
                                            for (i in 0 until contentArr.length()) {
                                                val item = contentArr.optJSONObject(i) ?: continue
                                                val itemType = item.optString("type", "").lowercase()
                                                if (itemType == "input_text" || itemType == "output_text" || itemType == "text") {
                                                    val txt = item.optString("text", "").trim()
                                                    if (txt.isNotEmpty() && !(role == "user" && isCodexBoilerplateBlock(txt))) {
                                                        parts.add(txt)
                                                    }
                                                }
                                            }
                                        }
                                        val combined = parts.joinToString("\n\n").trim()
                                        if (combined.isNotEmpty()) {
                                            if (role == "user") {
                                                appendDedupedMessage(
                                                    messages,
                                                    ChatMessage.User(
                                                        id = uniqueId("codex-user-${messages.size}"),
                                                        timestamp = ts,
                                                        content = combined
                                                    )
                                                )
                                            } else if (role == "assistant") {
                                                appendDedupedMessage(
                                                    messages,
                                                    ChatMessage.Agent(
                                                        id = uniqueId("codex-agent-${messages.size}"),
                                                        timestamp = ts,
                                                        content = combined,
                                                        isStreaming = false
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    "function_call" -> {
                                        val name = payload.optString("name", "tool")
                                        val args = payload.optString("arguments", "")
                                        val callId = payload.optString("call_id", "")
                                        val stepIdx = messages.count { it is ChatMessage.Tool } + 1
                                        val idx = messages.size
                                        messages.add(
                                            ChatMessage.Tool(
                                                id = uniqueId("codex-tool-$stepIdx"),
                                                timestamp = ts,
                                                toolCall = ToolCall(
                                                    stepIndex = stepIdx,
                                                    toolName = name,
                                                    parametersJson = args,
                                                    output = "",
                                                    isExecuting = false,
                                                    durationSeconds = 0.0,
                                                    isError = false
                                                )
                                            )
                                        )
                                        if (callId.isNotBlank()) {
                                            toolIndexByCallId[callId] = idx
                                        }
                                    }
                                    "function_call_output" -> {
                                        val callId = payload.optString("call_id", "")
                                        val output = payload.optString("output", "")
                                        val idx = toolIndexByCallId[callId]
                                        if (idx != null && idx in messages.indices) {
                                            val existing = messages[idx] as? ChatMessage.Tool
                                            if (existing != null) {
                                                messages[idx] = existing.copy(
                                                    toolCall = existing.toolCall.copy(output = output)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            return messages
        }

        private fun summarizeCodexRolloutFile(file: File): Triple<String?, String, Int> {
            var threadId: String? = null
            var firstPrompt = ""
            var turnCount = 0
            var lastRole = ""
            var lastText = ""
            var lineIdx = 0

            runCatching {
                file.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank()) continue
                        lineIdx++
                        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        val type = obj.optString("type")
                        val payload = obj.optJSONObject("payload") ?: continue
                        if (threadId == null && type == "session_meta" && lineIdx <= 5) {
                            val id = payload.optString("id", "").trim()
                            if (isValidConversationId(id)) threadId = id
                        }
                        when (type) {
                            "event_msg" -> {
                                when (payload.optString("type")) {
                                    "user_message" -> {
                                        val text = payload.optString("message", "")
                                            .ifBlank { payload.optString("text", "") }
                                            .trim()
                                        if (text.isNotEmpty() && !isCodexBoilerplateBlock(text)) {
                                            if (!(lastRole == "user" && lastText == text)) {
                                                turnCount++
                                                lastRole = "user"
                                                lastText = text
                                            }
                                            if (firstPrompt.isEmpty()) firstPrompt = text
                                        }
                                    }
                                    "agent_message" -> {
                                        val text = payload.optString("message", "")
                                            .ifBlank { payload.optString("text", "") }
                                            .trim()
                                        if (text.isNotEmpty() && !(lastRole == "assistant" && lastText == text)) {
                                            turnCount++
                                            lastRole = "assistant"
                                            lastText = text
                                        }
                                    }
                                }
                            }
                            "response_item" -> {
                                if (payload.optString("type") == "message") {
                                    val role = payload.optString("role", "").lowercase()
                                    if (role != "user" && role != "assistant") continue
                                    val contentArr = payload.optJSONArray("content") ?: continue
                                    val parts = mutableListOf<String>()
                                    for (i in 0 until contentArr.length()) {
                                        val item = contentArr.optJSONObject(i) ?: continue
                                        val itemType = item.optString("type", "").lowercase()
                                        if (itemType == "input_text" || itemType == "output_text" || itemType == "text") {
                                            val txt = item.optString("text", "").trim()
                                            if (txt.isNotEmpty() && !(role == "user" && isCodexBoilerplateBlock(txt))) {
                                                parts.add(txt)
                                            }
                                        }
                                    }
                                    val combined = parts.joinToString("\n\n").trim()
                                    if (combined.isNotEmpty()) {
                                        if (!(lastRole == role && lastText == combined)) {
                                            turnCount++
                                            lastRole = role
                                            lastText = combined
                                        }
                                        if (role == "user" && firstPrompt.isEmpty()) firstPrompt = combined
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (threadId == null) {
                threadId = CODEX_UUID_REGEX.findAll(file.nameWithoutExtension).lastOrNull()?.value
                    ?.takeIf { isValidConversationId(it) }
            }
            return Triple(threadId, firstPrompt, turnCount)
        }

        internal fun loadCodexConversationsFromDir(
            sessionsDir: File,
            relativeTimeFormatter: (Long) -> String = { "" }
        ): List<ConversationItem> {
            if (!sessionsDir.exists() || !sessionsDir.isDirectory) return emptyList()
            val byId = linkedMapOf<String, ConversationItem>()
            for (file in listJsonlFiles(sessionsDir, MAX_SCAN_DEPTH)) {
                val (threadId, firstPrompt, turnCount) = summarizeCodexRolloutFile(file)
                if (threadId == null || turnCount == 0) continue
                val lastMod = file.lastModified()
                val existing = byId[threadId]
                if (existing != null && existing.lastModified > lastMod) continue
                val title = truncateTitle(
                    if (firstPrompt.isNotBlank()) firstPrompt else "Codex ${threadId.take(8)}"
                )
                byId[threadId] = ConversationItem(
                    id = threadId,
                    title = title,
                    lastModified = lastMod,
                    relativeTime = relativeTimeFormatter(lastMod),
                    turnCount = turnCount,
                    firstUserPrompt = firstPrompt,
                    transcriptPath = file.absolutePath,
                    engine = EngineType.CODEX
                )
            }
            return byId.values.sortedByDescending { it.lastModified }
        }

        private fun collectOpenCodeStorageRoots(storageDir: File, projectDir: File): List<File> {
            val roots = mutableListOf<File>()
            if (storageDir.exists() && storageDir.isDirectory) {
                roots.add(storageDir)
            }
            if (projectDir.exists() && projectDir.isDirectory) {
                projectDir.listFiles { f -> f.isDirectory && !Files.isSymbolicLink(f.toPath()) }?.forEach { proj ->
                    val s = File(proj, "storage")
                    if (s.exists() && s.isDirectory) roots.add(s)
                }
            }
            return roots
        }

        private fun listJsonFiles(dir: File, maxDepth: Int): List<File> {
            val result = mutableListOf<File>()
            fun walk(current: File, depth: Int) {
                if (depth > maxDepth || !current.isDirectory || Files.isSymbolicLink(current.toPath())) return
                val children = current.listFiles() ?: return
                for (child in children) {
                    if (Files.isSymbolicLink(child.toPath())) continue
                    if (child.isDirectory) {
                        walk(child, depth + 1)
                    } else if (child.isFile && child.extension.equals("json", ignoreCase = true) && child.length() > 0L) {
                        result.add(child)
                    }
                }
            }
            walk(dir, 0)
            return result
        }

        private fun findOpenCodeLegacySessionFile(storageDir: File, projectDir: File, sessionId: String): File? {
            if (!isValidConversationId(sessionId)) return null
            for (root in collectOpenCodeStorageRoots(storageDir, projectDir)) {
                val sessionRoot = File(root, "session")
                if (!sessionRoot.isDirectory) continue
                for (file in listJsonFiles(sessionRoot, 3)) {
                    if (file.nameWithoutExtension == sessionId) return file
                    val id = runCatching { JSONObject(file.readText()).optString("id", "") }.getOrNull()
                    if (id == sessionId) return file
                }
            }
            return null
        }

        internal fun loadOpenCodeLegacyConversations(
            storageDir: File,
            projectDir: File = File(storageDir.parentFile ?: storageDir, "project"),
            relativeTimeFormatter: (Long) -> String = { "" }
        ): List<ConversationItem> {
            val items = mutableListOf<ConversationItem>()
            for (root in collectOpenCodeStorageRoots(storageDir, projectDir)) {
                val sessionRoot = File(root, "session")
                if (!sessionRoot.isDirectory) continue
                for (file in listJsonFiles(sessionRoot, 3)) {
                    val obj = runCatching { JSONObject(file.readText()) }.getOrNull() ?: continue
                    val sid = obj.optString("id", file.nameWithoutExtension).trim()
                    if (!isValidConversationId(sid)) continue
                    val parentId = obj.optString("parentID", "").ifBlank { obj.optString("parent_id", "") }.trim()
                    if (parentId.isNotEmpty()) continue
                    if (obj.optBoolean("archived", false)) continue

                    val timeObj = obj.optJSONObject("time")
                    val rawUpdated = when {
                        obj.has("time_updated") -> obj.optLong("time_updated", 0L)
                        timeObj != null && timeObj.has("updated") -> timeObj.optLong("updated", 0L)
                        obj.has("time_created") -> obj.optLong("time_created", 0L)
                        timeObj != null && timeObj.has("created") -> timeObj.optLong("created", 0L)
                        else -> 0L
                    }
                    val lastMod = normalizeEpochMillis(rawUpdated).let { if (it > 0L) it else file.lastModified() }
                    val msgDir = File(root, "message/$sid")
                    val msgFiles = if (msgDir.isDirectory) listJsonFiles(msgDir, 1) else emptyList()
                    val firstPrompt = extractFirstOpenCodeLegacyPrompt(root, msgFiles)
                    val titleRaw = obj.optString("title", "").trim()
                    val title = truncateTitle(
                        when {
                            titleRaw.isNotEmpty() -> titleRaw
                            firstPrompt.isNotBlank() -> firstPrompt
                            else -> "OpenCode ${sid.take(8)}"
                        }
                    )
                    items.add(
                        ConversationItem(
                            id = sid,
                            title = title,
                            lastModified = lastMod,
                            relativeTime = relativeTimeFormatter(lastMod),
                            turnCount = msgFiles.size,
                            firstUserPrompt = firstPrompt,
                            transcriptPath = file.absolutePath,
                            engine = EngineType.OPENCODE
                        )
                    )
                }
            }
            return items.sortedByDescending { it.lastModified }
        }

        private fun extractFirstOpenCodeLegacyPrompt(storageRoot: File, msgFiles: List<File>): String {
            val sorted = msgFiles.sortedBy { it.name }
            for (mf in sorted) {
                val mObj = runCatching { JSONObject(mf.readText()) }.getOrNull() ?: continue
                if (mObj.optString("role", "").lowercase() != "user") continue
                val inlineText = extractOpenCodeTextFromJson(mObj)
                if (inlineText.isNotBlank()) return inlineText
                val mid = mObj.optString("id", mf.nameWithoutExtension).trim()
                val partDir = File(storageRoot, "part/$mid")
                if (partDir.isDirectory) {
                    for (pf in listJsonFiles(partDir, 1).sortedBy { it.name }) {
                        val pObj = runCatching { JSONObject(pf.readText()) }.getOrNull() ?: continue
                        if (pObj.optString("type", "").lowercase() == "text") {
                            val txt = pObj.optString("text", "").trim()
                            if (txt.isNotEmpty()) return txt
                        }
                    }
                }
            }
            return ""
        }

        internal fun loadOpenCodeLegacyMessages(
            storageDir: File,
            projectDir: File = File(storageDir.parentFile ?: storageDir, "project"),
            sessionId: String
        ): List<ChatMessage> {
            if (!isValidConversationId(sessionId)) return emptyList()
            for (root in collectOpenCodeStorageRoots(storageDir, projectDir)) {
                val msgDir = File(root, "message/$sessionId")
                if (!msgDir.isDirectory) continue
                val rawMessages = mutableListOf<Triple<String, JSONObject, Long>>()
                val partsByMsgId = mutableMapOf<String, MutableList<JSONObject>>()
                for (mf in listJsonFiles(msgDir, 1)) {
                    val mObj = runCatching { JSONObject(mf.readText()) }.getOrNull() ?: continue
                    val mid = mObj.optString("id", mf.nameWithoutExtension).trim()
                    val ts = normalizeEpochMillis(
                        mObj.optJSONObject("time")?.optLong("created", 0L)
                            ?: mObj.optLong("time_created", 0L)
                    ).let { if (it > 0L) it else mf.lastModified() }
                    rawMessages.add(Triple(mid, mObj, ts))

                    val partDir = File(root, "part/$mid")
                    if (partDir.isDirectory) {
                        val partList = listJsonFiles(partDir, 1)
                            .sortedBy { it.name }
                            .mapNotNull { pf -> runCatching { JSONObject(pf.readText()) }.getOrNull() }
                        if (partList.isNotEmpty()) {
                            partsByMsgId[mid] = partList.toMutableList()
                        }
                    }
                }
                rawMessages.sortWith(compareBy<Triple<String, JSONObject, Long>>({ it.third }, { it.first }))
                return buildOpenCodeMessagesFromParts(rawMessages, partsByMsgId)
            }
            return emptyList()
        }

        private fun extractOpenCodeTextFromJson(obj: JSONObject?): String {
            if (obj == null) return ""
            obj.optString("text", "").trim().takeIf { it.isNotEmpty() }?.let { return it }
            obj.optString("content", "").trim().takeIf { it.isNotEmpty() && !it.startsWith("{") && !it.startsWith("[") }?.let { return it }
            val parts = obj.optJSONArray("parts")
            if (parts != null) {
                val texts = mutableListOf<String>()
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    if (p.optString("type", "").lowercase() == "text") {
                        val t = p.optString("text", "").trim()
                        if (t.isNotEmpty()) texts.add(t)
                    }
                }
                if (texts.isNotEmpty()) return texts.joinToString("\n\n")
            }
            return ""
        }

        private fun buildOpenCodeMessagesFromParts(
            rawMessages: List<Triple<String, JSONObject, Long>>,
            partsByMsgId: Map<String, List<JSONObject>>
        ): List<ChatMessage> {
            val result = mutableListOf<ChatMessage>()
            val usedIds = HashSet<String>()
            fun uniqueId(base: String): String {
                if (usedIds.add(base)) return base
                var i = 2
                while (!usedIds.add("$base-$i")) i++
                return "$base-$i"
            }

            var toolStep = 0
            for ((mid, mObj, ts) in rawMessages) {
                val role = mObj.optString("role", "").lowercase()
                val parts = partsByMsgId[mid].orEmpty()
                if (parts.isEmpty()) {
                    val inlineText = extractOpenCodeTextFromJson(mObj)
                    if (inlineText.isBlank()) continue
                    if (role == "user") {
                        result.add(
                            ChatMessage.User(
                                id = uniqueId("oc-user-${mid.ifBlank { result.size.toString() }}"),
                                timestamp = ts,
                                content = inlineText
                            )
                        )
                    } else if (role == "assistant") {
                        result.add(
                            ChatMessage.Agent(
                                id = uniqueId("oc-agent-${mid.ifBlank { result.size.toString() }}"),
                                timestamp = ts,
                                content = inlineText,
                                isStreaming = false
                            )
                        )
                    }
                    continue
                }

                val textBuf = StringBuilder()
                val thinkingBuf = StringBuilder()
                fun flushAgent() {
                    val txt = textBuf.toString().trim()
                    val think = thinkingBuf.toString().trim().ifEmpty { null }
                    if (txt.isNotEmpty() || think != null) {
                        result.add(
                            ChatMessage.Agent(
                                id = uniqueId("oc-agent-${mid.ifBlank { result.size.toString() }}"),
                                timestamp = ts,
                                content = txt,
                                isStreaming = false,
                                thinking = think,
                                isThinking = false
                            )
                        )
                    }
                    textBuf.setLength(0)
                    thinkingBuf.setLength(0)
                }

                for (pObj in parts) {
                    when (pObj.optString("type", "").lowercase()) {
                        "text" -> {
                            val t = pObj.optString("text", "")
                            if (t.isNotEmpty()) {
                                if (textBuf.isNotEmpty()) textBuf.append("\n\n")
                                textBuf.append(t)
                            }
                        }
                        "reasoning" -> {
                            val r = pObj.optString("text", "")
                                .ifBlank { pObj.optString("reasoning", "") }
                            if (r.isNotEmpty()) {
                                if (thinkingBuf.isNotEmpty()) thinkingBuf.append('\n')
                                thinkingBuf.append(r)
                            }
                        }
                        "tool", "tool_use" -> {
                            if (role != "user") flushAgent()
                            toolStep++
                            val state = pObj.optJSONObject("state")
                            val rawInput = state?.opt("input") ?: pObj.opt("input")
                            val inputJson = when (rawInput) {
                                is JSONObject -> rawInput.toString(2)
                                is JSONArray -> rawInput.toString(2)
                                is String -> rawInput
                                else -> ""
                            }
                            val output = state?.optString("output", "").orEmpty()
                            val error = state?.optString("error", "").orEmpty()
                            val status = state?.optString("status", "").orEmpty().lowercase()
                            result.add(
                                ChatMessage.Tool(
                                    id = uniqueId("oc-tool-$toolStep"),
                                    timestamp = ts,
                                    toolCall = ToolCall(
                                        stepIndex = toolStep,
                                        toolName = pObj.optString("tool", "tool"),
                                        parametersJson = inputJson,
                                        output = output.ifBlank { error },
                                        isExecuting = false,
                                        durationSeconds = 0.0,
                                        isError = status == "error" || error.isNotBlank()
                                    )
                                )
                            )
                        }
                    }
                }

                if (role == "user") {
                    val userText = textBuf.toString().trim()
                    if (userText.isNotEmpty()) {
                        result.add(
                            ChatMessage.User(
                                id = uniqueId("oc-user-${mid.ifBlank { result.size.toString() }}"),
                                timestamp = ts,
                                content = userText
                            )
                        )
                    }
                } else {
                    flushAgent()
                }
            }
            return result
        }

        internal fun formatMessagesAsMarkdown(
            conversationId: String,
            engine: EngineType,
            messages: List<ChatMessage>
        ): String {
            val sb = StringBuilder()
            sb.append("# Android Workspace Conversation Transcript\n")
            sb.append("**Engine:** ${engine.displayName}  \n")
            sb.append("**ID:** `$conversationId`  \n")
            sb.append("**Exported:** ${java.util.Date()}\n\n---\n\n")
            for (msg in messages) {
                when (msg) {
                    is ChatMessage.User -> {
                        sb.append("### 👤 User\n\n")
                        sb.append(msg.content.trim())
                        sb.append("\n\n---\n\n")
                    }
                    is ChatMessage.Agent -> {
                        sb.append("### 🤖 ${engine.displayName}\n\n")
                        sb.append(msg.content.trim())
                        sb.append("\n\n---\n\n")
                    }
                    else -> Unit
                }
            }
            return sb.toString()
        }

        private fun resolveTranscriptFile(conversationDir: File): File? {
            val nested = File(conversationDir, ".system_generated/logs/transcript.jsonl")
            val candidate = if (nested.exists()) nested else File(conversationDir, "transcript.jsonl")
            if (!candidate.exists() || !candidate.isFile || Files.isSymbolicLink(candidate.toPath())) {
                return null
            }
            return try {
                val canonicalDir = conversationDir.canonicalFile.toPath()
                val canonicalCandidate = candidate.canonicalFile
                if (!canonicalCandidate.toPath().startsWith(canonicalDir)) {
                    return null
                }
                canonicalCandidate
            } catch (_: Exception) {
                null
            }
        }

        internal fun parseTranscriptMessages(transcriptFile: File): List<ChatMessage> {
            if (!transcriptFile.exists() || transcriptFile.length() == 0L) {
                return emptyList()
            }

            val messages = mutableListOf<ChatMessage>()
            val usedIds = HashSet<String>()

            fun allocateUniqueId(baseId: String): String {
                if (usedIds.add(baseId)) return baseId
                var suffix = 2
                while (true) {
                    val candidate = "$baseId-$suffix"
                    if (usedIds.add(candidate)) return candidate
                    suffix++
                }
            }

            try {
                transcriptFile.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank()) continue
                        try {
                            val obj = JSONObject(line)
                            val type = obj.optString("type")
                            val content = obj.optString("content")
                            val stepIndex = obj.optInt("step_index", messages.size)

                            when (type) {
                                "USER_INPUT" -> {
                                    val cleanPrompt = cleanUserPrompt(content)
                                    if (cleanPrompt.isNotBlank()) {
                                        messages.add(
                                            ChatMessage.User(
                                                id = allocateUniqueId("user-$stepIndex"),
                                                content = cleanPrompt
                                            )
                                        )
                                    }
                                }
                                "PLANNER_RESPONSE" -> {
                                    val toolCalls = obj.optJSONArray("tool_calls")
                                    if (toolCalls != null && toolCalls.length() > 0) {
                                        for (t in 0 until toolCalls.length()) {
                                            val toolObj = toolCalls.optJSONObject(t) ?: continue
                                            val toolName = toolObj.optString("name", "tool")
                                            val args = toolObj.optJSONObject("args")?.toString(2) ?: ""
                                            messages.add(
                                                ChatMessage.Tool(
                                                    id = allocateUniqueId("tool-$stepIndex-$t"),
                                                    toolCall = ToolCall(
                                                        stepIndex = stepIndex,
                                                        toolName = toolName,
                                                        parametersJson = args,
                                                        output = "",
                                                        isExecuting = false,
                                                        durationSeconds = 0.0,
                                                        isError = false
                                                    )
                                                )
                                            )
                                        }
                                    }
                                    if (content.isNotBlank()) {
                                        val trimmedContent = content.trim()
                                        val lastMsg = messages.lastOrNull()

                                        if (lastMsg is ChatMessage.Agent) {
                                            val lastContent = lastMsg.content.trim()
                                            if (trimmedContent == lastContent || lastContent.contains(trimmedContent)) {
                                                // Already captured by previous agent message or superset
                                                continue
                                            } else if (trimmedContent.contains(lastContent)) {
                                                // New step is a superset / final consolidated response
                                                // Update the previous agent message rather than spawning a duplicate
                                                val lastIdx = messages.size - 1
                                                messages[lastIdx] = ChatMessage.Agent(
                                                    id = lastMsg.id,
                                                    content = trimmedContent,
                                                    isStreaming = false
                                                )
                                                continue
                                            }
                                        }

                                        messages.add(
                                            ChatMessage.Agent(
                                                id = allocateUniqueId("agent-$stepIndex"),
                                                content = trimmedContent,
                                                isStreaming = false
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            continue
                        }
                    }
                }
            } catch (_: Exception) {}

            return messages
        }
        private val USER_REQUEST_REGEX = Regex("(?s)<USER_REQUEST>(.*?)</USER_REQUEST>", RegexOption.IGNORE_CASE)
        private val ADDITIONAL_METADATA_REGEX = Regex("(?s)<ADDITIONAL_METADATA>.*?(?:</ADDITIONAL_METADATA>|ADDITIONAL_METADATA>|$)", RegexOption.IGNORE_CASE)
        private val USER_SETTINGS_CHANGE_REGEX = Regex("(?s)<USER_SETTINGS_CHANGE>.*?(?:</USER_SETTINGS_CHANGE>|USER_SETTINGS_CHANGE>|$)", RegexOption.IGNORE_CASE)
        private val VOICE_INSTRUCTIONS_REGEX = Regex("(?s)<voice_instructions>.*?(?:</voice_instructions>|$)", RegexOption.IGNORE_CASE)
        private val TALKER_CONTEXT_REGEX = Regex("(?s)<talker_agent_context>(.*?)(?:</talker_agent_context>|$)", RegexOption.IGNORE_CASE)
        private val TALKER_USER_LINE_REGEX = Regex("""^\[[^\]]+\]\s+user:\s*"?(.*?)"?\s*$""")
        private val TAG_STRIP_REGEX = Regex("(?s)</?(?:USER_REQUEST|ADDITIONAL_METADATA|USER_SETTINGS_CHANGE|voice_instructions|talker_agent_context)>|USER_REQUEST>|ADDITIONAL_METADATA>|USER_SETTINGS_CHANGE>", RegexOption.IGNORE_CASE)

        /**
         * Cleans Antigravity system metadata tags (<USER_REQUEST>, <ADDITIONAL_METADATA>,
         * <USER_SETTINGS_CHANGE>, <voice_instructions>, <talker_agent_context>) from recorded
         * user input so only the actual human prompt is displayed.
         */
        fun cleanUserPrompt(raw: String): String {
            if (raw.isBlank()) return ""
            var cleaned = USER_REQUEST_REGEX.find(raw)
                ?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: raw
            cleaned = VOICE_INSTRUCTIONS_REGEX.replace(cleaned, "")
            cleaned = ADDITIONAL_METADATA_REGEX.replace(cleaned, "")
            cleaned = USER_SETTINGS_CHANGE_REGEX.replace(cleaned, "")
            val talkerMatch = TALKER_CONTEXT_REGEX.find(cleaned)
            if (talkerMatch != null) {
                val contextBody = talkerMatch.groupValues[1]
                val latestUserLine = contextBody.lines()
                    .mapNotNull { line ->
                        TALKER_USER_LINE_REGEX.matchEntire(line.trim())?.groupValues?.getOrNull(1)?.trim()
                    }
                    .lastOrNull { it.isNotEmpty() }
                val outsideText = TAG_STRIP_REGEX.replace(
                    TALKER_CONTEXT_REGEX.replace(cleaned, ""),
                    ""
                ).trim()
                return listOfNotNull(
                    latestUserLine?.takeIf { it.isNotEmpty() },
                    outsideText.takeIf { it.isNotEmpty() }
                ).joinToString("\n").trim()
            }
            cleaned = TAG_STRIP_REGEX.replace(cleaned, "")
            val trimmed = cleaned.trim()
            return if (trimmed.isNotEmpty()) trimmed else raw.trim()
        }

        internal fun collectSwarmWorkerIds(dirs: Array<File>): Set<String> {
            val workerIds = mutableSetOf<String>()
            for (dir in dirs) {
                val membersFile = File(dir, ".system_generated/swarm/members.json")
                if (!membersFile.exists() || !membersFile.isFile) continue
                try {
                    val root = JSONObject(membersFile.readText())
                    val membersObj = root.optJSONObject("members") ?: continue
                    val keys = membersObj.keys()
                    while (keys.hasNext()) {
                        val memberKey = keys.next()
                        val entry = membersObj.optJSONObject(memberKey) ?: continue
                        val role = entry.optString("role", "")
                        val workerConvId = entry.optString("conversation_id", "").trim()
                        if (workerConvId.isNotEmpty() &&
                            !memberKey.equals("coordinator", ignoreCase = true) &&
                            !role.equals("coordinator", ignoreCase = true)
                        ) {
                            workerIds.add(workerConvId)
                        }
                    }
                } catch (_: Throwable) {
                    // Ignore partial or malformed swarm/members.json during active writes
                }
            }
            return workerIds
        }

        internal fun loadConversationsFromDir(
            brainDir: File,
            summaries: Map<String, ConversationSummaryMeta> = emptyMap(),
            relativeTimeFormatter: (Long) -> String = { "" }
        ): List<ConversationItem> {
            if (!brainDir.exists() || !brainDir.isDirectory) {
                return emptyList()
            }

            val dirs = brainDir.listFiles { f -> f.isDirectory } ?: emptyArray()
            val swarmWorkerIds = collectSwarmWorkerIds(dirs)
            val items = mutableListOf<ConversationItem>()

            for (dir in dirs) {
                val convId = dir.name
                if (convId in swarmWorkerIds) continue

                val meta = summaries[convId]
                if (meta != null && (
                        meta.agentName.isNotBlank() ||
                            meta.parentConversationId.isNotBlank() ||
                            meta.nestingDepth > 0
                        )
                ) {
                    continue
                }

                val transcriptFile = resolveTranscriptFile(dir) ?: continue
                if (transcriptFile.length() == 0L) {
                    continue
                }

                var firstPrompt = ""
                var turnCount = 0
                var isSystemInitiatedSubagent = false
                var sawFirstEntry = false

                try {
                    transcriptFile.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            if (line.isBlank()) continue
                            try {
                                val obj = JSONObject(line)
                                val type = obj.optString("type")
                                if (!sawFirstEntry) {
                                    sawFirstEntry = true
                                    if (type == "SYSTEM_MESSAGE") {
                                        isSystemInitiatedSubagent = true
                                        break
                                    }
                                }
                                val content = obj.optString("content")
                                if (type == "USER_INPUT" && firstPrompt.isEmpty()) {
                                    firstPrompt = cleanUserPrompt(content)
                                }
                                if (type == "USER_INPUT" || type == "PLANNER_RESPONSE") {
                                    turnCount++
                                }
                            } catch (_: Exception) {
                                continue
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Skip or use fallback
                }

                if (isSystemInitiatedSubagent) continue

                val dbTitle = meta?.title?.trim().orEmpty()
                val rawTitle = when {
                    dbTitle.isNotEmpty() -> dbTitle
                    firstPrompt.isNotBlank() -> firstPrompt
                    else -> "Conversation ${convId.take(8)}"
                }
                val title = if (rawTitle.length > 60) rawTitle.take(57) + "..." else rawTitle

                val lastMod = transcriptFile.lastModified().let { if (it > 0) it else dir.lastModified() }
                val relTime = relativeTimeFormatter(lastMod)

                items.add(
                    ConversationItem(
                        id = convId,
                        title = title,
                        lastModified = lastMod,
                        relativeTime = relTime,
                        turnCount = turnCount,
                        firstUserPrompt = firstPrompt,
                        transcriptPath = transcriptFile.absolutePath,
                        engine = EngineType.AGY
                    )
                )
            }

            return items.sortedByDescending { it.lastModified }
        }
    }
}
