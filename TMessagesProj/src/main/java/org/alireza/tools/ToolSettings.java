package org.alireza.tools;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** The switches in Tg Setting. All of them are on until the user turns them off. */
public enum ToolSettings {

    NUMERIC_ID("numericId"),
    MUTUAL_CONTACTS("mutualContacts"),
    MESSAGE_SHOT("messageShot"),
    SHAMSI_DATES("shamsiDates"),
    FORWARD_COUNT("forwardCount");

    private final String key;
    /** Read once: dates ask for their switch each time that one is drawn. */
    private volatile Boolean on;

    ToolSettings(String key) {
        this.key = key;
    }

    public boolean isOn() {
        Boolean value = on;
        if (value == null) {
            on = value = prefs().getBoolean(key, true);
        }
        return value;
    }

    public void toggle() {
        final boolean value = !isOn();
        on = value;
        prefs().edit().putBoolean(key, value).apply();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("tg_tools", Context.MODE_PRIVATE);
    }
}
