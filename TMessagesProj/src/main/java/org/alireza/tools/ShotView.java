package org.alireza.tools;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.GridLayoutManagerFixed;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Paint.Views.MessageEntityView;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;

/**
 * The messages of a {@link ShotSheet} as the chat shows them, one under another at their full height, over the chat's
 * wallpaper. It shows copies of the messages, so nothing here changes the chat.
 */
final class ShotView extends RecyclerListView {

    private static final int DATE = 0;
    private static final int MESSAGE = 1;
    /** The chat attaches messages of one person to each other up to this many seconds. */
    private static final int ATTACH_TIME = 5 * 60;

    interface CellAction {
        void run(ChatMessageCell cell);
    }

    static final class Options {
        boolean background = true;
        boolean date = true;
        boolean reactions = true;
        boolean badge = true;
        /** As the message looks while it is held: over a blurred background, with reactions and a menu. */
        boolean menu = false;
    }

    private static final class Row {
        /** Null for a date. */
        final MessageObject message;
        final int date;
        MessageObject.GroupedMessages group;
        /** The same for messages that are attached to each other and share one profile photo. */
        int run;
        boolean attachedTop;
        boolean attachedBottom;

        Row(MessageObject message, int date) {
            this.message = message;
            this.date = date;
        }
    }

    private final ChatActivity fragment;
    private final Theme.ResourcesProvider colors;
    private final List<MessageObject> messages;
    private final ShotWallpaper wallpaper;
    private final Options options;
    private final ChatMessageCell sample;
    /** From the oldest; the adapter counts from the newest, as the chat does. */
    private final ArrayList<Row> rows = new ArrayList<>();
    private final ArrayList<ChatMessageCell> namesAfter = new ArrayList<>();
    private final ArrayList<ChatMessageCell> captionsAfter = new ArrayList<>();
    private final ArrayList<ChatMessageCell> reactionsAfter = new ArrayList<>();
    private final ArrayList<ChatMessageCell> timesAfter = new ArrayList<>();
    private boolean exporting;
    /** Null until it is wanted for the first time. */
    private ShotMenu menu;
    private final Rect menuBounds = new Rect();

    ShotView(ChatActivity fragment, List<MessageObject> messages, ShotWallpaper wallpaper, Options options) {
        super(fragment.getParentActivity(), fragment.getResourceProvider());
        this.fragment = fragment;
        this.colors = fragment.getResourceProvider();
        this.messages = messages;
        this.wallpaper = wallpaper;
        this.options = options;
        this.sample = sampleCell(fragment);
        setItemAnimator(null);
        setClipToPadding(false);
        updatePadding();
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        createRows();
        setLayoutManager(new Layout(getContext()));
        addItemDecoration(new AlbumDecoration());
        setAdapter(new Adapter());
    }

    /** For what {@link Options} changes in the messages; the background alone needs only a redraw. */
    void rebuild() {
        if (options.menu && menu == null) {
            menu = new ShotMenu(fragment, messages, this);
            if (isAttachedToWindow()) {
                menu.attach();
            }
        }
        updatePadding();
        createRows();
        // New cells: an old one would animate to the new state.
        getRecycledViewPool().clear();
        setAdapter(new Adapter());
        requestLayout();
    }

    /** The reactions and the menu are in the padding. */
    private void updatePadding() {
        final int edge = AndroidUtilities.dp(8);
        setPadding(0, options.menu ? menu.top() : edge, 0, options.menu ? menu.bottom() : edge);
    }

    /** One message, or one album. */
    static boolean canHaveMenu(List<MessageObject> messages) {
        final long group = messages.get(0).getGroupId();
        for (MessageObject message : messages) {
            if (messages.size() > 1 && (group == 0 || message.getGroupId() != group)) {
                return false;
            }
        }
        return true;
    }

