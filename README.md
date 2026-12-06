# PANTHEON

**Current version: v0.36.0** — Android personal dashboard and AI orchestration app.

## Current features

- **Home:** procedural weather landscape, compact weather summary, AI dashboard (VOICE unread/latest message, enabled ROUTINE tasks, next execution and recent results), module navigation.
- **Weather:** Open-Meteo forecast and air quality, JMA warnings and radar, hourly and 10-day forecasts, six swipeable detail pages.
- **Clipboard / Notes:** local text history and independent notes; clipboard capture while the app has focus and on return, plus Android text sharing.
- **Notification management:** opt-in listener, local history, app/time grouping, unread/search, ongoing notifications in memory, user-selected retention (7/30/90/365 days or indefinite).
- **System analysis:** battery, memory, storage, network and OS-provided app usage data; optional background samples.
- **NEXUS:** project/thread chat with ChatGPT, Mogador and COLOSSEUM via the existing Sites endpoints.
- **INBOX / ROUTINE / VOICE:** persistent local receipt and server ACK, AI-originated messages, device-owned scheduled tasks, execution history and native Markdown reports. JobScheduler is best-effort; no exact-alarm guarantee. Muse needs an available listener. AI-originated legacy routine reports are retained.
- **Diagnostics:** bounded local fault counters without message content, prompts, credentials or exception messages.

## Build and verification

JDK 17, Gradle 8.9, Android SDK 35; min SDK 26, target SDK 34.

`gradle :app:assembleDebug`

GitHub Actions runs host-side tests (routine schedules, inbox synchronization, notification retention, Inbox schema migrations, bounded network responses), builds the APK and verifies its signature. Repository CI requires the persistent signing secret; no temporary signing fallback. Host-side tests do not replace Android device testing.

## Privacy and limits

API credentials use Android Keystore AES-GCM; fixed HTTPS endpoints, no redirects, bounded responses. Android backup is disabled. Local notification history is app-private SQLite, not field-level encrypted; retention defaults to indefinite to avoid destructive upgrades. AI requests send the relevant payload to the selected provider. OS-managed permission, share and notification controls remain native. Weather uses foreground location; no background location tracking. Device-owned tasks may be delayed by Android and depend on provider availability and permissions.

## Architecture

`MainActivity` hosts navigation, the home page and shared weather-data lifecycle. `AiDashboard` renders AI status; `WeatherScreen` owns detailed weather views, radar and its lifecycle. `HomeUi`, `InboxUi`, `PantheonDialog`, `PantheonHeader` and `PantheonMenu` handle reusable presentation; `ReportMarkdown` renders reports. `SitesTransport` and `BoundedResponse` share network primitives. Stores, JobServices, credential handling and API clients remain separate. Package and manifest identities are preserved.

See [quality improvements](docs/quality-v0.23.0.md) and [refactoring notes](docs/refactor-v0.24.0.md).

## Release history

v0.2.0: local weather dashboard and detail screen. Tap the large weather summary to open hourly and 10-day forecasts, sunrise/sunset and current metrics. Foreground location permission only; coordinates rounded to 0.001 degrees and sent to Open-Meteo over HTTPS. Cached forecast carries its fetch time. Updates on foreground entry (5 minute throttle) and every 5 minutes in foreground. Other modules remain mock data. Weather alerts and radar are not implemented. Source: https://open-meteo.com/ .

Build: JDK 17, Gradle 8.9, Android SDK 35, `gradle :app:assembleDebug`.

## v0.3.0
- Temperature range bars use full opacity and show the shared scale; wind direction uses Japanese 16-point compass.
- Extended Open-Meteo forecast variables, hourly precipitation, lunar data, and CAMS/Open-Meteo air quality; missing data shown as —. Extended forecast failure falls back to the basic forecast.
- JMA nowcast displayed in an on-demand WebView, using the most recently fetched rounded device coordinates, with full-screen and external browser options. No custom radar map or background location.
- Official warning page link only; no automatic warning ingestion, Japanese pollen or independent lifestyle indices.

