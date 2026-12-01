package com.example.trojanrideshare.data;

import com.example.trojanrideshare.model.JoinRequest;
import com.example.trojanrideshare.model.Participant;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.service.MembershipTransition;
import com.example.trojanrideshare.service.RideRuleException;
import com.example.trojanrideshare.util.Constants;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Transaction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs membership actions as Firestore transactions from the app, replacing the team's
 * {@code membership} Cloud Function so the project works on the free Spark plan.
 * MembershipTransition decides the outcome; firestore.rules re-check permissions and cutoffs.
 */
final class MembershipTransactions {

    private static final List<String> CLOSES_PENDING_REQUESTS = Arrays.asList(
            MembershipTransition.ACCEPT, MembershipTransition.LEAVE, MembershipTransition.CANCEL_RIDE);

    private final FirebaseFirestore db;

    MembershipTransactions(FirebaseFirestore db) {
        this.db = db;
    }

    Task<Void> run(String action, String rideId, String targetId, String message) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            return Tasks.forException(new SecurityException("Please log in first."));
        }
        CollectionReference requests = db.collection(Constants.COLLECTION_JOIN_REQUESTS);

        // Transactions can't run queries, so the pending requests are found first and re-read inside.
        // Only the organizer may list a ride's requests; for anyone else the list is simply empty.
        Task<List<DocumentReference>> pending = CLOSES_PENDING_REQUESTS.contains(action)
                ? requests.whereEqualTo("rideId", rideId).whereEqualTo("status", "PENDING").get()
                        .continueWith(task -> task.isSuccessful() ? refs(task.getResult())
                                : Collections.<DocumentReference>emptyList())
                : Tasks.forResult(Collections.emptyList());

        return pending
                .continueWithTask(task -> db.runTransaction(transaction -> {
                    apply(transaction, action, rideId, targetId, message, uid, task.getResult());
                    return null;
                }))
                .continueWithTask(task -> task.isSuccessful()
                        ? Tasks.forResult((Void) null)
                        : Tasks.forException(forUser(task.getException())));
    }

    private void apply(Transaction transaction, String action, String rideId, String targetId,
                       String message, String uid, List<DocumentReference> pendingRefs)
            throws FirebaseFirestoreException {
        // A cancelled/completed ride may no longer be readable by a waiting nonparticipant.
        // Withdrawing one's private entry needs no ride read and cannot change ride membership.
        if ("cancelWaitlist".equals(action)) {
            DocumentReference entry = db.collection(Constants.COLLECTION_RIDE_WAITLISTS)
                    .document(MembershipTransition.requestId(rideId, uid));
            DocumentSnapshot snapshot = transaction.get(entry);
            if (!snapshot.exists() || !uid.equals(snapshot.getString("userId"))
                    || !"WAITLISTED".equals(snapshot.getString("status"))) {
                throw new RideRuleException("You are no longer on this waitlist. Refresh the ride.");
            }
            transaction.update(entry, "status", "CANCELLED", "updatedAt", FieldValue.serverTimestamp());
            return;
        }
        DocumentReference rideRef = db.collection(Constants.COLLECTION_RIDES).document(rideId);
        CollectionReference requests = db.collection(Constants.COLLECTION_JOIN_REQUESTS);

        DocumentSnapshot rideSnapshot = transaction.get(rideRef);
        if (!rideSnapshot.exists()) throw new RideRuleException("Ride not found.");
        Ride ride = rideSnapshot.toObject(Ride.class);

        boolean promoting = "requestFromWaitlist".equals(action);
        boolean waitlistAction = MembershipTransition.WAITLIST.equals(action);
        String ownId = MembershipTransition.requestId(rideId, uid);
        DocumentReference waitingRef = db.collection(Constants.COLLECTION_RIDE_WAITLISTS).document(ownId);
        // Existing actions do not read the new collection, so the original app flow remains usable
        // even before its rules have been deployed. Both waitlist writes and promotions are atomic.
        DocumentSnapshot waitingSnapshot = waitlistAction || promoting
                ? transaction.get(waitingRef) : null;
        JoinRequest waiting = waitingSnapshot != null && waitingSnapshot.exists()
                ? waitingSnapshot.toObject(JoinRequest.class) : null;
        Map<String, JoinRequest> found = new LinkedHashMap<>();
        addRequest(found, transaction.get(requests.document(MembershipTransition.requestId(rideId, uid))), rideId);
        if (targetId != null) addRequest(found, transaction.get(requests.document(targetId)), rideId);
        for (DocumentReference ref : pendingRefs) addRequest(found, transaction.get(ref), rideId);

        if (promoting && (waiting == null || waiting.getStatus() != JoinRequest.Status.WAITLISTED)) {
            throw new RideRuleException("You are no longer on this waitlist. Refresh the ride.");
        }
        JoinRequest original = found.get(ownId);
        if (waitlistAction) {
            if (MembershipTransition.WAITLIST.equals(action) && original != null
                    && (original.getStatus() == JoinRequest.Status.PENDING
                    || (original.getStatus() == JoinRequest.Status.REJECTED
                    && !"RIDE_FULL".equals(original.getClosedReason())))) {
                throw new RideRuleException("Your existing request does not allow joining this waitlist.");
            }
            found.remove(ownId);
            if (waiting != null) found.put(ownId, waiting);
        }
        String displayName = null;
        if (MembershipTransition.REQUEST.equals(action) || MembershipTransition.WAITLIST.equals(action) || promoting) {
            DocumentSnapshot profile = transaction.get(db.collection("users").document(uid));
            displayName = profile.getString("nickname");
            if (displayName == null) throw new RideRuleException("Finish your profile before requesting rides.");
        }

        if (promoting && waiting != null
                && waiting.getStatus() == JoinRequest.Status.WAITLISTED && original != null
                && original.getStatus() == JoinRequest.Status.REJECTED
                && "RIDE_FULL".equals(original.getClosedReason())) {
            found.put(ownId, waiting);
        }
        MembershipTransition.Result result = MembershipTransition.apply(ride, new ArrayList<>(found.values()),
                promoting ? MembershipTransition.REQUEST : action,
                uid, targetId, message, displayName, Timestamp.now());

        if (result.rideChanged) {
            // Only membership fields; route, times, notes and costs are never rewritten.
            Map<String, Object> fields = new HashMap<>();
            fields.put("participants", participantMaps(result.ride.getParticipants()));
            fields.put("participantIds", result.ride.getParticipantIds());
            fields.put("organizerId", result.ride.getOrganizerId());
            fields.put("activityStatus", result.ride.getActivityStatus().name());
            fields.put("capacityStatus", result.ride.getCapacityStatus().name());
            transaction.update(rideRef, fields);
        }
        for (JoinRequest request : result.changedRequests) {
            transaction.set(waitlistAction ? waitingRef : requests.document(request.getId()),
                    requestMap(request, found.containsKey(request.getId())));
        }
        if (promoting && waiting != null
                && waiting.getStatus() == JoinRequest.Status.WAITLISTED) {
            transaction.update(waitingRef, "status", "CANCELLED", "updatedAt", FieldValue.serverTimestamp());
        }
    }

    private static void addRequest(Map<String, JoinRequest> found, DocumentSnapshot snapshot, String rideId) {
        if (!snapshot.exists()) return;
        JoinRequest request = snapshot.toObject(JoinRequest.class);
        if (request != null && rideId.equals(request.getRideId())) found.put(snapshot.getId(), request);
    }

    private static List<DocumentReference> refs(QuerySnapshot snapshot) {
        List<DocumentReference> refs = new ArrayList<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) refs.add(document.getReference());
        return refs;
    }

    private static List<Map<String, Object>> participantMaps(List<Participant> participants) {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (Participant participant : participants) {
            Map<String, Object> map = new HashMap<>();
            map.put("userId", participant.getUserId());
            map.put("displayName", participant.getDisplayName());
            map.put("acceptedAt", participant.getAcceptedAt());
            maps.add(map);
        }
        return maps;
    }

    // The server stamps updatedAt (and createdAt for a new or resubmitted request), so the rules can check it.
    private static Map<String, Object> requestMap(JoinRequest request, boolean existed) {
        boolean submitted = request.getStatus() == JoinRequest.Status.PENDING
                || request.getStatus() == JoinRequest.Status.WAITLISTED;
        Map<String, Object> map = new HashMap<>();
        map.put("rideId", request.getRideId());
        map.put("userId", request.getUserId());
        map.put("displayName", request.getDisplayName());
        map.put("message", request.getMessage() == null ? "" : request.getMessage());
        map.put("status", request.getStatus().name());
        map.put("createdAt", submitted || !existed ? FieldValue.serverTimestamp() : request.getCreatedAt());
        map.put("updatedAt", FieldValue.serverTimestamp());
        if (!submitted && request.getClosedReason() != null) map.put("closedReason", request.getClosedReason());
        return map;
    }

    /** Rule messages pass through; a rules denial means the ride changed or a cutoff passed meanwhile. */
    static Exception forUser(Exception e) {
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof RideRuleException || cause instanceof SecurityException) return (Exception) cause;
            cause = cause.getCause();
        }
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return new RideRuleException("This change isn't allowed right now. Refresh the ride and try again.");
            }
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                return new RideRuleException("Couldn't reach the server. Check your connection and try again.");
            }
        }
        return e;
    }
}
