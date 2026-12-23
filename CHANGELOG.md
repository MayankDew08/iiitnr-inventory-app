<!--
Release notes bundled with the app and shown in the "What's new" dialog.

This file lives at the repository root on purpose: it is the one place to edit.
At build time Gradle copies it into the app's Compose resources
(:shared:copyChangelogToComposeResources); the copy under
src/commonMain/composeResources is generated and git-ignored. Edit this file only.

While a release is in development, accumulate bullets under `## Unreleased`;
rename it to the version number when cutting the release. The app only ever
shows numeric versions, so `Unreleased` notes stay hidden until renamed.

Every bullet must start with a kind prefix, e.g. `- fix: ...`. Recognized
kinds (case-insensitive): new (also: feat, feature), fix (also: fixed),
improved (also: improvement), ui, security.

Bullets are grouped when shown in the app in this order: new, improved, ui,
fix(ed), security. The parser sorts stably, so writing order within a kind is
preserved; grouping the file the same way just makes it easier to read.
-->
# Changelog

## Unreleased
- new: Lab assistants and admins have an Analytics screen (Profile → Analytics) showing what is being asked for, which components will run out first, what nobody uses, and how often loans come back late, filtered by period, lab and category. Tap a chart to read its numbers, tap a category to see its components, and tap a tile to see who holds what is on loan or overdue, or every component running short; the restock list can be exported as CSV
- security: Lab assistants now only see and verify payments and fines for their own labs; admins still see and act on every lab
- new: A demo server can now be explored without a Google account — pick Student, Faculty, Lab assistant, Admin or Pending on the login screen, switch roles instantly from the banner while you explore, and the data resets itself on a schedule so every visit starts from the same clean slate
- ui: In demo mode a small banner shows when the demo data resets next and which role you are currently exploring as
- improved: On web and desktop, where the camera QR scan is unavailable, the request scan dialog now offers a one-tap shortcut to the seeded ready-to-issue demo request

## 1.19.1
- new: When returning items, admins and lab assistants can now mark each item as Returned, Consumed or Lost. Consumed and lost units are recorded against the request and removed from total stock
- new: Every filter dropdown (Requests, Issued, Completed, Labs and Category) now starts with an "All" checkbox that selects or clears that whole dropdown at once
- new: The Completed filter can now pick Settled and Fine Due, so every badge on an ended request can be filtered on its own
- improved: The Return Items and Issue Items dialogs now show the project and who requested from whom, and use a - N + stepper instead of a text box
- improved: The Confirm button on Return Items stays disabled until at least one quantity is above zero
- improved: Request cards now show clear item counts such as "5 requested", "2/5 issued", "3/5 returned" and "5/5 settled"
- improved: The request details table shows consumed and lost counts next to returned ones
- fix: Requests where every item was consumed or lost now show the outcome in the details table instead of an empty returned column

## 1.19.0
- new: When you already have a pending request, submitting a new one offers to merge the items into it instead of creating a separate request
- new: New notifications also show up in your device's own notification centre on Android, iOS and desktop while the app is running
- new: When an update is available it also shows up in your device's notification centre, and tapping it opens the download link
- new: Pay your fines in cash at the office: pick cash instead of UPI when starting a payment, hand over the money, and an LA confirms receipt in the app
- new: Cancel a cash payment request yourself before handing the money over, or switch it to UPI instead
- improved: Notification texts read more naturally — plain project names and clear next steps instead of status codes like (ISSUED)
- improved: Payment decision notices now read as one plain sentence that spells out the reason
- improved: A request can only hold items from one lab, so items from several labs need separate requests
- improved: Lab assistants now manage only their own lab's components, requests and fines; admins still see and act on every lab
- new: Lab assistants get a "My labs" checkbox and multi-select Category and Labs dropdowns on components, a "My requests" checkbox on requests, and keep student powers on their own requests in any lab
- improved: When someone requests the lab assistant role, the review email now names the lab they asked for
- improved: When the server can't be reached, the app now says so instead of showing a vague "unknown error"
- improved: The Requests status filter is now a set of dropdowns (Requests, Issued, Completed) with checkboxes, so you can view several statuses at once (for example Pending and Approved), and a multi-select Labs dropdown sits on the same row
- ui: Ended request badges now show what is still outstanding at a glance: Expired, Fine Due or Settled
- fix: Your Fines screen now shows only your own fines, including ones on requests from another lab, and no longer lists other students' fines for admins and lab assistants

## 1.18.2
- new: Admins and LAs can reject an approved request, with a reason
- improved: Stock is reserved as soon as a request is submitted, so the catalog no longer shows items that are already spoken for
- improved: Retracting or rejecting a request, and any part of a request that is not issued, puts the stock straight back
- improved: A partial issue is now final; the rest of the request is released instead of staying open
- ui: The Issue button is disabled until at least one item is selected
- fix: Two requests for the last units of a component can no longer both succeed

## 1.18.1
- new: About & feedback in Profile Screen: reach the team, report bugs, request features, check for updates
- new: Pay fines in the app: pay over UPI, submit your payment proof, and LAs verify it + you're notified of the decision
- new: "What's new" notes appear once after the app updates or on a fresh install (this dialog!)
- improved: Late fees are frozen the moment you return an item
- ui: Profile screen regrouped with a fines entry; avatar in the top bar with logout confirmation
- fix: Rate limiting no longer locks everyone out while browsing component images
- fix: Theme selection and "What's new" progress now persist across launches on Android, desktop and iOS
- fix: CSV export/import works in the web app again
- security: Signup role requests (LA/Faculty) are reviewed by an admin before elevation
- fix: Packaged desktop apps (Windows installers, Linux AppImage) no longer fail at launch with "Failed to launch JVM" — the bundled runtime was missing the java.sql module
- fix: Google sign-in now works in packaged desktop builds — the role cards on the login screen were silently doing nothing

## 1.17.9
- new: Fines for everyone: students see their total owed and a per-request breakdown, while LA/Admin get outstanding fines with per-student drill-down
- new: Responsive desktop layouts: master–detail requests, fines and audit log, plus wider component grids
- new: Theme mode (Auto / Light / Dark) with a preference saved on Android, desktop and iOS
- new: Profile redesign with a compact info card and appearance switcher, plus a role filter in user management
- improved: Late fee cap raised from ₹30 to a full four-year programme; the 30-day write-off still applies
- improved: Component CSV export now comes from the backend and covers every component, not just the loaded page
- ui: Renamed "Fulfilled" to "Issued" throughout the app
- fix: Renewal-reminder emails now send for the correct reminder kind
- fix: Fines screens show specific load errors and handle missing item data cleanly
- fix: Request notifications are sent only after the database commit, so failed requests no longer notify
- security: Web sessions keep the token out of localStorage (in-memory token plus an httpOnly cookie); Android backups exclude the token
- security: Closed self-service admin escalation, rate-limit bypasses, and lingering password logins for Google-linked accounts; login is throttled per account
- improved: Request details show absolute due dates (e.g. 20 Aug 2026) instead of "Due in 24d"