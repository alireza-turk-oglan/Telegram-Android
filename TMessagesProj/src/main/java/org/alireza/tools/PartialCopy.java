package org.alireza.tools;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

/** "Copy part of text" in the message menu: shows the text in a dialog where any part of it can be selected. */
public final class PartialCopy {

    public static final int OPTION = 2004;

    private PartialCopy() {}

    /** Goes after Telegram's "Copy", which marks a message with a text, when {@link ContentAccess} allows copying. */
    public static void addOption(MessageObject message, MessageObject.GroupedMessages group, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        if (message == null || message.messageOwner == null
            || !ContentAccess.isAllowed(message) || message.isDice() || message.messageOwner.action != null
            || text(message, group).length() < 2) {
            return;
        }
        final int copy = options.indexOf(ChatActivity.OPTION_COPY);
        final int index = copy >= 0 ? copy + 1 : Math.min(2, options.size());
        icons.add(index, R.drawable.msg_select);
        items.add(index, title());
        options.add(index, OPTION);
    }

    /** Does nothing for other options. */
    public static void onOption(int option, BaseFragment fragment, MessageObject message, MessageObject.GroupedMessages group) {
        if (option == OPTION && message != null && ContentAccess.guard(message) && fragment.getParentActivity() != null) {
            show(fragment, text(message, group));
        }
    }

    private static void show(BaseFragment fragment, String text) {
        final Context context = fragment.getParentActivity();
        final Theme.ResourcesProvider colors = fragment.getResourceProvider();

        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        view.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, colors));
        view.setHighlightColor(Theme.getColor(Theme.key_chat_inTextSelectionHighlight, colors));
        view.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(8));
        view.setTextIsSelectable(true);
        view.setText(text);

        final ScrollView scroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                // Leaves room for the title and the buttons under a long text.
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.y / 2, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(view);

        fragment.showDialog(new AlertDialog.Builder(context, colors)
            .setTitle(title())
            .setView(scroll)
            .setPositiveButton(LocaleController.getString(R.string.Copy), (dialog, which) -> {
                final int start = Math.min(view.getSelectionStart(), view.getSelectionEnd());
                final int end = Math.max(view.getSelectionStart(), view.getSelectionEnd());
                // Without a selection there is no part to choose, so all of it.
                AndroidUtilities.addToClipboard(start >= 0 && end > start ? text.substring(start, end) : text);
                BulletinFactory.of(fragment).createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
            })
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .create());
    }

    /** The same text that Telegram's "Copy" takes. */
    private static String text(MessageObject message, MessageObject.GroupedMessages group) {
        CharSequence text = message.richLayout != null ? message.richLayout.joinedText : null;
        if (TextUtils.isEmpty(text)) {
            text = ChatActivity.getMessageCaption(message, group, null);
        }
        if (text == null) {
            text = ChatActivity.getMessageContent(message, 0, false);
        }
        return text == null ? "" : text.toString();
    }

    private static String title() {
        return Texts.pick("Copy part of text", "کپی قسمتی از متن");
    }
}
