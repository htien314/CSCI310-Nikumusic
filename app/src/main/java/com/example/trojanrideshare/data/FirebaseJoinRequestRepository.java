package com.example.trojanrideshare.data;

import com.example.trojanrideshare.model.JoinRequest;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.util.Callback;
import com.example.trojanrideshare.util.Constants;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import java.util.List;

public final class FirebaseJoinRequestRepository implements JoinRequestRepository {
    private final FirebaseFirestore db;
    private final MembershipTransactions transactions;
    public FirebaseJoinRequestRepository(FirebaseFirestore db) {
        this.db = db; this.transactions = new MembershipTransactions(db);
    }
    private <T> Subscription observe(Query query, Class<T> type, Callback<List<T>> callback) {
        return query.addSnapshotListener((snapshot, error) -> {
            if (error != null) { callback.onError(error); return; }
            if (snapshot == null) return;
            try { callback.onSuccess(snapshot.toObjects(type)); }
            catch (RuntimeException e) { callback.onError(e); }
        })::remove;
    }
    @Override public Subscription observeRides(Callback<List<Ride>> callback) {
        String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
        if (uid == null) { callback.onError(new SecurityException("Please log in.")); return () -> { }; }
        return observe(db.collection(Constants.COLLECTION_RIDES).where(com.google.firebase.firestore.Filter.or(
                com.google.firebase.firestore.Filter.inArray("activityStatus", java.util.Arrays.asList("ON_TIME", "DELAYED")),
                com.google.firebase.firestore.Filter.equalTo("organizerId", uid),
                com.google.firebase.firestore.Filter.arrayContains("participantIds", uid))), Ride.class, callback);
    }
    @Override public Subscription observeMine(String uid, Callback<List<JoinRequest>> callback) {
        return observeMembership("userId", uid, callback);
    }
    @Override public Subscription observeInbox(String rideId, Callback<List<JoinRequest>> callback) {
        return observeMembership("rideId", rideId, callback);
    }
    private Subscription observeMembership(String field, String value, Callback<List<JoinRequest>> callback) {
        class Combined {
            List<JoinRequest> requests = new java.util.ArrayList<>();
            List<JoinRequest> waiting = new java.util.ArrayList<>();
            boolean requestsReady, waitingReady, stopped;
            void emit() {
                if (stopped || !requestsReady || !waitingReady) return;
                java.util.Map<String, JoinRequest> merged = new java.util.LinkedHashMap<>();
                for (JoinRequest entry : requests) merged.put(entry.getId(), entry);
                for (JoinRequest entry : waiting) if (entry.getStatus() == JoinRequest.Status.WAITLISTED)
                    merged.put(entry.getId(), entry);
                callback.onSuccess(new java.util.ArrayList<>(merged.values()));
            }
        }
        Combined state = new Combined();
        Subscription requests = observe(db.collection(Constants.COLLECTION_JOIN_REQUESTS).whereEqualTo(field, value),
                JoinRequest.class, new Callback<List<JoinRequest>>() {
                    public void onSuccess(List<JoinRequest> entries) { state.requests = entries; state.requestsReady = true; state.emit(); }
                    public void onError(Exception error) { if (!state.stopped) callback.onError(error); }
                });
        Subscription waiting = observe(db.collection(Constants.COLLECTION_RIDE_WAITLISTS).whereEqualTo(field, value),
                JoinRequest.class, new Callback<List<JoinRequest>>() {
                    public void onSuccess(List<JoinRequest> entries) { state.waiting = entries; state.waitingReady = true; state.emit(); }
                    public void onError(Exception error) {
                        // A server without the new rules must still show existing requests.
                        if (error instanceof com.google.firebase.firestore.FirebaseFirestoreException
                                && ((com.google.firebase.firestore.FirebaseFirestoreException) error).getCode()
                                == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            state.waiting = new java.util.ArrayList<>(); state.waitingReady = true; state.emit();
                        } else if (!state.stopped) callback.onError(error);
                    }
                });
        return () -> { state.stopped = true; requests.remove(); waiting.remove(); };
    }
    @Override public void mutate(String action, String rideId, String requestId, String message, Callback<Void> callback) {
        transactions.run(action, rideId, requestId, message)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }
}
