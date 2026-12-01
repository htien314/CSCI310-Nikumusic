package com.example.trojanrideshare;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import androidx.navigation.fragment.NavHostFragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.trojanrideshare.data.FirestoreRideRepository;
import com.example.trojanrideshare.service.RideService;
import com.example.trojanrideshare.util.Callback;
import com.example.trojanrideshare.util.SystemTimeClock;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/** Real transaction delivery plus Espresso checks of recipient inboxes; isolated demo data only. */
@RunWith(AndroidJUnit4.class)
public class NotificationsBlackBoxTest {
    private MainActivity activity;
    private FirebaseFirestore db;
    private JSONObject fixture;
    private String rideId;
    @Before public void guard() {
        assertTrue(BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR
                && "demo-trojan-device".equals(FirebaseApp.getInstance().getOptions().getProjectId())
                && BuildConfig.APPLICATION_ID.endsWith(".integrationtest"));
        db=FirebaseFirestore.getInstance();
    }
    @After public void cleanup() { close(); if(BuildConfig.USE_FIREBASE_EMULATOR) FirebaseAuth.getInstance().signOut(); }

    @Test public void joinAlertOpensOrganizerInboxAndReadStatusSurvivesReopen() throws Exception {
        seed(16); login(false);
        tap("Request to join");
        onView(isAssignableFrom(EditText.class)).inRoot(isDialog()).perform(replaceText("Leavey pickup"),closeSoftKeyboard());
        onView(withText(equalToIgnoringCase("Send request"))).inRoot(isDialog()).perform(click());
        text("Your request: pending");
        login(true); alerts(); text("Unread · New join request"); text("1 unread notifications");
        assertEquals(1,notifications().size());
        tap("Open update");
        String accept="Accept "+fixture.getString("riderName");
        waitFor(()->onView(withText(accept)).perform(scrollTo()).check(matches(isDisplayed())));
        assertEquals(true,notifications().get(0).getBoolean("read"));
        login(true); alerts(); text("0 unread notifications"); text("New join request");
        onView(withId(R.id.notification_unread)).perform(click()); text("No unread notifications.");
    }
    @Test public void acceptedRequestAppearsInRequesterAlertsAndOpensRide() throws Exception {
        seed(18); login(true); tap("Accept "+fixture.getString("riderName")); text("2/3 riders");
        login(false); alerts(); text("Unread · Your request was accepted");
        assertEquals("REQUEST_ACCEPTED",notifications().get(0).getString("type"));
        tap("Open update"); text("Your request: accepted"); text("2/3 riders");
    }
    @Test public void rejectedRequestAppearsWithoutJoining() throws Exception {
        seed(19); login(true); tap("Reject "+fixture.getString("riderName"));
        onView(withText(equalToIgnoringCase("Reject request"))).inRoot(isDialog()).perform(click());
        text("No pending requests for this ride."); login(false); alerts(); text("Unread · Your request was rejected");
        tap("Open update"); text("Your request: rejected"); text("1/3 riders");
    }
    @Test public void delayedAndOnTimeAlertsShowTheUpdatedDeparture() throws Exception {
        seed(18); login(true); tap("Accept "+fixture.getString("riderName")); text("2/3 riders");
        RideService service=new RideService(new FirestoreRideRepository(db),new SystemTimeClock());
        Timestamp original=Tasks.await(db.collection("rides").document(rideId).get(Source.SERVER),15,TimeUnit.SECONDS).getTimestamp("departureTime");
        Timestamp delayed=new Timestamp(original.getSeconds()+1800,0);
        Await<com.example.trojanrideshare.model.Ride> delay=new Await<>();
        service.markDelayed(rideId,FirebaseAuth.getInstance().getUid(),delayed,delay); delay.done();
        login(false); alerts(); text("Unread · Your ride was delayed"); text("Departure:");
        DocumentSnapshot record=notifications().stream().filter(d->"RIDE_DELAYED".equals(d.getString("type"))).findFirst().get();
        assertEquals(delayed,record.getTimestamp("departureTime"));
        login(true); Await<com.example.trojanrideshare.model.Ride> onTime=new Await<>();
        service.markOnTime(rideId,FirebaseAuth.getInstance().getUid(),onTime); onTime.done();
        login(false); alerts(); text("Unread · Your ride is back on time");
    }
    @Test public void cancellationAlertsMembersAndNeverLeaksAcrossAccounts() throws Exception {
        seed(18); login(true); tap("Accept "+fixture.getString("riderName")); text("2/3 riders");
        RideService service=new RideService(new FirestoreRideRepository(db),new SystemTimeClock());
        Await<com.example.trojanrideshare.model.Ride> cancelled=new Await<>();
        service.cancelRide(rideId,FirebaseAuth.getInstance().getUid(),cancelled); cancelled.done();
        login(false); alerts(); text("Unread · Your ride was cancelled");
        // A different account cannot read the recipient's event even when it organized the ride.
        String notificationId=notifications().get(0).getId();
        login(true); alerts(); text("No notifications yet.");
        try { Tasks.await(db.collection("notifications").document(notificationId).get(Source.SERVER),15,TimeUnit.SECONDS); fail("Foreign inbox must be private"); }
        catch(java.util.concurrent.ExecutionException expected) { assertTrue(expected.getCause() instanceof FirebaseFirestoreException); }
    }
    private static class Await<T> implements Callback<T> {
        final CountDownLatch latch=new CountDownLatch(1); Exception error;
        public void onSuccess(T value){latch.countDown();} public void onError(Exception e){error=e;latch.countDown();}
        void done() throws Exception { assertTrue("Transaction timed out",latch.await(20,TimeUnit.SECONDS)); if(error!=null)throw error; }
    }
    private void seed(int scenario) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL("http://10.0.2.2:8766/seed").openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
        try {c.getOutputStream().write(new JSONObject().put("scenario",scenario).toString().getBytes(StandardCharsets.UTF_8));
            assertEquals(200,c.getResponseCode());fixture=new JSONObject(new String(c.getInputStream().readAllBytes(),StandardCharsets.UTF_8));
        }finally{c.disconnect();}
        rideId=fixture.getString("rideId");
    }
    private void login(boolean owner) throws Exception {
        close();FirebaseAuth auth=FirebaseAuth.getInstance();auth.signOut();
        Tasks.await(auth.signInWithEmailAndPassword(fixture.getString(owner?"ownerEmail":"riderEmail"),fixture.getString("password")),20,TimeUnit.SECONDS);
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity=(MainActivity)InstrumentationRegistry.getInstrumentation().startActivitySync(intent);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            Bundle args=new Bundle();args.putString("rideId",rideId);
            ((NavHostFragment)activity.getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment)).getNavController()
                    .navigate(R.id.action_global_requestsInbox,args);
        });text(fixture.getString("title"));
    }
    private void alerts(){onView(withId(R.id.notificationsFragment)).perform(click());}
    private List<DocumentSnapshot> notifications() throws Exception {
        return Tasks.await(db.collection("notifications").whereEqualTo("recipientId",FirebaseAuth.getInstance().getUid()).get(Source.SERVER),15,TimeUnit.SECONDS).getDocuments();
    }
    private void close(){if(activity!=null){MainActivity old=activity;activity=null;InstrumentationRegistry.getInstrumentation().runOnMainSync(old::finish);InstrumentationRegistry.getInstrumentation().waitForIdleSync();}}
    private void tap(String value) throws Exception {waitFor(()->onView(allOf(withText(value),isAssignableFrom(Button.class))).check(matches(isEnabled())));onView(allOf(withText(value),isAssignableFrom(Button.class))).perform(scrollTo(),click());}
    private void text(String value) throws Exception {waitFor(()->onView(withText(containsString(value))).check(matches(isDisplayed())));}
    private void waitFor(Runnable assertion) throws Exception {
        long end=System.currentTimeMillis()+20000;Throwable last=null;
        do{try{assertion.run();return;}catch(AssertionError|RuntimeException e){last=e;}Thread.sleep(100);}while(System.currentTimeMillis()<end);
        throw new AssertionError("Notification UI did not reach expected state",last);
    }
}
