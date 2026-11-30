package app.zevwater;

import android.content.Context;
import android.text.format.DateFormat;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Number and time formatting in the phone's language and 12/24-hour setting. */
final class Fmt {
    private Fmt() {}

    /** 1250 -> "1.25" (litres, up to two decimals, local decimal sign). */
    static String litres(int ml) {
        DecimalFormat f = (DecimalFormat) NumberFormat.getNumberInstance(Locale.getDefault());
        f.applyPattern("0.##");
        return f.format(ml / 1000.0);
    }

    static String litresUnit(int ml) { return litres(ml) + " L"; }

    /** 250 -> "250 ml". */
    static String ml(int ml) { return NumberFormat.getIntegerInstance(Locale.getDefault()).format(ml) + " ml"; }

    /** Minutes after midnight -> "08:00" or "8:00 AM"; 1440 is shown as midnight. */
    static String clock(Context ctx, int minutes) {
        LocalTime t = LocalTime.of(minutes / 60 % 24, minutes % 60);
        String pattern = DateFormat.is24HourFormat(ctx) ? "HH:mm" : "h:mm a";
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
    }

    static String clock(Context ctx, LocalTime t) { return clock(ctx, t.getHour() * 60 + t.getMinute()); }

    /** 90 -> "1 h 30 min". */
    static String minutes(int m) {
        if (m < 60) return m + " min";
        return m % 60 == 0 ? (m / 60) + " h" : (m / 60) + " h " + (m % 60) + " min";
    }

    /** "in 58 min", rounded up so "in 0 min" never shows. */
    static String inWords(Duration d) {
        long m = (d.getSeconds() + 59) / 60;
        if (m < 1) return "now";
        return "in " + minutes((int) Math.min(m, Integer.MAX_VALUE));
    }
}
