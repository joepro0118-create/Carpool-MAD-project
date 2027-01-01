# Product Requirements Document (PRD): UM-Ride
**Course:** WIA2007 Mobile Application Development (2026/2027 Semester 1)  
**Theme:** Mobile Application and SDGs: Making Technology Purposeful for a Better Future  
**Target SDG:** SDG 13 – Climate Action (Targets 13.2 & 13.3)  
**Target Community:** Universiti Malaya (UM) Students & Campus Commuters  

---

## 1. Executive Summary & Problem Context
### 1.1 Problem Statement
Universiti Malaya (UM) commuters face severe daily mobility bottlenecks during peak class dismissal hours (4:00 PM – 7:00 PM) and sudden tropical rainstorms:
* **For Non-Drivers:** Campus shuttle buses face unpredictable intervals and overcrowding, last-mile transit to nearby LRT stations (LRT Universiti, LRT Kerinchi) is inconvenient, and e-hailing platforms (e.g., Grab) impose high surge fares.
* **For Student Drivers:** Parking spaces across faculties (e.g., FSKTM, Engineering, Law, Science, Business) are chronically congested, while single-occupancy drivers bear fuel and toll costs alone despite having empty seats.

### 1.2 Solution Overview
**UM-Ride** is a verified, faculty-centric peer-to-peer carpooling mobile application built natively for Android. Unlike generic on-demand e-hailing platforms, UM-Ride aligns rides with **fixed faculty lecture dismissal schedules** and **common residential corridors** (e.g., KK1–KK13, Section 17, Bangsar South, LRT Universiti). It uses a transparent non-commercial fuel-subsidy cost-splitting model, integrates AI for natural-language commute matching, provides pickup check-in and campus SOS safety tools, and quantifies cumulative $CO_2$ savings to advance **SDG 13 (Climate Action)**.

### 1.3 SDG 13 Alignment
* **Target 13.2 (Climate Change Measures in Planning):** Reduces single-occupancy vehicle (SOV) traffic entering and exiting UM gates, lowering campus carbon emissions and parking congestion.
* **Target 13.3 (Awareness & Human Capacity):** Educates and motivates students through real-time personal and inter-faculty carbon offset metrics ($\text{kg } CO_2$ saved and urban tree equivalents).

---

## 2. Target Users & Stakeholders
* **Primary Users (Riders):** UM students relying on public transit or e-hailing seeking affordable, weather-safe rides home after class.
* **Primary Users (Drivers):** UM student vehicle owners seeking to offset petrol/toll costs and reduce solo driving fatigue.
* **Institutional Stakeholders:** UM Sustainable Development Centre (UMSDC), Department of Development & Estate Maintenance (JPPHB), Residential College Committees (JTK), and UM Security Office (`03-7967 7070`).

---

## 3. Functional Requirements (5 Core Modules, 15 FRs)

### Module 1: Campus Authentication & Trust Verification
* **FR-1.1 (Domain-Restricted Registration & Verification):** The system shall restrict user registration and authentication exclusively to verified Universiti Malaya student email addresses (`@siswa.um.edu.my`) via Firebase Authentication email verification, enforced in both client validation and Cloud Firestore Security Rules.
* **FR-1.2 (Academic & Commute Profile Management):** The user shall be able to create and edit their profile with their full name, primary UM faculty/academy, matric ID, gender preference, and default residential zone (KK1–KK13, Section 17, Bangsar South).
* **FR-1.3 (Driver Vehicle Onboarding):** Users opting to offer rides shall be able to register and update their vehicle details (car model, color, license plate number, and passenger seat capacity from 1 to 6), with vehicle details restricted to the driver and confirmed passengers.

### Module 2: Faculty-Schedule Ride Publishing & Matching
* **FR-2.1 (Schedule-Aligned Ride Posting & Lifecycle Management):** Verified drivers shall be able to publish carpool listings tied to UM pickup faculties, departure timestamps, destination corridors, seat capacity, base fuel cost, and gender preference, and manage upcoming/active rides (start, complete, or cancel via My Rides).
* **FR-2.2 (Multi-Criteria Ride Filtering):** Riders shall be able to filter active carpool listings in real time by pickup faculty, lecture dismissal time window ($\pm 15\text{ mins}$), destination corridor, and gender-matching preference.
* **FR-2.3 (Concurrency-Safe Atomic Seat Reservation):** Riders shall be able to reserve available seats in real time using atomic Cloud Firestore transactions (`runTransaction`) that decrement `availableSeats`, prevent duplicate or overbooked reservations, and automatically mark rides as `FULL` when remaining seats reach zero.

