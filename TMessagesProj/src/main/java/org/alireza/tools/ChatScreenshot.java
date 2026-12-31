package org.alireza.tools;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;

/**
 * "Screenshot" in the menu of a chat: what the chat shows now, saved to the gallery 4K wide. The screen is drawn once
 * more at that size instead of enlarging its pixels, so texts and shapes are sharp. Main thread only.
 */
public final class ChatScreenshot {

    /** Id in the menu of the chat. */
    public static final int ACTION = 2008;

    /** The menu closes over the chat meanwhile. */
    private static final long MENU_CLOSE_TIME = 600;
    private static final long LOAD_TIMEOUT = 4000;
    private static final long LOAD_CHECK = 100;
    /** A graphics chip draws only up to some size at once, 4096 is safe. */
    private static final int STRIP_HEIGHT = 2048;

    private static boolean busy;

    private final ChatActivity fragment;
    private final ShotWallpaper wallpaper;
    private final ShotImages images = new ShotImages();
    /** In a window of its own, so it isn't in the picture. It also keeps the chat from being scrolled meanwhile. */
    private AlertDialog loading;

    private ChatScreenshot(ChatActivity fragment) {
        this.fragment = fragment;
        this.wallpaper = new ShotWallpaper(fragment);
    }

    public static String title() {
        return Texts.pick("Screenshot", "اسکرین شات");
    }

    public static void take(ChatActivity fragment) {
        if (busy || fragment.contentView == null || fragment.getChatListView() == null
            || !ShotFile.canWrite(fragment.getParentActivity())) {
            return;
        }
        busy = true;
        AndroidUtilities.runOnUIThread(() -> new ChatScreenshot(fragment).prepare(), MENU_CLOSE_TIME);
    }

    private boolean isOpen() {
        return fragment.getParentActivity() != null && fragment.contentView != null && fragment.contentView.isAttachedToWindow();
    }

    private void prepare() {
        final View screen = fragment.contentView;
        if (!isOpen() || screen.getWidth() <= 0 || screen.getHeight() <= 0) {
            stopWaiting();
            return;
        }
        loading = new AlertDialog(fragment.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER, fragment.getResourceProvider());
        loading.setCanCancel(false);
        loading.show();
        final float scale = Math.max(1f, ShotFile.scale(screen.getWidth(), screen.getHeight()));
        final boolean[] patternReady = new boolean[1];
        wallpaper.loadLargePattern(Math.round(screen.getWidth() * scale), () -> patternReady[0] = true);
        images.sharpen(fragment, scale);
        waitForImages(SystemClock.elapsedRealtime() + LOAD_TIMEOUT, patternReady, scale);
    }

    private void waitForImages(long deadline, boolean[] patternReady, float scale) {
        if (isOpen() && (!patternReady[0] || images.isLoading()) && SystemClock.elapsedRealtime() < deadline) {
            AndroidUtilities.runOnUIThread(() -> waitForImages(deadline, patternReady, scale), LOAD_CHECK);
            return;
        }
        Bitmap bitmap = null;
        try {
            if (!isOpen() || !isAllowed()) {
                stopWaiting();
                return;
            }
            images.finishFades();
            bitmap = draw(scale);
        } finally {
            images.restore();
        }
        if (bitmap == null) {
            finish(null);
            return;
        }
        final Bitmap result = bitmap;
        Utilities.globalQueue.postRunnable(() -> {
            final File file = ShotFile.write(result);
            result.recycle();
            AndroidUtilities.runOnUIThread(() -> finish(file));
        });
    }

    private void stopWaiting() {
        busy = false;
        if (loading != null) {
            loading.dismiss();
            loading = null;
        }
    }

    private void finish(File file) {
        stopWaiting();
        if (isOpen() && (file == null || !ShotFile.save(fragment, file))) {
            BulletinFactory.of(fragment).createErrorBulletin(ShotFile.failed()).show();
        }
    }

    /** One-time media is only a blurred cover in the chat, so it doesn't stop the screenshot. */
    private boolean isAllowed() {
        final ViewGroup list = fragment.getChatListView();
        for (int a = 0; a < list.getChildCount(); a++) {
            final View child = list.getChildAt(a);
            final MessageObject message = child instanceof ChatMessageCell ? ((ChatMessageCell) child).getMessageObject() : null;
            if (ContentAccess.check(message) != ContentAccess.Reason.ONE_TIME && !ContentAccess.guard(message)) {
                return false;
            }
        }
        return true;
    }

