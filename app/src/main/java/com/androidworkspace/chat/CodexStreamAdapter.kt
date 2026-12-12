package com.androidworkspace.chat

import android.content.Context
import android.util.Log
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.runtime.AlpineManager
import com.androidworkspace.runtime.CodexAuthManager
import com.androidworkspace.runtime.CodexInstallManager
import com.androidworkspace.runtime.EnvironmentBootstrapper
import com.androidworkspace.runtime.ProotRunner
import com.androidworkspace.service.ChatLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class CodexStreamEvent {
    abstract val threadId: String?

    data class ThreadStarted(override val threadId: String) : CodexStreamEvent()
    data class TurnStarted(override val threadId: String? = null) : CodexStreamEvent()
    data class Text(
        override val threadId: String? = null,
        val text: String
    ) : CodexStreamEvent()
    data class Reasoning(
        override val threadId: String? = null,
        val text: String
    ) : CodexStreamEvent()
    data class ToolUse(
        override val threadId: String? = null,
        val callId: String,
        val toolName: String,
        val status: String,
        val inputJson: String,
        val output: String,
        val error: String,
        val exitCode: Int? = null
    ) : CodexStreamEvent()
    data class TurnCompleted(
        override val threadId: String? = null,
        val usage: TokenUsage? = null
    ) : CodexStreamEvent()
    data class Error(
        override val threadId: String? = null,
        val message: String
    ) : CodexStreamEvent()
}

data class CodexTurnResult(
    val threadId: String?,
    val finalResponse: String,
    val usage: TokenUsage?,
    val isError: Boolean,
    val errorMessage: String?
)

/**
 * Streams and parses `codex exec --json --full-auto` inside Alpine PRoot.
 * Stderr is read separately so diagnostic lines never corrupt the stdout JSONL stream.
 */
class CodexStreamAdapter(private val context: Context) {

    companion object {
        private const val TAG = "CodexStreamAdapter"
        private const val ONE_SHOT_TIMEOUT_MS = 60_000L

        internal fun buildExecArgs(
            prompt: String,
            threadId: String? = null,
            model: String = ""
        ): List<String> {
            val args = mutableListOf("/usr/local/bin/codex", "exec")
            if (!threadId.isNullOrBlank()) {
                args.add("resume")
                args.add(threadId.trim())
            }
            args.add("--json")
            args.add("--full-auto")
            val trimmedModel = model.trim()
            if (trimmedModel.isNotEmpty()) {
                args.add("--model")
                args.add(trimmedModel)
            }
            args.add(prompt)
            return args
        }

        internal fun parseEventLine(rawLine: String): CodexStreamEvent? {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
            val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            val type = json.optString("type", "").trim()
            return when (type) {
                "thread.started" -> {
                    val tid = json.optString("thread_id", "").trim()
                    if (tid.isNotEmpty()) CodexStreamEvent.ThreadStarted(tid) else null
                }
                "turn.started" -> CodexStreamEvent.TurnStarted()
                "item.started", "item.updated", "item.completed" -> {
                    val item = json.optJSONObject("item") ?: return null
                    val itemType = item.optString("type", "").trim()
                    val itemId = item.optString("id", "").ifBlank { "codex_item" }
                    val status = when (type) {
                        "item.started" -> "running"
                        "item.updated" -> "running"
                        else -> item.optString("status", "").ifBlank { "completed" }
                    }
                    when (itemType) {
                        "agent_message" -> {
                            val text = item.optString("text", "")
                            if (type == "item.completed" && text.isNotEmpty()) {
                                CodexStreamEvent.Text(text = text)
                            } else null
                        }
                        "reasoning" -> {
                            val text = item.optString("text", "")
                            if (type == "item.completed" && text.isNotEmpty()) {
                                CodexStreamEvent.Reasoning(text = text)
                            } else null
                        }
                        "command_execution" -> {
                            val command = item.optString("command", "")
                            val output = item.optString("aggregated_output", "")
                            val exitCode = if (item.has("exit_code") && !item.isNull("exit_code")) {
                                item.optInt("exit_code")
                            } else null
                            CodexStreamEvent.ToolUse(
                                callId = itemId,
                                toolName = "shell",
                                status = if (exitCode != null && exitCode != 0) "error" else status,
                                inputJson = JSONObject().apply { put("command", command) }.toString(),
                                output = output,
                                error = if (exitCode != null && exitCode != 0) "Exit code $exitCode" else "",
                                exitCode = exitCode
                            )
                        }
                        "file_change" -> {
                            val changes = item.optJSONArray("changes")?.toString() ?: ""
                            CodexStreamEvent.ToolUse(
                                callId = itemId,
                                toolName = "file_change",
                                status = status,
                                inputJson = changes,
                                output = if (type == "item.completed") "Applied file changes" else "",
                                error = ""
                            )
                        }
                        "mcp_tool_call", "web_search" -> {
                            val toolName = item.optString("tool", itemType)
                            val args = item.optJSONObject("arguments")?.toString()
                                ?: item.optString("query", "")
                            CodexStreamEvent.ToolUse(
                                callId = itemId,
                                toolName = toolName,
                                status = status,
                                inputJson = args,
                                output = item.optString("result", ""),
                                error = item.optString("error", "")
                            )
                        }
                        else -> null
                    }
                }
                "turn.completed" -> {
                    val usageObj = json.optJSONObject("usage")
                    val usage = usageObj?.let {
                        val input = it.optInt("input_tokens", 0)
                        val cached = it.optInt("cached_input_tokens", 0)
                        val output = it.optInt("output_tokens", 0)
                        TokenUsage(
                            inputTokens = input,
                            outputTokens = output,
                            cachedTokens = cached,
                            totalTokens = input + output
                        )
                    }
                    CodexStreamEvent.TurnCompleted(usage = usage)
                }
                "turn.failed" -> {
                    val msg = json.optJSONObject("error")?.optString("message", "")
                        ?.ifBlank { null }
                        ?: "Codex turn failed"
                    CodexStreamEvent.Error(message = msg)
                }
                "error" -> {
                    val msg = json.optString("message", "").ifBlank { "Codex stream error" }
                    CodexStreamEvent.Error(message = msg)
                }
                else -> null
            }
        }
    }