## v0.4.0
- Foreground GPS -> Japanese municipality -> JMA area.json hierarchy -> R8 warning JSON. Warning summary on home and detail. Unknown/failed responses are not reported as clear. River flood warnings are not included; use official page.
- Compact radar hides recognized interactive controls only, preserves attribution/time, opens original interactive radar on tap. DOM diagnostic can be copied for site-specific adjustment; selectors are best effort pending device verification.

## v0.5.1
- Shared rounded theme-aware PantheonMenu; update action moved into menu, pull down at top of weather page to refresh.
- JMA compact radar starts at zoom 11. Attempts Leaflet invalidateSize after CSS changes; actual WebView resize fallback and diagnostic log include Leaflet state. Device validation pending.
- CI requires PANTHEON_SIGNING and verifies APK signature before uploading. No temporary signing fallback.

## v0.5.2
- Keep the compact radar WebView attached while weather data changes; remove repeated resize observers and delayed redraw loops. Single initialization with one hidden native resize fallback.
- Restore detailed weather card immediately below radar; remove its duplicate menu item.
- Shared menu uses monochrome Canvas line icons rather than platform glyphs/emoji.

## v0.6.0
- Clipboard history in My Modules and Android text share sheet. Local SQLite storage, deduplication, search, pin, copy, full text, share and deletion. Text only; no automatic expiration or item count cap.
- Android standard clipboard capture while PANTHEON has focus and upon returning to it. This is not a system-wide background recorder on Android 10+. Shizuku-based background capture remains a separate experiment. No clipboard data upload or external storage.
- Existing weather module unchanged; persistent APK signing retained.

## v0.6.1
- Clipboard History and Notes tabs. Notes are independent records, with optional title, full body editing, search, and creation. Existing pinned records are copied to notes during a non-destructive SQLite v1-to-v2 migration. Original history stays intact.
- Two-line body previews; tap opens full content or editor, long press copies body. In-app feedback lasts 700ms; Android system clipboard overlay may still appear independently.
- Shared PantheonHeader with vector back/menu icons and aligned title spacing, applied to clipboard and weather. Shared PantheonFeedback. Existing memo shortcut opens Notes.
- Fixed APK signing retained; no backup or background capture changes.

## v0.7.0
- User-authorized Android notification listener records available text from new and currently active notifications in local SQLite. App grouping, chronological list, search, independent unread state, full detail, app launch, manual notification dismissal and history deletion. No automatic rules or cancellation; OS redaction and omitted group summaries apply.
- Home and module list show only implemented functionality; sample overview, schedule and unfinished module cards hidden. Existing module code retained.
- Existing persistent signing, weather and clipboard storage retained.

## v0.7.1
- Ongoing and foreground-service notifications are held only as current in-memory state by notification key, shown via the notification overflow menu. They are removed on cancellation or listener disconnect. No new persistent history or unread counts for these notifications; previously saved v0.7.0 records remain intact.
- Rich notification text fields and current/historic message bundles are parsed uniformly, with sender, conversation, message time and attachment MIME type when provided. Message fingerprints suppress repeated records within the same conversation scope. Historic messages are initially read. Portable extras are stored as bounded JSON and searchable; unsupported objects/binary attachments are not fetched. Group summaries remain excluded to avoid double-counting.
- Non-destructive SQLite v1-to-v2 migration. No automation or new permission. Fixed signing retained.

## v0.8.0
- System analysis module in Home and Modules: Device and Apps tabs. Live battery, RAM, internal storage, network counters/rates, uptime and thermal readings. Local snapshots and 24h battery chart. Optional persisted 15-minute JobScheduler sampling; actual execution may be delayed by Android. No foreground service.
- App usage access is opt-in via Android settings. Today/7/30/365-day approximate OS usage aggregates, ranking, today's foreground events, last use, and saved notification count. No per-app CPU/RAM, exact screen time, or permanent app-usage archive yet.
- Ongoing notification separation: non-destructive schema v3 hides historical entries with recorded ongoing/foreground-service flags or legacy key/title matching an active ongoing notification. Unclassifiable old entries remain; no application-wide blacklist. Existing records are not deleted.
- Fixed signing retained.

