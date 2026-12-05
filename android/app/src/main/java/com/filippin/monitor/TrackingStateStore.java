package com.filippin.monitor;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persiste el estado del recorrido activo en SharedPreferences para sobrevivir a reinicios
 * START_STICKY, Doze Mode y recuperaciones del WatchdogWorker.
 */
public class TrackingStateStore {
    private static final String PREFS_NAME = "tracking_state_prefs";

    private static final String KEY_ACTIVE = "active";
    private static final String KEY_PAUSED = "paused";
    private static final String KEY_RECORRIDO_ID = "recorrido_id";
    private static final String KEY_SESSION_ID = "session_id";
    private static final String KEY_CAMION = "camion";
    private static final String KEY_VEHICULO_ID = "vehiculo_id";
    private static final String KEY_FECHA = "fecha";
    private static final String KEY_FIRESTORE_BASE_URL = "firestore_base_url";

    private static final String KEY_HAS_LAST_LOC = "has_last_loc";
    private static final String KEY_LAST_LAT = "last_lat";
    private static final String KEY_LAST_LNG = "last_lng";
    private static final String KEY_LAST_ACCURACY = "last_accuracy";
    private static final String KEY_LAST_TS = "last_ts";

    private final SharedPreferences prefs;

    public TrackingStateStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void saveActiveSession(
            String recorridoId,
            String sessionId,
            String camion,
            String vehiculoId,
            String fecha,
            String firestoreBaseUrl
    ) {
        String resolvedVehiculoId = (vehiculoId != null && !vehiculoId.isEmpty())
                ? vehiculoId
                : TrackingConfig.normalizeVehicleId(camion);
        String resolvedBaseUrl = (firestoreBaseUrl != null && !firestoreBaseUrl.trim().isEmpty())
                ? firestoreBaseUrl.trim()
                : TrackingConfig.DEFAULT_FIRESTORE_BASE_URL;

        prefs.edit()
                .putBoolean(KEY_ACTIVE, true)
                .putBoolean(KEY_PAUSED, false)
                .putString(KEY_RECORRIDO_ID, recorridoId != null ? recorridoId : "")
                .putString(KEY_SESSION_ID, sessionId != null ? sessionId : "")
                .putString(KEY_CAMION, camion != null ? camion : "")
                .putString(KEY_VEHICULO_ID, resolvedVehiculoId)
                .putString(KEY_FECHA, fecha != null ? fecha : "")
                .putString(KEY_FIRESTORE_BASE_URL, resolvedBaseUrl)
                .apply();
    }

    public void setPaused(boolean paused) {
        prefs.edit().putBoolean(KEY_PAUSED, paused).apply();
    }

    public void clearActiveSession() {
        prefs.edit()
                .putBoolean(KEY_ACTIVE, false)
                .putBoolean(KEY_PAUSED, false)
                .remove(KEY_HAS_LAST_LOC)
                .apply();
    }

    public void saveLastLocation(double lat, double lng, float accuracy, long ts) {
        prefs.edit()
                .putBoolean(KEY_HAS_LAST_LOC, true)
                .putLong(KEY_LAST_LAT, Double.doubleToRawLongBits(lat))
                .putLong(KEY_LAST_LNG, Double.doubleToRawLongBits(lng))
                .putFloat(KEY_LAST_ACCURACY, accuracy)
                .putLong(KEY_LAST_TS, ts)
                .apply();
    }

    public boolean isActive() {
        return prefs.getBoolean(KEY_ACTIVE, false);
    }

    public boolean isPaused() {
        return prefs.getBoolean(KEY_PAUSED, false);
    }

    public String getRecorridoId() {
        return prefs.getString(KEY_RECORRIDO_ID, "");
    }

    public String getSessionId() {
        return prefs.getString(KEY_SESSION_ID, "");
    }

    public String getCamion() {
        return prefs.getString(KEY_CAMION, "");
    }

    public String getVehiculoId() {
        String vid = prefs.getString(KEY_VEHICULO_ID, "");
        return vid.isEmpty() ? TrackingConfig.normalizeVehicleId(getCamion()) : vid;
    }

    public String getFecha() {
        return prefs.getString(KEY_FECHA, "");
    }

    public String getFirestoreBaseUrl() {
        String url = prefs.getString(KEY_FIRESTORE_BASE_URL, "");
        return url.isEmpty() ? TrackingConfig.DEFAULT_FIRESTORE_BASE_URL : url;
    }

    public boolean hasLastLocation() {
        return prefs.getBoolean(KEY_HAS_LAST_LOC, false);
    }

    public double getLastLat() {
        return Double.longBitsToDouble(prefs.getLong(KEY_LAST_LAT, 0L));
    }

    public double getLastLng() {
        return Double.longBitsToDouble(prefs.getLong(KEY_LAST_LNG, 0L));
    }

    public float getLastAccuracy() {
        return prefs.getFloat(KEY_LAST_ACCURACY, 0f);
    }

    public long getLastTs() {
        return prefs.getLong(KEY_LAST_TS, 0L);
    }
}
