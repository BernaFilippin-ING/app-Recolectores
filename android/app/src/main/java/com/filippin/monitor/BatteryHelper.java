package com.filippin.monitor;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

/**
 * Utilidad para leer estado de batería y exención de optimización de batería en Android.
 */
public final class BatteryHelper {
    public static final class BatterySnapshot {
        public final int level;
        public final boolean charging;

        public BatterySnapshot(int level, boolean charging) {
            this.level = level;
            this.charging = charging;
        }
    }

    private BatteryHelper() {}

    public static BatterySnapshot readBattery(Context context) {
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = context.getApplicationContext().registerReceiver(null, filter);
            if (batteryStatus == null) {
                return new BatterySnapshot(-1, false);
            }
            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

            int pct = -1;
            if (level >= 0 && scale > 0) {
                pct = Math.max(0, Math.min(100, Math.round((level * 100f) / scale)));
            }
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
            return new BatterySnapshot(pct, charging);
        } catch (Exception e) {
            return new BatterySnapshot(-1, false);
        }
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        try {
            PowerManager pm = (PowerManager) context.getApplicationContext().getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Exception e) {
            return true;
        }
    }
}
