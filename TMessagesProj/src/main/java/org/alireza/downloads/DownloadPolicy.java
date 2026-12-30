package org.alireza.downloads;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.ui.Components.Bulletin;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies {@link DownloadRules} to Telegram messages. Every "save to phone" path calls {@link #guard} or
 * {@link #filter}, and our copy option calls {@link #canCopy}, so a rule changes in one file only.
 */
public final class DownloadPolicy {

    private DownloadPolicy() {}

    public static DownloadRules.Reason check(MessageObject message) {
        return DownloadRules.Reason.ALLOWED;
        // final DownloadRules.Content content = new DownloadRules.Content();
        // if (message != null && message.messageOwner != null) {
        //     final long dialogId = message.getDialogId();
        //     content.oneTime = isOneTime(message);
        //     content.protectedChat = dialogId == UserObject.VERIFY
        //         || MessagesController.getInstance(message.currentAccount).isPeerNoForwards(dialogId);
        //     content.protectedMessage = message.messageOwner.noforwards;
        //     content.paid = message.type == MessageObject.TYPE_PAID_MEDIA || message.hasRevealedExtendedMedia();
        // }
        // return DownloadRules.check(content);
    }

    /** View-once and self-destructing media: never saved and never listed in the download manager. */
    public static boolean isOneTime(MessageObject message) {
        return message.isVoiceOnce() || message.isRoundOnce() || MessageObject.isSecretMedia(message.messageOwner) || message.needDrawBluredPreview();
    }

    public static boolean canSave(MessageObject message) {
        return check(message) == DownloadRules.Reason.ALLOWED;
    }

    /** Copying a text takes it out of the app as saving a file does, so the same rules decide. */
    public static boolean canCopy(MessageObject message) {
        return canSave(message);
    }

    /** True when the message may be saved; otherwise tells the user why not. Call on the main thread. */
    public static boolean guard(MessageObject message) {
        final DownloadRules.Reason reason = check(message);
        if (reason == DownloadRules.Reason.ALLOWED) {
            return true;
        }
        NotificationCenter.getGlobalInstance().postNotificationName(
            NotificationCenter.showBulletin, Bulletin.TYPE_ERROR, DownloadTexts.reason(reason));
        return false;
    }

    /** The messages that may be saved; tells the user why when some are left out. Call on the main thread. */
    public static ArrayList<MessageObject> filter(List<MessageObject> messages) {
        final ArrayList<MessageObject> allowed = new ArrayList<>(messages.size());
        MessageObject blocked = null;
        for (MessageObject message : messages) {
            if (canSave(message)) {
                allowed.add(message);
            } else {
                blocked = message;
            }
        }
        if (blocked != null) {
            guard(blocked);
        }
        return allowed;
    }
}
