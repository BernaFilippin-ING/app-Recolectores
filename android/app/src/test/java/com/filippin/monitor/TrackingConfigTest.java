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
}
