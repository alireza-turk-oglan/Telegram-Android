package org.alireza.dates;

import org.alireza.tools.Texts;
import org.alireza.tools.ToolSettings;
import org.telegram.tlgen.TLGen_Birthday;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one place that decides which calendar the app shows. Screens take {@link #calendar()} instead of Calendar.getInstance()
 * where a year, a month or a day of month is shown or picked, and {@link ShamsiDateFormat} writes the dates.
 * What goes to the server stays a timestamp or a Gregorian birthday.
 */
public final class ShamsiDates {

    private static final String[] PERSIAN = {
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    };
    private static final String[] LATIN = {
        "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar", "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"
    };

    /** From Saturday, the first day of the week. */
    private static final String[] PERSIAN_WEEK = {"شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه"};
    private static final String[] LATIN_WEEK = {"Shanbe", "Yekshanbe", "Doshanbe", "Seshanbe", "Chaharshanbe", "Panjshanbe", "Jomeh"};
    private static final String[] PERSIAN_WEEK_SHORT = {"ش", "ی", "د", "س", "چ", "پ", "ج"};
    private static final String[] LATIN_WEEK_SHORT = {"Sh", "Ye", "Do", "Se", "Ch", "Pa", "Jo"};

    private static final Pattern YEAR_FIRST = Pattern.compile("^([0-9]{4})([./\\- ])([0-9]{1,2})\\2([0-9]{1,2})$");

    private ShamsiDates() {}

    public static boolean isOn() {
        return ToolSettings.SHAMSI_DATES.isOn();
    }

    static boolean inPersian() {
        return Texts.pick("en", "fa").equals("fa");
    }

    /** Now, in the calendar that the app shows. */
    public static Calendar calendar() {
        return isOn() ? new ShamsiCalendar() : Calendar.getInstance();
    }

    // Months

    static String monthName(int month, boolean persian) {
        return (persian ? PERSIAN : LATIN)[month];
    }

    /** @param month from 0 */
    public static String monthName(int month) {
        return monthName(month, inPersian());
    }

    /** The name of the month in the calendar that the app shows, where Telegram has its own name for the Gregorian one. */
    public static String monthName(int month, String gregorian) {
        return isOn() && month >= 0 && month < 12 ? monthName(month) : gregorian;
    }

    /** @param month from 0 */
    public static int monthLength(int year, int month) {
        if (isOn()) {
            return ShamsiCalendar.monthLength(year, month);
        }
        return new GregorianCalendar(year, month, 1).getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    /** The same for all dates of one shown month: lists of media, files and links have a section for each. */
    public static String monthKey(long millis) {
        final Calendar calendar = calendar();
        calendar.setTimeInMillis(millis);
        return String.format("%d_%02d", calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH));
    }

    /** A leap year, for a date without a year. */
    public static int anyLeapYear() {
        return isOn() ? 1403 : 2024;
    }

    /** The column of a day in a month view: weeks start on Saturday in Iran, and on Monday in Telegram. */
    public static int weekColumn(int dayOfWeek) {
        return isOn() ? dayOfWeek % 7 : (dayOfWeek + 5) % 7;
    }

    /** @param dayOfWeek as in Calendar.DAY_OF_WEEK */
    static String weekdayName(int dayOfWeek, boolean persian) {
        return (persian ? PERSIAN_WEEK : LATIN_WEEK)[dayOfWeek % 7];
    }

    /** @param fromMonday the day of week, from 0 for Monday */
    public static String weekdayName(int fromMonday, String gregorian) {
        return isOn() ? weekdayName((fromMonday + 1) % 7 + 1, inPersian()) : gregorian;
    }

    /** The heads of the columns of a month view, in the order of {@link #weekColumn}; Telegram's own are given from Monday. */
    public static String[] weekFromMonday(String... days) {
        return isOn() ? (inPersian() ? PERSIAN_WEEK_SHORT : LATIN_WEEK_SHORT) : days;
    }

    // Birthdays: Telegram keeps them in the Gregorian calendar, with or without a year

    private static final int HAS_YEAR = 1;

    /** The same birthday with a Shamsi day, month and year, to show it or to edit it. */
    public static TLGen_Birthday birthdayToShow(TLGen_Birthday birthday) {
        if (!isOn() || birthday == null) {
            return birthday;
        }
        final boolean hasYear = (birthday.flags & HAS_YEAR) != 0;
        final Calendar gregorian = new GregorianCalendar(hasYear ? birthday.year : thisYear(), birthday.month - 1, birthday.day);
        final ShamsiCalendar shamsi = new ShamsiCalendar();
        shamsi.setTimeInMillis(gregorian.getTimeInMillis());
        return birthday(birthday.flags, shamsi);
    }

    /** The way back from {@link #birthdayToShow}. */
    public static TLGen_Birthday birthdayToSave(TLGen_Birthday shown) {
        if (!isOn() || shown == null) {
            return shown;
        }
        final Calendar gregorian = new GregorianCalendar();
        final ShamsiCalendar shamsi = new ShamsiCalendar();
        shamsi.clear();
        if ((shown.flags & HAS_YEAR) != 0) {
            shamsi.set(shown.year, shown.month - 1, shown.day);
            gregorian.setTimeInMillis(shamsi.getTimeInMillis());
        } else {
            // the day that falls in this Gregorian year, as birthdayToShow reads it
            final int thisYear = thisYear();
            for (int year = thisYear - 621; year >= thisYear - 622; year--) {
                shamsi.set(year, shown.month - 1, Math.min(shown.day, ShamsiCalendar.monthLength(year, shown.month - 1)));
                gregorian.setTimeInMillis(shamsi.getTimeInMillis());
                if (gregorian.get(Calendar.YEAR) == thisYear) {
                    break;
                }
            }
        }
        return birthday(shown.flags, gregorian);
    }

    private static int thisYear() {
        return new GregorianCalendar().get(Calendar.YEAR);
    }

    private static TLGen_Birthday birthday(int flags, Calendar date) {
        final TLGen_Birthday birthday = new TLGen_Birthday();
        birthday.flags = flags;
        birthday.day = date.get(Calendar.DAY_OF_MONTH);
        birthday.month = date.get(Calendar.MONTH) + 1;
        if ((flags & HAS_YEAR) != 0) {
            birthday.year = date.get(Calendar.YEAR);
        }
        return birthday;
    }

    // Dates typed in the search

    /** The query with Latin digits and the year at the end, the form that the search reads: ۱۴۰۵/۱۰/۱۰ becomes 10/10/1405. */
    public static String searchQuery(String query) {
        if (!isOn()) {
            return query;
        }
        final StringBuilder q = new StringBuilder(query);
        for (int i = 0; i < q.length(); i++) {
            final char c = q.charAt(i);
            if (c >= '۰' && c <= '۹') {
                q.setCharAt(i, (char) (c - '۰' + '0'));
            } else if (c >= '٠' && c <= '٩') {
                q.setCharAt(i, (char) (c - '٠' + '0'));
            }
        }
        final Matcher m = YEAR_FIRST.matcher(q);
        return m.matches() ? m.group(4) + m.group(2) + m.group(3) + m.group(2) + m.group(1) : q.toString();
    }

    /** The month from 0 whose name, in Persian or in Latin letters, starts with the lowercase query; -1 if there is none. */
    public static int searchMonth(String query) {
        for (int i = 0; i < 12; i++) {
            if (PERSIAN[i].startsWith(query) || LATIN[i].toLowerCase(java.util.Locale.ROOT).startsWith(query)) {
                return i;
            }
        }
        return -1;
    }

    /** 1405 for 5 and 05, 1399 for 99; a two-digit year is in this century or the one before. */
    public static int fullYear(int twoDigits) {
        return twoDigits + (isOn() ? twoDigits < 50 ? 1400 : 1300 : 2000);
    }
}
