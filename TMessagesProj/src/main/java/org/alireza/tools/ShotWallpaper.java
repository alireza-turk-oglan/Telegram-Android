package org.alireza.tools;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.SvgHelper;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.EmojiThemes;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChatBackgroundDrawable;
import org.telegram.utils.wallpaper.WallpaperMaskLoader;
import org.telegram.utils.wallpaper.WallpaperMaskStore;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * The chat's wallpaper behind a {@link ShotView}. One screen of it repeats down a long picture, every second time
 * upside down so that the edges meet. Main thread only.
 */
final class ShotWallpaper {

    private final ChatActivity fragment;
    private final Rect oldBounds = new Rect();
    /** The wallpaper's pattern drawn for the width of the picture, null when it is not here. */
    private Bitmap largePattern;
    /** The whole wallpaper of a picture, small and blurred. */
    private Bitmap blurred;
    private final Paint blurredPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    ShotWallpaper(ChatActivity fragment) {
        this.fragment = fragment;
    }

    void draw(Canvas canvas, int width, int height, int screenHeight, boolean large) {
        final Drawable wallpaper = fragment.contentView.getBackgroundImage();
        if (wallpaper == null) {
            canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundWhite, fragment.getResourceProvider()));
            return;
        }
        final MotionBackgroundDrawable motion = large && largePattern != null ? motion(wallpaper) : null;
        final Bitmap pattern = motion != null ? motion.getPatternBitmap() : null;
        // The chat draws the same object, so it gets everything back.
        oldBounds.set(wallpaper.getBounds());
        try {
            if (pattern != null) {
                motion.setPatternBitmap(motion.getIntensity(), largePattern);
            }
            for (int top = 0, a = 0; top < height; top += screenHeight, a++) {
                canvas.save();
                canvas.clipRect(0, top, width, Math.min(top + screenHeight, height));
                canvas.translate(0, top);
                if (a % 2 == 1) {
                    canvas.scale(1, -1, 0, screenHeight / 2f);
                }
                drawScreen(canvas, wallpaper, width, screenHeight);
                canvas.restore();
            }
        } finally {
            if (pattern != null) {
                motion.setPatternBitmap(motion.getIntensity(), pattern);
            }
            wallpaper.setBounds(oldBounds);
        }
    }

    /** The same in every size, since nothing in it is sharp. */
    void drawBlurred(Canvas canvas, int width, int height, int screenHeight) {
        final int w = Math.max(1, width / 6), h = Math.max(1, height / 6);
        if (blurred == null || blurred.getWidth() != w || blurred.getHeight() != h) {
            blurred = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas small = new Canvas(blurred);
            small.scale(w / (float) width, h / (float) height);
            draw(small, width, height, screenHeight, false);
            Utilities.stackBlurBitmap(blurred, 14);
        }
        oldBounds.set(0, 0, width, height);
        canvas.drawBitmap(blurred, null, oldBounds, blurredPaint);
    }

    /** Runs with the large pattern in the chat's own wallpaper. */
    void useLargePattern(Runnable action) {
        final Drawable wallpaper = fragment.contentView.getBackgroundImage();
        final MotionBackgroundDrawable motion = wallpaper != null && largePattern != null ? motion(wallpaper) : null;
        final Bitmap pattern = motion != null ? motion.getPatternBitmap() : null;
        if (pattern == null) {
            action.run();
            return;
        }
        motion.setPatternBitmap(motion.getIntensity(), largePattern);
        try {
            action.run();
        } finally {
            motion.setPatternBitmap(motion.getIntensity(), pattern);
        }
    }

    private static void drawScreen(Canvas canvas, Drawable wallpaper, int width, int height) {
        final Bitmap picture = wallpaper instanceof BitmapDrawable ? ((BitmapDrawable) wallpaper).getBitmap() : null;
        if (picture == null) {
            wallpaper.setBounds(0, 0, width, height);
        } else if (((BitmapDrawable) wallpaper).getTileModeX() == Shader.TileMode.REPEAT) {
            final float scale = 2f / AndroidUtilities.density;
            canvas.scale(scale, scale);
            wallpaper.setBounds(0, 0, (int) Math.ceil(width / scale), (int) Math.ceil(height / scale));
        } else {
            final float scale = Math.max(width / (float) picture.getWidth(), height / (float) picture.getHeight());
            final int w = (int) Math.ceil(picture.getWidth() * scale);
            final int h = (int) Math.ceil(picture.getHeight() * scale);
            wallpaper.setBounds((width - w) / 2, (height - h) / 2, (width - w) / 2 + w, (height - h) / 2 + h);
        }
        wallpaper.draw(canvas);
    }

    private static MotionBackgroundDrawable motion(Drawable wallpaper) {
        final Drawable inner = wallpaper instanceof ChatBackgroundDrawable ? ((ChatBackgroundDrawable) wallpaper).getDrawable(false) : wallpaper;
        return inner instanceof MotionBackgroundDrawable ? (MotionBackgroundDrawable) inner : null;
    }

    /** Without the pattern's file the picture gets the one from the screen, which is softer. */
    void loadLargePattern(int width, Runnable done) {
        final Drawable wallpaper = fragment.contentView.getBackgroundImage();
        final MotionBackgroundDrawable motion = wallpaper != null ? motion(wallpaper) : null;
        final Source source = largePattern == null && motion != null && motion.getPatternBitmap() != null ? source() : null;
        if (source == null) {
            done.run();
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap bitmap = null;
            try (InputStream stream = new BufferedInputStream(source.open())) {
                final SvgHelper.SvgResult result = SvgHelper.getMask(stream, width, width, SvgHelper.ScaleMode.ByWidth);
                bitmap = result != null ? result.getBitmap() : null;
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final Bitmap pattern = bitmap;
            AndroidUtilities.runOnUIThread(() -> {
                largePattern = pattern;
                done.run();
            });
        });
    }

    private interface Source {
        InputStream open() throws Exception;
    }

    /** The pattern of the wallpaper that the chat shows: its own, its theme's or the app's. */
    private Source source() {
        final EmojiThemes chatTheme = fragment.themeDelegate.getCurrentTheme();
        TLGen_WallPaper wallpaper = fragment.themeDelegate.getCurrentWallpaper();
        if (wallpaper == null && chatTheme != null) {
            if (chatTheme.getThemeGift() != null) {
                // The gifts in this pattern have places that fit its size on the screen only.
                return null;
            }
            wallpaper = chatTheme.getWallpaper(fragment.themeDelegate.isDark() ? 1 : 0);
        }
        if (wallpaper != null) {
            return wallpaper.pattern ? source(WallpaperMaskLoader.getPatternName(wallpaper), wallpaper.document) : null;
        }
        if (chatTheme != null) {
            return null;
        }
        final Theme.ThemeInfo theme = Theme.getActiveTheme();
        if (theme.overrideWallpaper != null) {
            return theme.overrideWallpaper.isDefault() ? bundled() : source(theme.overrideWallpaper.slug, null);
        }
        final Theme.ThemeAccent accent = theme.getAccent(false);
        if (accent != null && !TextUtils.isEmpty(accent.patternSlug)) {
            final TLGen_ThemeSettings settings = accent.info != null && !accent.info.settings.isEmpty() ? accent.info.settings.get(0) : null;
            return source(accent.patternSlug, settings != null && settings.wallpaper != null ? settings.wallpaper.document : null);
        }
        return theme.firstAccentIsDefault && theme.currentAccentId == Theme.DEFALT_THEME_ACCENT_ID ? bundled() : null;
    }

    private Source source(String slug, TLRPC.Document document) {
        if (WallpaperMaskStore.isBundled(slug)) {
            return bundled();
        }
        if (document == null) {
            return null;
        }
        final File file = FileLoader.getInstance(fragment.getCurrentAccount()).getPathToAttach(document, true);
        return file != null && file.exists() ? () -> new FileInputStream(file) : null;
    }

    private static Source bundled() {
        return () -> ApplicationLoader.applicationContext.getResources().openRawResource(R.raw.default_pattern);
    }
}
