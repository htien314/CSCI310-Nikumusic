package com.example.trojanrideshare.data;

import com.example.trojanrideshare.model.RideNotification;
import com.example.trojanrideshare.util.Callback;
import java.util.List;

public interface NotificationRepository {
    interface Subscription { void remove(); }
    Subscription observe(String userId, Callback<List<RideNotification>> callback);
    void markRead(String notificationId, Callback<Void> callback);
}
