package org.alireza.downloads;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Saves media straight to the phone, loading it first when needed: photos, videos, GIFs and round videos to the
 * gallery, music to Music, and stickers, voice messages and files to Downloads. Main thread only.
 */
final class MediaSaver implements NotificationCenter.NotificationCenterDelegate {

    private final int account;
    /** Files that are still loading, by name. */
    private final HashMap<String, MessageObject> waiting = new HashMap<>();
    private int saved;
    private int failed;

    private MediaSaver(int account) {
        this.account = account;
    }

    static void save(List<MessageObject> messages) {
        final Activity activity = LaunchActivity.instance;
        if (messages.isEmpty() || activity == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE)
            && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return;
        }
        final ArrayList<MessageObject> own = new ArrayList<>();
        final ArrayList<MessageObject> music = new ArrayList<>();
        final ArrayList<MessageObject> files = new ArrayList<>();
        for (MessageObject message : messages) {
            if (isForGallery(message) || TextUtils.isEmpty(FileLoader.getDocumentFileName(message.getDocument()))) {
                own.add(message);
            } else {
                (message.isMusic() ? music : files).add(message);
            }
        }
        final int account = messages.get(0).currentAccount;
        // Telegram's own saver keeps the real file name, so everything that has one goes there.
        saveNamed(activity, account, music);
        saveNamed(activity, account, files);
        if (!own.isEmpty()) {
            new MediaSaver(account).start(own);
        }
    }

    private static void saveNamed(Activity activity, int account, ArrayList<MessageObject> messages) {
        MediaController.saveFilesFromMessages(activity, AccountInstance.getInstance(account), messages, count -> {
            if (count > 0) {
                bulletin(Bulletin.TYPE_SUCCESS, DownloadTexts.saved());
            }
        });
    }

    private void start(List<MessageObject> messages) {
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.addObserver(this, NotificationCenter.fileLoaded);
        center.addObserver(this, NotificationCenter.fileLoadFailed);
        final FileLoader loader = FileLoader.getInstance(account);
        for (MessageObject message : messages) {
            final File file = existing(loader, message);
            if (file != null) {
                saveFile(message, file);
                continue;
            }
            final TLRPC.PhotoSize photo = photo(message);
            if (photo != null) {
                waiting.put(FileLoader.getAttachFileName(photo), message);
                loader.loadFile(ImageLocation.getForPhoto(photo, MessageObject.getMedia(message).photo), message, null, FileLoader.PRIORITY_HIGH, 0);
            } else {
                waiting.put(FileLoader.getAttachFileName(message.getDocument()), message);
                loader.loadFile(message.getDocument(), message, FileLoader.PRIORITY_HIGH, 0);
            }
        }
        if (!waiting.isEmpty()) {
            bulletin(Bulletin.TYPE_SUCCESS, DownloadTexts.downloading());
        }
        finishIfDone();
    }

    @Override
    public void didReceivedNotification(int id, int notificationAccount, Object... args) {
        final MessageObject message = waiting.remove((String) args[0]);
        if (message == null) {
            return;
        }
        if (id == NotificationCenter.fileLoaded && args.length > 1 && args[1] instanceof File) {
            saveFile(message, (File) args[1]);
        } else {
            failed++;
        }
        finishIfDone();
    }

    private void saveFile(MessageObject message, File file) {
        final Activity activity = LaunchActivity.instance;
        if (activity == null) {
            failed++;
            return;
        }
        if (message.isRoundVideo()) {
            MediaController.saveRoundVideo(activity, message, file.getPath(), null);
        } else {
            final int type = !isForGallery(message) ? 2 : photo(message) != null || isImage(message) ? 0 : 1;
            MediaController.saveFile(file.getPath(), activity, type, file.getName(), message.getMimeType());
        }
        saved++;
    }

    private void finishIfDone() {
        if (!waiting.isEmpty()) {
            return;
        }
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.removeObserver(this, NotificationCenter.fileLoaded);
        center.removeObserver(this, NotificationCenter.fileLoadFailed);
        if (failed > 0) {
            bulletin(Bulletin.TYPE_ERROR, DownloadTexts.failed(failed));
        } else if (saved > 0) {
            bulletin(Bulletin.TYPE_SUCCESS, DownloadTexts.saved());
        }
    }

    private static void bulletin(int type, String text) {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin, type, text);
    }

    private static File existing(FileLoader loader, MessageObject message) {
        final String attached = message.messageOwner.attachPath;
        File file = TextUtils.isEmpty(attached) ? null : new File(attached);
        if (file == null || !file.exists()) {
            file = loader.getPathToMessage(message.messageOwner);
        }
        return file != null && file.exists() ? file : null;
    }

    private static boolean isForGallery(MessageObject message) {
        return photo(message) != null || message.isVideo() || message.isGif() || message.isRoundVideo();
    }

    private static boolean isImage(MessageObject message) {
        final String mime = message.getMimeType();
        return mime != null && mime.startsWith("image/");
    }

    /** Photos of secret chats keep Telegram's own option, since they can't be loaded this way. */
    static boolean isPhoto(MessageObject message) {
        return photo(message) != null && !DialogObject.isEncryptedDialog(message.getDialogId());
    }

    /** The same size that {@link FileLoader#getPathToMessage} looks for; null when the message is not a photo. */
    private static TLRPC.PhotoSize photo(MessageObject message) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (!(media instanceof TLRPC.TL_messageMediaPhoto) || media.photo == null || media.photo.sizes == null) {
            return null;
        }
        return FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
    }
}
