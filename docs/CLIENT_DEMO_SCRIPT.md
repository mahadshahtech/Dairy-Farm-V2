# Client Demo Script — DairyFarm V2

**Audience:** Dairy farm owner (non-technical).  
**Length:** ~25–35 minutes + questions.  
**Build:** Debug APK `com.dairyfarm.app.debug` against LAN development API.  
**Login:** See `docs/demo/DEMO_LOGIN.md` (DEMO farm — sample data only).

Before the meeting: PC API running on port 3010, phone on same Wi‑Fi, APK installed, logged into **DEMO — Akora Sample Dairy**, **Sync now** completed once.

---

## Opening (2 minutes)

1. Say clearly: *“This is a working demo of the full app. Numbers and animals are sample DEMO data so we can press every button safely.”*
2. Show the farm name on Home: **DEMO — Akora Sample Dairy**.
3. Set expectation: *“After you try it, we collect your feedback. We only buy hosting and go live after you approve.”*

---

## Suggested sequence

### 1. Dashboard — “Today at a glance” (3 min)

**Show:** Home KPIs — milk/sales/revenue/expenses, profit, outstanding balances, cattle count, open alerts.

**Say:** *“This is the morning screen. You see money owed, herd size, and anything that needs attention.”*

**Ask:** *“Is anything missing that you check every morning on paper?”*

---

### 2. Cattle — “Know every animal” (4 min)

**Path:** Bottom **Cattle** → **Directory**.

**Show:** DEMO tags (`DEMO-C01`, `DEMO-C02`, `DEMO-B01`), status, open one animal, mention production / care links.

**Optional:** **Daily** production or **Analytics** briefly.

**Say:** *“Each animal has a tag. Staff can record milk against the cow, not only farm totals.”*

**Ask:** *“Do you use ear tags or names more? Any fields you always write that you don’t see here?”*

---

### 3. Milk sales & customer payments (6 min)

**Path:** Bottom **Milk** → **Customers**.

**Show:** Two DEMO buyers, rates, outstanding (**~PKR 3050** on seeded demo).

**Then:** **Record milk sale** (or open an existing sale) — credit vs cash in one sentence.

**Say:** *“Sale on credit adds to the customer balance. Payments reduce what they owe. You always know who still has to pay.”*

**Ask:** *“Do customers pay daily, weekly, or monthly? Do you need printed invoices every time?”*

---

### 4. Expenses & financial picture (5 min)

**Path:** Bottom **Expenses** (list / add). Then **More → Finance**.

**Show:** DEMO feed and vet expenses; Finance P&L / revenue / cost ideas at a high level.

**Say:** *“Milk money in, farm costs out — so you can see if the month is actually profitable.”*

**Ask:** *“Which expense types matter most to you (feed, labour, medicine, electricity)?”*

---

### 5. Veterinary care, feed, breeding (4 min)

**Path:** **More → Cattle care**.

**Show:** Health / vaccination style records; breeding; mention feed logging.

**Say:** *“Vet visits and breeding stay on the animal’s history — not only in a notebook that gets lost.”*

**Ask:** *“Who enters vet records today — you or a helper?”*

---

### 6. Smart alerts (2 min)

**Path:** **More → Smart alerts** (or Home alerts).

**Show:** Any overdue / upcoming care reminders from DEMO vaccination next-due.

**Say:** *“The app nudges you before a shot or calving date is forgotten.”*

---

### 7. Staff roles & permissions (3 min)

**Path:** **More → Team & permissions**.

**Show:** Owner account; explain Manager vs Employee (what staff can / cannot change).

**Say:** *“You keep full control. Helpers can enter milk and expenses without seeing or changing everything, if you prefer.”*

**Ask:** *“How many people will use the phone/app on your farm?”*

---

### 8. Offline & sync (3 min)

**Path:** **More → Data & Sync**.

**Show:** Online status, **Sync now**, pending queue concept.

**Demo (optional, powerful):** Turn on Airplane mode → record a small DEMO note or sale → turn network back → Sync now → explain it catches up.

**Say:** *“Barn Wi‑Fi fails sometimes. Work continues on the phone; it uploads when the signal returns.”*

---

### 9. Reports (2 min, optional if time)

**Path:** **More → Reports**.

**Show:** Statement / export options (Excel & PDF types).

**Say:** *“For the accountant or for yourself at month end — download what you need.”*

---

## Closing (3 minutes)

1. Recap in plain words: cattle → milk money → expenses → care → alerts → team → works offline.
2. Hand them `CLIENT_FEEDBACK_CHECKLIST.md` / walk through it verbally.
3. Clarify **included vs extra work** using `CLIENT_FEATURE_ACCEPTANCE.md`.
4. Next step: *“You try it / tell us changes. After written approval, we arrange cheap hosting (~$5–7/month target) and a secure live version. No Play Store required.”*

---

## Facilitator tips

- Keep DEMO labels visible so nothing looks like “already live production.”
- If cattle/customers look empty: **More → Data & Sync → Sync now**.
- If login fails: confirm phone Wi‑Fi + PC API + same LAN IP as in the APK.
- Do **not** promise cloud access until hosting is purchased after approval.
- Do **not** install a release/production-signed APK for this review unless you intentionally switch later.
