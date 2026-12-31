package org.alireza.tools;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.text.TextPaint;
import android.view.View;

import androidx.core.graphics.PathParser;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * The look of the held message in a {@link ShotView}: the reactions over it and the menu under it. It is a drawing
 * without any function, made of shapes and not of the app's icons, which would be soft in a 4K picture.
 */
final class ShotMenu {

    private static final int MAX_REACTIONS = 6;

    // All in dp.
    private static final int EDGE = 6, STRIP = 48, CIRCLES = 18, REACTION = 32, REACTION_STEP = 41;
    private static final int GAP = 8, ROW = 42, LINE = 17, MENU_PADDING = 8, SIDE = 22, ICON = 24, TEXT_LEFT = 62;

    // On a square of 24, drawn as lines.
    private static final String REPLY = "M10,5.5 L3.5,11.5 L10,17.5 V14 C15,14 18.3,15.3 20.5,18.8 C20,13 16.5,9.2 10,9 Z";
    private static final String FORWARD = "M14,5.5 L20.5,11.5 L14,17.5 V14 C9,14 5.7,15.3 3.5,18.8 C4,13 7.5,9.2 14,9 Z";
    private static final String COPY = "M9,3.5 H15.5 L20,8 V15 A1.5,1.5 0 0 1 18.5,16.5 H9 A1.5,1.5 0 0 1 7.5,15 V5 A1.5,1.5 0 0 1 9,3.5 Z M15.3,3.7 V8.2 H19.8 M7.5,7.5 H5.5 A1.5,1.5 0 0 0 4,9 V19 A1.5,1.5 0 0 0 5.5,20.5 H15 A1.5,1.5 0 0 0 16.5,19 V16.5";
    private static final String SAVE = "M8.5,7.5 H6 A2,2 0 0 0 4,9.5 V18 A2,2 0 0 0 6,20 H18 A2,2 0 0 0 20,18 V9.5 A2,2 0 0 0 18,7.5 H15.5 M12,3.5 V14.5 M8.3,11 L12,14.7 L15.7,11";
    private static final String LINK = "M10.2,13.8 A4,4 0 0 0 15.9,13.8 L19.2,10.5 A4,4 0 0 0 13.5,4.8 L11.9,6.4 M13.8,10.2 A4,4 0 0 0 8.1,10.2 L4.8,13.5 A4,4 0 0 0 10.5,19.2 L12.1,17.6";
    private static final String REPORT = "M12,3.5 A8.5,8.5 0 1 0 12,20.5 A8.5,8.5 0 1 0 12,3.5 Z M12,7.5 V13 M12,16.2 V16.4";
    private static final String DELETE = "M4,6.5 H20 M9,6.5 V5 A1.5,1.5 0 0 1 10.5,3.5 H13.5 A1.5,1.5 0 0 1 15,5 V6.5 M5.8,6.5 L6.7,18.7 A2,2 0 0 0 8.7,20.5 H15.3 A2,2 0 0 0 17.3,18.7 L18.2,6.5 M10,10 V17 M14,10 V17";
    private static final String SELECT = "M12,3.5 A8.5,8.5 0 1 0 12,20.5 A8.5,8.5 0 1 0 12,3.5 Z M8.3,12.2 L11,14.9 L15.8,9.5";

    private static final class Item {
        final String text;
        final Path icon;
        final boolean red;

        Item(String text, String icon, boolean red) {
            this.text = text;
            this.icon = PathParser.createPathFromPathData(icon);
            this.red = red;
        }
    }

    private final Theme.ResourcesProvider colors;
    private final boolean dark;
    /** The last one is under the line. */
    private final List<Item> items = new ArrayList<>();
    private final List<ImageReceiver> reactions = new ArrayList<>();
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path circle = new Path();

    ShotMenu(ChatActivity fragment, List<MessageObject> messages, View parent) {
        colors = fragment.getResourceProvider();
        dark = fragment.themeDelegate.isDark();
        textPaint.setTextSize(AndroidUtilities.dp(16));
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(1.5f);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(AndroidUtilities.dpf2(2 / 3f));
        stroke.setColor(dark ? 0x22FFFFFF : 0x66FFFFFF);
        addItems(fragment, messages);
        addReactions(fragment, parent);
    }

