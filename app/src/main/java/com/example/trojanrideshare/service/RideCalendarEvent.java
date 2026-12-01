package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.ActivityStatus;
import com.example.trojanrideshare.model.Participant;
import com.example.trojanrideshare.model.Ride;

import java.util.concurrent.TimeUnit;

/** Calendar details for a student's upcoming ride; no calendar/database writes. */
public final class RideCalendarEvent {
    public final String title;
    public final String pickup;
    public final String destination;
    public final long beginMillis;
    public final long endMillis;

    private RideCalendarEvent(Ride ride) {
        title = ride.getTitle() == null ? "" : ride.getTitle();
        pickup = ride.getOrigin() == null || ride.getOrigin().getAddress() == null
                ? "" : ride.getOrigin().getAddress();
        destination = ride.getDestination() == null || ride.getDestination().getAddress() == null
                ? "" : ride.getDestination().getAddress();
        beginMillis = ride.getCurrentDepartureTime().toDate().getTime();
        // A convenient editable default, not an estimate of the journey duration.
        endMillis = beginMillis + TimeUnit.HOURS.toMillis(1);
    }

    public static boolean canAdd(Ride ride, String userId, long nowMillis) {
        if (ride == null || userId == null || userId.trim().isEmpty()
                || (ride.getActivityStatus() != ActivityStatus.ON_TIME
                    && ride.getActivityStatus() != ActivityStatus.DELAYED)
                || ride.getCurrentDepartureTime() == null
                || ride.getCurrentDepartureTime().toDate().getTime() <= nowMillis) {
            return false;
        }
        if (ride.isOrganizer(userId)) return true;
        if (ride.getParticipants() != null) {
            for (Participant participant : ride.getParticipants()) {
                if (participant != null && userId.equals(participant.getUserId())) return true;
            }
        }
        return false;
    }

    public static RideCalendarEvent fromRide(Ride ride, String userId, long nowMillis) {
        if (!canAdd(ride, userId, nowMillis)) {
            throw new IllegalArgumentException("Only members can add an upcoming active ride.");
        }
        return new RideCalendarEvent(ride);
    }
}
