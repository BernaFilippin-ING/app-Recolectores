package com.filippin.monitor;

import static org.junit.Assert.*;

import org.junit.Test;

public class TrackingConfigTest {

    @Test
    public void normalizeVehicleId_removesAccentsAndSymbols() {
        assertEquals("camion_3", TrackingConfig.normalizeVehicleId("Camión 3"));
        assertEquals("camion_norte_1", TrackingConfig.normalizeVehicleId("  Camión   Norte #1 "));
        assertEquals("vehiculo_desconocido", TrackingConfig.normalizeVehicleId(""));
        assertEquals("vehiculo_desconocido", TrackingConfig.normalizeVehicleId(null));
    }

    @Test
    public void shouldAcceptPoint_enforcesMinimumDistanceFilter() {
        double lat = -37.3217;
        double lng = -59.1332;

        // ~1.4 metros
        assertFalse(TrackingConfig.shouldAcceptPoint(lat, lng, -37.32171, -59.13321, 5.0f));

        // ~11.1 metros
        assertTrue(TrackingConfig.shouldAcceptPoint(lat, lng, -37.3216, -59.1332, 5.0f));
    }

    @Test
    public void evaluatePoint_coversAllQualityFilterCases() {
        double lat = -37.3217;
        double lng = -59.1332;
        long ts = 1700000000000L;

        assertEquals(
                TrackingConfig.PointRejectionReason.INVALID_COORDS,
                TrackingConfig.evaluatePoint(true, lat, lng, ts, 95.0, lng, 5f, ts + 5000L)
        );
        assertEquals(
                TrackingConfig.PointRejectionReason.LOW_ACCURACY,
                TrackingConfig.evaluatePoint(true, lat, lng, ts, -37.3216, lng, 65f, ts + 5000L)
        );
        assertEquals(
                TrackingConfig.PointRejectionReason.IMMOVABLE,
                TrackingConfig.evaluatePoint(true, lat, lng, ts, -37.32171, -59.13321, 5f, ts + 5000L)
        );
        // ~500m en 2s => salto irreal (> 120 km/h)
        assertEquals(
                TrackingConfig.PointRejectionReason.UNREALISTIC_SPEED,
                TrackingConfig.evaluatePoint(true, lat, lng, ts, -37.3172, lng, 8f, ts + 2000L)
        );
        // ~22m en 5s con 8m de precisión => aceptado
        assertEquals(
                TrackingConfig.PointRejectionReason.ACCEPTED,
                TrackingConfig.evaluatePoint(true, lat, lng, ts, -37.3215, lng, 8f, ts + 5000L)
        );
    }
}