    private void addItems(ChatActivity fragment, List<MessageObject> messages) {
        boolean hasText = false, hasMedia = false;
        for (MessageObject message : messages) {
            hasText |= message.messageOwner.message != null && !message.messageOwner.message.isEmpty();
            hasMedia |= message.isPhoto() || message.isVideo();
        }
        add(R.string.Reply, REPLY);
        if (hasText) {
            add(R.string.Copy, COPY);
        }
        if (hasMedia) {
            add(R.string.SaveToGallery, SAVE);
        }
        if (ChatObject.isChannel(fragment.getCurrentChat())) {
            add(R.string.CopyLink, LINK);
        }
        add(R.string.Forward, FORWARD);
        if (fragment.getCurrentChat() != null && !messages.get(0).isOutOwner()) {
            add(R.string.ReportChat, REPORT);
        }
        items.add(new Item(LocaleController.getString(R.string.Delete), DELETE, true));
        items.add(new Item(MessageMenu.selectTitle(messages.size()).toString(), SELECT, false));
    }

    private void add(int text, String icon) {
        items.add(new Item(LocaleController.getString(text), icon, false));
    }

    /** Those that the chat allows, or else the ones that are used most. */
    private void addReactions(ChatActivity fragment, View parent) {
        final MediaDataController data = MediaDataController.getInstance(fragment.getCurrentAccount());
        final TLGen_ChatFull info = fragment.getCurrentChatInfo();
        final List<TLRPC.Reaction> wanted = new ArrayList<>();
        boolean any = true;
        if (info != null && info.available_reactions instanceof TLGen_ChatReactions_chatReactionsSome) {
            wanted.addAll(((TLGen_ChatReactions_chatReactionsSome) info.available_reactions).reactions);
            any = false;
        } else if (info != null && !(info.available_reactions instanceof TLGen_ChatReactions_chatReactionsAll)) {
            return;
        } else {
            wanted.addAll(data.getTopReactions());
        }
        final List<TLGen_AvailableReaction> found = new ArrayList<>();
        for (TLRPC.Reaction reaction : wanted) {
            final TLGen_AvailableReaction available = reaction instanceof TLRPC.TL_reactionEmoji
                ? data.getReactionsMap().get(((TLRPC.TL_reactionEmoji) reaction).emoticon) : null;
            if (available != null && !found.contains(available)) {
                found.add(available);
            }
        }
        if (any && found.isEmpty()) {
            found.addAll(data.getEnabledReactionsList());
        }
        for (TLGen_AvailableReaction reaction : found) {
            if (reactions.size() == MAX_REACTIONS) {
                break;
            }
            if (reaction.select_animation == null) {
                continue;
            }
            final ImageReceiver receiver = new ImageReceiver(parent);
            receiver.setImage(ImageLocation.getForDocument(reaction.select_animation), "36_36_firstframe", null, "tgs", reaction, 0);
            reactions.add(receiver);
        }
    }

    List<ImageReceiver> images() {
        return reactions;
    }

    void attach() {
        for (ImageReceiver receiver : reactions) {
            receiver.onAttachedToWindow();
        }
    }

    void detach() {
        for (ImageReceiver receiver : reactions) {
            receiver.onDetachedFromWindow();
        }
    }

    /** What it needs over the message. */
    int top() {
        return AndroidUtilities.dp(reactions.isEmpty() ? 16 : 16 + STRIP + CIRCLES);
    }

    /** What it needs under the message. */
    int bottom() {
        return AndroidUtilities.dp(GAP + 16) + menuHeight();
    }

    private int menuHeight() {
        return AndroidUtilities.dp(items.size() * ROW + LINE + 2 * MENU_PADDING);
    }

