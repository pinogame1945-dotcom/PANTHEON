# PANTHEON v0.24.0 — Refactoring pass

## Scope

- Keep the application ID, namespace, component class names, persistent signing, API routes, authentication headers, DB schemas, preference keys and job IDs unchanged.
- Split the home dashboard from MainActivity into AiDashboard and consolidate identical home layout primitives in HomeUi.
- Extract the native report renderer into ReportMarkdown; preserve the supported Markdown subset and link restrictions.
- Share HTTPS connection setup via SitesTransport, retaining endpoint-specific status codes, JSON validation and response limits. Isolate bounded UTF-8 reading in BoundedResponse and test boundary, closure and error handling.
- Expand dense statements across all 40 production Java source files in this pass. Formatting-only commits verify that the sequence of non-whitespace lexical items (including strings and comments) is unchanged.
- Preserve existing CI tests and make the schema test tolerant of formatting changes.

## Source responsibility map

| Domain | Classes |
| --- | --- |
| Home | MainActivity, AiDashboard, HomeUi |
| Shared presentation | PantheonHeader, PantheonMenu, PantheonDialog, PantheonFeedback, InboxUi, ReportMarkdown |
| Shared transport | SitesTransport, BoundedResponse |
| Credentials | NexusCredentials |
| NEXUS | NexusActivity, NexusClient, NexusConversation, NexusStore, NexusBackgroundJob |
| INBOX | InboxActivity, InboxClient, InboxStore, InboxSync, InboxJob |
| ROUTINE | RoutinePanel, RoutineStore, RoutineSchedule, RoutineJob |
| Notifications | NotificationActivity, NotificationStore, NotificationRetention, PantheonNotificationListener |
| Clipboard | ClipboardActivity, ClipboardStore |
| Monitoring | MonitorActivity, DeviceMonitor, MonitorJob |
| Weather | Weather, JmaWarnings, LivingLandscape, ProceduralWeather; detail UI still in MainActivity |
| Diagnostics | Diagnostics |

## Deferred

Package/directory relocation, complete MainActivity weather extraction, encryption migration, broader UI consolidation, and Android instrumentation tests. These require separate, controlled changes. Source formatting is a conservative statement expansion, not full Google Java Style compliance. Real-device visual equivalence and live endpoint communication remain to be tested.
