# Add to Calendar

Based on freshly fetched main at ea37bf2. Scope: organizers and accepted participants can open an editable calendar event for an upcoming On-Time or Delayed ride. Pending requesters and unrelated users cannot use the action. The helper also rejects missing times, departures at/before now, and final ride statuses.

The event uses the ride's current departure (including delay), the pickup address, a destination description, and a title prefixed with TrojanRideShare. Times are passed as epoch milliseconds with the Los Angeles timezone. The one-hour end is a clearly described editable default. Other riders' names, contact details and account IDs are not exported.

The feature hands off to Android's ACTION_INSERT calendar editor. It makes no database/calendar writes and requests no calendar permissions. The calendar app and user control whether an event is saved, and duplicate event handling. Changes and cancellations in TrojanRideShare do not sync to saved events.

## Demo

1. Configure a calendar app on the demo device before presenting; some apps require an account.
2. Sign into TrojanRideShare as the organizer or an accepted member of a future ride.
3. Open Ride Details and tap Add to Calendar.
4. Show the prefilled title, pickup and departure. Adjust the end time as needed, then save or cancel in Calendar.
5. For a delayed ride, reopen it and add a new event to demonstrate the updated departure. Existing calendar events must be edited manually.

## Checks

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
npm ci --prefix functions
TROJAN_RIDE_SUITE=calendar npm --prefix functions run test:ride:device
```

Eight JVM cases exercise event data, membership, final statuses, delayed timestamps, time boundaries and missing data. The focused device suite tests the real Ride Details button, inspects the outgoing calendar intent without saving an event, checks member/stranger visibility, and simulates a missing calendar handler followed by retry. It uses only the isolated demo backend and separate local-test APK.

Verified November 30, 2026: all 275 JVM tests passed (including the eight calendar cases), assembleDebug and lintDebug succeeded, and all three calendar Espresso tests passed on Pixel 4 / API 33. Earlier device attempts were interrupted by launcher ANR dialogs and an emulator network outage; the unchanged device tests passed after the environment recovered.

The UI checks inspect the outgoing intent and simulate cancelling the editor; they do not verify saving into a configured calendar account. Configure Calendar before the demo and check the final Save step on that device.
