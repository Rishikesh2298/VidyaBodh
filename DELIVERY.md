# VidyaBodh 1.2.1

## Install and migrate

Use the debug APK for device evaluation. Back up your signing material separately. Build with JDK 21 and Android SDK 36 from the repository root.

```sh
./gradlew :app:assembleDebug :app:lintDebug :app:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

An in-place update requires the same signing certificate. Keep 1.1 installed until you have set up the hosted service if you need the personal key connection. Version 1.2 retires that connection and discards its stored key on upgrade. Existing lesson JSON, profile, lecture files and progress need no migration. Topic progress can now include the latest missed custom question. Conversations use a separate private preference file. Delete a chat from Buddy → History. Removing a document from a new prompt does not remove references in earlier messages. Start a new chat to reset context.

## Host the service

Use Node 22 or later. Set these in your hosting provider's secret settings and environment. Never add provider credentials to Gradle, the APK or Git.

| Name | Value |
| --- | --- |
| GEMINI_API_KEY | Required provider credential |
| GEMINI_MODEL | Required model ID supporting images, audio, streaming and JSON schema output on generateContent |
| VIDYABODH_ACCESS_TOKEN | Required random bearer token per student, at least 24 characters each, comma-separated. Generate independently with a cryptographic random generator. |
| GEMINI_FAST_MODEL | Optional lower-cost model for scope classification and query writing |
| BRAVE_SEARCH_API_KEY | Optional. Without it, search uses English Wikipedia |
| PORT | Optional, defaults to 8080 |

Run `node service/server.mjs` or build with `docker build -t vidyabodh-service service`. Deploy behind HTTPS, disable reverse proxy buffering for streaming, limit bodies to 12 MiB and allow at least 100 seconds for upstream responses. Check GET /health, then use Settings → Hosted service → Test and save connection. The health route checks process availability only. Configure provider spending limits independently.

## Processing

- The Android scanner validates content and dimensions, renders PDFs one page at a time, checks exact duplicate page hashes, and runs local Latin or Devanagari OCR. Android 15 and later can read PDF text directly. Older versions use OCR. Edit Pages.LIMIT and FILE_MB to change the defaults of 16 pages and 20 MiB per file. Keep server image count limits aligned. The combined text limit is 64,000 characters. Visual requests cap compressed image data at 5.2 MB.
- The app uses /v1/study for guides, voice, connection checks and Teach-Back. The server handles authentication, provider credentials and model selection. /v2/learn routes page analysis, summaries, custom practice and conversations through task-specific prompts. Provider transport lives in provider.mjs.
- Document analysis sends ordered page previews and extracted text in one request. Chat retains up to 12 recent turns within a character budget and selects overlapping, page-labelled passages by word overlap for long materials. Visual attachments become extracted context after review. Standard chat streams newline-delimited JSON. Web answers finish validation before display.
- Web mode uses a generated query and Wikipedia introductions by default, or Brave Search snippets if enabled. With Brave enabled, the service prefers educational and government domains and maps numbered citations to returned HTTPS links. This validates link provenance, not the truth of every assertion. Review linked sources. Search queries may contain sensitive terms. Avoid confidential material in web mode.
- The custom quiz plans questions by topic and performance, checks answer shape, excerpts and duplicates, then requests independent model review. Rejected sets get up to two retries. Matching uses complete mapping choices. Short answers use accepted strings, numerical grading uses tolerance. Existing mastery and due dates feed Revision. Offline practice continues to use the simpler original method.

## Verification

Run `node --test service/learning.test.mjs` for the deterministic contracts and simulated HTTP checks. To exercise phone storage, OCR, PDF extraction and navigation without changing your regular installation, use a separate debug application ID.

```sh
./gradlew -PisolatedTest :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w in.vidyabodh.app.journey.test/in.vidyabodh.app.Journey
```

Look for both successful result messages and code -1. Rebuild without the property before distributing any APK. The release build needs a production signing key before distribution.

## Release boundaries

This is a device preview. Provider output and latency vary. Larger mixed quizzes can fail validation. Some requests require a retry. Prompt safeguards and review reduce errors but cannot guarantee accurate answers or perfect topic filtering. Formatting covers basic Markdown, syntax keywords and common inline math, with no full TeX engine. Mixed formats depend on topic suitability. Complex handwriting and formulas require review.

The service has per-process quotas of 10 requests per minute and 120 per day per token, with four concurrent requests globally. Restarting resets counters. It stores no account, chat or document database. Provider retention policies still apply. The compatibility route accepts client-supplied prompts from authenticated users. Use only with trusted testers until server-owned legacy tasks, managed identity, shared quotas, abuse monitoring, storage retention policy and privacy review are in place. Local history is scoped to an Android user, with no account separation within a single unlocked phone profile. Temporary pages use private cache, with cleanup on removal, scan lesson creation and subsequent imports. Work runs on an activity worker and can be interrupted on recreation.

## File map

- Branding and controls — vidyabodh.svg, app/src/main/res/drawable/vidyabodh_mark.xml, app/src/main/res/values/strings.xml, StudyUi.java, StudyMotion.java.
- Android behavior — app/build.gradle, MainActivity.java, Pages.java, StudyText.java, StudyService.java, ConnectionStore.java. Java production files live under app/src/main/java/in/vidyabodh/app/.
- Backend — service/server.mjs, service/provider.mjs, service/learning.mjs, service/Dockerfile, service/.dockerignore.
- Tests — app/src/androidTest/java/in/vidyabodh/app/Journey.java and service/learning.test.mjs.
- Guidance — README.md and DELIVERY.md.

## Verification

- Version 1.2.1 debug and release builds passed. Lint reported zero errors and six warnings. The debug APK signature was verified and the update installed on a Galaxy A55.
- Nine Node tests passed. Device checks covered mixed PDF and photo processing, offline guide creation, navigation, a live Study Buddy question and saved connection persistence.
- Hosted checks covered transcription, Teach-Back, summary generation, cited Wikipedia results, visual page interpretation and a single generated quiz question. Some requests needed retries. Full mixed quiz and chat regression testing remains open.

## Hosted preview

Production service at https://vidyabodh-study.vercel.app with a public status page and /health. The Android settings field takes the base URL without /health. Use a separate service token in Settings. The deployment accepts GEMINI_KEY or GEMINI_API_KEY as a sensitive Production variable. Wikipedia provides the default keyless search. The displayed search links refer to the retrieved articles. No Brave key is needed. Vercel hosting may reject large requests before they reach the service. Split long recordings or large image batches when necessary.

For Vercel, deploy the service folder including api/index.mjs, index.html, vidyabodh.svg, vercel.json, server.mjs, learning.mjs and provider.mjs. Redeploy after changing environment variables. The Node container entry point still uses GEMINI_API_KEY. This deployment uses uploaded source files and is independent of the GitHub branch.
