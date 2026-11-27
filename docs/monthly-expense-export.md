# Monthly expense CSV export

Sprint addition based on the latest main at ea37bf2, November 27, 2026.

## User story and acceptance criteria

As a student, I want to download my monthly ride expenses so I can review them outside the app.

- Monthly Summary offers Export CSV after the selected account/month has loaded.
- The Android file picker lets the user choose the filename and destination.
- Only completed rides with a saved cost share for that student and scheduled departures in the selected Los Angeles month are included.
- Every row contains scheduled departure, ride title, route, role, actual total cost, the student's assigned share, paid/outstanding amounts, and payment status. The totals row uses the same calculation as Monthly Summary.
- An empty month exports headers and zero totals.
- Cancelling or failing to save allows a retry. The selected month/account are preserved while the picker is open; an account change prevents writing.
- No new Firebase schema, security rules or storage permission is required.

## Implementation

MonthlySummaryService.completedRidesForMonth is shared by the screen's calculation and MonthlyExpenseCsv, avoiding separate month/membership filters. MonthlyExpenseCsv quotes commas, quotes and line breaks, writes money from integer cents, and treats spreadsheet-like title/address input as text. It exports no user IDs, USC IDs, email addresses or other participants' shares.

MonthlyExpenseExportViewModel retains the pending account/month through activity recreation, persists the small picker metadata for process recreation, and writes UTF-8 data off the UI thread. If the process stops during a save, a restored screen explains that a retry is needed. The screen fetches current authorized data after the user chooses a destination; this is a fresh export, not a frozen copy of earlier screen data.

## Verification

- Debug APK build passed.
- Complete JVM suite: 278 passed, zero failures/errors/skips. Eleven new cases cover month/user filters, paid/unpaid totals, Los Angeles boundaries, delayed/completed-month behavior, CSV escaping and Unicode, spreadsheet formula-like input, exact money, missing fields, sorting, empty months, and invalid arguments.
- Android test APK compiled.
- Android lint passed with existing warnings.
- All five monthly-export device checks passed on Pixel 4 / Android 13 / API 33 using local demo Firebase services. The first case saved and read a CSV through the actual system document picker and Downloads provider. The remaining cases verified previous/empty-month contents, cancellation, save-failure retry, restored picker metadata, interrupted-save recovery and account-change protection.

Run the focused device checks:

```sh
npm ci --prefix functions
TROJAN_DEVICE_SUITE=monthly-export TROJAN_TEST_LOCATIONS=fixture npm --prefix functions run test:device
```

The device suite seeds only the demo backend and uses the separate local-test APK. It runs one actual system Save-dialog test, injects save/cancel/failure results for additional cases, and checks export state restoration and account-change protection.

## Sprint report notes

Completed implementation: monthly expense CSV export, a shared month/user selector, a native save-file action, error/cancellation handling, and automated tests. Record the team's actual planning, scrum meetings and review separately; these implementation notes do not supply meeting records or TA approval.