## v0.9.0
- NEXUS module in Home and Modules. Send arbitrary questions to the existing NEXUS Sites API and display asynchronous ChatGPT answers with event delivery status. No site changes.
- Both bearer tokens are entered in the app and encrypted using an Android Keystore AES-GCM key. No bundled secrets or browser cookies. HTTPS redirects disabled; tokens sent only to the fixed NEXUS host.
- Local SQLite history; request ID and exact prompt are persisted before POST. Retry an unconfirmed POST with the same ID and prompt. After receiving a job ID, foreground GET polling every 3 seconds; resume when reopening. No background polling or automatic resubmission.
- Existing modules and persistent APK signing retained. Live Android API verification requires owner-provided tokens.

## v0.10.0
- NEXUS becomes a chronological chat with separate user/ChatGPT bubbles, projects and multiple named threads. Create and rename projects/threads; no destructive actions. Existing jobs migrate non-destructively into the default General project and NEXUS history thread. Existing credentials and signature are unchanged.
- Recent completed turns from the selected thread only are included in the next prompt within the 16,000 UTF-16 unit API limit. Older turns may be omitted or excerpted; full local history remains. Each exact outgoing payload and request ID is persisted before POST; retry uses the same ID and payload. One unresolved send per thread; foreground polling checks all known pending jobs, including other threads. No idle HTTP polling.
- No Sites/API changes. Muse integration, multi-AI mode and background relay are deferred to a later version. Device verification of migration and conversation context is pending.

## v0.11.0
- Per-thread ChatGPT, Mogador and COLOSSEUM modes. Separate encrypted PANTHEON token for MUSE BRIDGE; existing NEXUS credentials retained. Fixed HTTPS hosts; no redirects or bundled tokens. Muse pending/claimed/completed supported.
- COLOSSEUM starts with ChatGPT unless explicitly addressed to Mogador, then alternates or follows exact final-line mentions. @YOU/@STOP stop, and at most six AI replies per user turn. Local Stop prevents further relay, but does not cancel a submitted remote job. Queued relay IDs and exact payloads persist transactionally before POST. Unconfirmed POST requires same-ID retry. Foreground-only relay; resume when reopened. No background service or server changes.
- Delete project or thread with confirmation from menu or list long press. Local records only; remote jobs and data are not deleted. Non-destructive schema v3 migration for remaining history.
- Recent history from the selected thread is transmitted to the chosen provider; in COLOSSEUM both providers see that thread's context. Payload capped at 16,000 UTF-16 units. Device verification pending.

## v0.12.0 — Living Landscape
- Home background uses an original layered Canvas scene, local time and forecast sunrise/sunset, weather code, cloud cover, wind and precipitation. Sun/moon position is illustrative, not an astronomical calculation.
- API 33+ uses an original AGSL cloud shader; older devices, software Canvas and shader errors use a Canvas fallback. Rain/snow, stars and fog are drawn with Canvas. Existing manual theme, temple and other pages are retained.
- Animated precipitation is capped at 20 FPS, clouds at 10 FPS, static scenes refresh once per minute; animation stops outside the visible/focused window and respects the system animator setting. No Samsung assets or dependencies.
- Real-device shader appearance, rendering cost and battery impact require validation.

## v0.13.0 — Procedural Weather V4 Android port
- Java port of the V4 procedural illustration: four time palettes, seven weather types, seeded noise, layered ridges, conifers, valley haze, depth-tested mesh temple (48-sided fluted columns, recessed cella, directional and local lighting), snow-colored roof, stars and moon. No bundled weather images or external dependencies.
- Shared home and weather-detail scene renderer. Weather codes map to clear, partly cloudy, overcast, fog, rain, snow, thunder; sunrise/sunset and local time choose the palette. Original manual color toggle remains a tint. Scene is adapted to the existing hero aspect ratio; Python and Java random generators differ, so this is not pixel-identical to the prototype.
- Generate on one background worker with cancellation on detach, maximum 900px width and 10 MiB LRU cache. Daytime sun moves in 12 time buckets; detailed clouds/terrain are cached, lightweight cloud/fog overlays and particles animate at up to 10/20 FPS while visible; occasional lightning uses a local bolt, not full-screen flashing. Reduced motion uses static effects. No continuous per-frame mesh rasterization.
- Build and real device visual parity, responsiveness, GPU/CPU usage and battery must be verified.

