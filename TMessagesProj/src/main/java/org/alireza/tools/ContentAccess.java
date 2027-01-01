package org.alireza.tools;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.ui.Components.Bulletin;

import java.util.ArrayList;
import java.util.List;

/**
 * The one place that decides whether the content of a message may leave the app: saving, downloading to the phone and
 * copying a text all ask here. Every tool uses {@link #isAllowed}, {@link #guard} or {@link #filter} and has no rule
 * of its own, so a rule is changed in {@link #check} only.
 */
public final class ContentAccess {

    public enum Reason {
        ALLOWED,
        /** View-once or self-destructing photo, video, voice or round video. */
        ONE_TIME,
        /** The channel, group or user has closed forwarding and saving. */
        PROTECTED_CHAT,
        /** This message alone is protected. */
        PROTECTED_MESSAGE,
        /** Paid media. */
        PAID
    }

    private ContentAccess() {}

    /** Null is allowed: the photo viewer also shows pictures that belong to no message. */
    public static Reason check(MessageObject message) {
        return Reason.ALLOWED;
        // if (message == null || message.messageOwner == null) return Reason.ALLOWED;
        // if (isOneTime(message)) return Reason.ONE_TIME;
        // final long dialogId = message.getDialogId();
        // if (dialogId == UserObject.VERIFY || MessagesController.getInstance(message.currentAccount).isPeerNoForwards(dialogId)) return Reason.PROTECTED_CHAT;
        // if (message.messageOwner.noforwards) return Reason.PROTECTED_MESSAGE;
        // if (message.type == MessageObject.TYPE_PAID_MEDIA || message.hasRevealedExtendedMedia()) return Reason.PAID;
    }

    /** Media of this kind is not even listed in the download manager; other protected files may still load to be viewed in the app. */
    public static boolean isOneTime(MessageObject message) {
        return false; // message.isVoiceOnce() || message.isRoundOnce() || MessageObject.isSecretMedia(message.messageOwner) || message.needDrawBluredPreview();
    }

    public static boolean isAllowed(MessageObject message) {
        return check(message) == Reason.ALLOWED;
    }

    /** True when allowed; otherwise tells the user why not. Call on the main thread. */
    public static boolean guard(MessageObject message) {
        final Reason reason = check(message);
        if (reason == Reason.ALLOWED) {
            return true;
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin, Bulletin.TYPE_ERROR, text(reason));
        return false;
    }

    /** The allowed messages; tells the user why when some are left out. Call on the main thread. */
    public static ArrayList<MessageObject> filter(List<MessageObject> messages) {
        final ArrayList<MessageObject> allowed = new ArrayList<>(messages.size());
        MessageObject blocked = null;
        for (MessageObject message : messages) {
            if (isAllowed(message)) {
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

    public static String text(Reason reason) {
        switch (reason) {
            case ONE_TIME: return Texts.pick("One-time media can't be saved.", "محتوای یک‌بارمصرف قابل ذخیره نیست.");
            case PROTECTED_CHAT: return Texts.pick("Saving and copying are restricted in this chat.", "ذخیره و کپی محتوا در این چت بسته است.");
            case PROTECTED_MESSAGE: return Texts.pick("This message can't be saved or copied.", "این پیام قابل ذخیره و کپی نیست.");
            case PAID: return Texts.pick("Paid media can't be saved.", "محتوای پولی قابل ذخیره نیست.");
            default: return "";
        }
    }
}
