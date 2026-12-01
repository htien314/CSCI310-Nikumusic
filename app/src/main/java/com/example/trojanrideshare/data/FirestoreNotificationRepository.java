package com.example.trojanrideshare.data;

import com.example.trojanrideshare.model.RideNotification;
import com.example.trojanrideshare.util.Callback;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.ArrayList;
import java.util.List;

public final class FirestoreNotificationRepository implements NotificationRepository {
    private final FirebaseFirestore db;
    public FirestoreNotificationRepository(FirebaseFirestore db) { this.db = db; }
    @Override public Subscription observe(String uid, Callback<List<RideNotification>> callback) {
        // One equality query needs no composite index; sort the class-project inbox locally.
        ListenerRegistration registration = db.collection("notifications")
                .whereEqualTo("recipientId", uid).addSnapshotListener((snapshot, error) -> {
                    if (error != null) { callback.onError(error); return; }
                    if (snapshot == null) return;
                    List<RideNotification> values = new ArrayList<>();
                    try {
                        for (com.google.firebase.firestore.DocumentSnapshot document : snapshot.getDocuments()) {
                            RideNotification value = document.toObject(RideNotification.class);
                            if (value != null && value.getType() != null) values.add(value);
                        }
                        callback.onSuccess(values);
                    } catch (RuntimeException e) { callback.onError(e); }
                });
        return registration::remove;
    }
    @Override public void markRead(String id, Callback<Void> callback) {
        db.collection("notifications").document(id).update("read", true)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }
}
