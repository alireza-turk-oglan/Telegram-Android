package org.alireza.tools;

import android.content.Context;

import org.telegram.messenger.browser.Browser;

/**
 * Where Stars and Premium are bought in this build. Google Play sells Telegram's products only in the official app,
 * so its prices come back empty here.
 */
public final class FragmentShop {

    private FragmentShop() {}

    private static final String STARS = "https://fragment.com/stars";
    private static final String PREMIUM = "https://fragment.com/premium";

    /** In the system browser, since paying there needs the wallet app. */
    public static void openStars(Context context) {
        Browser.openUrlInSystemBrowser(context, STARS);
    }

    public static void openPremium(Context context) {
        Browser.openUrlInSystemBrowser(context, PREMIUM);
    }

    public static String buyStars() {
        return Texts.pick("Buy Stars on Fragment", "خرید استارز از فرگمنت");
    }

    public static String buyPremium() {
        return Texts.pick("Buy on Fragment", "خرید از فرگمنت");
    }
}
