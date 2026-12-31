package org.alireza.tools;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** How many times a channel post was forwarded, next to its views. Each message cell has one of these. */
public final class ForwardCount {

    private static final int ICON_GAP = 2;
    private static final int END_GAP = 10;

    private static Drawable icon;

    private String text;
    private StaticLayout layout;
    private int textWidth;

    // The number that was last on screen, and the one that fades out while the cell animates a change.
    private String lastText;
    private StaticLayout lastLayout;
    private StaticLayout oldLayout;
    private boolean animating;

    /** The short number, or null when there is nothing to show: not a channel post, no forwards, or turned off. */
    private static String textOf(MessageObject message) {
        if (message == null || message.messageOwner == null || !message.messageOwner.post || message.scheduled
            || message.messageOwner.forwards <= 0 || !ToolSettings.FORWARD_COUNT.isOn()) {
            return null;
        }
        return LocaleController.formatShortNumber(message.messageOwner.forwards, null);
    }

    /** What a screen reader says, or null. */
    public static String description(MessageObject message) {
        if (textOf(message) == null) {
            return null;
        }
        final int count = message.messageOwner.forwards;
        return Texts.pick(count == 1 ? "Forwarded 1 time" : "Forwarded " + count + " times", count + " بار فروارد شده");
    }

    /** The width that the count adds to the time's line, with the gap after it. */
    public static float widthOf(MessageObject message, Paint paint) {
        final String text = textOf(message);
        return text == null ? 0 : width((int) Math.ceil(paint.measureText(text)), paint);
    }

    private static float width(int textWidth, Paint paint) {
        return iconSize(paint) + dp(ICON_GAP) + textWidth + dp(END_GAP);
    }

    private static float iconSize(Paint paint) {
        // The arrow has a margin in its picture; with this it is as high as the eye of the views.
        return paint.getTextSize() + dp(2);
    }

    public float measure(MessageObject message) {
        text = textOf(message);
        if (text == null) {
            layout = null;
            textWidth = 0;
            return 0;
        }
        textWidth = (int) Math.ceil(Theme.chat_timePaint.measureText(text));
        layout = new StaticLayout(text, Theme.chat_timePaint, textWidth, Layout.Alignment.ALIGN_NORMAL, 1.0f, 0.0f, false);
        return getWidth();
    }

    public float getWidth() {
        return layout == null ? 0 : width(textWidth, Theme.chat_timePaint);
    }

    /** Leaves the count out where the line has no room for it. Returns the width that this frees. */
    public int drop() {
        final int width = (int) Math.ceil(getWidth());
        text = null;
        layout = null;
        textWidth = 0;
        return width;
    }

    public void recordDrawn() {
        lastText = text;
        lastLayout = layout;
    }

    /** Returns whether the number is another one than on screen, so the cell has something to animate. */
    public boolean startAnimation() {
        animating = !TextUtils.equals(lastText, text);
        oldLayout = animating ? lastLayout : null;
        return animating;
    }

    public void endAnimation() {
        animating = false;
        oldLayout = null;
    }

    /** Draws at x, on the line of the views whose text starts at y, in the color of their icon. */
    public void draw(Canvas canvas, float x, float y, float alpha, float scale, float changeProgress, Drawable viewsIcon) {
        if (layout == null) {
            return;
        }
        if (icon == null) {
            icon = ApplicationLoader.applicationContext.getResources().getDrawable(R.drawable.mini_forwarded).mutate();
        }
        final Paint paint = Theme.chat_timePaint;
        final float progress = animating ? changeProgress : 1f;
        // An icon that was there already stays as it is, and only the number fades.
        final float iconAlpha = oldLayout != null ? alpha : alpha * progress;
        final float size = iconSize(paint);
        final float centerY = viewsIcon.getBounds().exactCenterY();
        final float textX = x + size + dp(ICON_GAP);

        canvas.save();
        canvas.scale(scale, scale, x + (getWidth() - dp(END_GAP)) / 2f, centerY);
        icon.setColorFilter(viewsIcon.getColorFilter());
        icon.setBounds((int) x, (int) (centerY - size / 2f), (int) (x + size), (int) (centerY + size / 2f));
        icon.setAlpha((int) (255 * iconAlpha));
        icon.draw(canvas);

        final int paintAlpha = paint.getAlpha();
        canvas.translate(textX, y);
        if (oldLayout != null) {
            paint.setAlpha((int) (paintAlpha * (1f - progress)));
            oldLayout.draw(canvas);
        }
        paint.setAlpha((int) (paintAlpha * progress));
        layout.draw(canvas);
        paint.setAlpha(paintAlpha);
        canvas.restore();
    }
}
