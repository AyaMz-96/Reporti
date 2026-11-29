package com.example.Reporti.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoUtilsTest {

    @Test
    void oneThousandthOfADegreeOfLatitudeIsAbout111Metres() {
        double d = GeoUtils.distanceMeters(36.8000, 10.1800, 36.8010, 10.1800);
        assertEquals(111.2, d, 1.0);
    }

    @Test
    void samePointIsZeroMetresAway() {
        assertEquals(0.0, GeoUtils.distanceMeters(36.8, 10.18, 36.8, 10.18), 0.0001);
    }

    @Test
    void boundingBoxCoversTheRadius() {
        assertEquals(0.004496, GeoUtils.latitudeDelta(500), 0.00001);
        // a degree of longitude is shorter than a degree of latitude away from the equator
        assertTrue(GeoUtils.longitudeDelta(500, 36.8) > GeoUtils.latitudeDelta(500));
    }
}
