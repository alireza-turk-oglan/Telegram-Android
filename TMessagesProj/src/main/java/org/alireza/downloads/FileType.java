package org.alireza.downloads;

import org.telegram.messenger.MessageObject;

/** The kinds of files that the download list can be filtered by. */
enum FileType {
    ALL, VIDEO, IMAGE, MUSIC, FILE;

    static FileType of(MessageObject message) {
        final String mime = message.getMimeType() == null ? "" : message.getMimeType();
        if (message.isVideo() || message.isGif() || mime.startsWith("video/")) return VIDEO;
        if (message.isMusic() || mime.startsWith("audio/")) return MUSIC;
        if (mime.startsWith("image/")) return IMAGE;
        return FILE;
    }
}
