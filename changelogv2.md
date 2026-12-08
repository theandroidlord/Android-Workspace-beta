# Android Workspace Beta — Changelog v2

## Recent Beta Repo Changes (Since 2026-12-07)

### To-Do List & Main Navigation
- **`99e7eaa`** `fix(test): import Color.luminance extension in ThemePaletteTest`
- **`3f2231b`** `fix(main): pass todoViewModel in NavigationRail MainTabContent call`
- **`28b66a2`** `feat(theme,todo): add 5 pale theme presets and MD3 To-Do List above Terminal`
  - Added baseline `ui/todo/` (`TodoModels.kt`, `TodoRepository.kt`, `TodoViewModel.kt`, `TodoScreen.kt`, `TodoRepositoryTest.kt`).
  - Added 5 pale theme presets in `Color.kt`, `Theme.kt`, `AppSettings.kt`, `SettingsScreen.kt`, and `ThemePaletteTest.kt`.

### Theme & Material You
- **`f081b13`** `fix(theme): wire Material You dynamicColor setting and enable by default on Android 12+`

### Live Voice Mode & Chat UI
- **`d6f116d`** `fix(ui,voice,widget): balance light mode depth, harden live voice transcript sync, and simplify mid-size widget`
- **`1b59441`** `fix(voice): resolve target conversation on startup and sync transcript regardless of liveCallConnected`
- **`a7d046d`** `fix(voice): sync chat transcript during ongoing live voice conversation`
- **`962804d`** `fix(voice): resolve Kotlin compile errors in MainActivity, ChatScreen, and LiveVoiceOverlay`
- **`41f9a01`** `feat(voice): add minimized Voice Mode dock, image upload, and cross-tab floating pill`

### Home Screen Widgets
- **`7122f1d`** `fix(widget): tint Product Sans & progress masks dynamically for dark mode; polish MD3 minimized voice dock`
- **`2067745`** `feat(widget): use Product Sans Bold across widget and polish quota limit bars`
- **`5c75b95`** `feat(widget): Material 3 Expressive widget redesign and launcher previews`

---

## Super To-Do List v2 — P0 Features (Layman Guide & Use Cases)

### 1. Execute with AI (`A1`)
- **What it is:** A "Play" button right on a task card that sends the task straight to the AI coding assistant to start working on it.
- **Use case:** You wrote down *"Add dark mode toggle to Settings"* earlier. Instead of opening Chat and typing out the whole explanation again, you tap Play—and the AI immediately starts building it.

### 2. Queue Tasks While AI is Busy (`A2`)
- **What it is:** If the AI is already working on something, tapping Play on more tasks puts them in a line so they run one after another automatically.
- **Use case:** The AI is currently fixing a login bug. You tap Play on *"Update README"* and *"Clean up unused imports"*, lock your phone, and grab coffee—all three get done in order.

### 3. 1-Tap "Mark Done" After AI Finishes (`A3`)
- **What it is:** As soon as the AI finishes a task you sent it, a little popup bar asks if you want to check that task off—no need to switch tabs.
- **Use case:** You're watching the AI finish fixing your bug in Chat. A **"Mark Done"** bar pops up at the bottom; you tap it once and keep moving.

### 4. Turn AI Messages & Chats into Tasks (`A5`)
- **What it is:** Tap any AI reply to turn it into a task, or tell the app to scan a long chat and pull out all the leftover action items for you.
- **Use case:** You had a 20-message debugging session with the AI and it pointed out 3 things you still need to fix later. You tap **Extract To-Dos**, and all 3 become tasks automatically.

### 5. AI Subtask Breakdown & Auto-Organize (`A8`)
- **What it is:** Give the app one big, vague task and let AI split it into a step-by-step checklist (and pick the right priority/category).
- **Use case:** You type *"Migrate login to Google Sign-In"* and hit **Break Down with AI**. In seconds, it adds 5 smaller checkboxes (add dependency, update button, handle token, etc.) so you know where to start.

### 6. Separate Tasks by Project (`B1`)
- **What it is:** Each coding project gets its own task list, plus a shared "Personal/Global" bucket—and it switches automatically when you switch projects.
- **Use case:** When you're working on your Music App, you only see Music App bugs and general reminders—not clutter from your other 4 repos.

### 7. Codebase `TODO:` / `FIXME:` Scanner (`B2`)
- **What it is:** A button that scans all your code files for `TODO:` or `FIXME:` comments you left behind and lets you pull them into your To-Do list in one tap.
- **Use case:** You left `// FIXME: handle offline mode` in 6 different files last month. You run the scanner, pick the important ones, and now they're tracked in your list.

### 8. Save Terminal Errors as a Bug Task (`B6`)
- **What it is:** When a command crashes in the Terminal, tap one button to save the failed command and error message straight into your To-Do list as a high-priority bug.
- **Use case:** Your build fails with a weird Gradle error while you're on the bus. You tap **Save Error to To-Do** so you don't lose the error log, and fix it later.

### 9. Swipe, Drag & Bulk Edit (`C9`)
- **What it is:** Swipe right to check off a task, swipe left to delete it, drag tasks up/down to reorder them, or press-and-hold to select a bunch at once.
- **Use case:** You want to clean up 8 old tasks from last week—press-and-hold one, tap the other 7, and hit Delete once instead of opening 8 menus.

### 10. Smart Shortcut Typing (`C10`)
- **What it is:** Type quick shortcuts like `!urgent`, `#bugfix`, or `@tomorrow` right inside the task title, and the app sets the priority, category, and due date automatically.
- **Use case:** You quickly type `"Fix checkout crash !urgent #bugfix @today"` and hit Enter—no tapping through 3 different dropdowns.

### 11. Home Screen & Lock Screen Widget (`D1`)
- **What it is:** A live To-Do box right on your Android home screen (or lock screen) where you can check off tasks, switch filters, or add a new task without even opening the app.
- **Use case:** You unlock your phone, see *"Push hotfix"* sitting on your home screen widget, tap the checkbox, and put your phone back in your pocket.

---

## Upcoming Roadmap (P1 / P2)
- **P1 (Next):** Bi-directional conversation linking (`A4`), Plan/Artifact & Live Steps sync (`A6`), `/todo` slash command (`A7`), Swarm per-task dispatch (`A9`), Voice brain-dump (`A10`), File/line deep-linking (`B3`), Runnable terminal tasks (`B4`), Headless background verification (`B5`), Git diff & branch checklists (`B7`), Full MD3 Date & Time picker (`C1`), Interactive reminders (`D2`), Share sheet & text selection (`D7`).
- **P2 (Later):** Live Voice `/voice live` hooks (`A11`), Portable `.agya/todos.json` / `TODO.md` (`B8`), Rich Markdown notes (`C6`), "My Day" & collapsible groups (`C8`), Markdown/JSON import/export (`C13`), App & home screen shortcuts (`D5`), Deep-link URI API (`D8`).
