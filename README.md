# Shahzad premium

Private Android AI client — standalone Phase 1 foundation for **Shahzad premium**.

## Phase 1 included
- Kotlin + Jetpack Compose home, chat, tools and settings screens.
- Dark/light theme toggle and active/inactive text-agent indicator.
- Six API Vault sections: Agent & Text, Picture & Image, Audio & Voice, Video & Translation, GitHub & Build, Security & Private Lock.
- User-supplied keys encrypted at rest with AES-GCM using a key held by Android Keystore.
- PIN verifier using salted PBKDF2-HMAC-SHA256; optional app lock.
- Direct Gemini text-generation requests from the Android app; no application backend or pairing server.
- Inline Media3 video preview with player controls, fullscreen view and a separate DownloadManager action.
- Five tool categories with ten planned slots each (50 planned slots; these are placeholders, not 50 active integrations).
- GitHub Actions workflow builds an unsigned debug APK on pushes to `main` and manual dispatch.

## Build
The workflow uses JDK 17 and Gradle 8.11.1:
```bash
gradle --no-daemon :app:assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`. Download the artifact from the successful GitHub Actions run.

## API setup
Open Settings → Agent & Text API and save your own Gemini API key. The Phase 1 live chat supports Gemini text generation. Image, voice, video-provider, translation and GitHub automation integrations are not yet implemented; those vault sections currently store configuration only. A saved key means **saved locally**, not verified as valid or unlimited.

## Security and limitations
API keys are encrypted on the device with AES-GCM and Android Keystore. PIN verification uses a salted PBKDF2-HMAC-SHA256 hash. Client-side applications cannot guarantee API-key secrecy: keys may be exposed while in use on a compromised or instrumented device. Apply provider-side restrictions and quotas, never commit keys or tokens to Git, and rotate any key that may have been exposed.

GitHub token entry is local storage only in this phase; no remote GitHub action is wired into the app. The workflow produces an unsigned debug APK for testing, not a signed Play Store release.


## Phase 2 — section-wise tools

- The visible product name is standardized as **Shahzad premium**.
- A five-section tool registry defines 50 tools; the loader displays only the selected section's 10 tools at a time.
- Study & Writing (tools 1–10) run through the user's saved Gemini text API key.
- VIP Code & Change History (tools 11–20) run Gemini analysis on user-supplied code, errors, diffs and build logs, and generate code-change, audit, rollback and release-note proposals.
- Direct GitHub repository reads/writes, persistent change archives, actual snapshot/rollback operations and running Android builds from inside the app are not connected; these tools do not claim to perform those actions.
- Sections 3–5 contain Media (21–30), Visual Studio (31–40) and Developer (41–50) tools.
- Tool status is honest: a saved API key is not proof of provider validity; tools marked planned are not presented as live.
- No backend server or pairing code is introduced. API calls remain direct from the Android client. Avoid embedding keys in source code or commits.


## Phase 2 tool behavior

The app loads one selected mode at a time (10 tools per section, 50 catalog entries total). Study and code-analysis modes use the configured Gemini text API directly from the Android app. Code tools analyze only the content the user supplies and produce reviewable proposals or audit-record drafts; they do not silently edit files, access GitHub, persist an archive, roll back commits, or run builds. Provider availability, quotas and network connectivity still apply.

## Phase 3 — Media and Video Translation (tools 21–30)

- The media mode contains ten named tools and loads only its own ten entries.
- Working local utilities: HTTP/HTTPS source-format analyzer (21), estimated SRT formatter (24), and audio format/bitrate planner (27).
- Text-based AI helpers (25 video-caption translation, 26 voiceover script preparation, and 30 bilingual caption alignment) call the Gemini text endpoint directly using the corresponding saved vault key. These keys must be Gemini API keys for this current implementation; a saved key does not prove provider validity.
- Audio extraction (22), audio transcription/file upload (23), thumbnail/frame extraction (28), and measured media metadata extraction (29) are explicitly marked pending/not set. The current app does not claim these media-processing adapters are implemented.
- The inline Media3 player supports play/pause, seeking, mute/volume, fullscreen, and a separate DownloadManager action. Download status is shown as idle, downloading, completed or failed, with user-facing error text.
- Preview and downloads require a direct, accessible media URL; webpage URLs, DRM-protected streams, unsupported codecs, or server restrictions may fail. Downloading is subject to Android/system and source-server limitations.
- No app backend or pairing code was added. Keys remain in the local encrypted vault. No unlimited-use claim is made.

## Phase 4 — Visual Studio (tools 31–40)

- Section 4 is now Visual Studio; tools 31–40 replace the former productivity placeholders. Section 5 remains Developer tools 41–50. The app loads only the selected section's ten tools.
- On-device helpers (no API key): 31 image prompt structure, 32 style/composition plan, 35 starter light/dark theme tokens, 36 icon/badge concept, 37 Mermaid flowchart text, and 39 visual asset checklist.
- Gemini text helpers: 33 caption/alt-text draft uses the Picture & Image API Vault key (image_key); 34 UI layout/wireframe plan, 38 poster/thumbnail copy, and 40 prompt/visual-plan review use the Agent & Text API Vault key (agent_key).
- For tools 33, 34, 38 and 40, a saved key only means locally stored. This implementation calls the Gemini text-generation endpoint; use a Gemini API key in the mapped vault field. Missing keys show Not Set; failed requests show Error with the provider/network message where available.
- Tool 33 currently accepts a written description of the image. Actual image-file selection, upload and vision/multimodal analysis are Pending. None of these tools renders or edits an image; tool 31 creates a prompt for a separate image-generation service. UI wireframe output is a text plan, not a live screen preview.
- Palette values are starter tokens and require contrast/accessibility verification in the finished UI. Diagram tool 37 outputs Mermaid text; it does not render a diagram image.
- No backend server or pairing code was added. API requests run directly from the Android client and use the existing encrypted local API Vault. No unlimited-use claim is made.
## Phase 5 — Smart single-chat routing and Developer tools (41–50)

