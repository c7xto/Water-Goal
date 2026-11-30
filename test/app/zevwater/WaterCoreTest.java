package app.zevwater;

import java.time.LocalDateTime;
import java.util.Arrays;

import app.zevwater.WaterCore.Tick;

/** Plain-Java tests for WaterCore, run by build.ps1. Exit code 1 on failure. */
public final class WaterCoreTest {

    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + what); }
    }

    private static void eq(Object expected, Object actual, String what) {
        check(expected == null ? actual == null : expected.equals(actual), what + " (expected " + expected + ", got " + actual + ")");
    }

    private static void throwsIAE(Runnable r, String what) {
        try { r.run(); check(false, what + " (no exception)"); }
        catch (IllegalArgumentException e) { check(true, what); }
    }

    // Day 30 = 2026-11-30.
    private static LocalDateTime at(int day, int h, int m) { return LocalDateTime.of(2026, 11, 30, h, m).plusDays(day - 30); }

    /** Defaults: 2 L goal, 250 ml glass, every 60 min, 08:00-22:00, reminders on, timer from 07:00. */
    private static WaterCore fresh() {
        WaterCore c = new WaterCore();
        c.startTimer(at(30, 7, 0));
        return c;
    }

    private static WaterCore reload(WaterCore c) { return WaterCore.load(c.save()); }

    public static void main(String[] args) {
        goalCap();
        settingsRanges();
        progress();
        undo();
        reminderWindow();
        intervalFromLastGlass();
        missedWhilePhoneOff();
        stopAfterGoal();
        hideShowing();
        midnightRollover();
        timeZoneChange();
        clockMovedBack();
        switchOnOff();
        restore();
        corrupted();
        historyAndPrune();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void goalCap() {
        eq(5000, WaterCore.capGoal(30000), "30 L is capped to 5 L");
        eq(1000, WaterCore.capGoal(300), "300 ml is raised to 1 L");
        eq(1000, WaterCore.capGoal(-5), "negative goal raised to 1 L");
        eq(5000, WaterCore.capGoal(Long.MAX_VALUE), "huge number capped");
        eq(2500, WaterCore.capGoal(2500), "safe goal unchanged");
        check(!WaterCore.goalInRange(30000), "30 L is out of range");
        check(WaterCore.goalInRange(1000) && WaterCore.goalInRange(5000), "1 L and 5 L are in range");
        WaterCore c = fresh();
        throwsIAE(() -> c.setGoal(30000), "setGoal(30 L) refused");
        throwsIAE(() -> c.setGoal(999), "setGoal(999 ml) refused");
        eq(2000, c.goalMl(), "refused goal leaves the old goal");
        c.setGoal(3000);
        eq(3000, c.goalMl(), "3 L accepted");
    }

    static void settingsRanges() {
        WaterCore c = fresh();
        throwsIAE(() -> c.setGlass(50), "glass 50 ml refused");
        throwsIAE(() -> c.setGlass(1500), "glass 1.5 L refused");
        throwsIAE(() -> c.setInterval(10), "interval 10 min refused");
        throwsIAE(() -> c.setInterval(300), "interval 5 h refused");
        throwsIAE(() -> c.setWindow(22 * 60, 8 * 60), "window ending before it starts refused");
        throwsIAE(() -> c.setWindow(600, 630), "window shorter than an hour refused");
        throwsIAE(() -> c.setWindow(-30, 600), "negative start refused");
        throwsIAE(() -> c.setWindow(600, 1470), "end after midnight refused");
        c.setWindow(7 * 60, 24 * 60);
        eq(1440, c.endMin(), "window may run to midnight");
    }

    static void progress() {
        WaterCore c = fresh();
        eq(0, c.todayMl(at(30, 9, 0)), "nothing yet");
        eq(250, c.drink(at(30, 9, 0)), "first glass 250");
        c.setGlass(500);
        eq(750, c.drink(at(30, 9, 30)), "second glass uses the new size");
        eq(2, c.glassesToday(at(30, 10, 0)), "two glasses");
        eq(4, c.goalGlasses(), "2 L in 500 ml glasses is 4");
        c.setGlass(300);
        eq(7, c.goalGlasses(), "2 L in 300 ml glasses rounds up to 7");
        check(!c.goalReached(at(30, 10, 0)), "goal not reached at 750 ml");
        eq(30, c.lastToday(at(30, 10, 0)).at.getMinute(), "last glass is the 9:30 one");
    }

    static void undo() {
        WaterCore c = fresh();
        check(!c.undo(at(30, 9, 0)), "undo with nothing today is false");
        c.drink(at(29, 21, 0));
        check(!c.undo(at(30, 9, 0)), "undo never removes yesterday's glass");
        eq(250, c.dayMl(at(29, 0, 0).toLocalDate()), "yesterday kept");
        c.drink(at(30, 9, 0));
        c.setGlass(400);
        c.drink(at(30, 9, 5));
        check(c.undo(at(30, 9, 6)), "undo today");
        eq(250, c.todayMl(at(30, 9, 6)), "undo removed the most recent (400 ml) glass");
        check(c.undo(at(30, 9, 7)), "undo again");
        eq(0, c.todayMl(at(30, 9, 7)), "today empty");
        // Undo below the goal brings reminders back today.
        WaterCore g = fresh();
        g.setGoal(1000);
        for (int i = 0; i < 4; i++) g.drink(at(30, 9, i));
        eq(at(31, 8, 0), g.nextReminder(at(30, 9, 10)), "goal reached: next reminder tomorrow");
        g.undo(at(30, 9, 10));
        eq(at(30, 10, 2), g.nextReminder(at(30, 9, 10)), "after undo: an hour after the last remaining glass");
    }

    static void reminderWindow() {
        WaterCore c = fresh();
        eq(at(30, 8, 0), c.nextReminder(at(30, 7, 30)), "first reminder when waking hours start");
        eq(Tick.NONE, c.tick(at(30, 7, 59)), "nothing before 08:00");
        eq(Tick.REMIND, c.tick(at(30, 8, 0)), "reminds at 08:00");
        check(c.showing(), "showing after a reminder");
        eq(Tick.NONE, c.tick(at(30, 8, 0)), "only once per reminder");
        eq(at(30, 9, 0), c.nextReminder(at(30, 8, 0)), "ignored reminder repeats after the interval");
        eq(Tick.REMIND, c.tick(at(30, 9, 0)), "reminds again at 09:00");
        // Late evening: an interval running past 22:00 goes to tomorrow morning.
        WaterCore e = fresh();
        e.drink(at(30, 21, 30));
        eq(at(31, 8, 0), e.nextReminder(at(30, 21, 30)), "21:30 + 60 min is after 22:00: tomorrow 08:00");
        eq(Tick.NONE, e.tick(at(30, 23, 0)), "no reminder at night");
        check(!e.inWindow(at(30, 22, 0)) && e.inWindow(at(30, 21, 59)), "22:00 is outside, 21:59 inside");
        // A drink before the window starts the timer: no reminder at exactly 08:00.
        WaterCore m = fresh();
        m.drink(at(30, 7, 50));
        eq(at(30, 8, 50), m.nextReminder(at(30, 7, 55)), "07:50 glass: first reminder 08:50");
    }

    static void intervalFromLastGlass() {
        WaterCore c = fresh();
        c.tick(at(30, 8, 0));
        eq(250, c.drink(at(30, 8, 20)), "drink");
        check(!c.showing(), "drinking takes the reminder down");
        eq(at(30, 9, 20), c.nextReminder(at(30, 8, 20)), "timer restarts from the glass");
        c.setInterval(90);
        eq(at(30, 9, 50), c.nextReminder(at(30, 8, 30)), "new interval applies at once");
    }

    static void missedWhilePhoneOff() {
        WaterCore c = fresh();
        c.drink(at(30, 8, 0));
        eq(Tick.REMIND, c.tick(at(30, 12, 37)), "phone back on at 12:37: one reminder now");
        eq(Tick.NONE, c.tick(at(30, 12, 38)), "not a pile of them");
        eq(at(30, 13, 37), c.nextReminder(at(30, 12, 38)), "then the normal interval");
        WaterCore n = fresh();
        n.drink(at(30, 20, 0));
        eq(Tick.NONE, n.tick(at(30, 23, 0)), "missed reminder is not shown at night");
        eq(at(31, 8, 0), n.nextReminder(at(30, 23, 0)), "it waits for the morning");
        check(n.nextWake(at(30, 23, 0)).isAfter(at(30, 23, 0)), "next wake is in the future (no busy loop)");
    }

    static void stopAfterGoal() {
        WaterCore c = fresh();
        c.tick(at(30, 8, 0));
        for (int i = 0; i < 7; i++) c.drink(at(30, 9, i));
        check(!c.goalReached(at(30, 9, 10)), "7 glasses = 1.75 L, not yet");
        c.tick(at(30, 10, 6));
        check(c.showing(), "reminder showing before the last glass");
        c.drink(at(30, 10, 7));
        check(c.goalReached(at(30, 10, 8)), "8 glasses = 2 L reached");
        eq(Tick.NONE, c.tick(at(30, 11, 30)), "no reminder after the goal");
        eq(Tick.NONE, c.tick(at(30, 21, 0)), "still none in the evening");
        eq(at(31, 8, 0), c.nextReminder(at(30, 12, 0)), "resumes tomorrow 08:00");
        eq(Tick.REMIND, c.tick(at(31, 8, 0)), "and does remind tomorrow");
        // Raising the goal after reaching it brings reminders back.
        WaterCore r = fresh();
        r.setGoal(1000);
        for (int i = 0; i < 4; i++) r.drink(at(30, 9, i));
        r.setGoal(1500);
        eq(at(30, 10, 3), r.nextReminder(at(30, 9, 10)), "higher goal: reminders resume");
    }

    static void hideShowing() {
        WaterCore c = fresh();
        c.drink(at(30, 20, 30));
        eq(Tick.REMIND, c.tick(at(30, 21, 30)), "21:30 reminder");
        eq(at(30, 22, 0), c.nextWake(at(30, 21, 30)), "wake at 22:00 to take it down");
        eq(Tick.HIDE, c.tick(at(30, 22, 0)), "taken down when waking hours end");
        check(!c.showing(), "no longer showing");
        eq(at(31, 8, 0), c.nextWake(at(30, 22, 0)), "then sleep until morning");
        // Goal reached by a glass logged elsewhere: the tick takes the reminder down.
        WaterCore g = fresh();
        g.setGoal(1000);
        g.tick(at(30, 8, 0));
        check(g.showing(), "showing");
        g.dismiss();
        check(!g.showing(), "dismiss hides");
        eq(at(30, 9, 0), g.nextReminder(at(30, 8, 1)), "dismiss does not change the timer");
        g.tick(at(30, 9, 0));
        g.setRemindersOn(false, at(30, 9, 1));
        eq(Tick.HIDE, g.tick(at(30, 9, 1)), "switching reminders off takes it down");
        eq(null, g.nextWake(at(30, 9, 2)), "reminders off: no wake-up at all");
    }

    static void midnightRollover() {
        WaterCore c = fresh();
        c.setGoal(1000);
        for (int i = 0; i < 3; i++) c.drink(at(30, 23, 50 + i));
        eq(750, c.todayMl(at(30, 23, 59)), "23:50 glasses count for that day");
        eq(0, c.todayMl(at(31, 0, 0)), "count starts again at midnight");
        c.drink(at(31, 0, 5));
        eq(250, c.todayMl(at(31, 0, 10)), "00:05 glass counts for the new day");
        eq(750, c.dayMl(at(30, 0, 0).toLocalDate()), "old day keeps its total");
        // Goal reached late yesterday does not silence today.
        WaterCore g = fresh();
        g.setGoal(1000);
        for (int i = 0; i < 4; i++) g.drink(at(30, 21, i));
        check(g.goalReached(at(30, 21, 30)), "goal reached on the 30th");
        eq(at(31, 8, 0), g.nextReminder(at(30, 21, 30)), "tomorrow morning");
        eq(Tick.REMIND, g.tick(at(31, 8, 0)), "reminds on the 31st");
        // Window up to midnight: a showing reminder is taken down at 00:00.
        WaterCore w = fresh();
        w.setWindow(8 * 60, 24 * 60);
        w.drink(at(30, 22, 50));
        eq(Tick.REMIND, w.tick(at(30, 23, 50)), "23:50 reminder");
        eq(at(31, 0, 0), w.nextWake(at(30, 23, 50)), "wake at midnight");
        eq(Tick.HIDE, w.tick(at(31, 0, 0)), "taken down at midnight");
    }

    static void timeZoneChange() {
        // Flying west at 23:30 with the goal reached: local time becomes 19:30 the same day.
        WaterCore w = fresh();
        for (int i = 0; i < 8; i++) w.drink(at(30, 15 + i, 30 - i)); // 2 L by 22:23
        check(w.goalReached(at(30, 19, 30)), "still the same day: goal still reached");
        eq(Tick.NONE, w.tick(at(30, 19, 30)), "no reminder after flying west");
        // Flying east from 21:00: local time becomes 06:30 the next day.
        WaterCore e = fresh();
        e.drink(at(30, 21, 0));
        eq(0, e.todayMl(at(31, 6, 30)), "new day after flying east");
        eq(at(31, 8, 0), e.nextReminder(at(31, 6, 30)), "reminders from 08:00 local time");
        // Flying west across midnight: 00:30 on the 31st becomes 21:30 on the 30th.
        WaterCore b = fresh();
        b.drink(at(30, 22, 0));
        b.drink(at(31, 0, 20));
        eq(250, b.todayMl(at(30, 21, 30)), "back on the 30th: the 30th's total");
        check(b.undo(at(30, 21, 30)), "undo works on the 30th");
        eq(250, b.dayMl(at(31, 0, 0).toLocalDate()), "undo removed the 30th's glass, not the 31st's");
        eq(at(30, 21, 31), b.nextReminder(at(30, 21, 31)), "nothing left today: reminder due now");
    }

    static void clockMovedBack() {
        WaterCore c = fresh();
        c.tick(at(30, 14, 0));
        eq(at(30, 12, 0), c.nextReminder(at(30, 11, 0)), "reminder 'in the future': timer counts from now");
        c.tick(at(30, 11, 0));
        eq(at(30, 11, 0), c.lastReminder(), "last reminder pulled back to now");
        WaterCore d = fresh();
        d.drink(at(30, 15, 0));
        eq(at(30, 13, 0), d.nextReminder(at(30, 12, 0)), "glass 'in the future': timer counts from now");
    }

    static void switchOnOff() {
        WaterCore c = fresh();
        c.setRemindersOn(false, at(30, 9, 0));
        eq(null, c.nextReminder(at(30, 9, 0)), "off: no reminder");
        eq(Tick.NONE, c.tick(at(30, 15, 0)), "off: no tick");
        c.setRemindersOn(true, at(30, 15, 0));
        eq(Tick.NONE, c.tick(at(30, 15, 0)), "switching on does not remind straight away");
        eq(at(30, 16, 0), c.nextReminder(at(30, 15, 0)), "first reminder one interval later");
        c.setRemindersOn(true, at(30, 15, 30));
        eq(at(30, 16, 0), c.nextReminder(at(30, 15, 30)), "switching on again changes nothing");
        // A fresh install: the first reminder is an interval after first launch, not at once.
        WaterCore f = new WaterCore();
        f.startTimer(at(30, 15, 0));
        eq(Tick.NONE, f.tick(at(30, 15, 0)), "first launch does not remind at once");
    }

    static void restore() {
        WaterCore c = fresh();
        c.setGoal(2750);
        c.setGlass(330);
        c.setInterval(45);
        c.setWindow(7 * 60 + 30, 23 * 60);
        c.drink(at(30, 9, 0));
        c.tick(at(30, 9, 45));
        WaterCore r = reload(c);
        check(r != null, "reloads");
        eq(2750, r.goalMl(), "goal kept");
        eq(330, r.glassMl(), "glass kept");
        eq(45, r.intervalMin(), "interval kept");
        eq(450, r.startMin(), "start kept");
        eq(1380, r.endMin(), "end kept");
        check(r.showing(), "the showing reminder is kept (Python version lost it)");
        eq(at(30, 9, 45), r.lastReminder(), "last reminder kept");
        eq(330, r.todayMl(at(30, 10, 0)), "today's glasses kept");
        eq(at(30, 10, 30), r.nextReminder(at(30, 10, 0)), "timer continues where it stopped");
        eq(c.save(), r.save(), "save -> load -> save is identical");
        r.setRemindersOn(false, at(30, 10, 0));
        check(!reload(r).remindersOn(), "reminders-off kept");
        check(reload(r).undo(at(30, 10, 0)), "undo works after a restart");
    }

    static void corrupted() {
        check(WaterCore.load(null) == null, "no saved state: null (fresh start)");
        check(WaterCore.load("") == null, "empty text");
        check(WaterCore.load("garbage\n=\n==") == null, "garbage");
        String good = fresh().save();
        check(WaterCore.load(good) != null, "good text loads");
        check(WaterCore.load(good.replace("goal=2000", "goal=30000")) == null, "a 30 L goal in the file is refused");
        check(WaterCore.load(good.replace("version=1", "version=9")) == null, "unknown version");
        check(WaterCore.load(good.replace("interval=60", "interval=abc")) == null, "bad number");
        check(WaterCore.load(good.replace("end=1320", "end=400")) == null, "window ending before start");
        check(WaterCore.load(good.replace("showing=false\n", "")) == null, "half-written (missing key)");
        check(WaterCore.load(good + "drink=2026-11-30T09:00,99999\n") == null, "absurd glass refused");
        check(WaterCore.load(good + "drink=yesterday,250\n") == null, "bad drink time");
        check(WaterCore.load(good + "future=1\n") != null, "unknown extra key ignored");
    }

    static void historyAndPrune() {
        WaterCore c = fresh();
        c.drink(at(24, 9, 0));
        c.drink(at(28, 9, 0));
        c.drink(at(28, 10, 0));
        c.drink(at(30, 9, 0));
        eq("[250, 0, 0, 0, 500, 0, 250]", Arrays.toString(c.history(at(30, 12, 0), 7)), "7 days, oldest first, gaps as 0");
        c.drink(at(30, 9, 0).minusDays(40));
        c.tick(at(30, 12, 0));
        check(!reload(c).save().contains("2026-10-21"), "glasses older than 35 days are dropped");
        eq(250, reload(c).dayMl(at(24, 0, 0).toLocalDate()), "recent history kept");
    }
}
