---
name: readme-screenshots
description: >-
  Render the README pictures (images/screenshot_*.png) from the sample app on the JVM with
  Robolectric and Roborazzi. Use when the user asks for new or updated screenshots, README images,
  "Screenshots neu machen", or after a visible UI change of the assistant screen.
---

# README screenshots

The pictures in `images/` are never taken on a real phone: a real status bar shows the time, the
notifications and the apps of the device. `ReadmeScreenshotTest` renders the sample's
`AssistantScreen` with the demo host on the JVM (Robolectric, native graphics) in a Pixel 10a
window and paints Android's **demo status bar** (12:00, full signal, Wi-Fi, full battery, no
notifications) and the gesture handle on top.

## Steps

1. Make sure no other Gradle job runs on this repository.
2. Render (Git Bash):
   ```bash
   ./gradlew :app:testDebugUnitTest --tests "*ReadmeScreenshot*" -Pscreenshots
   ```
   `-Pscreenshots=verify` compares against the committed pictures instead.
3. Look at every picture before reporting (a contact sheet with Pillow is quickest): each scene
   loaded, no focused field, no leftover conversation, demo bar visible, light and dark.
4. Commit the changed pictures with the change that caused them (commit skill).

Without `-Pscreenshots` the test skips itself, so ordinary test runs are not affected.

## Where things are

| What | File |
|---|---|
| Scenes, demo bar, device insets | `app/src/test/java/com/nmd/assistantKitSample/ReadmeScreenshotTest.kt` |
| The same scenes in English | `app/src/test/java/com/nmd/assistantKitSample/ReadmeScreenshotEnglishTest.kt` |
| Demo data (notes, reminders, user "Alex") | `SampleStore.kt`, `SampleAssistantHost.kt` |
| Output | `images/screenshot_{welcome,flow,summary,result,dark}.png` (German), `..._en.png` (English) |

## Rules

- Only demo data. Never a picture from a device, never a real name or account.
- Every scene starts fresh: stored history, preferences and the conversation the assistant keeps
  for a moment in memory are cleared in `forgetEarlierConversations()`.
- The example sentences are fixed (`AssistantExamples.fixedSeed`), so a re-render changes a
  picture only when the UI changed.