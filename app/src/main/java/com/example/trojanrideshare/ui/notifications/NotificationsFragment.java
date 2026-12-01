package com.example.trojanrideshare.ui.notifications;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.example.trojanrideshare.R;
import com.example.trojanrideshare.model.RideNotification;
import com.example.trojanrideshare.ui.common.UiStyle;
import com.example.trojanrideshare.util.Constants;
import com.google.firebase.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class NotificationsFragment extends Fragment {
    private NotificationsViewModel model;
    private LinearLayout content;
    private boolean unreadOnly;
    public NotificationsFragment() { super(R.layout.fragment_notifications); }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        model = new ViewModelProvider(requireActivity()).get(NotificationsViewModel.class);
        content = view.findViewById(R.id.notification_content);
        unreadOnly = state != null && state.getBoolean("unreadOnly");
        com.google.android.material.switchmaterial.SwitchMaterial filter = view.findViewById(R.id.notification_unread);
        filter.setChecked(unreadOnly);
        filter.setOnCheckedChangeListener((button, checked) -> { unreadOnly = checked; render(); });
        view.findViewById(R.id.notification_retry).setOnClickListener(v -> model.start(
                com.google.firebase.auth.FirebaseAuth.getInstance().getUid()));
        model.getItems().observe(getViewLifecycleOwner(), values -> render());
        model.getUnread().observe(getViewLifecycleOwner(), value -> ((TextView) view.findViewById(R.id.notification_count))
                .setText(getString(R.string.notifications_unread_count, value)));
        model.getNotice().observe(getViewLifecycleOwner(), value -> ((TextView) view.findViewById(R.id.notification_notice)).setText(value));
        model.getLoading().observe(getViewLifecycleOwner(), value -> view.findViewById(R.id.notification_loading)
                .setVisibility(Boolean.TRUE.equals(value) ? View.VISIBLE : View.GONE));
    }
    private void render() {
        if (content == null) return;
        content.removeAllViews();
        if (model.getUserId() == null) {
            Button login = UiStyle.secondaryButton(requireContext()); login.setText(R.string.notifications_login);
            login.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.action_global_login));
            content.addView(login); return;
        }
        List<RideNotification> values = model.getItems().getValue();
        int shown = 0;
        for (RideNotification item : values) {
            if (unreadOnly && item.isRead()) continue;
            shown++;
            LinearLayout card = UiStyle.card(requireContext());
            card.addView(UiStyle.text(requireContext(), (item.isRead() ? "" : "Unread · ") + title(item), 18, true, false));
            card.addView(UiStyle.text(requireContext(), item.getRideTitle(), 16, false, false));
            if (item.getType() == RideNotification.Type.RIDE_DELAYED || item.getType() == RideNotification.Type.RIDE_ON_TIME)
                card.addView(UiStyle.text(requireContext(), "Departure: " + time(item.getDepartureTime()), 14, false, false));
            if ("RIDE_FULL".equals(item.getClosedReason())) card.addView(UiStyle.text(requireContext(), "The last seat was filled.", 14, false, true));
            if ("RIDE_CANCELLED".equals(item.getClosedReason())) card.addView(UiStyle.text(requireContext(), "The organizer cancelled this ride.", 14, false, true));
            card.addView(UiStyle.text(requireContext(), time(item.getCreatedAt()), 14, false, true));
            Button open = UiStyle.secondaryButton(requireContext()); open.setText(R.string.notifications_open);
            open.setOnClickListener(v -> model.open(item, () -> {
                if (!isAdded() || getView() == null || !getLifecycle().getCurrentState()
                        .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return;
                // The membership screen can display request outcomes even for now-private rides.
                Bundle args = new Bundle(); args.putString(Constants.ARG_RIDE_ID, item.getRideId());
                NavHostFragment.findNavController(this).navigate(R.id.action_global_requestsInbox, args);
            }));
            card.addView(open); content.addView(card);
        }
        if (shown == 0) content.addView(UiStyle.text(requireContext(), unreadOnly
                ? getString(R.string.notifications_no_unread) : getString(R.string.notifications_empty), 16, false, true));
    }
    private static String title(RideNotification item) {
        switch (item.getType()) {
            case JOIN_REQUEST: return "New join request";
            case REQUEST_ACCEPTED: return "Your request was accepted";
            case REQUEST_REJECTED: return "Your request was rejected";
            case RIDE_DELAYED: return "Your ride was delayed";
            case RIDE_ON_TIME: return "Your ride is back on time";
            case RIDE_CANCELLED: return "Your ride was cancelled";
            default: return "Ride update";
        }
    }
    private static String time(Timestamp value) {
        return value == null ? "Syncing time..." : value.toDate().toInstant().atZone(Constants.DISPLAY_ZONE)
                .format(DateTimeFormatter.ofPattern("MMM d, h:mm a z", Locale.US));
    }
    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("unreadOnly", unreadOnly); super.onSaveInstanceState(state);
    }
    @Override public void onDestroyView() { content = null; super.onDestroyView(); }
}
