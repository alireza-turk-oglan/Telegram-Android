package org.alireza.tools;

import org.telegram.messenger.LocaleController;

/** Our own texts follow the app's language: Persian, and English for every other one. */
public final class Texts {

    private Texts() {}

    public static String pick(String en, String fa) {
        final LocaleController.LocaleInfo info = LocaleController.getInstance().getCurrentLocaleInfo();
        return info != null && (isPersian(info.pluralLangCode) || isPersian(info.shortName)) ? fa : en;
    }

    private static boolean isPersian(String code) {
        return code != null && code.startsWith("fa");
    }
}