    /* Drawing */

    private Bitmap draw(float scale) {
        final View screen = fragment.contentView;
        final Bitmap[] result = new Bitmap[1];
        MessageDrawable.drawSharp = true;
        try {
            wallpaper.useLargePattern(() -> {
                invalidateMessages();
                try {
                    if (Build.VERSION.SDK_INT >= 29 && screen.isHardwareAccelerated()) {
                        result[0] = drawByHardware(screen, scale);
                    }
                    if (result[0] == null) {
                        // Without the blur behind the header and the input field.
                        final Bitmap bitmap = createBitmap(screen, scale);
                        final Canvas canvas = new Canvas(bitmap);
                        canvas.scale(scale, scale);
                        screen.draw(canvas);
                        result[0] = bitmap;
                    }
                } catch (Throwable e) {
                    // Also when there is not enough memory.
                    FileLog.e(e);
                }
            });
        } finally {
            MessageDrawable.drawSharp = false;
            invalidateMessages();
        }
        return result[0];
    }

    private static Bitmap createBitmap(View screen, float scale) {
        return Bitmap.createBitmap(Math.round(screen.getWidth() * scale), Math.round(screen.getHeight() * scale), Bitmap.Config.ARGB_8888);
    }

    /** They keep what they have drawn until then. */
    private void invalidateMessages() {
        final ViewGroup list = fragment.getChatListView();
        list.invalidate();
        for (int a = 0; a < list.getChildCount(); a++) {
            list.getChildAt(a).invalidate();
        }
    }

    /** As the window does it, so glass and blur are here too. Null when it fails. */
    @RequiresApi(api = 29)
    private static Bitmap drawByHardware(View screen, float scale) {
        final Bitmap result = createBitmap(screen, scale);
        final int width = result.getWidth();
        ImageReader reader = null;
        HardwareRenderer renderer = null;
        try {
            // Recorded once, so that nothing moves between the strips.
            final RenderNode content = new RenderNode("chat-screenshot");
            content.setPosition(0, 0, screen.getWidth(), screen.getHeight());
            final RecordingCanvas recording = content.beginRecording(screen.getWidth(), screen.getHeight());
            try {
                screen.draw(recording);
            } finally {
                content.endRecording();
            }
            reader = ImageReader.newInstance(width, STRIP_HEIGHT, PixelFormat.RGBA_8888, 1,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
            renderer = new HardwareRenderer();
            renderer.setOpaque(false);
            renderer.setSurface(reader.getSurface());
            final Canvas canvas = new Canvas(result);
            for (int top = 0; top < result.getHeight(); top += STRIP_HEIGHT) {
                final RenderNode root = new RenderNode("chat-screenshot-strip");
                root.setPosition(0, 0, width, STRIP_HEIGHT);
                final RecordingCanvas strip = root.beginRecording(width, STRIP_HEIGHT);
                strip.translate(0, -top);
                strip.scale(scale, scale);
                strip.drawRenderNode(content);
                root.endRecording();
                renderer.setContentRoot(root);
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
                if (!copy(reader, canvas, top)) {
                    result.recycle();
                    return null;
                }
            }
            return result;
        } catch (Throwable e) {
            FileLog.e(e);
            result.recycle();
            return null;
        } finally {
            if (renderer != null) {
                renderer.destroy();
            }
            if (reader != null) {
                reader.close();
            }
        }
    }

    @RequiresApi(api = 29)
    private static boolean copy(ImageReader reader, Canvas canvas, int top) {
        final Image image = reader.acquireNextImage();
        if (image == null) {
            return false;
        }
        try (HardwareBuffer buffer = image.getHardwareBuffer()) {
            final Bitmap hardware = buffer != null ? Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB)) : null;
            final Bitmap strip = hardware != null ? hardware.copy(Bitmap.Config.ARGB_8888, false) : null;
            if (strip == null) {
                return false;
            }
            canvas.drawBitmap(strip, 0, top, null);
            strip.recycle();
            hardware.recycle();
            return true;
        } finally {
            image.close();
        }
    }
}
