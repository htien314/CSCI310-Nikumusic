# Ride waitlist - Estelle

Feature branch: `estelle-waitlist-feature`. This branch does not merge into `main`. Shared Firebase deployment is a separate step and has not been performed.

## Behavior

- Full, active, future rides offer Join waitlist to signed-in nonparticipants.
- Each ride/user pair has one private record in `rideWaitlists` with status WAITLISTED. Duplicate joins are blocked. Existing `joinRequests` records keep their original status values, so older apps can continue reading their inboxes.
- My Rides lists your waitlists and full rides to browse. Organizers see their ride's waitlist ordered by join time.
- Live Firestore listeners show an in-app seat-available message when a participant leaves. Open the waitlisted ride and select Request available seat, then send the request. Organizer approval is still required.
- Leaving a waitlist cancels only your entry; you may rejoin later.
- An automatic RIDE_FULL rejection can opt into a waitlist. An organizer's personal rejection remains blocked.
- Cancelled, completed and departed rides show the waitlist as inactive. Users can remove their own old entries. Historical WAITLISTED records are retained until withdrawn; there is no background cleanup.
- The waitlist does not reserve seats or enforce first-in-first-out admission. It does not send background notifications. Existing pending-request rejection when a ride fills, three-hour leave cutoff, organizer transfer, calendar and payment behavior remain in place.

## Run locally without changing the shared Firebase project

Open the repository root in Android Studio and let it configure your local Android SDK. Install test tooling with `npm ci --prefix integration-tests` if needed.

The normal build uses the existing shared Firebase configuration. Its live security rules have not been updated, so new waitlist writes require the local emulator setup below. Do not deploy rules just to run this demo.

From the repository root, start the local Authentication and Firestore emulators:

```sh
./integration-tests/node_modules/.bin/firebase emulators:start --only auth,firestore --project trojanrideshare-672ad
```

In another terminal, with an Android emulator running, build and install using the existing emulator configuration:

```sh
./gradlew :app:installDebug -PuseFirebaseEmulator=true
```

Or add `-PuseFirebaseEmulator=true` to the Android Studio Gradle build options. This flag directs Auth and Firestore to the laptop through Android emulator address 10.0.2.2. Local accounts and rides are separate from the live project; register new local accounts for the demo. Emulator data disappears on shutdown unless exported.

1. Register organizer, participant and waiting-rider accounts in the local app.
2. Organizer creates a ride with capacity 2, at least four hours in the future.
3. Participant requests to join; organizer accepts, filling the ride.
4. Waiting rider opens My Rides > Full rides with waitlists > the ride > Join waitlist.
5. Verify the rider appears in Your waitlists and can leave/rejoin without changing the ride's participants.
6. Participant leaves the ride. Waiting rider's membership screen shows that a seat is available.
7. Waiting rider selects Request available seat and sends it. Organizer accepts through the existing inbox.
8. Verify the ride has exactly two participants and the accepted rider is no longer listed as waiting.

## Verification

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
npm --prefix integration-tests test
```

Verified locally: 282 Android JVM tests passed (including seven waitlist tests); 51 Firestore emulator integration tests passed (including ten new waitlist tests); debug APK built successfully. A separate emulator demo app was launched during development. The full manual walkthrough above has not been completed, so these results describe automated JVM and database-rule verification.

The new tests cover duplicate entries, identity protection, full/active/future checks, leaving and rejoining, seat reopening, approval, and preservation of organizer rejection. The existing integration suite also verifies account, membership, completion and payment rules.

## Shared Firebase compatibility and rollout

The normal build continues to use `app/google-services.json` for `trojanrideshare-672ad` and application ID `com.example.trojanrideshare`. Authentication, account data, routes, cost splits, calendar handoff and existing ride queries are unchanged. No demo credentials or automatic demo login are included in this branch. The emulator flag remains off by default.

Waitlist storage is isolated in `rideWaitlists`; existing clients never encounter its new WAITLISTED status in their `joinRequests` queries. Existing membership writes do not read that collection. Before the new rules are deployed, the updated app still displays normal requests if the optional waitlist listener is denied, but waitlist writes will be denied until rollout. No data migration, paid Cloud Functions deployment or new composite index is needed.

To enable waitlists in the shared project, a project owner must review and deploy the included rules. This command changes the shared backend; pushing the feature branch alone does not run it:

```sh
./integration-tests/node_modules/.bin/firebase deploy --project trojanrideshare-672ad --only firestore:rules
```

Review the currently deployed rules before deployment in case the team changed them outside the repository. Then build the branch normally (without `-PuseFirebaseEmulator=true`). Existing shared accounts, including an account such as `tommy@usc.edu` if it exists there, use their normal passwords. Verify with organizer and participant accounts before merging the branch into `main`.

This version shows live in-app availability messages while the membership screen is open. It does not provide background push notifications, reserve seats or auto-enroll waitlisted users.
