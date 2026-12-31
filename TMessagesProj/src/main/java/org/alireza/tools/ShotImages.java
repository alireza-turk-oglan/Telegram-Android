package org.alireza.tools;

import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads the pictures of a {@link ShotView} again as large as a 4K picture needs them: the app decodes photos,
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
    /** Custom emoji are shared with the chat, which gets its own size back in {@link #restore}. */
    private final HashMap<ImageReceiver, Filters> shared = new HashMap<>();

    /** The pictures of the last {@link #sharpen}: cells that are gone since don't load any more. */
    private final HashSet<ImageReceiver> waiting = new HashSet<>();

    void sharpen(ShotView view, float scale) {
        waiting.clear();
        view.forEachCell(cell -> sharpen(cell, scale));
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
        for (Map.Entry<ImageReceiver, Filters> entry : shared.entrySet()) {
            final ImageReceiver receiver = entry.getKey();
            final Filters large = requested.get(receiver);
            if (large != null && large.areOf(receiver)) {
                load(receiver, entry.getValue());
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

    private void sharpen(ChatMessageCell cell, float scale) {
        sharpen(cell.getPhotoImage(), scale, false);
        sharpen(cell.replyImageReceiver, scale, false);
        sharpenAvatar(cell.getAvatarImage());
        if (cell.reactionsLayoutInBubble != null) {
            for (ReactionsLayoutInBubble.ReactionButton button : cell.reactionsLayoutInBubble.reactionButtons) {
                sharpen(button.imageReceiver, scale, false);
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
            shared.put(receiver, current);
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
    }

    /** The chat shows the small version of a profile photo. */
    private void sharpenAvatar(ImageReceiver receiver) {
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
        requested.put(receiver, whole);
        waiting.add(receiver);
        receiver.setCrossfadeWithOldImage(true);
        receiver.setImage(big, whole.image, receiver.getImageLocation(), receiver.getImageFilter(), receiver.getStaticThumb(), owner, 0);
    }
}
