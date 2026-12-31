package org.alireza.updates;

import static org.alireza.tools.Texts.pick;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Updates the app from the encrypted file that the build workflow publishes. The key is in the app itself, so only
 * someone who already has the app can read an update; no GitHub token is involved. Main thread only.
 */
public final class AppUpdater {

    /** Every start of the app checks; returning to it checks again only after this long. */
    private static final long CHECK_INTERVAL = 15 * 60 * 1000L;
    private static final String KEY_LAST_CHECK = "lastCheck";
    /** The newest build seen, and its version; the sign in the app stays until that build is installed. */
    private static final String KEY_FOUND_BUILD = "foundBuild";
    private static final String KEY_FOUND_VERSION = "foundVersion";
    /** The last build whose dialog was shown without asking, so that each one interrupts only once. */
    private static final String KEY_OFFERED_BUILD = "offeredBuild";
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String KEY_SAVED_COPY = "savedCopy";

    private static final class Update {
        int build;
        int revision;
        String version;
        String url;
        String iv;
        String sha256;
        long size;
    }

    private static boolean busy;
    private static boolean checkedSinceStart;

    private AppUpdater() {}

    /** False in builds made without the workflow, which have no update address. */
    public static boolean isEnabled() {
        return BuildConfig.UPDATE_URL.length() > 0 && BuildConfig.UPDATE_KEY.length() == 64;
    }

    public static CharSequence settingsTitle() {
        return pick("Check for updates", "بررسی آپدیت");
    }

    public static CharSequence settingsInfo() {
        return hasUpdate()
            ? pick("New version ", "نسخهٔ جدید ") + prefs().getString(KEY_FOUND_VERSION, "")
            : pick("Version ", "نسخهٔ ") + installedVersion();
    }

    /** Also for the version text at the end of the settings. */
    public static String installedVersion() {
        return isEnabled() ? version(BuildConfig.BUILD_VERSION_STRING, BuildConfig.REVISION) : BuildConfig.BUILD_VERSION_STRING;
    }

    /** The sign at the end of the settings row. */
    public static CharSequence settingsValue() {
        return hasUpdate() ? pick("New", "جدید") : null;
    }

    public static boolean hasUpdate() {
        return isEnabled() && prefs().getInt(KEY_FOUND_BUILD, 0) > BuildConfig.BUILD_NUMBER;
    }

    /** Telegram's version and our build number after it, such as 13.5.0.9. */
    private static String version(String telegramVersion, int revision) {
        return telegramVersion + "." + revision;
    }

    /** For Telegram's own "update the app" buttons. False when the caller should open the web page instead. */
    public static boolean checkNow() {
        final LaunchActivity activity = LaunchActivity.instance;
        if (!isEnabled() || activity == null) {
            return false;
        }
        check(activity, true, null);
        return true;
    }

