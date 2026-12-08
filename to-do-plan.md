# Android Workspace — Super To-Do List Feature Investigation & Master Plan

> **Purpose:** Comprehensive, codebase-grounded catalog of candidate To-Do List features and developer use cases for **Android Workspace (`android-workspace-beta`)**.  
> **Sorting Guide:** Mark items as `P0 (Now)`, `P1 (Next)`, `P2 (Later)`, or `Skip` as we prioritize.

---

## Current Baseline (`ui/todo/`)
- **`TodoModels.kt`**: `TodoItem` (`id`, `title`, `notes`, `isDone`, `isPinned`, `priority`, `category`, `dueDateMillis`, `subtasks`, `createdAt`, `updatedAt`), `TodoSubtask`, `TodoPriority` (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), `TodoCategory` (`GENERAL`, `CODING`, `BUGFIX`, `REVIEW`, `IDEAS`), `TodoFilter`, `TodoSort`, `TodoStats`.
- **`TodoRepository.kt`**: Thread-safe, atomic JSON persistence (`filesDir/agya_todos.json` via `.tmp` write + rename) exposing `StateFlow<List<TodoItem>>`.
- **`TodoViewModel.kt`**: Reactive `stats` and `filteredTodos` combining search query, status filter, category filter, and 5 sort modes.
- **`TodoScreen.kt`**: MD3 `Scaffold`, `TopAppBar` (search, sort, clear completed + Undo), `TodoProgressCard`, quick-add bar, filter chips, expandable subtask cards, and `TodoEditorBottomSheet`.

---

## A. AI Chat, Agents & Voice Mode Integration

### A1. "Execute with AI" Button on Task Cards
- **Priority:** `[P0]`
- **Use Case:** Tap a Play / Sparkle button on any `TodoItem` card to immediately dispatch the task to the AI coding agent in Chat without manually re-typing context.
- **Behavior:** Switches to `AppTab.CHAT`, composes a structured prompt containing `title`, `notes`, `category`, linked `filePath`/`workspacePath`, and unchecked `subtasks`. Optionally auto-selects `executionMode` (e.g., `"plan"` for `IDEAS`/`REVIEW`, `"accept-edits"` for `CODING`/`BUGFIX`).
- **Touchpoints:** `TodoScreen.kt`, `MainActivity.kt` (`MainTabContent` tab callback), `ChatViewModel.kt` (`sendMessage`, `requestPrefillPrompt`, `setExecutionMode`).
- **Notes:** Offer a toggle between "Prefill in Composer" (review before sending) vs "Send Immediately".

### A2. Queue Tasks During Active Generation
- **Priority:** `[P0]`
- **Use Case:** While the AI agent is busy working on one prompt, the user taps "Queue in Chat" on 2–3 other `TodoItem`s so they execute sequentially without interrupting the current turn.
- **Behavior:** Checks `ChatViewModel.isGenerating`; if `true`, enqueues via `StreamJsonManager.enqueueOrSendPrompt` as a `QueuedPrompt` and shows a snackbar confirming queue position.
- **Touchpoints:** `TodoScreen.kt`, `ChatViewModel.kt`, `StreamJsonManager.kt` (`QueuedPrompt`, `enqueueOrSendPrompt`).
- **Notes:** Respects `AppSettings.queuedMessagesMode`.

### A3. Auto-Complete Linked Task on Agent Turn Finish
- **Priority:** `[P0]`
- **Use Case:** When a task is dispatched to Chat via A1/A2, the user shouldn't have to manually switch back to To-Do List just to check it off after the agent succeeds.
- **Schema:** Track `activeLinkedTodoId: String?` on the active Chat turn / `QueuedPrompt`.
- **Behavior:** When `ChatViewModel.isGenerating` transitions `true -> false` without error, auto-mark `TodoRepository.toggleDone(todoId)` (or show a 1-tap "Mark Done" snackbar if the user prefers confirmation).
- **Touchpoints:** `ChatViewModel.kt`, `TodoRepository.kt`.
- **Notes:** Do not auto-complete if the turn ended with an error or user cancellation.

