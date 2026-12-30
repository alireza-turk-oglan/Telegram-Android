package org.alireza.tools;

import static org.alireza.tools.Texts.pick;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tlgen.TLGen_Chat;
import org.telegram.tlgen.TLGen_User;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.UserCell;
import org.telegram.ui.Components.LayoutHelper;

/** What we add about people and chats: the numeric id, and the sign of contacts who have us in their contacts too. */
public final class PeerInfo {

    private static final long CHANNEL_ID_OFFSET = 1000000000000L;
    private static final String SIGN_TAG = "mutual_contact";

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

    /** The id in the color of a link, since a tap copies it. */
    public static CharSequence idText(long userId, TLGen_Chat chat, int color) {
        // The mark keeps the minus on the left in right-to-left languages; the copied id is without it.
        final SpannableString text = new SpannableString("\u200E" + botApiId(userId, chat));
        text.setSpan(new ForegroundColorSpan(color), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    public static String idLabel() {
        return pick("ID", "آیدی عددی");
    }

    public static boolean isMutual(TLGen_User user) {
        return ToolSettings.MUTUAL_CONTACTS.isOn() && user != null && user.mutual_contact && !user.self;
    }

    public static String mutualText() {
        return pick("Mutual contact: you are in each other's contacts", "مخاطب دوطرفه: هر دو در مخاطبین هم هستید");
    }

    public static Drawable mutualSign(Context context, int color) {
        final Drawable sign = context.getResources().getDrawable(R.drawable.tools_mutual_contact).mutate();
        sign.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        return sign;
    }

    /** Shows or hides the sign at the end of a row of the contact list. Rows are reused, so call it on every bind. */
    public static void bindSign(UserCell cell, TLGen_User user) {
        final boolean show = isMutual(user);
        ImageView sign = cell.findViewWithTag(SIGN_TAG);
        if (sign == null) {
            if (!show) {
                return;
            }
            final boolean rtl = LocaleController.isRTL;
            sign = new ImageView(cell.getContext());
            sign.setTag(SIGN_TAG);
            sign.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(sign, LayoutHelper.createFrame(20, 20, (rtl ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL, rtl ? 28 : 0, 0, rtl ? 0 : 28, 0));
        }
        if (show) {
            sign.setImageDrawable(mutualSign(cell.getContext(), Theme.getColor(Theme.key_windowBackgroundWhiteBlueIcon)));
            sign.setContentDescription(mutualText());
        }
        sign.setVisibility(show ? View.VISIBLE : View.GONE);
        cell.setRightPadding(show ? AndroidUtilities.dp(20) : 0, true, true);
    }
}
