package org.alireza.downloads;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LineProgressView;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;
import java.util.List;

/** The download manager screen. Lists and actions live in {@link DownloadManager}, permissions in {@link DownloadPolicy}. */
public class DownloadManagerActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int ID_TOGGLE_ALL = 1;
    private static final int ID_CLEAR = 2;
    private static final long REFRESH_MS = 1000;

    private DownloadManager manager;
    private boolean anyLoading;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refreshVisible();
            AndroidUtilities.runOnUIThread(this, REFRESH_MS);
        }
    };

    public static CharSequence settingsTitle() {
        return DownloadTexts.title();
    }

    public static CharSequence settingsInfo() {
        return DownloadTexts.info();
    }

    @Override
    public boolean onFragmentCreate() {
        manager = new DownloadManager(currentAccount);
        manager.attach();
        getNotificationCenter().addObserver(this, NotificationCenter.onDownloadingFilesChanged);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(ticker);
        getNotificationCenter().removeObserver(this, NotificationCenter.onDownloadingFilesChanged);
        manager.detach();
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        AndroidUtilities.cancelRunOnUIThread(ticker);
        AndroidUtilities.runOnUIThread(ticker);
    }

    @Override
    public void onPause() {
        super.onPause();
        AndroidUtilities.cancelRunOnUIThread(ticker);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        updateList();
    }

    private void updateList() {
        if (listView != null) {
            listView.adapter.update(true);
            refreshVisible();
        }
    }

    /** Speeds and progress change every second: only the rows on screen are redrawn, the list is not rebuilt. */
    private void refreshVisible() {
        if (listView == null) {
            return;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            final View child = listView.getChildAt(i);
            if (child instanceof FileCell) {
                ((FileCell) child).refresh(true);
            }
        }
        final long speed = manager.totalSpeed();
        final String subtitle = speed > 0 ? formatSpeed(speed) : DownloadTexts.idle();
        if (actionBar != null && !TextUtils.equals(actionBar.getSubtitle(), subtitle)) {
            actionBar.setSubtitle(subtitle);
        }
    }

    @Override
    protected CharSequence getTitle() {
        return DownloadTexts.title();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final List<MessageObject> downloading = manager.downloading();
        final List<MessageObject> finished = manager.finished();

        final String[] labels = new String[DownloadManager.PARALLEL.length];
        int chosen = 0;
        for (int i = 0; i < labels.length; i++) {
            final int value = DownloadManager.PARALLEL[i];
            labels[i] = value == 0 ? DownloadTexts.auto() : Integer.toString(value);
            if (value == DownloadManager.getParallel()) {
                chosen = i;
            }
        }
        items.add(UItem.asHeader(DownloadTexts.parallel()));
        items.add(UItem.asSlideView(labels, chosen, index -> DownloadManager.setParallel(DownloadManager.PARALLEL[index])));
        items.add(UItem.asShadow(DownloadTexts.parallelInfo()));

        if (!downloading.isEmpty()) {
            anyLoading = false;
            for (MessageObject message : downloading) {
                anyLoading |= manager.isLoading(message);
            }
            items.add(UItem.asHeader(DownloadTexts.downloading()));
            items.add(UItem.asButton(ID_TOGGLE_ALL, anyLoading ? DownloadTexts.pauseAll() : DownloadTexts.resumeAll()).accent());
            for (MessageObject message : downloading) {
                items.add(FileCell.Factory.of(manager, message, false));
            }
            items.add(UItem.asShadow(null));
        }
        if (!finished.isEmpty()) {
            items.add(UItem.asHeader(DownloadTexts.finished()));
            items.add(UItem.asButton(ID_CLEAR, DownloadTexts.clearList()).accent());
            for (MessageObject message : finished) {
                items.add(FileCell.Factory.of(manager, message, true));
            }
            items.add(UItem.asShadow(null));
        }
        if (downloading.isEmpty() && finished.isEmpty()) {
            items.add(UItem.asCenterShadow(DownloadTexts.empty()));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (view instanceof FileCell) {
            final FileCell cell = (FileCell) view;
            if (cell.finished) {
                showOptions(cell);
            } else if (manager.isLoading(cell.message)) {
                manager.pause(cell.message);
            } else {
                manager.resume(cell.message);
            }
        } else if (item.id == ID_TOGGLE_ALL) {
            if (anyLoading) {
                manager.pauseAll();
            } else {
                manager.resumeAll();
            }
        } else if (item.id == ID_CLEAR) {
            manager.clearFinished();
        }
        updateList();
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (view instanceof FileCell) {
            showOptions((FileCell) view);
            return true;
        }
        return false;
    }

    private void showOptions(FileCell cell) {
        final MessageObject message = cell.message;
        final boolean finished = cell.finished;
        final boolean loading = manager.isLoading(message);
        final boolean canSave = DownloadPolicy.canSave(message);
        ItemOptions.makeOptions(this, cell)
            .addIf(!finished && loading, R.drawable.msg_cancel, DownloadTexts.pause(), () -> manager.pause(message))
            .addIf(!finished && !loading, R.drawable.msg_download, DownloadTexts.resume(), () -> manager.resume(message))
            .addIf(finished && canSave, R.drawable.msg_openin, DownloadTexts.open(), () -> open(message))
            .addIf(finished, canSave ? R.drawable.msg_gallery : R.drawable.msg_gallery_locked1, DownloadTexts.save(), () -> save(message))
            .add(R.drawable.msg_message, DownloadTexts.showInChat(), () -> presentFragment(ChatActivity.of(message.getDialogId(), message.getId())))
            .add(R.drawable.msg_delete, finished ? DownloadTexts.delete() : DownloadTexts.cancel(), true, () -> {
                manager.delete(message);
                updateList();
            })
            .setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)
            .show();
    }

    /** Opening hands the file to another app, so it follows the same rule as saving. */
    private void open(MessageObject message) {
        if (DownloadPolicy.guard(message) && getParentActivity() != null) {
            AndroidUtilities.openDocument(message, getParentActivity(), this);
        }
    }

    private void save(MessageObject message) {
        if (!DownloadPolicy.guard(message) || getParentActivity() == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE)
            && getParentActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            getParentActivity().requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return;
        }
        final ArrayList<MessageObject> messages = new ArrayList<>();
        messages.add(message);
        MediaController.saveFilesFromMessages(getParentActivity(), getAccountInstance(), messages, count -> {
            if (count > 0 && getParentActivity() != null) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download, DownloadTexts.saved()).show();
            }
        });
    }

    private static String formatSpeed(long bytesPerSecond) {
        return AndroidUtilities.formatFileSize(bytesPerSecond) + "/s";
    }

    private static class FileCell extends FrameLayout {

        private final TextView nameView;
        private final TextView statusView;
        private final LineProgressView progressView;

        private DownloadManager manager;
        private MessageObject message;
        private boolean finished;

        FileCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            final int gravity = LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;

            nameView = new TextView(context);
            nameView.setTextSize(16);
            nameView.setSingleLine(true);
            nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            nameView.setGravity(gravity);
            ThemeBind.textColor(nameView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            addView(nameView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 21, 9, 21, 0));

            statusView = new TextView(context);
            statusView.setTextSize(13);
            statusView.setSingleLine(true);
            statusView.setEllipsize(TextUtils.TruncateAt.END);
            statusView.setGravity(gravity);
            ThemeBind.textColor(statusView, Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider);
            addView(statusView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 21, 33, 21, 0));

            progressView = new LineProgressView(context);
            progressView.setProgressColor(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
            progressView.setBackColor(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));
            addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 3, Gravity.BOTTOM, 21, 0, 21, 6));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(66), MeasureSpec.EXACTLY));
        }

        void set(DownloadManager manager, MessageObject message, boolean finished) {
            this.manager = manager;
            this.message = message;
            this.finished = finished;
            final String name = message.getDocumentName();
            nameView.setText(TextUtils.isEmpty(name) ? DownloadTexts.file() : name);
            refresh(false);
        }

        void refresh(boolean animated) {
            final DownloadManager.State state = manager.state(message, finished);
            final long total = message.getSize();
            final long loaded = manager.loadedBytes(message);
            final String size = AndroidUtilities.formatFileSize(total);
            final String progress = loaded >= 0 ? AndroidUtilities.formatFileSize(loaded) + " / " + size : size;
            final String status;
            switch (state) {
                case ACTIVE: {
                    final long seconds = manager.secondsLeft(message);
                    status = progress + " · " + formatSpeed(manager.speed(message))
                        + (seconds >= 0 ? " · " + DownloadTexts.left(AndroidUtilities.formatShortDuration((int) Math.min(seconds, Integer.MAX_VALUE))) : "");
                    break;
                }
                case WAITING:
                    status = progress + " · " + DownloadTexts.waiting();
                    break;
                case PAUSED:
                    status = progress + " · " + DownloadTexts.paused();
                    break;
                default:
                    status = size;
            }
            if (!TextUtils.equals(statusView.getText(), status)) {
                statusView.setText(status);
            }
            progressView.setVisibility(finished ? GONE : VISIBLE);
            if (!finished) {
                progressView.setProgress(total > 0 && loaded > 0 ? Math.min(1f, loaded / (float) total) : 0f, animated);
            }
        }

        static class Factory extends UItem.UItemFactory<FileCell> {
            static { setup(new Factory()); }

            @Override
            public FileCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new FileCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((FileCell) view).set((DownloadManager) item.object2, (MessageObject) item.object, item.checked);
            }

            static UItem of(DownloadManager manager, MessageObject message, boolean finished) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.object = message;
                item.object2 = manager;
                item.checked = finished;
                item.longValue = message.getDocument().id;
                return item;
            }

            @Override
            public boolean equals(UItem a, UItem b) {
                return a.longValue == b.longValue && a.checked == b.checked;
            }

            @Override
            public boolean contentsEquals(UItem a, UItem b) {
                return a.object == b.object;
            }
        }
    }
}