### A4. Bi-Directional Conversation Linking
- **Priority:** `[P1]`
- **Use Case:** Keep a permanent link between a task and the AI conversation where it was discussed or created, enabling 1-tap context resumption days later.
- **Schema:** Add `linkedConversationId: String?` and `linkedConversationTitle: String?` to `TodoItem`.
- **Behavior:** Tapping the conversation chip on a `TodoItem` switches to `AppTab.CHAT` and calls `chatViewModel.resumeConversation(convId)`. Conversely, `ChatScreen` shows a compact "Linked Tasks (N)" pill in the top bar/header when the active conversation has linked tasks, allowing inline check-off.
- **Touchpoints:** `TodoModels.kt`, `TodoRepository.kt`, `MainActivity.kt`, `ChatScreen.kt`, `ChatViewModel.kt`, `ConversationManager.kt`.
- **Notes:** Gracefully handle deleted conversations by clearing or showing "(Archived)" on the chip.

### A5. Message-to-Todo & Transcript Action-Item Extraction
- **Priority:** `[P0]`
- **Use Case:** Turn a helpful AI response or a long debugging session into structured follow-up tasks without copy-pasting.
- **Behavior:**
  1. *Single Message:* Add "Add to To-Do" to `MessageBubble`'s action menu (`ChatMessage.Agent` / `ChatMessage.Btw`), pre-filling `notes` with the message snippet and setting `linkedConversationId`.
  2. *Full Conversation:* Add "Extract To-Dos" on a conversation (`ConversationManager.exportTranscriptMarkdown(convId)` + `AgyProcessManager.runPrintPrompt`), parsing unresolved action items into a review sheet before saving to `TodoRepository`.
- **Touchpoints:** `MessageBubble.kt`, `ConversationManager.kt`, `AgyProcessManager.kt`, `TodoRepository.kt`.
- **Notes:** Run extraction on `Dispatchers.IO` with a cancellation token so long transcripts don't block UI.

### A6. Plan / Artifact & Live Steps (`update_steps`) Sync
- **Priority:** `[P1]`
- **Use Case:** Persist an AI-generated implementation plan or live `ActivityStepper` checklist so it survives beyond the chat session.
- **Behavior:**
  1. In `ArtifactsSheet`, add "Import as Tasks" for `.md` artifacts—parses `- [ ]` / `- [x]` checkboxes or numbered headings into a `TodoItem` + `TodoSubtask` list.
  2. On `ActivityStepper` (`ChatViewModel.liveSteps`), add "Save Checklist to To-Do" to snapshot `ChecklistStep` items as subtasks.
- **Touchpoints:** `ArtifactsSheet.kt`, `ActivityStepper.kt`, `ChatViewModel.kt`, `TodoRepository.kt`.
- **Notes:** Preserve step completion states (`done` -> `isDone = true`).

### A7. `/todo` Slash Command in Chat Composer
- **Priority:** `[P1]`
- **Use Case:** Power users in Chat can add, list, complete, or run tasks without leaving the keyboard.
- **Behavior:** Extend `ChatSlashCommandParser` with:
  - `/todo add <title>` -> creates a task and posts a system notice.
  - `/todo list` -> renders active/pinned tasks as a system notice in Chat.
  - `/todo done <index|query>` -> marks matching task done.
  - `/todo run <index>` -> dispatches that task as the next prompt.
- **Touchpoints:** `ChatSlashCommandParser.kt`, `ChatViewModel.kt` (`handleSlashCommand`), `StreamJsonManager.kt` (`addSystemNotice`), `TodoRepository.kt`.

