package org.alireza.dates;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 * The Persian solar (Shamsi) calendar behind the usual {@link Calendar} fields: YEAR, MONTH (0 is Farvardin), DAY_OF_MONTH and
 * DAY_OF_YEAR are Shamsi, the time of day and the day of week are the same as in the Gregorian one. Code that asks a calendar
 * for its fields works with it unchanged.
 */
public final class ShamsiCalendar extends Calendar {

    /** Days in 33 years, 8 of which are leap. */
    private static final int CYCLE_DAYS = 33 * 365 + 8;
    /** 1 Farvardin 1 in days from 1 January 1970. */
    private static final long FIRST_DAY = -492268;

    /** Does the time zone, the time of day and the week. Not a state: the time of this calendar is copied to it before each use. */
    private GregorianCalendar gregorian;

    public ShamsiCalendar() {
        this(TimeZone.getDefault());
    }

    public ShamsiCalendar(TimeZone zone) {
        setTimeZone(zone);
        setTimeInMillis(System.currentTimeMillis());
    }

    // The arithmetic of years, months and days

    public static boolean isLeapYear(int year) {
        switch (Math.floorMod(year, 33)) {
            case 1: case 5: case 9: case 13: case 17: case 22: case 26: case 30:
                return true;
            default:
                return false;
        }
    }

    /** @param month from 0; a month outside of the year is one of the years around it */
    public static int monthLength(int year, int month) {
        year += Math.floorDiv(month, 12);
        month = Math.floorMod(month, 12);
        return month < 6 ? 31 : month < 11 || isLeapYear(year) ? 30 : 29;
    }

    private static int daysBeforeMonth(int month) {
        return month <= 6 ? month * 31 : 186 + (month - 6) * 30;
    }

    /** The first day of the year, in days from 1 January 1970. */
    private static long yearStart(int year) {
        final int cycle = Math.floorDiv(year - 1, 33);
        long day = FIRST_DAY + (long) cycle * CYCLE_DAYS;
        for (int y = cycle * 33 + 1; y < year; y++) {
            day += isLeapYear(y) ? 366 : 365;
        }
        return day;
    }

    private static int yearOf(long epochDay) {
        int year = (int) Math.floorDiv((epochDay - FIRST_DAY) * 33, (long) CYCLE_DAYS) + 1;
        while (epochDay < yearStart(year)) {
            year--;
        }
        while (epochDay >= yearStart(year + 1)) {
            year++;
        }
        return year;
    }

    // Calendar

    private GregorianCalendar gregorian() {
        if (gregorian == null) {
            gregorian = new GregorianCalendar(getTimeZone());
        }
        gregorian.setTimeZone(getTimeZone());
        gregorian.setFirstDayOfWeek(getFirstDayOfWeek());
        gregorian.setMinimalDaysInFirstWeek(getMinimalDaysInFirstWeek());
        return gregorian;
    }

    private GregorianCalendar gregorianNow() {
        final long millis = getTimeInMillis();
        final GregorianCalendar c = gregorian();
        c.setTimeInMillis(millis);
        return c;
    }

    @Override
    protected void computeFields() {
        final GregorianCalendar c = gregorian();
        c.setTimeInMillis(time);
        for (int field = 0; field < FIELD_COUNT; field++) {
            fields[field] = c.get(field);
            isSet[field] = true;
        }
        final long epochDay = Math.floorDiv(time + c.get(ZONE_OFFSET) + c.get(DST_OFFSET), 86400000L);
        final int year = yearOf(epochDay);
        final int dayOfYear = (int) (epochDay - yearStart(year));
        final int month = dayOfYear < 186 ? dayOfYear / 31 : 6 + (dayOfYear - 186) / 30;
        fields[YEAR] = year;
        fields[MONTH] = month;
        fields[DAY_OF_MONTH] = dayOfYear - daysBeforeMonth(month) + 1;
        fields[DAY_OF_YEAR] = dayOfYear + 1;
    }

    private int fieldOr(int field, int unset) {
        return isSet[field] ? fields[field] : unset;
    }

    @Override
    protected void computeTime() {
        final int months = fieldOr(MONTH, 0);
        final int year = fieldOr(YEAR, 1348) + Math.floorDiv(months, 12);
        final long epochDay = yearStart(year) + daysBeforeMonth(Math.floorMod(months, 12)) + fieldOr(DAY_OF_MONTH, 1) - 1;
        final GregorianCalendar c = gregorian();
        c.clear();
        // the Gregorian calendar takes a day outside of its month too
        c.set(1970, JANUARY, 1 + (int) epochDay, fieldOr(HOUR_OF_DAY, 0), fieldOr(MINUTE, 0), fieldOr(SECOND, 0));
        c.set(MILLISECOND, fieldOr(MILLISECOND, 0));
        time = c.getTimeInMillis();
    }

    @Override
    public void set(int field, int value) {
        switch (field) {
            case YEAR: case MONTH: case DAY_OF_MONTH: case HOUR_OF_DAY: case MINUTE: case SECOND: case MILLISECOND:
                super.set(field, value);
                break;
            case DAY_OF_YEAR:
                super.set(MONTH, 0);
                super.set(DAY_OF_MONTH, value);
                break;
            default: {
                final GregorianCalendar c = gregorianNow();
                c.set(field, value);
                setTimeInMillis(c.getTimeInMillis());
            }
        }
    }

    @Override
    public void add(int field, int amount) {
        if (field == YEAR || field == MONTH) {
            final int months = get(MONTH) + (field == MONTH ? amount : 0);
            final int year = get(YEAR) + (field == YEAR ? amount : 0) + Math.floorDiv(months, 12);
            final int month = Math.floorMod(months, 12);
            final int day = Math.min(get(DAY_OF_MONTH), monthLength(year, month));
            set(year, month, day);
            get(YEAR);
        } else {
            final GregorianCalendar c = gregorianNow();
            c.add(field, amount);
            setTimeInMillis(c.getTimeInMillis());
        }
    }

    @Override
    public void roll(int field, boolean up) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int getActualMaximum(int field) {
        if (field == DAY_OF_MONTH) {
            // the month that was set, also while the day of month is still one that it doesn't have
            return isSet[MONTH] ? monthLength(fieldOr(YEAR, 1348), fields[MONTH]) : 31;
        } else if (field == DAY_OF_YEAR) {
            return isLeapYear(get(YEAR)) ? 366 : 365;
        } else if (field == YEAR || field == MONTH) {
            return getMaximum(field);
        }
        return gregorianNow().getActualMaximum(field);
    }

    @Override
    public int getMinimum(int field) {
        return field == YEAR ? 1 : gregorian().getMinimum(field);
    }

    @Override
    public int getMaximum(int field) {
        return gregorian().getMaximum(field);
    }

    @Override
    public int getGreatestMinimum(int field) {
        return field == YEAR ? 1 : gregorian().getGreatestMinimum(field);
    }

    @Override
    public int getLeastMaximum(int field) {
        return field == DAY_OF_MONTH ? 29 : gregorian().getLeastMaximum(field);
    }

    @Override
    public Object clone() {
        final ShamsiCalendar copy = (ShamsiCalendar) super.clone();
        copy.gregorian = null;
        return copy;
    }
}