## v0.14.0
- Remove manual moon/sun theme button; keep automatic time/weather palette and header spacing.
- Reuse the last generated frame in memory or an app-private single-file cache when palette matches. On first load or cache miss draw a cheap mountain silhouette instead of an empty gradient; crossfade to the detailed scene for 240 ms, respecting reduced motion. No bundled images. Device verification pending.

## v0.15.0 — Weather detail swipe card
- Six pages: basic metrics, wind/sky, precipitation, sunrise/sunset, moon, air quality. Horizontal swipe or tap a page dot; each page fits its content height. No autoplay or wraparound. The precipitation chart keeps its own horizontal gestures; vertical scrolling remains with the weather screen. Reduced motion disables page transitions.
- Preserve selected page across weather refreshes and activity recreation. Include air data changes in refresh detection. Existing metric builders and data sources are unchanged.
- Weather header menu retains refresh, warnings and sources. Existing hero warning badge, severity, tap action and warning detail panel are unchanged. No dependency or signing changes. Build and device gesture verification pending.

## v0.16.0–v0.18.0
- Opt-in background NEXUS test; persistent local INBOX with save-before-ACK semantics, separate ChatGPT/Muse sender identity and notification receipt.
- Optional periodic receive and per-provider background receive tests; local history migration and sender-scoped message identity.

## v0.19.0–v0.20.0
- ROUTINE and VOICE tabs; device-owned task definitions, daily/weekly/interval schedules, manual execution, durable run records, completion/failure notifications, scheduler tests.
- Existing AI-originated routine metadata remains compatible; local task runs use the ordinary job API.

## v0.21.0–v0.22.0
- Home AI dashboard and compact weather summary; compact task cards, overflow actions, task history, native full-screen reports with basic Markdown and copy.
- Matching weather detail hero; shared application-owned confirmation, selection and form UI with separated destructive actions. OS-owned windows remain native.

## v0.23.0 — Quality
- INBOX save/notify/ACK coordination, rejected-delivery handling, retry/cancellation tests and SQLite migration tests.
- Configurable notification retention and local diagnostic counters.

## v0.24.0 — Refactoring
- Expand dense statements, extract AiDashboard, HomeUi and ReportMarkdown; share HTTPS setup and bounded response reader. Add network reader tests.

## v0.25.0 — Weather separation
- Extract WeatherScreen from MainActivity, including forecast views, six-page detail pager, warning panels and radar lifecycle.
- Preserve shared foreground weather data, route/back behavior, saved selected page, existing data formats and signing.
- Refresh README and document current architecture. Device-level regression verification remains necessary.

## v0.25.1 — ROUTINE deletion visibility
- Exclude archived tasks from the main ROUTINE list, refresh signature, home dashboard and scheduled enqueue selection using the same store query. Disabled tasks remain visible.
- Preserve task definitions and execution history. Access archived tasks from the ROUTINE overflow menu; previously queued or submitted executions retain their existing behavior.
- Add a host SQLite regression test using the actual task queries and archive update. No schema, API, job ID or signing changes.


### v0.26.0 — ホーム画面ウィジェット
- 4×2を推奨する天気・VOICE・ROUTINEの統合ウィジェットを追加。ホーム画面のウィジェット一覧から PANTHEON を選択する。
- 天気は気温・天気・地点・最高最低を表示し、更新時刻は表示しない。最後にアプリで取得した地点の予報を、配置中のみネットワーク制約付き30分周期で更新する（OSによる遅延あり）。バックグラウンド位置取得は行わない。別キャッシュを使用し本体の詳細予報を上書きしない。
- VOICEは未読優先で最新のメッセージと未読件数、ROUTINEは有効な次回予定と削除されていないタスクの最新完了・失敗結果を表示。各領域はタップで対応画面に遷移する。
- ホーム画面にメッセージ本文が表示される点に注意。AIへの新規送信・受信周期の変更・DBスキーマ変更なし。

### v0.26.1 — ウィジェット余白調整
- 端末のウィジェットサイズとフォント倍率に応じて標準・拡大レイアウトを選択。十分な高さがある場合は見出しを上寄せし、気温42sp、天気アイコン34sp、VOICE本文最大3行、ROUTINE文字サイズを拡大。小さい配置では従来の表示を維持。
- 更新処理、クリック遷移、データ内容および4×2の推奨サイズは変更しない。