- Home chat now runs a local intent router across the 50 registered tool definitions. It shows the automatically selected tool, section, readiness label and a heuristic match score. The score is not a probability or an AI confidence guarantee.
- The router uses explicit intent phrases for specialist tools. General, short or unmatched questions fall through to Tool 5 (Q&A) instead of being blocked as unclear. Manual tool selection remains higher priority; the Home screen's “Use automatic routing” action clears it.
- The Tools page continues to respect the section and tool manually selected by the user. Manual mode does not silently replace the selected tool.
- Tool 41 creates an on-device workflow/tool-sequence draft; 42 creates a multi-step plan; 43 summarizes supplied context through Gemini (agent_key); 44 compares options through Gemini (agent_key); 45 creates a local action checklist; 46 reviews supplied material through Gemini (agent_key); 47 converts supplied lines to a numbered list/table locally; 48 generates clarification questions through Gemini (agent_key); 49 creates a local session handoff template; 50 reports local Vault readiness without displaying secret values.
- Tools 41, 42, 45, 47, 49 and 50 are on-device utilities. Tools 43, 44, 46 and 48 require the Agent & Text Vault field to contain a Gemini API key. Missing keys show Not Set; provider/network failures show Error.
- Tool 50 can only confirm whether values are saved and decryptable locally; it cannot validate provider-side key/token validity, quota, GitHub permissions or remote service availability without making a corresponding provider request. Secret values are never included in its report.
- Automatic routing is keyword/phrase based, not a trained semantic model. It uses a general Q&A fallback when specialist intent is not clear. Users can open Tools and manually select a section/tool at any time.
- No backend server, pairing code, hidden unlimited-use setting or unlimited claim was added. Network AI calls continue directly from the Android client using the encrypted local API Vault.


## Phase 6 — Resilient AI, model normalization and safe public fallback

- The primary Gemini model defaults to `gemini-3.5-flash-lite`. Model values are normalized to a plain model ID; inputs such as `models/<model-id>` or a full GenerateContent URL are reduced to the supported ID form before the request is built.
- The configured primary model is followed by the three user-configured backup slots and built-in fallback IDs: `gemini-3.1-flash-lite`, `gemini-3.6-flash`, and `gemini-3.8-flash`. Provider access and availability still depend on the user's API key, project and current service capacity.
- Gemini requests use the `x-goog-api-key` header rather than placing the key in the request URL. Transient failures receive a bounded retry; unsupported model IDs move to the next configured model.
- If Gemini is unavailable or no key is saved, ordinary public questions are sent through the public-source lookup only after a privacy filter. Credentials and obvious personal identifiers are not sent to public search services.
- The public lookup checks Wikipedia summaries and DuckDuckGo Instant Answers. A successful result is language-processed and cleaned before display. If public sources are also unavailable, the app gives a short, non-technical notice instead of exposing raw provider errors or pretending an answer was verified.
- Chat and related-MCQ error panels do not display raw provider messages, model-format errors, API-key instructions or internal routing/debug text. Escaped newline sequences are normalized for display.
- Owner/maker questions are answered deterministically with `Owner Shahzad hain.` without requiring an API key. The math solver also has regression coverage for natural-language quadratic questions.
- Public book-catalogue crawling and the unused Open Library catalogue source have been removed. Study PDFs and notes are handled through the private on-device file library and chunk lookup; this does not imply Google Drive cloud sync.
- The answer prompt retains the five-step accuracy workflow. Tool selection defaults to the general Q&A tool when no specialist route matches; manual selection remains available.
- No backend server, pairing code, hidden unlimited-use setting or unlimited claim was added. The Android APK remains an unsigned debug build for testing.

## Shahzad premium — dual interface, encrypted hub and Render backend

The feature branch includes the Node.js/PostgreSQL server in `backend/`, a Render Blueprint (`render.yaml`) and the Android client integration. **The backend is not deployed by a Git commit alone.** Import the GitHub repository into Render, deploy the Blueprint, configure Google Drive OAuth and verify the HTTPS health endpoint before expecting online chat or central monitoring to show as connected.

Render deployment guide: [docs/RENDER_DEPLOY_AND_GOOGLE_DRIVE.md](docs/RENDER_DEPLOY_AND_GOOGLE_DRIVE.md)

GitHub Copilot implementation prompt: [docs/COPILOT_RENDER_SERVER_PROMPT.md](docs/COPILOT_RENDER_SERVER_PROMPT.md)

Security contract and known limitations: [docs/SECURITY_AND_BACKEND_CONTRACT.md](docs/SECURITY_AND_BACKEND_CONTRACT.md)

The Android CI workflow packages `APK.zip` and `Android.zip` after Gradle compilation and unit tests pass. A CI pass does not prove Render deployment, Google Drive consent, full-device behavior or an independent cryptographic audit. Render Free web services can spin down and Free Postgres expires after 30 days; use persistent paid hosting/database tiers for a production always-on service. The PR stays a draft until all release gates are completed.
