package org.alireza.tools;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.TextSelectionHelper;

/**
 * The iPhone-like menu that a hold on a message opens: the chat is blurred, the message stays sharp with the menu under
 * it, and a part of its text can be selected there. One object lives as long as one open menu.
 * The items, and what they do, are those of the normal menu.
 */
public final class MessageMenu {

    /** "Select" in both menus: starts choosing several messages. */
    public static final int OPTION_SELECT = 2005;

    private final ChatMessageCell cell;
    private final ViewGroup list;
    private final View content;
    private final TextSelectionHelper.ChatListTextSelectionHelper selection;
    private final View overlay;
    private final boolean canSelectText;

    /** How far the message moves so that the menu fits under it. */
    private int shift;
    private int popupX, popupY, maxHeight;

    // Bounds of the message, or of its whole album, in the chat.
    private int left, top, right, bottom;

    public MessageMenu(ChatMessageCell cell, ViewGroup list, View content, TextSelectionHelper.ChatListTextSelectionHelper selection) {
        this.cell = cell;
        this.list = list;
        this.content = content;
        this.selection = selection;
        this.overlay = selection.getOverlayView(content.getContext());
        this.canSelectText = ContentAccess.isAllowed(cell.getMessageObject());
        measureMessage();
        // Parts of a long text that the input field covered may move into view.
        cell.setFullyDraw(true);
    }

    public static CharSequence selectTitle() {
        return Texts.pick("Select", "انتخاب");
    }

    private void measureMessage() {
        final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
        left = top = Integer.MAX_VALUE;
        right = bottom = Integer.MIN_VALUE;
        for (int i = 0; i < list.getChildCount(); i++) {
            final View child = list.getChildAt(i);
            if (child != cell && (group == null || !(child instanceof ChatMessageCell) || ((ChatMessageCell) child).getCurrentMessagesGroup() != group)) {
                continue;
            }
            final ChatMessageCell part = (ChatMessageCell) child;
            final int x = (int) (list.getLeft() + part.getX());
            final int y = (int) (list.getY() + part.getY());
            left = Math.min(left, x + part.getBackgroundDrawableLeft());
            right = Math.max(right, x + part.getBackgroundDrawableRight());
            top = Math.min(top, y + part.getPaddingTop());
            bottom = Math.max(bottom, y + part.getMeasuredHeight());
        }
    }

    /** Puts the menu under the message, on its side. A message that is too tall stays, and the menu covers its end. */
    public void place(int menuWidth, int menuHeight, int screenHeight) {
        final int gap = AndroidUtilities.dp(8);
        final int minTop = AndroidUtilities.statusBarHeight + gap;
        final int maxBottom = screenHeight - AndroidUtilities.navigationBarHeight - gap;
        final int height = Math.min(menuHeight, maxBottom - minTop);

        final int needed = maxBottom - height - bottom;
        if (needed < 0) {
            shift = Math.max(needed, Math.min(0, minTop - top));
        } else if (bottom - top + height <= maxBottom - minTop) {
            shift = Math.min(needed, Math.max(0, minTop - top));
        } else {
            shift = 0;
        }

        // The menu has a transparent edge of 8dp.
        final MessageObject message = cell.getMessageObject();
        final int x = message != null && message.isOutOwner() ? right - menuWidth + gap : left - gap;
        final int edge = AndroidUtilities.dp(6);
        popupX = Math.max(edge, Math.min(x, content.getMeasuredWidth() - edge - menuWidth));
        popupY = Math.max(minTop, Math.min(bottom + shift - AndroidUtilities.dp(4), maxBottom - height));
        maxHeight = maxBottom - popupY;
        // The handles, the magnifier and the "Copy" bar all follow this view.
        overlay.setTranslationY(shift);
    }

    public int getPopupX() {
        return popupX;
    }

    public int getPopupY() {
        return popupY;
    }

    public int getMaxHeight() {
        return maxHeight;
    }

    public float getShift(float progress) {
        return shift * progress;
    }

    /** The message is over the blurred bars, so it is cut at the edges of the screen and not at those of the list. */
    public float clipTop(float listTop, float progress) {
        return AndroidUtilities.lerp(listTop, Math.min(listTop, AndroidUtilities.statusBarHeight), progress) - getShift(progress);
    }

