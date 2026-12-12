package com.androidworkspace.chat

import android.content.Context
import android.util.Log
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.runtime.AlpineManager
import com.androidworkspace.runtime.CopilotAuthManager
import com.androidworkspace.runtime.CopilotInstallManager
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

sealed class CopilotStreamEvent {
    abstract val sessionId: String?

    data class SessionStarted(override val sessionId: String) : CopilotStreamEvent()
    data class Text(
        override val sessionId: String? = null,
        val text: String,
        val isDelta: Boolean = false
    ) : CopilotStreamEvent()
    data class Reasoning(
        override val sessionId: String? = null,
        val text: String
    ) : CopilotStreamEvent()
    data class ToolUse(
        override val sessionId: String? = null,
        val callId: String,
        val toolName: String,
        val status: String,
        val inputJson: String,
        val output: String,
        val error: String
    ) : CopilotStreamEvent()
    data class SessionIdle(
        override val sessionId: String? = null,
        val usage: TokenUsage? = null
    ) : CopilotStreamEvent()
    data class Error(
        override val sessionId: String? = null,
        val message: String
    ) : CopilotStreamEvent()
}

data class CopilotTurnResult(
    val sessionId: String?,
    val finalResponse: String,
    val usage: TokenUsage?,
    val isError: Boolean,
    val errorMessage: String?
)

/**
 * Streams and parses `copilot -p ... --output-format json --silent --no-ask-user` inside Alpine PRoot.
 */
class CopilotStreamAdapter(private val context: Context) {

