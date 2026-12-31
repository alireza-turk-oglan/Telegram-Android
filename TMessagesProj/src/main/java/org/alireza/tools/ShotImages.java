package org.alireza.tools;

import android.graphics.drawable.Drawable;
import android.view.ViewGroup;

import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads the pictures of a {@link ShotView} or of the chat's screen again as large as a 4K picture needs them: the app decodes photos,
 * stickers and emoji only as large as they are on the screen. Main thread only.
 */
final class ShotImages {

    /** The size that a picture is decoded for, in dp, and then the other parts of its filter. */
    private static final Pattern SIZE = Pattern.compile("^(\\d+(?:\\.\\d+)?)_(\\d+(?:\\.\\d+)?)(.*)$");

    private static final class Filters {
        final String media;
        final String image;

        Filters(String media, String image) {
            this.media = media;
            this.image = image;
        }

        boolean areOf(ImageReceiver receiver) {
            return equal(media, receiver.getMediaFilter()) && equal(image, receiver.getImageFilter());
        }

        private static boolean equal(String a, String b) {
            return a == null ? b == null : a.equals(b);
        }
    }

    /** What was asked for, to do it once for each picture. */
    private final HashMap<ImageReceiver, Filters> requested = new HashMap<>();
    /** How to give the chat its own size of a picture back, for custom emoji, which it shares with others, and for its own cells. */
    private final HashMap<ImageReceiver, Runnable> shared = new HashMap<>();

    /** The pictures of the last {@link #sharpen}: cells that are gone since don't load any more. */
    private final HashSet<ImageReceiver> waiting = new HashSet<>();

    void sharpen(ShotView view, float scale) {
        waiting.clear();
        view.forEachCell(cell -> sharpen(cell, scale, false));
        for (ImageReceiver reaction : view.menuImages()) {
            sharpen(reaction, scale, false);
        }
    }

    /** The pictures on the chat's screen, until {@link #restore}. */
    void sharpen(ChatActivity fragment, float scale) {
        waiting.clear();
        final ViewGroup list = fragment.getChatListView();
        for (int a = 0; a < list.getChildCount(); a++) {
            if (list.getChildAt(a) instanceof ChatMessageCell) {
                sharpen((ChatMessageCell) list.getChildAt(a), scale, true);
            }
        }
        if (fragment.avatarContainer != null && fragment.avatarContainer.getAvatarImageView() != null) {
            sharpenAvatar(fragment.avatarContainer.getAvatarImageView().getImageReceiver(), true);
        }
    }

    boolean isLoading() {
        for (ImageReceiver receiver : waiting) {
            if (!receiver.hasImageLoaded()) {
                return true;
            }
        }
        return false;
    }

    void restore() {
        for (Map.Entry<ImageReceiver, Runnable> entry : shared.entrySet()) {
            final Filters large = requested.get(entry.getKey());
            // Otherwise it shows something else by now.
            if (large != null && large.areOf(entry.getKey())) {
                entry.getValue().run();
            }
        }
        shared.clear();
        waiting.clear();
        requested.clear();
    }

    /** Ends the fade from the smaller picture. */
    void finishFades() {
        for (ImageReceiver receiver : waiting) {
            if (receiver.hasImageLoaded()) {
                receiver.setCurrentAlpha(1f);
            }
        }
    }

    private void sharpen(ChatMessageCell cell, float scale, boolean isShared) {
        sharpen(cell.getPhotoImage(), scale, isShared);
        sharpen(cell.replyImageReceiver, scale, isShared);
        sharpenAvatar(cell.getAvatarImage(), isShared);
        if (cell.reactionsLayoutInBubble != null) {
            for (ReactionsLayoutInBubble.ReactionButton button : cell.reactionsLayoutInBubble.reactionButtons) {
                sharpen(button.imageReceiver, scale, isShared);
                sharpen(button.animatedEmojiDrawable, scale);
            }
        }
        sharpen(cell.animatedEmojiStack, scale);
        sharpen(cell.animatedEmojiReplyStack, scale);
        sharpen(cell.animatedEmojiDescriptionStack, scale);
        if (cell.currentNameStatusDrawable != null && cell.currentNameStatusDrawable.getDrawable() instanceof AnimatedEmojiDrawable) {
            sharpen((AnimatedEmojiDrawable) cell.currentNameStatusDrawable.getDrawable(), scale);
        }
    }

    private void sharpen(AnimatedEmojiSpan.EmojiGroupedSpans emoji, float scale) {
        if (emoji == null) {
            return;
        }
        for (AnimatedEmojiSpan.AnimatedEmojiHolder holder : emoji.holders) {
            sharpen(holder.drawable, scale);
        }
    }

