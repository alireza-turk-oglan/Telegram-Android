package org.alireza.downloads;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.alireza.tools.ContentAccess;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * State and actions of the download manager, on top of Telegram's own loader: its queue, resume and storage are used
 * as they are. Speed is measured only while a screen is attached. Main thread only, except {@link #maxActive}.
 */
public final class DownloadManager implements NotificationCenter.NotificationCenterDelegate {

    public enum State { ACTIVE, WAITING, PAUSED, DONE }

    /** Choices of simultaneous downloads; 0 keeps Telegram's own limit. */
    static final int[] PARALLEL = {0, 1, 2, 3, 5};
    private static final String KEY_PARALLEL = "parallel";
    private static volatile int parallel = -1;

    private final int account;
    private final HashMap<String, SpeedMeter> meters = new HashMap<>();

    public DownloadManager(int account) {
        this.account = account;
    }

    // Queue limit, read by FileLoaderPriorityQueue on the loader thread.

    public static int maxActive(int telegramLimit) {
        final int value = getParallel();
        return value > 0 ? value : telegramLimit;
    }

    static int getParallel() {
        if (parallel < 0) {
            parallel = Math.max(0, prefs().getInt(KEY_PARALLEL, 0));
        }
        return parallel;
    }

    static void setParallel(int value) {
        parallel = value;
        prefs().edit().putInt(KEY_PARALLEL, value).apply();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("download_manager", Context.MODE_PRIVATE);
    }

    // Speed.

    void attach() {
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.addObserver(this, NotificationCenter.fileLoadProgressChanged);
        center.addObserver(this, NotificationCenter.fileLoaded);
        center.addObserver(this, NotificationCenter.fileLoadFailed);
    }

    void detach() {
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.removeObserver(this, NotificationCenter.fileLoadProgressChanged);
        center.removeObserver(this, NotificationCenter.fileLoaded);
        center.removeObserver(this, NotificationCenter.fileLoadFailed);
        meters.clear();
    }

    @Override
    public void didReceivedNotification(int id, int notificationAccount, Object... args) {
        final String fileName = (String) args[0];
        if (id == NotificationCenter.fileLoadProgressChanged) {
            SpeedMeter meter = meters.get(fileName);
            if (meter == null) {
                meters.put(fileName, meter = new SpeedMeter());
            }
            meter.update((Long) args[1], (Long) args[2], SystemClock.elapsedRealtime());
        } else {
            meters.remove(fileName);
        }
    }

    long speed(MessageObject message) {
        final SpeedMeter meter = meters.get(message.getFileName());
        return meter == null || !isLoading(message) ? 0 : meter.speed(SystemClock.elapsedRealtime());
    }

    long secondsLeft(MessageObject message) {
        final SpeedMeter meter = meters.get(message.getFileName());
        return meter == null ? -1 : meter.secondsLeft(SystemClock.elapsedRealtime());
    }

    long totalSpeed() {
        long sum = 0;
        for (MessageObject message : downloading()) {
            sum += speed(message);
        }
        return sum;
    }

    /** Loaded bytes; -1 while unknown, as for a file paused before this launch. */
    long loadedBytes(MessageObject message) {
        final SpeedMeter meter = meters.get(message.getFileName());
        if (meter != null) {
            return meter.loaded();
        }
        final long[] sizes = ImageLoader.getInstance().getFileProgressSizes(message.getFileName());
        return sizes == null ? -1 : sizes[0];
    }

    // Lists.

    List<MessageObject> downloading() {
        return visible(controller().downloadingFiles);
    }

    List<MessageObject> finished() {
        return visible(controller().recentDownloadingFiles);
    }

    private static List<MessageObject> visible(List<MessageObject> source) {
        final ArrayList<MessageObject> result = new ArrayList<>(source.size());
        for (MessageObject message : source) {
            if (message != null && message.getDocument() != null && !message.isVoice() && !message.isRoundVideo()
                && !ContentAccess.isOneTime(message)) {
                result.add(message);
            }
        }
        return result;
    }

    State state(MessageObject message, boolean finished) {
        if (finished) return State.DONE;
        if (!isLoading(message)) return State.PAUSED;
        return speed(message) > 0 ? State.ACTIVE : State.WAITING;
    }

    boolean isLoading(MessageObject message) {
        return loader().isLoadingFile(message.getFileName());
    }

    // Actions.

    void pause(MessageObject message) {
        loader().cancelLoadFile(message.getDocument());
    }

    void resume(MessageObject message) {
        if (ContentAccess.isOneTime(message)) {
            return;
        }
        message.putInDownloadsStore = true;
        loader().loadFile(message.getDocument(), message, FileLoader.PRIORITY_LOW, 0);
        controller().updateFilesLoadingPriority();
    }

    /** Puts the file in the list without loading it. */
    void addPaused(MessageObject message) {
        message.putInDownloadsStore = true;
        controller().startDownloadFile(message.getDocument(), message);
    }

    void pauseAll() {
        for (MessageObject message : downloading()) {
            pause(message);
        }
    }

    void resumeAll() {
        for (MessageObject message : downloading()) {
            if (!isLoading(message)) {
                resume(message);
            }
        }
    }

    /** Stops the download, or removes a finished one, and deletes its file from the app's storage. */
    void delete(MessageObject message) {
        controller().deleteRecentFiles(new ArrayList<>(Collections.singletonList(message)));
    }

    /** Empties the finished list; the files stay. */
    void clearFinished() {
        controller().clearRecentDownloadedFiles();
    }

    private DownloadController controller() {
        return AccountInstance.getInstance(account).getDownloadController();
    }

    private FileLoader loader() {
        return FileLoader.getInstance(account);
    }
}
