package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.ActivityStatus;
import com.example.trojanrideshare.model.JoinRequest;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.model.RideNotification;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Objects;

/** Pure event selection; adapters persist these in the same transaction as the source change. */
public final class NotificationEvents {
    private NotificationEvents() { }

    public static List<RideNotification> requests(Ride ride, List<JoinRequest> changed, String actor) {
        List<RideNotification> events = new ArrayList<>();
        for (JoinRequest request : changed) {
            RideNotification.Type type;
            String recipient;
            switch (request.getStatus()) {
                case PENDING: type = RideNotification.Type.JOIN_REQUEST; recipient = ride.getOrganizerId(); break;
                case ACCEPTED: type = RideNotification.Type.REQUEST_ACCEPTED; recipient = request.getUserId(); break;
                case REJECTED: type = RideNotification.Type.REQUEST_REJECTED; recipient = request.getUserId(); break;
                default: continue; // Withdrawing your own request needs no alert to yourself.
            }
            if (recipient == null || recipient.equals(actor)) continue;
            RideNotification event = event(ride, actor, recipient, type);
            event.setRequestId(request.getId());
            event.setClosedReason(request.getClosedReason());
            events.add(event);
        }
        return events;
    }

    public static List<RideNotification> rideChange(Ride before, Ride after, String actor) {
        List<RideNotification> events = new ArrayList<>();
        RideNotification.Type type;
        if (after.getActivityStatus() == ActivityStatus.CANCELLED
                && before.getActivityStatus() != ActivityStatus.CANCELLED) {
            type = RideNotification.Type.RIDE_CANCELLED;
        } else if (after.getActivityStatus() == ActivityStatus.DELAYED
                && (before.getActivityStatus() != ActivityStatus.DELAYED
                || !Objects.equals(before.getCurrentDepartureTime(), after.getCurrentDepartureTime()))) {
            type = RideNotification.Type.RIDE_DELAYED;
        } else if (before.getActivityStatus() == ActivityStatus.DELAYED
                && after.getActivityStatus() == ActivityStatus.ON_TIME) {
            type = RideNotification.Type.RIDE_ON_TIME;
        } else return events;
        for (String uid : new LinkedHashSet<>(before.getParticipantIds())) {
            if (uid != null && !uid.equals(actor)) {
                RideNotification event = event(before, actor, uid, type);
                event.setDepartureTime(after.getCurrentDepartureTime());
                events.add(event);
            }
        }
        return events;
    }

    private static RideNotification event(Ride ride, String actor, String recipient, RideNotification.Type type) {
        RideNotification event = new RideNotification();
        event.setActorId(actor); event.setRecipientId(recipient);
        event.setRideId(ride.getId()); event.setRideTitle(ride.getTitle());
        event.setType(type); event.setDepartureTime(ride.getCurrentDepartureTime());
        return event;
    }
}
