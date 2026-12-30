package org.alireza.downloads;

import android.icu.text.SimpleDateFormat;
import android.icu.util.ULocale;
import android.os.Build;

import org.alireza.tools.Texts;
import org.telegram.messenger.LocaleController;

import java.util.Date;

/** Dates in the list: the Persian calendar when the app is in Persian, Telegram's own form otherwise. */
final class DownloadDates {

    private DownloadDates() {}

    static String format(int seconds) {
        if (Build.VERSION.SDK_INT >= 24 && Texts.pick("en", "fa").equals("fa")) {
            final Date date = new Date(seconds * 1000L);
            return new SimpleDateFormat("d MMMM", new ULocale("fa_IR@calendar=persian;numbers=latn")).format(date)
                + "، " + LocaleController.getInstance().getFormatterDay().format(date);
        }
        return LocaleController.formatDateTime(seconds, false);
    }
}
