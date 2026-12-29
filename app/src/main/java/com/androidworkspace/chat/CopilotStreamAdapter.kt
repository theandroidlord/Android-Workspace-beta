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
import com.androidworkspace.service.LogLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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
        val text: String,
        val isDelta: Boolean = false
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
    data class TurnCompleted(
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
 * Streams and parses `copilot --prompt=... --output-format json --allow-all --no-ask-user`
 * inside Alpine PRoot.
 */
class CopilotStreamAdapter(private val context: Context) {

    companion object {
        private const val TAG = "CopilotStreamAdapter"
        private const val ONE_SHOT_TIMEOUT_MS = 60_000L

        internal fun buildExecArgs(
            prompt: String,
            sessionId: String? = null,
            model: String = "",
            executablePath: String = "/usr/local/bin/copilot"
        ): List<String> {
            val args = mutableListOf(
                executablePath,
                "--prompt=$prompt",
                "--output-format", "json",
                "--allow-all",
                "--no-ask-user",
                "--no-auto-update"
            )
            val trimmedModel = model.trim()
            if (trimmedModel.isNotEmpty()) {
                args.add("--model")
                args.add(trimmedModel)
            }
            val cleanSession = sessionId?.trim().orEmpty()
            if (cleanSession.isNotEmpty()) {
                args.add("--resume=$cleanSession")
            }
            return args
        }

        internal fun parseEventLine(rawLine: String): CopilotStreamEvent? {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
            val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            val type = json.optString("type", "").trim()
            val data = json.optJSONObject("data") ?: json
            val sid = data.optString("sessionId", "")
                .ifBlank { json.optString("sessionId", "") }
                .ifBlank { data.optString("session_id", "") }
                .trim()
                .ifBlank { null }

            return when (type) {
                "session.start", "session.resume" -> {
                    if (sid != null) CopilotStreamEvent.SessionStarted(sid) else null
                }

                "assistant.message_delta" -> {
                    val delta = data.optString("deltaContent", "")
                        .ifEmpty { data.optString("delta", "") }
                        .ifEmpty { data.optString("content", "") }
                    if (delta.isNotEmpty()) {
                        CopilotStreamEvent.Text(sessionId = sid, text = delta, isDelta = true)
                    } else null
                }

                "assistant.message" -> {
                    val content = data.optString("content", "")
                        .ifEmpty { data.optString("text", "") }
                    if (content.isNotEmpty()) {
                        CopilotStreamEvent.Text(sessionId = sid, text = content, isDelta = false)
                    } else null
                }

                "assistant.reasoning_delta" -> {
                    val delta = data.optString("deltaContent", "")
                        .ifEmpty { data.optString("delta", "") }
                        .ifEmpty { data.optString("content", "") }
                    if (delta.isNotEmpty()) {
                        CopilotStreamEvent.Reasoning(sessionId = sid, text = delta, isDelta = true)
                    } else null
                }

                "assistant.reasoning" -> {
                    val content = data.optString("content", "")
                        .ifEmpty { data.optString("text", "") }
                    if (content.isNotEmpty()) {
                        CopilotStreamEvent.Reasoning(sessionId = sid, text = content, isDelta = false)
                    } else null
                }

                "tool.execution_start" -> {
                    val callId = data.optString("toolCallId", "")
                        .ifBlank { data.optString("callId", "") }
                        .ifBlank { "copilot_tool" }
                    val toolName = data.optString("toolName", "")
                        .ifBlank { data.optString("name", "tool") }
                    val argsRaw = data.opt("arguments") ?: data.opt("input")
                    val inputJson = when (argsRaw) {
                        is JSONObject -> argsRaw.toString(2)
                        is String -> argsRaw
                        null, JSONObject.NULL -> ""
                        else -> argsRaw.toString()
                    }
                    CopilotStreamEvent.ToolUse(
                        sessionId = sid,
                        callId = callId,
                        toolName = toolName,
                        status = "running",
                        inputJson = inputJson,
                        output = "",
                        error = ""
                    )
                }

                "tool.execution_complete" -> {
                    val callId = data.optString("toolCallId", "")
                        .ifBlank { data.optString("callId", "") }
                        .ifBlank { "copilot_tool" }
                    val toolName = data.optString("toolName", "")
                        .ifBlank { data.optString("name", "tool") }
                    val success = if (data.has("success")) data.optBoolean("success", true) else true
                    val resultObj = data.optJSONObject("result")
                    val output = resultObj?.optString("content", "")
                        ?.ifEmpty { resultObj.optString("detailedContent", "") }
                        ?: data.optString("output", "")
                    val errorMsg = when {
                        !success -> data.optJSONObject("error")?.optString("message", "")
                            ?.ifBlank { data.optString("error", "") }
                            ?.ifBlank { output }
                            ?: "Tool failed"
                        else -> ""
                    }
                    CopilotStreamEvent.ToolUse(
                        sessionId = sid,
                        callId = callId,
                        toolName = toolName,
                        status = if (success) "completed" else "error",
                        inputJson = "",
                        output = if (success) output else "",
                        error = errorMsg
                    )
                }

                "session.usage_record", "session.usage_checkpoint" -> {
                    val input = data.optInt("inputTokens", data.optInt("input_tokens", 0))
                    val output = data.optInt("outputTokens", data.optInt("output_tokens", 0))
                    val reasoning = data.optInt("reasoningTokens", data.optInt("reasoning_tokens", 0))
                    val total = input + output + reasoning
                    if (total > 0) {
                        CopilotStreamEvent.TurnCompleted(
                            sessionId = sid,
                            usage = TokenUsage(
                                inputTokens = input,
                                outputTokens = output,
                                thinkingTokens = reasoning,
                                totalTokens = total
                            )
                        )
                    } else null
                }

                "session.idle", "session.shutdown", "assistant.turn_end" -> {
                    val usageObj = data.optJSONObject("usage")
                    val usage = usageObj?.let { u ->
                        val input = u.optInt("inputTokens", u.optInt("input_tokens", 0))
                        val output = u.optInt("outputTokens", u.optInt("output_tokens", 0))
                        val reasoning = u.optInt("reasoningTokens", u.optInt("reasoning_tokens", 0))
                        TokenUsage(
                            inputTokens = input,
                            outputTokens = output,
                            thinkingTokens = reasoning,
                            totalTokens = input + output + reasoning
                        )
                    }
                    CopilotStreamEvent.TurnCompleted(sessionId = sid, usage = usage)
                }

                "session.error", "error" -> {
                    val msg = data.optString("message", "")
                        .ifBlank { data.optJSONObject("error")?.optString("message", "").orEmpty() }
                        .ifBlank { json.optString("message", "") }
                        .ifBlank { "GitHub Copilot CLI error" }
                    CopilotStreamEvent.Error(sessionId = sid, message = msg)
                }

                else -> null
            }
        }

        internal fun classifyCopilotFailure(rawMessage: String, exitCode: Int): String {
            val cleaned = rawMessage.trim()
            val lower = cleaned.lowercase()
            return when {
                lower.contains("not logged in") ||
                    lower.contains("not authenticated") ||
                    lower.contains("unauthorized") ||
                    lower.contains("bad credentials") ||
                    lower.contains("401") ->
                    "GitHub Copilot sign-in required. Open AI Engines → Copilot to sign in with GitHub or add a token."
                lower.contains("node-api symbol") ||
                    lower.contains("has not been loaded") ->
                    "GitHub Copilot runtime failed to resolve Node-API symbols. Reinstall Copilot from AI Engines → Copilot."
                lower.contains("copilot subscription") ||
                    lower.contains("no copilot") ||
                    lower.contains("403") ->
                    "This GitHub account does not have active GitHub Copilot access."
                cleaned.isNotEmpty() -> cleaned.take(400)
                else -> "GitHub Copilot exited with code $exitCode"
            }
        }
    }

    private val appContext = context.applicationContext
    private val logger = ChatLogger.getInstance(appContext)
    private val alpineManager = AlpineManager.getInstance(appContext)
    private val copilotInstall = CopilotInstallManager.getInstance(appContext)
    private val copilotAuth = CopilotAuthManager(appContext)
    private val manuallyStopped = AtomicBoolean(false)

    @Volatile
    private var activeProcess: Process? = null

    fun stop() {
        manuallyStopped.set(true)
        val proc = activeProcess
        activeProcess = null
        if (proc != null) {
            runCatching { proc.destroy() }
            runCatching {
                if (!proc.waitFor(800L, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                }
            }
        }
    }

    private fun startProcess(
        prompt: String,
        workingDir: String,
        sessionId: String?,
        model: String
    ): Process {
        alpineManager.ensureRootfsConfigured()
        copilotInstall.ensureGlibcRuntime()
        val guestExe = copilotInstall.getGuestBinaryPath()
        val cmdArgs = buildExecArgs(
            prompt = prompt,
            sessionId = sessionId,
            model = model,
            executablePath = guestExe
        )
        val fullCmd = ProotRunner.buildProotArgs(
            context = appContext,
            alpineDir = alpineManager.alpineDir,
            command = cmdArgs,
            workingDir = workingDir,
            extraBinds = ProotRunner.copilotExtraBinds(appContext, alpineManager.alpineDir)
        )
        val pb = ProcessBuilder(fullCmd)
        pb.directory(ProotRunner.getProotTmpDir(appContext))
        val env = pb.environment()
        EnvironmentBootstrapper(appContext).clearedVars.forEach { env.remove(it) }
        env.remove("LD_LIBRARY_PATH")
        val prootEnv = ProotRunner.getProotEnvironment(appContext, alpineManager.alpineDir)
        for ((k, v) in prootEnv) env[k] = v
        env["HOME"] = "/root"
        env["COPILOT_HOME"] = "/root/.copilot"
        env["COPILOT_AUTO_UPDATE"] = "false"
        env["COPILOT_ALLOW_ALL"] = "true"
        env["TERM"] = "dumb"
        env["NO_COLOR"] = "1"
        copilotAuth.readToken()?.let { token ->
            env["COPILOT_GITHUB_TOKEN"] = token
            env["GH_TOKEN"] = token
        }
        pb.redirectErrorStream(false)
        return pb.start()
    }

    suspend fun executeTurn(
        prompt: String,
        workingDir: String,
        sessionId: String? = null,
        model: String = "",
        onSessionStarted: (String) -> Unit = {},
        onTextDelta: (String) -> Unit = {},
        onReasoningDelta: (String) -> Unit = {},
        onToolUse: (CopilotStreamEvent.ToolUse) -> Unit = {},
        onUsage: (TokenUsage) -> Unit = {}
    ): CopilotTurnResult = withContext(Dispatchers.IO) {
        manuallyStopped.set(false)
        var resolvedSessionId = sessionId
        val accumulatedText = StringBuilder()
        var sawDeltaThisTurn = false
        var lastUsage: TokenUsage? = null
        var errorMessage: String? = null
        val stderrBuffer = StringBuilder()

        val proc = try {
            startProcess(prompt, workingDir, sessionId, model)
        } catch (e: Exception) {
            val msg = e.message ?: "Failed to launch GitHub Copilot CLI"
            logger.logError(TAG, msg, e)
            return@withContext CopilotTurnResult(
                sessionId = resolvedSessionId,
                finalResponse = "",
                usage = null,
                isError = true,
                errorMessage = msg
            )
        }

        activeProcess = proc
        runCatching { proc.outputStream.close() }

        val cancellationHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                stop()
            }
        }

        try {
            coroutineScope {
                val stderrJob = async(Dispatchers.IO) {
                    runCatching {
                        BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (stderrBuffer.length < 16_384) {
                                    stderrBuffer.append(line).append('\n')
                                }
                            }
                        }
                    }
                }

                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                        while (isActive) {
                            val line = reader.readLine() ?: break
                            val event = parseEventLine(line)
                            if (event == null) {
                                val plain = line.trim()
                                if (plain.isNotEmpty() && !plain.startsWith("proot ")) {
                                    if (accumulatedText.isNotEmpty()) accumulatedText.append('\n')
                                    accumulatedText.append(plain)
                                    onTextDelta(if (accumulatedText.length == plain.length) plain else "\n$plain")
                                }
                                continue
                            }

                            event.sessionId?.let { sid ->
                                if (resolvedSessionId != sid) {
                                    resolvedSessionId = sid
                                    onSessionStarted(sid)
                                }
                            }

                            when (event) {
                                is CopilotStreamEvent.SessionStarted -> {
                                    resolvedSessionId = event.sessionId
                                    onSessionStarted(event.sessionId)
                                }

                                is CopilotStreamEvent.Text -> {
                                    if (event.isDelta) {
                                        sawDeltaThisTurn = true
                                        accumulatedText.append(event.text)
                                        onTextDelta(event.text)
                                    } else {
                                        val prev = accumulatedText.toString()
                                        when {
                                            prev.isEmpty() -> {
                                                accumulatedText.append(event.text)
                                                onTextDelta(event.text)
                                            }
                                            !sawDeltaThisTurn && !prev.endsWith(event.text) -> {
                                                val sep = if (prev.endsWith("\n")) "" else "\n\n"
                                                accumulatedText.append(sep).append(event.text)
                                                onTextDelta(sep + event.text)
                                            }
                                            event.text.startsWith(prev) -> {
                                                val suffix = event.text.removePrefix(prev)
                                                if (suffix.isNotEmpty()) {
                                                    accumulatedText.append(suffix)
                                                    onTextDelta(suffix)
                                                }
                                            }
                                        }
                                        sawDeltaThisTurn = false
                                    }
                                }

                                is CopilotStreamEvent.Reasoning -> {
                                    onReasoningDelta(event.text)
                                }

                                is CopilotStreamEvent.ToolUse -> {
                                    onToolUse(event)
                                }

                                is CopilotStreamEvent.TurnCompleted -> {
                                    event.usage?.let {
                                        lastUsage = it
                                        onUsage(it)
                                    }
                                }

                                is CopilotStreamEvent.Error -> {
                                    errorMessage = event.message
                                }
                            }
                        }
                    }
                }

                withTimeoutOrNull(3_000L) { stderrJob.await() }
            }

            val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
            val stderrText = stderrBuffer.toString().trim()
            val isManualStop = manuallyStopped.get()

            if (!isManualStop && (errorMessage != null || (exitCode != 0 && accumulatedText.isEmpty()))) {
                val raw = errorMessage ?: stderrText
                val friendly = classifyCopilotFailure(raw, exitCode)
                logger.logCopilot(
                    "Copilot turn failed (exit=$exitCode): $friendly",
                    "rawError=${raw.ifBlank { "(none)" }}\nstderr=${stderrText.ifBlank { "(empty)" }}",
                    LogLevel.ERROR
                )
                if (exitCode != 0) {
                    com.androidworkspace.runtime.CopilotDiagnostics.logCrashDiagnostics(
                        context = appContext,
                        trigger = "CopilotStreamAdapter.executeTurn",
                        exitCode = exitCode,
                        extraContext = raw.ifBlank { stderrText }.take(400)
                    )
                }
                CopilotTurnResult(
                    sessionId = resolvedSessionId,
                    finalResponse = accumulatedText.toString(),
                    usage = lastUsage,
                    isError = true,
                    errorMessage = friendly
                )
            } else {
                logger.logCopilot(
                    "Copilot turn finished (exit=$exitCode, manualStop=$isManualStop)",
                    "responseLen=${accumulatedText.length}, sessionId=${resolvedSessionId ?: "none"}"
                )
                CopilotTurnResult(
                    sessionId = resolvedSessionId,
                    finalResponse = accumulatedText.toString(),
                    usage = lastUsage,
                    isError = false,
                    errorMessage = null
                )
            }
        } catch (e: CancellationException) {
            stop()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error streaming Copilot turn", e)
            CopilotTurnResult(
                sessionId = resolvedSessionId,
                finalResponse = accumulatedText.toString(),
                usage = lastUsage,
                isError = true,
                errorMessage = e.message ?: "Copilot stream error"
            )
        } finally {
            cancellationHandle?.dispose()
            if (activeProcess === proc) activeProcess = null
            runCatching { proc.inputStream.close() }
            runCatching { proc.errorStream.close() }
        }
    }

    suspend fun runOneShot(
        prompt: String,
        workingDir: String = "/root",
        model: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val result = withTimeout(ONE_SHOT_TIMEOUT_MS) {
                executeTurn(
                    prompt = prompt,
                    workingDir = workingDir,
                    sessionId = null,
                    model = model
                )
            }
            if (result.isError && result.finalResponse.isBlank()) {
                Result.failure(IllegalStateException(result.errorMessage ?: "Copilot request failed"))
            } else {
                Result.success(result.finalResponse)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
