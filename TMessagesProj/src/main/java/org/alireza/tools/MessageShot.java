package org.alireza.tools;

import android.util.SparseArray;
import android.view.View;

import org.alireza.downloads.DownloadMenu;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.Cells.Messages.ChatItemType;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Shot" in the message menu and in the bar of selected messages: turns messages into one picture, see
 * {@link ShotSheet}. {@link ContentAccess} decides which messages may be in it.
 */
public final class MessageShot {

    public static final int OPTION = 2006;
    /** Id of the button in the bar of selected messages. */
    public static final int ACTION = 2007;

    private MessageShot() {}

    public static String title() {
        return Texts.pick("Shot", "عکس از پیام (Shot)");
    }

    /** Goes after our other options, which follow "Copy", or before "Delete". */
    public static void addOption(MessageObject message, MessageObject.GroupedMessages group,
                                 ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        if (!ToolSettings.MESSAGE_SHOT.isOn() || !canShoot(messages(message, group))) {
            return;
        }
        int index = -1;
        for (int option : new int[]{PartialCopy.OPTION, DownloadMenu.OPTION_DOWNLOAD, DownloadMenu.OPTION_PAUSE, ChatActivity.OPTION_COPY}) {
            index = Math.max(index, options.indexOf(option));
        }
        index++;
        if (index == 0) {
            index = options.indexOf(ChatActivity.OPTION_DELETE);
            if (index < 0) {
                index = options.size();
            }
        }
        icons.add(index, R.drawable.msg_photos);
        items.add(index, title());
        options.add(index, OPTION);
    }

    /** Does nothing for other options. */
    public static void onOption(int option, ChatActivity fragment, MessageObject message, MessageObject.GroupedMessages group) {
        if (option == OPTION) {
            open(fragment, messages(message, group));
        }
    }

    /** Only for several messages: one has the option in its menu, and the bar is full of buttons then. */
    public static void updateButton(ActionBarMenuItem button, SparseArray<MessageObject>[] selected) {
        if (button == null) {
            return;
        }
        final List<MessageObject> messages = DownloadMenu.messages(selected);
        button.setVisibility(ToolSettings.MESSAGE_SHOT.isOn() && messages.size() > 1 && canShoot(messages) ? View.VISIBLE : View.GONE);
    }

    /** Leaves out what may not be saved, and says why. */
    public static void open(ChatActivity fragment, List<MessageObject> messages) {
        if (fragment.getParentActivity() == null || fragment.contentView == null || fragment.getChatListView() == null) {
            return;
        }
        final ArrayList<MessageObject> allowed = ContentAccess.filter(messages);
        for (int a = allowed.size() - 1; a >= 0; a--) {
            if (!canShoot(allowed.get(a))) {
                allowed.remove(a);
            }
        }
        if (!allowed.isEmpty()) {
            fragment.showDialog(new ShotSheet(fragment, allowed));
        }
    }

    /** Asked again before a picture leaves the app, since a chat can be closed for saving or a message deleted meanwhile. */
    static boolean canShoot(MessageObject message) {
        return message != null && message.messageOwner != null && message.contentType == ChatItemType.MESSAGE
            && !message.deleted && !message.isSponsored()
            && !DialogObject.isEncryptedDialog(message.getDialogId())
            && ContentAccess.isAllowed(message);
    }

    /** One is enough, {@link #open} leaves out the others. */
    private static boolean canShoot(List<MessageObject> messages) {
        for (MessageObject message : messages) {
            if (canShoot(message)) {
                return true;
            }
        }
        return false;
    }

    private static List<MessageObject> messages(MessageObject message, MessageObject.GroupedMessages group) {
        if (group != null && !group.messages.isEmpty()) {
            return new ArrayList<>(group.messages);
        }
        return message == null ? Collections.emptyList() : Collections.singletonList(message);
    }
}