### A8. Smart AI Subtask Breakdown & Auto-Triage
- **Priority:** `[P0]`
- **Use Case:** Turn a vague task like *"Migrate auth to OAuth2"* into concrete actionable steps, and auto-infer priority/category on quick-add.
- **Behavior:**
  - Inside `TodoEditorBottomSheet`, add a **"Break Down with AI"** button that calls `AgyProcessManager.runPrintPrompt` (scoped to `activeWorkspace`) and appends 3–7 generated `TodoSubtask`s.
  - Optional **"Auto-Triage"** chip on quick-add to classify `TodoPriority`, `TodoCategory`, and short `notes`.
- **Touchpoints:** `TodoScreen.kt`, `AgyProcessManager.kt`, `AppSettings.kt` (`activeWorkspace`), `TodoRepository.kt`.
- **Notes:** Show a loading indicator inside the sheet and allow editing/removing generated subtasks before saving.

### A9. Swarm Worker Per-Task Dispatch
- **Priority:** `[P1]`
- **Use Case:** Select multiple independent `TodoItem`s (e.g., 4 bugfixes) and fan them out to parallel `/swarm` or `/workflow` workers.
- **Behavior:** In bulk selection mode (`C9`), offer **"Dispatch to Swarm"**. Each selected `TodoItem` becomes a worker assignment, and `SwarmOverviewSheet` completion updates `TodoItem.isDone` / `TodoSubtask.isDone`.
- **Touchpoints:** `TodoScreen.kt`, `ChatViewModel.kt`, `SwarmOverviewSheet.kt`, `TodoRepository.kt`.

### A10. Voice Dictation, Multi-Task Brain-Dump & Daily Briefing
- **Priority:** `[P1]`
- **Use Case:** Capture tasks hands-free while away from the keyboard, or listen to a morning summary of pending work.
- **Behavior:**
  1. *Inline Mic:* Mic button in `TodoScreen` quick-add bar and editor using `VoiceInputManager.startListening()` (zero LLM cost).
  2. *Voice Brain-Dump:* Hold mic to speak multiple tasks in one sentence (*"Fix crash high priority, review PR tomorrow, update README"*); parse into multiple structured `TodoItem`s.
  3. *Read Briefing:* Top-bar/card button using `StreamingTtsPlayer` to read `TodoStats` and top pinned/urgent tasks aloud.
- **Touchpoints:** `TodoScreen.kt`, `VoiceInputManager.kt`, `StreamingTtsPlayer.kt`, `AgyProcessManager.kt`.

### A11. Live Voice Mode (`agy /voice live`) Task Hooks
- **Priority:** `[P2]`
- **Use Case:** During a duplex voice coding session, say *"Add a todo to check memory leaks"* or *"What's on my todo list?"* and have it execute seamlessly.
- **Behavior:** Hook `LiveVoiceCoordinator` / post-turn transcript scanner to detect task intents and read/write `TodoRepository`, narrating confirmations via `LiveVoiceOverlay`.
- **Touchpoints:** `LiveVoiceCoordinator.kt`, `LiveVoiceOverlay.kt`, `TodoRepository.kt`.

---

## B. Workspace, Codebase, Git & Terminal Integration

### B1. Per-Workspace Task Scoping
- **Priority:** `[P0]`
- **Use Case:** Keep tasks for Project A separate from Project B, automatically switching context when changing workspaces.
- **Schema:** Add `workspacePath: String?` to `TodoItem` (`null` = Global/Personal).
- **Behavior:** Add a filter toggle in `TodoScreen` (`Current Workspace` vs `All Workspaces`), synced with `AppSettings.activeWorkspace` and `WorkspacesViewModel.switchWorkspace()`.
- **Touchpoints:** `TodoModels.kt`, `TodoViewModel.kt`, `TodoScreen.kt`, `AppSettings.kt`, `WorkspacesViewModel.kt`.

