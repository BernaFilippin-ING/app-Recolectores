package com.filippin.monitor;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Constantes y utilidades puras (sin dependencias de Android SDK) para rastreo y sincronización.
 */
public final class TrackingConfig {
    public static final String FIREBASE_PROJECT_ID = "recorrido-basureros";
    public static final String FIREBASE_API_KEY = "AIzaSyA3M4jk_gWl80s7q8QseZ_co_mSm-WrmmU";
    public static final String DEFAULT_FIRESTORE_BASE_URL = "https://firestore.googleapis.com";

    public static final float MIN_DISTANCE_METERS = 5.0f;
    public static final long GPS_INTERVAL_MS = 5000L;
    public static final int SYNC_BATCH_SIZE = 50;

    public static final String WATCHDOG_WORK_NAME = "tracking_watchdog";
    public static final String SYNC_WORK_NAME = "gps_batch_sync";

    private static final double EARTH_RADIUS_METERS = 6371000.0;

    private TrackingConfig() {}

    public static String normalizeVehicleId(String camion) {
        if (camion == null || camion.trim().isEmpty()) {
            return "vehiculo_desconocido";
        }
        String decomposed = Normalizer.normalize(camion, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        String normalized = decomposed
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        return normalized.isEmpty() ? "vehiculo_desconocido" : normalized;
    }

    public static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2.0) * Math.sin(dLng / 2.0);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
        return EARTH_RADIUS_METERS * c;
    }

    public static boolean shouldAcceptPoint(double lastLat, double lastLng, double newLat, double newLng, float minDistanceMeters) {
        return haversineMeters(lastLat, lastLng, newLat, newLng) >= minDistanceMeters;
    }
}
