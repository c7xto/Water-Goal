package app.zevwater;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The water reminder's rules, with no Android code, so they can be tested with plain Java.
 * All times are local wall-clock times passed in by the caller.
 *
 * Rules: one tap logs one glass; a glass counts for the calendar day it was drunk on.
 * Reminders come every N minutes inside the waking hours, counted from the last glass or
 * the last reminder (whichever is later), and stop for the day once the goal is reached.
 * If the phone was off when a reminder was due, one reminder comes as soon as it is back
 * (not a pile of them). Goals outside 1 to 5 litres are refused, so a typo like 30 L
 * cannot be saved. Everything, including a reminder that is showing, survives restarts.
 */
public final class WaterCore {

    public enum Tick { NONE, REMIND, HIDE }

    public static final int GOAL_MIN = 1000, GOAL_MAX = 5000, GOAL_STEP = 250;
    public static final int GLASS_MIN = 100, GLASS_MAX = 1000, GLASS_STEP = 50;
    public static final int INTERVAL_MIN = 30, INTERVAL_MAX = 240, INTERVAL_STEP = 15;
    public static final int WINDOW_STEP = 30;          // minutes, for the waking-hours steppers
    public static final int MIN_WINDOW = 60;           // waking hours are at least an hour long
    public static final int DAY_MINUTES = 24 * 60;
    public static final int KEEP_DAYS = 35;            // history kept (the screen shows 7)

    /** One logged glass. */
    public static final class Drink {
        public final LocalDateTime at;
        public final int ml;
        Drink(LocalDateTime at, int ml) { this.at = at; this.ml = ml; }
    }

    private int goalMl = 2000, glassMl = 250, intervalMin = 60;
    private int startMin = 8 * 60, endMin = 22 * 60;   // waking hours: start inclusive, end exclusive
    private boolean remindersOn = true;
    private final List<Drink> drinks = new ArrayList<>(); // in the order they were logged
    private LocalDateTime lastReminder;
    private boolean showing;                           // a reminder notification is up

    // ---- goal safety ----

    public static boolean goalInRange(int ml) { return ml >= GOAL_MIN && ml <= GOAL_MAX; }

    /** The nearest safe goal: anything below 1 L becomes 1 L, anything above 5 L becomes 5 L. */
    public static int capGoal(long ml) { return (int) Math.max(GOAL_MIN, Math.min(GOAL_MAX, ml)); }

    // ---- settings ----

    public void setGoal(int ml) {
        if (!goalInRange(ml)) throw new IllegalArgumentException("goal must be " + GOAL_MIN + "-" + GOAL_MAX + " ml");
        goalMl = ml;
    }

    public void setGlass(int ml) {
        if (ml < GLASS_MIN || ml > GLASS_MAX) throw new IllegalArgumentException("bad glass size");
        glassMl = ml;
    }

    public void setInterval(int minutes) {
        if (minutes < INTERVAL_MIN || minutes > INTERVAL_MAX) throw new IllegalArgumentException("bad interval");
        intervalMin = minutes;
    }

    /** Waking hours in minutes after midnight; {@code end} may be 1440 (midnight). */
    public void setWindow(int start, int end) {
        if (!windowOk(start, end)) throw new IllegalArgumentException("bad waking hours");
        startMin = start;
        endMin = end;
    }

    static boolean windowOk(int start, int end) {
        return start >= 0 && end <= DAY_MINUTES && end - start >= MIN_WINDOW;
    }

    /** Switching reminders on starts the timer now, so it never fires straight away. */
    public void setRemindersOn(boolean on, LocalDateTime now) {
        if (on && !remindersOn) lastReminder = now;
        remindersOn = on;
    }

    /** Fresh start (first launch): the first reminder comes one interval from now. */
    public void startTimer(LocalDateTime now) { lastReminder = now; }

    // ---- actions ----

    /** Logs one glass now; returns today's total in ml. A showing reminder goes away. */
    public int drink(LocalDateTime now) {
        drinks.add(new Drink(now, glassMl));
        showing = false;
        return todayMl(now);
    }

    /** Removes the most recent glass of today. False if nothing was logged today. */
    public boolean undo(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        for (int i = drinks.size() - 1; i >= 0; i--) {
            if (drinks.get(i).at.toLocalDate().equals(today)) {
                drinks.remove(i);
                return true;
            }
        }
        return false;
    }

    /** The user swiped the reminder away. The next one still comes after the normal interval. */
    public void dismiss() { showing = false; }

    /**
     * Re-checks the reminder. REMIND: post the reminder now. HIDE: take a showing reminder
     * down (goal reached, waking hours over, new day or reminders switched off).
     */
    public Tick tick(LocalDateTime now) {
        prune(now);
        if (lastReminder != null && lastReminder.isAfter(now)) lastReminder = now; // clock moved back
        LocalDate today = now.toLocalDate();
        if (showing && (!remindersOn || goalReached(now) || !inWindow(now)
                || lastReminder == null || !lastReminder.toLocalDate().equals(today))) {
            showing = false;
            return Tick.HIDE;
        }
        LocalDateTime due = nextReminder(now);
        if (due != null && !now.isBefore(due)) {
            lastReminder = now;
            showing = true;
            return Tick.REMIND;
        }
        return Tick.NONE;
    }

    private void prune(LocalDateTime now) {
        LocalDate oldest = now.toLocalDate().minusDays(KEEP_DAYS);
        drinks.removeIf(d -> d.at.toLocalDate().isBefore(oldest));
    }

    // ---- queries ----

