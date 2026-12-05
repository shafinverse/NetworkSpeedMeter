# Network SpeedMeter

A clean, lightweight Android app that shows your internet speed live in the status bar and keeps track of how much data you use.

## Features

- **Live speed in the status bar:** real-time download or upload speed, always visible at a glance
- **Notification details:** current speed plus today's mobile and Wi-Fi usage
- **Data usage history:** daily usage for the last 30 days and a weekly Wi-Fi vs mobile breakdown
- **Speed test:** measure download, upload, and ping, with a 30-day history log
- **Monthly data limit:** set a limit and get alerts at 80% and 100%
- **CSV export:** save your test history to the Downloads folder
- **Customization:** light and dark mode, five accent colors, English and Bangla, and a choice of speed units (KB/s · MB/s or Kbps · Mbps)
- **Responsive layout:** works on phones and tablets

## Download

Get the latest APK from the [Releases](../../releases) page.

1. Download `Network-SpeedMeter.apk` from the newest release
2. Open it on your phone and allow "Install unknown apps" if asked
3. Open the app and allow notifications so the status bar speed can show

## Requirements

- Android 10 (API 29) or higher

## Notes

- Data usage is counted while the app's background service is running. For best results, set the app's battery usage to "Unrestricted".
- If the status bar speed does not appear on Samsung phones, enable "Show silent notifications in status bar" in notification settings.

## Build from source

Open the project in Android Studio and run it, or push to GitHub and let the included GitHub Actions workflow build the APK automatically.
