package com.example.trojanrideshare.ui.notifications;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.trojanrideshare.data.NotificationRepository;
import com.example.trojanrideshare.model.RideNotification;
import com.example.trojanrideshare.util.Callback;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One activity-scoped inbox feeds both the navigation badge and the screen. */
public final class NotificationsViewModel extends ViewModel {
    private final NotificationRepository repository;
    private final MutableLiveData<List<RideNotification>> items = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Integer> unread = new MutableLiveData<>(0);
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> notice = new MutableLiveData<>();
    private final Set<String> pending = new HashSet<>();
    private NotificationRepository.Subscription subscription;
    private String userId;
    private int generation;
    public NotificationsViewModel(NotificationRepository repository) { this.repository = repository; }
    public LiveData<List<RideNotification>> getItems() { return items; }
    public LiveData<Integer> getUnread() { return unread; }
    public LiveData<Boolean> getLoading() { return loading; }
    public LiveData<String> getNotice() { return notice; }
    public String getUserId() { return userId; }
    public void start(String uid) {
        stop(); userId = uid; notice.setValue(null); publish(new ArrayList<>());
        if (uid == null) { notice.setValue("Log in to see your ride notifications."); return; }
        loading.setValue(true); int epoch = generation;
        subscription = repository.observe(uid, new Callback<List<RideNotification>>() {
            public void onSuccess(List<RideNotification> values) {
                if (epoch != generation) return;
                List<RideNotification> own = new ArrayList<>();
                for (RideNotification value : values) if (uid.equals(value.getRecipientId())) own.add(value);
                publish(own); loading.setValue(false); notice.setValue(null);
            }
            public void onError(Exception e) {
                if (epoch != generation) return;
                loading.setValue(false); notice.setValue("Couldn't refresh notifications. " + message(e));
            }
        });
    }
    public void open(RideNotification item, Runnable navigate) {
        if (userId == null || !userId.equals(item.getRecipientId()) || item.getId() == null) return;
        if (item.isRead()) { navigate.run(); return; }
        if (!pending.add(item.getId())) return;
        int epoch = generation; notice.setValue(null);
        repository.markRead(item.getId(), new Callback<Void>() {
            public void onSuccess(Void unused) {
                if (epoch != generation) return;
                pending.remove(item.getId()); item.setRead(true);
                // A snapshot may already have replaced this instance while the write was pending.
                List<RideNotification> values = new ArrayList<>(items.getValue());
                for (RideNotification value : values) if (item.getId().equals(value.getId())) value.setRead(true);
                publish(values); navigate.run();
            }
            public void onError(Exception e) {
                if (epoch != generation) return;
                pending.remove(item.getId()); notice.setValue("Couldn't mark this notification as read. " + message(e));
            }
        });
    }
    private void publish(List<RideNotification> values) {
        values.sort(Comparator.comparing(RideNotification::getCreatedAt,
                Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(RideNotification::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        items.setValue(values);
        int count = 0; for (RideNotification value : values) if (!value.isRead()) count++;
        unread.setValue(count);
    }
    public void stop() {
        generation++; pending.clear(); loading.setValue(false);
        if (subscription != null) subscription.remove();
        subscription = null; userId = null; publish(new ArrayList<>());
    }
    private static String message(Exception e) { return e.getMessage() == null ? "Please try again." : e.getMessage(); }
    @Override protected void onCleared() { stop(); }
}
