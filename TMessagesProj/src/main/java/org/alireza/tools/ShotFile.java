package org.alireza.tools;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaController;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** The size of a 4K picture and its way to the gallery, for {@link ShotSheet} and {@link ChatScreenshot}. */
final class ShotFile {

    private static final int WIDTH = 3840;
    private static final int MAX_HEIGHT = 32000;
    private static final long MAX_BYTES = 500L * 1024 * 1024;
    /** A copied picture must stay for a while, since the clipboard only refers to it. */
    private static final long KEEP_FILES = 60 * 60 * 1000;
    private static final String FILE_PREFIX = "shot_";

    private ShotFile() {}

    /** How many times larger than on the screen: 4K wide, or less when that is too much for the memory. */
    static float scale(float width, float height) {
        final ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memory);
        final long bytes = Math.min(MAX_BYTES, memory.availMem / 3);
        return Math.min(Math.min(WIDTH / width, MAX_HEIGHT / height), (float) Math.sqrt(bytes / 4f / width / height));
    }

    /** Asks for the permission when it is missing; the user then has to try again. */
    static boolean canWrite(Activity activity) {
        if (activity == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE)
            && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return false;
        }
        return true;
    }

    /** Takes long, so not on the main thread. Null when it fails. */
    static File write(Bitmap bitmap) {
        final File directory = AndroidUtilities.getSharingDirectory();
        directory.mkdirs();
        final long now = System.currentTimeMillis();
        final File[] old = directory.listFiles((dir, name) -> name.startsWith(FILE_PREFIX));
        if (old != null) {
            for (File file : old) {
                if (now - file.lastModified() > KEEP_FILES) {
                    file.delete();
                }
            }
        }
        final File file = new File(directory, FILE_PREFIX + now + ".png");
        try (OutputStream stream = new BufferedOutputStream(new FileOutputStream(file), 64 * 1024)) {
            if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                return file;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        file.delete();
        return null;
    }

    /** Moves the file to the gallery and says so. */
    static boolean save(BaseFragment fragment, File file) {
        if (AndroidUtilities.isInternalUri(Uri.fromFile(file))) {
            // Telegram's saver refuses such a file without a word.
            return false;
        }
        MediaController.saveFile(file.getAbsolutePath(), fragment.getParentActivity(), 0, null, null, uri -> {
            file.delete();
            if (fragment.getParentActivity() != null) {
                BulletinFactory.createSaveToGalleryBulletin(fragment, false, fragment.getResourceProvider()).show();
            }
        });
        return true;
    }

    static String failed() {
        return Texts.pick("Couldn't save the image.", "عکس ذخیره نشد.");
    }
}
