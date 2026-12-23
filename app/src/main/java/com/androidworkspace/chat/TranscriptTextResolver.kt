package com.androidworkspace.chat

import org.json.JSONObject
import java.io.File

/** Reads response contents from transcripts written during the current turn. */
internal object TranscriptTextResolver {
    fun resolve(homeDir: File, screenText: String, turnStartedAtMs: Long): String? {
        val brain = File(homeDir, ".gemini/antigravity-cli/brain")
        val recent = brain.listFiles().orEmpty()
            .map { File(it, ".system_generated/logs/transcript.jsonl") }
            .filter { it.isFile && it.lastModified() >= turnStartedAtMs - 1000L }
            .sortedByDescending { it.lastModified() }

        for (file in recent) {
            val responses = file.useLines { lines ->
                lines.mapNotNull { line ->
                    val json = runCatching { JSONObject(line) }.getOrNull() ?: return@mapNotNull null
                    val type = json.optString("type")
                    if (type != "PLANNER_RESPONSE" && type != "AGENT_RESPONSE") return@mapNotNull null
                    json.optString("content").trim().ifBlank { null }
                }.toList()
            }
            TranscriptTextMatcher.match(screenText, responses)?.let { return it }
        }
        return null
    }
}
