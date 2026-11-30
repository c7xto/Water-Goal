package app.zevwater;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

import java.time.LocalDateTime;
import java.util.Arrays;

/** The reminder notification (with its "Drank a glass" button) and the short "logged" confirmation. */
final class Notifs {
    static final String CH_REMIND = "reminders";
    static final String CH_LOGGED = "logged";
    private static final int ID = 1;

    private Notifs() {}

    static void ensureChannels(Context ctx) {
        NotificationChannel remind = new NotificationChannel(CH_REMIND, "Water reminders", NotificationManager.IMPORTANCE_DEFAULT);
        remind.setDescription("Every few minutes in your waking hours until today's goal is reached.");
        NotificationChannel logged = new NotificationChannel(CH_LOGGED, "Glass logged", NotificationManager.IMPORTANCE_LOW);
        logged.setDescription("A short confirmation after \"Drank a glass\" in a reminder.");
        logged.setShowBadge(false);
        manager(ctx).createNotificationChannels(Arrays.asList(remind, logged));
    }

    /** Posts the reminder. {@code silent}: put back after a restart without sound. */
    static void showReminder(Context ctx, WaterCore core, LocalDateTime now, boolean silent) {
        ensureChannels(ctx);
        Notification.Action drink = new Notification.Action.Builder(
                Icon.createWithResource(ctx, R.drawable.ic_notif), "Drank a glass", action(ctx, ActionReceiver.ACTION_DRINK, 1))
                .build();
        Notification.Builder b = new Notification.Builder(ctx, CH_REMIND)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(ctx.getColor(R.color.accent))
                .setContentTitle("Time for a glass of water")
                .setContentText(progressLine(core, now))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openApp(ctx))
                .setDeleteIntent(action(ctx, ActionReceiver.ACTION_DISMISS, 2))
                .addAction(drink); // stays up after a tap that opens the app: it goes when a glass is logged
        // Silent: a lone group child that only lets a (never posted) summary alert. Same trick as NotificationCompat.setSilent.
        if (silent) b.setGroup("restored").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        manager(ctx).notify(ID, b.build());
    }

    /** Replaces the reminder with a quiet confirmation that goes away by itself. */
    static void showLogged(Context ctx, WaterCore core, LocalDateTime now) {
        ensureChannels(ctx);
        boolean done = core.goalReached(now);
        Notification n = new Notification.Builder(ctx, CH_LOGGED)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(ctx.getColor(R.color.accent))
                .setContentTitle(done ? "Goal reached. Reminders stop for today." : "Logged " + Fmt.ml(core.glassMl()))
                .setContentText(progressLine(core, now))
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentIntent(openApp(ctx))
                .setAutoCancel(true)
                .setTimeoutAfter(6_000)
                .build();
        manager(ctx).notify(ID, n);
    }

    static void cancelReminder(Context ctx) {
        manager(ctx).cancel(ID);
    }

    /** "1.25 of 2 L today · 3 glasses to go". */
    static String progressLine(WaterCore core, LocalDateTime now) {
        int left = Math.max(0, core.goalGlasses() - core.glassesToday(now));
        String s = Fmt.litres(core.todayMl(now)) + " of " + Fmt.litresUnit(core.goalMl()) + " today";
        if (core.goalReached(now)) return s;
        return s + " · " + left + (left == 1 ? " glass to go" : " glasses to go");
    }

    private static PendingIntent action(Context ctx, String what, int code) {
        Intent i = new Intent(ctx, ActionReceiver.class).setAction(what);
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent openApp(Context ctx) {
        return PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static NotificationManager manager(Context ctx) {
        return ctx.getSystemService(NotificationManager.class);
    }
}
