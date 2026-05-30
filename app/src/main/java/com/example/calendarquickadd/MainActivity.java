package com.example.calendarquickadd;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    static final String DEFAULT_MODEL = "gemini-3.1-flash-lite";

    private static final int PICK_IMAGE_REQUEST = 10;
    private static final String SETTINGS = "app_settings";
    private static final String MODEL = "model";

    private SecurePrefs securePrefs;
    private SharedPreferences settings;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed;
    private Uri currentImageUri;
    private ImagePreprocessor.ProcessedImage currentImage;

    private TextView statusText;
    private TextView keyStatusText;
    private EditText apiKeyInput;
    private EditText modelInput;
    private ImageView imagePreview;
    private Button extractButton;
    private Button retryCalendarButton;
    private ProgressBar progressBar;
    private TextView resultText;
    private EventDraft lastDraft;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        securePrefs = new SecurePrefs(this);
        settings = getSharedPreferences(SETTINGS, MODE_PRIVATE);
        setContentView(buildUi());
        loadSettings();
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {
            takePersistableReadPermission(data);
            setImage(data.getData());
        }
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFFF8FAFC);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("Calendar Quick Add", 26, 0xFF0F172A, true);
        root.addView(title);
        root.addView(text("Share a screenshot here, extract the plan, then save it in Google Calendar.", 15, 0xFF475569, false));

        root.addView(sectionLabel("Settings"));
        keyStatusText = text("", 13, 0xFF475569, false);
        root.addView(keyStatusText);
        apiKeyInput = input("Gemini API key", true);
        root.addView(apiKeyInput);
        modelInput = input("Gemini model", false);
        root.addView(modelInput);

        LinearLayout settingsButtons = row();
        Button saveSettings = button("Save settings");
        saveSettings.setOnClickListener(v -> saveSettings());
        Button clearKey = button("Clear key");
        clearKey.setOnClickListener(v -> clearKey());
        settingsButtons.addView(saveSettings, rowWeight());
        settingsButtons.addView(clearKey, rowWeight());
        root.addView(settingsButtons);

        root.addView(sectionLabel("Screenshot"));
        imagePreview = new ImageView(this);
        imagePreview.setAdjustViewBounds(true);
        imagePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imagePreview.setBackgroundColor(0xFFE2E8F0);
        root.addView(imagePreview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(220)));

        LinearLayout imageButtons = row();
        Button pickImage = button("Pick screenshot");
        pickImage.setOnClickListener(v -> pickImage());
        extractButton = button("Extract event");
        extractButton.setEnabled(false);
        extractButton.setOnClickListener(v -> extractEvent());
        imageButtons.addView(pickImage, rowWeight());
        imageButtons.addView(extractButton, rowWeight());
        root.addView(imageButtons);

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        statusText = text("Share an image to get started.", 14, 0xFF334155, false);
        root.addView(statusText);

        root.addView(sectionLabel("Last result"));
        resultText = text("No event extracted yet.", 14, 0xFF475569, false);
        root.addView(resultText);

        retryCalendarButton = button("Open last event");
        retryCalendarButton.setEnabled(false);
        retryCalendarButton.setOnClickListener(v -> {
            if (lastDraft != null) {
                openCalendar(lastDraft);
            }
        });
        root.addView(retryCalendarButton);

        return scroll;
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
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

        if (uri != null) {
            setImage(uri);
        }
    }

    private void setImage(Uri uri) {
        currentImageUri = uri;
        currentImage = null;
        imagePreview.setImageURI(uri);
        extractButton.setEnabled(true);
        setStatus("Screenshot loaded. Tap Extract event.");
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_IMAGE_REQUEST);
    }

    private void takePersistableReadPermission(Intent data) {
        Uri uri = data.getData();
        if (uri == null || (data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // Some providers grant one-time access only, which is enough for immediate extraction.
        }
    }

    private void extractEvent() {
        if (currentImageUri == null) {
            setStatus("Pick or share a screenshot first.");
            return;
        }

        String apiKey;
        try {
            apiKey = securePrefs.readApiKey();
        } catch (Exception e) {
            setStatus("Could not read saved API key: " + e.getMessage());
            return;
        }

        if (apiKey.trim().isEmpty()) {
            setStatus("Save your Gemini API key first.");
            apiKeyInput.requestFocus();
            return;
        }

        setBusy(true);
        Uri imageUri = currentImageUri;
        String model = modelInput.getText().toString();
        executor.execute(() -> {
            TaskResult result = performExtraction(apiKey, model, imageUri);
            mainHandler.post(() -> handleExtractionResult(result));
        });
    }

    private TaskResult performExtraction(String apiKey, String model, Uri imageUri) {
        try {
            ImagePreprocessor.ProcessedImage image = currentImage;
            if (image == null) {
                image = ImagePreprocessor.fromUri(getContentResolver(), imageUri);
                currentImage = image;
            }
            EventDraft draft = new GeminiClient().extractEvent(apiKey, model, image, nowContext());
            return TaskResult.success(draft);
        } catch (Exception e) {
            return TaskResult.failure(e.getMessage() == null ? "Extraction failed." : e.getMessage());
        }
    }

    private void handleExtractionResult(TaskResult result) {
        if (destroyed) {
            return;
        }

        setBusy(false);
        if (result.error != null) {
            setStatus(result.error);
            return;
        }

        if (!result.draft.foundEvent) {
            lastDraft = null;
            retryCalendarButton.setEnabled(false);
            resultText.setText(formatSummary(result.draft));
            setStatus("No clear event found.");
            return;
        }

        if (result.draft.title.trim().isEmpty() || result.draft.start.trim().isEmpty()) {
            lastDraft = null;
            retryCalendarButton.setEnabled(false);
            resultText.setText(formatSummary(result.draft));
            setStatus("Gemini could not find enough title/time detail for Calendar.");
            return;
        }

        lastDraft = result.draft;
        retryCalendarButton.setEnabled(true);
        resultText.setText(formatSummary(result.draft));
        setStatus("Opening Google Calendar...");
        openCalendar(result.draft);
    }

    private String formatSummary(EventDraft draft) {
        if (!draft.foundEvent) {
            return draft.questions.isEmpty()
                    ? "No clear calendar event was found in the screenshot."
                    : "No clear calendar event was found.\n" + formatQuestions(draft);
        }

        StringBuilder builder = new StringBuilder();
        appendLine(builder, "Title", draft.title);
        appendLine(builder, "Start", draft.start);
        appendLine(builder, "End", draft.end);
        appendLine(builder, "Location", draft.location);
        appendLine(builder, "Details", draft.details);
        String questions = formatQuestions(draft);
        if (!questions.isEmpty()) {
            builder.append('\n').append(questions);
        }
        return builder.toString().trim();
    }

    private void appendLine(StringBuilder builder, String label, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(label).append(": ").append(value.trim());
    }

    private String formatQuestions(EventDraft draft) {
        StringBuilder builder = new StringBuilder();
        if (draft.confidence > 0.0) {
            builder.append("Confidence: ")
                    .append(Math.round(draft.confidence * 100))
                    .append("%");
        }
        for (String question : draft.questions) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append("- ").append(question);
        }
        return builder.toString();
    }

    private void openCalendar(EventDraft draft) {
        String title = draft.title.trim();
        if (title.isEmpty()) {
            setStatus("Gemini did not return an event title.");
            return;
        }

        try {
            EventTimes times = EventTimes.from(draft.start, draft.end, draft.allDay);
            Intent intent = new Intent(Intent.ACTION_INSERT)
                    .setData(CalendarContract.Events.CONTENT_URI)
                    .setPackage("com.google.android.calendar")
                    .putExtra(CalendarContract.Events.TITLE, title)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, times.startMillis)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, times.endMillis)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
                    .putExtra(CalendarContract.Events.DESCRIPTION, draft.details.trim())
                    .putExtra(CalendarContract.Events.ALL_DAY, times.allDay);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            openCalendarWebFallback(draft);
        } catch (Exception e) {
            setStatus(e.getMessage() == null ? "Check event dates." : e.getMessage());
        }
    }

    private void openCalendarWebFallback(EventDraft draft) {
        try {
            EventTimes times = EventTimes.from(draft.start, draft.end, draft.allDay);
            String dates = times.toGoogleDates();
            Uri uri = Uri.parse("https://calendar.google.com/calendar/render")
                    .buildUpon()
                    .appendQueryParameter("action", "TEMPLATE")
                    .appendQueryParameter("text", draft.title.trim())
                    .appendQueryParameter("dates", dates)
                    .appendQueryParameter("details", draft.details.trim())
                    .appendQueryParameter("location", draft.location.trim())
                    .appendQueryParameter("ctz", ZoneId.systemDefault().getId())
                    .build();
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            setStatus("No calendar app found and web fallback failed.");
        }
    }

    private void saveSettings() {
        try {
            String key = apiKeyInput.getText().toString().trim();
            if (!key.isEmpty()) {
                securePrefs.saveApiKey(key);
                apiKeyInput.setText("");
            }
            String model = modelInput.getText().toString().trim();
            if (model.isEmpty()) {
                model = DEFAULT_MODEL;
                modelInput.setText(model);
            }
            settings.edit().putString(MODEL, model).apply();
            loadSettings();
            setStatus("Settings saved.");
        } catch (Exception e) {
            setStatus("Could not save settings: " + e.getMessage());
        }
    }

    private void clearKey() {
        try {
            securePrefs.saveApiKey("");
            loadSettings();
            setStatus("API key cleared.");
        } catch (Exception e) {
            setStatus("Could not clear key: " + e.getMessage());
        }
    }

    private void loadSettings() {
        modelInput.setText(settings.getString(MODEL, DEFAULT_MODEL));
        keyStatusText.setText(securePrefs.hasApiKey()
                ? "API key saved on this device."
                : "No API key saved. Paste one from Google AI Studio.");
    }

    private String nowContext() {
        ZonedDateTime now = ZonedDateTime.now();
        return now.format(DateTimeFormatter.ISO_ZONED_DATE_TIME)
                + ", locale="
                + Locale.getDefault().toLanguageTag()
                + ", timezone="
                + ZoneId.systemDefault().getId();
    }

    private void setBusy(boolean busy) {
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        extractButton.setEnabled(!busy && currentImageUri != null);
        retryCalendarButton.setEnabled(!busy && lastDraft != null);
        setStatus(busy ? "Extracting with Gemini..." : statusText.getText().toString());
    }

    private void setStatus(String value) {
        statusText.setText(value);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(view.getTypeface(), Typeface.BOLD);
        }
        view.setLineSpacing(0, 1.08f);
        view.setPadding(0, dp(4), 0, dp(6));
        return view;
    }

    private TextView sectionLabel(String value) {
        TextView view = text(value, 13, 0xFF0F172A, true);
        view.setAllCaps(true);
        view.setPadding(0, dp(22), 0, dp(8));
        return view;
    }

    private EditText input(String hint, boolean password) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextSize(15);
        input.setSingleLine(!hint.equals("Details"));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackgroundColor(0xFFFFFFFF);
        input.setTextColor(0xFF0F172A);
        input.setHintTextColor(0xFF64748B);
        if (password) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(8));
        input.setLayoutParams(params);
        return input;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(14);
        return button;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(4), 0, dp(4));
        return row;
    }

    private LinearLayout.LayoutParams rowWeight() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.setMargins(dp(3), 0, dp(3), 0);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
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
