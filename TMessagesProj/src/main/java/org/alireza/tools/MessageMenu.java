package org.alireza.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.alireza.downloads.DownloadMenu;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.TextSelectionHelper;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatScrimPopupContainerLayout;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;

import java.util.ArrayList;
import java.util.List;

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
    /** How far it has been dragged down from there, and how far it can be. */
    private float scroll;
    private int maxScroll;
    private int popupX, popupY, maxHeight;

    private ChatScrimPopupContainerLayout window;
    @Nullable
    private View reactions;
    private boolean reactionsHidden;

    // Bounds of the message, or of its whole album, in the chat.
    private final int left, top, right, bottom;
    private final List<ChatMessageCell> cells;

    public MessageMenu(ChatMessageCell cell, ViewGroup list, View content, TextSelectionHelper.ChatListTextSelectionHelper selection) {
        this.cell = cell;
        this.list = list;
        this.content = content;
        this.selection = selection;
        this.overlay = selection.getOverlayView(content.getContext());
        this.canSelectText = ContentAccess.isAllowed(cell.getMessageObject());
        this.cells = cellsOf(cell, list);
        final Rect bounds = boundsOf(cells, list);
        left = bounds.left;
        top = bounds.top;
        right = bounds.right;
        bottom = bounds.bottom;
        // Parts of a long text that the input field covered may move into view. An album has its caption in another cell.
        for (ChatMessageCell part : cells) {
            part.setFullyDraw(true);
        }
    }

    /** An album is selected as a whole. */
    public static CharSequence selectTitle(int count) {
        return count > 1 ? Texts.pick("Select All " + count + " Items", "انتخاب هر " + count + " مورد") : Texts.pick("Select", "انتخاب");
    }

    /** The cells of the message, or of its whole album, that are in the chat now. */
    private static List<ChatMessageCell> cellsOf(ChatMessageCell cell, ViewGroup list) {
        final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
        final List<ChatMessageCell> cells = new ArrayList<>();
        cells.add(cell);
        for (int i = 0; group != null && i < list.getChildCount(); i++) {
            final View child = list.getChildAt(i);
            if (child != cell && child instanceof ChatMessageCell && ((ChatMessageCell) child).getCurrentMessagesGroup() == group) {
                cells.add((ChatMessageCell) child);
            }
        }
        return cells;
    }

    private static Rect boundsOf(List<ChatMessageCell> cells, ViewGroup list) {
        final Rect bounds = new Rect(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
        for (ChatMessageCell part : cells) {
            final int x = (int) (list.getLeft() + part.getX());
            final int y = (int) (list.getY() + part.getY());
            bounds.left = Math.min(bounds.left, x + part.getBackgroundDrawableLeft());
            bounds.right = Math.max(bounds.right, x + part.getBackgroundDrawableRight());
            bounds.top = Math.min(bounds.top, y + part.getPaddingTop());
            bounds.bottom = Math.max(bounds.bottom, y + part.getMeasuredHeight() - part.getKeyboardHeight());
        }
        return bounds;
    }

    /** As on an iPhone, the menu is at the side where most of the message is, and the reactions stick out at the other. */
    public static boolean isAtRight(ChatMessageCell cell, ViewGroup list) {
        final Rect bounds = boundsOf(cellsOf(cell, list), list);
        return bounds.centerX() > list.getLeft() + list.getMeasuredWidth() / 2;
    }

    /**
     * Puts the menu under the message and the reactions, if there are any, over it. Both are in one window with the
     * message in the gap between them. When all of it doesn't fit, the reactions cover the start of the message. When
     * the message and the menu alone don't fit either, it opens at the start of the message with the end of the menu
     * off the screen, and a drag moves both: the menu is never on the message.
     */
    public void place(ChatScrimPopupContainerLayout window, View menu, @Nullable View reactions, int screenHeight) {
        this.window = window;
        this.reactions = reactions;

        final int gap = AndroidUtilities.dp(8);
        final int windowTop = AndroidUtilities.statusBarHeight + gap;
        final int maxBottom = screenHeight - AndroidUtilities.navigationBarHeight - gap;
        final int available = maxBottom - windowTop;
        final int messageHeight = bottom - top;

        // The last 22dp of the reactions' view hold their small circles, which are beside the message.
        final int circles = AndroidUtilities.dp(14);
        int menuHeight = window.getMeasuredHeight();
        int header = 0;
        LinearLayout.LayoutParams params = null;
        if (reactions != null) {
            params = (LinearLayout.LayoutParams) reactions.getLayoutParams();
            menuHeight -= reactions.getMeasuredHeight() + params.topMargin + params.bottomMargin;
            header = reactions.getMeasuredHeight() - circles;
        }
        menuHeight = Math.min(menuHeight, available - header);

        // The menu has a transparent edge of 8dp, which is the gap under the message.
        final int free = available - header - messageHeight - menuHeight;
        final int lowest = maxBottom - menuHeight - bottom;
        int opened = 0;
        if (free >= 0) {
            shift = Math.min(lowest, Math.max(0, windowTop + header - top));
            maxScroll = 0;
        } else {
            shift = lowest;
            maxScroll = Math.max(0, windowTop - top - lowest);
            // A part of the menu is always there.
            opened = Math.max(0, menuHeight - AndroidUtilities.dp(190));
        }

        final int edge = AndroidUtilities.dp(6);
        final int screenWidth = content.getMeasuredWidth();
        final int menuWidth = menu.getMeasuredWidth();
        final boolean atRight = (left + right) / 2 > list.getLeft() + list.getMeasuredWidth() / 2;
        final int menuX = Math.max(0, Math.min(atRight ? right - menuWidth + gap : left - gap, screenWidth - menuWidth));
        final int menuY = bottom + shift;

        if (reactions != null) {
            // Their view has 4dp of padding at the side where they stick out.
            final int out = AndroidUtilities.dp(25), padding = AndroidUtilities.dp(4);
            final int width = reactions.getMeasuredWidth();
            final int wanted = atRight ? Math.max(edge, left - out) - padding : Math.min(screenWidth - edge, right + out) + padding - width;
            final int reactionsX = Math.max(0, Math.min(wanted, screenWidth - width));
            // Over a message that is scrolled they are a little lower than its start.
            final int lower = maxScroll > 0 ? Math.max(0, Math.min(menuY - windowTop - header, AndroidUtilities.dp(36))) : 0;
            final int reactionsBottom = Math.max(windowTop + header + lower, top + shift) + circles;
            // A held reaction grows upwards, so there is free space over the reactions when the screen has it.
            final int space = Math.max(0, Math.min(free, AndroidUtilities.dp(50)));

            popupX = Math.min(menuX, reactionsX);
            popupY = reactionsBottom - reactions.getMeasuredHeight() - space;
            params.leftMargin = reactionsX - popupX;
            params.topMargin = space;
            params.bottomMargin = menuY - reactionsBottom;
            reactions.setLayoutParams(params);
            final LinearLayout.LayoutParams menuParams = (LinearLayout.LayoutParams) menu.getLayoutParams();
            menuParams.leftMargin = menuX - popupX;
            menu.setLayoutParams(menuParams);
        } else {
            popupX = menuX;
            popupY = menuY;
        }
        maxHeight = maxBottom - popupY;
        if (maxScroll > 0) {
            // A menu that goes on under the screen is cut at its edge.
            maxHeight += gap;
            window.setMinimumHeight(maxHeight);
        }
        scrollTo(opened);
    }

    private void scrollTo(float value) {
        scroll = Math.max(0, Math.min(value, maxScroll));
        window.setMenuOffset(scroll);
        // The handles, the magnifier and the "Copy" bar all follow this view.
        overlay.setTranslationY(shift + scroll);
        content.invalidate();
    }

    /** Whether a touch is on the menu or the reactions, and not on the message between them or beside them. */
    private boolean isOnMenu(float x, float y) {
        for (int i = 0; i < window.getChildCount(); i++) {
            final View child = window.getChildAt(i);
            // They are also faded out while a second page of the menu is open.
            if (child == reactions && (reactionsHidden || child.getAlpha() < 0.5f)) {
                continue;
            }
            if (x >= child.getX() && x < child.getX() + child.getWidth() && y >= child.getY() && y < child.getY() + child.getHeight()) {
                return true;
            }
        }
        return false;
    }

    /** The reactions would cover the magnifier and the handles, so they go away while text is selected. */
    private void updateReactions() {
        final boolean hide = selection.isInSelectionMode();
        if (reactions != null && reactionsHidden != hide) {
            reactionsHidden = hide;
            reactions.animate().alpha(hide ? 0f : 1f).setDuration(150).start();
        }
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
        return (shift + scroll) * progress;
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
        for (ChatMessageCell part : cells) {
            part.setFullyDraw(false);
        }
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
            private boolean pressed, dragging;
            private float pressedX, pressedY, pressedScroll;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                final boolean handled = handle(view, event);
                updateReactions();
                return handled;
            }

            private boolean handle(View view, MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    outside = !isOnMenu(event.getX(), event.getY());
                    onText = false;
                }
                if (!outside) {
                    return dragMenu(event);
                }

                view.getLocationOnScreen(location);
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
                        dragging = false;
                        pressed = maxScroll > 0 && isInsideMessage(x, y);
                        pressedY = y;
                        pressedScroll = scroll;
                        onText = canSelectText && isInsideMessage(x, y) && sendToText(event, x, y);
                        if (!onText && !pressed) {
                            close.run();
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        onText = onText && sendToText(event, x, y);
                        if (pressed && !dragging && Math.abs(y - pressedY) > AndroidUtilities.touchSlop) {
                            dragging = true;
                            onText = false;
                            selection.cancelTextSelectionRunnable();
                            selection.onParentScrolled();
                        }
                        if (dragging) {
                            scrollTo(pressedScroll + y - pressedY);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (onText) {
                            sendToText(event, x, y);
                            selection.selectWordNow();
                            content.invalidate();
                        } else if (pressed && !dragging) {
                            close.run();
                        }
                        finish();
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        if (onText) {
                            sendToText(event, x, y);
                        }
                        finish();
                        break;
                }
                return true;
            }

            /** The rows get the touch until it turns out to be a drag of the message and the menu. */
            private boolean dragMenu(MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragging = false;
                        pressed = maxScroll > 0 && (reactions == null || event.getY() > reactions.getBottom());
                        pressedX = event.getRawX();
                        pressedY = event.getRawY();
                        pressedScroll = scroll;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        final float dx = event.getRawX() - pressedX, dy = event.getRawY() - pressedY;
                        if (pressed && !dragging && Math.abs(dy) > AndroidUtilities.touchSlop && Math.abs(dy) > Math.abs(dx) && (dy < 0 ? scroll > 0 : scroll < maxScroll)) {
                            dragging = true;
                            selection.onParentScrolled();
                            final MotionEvent cancel = MotionEvent.obtain(event);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            window.dispatchTouchEvent(cancel);
                            cancel.recycle();
                        }
                        if (dragging) {
                            scrollTo(pressedScroll + dy);
                        }
                        return dragging;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        final boolean dragged = dragging;
                        finish();
                        return dragged;
                    default:
                        return dragging;
                }
            }

            private void finish() {
                if (dragging && selection.isInSelectionMode()) {
                    selection.stopScrolling();
                }
                onText = pressed = dragging = false;
            }

            private boolean sendToText(MotionEvent event, float x, float y) {
                return send(event, x - list.getLeft() - cell.getX(), y - shift - scroll - list.getY() - cell.getY(), cell::onMenuTextTouch);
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
        return x >= left && x <= right && y >= top + shift + scroll && y <= bottom + shift + scroll;
    }

    /** The shape of an iPhone's menu, in dp. */
    public static final int RADIUS = 26, MIN_WIDTH = 232;
    private static final int MORE_WIDTH = 248;

    /** More of the blurred chat shows through than in the normal menu. */
    public static BlurredBackgroundProvider background(Theme.ResourcesProvider colors) {
        return new BlurredBackgroundProviderBuilder(colors)
            .setBackgroundColor((r, isDark) -> {
                final int color = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r);
                return LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR) ? Theme.multAlpha(color, isDark ? 0.55f : 0.6f) : color;
            })
            .setStrokeColorTop(0x66FFFFFF, 0x22FFFFFF)
            .setStrokeColorBottom(0x33FFFFFF, 0x11FFFFFF)
            .setShadowColor(0x26000000, 0)
            .setShadowLayer(AndroidUtilities.dpf2(3.5f), 0, 0)
            .setStrokeWidth(AndroidUtilities.dpf2(2 / 3f), AndroidUtilities.dpf2(2 / 3f))
            .build();
    }

    /** Lower rows with wider sides than those of the normal menu; the icon has the colour of the text and "Delete" is red. */
    public static void styleItem(ActionBarMenuSubItem item, boolean red) {
        final int color = red ? Theme.key_text_RedRegular : Theme.key_actionBarDefaultSubmenuItem;
        item.setColorKeys(color, color);
        item.setItemHeight(42);
        item.setPadding(AndroidUtilities.dp(22), 0, AndroidUtilities.dp(22), 0);
        item.updateSelectorBackground(false, false, RADIUS);
    }

    /** With more rows than this the menu pushes the message off the screen. */
    private static final int MAX_ROWS = 7;

    /** The rows that go to the page behind "More" when the menu is long: our own tools and the ones that are used less. */
    public static boolean isForMorePage(int option) {
        switch (option) {
            case PartialCopy.OPTION:
            case MessageShot.OPTION:
            case DownloadMenu.OPTION_DOWNLOAD:
            case DownloadMenu.OPTION_PAUSE:
            case ChatActivity.OPTION_COPY_LINK:
            case ChatActivity.OPTION_PIN:
            case ChatActivity.OPTION_UNPIN:
            case ChatActivity.OPTION_REPORT_CHAT:
            case ChatActivity.OPTION_SHARE:
            case ChatActivity.OPTION_SAVE_TO_GALLERY:
            case ChatActivity.OPTION_SAVE_TO_GALLERY2:
            case ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC:
            case ChatActivity.OPTION_ADD_TO_GIFS:
            case ChatActivity.OPTION_ADD_TO_STICKERS_OR_MASKS:
            case ChatActivity.OPTION_VIEW_REPLIES_OR_THREAD:
            case ChatActivity.OPTION_VIEW_IN_TOPIC:
            case ChatActivity.OPTION_STATISTICS:
            case ChatActivity.OPTION_VIEW_STATISTICS:
            case ChatActivity.OPTION_FACT_CHECK:
                return true;
            default:
                return false;
        }
    }

    public static boolean needsMorePage(List<Integer> options) {
        int moved = 0;
        for (int option : options) {
            if (isForMorePage(option)) {
                moved++;
            }
        }
        return options.size() > MAX_ROWS && moved > 1;
    }

    /** "More" is over "Delete", or else over "Select". Without both it is over the last row that stays. */
    public static int getMoreRowIndex(List<Integer> options) {
        int index = options.indexOf(ChatActivity.OPTION_DELETE);
        if (index < 0) {
            index = options.indexOf(OPTION_SELECT);
        }
        for (int i = options.size() - 1; index < 0 && i >= 0; i--) {
            if (!isForMorePage(options.get(i))) {
                index = i;
            }
        }
        return Math.max(index, 0);
    }

    /** The second page of the menu, with its "Back" row. */
    public static LinearLayout addMorePage(ActionBarPopupWindow.ActionBarPopupWindowLayout menu, Theme.ResourcesProvider colors) {
        final Context context = menu.getContext();
        final LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8));

        final ActionBarMenuSubItem back = new ActionBarMenuSubItem(context, false, false, colors);
        back.setTextAndIcon(LocaleController.getString(R.string.Back), R.drawable.msg_arrow_back);
        styleItem(back, false);
        back.setOnClickListener(v -> menu.getSwipeBack().closeForeground());
        page.addView(back);
        page.addView(separator(context, colors), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 17));

        final ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(page, new ScrollView.LayoutParams(AndroidUtilities.dp(MORE_WIDTH), ScrollView.LayoutParams.WRAP_CONTENT));
        page.setTag(menu.addViewToSwipeBack(scroll));
        // The pages are on glass: one fades into the other.
        menu.getSwipeBack().setForegroundOnGlass(true);
        return page;
    }

    public static ActionBarMenuSubItem createMoreRow(ActionBarPopupWindow.ActionBarPopupWindowLayout menu, LinearLayout page, Theme.ResourcesProvider colors) {
        final ActionBarMenuSubItem more = new ActionBarMenuSubItem(menu.getContext(), false, false, colors);
        more.setTextAndIcon(Texts.pick("More", "بیشتر"), R.drawable.ic_ab_other);
        styleItem(more, false);
        more.setOnClickListener(v -> menu.getSwipeBack().openForeground((Integer) page.getTag()));
        return more;
    }

    /** The thin line over "Select". */
    public static View separator(Context context, Theme.ResourcesProvider colors) {
        final Paint paint = new Paint();
        paint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, colors), 0.18f));
        // A plain View would take the whole width of the screen, and the menu with it: a layout without children doesn't.
        final FrameLayout line = new FrameLayout(context) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                final int side = AndroidUtilities.dp(18), y = getHeight() / 2;
                canvas.drawRect(side, y, getWidth() - side, y + Math.max(1, AndroidUtilities.dp(0.66f)), paint);
            }
        };
        line.setWillNotDraw(false);
        return line;
    }
}