### Module 3: Route Mapping & Automated Fuel-Split Cost-Sharing
* **FR-3.1 (Interactive Route Preview & Fair Fuel-Subsidy Calculation):** The system shall display an interactive Google Maps route preview and compute a capped, non-commercial fuel and toll split (`RM 0.25/km + tolls`) using Google Routes API distance lookup or manual distance entry.
* **FR-3.2 (Dynamic Multi-Rider Cost Recalculation):** The system shall dynamically recalculate and lower the per-person fuel and toll share as additional passengers join the vehicle.
* **FR-3.3 (Peer-to-Peer Trip Settlement Tracking):** Upon ride completion, the system shall display final per-passenger fares and allow checked-in riders to report off-app payment (*"Mark as paid"*) and drivers to confirm receipt (*"Confirm received"*), while waiving fares for no-show bookings.

### Module 4: In-Ride Safety, Pickup Verification & Emergency Dispatch
* **FR-4.1 (Active Trip Status & Contact Sharing):** Users shall be able to share live trip details (driver name, vehicle plate, planned Google Maps route link, and optional current GPS snapshot) with an emergency contact via the Android share sheet.
* **FR-4.2 (Campus Emergency SOS Dispatch):** The system shall provide a one-tap SOS workflow during active rides that displays live GPS coordinates, launches the UM Security Office dialer (`03-7967 7070`), and prepares an emergency SMS prefilled with coordinates and ride details.
* **FR-4.3 (Live Pickup Check-In & Participant-Only 3D Trip Map):** Matched drivers and passengers shall be able to coordinate pickup on an interactive 3D trip map with participant-only location sharing and require passenger check-in before starting the ride.

### Module 5: AI Commute Assistant & SDG 13 Carbon Tracker
* **FR-5.1 (AI Natural-Language Commute Recommender):** An integrated AI assistant (Gemini via Firebase Callable Function `parseCommute`, with direct Gemini API and offline regex fallbacks) shall parse natural-language commute requests (e.g., *"From FSKTM to Section 17 at 5pm"*) and rank matching carpools within $\pm 15$ minutes of the requested Malaysia time.
* **FR-5.2 (Carbon Footprint Offset Calculator):** The system shall automatically compute net $CO_2$ emissions avoided per completed trip using the formula:
  $$\text{CO}_2\text{ Saved (kg)} = \text{Distance (km)} \times 0.192 \times \text{Checked-In Passengers}$$
  alongside urban tree equivalents (US EPA: 60 kg CO₂ per urban tree seedling grown for 10 years), using idempotent server-side crediting so each completed ride is credited at most once.
* **FR-5.3 (Personal & Inter-Faculty SDG 13 Leaderboard):** The system shall aggregate individual and faculty-wide $CO_2$ savings into a real-time UM sustainability dashboard, trip impact calculator, and inter-faculty leaderboard.

---

## 4. Non-Functional Requirements (NFRs)
1. **NFR-1 (Peak-Hour Performance & Latency):** The ride discovery feed and atomic seat reservation transactions shall load and complete within **2.5 seconds** under simulated peak dismissal concurrency (50 simultaneous reads/booking requests) using indexed Cloud Firestore queries.
2. **NFR-2 (Data Privacy & Security):** All authentication tokens, profiles, and ride data shall be transmitted over HTTPS/TLS, with Cloud Firestore Security Rules enforcing strict `@siswa.um.edu.my` verification, atomic seat-decrement invariants, server-owned carbon totals, and participant-only access to pickup locations and vehicle details.

---

## 5. Technical Architecture & Stack
* **Mobile Platform:** Native Android (Minimum SDK 26 / Android 8.0+, Target SDK 34)
* **Language & UI Framework:** Kotlin, Jetpack Compose, Material Design 3 (Light & Dark themes)
* **Architecture & DI:** Clean Architecture + MVVM + Repository Pattern (`StateFlow`), Koin DI
* **Backend & Database:** Firebase Authentication (`@siswa.um.edu.my`), Cloud Firestore, Firebase Cloud Functions (Node.js)
* **Maps & Geospatial:** Google Maps SDK for Android, Google Routes API, `FusedLocationProviderClient`
* **AI Integration:** Gemini (`parseCommute` Firebase Callable Function + direct `gemini-2.5-flash` REST fallback + offline regex parser)
* **Version Control & Project Management:** GitHub (feature-branch workflow into `dev` / `main`) & Trello

---

