package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.*;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class NotificationEventsTest {
    private final Timestamp time = new Timestamp(2000000000, 0);
    private Ride ride() {
        Ride r = Ride.createNew("Leavey to LAX", null, null, time, 3, 1000, "", "owner", "Owner", time);
        r.setId("ride"); r.getParticipants().add(new Participant("alice", "Alice", time)); r.syncParticipantIds(); return r;
    }
    private JoinRequest request(JoinRequest.Status status) {
        JoinRequest r = new JoinRequest(); r.setId("ride_bob"); r.setRideId("ride");
        r.setUserId("bob"); r.setStatus(status); return r;
    }
    @Test public void submissionAlertsOnlyOrganizerAndPreservesSource() {
        Ride ride = ride();
        RideNotification n = NotificationEvents.requests(ride, Collections.singletonList(request(JoinRequest.Status.PENDING)), "bob").get(0);
        assertEquals("owner", n.getRecipientId()); assertEquals("bob", n.getActorId());
        assertEquals(RideNotification.Type.JOIN_REQUEST, n.getType()); assertEquals("ride_bob", n.getRequestId());
        assertEquals("Leavey to LAX", n.getRideTitle()); assertFalse(n.isRead()); assertEquals(2, ride.getParticipants().size());
    }
    @Test public void approvalAndAutomaticRejectionRetainTheirDistinctOutcomes() {
        JoinRequest rejected = request(JoinRequest.Status.REJECTED); rejected.setClosedReason("RIDE_FULL");
        List<RideNotification> events = NotificationEvents.requests(ride(), Arrays.asList(request(JoinRequest.Status.ACCEPTED), rejected), "owner");
        assertEquals(RideNotification.Type.REQUEST_ACCEPTED, events.get(0).getType());
        assertEquals(RideNotification.Type.REQUEST_REJECTED, events.get(1).getType());
        assertEquals("RIDE_FULL", events.get(1).getClosedReason()); assertEquals("bob", events.get(1).getRecipientId());
    }
    @Test public void withdrawalAndSelfAlertsAreOmitted() {
        assertTrue(NotificationEvents.requests(ride(), Collections.singletonList(request(JoinRequest.Status.CANCELLED)), "bob").isEmpty());
        assertTrue(NotificationEvents.requests(ride(), Collections.singletonList(request(JoinRequest.Status.REJECTED)), "bob").isEmpty());
    }
    @Test public void delayAndFurtherDelayReachMembersWithUpdatedTime() {
        Ride before = ride(), after = ride(); after.setActivityStatus(ActivityStatus.DELAYED);
        after.setDelayedDepartureTime(new Timestamp(time.getSeconds() + 1800, 0));
        RideNotification event = NotificationEvents.rideChange(before, after, "owner").get(0);
        assertEquals("alice", event.getRecipientId()); assertEquals(RideNotification.Type.RIDE_DELAYED, event.getType());
        assertEquals(after.getCurrentDepartureTime(), event.getDepartureTime());
        before.setActivityStatus(ActivityStatus.DELAYED); before.setDelayedDepartureTime(after.getDelayedDepartureTime());
        assertTrue(NotificationEvents.rideChange(before, after, "owner").isEmpty());
        after.setDelayedDepartureTime(new Timestamp(time.getSeconds() + 3600, 0));
        assertEquals(1, NotificationEvents.rideChange(before, after, "owner").size());
    }
    @Test public void cancellationReachesOriginalMembersEvenWhenTheyAreRemoved() {
        Ride before = ride(), after = ride(); after.setParticipants(Collections.emptyList()); after.setActivityStatus(ActivityStatus.CANCELLED);
        List<RideNotification> events = NotificationEvents.rideChange(before, after, "owner");
        assertEquals(1, events.size()); assertEquals("alice", events.get(0).getRecipientId());
        assertEquals(RideNotification.Type.RIDE_CANCELLED, events.get(0).getType());
    }
    @Test public void returningOnTimeNotifiesButUnchangedOrCompletedRidesDoNot() {
        Ride before = ride(), after = ride();
        assertTrue(NotificationEvents.rideChange(before, after, "owner").isEmpty());
        before.setActivityStatus(ActivityStatus.DELAYED);
        assertEquals(RideNotification.Type.RIDE_ON_TIME, NotificationEvents.rideChange(before, after, "owner").get(0).getType());
        after.setActivityStatus(ActivityStatus.COMPLETED);
        assertTrue(NotificationEvents.rideChange(before, after, "owner").isEmpty());
    }
}
