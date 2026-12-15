package in.vidyabodh.app;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends ComponentActivity {
    private static final int CAMERA = 101, IMAGE = 102, TEXT_FILE = 103, SPEECH = 104, MIC = 105;
    private enum Screen { HOME, BUDDY, LIBRARY, REVIEW, CAPTURE, SCAN, LECTURE, LESSON, MAP, QUIZ, TEACH, SETTINGS, PROFILE }

    private final StudyService service = new StudyService();
    private final CaptureMedia media = new CaptureMedia();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private StudyUi ui;
    private StudyPalette palette;
    private LessonStore store;
    private SharedPreferences preferences;
    private ConnectionStore connectionStore;
    private LinearLayout content;
    private ScrollView scroll;
    private FrameLayout stage;
    private Screen screen = Screen.HOME;
    private Screen settingsReturn = Screen.HOME;
    private JSONObject lesson;
    private String conceptId = "";
    private String draft = "", draftMethod = "Text", teachDraft = "";
    private String proxyUrl = "", proxyToken = "";
    private Uri photoUri;
    private final Pages pages = new Pages();
    private boolean attachToBuddy;
    private void leavePages() {
        if(screen==Screen.SCAN && !pages.list.isEmpty()) {
            photo=null;
            preview=null;
        }
    }
    private void status(String text) {
        runOnUiThread(() -> {
            if (busy == null || busy.getWindow()==null) return;
            TextView detail=busy.getWindow().getDecorView().findViewWithTag("detail");
            if(detail!=null) detail.setText(text);
        });
    }
    private File cameraFile, lectureFile, teachFile;
    private Bitmap photo, preview;
    private int rotation, quizIndex, quizCorrect, answer = -1;
    private boolean contrast, devanagari, ttsReady, stopped;
    private boolean rememberConnection;
    private boolean externalFlow, playIntroOnReturn;
    private List<JSONObject> questions = new ArrayList<>();
    private long recordingStarted;
    private TextView audioStatus;
    private AudioWave waveform;
    private EditText editor;
    private TextToSpeech tts;
    private Dialog busy;
    private final OnBackPressedCallback inAppBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { back(); }
    };

    @Override protected void onCreate(Bundle state) {
        preferences = getSharedPreferences("study_settings", MODE_PRIVATE);
        palette = new StudyPalette(StudyPalette.isDark(preferences.getString("appearance", "system"),
                getResources().getConfiguration()));
        setTheme(palette.dark ? R.style.AppThemeDark : R.style.AppTheme);
        super.onCreate(state);
        getOnBackPressedDispatcher().addCallback(this, inAppBack);
        ui = new StudyUi(this, palette);
        connectionStore = new ConnectionStore(preferences);
        draft = preferences.getString("draft", "");
        draftMethod = preferences.getString("draftMethod", "Text");
        proxyUrl = preferences.getString("proxy", "");
        StudyService.Access remembered = connectionStore.restore(proxyUrl);
        if (remembered != null) {
            proxyToken = remembered.token;
            rememberConnection = true;
        } else if (getLastCustomNonConfigurationInstance() instanceof StudyService.Access) {
            StudyService.Access existing = (StudyService.Access) getLastCustomNonConfigurationInstance();
            proxyToken = existing.token;
        }
        lectureFile = new File(getFilesDir(), "lecture-draft.aac");
        teachFile = new File(getCacheDir(), "teach-draft.aac");
        try {
            store = new LessonStore(this);
        } catch (IOException | JSONException e) {
            new AlertDialog.Builder(this).setTitle("Could not open your library")
                    .setMessage("Your saved file could not be read. Close VidyaBodh and try again.")
                    .setPositiveButton("Close", (d, w) -> finish()).show();
            return;
        }
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.HOME.name()));
            settingsReturn = Screen.valueOf(state.getString("settingsReturn", Screen.HOME.name()));
            externalFlow = state.getBoolean("externalFlow");
            lesson = store.find(state.getString("lesson", ""));
            conceptId = state.getString("concept", "");
            teachDraft = state.getString("teachDraft", "");
            String cameraPath = state.getString("camera");
            if (cameraPath != null) cameraFile = new File(cameraPath);
            ArrayList<Bundle> saved = state.getParcelableArrayList("pages");
            if(saved!=null) pages.list.addAll(saved);
            pages.index=state.getInt("pageIndex");
            attachToBuddy=state.getBoolean("attach");
            chatId=state.getString("chatId","");
            try {
                thread=new JSONObject(chats().getString(chatId,"{}"));
                attachment=thread.optString("attachment");
            } catch(JSONException malformed) { chatId=""; }
            String uri = state.getString("photoUri");
            if (uri != null) photoUri = Uri.parse(uri);
            rotation = state.getInt("rotation");
            contrast = state.getBoolean("contrast");
            devanagari = state.getBoolean("devanagari");
            if (screen == Screen.QUIZ) screen = Screen.LESSON;
            if (isLessonScreen(screen) && lesson == null) screen = Screen.HOME;
        }
        tts = new TextToSpeech(this, status -> ttsReady = status == TextToSpeech.SUCCESS);
        if (screen == Screen.SCAN && photoUri != null && !pages.list.isEmpty()) {
            show(Screen.CAPTURE);
            loadPhoto(photoUri);
        } else show(screen);
        if (state == null) {
            if (Build.VERSION.SDK_INT >= 31) {
                getSplashScreen().setOnExitAnimationListener(splash -> {
                    splash.remove();
                    playIntro();
                });
            } else if (stage != null) stage.post(this::playIntro);
        }
    }

    @Override public Object onRetainCustomNonConfigurationInstance() {
        return cloudAccess();
    }

    private static boolean isLessonScreen(Screen screen) {
        return screen == Screen.LESSON || screen == Screen.MAP || screen == Screen.QUIZ || screen == Screen.TEACH;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putParcelableArrayList("pages", new ArrayList<>(pages.list));
        state.putInt("pageIndex",pages.index);
        state.putString("chatId",chatId);
        state.putBoolean("attach",attachToBuddy);
        state.putString("screen", screen.name());
        state.putString("settingsReturn", settingsReturn.name());
        state.putBoolean("externalFlow", externalFlow);
        if (lesson != null) state.putString("lesson", lesson.optString("id"));
        state.putString("concept", conceptId);
        state.putString("teachDraft", teachDraft.length() <= 24_000 ? teachDraft : "");
        if (cameraFile != null) state.putString("camera", cameraFile.getAbsolutePath());
        if (photoUri != null) state.putString("photoUri", photoUri.toString());
        state.putInt("rotation", rotation);
        state.putBoolean("contrast", contrast);
        state.putBoolean("devanagari", devanagari);
        super.onSaveInstanceState(state);
    }

    @Override protected void onStop() {
        if (media.recording()) finishRecording(false);
        media.stopPlayback();
        if (tts != null) tts.stop();
        stopped = true;
        super.onStop();
    }

    @Override protected void onStart() {
        super.onStart();
        if (stopped && (screen == Screen.LECTURE || screen == Screen.TEACH)) show(screen);
        stopped = false;
        if (playIntroOnReturn) {
            playIntroOnReturn = false;
            playIntro();
        }
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        playIntroOnReturn = !externalFlow;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            playIntroOnReturn = false;
            playIntro();
        }
    }

    private void playIntro() {
        if (stage != null && stage.getChildCount() == 1 && busy == null && !externalFlow) {
            StudyMotion.intro(stage, stage.getChildAt(0), ui, palette);
        }
    }

    @Override protected void onDestroy() {
        media.stop();
        media.stopPlayback();
        if (tts != null) tts.shutdown();
        if (busy != null) busy.dismiss();
        handler.removeCallbacksAndMessages(null);
        stopReply();
        worker.shutdownNow();
        super.onDestroy();
    }

    private void back() {
        switch (screen) {
            case MAP:
            case QUIZ:
            case TEACH: show(Screen.LESSON); break;
            case LESSON: show(Screen.LIBRARY); break;
            case SCAN: show(attachToBuddy?Screen.BUDDY:Screen.CAPTURE); break;
            case LECTURE: show(Screen.CAPTURE); break;
            case SETTINGS: show(settingsReturn); break;
            case PROFILE: show(Screen.SETTINGS); break;
            default: show(Screen.HOME);
        }
    }

    private void show(Screen next) {
        if(sending!=null) stopReply();
        Screen previous = screen;
        if (next != screen) {
            if(next!=Screen.SETTINGS) leavePages();
            if (media.recording()) finishRecording(false);
            media.stopPlayback();
            if (tts != null) tts.stop();
            hideKeyboard();
        }
        screen = next;
        inAppBack.setEnabled(next != Screen.HOME);
        editor = null;
        audioStatus = null;
        waveform = null;
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        getWindow().setStatusBarColor(palette.background);
        getWindow().setNavigationBarColor(palette.surface);
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!palette.dark);
        controller.setAppearanceLightNavigationBars(!palette.dark);

        LinearLayout root = ui.column();
        root.setBackgroundColor(palette.background);
        root.setFocusableInTouchMode(true);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets system = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(system.left, system.top, system.right, Math.max(system.bottom, keyboard.bottom));
            return insets;
        });
        boolean topLevel = tabIndex(next) >= 0;
        root.addView(toolbar(topLevel));
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        content = ui.column();
        content.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), ui.dp(26));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (topLevel) root.addView(navigation(previous));
        stage = new FrameLayout(this);
        stage.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(stage);
        root.requestFocus();
        ViewCompat.requestApplyInsets(root);
        switch (next) {
            case BUDDY: buddy(); break;
            case HOME: home(); break;
            case CAPTURE: capture(); break;
            case LIBRARY: library(); break;
            case REVIEW: review(); break;
            case SCAN: scanner(); break;
            case LECTURE: lecture(); break;
            case LESSON: lesson(); break;
            case MAP: map(); break;
            case QUIZ: quiz(); break;
            case TEACH: teach(); break;
            case SETTINGS: settings(); break;
            case PROFILE: profile(); break;
        }
        if (previous != next && StudyMotion.enabled()) {
            int direction = tabIndex(previous) >= 0 && topLevel && tabIndex(next) < tabIndex(previous) ? -1 : 1;
            content.setAlpha(.35f);
            content.setTranslationX(ui.dp(12) * direction);
            content.animate().alpha(1f).translationX(0).setDuration(210)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private View toolbar(boolean topLevel) {
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(20), ui.dp(5), ui.dp(16), ui.dp(4));
        if (topLevel) {
            View mark = ui.brandMark();
            mark.setBackground(ui.shape(getColor(R.color.brand_paper), Color.TRANSPARENT, 12));
            bar.addView(mark, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
            TextView brand = ui.display("VidyaBodh", 24);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.leftMargin = ui.dp(11);
            bar.addView(brand, p);
            bar.addView(iconButton("settings", "Settings", () -> {
                settingsReturn = screen;
                show(Screen.SETTINGS);
            }));
        } else {
            bar.addView(iconButton("back", "Go back", this::back));
            TextView brand = ui.text("VidyaBodh", 16, palette.text, true);
            bar.addView(brand);
        }
        return bar;
    }

    private View iconButton(String icon, String description, Runnable action) {
        FrameLayout frame = new FrameLayout(this);
        frame.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        frame.setContentDescription(description);
        frame.addView(ui.icon(icon, palette.text, 22), new FrameLayout.LayoutParams(-1, -1));
        ui.clickable(frame, palette.background, Color.TRANSPARENT, 14, action);
        return frame;
    }

    private static int tabIndex(Screen value) {
        switch (value) {
            case HOME: return 0;
            case CAPTURE: return 1;
            case LIBRARY: return 2;
            case REVIEW: return 3;
            case BUDDY: return 4;
            default: return -1;
        }
    }

    private View navigation(Screen previous) {
        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(palette.surface);
        View pill = new View(this);
        pill.setBackground(ui.shape(palette.gold, Color.TRANSPARENT, 14));
        pill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(ui.dp(49), ui.dp(30));
        position.topMargin = ui.dp(6);
        bar.addView(pill, position);
        LinearLayout nav = ui.row();
        nav.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(7));
        navItem(nav, Screen.HOME, "home", "Home");
        navItem(nav, Screen.CAPTURE, "scan", "Capture");
        navItem(nav, Screen.LIBRARY, "library", "Library");
        navItem(nav, Screen.REVIEW, "review", "Revision");
        navItem(nav, Screen.BUDDY, "buddy", "Buddy");
        bar.addView(nav, new FrameLayout.LayoutParams(-1, -2));
        int nextIndex = tabIndex(screen);
        int previousIndex = tabIndex(previous);
        pill.setVisibility(View.INVISIBLE);
        nav.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            View next = nav.getChildAt(nextIndex);
            pill.setY(next.getTop() + ((LinearLayout) next).getChildAt(0).getTop());
            float end = next.getLeft() + next.getWidth() / 2f - pill.getWidth() / 2f;
            if (pill.getVisibility() == View.INVISIBLE && previousIndex >= 0
                    && previousIndex != nextIndex && StudyMotion.enabled()) {
                View origin = nav.getChildAt(previousIndex);
                pill.setX(origin.getLeft() + origin.getWidth() / 2f - pill.getWidth() / 2f);
                pill.setVisibility(View.VISIBLE);
                pill.animate().x(end).setDuration(290).setInterpolator(new DecelerateInterpolator(1.5f)).start();
            } else {
                pill.setX(end);
                pill.setVisibility(View.VISIBLE);
            }
        });
        return bar;
    }

    private void navItem(LinearLayout nav, Screen tab, String icon, String title) {
        boolean active = tab == screen;
        LinearLayout item = ui.column();
        item.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        item.setMinimumHeight(ui.dp(54));
        View mark = ui.icon(icon, active ? StudyPalette.BRAND_INK : palette.secondary, 20);
        item.addView(mark, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(30)));
        TextView label = ui.text(title, 11, active ? palette.text : palette.secondary, active);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine();
        label.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(label, new LinearLayout.LayoutParams(-1, ui.dp(21)));
        item.setContentDescription(title);
        item.setSelected(active);
        ui.clickable(item, Color.TRANSPARENT, Color.TRANSPARENT, 14, () -> show(tab));
        nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void home() {
        String name = preferences.getString("profileName", "").trim();
        String title = name.isEmpty() ? "Learn it for real." : "Welcome, " + name.split("\\s+", 2)[0];
        page(title, "Capture what you studied. Find what needs practice.");
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(ui.shape(palette.tint, Color.TRANSPARENT, 25));
        hero.setClipToOutline(true);
        hero.addView(ui.heroArt(), new FrameLayout.LayoutParams(-1, ui.dp(146)));
        LinearLayout copy = ui.column();
        copy.setPadding(ui.dp(20), ui.dp(148), ui.dp(20), ui.dp(18));
        TextView heroTitle = ui.display("From information\nto understanding", 29);
        ui.add(copy, heroTitle, 0);
        TextView primary = ui.action("Capture study material  →", palette.gold, () -> show(Screen.CAPTURE));
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-2, -2);
        action.topMargin = ui.dp(16);
        copy.addView(primary, action);
        hero.addView(copy, new FrameLayout.LayoutParams(-1, -2));
        ui.add(content, hero, 21);

        heading(content, "Quick capture", 22);
        LinearLayout captureRow = ui.row();
        captureRow.setGravity(Gravity.TOP);
        ui.weight(captureRow, tile("scan", "Scan notes", "Photos or PDFs", this::scanOptions), 0);
        ui.weight(captureRow, tile("mic", "Record lecture", "Microphone", () -> show(Screen.LECTURE)), 10);
        ui.add(content, captureRow, 10);
        if (store.lessons.isEmpty()) {
            heading(content, "Try a lesson", 23);
            ui.add(content, lessonRow("Photosynthesis", "Sample lesson · Biology", this::loadSample), 9);
        } else {
            heading(content, "Continue studying", 23);
            JSONObject last = store.lessons.get(0);
            ui.add(content, lessonRow(last.optString("title"), last.optString("subject"), () -> open(last)), 9);
            if (dueCount() > 0) ui.add(content, ui.action("Open your revision plan", palette.gold, () -> show(Screen.REVIEW)), 12);
        }
    }

    private void page(String title, String subtitle) {
        TextView heading = ui.display(title, 34);
        ViewCompat.setAccessibilityHeading(heading, true);
        ui.add(content, heading, 2);
        if (!subtitle.isEmpty()) ui.add(content, ui.text(subtitle, 15, palette.secondary, false), 5);
    }

    private void heading(LinearLayout parent, String title, int top) {
        TextView heading = ui.text(title, 19, palette.text, true);
        ViewCompat.setAccessibilityHeading(heading, true);
        ui.add(parent, heading, top);
    }

    private void paragraph(LinearLayout parent, String message, int top) {
        ui.add(parent, ui.text(message, 15, palette.secondary, false), top);
    }

    private LinearLayout tile(String icon, String title, String subtitle, Runnable action) {
        LinearLayout tile = ui.surface(palette.surface, palette.outline, 13);
        View mark = ui.icon(icon, palette.accent, 21);
        mark.setBackground(ui.shape(palette.tint, Color.TRANSPARENT, 11));
        tile.addView(mark, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
        ui.add(tile, ui.text(title, 15, palette.text, true), 8);
        ui.add(tile, ui.text(subtitle, 12, palette.secondary, false), 2);
        ui.clickable(tile, palette.surface, palette.outline, 18, action);
        return tile;
    }

    private View lessonRow(String title, String subtitle, Runnable action) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(13), ui.dp(11), ui.dp(12), ui.dp(11));
        View document = ui.icon("document", palette.accent, 21);
        document.setBackground(ui.shape(palette.tint, Color.TRANSPARENT, 11));
        row.addView(document, new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        LinearLayout words = ui.column();
        ui.add(words, ui.text(title, 16, palette.text, true), 0);
        ui.add(words, ui.text(subtitle, 12, palette.secondary, false), 2);
        ui.weight(row, words, 11);
        row.addView(ui.icon("arrow", palette.accent, 17), new LinearLayout.LayoutParams(ui.dp(25), ui.dp(26)));
        ui.clickable(row, palette.surface, palette.outline, 17, action);
        return row;
    }

    private void library() {
        page("Library", "Your study guides and progress are available offline.");
        if (store.lessons.isEmpty()) paragraph(content, "Your library is empty. Capture a page or open the sample lesson to begin.", 19);
        for (JSONObject item : store.lessons) {
            ui.add(content, lessonRow(item.optString("title"), item.optString("subject") + " · "
                    + LessonStore.items(item, "concepts").size() + " concepts", () -> open(item)), 12);
        }
        if (sample() == null) ui.add(content, ui.action("Open sample lesson", palette.gold, this::loadSample), 19);
        ui.add(content, ui.action("Capture a new lesson", palette.surface, () -> show(Screen.CAPTURE)), 10);
    }

    private JSONObject sample() {
        for (JSONObject item : store.lessons) if ("Sample".equals(item.optString("method"))) return item;
        return null;
    }

    private void loadSample() {
        JSONObject existing = sample();
        if (existing != null) {
            open(existing);
            return;
        }
        run(StudyMotion.Work.OPEN, () -> {
            try (InputStream in = getAssets().open("sample_lesson.json")) {
                return new JSONObject(new String(StudyService.read(in, 64_000), StandardCharsets.UTF_8));
            }
        }, sample -> saveLesson(sample, sample.optString("source"), "Sample", false));
    }

    private void open(JSONObject value) {
        lesson = value;
        show(Screen.LESSON);
    }

    private void capture() {
        page("Capture material", "Photograph a page, record a lecture, or add text.");
        LinearLayout types = ui.row();
        types.setGravity(Gravity.TOP);
        ui.weight(types, tile("scan", "Scan notes", "Photos or PDFs", this::scanOptions), 0);
        ui.weight(types, tile("mic", "Record lecture", "Microphone", () -> show(Screen.LECTURE)), 10);
        ui.add(content, types, 18);
        if(!pages.list.isEmpty()) ui.add(content,ui.action("Review pages · "+pages.list.size(),palette.tint,()->{attachToBuddy=false; selectPage(pages.index);}),10);
        heading(content, "Source text", 20);
        paragraph(content, "Review and correct the text before making your study guide.", 3);
        editor = ui.field("Paste notes or review extracted text", draft, 5);
        watch(editor, value -> updateDraft(value, draftMethod));
        ui.add(content, editor, 9);
        ui.add(content, ui.action("Import a text file", palette.surface, () -> filePicker("text/*", TEXT_FILE)), 9);
        ui.add(content, ui.action("Generate study guide", palette.gold, () -> generateGuide(true)), 13);
        ui.add(content, ui.action("Create on device", palette.surface, () -> generateGuide(false)), 8);
    }

    private void updateDraft(String value, String method) {
        draft = value;
        draftMethod = method;
        preferences.edit().putString("draft", value).putString("draftMethod", method).apply();
    }

    private void watch(EditText field, Consumer<String> changed) {
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(StudyService.MAX_SOURCE)});
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) { changed.accept(text.toString()); }
        });
    }

    private void generateGuide(boolean cloud) {
        String source = draft.trim();
        String method = draftMethod;
        if (source.length() < 20) {
            notice("Add at least one complete sentence of study material.");
            return;
        }
        if (cloud && !hasCloud()) return;
        Runnable generate = () -> run(StudyMotion.Work.GUIDE,
                () -> cloud ? service.generate(cloudAccess(), source) : StudyService.offlineGuide(source),
                guide -> saveLesson(guide, source, method, true));
        if (cloud) consent("Generate a study guide", "The reviewed text will be sent for processing.", generate);
        else generate.run();
    }

    private void saveLesson(JSONObject guide, String source, String method, boolean clearDraft) {
        try {
            if ("Lecture".equals(method) && validAudio(lectureFile)) {
                File saved = File.createTempFile("lecture-", ".aac", getFilesDir());
                try {
                    java.nio.file.Files.copy(lectureFile.toPath(), saved.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    guide.put("recording", saved.getName());
                    open(store.add(guide, source, method));
                } catch (IOException | JSONException error) {
                    if (!saved.delete()) saved.deleteOnExit();
                    throw error;
                }
                lectureFile.delete();
            } else open(store.add(guide, source, method));
            if (clearDraft) {
                if("Scan".equals(method)) { pages.clear(); photoUri=null; photo=preview=null; }
                updateDraft("", "Text");
            }
        } catch (IOException | JSONException error) {
            failure(error);
        }
    }

    private void scanOptions() {
        if(screen!=Screen.SCAN) attachToBuddy=screen==Screen.BUDDY;
        new AlertDialog.Builder(this).setTitle("Add study pages")
                .setItems(new String[]{"Take a photo", "Select images and PDFs"}, (dialog, choice) -> {
                    if (choice == 0) takePhoto();
                    else filePicker("*/*", IMAGE);
                }).show();
    }

    private void takePhoto() {
        try {
            File folder = new File(getCacheDir(), "camera");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Camera storage is unavailable.");
            if (cameraFile != null && !Uri.fromFile(cameraFile).equals(photoUri)) cameraFile.delete();
            cameraFile = File.createTempFile("page-", ".jpg", folder);
            Uri output = FileProvider.getUriForFile(this, getPackageName() + ".files", cameraFile);
            Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, output)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            camera.setClipData(ClipData.newRawUri("Photo", output));
            launchExternal(camera, CAMERA);
        } catch (ActivityNotFoundException error) {
            notice("No camera app is available. Choose an image from the gallery.");
        } catch (IOException | IllegalArgumentException error) {
            failure(error);
        }
    }

    private void filePicker(String mime, int request) {
        try {
            Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime);
            if(request==IMAGE) picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                    .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","application/pdf"});
            launchExternal(picker, request);
        } catch (ActivityNotFoundException e) {
            notice("Android could not open the file picker.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        externalFlow = false;
        if (result != RESULT_OK) {
            if (request == CAMERA && cameraFile != null && cameraFile.length() == 0) cameraFile.delete();
            return;
        }
        Uri uri = data == null ? null : data.getData();
        switch (request) {
            case CAMERA:
                if (cameraFile != null && cameraFile.length() > 0) importPages(java.util.Collections.singletonList(Uri.fromFile(cameraFile)));
                else notice("The camera returned an empty image.");
                break;
            case IMAGE:
                List<Uri> chosen=new ArrayList<>();
                if(data!=null && data.getClipData()!=null) {
                    ClipData clip=data.getClipData();
                    if(clip.getItemCount()>Pages.LIMIT) { notice("Too many files"); return; }
                    for(int i=0;i<clip.getItemCount();i++) chosen.add(clip.getItemAt(i).getUri());
                } else if(uri!=null) chosen.add(uri);
                for(Uri item:chosen) if(item==null || !"content".equals(item.getScheme())) { notice("Invalid selection"); return; }
                if(!chosen.isEmpty()) importPages(chosen);
                break;
            case TEXT_FILE:
                if (uri != null) run(StudyMotion.Work.OPEN, () -> {
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException("Could not open the text file.");
                        String text = new String(StudyService.read(in, 96_000), StandardCharsets.UTF_8)
                                .replaceFirst("^\uFEFF", "").trim();
                        if (text.isEmpty() || text.indexOf('\u0000') >= 0 || text.contains("\uFFFD")) {
                            throw new IOException("Choose a nonempty UTF-8 text file.");
                        }
                        return text;
                    }
                }, value -> acceptText(value, "Text"));
                break;
            case SPEECH:
                ArrayList<String> results = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) {
                    if (screen == Screen.TEACH) {
                        teachDraft = append(teachDraft, results.get(0));
                        show(Screen.TEACH);
                    } else acceptText(append(draft, results.get(0)), "Dictation");
                }
                break;
        }
    }

    private void launchExternal(Intent intent, int request) {
        externalFlow = true;
        try {
            startActivityForResult(intent, request);
        } catch (RuntimeException error) {
            externalFlow = false;
            throw error;
        }
    }

    private void importPages(List<Uri> chosen) {
        run(StudyMotion.Work.OPEN,()->pages.prepare(this,chosen,this::status),batch->{
            if(cameraFile!=null && chosen.contains(Uri.fromFile(cameraFile))) {
                cameraFile.delete();
                cameraFile=null;
            }
            int first=pages.list.size();
            pages.list.addAll(batch);
            selectPage(first);
        });
    }

    private void selectPage(int index) {
        pages.index=index;
        Bundle item=pages.current();
        rotation=item.getInt("rotation");
        contrast=item.getBoolean("contrast");
        loadPhoto(Uri.fromFile(Pages.file(item)));
    }

    private void pageControl(LinearLayout row,String name,int offset,boolean move) {
        int target=pages.index+offset;
        TextView action=ui.action(name,palette.surface,()->{
            if(move) java.util.Collections.swap(pages.list,pages.index,target);
            selectPage(target);
        });
        action.setEnabled(target>=0 && target<pages.list.size());
        if(!action.isEnabled()) action.setAlpha(.48f);
        ui.weight(row,action,row.getChildCount()==0?0:6);
    }

    private void loadPhoto(Uri uri) {
        run(StudyMotion.Work.IMAGE, () -> CaptureMedia.openImage(this, uri), image -> {
            photo = image;
            photoUri = uri;
            refreshPreview(true);
        });
    }

    private void refreshPreview(boolean openScreen) {
        if (photo == null) return;
        if(!pages.list.isEmpty()) {
            pages.current().putInt("rotation",rotation);
            pages.current().putBoolean("contrast",contrast);
        }
        Bitmap image = photo;
        int angle = rotation;
        boolean enhance = contrast;
        run(StudyMotion.Work.IMAGE, () -> CaptureMedia.adjust(image, angle, enhance), adjusted -> {
            preview = adjusted;
            if (openScreen || screen == Screen.SCAN) show(Screen.SCAN);
        });
    }

    private void scanner() {
        page(pages.list.isEmpty()?"Scan notes":"Page "+(pages.index+1)+" of "+pages.list.size(),"Arrange pages in reading order. Up to "+Pages.LIMIT+" pages, "+Pages.FILE_MB+" MB per file.");
        if (preview == null) {
            if(!pages.list.isEmpty()) ui.add(content,ui.action("Reopen pages",palette.gold,()->selectPage(pages.index)),15);
            ui.add(content, ui.action("Add images or PDFs", palette.surface, this::scanOptions), 15);
            return;
        }
        ImageView image = new ImageView(this);
        image.setImageBitmap(preview);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(ui.shape(StudyPalette.BRAND_INK, Color.TRANSPARENT, 18));
        image.setClipToOutline(true);
        image.setContentDescription("Study page preview");
        LinearLayout.LayoutParams photoSize = new LinearLayout.LayoutParams(-1, ui.dp(270));
        photoSize.topMargin = ui.dp(14);
        content.addView(image, photoSize);
        if(pages.list.size()>1) {
            LinearLayout browse=ui.row(), reorder=ui.row();
            pageControl(browse,"‹ Previous",-1,false);
            pageControl(browse,"Next ›",1,false);
            pageControl(reorder,"Move earlier",-1,true);
            pageControl(reorder,"Move later",1,true);
            ui.add(content,browse,8);
            ui.add(content,reorder,8);
        }
        LinearLayout imageTools = ui.row();
        ui.weight(imageTools, ui.action("Rotate 90°", palette.surface, () -> {
            rotation = (rotation + 90) % 360;
            refreshPreview(false);
        }), 0);
        ui.weight(imageTools, ui.action(contrast ? "Contrast on" : "Enhance contrast", contrast ? palette.tint : palette.surface, () -> {
            contrast = !contrast;
            refreshPreview(false);
        }), 8);
        ui.add(content, imageTools, 9);
        ui.add(content, ui.action("Crop page", palette.surface, this::cropPhoto), 8);
        ui.add(content, ui.action(devanagari ? "Script · Devanagari" : "Script · Latin", palette.surface, () ->
                new AlertDialog.Builder(this).setTitle("Text script").setSingleChoiceItems(
                        new String[]{"Latin", "Devanagari"}, devanagari ? 1 : 0, (dialog, choice) -> {
                            devanagari = choice == 1;
                            dialog.dismiss();
                            show(Screen.SCAN);
                        }).show()), 8);
        ui.add(content,ui.action("Read all pages on device",palette.gold,()->recognize(false)),10);
        ui.add(content,ui.action("Analyse diagrams and handwriting",palette.tint,()->{
            if(hasCloud()) consent("Analyse pages","Send all page images and text to the study service for joint interpretation.",()->recognize(true));
        }),8);
        LinearLayout manage=ui.row();
        ui.weight(manage,ui.action("+ Add pages",palette.surface,this::scanOptions),0);
        ui.weight(manage,ui.action("Remove page",palette.surface,()->{
            Pages.remove(pages.list.remove(pages.index));
            photoUri=null;
            photo=preview=null;
            if(pages.list.isEmpty()) { pages.index=0; show(attachToBuddy?Screen.BUDDY:Screen.CAPTURE); }
            else selectPage(Math.min(pages.index,pages.list.size()-1));
        }),6);
        ui.add(content,manage,8);
    }

    private void cropPhoto() {
        if (preview == null) return;
        LinearLayout controls = ui.column();
        controls.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), 0);
        CropView crop = new CropView(this, preview);
        controls.addView(crop, new LinearLayout.LayoutParams(-1, ui.dp(270)));
        paragraph(controls, "Drag the corners to include just the text you want.", 6);
        ui.add(controls, ui.action("Select full image", palette.surface, crop::fullFrame), 6);
        new AlertDialog.Builder(this).setTitle("Crop page").setView(controls)
                .setNegativeButton("Cancel", null).setPositiveButton("Apply crop", (d, w) -> {
                    RectF box = crop.selection();
                    Bitmap base = photo;
                    int angle = rotation;
                    run(StudyMotion.Work.IMAGE, () -> {
                        Bitmap upright = CaptureMedia.adjust(base, angle, false);
                        int x = Math.round(box.left * upright.getWidth());
                        int y = Math.round(box.top * upright.getHeight());
                        int width = Math.round(box.right * upright.getWidth()) - x;
                        int height = Math.round(box.bottom * upright.getHeight()) - y;
                        Bitmap clipped = Bitmap.createBitmap(upright, x, y, width, height);
                        File target = File.createTempFile("crop-", ".png", new File(getCacheDir(),"pages"));
                        try (java.io.FileOutputStream output = new java.io.FileOutputStream(target)) {
                            if (!clipped.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                                throw new IOException("Could not save the crop.");
                            }
                        }
                        return target;
                    }, cropped -> {
                        rotation = 0;
                        Pages.remove(pages.current());
                        pages.current().putString("file",cropped.getPath());
                        loadPhoto(Uri.fromFile(cropped));
                    });
                }).show();
    }

    private void recognize(boolean visual) {
        run(StudyMotion.Work.SCAN,()->{
            TextRecognizer reader=devanagari? TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build())
                    : TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            try {
                JSONObject data=pages.extract(this,reader,visual,this::status);
                if(!visual) return data.getString("source");
                status("Connecting concepts across pages…");
                return service.task(cloudAccess(),"pages",data,null).getString("text");
            } finally { reader.close(); }
        },text->{
            if(attachToBuddy) {
                thread.remove("lesson");
                attachment=text;
                attachToBuddy=false;
                show(Screen.BUDDY);
            } else acceptText(text,"Scan");
        });
    }

    private void acceptText(String value, String method) {
        if (draft.trim().isEmpty() || draft.equals(value) || value.startsWith(draft + "\n\n")) {
            useDraft(value, method);
            return;
        }
        new AlertDialog.Builder(this).setTitle("You have an existing draft")
                .setItems(new String[]{"Append to draft", "Replace draft", "Keep current draft"}, (dialog, choice) -> {
                    if (choice == 0) useDraft(append(draft, value), method);
                    if (choice == 1) useDraft(value, method);
                }).show();
    }

    private void useDraft(String value, String method) {
        if (value.length() > StudyService.MAX_SOURCE) {
            notice("Too much text. Split the material and retry.");
            return;
        }
        updateDraft(value, method);
        show(Screen.CAPTURE);
    }

    private static String append(String first, String second) {
        return first.trim().isEmpty() ? second : first + "\n\n" + second;
    }

    private void consent(String title, String body, Runnable action) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body)
                .setNegativeButton("Cancel", null).setPositiveButton("Continue", (dialog, button) -> action.run()).show();
    }

    private void lecture() {
        page("Record lecture", "Record with permission. Review the audio before sending it for transcription.");
        audioPanel(lectureFile, "Lecture recording");
        if (validAudio(lectureFile) && !media.recording()) {
            ui.add(content, ui.action("Transcribe recording", palette.gold, () -> transcribe(false)), 11);
        }
        ui.add(content, ui.action("Dictate a short note", palette.surface, this::dictate), 8);
    }

    private void audioPanel(File file, String title) {
        LinearLayout panel = ui.surface(palette.tint, Color.TRANSPARENT, 15);
        heading(panel, title, 0);
        audioStatus = ui.text(media.recording() ? "Recording · 00:00" : validAudio(file) ? "Recording ready" : "Ready to record",
                14, palette.accent, true);
        audioStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(panel, audioStatus, 4);
        if (media.recording()) {
            waveform = new AudioWave();
            panel.addView(waveform, new LinearLayout.LayoutParams(-1, ui.dp(50)));
        }
        LinearLayout actions = ui.row();
        ui.weight(actions, ui.action(media.recording() ? "Stop recording" : validAudio(file) ? "Record again" : "Start recording",
                palette.gold, this::recordAction), 0);
        if (validAudio(file) && !media.recording()) {
            ui.weight(actions, ui.action(media.playing() ? "Stop playback" : "Play recording", palette.surface,
                    () -> playback(file)), 8);
        }
        ui.add(panel, actions, 10);
        ui.add(content, panel, 16);
        if (media.recording()) updateTimer();
    }

    private boolean validAudio(File file) {
        return file != null && file.isFile() && file.length() > 64;
    }

    private void recordAction() {
        if (media.recording()) {
            finishRecording(true);
            return;
        }
        File current = screen == Screen.TEACH ? teachFile : lectureFile;
        if (validAudio(current)) {
            consent("Replace this recording?", "The current recording will be replaced when a new recording is saved.",
                    this::requestMicrophone);
        } else requestMicrophone();
    }

    private void requestMicrophone() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
        } else beginRecording();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) beginRecording();
        else notice("Microphone access was denied. You can still enter text.");
    }

    private File recordingTemp;

    private void beginRecording() {
        if (screen != Screen.TEACH && screen != Screen.LECTURE) return;
        try {
            if (tts != null) tts.stop();
            File destination = screen == Screen.TEACH ? teachFile : lectureFile;
            recordingTemp = File.createTempFile("capture-", ".aac", destination.getParentFile());
            media.start(this, recordingTemp, () -> {
                saveRecording(destination, true);
                show(screen);
            });
            recordingStarted = SystemClock.elapsedRealtime();
            show(screen);
        } catch (IOException | RuntimeException error) {
            if (recordingTemp != null) {
                recordingTemp.delete();
            }
            recordingTemp = null;
            failure(new IOException("The microphone could not start. Close other recording apps and try again."));
        }
    }

    private final Runnable timer = this::updateTimer;

    private void updateTimer() {
        handler.removeCallbacks(timer);
        if (!media.recording() || audioStatus == null) return;
        long seconds = (SystemClock.elapsedRealtime() - recordingStarted) / 1000;
        String label = String.format(Locale.ROOT, "Recording · %02d:%02d", seconds / 60, seconds % 60);
        if (!label.contentEquals(audioStatus.getText())) audioStatus.setText(label);
        if (waveform != null) waveform.push(media.amplitude());
        handler.postDelayed(timer, 120);
    }

    private final class AudioWave extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float[] samples = new float[28];
        private int cursor;

        AudioWave() {
            super(MainActivity.this);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeWidth(ui.dp(3));
            paint.setColor(palette.orange);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void push(int amplitude) {
            samples[cursor] = (float) Math.sqrt(Math.min(1f, Math.max(0, amplitude) / 32767f));
            cursor = (cursor + 1) % samples.length;
            invalidate();
        }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            float step = getWidth() / (float) samples.length;
            float center = getHeight() / 2f;
            for (int i = 0; i < samples.length; i++) {
                float sample = samples[(cursor + i) % samples.length];
                float half = Math.max(ui.dp(2), sample * center * .85f);
                float x = step * (i + .5f);
                canvas.drawLine(x, center - half, x, center + half, paint);
            }
        }
    }

    private void finishRecording(boolean refresh) {
        handler.removeCallbacks(timer);
        boolean saved = media.stop();
        File destination = screen == Screen.TEACH ? teachFile : lectureFile;
        saveRecording(destination, saved);
        if (refresh) show(screen);
    }

    private void saveRecording(File destination, boolean complete) {
        File temp = recordingTemp;
        recordingTemp = null;
        if (temp == null) return;
        try {
            if (complete && validAudio(temp) && SystemClock.elapsedRealtime() - recordingStarted >= 700) {
                java.nio.file.Files.move(temp.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } else notice("Record for at least one second, then try again.");
        } catch (IOException e) {
            failure(e);
        } finally {
            temp.delete();
        }
    }

    private void playback(File file) {
        if (media.playing()) {
            media.stopPlayback();
            show(screen);
            return;
        }
        try {
            if (tts != null) tts.stop();
            media.play(file, () -> show(screen), () -> {
                show(screen);
                notice("The recording could not be played.");
            });
            show(screen);
        } catch (IOException | RuntimeException e) {
            failure(new IOException("The recording could not be played."));
        }
    }

    private void transcribe(boolean teachBack) {
        if (!hasCloud()) return;
        File file = teachBack ? teachFile : lectureFile;
        consent("Transcribe recording", "This recording will be sent for transcription. Continue only with permission from everyone recorded.",
                () -> run(StudyMotion.Work.AUDIO, () -> service.transcribe(cloudAccess(), file), value -> {
                    if (!teachBack) acceptText(value, "Lecture");
                    else {
                        teachDraft = value.length() > StudyService.MAX_SOURCE ? value.substring(0, StudyService.MAX_SOURCE) : value;
                        show(Screen.TEACH);
                    }
                }));
    }

    private void dictate() {
        try {
            Intent speech = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Explain in your own words");
            launchExternal(speech, SPEECH);
        } catch (ActivityNotFoundException error) {
            notice("This phone has no dictation service. You can record or type your response.");
        }
    }

    private void lesson() {
        page(lesson.optString("title"), lesson.optString("subject") + " · " + lesson.optString("method"));
        List<JSONObject> concepts = LessonStore.items(lesson, "concepts");
        int mastered = 0;
        for (JSONObject item : concepts) if (LessonStore.mastery(lesson, item.optString("id")) >= 80) mastered++;
        LinearLayout progress = ui.surface(palette.tint, Color.TRANSPARENT, 15);
        ui.add(progress, ui.text(mastered + " of " + concepts.size() + " concepts mastered", 16, palette.text, true), 0);
        ui.add(progress, progressBar(concepts.isEmpty() ? 0 : 100 * mastered / concepts.size()), 9);
        ui.add(content, progress, 16);
        LinearLayout quick = ui.row();
        ui.weight(quick, ui.action("Knowledge map", palette.surface, () -> show(Screen.MAP)), 0);
        ui.weight(quick, ui.action("Start adaptive quiz", palette.gold, () -> startQuiz("")), 8);
        ui.add(content, quick, 11);
        ui.add(content, ui.action("Teach-Back", palette.tint, this::chooseTeach), 8);

        ui.add(content,ui.action("Summary styles",palette.surface,this::summary),8);
        ui.add(content,ui.action("Custom quiz",palette.surface,this::customQuiz),8);
        ui.add(content,ui.action("Ask Study Buddy",palette.surface,()->{
            thread=new JSONObject();
            chatId=chatDraft=attachment="";
            try { thread.put("lesson",lesson.optString("id")); } catch(JSONException e) { failure(e); }
            show(Screen.BUDDY);
        }),8);
        LinearLayout overview = ui.surface(palette.surface, palette.outline, 15);
        heading(overview, "Study notes", 0);
        paragraph(overview, lesson.optString("overview"), 7);
        ui.add(overview, ui.action("Read aloud", palette.surface, () -> speak(lesson.optString("overview"))), 9);
        ui.add(overview, ui.action("View original source", palette.surface, this::source), 7);
        String recording = lesson.optString("recording");
        if (recording.matches("lecture-[0-9]+\\.aac")) {
            File file = new File(getFilesDir(), recording);
            if (validAudio(file)) ui.add(overview, ui.action(media.playing() ? "Stop playback" : "Play lecture recording",
                    palette.surface, () -> playback(file)), 7);
        }
        ui.add(content, overview, 14);
    }

    private ProgressBar progressBar(int progress) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(progress);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(palette.accent));
        return bar;
    }

    private void source() {
        String text = lesson.optString("source");
        ScrollView scroll = new ScrollView(this);
        TextView source = ui.text(text, 15, palette.text, false);
        source.setTextIsSelectable(true);
        source.setPadding(ui.dp(23), ui.dp(8), ui.dp(23), ui.dp(10));
        scroll.addView(source);
        new AlertDialog.Builder(this).setTitle("Original source").setView(scroll).setPositiveButton("Done", null).show();
    }

    private void speak(String text) {
        if (tts == null || !ttsReady) {
            notice("Read-aloud is unavailable. Check your Android text-to-speech engine.");
            return;
        }
        if (tts.isSpeaking()) {
            tts.stop();
            return;
        }
        media.stopPlayback();
        Locale lang = text.matches("(?s).*[\\u0900-\\u097F].*") ? Locale.forLanguageTag("hi-IN") : Locale.getDefault();
        if (tts.setLanguage(lang) < TextToSpeech.LANG_AVAILABLE) {
            notice("Install the matching voice in Android text-to-speech settings.");
            return;
        }
        int max = TextToSpeech.getMaxSpeechInputLength();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + max, text.length());
            if (end < text.length()) {
                int split = text.lastIndexOf(' ', end);
                if (split > start) end = split + 1;
            }
            if (tts.speak(text.substring(start, end), start == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD,
                    null, "lesson-" + start) == TextToSpeech.ERROR) {
                notice("Could not start read-aloud.");
                break;
            }
            start = end;
        }
    }

    private void map() {
        page("Knowledge map", lesson.optString("title"));
        List<JSONObject> concepts = LessonStore.items(lesson, "concepts");
        LinearLayout graph = ui.surface(palette.surface, palette.outline, 13);
        List<JSONObject> remaining = new ArrayList<>(concepts);
        List<String> displayed = new ArrayList<>();
        while (!remaining.isEmpty()) {
            List<JSONObject> level = new ArrayList<>();
            for (JSONObject concept : remaining) {
                JSONArray links = concept.optJSONArray("prerequisites");
                boolean ready = true;
                for (int i = 0; links != null && i < links.length(); i++) {
                    if (!displayed.contains(links.optString(i))) ready = false;
                }
                if (ready) level.add(concept);
            }
            if (level.isEmpty()) level.addAll(remaining);
            if (!displayed.isEmpty()) {
                TextView arrow = ui.text("↓", 16, palette.accent, true);
                arrow.setGravity(Gravity.CENTER);
                ui.add(graph, arrow, 2);
            }
            for (int i = 0; i < level.size(); i += 2) {
                LinearLayout row = ui.row();
                row.setGravity(Gravity.TOP);
                for (int j = i; j < Math.min(i + 2, level.size()); j++) {
                    JSONObject concept = level.get(j);
                    String id = concept.optString("id");
                    displayed.add(id);
                    int score = LessonStore.mastery(lesson, id);
                    LinearLayout node = ui.surface(score >= 80 ? palette.successSurface : score >= 0 && score < 70 ? palette.tint : palette.background,
                            palette.outline, 11);
                    ui.add(node, ui.text(concept.optString("title"), 14, palette.text, true), 0);
                    ui.add(node, ui.text(masteryLabel(score), 12, score >= 80 ? palette.success : palette.accent, true), 3);
                    ui.clickable(node, score >= 80 ? palette.successSurface : score >= 0 && score < 70 ? palette.tint : palette.background,
                            palette.outline, 13, () -> conceptDetails(lesson, concept));
                    ui.weight(row, node, j == i ? 0 : 8);
                }
                ui.add(graph, row, 6);
            }
            remaining.removeAll(level);
        }
        ui.add(content, graph, 16);
        heading(content, "Concept Gap Engine", 17);
        boolean found = false;
        for (JSONObject concept : LessonStore.orderedConcepts(lesson)) {
            int score = LessonStore.mastery(lesson, concept.optString("id"));
            if (score >= 0 && score < 70) {
                for (JSONObject prerequisite : LessonStore.gaps(lesson, concept)) {
                    found = true;
                    ui.add(content, lessonRow(prerequisite.optString("title"),
                            "Possible gap for " + concept.optString("title"), () -> conceptDetails(lesson, prerequisite)), 8);
                }
            }
        }
        if (!found) paragraph(content, "Answer a quiz question to check for concepts that need practice.", 4);
    }

    private static String masteryLabel(int score) {
        if (score < 0) return "To explore";
        if (score >= 80) return score + "% · Mastered";
        return score + "% · Keep practising";
    }

    private void conceptDetails(JSONObject parent, JSONObject concept) {
        String title = concept.optString("title");
        List<String> prerequisites = new ArrayList<>();
        JSONArray links = concept.optJSONArray("prerequisites");
        for (int i = 0; links != null && i < links.length(); i++) {
            prerequisites.add(LessonStore.concept(parent, links.optString(i)).optString("title"));
        }
        String message = concept.optString("explanation");
        if (!prerequisites.isEmpty()) message += "\n\nBuilds on " + String.join(", ", prerequisites) + ".";
        String quote = concept.optString("sourceQuote");
        if (!quote.isEmpty()) message += "\n\nFrom your source\n“" + quote + "”";
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setNeutralButton("Original source", (d, w) -> {
                    lesson = parent;
                    source();
                })
                .setNegativeButton("Teach-Back", (d, w) -> {
                    lesson = parent;
                    startTeach(concept.optString("id"));
                })
                .setPositiveButton("Practise", (d, w) -> {
                    lesson = parent;
                    startQuiz(concept.optString("id"));
                }).show();
    }

    private void startQuiz(String target) {
        List<JSONObject> bank = LessonStore.items(lesson, "quiz");
        questions = new ArrayList<>();
        if (target.isEmpty()) {
            for (JSONObject concept : LessonStore.orderedConcepts(lesson)) {
                String id = concept.optString("id");
                if (LessonStore.mastery(lesson, id) >= 0 && LessonStore.mastery(lesson, id) < 70) {
                    for (JSONObject gap : LessonStore.gaps(lesson, concept)) addQuestions(bank, gap.optString("id"));
                    addQuestions(bank, id);
                }
            }
            for (JSONObject item : bank) if (!questions.contains(item)) questions.add(item);
        } else addQuestions(bank, target);
        if (questions.isEmpty()) {
            notice("Add more source material to create questions for this concept.");
            return;
        }
        quizIndex = 0;
        quizCorrect = 0;
        answer = -1;
        show(Screen.QUIZ);
    }

    private void addQuestions(List<JSONObject> bank, String id) {
        for (JSONObject item : bank) {
            if (id.equals(item.optString("conceptId")) && !questions.contains(item)) questions.add(item);
        }
    }

    private void quiz() {
        if (quizIndex >= questions.size()) {
            page("Practice complete", lesson.optString("title"));
            LinearLayout result = ui.surface(palette.tint, Color.TRANSPARENT, 20);
            ui.add(result, ui.display(quizCorrect + " / " + questions.size(), 44), 0);
            paragraph(result, "Correct answers", 0);
            ui.add(content, result, 15);
            ui.add(content, ui.action("Open revision plan", palette.gold, () -> show(Screen.REVIEW)), 13);
            ui.add(content, ui.action("Back to lesson", palette.surface, () -> show(Screen.LESSON)), 8);
            return;
        }
        JSONObject question = questions.get(quizIndex);
        String id = question.optString("conceptId");
        JSONObject concept = LessonStore.concept(lesson, id);
        page("Adaptive quiz", "Question " + (quizIndex + 1) + " of " + questions.size() + " · " + concept.optString("title"));
        ui.add(content, progressBar((quizIndex + (answer < 0 ? 0 : 1)) * 100 / questions.size()), 11);
        LinearLayout prompt = ui.surface(palette.surface, palette.outline, 15);
        ui.add(prompt, ui.text(question.optString("prompt"), 20, palette.text, true), 0);
        ui.add(content, prompt, 13);
        JSONArray choices = question.optJSONArray("choices");
        int correct = question.optInt("answer");
        for (int i = 0; choices != null && i < choices.length(); i++) {
            int index = i;
            String prefix = String.valueOf((char) ('A' + i)) + "   ";
            int fill = answer < 0 ? palette.surface : i == correct ? palette.successSurface : i == answer ? palette.tint : palette.surface;
            TextView option = ui.action(prefix + choices.optString(i), fill, () -> answerQuestion(id, index, correct));
            option.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            if (answer >= 0) option.setEnabled(false);
            ui.add(content, option, 8);
        }
        if (answer >= 0) {
            LinearLayout feedback = ui.surface(answer == correct ? palette.successSurface : palette.tint, Color.TRANSPARENT, 15);
            heading(feedback, answer == correct ? "Correct" : "Take another look", 0);
            paragraph(feedback, question.optString("explanation"), 4);
            if (answer != correct) {
                for (JSONObject gap : LessonStore.gaps(lesson, concept)) {
                    ui.add(feedback, ui.action("Review " + gap.optString("title"), palette.surface, () -> conceptDetails(lesson, gap)), 7);
                }
            }
            ui.add(content, feedback, 10);
            ui.add(content, ui.action(quizIndex + 1 == questions.size() ? "Finish practice" : "Next question", palette.gold, () -> {
                quizIndex++;
                answer = -1;
                show(Screen.QUIZ);
            }), 10);
            if (answer != correct) ui.add(content, ui.action("See revision plan", palette.surface, () -> show(Screen.REVIEW)), 8);
        }
    }

    private void answerQuestion(String id, int choice, int correct) {
        if (answer >= 0) return;
        try {
            store.record(lesson, id, choice == correct, null);
            answer = choice;
            if (choice == correct) quizCorrect++;
            show(Screen.QUIZ);
        } catch (IOException | JSONException e) {
            failure(e);
        }
    }

    private String revisionLabel(JSONObject parent, JSONObject concept) {
        String id = concept.optString("id");
        JSONObject progress = LessonStore.progress(parent, id);
        long due = progress.optLong("due");
        if (due == 0) return "New concept";
        if (due <= System.currentTimeMillis()) return "Due now";
        return "Review " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(due));
    }

    private int dueCount() {
        int count = 0;
        long now = System.currentTimeMillis();
        for (JSONObject parent : store.lessons) {
            for (JSONObject concept : LessonStore.items(parent, "concepts")) {
                long due = LessonStore.progress(parent, concept.optString("id")).optLong("due");
                if (due > 0 && due <= now) count++;
            }
        }
        return count;
    }

    private void review() {
        page("Revision plan", "Revisit weak concepts and build the foundations they depend on.");
        if (store.lessons.isEmpty()) {
            ui.add(content, ui.action("Start with a sample lesson", palette.gold, this::loadSample), 15);
            return;
        }
        LinearLayout due = ui.surface(palette.gold, Color.TRANSPARENT, 15);
        int count = dueCount();
        TextView dueTitle = ui.display(count == 1 ? "1 concept due" : count + " concepts due", 26);
        dueTitle.setTextColor(StudyPalette.BRAND_INK);
        ui.add(due, dueTitle, 0);
        ui.add(due, ui.text(count == 0 ? "Practise any concept to start a schedule."
                : "Start with a prerequisite if one is suggested.", 15, StudyPalette.BRAND_INK, false), 4);
        ui.add(content, due, 14);
        for (JSONObject parent : store.lessons) {
            heading(content, parent.optString("title"), 19);
            for (JSONObject concept : LessonStore.orderedConcepts(parent)) {
                int score = LessonStore.mastery(parent, concept.optString("id"));
                List<JSONObject> gaps = LessonStore.gaps(parent, concept);
                if (score >= 0 && score < 70 && !gaps.isEmpty()) {
                    JSONObject first = gaps.get(0);
                    ui.add(content, lessonRow(first.optString("title"), "Suggested before " + concept.optString("title"),
                            () -> conceptDetails(parent, first)), 7);
                }
                ui.add(content, lessonRow(concept.optString("title"), revisionLabel(parent, concept),
                        () -> conceptDetails(parent, concept)), 7);
            }
        }
    }

    private void chooseTeach() {
        List<JSONObject> concepts = LessonStore.orderedConcepts(lesson);
        String[] names = new String[concepts.size()];
        for (int i = 0; i < concepts.size(); i++) names[i] = concepts.get(i).optString("title");
        new AlertDialog.Builder(this).setTitle("Choose a concept")
                .setItems(names, (d, which) -> startTeach(concepts.get(which).optString("id"))).show();
    }

    private void startTeach(String id) {
        if (!id.equals(conceptId) || !lesson.optString("id").equals(preferences.getString("teachLesson", ""))) {
            teachDraft = "";
            teachFile.delete();
        }
        preferences.edit().putString("teachLesson", lesson.optString("id")).apply();
        conceptId = id;
        show(Screen.TEACH);
    }

    private void teach() {
        JSONObject concept = LessonStore.concept(lesson, conceptId);
        page("Teach-Back", "Explain " + concept.optString("title") + " in your own words.");
        audioPanel(teachFile, "Your explanation");
        if (validAudio(teachFile) && !media.recording()) {
            ui.add(content, ui.action("Transcribe explanation", palette.surface, () -> transcribe(true)), 8);
        }
        ui.add(content, ui.action("Use device dictation", palette.surface, this::dictate), 8);
        heading(content, "Review your response", 15);
        editor = ui.field("Type or review your explanation", teachDraft, 4);
        watch(editor, value -> teachDraft = value);
        ui.add(content, editor, 8);
        ui.add(content, ui.action("Get feedback", palette.gold, () -> assess(concept, true)), 10);
        ui.add(content, ui.action("Check terms on device", palette.surface, () -> assess(concept, false)), 7);
        JSONObject feedback = LessonStore.progress(lesson, conceptId).optJSONObject("feedback");
        if (feedback != null) {
            LinearLayout box = ui.surface(palette.tint, Color.TRANSPARENT, 15);
            boolean practice = feedback.optBoolean("practice");
            heading(box, practice ? "Key terms check" : "Teach-Back feedback", 0);
            ui.add(box, ui.display(feedback.optInt("score") + "%", 34), 1);
            if (practice) paragraph(box, "Term coverage compares word matches. Cloud feedback checks meaning.", 4);
            String strength = feedback.optString("strength");
            String gap = feedback.optString("gap");
            if (!strength.isEmpty()) paragraph(box, strength, 5);
            if (!gap.isEmpty()) paragraph(box, gap, 5);
            paragraph(box, feedback.optString("nextStep"), 5);
            ui.add(box, ui.action("Read concept reference", palette.surface, () -> conceptDetails(lesson, concept)), 8);
            ui.add(content, box, 12);
        }
    }

    private void assess(JSONObject concept, boolean cloud) {
        String text = teachDraft.trim();
        if (text.length() < 12) {
            notice("Record or type a full explanation first.");
            return;
        }
        if (cloud && !hasCloud()) return;
        Runnable evaluate = () -> run(StudyMotion.Work.FEEDBACK,
                () -> cloud ? service.feedback(cloudAccess(), concept, text) : StudyService.practiceFeedback(concept, text),
                feedback -> {
                    try {
                        store.record(lesson, conceptId, null, feedback);
                        show(Screen.TEACH);
                        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    } catch (IOException | JSONException e) {
                        failure(e);
                    }
                });
        if (cloud) consent("Get Teach-Back feedback", "Your transcript and the concept reference will be sent for assessment.", evaluate);
        else evaluate.run();
    }

    private StudyService.Access cloudAccess() {
        return new StudyService.Access(proxyUrl, proxyToken);
    }

    private boolean hasCloud() {
        if (!proxyUrl.isEmpty() && !proxyToken.isEmpty()) return true;
        new AlertDialog.Builder(this).setTitle("Connect study services")
                .setMessage("Enter your hosted service URL and access token to use cloud learning tools.")
                .setNegativeButton("Later", null).setPositiveButton("Open settings", (dialog, button) -> {
                    settingsReturn = screen;
                    show(Screen.SETTINGS);
                }).show();
        return false;
    }

    private void settings() {
        page("Settings", "Personalise your study space and manage your connection.");
        String name = preferences.getString("profileName", "");
        ui.add(content, settingsRow("profile", "Profile", name.isEmpty() ? "Add your name and study details" : name,
                () -> show(Screen.PROFILE)), 15);
        String appearance = preferences.getString("appearance", "system");
        int selected = "light".equals(appearance) ? 1 : "dark".equals(appearance) ? 2 : 0;
        String[] themes = {"System default", "Light mode", "Dark mode"};
        String[] values = {"system", "light", "dark"};
        ui.add(content, settingsRow("appearance", "Appearance", themes[selected], () ->
            new AlertDialog.Builder(this).setTitle("Appearance")
                    .setSingleChoiceItems(themes, selected, (dialog, choice) -> {
                        dialog.dismiss();
                        if (choice == selected) return;
                        preferences.edit().putString("appearance", values[choice]).apply();
                        if (palette.dark == StudyPalette.isDark(values[choice], getResources().getConfiguration())) {
                            show(Screen.SETTINGS);
                        } else recreate();
                    }).setNegativeButton("Cancel", null).show()), 8);
        heading(content, "Cloud connection", 21);
        LinearLayout box = ui.surface(palette.surface, palette.outline, 15);
        heading(box, "Hosted service", 0);
        paragraph(box, "Enter your VidyaBodh service address and access token.", 5);
        EditText server = ui.field("https://your-service.example", proxyUrl, 1);
        server.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ui.add(box, server, 8);
        EditText token = secret("Service access token", proxyToken);
        ui.add(box, token, 7);
        CheckBox remember = new CheckBox(this);
        remember.setText(R.string.remember_connection);
        remember.setTextColor(palette.text);
        remember.setMinimumHeight(ui.dp(48));
        remember.setChecked(rememberConnection);
        ui.add(box, remember, 8);
        ui.add(content, box, 13);
        ui.add(content, ui.action("Test and save connection", palette.gold, () -> {
            String nextUrl = server.getText().toString().trim();
            String nextToken = token.getText().toString().trim();
            if(!proxyUrl.isEmpty() && !proxyUrl.equals(nextUrl) && !proxyToken.isEmpty() && nextToken.equals(proxyToken)) {
                notice("Enter a new token for the new server.");
                return;
            }
            if(!StudyService.Access.validProxy(nextUrl) || nextToken.length()<24) {
                notice("Enter your HTTPS service address and access token.");
                return;
            }
            StudyService.Access access = new StudyService.Access(nextUrl,nextToken);
            boolean keep = remember.isChecked();
            run(StudyMotion.Work.CONNECTION, () -> {
                service.testConnection(access);
                return access;
            }, verified -> {
                proxyUrl = verified.proxy;
                proxyToken = verified.token;
                preferences.edit().putString("proxy", proxyUrl).apply();
                rememberConnection = false;
                connectionStore.clear();
                if (keep) {
                    try {
                        connectionStore.remember(verified);
                        rememberConnection = true;
                    } catch (Exception e) {
                        notice("Connection verified. Secure storage is unavailable for this session.");
                        show(settingsReturn);
                        return;
                    }
                }
                notice("Cloud connection verified");
                show(settingsReturn);
            });
        }), 13);
        ui.add(content, ui.action("Disconnect", palette.surface, () -> {
            proxyToken = "";
            proxyUrl = "";
            rememberConnection = false;
            connectionStore.clear();
            preferences.edit().remove("proxy").apply();
            show(Screen.SETTINGS);
        }), 8);
    }

    private View settingsRow(String symbol, String label, String detail, Runnable action) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(14), ui.dp(11), ui.dp(12), ui.dp(11));
        View icon = ui.icon(symbol, palette.accent, 22);
        icon.setBackground(ui.shape(palette.tint, Color.TRANSPARENT, 13));
        row.addView(icon, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout labels = ui.column();
        ui.add(labels, ui.text(label, 16, palette.text, true), 0);
        ui.add(labels, ui.text(detail, 13, palette.secondary, false), 2);
        ui.weight(row, labels, 12);
        row.addView(ui.icon("chevron", palette.secondary, 16),
                new LinearLayout.LayoutParams(ui.dp(26), ui.dp(28)));
        ui.clickable(row, palette.surface, palette.outline, 17, action);
        return row;
    }

    private void profile() {
        page("Profile", "These details are saved on this phone.");
        LinearLayout form = ui.surface(palette.surface, palette.outline, 16);
        EditText name = profileField(form, "Display name", "Your name", "profileName", 1, 50);
        EditText course = profileField(form, "Class or course", "For example, Class 11 biology", "profileCourse", 1, 65);
        EditText goal = profileField(form, "Study goal", "What would you like to improve?", "profileGoal", 3, 250);
        ui.add(content, form, 15);
        ui.add(content, ui.action("Save profile", palette.gold, () -> {
            preferences.edit().putString("profileName", name.getText().toString().trim())
                    .putString("profileCourse", course.getText().toString().trim())
                    .putString("profileGoal", goal.getText().toString().trim()).apply();
            show(Screen.SETTINGS);
            notice("Profile saved");
        }), 12);
    }

    private EditText profileField(LinearLayout form, String label, String hint, String key, int lines, int limit) {
        EditText field = ui.field(hint, preferences.getString(key, ""), lines);
        field.setId(View.generateViewId());
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        TextView labelView = ui.text(label, 14, palette.text, true);
        labelView.setLabelFor(field.getId());
        ui.add(form, labelView, form.getChildCount() == 0 ? 0 : 13);
        ui.add(form, field, 5);
        return field;
    }

    private EditText secret(String label, String value) {
        EditText input = ui.field(label, value, 1);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return input;
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    private <T> void run(StudyMotion.Work work, Callable<T> task, Consumer<T> done) {
        if (busy != null) return;
        waitFor(work);
        worker.execute(() -> {
            try {
                T result = task.call();
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    endWait();
                    done.accept(result);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    endWait();
                    failure(error);
                });
            }
        });
    }

    private void waitFor(StudyMotion.Work work) {
        hideKeyboard();
        busy = new Dialog(this);
        busy.setContentView(StudyMotion.progress(this, ui, palette, work));
        busy.setCancelable(false);
        busy.show();
        if (busy.getWindow() != null) {
            busy.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(ui.dp(350), getResources().getDisplayMetrics().widthPixels - ui.dp(46));
            busy.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            busy.getWindow().setDimAmount(.4f);
        }
    }

    private void endWait() {
        if (busy != null) busy.dismiss();
        busy = null;
    }

    private void failure(Exception error) {
        String message = error.getMessage();
        if (error instanceof UnknownHostException || error instanceof SocketTimeoutException) {
            message = "The connection was interrupted. Check your internet connection and retry.";
        } else if (error instanceof JSONException) {
            message = "The response could not be read. Try again or use the on-device option.";
        } else if (message == null || message.trim().isEmpty() || message.length() > 220) {
            message = "Could not finish that action. Try again.";
        }
        new AlertDialog.Builder(this).setTitle("Try again").setMessage(message).setPositiveButton("OK", null).show();
    }

    private void notice(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private JSONObject contextFor(JSONObject parent) throws JSONException {
        JSONObject data=new JSONObject().put("course",preferences.getString("profileCourse",""))
                .put("goal",preferences.getString("profileGoal",""));
        if(parent==null) return data;
        JSONArray topics=new JSONArray();
        for(JSONObject concept:LessonStore.orderedConcepts(parent)) {
            String id=concept.optString("id");
            topics.put(new JSONObject().put("title",concept.optString("title"))
                    .put("score",LessonStore.mastery(parent,id))
                    .put("mistake",LessonStore.progress(parent,id).optString("mistake")));
        }
        return data.put("source",parent.optString("source")).put("topics",topics);
    }

    private void references(LinearLayout parent,JSONObject output) {
        int index=0;
        for(JSONObject ref:LessonStore.items(output,"refs")) {
            String url=ref.optString("url");
            int n=++index;
            if(StudyService.Access.validProxy(url.split("[?#]",2)[0]))
                ui.add(parent,ui.action("["+n+"] "+ref.optString("title"),palette.surface,()->{
                    try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
                    catch(ActivityNotFoundException e) { notice("No browser available"); }
                }),6);
        }
    }

    private void summary() {
        String[] modes={"Quick Revision","Detailed Explanation","Exam-Oriented Notes","Beginner-Friendly Explanation",
                "Key Concepts","Formula Sheet","Web-Enhanced Summary"};
        new AlertDialog.Builder(this).setTitle("Summary style").setItems(modes,(d,i)->{
            if(!hasCloud()) return;
            boolean web=i==6;
            consent(modes[i],"Send notes, course, goal and topic progress to your service. "+
                    (web?"A study query will also go to web search.":"Use only your material."),()->
                run(StudyMotion.Work.GUIDE,()->service.task(cloudAccess(),"summary",
                        contextFor(lesson).put("mode",modes[i]).put("web",web),null),output->{
                    LinearLayout box=ui.surface(palette.background,Color.TRANSPARENT,18);
                    ui.add(box,rich(output.optString("text")),0);
                    references(box,output);
                    ScrollView container=new ScrollView(this);
                    container.addView(box);
                    new AlertDialog.Builder(this).setTitle(modes[i]).setView(container)
                        .setPositiveButton("Close",null).setNeutralButton("Copy",(a,b)->copy(output.optString("text"))).show();
                }));
        }).show();
    }

    private android.widget.Spinner options(LinearLayout box,String title,String... values) {
        ui.add(box,ui.text(title,14,palette.secondary,true),9);
        android.widget.Spinner picker=new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setMinimumHeight(ui.dp(48));
        ui.add(box,picker,0);
        return picker;
    }

    private CheckBox toggle(LinearLayout parent,String text) {
        CheckBox item=new CheckBox(this);
        item.setText(text);
        item.setTextColor(palette.text);
        item.setMinHeight(ui.dp(48));
        ui.add(parent,item,3);
        return item;
    }

    private void customQuiz() {
        LinearLayout box=ui.surface(palette.background,Color.TRANSPARENT,16);
        List<String> names=new ArrayList<>();
        names.add("All topics");
        for(JSONObject c:LessonStore.orderedConcepts(lesson)) names.add(c.optString("title"));
        var topic=options(box,"Focus",names.toArray(new String[0]));
        var type=options(box,"Question format","Mixed","MCQ","Multiple select","True or false","Fill in the blank",
                "Matching","Short answer","Numerical","Assertion and reason","Case study","Application");
        var level=options(box,"Difficulty","Adaptive","Easy","Medium","Hard");
        var count=options(box,"Questions","5","1","2","3","4","6","7","8","9","10","11","12");
        CheckBox timed=toggle(box,"60 seconds per question");
        CheckBox exam=toggle(box,"Exam · save feedback until the end");
        CheckBox web=toggle(box,"Include web sources");
        paragraph(box,"Sends lesson notes, course, goal and topic progress to your service. Web mode also sends a search query.",6);
        ScrollView container=new ScrollView(this);
        container.addView(box);
        new AlertDialog.Builder(this).setTitle("Custom quiz").setView(container).setNegativeButton("Cancel",null)
            .setPositiveButton("Generate",(d,w)->{
                if(!hasCloud()) return;
                try {
                    JSONObject data=contextFor(lesson).put("count",Integer.parseInt(count.getSelectedItem().toString()))
                        .put("type",type.getSelectedItem()).put("difficulty",level.getSelectedItem()).put("web",web.isChecked());
                    if(topic.getSelectedItemPosition()>0) data.put("topics",new JSONArray().put(data.getJSONArray("topics").get(topic.getSelectedItemPosition()-1)));
                    run(StudyMotion.Work.GUIDE,()->service.task(cloudAccess(),"quiz",data,null),
                        result->new Session(result,exam.isChecked(),timed.isChecked()).next());
                } catch(JSONException e) { failure(e); }
            }).show();
    }

    private final class Session {
        final JSONObject result;
        final boolean exam,timed;
        final List<JSONObject> rows;
        final List<String> review=new ArrayList<>();
        final java.util.Map<String,int[]> scores=new java.util.LinkedHashMap<>();
        int at,correct;
        Session(JSONObject result,boolean exam,boolean timed) {
            this.result=result;
            this.exam=exam;
            this.timed=timed;
            rows=LessonStore.items(result,"rows");
        }
        void next() {
            if(isDestroyed()||isFinishing()) return;
            LinearLayout box=ui.surface(palette.background,Color.TRANSPARENT,16);
            ScrollView frame=new ScrollView(MainActivity.this);
            frame.addView(box);
            AlertDialog.Builder builder=new AlertDialog.Builder(MainActivity.this).setView(frame);
            if(at>=rows.size()) {
                for(String topic:scores.keySet()) {
                    int[] score=scores.get(topic);
                    heading(box,topic+" · "+score[0]+"/"+score[1],10);
                    paragraph(box,score[0]==score[1]?"Keep this topic fresh with spaced review.":"Review this concept in the map and try Teach-Back today.",4);
                }
                for(String note:review) paragraph(box,note,16);
                references(box,result);
                builder.setTitle(correct+" of "+rows.size()+" correct").setPositiveButton("Finish",(d,w)->show(Screen.LESSON))
                    .setNeutralButton("More practice",(d,w)->customQuiz()).show();
                return;
            }
            JSONObject q=rows.get(at);
            String type=q.optString("type"),topic=q.optString("topic");
            ui.add(box,ui.badge(type+" · "+q.optString("difficulty"),palette.tint,palette.text),0);
            ui.add(box,rich(q.optString("prompt")),12);
            JSONArray choices=q.optJSONArray("options"),keys=q.optJSONArray("answers");
            if(choices==null||keys==null||keys.length()==0) { notice("Incomplete question. Try again."); return; }
            List<CheckBox> picks=new ArrayList<>();
            EditText field=ui.field("Your answer","",1);
            if(choices.length()==0) ui.add(box,field,10);
            for(int i=0;i<choices.length();i++) {
                CheckBox pick=toggle(box,choices.optString(i));
                picks.add(pick);
                if(!"Multiple select".equals(type)) pick.setOnCheckedChangeListener((v,checked)->{
                    if(checked) for(CheckBox other:picks) if(other!=v) other.setChecked(false);
                });
            }
            AlertDialog dialog=builder.setTitle((at+1)+" / "+rows.size()+"  ·  "+topic)
                .setPositiveButton("Submit",null).setNegativeButton("End quiz",(d,w)->show(Screen.LESSON)).show();
            TextView clock=ui.text("",14,palette.accent,true);
            if(timed) ui.add(box,clock,8);
            Runnable submit=()->{
                if(!dialog.isShowing()||isDestroyed()) return;
                dialog.dismiss();
                java.util.Set<String> expected=new java.util.HashSet<>(),given=new java.util.HashSet<>();
                for(int i=0;i<keys.length();i++) expected.add(normal(keys.optString(i)));
                for(CheckBox pick:picks) if(pick.isChecked()) given.add(normal(pick.getText().toString()));
                String typed=normal(field.getText().toString());
                boolean ok=choices.length()>0?expected.equals(given):expected.contains(typed);
                if("Numerical".equals(type)) try {
                    double actual=Double.parseDouble(typed),target=Double.parseDouble(keys.optString(0));
                    ok=Math.abs(actual-target)<=1e-7*Math.max(1,Math.abs(target));
                } catch(NumberFormatException e) { ok=false; }
                String feedback=(ok?"Correct":"Review")+" · "+q.optString("prompt")+"\nYour answer: "+
                    (choices.length()==0?typed:String.join(", ",given))+"\nAnswer: "+String.join(", ",expected)+
                    "\n"+q.optString("explanation")+"\n"+(q.optInt("ref")==0?"Notes":"["+q.optInt("ref")+"]")+" · "+q.optString("quote");
                for(JSONObject c:LessonStore.items(lesson,"concepts")) if(topic.equals(c.optString("title"))) {
                    String id=c.optString("id");
                    try {
                        store.record(lesson,id,ok,null);
                        if(!ok) {
                            LessonStore.progress(lesson,id).put("mistake",feedback.substring(0,Math.min(800,feedback.length())));
                            store.save();
                        }
                    } catch(Exception e) { failure(e); return; }
                    break;
                }
                int[] score=scores.computeIfAbsent(topic,k->new int[2]);
                score[1]++;
                if(ok) { correct++; score[0]++; }
                review.add(feedback);
                at++;
                if(exam) next();
                else new AlertDialog.Builder(MainActivity.this).setMessage(feedback).setCancelable(false)
                    .setPositiveButton(at==rows.size()?"Results":"Next",(d,w)->next()).show();
            };
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->submit.run());
            if(timed) {
                android.os.CountDownTimer countdown=new android.os.CountDownTimer(60000,1000) {
                    public void onTick(long left) { clock.setText(getString(R.string.seconds_left,(left+999)/1000)); }
                    public void onFinish() { submit.run(); }
                }.start();
                dialog.setOnDismissListener(d->countdown.cancel());
            }
        }
        String normal(String text) { return text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," "); }
    }

    private String attachment="",chatId="",chatDraft="";
    private JSONObject thread=new JSONObject();
    private java.util.concurrent.Future<?> sending;
    private int generation;
    private boolean research;
    private SharedPreferences chats() { return getSharedPreferences("conversations",MODE_PRIVATE); }
    private void copy(String text) {
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Study Buddy",text));
        notice("Copied");
    }
    private TextView rich(String text) {
        TextView view=ui.text(StudyText.format(text,palette),16,palette.text,false);
        view.setTextIsSelectable(true);
        return view;
    }
    private void openChat(String id) {
        try {
            thread=new JSONObject(chats().getString(id,"{}"));
            chatId=id;
            chatDraft="";
            attachment=thread.optString("attachment");
            research=false;
            show(Screen.BUDDY);
        } catch(JSONException e) { failure(e); }
    }
    private void history() {
        List<String> ids=new ArrayList<>(chats().getAll().keySet());
        ids.sort(java.util.Collections.reverseOrder());
        if(ids.isEmpty()) { notice("No saved conversations"); return; }
        String[] titles=new String[ids.size()];
        for(int i=0;i<ids.size();i++) try {
            titles[i]=new JSONObject(chats().getString(ids.get(i),"{}")).optString("title");
        } catch(JSONException e) { titles[i]="Unreadable conversation"; }
        new AlertDialog.Builder(this).setTitle("Conversations on this phone").setItems(titles,(d,i)->{
            String id=ids.get(i);
            new AlertDialog.Builder(this).setTitle(titles[i]).setPositiveButton("Open",(a,b)->openChat(id))
                .setNegativeButton("Delete",(a,b)->{
                    chats().edit().remove(id).apply();
                    if(chatId.equals(id)) openChat("");
                    else history();
                }).show();
        }).show();
    }
    private void attachLesson() {
        List<JSONObject> library=store.lessons;
        if(library.isEmpty()) { notice("Create a lesson in Capture first"); return; }
        String[] titles=new String[library.size()];
        for(int i=0;i<titles.length;i++) titles[i]=library.get(i).optString("title");
        new AlertDialog.Builder(this).setTitle("Choose lesson").setItems(titles,(d,i)->{
            attachment="";
            try { thread.put("lesson",library.get(i).optString("id")); } catch(JSONException e) { failure(e); }
            show(Screen.BUDDY);
        }).show();
    }
    private void buddy() {
        page("Study Buddy","Ask a question or connect a lesson.");
        LinearLayout menu=ui.row();
        ui.weight(menu,ui.action("+ New chat",palette.surface,()->openChat("")),0);
        ui.weight(menu,ui.action("History",palette.surface,this::history),8);
        ui.add(content,menu,12);
        List<JSONObject> messages=LessonStore.items(thread,"history");
        if(messages.isEmpty()) {
            LinearLayout welcome=ui.surface(palette.tint,Color.TRANSPARENT,16);
            heading(welcome,"What are you working on?",0);
            String[] prompts={"Explain my notes with examples","Plan my exam revision","Help me understand my mistakes","Suggest an innovative project idea","Quiz me on this topic","Explain a concept step by step"};
            String[] labels={"Explain notes","Exam plan","Review mistakes","Project ideas","Quiz me","Worked example"};
            for(int i=0;i<labels.length;i+=2) {
                LinearLayout pair=ui.row();
                for(int k=i;k<i+2;k++) {
                    String starter=prompts[k];
                    ui.weight(pair,ui.action(labels[k],palette.surface,()->{
                        chatDraft=starter;
                        show(Screen.BUDDY);
                        bottom();
                    }),k==i?0:6);
                }
                ui.add(welcome,pair,6);
            }
            ui.add(content,welcome,14);
        }
        for(JSONObject message:messages) {
            boolean user="user".equals(message.optString("role"));
            LinearLayout card=ui.surface(user?palette.tint:palette.surface,palette.outline,14);
            String text=message.optString("text");
            ui.add(card,ui.text(user?"You":"Study Buddy",13,palette.accent,true),0);
            ui.add(card,rich(text),6);
            references(card,message);
            if(!user) {
                LinearLayout actions=ui.row();
                ui.weight(actions,ui.action("Copy",palette.surface,()->copy(text)),0);
                if(message==messages.get(messages.size()-1) && messages.size()>=2)
                    ui.weight(actions,ui.action("Regenerate",palette.surface,()->ask(messages.get(messages.size()-2).optString("text"),true)),6);
                ui.add(card,actions,10);
            }
            ui.add(content,card,12);
        }
        JSONObject parent=store.find(thread.optString("lesson"));
        if(parent!=null || !attachment.isEmpty())
            ui.add(content,ui.action((attachment.isEmpty()?parent.optString("title"):"Scanned pages")+"  ·  Remove",palette.tint,()->{
                attachment=""; thread.remove("lesson"); thread.remove("attachment");
                if(!chatId.isEmpty()) chats().edit().putString(chatId,thread.toString()).apply();
                show(Screen.BUDDY);
            }),12);
        LinearLayout attach=ui.row();
        ui.weight(attach,ui.action("+ Lesson",palette.surface,this::attachLesson),0);
        ui.weight(attach,ui.action("+ Pages",palette.surface,this::scanOptions),6);
        ui.add(content,attach,12);
        if(!pages.list.isEmpty() && attachment.isEmpty()) ui.add(content,ui.action("Review open pages",palette.tint,()->{
            attachToBuddy=true;
            selectPage(pages.index);
        }),8);
        CheckBox web=toggle(content,"Research with web sources");
        web.setChecked(research);
        web.setOnCheckedChangeListener((v,checked)->research=checked);
        EditText input=ui.field("Ask Study Buddy…",chatDraft,2);
        watch(input,text->chatDraft=text);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        ui.add(content,input,5);
        TextView send=ui.action("Send question  →",palette.gold,()->ask(chatDraft,false));
        ui.add(content,send,8);
        paragraph(content,proxyUrl.isEmpty()?"Offline · Connect a study service in Settings to send.":"Chats are saved on this phone. Check important answers against your notes.",8);
        if(!messages.isEmpty() || !attachment.isEmpty() || parent!=null) bottom();
    }

    private void bottom() {
        ScrollView target=scroll;
        target.post(()->target.scrollTo(0,target.getChildAt(0).getHeight()));
    }
    private void stopReply() {
        generation++;
        if(sending!=null) {
            sending.cancel(true);
            service.cancel();
            sending=null;
        }
    }
    private void ask(String input,boolean regenerate) {
        String question=input.trim();
        if(question.isEmpty()) { notice("Add a question first"); return; }
        if(!hasCloud()) return;
        consent("Ask Study Buddy","Send this question, recent chat, attached material, course, goal and relevant progress to the hosted service."+
                (research?" A search query will also be shared with web search.":""),()->{
            try {
                List<JSONObject> past=LessonStore.items(thread,"history");
                if(regenerate) past=past.subList(0,past.size()-2);
                JSONArray history=new JSONArray();
                int chars=0;
                for(int i=past.size()-1;i>=0 && history.length()<12;i--) {
                    String text=past.get(i).optString("text");
                    if((chars+=text.length())>36000) break;
                    history.put(new JSONObject().put("role",past.get(i).optString("role")).put("text",text));
                }
                JSONArray ordered=new JSONArray();
                for(int i=history.length()-1;i>=0;i--) ordered.put(history.get(i));
                JSONObject data=contextFor(store.find(thread.optString("lesson"))).put("history",ordered)
                    .put("question",question).put("web",research);
                if(!attachment.isEmpty()) data.put("source",attachment);
                JSONArray turns=new JSONArray(past);
                turns.put(new JSONObject().put("role","user").put("text",question));
                hideKeyboard();
                content.removeAllViews();
                heading(content,"Study Buddy",8);
                ui.add(content,rich(question),12);
                TextView partial=ui.text("Reading your question…",16,palette.text,false);
                ui.add(content,ui.action("Stop generation",palette.tint,()->{stopReply();show(Screen.BUDDY);}),12);
                ui.add(content,partial,14);
                int ticket=++generation;
                StudyService.Access access=cloudAccess();
                sending=worker.submit(()->{
                    try {
                        JSONObject output=service.task(access,"chat",data,text->runOnUiThread(()->{
                            if(ticket==generation) partial.setText(text);
                        }));
                        if(output.getString("text").trim().isEmpty()) throw new IOException("Empty reply. Try again.");
                        turns.put(output.put("role","assistant"));
                        runOnUiThread(()->{
                            if(ticket!=generation || isDestroyed()) return;
                            sending=null;
                            try {
                                if(chatId.isEmpty()) chatId=Long.toString(System.currentTimeMillis());
                                if(!thread.has("title")) thread.put("title",question.substring(0,Math.min(70,question.length())));
                                thread.put("history",turns).put("attachment",attachment);
                                chats().edit().putString(chatId,thread.toString()).apply();
                                chatDraft="";
                                show(Screen.BUDDY);
                            } catch(JSONException e) { failure(e); }
                        });
                    } catch(Exception e) {
                        runOnUiThread(()->{
                            if(ticket!=generation || isDestroyed()) return;
                            sending=null;
                            show(Screen.BUDDY);
                            failure(e);
                        });
                    }
                });
            } catch(JSONException e) { failure(e); }
        });
    }
}
