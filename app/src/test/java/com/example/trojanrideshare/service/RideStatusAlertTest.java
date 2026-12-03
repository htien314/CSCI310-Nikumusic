package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.*;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.Assert.*;

public class RideStatusAlertTest {
    // Tue, Dec 1 2026, 10:00 AM in Los Angeles.
    private final long departure = Instant.parse("2026-12-01T18:00:00Z").toEpochMilli();
    private final long thirtyMinutesLater = departure + 30 * 60_000;

    @Test public void riderIsAlertedWhenAnOnTimeRideIsDelayed() {
        Ride ride = ride();
        String before = RideStatusAlert.stateOf(ride);
        delay(ride, thirtyMinutesLater);

        RideStatusAlert alert = RideStatusAlert.detect(before, ride, "member");

        assertNotNull(alert);
        assertEquals(RideStatusAlert.Kind.DELAYED, alert.kind);
        assertEquals("ride-1", alert.rideId);
        assertEquals("Ride delayed: USC to LAX", alert.title);
        assertFalse(alert.forOrganizer);
        assertEquals("New departure: Tue, Dec 1 at 10:30 AM (originally Tue, Dec 1 at 10:00 AM).", alert.message);
    }

    @Test public void riderIsAlertedAgainWhenTheDelayedTimeChanges() {
        Ride ride = ride();
        delay(ride, thirtyMinutesLater);
        String firstDelay = RideStatusAlert.stateOf(ride);
        delay(ride, departure + 60 * 60_000);

        RideStatusAlert alert = RideStatusAlert.detect(firstDelay, ride, "member");

        assertNotNull(alert);
        assertTrue(alert.message.startsWith("New departure: Tue, Dec 1 at 11:00 AM"));
    }

    @Test public void riderIsAlertedWhenAnOnTimeOrDelayedRideIsCancelled() {
        Ride onTime = ride();
        String before = RideStatusAlert.stateOf(onTime);
        onTime.setActivityStatus(ActivityStatus.CANCELLED);
        RideStatusAlert alert = RideStatusAlert.detect(before, onTime, "member");
        assertNotNull(alert);
        assertEquals(RideStatusAlert.Kind.CANCELLED, alert.kind);
        assertEquals("Ride cancelled: USC to LAX", alert.title);
        assertEquals("The organizer cancelled this ride (departing Tue, Dec 1 at 10:00 AM)."
                + " Find another ride in the Search tab.", alert.message);

        Ride delayed = ride();
        delay(delayed, thirtyMinutesLater);
        String delayedState = RideStatusAlert.stateOf(delayed);
        delayed.setActivityStatus(ActivityStatus.CANCELLED);
        assertEquals(RideStatusAlert.Kind.CANCELLED, RideStatusAlert.detect(delayedState, delayed, "member").kind);
    }

    @Test public void organizerIsAlsoAlertedAboutTheirOwnDelayAndCancellation() {
        Ride ride = ride();
        String onTime = RideStatusAlert.stateOf(ride);
        delay(ride, thirtyMinutesLater);
        RideStatusAlert delayed = RideStatusAlert.detect(onTime, ride, "organizer");
        assertNotNull(delayed);
        assertEquals(RideStatusAlert.Kind.DELAYED, delayed.kind);
        assertEquals("Ride delayed: USC to LAX", delayed.title);
        assertEquals("You delayed this ride. New departure: Tue, Dec 1 at 10:30 AM"
                + " (originally Tue, Dec 1 at 10:00 AM).", delayed.message);

        String delayedState = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        RideStatusAlert cancelled = RideStatusAlert.detect(delayedState, ride, "organizer");
        assertNotNull(cancelled);
        assertEquals("Ride cancelled: USC to LAX", cancelled.title);
        assertEquals("You cancelled this ride (departing Tue, Dec 1 at 10:00 AM).", cancelled.message);
        assertTrue(delayed.forOrganizer);
        assertTrue(cancelled.forOrganizer);
    }

    @Test public void organizerIsAlertedEvenIfMissingFromTheParticipantLists() {
        Ride ride = ride();
        ride.setParticipants(null);
        ride.setParticipantIds(null);
        String before = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        assertNotNull(RideStatusAlert.detect(before, ride, "organizer"));
        assertNull(RideStatusAlert.detect(before, ride, "member"));
    }

    @Test public void nonMembersAndSignedOutUsersAreNotAlerted() {
        Ride ride = ride();
        String before = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        assertNull(RideStatusAlert.detect(before, ride, "pending-requester"));
        assertNull(RideStatusAlert.detect(before, ride, null));
        assertNull(RideStatusAlert.detect(before, ride, " "));
    }

    @Test public void participantIdsAloneAreEnoughToCountAsARider() {
        Ride ride = ride();
        ride.setParticipants(null);
        ride.setParticipantIds(Arrays.asList("organizer", "member"));
        String before = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        assertNotNull(RideStatusAlert.detect(before, ride, "member"));
    }

    @Test public void noAlertWithoutAPreviouslySeenStateOrWithoutAChange() {
        Ride ride = ride();
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        // First time this rider sees the ride (for example right after installing): nothing to compare.
        assertNull(RideStatusAlert.detect(null, ride, "member"));
        // Same state seen again, for example after the app restarts.
        assertNull(RideStatusAlert.detect(RideStatusAlert.stateOf(ride), ride, "member"));
    }

    @Test public void otherChangesDoNotAlert() {
        Ride ride = ride();
        delay(ride, thirtyMinutesLater);
        String delayed = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.ON_TIME);
        ride.setDelayedDepartureTime(null);
        assertNull("Back on time", RideStatusAlert.detect(delayed, ride, "member"));

        Ride completed = ride();
        String before = RideStatusAlert.stateOf(completed);
        completed.setActivityStatus(ActivityStatus.COMPLETED);
        assertNull("Completed", RideStatusAlert.detect(before, completed, "member"));

        Ride noTime = ride();
        String onTime = RideStatusAlert.stateOf(noTime);
        noTime.setActivityStatus(ActivityStatus.DELAYED);
        assertNull("Delayed without a new time", RideStatusAlert.detect(onTime, noTime, "member"));
    }

    @Test public void missingTitleAndRideIdAreHandled() {
        Ride ride = ride();
        ride.setTitle(" ");
        String before = RideStatusAlert.stateOf(ride);
        ride.setActivityStatus(ActivityStatus.CANCELLED);
        assertEquals("Ride cancelled: Your ride", RideStatusAlert.detect(before, ride, "member").title);

        ride.setId(null);
        assertNull(RideStatusAlert.detect(before, ride, "member"));
        assertNull(RideStatusAlert.detect(before, null, "member"));
        assertEquals("", RideStatusAlert.stateOf(null));
    }

    private void delay(Ride ride, long millis) {
        ride.setActivityStatus(ActivityStatus.DELAYED);
        ride.setDelayedDepartureTime(at(millis));
    }
    private Timestamp at(long millis) { return new Timestamp(new Date(millis)); }
    private Ride ride() {
        Ride ride = new Ride(); ride.setId("ride-1"); ride.setTitle("USC to LAX");
        ride.setOrganizerId("organizer"); ride.setActivityStatus(ActivityStatus.ON_TIME);
        ride.setDepartureTime(at(departure));
        ride.setParticipants(Arrays.asList(new Participant("organizer", "Owner", at(departure - 86_400_000)),
                new Participant("member", "Member", at(departure - 86_400_000))));
        ride.setParticipantIds(Arrays.asList("organizer", "member"));
        return ride;
    }
}
