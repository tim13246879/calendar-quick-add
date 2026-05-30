# Calendar Quick Add

Calendar Quick Add is a small Android app for turning a screenshot of a text conversation into a prefilled Google Calendar event.

The intended flow is:

1. Take a screenshot of a plan in Messages, WhatsApp, Signal, etc.
2. Share the screenshot to Calendar Quick Add.
3. The app sends the screenshot to Gemini for event extraction.
4. Google Calendar opens with the title, time, location, and notes prefilled.
5. You review/edit in Google Calendar and save.

After the Gemini API key is configured once, you do not need to open Calendar Quick Add again unless you want to change settings.

## Features

- Android share-sheet target for `image/*` screenshots.
- Transparent share receiver for the normal workflow, so the settings UI does not get in the way.
- Gemini vision extraction with structured JSON output.
- Prefills Google Calendar through Android's calendar insert intent.
- Web Google Calendar fallback if the calendar app is unavailable.
- No calendar read/write permission.
- In-app model field, defaulting to `gemini-3.1-flash-lite`.
- API key storage using Android Keystore-backed AES-GCM encryption.

## Install

Download the latest APK from the repository's Releases page and open it on your Android phone.

Android will warn that the APK is from outside the Play Store. Allow installation from the browser or file manager you used to open the APK.

For USB debugging installs:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Setup

1. Open Calendar Quick Add.
2. Paste a Gemini API key from Google AI Studio.
3. Keep the default model or enter another Gemini model name.
4. Tap **Save settings**.

The API key is saved on-device. It is not compiled into the APK.

## Daily Use

1. Take a screenshot of a conversation containing a plan.
2. Tap Android's share button.
3. Choose Calendar Quick Add.
4. Wait for the "Extracting event..." toast.
5. Review the prefilled event in Google Calendar.
6. Save it.

If the API key has not been saved yet, sharing a screenshot opens the settings screen.

## Model

The default model is:

```text
gemini-3.1-flash-lite
```

That default was chosen for low-latency, low-cost multimodal data extraction. You can switch the model string in the app without rebuilding.

## Privacy and Security

- Screenshots shared to the app are sent to the Gemini API for extraction.
- The Gemini API key is encrypted with a key generated and stored by Android Keystore.
- The app does not log or display the saved API key after saving.
- The app does not request calendar permissions.
- Calendar data is handed to Google Calendar through an insert intent, where you approve the final event.
- App backup is disabled for the encrypted key preferences.

## Limitations

- The app currently extracts one event per screenshot.
- Relative dates depend on the phone's current date, locale, and timezone.
- If a time is missing, Gemini may infer a sensible default or fail with a toast.
- The generated APK is debug-signed. For Play Store or broader distribution, add a release signing config.
- This is source-first personal tooling, not a reviewed Play Store app.

## Build

Requirements:

- Android SDK with API 35.
- JDK 17.

Build the debug APK:

```bash
./gradlew assembleDebug
```

Run Android lint:

```bash
./gradlew lintDebug
```

Output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Project Layout

```text
app/src/main/java/com/example/calendarquickadd/
  MainActivity.java        Settings/manual fallback screen
  ShareActivity.java       Transparent screenshot share receiver
  GeminiClient.java        Gemini REST call and structured response parsing
  SecurePrefs.java         Android Keystore-backed API key storage
  ImagePreprocessor.java   Screenshot resize and JPEG encoding
  EventDraft.java          Extracted event DTO
  EventTimes.java          Calendar date/time conversion
```

## Development Notes

The app intentionally avoids a backend server. The phone calls Gemini directly so there is no hosted service holding user screenshots or API keys.

The tradeoff is that each user needs their own Gemini API key.
