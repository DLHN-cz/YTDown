package cz.middle.ytdown;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
import android.view.View;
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
    private static final String[] QUALITIES = {"Nejvyšší dostupná", "1080p", "720p", "480p"};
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
        ImageView brand = new ImageView(this);
        brand.setVisibility(View.VISIBLE);
        brand.setImageDrawable(getDrawable(R.drawable.logo_ytdown));
        brand.setContentDescription("YTDown");
        brand.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brand.setAdjustViewBounds(false);
        brand.setMinimumWidth(dp(250));
        brand.setMinimumHeight(dp(60));
        header.addView(brand, params(dp(250), dp(60)));

        pageHost = new FrameLayout(this);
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
        addPageHeading(page, "Stahování", "Vlož odkaz, nebo sdílej video z YouTube do YTDown.");

        LinearLayout card = addCard(page);
        label(card, "Odkaz na YouTube video");
        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("https://www.youtube.com/watch?v=");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        urlInput.setBackground(rounded(Color.WHITE, 10, Color.rgb(214, 216, 220)));
        LinearLayout.LayoutParams inputParams = params(-1, -2);
        inputParams.topMargin = dp(8);
        card.addView(urlInput, inputParams);

        qualitySummary = new TextView(this);
        qualitySummary.setTextSize(14);
        qualitySummary.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams qualityParams = params(-1, -2);
        qualityParams.topMargin = dp(14);
        qualityParams.bottomMargin = dp(16);
        card.addView(qualitySummary, qualityParams);

        downloadButton = button("Stáhnout do galerie", true);
        card.addView(downloadButton, params(-1, dp(52)));
        downloadButton.setOnClickListener(v -> startDownload(urlInput.getText().toString().trim()));
        cancelButton = button("Zrušit stahování", false);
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
        status.setText("Připraveno");
        status.setTextSize(14);
        status.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(8);
        card.addView(status, statusParams);

        TextView note = new TextView(this);
        note.setText("Stahuj jen videa, která smíš uložit. Aplikace nepřekonává DRM ani přístupová omezení.");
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
        addPageHeading(page, "Nastavení", "Uprav výchozí kvalitu a správu komponent.");

        LinearLayout qualityCard = addCard(page);
        label(qualityCard, "Výchozí kvalita videa");
        RadioGroup qualityGroup = new RadioGroup(this);
        qualityGroup.setOrientation(RadioGroup.VERTICAL);
        int selected = Math.max(0, Math.min(QUALITIES.length - 1, getPrefs().getInt("quality_index", 0)));
        int[] ids = new int[QUALITIES.length];
        for (int i = 0; i < QUALITIES.length; i++) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            ids[i] = option.getId();
            option.setText(QUALITIES[i]);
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
        label(componentCard, "yt-dlp a FFmpeg");
        TextView componentNote = new TextView(this);
        componentNote.setText("yt-dlp lze aktualizovat přímo. FFmpeg je součástí knihovny YTDown, jeho aktualizace vyžaduje novou verzi aplikace.");
        componentNote.setTextSize(14);
        componentNote.setTextColor(Color.rgb(78, 82, 88));
        LinearLayout.LayoutParams componentNoteParams = params(-1, -2);
        componentNoteParams.topMargin = dp(8);
        componentCard.addView(componentNote, componentNoteParams);
        Button manageComponents = button("Zkontrolovat komponenty", false);
        LinearLayout.LayoutParams manageParams = params(-1, dp(48));
        manageParams.topMargin = dp(14);
        componentCard.addView(manageComponents, manageParams);
        manageComponents.setOnClickListener(v -> showComponentUpdates());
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
        title.setText("Historie");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(BRAND_RED_DARK);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button clearHistory = button("Vymazat", false);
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
        row.addView(createNavigationItem("Nastavení", PixelIconView.SETTINGS, PAGE_SETTINGS), new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(new FrameLayout(this), new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(createNavigationItem("Historie", PixelIconView.HISTORY, PAGE_HISTORY), new LinearLayout.LayoutParams(0, -1, 1));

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
        downloadLabel.setText("Stahování");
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

    private void buildScreenLegacy() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(28), dp(22), dp(28));
        page.setBackgroundColor(Color.rgb(246, 247, 242));
        scroll.addView(page);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header, params(-1, dp(52)));
        ImageView brand = new ImageView(this);
        brand.setImageResource(R.drawable.logo_ytdown);
        brand.setContentDescription("YTDown");
        brand.setScaleType(ImageView.ScaleType.CENTER_CROP);
        header.addView(brand, new LinearLayout.LayoutParams(0, -1, 1));
        Button settings = button("Nastavení", false);
        header.addView(settings, params(-2, dp(44)));
        settings.setOnClickListener(v -> showSettings());

        TextView subtitle = new TextView(this);
        subtitle.setText("Vlož odkaz, nebo sdílej video z YouTube do YTDown.");
        subtitle.setTextSize(15);
        subtitle.setTextColor(Color.rgb(78, 88, 82));
        LinearLayout.LayoutParams subtitleParams = params(-1, -2);
        subtitleParams.topMargin = dp(4);
        subtitleParams.bottomMargin = dp(22);
        page.addView(subtitle, subtitleParams);

        label(page, "Odkaz na YouTube video");
        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("https://www.youtube.com/watch?v=…");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        urlInput.setBackgroundColor(Color.WHITE);
        LinearLayout.LayoutParams inputParams = params(-1, -2);
        inputParams.topMargin = dp(8);
        page.addView(urlInput, inputParams);

        qualitySummary = new TextView(this);
        qualitySummary.setTextSize(14);
        qualitySummary.setTextColor(Color.rgb(78, 88, 82));
        LinearLayout.LayoutParams qualityParams = params(-1, -2);
        qualityParams.topMargin = dp(12);
        qualityParams.bottomMargin = dp(16);
        page.addView(qualitySummary, qualityParams);

        downloadButton = button("Stáhnout do galerie", true);
        page.addView(downloadButton, params(-1, dp(52)));
        downloadButton.setOnClickListener(v -> startDownload(urlInput.getText().toString().trim()));

        cancelButton = button("Zrušit stahování", false);
        LinearLayout.LayoutParams cancelParams = params(-1, dp(46));
        cancelParams.topMargin = dp(8);
        page.addView(cancelButton, cancelParams);
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(v -> cancelDownload());

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        LinearLayout.LayoutParams progressParams = params(-1, dp(8));
        progressParams.topMargin = dp(20);
        page.addView(progressBar, progressParams);

        status = new TextView(this);
        status.setText("Připraveno");
        status.setTextSize(14);
        status.setTextColor(Color.rgb(78, 88, 82));
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(8);
        statusParams.bottomMargin = dp(26);
        page.addView(status, statusParams);

        LinearLayout historyHeader = new LinearLayout(this);
        historyHeader.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(historyHeader, params(-1, dp(42)));
        TextView historyTitle = new TextView(this);
        historyTitle.setText("Historie stahování");
        historyTitle.setTextSize(19);
        historyTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        historyTitle.setTextColor(Color.rgb(35, 44, 38));
        historyHeader.addView(historyTitle, new LinearLayout.LayoutParams(0, -2, 1));
        Button clearHistory = button("Vymazat", false);
        historyHeader.addView(clearHistory, params(-2, dp(40)));
        clearHistory.setOnClickListener(v -> confirmClearHistory());

        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = params(-1, -2);
        listParams.topMargin = dp(8);
        page.addView(historyList, listParams);

        TextView note = new TextView(this);
        note.setText("Stahuj jen videa, která smíš uložit. Aplikace nepřekonává DRM ani přístupová omezení.");
        note.setTextSize(12);
        note.setTextColor(Color.rgb(112, 115, 108));
        LinearLayout.LayoutParams noteParams = params(-1, -2);
        noteParams.topMargin = dp(24);
        page.addView(note, noteParams);
        setContentView(scroll);
    }

    private void showSettings() {
        showPage(PAGE_SETTINGS);
    }

    private void showComponentUpdates() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView versions = new TextView(this);
        versions.setText("Zjišťuji verzi yt-dlp…\nFFmpeg je součástí knihovny YTDown " + BuildConfig.YTDLP_ANDROID_VERSION + ".");
        versions.setTextSize(14);
        versions.setTextColor(Color.rgb(53, 65, 57));
        content.addView(versions, params(-1, -2));

        Button check = button("Zkontrolovat vydání knihovny", false);
        LinearLayout.LayoutParams checkParams = params(-1, dp(46));
        checkParams.topMargin = dp(12);
        content.addView(check, checkParams);

        Button updateYtdlp = button("Aktualizovat yt-dlp nyní", true);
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
                .setTitle("Aktualizace yt-dlp a FFmpeg")
                .setView(content)
                .setNegativeButton("Hotovo", null)
                .create();
        dialog.show();

        executor.execute(() -> {
            try {
                String version = YoutubeDL.getInstance().versionName(getApplication());
                main.post(() -> versions.setText("yt-dlp: " + version + "\nFFmpeg balíček: YTDown " + BuildConfig.YTDLP_ANDROID_VERSION + "."));
            } catch (Exception e) {
                main.post(() -> versions.setText("yt-dlp: verzi se nepodařilo zjistit.\nFFmpeg balíček: YTDown " + BuildConfig.YTDLP_ANDROID_VERSION + "."));
            }
        });

        check.setOnClickListener(v -> {
            check.setEnabled(false);
            result.setText("Kontroluji nejnovější stabilní vydání…");
            executor.execute(() -> {
                try {
                    HttpURLConnection connection = (HttpURLConnection) new URL("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest").openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("Accept", "application/vnd.github+json");
                    connection.setRequestProperty("User-Agent", "YTDown-Android");
                    int responseCode = connection.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300) throw new IllegalStateException("GitHub odpověděl HTTP " + responseCode);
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
                        result.setText(newer
                                ? "Nová verze knihovny " + latest + " je dostupná. Aktualizuje také balíček FFmpeg, ale vyžaduje nové sestavení a instalaci YTDown."
                                : "Knihovna YTDown " + BuildConfig.YTDLP_ANDROID_VERSION + " je aktuální (nejnovější vydání: " + latest + ").");
                        result.setText(newer
                                ? "Je dostupne yt-dlp " + latest + (detectedVersion == null || detectedVersion.trim().isEmpty() ? " (verze zatim neoverena)." : "; nainstalovano: " + detectedVersion + ".")
                                : "yt-dlp " + detectedVersion + " je aktualni (nejnovejsi vydani: " + latest + ").");
                        if (newer) {
                            result.setOnClickListener(view -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl))));
                        }
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        check.setEnabled(true);
                        result.setText("Kontrola vydání se nezdařila: " + safe(e.getMessage()));
                    });
                }
            });
        });

        updateYtdlp.setOnClickListener(v -> {
            if (downloading) {
                result.setText("Nejdřív dokonči nebo zruš probíhající stahování.");
                return;
            }
            updateYtdlp.setEnabled(false);
            result.setText("Aktualizuji stabilní yt-dlp…");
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
                        result.setText("yt-dlp " + version + " · " + updateStatus + ".");
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        updateYtdlp.setEnabled(true);
                        result.setText("Aktualizace yt-dlp selhala: " + safe(e.getMessage()));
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
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage("Existuje nová verze komponent (" + latestVersion + "). Aktualizace FFmpeg vyžaduje novou verzi YTDown.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton("Aktualizovat", (d, which) -> {
                    updateYtdlpFromStartup(latestVersion);
                })
                .create();
        dialog.setTitle("Aktualizace komponent");
        dialog.setMessage("Existuje nova verze komponent (yt-dlp " + latestVersion + ")." +
                (currentVersion == null || currentVersion.trim().isEmpty() ? "" : "\nAktualni verze: " + currentVersion + "."));
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.rgb(118, 121, 127));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(BRAND_RED);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        });
        dialog.show();
    }

    private void updateYtdlpFromStartup(String latestVersion) {
        if (downloading) {
            Toast.makeText(this, "Nejdřív dokonči nebo zruš probíhající stahování.", Toast.LENGTH_LONG).show();
            return;
        }
        ProgressBar progress = new ProgressBar(this);
        LinearLayout body = new LinearLayout(this);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(dp(24), dp(8), dp(24), dp(8));
        body.addView(progress, params(dp(32), dp(32)));
        TextView message = new TextView(this);
        message.setText("Stahuji yt-dlp " + latestVersion + "...");
        message.setTextSize(15);
        message.setTextColor(Color.rgb(55, 58, 64));
        LinearLayout.LayoutParams messageParams = params(-2, -2);
        messageParams.leftMargin = dp(16);
        body.addView(message, messageParams);
        AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle("Aktualizuji komponentu")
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
                    Toast.makeText(this, "yt-dlp " + installed + " - " + updateStatus, Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                main.post(() -> {
                    progressDialog.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle("Aktualizace se nezdařila")
                            .setMessage(safe(e.getMessage()))
                            .setPositiveButton("Zavřít", null)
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
        int quality = Math.max(0, Math.min(QUALITIES.length - 1, getPrefs().getInt("quality_index", 0)));
        qualitySummary.setText("Výchozí kvalita: " + QUALITIES[quality]);
    }

    private void startDownload(String url) {
        if (downloading) {
            Toast.makeText(this, "Jedno stahování už probíhá.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isYoutubeUrl(url)) {
            urlInput.setError("Zadej platný odkaz YouTube");
            return;
        }
        YTDownApplication app = (YTDownApplication) getApplication();
        if (!app.isInitialized()) {
            showStatus("yt-dlp se nepodařilo spustit: " + safe(app.getInitializationError()), false);
            return;
        }
        hideKeyboard();
        downloading = true;
        processId = UUID.randomUUID().toString();
        activeRecordId = processId;
        addHistory(activeRecordId, url, url, "Stahování…", null);
        setBusy(true);
        progressBar.setProgress(0);
        showStatus("Načítám informace o videu…", true);
        final String currentProcessId = processId;
        final int quality = Math.max(0, Math.min(QUALITIES.length - 1, getPrefs().getInt("quality_index", 0)));

        executor.execute(() -> {
            try {
                VideoInfo info = YoutubeDL.getInstance().getInfo(url);
                String title = info.getTitle() == null || info.getTitle().trim().isEmpty() ? url : info.getTitle();
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    updateHistory(currentProcessId, title, "Stahování…", null);
                    showStatus("Stahuji: " + title, true);
                });

                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "YTDown");
                if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Nelze vytvořit dočasnou složku");
                long startedAt = System.currentTimeMillis();
                YoutubeDLRequest request = new YoutubeDLRequest(url);
                request.addOption("--no-playlist");
                request.addOption("--newline");
                request.addOption("-o", new File(dir, "%(title).180B [%(id)s].%(ext)s").getAbsolutePath());
                String height = quality == 1 ? "1080" : quality == 2 ? "720" : quality == 3 ? "480" : null;
                if (height == null) {
                    request.addOption("-f", "bv*+ba/b");
                } else {
                    request.addOption("-f", "bv*[height<=" + height + "]+ba/b[height<=" + height + "]");
                }
                request.addOption("--merge-output-format", "mp4");

                Function3<Float, Long, String, Unit> callback = (progress, eta, line) -> {
                    main.post(() -> {
                        if (!isCurrent(currentProcessId)) return;
                        int value = Math.max(0, Math.min(100, progress.intValue()));
                        progressBar.setProgress(value);
                        status.setText(line == null || line.isEmpty()
                                ? String.format(Locale.getDefault(), "Stahuji… %d %%", value)
                                : line);
                    });
                    return Unit.INSTANCE;
                };
                YoutubeDLResponse response = YoutubeDL.getInstance().execute(request, currentProcessId, callback);
                File result = findNewestFile(dir, startedAt);
                if (result == null || !result.isFile()) throw new IllegalStateException("yt-dlp nedokončil výstupní soubor");
                Uri galleryUri = copyToGallery(result, title);
                result.delete();
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    downloading = false;
                    updateHistory(currentProcessId, title, "Dokončeno · otevřít video", galleryUri.toString());
                    setBusy(false);
                    progressBar.setProgress(100);
                    showStatus("Video je uložené v galerii.", false);
                    Toast.makeText(this, "Video staženo do galerie", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (!isCurrent(currentProcessId)) return;
                    downloading = false;
                    String error = "Neúspěšné · " + safe(e.getMessage());
                    updateHistory(currentProcessId, url, error, null);
                    setBusy(false);
                    showStatus("Stahování selhalo: " + safe(e.getMessage()), false);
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
        if (target == null) throw new IllegalStateException("Android nevytvořil soubor v galerii");
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = getContentResolver().openOutputStream(target)) {
                if (output == null) throw new IllegalStateException("Nelze otevřít soubor v galerii");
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
            showStatus("Ve sdíleném obsahu nebyl nalezen odkaz YouTube.", false);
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
        updateHistory(id, "", "Zrušeno", null);
        setBusy(false);
        showStatus("Stahování zrušeno", false);
    }

    private void openGalleryVideo(String uriString) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(Uri.parse(uriString), "video/*");
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        } catch (Exception e) {
            Toast.makeText(this, "Video už v galerii není nebo není dostupná aplikace pro přehrávání.", Toast.LENGTH_LONG).show();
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
            empty.setText("Zatím tu nejsou žádná stahování.");
            empty.setTextSize(14);
            empty.setTextColor(Color.rgb(94, 103, 97));
            historyList.addView(empty, params(-1, dp(48)));
            return;
        }
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) continue;
            String title = item.optString("title", item.optString("url", "Video"));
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
            resultView.setText(result);
            resultView.setTextSize(13);
            resultView.setTextColor(uri.isEmpty() ? Color.rgb(94, 103, 97) : BRAND_RED);
            LinearLayout.LayoutParams resultParams = params(-1, -2);
            resultParams.topMargin = dp(4);
            row.addView(resultView, resultParams);
            String url = item.optString("url", "");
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
                .setTitle("Vymazat historii?")
                .setMessage("Soubory v galerii zůstanou zachovány.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton("Vymazat", (dialog, which) -> {
                    getPrefs().edit().remove(HISTORY_KEY).apply();
                    renderHistory();
                }).show();
    }

    private boolean isCurrent(String id) { return id != null && id.equals(processId); }

    private void setBusy(boolean busy) {
        downloadButton.setEnabled(!busy);
        downloadButton.setText(busy ? "Stahuji…" : "Stáhnout do galerie");
        urlInput.setEnabled(!busy);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        cancelButton.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void showStatus(String text, boolean active) {
        status.setText(text);
        status.setTextColor(active ? BRAND_RED : Color.rgb(78, 88, 82));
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

    private String safe(String value) { return value == null || value.trim().isEmpty() ? "neznámá chyba" : value; }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
