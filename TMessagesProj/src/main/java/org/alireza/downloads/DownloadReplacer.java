package org.alireza.downloads;

import android.util.SparseArray;

import org.alireza.tools.ContentAccess;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.Components.Bulletin;

import java.util.ArrayList;
import java.util.List;

/**
 * When the sender replaces the file of a message that is still being downloaded, drops the old file and downloads the
 * new one. An edit of the text alone changes nothing. Main thread only.
 */
public final class DownloadReplacer implements NotificationCenter.NotificationCenterDelegate {

    private static final SparseArray<DownloadReplacer> INSTANCES = new SparseArray<>();

    private final DownloadManager manager;

    private DownloadReplacer(int account) {
        manager = new DownloadManager(account);
        NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.replaceMessagesObjects);
    }

    public static void attach(int account) {
        if (INSTANCES.get(account) == null) {
            INSTANCES.put(account, new DownloadReplacer(account));
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public void didReceivedNotification(int id, int account, Object... args) {
        final List<MessageObject> downloads = manager.downloading();
        if (downloads.isEmpty()) {
            return;
        }
        final long dialogId = (Long) args[0];
        for (MessageObject edited : (ArrayList<MessageObject>) args[1]) {
            for (MessageObject old : downloads) {
                if (old.getId() == edited.getId() && old.getDialogId() == dialogId && isNewFile(old, edited)) {
                    replace(old, edited);
                    break;
                }
            }
        }
    }

    private static boolean isNewFile(MessageObject old, MessageObject edited) {
        return edited.getDocument() != null && edited.getDocument().id != old.getDocument().id
            && !edited.isVoice() && !edited.isRoundVideo() && !edited.isAnyKindOfSticker() && ContentAccess.isAllowed(edited);
    }

    private void replace(MessageObject old, MessageObject edited) {
        final boolean wasLoading = manager.isLoading(old);
        manager.delete(old);
        if (wasLoading) {
            manager.resume(edited);
        } else {
            manager.addPaused(edited);
        }
        NotificationCenter.getGlobalInstance().postNotificationName(
            NotificationCenter.showBulletin, Bulletin.TYPE_SUCCESS, DownloadTexts.replaced());
    }
}
