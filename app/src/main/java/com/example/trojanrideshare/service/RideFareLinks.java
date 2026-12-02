package com.example.trojanrideshare.service;

import androidx.annotation.Nullable;

import com.example.trojanrideshare.model.Location;
import com.example.trojanrideshare.model.Ride;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * Builds deep links that open Uber or Lyft with a ride's pickup and drop-off
 * already filled in, so the rider can see each app's live price. The app never
 * reads the price itself; the rider compares the two apps.
 */
public final class RideFareLinks {
    public static final String UBER_PACKAGE = "com.ubercab";
    public static final String UBER_STORE_LINK =
            "https://play.google.com/store/apps/details?id=" + UBER_PACKAGE;
    public static final String LYFT_PACKAGE = "me.lyft.android";
    public static final String LYFT_STORE_LINK =
            "https://play.google.com/store/apps/details?id=" + LYFT_PACKAGE;

    private RideFareLinks() { }

    /** True when both ends of the ride have usable coordinates. */
    public static boolean canCheck(@Nullable Ride ride) {
        return ride != null && hasCoordinates(ride.getOrigin())
                && hasCoordinates(ride.getDestination());
    }

    /**
     * Uber universal link. Open it in the Uber app ({@link #UBER_PACKAGE}): in a browser it
     * goes through a redirect that drops the trip and can leave a blank page.
     */
    public static String uber(Ride ride) {
        requireCheckable(ride);
        Location from = ride.getOrigin();
        Location to = ride.getDestination();
        return "https://m.uber.com/ul/?action=setPickup"
                + "&pickup[latitude]=" + coord(from.getLatitude())
                + "&pickup[longitude]=" + coord(from.getLongitude())
                + nickname("pickup", from)
                + "&dropoff[latitude]=" + coord(to.getLatitude())
                + "&dropoff[longitude]=" + coord(to.getLongitude())
                + nickname("dropoff", to);
    }

    /** Lyft app link; only works when the Lyft app is installed. */
    public static String lyft(Ride ride) {
        requireCheckable(ride);
        Location from = ride.getOrigin();
        Location to = ride.getDestination();
        return "lyft://ridetype?id=lyft"
                + "&pickup[latitude]=" + coord(from.getLatitude())
                + "&pickup[longitude]=" + coord(from.getLongitude())
                + "&destination[latitude]=" + coord(to.getLatitude())
                + "&destination[longitude]=" + coord(to.getLongitude());
    }

    private static boolean hasCoordinates(@Nullable Location location) {
        if (location == null) return false;
        double lat = location.getLatitude();
        double lng = location.getLongitude();
        boolean finite = !Double.isNaN(lat) && !Double.isNaN(lng)
                && !Double.isInfinite(lat) && !Double.isInfinite(lng);
        boolean inRange = Math.abs(lat) <= 90 && Math.abs(lng) <= 180;
        boolean unset = lat == 0 && lng == 0; // Firestore default for missing coords
        return finite && inRange && !unset;
    }

    private static void requireCheckable(Ride ride) {
        if (!canCheck(ride)) {
            throw new IllegalArgumentException("Ride needs pickup and destination coordinates");
        }
    }

    private static String coord(double value) {
        return String.format(Locale.US, "%.6f", value);
    }

    private static String nickname(String key, Location location) {
        String address = location.getAddress();
        if (address == null || address.trim().isEmpty()) return "";
        try {
            return "&" + key + "[nickname]=" + URLEncoder.encode(address.trim(), "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            return "";
        }
    }
}
