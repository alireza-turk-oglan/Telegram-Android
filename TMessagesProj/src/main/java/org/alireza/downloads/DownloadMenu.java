package org.alireza.downloads;

import android.util.SparseArray;
import android.view.View;

import org.alireza.tools.ContentAccess;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Bulletin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Download" in the message menu and in the bar of selected messages, for every kind of media that
 * {@link ContentAccess} allows. Files, videos and music that are not here yet go to the download manager's queue;
 * everything else is saved to the phone at once by {@link MediaSaver}.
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
        final boolean canStart = !startable(messages).isEmpty() || !savable(messages).isEmpty();
        if (!canStart && loading(messages).isEmpty()) {
            return;
        }
        int option = canStart ? OPTION_DOWNLOAD : OPTION_PAUSE;
        final int save = indexOfSave(options);
        if (save >= 0 && canStart) {
            // One "Download" in place of Telegram's "Save to...". For a single message it still runs Telegram's action,
            // which also handles videos in several qualities.
            if (group == null) {
                option = options.get(save);
            }
            icons.remove(save);
            items.remove(save);
            options.remove(save);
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
        options.add(index, option);
    }

    private static int indexOfSave(ArrayList<Integer> options) {
        for (int option : new int[]{ChatActivity.OPTION_SAVE_TO_GALLERY, ChatActivity.OPTION_SAVE_TO_GALLERY2, ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC}) {
            final int index = options.indexOf(option);
            if (index >= 0) {
                return index;
            }
        }
        return -1;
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

    /** Shows our button, which covers Telegram's "Save" too, while something of the selection can be downloaded. */
    public static void updateButton(ActionBarMenuItem button, ActionBarMenuItem saveButton, SparseArray<MessageObject>[] selected) {
        if (button == null) {
            return;
        }
        final List<MessageObject> messages = messages(selected);
        final boolean show = !startable(messages).isEmpty() || !savable(messages).isEmpty();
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
        final List<MessageObject> savable = savable(messages);
        for (MessageObject file : files) {
            new DownloadManager(file.currentAccount).resume(file);
        }
        if (!files.isEmpty()) {
            NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.showBulletin, Bulletin.TYPE_SUCCESS, DownloadTexts.queued(files.size()));
        }
        MediaSaver.save(savable);
    }

    private static List<MessageObject> messages(MessageObject message, MessageObject.GroupedMessages group) {
        if (group != null && !group.messages.isEmpty()) {
            return group.messages;
        }
        return message == null ? Collections.emptyList() : Collections.singletonList(message);
    }

    /** Not here yet, for the queue. */
    private static List<MessageObject> startable(List<MessageObject> messages) {
        return queued(messages, false);
    }

    private static List<MessageObject> loading(List<MessageObject> messages) {
        return queued(messages, true);
    }

    private static List<MessageObject> queued(List<MessageObject> messages, boolean loading) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        for (MessageObject message : messages) {
            if (isAllowed(message) && isForQueue(message)
                && new DownloadManager(message.currentAccount).isLoading(message) == loading) {
                result.add(message);
            }
        }
        return result;
    }

    /** Small media, and files that are already here. */
    private static List<MessageObject> savable(List<MessageObject> messages) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        for (MessageObject message : messages) {
            if (isAllowed(message) && !isForQueue(message)) {
                result.add(message);
            }
        }
        return result;
    }

    private static boolean isAllowed(MessageObject message) {
        return message != null && message.getId() > 0
            && (MediaSaver.isPhoto(message) || hasFile(message)) && ContentAccess.isAllowed(message);
    }

    /** False for a text that is only an animated emoji, although Telegram gives it a document. */
    private static boolean hasFile(MessageObject message) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        return message.getDocument() != null
            && (media instanceof TLRPC.TL_messageMediaDocument || media instanceof TLRPC.TL_messageMediaWebPage);
    }

    private static boolean isForQueue(MessageObject message) {
        return hasFile(message) && !message.isVoice() && !message.isRoundVideo() && !message.isGif()
            && !message.isAnyKindOfSticker()
            && !message.attachPathExists && !message.mediaExists && !message.mediaExists();
    }
}
