package org.alireza.tools;

import static org.alireza.tools.Texts.pick;

import org.telegram.messenger.ChatObject;
import org.telegram.tlgen.TLGen_Chat;
import org.telegram.tlgen.TLGen_User;

/** What we add to a profile: the numeric id, and whether a contact has us in their contacts too. */
public final class PeerInfo {

    private static final long CHANNEL_ID_OFFSET = 1000000000000L;

    private PeerInfo() {}

    /** The id as the Bot API writes it: users as they are, groups with a minus, channels and supergroups with -100. */
    public static String botApiId(long userId, TLGen_Chat chat) {
        if (userId != 0) {
            return Long.toString(userId);
        }
        if (chat == null) {
            return "";
        }
        return Long.toString(ChatObject.isChannel(chat) ? -CHANNEL_ID_OFFSET - chat.id : -chat.id);
    }

    public static String idLabel() {
        return pick("Numeric ID (Bot API)", "آیدی عددی (Bot API)");
    }

    /** Only somebody saved in our contacts can be a mutual contact. */
    public static boolean hasContactState(TLGen_User user) {
        return user != null && user.contact && !user.self && !user.bot;
    }

    public static String contactState(TLGen_User user) {
        return user != null && user.mutual_contact
            ? pick("Mutual contact", "مخاطب دوطرفه")
            : pick("One-way contact", "مخاطب یک‌طرفه");
    }

    public static String contactStateLabel(TLGen_User user) {
        return user != null && user.mutual_contact
            ? pick("You are in each other's contacts", "هر دو در مخاطبین هم هستید")
            : pick("You are not in their contacts", "تو در مخاطبین این شخص نیستی");
    }
}
