package org.alireza.tools;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** The switches in Tg Setting. All of them are on until the user turns them off. */
public enum ToolSettings {

    NUMERIC_ID("numericId"),
    MUTUAL_CONTACTS("mutualContacts"),
    MESSAGE_SHOT("messageShot");

    private final String key;

    ToolSettings(String key) {
        this.key = key;
    }

    public boolean isOn() {
        return prefs().getBoolean(key, true);
    }

    public void toggle() {
        prefs().edit().putBoolean(key, !isOn()).apply();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("tg_tools", Context.MODE_PRIVATE);
    }
}
