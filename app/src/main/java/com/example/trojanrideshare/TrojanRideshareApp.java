
package com.example.trojanrideshare;

import android.app.Application;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;

public class TrojanRideshareApp extends Application {

    // Enable only with -PuseFirebaseEmulator=true for local Firebase testing.
    private static final boolean USE_FIREBASE_EMULATOR = BuildConfig.USE_FIREBASE_EMULATOR;

    @Override
    public void onCreate() {
        super.onCreate();

        if (BuildConfig.DEBUG && USE_FIREBASE_EMULATOR) {

            // Local Firebase Authentication Emulator
            FirebaseAuth.getInstance()
                    .useEmulator("10.0.2.2", 9099);

            // Local Cloud Firestore Emulator
            FirebaseFirestore firestore =
                    FirebaseFirestore.getInstance();

            firestore.useEmulator("10.0.2.2", 8080);

            com.google.firebase.functions.FirebaseFunctions.getInstance("us-central1").useEmulator("10.0.2.2", 5001);

            // Disable local persistence during emulator testing.
            FirebaseFirestoreSettings settings =
                    new FirebaseFirestoreSettings.Builder()
                            .setPersistenceEnabled(false)
                            .build();

            firestore.setFirestoreSettings(settings);
        }

        // Alerts riders when a ride they joined is delayed or cancelled.
        com.example.trojanrideshare.ui.notify.RideStatusNotifier.start(this);
    }
}
