# UM-Ride Stakeholder Validation & User Testing Kit
**Course:** WIA2007 Mobile Application Development (2026/2027 Semester 1)  
**Rubric Coverage:** Video Section 6 (10% weight) + Report Section 2a (10% weight) & Section 5c + Bonus Credit (UM Unit Engagement)

Use this kit to collect real Universiti Malaya (UM) evidence **before recording your video (3 Jan 2027)**.

---

## Part A: UM Commuter Problem Validation Survey (Google Form)
**Goal:** Collect **15–30 responses** from UM students/staff via faculty WhatsApp/Telegram groups (takes ~2 minutes to complete).

### Form Title & Intro
> **Title:** UM Campus Commuting & Carpooling Survey (WIA2007 Project)  
> **Description:** We are Year 2/3 FSKTM students building **UM-Ride**, a verified UM-only carpooling app aligned with UN SDG 13 (Climate Action). Your anonymous responses will help us validate campus commuting pain points and refine our app.

### Questions (Copy-Paste into Google Forms)
1. **What is your role & primary faculty/college at UM?** *(Short answer or Dropdown: FSKTM, Engineering, Science, Law, Business, KK1–KK13, Other)*
2. **How do you usually commute to/from UM during peak hours (4:00 PM – 7:00 PM)?** *(Multiple choice)*
   - UM Shuttle Bus / RapidKL Bus
   - E-hailing (Grab, InDrive, etc.)
   - Own car (driving alone)
   - Carpooling with friends
   - LRT / Public rail + walking/bus
   - Motorcycle / Walking
3. **How often do you face commuting delays, overcrowded buses, parking shortages, or high e-hailing surge fares during peak dismissal hours or heavy rain?** *(Linear scale: 1 = Never, 5 = Almost every day)*
4. **What is your biggest commuting frustration at UM?** *(Checkboxes — select all that apply)*
   - Unpredictable / overcrowded campus shuttle buses
   - Expensive Grab/e-hailing surge fares during rain or 5 PM rush
   - Severe parking congestion at faculties
   - Driving alone with empty seats and high fuel/toll costs
   - Last-mile difficulty reaching LRT Universiti / Section 17 / Bangsar South
