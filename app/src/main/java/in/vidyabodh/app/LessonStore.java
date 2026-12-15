package in.vidyabodh.app;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class LessonStore {
    private final AtomicFile file;
    final List<JSONObject> lessons = new ArrayList<>();

    LessonStore(Context context) throws IOException, JSONException {
        file = new AtomicFile(new File(context.getFilesDir(), "lessons.json"));
        try {
            JSONArray saved = new JSONArray(new String(file.readFully(), StandardCharsets.UTF_8));
            for (int i = 0; i < saved.length(); i++) lessons.add(saved.getJSONObject(i));
        } catch (FileNotFoundException e) {
            if (file.getBaseFile().exists()) throw e;
        }
    }

    void save() throws IOException {
        FileOutputStream out = file.startWrite();
        try {
            out.write(new JSONArray(lessons).toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
    }

    JSONObject add(JSONObject guide, String source, String method) throws JSONException, IOException {
        guide.put("id", UUID.randomUUID().toString());
        guide.put("source", source);
        guide.put("method", method);
        guide.put("progress", new JSONObject());
        lessons.add(0, guide);
        try {
            save();
        } catch (IOException e) {
            lessons.remove(0);
            throw e;
        }
        return guide;
    }

    JSONObject find(String id) {
        for (JSONObject lesson : lessons) {
            if (id.equals(lesson.optString("id"))) return lesson;
        }
        return null;
    }

    static List<JSONObject> items(JSONObject parent, String key) {
        List<JSONObject> result = new ArrayList<>();
        JSONArray values = parent.optJSONArray(key);
        if (values != null) {
            for (int i = 0; i < values.length(); i++) {
                JSONObject value = values.optJSONObject(i);
                if (value != null) result.add(value);
            }
        }
        return result;
    }

    static JSONObject concept(JSONObject lesson, String id) {
        for (JSONObject concept : items(lesson, "concepts")) {
            if (id.equals(concept.optString("id"))) return concept;
        }
        return new JSONObject();
    }

    static JSONObject progress(JSONObject lesson, String id) {
        JSONObject values = lesson.optJSONObject("progress");
        JSONObject value = values == null ? null : values.optJSONObject(id);
        return value == null ? new JSONObject() : value;
    }

    static int mastery(JSONObject lesson, String id) {
        JSONObject value = progress(lesson, id);
        int attempts = value.optInt("attempts");
        if (attempts == 0) return value.optInt("teachScore", -1);
        int quizScore = Math.round(100f * value.optInt("correct") / attempts);
        return value.has("teachScore") ? Math.round((quizScore + value.optInt("teachScore")) / 2f) : quizScore;
    }

    void record(JSONObject lesson, String id, Boolean correct, JSONObject feedback)
            throws JSONException, IOException {
        JSONObject all = lesson.getJSONObject("progress");
        JSONObject previous = all.optJSONObject(id);
        JSONObject value = previous == null ? new JSONObject() : new JSONObject(previous.toString());
        if (correct != null) {
            value.put("attempts", value.optInt("attempts") + 1);
            value.put("correct", value.optInt("correct") + (correct ? 1 : 0));
        }
        boolean evaluated = feedback != null && !feedback.optBoolean("practice");
        if (feedback != null) {
            value.put("feedback", feedback);
            if (evaluated) value.put("teachScore", feedback.getInt("score"));
        }
        all.put(id, value);
        if (correct != null || evaluated) {
            int score = mastery(lesson, id);
            boolean urgent = Boolean.FALSE.equals(correct) || (evaluated && feedback.getInt("score") < 70);
            Calendar due = Calendar.getInstance();
            due.add(Calendar.DAY_OF_YEAR, urgent ? 0 : score >= 80 ? 4 : 1);
            value.put("due", due.getTimeInMillis());
        }
        try {
            save();
        } catch (IOException e) {
            if (previous == null) all.remove(id);
            else all.put(id, previous);
            throw e;
        }
    }

    static List<JSONObject> orderedConcepts(JSONObject lesson) {
        List<JSONObject> concepts = items(lesson, "concepts");
        concepts.sort(Comparator.comparingLong(c -> priority(lesson, c)));
        return concepts;
    }

    private static long priority(JSONObject lesson, JSONObject concept) {
        String id = concept.optString("id");
        JSONObject progress = progress(lesson, id);
        int score = mastery(lesson, id);
        long due = progress.optLong("due");
        if (due > 0 && due <= System.currentTimeMillis()) return Math.max(0, score);
        if (score < 0) return 110;
        return due / 60_000L + score;
    }

    static List<JSONObject> gaps(JSONObject lesson, JSONObject concept) {
        List<JSONObject> result = new ArrayList<>();
        JSONArray prerequisites = concept.optJSONArray("prerequisites");
        if (prerequisites == null) return result;
        for (int i = 0; i < prerequisites.length(); i++) {
            String id = prerequisites.optString(i);
            JSONObject prerequisite = concept(lesson, id);
            if (prerequisite.has("id") && mastery(lesson, id) < 70) result.add(prerequisite);
        }
        return result;
    }
}