### B2. Repo `TODO:` / `FIXME:` / `BUG:` Scanner
- **Priority:** `[P0]`
- **Use Case:** Surface technical debt and inline code comments across the active repo directly in the To-Do List.
- **Behavior:** Leverage `WorkspaceManager.searchFilesRecursive()` to scan for `TODO:`, `FIXME:`, `BUG:`, `HACK:` comments, preview them in a bottom sheet, and 1-tap import selected ones as `TodoItem`s with `filePath` + `lineNumber` + `TodoCategory.BUGFIX`/`CODING`.
- **Touchpoints:** `WorkspaceManager.kt`, `WorkspacesViewModel.kt`, `TodoScreen.kt`, `TodoRepository.kt`.
- **Notes:** Deduplicate against already-imported items using `(workspacePath, filePath, lineNumber)` or content hash.

### B3. File, Line & Symbol Deep-Linking
- **Priority:** `[P1]`
- **Use Case:** Jump straight from a coding task to the exact source file/line in `WorkspacesScreen`, or create a task while reading code.
- **Schema:** Add `filePath: String?`, `lineNumber: Int?`, `symbolName: String?` to `TodoItem`.
- **Behavior:**
  - Tapping the file badge on a `TodoItem` switches to `AppTab.WORKSPACES` and opens `previewFile()` scrolled to `lineNumber`.
  - In `WorkspacesScreen` file preview, `CodeSymbol` outline, `DiffViewerSheet`, and `CodeSearchSheet`, add a **"Create To-Do"** action pre-populated with relative path + snippet.
- **Touchpoints:** `TodoModels.kt`, `WorkspacesScreen.kt`, `WorkspacesViewModel.kt`, `DiffViewerSheet.kt`, `CodeSearchSheet.kt`, `MainActivity.kt`.

### B4. Runnable Terminal Command Tasks
- **Priority:** `[P1]`
- **Use Case:** Attach a build, deploy, or maintenance command to a task (e.g., `./scripts/sync.sh` or `npm run lint`) and run it with 1 tap.
- **Schema:** Add `command: String?` and `sessionType: String?` (`AGY_CLI` / `ALPINE_SHELL`) to `TodoItem` (and optionally `TodoSubtask`).
- **Behavior:** Tapping **"Run"** switches to `AppTab.TERMINAL`, sets directory via `TerminalViewModel.openInDirectory(workspacePath)`, and executes `TerminalViewModel.sendText("$cmd\r")`.
- **Touchpoints:** `TodoModels.kt`, `TodoScreen.kt`, `TerminalViewModel.kt`, `MainActivity.kt`.
- **Notes:** Show a confirmation dialog before executing destructive commands if not user-authored.

### B5. Headless Background Verification Tasks
- **Priority:** `[P1]`
- **Use Case:** Attach a test/check command (e.g., `pytest`, `cargo check`) to a task and verify it in the background without leaving `TodoScreen`.
- **Behavior:** Uses `AgyProcessManager.executeInAlpine()` / `executeWithTimeoutInDir()` to run the command, displays exit code + duration badge + expandable stdout/stderr, and optionally auto-marks the task/subtask done when `exitCode == 0`.
- **Touchpoints:** `AgyProcessManager.kt`, `TodoViewModel.kt`, `TodoScreen.kt`.

### B6. Terminal Error-to-Task Capture
- **Priority:** `[P0]`
- **Use Case:** When a command fails in Terminal, capture the error output into a bugfix task in one tap.
- **Behavior:** Add **"Save Error to To-Do"** in `RawTerminalScreen` (alongside copy log / non-zero exit feedback) that extracts the last command + error lines from `session.emulator.screen.transcriptText` into a `HIGH` priority `BUGFIX` task.
- **Touchpoints:** `RawTerminalScreen.kt`, `TerminalSessionManager.kt`, `TodoRepository.kt`.

