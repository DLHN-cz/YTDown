package cz.middle.ytdown;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;\nimport android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;
import com.yausername.youtubedl_android.mapper.VideoInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Unit;
import kotlin.jvm.functions.Function3;

public class MainActivity extends Activity {
    private static final String PREFS = "ytdown_settings";
    private static final String HISTORY_KEY = "history";
    private static final int MAX_HISTORY = 50;
    private static final int PAGE_SETTINGS = 0;
    private static final int PAGE_DOWNLOAD = 1;
    private static final int PAGE_HISTORY = 2;
    private static final int BRAND_RED = Color.rgb(148, 27, 44);
    private static final int BRAND_RED_DARK = Color.rgb(112, 22, 35);
    private static final int BRAND_RED_TINT = Color.rgb(247, 230, 233);
    private static final Pattern YOUTUBE_LINK = Pattern.compile("https?://(?:www\\.|m\\.)?(?:youtube\\.com|youtu\\.be)/[^\\s]+", Pattern.CASE_INSENSITIVE);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private EditText urlInput;
    private Button downloadButton;
    private Button cancelButton;
    private ProgressBar progressBar;
    private TextView status;
    private TextView qualitySummary;
    private LinearLayout historyList;
    private FrameLayout pageHost;
    private View settingsPage;
    private View downloadPage;
    private View historyPage;
    private final ArrayList<PixelIconView> navIcons = new ArrayList<>();
    private final ArrayList<TextView> navLabels = new ArrayList<>();
    private final ArrayList<Integer> navPages = new ArrayList<>();
    private int currentPage = PAGE_DOWNLOAD;
    private String processId;
    private String activeRecordId;
    private boolean downloading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
        updateQualitySummary();
        renderHistory();
        handleIncomingIntent(getIntent());
        checkForStartupUpdates();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setClipChildren(false);

