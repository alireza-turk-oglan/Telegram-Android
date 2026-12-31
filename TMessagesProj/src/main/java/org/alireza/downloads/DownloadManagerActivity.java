package org.alireza.downloads;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.os.Build;
import android.text.BidiFormatter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.alireza.tools.ContentAccess;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LineProgressView;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** The download manager screen. Lists and actions live in {@link DownloadManager}, permissions in {@link ContentAccess}. */
public class DownloadManagerActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final long REFRESH_MS = 1000;

    private DownloadManager manager;
    private DownloadFilterBar filterBar;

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
    public View createView(Context context) {
        final View view = super.createView(context);
        filterBar = new DownloadFilterBar(context, this::updateList, this::chooseType, this::chooseChat);
        contentView.addView(filterBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, DownloadFilterBar.HEIGHT_DP, Gravity.TOP));
        ((FrameLayout.LayoutParams) listView.getLayoutParams()).topMargin = AndroidUtilities.dp(DownloadFilterBar.HEIGHT_DP);
        final ActionBarMenuItem menu = actionBar.createMenu().addItem(1, R.drawable.ic_ab_other);
        menu.setOnClickListener(v -> showMenu(menu));
        listView.adapter.update(false);
        return view;
    }

    private void showMenu(View anchor) {
        boolean loading = false;
        boolean paused = false;
        for (MessageObject message : manager.downloading()) {
            if (manager.isLoading(message)) {
                loading = true;
            } else {
                paused = true;
            }
        }
        ItemOptions.makeOptions(this, anchor)
            .addIf(loading, R.drawable.downloads_pause, DownloadTexts.pauseAll(), () -> {
                manager.pauseAll();
                updateList();
            })
            .addIf(paused, R.drawable.downloads_resume, DownloadTexts.resumeAll(), () -> {
                manager.resumeAll();
                updateList();
            })
            .add(R.drawable.msg_download, DownloadTexts.parallel(), () -> showParallel(anchor))
            .add(R.drawable.downloads_folder, DownloadTexts.openFolder(), () -> DownloadExporter.openFolder(getParentActivity()))
            .addIf(!manager.finished().isEmpty(), R.drawable.msg_delete, DownloadTexts.clearList(), () -> {
                manager.clearFinished();
                updateList();
            })
            .show();
    }

    private void showParallel(View anchor) {
        final ItemOptions options = ItemOptions.makeOptions(this, anchor);
        for (int value : DownloadManager.PARALLEL) {
            options.addChecked(value == DownloadManager.getParallel(), value == 0 ? DownloadTexts.auto() : Integer.toString(value),
                () -> DownloadManager.setParallel(value));
        }
        options.addGap();
        options.addText(DownloadTexts.parallelInfo(), 13);
        options.show();
    }

    private void chooseType(View anchor) {
        final ItemOptions options = ItemOptions.makeOptions(this, anchor);
        for (FileType type : FileType.values()) {
            options.addChecked(type == filterBar.type, DownloadTexts.type(type), () -> filterBar.setType(type));
        }
        options.show();
    }

    /** Offers only the chats that have a file in the list. */
    private void chooseChat(View anchor) {
        final LinkedHashSet<Long> chats = new LinkedHashSet<>();
        for (MessageObject message : manager.downloading()) {
            chats.add(message.getDialogId());
        }
        for (MessageObject message : manager.finished()) {
            chats.add(message.getDialogId());
        }
        final ItemOptions options = ItemOptions.makeOptions(this, anchor).setMaxHeight(AndroidUtilities.dp(400));
        options.addChecked(filterBar.chat == 0, DownloadTexts.tabAll(), () -> filterBar.setChat(0, null));
        for (long chat : chats) {
            final String name = DialogObject.getName(currentAccount, chat);
            options.addChecked(filterBar.chat == chat, name, () -> filterBar.setChat(chat, name));
        }
        options.show();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (filterBar == null) {
            return;
        }
        final List<MessageObject> downloading = manager.downloading();
        final List<MessageObject> finished = manager.finished();
        if (filterBar.tab != DownloadFilterBar.TAB_DOWNLOADED) {
            addFiles(items, downloading, false);
        }
        if (filterBar.tab != DownloadFilterBar.TAB_QUEUE) {
            addFiles(items, finished, true);
        }
        if (items.isEmpty()) {
            items.add(UItem.asCenterShadow(downloading.isEmpty() && finished.isEmpty() ? DownloadTexts.empty() : DownloadTexts.nothingHere()));
        }
    }

    private void addFiles(ArrayList<UItem> items, List<MessageObject> messages, boolean finished) {
        for (MessageObject message : messages) {
            if (filterBar.accepts(message)) {
                items.add(FileCell.Factory.of(this, message, finished));
            }
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (!(view instanceof FileCell)) {
            return;
        }
        final FileCell cell = (FileCell) view;
        if (cell.finished) {
            open(cell.message);
        } else {
            toggle(cell.message);
        }
    }

    private void toggle(MessageObject message) {
        if (manager.isLoading(message)) {
            manager.pause(message);
        } else {
            manager.resume(message);
        }
        updateList();
    }

    private void delete(MessageObject message) {
        manager.delete(message);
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
        final boolean canSave = ContentAccess.isAllowed(message);
        ItemOptions.makeOptions(this, cell)
            .addIf(!finished && loading, R.drawable.msg_cancel, DownloadTexts.pause(), () -> manager.pause(message))
            .addIf(!finished && !loading, R.drawable.msg_download, DownloadTexts.resume(), () -> manager.resume(message))
            .addIf(finished && canSave, R.drawable.msg_openin, DownloadTexts.open(), () -> open(message))
            .addIf(finished, canSave ? R.drawable.msg_gallery : R.drawable.msg_gallery_locked1, DownloadTexts.save(), () -> save(message))
            .add(R.drawable.msg_message, DownloadTexts.showInChat(), () -> presentFragment(ChatActivity.of(message.getDialogId(), message.getId())))
            .add(R.drawable.msg_delete, finished ? DownloadTexts.delete() : DownloadTexts.cancel(), true, () -> delete(message))
            .setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)
            .show();
    }

    /** Opening hands the file to another app, so it follows the same rule as saving. */
    private void open(MessageObject message) {
        if (ContentAccess.guard(message) && getParentActivity() != null) {
            AndroidUtilities.openDocument(message, getParentActivity(), this);
        }
    }

    /** Shows the file's folder, and copies the file there first when it is not there yet. */
    private void openFolder(MessageObject message) {
        if (getParentActivity() == null || needsPermission()) {
            return;
        }
        DownloadExporter.export(message, error -> {
            if (error == null) {
                DownloadExporter.openFolder(getParentActivity());
            } else if (getParentActivity() != null) {
                BulletinFactory.of(this).createErrorBulletin(error).show();
            }
        });
    }

    private boolean needsPermission() {
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE)
            && getParentActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            getParentActivity().requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return true;
        }
        return false;
    }

    private void save(MessageObject message) {
        if (!ContentAccess.guard(message) || getParentActivity() == null || needsPermission()) {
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

        private static final int THUMB_DP = 42;

        private final BackupImageView thumbView;
        private final ImageView fileIcon;
        private final TextView nameView;
        private final TextView statusView;
        private final LineProgressView progressView;
        /** Finished file: view and folder. File in the queue: pause or resume, and cancel. */
        private final ImageView firstButton;
        private final ImageView secondButton;

        private DownloadManagerActivity screen;
        private MessageObject message;
        private boolean finished;
        private String origin;

        FileCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            final boolean rtl = LocaleController.isRTL;
            final int start = rtl ? Gravity.RIGHT : Gravity.LEFT;
            final int end = rtl ? Gravity.LEFT : Gravity.RIGHT;

            fileIcon = icon(context, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            fileIcon.setImageResource(R.drawable.downloads_file);
            fileIcon.setBackground(Theme.createCircleDrawable(AndroidUtilities.dp(THUMB_DP), Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider)));
            addView(fileIcon, LayoutHelper.createFrame(THUMB_DP, THUMB_DP, start | Gravity.CENTER_VERTICAL, 16, 0, 16, 0));

            // Above the icon, which stays visible until a picture is found.
            thumbView = new BackupImageView(context);
            thumbView.setRoundRadius(AndroidUtilities.dp(6));
            addView(thumbView, LayoutHelper.createFrame(THUMB_DP, THUMB_DP, start | Gravity.CENTER_VERTICAL, 16, 0, 16, 0));

            final int textLeft = rtl ? 100 : 70;
            final int textRight = rtl ? 70 : 100;
            nameView = new TextView(context);
            nameView.setTextSize(15);
            nameView.setTypeface(AndroidUtilities.bold());
            nameView.setSingleLine(true);
            nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            nameView.setGravity(start);
            ThemeBind.textColor(nameView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            addView(nameView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, textLeft, 10, textRight, 0));

            statusView = new TextView(context);
            statusView.setTextSize(13);
            statusView.setSingleLine(true);
            statusView.setEllipsize(TextUtils.TruncateAt.END);
            statusView.setGravity(start);
            statusView.setTextDirection(rtl ? TEXT_DIRECTION_RTL : TEXT_DIRECTION_LTR);
            ThemeBind.textColor(statusView, Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider);
            addView(statusView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, textLeft, 33, textRight, 0));

            progressView = new LineProgressView(context);
            progressView.setProgressColor(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
            progressView.setBackColor(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));
            addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 3, Gravity.BOTTOM, textLeft, 0, textRight, 4));

            firstButton = icon(context, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            firstButton.setOnClickListener(v -> {
                if (finished) {
                    screen.open(message);
                } else {
                    screen.toggle(message);
                }
            });
            addView(firstButton, LayoutHelper.createFrame(44, 44, end | Gravity.CENTER_VERTICAL, 50, 0, 50, 0));

            secondButton = icon(context, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            secondButton.setOnClickListener(v -> {
                if (finished) {
                    screen.openFolder(message);
                } else {
                    screen.delete(message);
                }
            });
            addView(secondButton, LayoutHelper.createFrame(44, 44, end | Gravity.CENTER_VERTICAL, 6, 0, 6, 0));
            for (ImageView button : new ImageView[]{firstButton, secondButton}) {
                button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), 1));
            }
        }

        private static ImageView icon(Context context, int colorKey, Theme.ResourcesProvider resourcesProvider) {
            final ImageView view = new ImageView(context);
            view.setScaleType(ImageView.ScaleType.CENTER);
            view.setColorFilter(new PorterDuffColorFilter(Theme.getColor(colorKey, resourcesProvider), PorterDuff.Mode.SRC_IN));
            return view;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(62), MeasureSpec.EXACTLY));
        }

        void set(DownloadManagerActivity screen, MessageObject message, boolean finished) {
            this.screen = screen;
            this.message = message;
            this.finished = finished;
            final String name = message.getDocumentName();
            nameView.setText(TextUtils.isEmpty(name) ? DownloadTexts.file() : name);
            origin = " • " + LocaleController.formatDateTime(message.messageOwner.date, false) + " • "
                + BidiFormatter.getInstance(LocaleController.isRTL).unicodeWrap(DialogObject.getName(message.currentAccount, message.getDialogId()));
            setThumb();
            secondButton.setImageResource(finished ? R.drawable.downloads_folder : R.drawable.downloads_cancel);
            secondButton.setContentDescription(finished ? DownloadTexts.openFolder() : DownloadTexts.cancel());
            refresh(false);
        }

        /** The picture that came with the file, or else one made from the file itself; the icon when there is none. */
        private void setThumb() {
            final TLRPC.Document document = message.getDocument();
            final TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 320);
            final boolean hasThumb = thumb != null && !(thumb instanceof TLRPC.TL_photoSizeEmpty);
            final ImageLocation location = hasThumb ? ImageLocation.getForDocument(thumb, document) : ImageLocation.getForPath(ownPicture());
            fileIcon.setVisibility(hasThumb ? GONE : VISIBLE);
            if (location != null) {
                thumbView.setImage(location, "42_42", null, null, message.strippedThumb, null, null, 1, message);
            } else {
                thumbView.setImageDrawable(message.strippedThumb);
            }
        }

        private String ownPicture() {
            final FileType type = FileType.of(message);
            if (type == FileType.MUSIC) {
                return message.getArtworkUrl(true);
            }
            if (!finished || type == FileType.FILE) {
                return null;
            }
            final File file = DownloadExporter.fileOf(message);
            return file == null ? null : type == FileType.VIDEO ? "vthumb://0:" + file.getPath() : file.getPath();
        }

        void refresh(boolean animated) {
            final DownloadManager manager = screen.manager;
            final long total = message.getSize();
            final long loaded = manager.loadedBytes(message);
            final String size = AndroidUtilities.formatFileSize(total);
            final String progress = loaded >= 0 ? AndroidUtilities.formatFileSize(loaded) + " / " + size : size;
            final String status;
            switch (manager.state(message, finished)) {
                case ACTIVE: {
                    final long seconds = manager.secondsLeft(message);
                    status = wrap(progress) + " • " + wrap(formatSpeed(manager.speed(message)))
                        + (seconds >= 0 ? " • " + DownloadTexts.left(AndroidUtilities.formatShortDuration((int) Math.min(seconds, Integer.MAX_VALUE))) : "");
                    break;
                }
                case WAITING:
                    status = wrap(progress) + " • " + DownloadTexts.waiting();
                    break;
                case PAUSED:
                    status = wrap(progress) + " • " + DownloadTexts.paused();
                    break;
                default:
                    status = wrap(size) + origin;
            }
            if (!TextUtils.equals(statusView.getText(), status)) {
                statusView.setText(status);
            }
            final boolean loading = !finished && manager.isLoading(message);
            firstButton.setImageResource(finished ? R.drawable.downloads_view : loading ? R.drawable.downloads_pause : R.drawable.downloads_resume);
            firstButton.setContentDescription(finished ? DownloadTexts.open() : loading ? DownloadTexts.pause() : DownloadTexts.resume());
            progressView.setVisibility(finished ? GONE : VISIBLE);
            if (!finished) {
                progressView.setProgress(total > 0 && loaded > 0 ? Math.min(1f, loaded / (float) total) : 0f, animated);
            }
        }

        /** Keeps "5.0 MB / 9 MB" in one piece inside a right-to-left line. */
        private static String wrap(String text) {
            return BidiFormatter.getInstance(LocaleController.isRTL).unicodeWrap(text);
        }

        static class Factory extends UItem.UItemFactory<FileCell> {
            static { setup(new Factory()); }

            @Override
            public FileCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new FileCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((FileCell) view).set((DownloadManagerActivity) item.object2, (MessageObject) item.object, item.checked);
            }

            static UItem of(DownloadManagerActivity screen, MessageObject message, boolean finished) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.object = message;
                item.object2 = screen;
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