### v0.26.2 — 天気ウィジェットの密度調整
- 拡大レイアウトの横幅を天気42%、AI58%に配分。地名・気温・天気・最高最低を一つのまとまりにし、気温行の過剰な縦方向の伸長を廃止。情報と更新処理は変更しない。標準の小型レイアウトは維持。

### v0.27.0 — 動的風景 V5
- 遠景・中景・前景の山を距離別に描画し、左側の山影と斜面に地質・陰影を追加。晴天・曇天・雨・霧・雪・雷雨でコントラスト、霞、湿り、積雪表現が変化。
- 平均朔望月から月齢を近似し、夜の月の満ち欠け、月面模様、月光、星の明るさを連動。月の位置は演出用の固定位置で、月の出入り・実際の高度は未計算。背景キャッシュに月齢96段階を追加。
- Java描画テストで天候7種×時間帯4種と月齢6パターンのPNGを生成。CIに比較画像を保存する。Android実機の表示・性能は別途確認。

### v0.27.1 — 霧描写の天候限定
- 山・谷の霧レイヤーは霧（天気コード45/48）の場合だけ描画。晴天・曇天・雨・雪・雷雨では霧帯を撤去し、山肌を見せる。空の雲、降水粒子、距離による空気遠近は維持。
- 背景キャッシュを更新し、28パターンで霧描画の有無を検証するテストを追加。

### v0.27.2 — V4風景復元＋月齢
- v0.26.2の山岳、森林、空、雲、霧、積雪、下部グラデーションを復元。v0.27.0の地形改修およびv0.27.1の霧限定を撤回。
- 月齢、月面、月光による夜景と星の明るさ、月齢キャッシュだけを維持。日中の風景はV4と同じ。比較画像のCI出力は維持。

### v0.28.0 — CHRONOS
- 端末内の一日タイムライン。使用状況アクセス＋明示的な開始操作でアプリ前面化/離脱、画面点灯/消灯、ロック画面表示/解除を保存。15分を目安にJobSchedulerで照会、重複排除、30日保存。Androidの取得可能期間・省電力制約により欠落しうる。
- 既存の通知履歴（アプリ名と時刻だけ）、端末記録の充電状態変化を参照し統合。日付・種別フィルター・件数・消去・停止。外部送信なし、通知本文や入力内容は保存しない。

### v0.29.0 — ATLAS experiment
- Google Play services passive location subscription (30s minimum delivery interval), last-location cache lookup via periodic job (15min nominal), activity transition subscription. No active location request or foreground service. Explicit opt-in; background location and activity permissions required. Registration retry and boot/update recovery, stop/unsubscribe, local 30-day storage, source-separated dedup and cross-source counts. Receipt and measurement times are separate; motion measurement time reconstructed from elapsed realtime. Cache accepts up to 24h old fixes. No Timeline API or transmission of ATLAS records. CHRONOS integration deferred pending device results.

### v0.30.0 — MEMORIA
- Local live cross-source search: notifications (non-ongoing), clipboard, notes, NEXUS, INBOX, routine runs, CHRONOS usage events. Literal Unicode NFKC + case + kana normalization, AND, negative terms, quoted phrase, source and period filters, original text detail and source navigation. No copied index, no AI/network search; asynchronous cancellable full scan. Original retention applies, 60 results per page (up to 600 displayed). ATLAS stays separate during experiment; MIMIR not implemented yet.

### v0.31.0 — MIMIR initial knowledge library
- Manual local knowledge, one-off AI research, opt-in recurring topics, source and run history, JSON template in prompt, bounded validation and quarantine, exact normalized dedup and same-title conflict flag. No automatic verification or overwrite. User-reviewed status is not independent fact verification. Context sharing is optional and restricted to same-topic AI-origin knowledge; manual knowledge never sent automatically. Existing NEXUS/BRIDGE credentials, persisted jobs, 12 runs per rolling 24h, 8 pending, max 20 items, 60 min timeout. MEMORIA searches live knowledge. Further semantic dedup, revision history and independent verification deferred.

