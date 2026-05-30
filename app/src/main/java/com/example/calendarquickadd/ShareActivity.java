package com.example.calendarquickadd;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.widget.Toast;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ShareActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        processShare(getIntent());
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        executor.shutdownNow();
        super.onDestroy();
    }

    private void processShare(Intent intent) {
        Uri imageUri = extractImageUri(intent);
        if (imageUri == null) {
            toastAndFinish("Share a screenshot image.");
            return;
        }

        SecurePrefs securePrefs = new SecurePrefs(this);
        String apiKey;
        try {
            apiKey = securePrefs.readApiKey();
        } catch (Exception e) {
            openSettings("Could not read saved API key.");
            return;
        }

        if (apiKey.trim().isEmpty()) {
            openSettings("Open once to save your Gemini API key.");
            return;
        }

        String model = getSharedPreferences("app_settings", MODE_PRIVATE)
                .getString("model", MainActivity.DEFAULT_MODEL);
        Toast.makeText(this, "Extracting event...", Toast.LENGTH_SHORT).show();

        executor.execute(() -> {
            TaskResult result = extractEvent(apiKey, model, imageUri);
            mainHandler.post(() -> handleResult(result));
        });
    }

    private Uri extractImageUri(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return null;
        }

        Uri uri = null;
        Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (extra instanceof Uri) {
            uri = (Uri) extra;
        }

        ClipData clipData = intent.getClipData();
        if (uri == null && clipData != null && clipData.getItemCount() > 0) {
            uri = clipData.getItemAt(0).getUri();
        }
        return uri;
    }

    private TaskResult extractEvent(String apiKey, String model, Uri imageUri) {
        try {
            ImagePreprocessor.ProcessedImage image = ImagePreprocessor.fromUri(getContentResolver(), imageUri);
            EventDraft draft = new GeminiClient().extractEvent(apiKey, model, image, nowContext());
            return TaskResult.success(draft);
        } catch (Exception e) {
            return TaskResult.failure(e.getMessage() == null ? "Extraction failed." : e.getMessage());
        }
    }

    private void handleResult(TaskResult result) {
        if (destroyed) {
            return;
        }

        if (result.error != null) {
            toastAndFinish(result.error);
            return;
        }

        EventDraft draft = result.draft;
        if (!draft.foundEvent) {
            toastAndFinish("No clear calendar event found.");
            return;
        }
        if (draft.title.trim().isEmpty() || draft.start.trim().isEmpty()) {
            toastAndFinish("Gemini could not find enough title/time detail.");
            return;
        }

        openCalendar(draft);
        finish();
    }

    private void openCalendar(EventDraft draft) {
        try {
            EventTimes times = EventTimes.from(draft.start, draft.end, draft.allDay);
            Intent intent = new Intent(Intent.ACTION_INSERT)
                    .setData(CalendarContract.Events.CONTENT_URI)
                    .setPackage("com.google.android.calendar")
                    .putExtra(CalendarContract.Events.TITLE, draft.title.trim())
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, times.startMillis)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, times.endMillis)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
                    .putExtra(CalendarContract.Events.DESCRIPTION, draft.details.trim())
                    .putExtra(CalendarContract.Events.ALL_DAY, times.allDay);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            openCalendarWebFallback(draft);
        } catch (Exception e) {
            toastAndFinish(e.getMessage() == null ? "Check event dates." : e.getMessage());
        }
    }

    private void openCalendarWebFallback(EventDraft draft) {
        try {
            EventTimes times = EventTimes.from(draft.start, draft.end, draft.allDay);
            Uri uri = Uri.parse("https://calendar.google.com/calendar/render")
                    .buildUpon()
                    .appendQueryParameter("action", "TEMPLATE")
                    .appendQueryParameter("text", draft.title.trim())
                    .appendQueryParameter("dates", times.toGoogleDates())
                    .appendQueryParameter("details", draft.details.trim())
                    .appendQueryParameter("location", draft.location.trim())
                    .appendQueryParameter("ctz", ZoneId.systemDefault().getId())
                    .build();
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            toastAndFinish("No calendar app found and web fallback failed.");
        }
    }

    private void openSettings(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void toastAndFinish(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    private String nowContext() {
        ZonedDateTime now = ZonedDateTime.now();
        return now.format(DateTimeFormatter.ISO_ZONED_DATE_TIME)
                + ", locale="
                + Locale.getDefault().toLanguageTag()
                + ", timezone="
                + ZoneId.systemDefault().getId();
    }

    private static final class TaskResult {
        final EventDraft draft;
        final String error;

        private TaskResult(EventDraft draft, String error) {
            this.draft = draft;
            this.error = error;
        }

        static TaskResult success(EventDraft draft) {
            return new TaskResult(draft, null);
        }

        static TaskResult failure(String error) {
            return new TaskResult(EventDraft.empty(), error);
        }
    }
}
