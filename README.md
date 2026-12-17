# TVXueTang English

TVXueTang English is a **family learning TV app for children**: kids answer questions and study on the TV to earn screen time, while parents manage questions, review progress and wrong answers, and repair TV permissions from their phone.

This is the English edition of TVXueTang (based on LearnOnTV): **a clean English-only interface, no large-language-model API setup, and no keys required**. Parents can import their own questions, or copy the built-in prompt, send it to ChatGPT / any AI, and paste the generated JSON back into the app.

> The repository is public. APKs are published under the fixed Release tag `en-build`, so a phone can scan the QR code and download them directly. See [LICENSE](./LICENSE) for licence terms (personal, non-commercial family use).

---

## 1. Download and install

Every push to `main` builds all three APKs with GitHub Actions and overwrites the fixed `en-build` tag:

| APK | For | Fixed direct link |
|---|---|---|
| `TVXueTang-English-TV.apk` | Smart TV / TV box / projector | `https://github.com/Heiyixiake/TVXueTang-English/releases/download/en-build/TVXueTang-English-TV.apk` |
| `TVXueTang-English-Mobile.apk` | Android phone / tablet (study app) | `https://github.com/Heiyixiake/TVXueTang-English/releases/download/en-build/TVXueTang-English-Mobile.apk` |
| `TVXueTang-English-Parent.apk` | Android phone (parent app) | `https://github.com/Heiyixiake/TVXueTang-English/releases/download/en-build/TVXueTang-English-Parent.apk` |

The application IDs are `com.tvxuetang.en.tv`, `com.tvxuetang.en.mobile` and `com.tvxuetang.en.parent`, so this edition can be installed alongside other editions. The QR code on the TV welcome page points to the fixed parent APK direct link (centralised in `AppLinks.kt`). In-app update checks read `update.json` from the `main` branch.

If the GitHub link is slow, you can use the Gitee mirror for the parent APK:
`https://gitee.com/jelly-mulberry/tvxuetang-en-apk/releases/download/en-build/TVXueTang-English-Parent.apk`

---

## 2. Quick start

1. Copy `TVXueTang-English-TV.apk` to a USB drive, plug it into the TV, install it and open it.
2. On first launch you see the welcome page. Scan the QR code with a phone to install the **Parent app**.
3. Open the Parent app and grant TV permissions in one step over wireless ADB (overlay, accessibility, usage access, etc.). Enter the TV's IP address, tap "Start fixing", and choose "Always allow" with the TV remote when the prompt appears.
4. Back on the TV, tap "Start learning" and the child can answer questions.

For the full interaction flow see [docs/interaction-flow.md](./docs/interaction-flow.md).

---

## 3. Main features

### 1. Two reward modes (switch in Parent app → Reward settings)

- **Earn time by quizzing (default)**: correct answers reward watch minutes based on question difficulty (defaults: easy 2 min, medium 3 min, hard 5 min; fully customisable). The more they learn, the more they earn, up to a daily watch limit (default 40 min).
- **Daily quota**: finishing the fixed daily rounds unlocks a fixed amount of watch time for the day.

You can also choose the **grade** your child practises (Grades 1–6; leave empty for all grades) and whether questions are read aloud automatically.

### 2. Built-in question banks

The built-in banks contain **570 English questions across Math, English and Science for Grades 1–6**:

- **Math** (45 questions per grade): aligned with the **US Common Core State Standards** and the **UK National Curriculum (KS1/KS2)** — counting, operations, place value, fractions, decimals, geometry, measurement, ratios, percentages, algebra and statistics.
- **English** (30 questions per grade): aligned with **Common Core ELA** and the **UK National Curriculum English** — reading comprehension passages, phonics, spelling, grammar, vocabulary, figurative language and text structure.
- **Science** (20 questions per grade): aligned with the **UK National Curriculum Science (KS1/KS2)** and **NGSS** — living things, materials, forces, light, sound, electricity, Earth and space.

Every question is tagged with `language: "en-US"`, so read-aloud uses English TTS. Bank sources live in [`data/banks/`](./data/banks); the shared bank repository is `Heiyixiake/TVXueTang-English-banks`.

### 3. Question import (no API key needed)

Parent app → Banks → Import supports three ways:

1. **AI generation (recommended)**: tap "Copy question prompt" → paste into ChatGPT / any AI → paste the generated JSON back → import.
2. **Paste JSON text**: paste a JSON document following the format directly.
3. **Import a file**: `.json` / `.docx` / `.pdf` / `.txt`, or drag and drop a file.

Import is forgiving about field names and accepts English or Chinese keys such as `q`, `a`, `k`, `tip`, `choice`, `truefalse` and `fillblank`.

### 4. Learning records and review

