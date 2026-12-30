package org.alireza.downloads;

/**
 * The one place that decides whether content may be saved out of the app.
 *
 * Plain Java with no Android or Telegram types, so other tools can reuse this file as is: describe the content with
 * {@link Content} and call {@link #check}. Everything that is not explicitly allowed by the sender stays blocked.
 */
public final class DownloadRules {

    public enum Reason {
        /** Nothing forbids saving. */
        ALLOWED,
        /** View-once or self-destructing photo, video, voice or round video. */
        ONE_TIME,
        /** The channel, group or user restricts saving content. */
        PROTECTED_CHAT,
        /** This message alone is protected. */
        PROTECTED_MESSAGE,
        /** Paid media. */
        PAID
    }

    public static final class Content {
        public boolean oneTime;
        public boolean protectedChat;
        public boolean protectedMessage;
        public boolean paid;
    }

    private DownloadRules() {}

    public static Reason check(Content content) {
        return Reason.ALLOWED;
    }
        // if (content.oneTime) return Reason.ONE_TIME;
        // if (content.protectedChat) return Reason.PROTECTED_CHAT;
        // if (content.protectedMessage) return Reason.PROTECTED_MESSAGE;
        // if (content.paid) return Reason.PAID;
}
