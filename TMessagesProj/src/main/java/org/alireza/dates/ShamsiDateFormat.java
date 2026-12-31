package org.alireza.dates;

import org.telegram.messenger.time.FastDateFormat;

import java.text.FieldPosition;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** A date format of Telegram that writes Shamsi dates while they are switched on, and what it always wrote while they aren't. */
public final class ShamsiDateFormat extends FastDateFormat {

    private final String shamsiPattern;
    /** By language and month, since the name of the month is a plain text in the pattern. */
    private final FastDateFormat[][] byMonth = new FastDateFormat[2][12];

    private ShamsiDateFormat(FastDateFormat original) {
        super(original.getPattern(), original.getTimeZone(), original.getLocale());
        shamsiPattern = shamsiPattern(original.getPattern());
    }

    /** The format itself if it has no date in it, only a time or a day of week. */
    public static FastDateFormat of(FastDateFormat format) {
        return hasDate(format.getPattern()) ? new ShamsiDateFormat(format) : format;
    }

    public static FastDateFormat of(String pattern) {
        return of(FastDateFormat.getInstance(pattern, Locale.getDefault()));
    }

    // Patterns

    private static boolean hasDate(String pattern) {
        return !letters(pattern).replaceAll("[^yMLdD]", "").isEmpty();
    }

    /** The pattern without its quoted texts. */
    private static String letters(String pattern) {
        return pattern.replaceAll("'[^']*'", "");
    }

    /** Dates in numbers only are written as in Persian, 1405/10/10, since 10.10.05 doesn't say which number is the year. */
    static String shamsiPattern(String pattern) {
        if (pattern.matches("[yMd./\\-\\s]+") && !pattern.contains("MMM") && pattern.contains("M") && pattern.contains("d")) {
            return pattern.contains("y") ? "yyyy/MM/dd" : "MM/dd";
        }
        return pattern;
    }

    /** Puts the name in the place of every MMM, MMMM, LLL and LLLL, outside of quotes. */
    static String withMonthName(String pattern, String name) {
        final StringBuilder out = new StringBuilder();
        boolean quoted = false;
        boolean afterName = false;
        for (int i = 0; i < pattern.length(); ) {
            final char c = pattern.charAt(i);
            int end = i + 1;
            if (c == '\'') {
                quoted = !quoted;
                if (afterName) { // one text with the name: two quotes in a row would be an apostrophe
                    out.setLength(out.length() - 1);
                    afterName = false;
                    i = end;
                    continue;
                }
            } else if (!quoted && (c == 'M' || c == 'L')) {
                while (end < pattern.length() && pattern.charAt(end) == c) {
                    end++;
                }
                if (end - i >= 3) {
                    if (out.length() > 0 && out.charAt(out.length() - 1) == '\'') {
                        out.setLength(out.length() - 1);
                    } else {
                        out.append('\'');
                    }
                    out.append(name).append('\'');
                    afterName = true;
                    i = end;
                    continue;
                }
            }
            afterName = false;
            out.append(pattern, i, end);
            i = end;
        }
        return out.toString();
    }

    private String shamsi(ShamsiCalendar calendar) {
        final boolean persian = ShamsiDates.inPersian();
        final int month = calendar.get(Calendar.MONTH);
        final FastDateFormat[] formats = byMonth[persian ? 1 : 0];
        FastDateFormat format = formats[month];
        if (format == null) {
            format = FastDateFormat.getInstance(withMonthName(shamsiPattern, ShamsiDates.monthName(month, persian)), getTimeZone(), getLocale());
            formats[month] = format;
        }
        return format.format(calendar);
    }

    // FastDateFormat

    @Override
    public String format(long millis) {
        if (!ShamsiDates.isOn()) {
            return super.format(millis);
        }
        final ShamsiCalendar calendar = new ShamsiCalendar(getTimeZone());
        calendar.setTimeInMillis(millis);
        return shamsi(calendar);
    }

    @Override
    public String format(Date date) {
        return format(date.getTime());
    }

    @Override
    public String format(Calendar calendar) {
        if (!ShamsiDates.isOn()) {
            return super.format(calendar);
        }
        final ShamsiCalendar shamsi = new ShamsiCalendar(calendar.getTimeZone());
        shamsi.setTimeInMillis(calendar.getTimeInMillis());
        return shamsi(shamsi);
    }

    @Override
    public StringBuffer format(long millis, StringBuffer buf) {
        return buf.append(format(millis));
    }

    @Override
    public StringBuffer format(Date date, StringBuffer buf) {
        return buf.append(format(date));
    }

    @Override
    public StringBuffer format(Calendar calendar, StringBuffer buf) {
        return buf.append(format(calendar));
    }

    @Override
    public StringBuffer format(Object obj, StringBuffer toAppendTo, FieldPosition pos) {
        if (obj instanceof Date) {
            return format((Date) obj, toAppendTo);
        } else if (obj instanceof Calendar) {
            return format((Calendar) obj, toAppendTo);
        } else if (obj instanceof Long) {
            return format(((Long) obj).longValue(), toAppendTo);
        }
        return super.format(obj, toAppendTo, pos);
    }
}