    companion object {
        private const val TAG = "CopilotStreamAdapter"
        private const val ONE_SHOT_TIMEOUT_MS = 60_000L

        internal fun buildExecArgs(
            prompt: String,
            sessionId: String? = null,
            model: String = ""
        ): List<String> {
            val args = mutableListOf(
                "/usr/local/bin/copilot",
                "-p",
                prompt,
                "--output-format",
                "json",
                "--silent",
                "--no-ask-user",
                "--allow-all-tools"
            )
            val trimmedModel = model.trim()
            if (trimmedModel.isNotEmpty()) {
                args.add("--model")
                args.add(trimmedModel)
            }
            if (!sessionId.isNullOrBlank()) {
                args.add("--resume")
                args.add(sessionId.trim())
            }
            return args
        }

        internal fun parseEventLine(rawLine: String): CopilotStreamEvent? {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
            val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            val type = json.optString("type", "").trim()
            val data = json.optJSONObject("data")
            val sessionId = json.optString("sessionId", "")
                .ifBlank { data?.optString("sessionId", "").orEmpty() }
                .ifBlank { null }

            return when (type) {
                "session.start", "session.started" -> {
                    sessionId?.let { CopilotStreamEvent.SessionStarted(it) }
                }
                "assistant.message", "assistant.message_delta" -> {
                    val isDelta = type == "assistant.message_delta"
                    val content = data?.optString("content", "")
                        ?.ifBlank { data.optString("deltaContent", "") }
                        ?: json.optString("content", "")
                    if (content.isNotEmpty()) {
                        CopilotStreamEvent.Text(sessionId = sessionId, text = content, isDelta = isDelta)
                    } else null
                }
                "assistant.reasoning", "assistant.reasoning_delta" -> {
                    val content = data?.optString("content", "")
                        ?.ifBlank { data.optString("deltaContent", "") }
                        ?: json.optString("content", "")
                    if (content.isNotEmpty()) {
                        CopilotStreamEvent.Reasoning(sessionId = sessionId, text = content)
                    } else null
                }
                "tool.execution_start" -> {
                    val toolName = data?.optString("toolName", "tool") ?: "tool"
                    val callId = json.optString("id", "").ifBlank {
                        data?.optString("toolCallId", "copilot_tool").orEmpty()
                    }
                    val input = data?.optJSONObject("arguments")?.toString() ?: ""
                    CopilotStreamEvent.ToolUse(
                        sessionId = sessionId,
                        callId = callId,
                        toolName = toolName,
                        status = "running",
                        inputJson = input,
                        output = "",
                        error = ""
                    )
                }
                "tool.execution_complete" -> {
                    val toolName = data?.optString("toolName", "tool") ?: "tool"
                    val callId = json.optString("parentId", "").ifBlank {
                        data?.optString("toolCallId", json.optString("id", "copilot_tool")).orEmpty()
                    }
                    val err = data?.optString("error", "").orEmpty()
                    val result = data?.optString("result", "")
                        ?.ifBlank { data.optJSONObject("result")?.optString("content", "").orEmpty() }
                        .orEmpty()
                    CopilotStreamEvent.ToolUse(
                        sessionId = sessionId,
                        callId = callId,
                        toolName = toolName,
                        status = if (err.isNotBlank()) "error" else "completed",
                        inputJson = "",
                        output = result,
                        error = err
                    )
                }
                "session.idle", "result" -> {
                    val usageObj = data?.optJSONObject("usage") ?: json.optJSONObject("usage")
                    val usage = usageObj?.let {
                        val input = it.optInt("inputTokens", it.optInt("input_tokens", 0))
                        val output = it.optInt("outputTokens", it.optInt("output_tokens", 0))
                        TokenUsage(inputTokens = input, outputTokens = output, totalTokens = input + output)
                    }
                    CopilotStreamEvent.SessionIdle(sessionId = sessionId, usage = usage)
                }
                "error", "session.error" -> {
                    val msg = data?.optString("message", "")
                        ?.ifBlank { json.optString("message", "") }
                        ?.ifBlank { null }
                        ?: "Copilot CLI error"
                    CopilotStreamEvent.Error(sessionId = sessionId, message = msg)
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
        sessionId: String?,
        model: String,
        workingDir: String
    ): ProcessBuilder {
        val alpineManager = AlpineManager.getInstance(context)
        alpineManager.ensureRootfsConfigured()
        val resolvedWorkDir = File(workingDir).let { dir ->
            if (dir.exists() && dir.isDirectory) dir.absolutePath else "/root"
        }
        val args = buildExecArgs(prompt = prompt, sessionId = sessionId, model = model)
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
        for ((k, v) in prootEnv) env[k] = v

        val savedToken = CopilotAuthManager(context).readToken()
        if (!savedToken.isNullOrBlank()) {
            env["GH_TOKEN"] = savedToken
            env["GITHUB_TOKEN"] = savedToken
        }
        return pb
    }

    suspend fun executeTurn(
        prompt: String,
        sessionId: String? = null,
        model: String = "",
        workingDir: String,
        onSessionId: (String) -> Unit = {},
        onTextDelta: (String) -> Unit = {},
        onReasoningDelta: (String) -> Unit = {},
        onToolUse: (CopilotStreamEvent.ToolUse) -> Unit = {},
        onSessionIdle: (CopilotStreamEvent.SessionIdle) -> Unit = {},
        onError: (String) -> Unit = {}
    ): CopilotTurnResult = withContext(Dispatchers.IO) {
        val installManager = CopilotInstallManager.getInstance(context)
        if (!installManager.isInstalled()) {
            val msg = "GitHub Copilot CLI is not installed. Please install it in Settings → Workspace Max."
            onError(msg)
            return@withContext CopilotTurnResult(sessionId, "", null, true, msg)
        }

        logger.logProcess("COPILOT_SPAWN", "Starting Copilot turn (session=${sessionId ?: "<new>"}, model=${model.ifBlank { "<default>" }})")
        val pb = buildProotProcessBuilder(prompt, sessionId, model, workingDir)
        val proc = pb.start()
        val turnControl = TurnControl(proc)
        activeTurn = turnControl
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                turnControl.manuallyStopped.set(true)
                runCatching { proc.destroyForcibly() }
            }
        }

        var capturedSessionId = sessionId
        val fullText = StringBuilder()
        var sawDelta = false
        var lastUsage: TokenUsage? = null
        var firstError: String? = null

        try {
            coroutineScope {
                val stderrDeferred = async {
                    val errLines = mutableListOf<String>()
                    BufferedReader(InputStreamReader(proc.errorStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val l = line!!.trim()
                            if (l.isNotEmpty() && errLines.size < 25) errLines.add(l)
                        }
                    }
                    errLines.joinToString("\n")
                }

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (isActive && reader.readLine().also { line = it } != null) {
                        val event = parseEventLine(line!!) ?: continue
                        event.sessionId?.let { sid ->
                            if (capturedSessionId != sid) {
                                capturedSessionId = sid
                                onSessionId(sid)
                            }
                        }
                        when (event) {
                            is CopilotStreamEvent.SessionStarted -> {
                                capturedSessionId = event.sessionId
                                onSessionId(event.sessionId)
                            }
                            is CopilotStreamEvent.Text -> {
                                if (event.isDelta) {
                                    sawDelta = true
                                    fullText.append(event.text)
                                    onTextDelta(event.text)
                                } else if (!sawDelta) {
                                    fullText.append(event.text)
                                    onTextDelta(event.text)
                                } else {
                                    // Final assistant.message after deltas: avoid duplicating already-streamed text
                                    if (event.text.length > fullText.length) {
                                        val suffix = event.text.removePrefix(fullText.toString())
                                        if (suffix.isNotEmpty() && suffix.length < event.text.length) {
                                            fullText.append(suffix)
                                            onTextDelta(suffix)
                                        }
                                    }
                                }
                            }
                            is CopilotStreamEvent.Reasoning -> onReasoningDelta(event.text)
                            is CopilotStreamEvent.ToolUse -> onToolUse(event)
                            is CopilotStreamEvent.SessionIdle -> {
                                lastUsage = event.usage
                                onSessionIdle(event)
                            }
                            is CopilotStreamEvent.Error -> {
                                if (firstError == null) firstError = event.message
                                onError(event.message)
                            }
                        }
                    }
                }

                val exitCode = proc.waitFor()
                val stderrText = stderrDeferred.await()
                if (turnControl.manuallyStopped.get()) {
                    return@coroutineScope CopilotTurnResult(capturedSessionId, fullText.toString(), lastUsage, false, null)
                }
                if (exitCode != 0 && firstError == null) {
                    val err = stderrText.ifBlank { "Copilot CLI exited with code $exitCode" }
                    firstError = err
                    onError(err)
                } else if (fullText.isEmpty() && firstError == null && stderrText.isNotBlank()) {
                    firstError = stderrText
                    onError(stderrText)
                }
                CopilotTurnResult(
                    sessionId = capturedSessionId,
                    finalResponse = fullText.toString(),
                    usage = lastUsage,
                    isError = firstError != null,
                    errorMessage = firstError
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Copilot execution failed", e)
            val msg = e.message ?: "Copilot execution failed"
            onError(msg)
            CopilotTurnResult(capturedSessionId, fullText.toString(), lastUsage, true, msg)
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
                    "Copilot error: ${res.errorMessage ?: "Unknown error"}"
                } else {
                    res.finalResponse
                }
            }
        }
}
