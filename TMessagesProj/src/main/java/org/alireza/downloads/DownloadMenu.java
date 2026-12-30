package org.alireza.downloads;

import android.util.SparseArray;
import android.view.View;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Bulletin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Download" in the message menu and in the bar of selected messages. Both offer only files that are not on the phone
 * yet and that {@link DownloadPolicy} allows; for files that are already here Telegram shows its own "Save".
 */
public final class DownloadMenu {

    public static final int OPTION_DOWNLOAD = 2001;
    public static final int OPTION_PAUSE = 2002;
    /** Id of the button in the bar of selected messages. */
    public static final int ACTION_DOWNLOAD = 2003;

    private DownloadMenu() {}

    public static String title() {
        return DownloadTexts.download();
    }

    /** Adds the option right after "Copy", or before "Delete" when there is no "Copy". */
    public static void addOption(MessageObject message, MessageObject.GroupedMessages group,
                                 ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        final List<MessageObject> messages = messages(message, group);
        final boolean canStart = !startable(messages).isEmpty();
        if (!canStart && loading(messages).isEmpty()) {
            return;
        }
        int index = options.indexOf(ChatActivity.OPTION_COPY) + 1;
        if (index == 0) {
            index = options.indexOf(ChatActivity.OPTION_DELETE);
            if (index < 0) {
                index = options.size();
            }
        }
        icons.add(index, canStart ? R.drawable.msg_download : R.drawable.msg_cancel);
        items.add(index, canStart ? DownloadTexts.download() : DownloadTexts.pauseDownload());
        options.add(index, canStart ? OPTION_DOWNLOAD : OPTION_PAUSE);
    }

    /** Does nothing for Telegram's own options. */
    public static void onOption(int option, MessageObject message, MessageObject.GroupedMessages group) {
        if (option == OPTION_DOWNLOAD) {
            start(messages(message, group));
        } else if (option == OPTION_PAUSE) {
            for (MessageObject file : loading(messages(message, group))) {
                new DownloadManager(file.currentAccount).pause(file);
            }
        }
    }

    /** Shows our button instead of Telegram's "Save" while some of the selected files still have to be downloaded. */
    public static void updateButton(ActionBarMenuItem button, ActionBarMenuItem saveButton, SparseArray<MessageObject>[] selected) {
        if (button == null) {
            return;
        }
        final boolean show = !startable(messages(selected)).isEmpty();
        button.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show && saveButton != null) {
            saveButton.setVisibility(View.GONE);
        }
    }

    public static ArrayList<MessageObject> messages(SparseArray<MessageObject>[] selected) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        // The second list holds the older messages of a group that became a supergroup.
        for (int a = selected.length - 1; a >= 0; a--) {
            for (int b = 0; b < selected[a].size(); b++) {
                result.add(selected[a].valueAt(b));
            }
        }
        return result;
    }

    public static void start(List<MessageObject> messages) {
        final List<MessageObject> files = startable(messages);
        for (MessageObject file : files) {
            new DownloadManager(file.currentAccount).resume(file);
        }
        if (!files.isEmpty()) {
            NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.showBulletin, Bulletin.TYPE_SUCCESS, DownloadTexts.queued(files.size()));
        }
    }

    private static List<MessageObject> messages(MessageObject message, MessageObject.GroupedMessages group) {
        if (group != null && !group.messages.isEmpty()) {
            return group.messages;
        }
        return message == null ? Collections.emptyList() : Collections.singletonList(message);
    }

    private static List<MessageObject> startable(List<MessageObject> messages) {
        return missing(messages, false);
    }

    private static List<MessageObject> loading(List<MessageObject> messages) {
        return missing(messages, true);
    }

    private static List<MessageObject> missing(List<MessageObject> messages, boolean loading) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        for (MessageObject message : messages) {
            if (message != null && message.getId() > 0 && message.getDocument() != null
                && !message.isVoice() && !message.isRoundVideo() && !message.isAnyKindOfSticker()
                && !message.attachPathExists && !message.mediaExists && !message.mediaExists() && DownloadPolicy.canSave(message)
                && new DownloadManager(message.currentAccount).isLoading(message) == loading) {
                result.add(message);
            }
        }
        return result;
    }
}
