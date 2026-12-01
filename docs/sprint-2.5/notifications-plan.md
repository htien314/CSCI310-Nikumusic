# Project 2.5 sprint: ride notifications

Team 03: Nikumusic

Status: proposed customer scope; implementation is complete on `hailey/ride-notifications`, with local verification recorded in [notification validation](notification-validation.md). The team must confirm additional features with its TA/customer if the original required capabilities are complete. This document does not record customer approval or meetings that have not occurred.

## Preface and sprint goal

Our Project 2.4 app lets students coordinate rides, but students have to revisit individual screens to find out what changed. This sprint adds an in-app notification inbox so organizers can notice new requests and riders can find request decisions and schedule changes in one place. The existing calendar handoff on main is retained.

Goal: deliver an account-specific, persistent inbox covering join requests, acceptance/rejection, delays, return to on-time status, and cancellation, without changing the established membership, payment, or three-hour cutoff rules.

## Product backlog

| Priority | User story | Proposed estimate | Selected this sprint? |
|---|---|---:|---|
| 1 | As an organizer, I want a notification when someone requests my ride so I can review it. | 3 points | Yes |
| 1 | As a requester, I want an accepted/rejected notification so I know the outcome. | 3 points | Yes |
| 1 | As a ride member, I want delays and cancellations to appear in my inbox so I can adjust my plans. | 5 points | Yes |
| 2 | As a user, I want unread indicators, timestamps, and a link to the relevant ride/request. | 5 points | Yes |
| 2 | As a user, I want an alert when a ride returns to its original departure time. | 2 points | Yes |
| 3 | As a user, I want phone push notifications while the app is closed. | 8 points | No |
| 3 | As a user, I want notification preferences and reminders before departure. | 5 points | No |
| 3 | As a rider, I want a waitlist for full rides. | 8 points | No |
| 4 | As an organizer, I want recurring rides with independent membership per trip. | 8 points | No |

Estimates are planning suggestions, not hours worked or measured team velocity. The team should revise the backlog and accept estimates before recording its sprint baseline.

## Sprint backlog and tasks

| Task | Proposed effort | Suggested responsibility | Acceptance evidence |
|---|---:|---|---|
| Confirm scope and finalize acceptance criteria with TA | 0.5 hour | Hailey + team | Record actual decision/date |
| Add event model and deterministic selection of recipients | 2 hours | Hailey | Unit tests for request/status events |
| Persist notifications in source transactions and protect database access | 3 hours | Hailey; teammate review | Permission and rollback tests |
| Add Alerts tab, unread badge/filter, timestamps and related-screen navigation | 3 hours | Hailey; teammate UI review | Espresso tests |
| Rehearse multi-account workflows and integrate with existing features | 2 hours | All members | Recorded checks and defects |
| Update README, collect evidence and conduct sprint review | 1.5 hours | All members | Report and working software ZIP |

These are suggested assignments and estimates, not claims about work completed by teammates. Confirm owners and actual remaining effort at the first team scrum.

## Acceptance criteria

1. Submitting a valid request creates one new-request event for the organizer. It does not grant membership.
2. Accepting or rejecting a pending request produces the correct requester event. Automatic rejection when the last seat fills retains the `RIDE_FULL` reason.
3. A delay reaches accepted members except the acting organizer and includes the new departure time. Changing the delay again creates a new event; saving an unchanged time does not.
4. Returning a delayed ride to On time produces a corresponding event with the original departure time.
5. Cancelling a ride alerts its accepted members. Pending requests closed by cancellation receive request-rejected updates with a cancellation reason.
6. Failed or unauthorized actions commit neither source changes nor alerts. Clients cannot fabricate an alert without the matching source transition.
7. Alerts are newest first, show timestamps in Los Angeles time, and have an unread count and unread-only filter.
8. Opening an unread event persists its read flag before navigating to the matching membership/ride screen. Read flags survive app reopening.
9. A rejected requester can still open their request outcome when the underlying final ride is private.
10. Signing out or switching accounts clears the old account's inbox and listeners. Only the recipient may read an alert or mark it read.

## Definition of done

- App and instrumentation APKs build.
- New unit, rules and device tests pass; existing affected membership tests pass.
- README describes improvements since Project 2.4, reproducible tests and the Firestore rules rollout.
- Team reviews the code and TA confirms the selected customer scope.
- Team performs and documents at least five actual scrum meetings and a final review.
- Final code ZIP and sprint PDF match the reviewed version.

## Suggested meeting checkpoints

Use these as an agenda, not as completed meeting records: (1) scope/estimates, (2) event model and permissions, (3) UI integration, (4) multi-account verification, (5) regression and packaging. The sprint review is a separate end-of-sprint meeting.

Track remaining tasks or estimated remaining hours after each meeting. Record actual work and remaining effort; do not derive velocity or burndown from invented numbers.

## Technical scope and rollout

This increment is an in-app inbox, not Android system push notifications. Updates are saved by the new client in the same Firestore transaction as their source action. An organizer can trigger a notification for an offline recipient; the recipient sees it on the next app connection. There is no automatic backfill for historical events and no notification for changes made by older clients or the legacy Cloud Functions path.

The new `notifications` collection uses an equality query on recipient ID and local ordering for the class-project dataset. No composite index or paid Cloud Functions deployment is needed. A project owner must deploy the updated `firestore.rules` before distributing this build against live Firebase. Until rollout, test with local emulators; otherwise atomic actions containing notification writes will be denied by the old rules. Do not replace rules with open permissions.

## Submission checklist

- [ ] TA/customer scope confirmed
- [ ] Team reviews estimates, ownership and sprint baseline
- [ ] At least five actual daily scrums recorded
- [ ] Code review and final live/environment rehearsal completed
- [ ] Final review meeting recorded, including incomplete work and process improvements
- [ ] README and test evidence updated for the submitted commit
- [ ] Full project ZIP and sprint report PDF submitted separately
