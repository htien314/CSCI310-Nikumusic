package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.Location;
import com.example.trojanrideshare.model.Ride;
import org.junit.Test;
import static org.junit.Assert.*;

public class RideFareLinksTest {
    @Test public void uberLinkHasPickupDropoffAndEncodedNames() {
        assertEquals("https://m.uber.com/ul/?action=setPickup"
                + "&pickup[latitude]=34.025000&pickup[longitude]=-118.286000"
                + "&pickup[nickname]=USC+Village"
                + "&dropoff[latitude]=33.940000&dropoff[longitude]=-118.400000"
                + "&dropoff[nickname]=LAX+%26+Terminal+4",
                RideFareLinks.uber(ride()));
    }
    @Test public void lyftLinkHasPickupAndDestination() {
        assertEquals("lyft://ridetype?id=lyft"
                + "&pickup[latitude]=34.025000&pickup[longitude]=-118.286000"
                + "&destination[latitude]=33.940000&destination[longitude]=-118.400000",
                RideFareLinks.lyft(ride()));
    }
    @Test public void blankAddressOmitsUberNickname() {
        Ride ride = ride(); ride.getOrigin().setAddress("  ");
        assertFalse(RideFareLinks.uber(ride).contains("pickup[nickname]"));
    }
    @Test public void ridesWithoutUsableCoordinatesCannotBeChecked() {
        assertFalse(RideFareLinks.canCheck(null));
        Ride ride = ride(); ride.setOrigin(null); assertFalse(RideFareLinks.canCheck(ride));
        ride = ride(); ride.setDestination(new Location("Nowhere", 0, 0)); assertFalse(RideFareLinks.canCheck(ride));
        ride = ride(); ride.setDestination(new Location("Bad", 120, 0)); assertFalse(RideFareLinks.canCheck(ride));
        ride = ride(); ride.setOrigin(new Location("NaN", Double.NaN, 1)); assertFalse(RideFareLinks.canCheck(ride));
        assertTrue(RideFareLinks.canCheck(ride()));
    }
    @Test public void buildersRejectUncheckableRides() {
        Ride ride = ride(); ride.setDestination(null);
        assertThrows(IllegalArgumentException.class, () -> RideFareLinks.uber(ride));
        assertThrows(IllegalArgumentException.class, () -> RideFareLinks.lyft(ride));
    }
    private Ride ride() {
        Ride ride = new Ride();
        ride.setOrigin(new Location("USC Village", 34.025, -118.286));
        ride.setDestination(new Location("LAX & Terminal 4", 33.94, -118.4));
        return ride;
    }
}