    /**
     * Looks for a newer build and marks it in the app. With force, answers in a dialog in any case; without it, the
     * dialog comes only once for each new build.
     */
    public static void check(Activity activity, boolean force, Browser.Progress progress) {
        final long now = System.currentTimeMillis();
        if (busy || !force && checkedSinceStart && Math.abs(now - prefs().getLong(KEY_LAST_CHECK, 0)) < CHECK_INTERVAL) {
            if (progress != null) {
                progress.end();
            }
            return;
        }
        busy = true;
        checkedSinceStart = true;
        // The buttons that have no progress of their own.
        final AlertDialog loading = force && progress == null ? new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER) : null;
        if (loading != null) {
            loading.setCanCancel(false);
            loading.showDelayed(300);
        }
        Utilities.globalQueue.postRunnable(() -> {
            Update update = null;
            boolean failed = false;
            try {
                update = load();
            } catch (Exception e) {
                failed = true;
                FileLog.e(e);
            }
            final Update found = update;
            final boolean error = failed;
            AndroidUtilities.runOnUIThread(() -> {
                busy = false;
                if (progress != null) {
                    progress.end();
                }
                if (loading != null) {
                    loading.dismiss();
                }
                final boolean newer = found != null && found.build > BuildConfig.BUILD_NUMBER;
                final boolean offered = newer && prefs().getInt(KEY_OFFERED_BUILD, 0) == found.build;
                if (found != null) {
                    prefs().edit()
                        .putLong(KEY_LAST_CHECK, now)
                        .putInt(KEY_FOUND_BUILD, found.build)
                        .putString(KEY_FOUND_VERSION, version(found.version, found.revision))
                        .putInt(KEY_OFFERED_BUILD, newer && !activity.isFinishing() ? found.build : prefs().getInt(KEY_OFFERED_BUILD, 0))
                        .apply();
                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
                }
                if (activity.isFinishing()) {
                    return;
                }
                if (newer) {
                    if (force || !offered) {
                        offer(activity, found);
                    }
                } else {
                    if (!error) {
                        file().delete();
                    }
                    if (force) {
                        message(activity, error
                            ? pick("Could not check for updates. Try again later.", "بررسی آپدیت ممکن نشد. بعداً دوباره امتحان کن.")
                            : pick("You have the latest version.", "آخرین نسخه را داری."));
                    }
                }
            });
        });
    }

    private static Update load() throws Exception {
        final HttpURLConnection connection = open(BuildConfig.UPDATE_URL);
        try (InputStream in = connection.getInputStream()) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            final JSONObject json = new JSONObject(out.toString("UTF-8"));
            final Update update = new Update();
            update.build = json.getInt("build");
            update.revision = json.getInt("revision");
            update.version = json.getString("version");
            update.url = new URL(new URL(BuildConfig.UPDATE_URL), json.getString("file")).toString();
            update.iv = json.getString("iv");
            update.sha256 = json.getString("sha256");
            update.size = json.getLong("size");
            return update;
        } finally {
            connection.disconnect();
        }
    }

    private static void offer(Activity activity, Update update) {
        new AlertDialog.Builder(activity)
            .setTitle(pick("New version", "نسخهٔ جدید"))
            .setMessage(version(update.version, update.revision) + "\n" + AndroidUtilities.formatFileSize(update.size))
            .setPositiveButton(pick("Update", "آپدیت"), (dialog, which) -> download(activity, update))
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .show();
    }

    private static void download(Activity activity, Update update) {
        if (busy) {
            return;
        }
        busy = true;
        final boolean[] cancelled = {false};
        final AlertDialog dialog = new AlertDialog(activity, AlertDialog.ALERT_TYPE_LOADING);
        dialog.setMessage(pick("Downloading update", "در حال دانلود آپدیت"));
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> {
            synchronized (cancelled) {
                cancelled[0] = true;
            }
        });
        dialog.show();
        new Thread(() -> {
            boolean ready = false;
            final boolean fresh = !isDownloaded(update, file());
            try {
                ready = fetch(update, percent -> {
                    AndroidUtilities.runOnUIThread(() -> dialog.setProgress(percent));
                    synchronized (cancelled) {
                        return !cancelled[0];
                    }
                });
            } catch (Exception e) {
                FileLog.e(e);
            }
            final boolean done = ready;
            AndroidUtilities.runOnUIThread(() -> {
                busy = false;
                final boolean stopped;
                synchronized (cancelled) {
                    stopped = cancelled[0];
                }
                if (activity.isFinishing() || stopped) {
                    return;
                }
                dialog.dismiss();
                if (done) {
                    // Asks for the "install unknown apps" permission first when it is missing.
                    AndroidUtilities.openForView(file(), "Telegram.apk", APK_MIME, activity, null, false);
                } else {
                    message(activity, pick("The download failed. Try again.", "دانلود ناموفق بود. دوباره امتحان کن."));
                }
            });
            if (done && fresh) {
                saveCopy(update);
            }
        }, "app-update").start();
    }

    /**
     * Leaves the update in the phone's Download/Telegram folder too, where the user can find it. Only the newest one
     * is kept there. The installer uses file(), so it does not wait for this copy, nor does it need it.
     */
    private static void saveCopy(Update update) {
        final String name = "Telegram-" + version(update.version, update.revision) + ".apk";
        final ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
        final String previous = prefs().getString(KEY_SAVED_COPY, null);
        try {
            final String saved;
            if (Build.VERSION.SDK_INT >= 29) {
                final ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Telegram/");
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, APK_MIME);
                final Uri uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
                if (uri == null) {
                    return;
                }
                saved = uri.toString();
                boolean copied = false;
                try (InputStream in = new FileInputStream(file()); OutputStream out = resolver.openOutputStream(uri)) {
                    copied = out != null && AndroidUtilities.copyFile(in, out);
                } finally {
                    if (!copied) {
                        resolver.delete(uri, null, null);
                    }
                }
                if (!copied) {
                    return;
                }
            } else {
                // Without the storage permission this fails, and the update still installs.
                final File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Telegram");
                folder.mkdirs();
                final File copy = new File(folder, name);
                if (!AndroidUtilities.copyFile(file(), copy)) {
                    return;
                }
                saved = copy.getPath();
            }
            prefs().edit().putString(KEY_SAVED_COPY, saved).apply();
            if (previous != null && !previous.equals(saved)) {
                if (previous.startsWith("content:")) {
                    resolver.delete(Uri.parse(previous), null, null);
                } else {
                    new File(previous).delete();
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private interface Percent {
        boolean onPercent(int percent);
    }

    private static boolean fetch(Update update, Percent listener) throws Exception {
        final File target = file();
        if (isDownloaded(update, target)) {
            return true;
        }
        final File part = new File(target.getPath() + ".part");
        final HttpURLConnection connection = open(update.url);
        boolean complete = false;
        try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            final int[] last = {-1};
            complete = UpdateCipher.decrypt(in, out, BuildConfig.UPDATE_KEY, update.iv, update.sha256, done -> {
                final int percent = (int) Math.min(100, done * 100 / Math.max(1, update.size));
                // Only when the number changes, to keep the UI thread free.
                if (percent == last[0]) {
                    return true;
                }
                last[0] = percent;
                return listener.onPercent(percent);
            });
        } finally {
            connection.disconnect();
            if (!complete) {
                part.delete();
            }
        }
        target.delete();
        if (!complete || !part.renameTo(target)) {
            return false;
        }
        prefs().edit().putString("sha256", update.sha256).apply();
        return true;
    }

    /** The file is kept until it is installed, so returning from the permission screen needs no second download. */
    private static boolean isDownloaded(Update update, File target) {
        return target.length() == update.size && update.sha256.equals(prefs().getString("sha256", null));
    }

    private static HttpURLConnection open(String url) throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setUseCaches(false);
        if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("HTTP " + connection.getResponseCode());
        }
        return connection;
    }

    /** In a folder that the app's FileProvider may share with the installer. */
    private static File file() {
        final Context context = ApplicationLoader.applicationContext;
        File folder = context.getExternalCacheDir();
        if (folder == null) {
            folder = new File(context.getFilesDir(), "cache");
        }
        folder.mkdirs();
        return new File(folder, "update.apk");
    }

    private static void message(Activity activity, String text) {
        new AlertDialog.Builder(activity)
            .setTitle(settingsTitle())
            .setMessage(text)
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .show();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("app_updater", Context.MODE_PRIVATE);
    }
}
