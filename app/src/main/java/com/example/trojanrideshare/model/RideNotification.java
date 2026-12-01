package com.example.trojanrideshare.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

/** An immutable event snapshot apart from the recipient's read flag. */
public class RideNotification {
    public enum Type { JOIN_REQUEST, REQUEST_ACCEPTED, REQUEST_REJECTED, RIDE_DELAYED, RIDE_ON_TIME, RIDE_CANCELLED }
    @DocumentId private String id;
    private String recipientId, actorId, rideId, rideTitle, requestId, closedReason;
    private Type type;
    private Timestamp createdAt, departureTime;
    private boolean read;
    public RideNotification() { }
    public String getId() { return id; }
    public void setId(String value) { id = value; }
    public String getRecipientId() { return recipientId; }
    public void setRecipientId(String value) { recipientId = value; }
    public String getActorId() { return actorId; }
    public void setActorId(String value) { actorId = value; }
    public String getRideId() { return rideId; }
    public void setRideId(String value) { rideId = value; }
    public String getRideTitle() { return rideTitle; }
    public void setRideTitle(String value) { rideTitle = value; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String value) { requestId = value; }
    public String getClosedReason() { return closedReason; }
    public void setClosedReason(String value) { closedReason = value; }
    public Type getType() { return type; }
    public void setType(Type value) { type = value; }
    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp value) { createdAt = value; }
    public Timestamp getDepartureTime() { return departureTime; }
    public void setDepartureTime(Timestamp value) { departureTime = value; }
    public boolean isRead() { return read; }
    public void setRead(boolean value) { read = value; }
}