    private val logger = ChatLogger.getInstance(context)

    private class TurnControl(val process: Process) {
        val manuallyStopped = AtomicBoolean(false)
    }

    @Volatile
    private var activeTurn: TurnControl? = null

    fun stop() {
        val turn = activeTurn
        activeTurn = null
        if (turn != null) {
            turn.manuallyStopped.set(true)
            runCatching { turn.process.destroy() }
            runCatching {
                if (!turn.process.waitFor(400L, TimeUnit.MILLISECONDS)) {
                    turn.process.destroyForcibly()
                }
            }
        }
    }

    private fun buildProotProcessBuilder(
        prompt: String,
        threadId: String?,
        model: String,
        workingDir: String
    ): ProcessBuilder {
        val alpineManager = AlpineManager.getInstance(context)
        alpineManager.ensureRootfsConfigured()
        val resolvedWorkDir = File(workingDir).let { dir ->
            if (dir.exists() && dir.isDirectory) dir.absolutePath else "/root"
        }
        val args = buildExecArgs(prompt = prompt, threadId = threadId, model = model)
        val fullCommand = ProotRunner.buildProotArgs(
            context = context,
            alpineDir = alpineManager.alpineDir,
            command = args,
            workingDir = resolvedWorkDir
        )
        val prootEnv = ProotRunner.getProotEnvironment(context, alpineManager.alpineDir)
        val pb = ProcessBuilder(fullCommand)
        pb.directory(ProotRunner.getProotTmpDir(context))
        val env = pb.environment()
        EnvironmentBootstrapper(context).clearedVars.forEach { env.remove(it) }
        env.remove("LD_LIBRARY_PATH")
        for ((k, v) in prootEnv) {
            env[k] = v
        }
        val savedKey = CodexAuthManager(context).readApiKey()
        if (!savedKey.isNullOrBlank()) {
            env["OPENAI_API_KEY"] = savedKey
            env["CODEX_API_KEY"] = savedKey
        }
        return pb
    }

