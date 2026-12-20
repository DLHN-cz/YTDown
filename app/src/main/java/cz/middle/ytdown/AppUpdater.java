package cz.middle.ytdown;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** GitHub release updates. Android always asks the user to confirm installation. */
final class AppUpdater {
    private static final String REPO = "https://github.com/DLHN-cz/YTDown/releases/download/";
    private static final long MAX_APK = 200L * 1024 * 1024;
    private final Activity activity;
    private final BooleanSupplier videoBusy;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy;
    private boolean destroyed;
    private AlertDialog progress;

    AppUpdater(Activity activity, BooleanSupplier videoBusy) {
        this.activity = activity;
        this.videoBusy = videoBusy;
    }

    private boolean alive() { return !destroyed && !activity.isFinishing() && !activity.isDestroyed(); }
    private void post(Runnable action) { activity.runOnUiThread(() -> { if (alive()) action.run(); }); }
    private String text(int id, Object... args) { return activity.getString(id, args); }
    private android.content.SharedPreferences prefs() { return activity.getSharedPreferences("app_updates", 0); }
    private File apkFile() { return new File(activity.getFilesDir(), "updates/ytdown.apk"); }

    void check(boolean manual, Runnable next) {
        if (busy) return;
        busy = true;
        if (manual) Toast.makeText(activity, R.string.app_update_checking, Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            try {
                JSONObject release = readJson("https://api.github.com/repos/DLHN-cz/YTDown/releases/latest");
                if (release.optBoolean("draft") || release.optBoolean("prerelease")) throw new IllegalStateException("No stable release");
                JSONArray assets = release.getJSONArray("assets");
                String manifestUrl = assetUrl(assets, "ytdown-update.json");
                if (manifestUrl == null) {
                    post(() -> finishCheck(manual, next));
                    return;
                }
                JSONObject manifest = readJson(manifestUrl);
                long code = manifest.getLong("versionCode");
                if (!activity.getPackageName().equals(manifest.getString("applicationId"))) throw new IllegalStateException("Invalid application ID");
                if (code <= BuildConfig.VERSION_CODE) {
                    post(() -> finishCheck(manual, next));
                    return;
                }
                String url = assetUrl(assets, manifest.getString("apkName"));
                String digest = manifest.getString("sha256");
                long size = manifest.getLong("size");
                if (url == null || !digest.matches("[0-9a-fA-F]{64}") || size <= 0 || size > MAX_APK) throw new IllegalStateException("Invalid update metadata");
                String version = manifest.getString("versionName");
                post(() -> {
                    busy = false;
                    if (!manual && videoBusy.getAsBoolean()) { if (next != null) next.run(); return; }
                    AlertDialog dialog = new AlertDialog.Builder(activity)
                            .setTitle(R.string.app_update_title)
                            .setMessage(text(R.string.app_update_available, version, BuildConfig.VERSION_NAME))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.app_update_download, (d, which) -> download(url, digest, size, code))
                            .create();
                    // Do not stack a component-update prompt over the app-update prompt.
                    dialog.show();
                });
            } catch (Exception e) {
                post(() -> {
                    busy = false;
                    if (manual) error(e);
                    if (next != null) next.run();
                });
            }
        });
    }

    private void finishCheck(boolean manual, Runnable next) {
        busy = false;
        if (manual) Toast.makeText(activity, R.string.app_update_current, Toast.LENGTH_LONG).show();
        if (next != null) next.run();
    }

    private void download(String url, String expectedHash, long expectedSize, long expectedCode) {
        if (busy) return;
        if (videoBusy.getAsBoolean()) {
            Toast.makeText(activity, R.string.ytdlp_update_blocked, Toast.LENGTH_LONG).show();
            return;
        }
        busy = true;
        progress = new AlertDialog.Builder(activity).setTitle(R.string.app_update_title)
                .setMessage(text(R.string.app_update_downloading)).setCancelable(false).create();
        progress.show();
        worker.execute(() -> {
            File target = apkFile();
            File part = null;
            try {
                if (!target.getParentFile().isDirectory() && !target.getParentFile().mkdirs()) throw new IllegalStateException("Cannot create update directory");
                part = File.createTempFile("ytdown-", ".apk.part", target.getParentFile());
                if (target.exists() && !target.delete()) throw new IllegalStateException("Cannot remove old update");
                prefs().edit().remove("resume_install").apply();
                HttpURLConnection connection = connect(url);
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(part)) {
                    byte[] buffer = new byte[65536];
                    long received = 0;
                    int count;
                    int lastPercent = -1;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        received += count;
                        if (received > expectedSize || received > MAX_APK) throw new IllegalStateException("APK exceeds expected size");
                        output.write(buffer, 0, count);
                        sha.update(buffer, 0, count);
                        int percent = (int) (received * 100 / expectedSize);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            post(() -> { if (progress != null) progress.setMessage(text(R.string.app_update_progress, percent)); });
                        }
                    }
                    if (received != expectedSize) throw new IllegalStateException("Incomplete APK download");
                    output.getFD().sync();
                } finally { connection.disconnect(); }
                if (!hex(sha.digest()).equalsIgnoreCase(expectedHash)) throw new IllegalStateException(text(R.string.app_update_hash_error));
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                validateApk(part, expectedCode);
                if (!part.renameTo(target)) throw new IllegalStateException("Cannot save update");
                post(() -> { finishDownload(); install(); });
            } catch (Exception e) {
                if (part != null) part.delete();
                post(() -> { finishDownload(); error(e); });
            }
        });
    }

    private void finishDownload() {
        busy = false;
        if (progress != null) { progress.dismiss(); progress = null; }
    }

    private void validateApk(File file, long expectedCode) throws Exception {
        PackageManager pm = activity.getPackageManager();
        PackageInfo candidate = pm.getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo current = pm.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (candidate == null || !activity.getPackageName().equals(candidate.packageName)
                || candidate.getLongVersionCode() != expectedCode || candidate.getLongVersionCode() <= current.getLongVersionCode()) {
            throw new IllegalStateException(text(R.string.app_update_apk_error));
        }
        if (candidate.signingInfo == null || current.signingInfo == null
                || !signatures(candidate.signingInfo.getApkContentsSigners()).equals(signatures(current.signingInfo.getApkContentsSigners()))) {
            throw new IllegalStateException(text(R.string.app_update_signature_error));
        }
    }

    private Set<String> signatures(Signature[] signatures) {
        Set<String> result = new HashSet<>();
        for (Signature signature : signatures) result.add(signature.toCharsString());
        return result;
    }

    private void install() {
        try {
            File file = apkFile();
            PackageInfo info = activity.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), 0);
            if (info == null) throw new IllegalStateException(text(R.string.app_update_apk_error));
            validateApk(file, info.getLongVersionCode());
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                new AlertDialog.Builder(activity).setTitle(R.string.app_update_title)
                        .setMessage(R.string.app_update_permission)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.app_update_allow, (d, which) -> {
                            try {
                                prefs().edit().putBoolean("resume_install", true).apply();
                                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + activity.getPackageName())));
                            } catch (Exception e) { prefs().edit().remove("resume_install").apply(); error(e); }
                        }).show();
                return;
            }
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", file);
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("YTDown update", uri));
            activity.startActivity(intent);
        } catch (Exception e) { error(e); }
    }

    void resumeInstall() {
        if (prefs().getBoolean("resume_install", false)) {
            prefs().edit().remove("resume_install").apply();
            if (activity.getPackageManager().canRequestPackageInstalls()) install();
            else Toast.makeText(activity, R.string.app_update_permission_denied, Toast.LENGTH_LONG).show();
        }
    }

    private static String assetUrl(JSONArray assets, String name) throws Exception {
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (name.equals(asset.optString("name"))) {
                String url = asset.getString("browser_download_url");
                if (!url.startsWith(REPO)) throw new IllegalStateException("Invalid release URL");
                return url;
            }
        }
        return null;
    }

    private static HttpURLConnection connect(String address) throws Exception {
        URL url = new URL(address);
        for (int redirects = 0; redirects < 6; redirects++) {
            if (!"https".equals(url.getProtocol()) || !Arrays.asList("api.github.com", "github.com", "release-assets.githubusercontent.com",
                    "objects.githubusercontent.com", "github-releases.githubusercontent.com").contains(url.getHost())) throw new IllegalStateException("Untrusted download URL");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("User-Agent", "YTDown-Android");
            int code = connection.getResponseCode();
            if (code == 200) return connection;
            String location = connection.getHeaderField("Location");
            connection.disconnect();
            if (code < 300 || code >= 400 || location == null) throw new IllegalStateException("GitHub HTTP " + code);
            url = new URL(url, location);
        }
        throw new IllegalStateException("Too many redirects");
    }

    private static JSONObject readJson(String url) throws Exception {
        HttpURLConnection connection = connect(url);
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > 1024 * 1024) throw new IllegalStateException("Release metadata too large");
                bytes.write(buffer, 0, count);
            }
            return new JSONObject(bytes.toString("UTF-8"));
        } finally { connection.disconnect(); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte b : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    private void error(Exception e) {
        new AlertDialog.Builder(activity).setTitle(R.string.app_update_title)
                .setMessage(text(R.string.app_update_failed, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()))
                .setPositiveButton(R.string.close, null).show();
    }

    void destroy() {
        destroyed = true;
        worker.shutdownNow();
        if (progress != null) { progress.dismiss(); progress = null; }
    }
}
