package com.filippin.monitor;

import android.content.Intent;
import android.os.Build;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "TrackingPlugin")
public class TrackingPlugin extends Plugin {

    @PluginMethod
    public void startTracking(PluginCall call) {
        String sessionId = call.getString("sessionId", "");
        String camion = call.getString("camion", "");

        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        serviceIntent.putExtra("sessionId", sessionId);
        serviceIntent.putExtra("camion", camion);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getContext().startForegroundService(serviceIntent);
        } else {
            getContext().startService(serviceIntent);
        }

        JSObject ret = new JSObject();
        ret.put("status", "started");
        call.resolve(ret);
    }

    @PluginMethod
    public void stopTracking(PluginCall call) {
        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        getContext().stopService(serviceIntent);

        JSObject ret = new JSObject();
        ret.put("status", "stopped");
        call.resolve(ret);
    }
}
