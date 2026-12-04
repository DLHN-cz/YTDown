package cz.middle.ytdown;

import android.app.Application;
import android.content.SharedPreferences;
import android.util.Log;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class YTDownApplication extends Application {
    private static final String TAG = "YTDown";
    private static final String SETTINGS_PREFS = "ytdown_settings";
    private static final String TRACKED_YTDLP_VERSION = "tracked_ytdlp_version";
    private volatile boolean initialized;
    private volatile String initializationError;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            try {
                installBundledYtdlpIfNewer();
            } catch (IOException e) {
                Log.w(TAG, "Could not install bundled yt-dlp; keeping the existing binary", e);
            }
            YoutubeDL.getInstance().init(this);
            FFmpeg.getInstance().init(this);
            initialized = true;
        } catch (YoutubeDLException e) {
            initializationError = e.getMessage();
            Log.e(TAG, "Could not initialize yt-dlp", e);
        }
    }

    public boolean isInitialized() {
        return initialized;
    }

    public String getInitializationError() {
        return initializationError;
    }

    private void installBundledYtdlpIfNewer() throws IOException {
        SharedPreferences prefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE);
        String installed = YoutubeDL.getInstance().version(this);
        String tracked = prefs.getString(TRACKED_YTDLP_VERSION, null);
        if (tracked != null && !tracked.trim().isEmpty()
                && (installed == null || installed.trim().isEmpty() || isVersionNewer(tracked, installed))) {
            installed = tracked;
        }
        if (installed != null && !installed.trim().isEmpty()
                && !isVersionNewer(BuildConfig.YTDLP_BUNDLED_VERSION, installed)) {
            return;
        }

        File directory = new File(new File(getNoBackupFilesDir(), YoutubeDL.baseName), YoutubeDL.ytdlpDirName);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create yt-dlp data directory");
        }
        File target = new File(directory, YoutubeDL.ytdlpBin);
        File temporary = new File(directory, "yt-dlp-bundled.tmp");
        try (InputStream input = getResources().openRawResource(R.raw.ytdlp);
             FileOutputStream output = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        }
        if (target.exists() && !target.delete()) {
            temporary.delete();
            throw new IOException("Could not replace the previous yt-dlp binary");
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new IOException("Could not install the bundled yt-dlp binary");
        }
        prefs.edit().putString(TRACKED_YTDLP_VERSION, BuildConfig.YTDLP_BUNDLED_VERSION).apply();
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
}
