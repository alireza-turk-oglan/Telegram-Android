package org.alireza.dates;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

public class ShamsiCalendarTest {

    private static final TimeZone TEHRAN = TimeZone.getTimeZone("Asia/Tehran");

    private static ShamsiCalendar at(int year, int month, int day, int hour, int minute) {
        final GregorianCalendar g = new GregorianCalendar(TEHRAN);
        g.clear();
        g.set(year, month - 1, day, hour, minute);
        final ShamsiCalendar c = new ShamsiCalendar(TEHRAN);
        c.setTimeInMillis(g.getTimeInMillis());
        return c;
    }

    private static String text(Calendar c) {
        return c.get(Calendar.YEAR) + "/" + (c.get(Calendar.MONTH) + 1) + "/" + c.get(Calendar.DAY_OF_MONTH);
    }

    @Test
    public void readsKnownDates() {
        assertEquals("1348/10/11", text(at(1970, 1, 1, 0, 0)));
        assertEquals("1357/11/22", text(at(1979, 2, 11, 12, 0)));
        assertEquals("1399/12/30", text(at(2021, 3, 20, 23, 59)));
        assertEquals("1400/1/1", text(at(2021, 3, 21, 0, 0)));
        assertEquals("1403/1/1", text(at(2024, 3, 20, 0, 0)));
        assertEquals("1403/12/30", text(at(2025, 3, 20, 23, 59)));
        assertEquals("1404/1/1", text(at(2025, 3, 21, 0, 0)));
        assertEquals("1405/10/10", text(at(2026, 12, 31, 10, 30)));
    }

    @Test
    public void keepsTimeAndWeek() {
        final ShamsiCalendar c = at(2026, 12, 31, 10, 30);
        assertEquals(10, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(30, c.get(Calendar.MINUTE));
        assertEquals(Calendar.THURSDAY, c.get(Calendar.DAY_OF_WEEK));
        assertEquals(286, c.get(Calendar.DAY_OF_YEAR));
    }

    @Test
    public void goesThereAndBackForEachDay() {
        final ShamsiCalendar c = new ShamsiCalendar(TEHRAN);
        for (int y = 1300; y < 1500; y++) {
            for (int m = 0; m < 12; m++) {
                for (int d = 1; d <= ShamsiCalendar.monthLength(y, m); d++) {
                    c.clear();
                    c.set(y, m, d);
                    c.setTimeInMillis(c.getTimeInMillis());
                    assertEquals(y + "/" + (m + 1) + "/" + d, text(c));
                }
            }
        }
    }

    @Test
    public void takesFieldsOutsideOfTheirRange() {
        final ShamsiCalendar c = at(2026, 12, 31, 10, 30);
        c.set(1405, 0, 0);
        assertEquals("1404/12/29", text(c));
        c.set(1405, 12, 0);
        assertEquals("1405/12/29", text(c));
        c.set(1405, -1, 1);
        assertEquals("1404/12/1", text(c));
        c.set(1405, 9, 31);
        assertEquals("1405/11/1", text(c));
    }

    @Test
    public void addsAndLimits() {
        final ShamsiCalendar c = at(2026, 12, 31, 10, 30);
        c.add(Calendar.DAY_OF_YEAR, 80);
        assertEquals("1406/1/1", text(c));
        c.set(1405, 5, 31);
        c.add(Calendar.MONTH, 6);
        assertEquals("1405/12/29", text(c));
        assertEquals(29, c.getActualMaximum(Calendar.DAY_OF_MONTH));
        c.set(1405, 0, 31);
        c.get(Calendar.YEAR);
        c.set(Calendar.MONTH, 11);
        c.set(Calendar.YEAR, 1403);
        assertEquals(30, c.getActualMaximum(Calendar.DAY_OF_MONTH));
        c.set(Calendar.DAY_OF_MONTH, 30);
        assertEquals("1403/12/30", text(c));
    }

    @Test
    public void writesPatterns() {
        assertEquals("yyyy/MM/dd", ShamsiDateFormat.shamsiPattern("dd.MM.yy"));
        assertEquals("MM/dd", ShamsiDateFormat.shamsiPattern("dd.MM"));
        assertEquals("dd MMM yyyy", ShamsiDateFormat.shamsiPattern("dd MMM yyyy"));
        assertEquals("d 'Dey' yyyy", ShamsiDateFormat.withNames("d MMMM yyyy", "Dey", "Jomeh"));
        assertEquals("'on Mars'd 'Dey' MM", ShamsiDateFormat.withNames("'on Mars'd LLL MM", "Dey", "Jomeh"));
        assertEquals("'onDeyat' HH", ShamsiDateFormat.withNames("'on'MMM'at' HH", "Dey", "Jomeh"));
        assertEquals("'Jomeh', d 'Dey'", ShamsiDateFormat.withNames("EEE, d MMM", "Dey", "Jomeh"));
        assertEquals("'JomehDey'", ShamsiDateFormat.withNames("EEEEMMM", "Dey", "Jomeh"));
    }

    @Test
    public void namesTheDaysOfWeek() {
        assertEquals("Chaharshanbe", ShamsiDates.weekdayName(Calendar.WEDNESDAY, false));
        assertEquals("چهارشنبه", ShamsiDates.weekdayName(Calendar.WEDNESDAY, true));
        assertEquals("شنبه", ShamsiDates.weekdayName(Calendar.SATURDAY, true));
        assertEquals("جمعه", ShamsiDates.weekdayName(Calendar.FRIDAY, true));
    }
}
