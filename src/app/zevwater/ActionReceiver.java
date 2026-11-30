package app.zevwater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The reminder's "Drank a glass" button (logs without opening the app) and swiping the reminder away. */
public class ActionReceiver extends BroadcastReceiver {
    static final String ACTION_DRINK = "app.zevwater.DRINK";
    static final String ACTION_DISMISS = "app.zevwater.DISMISS";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (ACTION_DRINK.equals(intent.getAction())) Engine.drinkFromNotification(ctx);
        else if (ACTION_DISMISS.equals(intent.getAction())) Engine.change(ctx, (core, now) -> core.dismiss());
    }
}
