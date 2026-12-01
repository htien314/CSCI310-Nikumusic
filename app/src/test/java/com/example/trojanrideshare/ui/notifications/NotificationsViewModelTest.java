package com.example.trojanrideshare.ui.notifications;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.example.trojanrideshare.data.NotificationRepository;
import com.example.trojanrideshare.model.RideNotification;
import com.example.trojanrideshare.util.Callback;
import com.google.firebase.Timestamp;
import org.junit.Rule;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class NotificationsViewModelTest {
    @Rule public InstantTaskExecutorRule executor = new InstantTaskExecutorRule();
    private static class Fake implements NotificationRepository {
        int reads, removed, writes;
        Callback<List<RideNotification>> stream; Callback<Void> write;
        public Subscription observe(String uid, Callback<List<RideNotification>> cb) { reads++; stream=cb; return () -> removed++; }
        public void markRead(String id, Callback<Void> cb) { writes++; write=cb; }
    }
    private RideNotification event(String id, String uid, int time, boolean read) {
        RideNotification n = new RideNotification(); n.setId(id); n.setRecipientId(uid);
        n.setCreatedAt(new Timestamp(time,0)); n.setRead(read); return n;
    }
    @Test public void signedOutDoesNotSubscribeAndHasNoBadge() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start(null);
        assertEquals(0, fake.reads); assertEquals(Integer.valueOf(0), vm.getUnread().getValue());
        assertTrue(vm.getNotice().getValue().contains("Log in"));
    }
    @Test public void newestFirstAndUnreadCountExcludeOtherUsers() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start("alice");
        fake.stream.onSuccess(Arrays.asList(event("older","alice",1,false), event("other","bob",3,false),event("newer","alice",2,true)));
        assertEquals("newer", vm.getItems().getValue().get(0).getId()); assertEquals(2, vm.getItems().getValue().size());
        assertEquals(Integer.valueOf(1), vm.getUnread().getValue()); assertFalse(vm.getLoading().getValue());
    }
    @Test public void identitySwitchClearsDataAndRejectsStaleCallbacks() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start("alice");
        Callback<List<RideNotification>> old = fake.stream;
        old.onSuccess(Collections.singletonList(event("a","alice",1,false))); vm.start("bob");
        old.onSuccess(Collections.singletonList(event("a","alice",1,false))); old.onError(new Exception("old"));
        assertEquals(1, fake.removed); assertTrue(vm.getItems().getValue().isEmpty()); assertNull(vm.getNotice().getValue());
    }
    @Test public void duplicateTapWritesOnceAndFailedReadCanBeRetried() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start("alice");
        RideNotification n = event("a","alice",1,false); fake.stream.onSuccess(Collections.singletonList(n)); int[] opened={0};
        vm.open(n, () -> opened[0]++); vm.open(n, () -> opened[0]++); assertEquals(1,fake.writes);
        fake.write.onError(new Exception("offline")); assertFalse(n.isRead()); assertEquals(0,opened[0]);
        vm.open(n, () -> opened[0]++); fake.write.onSuccess(null);
        assertEquals(2,fake.writes); assertEquals(1,opened[0]); assertEquals(Integer.valueOf(0),vm.getUnread().getValue());
        vm.open(n, () -> opened[0]++); assertEquals(2,fake.writes); assertEquals(2,opened[0]);
    }
    @Test public void accountSwitchDuringWriteNeverNavigatesOrLeaksSuccess() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start("alice");
        int[] opened={0}; vm.open(event("a","alice",1,false), () -> opened[0]++);
        vm.start("bob"); fake.write.onSuccess(null); assertEquals(0,opened[0]);
        vm.open(event("a","alice",1,false), () -> opened[0]++); assertEquals(1,fake.writes);
        vm.stop(); assertEquals(2,fake.removed); assertEquals(Integer.valueOf(0),vm.getUnread().getValue());
    }
    @Test public void streamFailureIsVisibleAndRefreshRecovers() {
        Fake fake = new Fake(); NotificationsViewModel vm = new NotificationsViewModel(fake); vm.start("alice");
        fake.stream.onError(new Exception("offline")); assertTrue(vm.getNotice().getValue().contains("offline"));
        assertFalse(vm.getLoading().getValue()); vm.start("alice"); fake.stream.onSuccess(Collections.emptyList());
        assertNull(vm.getNotice().getValue()); assertEquals(1,fake.removed);
    }
}
