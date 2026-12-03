package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.ActivityStatus;
import com.example.trojanrideshare.model.Participant;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.util.Constants;
import com.google.firebase.Timestamp;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Decides whether a participant should be told that a ride was delayed or cancelled, and words the
 * message. Pure logic: the caller remembers each ride's last seen state with {@link #stateOf} and
 * shows the alert.
 *
 * Every accepted member is alerted, including the organizer who made the change; the organizer's
 * message says "You" so it reads as a confirmation. A member is alerted only for a change seen after
 * the ride was first seen, so opening the app on a ride that was already delayed or cancelled when
 * the member joined does not alert.
 */
public final class RideStatusAlert {

    public enum Kind { DELAYED, CANCELLED }

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("EEE, MMM d 'at' h:mm a", Locale.US);

    public final Kind kind;
    public final String rideId;
    public final String title;
    public final String message;
    /** True when the alert confirms the organizer's own change. */
    public final boolean forOrganizer;

    private RideStatusAlert(Kind kind, Ride ride, String message, boolean forOrganizer) {
        this.kind = kind;
        this.forOrganizer = forOrganizer;
        this.rideId = ride.getId();
        String rideTitle = ride.getTitle() == null || ride.getTitle().trim().isEmpty()
                ? "Your ride" : ride.getTitle().trim();
        this.title = (kind == Kind.DELAYED ? "Ride delayed: " : "Ride cancelled: ") + rideTitle;
        this.message = message;
    }

    /** The part of a ride this feature watches, stored between app launches. */
    public static String stateOf(Ride ride) {
        if (ride == null) return "";
        Timestamp delayed = ride.getDelayedDepartureTime();
        return (ride.getActivityStatus() == null ? "" : ride.getActivityStatus().name())
                + "|" + (delayed == null ? "" : delayed.toDate().getTime());
    }

    /**
     * Returns the alert to show for this ride, or null.
     *
     * @param previousState what {@link #stateOf} returned the last time this user saw the ride, or
     *                      null if they have never seen it
     */
    public static RideStatusAlert detect(String previousState, Ride ride, String userId) {
        if (previousState == null || ride == null || ride.getId() == null
                || !isMember(ride, userId)) {
            return null;
        }
        String current = stateOf(ride);
        if (current.equals(previousState)) return null;

        ActivityStatus status = ride.getActivityStatus();
        boolean organizer = ride.isOrganizer(userId);
        if (status == ActivityStatus.CANCELLED) {
            return new RideStatusAlert(Kind.CANCELLED, ride, organizer
                    ? "You cancelled this ride" + departingText(ride.getDepartureTime())
                            + "."
                    : "The organizer cancelled this ride" + departingText(ride.getDepartureTime())
                            + ". Find another ride in the Search tab.", organizer);
        }
        if (status == ActivityStatus.DELAYED && ride.getDelayedDepartureTime() != null) {
            String message = (organizer ? "You delayed this ride. New departure: " : "New departure: ")
                    + format(ride.getDelayedDepartureTime());
            if (ride.getDepartureTime() != null) {
                message += " (originally " + format(ride.getDepartureTime()) + ")";
            }
            return new RideStatusAlert(Kind.DELAYED, ride, message + ".", organizer);
        }
        return null;
    }

    /** The organizer and accepted riders. Pending requesters are not members yet. */
    private static boolean isMember(Ride ride, String userId) {
        if (userId == null || userId.trim().isEmpty()) return false;
        if (ride.isOrganizer(userId)) return true;
        if (ride.getParticipantIds() != null && ride.getParticipantIds().contains(userId)) return true;
        if (ride.getParticipants() != null) {
            for (Participant participant : ride.getParticipants()) {
                if (participant != null && userId.equals(participant.getUserId())) return true;
            }
        }
        return false;
    }

    private static String departingText(Timestamp departure) {
        return departure == null ? "" : " (departing " + format(departure) + ")";
    }

    private static String format(Timestamp time) {
        return TIME.format(Instant.ofEpochMilli(time.toDate().getTime()).atZone(Constants.DISPLAY_ZONE));
    }
}
