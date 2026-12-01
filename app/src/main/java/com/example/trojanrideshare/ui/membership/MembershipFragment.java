package com.example.trojanrideshare.ui.membership;

import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.example.trojanrideshare.R;
import com.example.trojanrideshare.ui.common.UiStyle;
import com.example.trojanrideshare.data.FirebaseJoinRequestRepository;
import com.example.trojanrideshare.model.JoinRequest;
import com.example.trojanrideshare.model.Participant;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.util.Constants;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Membership hub and ride-specific request/inbox screen, independent of other feature screens. */
public final class MembershipFragment extends Fragment {
    private MembershipViewModel model;
    private LinearLayout content;
    private FirebaseAuth.AuthStateListener authListener;
    private String rideId;
    public MembershipFragment() { super(R.layout.fragment_membership); }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        rideId = getArguments() == null ? null : getArguments().getString(Constants.ARG_RIDE_ID);
        model = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull @Override @SuppressWarnings("unchecked")
            public <T extends ViewModel> T create(@NonNull Class<T> type) {
                return (T) new MembershipViewModel(new FirebaseJoinRequestRepository(
                        FirebaseFirestore.getInstance()));
            }
        }).get(MembershipViewModel.class);
        content = view.findViewById(R.id.membership_content);
        ((TextView) view.findViewById(R.id.membership_title)).setText(rideId == null
                ? R.string.membership_title : R.string.membership_details_title);
        view.findViewById(R.id.membership_refresh).setOnClickListener(v -> reload());
        model.getRides().observe(getViewLifecycleOwner(), value -> render());
        model.getMine().observe(getViewLifecycleOwner(), value -> render());
        model.getInbox().observe(getViewLifecycleOwner(), value -> render());
        model.getBusy().observe(getViewLifecycleOwner(), value -> {
            view.findViewById(R.id.membership_refresh).setEnabled(!Boolean.TRUE.equals(value)); render();
        });
        model.getLoading().observe(getViewLifecycleOwner(), value -> view.findViewById(R.id.membership_loading)
                .setVisibility(Boolean.TRUE.equals(value) ? View.VISIBLE : View.GONE));
        model.getNotice().observe(getViewLifecycleOwner(), value ->
                ((TextView) view.findViewById(R.id.membership_notice)).setText(value));
        authListener = auth -> {
            model.start(auth.getCurrentUser() == null ? null : auth.getCurrentUser().getUid()); render();
        };
    }
    @Override public void onStart() {
        super.onStart(); FirebaseAuth.getInstance().addAuthStateListener(authListener);
    }
    @Override public void onStop() {
        FirebaseAuth.getInstance().removeAuthStateListener(authListener); super.onStop();
    }
    @Override public void onDestroyView() { content = null; super.onDestroyView(); }
    private void reload() {
        model.start(FirebaseAuth.getInstance().getCurrentUser() == null ? null
                : FirebaseAuth.getInstance().getCurrentUser().getUid()); render();
    }
    private void render() {
        if (content == null) return;
        content.removeAllViews();
        if (model.getUserId() == null) {
            button("Log in", () -> NavHostFragment.findNavController(this).navigate(R.id.action_global_login)); return;
        }
        List<Ride> rides = model.getRides().getValue();
        if (rides == null) return;
        if (rideId != null) {
            Ride ride = findRide(rideId);
            if (ride == null) { showUnavailableRequest(); return; }
            showRide(ride); return;
        }
        model.watchInbox(null);
        button("Monthly summary", () -> NavHostFragment.findNavController(this).navigate(R.id.action_global_monthlySummary));
        heading("Your rides");
        int count = 0;
        for (Ride ride : rides) if (ride.isOrganizer(model.getUserId()) || isMember(ride)) {
            rideLink(ride); count++;
        }
        if (count == 0) text("You have not joined or organized a ride yet.");
        heading("Pending requests"); count = 0;
        for (JoinRequest request : sorted(model.getMine().getValue())) if (request.getStatus() == JoinRequest.Status.PENDING) {
            Ride ride = findRide(request.getRideId());
            text((ride == null ? "Ride" : ride.getTitle()) + " · Requested " + time(request.getCreatedAt()));
            if (request.getMessage() != null && !request.getMessage().isEmpty()) text(request.getMessage());
            button("View ride", () -> open(request.getRideId()));
            button("Cancel request", () -> confirm("Cancel this pending request?", "Cancel request",
                    () -> model.act("cancel", request.getRideId(), null, null))); count++;
        }
        if (count == 0) text("You have no pending requests.");
        heading("Your waitlists"); count = 0;
        for (JoinRequest request : sorted(model.getMine().getValue())) if (request.getStatus() == JoinRequest.Status.WAITLISTED) {
            Ride ride = findRide(request.getRideId());
            text((ride == null ? "Ride" : ride.getTitle()) + " · Waitlisted " + time(request.getCreatedAt()));
            showWaitlistAvailability(ride);
            button("View waitlist", () -> open(request.getRideId()));
            button("Leave waitlist", () -> model.act("cancelWaitlist", request.getRideId(), null, null)); count++;
        }
        if (count == 0) text("You are not on any waitlists.");
        heading("Request updates"); count = 0;
        for (JoinRequest request : sorted(model.getMine().getValue())) {
            if (request.getStatus() != JoinRequest.Status.REJECTED
                    && request.getStatus() != JoinRequest.Status.CANCELLED) continue;
            Ride ride = findRide(request.getRideId());
            text((ride == null ? "Ride request" : ride.getTitle()) + " · " + label(request.getStatus().name()));
            showClosure(request);
            button("View request status", () -> open(request.getRideId()));
            if (++count == 10) break;
        }
        if (count == 0) text("No recent request updates.");
        // A quick entry point complements the full ride search.
        heading("Open rides to request"); count = 0;
        for (Ride ride : rides) if (!ride.isFinished() && beforeDeparture(ride) && !ride.isOrganizer(model.getUserId())
                && !isMember(ride) && ride.getAvailableSeats() > 0) { rideLink(ride); count++; }
        if (count == 0) text("There are no other open rides right now.");
        heading("Full rides with waitlists"); count = 0;
        for (Ride ride : rides) if (!ride.isFinished() && beforeDeparture(ride)
                && !ride.isOrganizer(model.getUserId()) && !isMember(ride) && ride.getAvailableSeats() == 0) {
            rideLink(ride); count++;
        }
        if (count == 0) text("There are no full rides to waitlist right now.");
    }
    private void showUnavailableRequest() {
        model.watchInbox(null);
        heading("Ride request");
        JoinRequest own = null;
        for (JoinRequest request : sorted(model.getMine().getValue())) {
            if (rideId.equals(request.getRideId())) { own = request; break; }
        }
        if (own != null) {
            text("Your request: " + label(own.getStatus().name()) + " · " + time(own.getCreatedAt()));
            showClosure(own);
        }
        if (own != null && own.getStatus() == JoinRequest.Status.WAITLISTED) {
            text("This waitlist is no longer active because the ride is unavailable.");
            button("Leave waitlist", () -> model.act("cancelWaitlist", rideId, null, null));
        }
        text("This ride is not available in your current list. You can still review your own request status.");
        button("Back to My Rides", () -> {
            androidx.navigation.NavController nav = NavHostFragment.findNavController(this);
            if (!nav.popBackStack(R.id.myRidesFragment, false)) nav.navigate(R.id.myRidesFragment);
        });
    }
    private void showClosure(JoinRequest request) {
        if ("RIDE_CANCELLED".equals(request.getClosedReason())) text("Ride cancelled by the organizer.");
        else if ("RIDE_FULL".equals(request.getClosedReason())) text("The ride filled before your request was accepted.");
        else if ("RIDE_COMPLETED".equals(request.getClosedReason())) text("The ride has been completed.");
    }
    private void showRide(Ride ride) {
        button("Ride details and payments", () -> {
            Bundle args = new Bundle(); args.putString(Constants.ARG_RIDE_ID, ride.getId());
            NavHostFragment.findNavController(this).navigate(R.id.action_global_rideDetails, args);
        });
        heading(ride.getTitle());
        text((ride.getOrigin() == null ? "" : ride.getOrigin().getAddress()) + " → "
                + (ride.getDestination() == null ? "" : ride.getDestination().getAddress()));
        text(time(ride.getCurrentDepartureTime()) + " · " + ride.getParticipants().size() + "/" + ride.getMaxRiders() + " riders");
        text("Status: " + label(ride.getActivityStatus().name()) + " · " + label(ride.getCapacityStatus().name()));
        heading("Participants");
        for (Participant participant : ride.getParticipants()) text(participant.getDisplayName()
                + (Objects.equals(participant.getUserId(), ride.getOrganizerId()) ? " (organizer)" : ""));
        JoinRequest own = null;
        for (JoinRequest request : model.getMine().getValue()) if (ride.getId().equals(request.getRideId())) own = request;
        if (own != null) text("Your request: " + label(own.getStatus().name()) + " · " + time(own.getCreatedAt()));
        if (isMember(ride) && !ride.isFinished()) {
            text("Leaving is allowed at least three hours before the original departure: " + time(ride.getDepartureTime()));
            if (ride.getDepartureTime() != null && ride.getDepartureTime().toDate().getTime() - System.currentTimeMillis() >= 10800000L) {
                button("Leave ride", () -> confirm(ride.isOrganizer(model.getUserId())
                    ? "Leave this ride? The most recently accepted remaining rider will become organizer. If nobody remains, the ride will be cancelled."
                    : "Leave this ride?", "Leave ride", () -> model.act("leave", ride.getId(), null, null)));
            }
        } else if (own != null && own.getStatus() == JoinRequest.Status.PENDING) {
            button("Cancel request", () -> confirm("Cancel this pending request?", "Cancel request",
                    () -> model.act("cancel", ride.getId(), null, null)));
        } else if (own != null && own.getStatus() == JoinRequest.Status.WAITLISTED) {
            showWaitlistAvailability(ride);
            if (!ride.isFinished() && beforeDeparture(ride) && ride.getAvailableSeats() > 0) {
                button("Request available seat", () -> requestDialog(ride.getId(), true));
            }
            button("Leave waitlist", () -> confirm("Leave this ride's waitlist?", "Leave waitlist",
                    () -> model.act("cancelWaitlist", ride.getId(), null, null)));
        } else if (own != null && own.getStatus() == JoinRequest.Status.REJECTED) {
            if ("RIDE_FULL".equals(own.getClosedReason()) && canWaitlist(ride)) showWaitlistButton(ride);
            else text("Your previous request was rejected. You cannot request this ride again.");
        } else if (!ride.isFinished() && beforeDeparture(ride) && !ride.isOrganizer(model.getUserId()) && !isMember(ride) && ride.getAvailableSeats() > 0) {
            button("Request to join", () -> requestDialog(ride.getId()));
        } else if (canWaitlist(ride)) {
            showWaitlistButton(ride);
        }
        if (ride.isOrganizer(model.getUserId())) {
            model.watchInbox(ride.getId()); heading("Organizer inbox");
            int count = 0;
            for (JoinRequest request : sorted(model.getInbox().getValue())) if (request.getStatus() == JoinRequest.Status.PENDING) {
                text(request.getDisplayName() + " · " + time(request.getCreatedAt()));
                if (request.getMessage() != null && !request.getMessage().isEmpty()) text(request.getMessage());
                if (!ride.isFinished()) {
                    if (beforeDeparture(ride)) button("Accept " + request.getDisplayName(), () -> model.act("accept", ride.getId(), request.getId(), null));
                    button("Reject " + request.getDisplayName(), () -> confirm("Reject this request? This rider will not be able to request this ride again.",
                            "Reject request", () -> model.act("reject", ride.getId(), request.getId(), null)));
                }
                count++;
            }
            if (count == 0) text("No pending requests for this ride.");
            heading("Waitlist"); count = 0;
            List<JoinRequest> waiting = sorted(model.getInbox().getValue());
            java.util.Collections.reverse(waiting);
            for (JoinRequest request : waiting) if (request.getStatus() == JoinRequest.Status.WAITLISTED) {
                text(request.getDisplayName() + " · Waitlisted " + time(request.getCreatedAt())); count++;
            }
            if (count == 0) text("Nobody is waiting for a seat.");
        } else model.watchInbox(null);
    }
    private boolean canWaitlist(Ride ride) {
        return !ride.isFinished() && beforeDeparture(ride) && ride.getAvailableSeats() == 0
                && !ride.isOrganizer(model.getUserId()) && !isMember(ride);
    }
    private void showWaitlistButton(Ride ride) {
        text("This ride is full. Join the waitlist to watch for an open seat. Organizer approval is still required.");
        button("Join waitlist", () -> model.act("waitlist", ride.getId(), null, null));
    }
    private void showWaitlistAvailability(Ride ride) {
        if (ride == null || ride.isFinished()) text("This waitlist is no longer active.");
        else if (!beforeDeparture(ride)) text("This ride has departed. Requests are closed.");
        else if (ride.getAvailableSeats() > 0) text("A seat is available! Open this ride to request it. Organizer approval is required; a seat is not reserved.");
        else text("You are on the waitlist. Seat availability updates here while you are in the app.");
    }
    private static boolean beforeDeparture(Ride ride) {
        return ride.getCurrentDepartureTime() != null
                && ride.getCurrentDepartureTime().toDate().getTime() > System.currentTimeMillis();
    }
    private void requestDialog(String id) { requestDialog(id, false); }
    private void requestDialog(String id, boolean fromWaitlist) {
        EditText input = new EditText(requireContext());
        input.setHint(R.string.membership_message_hint);
        input.setMinLines(2); input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Request to join").setView(input)
                .setPositiveButton("Send request", (dialog, which) -> model.act(fromWaitlist ? "requestFromWaitlist" : "request", id, null, input.getText().toString()))
                .setNegativeButton("Cancel", null).show();
    }
    private void confirm(String message, String action, Runnable run) {
        new MaterialAlertDialogBuilder(requireContext()).setMessage(message)
                .setPositiveButton(action, (dialog, which) -> run.run()).setNegativeButton("Keep", null).show();
    }
    private void open(String id) {
        Bundle args = new Bundle(); args.putString(Constants.ARG_RIDE_ID, id);
        NavHostFragment.findNavController(this).navigate(R.id.action_global_requestsInbox, args);
    }
    private void rideLink(Ride ride) {
        LinearLayout card = UiStyle.card(requireContext());
        card.addView(UiStyle.text(requireContext(), ride.getTitle(), 18, true, false));
        card.addView(UiStyle.text(requireContext(), time(ride.getCurrentDepartureTime()), 14, false, true));
        if (ride.getOrigin() != null && ride.getDestination() != null)
            card.addView(UiStyle.text(requireContext(), ride.getOrigin().getAddress() + " → " + ride.getDestination().getAddress(), 14, false, true));
        card.addView(UiStyle.text(requireContext(), ride.getParticipants().size() + " / " + ride.getMaxRiders()
                + " riders · " + label(ride.getActivityStatus().name()), 14, true, false));
        TextView action = UiStyle.text(requireContext(), "View ride →", 14, true, false);
        action.setTextColor(UiStyle.color(requireContext(), R.color.brand_primary));
        card.addView(action); card.setClickable(true); card.setFocusable(true);
        card.setOnClickListener(v -> open(ride.getId())); content.addView(card);
    }
    private Ride findRide(String id) {
        for (Ride ride : model.getRides().getValue()) if (id.equals(ride.getId())) return ride;
        return null;
    }
    private boolean isMember(Ride ride) {
        for (Participant p : ride.getParticipants()) if (Objects.equals(p.getUserId(), model.getUserId())) return true;
        return false;
    }
    private static List<JoinRequest> sorted(List<JoinRequest> values) {
        List<JoinRequest> result = new ArrayList<>(values == null ? new ArrayList<>() : values);
        result.sort(Comparator.comparing(JoinRequest::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }
    private void heading(String value) { TextView view = text(value); view.setTextSize(20); view.setPadding(0, 24, 0, 8); }
    private TextView text(String value) {
        TextView view = UiStyle.text(requireContext(), value, 16, false, false);
        content.addView(view); return view;
    }
    private void button(String title, Runnable action) {
        Button button = UiStyle.secondaryButton(requireContext()); button.setText(title); button.setMinHeight(UiStyle.dp(requireContext(), 48));
        button.setEnabled(!Boolean.TRUE.equals(model.getBusy().getValue()));
        button.setOnClickListener(view -> action.run()); content.addView(button);
    }
    private static String label(String value) { return value.toLowerCase(java.util.Locale.US).replace('_', ' '); }
    private static String time(Timestamp value) {
        return value == null ? "Time unavailable" : value.toDate().toInstant().atZone(Constants.DISPLAY_ZONE)
                .format(DateTimeFormatter.ofPattern("MMM d, h:mm a z", java.util.Locale.US));
    }
}