### B7. Git Diff & Branch-Scoped PR Checklists
- **Priority:** `[P1]`
- **Use Case:** Automatically build a pre-commit self-review checklist from modified files, or keep separate release checklists per git branch.
- **Schema:** Optional `gitBranch: String?` on `TodoItem`.
- **Behavior:** Run `git status --porcelain` via `AgyProcessManager.executeInAlpine()` to generate a `REVIEW` task with one `TodoSubtask` per modified file. Filter/badge tasks by `git rev-parse --abbrev-ref HEAD`.
- **Touchpoints:** `AgyProcessManager.kt`, `TodoModels.kt`, `TodoScreen.kt`.

### B8. Workspace-Portable `.agya/todos.json` & `TODO.md` Sync
- **Priority:** `[P2]`
- **Use Case:** Share project tasks via git across devices/teammates instead of keeping everything only in app-private `filesDir`.
- **Behavior:** Toggle per workspace to mirror workspace-scoped tasks into `<workspacePath>/.agya/todos.json` (or `TODO.md`) and watch/reload on workspace switch.
- **Touchpoints:** `TodoRepository.kt`, `WorkspaceManager.kt` (`exportWorkspaceToZip()`), `AppSettings.kt`.

---

## C. Core "Super To-Do" Productivity & MD3 UX

### C1. Full MD3 Date & Time Picker
- **Priority:** `[P1]`
- **Use Case:** Set exact due dates and times (e.g., *"Friday 3:30 PM"*) instead of only Today / Tomorrow / Next Week presets.
- **Behavior:** Add **"Pick Date & Time"** chip in `TodoEditorBottomSheet` opening Compose Material 3 `DatePickerDialog` + `TimePicker`.
- **Touchpoints:** `TodoScreen.kt`.

### C6. Rich Markdown Notes (Edit / Preview Toggle)
- **Priority:** `[P2]`
- **Use Case:** Write structured notes with code blocks, links, bold text, and inline checklists inside a task.
- **Behavior:** Reuse the app's existing Markdown renderer in `TodoItemCard` / `TodoEditorBottomSheet` with a quick Edit/Preview toggle.
- **Touchpoints:** `TodoScreen.kt`, existing Markdown composable in `ui/chat/`.

### C8. "My Day" Focus View & Collapsible Group Headers
- **Priority:** `[P2]`
- **Use Case:** Reduce overwhelm by focusing only on today's chosen tasks, or grouping the flat list under collapsible headers (*Pinned*, *Overdue*, *Today*, *Upcoming*, *Completed*).
- **Schema:** Add `isInMyDay: Boolean` (or `myDayDate: String?`) to `TodoItem`.
- **Behavior:** Add `MY_DAY` filter + "Add to My Day" action; render sticky/collapsible section headers in `LazyColumn`.
- **Touchpoints:** `TodoModels.kt`, `TodoViewModel.kt`, `TodoScreen.kt`.

### C9. Swipe Gestures, Drag-to-Reorder & Bulk Multi-Select
- **Priority:** `[P0]`
- **Use Case:** Fast triage with one-handed gestures or batch editing 10 tasks at once.
- **Behavior:**
  - `SwipeToDismissBox`: Swipe right -> Complete/Uncomplete; Swipe left -> Delete (with Undo snackbar).
  - `MANUAL` sort mode with drag handles (`orderIndex: Int`) for tasks and subtasks.
  - Long-press any card to enter contextual `TopAppBar` multi-select mode (batch complete, delete, pin, change category/priority, or dispatch to Swarm).
- **Touchpoints:** `TodoModels.kt`, `TodoRepository.kt`, `TodoScreen.kt`.

### C10. Natural Language Quick-Add Parsing
- **Priority:** `[P0]`
- **Use Case:** Type `"Fix memory leak !urgent #bugfix @tomorrow"` in the quick-add bar and have metadata parsed automatically.
- **Behavior:** Pure-Kotlin parser extracts `!low|!med|!high|!urgent`, `#category`/`#tag`, and `@today|@tomorrow|@nextweek` tokens cleanly from the title before calling `addTodo()`.
- **Touchpoints:** `TodoViewModel.kt`, `TodoScreen.kt`.

