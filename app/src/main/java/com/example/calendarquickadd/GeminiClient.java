package com.example.calendarquickadd;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class GeminiClient {
    private static final String API_ROOT = "https://generativelanguage.googleapis.com/v1beta/models/";

    EventDraft extractEvent(
            String apiKey,
            String model,
            ImagePreprocessor.ProcessedImage image,
            String nowContext
    ) throws Exception {
        String safeModel = sanitizeModel(model);
        String url = API_ROOT
                + URLEncoder.encode(safeModel, "UTF-8").replace("+", "%20")
                + ":generateContent?key="
                + URLEncoder.encode(apiKey, "UTF-8");

        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");

        byte[] request = buildRequest(image, nowContext).toString().getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(request.length);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(request);
        }

        int status = connection.getResponseCode();
        String body = readBody(status >= 200 && status < 300
                ? connection.getInputStream()
                : connection.getErrorStream());

        if (status < 200 || status >= 300) {
            throw new IllegalStateException(parseApiError(body, status));
        }

        String text = extractText(body);
        if (text.isEmpty()) {
            throw new IllegalStateException("Gemini returned no text.");
        }
        return EventDraft.fromJson(text);
    }

    private JSONObject buildRequest(ImagePreprocessor.ProcessedImage image, String nowContext) throws Exception {
        JSONObject inlineData = new JSONObject()
                .put("mime_type", image.mimeType)
                .put("data", image.base64);

        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", prompt(nowContext)))
                .put(new JSONObject().put("inline_data", inlineData));

        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", parts);

        JSONObject generationConfig = new JSONObject()
                .put("temperature", 0.1)
                .put("responseMimeType", "application/json")
                .put("responseSchema", responseSchema());

        return new JSONObject()
                .put("contents", new JSONArray().put(content))
                .put("generationConfig", generationConfig);
    }

    private String prompt(String nowContext) {
        return "Extract one calendar event from this phone screenshot. "
                + "The screenshot is usually a text conversation about a plan. "
                + "Use the device context for relative dates: " + nowContext + ". "
                + "Prefer a future interpretation when the year is missing. "
                + "If the image has no clear event, set found_event false. "
                + "Return only JSON matching the schema. "
                + "Use local datetime strings formatted exactly like 2026-05-29T19:30. "
                + "If only a date is known, set all_day true and use that date as start with no time. "
                + "If end is missing for a timed event, choose a sensible default duration. "
                + "Put uncertainty or missing fields in questions.";
    }

    private JSONObject responseSchema() throws Exception {
        JSONObject properties = new JSONObject()
                .put("found_event", new JSONObject()
                        .put("type", "BOOLEAN")
                        .put("description", "True when the screenshot contains a likely calendar event."))
                .put("title", new JSONObject()
                        .put("type", "STRING")
                        .put("description", "Short calendar title."))
                .put("start", new JSONObject()
                        .put("type", "STRING")
                        .put("description", "Local start datetime as yyyy-MM-dd'T'HH:mm or yyyy-MM-dd for all-day events. Empty if unknown."))
                .put("end", new JSONObject()
                        .put("type", "STRING")
                        .put("description", "Local end datetime as yyyy-MM-dd'T'HH:mm or yyyy-MM-dd for all-day events. Empty if unknown."))
                .put("all_day", new JSONObject()
                        .put("type", "BOOLEAN")
                        .put("description", "True for all-day events or date-only plans."))
                .put("location", new JSONObject()
                        .put("type", "STRING")
                        .put("description", "Place, address, or venue. Empty if unknown."))
                .put("details", new JSONObject()
                        .put("type", "STRING")
                        .put("description", "Concise supporting notes and original clue from the screenshot."))
                .put("confidence", new JSONObject()
                        .put("type", "NUMBER")
                        .put("description", "Confidence from 0 to 1."))
                .put("questions", new JSONObject()
                        .put("type", "ARRAY")
                        .put("items", new JSONObject().put("type", "STRING"))
                        .put("description", "Short questions or warnings for fields the user should verify."));

        return new JSONObject()
                .put("type", "OBJECT")
                .put("properties", properties)
                .put("required", new JSONArray()
                        .put("found_event")
                        .put("title")
                        .put("start")
                        .put("end")
                        .put("all_day")
                        .put("location")
                        .put("details")
                        .put("confidence")
                        .put("questions"));
    }

    private String extractText(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            return "";
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        if (content == null) {
            return "";
        }
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null || parts.length() == 0) {
            return "";
        }

        StringBuilder text = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            text.append(parts.getJSONObject(i).optString("text", ""));
        }
        return stripCodeFence(text.toString().trim());
    }

    private String stripCodeFence(String text) {
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                return text.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return text;
    }

    private String parseApiError(String body, int status) {
        try {
            JSONObject root = new JSONObject(body);
            JSONObject error = root.optJSONObject("error");
            if (error != null) {
                String message = error.optString("message", "");
                if (!message.isEmpty()) {
                    return "Gemini API " + status + ": " + message;
                }
            }
        } catch (Exception ignored) {
            // Fall through to generic message.
        }
        return "Gemini API request failed with HTTP " + status + ".";
    }

    private String readBody(InputStream input) throws Exception {
        if (input == null) {
            return "";
        }
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
        }
        return body.toString();
    }

    private String sanitizeModel(String model) {
        String trimmed = model == null ? "" : model.trim();
        if (trimmed.isEmpty()) {
            return MainActivity.DEFAULT_MODEL;
        }
        if (trimmed.startsWith("models/")) {
            return trimmed.substring("models/".length());
        }
        return trimmed;
    }
}