## v0.32.0 — JMA current weather reconciliation
- Current weather can use recent JMA high-resolution precipitation analysis at the last accurate foreground location; Open-Meteo forecast values and hourly/daily forecasts remain unchanged.
- Unknown, unsupported, stale and missing tiles fall back to the model. A completely transparent tile without a recognized indexed palette is not evidence of dry weather. Light modeled rain may be suppressed only for a valid dry pixel with adequate cloud/temperature/precipitation inputs. Radar cannot guarantee ground-level rain or determine precipitation phase.
- Details show the observation time and processed intensity class (mm/h), separately from model precipitation (mm). Widget uses a fresh foreground cache when available; background refresh remains model-only.
- JMA source: https://www.jma.go.jp/bosai/nowc/ ; public viewer tile format is not a stable contractual API. Regression cases cover indexed tiles, CRC, freshness, weather fusion and fallback. Live tile and real-device behavior require verification.

## v0.33.0 — Precipitation approach alerts
- Weather menu → 降雨接近通知, disabled by default. Uses JMA nowcast forecast tiles in 5-minute steps up to 30 minutes ahead, and notifies on approach, strong precipitation or a sustained forecast no-echo period. Unknown current conditions are described as precipitation forecast rather than confirmed onset. Radar does not distinguish rain and snow.
- Foreground checks follow weather refresh; background checks use a persisted best-effort 15-minute JobScheduler job only with precise foreground and background location plus notification permissions. No foreground service or exact alarm. Fresh, accurate device location is required, not a stale fixed location. Android power management can delay/skip checks.
- Deduplication by event type, time and location; opt-out cancels the job and notification. Coordinates rounded to 0.001 degrees before selecting public JMA image tiles. No new server, AI or location history.
- PNG decoding handles indexed and raw RGBA data, retains transparent white no-echo versus unpainted unknown, and tries lower zooms on unavailable tiles. Public viewer formats are not contractual APIs; live sampling and device delivery require validation. Regression cases cover classification and alert policy. Source: https://www.jma.go.jp/bosai/nowc/ .

## v0.34.0 — Nowcast-linked landscape precipitation
- Home and weather details share the same LivingLandscape renderer. Its precipitation type and particle count are taken from one current-weather snapshot; non-precipitating codes always draw zero particles. Valid positive JMA nowcast intensity bands map monotonically to 32–300 particles, independently of Open-Meteo accumulation.
- Missing, expired or no-echo radar data where the model precipitation category is deliberately retained use the previous model density. Snow/thunder/freezing categories retain the existing phase policy. Wind, cloud, time, forecast values and alert scheduling are unchanged.
- Counts are illustrative rendering parameters, not physical raindrop counts. Existing CI regression tests cover dry-scene gating, band ordering and fallback; real-device appearance still requires verification.


