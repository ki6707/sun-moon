package com.sunmoon.tap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts listening again after the phone restarts. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                && context.getSharedPreferences("sunmoon", Context.MODE_PRIVATE).contains("code")) {
            context.startForegroundService(new Intent(context, TapService.class));
        }
    }
}
