# AI Usage Log — WIA2007 Appendix 2(b) Compliance

**Project:** UM-Ride (Universiti Malaya Campus Carpooling App)  
**Course:** WIA2007 Mobile Application Development (2026/2027 Semester 1)

---

## Instructions for All Team Members

In accordance with WIA2007 Academic Integrity guidelines (Appendix 2(b)), **every team member must log all AI-assisted tasks** used during design, coding, debugging, or testing.

1. **Log Immediately:** Add a new row to the table below as soon as you complete an AI-assisted task, before opening a Pull Request.
2. **Preserve Exact Prompts:** Paste the exact prompt or query you entered (do not paraphrase).
3. **Document Human Verification:** Never copy-paste AI output blindly. You must record how you tested, debugged, refactored, or modified the generated code to fit our architecture (`Clean Architecture + MVVM + Repository Pattern`) and constraints.
4. **Submission:** Role 1 (Project Manager) will compile and verify this log before the final report deadline (**10 January 2027**).

---

## AI Usage Log Table

| Date | Team Member | Module / Feature | AI Tool Used | Exact Prompt / Query | AI Output Summary | Manual Verification, Testing & Modifications Made |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 2026-11-22 | Member 1 (Auth/Profile Lead) | Module 1: `@siswa.um.edu.my` Email Domain Validation (`AuthViewModel.kt`) | Gemini 2.5 Pro | "Write a Kotlin function and JUnit4 test cases for validating Universiti Malaya student emails ending with @siswa.um.edu.my, returning sealed validation states." | Generated a regex-based email validator using `Patterns.EMAIL_ADDRESS` and 3 basic JUnit4 tests. | Replaced `android.util.Patterns.EMAIL_ADDRESS` with a pure Kotlin regex so unit tests run on the local JVM without Robolectric; added edge-case tests for uppercase domains, whitespace trimming, and `@um.edu.my` rejection; verified all 6 JUnit tests pass via `./gradlew test`. |
| 2026-11-24 | Member 3 (Backend & Concurrency) | Module 2: Atomic Seat Reservation (`BookingRepositoryImpl.kt`) | ChatGPT (GPT-4o) | "Implement FirebaseFirestore runTransaction in Kotlin to decrement availableSeats on /rides/{rideId} and create a booking subcollection document without overbooking." | Provided a `runTransaction` snippet that decremented `availableSeats` and wrote to `/bookings`. | Added `Result<Unit>` error mapping and an explicit guard for `availableSeats <= 0` throwing `RideFullException`; added status transition to `"FULL"` when `availableSeats - 1 == 0`; tested concurrency behavior using Firebase Local Emulator with two simultaneous coroutines to confirm zero negative seat counts. |
| 2026-11-25 | Member 1 (PM & Auth/Profile Lead) | Root Gradle/Koin DI Setup & Module 1 (`com.um.carpool.feature.auth`) | Antigravity (Gemini) | "Role 1: Setup root repository configuration, Gradle dependencies, Koin DI, and build AuthRepositoryImpl.kt, AuthViewModel.kt, AuthScreens.kt, and domain validation unit tests." | Generated AGP 9.4.1 / Compose Material 3 Gradle setup, Koin DI module, `AuthValidator`, Firebase `AuthRepositoryImpl`, `AuthViewModel` (`StateFlow`), Material 3 Auth/Profile/Driver screens, and JUnit4 tests. | Configured conditional `google-services` plugin activation and `FirebaseApp` availability checks so builds and tests succeed even before `google-services.json` is added locally; replaced deprecated `MenuAnchorType` with `ExposedDropdownMenuAnchorType`; tuned Gradle JVM memory settings (`-Xmx1536m`) and verified `./gradlew testDebugUnitTest assembleDebug` passes with 12/12 unit tests and zero warnings. |
| 2026-12-21 | Member 2 (Architect & Ride-Feed) | Role 2: Core infrastructure (`Resource.kt`, `Ride.kt`, NavHost + bottom-nav scaffold) and Ride Feed (`RideFeedViewModel.kt`, `RideFeedScreen.kt`, `RideCard.kt`) | Claude Code (Claude Opus 5.5) | "hi can u do role 2 for me" (agent read `docs/TEAM_PROMPTS.md` Role 2 prompt and Role 1's scaffold on `feat/auth-profile`) | Generated `Resource<T>` sealed class, shared `Ride` model with Firestore field contract, live Firestore snapshot-listener repository, filter logic (faculty, ±15 min dismissal slot, destination), Material 3 feed with Loading/Empty/Error states and previews, top-level NavHost with placeholder tabs for Roles 3 and 5, and 16 JUnit tests. | `./gradlew :app:assembleDebug :app:testDebugUnitTest` passes (28/28 tests including Role 1's). TODO by Member 2: run on a device with `google-services.json`, seed sample `/rides` documents, and record any manual changes here. |
| 2026-12-21 | Role 5 contributor | Commute assistant and SDG 13 impact | Codex | "ok now do role 5 next and check it yourself like you did for role 4" | Added Gemini parsing through a callable function, offline ride matching, a carbon dashboard, and idempotent ride crediting. | Codex built the debug APK and passed 34 Android unit tests, 2 Android emulator tests, and 4 backend tests. The Firestore emulator verified that concurrent requests credited the same completed ride once. Live Gemini testing and human review are pending. |