- **Records**: daily question counts, accuracy and watch-time statistics.
- **Review book**: automatically collects questions answered incorrectly for repeated practice.

---

## 4. What is simplified

Compared with upstream LearnOnTV, this edition deliberately **removes** complex features to keep the interface clean:

- In-app LLM API setup and AI chat-based authoring (replaced by "copy prompt → external AI → paste import")
- AI essay grading, multi-device admin, third-party integrations (Home Assistant / Telegram / n8n), online-class periods, adult exemptions, app allow/deny lists, forced rest and other advanced rules

The underlying code remains for stability but is not exposed in the UI.

---

## 5. Repository layout

```
app/native/app        Android TV / phone-tablet app (Kotlin + built-in WebView study pages app/web)
app/native/parent     Parent app (grants TV permissions over wireless ADB)
parent-ui             LAN parent management panel (React → build output goes to admin/)
app/web               Built-in TV study pages (strict ES5 for older TV WebViews)
data/banks/           Built-in graded question banks (Math / English / Science, Grades 1–6)
data/seed.json        Built-in 570-question set bundled into the app
data/holidays/        US federal holiday data (bundled, offline)
update.json           In-app update manifest
```

Local builds need JDK 17, Node.js 24, Gradle 8.14.3 and the Android SDK: first run `cd parent-ui && npm ci && npm test && npm run build`, then `cd ../app/native && gradle assembleTvDebug assembleMobileDebug :parent:assembleDebug`. Pushing to `main` runs the same pipeline in CI and publishes the APKs.

---

## 6. Interface and flow change log

Newest first. For the full interaction hierarchy see [docs/interaction-flow.md](./docs/interaction-flow.md).

### 2026-12-17 (v0.7.1, quality pass)

- **Punctuation follows question language**: the TV study scripts now use English punctuation (`,` / `.`) for `en-*` questions and full-width punctuation for Chinese questions. This fixes English read-aloud still using Chinese punctuation.
- **Quiz audio button localized**: the "▶ Play Question Audio" label now comes from `quiz.playQuestionAudio` instead of hard-coded text.
- **Parent app prompt copy fixed on LAN HTTP**: copying the AI question prompt now uses the shared `copyText` helper (native bridge → Clipboard API → `execCommand`), with a manual-copy dialog fallback when clipboard access is unavailable. The default bank name is localized.
- **Parent app strings localized**: the AI question card and the Rules page (`银行 / 规则` title, subtitle, toasts) now go through `t()` (`bank.t379`–`bank.t385`, `rules.t138`–`rules.t140`).
- **Settings page code-split**: `SettingsPage` is loaded as an independent lazy chunk; section metadata stays in the entry bundle via `settings-sections.ts`. Main entry shrank from ~880 KB to ~712 KB.
- **English docs and CI**: `docs/interaction-flow.md`, `docs/install.md`, `docs/README.md` and workflow step names/notes are now in English.
- **Parent panel navigation simplified**: removed the bottom navigation and the "More" sheet; every entry now lives in the home "Manage" grid (Reward Rules / Question Bank / Wrong Book / Learning Report / Reminder / Permissions / Admin Password / Settings). Sub-pages get a back button in the header, and page changes use fade-out / fade-in transitions.

### 2026-12-17 (v0.7.0, first English edition)

- **Full English interface on all four surfaces**: TV study pages, mobile study app, parent app and LAN parent panel (`parent-ui`) are English-only. All `strings.xml` resources, hard-coded UI strings and WebView fallbacks were translated; `en` is now the only locale.
- **English question banks**: 570 questions in 18 banks (Math 45/grade, English 30/grade, Science 20/grade), designed against the US Common Core State Standards and the UK National Curriculum, all tagged `language: en-US`.
- **English read-aloud**: TTS defaults to `en-US` (`en-GB` selectable), with English Edge TTS voices preferred.
- **US federal holidays**: the holiday dataset is now US federal holidays (2025–2031) bundled offline; the app no longer calls Chinese holiday APIs.
- **Separate app identity**: application IDs `com.tvxuetang.en.*`, own release tag `en-build`, own repositories and parent APK mirror; coexists with the Chinese edition.
- **Question prompt** updated to ask for English questions aligned with Common Core / the UK National Curriculum.

### 2026-12-16

- **Parent home screen re-laid out**: replaced the stacked layout with a status card → 2-column "Manage" card grid → one-line progress summary → pause control.
- **Removed unused AI entry points**: removed buttons requiring a model key; replaced with local-only features.
- **Fill-in-the-blank questions restored** in the question bank format.
- **Remote focus response tuned** for older TV WebViews.

### 2026-12-15

- **Parent APK hosted for fast downloads** and QR codes added on the TV welcome page and pairing page.
- **Pairing page QR switchable** between the parent APK download and the web management panel.
