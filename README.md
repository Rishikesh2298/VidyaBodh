# VidyaBodh

VidyaBodh is an Android study companion that turns class notes, whiteboard photos, and lecture recordings into material students can review and practise. It was built to help students move from collecting notes to finding what they understand, what they missed, and what to study next.

## Version 1.2.1

**From information to understanding.** The new ruler-and-book VB logo, animated notebook cards and five-tab layout carry the cream, gold and ink palette into Study Buddy.

1. **Capture → Scan notes** accepts a mix of camera photographs, images and PDFs. Review the queue, reorder pages, crop or rotate, then read locally or send the images for visual interpretation. Check the resulting page references before creating a guide.
2. **Library → lesson → Summary styles** offers quick revision, detailed explanation, exam notes, beginner explanations, concepts, formulas and web research. The first six use your notes. Web mode shows numbered links from search results.
3. **Custom quiz** lets you choose a topic, difficulty, format, question count, feedback and timer. Adaptive practice prioritises weaker concepts. The original on-device quiz remains available.
4. **Buddy** starts a saved conversation. Attach an existing lesson or scan pages. Ask about misconceptions, revision, code or worked examples. Use History to reopen or delete individual conversations.

Cloud actions require the updated service. See [deployment and checks](DELIVERY.md).

## Earlier features

- A themed Android launcher icon and a short animated intro.
- Distinct icons for Home, Capture, Library, and Revision. The active tab indicator slides between sections, and buttons respond with a small press animation.
- A local profile for your display name, class or course, and study goal. Your display name personalises the Home greeting.
- **System default**, **Light mode**, and **Dark mode** under **Settings → Appearance**.
- Task-specific mascot animations for page scanning, audio transcription, study-guide generation, and Teach-Back feedback.

## What you can do

| Feature | How it helps |
| --- | --- |
| **Scan and edit notes** | Take a photo or import one from the gallery. Crop, rotate, or enhance the image, then extract Latin or Devanagari text on the device. Correct the result before saving it. |
| **Record a lecture** | Record and replay a lecture excerpt. With Gemini connected, transcribe the recording and turn the edited transcript into a study guide. |
| **Explore the knowledge map** | Open a concept to review its explanation, prerequisites, and links to the original material when available. |
| **Practise and revise** | Answer questions tagged by concept. The Concept Gap Engine uses missed answers and prerequisite links to suggest what to review, and the revision plan schedules another attempt. |
| **Teach it back** | Record, dictate, or type an explanation. Get feedback against the lesson reference with Gemini, or run an on-device key-term check. |
| **Study offline** | Reopen saved lessons, practise quizzes, review progress, and create a basic study guide from text without connecting a service. Read-aloud uses the phone’s installed text-to-speech engine. |

## Build and install

You’ll need Android Studio or a JDK 17 or later, Android SDK 36, and a phone or emulator running Android 8.0 (API 26) or later. The included Gradle wrapper downloads the build tool and verifies its distribution checksum.

```sh
git clone https://github.com/Rishikesh2298/VidyaBodh.git
cd VidyaBodh
./gradlew :app:assembleDebug :app:lintDebug
```

On Windows, run `.\gradlew.bat :app:assembleDebug :app:lintDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Open the project in Android Studio and select **Run**, or install the APK on an ADB-connected device.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Try the learning loop

1. Open **Photosynthesis** from Home or Library. Choose **Knowledge map → Glucose production → Practise**.
2. Select **Water and oxygen**, then check the feedback and the revision plan. On a fresh sample, the missed answer suggests a prerequisite to revisit.
3. Open **Capture** to scan your own notes, import a UTF-8 text file, or paste text. Correct the draft and choose **Create on device** for basic notes and practice questions.
4. Connect Gemini to try **Generate study guide**, lecture transcription, and source-grounded **Teach-Back** feedback. Review extracted text and transcripts before using them as study material.

## Connect Gemini

### Hosted service

The optional Node.js service keeps the provider key on the server. Build and deploy the container from `service/` behind HTTPS, or run `node service/server.mjs` with Node.js 22 or later for local service testing.

| Environment variable | Purpose |
| --- | --- |
| `GEMINI_API_KEY` | Server-side Gemini API key |
| `VIDYABODH_ACCESS_TOKEN` | Random access token with at least 24 characters |
| `GEMINI_MODEL` | Required multimodal model with JSON and streaming support |
| GEMINI_FAST_MODEL | Optional model for formulating search queries |
| BRAVE_SEARCH_API_KEY | Optional. Defaults to Wikipedia search |
| `PORT` | Optional listen port. Defaults to `8080` |

Set these credentials in the hosting platform’s secret settings or your local environment. In **Settings → Hosted service**, enter the HTTPS base URL and the access token, then test the connection. The service exposes `GET /health` for deployment health checks. Use separate random tokens per student, separated by commas on the server. Remembered service tokens use Android Keystore encryption.

## Architecture and data

- **Android app** — native Java UI, bundled ML Kit OCR, Android recording and playback, and local lesson storage.
- **Study engine** — links quiz results with concept prerequisites and an on-device revision schedule.
- **Cloud processing** — sends the selected text or recording when you confirm a cloud action. The optional proxy authenticates requests and forwards them to Gemini.

Local OCR, editing and saved lesson review work offline. Cloud tools send the selected material after confirmation. Visual analysis sends page images. Study Buddy, summaries and quizzes can send course, goal and topic performance. Web modes also share a generated query with Wikipedia or the configured search service. Conversations and lesson data remain in app-private storage on this device. Anyone using the same unlocked Android profile can access them.
