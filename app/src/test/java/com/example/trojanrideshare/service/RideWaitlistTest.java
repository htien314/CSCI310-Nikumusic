package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.*;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RideWaitlistTest {
    private static final Timestamp NOW = new Timestamp(new Date(1_000_000));
    private Ride ride(boolean full) {
        Ride ride = Ride.createNew("Airport", null, null,
                new Timestamp(new Date(100_000_000)), 2, 1000, null, "owner", "Owner", NOW);
        ride.setId("ride");
        if (full) ride.getParticipants().add(new Participant("other", "Other", NOW));
        ride.syncParticipantIds(); ride.syncCapacityStatus();
        return ride;
    }
    private MembershipTransition.Result act(Ride ride, List<JoinRequest> requests, String action, String uid) {
        return MembershipTransition.apply(ride, requests, action, uid, null, "", uid, NOW);
    }
    private JoinRequest waiting(Ride ride) {
        return act(ride, Collections.emptyList(), MembershipTransition.WAITLIST, "student").changedRequests.get(0);
    }
    @Test public void fullRideWaitlistDoesNotChangeSeatsOrParticipants() {
        Ride full = ride(true);
        MembershipTransition.Result result = act(full, Collections.emptyList(), MembershipTransition.WAITLIST, "student");
        assertFalse(result.rideChanged);
        assertEquals(JoinRequest.Status.WAITLISTED, result.changedRequests.get(0).getStatus());
        assertEquals("ride_student", result.changedRequests.get(0).getId());
        assertEquals(2, full.getParticipants().size());
        assertEquals(CapacityStatus.FULL, result.ride.getCapacityStatus());
    }
    @Test public void cannotDuplicateWaitlistOrUseItForOpenRide() {
        Ride full = ride(true);
        assertThrows(RideRuleException.class, () -> act(full, Collections.singletonList(waiting(full)), MembershipTransition.WAITLIST, "student"));
        assertThrows(RideRuleException.class, () -> waiting(ride(false)));
    }
    @Test public void cannotWaitlistOwnJoinedFinalOrDepartedRide() {
        Ride full = ride(true);
        for (String uid : Arrays.asList("owner", "other"))
            assertThrows(RideRuleException.class, () -> act(full, Collections.emptyList(), MembershipTransition.WAITLIST, uid));
        for (ActivityStatus status : Arrays.asList(ActivityStatus.CANCELLED, ActivityStatus.COMPLETED)) {
            Ride finished = ride(true); finished.setActivityStatus(status);
            assertThrows(RideRuleException.class, () -> waiting(finished));
        }
        full.setDepartureTime(NOW);
        assertThrows(RideRuleException.class, () -> waiting(full));
    }
    @Test public void cancelWaitlistAndRejoinWithoutChangingOriginalRequest() {
        Ride full = ride(true); JoinRequest waiting = waiting(full);
        JoinRequest cancelled = act(full, Collections.singletonList(waiting), MembershipTransition.CANCEL, "student").changedRequests.get(0);
        assertEquals(JoinRequest.Status.CANCELLED, cancelled.getStatus());
        assertEquals(JoinRequest.Status.WAITLISTED, waiting.getStatus());
        assertEquals(JoinRequest.Status.WAITLISTED, act(full, Collections.singletonList(cancelled), MembershipTransition.WAITLIST, "student").changedRequests.get(0).getStatus());
    }
    @Test public void openSeatRequiresRequestThenOrganizerApproval() {
        Ride full = ride(true); JoinRequest waiting = waiting(full);
        Ride open = act(full, Collections.emptyList(), MembershipTransition.LEAVE, "other").ride;
        JoinRequest pending = act(open, Collections.singletonList(waiting), MembershipTransition.REQUEST, "student").changedRequests.get(0);
        assertEquals(JoinRequest.Status.PENDING, pending.getStatus());
        assertEquals(1, open.getParticipants().size());
        MembershipTransition.Result accepted = MembershipTransition.apply(open, Collections.singletonList(pending),
                MembershipTransition.ACCEPT, "owner", pending.getId(), "", "Owner", NOW);
        assertEquals(Arrays.asList("owner", "student"), accepted.ride.getParticipantIds());
        assertEquals(CapacityStatus.FULL, accepted.ride.getCapacityStatus());
    }
    @Test public void fullClosureCanWaitlistButOrganizerRejectionStaysBlocked() {
        Ride full = ride(true); JoinRequest rejected = waiting(full);
        rejected.setStatus(JoinRequest.Status.REJECTED);
        assertThrows(RideRuleException.class, () -> act(full, Collections.singletonList(rejected), MembershipTransition.WAITLIST, "student"));
        rejected.setClosedReason("RIDE_FULL");
        assertEquals(JoinRequest.Status.WAITLISTED, act(full, Collections.singletonList(rejected), MembershipTransition.WAITLIST, "student").changedRequests.get(0).getStatus());
    }
    @Test public void waitingRidersSurviveAnotherAcceptanceWithoutBeingRejected() {
        Ride full = ride(true); JoinRequest waiting = waiting(full);
        Ride open = ride(false);
        JoinRequest pending = act(open, Collections.emptyList(), MembershipTransition.REQUEST, "newcomer").changedRequests.get(0);
        MembershipTransition.Result result = MembershipTransition.apply(open, Arrays.asList(waiting, pending),
                MembershipTransition.ACCEPT, "owner", pending.getId(), "", "Owner", NOW);
        assertEquals(1, result.changedRequests.size());
        assertEquals(JoinRequest.Status.ACCEPTED, result.changedRequests.get(0).getStatus());
        assertEquals(JoinRequest.Status.WAITLISTED, waiting.getStatus());
    }
}