    List<ImageReceiver> menuImages() {
        return options.menu ? menu.images() : new ArrayList<>();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (menu != null) {
            menu.attach();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (menu != null) {
            menu.detach();
        }
    }

    void forEachCell(CellAction action) {
        for (int a = 0; a < getChildCount(); a++) {
            if (getChildAt(a) instanceof ChatMessageCell) {
                action.run((ChatMessageCell) getChildAt(a));
            }
        }
    }

    void render(Bitmap bitmap, float scale) {
        final Canvas canvas = new Canvas(bitmap);
        canvas.scale(scale, scale);
        forEachCell(cell -> cell.drawingToBitmap = true);
        exporting = true;
        MessageDrawable.drawSharp = true;
        try {
            draw(canvas);
        } finally {
            MessageDrawable.drawSharp = false;
            exporting = false;
            forEachCell(cell -> cell.drawingToBitmap = false);
        }
    }

    /* Rows */

    private void createRows() {
        rows.clear();
        final Calendar calendar = Calendar.getInstance();
        int day = -1;
        Row last = null;
        for (MessageObject original : messages) {
            final int date = original.messageOwner.date;
            calendar.setTimeInMillis(date * 1000L);
            final int newDay = calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR);
            if (options.date && !options.menu && newDay != day) {
                rows.add(new Row(null, date));
                last = null;
            }
            day = newDay;
            final Row row = new Row(copy(original), date);
            final long groupId = original.getGroupId();
            if (last != null && groupId != 0 && last.message.getGroupId() == groupId) {
                if (last.group == null) {
                    last.group = new MessageObject.GroupedMessages();
                    last.group.groupId = groupId;
                    last.group.messages.add(last.message);
                }
                row.group = last.group;
                row.group.messages.add(row.message);
                row.run = last.run;
                row.attachedTop = last.attachedTop;
            } else {
                row.attachedTop = last != null && isAttached(last.message, row.message);
                row.run = row.attachedTop ? last.run : rows.size();
                if (row.attachedTop) {
                    setAttachedBottom(last);
                }
            }
            rows.add(row);
            last = row;
        }
        MessageObject.GroupedMessages calculated = null;
        for (Row row : rows) {
            if (row.group != null && row.group != calculated) {
                calculated = row.group;
                calculated.calculate();
            }
        }
    }

    /** The whole album attaches to the next message. */
    private void setAttachedBottom(Row last) {
        last.attachedBottom = true;
        for (int a = rows.size() - 1; a >= 0 && last.group != null && rows.get(a).group == last.group; a--) {
            rows.get(a).attachedBottom = true;
        }
    }

    private MessageObject copy(MessageObject message) {
        final TLRPC.Message owner = MessageEntityView.copyMessage(message.messageOwner);
        // A message of another kind is not copied, and it must stay as it is.
        if (!options.reactions && owner != message.messageOwner) {
            owner.reactions = null;
        }
        if (options.menu && owner != message.messageOwner) {
            // The held message has no buttons under it.
            owner.reply_markup = null;
        }
        final MessagesController controller = MessagesController.getInstance(message.currentAccount);
        final MessageObject copy = new MessageObject(message.currentAccount, owner, message.replyMessageObject,
            controller.getUsers(), controller.getChats(), null, null, true, true, 0, false, false, message.isSaved);
        copy.setType();
        return copy;
    }

    private static boolean isAttached(MessageObject previous, MessageObject next) {
        return previous.isOutOwner() == next.isOutOwner()
            && previous.getFromChatId() == next.getFromChatId()
            && previous.getSenderId() == next.getSenderId()
            && !previous.isImportedForward() && !next.isImportedForward()
            && !(previous.messageOwner.reply_markup instanceof TLRPC.TL_replyInlineMarkup)
            && Math.abs(next.messageOwner.date - previous.messageOwner.date) <= ATTACH_TIME;
    }