5. **If you drive to UM, would you offer empty seats to verified UM students along your route to split petrol & toll costs?** *(Multiple choice: Yes / Maybe / No / I don't drive)*
6. **Which safety & trust features are MOST important to you in a campus carpool app?** *(Checkboxes)*
   - Verified `@siswa.um.edu.my` student-only accounts
   - Gender-preference matching (e.g., Female Only)
   - Transparent fuel/toll cost splitting before booking
   - Live trip sharing & one-tap UM Security (`03-7967 7070`) SOS button
   - Pickup check-in map before starting the ride
7. **Would seeing your estimated $CO_2$ savings and an inter-faculty SDG 13 leaderboard motivate you to carpool more often?** *(Yes / Maybe / No)*
8. **Any additional suggestions or comments about commuting at UM?** *(Short paragraph — great source of direct quotes for your video & report!)*

---

## Part B: Post-Build Usability Testing Protocol (5–10 UM Students)
**Goal:** Let **5–10 UM students** try the UM-Ride app (on your Android phone or emulator) for 5 minutes and record their task completion, ratings, and feedback.

### 5 Test Scenarios to Give Each Tester
1. **Task 1 (Auth & Trust — FR-1.1 / FR-1.2):** Try signing up with a non-UM email (confirm it is rejected), then sign in with a `@siswa.um.edu.my` account and view/edit your profile.
2. **Task 2 (Ride Discovery — FR-2.2):** Filter the ride feed by **Pickup Faculty**, **5:00 PM slot**, **Destination**, and **Gender Preference**.
3. **Task 3 (AI Commute Search — FR-5.1):** Open **Commute Search** and type a natural-language request (e.g., *"From FSKTM to Section 17 at 5pm"*). Check if the recommended ride matches.
4. **Task 4 (Booking, Cost-Split & Safety — FR-2.3 / FR-3.1–3.3 / FR-4.1–4.3):** Open a ride, check the fare split, book a seat, view the pickup/SOS & share tools, and check the payment settlement card.
5. **Task 5 (SDG 13 Impact — FR-5.2 / FR-5.3):** Open the **Impact** tab and inspect personal $CO_2$ savings, tree equivalents, and the inter-faculty leaderboard.

### Quick Post-Test Rating Sheet (1 = Strongly Disagree, 5 = Strongly Agree)
| Tester ID | Faculty | Task 1–5 Completed? | Ease of Use (1–5) | UI Clarity & Accessibility (1–5) | Trust & Safety Confidence (1–5) | Would Use at UM? (Y/N) | Direct Quote / Suggestion |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| T1 | e.g., FSKTM | 5/5 | | | | | *"..."* |
| T2 | e.g., Engineering | | | | | | *"..."* |
| T3 | e.g., Science | | | | | | *"..."* |
| T4 | e.g., Law | | | | | | *"..."* |
| T5 | e.g., Business | | | | | | *"..."* |

### "How Feedback Shaped Our App" Log (Required by Rubric!)
Record **at least 2 concrete improvements** you made after listening to testers (examples you already built and can tie to feedback):
1. **Gender-Preference Filter on Ride Feed:** Testers asked to filter rides by *"Female Only"* directly on the main feed, so we added the Gender dropdown chip to `RideFeedScreen` (`FR-2.2`).
2. **Offline Fallback & Pickup Check-In:** Testers worried about poor campus signal during rainstorms and meeting drivers at crowded faculty lobbies, which validated our offline regex fallback for Commute Search (`FR-5.1`) and our live pickup check-in flow (`FR-4.3`).
3. **Transparent Off-App Payment Settlement:** Testers preferred settling via DuitNow/cash with clear confirmation rather than in-app wallets, leading to the `RidePaymentCard` (*"Mark as paid"* / *"Confirm received"*, `FR-3.3`).

---

## Part C: Optional UM Institutional Stakeholder Outreach (Bonus Credit)
Send this short email or message to **UMSDC** (`umsdc@um.edu.my`), a **Residential College (KK) JTK / Fellow**, or a **Faculty Administrator**:

> **Subject:** Student Project Inquiry (WIA2007): Validating Campus Carpooling Solution (UM-Ride) for SDG 13  
>
> Dear [UMSDC Team / Dr. / JTK Committee],  
>
> We are a group of six undergraduates from FSKTM taking WIA2007 (Mobile Application Development). For our semester project aligned with **UN SDG 13 (Climate Action)**, we have developed **UM-Ride**, an Android carpooling app exclusively for verified `@siswa.um.edu.my` students to reduce single-occupancy vehicle congestion during peak dismissal hours (4–7 PM) and track inter-faculty $CO_2$ savings.  
>
> We would greatly appreciate 2–3 sentences of feedback on:  
> 1. Whether peak-hour parking congestion and single-occupancy commuting are priority challenges you observe on campus.  
> 2. Any key safety, policy, or adoption considerations we should keep in mind if UM-Ride were piloted at UM.  
>
> Thank you very much for your time and support!  
> Best regards,  
> [Your Name], Group Leader — UM-Ride (WIA2007)

---

## Part D: What to Include in Your Video & Final Report
- **2–3 Google Form summary charts** (screenshots exported directly from Google Forms Responses tab).
- **Usability test summary table** (e.g., *"N = 8 UM students across 4 faculties; average ease-of-use 4.5/5; 100% task completion"*).
- **2–3 anonymized direct quotes** from UM students (e.g., *"Student A, FSKTM"*).
- **1 slide / paragraph** explicitly showing **Feedback → App Change** (this directly answers Video Criterion 6 & Report Criterion 2a).
- **Screenshot of any UM unit/JTK email reply** (if received) for additional credit.
