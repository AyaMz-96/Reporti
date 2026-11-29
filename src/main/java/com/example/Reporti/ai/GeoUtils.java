package com.example.Reporti.ai;

/** Small geography helpers (no dependencies, easy to unit test). */
public final class GeoUtils {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoUtils() {
    }

    /** Great-circle distance between two points (haversine formula), in metres. */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_METERS * c;
    }

    /** How many degrees of latitude correspond to {@code meters}. */
    public static double latitudeDelta(double meters) {
        return Math.toDegrees(meters / EARTH_RADIUS_METERS);
    }

    /** How many degrees of longitude correspond to {@code meters} at the given latitude. */
    public static double longitudeDelta(double meters, double atLatitude) {
        double cos = Math.max(Math.cos(Math.toRadians(atLatitude)), 0.01);
        return Math.toDegrees(meters / (EARTH_RADIUS_METERS * cos));
    }
}
