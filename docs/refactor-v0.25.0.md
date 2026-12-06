# v0.25.0 — Weather screen separation

The host Activity owns navigation and the shared Weather instance, location permission callbacks, foreground refresh and instance state. WeatherScreen owns the detailed view tree, selected detail page, warning/source dialogs, menus, refresh debounce, and radar WebView lifecycle. Home warning badges delegate to the same controller. No new Activity or manifest entry is required.

MainActivity: 1,668 lines before extraction; approximately 620 after. UI layout, forecast queries, radar JavaScript, source attribution, gesture rules and existing settings are intentionally retained. No credentials, database schema, API or scheduler behavior changes.

Verification: existing CI suite and signed build; real-device checks needed for home warning panels, weather open/back, all six swipe cards, refresh and radar lifecycle. Package relocation and notification encryption remain deferred. Gmail automation is not changed.
