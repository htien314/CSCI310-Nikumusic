package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.*;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.Assert.*;

public class RideCalendarEventTest {
    private final long now = Instant.parse("2026-11-30T12:00:00Z").toEpochMilli();
    private final long departure = now + 86400000;

    @Test public void organizerCanPrepareUpcomingEventWithPickupAndDestination() {
        Ride ride = ride();
        RideCalendarEvent event = RideCalendarEvent.fromRide(ride, "organizer", now);
        assertEquals("USC to LAX", event.title);
        assertEquals("USC Village", event.pickup);
        assertEquals("LAX", event.destination);
        assertEquals(departure, event.beginMillis);
        assertEquals(departure + 3600000, event.endMillis);
    }
    @Test public void acceptedParticipantsCanAddButOtherUsersCannot() {
        Ride ride = ride();
        assertTrue(RideCalendarEvent.canAdd(ride, "member", now));
        assertFalse(RideCalendarEvent.canAdd(ride, "pending-requester", now));
        assertFalse(RideCalendarEvent.canAdd(ride, "stranger", now));
        assertFalse(RideCalendarEvent.canAdd(ride, null, now));
        assertFalse(RideCalendarEvent.canAdd(ride, " ", now));
    }
    @Test public void delayedRideUsesCurrentDepartureAndKeepsOriginalTime() {
        Ride ride = ride(); ride.setActivityStatus(ActivityStatus.DELAYED);
        long delayed = departure + 7200000;
        ride.setDelayedDepartureTime(at(delayed));
        assertEquals(delayed, RideCalendarEvent.fromRide(ride, "member", now).beginMillis);
        assertEquals(departure, ride.getDepartureTime().toDate().getTime());
    }
    @Test public void cancelledCompletedAndUnknownStatusRidesAreNotEligible() {
        Ride ride = ride();
        for (ActivityStatus status : new ActivityStatus[]{ActivityStatus.CANCELLED, ActivityStatus.COMPLETED, null}) {
            ride.setActivityStatus(status);
            assertFalse(RideCalendarEvent.canAdd(ride, "organizer", now));
        }
    }
    @Test public void departureMustBeStrictlyInTheFuture() {
        Ride ride = ride();
        ride.setDepartureTime(at(now - 1)); assertFalse(RideCalendarEvent.canAdd(ride, "member", now));
        ride.setDepartureTime(at(now)); assertFalse(RideCalendarEvent.canAdd(ride, "member", now));
        ride.setDepartureTime(at(now + 1)); assertTrue(RideCalendarEvent.canAdd(ride, "member", now));
        ride.setDepartureTime(null); assertFalse(RideCalendarEvent.canAdd(ride, "member", now));
    }
    @Test public void nullRideAndMalformedParticipantEntriesDoNotCrash() {
        assertFalse(RideCalendarEvent.canAdd(null, "member", now));
        Ride ride = ride(); ride.setParticipants(null);
        assertTrue(RideCalendarEvent.canAdd(ride, "organizer", now));
        assertFalse(RideCalendarEvent.canAdd(ride, "member", now));
        ride.setParticipants(Collections.singletonList(null));
        assertFalse(RideCalendarEvent.canAdd(ride, "member", now));
    }
    @Test public void missingOptionalTextBecomesEmptyCalendarFields() {
        Ride ride = ride(); ride.setTitle(null); ride.setOrigin(null); ride.setDestination(null);
        RideCalendarEvent event = RideCalendarEvent.fromRide(ride, "organizer", now);
        assertEquals("", event.title); assertEquals("", event.pickup); assertEquals("", event.destination);
    }
    @Test public void eventBuilderRejectsIneligibleRides() {
        assertThrows(IllegalArgumentException.class, () -> RideCalendarEvent.fromRide(ride(), "stranger", now));
    }
    private Timestamp at(long millis) { return new Timestamp(new Date(millis)); }
    private Ride ride() {
        Ride ride = new Ride(); ride.setTitle("USC to LAX"); ride.setOrganizerId("organizer");
        ride.setActivityStatus(ActivityStatus.ON_TIME); ride.setDepartureTime(at(departure));
        ride.setOrigin(new Location("USC Village", 34.025, -118.286));
        ride.setDestination(new Location("LAX", 33.94, -118.4));
        ride.setParticipants(Arrays.asList(new Participant("organizer", "Owner", at(now)),
                new Participant("member", "Member", at(now))));
        return ride;
    }
}