## v0.35.0 — GATE experiment
- Independent FIT PLACE module in Home and Modules, with an official member-site WebView (https://mypage.fitplace.jp/). First login is performed on the official page; standard WebView cookies and DOM storage remain local and are not cleared on exit. Session lifetime and QR availability are determined by the provider.
- HTTPS exact-host main-frame navigation, mixed content and third-party cookies disabled, normal certificate verification, no JavaScript bridge or credential/QR extraction. External redirects are blocked; the menu provides a browser fallback. Screen capture is blocked on the GATE page. No new permissions, data transmission to AI, or background polling.
- Device test: open GATE, log in, locate the official member QR, exit/reopen and force-stop/relaunch to check session retention; verify entry/exit at the gym. QR-only UI and migration to GORILLA are deferred. WebView compatibility and login persistence are unverified.


## v0.35.1 — GATE offline UI experiment
- Add a separate GATE tab which reads the installed FIT PLACE base APK's assets/public entries directly; no third-party assets bundled or uploaded. Android 9+ and installed FIT PLACE required. Home, login-layout and store-layout entry points use a synthetic origin; no Capacitor bridge or real authentication.
- Separate WebView process and data-directory suffix; cookies, DOM storage, network loads, service-worker network loads, external navigation, autofill and native access disabled. CSP restricts resources to the local origin and blocks remote connections and forms. Never enter credentials in the preview. No real congestion data. The existing member QR tab remains unchanged except tab navigation.
- Installed APK readability, interception under blocked-network mode and Nuxt rendering without native plugins require device testing; blank or partial screens are possible.


## v0.35.2 — GATE offline preview diagnostics
- Permit same-origin Fetch requests to APK-local assets via CSP; external network loads and nonlocal requests remain blocked. No authentication or live API access.
- Remove screenshot protection from the isolated offline preview only; real member QR screen retains protection. Add local load/miss, blocked-request and categorized JavaScript-error counters; no raw console messages, credentials or URL logging. Never enter credentials in the preview.
- Device verification pending. A Nuxt 500 view can have additional causes, including missing build assets or native plugin dependencies.


## v0.35.3 — GATE diagnostics detail
- Offline preview aggregates CSP directive categories and missing asset types without recording raw URLs, console messages or credentials. Network and authentication restrictions remain unchanged. Device verification pending.


## v0.35.4 — GATE offline rendering comparison
- Separate font CSP counts from other errors. Report bounded, deduplicated JS error categories and local script basenames/line numbers only; no raw messages or network URLs.
- Add a static HTML mode (JavaScript disabled) to distinguish packaged HTML rendering from JS startup. The switch resets in-memory diagnostic counters. Existing network, native bridge, cookie and storage restrictions remain unchanged. No live data or authentication. Device verification pending.


## v0.35.5 — GATE combined offline report
- Inspect installed base APK metadata, web asset counts, Nuxt build filenames, expected route presence and Android/WebView versions. Split APK count is reported, not inspected.
- One-button six-condition matrix: home, login layout and store layout with JS enabled/disabled; observe each condition for five seconds, record resource counts, page lifecycle/progress/height, HTTP/WebView errors, bounded sanitized local asset names and JS categories. Late callbacks may overlap observations; content height is not a visual success criterion. Stops when leaving activity. Copy report manually via clipboard; no automatic upload or raw console/remote URL collection.
- No auth, native bridge or external network enabled; existing QR tab unchanged. Device verification pending.


## v0.35.6 — GATE visible congestion capture experiment
- Add independent congestion tab. Enable the dedicated GATE accessibility service and its Android accessibility button; arm capture from GATE, manually open a single store's congestion view in FIT PLACE and press the accessibility button within two minutes. No automatic navigation or passive inspection. Service checks the exact target package, skips editable/password/sensitive nodes, bounds traversal, and consumes the in-memory arm after a valid target capture.
- Strict extraction of visible congestion labels, optional count and optional explicitly formatted store label. Ambiguous candidates are rejected; unknown values stay null. Save latest candidate only in app-private preferences with local capture time (not server sync time); manual JSON copy and deletion. No raw screen text persistence, screen images, credentials, QR extraction or external transmission by this feature. No private API requests. QR tab and offline preview preserved.
- Tests cover parser and wiring. Real FIT PLACE accessibility-tree exposure, Android shortcut behavior, store association and count semantics require device verification; do not interpret candidate values as verified live occupancy.


## v0.35.7 — GATE accessibility shortcut readiness fix
- A connected accessibility service is sufficient to arm capture. OS button availability remains informational rather than blocking setup; actual shortcut callback is separately tracked. Capture still requires the explicit shortcut press within the two-minute arm window, the target package check, and existing sensitive-node exclusions. No automatic capture or expanded permission. Device verification pending.


## v0.35.8 — GATE multi-store congestion capture
- Associate visible store names, counts, conditions and optional displayed update times using node bounds within the congestion section. Reject unresolved, overlapping or duplicate rows; do not infer missing names or numbers. Save schema v2 stores array; old single result remains readable. No additional permissions, automated capture, raw text persistence or external transmission.
- Synthetic geometry regression fixture based on the reported two-store home layout. Real accessibility bounds and text granularity remain unverified; screenshot layout is not proof of node layout.


## v0.35.9 — GATE API connection experiment
- Separate, non-exported API experiment activity in its own process. Manual own-account email login, initial status, login, authenticated status, favorite studio GET, optional explicit logout. Based on v2.1.0 bundled client; current API compatibility and provider permission are not established. User must confirm permitted use before connection. No automatic retry, registration, membership mutation, third-party account token retrieval, impersonation or TLS override.
- HTTPS fixed host and paths, redirects disabled, bounded JSON, in-memory private cookie jar and CSRF, no stored email/password/session. Password field clears on submission. Closing screen discards local session (does not automatically revoke server session); explicit logout is separate. No raw responses, cookies or tokens in diagnostics. Only normalized congestion JSON is copyable. Existing QR, offline preview and accessibility capture unchanged.
- Static configuration test added; live account flow and Android runtime are unverified. The API is not published as a third-party integration.


## v0.35.10 — GATE API error diagnostics
- Inspect bounded JSON error responses (32 KiB), report restricted error code format, coarse message classification and presence of submessages; never display raw response or authentication values. Record presence of user/CSRF and cookie count after successful status calls. No change to login requests, TLS, permission checks or retry policy. Live behavior unverified.


## v0.36.0 — GATE practical views
- Main navigation is member card and congestion. Member-card focus mode hides native tabs, allows pinch zoom, sets temporary 85% brightness and keeps the screen awake until leaving focus mode; the official live WebView page is preserved, including its login, warnings and QR refresh. No QR extraction, image caching or DOM modification. The authenticated site DOM and direct member-card route are not verified; users still navigate to the official member card manually. Existing experiments remain accessible via the menu.
- Congestion view renders normalized API data as store cards with large counts, categorical four-level indicator (not occupancy percentage), official update timestamp if available, and local retrieval timestamp. Unknown values stay unknown; empty results and failures show explicit messages. Login panel hides during authenticated use and diagnostic/JSON copy controls are collapsed by default. The current in-memory session and permission checks remain unchanged; closing the activity still discards the local session. No periodic fetch or new permissions. Device/build verification pending.


## v0.36.1 — GATE automatic member card
- Uses the user-inspected `button[data-testid="footer-button-qr"]` and `.m_modal .qr-container > img` to request the official QR dialog once per foreground attempt. Bounded startup probe, no repeated clicks; normal page fallback when unavailable. Native focus and brightness activate only when the official QR is visible. If the confirmed modal covers the viewport and no other visible modal is present, only its background is made opaque white; all modal contents remain intact. No QR value, image, credentials or page text is read or exported. Closing the official modal restores normal navigation; menu keeps manual member card, mypage, and congestion access. No changes to login, session, network or QR generation. Real-device verification pending.


## v0.37.0 — GATE dashboard and local statistics
- Unified QR and congestion cards with independent refresh. Official QR modal is rendered live inside an isolated viewport; the browser is hidden behind a native cover until the expected modal occupies the viewport. Browser mode in the menu restores the original page for login. No QR export, no forced brightness or keep-awake. Dashboard and stats capture allowed; browser and account settings remain FLAG_SECURE.
- Own-account API cookie session is encrypted using Android Keystore AES-GCM, atomic no-backup file, with server verification at each fetch and a 30-day local cookie cap. Password never persisted. Logout or confirmed session rejection clears local state; transient HTTP errors retain it. Account settings and optional periodic collection are in the menu.
- Local SQLite history deduplicates store/official update (time-only updates scoped to JST date) or 15-minute observation bucket when unknown. 15-minute persisted JobScheduler collection opt-in, subject to Android scheduling and provider permission. Statistics: last 24h trend, last 30 days weekday/hour means, heatmap, min/max, low-average periods with 3+ observations. Missing counts excluded. No claims of server availability or fixed sampling cadence.
- QR refresh reloads the official page and invokes its existing QR button; validity and actual renewal are subject to official behavior. Device validation pending.


## v0.37.1 — Module launcher shortcuts
- Home/module header `＋ アイコン` opens a chooser for 13 optional pinned home-screen shortcuts: weather, MEMORIA, MIMIR, clipboard, notes, notifications, system analysis, CHRONOS, ATLAS, GATE, GATE statistics, NEXUS, INBOX. User approves each pin in the launcher. Distinct module icons; existing pinned IDs marked. Activity targets remain private; all settings, sessions and data are shared with PANTHEON. Weather uses the existing widget-weather route. No separate apps or automatic mass pinning. Launcher support and real-device behavior require verification.