### C13. Markdown (`- [ ]`) & JSON Import/Export
- **Priority:** `[P2]`
- **Use Case:** Paste a GitHub PR checklist into the app or share/backup the entire To-Do list.
- **Behavior:** Import/export GitHub-flavored Markdown (`- [ ]` / `- [x]`) via clipboard or file, and export/import full `agya_todos.json` via `FileProvider` share sheet.
- **Touchpoints:** `TodoRepository.kt`, `TodoScreen.kt`, `AndroidManifest.xml` (`FileProvider`).

---

## D. Android Ecosystem (Widgets, Notifications & System Hooks)

### D1. Interactive Glance Home Screen & Lock Screen Widget
- **Priority:** `[P0]`
- **Use Case:** Check off tasks, cycle filters, or launch quick-add directly from the Android home screen (and Android 15 lock screen / hub mode).
- **Behavior:** New `TodoGlanceWidget` (`SizeMode.Responsive`: 2x2, 4x2, 4x3) using `AgyaWidgetDesignSystem`, `ActionCallback` checkboxes calling `TodoRepository.toggleDone()`, header filter cycler, and `TodoWidgetSyncManager` observing `TodoRepository.items` on `AgyConsoleApp.onCreate()`.
- **Touchpoints:** `widget/`, `AgyConsoleApp.kt`, `AndroidManifest.xml`, `res/xml/`.

### D2. Local Reminders & Interactive Notifications
- **Priority:** `[P1]`
- **Use Case:** Never miss a due task; mark it done or snooze it directly from the notification shade.
- **Behavior:** `AlarmManager` / `WorkManager` schedules notifications for `dueDateMillis` + optional daily overdue digest. Notification includes **Mark Done** and **Snooze 1h** `PendingIntent` actions handled by a `BroadcastReceiver`.
- **Touchpoints:** `AndroidManifest.xml` (`POST_NOTIFICATIONS`, receiver), `TodoRepository.kt`, `NotificationManager`.

### D5. Android App Shortcuts & Pinned Home Screen Task Shortcuts
- **Priority:** `[P2]`
- **Use Case:** Long-press the app launcher icon for *"New To-Do"* / *"Urgent Tasks"* / top pinned tasks, or pin a specific critical task as its own home screen icon.
- **Behavior:** Static `shortcuts.xml` + dynamic `ShortcutManagerCompat` updates synced with pinned tasks, plus `requestPinShortcut()` from the task card menu.
- **Touchpoints:** `AndroidManifest.xml`, `res/xml/shortcuts.xml`, `WidgetDeepLinkRouter.kt`, `TodoScreen.kt`.

### D7. Share Sheet (`ACTION_SEND`) & Text Selection (`ACTION_PROCESS_TEXT`)
- **Priority:** `[P1]`
- **Use Case:** Share a URL/snippet from any app or highlight text in Chrome/GitHub/Docs and tap **"Add to Agya To-Do"** in the floating text-selection toolbar.
- **Behavior:** Lightweight translucent activity or `MainActivity` intent filter pre-filling `title` and `notes` into `TodoRepository` / `TodoEditorBottomSheet`.
- **Touchpoints:** `AndroidManifest.xml`, `MainActivity.kt`, `TodoRepository.kt`.

### D8. Deep-Link & Automation URI API
- **Priority:** `[P2]`
- **Use Case:** Let widgets, Termux scripts, Tasker, or CI webhooks open or create tasks programmatically.
- **Behavior:** Extend `WidgetDeepLinkRouter` & `WidgetRequest` with `/todo`, `/todo/new`, `/todo/item?id=...`, and `/todo/add?title=...&priority=HIGH&category=BUGFIX`.
- **Touchpoints:** `WidgetDeepLinkRouter.kt`, `MainActivity.kt`, `TodoRepository.kt`.