    /** @param glass whether there is a background to show through */
    void draw(Canvas canvas, Rect message, int width, boolean glass) {
        final int color = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, colors);
        fill.setColor(glass ? Theme.multAlpha(color, dark ? 0.55f : 0.6f) : color);
        // The menu is at the side where the message is, and the reactions stick out at the other.
        final boolean atRight = message.centerX() > width / 2;
        if (!reactions.isEmpty()) {
            drawReactions(canvas, message, width, atRight);
        }
        drawMenu(canvas, message, width, atRight);
    }

    private void drawReactions(Canvas canvas, Rect message, int width, boolean atRight) {
        final int edge = AndroidUtilities.dp(EDGE), out = AndroidUtilities.dp(25), step = AndroidUtilities.dp(REACTION_STEP);
        final int stripWidth = Math.min(width - 2 * edge, reactions.size() * step + AndroidUtilities.dp(10));
        final int wanted = atRight ? message.left - out : message.right + out - stripWidth;
        final int left = Math.max(edge, Math.min(wanted, width - edge - stripWidth));
        final int bottom = message.top - AndroidUtilities.dp(CIRCLES), top = bottom - AndroidUtilities.dp(STRIP);
        final float radius = AndroidUtilities.dp(STRIP) / 2f;

        shape.rewind();
        shape.addRoundRect(left, top, left + stripWidth, bottom, radius, radius, Path.Direction.CW);
        final int toCircle = AndroidUtilities.dp(26), toSmall = AndroidUtilities.dp(17);
        circle.rewind();
        circle.addCircle(atRight ? left + toCircle : left + stripWidth - toCircle, bottom - AndroidUtilities.dp(1), AndroidUtilities.dp(8), Path.Direction.CW);
        // One shape: it is translucent, so an overlap would be seen.
        shape.op(circle, Path.Op.UNION);
        shape.addCircle(atRight ? left + toSmall : left + stripWidth - toSmall, bottom + AndroidUtilities.dp(12), AndroidUtilities.dp(3.5f), Path.Direction.CW);
        canvas.drawPath(shape, fill);
        canvas.drawPath(shape, stroke);

        final float size = AndroidUtilities.dp(REACTION);
        final float place = (stripWidth - AndroidUtilities.dp(10)) / (float) reactions.size();
        for (int a = 0; a < reactions.size(); a++) {
            final ImageReceiver receiver = reactions.get(a);
            receiver.setImageCoords(left + AndroidUtilities.dp(5) + place * a + (place - size) / 2f, top + (bottom - top - size) / 2f, size, size);
            receiver.draw(canvas);
        }
    }

    private void drawMenu(Canvas canvas, Rect message, int width, boolean atRight) {
        final int edge = AndroidUtilities.dp(EDGE);
        float textWidth = 0;
        for (Item item : items) {
            textWidth = Math.max(textWidth, textPaint.measureText(item.text));
        }
        final int menuWidth = Math.min(width - 2 * edge,
            Math.max(AndroidUtilities.dp(MessageMenu.MIN_WIDTH), (int) Math.ceil(textWidth) + AndroidUtilities.dp(TEXT_LEFT + SIDE)));
        final int left = Math.max(edge, Math.min(atRight ? message.right - menuWidth : message.left, width - edge - menuWidth));
        final int right = left + menuWidth;
        final int top = message.bottom + AndroidUtilities.dp(GAP);
        final float radius = AndroidUtilities.dp(MessageMenu.RADIUS);
        canvas.drawRoundRect(left, top, right, top + menuHeight(), radius, radius, fill);
        canvas.drawRoundRect(left, top, right, top + menuHeight(), radius, radius, stroke);

        final int textColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, colors);
        final int red = Theme.getColor(Theme.key_text_RedRegular, colors);
        final Paint.FontMetrics metrics = textPaint.getFontMetrics();
        final int row = AndroidUtilities.dp(ROW), side = AndroidUtilities.dp(SIDE), icon = AndroidUtilities.dp(ICON);
        final boolean rtl = LocaleController.isRTL;
        textPaint.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        int y = top + AndroidUtilities.dp(MENU_PADDING);
        for (int a = 0; a < items.size(); a++) {
            final Item item = items.get(a);
            if (a == items.size() - 1) {
                final float middle = y + AndroidUtilities.dp(LINE) / 2f, half = AndroidUtilities.dpf2(0.33f);
                iconPaint.setStyle(Paint.Style.FILL);
                iconPaint.setColor(Theme.multAlpha(textColor, 0.18f));
                canvas.drawRect(left + AndroidUtilities.dp(18), middle - half, right - AndroidUtilities.dp(18), middle + half, iconPaint);
                iconPaint.setStyle(Paint.Style.STROKE);
                y += AndroidUtilities.dp(LINE);
            }
            textPaint.setColor(item.red ? red : textColor);
            iconPaint.setColor(item.red ? red : textColor);
            canvas.save();
            canvas.translate(rtl ? right - side - icon : left + side, y + (row - icon) / 2f);
            canvas.scale(icon / 24f, icon / 24f);
            canvas.drawPath(item.icon, iconPaint);
            canvas.restore();
            final int textLeft = AndroidUtilities.dp(TEXT_LEFT);
            canvas.drawText(item.text, rtl ? right - textLeft : left + textLeft, y + (row - metrics.ascent - metrics.descent) / 2f, textPaint);
            y += row;
        }
    }
}
