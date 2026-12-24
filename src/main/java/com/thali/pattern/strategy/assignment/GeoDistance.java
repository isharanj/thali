package com.thali.pattern.strategy.assignment;

/** Straight-line distance over the Earth's surface. */
public final class GeoDistance {

    private static final double EARTH_RADIUS_KM = 6371.0088; // mean radius

    private GeoDistance() {
    }

    /**
     * Haversine formula: the great-circle distance in kilometres between two points.
     * Accurate to well under 1% for city-scale distances, which is plenty for choosing the closest rider.
     */
    public static double haversineKm(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.latitude());
        double lat2 = Math.toRadians(to.latitude());
        double deltaLat = lat2 - lat1;
        double deltaLon = Math.toRadians(to.longitude() - from.longitude());

        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
            + Math.cos(lat1) * Math.cos(lat2) * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(a));
    }
}