## 6. Database Schema Overview (Cloud Firestore)
* `users/{uid}`: `fullName`, `siswaEmail`, `matricId`, `faculty`, `residentialZone`, `genderPreference`, `role`, `totalCo2SavedKg`, `vehicleInfo{model, licensePlate, color, seatCapacity}`
* `rides/{rideId}`: `driverId`, `driverName`, `driverVerified`, `originFaculty`, `destinationZone`, `departureTimestamp`, `availableSeats`, `totalSeats`, `estimatedDistanceKm`, `baseFuelCostRm`, `genderPreference`, `status` (`OPEN`, `FULL`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED`)
* `rides/{rideId}/pickup/details` *(driver and booked passengers only)*: `latitude`, `longitude`
* `rides/{rideId}/bookings/{riderId}`: `rideId`, `riderId`, `riderName`, `pickupNote`, `calculatedShareRm`, `paymentStatus` (`PENDING`, `REPORTED`, `CONFIRMED`, `NO_SHOW`), `sosTriggered`, `createdAt`
* `carbonFacultyTotals/{facultyId}`: `faculty`, `totalCo2SavedKg`, `completedTrips`
* `completedRideEvents/{rideId}` *(server-only)*: `distanceKm`, `passengerIds` (idempotent carbon crediting)

---

## 7. Team Roles & Responsibilities (6 Members)
Every team member contributes **at least 20 hours** and actively writes code (aligned with `README.md` package ownership and Git branches).

| Role | Git Branch | Assigned Kotlin Package & Core Responsibilities |
| :--- | :--- | :--- |
| **Role 1 — Project Manager & Auth/Profile Lead** | `feat/auth-profile` | `com.um.carpool.feature.auth` — Root Gradle/Koin setup, `@siswa.um.edu.my` Auth & Email Verification (**FR-1.1**), Profile Setup/Editing (**FR-1.2**), Driver Vehicle Onboarding (**FR-1.3**), Trello/Git coordination, and AI Usage Log compilation. |
| **Role 2 — Software Architect & Ride-Feed Lead** | `feat/ride-feed` | `com.um.carpool.core.*` & `com.um.carpool.feature.rides.feed` — Core `Resource`/Navigation architecture, real-time Firestore Ride Feed, Multi-Criteria Filtering (**FR-2.2**), and Loading/Empty/Error state views. |
| **Role 3 — Backend & Concurrency Developer** | `feat/ride-booking` | `com.um.carpool.feature.rides.booking` & `pickup` — Ride Posting & My Rides lifecycle (**FR-2.1**), Atomic Firestore `runTransaction` Seat Booking (**FR-2.3**), Trip Settlement (**FR-3.3**), and Pickup Check-In (**FR-4.3**). |
| **Role 4 — Maps, Cost-Splitting & Safety Developer** | `feat/cost-safety` | `com.um.carpool.feature.cost_safety` — Google Maps/Routes integration & Fuel-Subsidy Calculator (**FR-3.1**, **FR-3.2**), Active Trip Sharing (**FR-4.1**), and UM Security SOS Dispatch (**FR-4.2**). |
| **Role 5 — AI Integration & SDG 13 Analytics Developer** | `feat/ai-sdg` | `com.um.carpool.feature.ai_sdg` & `functions/` — Gemini Natural-Language Commute Assistant (**FR-5.1**), Idempotent $CO_2$ Offset Engine (**FR-5.2**), and Inter-Faculty SDG 13 Leaderboard (**FR-5.3**). |
| **Role 6 — UI/UX Polish, QA & NFR Benchmarking Lead** | `chore/theme-testing` | `com.um.carpool.core.ui` & `src/test` / `src/androidTest` — Material 3 Light/Dark theme & contrast accessibility, Auth/Booking UI tests, 50-rider concurrency verification, and throttled feed latency benchmarking (**NFR-1**, **NFR-2**). |

---

## 8. Milestones & Deliverables Timeline
* **Group Registration:** Sunday, 21 October 2026
* **User Study & Stakeholder Survey Completion:** Week 5 / Pre-Video Validation
* **MVP Core Modules (Auth, Ride Feed, Booking) Complete:** Week 8
* **Maps, Cost-Split, Pickup Check-In, AI Assistant & Carbon Tracker Complete:** Week 10–11
* **Testing, NFR Benchmarking & UM User Testing:** Week 11–12
* **Video Presentation Submission (10–15 mins):** Sunday, 3 January 2027 (12:00 PM)
* **Final Report & AI Usage Log Submission:** Sunday, 10 January 2027 (12:00 PM)