    /**
     * When the next reminder goes off (now, if one is overdue), or null when reminders are
     * off. After the goal is reached, or after the waking hours, that is tomorrow morning.
     */
    public LocalDateTime nextReminder(LocalDateTime now) {
        if (!remindersOn) return null;
        LocalDate today = now.toLocalDate();
        LocalDateTime start = at(today, startMin), end = at(today, endMin);
        if (!goalReached(now)) {
            LocalDateTime base = later(lastDrinkOn(today), lastReminder != null
                    && lastReminder.toLocalDate().equals(today) ? lastReminder : null);
            if (base != null && base.isAfter(now)) base = now; // logged "in the future": clock moved back
            LocalDateTime due = base == null ? start : base.plusMinutes(intervalMin);
            if (due.isBefore(start)) due = start;
            if (due.isBefore(now)) due = now;                 // missed while the phone was off: once, now
            if (due.isBefore(end)) return due;
        }
        return at(today.plusDays(1), startMin);
    }

    /** When the system should next wake the app: the next reminder, or the end of the waking hours to take a showing reminder down. */
    public LocalDateTime nextWake(LocalDateTime now) {
        LocalDateTime next = nextReminder(now);
        if (showing) {
            LocalDateTime end = at(now.toLocalDate(), endMin);
            if (end.isBefore(now)) end = now;
            if (next == null || end.isBefore(next)) next = end;
        }
        return next;
    }

    public boolean inWindow(LocalDateTime now) {
        int m = now.getHour() * 60 + now.getMinute();
        return m >= startMin && m < endMin;
    }

    public int todayMl(LocalDateTime now) { return dayMl(now.toLocalDate()); }

    public int dayMl(LocalDate day) {
        int sum = 0;
        for (Drink d : drinks) if (d.at.toLocalDate().equals(day)) sum += d.ml;
        return sum;
    }

    public int glassesToday(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        int n = 0;
        for (Drink d : drinks) if (d.at.toLocalDate().equals(today)) n++;
        return n;
    }

    public boolean goalReached(LocalDateTime now) { return todayMl(now) >= goalMl; }

    /** The goal in glasses of the current size, rounded up. */
    public int goalGlasses() { return (goalMl + glassMl - 1) / glassMl; }

    /** Total ml for each of the last {@code days} days, oldest first, ending with today. */
    public int[] history(LocalDateTime now, int days) {
        int[] out = new int[days];
        LocalDate today = now.toLocalDate();
        for (int i = 0; i < days; i++) out[i] = dayMl(today.minusDays(days - 1 - i));
        return out;
    }

    /** The most recent glass of today, or null. */
    public Drink lastToday(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        for (int i = drinks.size() - 1; i >= 0; i--) if (drinks.get(i).at.toLocalDate().equals(today)) return drinks.get(i);
        return null;
    }

    private LocalDateTime lastDrinkOn(LocalDate day) {
        LocalDateTime last = null;
        for (Drink d : drinks) if (d.at.toLocalDate().equals(day)) last = later(last, d.at);
        return last;
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime at(LocalDate day, int minutes) {
        return minutes >= DAY_MINUTES ? day.plusDays(1).atStartOfDay() : day.atTime(LocalTime.of(minutes / 60, minutes % 60));
    }

    public int goalMl() { return goalMl; }
    public int glassMl() { return glassMl; }
    public int intervalMin() { return intervalMin; }
    public int startMin() { return startMin; }
    public int endMin() { return endMin; }
    public boolean remindersOn() { return remindersOn; }
    public boolean showing() { return showing; }
    public LocalDateTime lastReminder() { return lastReminder; }

    // ---- saving ----

    public String save() {
        StringBuilder s = new StringBuilder();
        put(s, "version", 1);
        put(s, "goal", goalMl);
        put(s, "glass", glassMl);
        put(s, "interval", intervalMin);
        put(s, "start", startMin);
        put(s, "end", endMin);
        put(s, "on", remindersOn);
        put(s, "lastReminder", lastReminder);
        put(s, "showing", showing);
        for (Drink d : drinks) put(s, "drink", d.at + "," + d.ml);
        return s.toString();
    }

    private static void put(StringBuilder s, String key, Object value) {
        s.append(key).append('=').append(value == null ? "" : value).append('\n');
    }

    /** Reads saved text; null if it is missing, half-written, corrupted or out of the safe ranges. */
    public static WaterCore load(String text) {
        if (text == null) return null;
        try {
            WaterCore c = new WaterCore();
            boolean version = false;
            int seen = 0;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq), v = line.substring(eq + 1);
                switch (k) {
                    case "version": version = "1".equals(v); break;
                    case "goal": c.setGoal(Integer.parseInt(v)); seen |= 1; break;
                    case "glass": c.setGlass(Integer.parseInt(v)); seen |= 2; break;
                    case "interval": c.setInterval(Integer.parseInt(v)); seen |= 4; break;
                    case "start": c.startMin = Integer.parseInt(v); seen |= 8; break;
                    case "end": c.endMin = Integer.parseInt(v); seen |= 16; break;
                    case "on": c.remindersOn = bool(v); seen |= 32; break;
                    case "lastReminder": c.lastReminder = v.isEmpty() ? null : LocalDateTime.parse(v); seen |= 64; break;
                    case "showing": c.showing = bool(v); seen |= 128; break;
                    case "drink":
                        int comma = v.indexOf(',');
                        int ml = Integer.parseInt(v.substring(comma + 1));
                        if (ml < GLASS_MIN || ml > GLASS_MAX) return null;
                        c.drinks.add(new Drink(LocalDateTime.parse(v.substring(0, comma)), ml));
                        break;
                    default: break; // a newer version's extra key: ignore
                }
            }
            if (!version || seen != 255 || !windowOk(c.startMin, c.endMin)) return null;
            return c;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean bool(String v) {
        if ("true".equals(v)) return true;
        if ("false".equals(v)) return false;
        throw new IllegalArgumentException("not a boolean: " + v);
    }
}