        LinearLayout header = new LinearLayout(this);
        header.setVisibility(View.VISIBLE);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(4), dp(16), dp(4));
        header.setBackgroundColor(Color.WHITE);
        header.setElevation(dp(1));
        root.addView(header, params(-1, dp(72)));
        BrandLogoView brand = new BrandLogoView(this);
        brand.setContentDescription("YTDown");
        header.addView(brand, params(dp(250), dp(60)));

        pageHost = new SwipePageHost(this);
        pageHost.setClipChildren(false);
        pageHost.addView(new GridBackgroundView(this), new FrameLayout.LayoutParams(-1, -1));
        downloadPage = buildDownloadPage();
        settingsPage = buildSettingsPage();
        historyPage = buildHistoryPage();
        pageHost.addView(downloadPage, new FrameLayout.LayoutParams(-1, -1));
        pageHost.addView(settingsPage, new FrameLayout.LayoutParams(-1, -1));
        pageHost.addView(historyPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(pageHost, new LinearLayout.LayoutParams(-1, 0, 1));
        buildBottomNavigation(root);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        root.requestApplyInsets();
        showPage(PAGE_DOWNLOAD);
    }

    private View buildDownloadPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout page = pageColumn(scroll);
        addPageHeading(page, getString(R.string.download_heading), getString(R.string.download_subtitle));

        LinearLayout card = addCard(page);
        label(card, getString(R.string.video_url_label));
        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint(R.string.video_url_hint);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        urlInput.setBackground(rounded(Color.WHITE, 10, Color.rgb(214, 216, 220)));
        LinearLayout.LayoutParams inputParams = params(-1, -2);
        inputParams.topMargin = dp(8);
        card.addView(urlInput, inputParams);
        urlInput.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) pageHost.requestDisallowInterceptTouchEvent(true);
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                pageHost.requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });

        qualitySummary = new TextView(this);
        qualitySummary.setTextSize(14);
        qualitySummary.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams qualityParams = params(-1, -2);
        qualityParams.topMargin = dp(14);
        qualityParams.bottomMargin = dp(16);
        card.addView(qualitySummary, qualityParams);

        downloadButton = button(getString(R.string.download_to_gallery), true);
        card.addView(downloadButton, params(-1, dp(52)));
        downloadButton.setOnClickListener(v -> startDownload(urlInput.getText().toString().trim()));
        cancelButton = button(getString(R.string.cancel_download), false);
        LinearLayout.LayoutParams cancelParams = params(-1, dp(46));
        cancelParams.topMargin = dp(8);
        card.addView(cancelButton, cancelParams);
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(v -> cancelDownload());

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setProgressTintList(ColorStateList.valueOf(BRAND_RED));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(BRAND_RED_TINT));
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = params(-1, dp(8));
        progressParams.topMargin = dp(18);
        card.addView(progressBar, progressParams);

        status = new TextView(this);
        status.setText(R.string.status_ready);
        status.setTextSize(14);
        status.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(8);
        card.addView(status, statusParams);

        TextView note = new TextView(this);
        note.setText(R.string.download_note);
        note.setTextSize(12);
        note.setTextColor(Color.rgb(112, 115, 122));
        LinearLayout.LayoutParams noteParams = params(-1, -2);
        noteParams.leftMargin = dp(4);
        noteParams.rightMargin = dp(4);
        page.addView(note, noteParams);
        return scroll;
    }

    private View buildSettingsPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = pageColumn(scroll);
        addPageHeading(page, getString(R.string.settings_heading), getString(R.string.settings_subtitle));

        LinearLayout qualityCard = addCard(page);
        label(qualityCard, getString(R.string.default_video_quality));
        RadioGroup qualityGroup = new RadioGroup(this);
        qualityGroup.setOrientation(RadioGroup.VERTICAL);
        String[] qualities = getResources().getStringArray(R.array.qualities);
        int selected = Math.max(0, Math.min(qualities.length - 1, getPrefs().getInt("quality_index", 0)));
        int[] ids = new int[qualities.length];
        for (int i = 0; i < qualities.length; i++) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            ids[i] = option.getId();
            option.setText(qualities[i]);
            option.setTextSize(15);
            option.setTextColor(Color.rgb(45, 49, 56));
            option.setButtonTintList(ColorStateList.valueOf(BRAND_RED));
            qualityGroup.addView(option, params(-1, dp(48)));
        }
        qualityGroup.check(ids[selected]);
        qualityGroup.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] == checkedId) {
                    getPrefs().edit().putInt("quality_index", i).apply();
                    updateQualitySummary();
                    break;
                }
            }
        });
        qualityCard.addView(qualityGroup, params(-1, -2));

        LinearLayout componentCard = addCard(page);
        label(componentCard, getString(R.string.components_title));
        TextView componentNote = new TextView(this);
        componentNote.setText(R.string.components_note);
        componentNote.setTextSize(14);
        componentNote.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams componentNoteParams = params(-1, -2);
        componentNoteParams.topMargin = dp(8);
        componentCard.addView(componentNote, componentNoteParams);
        Button manageComponents = button(getString(R.string.check_components), false);
        LinearLayout.LayoutParams manageParams = params(-1, dp(48));
        manageParams.topMargin = dp(14);
        componentCard.addView(manageComponents, manageParams);
        manageComponents.setOnClickListener(v -> showComponentUpdates());

        LinearLayout aboutCard = addCard(page);
        label(aboutCard, getString(R.string.about_app));
        TextView aboutInfo = new TextView(this);
        aboutInfo.setTextSize(14);
        aboutInfo.setTextColor(Color.rgb(78, 82, 88));
        aboutInfo.setText(getString(R.string.about_versions,
                BuildConfig.VERSION_NAME, currentYtdlpVersion(), BuildConfig.YTDLP_ANDROID_VERSION));
        LinearLayout.LayoutParams aboutInfoParams = params(-1, -2);
        aboutInfoParams.topMargin = dp(8);
        aboutCard.addView(aboutInfo, aboutInfoParams);
        return scroll;
    }

    private View buildHistoryPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = pageColumn(scroll);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(heading, params(-1, -2));
        TextView title = new TextView(this);
        title.setText(R.string.tab_history);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(BRAND_RED_DARK);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button clearHistory = button(getString(R.string.clear), false);
        heading.addView(clearHistory, params(-2, dp(42)));
        clearHistory.setOnClickListener(v -> confirmClearHistory());
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = params(-1, -2);
        listParams.topMargin = dp(14);
        page.addView(historyList, listParams);
        return scroll;
    }

    private LinearLayout pageColumn(ScrollView scroll) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(20), dp(18), dp(22));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        return page;
    }

    private void addPageHeading(LinearLayout page, String title, String subtitle) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(24);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(BRAND_RED_DARK);
        page.addView(heading, params(-1, -2));
        TextView description = new TextView(this);
        description.setText(subtitle);
        description.setTextSize(14);
        description.setTextColor(Color.rgb(92, 96, 103));
        LinearLayout.LayoutParams descParams = params(-1, -2);
        descParams.topMargin = dp(4);
        descParams.bottomMargin = dp(16);
        page.addView(description, descParams);
    }

    private LinearLayout addCard(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(rounded(Color.WHITE, 14, Color.rgb(225, 226, 230)));
        LinearLayout.LayoutParams cardParams = params(-1, -2);
        cardParams.bottomMargin = dp(12);
        parent.addView(card, cardParams);
        return card;
    }

    private GradientDrawable rounded(int fillColor, int radius, int strokeColor) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fillColor);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), strokeColor);
        return shape;
    }

    private void buildBottomNavigation(LinearLayout root) {
        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(Color.WHITE);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setElevation(dp(8));
        root.addView(bar, params(-1, dp(68)));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Color.WHITE);
        bar.addView(row, new FrameLayout.LayoutParams(-1, -1));
        row.addView(createNavigationItem(getString(R.string.tab_settings), PixelIconView.SETTINGS, PAGE_SETTINGS), new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(new FrameLayout(this), new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(createNavigationItem(getString(R.string.tab_history), PixelIconView.HISTORY, PAGE_HISTORY), new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout download = new LinearLayout(this);
        download.setOrientation(LinearLayout.VERTICAL);
        download.setGravity(Gravity.CENTER);
        download.setPadding(dp(12), dp(7), dp(12), dp(5));
        download.setBackground(rounded(BRAND_RED, 16, BRAND_RED));
        download.setElevation(dp(7));
        PixelIconView downloadIcon = new PixelIconView(this, PixelIconView.DOWNLOAD);
        downloadIcon.setIconColor(Color.WHITE);
        download.addView(downloadIcon, params(dp(26), dp(26)));
        TextView downloadLabel = new TextView(this);
        downloadLabel.setText(R.string.tab_download);
        downloadLabel.setTextSize(12);
        downloadLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        downloadLabel.setTextColor(Color.WHITE);
        download.addView(downloadLabel, params(-2, -2));
        FrameLayout.LayoutParams downloadParams = new FrameLayout.LayoutParams(dp(104), dp(74), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        downloadParams.bottomMargin = dp(2);
        bar.addView(download, downloadParams);
        download.setTranslationY(-dp(12));
        download.setOnClickListener(v -> showPage(PAGE_DOWNLOAD));
    }

    private View createNavigationItem(String title, int iconType, int page) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        PixelIconView icon = new PixelIconView(this, iconType);
        TextView text = new TextView(this);
        text.setText(title);
        text.setTextSize(11);
        text.setGravity(Gravity.CENTER);
        item.addView(icon, params(dp(23), dp(23)));
        LinearLayout.LayoutParams textParams = params(-1, -2);
        textParams.topMargin = dp(3);
        item.addView(text, textParams);
        navIcons.add(icon);
        navLabels.add(text);
        navPages.add(page);
        item.setOnClickListener(v -> showPage(page));
        return item;
    }

    private void showPage(int page) {
        currentPage = page;
        if (settingsPage != null) settingsPage.setVisibility(page == PAGE_SETTINGS ? View.VISIBLE : View.GONE);
        if (downloadPage != null) downloadPage.setVisibility(page == PAGE_DOWNLOAD ? View.VISIBLE : View.GONE);
        if (historyPage != null) historyPage.setVisibility(page == PAGE_HISTORY ? View.VISIBLE : View.GONE);
        if (page == PAGE_HISTORY) renderHistory();
        for (int i = 0; i < navIcons.size(); i++) {
            boolean selected = navPages.get(i) == page;
            int color = selected ? BRAND_RED : Color.rgb(132, 135, 141);
            navIcons.get(i).setIconColor(color);
            navLabels.get(i).setTextColor(color);
            navLabels.get(i).setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void showComponentUpdates() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView versions = new TextView(this);
        versions.setText(getString(R.string.about_versions,
                BuildConfig.VERSION_NAME, currentYtdlpVersion(), BuildConfig.YTDLP_ANDROID_VERSION));
        versions.setTextSize(14);
        versions.setTextColor(Color.rgb(53, 65, 57));
        content.addView(versions, params(-1, -2));

        Button check = button(getString(R.string.check_stable_release), false);
        LinearLayout.LayoutParams checkParams = params(-1, dp(46));
        checkParams.topMargin = dp(12);
        content.addView(check, checkParams);

        Button updateYtdlp = button(getString(R.string.update_ytdlp_now), true);
        LinearLayout.LayoutParams updateParams = params(-1, dp(48));
        updateParams.topMargin = dp(8);
        content.addView(updateYtdlp, updateParams);

        TextView result = new TextView(this);
        result.setTextSize(13);
        result.setTextColor(Color.rgb(78, 88, 82));
        LinearLayout.LayoutParams resultParams = params(-1, -2);
        resultParams.topMargin = dp(12);
        content.addView(result, resultParams);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.component_update_title)
                .setView(content)
                .setNegativeButton(R.string.done, null)
                .create();
        dialog.show();

        check.setOnClickListener(v -> {
            check.setEnabled(false);
            result.setText(R.string.checking_stable_release);
            executor.execute(() -> {
                try {
                    HttpURLConnection connection = (HttpURLConnection) new URL("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest").openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("Accept", "application/vnd.github+json");
                    connection.setRequestProperty("User-Agent", "YTDown-Android");
                    int responseCode = connection.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300) throw new IllegalStateException("HTTP " + responseCode);
                    java.io.InputStream stream = connection.getInputStream();
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    stream.close();
                    connection.disconnect();
                    JSONObject release = new JSONObject(bytes.toString("UTF-8"));
                    String latest = release.optString("tag_name", "").replaceFirst("^[vV]", "");
                    String releaseUrl = release.optString("html_url", "https://github.com/yt-dlp/yt-dlp/releases");
                    String current = YoutubeDL.getInstance().version(getApplication());
                    String trackedVersion = getPrefs().getString("tracked_ytdlp_version", null);
                    if (trackedVersion != null && !trackedVersion.trim().isEmpty()
                            && (current == null || current.trim().isEmpty() || isVersionNewer(trackedVersion, current))) {
                        current = trackedVersion;
                    }
                    String detectedVersion = current;
                    boolean newer = detectedVersion == null || detectedVersion.trim().isEmpty() || isVersionNewer(latest, detectedVersion);
                    main.post(() -> {
                        check.setEnabled(true);
                        if (newer) {
                            String installed = detectedVersion == null || detectedVersion.trim().isEmpty()
                                    ? getString(R.string.installed_version_unknown)
                                    : getString(R.string.installed_version, detectedVersion);
                            result.setText(getString(R.string.new_ytdlp_available, latest) + " " + installed);
                            result.setOnClickListener(view -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl))));
                        } else {
                            result.setText(getString(R.string.ytdlp_current, detectedVersion, latest));
                            result.setOnClickListener(null);
                        }
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        check.setEnabled(true);
                        result.setText(getString(R.string.release_check_failed, safe(e.getMessage())));
                    });
                }
            });
        });

        updateYtdlp.setOnClickListener(v -> {
            if (downloading) {
                result.setText(R.string.ytdlp_update_blocked);
                return;
            }
            updateYtdlp.setEnabled(false);
            result.setText(R.string.updating_stable_ytdlp);
            executor.execute(() -> {
                try {
                    Object updateStatus = YoutubeDL.getInstance().updateYoutubeDL(getApplication(), YoutubeDL.UpdateChannel._STABLE);
                    String version = YoutubeDL.getInstance().versionName(getApplication());
                    String versionTag = YoutubeDL.getInstance().version(getApplication());
                    if (versionTag != null && !versionTag.trim().isEmpty()) {
                        getPrefs().edit().putString("tracked_ytdlp_version", versionTag).apply();
                    }
                    main.post(() -> {
                        updateYtdlp.setEnabled(true);
                        result.setText(getString(R.string.ytdlp_update_succeeded, version, updateStatus));
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        updateYtdlp.setEnabled(true);
                        result.setText(getString(R.string.ytdlp_update_failed, safe(e.getMessage())));
                    });
                }
            });
        });
    }
    private void checkForStartupUpdates() {
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest").openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "YTDown-Android");
                int responseCode = connection.getResponseCode();
                if (responseCode < 200 || responseCode >= 300) return;
                java.io.InputStream stream = connection.getInputStream();
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
                stream.close();
                JSONObject release = new JSONObject(bytes.toString("UTF-8"));
                String latest = release.optString("tag_name", "").replaceFirst("^[vV]", "");
                String releaseUrl = release.optString("html_url", "https://github.com/yt-dlp/yt-dlp/releases");
                String current = YoutubeDL.getInstance().version(getApplication());
                String trackedVersion = getPrefs().getString("tracked_ytdlp_version", null);
                if (trackedVersion != null && !trackedVersion.trim().isEmpty()
                        && (current == null || current.trim().isEmpty() || isVersionNewer(trackedVersion, current))) {
                    current = trackedVersion;
                }
                String detectedVersion = current;
                if (latest.isEmpty() || (current != null && !current.trim().isEmpty() && !isVersionNewer(latest, current))) return;
                if (latest.length() > 0) {
                    main.post(() -> {
                        if (!isFinishing() && !isDestroyed() && !downloading) showStartupUpdateDialog(latest, detectedVersion, releaseUrl);
                    });
                }
            } catch (Exception ignored) {
                // Do not interrupt startup when the device is offline or GitHub is unavailable.
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void showStartupUpdateDialog(String latestVersion, String currentVersion, String releaseUrl) {
        String message = currentVersion == null || currentVersion.trim().isEmpty()
                ? getString(R.string.startup_update_message_unknown, latestVersion)
                : getString(R.string.startup_update_message, latestVersion, currentVersion);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.component_update_title_short)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.update, (d, which) -> updateYtdlpFromStartup(latestVersion))
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.rgb(118, 121, 127));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(BRAND_RED);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        });
        dialog.show();
    }

    private void updateYtdlpFromStartup(String latestVersion) {
        if (downloading) {
            Toast.makeText(this, R.string.ytdlp_update_blocked, Toast.LENGTH_LONG).show();
            return;
        }
        ProgressBar progress = new ProgressBar(this);
        LinearLayout body = new LinearLayout(this);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(dp(24), dp(8), dp(24), dp(8));
        body.addView(progress, params(dp(32), dp(32)));
        TextView message = new TextView(this);
        message.setText(getString(R.string.downloading_ytdlp_version, latestVersion));
        message.setTextSize(15);
        message.setTextColor(Color.rgb(55, 58, 64));
        LinearLayout.LayoutParams messageParams = params(-2, -2);
        messageParams.leftMargin = dp(16);
        body.addView(message, messageParams);
        AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.component_update_title_short)
                .setView(body)
                .setCancelable(false)
                .create();
        progressDialog.show();
        executor.execute(() -> {
            try {
                Object updateStatus = YoutubeDL.getInstance().updateYoutubeDL(getApplication(), YoutubeDL.UpdateChannel._STABLE);
                String installed = YoutubeDL.getInstance().versionName(getApplication());
                String installedTag = YoutubeDL.getInstance().version(getApplication());
                if (installedTag != null && !installedTag.trim().isEmpty()) {
                    getPrefs().edit().putString("tracked_ytdlp_version", installedTag).apply();
                }
                main.post(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, getString(R.string.ytdlp_update_succeeded, installed, updateStatus), Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                main.post(() -> {
                    progressDialog.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.component_update_failed)
                            .setMessage(safe(e.getMessage()))
                            .setPositiveButton(R.string.close, null)
                            .show();
                });
            }
        });
    }
    private boolean isVersionNewer(String candidate, String current) {
        try {
            String[] a = candidate.split("\\.");
            String[] b = current.split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int left = i < a.length ? Integer.parseInt(a[i].replaceAll("[^0-9].*$", "")) : 0;
                int right = i < b.length ? Integer.parseInt(b[i].replaceAll("[^0-9].*$", "")) : 0;
                if (left != right) return left > right;
            }
        } catch (Exception ignored) { }
        return false;
    }

    private void updateQualitySummary() {
        String[] qualities = getResources().getStringArray(R.array.qualities);
        int quality = Math.max(0, Math.min(qualities.length - 1, getPrefs().getInt("quality_index", 0)));
        qualitySummary.setText(getString(R.string.quality_summary, qualities[quality]));
    }

    private String currentYtdlpVersion() {
        try {
            String version = YoutubeDL.getInstance().version(getApplication());
            if (version == null || version.trim().isEmpty()) {
                version = YoutubeDL.getInstance().versionName(getApplication());
            }
            return version == null || version.trim().isEmpty() ? getString(R.string.version_unknown) : version;
        } catch (Exception ignored) {
            return getString(R.string.version_unknown);
        }
    }

    private void startDownload(String url) {
        if (downloading) {
            Toast.makeText(this, R.string.download_already_running, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isYoutubeUrl(url)) {
            urlInput.setError(getString(R.string.invalid_youtube_url));
            return;
        }
        YTDownApplication app = (YTDownApplication) getApplication();
        if (!app.isInitialized()) {
            showStatus(getString(R.string.ytdlp_start_failed, safe(app.getInitializationError())), false);
            return;
        }
        hideKeyboard();
        downloading = true;
        processId = UUID.randomUUID().toString();
        activeRecordId = processId;
        addHistory(activeRecordId, url, url, getString(R.string.history_downloading), null);
        setBusy(true);
        progressBar.setProgress(0);
        showStatus(getString(R.string.loading_video_info), true);
        final String currentProcessId = processId;
        String[] qualities = getResources().getStringArray(R.array.qualities);
        final int quality = Math.max(0, Math.min(qualities.length - 1, getPrefs().getInt("quality_index", 0)));

        executor.execute(() -> {
            try {
                VideoInfo info = YoutubeDL.getInstance().getInfo(url);
                String title = info.getTitle() == null || info.getTitle().trim().isEmpty() ? url : info.getTitle();
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    updateHistory(currentProcessId, title, getString(R.string.history_downloading), null);
                    showStatus(getString(R.string.downloading_video, title), true);
                });

                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "YTDown");
                if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException(getString(R.string.temporary_folder_error));
                long startedAt = System.currentTimeMillis();
                YoutubeDLRequest request = new YoutubeDLRequest(url);
                request.addOption("--no-playlist");
                request.addOption("--newline");
                request.addOption("-o", new File(dir, "%(title).180B [%(id)s].%(ext)s").getAbsolutePath());
                String height = quality == 1 ? "1080" : quality == 2 ? "720" : quality == 3 ? "480" : null;
                String heightLimit = height == null ? "" : "[height<=" + height + "]";
                String compatibleVideo = "bv[ext=mp4][vcodec^=avc1]" + heightLimit;
                String compatibleAudio = "ba[ext=m4a][acodec^=mp4a]";
                String compatibleCombined = "b[ext=mp4][vcodec^=avc1][acodec^=mp4a]" + heightLimit;
                request.addOption("-f", compatibleVideo + "+" + compatibleAudio + "/" + compatibleCombined);
                request.addOption("--merge-output-format", "mp4");
                request.addOption("--postprocessor-args", "Merger+ffmpeg_o:-movflags +faststart");

                Function3<Float, Long, String, Unit> callback = (progress, eta, line) -> {
                    main.post(() -> {
                        if (!isCurrent(currentProcessId)) return;
                        int value = Math.max(0, Math.min(100, progress.intValue()));
                        progressBar.setProgress(value);
                        status.setText(line == null || line.isEmpty()
                                ? getString(R.string.progress_percent, value)
                                : line);
                    });
                    return Unit.INSTANCE;
                };
                YoutubeDLResponse response = YoutubeDL.getInstance().execute(request, currentProcessId, callback);
                File result = findNewestFile(dir, startedAt);
                if (result == null || !result.isFile()) throw new IllegalStateException(getString(R.string.output_file_error));
                Uri galleryUri = copyToGallery(result, title);
                result.delete();
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    downloading = false;
                    updateHistory(currentProcessId, title, getString(R.string.history_completed), galleryUri.toString());
                    setBusy(false);
                    progressBar.setProgress(100);
                    showStatus(R.string.video_saved_to_gallery, false);
                    Toast.makeText(this, R.string.download_already_running, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    downloading = false;
                    String error = getString(R.string.history_failed, safe(e.getMessage()));
                    updateHistory(currentProcessId, url, error, null);
                    setBusy(false);
                    showStatus(getString(R.string.download_failed, safe(e.getMessage())), false);
                });
            }
        });
    }

    private Uri copyToGallery(File source, String title) throws Exception {
        String mime = mimeType(source);
        String displayName = source.getName();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Video.Media.MIME_TYPE, mime);
        values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/YTDown");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri target = getContentResolver().insert(collection, values);
        if (target == null) throw new IllegalStateException(getString(R.string.android_gallery_create_error));
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = getContentResolver().openOutputStream(target)) {
                if (output == null) throw new IllegalStateException(getString(R.string.gallery_file_open_error));
                byte[] buffer = new byte[128 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Video.Media.IS_PENDING, 0);
            getContentResolver().update(target, ready, null, null);
            return target;
        } catch (Exception e) {
            getContentResolver().delete(target, null, null);
            throw e;
        }
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (shared == null) shared = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        String url = extractYoutubeUrl(shared);
        if (url == null) {
            showStatus(R.string.shared_youtube_link_missing, false);
            return;
        }
        showPage(PAGE_DOWNLOAD);
        urlInput.setText(url);
        startDownload(url);
    }

    private String extractYoutubeUrl(String value) {
        if (value == null) return null;
        Matcher matcher = YOUTUBE_LINK.matcher(value);
        if (!matcher.find()) return null;
        String result = matcher.group();
        while (result.endsWith(")") || result.endsWith("]") || result.endsWith(".") || result.endsWith(",")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private void cancelDownload() {
        if (!downloading || processId == null) return;
        String id = processId;
        downloading = false;
        processId = null;
        activeRecordId = null;
        new Thread(() -> YoutubeDL.getInstance().destroyProcessById(id), "YTDown-Cancel").start();
        updateHistory(id, "", getString(R.string.download_cancelled), null);
        setBusy(false);
        showStatus(R.string.download_cancelled_status, false);
    }

    private void openGalleryVideo(String uriString) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(Uri.parse(uriString), "video/*");
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        } catch (Exception e) {
            Toast.makeText(this, R.string.video_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private boolean isYoutubeUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            String host = uri.getHost();
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) && host != null
                    && (host.equalsIgnoreCase("youtu.be") || host.equalsIgnoreCase("youtube.com")
                    || host.toLowerCase(Locale.ROOT).endsWith(".youtube.com"));
        } catch (Exception ignored) {
            return false;
        }
    }

    private String mimeType(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".webm")) return "video/webm";
        if (name.endsWith(".mkv")) return "video/x-matroska";
        if (name.endsWith(".mov")) return "video/quicktime";
        return "video/mp4";
    }

    private File findNewestFile(File dir, long newerThan) {
        File[] files = dir.listFiles(File::isFile);
        if (files == null) return null;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (File file : files) if (file.lastModified() >= newerThan - 2000) return file;
        return null;
    }

    private void addHistory(String id, String url, String title, String result, String uri) {
        JSONArray history = readHistory();
        JSONObject item = new JSONObject();
        try {
            item.put("id", id);
            item.put("url", url);
            item.put("title", title);
            item.put("result", result);
            item.put("uri", uri == null ? "" : uri);
            item.put("time", System.currentTimeMillis());
            history.put(0, item);
        } catch (Exception ignored) { }
        writeHistory(history);
        renderHistory();
    }

    private void updateHistory(String id, String title, String result, String uri) {
        JSONArray history = readHistory();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                try {
                    if (title != null && !title.isEmpty()) item.put("title", title);
                    item.put("result", result);
                    item.put("uri", uri == null ? "" : uri);
                    item.put("time", System.currentTimeMillis());
                } catch (Exception ignored) { }
                break;
            }
        }
        writeHistory(history);
        renderHistory();
    }

    private JSONArray readHistory() {
        try { return new JSONArray(getPrefs().getString(HISTORY_KEY, "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private void writeHistory(JSONArray history) {
        JSONArray capped = new JSONArray();
        for (int i = 0; i < Math.min(history.length(), MAX_HISTORY); i++) capped.put(history.opt(i));
        getPrefs().edit().putString(HISTORY_KEY, capped.toString()).apply();
    }

    private void renderHistory() {
        if (historyList == null) return;
        historyList.removeAllViews();
        JSONArray history = readHistory();
        if (history.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.history_empty);
            empty.setTextSize(14);
            empty.setTextColor(Color.rgb(94, 103, 97));
            historyList.addView(empty, params(-1, dp(48)));
            return;
        }
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) continue;
            String title = item.optString("title", item.optString("url", getString(R.string.video_url_label)));
            String result = item.optString("result", "");
            String uri = item.optString("uri", "");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(rounded(Color.WHITE, 12, Color.rgb(225, 226, 230)));
            LinearLayout.LayoutParams rowParams = params(-1, -2);
            rowParams.bottomMargin = dp(8);
            historyList.addView(row, rowParams);
            TextView titleView = new TextView(this);
            titleView.setText(title);
            titleView.setTextSize(15);
            titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            titleView.setTextColor(Color.rgb(35, 44, 38));
            row.addView(titleView);
            TextView resultView = new TextView(this);
            resultView.setText(localizeHistoryResult(result));
            resultView.setTextSize(13);
            resultView.setTextColor(uri.isEmpty() ? Color.rgb(94, 103, 97) : BRAND_RED);
            LinearLayout.LayoutParams resultParams = params(-1, -2);
            resultParams.topMargin = dp(4);
            row.addView(resultView, resultParams);
            String url = item.optString("url", getString(R.string.video_url_label));
            if (!url.isEmpty()) {
                TextView urlView = new TextView(this);
                urlView.setText(url);
                urlView.setTextSize(11);
                urlView.setTextColor(Color.rgb(112, 115, 108));
                urlView.setMaxLines(1);
                row.addView(urlView);
            }
            if (!uri.isEmpty()) {
                row.setClickable(true);
                row.setFocusable(true);
                row.setOnClickListener(v -> openGalleryVideo(uri));
            }
        }
    }

    private void confirmClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_history_title)
                .setMessage(R.string.clear_history_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clear, (dialog, which) -> {
                    getPrefs().edit().remove(HISTORY_KEY).apply();
                    renderHistory();
                }).show();
    }

    private boolean isCurrent(String id) { return id != null && id.equals(processId); }

    private void setBusy(boolean busy) {
        downloadButton.setEnabled(!busy);
        downloadButton.setText(busy ? R.string.busy_download_button : R.string.download_to_gallery);
        urlInput.setEnabled(!busy);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        cancelButton.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void showStatus(String text, boolean active) {
        status.setText(text);
        status.setTextColor(active ? BRAND_RED : Color.rgb(78, 88, 82));
    }

    private void showStatus(int textRes, boolean active) {
        showStatus(getString(textRes), active);
    }

    private String localizeHistoryResult(String result) {
        if (result == null || result.isEmpty()) return "";
        if (result.equals("Stahov\u00e1n\u00ed") || result.equals("Downloading")) {
            return getString(R.string.history_downloading);
        }
        if (result.startsWith("Dokon\u010deno") || result.startsWith("Completed")) {
            return getString(R.string.history_completed);
        }
        if (result.equals("Zru\u0161eno") || result.equals("Cancelled")) {
            return getString(R.string.download_cancelled);
        }
        if (result.startsWith("Ne\u00fasp\u011b\u0161n\u00e9") || result.startsWith("Failed")) {
            int separator = result.indexOf('\u2014');
            if (separator < 0) separator = result.indexOf('-');
            String detail = separator < 0 ? result : result.substring(separator + 1).trim();
            return getString(R.string.history_failed, detail);
        }
        return result;
    }

    private void label(LinearLayout parent, String value) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(14);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setTextColor(Color.rgb(35, 44, 38));
        LinearLayout.LayoutParams p = params(-1, -2);
        p.topMargin = dp(8);
        parent.addView(label, p);
    }

    private Button button(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary ? BRAND_RED : BRAND_RED_TINT));
        button.setTextColor(primary ? Color.WHITE : BRAND_RED_DARK);
        return button;
    }

    private LinearLayout.LayoutParams params(int width, int height) { return new LinearLayout.LayoutParams(width, height); }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private android.content.SharedPreferences getPrefs() { return getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    private static class BrandLogoView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[][] letters = {
                {"10001", "01010", "00100", "00100", "00100", "00100", "00100"},
                {"11111", "00100", "00100", "00100", "00100", "00100", "00100"},
                {"11110", "10001", "10001", "10001", "10001", "10001", "11110"},
                {"00000", "01110", "10001", "10001", "10001", "10001", "01110"},
                {"00000", "10001", "10001", "10001", "10101", "10101", "01010"},
                {"00000", "11000", "10100", "10010", "10001", "10001", "10001"}
        };
        private final String[] arrow = {"00100", "00100", "00100", "11111", "01110"};

        BrandLogoView(Context context) {
            super(context);
            paint.setStyle(Paint.Style.FILL);
            paint.setFilterBitmap(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = getResources().getDisplayMetrics().density;
            float tile = 3.2f * d;
            float bevel = 0.62f * d;
            float gap = 0.62f * d;
            float pitch = tile + bevel + gap;
            float letterWidth = 5f * pitch - gap;
            float letterGap = 3.4f * d;
            float arrowTile = 3.7f * d;
            float arrowBevel = 0.68f * d;
            float arrowGap = 0.55f * d;
            float arrowPitch = arrowTile + arrowBevel + arrowGap;
            float arrowWidth = 5f * arrowPitch - arrowGap;
            float textWidth = letters.length * letterWidth + (letters.length - 1) * letterGap;
            float totalWidth = textWidth + 4f * d + arrowWidth;
            float left = Math.max(0f, (getWidth() - totalWidth) / 2f);
            float top = (getHeight() - (7f * pitch - gap)) / 2f + bevel;
            int front = Color.rgb(163, 25, 49);
            int topFace = Color.rgb(220, 73, 91);
            int sideFace = Color.rgb(105, 13, 31);
            int greenFront = Color.rgb(117, 184, 61);
            int greenTop = Color.rgb(165, 218, 105);
            int greenSide = Color.rgb(65, 112, 35);

            for (int letter = 0; letter < letters.length; letter++) {
                float letterX = left + letter * (letterWidth + letterGap);
                for (int row = 0; row < letters[letter].length; row++) {
                    for (int column = 0; column < letters[letter][row].length(); column++) {
                        if (letters[letter][row].charAt(column) == '1') {
                            drawCube(canvas, letterX + column * pitch, top + row * pitch,
                                    tile, bevel, front, topFace, sideFace);
                        }
                    }
                }
            }

            float arrowX = left + textWidth + 4f * d;
            float arrowY = top + 3f * pitch;
            for (int row = 0; row < arrow.length; row++) {
                for (int column = 0; column < arrow[row].length(); column++) {
                    if (arrow[row].charAt(column) == '1') {
                        drawCube(canvas, arrowX + column * arrowPitch, arrowY + row * arrowPitch,
                                arrowTile, arrowBevel, greenFront, greenTop, greenSide);
                    }
                }
            }
        }

        private void drawCube(Canvas canvas, float x, float y, float size, float depth,
                              int front, int top, int side) {
            Path face = new Path();
            paint.setColor(side);
            face.moveTo(x + size, y);
            face.lineTo(x + size + depth, y - depth);
            face.lineTo(x + size + depth, y + size - depth);
            face.lineTo(x + size, y + size);
            face.close();
            canvas.drawPath(face, paint);

            face.reset();
            paint.setColor(top);
            face.moveTo(x, y);
            face.lineTo(x + depth, y - depth);
            face.lineTo(x + size + depth, y - depth);
            face.lineTo(x + size, y);
            face.close();
            canvas.drawPath(face, paint);

            paint.setColor(front);
            canvas.drawRect(x, y, x + size, y + size, paint);
        }
    }

    private static class GridBackgroundView extends View {
        private final Paint paint = new Paint();
        GridBackgroundView(Context context) { super(context); }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(Color.rgb(235, 236, 239));
            float density = getResources().getDisplayMetrics().density;
            float step = 22f * density;
            paint.setColor(Color.argb(150, 255, 255, 255));
            paint.setStrokeWidth(Math.max(1f, density * 0.6f));
            for (float x = step; x < getWidth(); x += step) canvas.drawLine(x, 0, x, getHeight(), paint);
            for (float y = step; y < getHeight(); y += step) canvas.drawLine(0, y, getWidth(), y, paint);
        }
    }

    private class SwipePageHost extends FrameLayout {
        private final int touchSlop;
        private float downX;
        private float downY;

        SwipePageHost(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                return false;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                return Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy);
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    return true;
                case MotionEvent.ACTION_UP:
                    float dx = event.getX() - downX;
                    float dy = event.getY() - downY;
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        if (dx < 0 && currentPage < PAGE_HISTORY) showPage(currentPage + 1);
                        else if (dx > 0 && currentPage > PAGE_SETTINGS) showPage(currentPage - 1);
                    }
                    performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    private class PixelIconView extends View {
        static final int SETTINGS = 0;
        static final int DOWNLOAD = 1;
        static final int HISTORY = 2;
        private final Paint paint = new Paint();
        private final int type;
        private int iconColor = BRAND_RED;
        private final String[][] patterns = {
                {"00100", "01110", "11111", "10101", "11111", "01110", "00100"},
                {"00100", "00100", "00100", "00100", "10101", "01110", "00100"},
                {"01110", "10001", "10101", "10111", "10001", "01110", "00000"}
        };

        PixelIconView(Context context, int type) {
            super(context);
            this.type = type;
            paint.setStyle(Paint.Style.FILL);
            paint.setAntiAlias(false);
        }

        void setIconColor(int color) {
            iconColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            String[] rows = patterns[type];
            float density = getResources().getDisplayMetrics().density;
            float tile = 2.8f * density;
            float side = 0.65f * density;
            float gap = 1.0f * density;
            float pitch = tile + side + gap;
            float gridWidth = 5 * pitch - gap;
            float gridHeight = rows.length * pitch - gap;
            float left = (getWidth() - gridWidth) / 2f;
            float top = (getHeight() - gridHeight) / 2f;
            int shade = darken(iconColor, 0.55f);
            int highlight = lighten(iconColor, 0.30f);
            for (int row = 0; row < rows.length; row++) {
                for (int column = 0; column < rows[row].length(); column++) {
                    if (rows[row].charAt(column) != '1') continue;
                    float x = left + column * pitch;
                    float y = top + row * pitch;
                    paint.setColor(shade);
                    canvas.drawRect(x + side, y + side, x + tile + side, y + tile + side, paint);
                    paint.setColor(iconColor);
                    canvas.drawRect(x, y, x + tile, y + tile, paint);
                    paint.setColor(highlight);
                    canvas.drawRect(x, y, x + tile, y + Math.max(1f, side * 0.6f), paint);
                }
            }
        }

        private int darken(int color, float factor) {
            return Color.rgb((int) (Color.red(color) * factor), (int) (Color.green(color) * factor), (int) (Color.blue(color) * factor));
        }

        private int lighten(int color, float amount) {
            return Color.rgb(
                    Math.min(255, (int) (Color.red(color) + (255 - Color.red(color)) * amount)),
                    Math.min(255, (int) (Color.green(color) + (255 - Color.green(color)) * amount)),
                    Math.min(255, (int) (Color.blue(color) + (255 - Color.blue(color)) * amount)));
        }
    }

    private void hideKeyboard() {
        try { ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlInput.getWindowToken(), 0); }
        catch (Exception ignored) { }
    }

    private String safe(String value) { return value == null || value.trim().isEmpty() ? getString(R.string.unknown_error) : value; }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
