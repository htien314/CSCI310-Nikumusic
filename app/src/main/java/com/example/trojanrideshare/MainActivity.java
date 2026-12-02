package com.example.trojanrideshare;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.trojanrideshare.ui.notify.RideStatusNotifier;
import com.example.trojanrideshare.util.Constants;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Single activity for the whole app. Every screen is a Fragment destination in
 * res/navigation/nav_graph.xml; the bottom bar switches between the main tabs.
 */
public class MainActivity extends AppCompatActivity {

    @Nullable private NavController navController;

    // Android 13+ needs the user's permission before ride-update notifications can pop up.
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // Pad for the status bar; BottomNavigationView pads itself for the system nav bar.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            return insets;
        });

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment == null) {
            return;
        }
        NavController navController = navHostFragment.getNavController();
        this.navController = navController;
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        com.google.android.material.appbar.MaterialToolbar toolbar = findViewById(R.id.app_toolbar);
        toolbar.setNavigationOnClickListener(v -> {
            if (!navController.navigateUp()) com.example.trojanrideshare.ui.auth.AccountNavigation.showProfile(navController);
        });
        navController.addOnDestinationChangedListener((controller, destination, args) -> {
            int id = destination.getId();
            boolean topLevel = id == R.id.profileFragment || id == R.id.searchFragment
                    || id == R.id.createRideFragment || id == R.id.myRidesFragment;
            toolbar.setVisibility(topLevel ? android.view.View.GONE : android.view.View.VISIBLE);
            toolbar.setTitle(destination.getLabel());
        });
        NavigationUI.setupWithNavController(bottomNav, navController);
        bottomNav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.profileFragment) {
                com.example.trojanrideshare.ui.auth.AccountNavigation.showProfile(navController, true);
                return true;
            }
            return NavigationUI.onNavDestinationSelected(item, navController);
        });
        bottomNav.setOnItemReselectedListener(item -> {
            if (item.getItemId() == R.id.profileFragment) {
                com.example.trojanrideshare.ui.auth.AccountNavigation.showProfile(navController, true);
            } else {
                navController.popBackStack(item.getItemId(), false);
            }
        });

        askForNotificationPermission();
        if (savedInstanceState == null) openRideFromNotification(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openRideFromNotification(intent);
    }

    /** Opens the ride details screen, for example from a ride-update notification. */
    public void openRide(String rideId) {
        if (navController == null || rideId == null) return;
        Bundle args = new Bundle();
        args.putString(Constants.ARG_RIDE_ID, rideId);
        navController.navigate(R.id.action_global_rideDetails, args);
    }

    private void openRideFromNotification(@Nullable Intent intent) {
        if (intent == null) return;
        String rideId = intent.getStringExtra(RideStatusNotifier.EXTRA_RIDE_ID);
        if (rideId == null) return;
        intent.removeExtra(RideStatusNotifier.EXTRA_RIDE_ID);
        openRide(rideId);
    }

    private void askForNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isRunningUiTests()) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    /** The system permission dialog would cover the screen that Espresso tests are driving. */
    private static boolean isRunningUiTests() {
        try {
            Class.forName("androidx.test.espresso.Espresso");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