    suspend fun executeTurn(
        prompt: String,
        threadId: String? = null,
        model: String = "",
        workingDir: String,
        onThreadId: (String) -> Unit = {},
        onTextDelta: (String) -> Unit = {},
        onReasoningDelta: (String) -> Unit = {},
        onToolUse: (CodexStreamEvent.ToolUse) -> Unit = {},
        onTurnCompleted: (CodexStreamEvent.TurnCompleted) -> Unit = {},
        onError: (String) -> Unit = {}
    ): CodexTurnResult = withContext(Dispatchers.IO) {
        val installManager = CodexInstallManager.getInstance(context)
        if (!installManager.isInstalled()) {
            val msg = "Codex CLI is not installed. Please install Codex in Settings → Workspace Max."
            onError(msg)
            return@withContext CodexTurnResult(threadId, "", null, true, msg)
        }

        logger.logProcess("CODEX_SPAWN", "Starting Codex turn (thread=${threadId ?: "<new>"}, model=${model.ifBlank { "<default>" }})")
        val pb = buildProotProcessBuilder(prompt, threadId, model, workingDir)
        val proc = pb.start()
        val turnControl = TurnControl(proc)
        activeTurn = turnControl
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                turnControl.manuallyStopped.set(true)
                runCatching { proc.destroyForcibly() }
            }
        }

        var capturedThreadId = threadId
        val fullText = StringBuilder()
        var lastUsage: TokenUsage? = null
        var firstError: String? = null
        var turnCompletedSeen = false

        try {
            coroutineScope {
                val stderrDeferred = async {
                    val errLines = mutableListOf<String>()
                    BufferedReader(InputStreamReader(proc.errorStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val l = line!!.trim()
                            if (l.isNotEmpty() && errLines.size < 25) {
                                errLines.add(l)
                            }
                        }
                    }
                    errLines.joinToString("\n")
                }

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (isActive && reader.readLine().also { line = it } != null) {
                        val event = parseEventLine(line!!) ?: continue
                        when (event) {
                            is CodexStreamEvent.ThreadStarted -> {
                                capturedThreadId = event.threadId
                                onThreadId(event.threadId)
                            }
                            is CodexStreamEvent.TurnStarted -> Unit
                            is CodexStreamEvent.Text -> {
                                if (fullText.isNotEmpty()) fullText.append("\n\n")
                                fullText.append(event.text)
                                onTextDelta(event.text)
                            }
                            is CodexStreamEvent.Reasoning -> {
                                onReasoningDelta(event.text)
                            }
                            is CodexStreamEvent.ToolUse -> {
                                onToolUse(event)
                            }
                            is CodexStreamEvent.TurnCompleted -> {
                                turnCompletedSeen = true
                                lastUsage = event.usage
                                onTurnCompleted(event)
                            }
                            is CodexStreamEvent.Error -> {
                                if (firstError == null) firstError = event.message
                                onError(event.message)
                            }
                        }
                    }
                }

                val exitCode = proc.waitFor()
                val stderrText = stderrDeferred.await()
                if (turnControl.manuallyStopped.get()) {
                    return@coroutineScope CodexTurnResult(
                        threadId = capturedThreadId,
                        finalResponse = fullText.toString(),
                        usage = lastUsage,
                        isError = false,
                        errorMessage = null
                    )
                }
                if (exitCode != 0 && firstError == null) {
                    val err = stderrText.ifBlank { "Codex exited with code $exitCode" }
                    firstError = err
                    onError(err)
                } else if (!turnCompletedSeen && fullText.isEmpty() && firstError == null && stderrText.isNotBlank()) {
                    firstError = stderrText
                    onError(stderrText)
                }
                CodexTurnResult(
                    threadId = capturedThreadId,
                    finalResponse = fullText.toString(),
                    usage = lastUsage,
                    isError = firstError != null,
                    errorMessage = firstError
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Codex execution failed", e)
            val msg = e.message ?: "Codex execution failed"
            onError(msg)
            CodexTurnResult(capturedThreadId, fullText.toString(), lastUsage, true, msg)
        } finally {
            cancelHandle?.dispose()
            if (activeTurn === turnControl) activeTurn = null
        }
    }

    suspend fun runOneShot(prompt: String, model: String = "", workingDir: String): String =
        withContext(Dispatchers.IO) {
            withTimeout(ONE_SHOT_TIMEOUT_MS) {
                val res = executeTurn(prompt = prompt, model = model, workingDir = workingDir)
                if (res.isError && res.finalResponse.isBlank()) {
                    "Codex error: ${res.errorMessage ?: "Unknown error"}"
                } else {
                    res.finalResponse
                }
            }
        }
}
