package app.zevwater;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** The one screen: today's ring, the big glass button with undo, reminders, the last 7 days and the settings. */
public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tickRender = new Runnable() {
        @Override public void run() {
            render(false);
            handler.postDelayed(this, 30_000);
        }
    };
    // A glass logged from the notification while the screen is open: show it at once.
    private final SharedPreferences.OnSharedPreferenceChangeListener stateChanged = (p, key) -> render(true);

    private TextView dateView, amountView, ofView, glassesView, nextView, scheduleView, weekNote;
    private FrameLayout ringBox;
    private Ring ring;
    private Button drinkButton, undoButton;
    private PillSwitch remindSwitch;
    private WeekChart week;
    private LinearLayout issues;
    private Stepper goal, glass, interval, from, until;
    private AlertDialog dialog;
    private boolean rendering;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        WaterCore core = Engine.sync(this, false);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(stateChanged);
        handler.post(tickRender);
        if (core.remindersOn()) askNotificationsOnce();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tickRender);
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(stateChanged);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (dialog != null) dialog.dismiss();
        super.onDestroy();
    }

    // ---- layout ----

    private View build() {
        LinearLayout col = Ui.cappedColumn(this, 560);
        int side = Ui.dp(this, 16);
        col.setPadding(side, Ui.dp(this, 12), side, Ui.dp(this, 32));

        TextView title = Ui.text(this, 34, R.color.text);
        title.setTypeface(Ui.HEAVY);
        title.setText("Today");
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        col.addView(title, Ui.matchWidth(this, 8));
        dateView = Ui.text(this, 15, R.color.muted);
        col.addView(dateView, Ui.matchWidth(this, 0));

        // Progress ring with the amount in the middle.
        ringBox = new FrameLayout(this);
        ringBox.setFocusable(true);
        ringBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ring = new Ring(this);
        ringBox.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout middle = Ui.column(this);
        middle.setGravity(Gravity.CENTER);
        middle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        amountView = centred(Ui.text(this, 60, R.color.text), 30, 60);
        amountView.setTypeface(Ui.THIN);
        amountView.setIncludeFontPadding(false);
        middle.addView(amountView, new LinearLayout.LayoutParams(-1, Ui.dp(this, 72)));
        ofView = centred(Ui.text(this, 17, R.color.muted), 10, 17);
        middle.addView(ofView, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
        glassesView = centred(Ui.text(this, 15, R.color.accent), 9, 15);
        glassesView.setTypeface(Ui.MEDIUM);
        middle.addView(glassesView, new LinearLayout.LayoutParams(-1, Ui.dp(this, 28)));
        int inner = Ui.dp(this, 168);
        ringBox.addView(middle, new FrameLayout.LayoutParams(inner, -2, Gravity.CENTER));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(Ui.dp(this, 244), Ui.dp(this, 244));
        rp.gravity = Gravity.CENTER_HORIZONTAL;
        rp.topMargin = Ui.dp(this, 20);
        col.addView(ringBox, rp);

        // The big button and its undo.
        drinkButton = new Button(this);
        drinkButton.setAllCaps(false);
        drinkButton.setStateListAnimator(null);
        drinkButton.setTypeface(Ui.MEDIUM);
        drinkButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        drinkButton.setTextColor(Ui.color(this, R.color.on_accent));
        drinkButton.setMinHeight(Ui.dp(this, 68));
        drinkButton.setMinimumHeight(Ui.dp(this, 68));
        drinkButton.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8));
        drinkButton.setBackground(Ui.pressable(Ui.color(this, R.color.accent), Ui.dp(this, 999)));
        drinkButton.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            Engine.change(this, (c, now) -> c.drink(now));
            render(true);
        });
        col.addView(drinkButton, Ui.matchWidth(this, 24));

        undoButton = Ui.rowButton(this, "Undo last glass");
        undoButton.setGravity(Gravity.CENTER);
        undoButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        undoButton.setOnClickListener(v -> {
            Engine.change(this, (c, now) -> c.undo(now));
            render(true);
        });
        col.addView(undoButton, Ui.matchWidth(this, 4));

        // Reminders: on/off, when the next one comes.
        LinearLayout remindCard = Ui.card(this);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        LinearLayout words = Ui.column(this);
        TextView rl = Ui.text(this, 17, R.color.text);
        rl.setText("Reminders");
        rl.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the switch says it
        words.addView(rl);
        nextView = Ui.text(this, 15, R.color.muted);
        words.addView(nextView, Ui.matchWidth(this, 2));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        remindSwitch = new PillSwitch(this);
        remindSwitch.setContentDescription("Reminders");
        remindSwitch.setOnCheckedChangeListener((b, on) -> {
            if (rendering) return;
            Engine.change(this, (c, now) -> c.setRemindersOn(on, now));
            if (on) askNotificationsOnce();
            render(false);
        });
        row.addView(remindSwitch, new LinearLayout.LayoutParams(-2, -2));
        remindCard.addView(row);
        col.addView(remindCard, Ui.matchWidth(this, 20));

        issues = Ui.card(this);
        col.addView(issues, Ui.matchWidth(this, 12));

        // Last 7 days.
        col.addView(Ui.sectionHeader(this, "Last 7 days"), Ui.matchWidth(this, 24));
        LinearLayout weekCard = Ui.card(this);
        week = new WeekChart(this);
        LinearLayout.LayoutParams wp = Ui.matchWidth(this, 0);
        wp.setMargins(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 4));
        weekCard.addView(week, wp);
        weekNote = Ui.text(this, 15, R.color.muted);
        weekNote.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // part of the chart's description
        weekNote.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 14));
        weekCard.addView(weekNote, Ui.matchWidth(this, 0));
        col.addView(weekCard, Ui.matchWidth(this, 6));

        // Settings.
        col.addView(Ui.sectionHeader(this, "Settings"), Ui.matchWidth(this, 24));
        LinearLayout set = Ui.card(this);
        goal = new Stepper("Daily goal", "goal");
        goal.words.setOnClickListener(v -> typeGoal()); // label and value together: a big tap target
        goal.words.setBackground(Ui.pressable(0x00000000, Ui.dp(this, 12)));
        goal.add(set, false);
        glass = new Stepper("Glass size", "glass size");
        glass.add(set, true);
        interval = new Stepper("Remind every", "reminder interval");
        interval.add(set, true);
        from = new Stepper("From", "start of waking hours");
        from.add(set, true);
        until = new Stepper("Until", "end of waking hours");
        until.add(set, true);
        goal.onStep = d -> Engine.change(this, (c, now) -> c.setGoal(clamp(c.goalMl() + d * WaterCore.GOAL_STEP, WaterCore.GOAL_MIN, WaterCore.GOAL_MAX)));
        glass.onStep = d -> Engine.change(this, (c, now) -> c.setGlass(clamp(c.glassMl() + d * WaterCore.GLASS_STEP, WaterCore.GLASS_MIN, WaterCore.GLASS_MAX)));
        interval.onStep = d -> Engine.change(this, (c, now) -> c.setInterval(clamp(c.intervalMin() + d * WaterCore.INTERVAL_STEP, WaterCore.INTERVAL_MIN, WaterCore.INTERVAL_MAX)));
        from.onStep = d -> Engine.change(this, (c, now) -> c.setWindow(clamp(c.startMin() + d * WaterCore.WINDOW_STEP, 0, c.endMin() - WaterCore.MIN_WINDOW), c.endMin()));
        until.onStep = d -> Engine.change(this, (c, now) -> c.setWindow(c.startMin(), clamp(c.endMin() + d * WaterCore.WINDOW_STEP, c.startMin() + WaterCore.MIN_WINDOW, WaterCore.DAY_MINUTES)));
        col.addView(set, Ui.matchWidth(this, 6));
        TextView typeHint = footnote("Tap the goal to type it. Goals are kept between 1 and 5 L a day.");
        col.addView(typeHint, Ui.matchWidth(this, 6));

        col.addView(footnote("Most adults need about 2 to 3 L a day, food included. More is not better: "
                + "drinking far too much can be dangerous. Ask a doctor if you have heart or kidney trouble.\n\n"
                + "Reminders stop for the day once the goal is reached. No internet access, no data collected."),
                Ui.matchWidth(this, 24));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col, Ui.centredTop());
        Ui.edgeToEdge(this, scroll);
        return scroll;
    }

    private TextView centred(TextView t, int minSp, int maxSp) {
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
        return t;
    }

    private TextView footnote(String text) {
        TextView t = Ui.text(this, 13, R.color.muted);
        t.setText(text);
        t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        return t;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private interface Step { void by(int direction); }

    /** A settings row: label and value on the left, round minus and plus buttons on the right. */
    private final class Stepper {
        final TextView value;
        final LinearLayout words;
        final Button minus, plus;
        final LinearLayout row;
        final String spoken;
        Step onStep;

        Stepper(String label, String spoken) {
            this.spoken = spoken;
            row = new LinearLayout(MainActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(MainActivity.this, 64));
            row.setPaddingRelative(Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8));
            words = Ui.column(MainActivity.this);
            words.setMinimumHeight(Ui.dp(MainActivity.this, 48));
            words.setGravity(Gravity.CENTER_VERTICAL);
            TextView l = Ui.text(MainActivity.this, 17, R.color.text);
            l.setText(label);
            l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the value says it
            words.addView(l);
            value = Ui.text(MainActivity.this, 15, R.color.accent);
            value.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            words.addView(value);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            minus = round("−", "Lower " + spoken, -1);
            plus = round("+", "Raise " + spoken, 1);
        }

        private Button round(String sign, String description, int direction) {
            Button b = new Button(MainActivity.this);
            b.setText(sign);
            b.setContentDescription(description);
            b.setTypeface(Ui.LIGHT);
            b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26); // a symbol, not text: fixed size so it fits the circle
            b.setTextColor(Ui.color(MainActivity.this, R.color.text));
            b.setIncludeFontPadding(false);
            b.setPadding(0, 0, 0, 0);
            b.setStateListAnimator(null);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setBackground(new android.graphics.drawable.InsetDrawable(Ui.pressableOval(Ui.color(MainActivity.this, R.color.card_press)), Ui.dp(MainActivity.this, 3)));
            b.setOnClickListener(v -> {
                onStep.by(direction);
                render(false);
            });
            int s = Ui.dp(MainActivity.this, 50);
            row.addView(b, new LinearLayout.LayoutParams(s, s));
            return b;
        }

        void add(LinearLayout card, boolean separator) {
            if (separator) Ui.separator(MainActivity.this, card, 16);
            card.addView(row, Ui.matchWidth(MainActivity.this, 0));
        }

        void show(CharSequence text, String said, boolean canLower, boolean canRaise) {
            if (!text.toString().contentEquals(value.getText())) value.setText(text); // the live region speaks only real changes
            value.setContentDescription(said);
            Ui.setEnabled(minus, canLower);
            Ui.setEnabled(plus, canRaise);
        }
    }

    // ---- typing the goal (the only way to ask for an unsafe one, which is then capped) ----

    private void typeGoal() {
        WaterCore core = Store.load(this);
        if (core == null) core = Engine.sync(this, false);
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(7)});
        field.setText(String.valueOf(core.goalMl()));
        field.setSelectAllOnFocus(true);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        field.setTextColor(Ui.color(this, R.color.text));
        field.setContentDescription("Daily goal in millilitres");
        FrameLayout wrap = new FrameLayout(this);
        int pad = Ui.dp(this, 24);
        wrap.setPadding(pad, Ui.dp(this, 8), pad, 0);
        wrap.addView(field);
        dialog = new AlertDialog.Builder(this)
                .setTitle("Daily goal in ml")
                .setMessage("For example 2000 for 2 L. Safe range: 1000 to 5000.")
                .setView(wrap)
                .setPositiveButton("Save", (d, w) -> goalTyped(field.getText().toString()))
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnShowListener(d -> field.requestFocus());
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
    }

    private void goalTyped(String typed) {
        long ml;
        try {
            ml = Long.parseLong(typed.trim());
        } catch (NumberFormatException e) {
            return; // empty: keep the old goal
        }
        if (WaterCore.goalInRange((int) Math.min(ml, Integer.MAX_VALUE))) {
            final int ok = (int) ml;
            Engine.change(this, (c, now) -> c.setGoal(ok));
            render(false);
            return;
        }
        final int capped = WaterCore.capGoal(ml);
        boolean tooMuch = ml > WaterCore.GOAL_MAX;
        String asked = Fmt.ml((int) Math.min(ml, 9_999_999));
        dialog = new AlertDialog.Builder(this)
                .setTitle(tooMuch ? "That is too much water" : "That is too little")
                .setMessage(tooMuch
                        ? asked + " a day is more than the safe maximum of 5 L. Drinking far too much water can be dangerous."
                        : asked + " a day is below the 1 L minimum.")
                .setPositiveButton("Use " + Fmt.litresUnit(capped), (d, w) -> {
                    Engine.change(this, (c, now) -> c.setGoal(capped));
                    render(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- showing the state ----

    private void render(boolean animate) {
        if (ring == null) return;
        rendering = true;
        try {
            WaterCore core = Store.load(this);
            if (core == null) core = Engine.sync(this, false);
            LocalDateTime now = LocalDateTime.now();
            int today = core.todayMl(now), goalMl = core.goalMl();
            boolean done = core.goalReached(now);

            dateView.setText(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())));
            SpannableString amount = new SpannableString(Fmt.litres(today) + " L");
            amount.setSpan(new ForegroundColorSpan(Ui.color(this, R.color.muted)), amount.length() - 2, amount.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            amountView.setText(amount);
            ofView.setText("of " + Fmt.litresUnit(goalMl));
            int glasses = core.glassesToday(now), goalGlasses = core.goalGlasses();
            glassesView.setText(done ? "Goal reached" : glasses + " of " + goalGlasses + " glasses");
            glassesView.setTextColor(Ui.color(this, done ? R.color.green : R.color.accent));
            ring.setProgress(today / (float) goalMl, animate);
            ringBox.setContentDescription(Fmt.litres(today) + " of " + Fmt.litres(goalMl) + " litres today, "
                    + glasses + " of " + goalGlasses + " glasses" + (done ? ". Goal reached." : "."));

            SpannableString label = new SpannableString("Drank a glass\n+" + Fmt.ml(core.glassMl()));
            int nl = label.toString().indexOf('\n');
            label.setSpan(new RelativeSizeSpan(0.7f), nl + 1, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            drinkButton.setText(label);
            drinkButton.setContentDescription("Drank a glass. Logs " + core.glassMl() + " millilitres.");

            WaterCore.Drink last = core.lastToday(now);
            undoButton.setVisibility(last == null ? View.INVISIBLE : View.VISIBLE);
            if (last != null) {
                String at = Fmt.clock(this, last.at.toLocalTime());
                undoButton.setText("Undo last glass · " + at);
                undoButton.setContentDescription("Undo the last glass, " + last.ml + " millilitres at " + at);
            }

            remindSwitch.setChecked(core.remindersOn());
            nextView.setText(nextLine(core, now));

            renderWeek(core, now);
            goal.show(Fmt.litresUnit(goalMl) + " · " + goalGlasses + (goalGlasses == 1 ? " glass" : " glasses"),
                    "Daily goal " + Fmt.litres(goalMl) + " litres, " + goalGlasses + " glasses. Double-tap to type a goal.",
                    goalMl > WaterCore.GOAL_MIN, goalMl < WaterCore.GOAL_MAX);
            glass.show(Fmt.ml(core.glassMl()), "Glass size " + core.glassMl() + " millilitres",
                    core.glassMl() > WaterCore.GLASS_MIN, core.glassMl() < WaterCore.GLASS_MAX);
            interval.show(Fmt.minutes(core.intervalMin()), "Remind every " + Fmt.minutes(core.intervalMin()),
                    core.intervalMin() > WaterCore.INTERVAL_MIN, core.intervalMin() < WaterCore.INTERVAL_MAX);
            String start = Fmt.clock(this, core.startMin()), end = endText(core);
            from.show(start, "Reminders from " + start, core.startMin() > 0, core.startMin() + WaterCore.MIN_WINDOW < core.endMin());
            until.show(end, "Reminders until " + end, core.endMin() - WaterCore.MIN_WINDOW > core.startMin(), core.endMin() < WaterCore.DAY_MINUTES);
            renderIssues(core);
        } finally {
            rendering = false;
        }
    }

    private String endText(WaterCore core) {
        return core.endMin() >= WaterCore.DAY_MINUTES ? "Midnight" : Fmt.clock(this, core.endMin());
    }

    private CharSequence nextLine(WaterCore core, LocalDateTime now) {
        String schedule = "Every " + Fmt.minutes(core.intervalMin()) + ", " + Fmt.clock(this, core.startMin())
                + " to " + endText(core);
        if (!core.remindersOn()) return "Off. Turn on to be reminded every " + Fmt.minutes(core.intervalMin()) + ".";
        LocalDateTime next = core.nextReminder(now);
        String first;
        if (core.goalReached(now)) first = "Goal reached. Back tomorrow at " + Fmt.clock(this, core.startMin()) + ".";
        else if (core.showing()) first = "Time for a glass!";
        else if (next != null && next.toLocalDate().equals(now.toLocalDate()))
            first = "Next at " + Fmt.clock(this, next.toLocalTime()) + ", " + Fmt.inWords(Duration.between(now, next)) + ".";
        else first = "Done for today. Next at " + Fmt.clock(this, core.startMin()) + " tomorrow.";
        return first + "\n" + schedule;
    }

    private void renderWeek(WaterCore core, LocalDateTime now) {
        int[] ml = core.history(now, 7);
        String[] names = new String[7];
        StringBuilder said = new StringBuilder("Last 7 days. ");
        int reached = 0;
        LocalDate today = now.toLocalDate();
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.minusDays(6 - i);
            names[i] = day.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.getDefault());
            said.append(i == 6 ? "Today" : day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()))
                    .append(' ').append(Fmt.litres(ml[i])).append(" litres. ");
            if (ml[i] >= core.goalMl()) reached++;
        }
        week.set(ml, names, core.goalMl());
        String note = "Goal (" + Fmt.litresUnit(core.goalMl()) + ") reached on " + reached + " of 7 days.";
        weekNote.setText(note);
        week.setContentDescription(said + note);
    }

    // ---- permissions: one line for each missing one, with a button to fix it ----

    private void renderIssues(WaterCore core) {
        issues.removeAllViews();
        if (core.remindersOn()) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            Notifs.ensureChannels(this);
            if (!nm.areNotificationsEnabled()) {
                addIssue("Notifications are off, so reminders cannot show.", "Allow notifications", this::fixNotifications);
            } else {
                NotificationChannel ch = nm.getNotificationChannel(Notifs.CH_REMIND);
                if (ch != null && ch.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) {
                    addIssue(ch.getImportance() == NotificationManager.IMPORTANCE_NONE
                                    ? "\"Water reminders\" are blocked in Android settings."
                                    : "\"Water reminders\" are set to silent, so you may not notice them.",
                            "Open settings", () -> openSettings(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                                    .putExtra(Settings.EXTRA_CHANNEL_ID, Notifs.CH_REMIND)));
                }
            }
            if (!Engine.canScheduleExact(this)) {
                addIssue("Reminders may come late: Android delays them to save battery. Allow \"Alarms & reminders\" "
                        + "to get them on time (one wake-up per reminder).", "Allow on-time reminders", () -> openSettings(
                        new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))));
            }
        }
        issues.setVisibility(issues.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private void addIssue(String text, String action, Runnable fix) {
        if (issues.getChildCount() > 0) Ui.separator(this, issues, 16);
        TextView t = Ui.text(this, 15, R.color.warn);
        t.setText(text);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), 0);
        issues.addView(t, Ui.matchWidth(this, 0));
        Button b = Ui.rowButton(this, action);
        b.setOnClickListener(v -> fix.run());
        issues.addView(b, Ui.matchWidth(this, 0));
    }

    /** Android 13+: ask once, the first time reminders are on. Later only the issue button asks. */
    private void askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences ui = Store.ui(this);
        if (ui.getBoolean("askedNotifications", false)) return;
        ui.edit().putBoolean("askedNotifications", true).apply();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private void fixNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
            return;
        }
        // The system dialog shows at most twice; after that only Settings can change it.
        openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        render(false);
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }
}
