package com.androidworkspace.ui.todo

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class ExtractedTodoCandidate(
    val title: String,
    val notes: String = "",
    val priority: TodoPriority = TodoPriority.MEDIUM,
    val category: TodoCategory = TodoCategory.GENERAL
)

data class AiBreakdownResult(
    val subtasks: List<String>,
    val suggestedPriority: TodoPriority? = null,
    val suggestedCategory: TodoCategory? = null
)

object TodoAiParsers {

    private const val MAX_TITLE_CHARS = 80
    private const val MAX_BREAKDOWN_SUBTASKS = 7

    private val FENCE_REGEX = Regex("""```(?:json)?\s*([\s\S]*?)\s*```""", RegexOption.IGNORE_CASE)
    private val BULLET_PREFIX_REGEX = Regex("""^\s*(?:[-*+•]\s*(?:\[[ xX]\]\s*)?|\d+[.)]\s+)""")
    private val MARKDOWN_PREFIX_REGEX = Regex("""^\s*(?:#{1,6}\s+|>\s+|[-*+•]\s+(?:\[[ xX]\]\s*)?|\d+[.)]\s+)""")

    internal fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        val match = FENCE_REGEX.find(trimmed)
        return match?.groupValues?.getOrNull(1)?.trim() ?: trimmed
    }

    fun parseExtractedTodos(rawOutput: String): List<ExtractedTodoCandidate> {
        val cleaned = stripCodeFences(rawOutput)
        if (cleaned.isBlank()) return emptyList()

        val jsonCandidates = parseExtractedTodosFromJson(cleaned)
        if (jsonCandidates.isNotEmpty()) return jsonCandidates

        // Fallback: extract bullet / numbered lines
        val seen = HashSet<String>()
        val results = mutableListOf<ExtractedTodoCandidate>()
        for (line in cleaned.lineSequence()) {
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty()) continue
            if (!BULLET_PREFIX_REGEX.containsMatchIn(trimmedLine)) continue
            val title = trimmedLine.replace(BULLET_PREFIX_REGEX, "").trim()
            if (title.isBlank()) continue
            val key = title.lowercase()
            if (seen.add(key)) {
                results.add(ExtractedTodoCandidate(title = title))
            }
        }
        return results
    }

    private fun parseExtractedTodosFromJson(cleaned: String): List<ExtractedTodoCandidate> {
        val array = extractJsonArray(cleaned) ?: return emptyList()
        val seen = HashSet<String>()
        val results = mutableListOf<ExtractedTodoCandidate>()
        for (i in 0 until array.length()) {
            val entry = array.opt(i) ?: continue
            val candidate = when (entry) {
                is JSONObject -> {
                    val title = entry.optString("title")
                        .ifBlank { entry.optString("task") }
                        .ifBlank { entry.optString("name") }
                        .trim()
                    if (title.isBlank()) null
                    else {
                        val notes = entry.optString("notes")
                            .ifBlank { entry.optString("description") }
                            .trim()
                        val priority = TodoPriority.fromName(entry.optString("priority"))
                        val category = TodoCategory.fromName(entry.optString("category"))
                        ExtractedTodoCandidate(
                            title = title,
                            notes = notes,
                            priority = priority,
                            category = category
                        )
                    }
                }
                is String -> entry.trim().takeIf { it.isNotBlank() }?.let {
                    ExtractedTodoCandidate(title = it)
                }
                else -> null
            } ?: continue

            if (seen.add(candidate.title.lowercase())) {
                results.add(candidate)
            }
        }
        return results
    }

    private fun extractJsonArray(cleaned: String): JSONArray? {
        val direct = runCatching {
            when (val parsed = JSONTokener(cleaned).nextValue()) {
                is JSONArray -> parsed
                is JSONObject -> parsed.optJSONArray("todos")
                    ?: parsed.optJSONArray("tasks")
                    ?: parsed.optJSONArray("items")
                else -> null
            }
        }.getOrNull()
        if (direct != null) return direct

        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start in 0 until end) {
            return runCatching { JSONArray(cleaned.substring(start, end + 1)) }.getOrNull()
        }
        return null
    }

    fun parseBreakdownResult(rawOutput: String): AiBreakdownResult {
        val cleaned = stripCodeFences(rawOutput)
        if (cleaned.isBlank()) return AiBreakdownResult(subtasks = emptyList())

        val jsonResult = parseBreakdownFromJson(cleaned)
        if (jsonResult != null && jsonResult.subtasks.isNotEmpty()) {
            return jsonResult
        }

        // Fallback: extract bullet / numbered lines
        val seen = HashSet<String>()
        val subtasks = mutableListOf<String>()
        for (line in cleaned.lineSequence()) {
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty()) continue
            if (!BULLET_PREFIX_REGEX.containsMatchIn(trimmedLine)) continue
            val step = trimmedLine.replace(BULLET_PREFIX_REGEX, "").trim()
            if (step.isBlank()) continue
            if (seen.add(step.lowercase())) {
                subtasks.add(step)
                if (subtasks.size >= MAX_BREAKDOWN_SUBTASKS) break
            }
        }
        return AiBreakdownResult(subtasks = subtasks)
    }

    private fun parseBreakdownFromJson(cleaned: String): AiBreakdownResult? {
        val obj = runCatching {
            when (val parsed = JSONTokener(cleaned).nextValue()) {
                is JSONObject -> parsed
                is JSONArray -> JSONObject().put("subtasks", parsed)
                else -> null
            }
        }.getOrNull() ?: run {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start in 0 until end) {
                runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
            } else {
                null
            }
        } ?: return null

        val subtasksArray = obj.optJSONArray("subtasks")
            ?: obj.optJSONArray("steps")
            ?: obj.optJSONArray("items")
            ?: return null

        val seen = HashSet<String>()
        val subtasks = mutableListOf<String>()
        for (i in 0 until subtasksArray.length()) {
            val entry = subtasksArray.opt(i) ?: continue
            val text = when (entry) {
                is String -> entry.trim()
                is JSONObject -> entry.optString("title")
                    .ifBlank { entry.optString("text") }
                    .ifBlank { entry.optString("step") }
                    .trim()
                else -> ""
            }
            if (text.isBlank()) continue
            if (seen.add(text.lowercase())) {
                subtasks.add(text)
                if (subtasks.size >= MAX_BREAKDOWN_SUBTASKS) break
            }
        }

        val rawPriority = obj.optString("priority").trim()
        val suggestedPriority = if (rawPriority.isNotBlank()) {
            TodoPriority.entries.firstOrNull { it.name.equals(rawPriority, ignoreCase = true) }
        } else {
            null
        }

        val rawCategory = obj.optString("category").trim()
        val suggestedCategory = if (rawCategory.isNotBlank()) {
            TodoCategory.entries.firstOrNull { it.name.equals(rawCategory, ignoreCase = true) }
        } else {
            null
        }

        return AiBreakdownResult(
            subtasks = subtasks,
            suggestedPriority = suggestedPriority,
            suggestedCategory = suggestedCategory
        )
    }

    fun deriveTodoTitleFromMessage(content: String): String {
        val firstNonBlank = content.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("```") }
            ?: return "Follow-up task"

        var cleaned = firstNonBlank.replace(MARKDOWN_PREFIX_REGEX, "").trim()
        cleaned = cleaned
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (cleaned.isEmpty()) return "Follow-up task"
        return if (cleaned.length <= MAX_TITLE_CHARS) {
            cleaned
        } else {
            cleaned.take(MAX_TITLE_CHARS - 3).trimEnd() + "..."
        }
    }

    fun formatTodoExecutionPrompt(item: TodoItem): String {
        val sb = StringBuilder()
        sb.append("Execute this task: ").append(item.title.trim())
        val ws = item.workspacePath?.trim()
        if (!ws.isNullOrEmpty()) {
            sb.append("\nWorkspace: ").append(ws)
        }
        val notes = item.notes.trim()
        if (notes.isNotEmpty()) {
            sb.append("\n\nNotes:\n").append(notes)
        }
        val unchecked = item.subtasks.filter { !it.isDone }
        if (unchecked.isNotEmpty()) {
            sb.append("\n\nSubtasks:")
            for (sub in unchecked) {
                sb.append("\n- [ ] ").append(sub.title.trim())
            }
        }
        return sb.toString()
    }
}
