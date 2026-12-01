package com.example.trojanrideshare.data;

import com.example.trojanrideshare.model.RideNotification;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Transaction;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Called after all transaction reads; retries never commit duplicate or partial alerts. */
final class NotificationWrites {
    static void append(FirebaseFirestore db, Transaction transaction, List<RideNotification> events) {
        for (RideNotification event : events) {
            Map<String, Object> fields = new HashMap<>();
            fields.put("recipientId", event.getRecipientId()); fields.put("actorId", event.getActorId());
            fields.put("rideId", event.getRideId()); fields.put("rideTitle", event.getRideTitle());
            fields.put("type", event.getType().name()); fields.put("requestId", event.getRequestId());
            fields.put("closedReason", event.getClosedReason()); fields.put("departureTime", event.getDepartureTime());
            fields.put("createdAt", FieldValue.serverTimestamp()); fields.put("read", false);
            transaction.set(db.collection("notifications").document(), fields);
        }
    }
    private NotificationWrites() { }
}