    public float clipBottom(float listBottom, float progress) {
        return AndroidUtilities.lerp(listBottom, (float) content.getMeasuredHeight(), progress) - getShift(progress);
    }

    /** The menu's window is closing: nothing stays selected. The message moves back with the blur. */
    public void onMenuClosed() {
        selection.cancelTextSelectionRunnable();
        if (selection.isInSelectionMode()) {
            selection.clear(true);
        }
        overlay.setTranslationY(0);
    }

    /** The blur is gone. */
    public void onHidden() {
        onMenuClosed();
        cell.setFullyDraw(false);
    }

    /**
     * The menu's window gets the touches of the whole screen. Those on the text of the message select a word, on a tap
     * or a hold, and move the handles; the others close the menu.
     */
    public View.OnTouchListener touchListener(Runnable close) {
        return new View.OnTouchListener() {

            private final int[] location = new int[2];
            private boolean outside;
            private boolean onText;

            @Override
            public boolean onTouch(View window, MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    outside = event.getX() < 0 || event.getY() < 0 || event.getX() >= window.getWidth() || event.getY() >= window.getHeight();
                    onText = false;
                }
                if (!outside) {
                    return false;
                }

                window.getLocationOnScreen(location);
                float x = location[0] + event.getX(), y = location[1] + event.getY();
                content.getLocationOnScreen(location);
                x -= location[0];
                y -= location[1];

                if (selection.isInSelectionMode() && (action == MotionEvent.ACTION_DOWN || selection.isTouched())) {
                    final boolean handled = send(event, x - overlay.getX(), y - overlay.getY(), overlay::onTouchEvent);
                    content.invalidate();
                    if (handled || action != MotionEvent.ACTION_DOWN) {
                        return true;
                    }
                }

                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        onText = canSelectText && isInsideMessage(x, y) && sendToText(event, x, y);
                        if (!onText) {
                            close.run();
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        onText = onText && sendToText(event, x, y);
                        break;
                    case MotionEvent.ACTION_UP:
                        if (onText) {
                            sendToText(event, x, y);
                            selection.selectWordNow();
                            content.invalidate();
                        }
                        onText = false;
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        if (onText) {
                            sendToText(event, x, y);
                        }
                        onText = false;
                        break;
                }
                return true;
            }

            private boolean sendToText(MotionEvent event, float x, float y) {
                return send(event, x - list.getLeft() - cell.getX(), y - shift - list.getY() - cell.getY(), cell::onMenuTextTouch);
            }

            private boolean send(MotionEvent event, float x, float y, Touch target) {
                final MotionEvent copy = MotionEvent.obtain(event);
                copy.offsetLocation(x - event.getX(), y - event.getY());
                final boolean handled = target.onTouch(copy);
                copy.recycle();
                return handled;
            }
        };
    }

    private interface Touch {
        boolean onTouch(MotionEvent event);
    }

    private boolean isInsideMessage(float x, float y) {
        return x >= left && x <= right && y >= top + shift && y <= bottom + shift;
    }

    /** The icon goes to the end of the row, as on an iPhone, "Delete" is red, and a thin line parts the rows. */
    public static void styleItem(ActionBarMenuSubItem item, boolean red, boolean line, Theme.ResourcesProvider colors) {
        final boolean rtl = LocaleController.isRTL;
        final int space = AndroidUtilities.dp(43);

        final FrameLayout.LayoutParams icon = (FrameLayout.LayoutParams) item.imageView.getLayoutParams();
        icon.gravity = Gravity.CENTER_VERTICAL | (rtl ? Gravity.LEFT : Gravity.RIGHT);
        item.imageView.setLayoutParams(icon);
        item.textView.setPadding(rtl ? space : 0, 0, rtl ? 0 : space, 0);
        if (item.subtextView != null) {
            item.subtextView.setPadding(rtl ? space : 0, 0, rtl ? 0 : space, 0);
        }
        if (red) {
            item.setColorKeys(Theme.key_text_RedRegular, Theme.key_text_RedRegular);
        }
        if (line) {
            item.setForeground(new Line(Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, colors), 0.12f)));
        }
    }

    private static final class Line extends Drawable {

        private final Paint paint = new Paint();

        Line(int color) {
            paint.setColor(color);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawRect(getBounds().left, getBounds().bottom - 1, getBounds().right, getBounds().bottom, paint);
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
