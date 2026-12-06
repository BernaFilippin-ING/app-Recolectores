package com.filippin.monitor;

/**
 * Representa un punto GPS capturado y persistido localmente antes/durante la sincronización.
 */
public final class GpsPoint {
    public final long id;
    public final double lat;
    public final double lng;
    public final float accuracy;
    public final float speed;
    public final String hora;
    public final long ts;
    public final String recorridoId;
    public final String sessionId;
    public final String camion;
    public final String vehiculoId;
    public final String fecha;
    public final int batteryLevel;
    public final boolean batteryCharging;

    public GpsPoint(
            long id,
            double lat,
            double lng,
            float accuracy,
            float speed,
            String hora,
            long ts,
            String recorridoId,
            String sessionId,
            String camion,
            String vehiculoId,
            String fecha
    ) {
        this(id, lat, lng, accuracy, speed, hora, ts, recorridoId, sessionId, camion, vehiculoId, fecha, -1, false);
    }

    public GpsPoint(
            long id,
            double lat,
            double lng,
            float accuracy,
            float speed,
            String hora,
            long ts,
            String recorridoId,
            String sessionId,
            String camion,
            String vehiculoId,
            String fecha,
            int batteryLevel,
            boolean batteryCharging
    ) {
        this.id = id;
        this.lat = lat;
        this.lng = lng;
        this.accuracy = accuracy;
        this.speed = speed;
        this.hora = hora != null ? hora : "";
        this.ts = ts;
        this.recorridoId = recorridoId != null ? recorridoId : "";
        this.sessionId = sessionId != null ? sessionId : "";
        this.camion = camion != null ? camion : "";
        this.vehiculoId = (vehiculoId != null && !vehiculoId.isEmpty())
                ? vehiculoId
                : TrackingConfig.normalizeVehicleId(camion);
        this.fecha = fecha != null ? fecha : "";
        this.batteryLevel = batteryLevel;
        this.batteryCharging = batteryCharging;
    }
}
