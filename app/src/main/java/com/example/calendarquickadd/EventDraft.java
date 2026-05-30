package com.example.calendarquickadd;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class EventDraft {
    boolean foundEvent;
    String title;
    String start;
    String end;
    boolean allDay;
    String location;
    String details;
    double confidence;
    final List<String> questions = new ArrayList<>();

    static EventDraft empty() {
        EventDraft draft = new EventDraft();
        draft.foundEvent = false;
        draft.title = "";
        draft.start = "";
        draft.end = "";
        draft.location = "";
        draft.details = "";
        draft.confidence = 0.0;
        return draft;
    }

    static EventDraft fromJson(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        EventDraft draft = new EventDraft();
        draft.foundEvent = root.optBoolean("found_event", true);
        draft.title = root.optString("title", "");
        draft.start = root.optString("start", "");
        draft.end = root.optString("end", "");
        draft.allDay = root.optBoolean("all_day", false);
        draft.location = root.optString("location", "");
        draft.details = root.optString("details", "");
        draft.confidence = root.optDouble("confidence", 0.0);

        JSONArray items = root.optJSONArray("questions");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                String question = items.optString(i, "").trim();
                if (!question.isEmpty()) {
                    draft.questions.add(question);
                }
            }
        }

        return draft;
    }
}
