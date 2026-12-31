package org.alireza.tools;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Shot": a preview of the messages as one picture, switches for its parts, and buttons to save it to the gallery or
 * to copy it. The picture is 4K wide; a very long one gets narrower to fit into the memory.
 */
final class ShotSheet extends BottomSheet {

    /** Pictures that are not here after this many milliseconds stay as they are on the screen. */
    private static final long LOAD_TIMEOUT = 6000;
    private static final long LOAD_CHECK = 100;

    private final ChatActivity fragment;
    private final List<MessageObject> messages;
    private final ShotView.Options options = new ShotView.Options();
    private final ShotWallpaper wallpaper;
    private final ShotImages images = new ShotImages();
    private final ShotView view;
    private final ButtonWithCounterView saveButton;
    private final ButtonWithCounterView copyButton;
    private boolean busy;

    private interface Result {
        void run(File file);
    }

    ShotSheet(ChatActivity fragment, ArrayList<MessageObject> messages) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        this.fragment = fragment;
        this.messages = messages;
        Collections.sort(messages, ShotSheet::compare);
        final Context context = getContext();
        wallpaper = new ShotWallpaper(fragment);
        view = new ShotView(fragment, messages, wallpaper, options);

        final ScrollView scroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec((int) (AndroidUtilities.displaySize.y * 0.45f), MeasureSpec.AT_MOST));
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                // Otherwise the sheet closes when the preview is scrolled back up.
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && (canScrollVertically(1) || canScrollVertically(-1))) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return super.dispatchTouchEvent(event);
            }
        };
        scroll.setClipToPadding(true);
        scroll.addView(new Preview(context, view, Math.max(1, fragment.getChatListView().getMeasuredWidth())));

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final TextCheckCell[] date = new TextCheckCell[1];
        if (ShotView.canHaveMenu(messages)) {
            addSwitch(content, Texts.pick("iPhone menu", "منوی آیفون"), false, true, checked -> {
                options.menu = checked;
                // There is no date over a held message.
                date[0].setEnabled(!checked, null);
                view.rebuild();
            });
        }
        addSwitch(content, Texts.pick("Background", "پس‌زمینه"), true, true, checked -> {
            options.background = checked;
            view.invalidate();
        });
        date[0] = addSwitch(content, Texts.pick("Date", "تاریخ"), true, true, checked -> {
            options.date = checked;
            view.rebuild();
        });
        addSwitch(content, Texts.pick("Reactions", "ری‌اکشن‌ها"), true, true, checked -> {
            options.reactions = checked;
            view.rebuild();
        });
        addSwitch(content, Texts.pick("Badge next to the name", "نشان کنار اسم"), true, false, checked -> {
            options.badge = checked;
            view.rebuild();
        });

        final LinearLayout buttons = new LinearLayout(context);
        copyButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        copyButton.setText(LocaleController.getString(R.string.Copy), false);
        copyButton.setOnClickListener(v -> export(copyButton, this::copy));
        buttons.addView(copyButton, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 8, 0));
        saveButton = new ButtonWithCounterView(context, true, resourcesProvider).setRound();
        saveButton.setText(LocaleController.getString(R.string.Save), false);
        saveButton.setOnClickListener(v -> {
            if (ShotFile.canWrite(fragment.getParentActivity())) {
                export(saveButton, this::save);
            }
        });
        buttons.addView(saveButton, LayoutHelper.createLinear(0, 48, 1f));
        content.addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 12));

        setTitle(MessageShot.title(), true);
        setCustomView(content);
        fixNavigationBar();
    }

    /** The oldest first. A message that is still being sent has a negative id, which gets smaller with every new one. */
    private static int compare(MessageObject a, MessageObject b) {
        if (a.messageOwner.date != b.messageOwner.date) {
            return Integer.compare(a.messageOwner.date, b.messageOwner.date);
        }
        if ((a.getId() < 0) != (b.getId() < 0)) {
            return a.getId() < 0 ? 1 : -1;
        }
        return a.getId() < 0 ? Integer.compare(b.getId(), a.getId()) : Integer.compare(a.getId(), b.getId());
    }

    private TextCheckCell addSwitch(LinearLayout parent, String text, boolean on, boolean divider, Utilities.Callback<Boolean> onChange) {
        final TextCheckCell cell = new TextCheckCell(getContext(), resourcesProvider);
        cell.setTextAndCheck(text, on, divider);
        cell.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), 2));
        cell.setOnClickListener(v -> {
            if (!busy) {
                cell.setChecked(!cell.isChecked());
                onChange.run(cell.isChecked());
            }
        });
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));
        return cell;
    }

    /** Lays the messages out as wide as in the chat, and scales them to the width of the sheet. */
    private static final class Preview extends FrameLayout {

        private final View content;
        private final int contentWidth;

        Preview(Context context, View content, int contentWidth) {
            super(context);
            this.content = content;
            this.contentWidth = contentWidth;
            content.setPivotX(0);
            content.setPivotY(0);
            addView(content, new FrameLayout.LayoutParams(contentWidth, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            content.measure(MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            final float scale = width / (float) contentWidth;
            content.setScaleX(scale);
            content.setScaleY(scale);
            setMeasuredDimension(width, (int) Math.ceil(content.getMeasuredHeight() * scale));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        }
    }

    @Override
    public void dismissInternal() {
        images.restore();
        super.dismissInternal();
    }

    /* The picture */

    /** True while all of the messages may still be saved; otherwise closes the sheet. */
    private boolean check() {
        for (MessageObject message : messages) {
            if (!MessageShot.canShoot(message)) {
                dismiss();
                ContentAccess.guard(message);
                return false;
            }
        }
        return true;
    }

    private void export(ButtonWithCounterView button, Result result) {
        if (busy || view.getWidth() <= 0 || view.getHeight() <= 0 || !check()) {
            return;
        }
        final float scale = ShotFile.scale(view.getWidth(), view.getHeight());
        if (scale < 1f) {
            // Would be worse than a screenshot.
            showError(tooLarge());
            return;
        }
        setBusy(button, true);
        final boolean[] patternReady = new boolean[1];
        wallpaper.loadLargePattern(Math.round(view.getWidth() * scale), () -> patternReady[0] = true);
        images.sharpen(view, scale);
        waitForImages(SystemClock.elapsedRealtime() + LOAD_TIMEOUT, patternReady, () -> {
            if (!isShowing() || !check()) {
                return;
            }
            final Bitmap bitmap = render(scale);
            if (bitmap == null) {
                setBusy(button, false);
                showError(tooLarge());
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                final File file = ShotFile.write(bitmap);
                bitmap.recycle();
                AndroidUtilities.runOnUIThread(() -> {
                    setBusy(button, false);
                    if (!isShowing()) {
                        return;
                    }
                    if (file == null) {
                        showError(ShotFile.failed());
                    } else {
                        result.run(file);
                    }
                });
            });
        });
    }

    private void waitForImages(long deadline, boolean[] patternReady, Runnable done) {
        if (!isShowing()) {
            return;
        }
        if ((!patternReady[0] || images.isLoading()) && SystemClock.elapsedRealtime() < deadline) {
            AndroidUtilities.runOnUIThread(() -> waitForImages(deadline, patternReady, done), LOAD_CHECK);
        } else {
            done.run();
        }
    }

    /** Smaller when there is not enough memory after all, null when it is not even enough for the size of the screen. */
    private Bitmap render(float scale) {
        images.finishFades();
        for (float size = scale; size >= 1f; size *= 0.7f) {
            Bitmap bitmap = null;
            try {
                bitmap = Bitmap.createBitmap(Math.round(view.getWidth() * size), Math.max(1, Math.round(view.getHeight() * size)), Bitmap.Config.ARGB_8888);
                view.render(bitmap, size);
                return bitmap;
            } catch (OutOfMemoryError e) {
                FileLog.e(e);
                if (bitmap != null) {
                    bitmap.recycle();
                }
            } catch (Exception e) {
                FileLog.e(e);
                if (bitmap != null) {
                    bitmap.recycle();
                }
                return null;
            }
        }
        return null;
    }

    private void save(File file) {
        if (ShotFile.save(fragment, file)) {
            dismiss();
        } else {
            showError(ShotFile.failed());
        }
    }

    private void copy(File file) {
        try {
            final Uri uri = FileProvider.getUriForFile(getContext(), ApplicationLoader.getApplicationId() + ".provider", file);
            final ClipboardManager clipboard = (ClipboardManager) ApplicationLoader.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newUri(ApplicationLoader.applicationContext.getContentResolver(), "Shot", uri));
        } catch (Exception e) {
            FileLog.e(e);
            showError(ShotFile.failed());
            return;
        }
        dismiss();
        BulletinFactory.of(fragment).createCopyBulletin(Texts.pick("Image copied to clipboard.", "عکس کپی شد.")).show();
    }

    private void setBusy(ButtonWithCounterView button, boolean value) {
        busy = value;
        button.setLoading(value);
    }

    private void showError(String text) {
        BulletinFactory.of(getContainer(), resourcesProvider).createErrorBulletin(text).show();
    }

    private static String tooLarge() {
        return Texts.pick("Too many messages for one image, please select fewer.", "پیام‌ها برای یک عکس زیادند، کمتر انتخاب کن.");
    }
}