    private void sharpen(AnimatedEmojiDrawable emoji, float scale) {
        if (emoji != null) {
            sharpen(emoji.getImageReceiver(), scale, true);
        }
    }

    /** Skips what has not been downloaded, since it can't get sharper, and videos, which have a size of their own. */
    private void sharpen(ImageReceiver receiver, float scale, boolean isShared) {
        if (receiver == null || !receiver.hasImageLoaded() || receiver.getAnimation() != null) {
            return;
        }
        final Filters old = requested.get(receiver);
        if (old != null && old.areOf(receiver)) {
            waiting.add(receiver);
            return;
        }
        final Filters current = new Filters(receiver.getMediaFilter(), receiver.getImageFilter());
        final boolean animated = receiver.getLottieAnimation() != null;
        final Filters large = new Filters(
            receiver.getMediaLocation() != null ? enlarge(current.media, scale, animated) : current.media,
            receiver.getImageLocation() != null ? enlarge(current.image, scale, animated) : current.image);
        if (large.areOf(receiver)) {
            return;
        }
        if (isShared) {
            shared.put(receiver, original(receiver));
        }
        requested.put(receiver, large);
        waiting.add(receiver);
        load(receiver, large);
    }

    private static String enlarge(String filter, float scale, boolean animated) {
        final Matcher size = filter == null ? null : SIZE.matcher(filter);
        // "_b" is a blurred picture, which has nothing to sharpen.
        if (size == null || !size.matches() || size.group(3).contains("_b")) {
            return filter;
        }
        String rest = size.group(3);
        if (animated) {
            // Without "nolimit" it may be kept small, and "pcache" would store all of its frames.
            rest = rest.replace("_pcache", "").replace("_nolimit", "") + "_nolimit";
        }
        return (int) Math.ceil(Float.parseFloat(size.group(1)) * scale) + "_" + (int) Math.ceil(Float.parseFloat(size.group(2)) * scale) + rest;
    }

    private static void load(ImageReceiver receiver, Filters filters) {
        // The smaller picture stays until the new one is here.
        receiver.setCrossfadeWithOldImage(true);
        receiver.setImage(receiver.getMediaLocation(), filters.media, receiver.getImageLocation(), filters.image,
            receiver.getThumbLocation(), receiver.getThumbFilter(), receiver.getStaticThumb(),
            receiver.getSize(), receiver.getExt(), receiver.getParentObject(), receiver.getCacheType());
        // It must not fade from this picture to the one of another message later.
        receiver.setCrossfadeWithOldImage(false);
    }

    private static Runnable original(ImageReceiver receiver) {
        final ImageLocation media = receiver.getMediaLocation(), image = receiver.getImageLocation(), thumb = receiver.getThumbLocation();
        final String mediaFilter = receiver.getMediaFilter(), imageFilter = receiver.getImageFilter(), thumbFilter = receiver.getThumbFilter();
        final Drawable staticThumb = receiver.getStaticThumb();
        final long size = receiver.getSize();
        final String ext = receiver.getExt();
        final Object parent = receiver.getParentObject();
        final int cacheType = receiver.getCacheType();
        return () -> {
            if (receiver.getParentObject() != parent) {
                return;
            }
            receiver.setCrossfadeWithOldImage(true);
            receiver.setImage(media, mediaFilter, image, imageFilter, thumb, thumbFilter, staticThumb, size, ext, parent, cacheType);
            receiver.setCrossfadeWithOldImage(false);
        };
    }

    /** The chat shows the small version of a profile photo. */
    private void sharpenAvatar(ImageReceiver receiver, boolean isShared) {
        if (receiver == null || receiver.getImageLocation() == null || !(receiver.getParentObject() instanceof TLObject)) {
            return;
        }
        final Filters old = requested.get(receiver);
        if (old != null && old.areOf(receiver)) {
            waiting.add(receiver);
            return;
        }
        final TLObject owner = (TLObject) receiver.getParentObject();
        final ImageLocation big = ImageLocation.getForUserOrChat(UserConfig.selectedAccount, owner, ImageLocation.TYPE_BIG);
        if (big == null) {
            return;
        }
        final Filters whole = new Filters(null, null);
        if (isShared) {
            shared.put(receiver, original(receiver));
        }
        requested.put(receiver, whole);
        waiting.add(receiver);
        receiver.setCrossfadeWithOldImage(true);
        receiver.setImage(big, whole.image, receiver.getImageLocation(), receiver.getImageFilter(), receiver.getStaticThumb(), owner, 0);
        receiver.setCrossfadeWithOldImage(false);
    }
}