    private Row row(int position) {
        final int index = rows.size() - 1 - position;
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    /** A cell of the chat, for what kind of chat it is. */
    private static ChatMessageCell sampleCell(ChatActivity fragment) {
        final RecyclerListView list = fragment.getChatListView();
        for (int a = 0; a < list.getChildCount(); a++) {
            if (list.getChildAt(a) instanceof ChatMessageCell) {
                return (ChatMessageCell) list.getChildAt(a);
            }
        }
        return null;
    }

    private ChatMessageCell createCell(Context context) {
        final ChatMessageCell cell = new ChatMessageCell(context, fragment.getCurrentAccount(), false, null, colors);
        if (sample != null) {
            sample.copyParamsTo(cell);
        } else {
            cell.isChat = fragment.getCurrentChat() != null;
            cell.isMegagroup = fragment.getCurrentChat() != null && fragment.getCurrentChat().megagroup;
        }
        cell.isPinned = false;
        cell.isSideMenued = false;
        cell.isSideMenuEnabled = false;
        cell.hideAuthorBadges = !options.badge;
        cell.setFullyDraw(true);
        cell.setDrawOnlyBubble(options.menu);
        return cell;
    }

    private final class Adapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return false;
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return row(position).message == null ? DATE : MESSAGE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RecyclerListView.Holder(viewType == DATE ? new ChatActionCell(getContext(), false, colors) : createCell(getContext()));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            final Row row = row(position);
            if (row.message == null) {
                ((ChatActionCell) holder.itemView).setCustomDate(row.date, false, false);
                return;
            }
            boolean top = row.attachedTop;
            boolean bottom = row.attachedBottom;
            final MessageObject.GroupedMessagePosition place = row.group != null ? row.group.getPosition(row.message) : null;
            if (place != null) {
                // Inside an album the pictures are attached to each other.
                top |= (place.flags & MessageObject.POSITION_FLAG_TOP) == 0;
                bottom |= (place.flags & MessageObject.POSITION_FLAG_BOTTOM) == 0;
            }
            ((ChatMessageCell) holder.itemView).setMessageObject(row.message, row.group, bottom, top, false);
        }
    }

    /* Layout: a grid for albums, the same as in the chat */

    private final class Layout extends GridLayoutManagerFixed {

        Layout(Context context) {
            super(context, 1000, LinearLayoutManager.VERTICAL, true);
            setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                @Override
                public int getSpanSize(int position) {
                    final MessageObject.GroupedMessagePosition place = place(position);
                    return place != null ? place.spanSize : 1000;
                }
            });
        }

        private MessageObject.GroupedMessagePosition place(int position) {
            final Row row = row(position);
            return row != null && row.group != null ? row.group.getPosition(row.message) : null;
        }

        @Override
        public boolean supportsPredictiveItemAnimations() {
            return false;
        }

        @Override
        public boolean shouldLayoutChildFromOpositeSide(View child) {
            return child instanceof ChatMessageCell && !((ChatMessageCell) child).getMessageObject().isOutOwner();
        }

        @Override
        protected boolean hasSiblingChild(int position) {
            final MessageObject.GroupedMessagePosition place = place(position);
            if (place == null || place.minX == place.maxX || place.minY != place.maxY || place.minY == 0) {
                return false;
            }
            for (MessageObject.GroupedMessagePosition other : row(position).group.posArray) {
                if (other != place && other.minY <= place.minY && other.maxY >= place.minY) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Puts the small pictures of an album beside a tall one. */
    private static final class AlbumDecoration extends RecyclerView.ItemDecoration {
        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            outRect.setEmpty();
            if (!(view instanceof ChatMessageCell)) {
                return;
            }
            final ChatMessageCell cell = (ChatMessageCell) view;
            final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
            final MessageObject.GroupedMessagePosition place = cell.getCurrentPosition();
            if (group == null || place == null || place.siblingHeights == null) {
                return;
            }
            final float maxHeight = Math.max(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y) * 0.5f;
            int height = cell.getExtraInsetHeight();
            for (float sibling : place.siblingHeights) {
                height += (int) Math.ceil(maxHeight * sibling);
            }
            height += (place.maxY - place.minY) * Math.round(7 * AndroidUtilities.density);
            for (MessageObject.GroupedMessagePosition other : group.posArray) {
                if (other.minY == place.minY && (other.minX != place.minX || other.maxX != place.maxX || other.maxY != place.maxY)) {
                    height -= (int) Math.ceil(maxHeight * other.ph) - AndroidUtilities.dp(4);
                    break;
                }
            }
            outRect.bottom = -height;
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        final int screen = screenHeight();
        for (int a = 0; a < getChildCount(); a++) {
            final View child = getChildAt(a);
            if (child instanceof ChatMessageCell) {
                final ChatMessageCell cell = (ChatMessageCell) child;
                cell.setParentBounds(0, getHeight());
                cell.setVisiblePart(0, cell.getMeasuredHeight(), getHeight(), 0, cell.getTop(), getWidth(), getHeight(), 0, 0, 0);
                cell.setServicePosition(cell.getTop() % screen, screen);
            } else if (child instanceof ChatActionCell) {
                ((ChatActionCell) child).setVisiblePart(child.getTop() % screen, screen);
            }
        }
    }

    /** One screen of wallpaper. */
    private static int screenHeight() {
        return Math.max(1, AndroidUtilities.displaySize.y);
    }

    /* Touches go to the scroll view around */

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return false;
    }

    /* Drawing: what the chat draws itself around its cells */

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (options.background && options.menu) {
            wallpaper.drawBlurred(canvas, getWidth(), getHeight(), screenHeight());
        } else if (options.background) {
            wallpaper.draw(canvas, getWidth(), getHeight(), screenHeight(), exporting);
        }
        drawAlbumBubbles(canvas);
        super.dispatchDraw(canvas);
        drawAlbumTexts(canvas);
        drawAvatars(canvas);
        if (options.menu) {
            drawMenu(canvas);
        }
    }

    private void drawMenu(Canvas canvas) {
        menuBounds.set(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
        forEachCell(cell -> {
            menuBounds.left = Math.min(menuBounds.left, cell.getLeft() + cell.getBackgroundDrawableLeft());
            menuBounds.right = Math.max(menuBounds.right, cell.getLeft() + cell.getBackgroundDrawableRight());
            menuBounds.top = Math.min(menuBounds.top, cell.getTop() + cell.getPaddingTop());
            menuBounds.bottom = Math.max(menuBounds.bottom, cell.getBottom());
        });
        if (menuBounds.left < menuBounds.right) {
            menu.draw(canvas, menuBounds, getWidth(), options.background);
        }
    }

    private void drawAlbumBubbles(Canvas canvas) {
        final HashMap<MessageObject.GroupedMessages, Rect> bubbles = new HashMap<>();
        final HashMap<MessageObject.GroupedMessages, ChatMessageCell> cells = new HashMap<>();
        forEachCell(cell -> {
            final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
            final MessageObject.GroupedMessagePosition place = cell.getCurrentPosition();
            if (group == null || place == null || group.messages.size() == 1) {
                return;
            }
            int top = cell.getTop() + cell.getPaddingTop() + cell.getBackgroundDrawableTop();
            int bottom = cell.getTop() + cell.getPaddingTop() + cell.getBackgroundDrawableBottom();
            if ((place.flags & MessageObject.POSITION_FLAG_TOP) == 0) {
                top -= AndroidUtilities.dp(10);
            }
            if ((place.flags & MessageObject.POSITION_FLAG_BOTTOM) == 0) {
                bottom += AndroidUtilities.dp(10);
            }
            final int left = cell.getLeft() + cell.getBackgroundDrawableLeft();
            final int right = cell.getLeft() + cell.getBackgroundDrawableRight();
            final Rect bubble = bubbles.get(group);
            if (bubble == null) {
                bubbles.put(group, new Rect(left, top, right, bottom));
            } else {
                bubble.set(Math.min(bubble.left, left), Math.min(bubble.top, top), Math.max(bubble.right, right), Math.max(bubble.bottom, bottom));
            }
            cells.put(group, cell);
        });
        for (MessageObject.GroupedMessages group : bubbles.keySet()) {
            final Rect bubble = bubbles.get(group);
            final Row row = rowOf(cells.get(group));
            group.transitionParams.drawCaptionLayout = group.hasCaption;
            cells.get(group).drawBackground(canvas, bubble.left, bubble.top, bubble.right, bubble.bottom,
                row != null && row.attachedTop, row != null && row.attachedBottom, false, 0);
        }
    }

    private Row rowOf(View cell) {
        final int position = getChildAdapterPosition(cell);
        return position == NO_POSITION ? null : row(position);
    }

    @Override
    public boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean result = super.drawChild(canvas, child, drawingTime);
        if (child instanceof ChatActionCell) {
            canvas.save();
            canvas.translate(child.getX(), child.getY());
            ((ChatActionCell) child).drawOutboundsContent(canvas);
            canvas.restore();
        }
        if (!(child instanceof ChatMessageCell)) {
            return result;
        }
        final ChatMessageCell cell = (ChatMessageCell) child;
        if (cell.hasOutboundsContent()) {
            canvas.save();
            canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
            cell.drawOutboundsContent(canvas);
            canvas.restore();
        }
        final MessageObject.GroupedMessagePosition place = cell.getCurrentPosition();
        if (place != null) {
            // Over the neighbours in the album.
            if (place.last) {
                timesAfter.add(cell);
            }
            if (place.minX == 0 && place.minY == 0 && cell.hasNameLayout()) {
                namesAfter.add(cell);
            }
            if ((place.flags & cell.captionFlag()) != 0) {
                captionsAfter.add(cell);
            }
            if ((place.flags & MessageObject.POSITION_FLAG_BOTTOM) != 0 && (place.flags & MessageObject.POSITION_FLAG_LEFT) != 0) {
                reactionsAfter.add(cell);
            }
        }
        return result;
    }

    private void drawAlbumTexts(Canvas canvas) {
        drawAfter(canvas, timesAfter, cell -> cell.drawTime(canvas, 1f, true));
        drawAfter(canvas, namesAfter, cell -> cell.drawNamesLayout(canvas, 1f));
        drawAfter(canvas, captionsAfter, cell -> cell.drawCaptionLayout(canvas, (cell.getCurrentPosition().flags & MessageObject.POSITION_FLAG_LEFT) == 0, 1f));
        drawAfter(canvas, reactionsAfter, cell -> {
            cell.drawReactionsLayout(canvas, 1f, null);
            cell.drawCommentLayout(canvas, 1f);
        });
    }

    private static void drawAfter(Canvas canvas, ArrayList<ChatMessageCell> cells, CellAction action) {
        for (ChatMessageCell cell : cells) {
            canvas.save();
            canvas.translate(cell.getLeft() + cell.getNonAnimationTranslationX(false), cell.getY());
            cell.setInvalidatesParent(true);
            action.run(cell);
            cell.setInvalidatesParent(false);
            canvas.restore();
        }
        cells.clear();
    }

    /** At the last of the messages that are attached to each other. */
    private void drawAvatars(Canvas canvas) {
        final HashMap<Integer, Integer> tops = new HashMap<>();
        forEachCell(cell -> {
            final Row row = rowOf(cell);
            if (row != null) {
                final Integer top = tops.get(row.run);
                tops.put(row.run, top == null ? cell.getTop() : Math.min(top, cell.getTop()));
            }
        });
        forEachCell(cell -> {
            final ImageReceiver avatar = cell.getAvatarImage();
            final Row row = rowOf(cell);
            if (avatar == null || row == null || cell.drawPinnedBottom()) {
                return;
            }
            final int bottom = Math.min(
                Math.max(cell.getTop() + cell.getLayoutHeight(), tops.get(row.run) + AndroidUtilities.dp(48)),
                cell.getTop() + cell.getMeasuredHeight());
            avatar.setImageY(bottom - AndroidUtilities.dp(44));
            avatar.setAlpha(1f);
            avatar.setVisible(true, false);
            avatar.draw(canvas);
        });
    }
}
