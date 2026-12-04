# PANTHEON

v0.2.0: local weather dashboard and detail screen. Tap the large weather summary to open hourly and 10-day forecasts, sunrise/sunset and current metrics. Foreground location permission only; coordinates rounded to 0.001 degrees and sent to Open-Meteo over HTTPS. Cached forecast carries its fetch time. Updates on foreground entry (5 minute throttle) and every 5 minutes in foreground. Other modules remain mock data. Weather alerts and radar are not implemented. Source: https://open-meteo.com/ .

Build: JDK 17, Gradle 8.9, Android SDK 35, `gradle :app:assembleDebug`.
