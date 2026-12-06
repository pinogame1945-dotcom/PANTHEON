# PANTHEON v0.23.0 quality release

Scope: INBOX acknowledgment correctness, notification retention, bounded diagnostics, and CI regression checks.

- Retention is opt-in; default is indefinite so upgrades do not silently delete existing data. Choices: 7/30/90/365 days or indefinite. Pruning is triggered when the listener connects, records notifications, or notification management opens. No guaranteed deletion while the app is stopped. Existing notification text remains in the app-private SQLite database; encryption migration and physical secure erasure are not implemented.
- Diagnostics are local aggregated counters (stage, count, latest time, exception class). No messages, credentials or exception message strings. They do not prove the absence of faults.
- Host tests exercise the actual synchronization algorithm with a fake adapter, scheduling, retention cutoff, and actual schema migration SQL with SQLite. Android Keystore, actual HTTP endpoints, device notifications, JobScheduler and UI require device/instrumentation verification.
- Existing API credentials, endpoints, task definitions and data schemas are retained. No repository-wide formatting rewrite.
