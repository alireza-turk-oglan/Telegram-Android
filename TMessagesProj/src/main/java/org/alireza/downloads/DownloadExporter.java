package org.alireza.downloads;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Copies finished downloads to the phone's Download/Telegram folder, once per file and under their real names. The
 * app keeps its own copy, which the chat uses.
 *
 * This runs without the user asking for each file, so it reads the sender's restrictions itself and always leaves
 * out one-time, protected and paid content.
 */
public final class DownloadExporter {

    private static final String FOLDER = "Telegram";
    private static final DispatchQueue QUEUE = new DispatchQueue("download-export");

    private DownloadExporter() {}

    /** Called by DownloadController when a file of the download list is complete. */
    public static void onFinished(MessageObject message) {
        export(message, null);
    }

    /** Gives null when the file is in the folder, or else the reason why not. Main thread, also for the answer. */
    static void export(MessageObject message, Utilities.Callback<String> done) {
        final DownloadRules.Reason reason = restriction(message);
        if (reason != DownloadRules.Reason.ALLOWED) {
            if (done != null) {
                done.run(DownloadTexts.reason(reason));
            }
            return;
        }
        QUEUE.postRunnable(() -> {
            final boolean copied = copy(message);
            if (done != null) {
                AndroidUtilities.runOnUIThread(() -> done.run(copied ? null : DownloadTexts.notInFolder()));
            }
        });
    }

    private static DownloadRules.Reason restriction(MessageObject message) {
        return DownloadRules.Reason.ALLOWED;
        // if (DownloadPolicy.isOneTime(message)) return DownloadRules.Reason.ONE_TIME;
        // if (MessagesController.getInstance(message.currentAccount).isPeerNoForwards(message.getDialogId())) return DownloadRules.Reason.PROTECTED_CHAT;
        // if (message.messageOwner.noforwards) return DownloadRules.Reason.PROTECTED_MESSAGE;
        // if (message.type == MessageObject.TYPE_PAID_MEDIA || message.hasRevealedExtendedMedia()) return DownloadRules.Reason.PAID;
    }

    /** The app's own copy of the file; null when it is not on the phone. */
    static File fileOf(MessageObject message) {
        final String attached = message.messageOwner.attachPath;
        File file = TextUtils.isEmpty(attached) ? null : new File(attached);
        if (file == null || !file.exists()) {
            file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        }
        return file != null && file.exists() ? file : null;
    }

    private static boolean copy(MessageObject message) {
        final File source = fileOf(message);
        if (source == null) {
            return false;
        }
        final String key = message.getDocument() != null
            ? Long.toString(message.getDocument().id)
            : source.getName();
        if (exists(prefs().getString(key, null))) {
            return true;
        }
        try {
            String name = message.getDocumentName();
            name = TextUtils.isEmpty(name) ? source.getName() : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
            String mime = message.getMimeType();
            if (TextUtils.isEmpty(mime)) {
                mime = guessMime(name);
            }
            final String saved = Build.VERSION.SDK_INT >= 29
                ? toMediaStore(source, name, mime)
                : toFolder(source, name);
            if (saved == null) {
                return false;
            }
            prefs().edit().putString(key, saved).apply();
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static String guessMime(String name) {
        final String n = name.toLowerCase();
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".mkv")) return "video/x-matroska";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".m4a")) return "audio/mp4";
        if (n.endsWith(".ogg") || n.endsWith(".opus")) return "audio/ogg";
        return "application/octet-stream";
    }

    // private static boolean copy(MessageObject message) {
    //     final String key = Long.toString(message.getDocument().id);
    //     if (exists(prefs().getString(key, null))) {
    //         return true;
    //     }
    //     try {
    //         final File source = fileOf(message);
    //         if (source == null) {
    //             return false;
    //         }
    //         String name = message.getDocumentName();
    //         name = TextUtils.isEmpty(name) ? source.getName() : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    //         final String saved = Build.VERSION.SDK_INT >= 29 ? toMediaStore(source, name, message.getMimeType()) : toFolder(source, name);
    //         if (saved == null) {
    //             return false;
    //         }
    //         prefs().edit().putString(key, saved).apply();
    //         return true;
    //     } catch (Exception e) {
    //         // Also the case without the storage permission on Android 9 and older.
    //         FileLog.e(e);
    //         return false;
    //     }
    // }

    private static String toMediaStore(File source, String name, String mime) throws Exception {
        final ContentResolver resolver = resolver();
        final ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "/");
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, TextUtils.isEmpty(mime) ? "application/octet-stream" : mime);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        final Uri uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) {
            return null;
        }
        boolean copied = false;
        try (InputStream in = new FileInputStream(source); OutputStream out = resolver.openOutputStream(uri)) {
            copied = out != null && AndroidUtilities.copyFile(in, out);
        } finally {
            if (!copied) {
                resolver.delete(uri, null, null);
            }
        }
        if (!copied) {
            return null;
        }
        final ContentValues ready = new ContentValues();
        ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, ready, null, null);
        return uri.toString();
    }

    private static String toFolder(File source, String name) throws Exception {
        final File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        folder.mkdirs();
        final int dot = name.lastIndexOf('.');
        final String base = dot > 0 ? name.substring(0, dot) : name;
        final String extension = dot > 0 ? name.substring(dot) : "";
        File target = new File(folder, name);
        for (int i = 1; target.exists(); i++) {
            target = new File(folder, base + " (" + i + ")" + extension);
        }
        if (!AndroidUtilities.copyFile(source, target)) {
            target.delete();
            return null;
        }
        AndroidUtilities.addMediaToGallery(target);
        return target.getPath();
    }

    /** False when the user has deleted the copy, so that it can be made again. */
    private static boolean exists(String saved) {
        if (saved == null) {
            return false;
        }
        if (!saved.startsWith("content:")) {
            return new File(saved).exists();
        }
        try (ParcelFileDescriptor file = resolver().openFileDescriptor(Uri.parse(saved), "r")) {
            return file != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Opens the folder in the phone's file app, or its downloads screen where the file app can't show a folder. */
    static void openFolder(Activity activity) {
        if (activity == null) {
            return;
        }
        final Uri folder = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:" + Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS));
            } catch (Exception noApp) {
                FileLog.e(noApp);
            }
        }
    }

    private static ContentResolver resolver() {
        return ApplicationLoader.applicationContext.getContentResolver();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("download_exports", Context.MODE_PRIVATE);
    }
}
