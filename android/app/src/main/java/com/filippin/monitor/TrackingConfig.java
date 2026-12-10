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
    public static final float MAX_ACCURACY_METERS = 40.0f;
    public static final double MAX_PLAUSIBLE_SPEED_MPS = 33.33;
    public static final double TELEPORT_DISTANCE_THRESHOLD_METERS = 50.0;
    public static final long GPS_INTERVAL_MS = 5000L;
    public static final long FUSED_MIN_UPDATE_INTERVAL_MS = 2500L;
    public static final int SYNC_BATCH_SIZE = 50;

    public static final String ENGINE_NONE = "none";
    public static final String ENGINE_FUSED = "fused";
    public static final String ENGINE_LOCATION_MANAGER = "location_manager";

    public static final String WATCHDOG_WORK_NAME = "tracking_watchdog";
    public static final String SYNC_WORK_NAME = "gps_batch_sync";

    private static final double EARTH_RADIUS_METERS = 6371000.0;

    public enum PointRejectionReason {
        ACCEPTED,
        INVALID_COORDS,
        LOW_ACCURACY,
        IMMOVABLE,
        UNREALISTIC_SPEED
    }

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

    public static PointRejectionReason evaluatePoint(
            boolean hasLast,
            double lastLat,
            double lastLng,
            long lastTs,
            double newLat,
            double newLng,
            float newAccuracy,
            long newTs
    ) {
        if (!Double.isFinite(newLat) || !Double.isFinite(newLng)
                || newLat < -90.0 || newLat > 90.0
                || newLng < -180.0 || newLng > 180.0) {
            return PointRejectionReason.INVALID_COORDS;
        }
        if (Float.isNaN(newAccuracy) || newAccuracy < 0f || newAccuracy > MAX_ACCURACY_METERS) {
            return PointRejectionReason.LOW_ACCURACY;
        }
        if (hasLast) {
            double dist = haversineMeters(lastLat, lastLng, newLat, newLng);
            if (dist < MIN_DISTANCE_METERS) {
                return PointRejectionReason.IMMOVABLE;
            }
            if (dist > TELEPORT_DISTANCE_THRESHOLD_METERS) {
                double dtSec = (newTs - lastTs) / 1000.0;
                if (dtSec <= 0.0 || (dist / dtSec) > MAX_PLAUSIBLE_SPEED_MPS) {
                    return PointRejectionReason.UNREALISTIC_SPEED;
                }
            }
        }
        return PointRejectionReason.ACCEPTED;
    }

    /**
     * Códigos de GoogleApiAvailabilityLight que permiten intentar FusedLocationProviderClient:
     * 0 = SUCCESS, 2 = SERVICE_VERSION_UPDATE_REQUIRED, 18 = SERVICE_UPDATING.
     * Códigos como 1 (MISSING), 3 (DISABLED), 9 (INVALID) o negativos hacen fallback inmediato.
     */
    public static boolean isPlayServicesCandidateCode(int connectionResultCode) {
        return connectionResultCode == 0
                || connectionResultCode == 2
                || connectionResultCode == 18;
    }

    public static String resolveLocationEngine(
            boolean playServicesCandidate,
            boolean fusedStarted,
            boolean locationManagerStarted
    ) {
        if (playServicesCandidate && fusedStarted) {
            return ENGINE_FUSED;
        }
        if (locationManagerStarted) {
            return ENGINE_LOCATION_MANAGER;
        }
        return ENGINE_NONE;
    }
}
