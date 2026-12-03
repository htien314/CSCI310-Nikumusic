package com.example.trojanrideshare.ui.notify;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.trojanrideshare.MainActivity;
import com.example.trojanrideshare.R;
import com.example.trojanrideshare.data.FirestoreRideRepository;
import com.example.trojanrideshare.data.RideRepository;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.service.RideStatusAlert;
import com.example.trojanrideshare.util.Callback;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.List;

/**
 * Watches the signed-in student's rides while the app is running and shows a pop-up (heads-up)
 * notification when one of them is delayed or cancelled, including on the organizer's own phone.
 *
 * The project runs on the Spark plan without Cloud Functions, so there is no server push: changes
 * that happen while the app isn't running are shown the next time the app starts, because the last
 * seen state of each ride is kept on the device.
 */
public final class RideStatusNotifier {

    public static final String CHANNEL_ID = "ride_updates";
    public static final String EXTRA_RIDE_ID = "com.example.trojanrideshare.extra.RIDE_ID";

    private static final String TAG = "RideStatusNotifier";
    private static final String PREFS = "ride_status_seen";

    private final Application app;
    private final SharedPreferences seen;
    private final RideRepository rides;
    @Nullable private RideRepository.Subscription subscription;
    @Nullable private String watchedUserId;
    @Nullable private Activity resumedActivity;

    private RideStatusNotifier(Application app) {
        this.app = app;
        this.seen = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.rides = new FirestoreRideRepository(FirebaseFirestore.getInstance());
    }

    /** Call once from Application.onCreate, after Firebase is configured. */
    public static void start(Application app) {
        RideStatusNotifier notifier = new RideStatusNotifier(app);
        notifier.createChannel();
        app.registerActivityLifecycleCallbacks(notifier.activityTracker);
        FirebaseAuth.getInstance().addAuthStateListener(auth -> notifier.watch(auth.getUid()));
    }

    private void watch(@Nullable String userId) {
        if (userId != null && userId.equals(watchedUserId)) return;
        if (subscription != null) subscription.cancel();
        subscription = null;
        watchedUserId = userId;
        if (userId == null) return;
        subscription = rides.listenToParticipating(userId, new Callback<List<Ride>>() {
            @Override public void onSuccess(List<Ride> result) {
                if (userId.equals(watchedUserId)) check(userId, result);
            }
            @Override public void onError(Exception e) {
                Log.w(TAG, "Couldn't watch ride updates", e);
            }
        });
    }

    private void check(String userId, List<Ride> result) {
        SharedPreferences.Editor editor = seen.edit();
        for (Ride ride : result) {
            if (ride.getId() == null) continue;
            String key = userId + "/" + ride.getId();
            RideStatusAlert alert = RideStatusAlert.detect(seen.getString(key, null), ride, userId);
            editor.putString(key, RideStatusAlert.stateOf(ride));
            if (alert != null) show(alert);
        }
        editor.apply();
    }

    private void show(RideStatusAlert alert) {
        if (canPostNotifications()) {
            Intent open = new Intent(app, MainActivity.class)
                    .putExtra(EXTRA_RIDE_ID, alert.rideId)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent tap = PendingIntent.getActivity(app, alert.rideId.hashCode(), open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder builder = new NotificationCompat.Builder(app, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_nav_rides)
                    .setContentTitle(alert.title)
                    .setContentText(alert.message)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(alert.message))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_EVENT)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setContentIntent(tap)
                    .setAutoCancel(true);
            try {
                NotificationManagerCompat.from(app).notify(alert.rideId.hashCode(), builder.build());
            } catch (SecurityException e) {
                Log.w(TAG, "Notification permission was revoked", e);
                showInApp(alert);
            }
        } else {
            showInApp(alert);
        }
    }

    /**
     * Notifications are turned off: show the alert inside the app if it's open. Skipped for the
     * organizer, who is already looking at the change they just made, so the bar doesn't cover
     * the ride screen's buttons.
     */
    private void showInApp(RideStatusAlert alert) {
        if (alert.forOrganizer) return;
        Activity activity = resumedActivity;
        if (!(activity instanceof MainActivity)) return;
        Snackbar snackbar = Snackbar.make(activity.findViewById(R.id.main),
                alert.title + "\n" + alert.message, Snackbar.LENGTH_LONG);
        snackbar.setAnchorView(R.id.bottom_nav);
        snackbar.setAction("View", v -> ((MainActivity) activity).openRide(alert.rideId));
        snackbar.show();
    }

    private boolean canPostNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(app).areNotificationsEnabled();
    }

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                app.getString(R.string.notify_channel_name), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(app.getString(R.string.notify_channel_description));
        app.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private final Application.ActivityLifecycleCallbacks activityTracker =
            new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(@NonNull Activity activity) { resumedActivity = activity; }
                @Override public void onActivityPaused(@NonNull Activity activity) {
                    if (resumedActivity == activity) resumedActivity = null;
                }
                @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
                @Override public void onActivityStarted(@NonNull Activity a) { }
                @Override public void onActivityStopped(@NonNull Activity a) { }
                @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
                @Override public void onActivityDestroyed(@NonNull Activity a) { }
            };
}
