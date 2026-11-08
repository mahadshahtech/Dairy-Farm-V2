# Client Feature Acceptance — DairyFarm V2

**Purpose:** Agree what is **included** in the product under review versus what would be **additional paid/scheduled work**.  
**Rule:** Do not implement speculative features before the client finishes review.

**Product under review:** Android app + sync API as demonstrated (v0.13.0).  
**Not included yet:** Public hosting, custom domain, Play Store listing.

---

## 1. Included features (acceptance scope)

Check **Accept** when the client agrees the area is complete enough for first go-live (after any listed must-fix bugs).

| # | Feature | Accept | Reject / change | Client notes |
|---|---------|--------|-----------------|--------------|
| 1 | Owner registration / login / logout | | | |
| 2 | Home dashboard KPIs & outstanding summary | | | |
| 3 | Cattle directory (create/edit/status) | | | |
| 4 | Milk production sessions | | | |
| 5 | Customers (rates, status) | | | |
| 6 | Milk sales (cash / credit) | | | |
| 7 | Customer payments & balances | | | |
| 8 | Expenses & categories | | | |
| 9 | Finance views (revenue / P&L style) | | | |
| 10 | Care: health / veterinary events | | | |
| 11 | Care: breeding events | | | |
| 12 | Care: feed types / consumption | | | |
| 13 | Smart alerts | | | |
| 14 | Reports / statements / invoice & export types | | | |
| 15 | Team invite, roles, permissions | | | |
| 16 | Month closing | | | |
| 17 | Offline local storage + sync | | | |
| 18 | Multi-farm capable backend (one farm used for this client) | | | |
| 19 | Private Android install (no Play Store required) | | | |

**Acceptance of scope:** Client agrees the rows marked Accept define the first live product (plus must-fix defects only).

**Client name:** _______________________ **Date:** _______________

---

## 2. Explicitly out of scope for first go-live (unless ordered)

These are **not** promised by the demo unless separately agreed:

| Item | Why separate |
|------|----------------|
| Google Play Store publication | Not planned; sideload / private APK |
| Public website / marketing site | Not part of farm operations app |
| Custom domain + TLS hosting setup | Purchased only **after** approval |
| iPhone / iOS app | Android-first |
| SMS / WhatsApp automatic reminders | Not in current build |
| Hardware scale / Bluetooth milk meter integration | Not in current build |
| Accounting software sync (QuickBooks, etc.) | Not in current build |
| Multi-language full Urdu UI pack | Confirm need; may be extra if beyond current strings |
| Advanced payroll / HR | Beyond team roles |
| AI predictions / forecasting | Not in current build |
| Second independent farm tenant setup for this client | Possible later; first client = one farm |

---

## 3. Optional improvements the client may request

Classify each request during feedback:

| Request example | Likely class | Notes |
|-----------------|--------------|-------|
| Rename labels / simpler wording | Often **included** polish | Small copy/UI tweaks |
| Change default milk rate / currency display | **Included** config | Farm settings |
| Extra expense categories | Usually **included** | If using existing category system |
| Must-fix bug (crash, wrong balance) | **Included** defect fix | Before go-live |
| New report layout the client invents | Often **additional** | Scope estimate |
| Urdu-only screens / full localization | Likely **additional** | If not already covered |
| WhatsApp payment reminders | **Additional** | New integration |
| Web browser version for office PC | **Additional** | New client |
| Extra staff devices beyond agreed count | Commercial / support | Confirm hosting capacity |
| Second farm / second business | **Additional** tenant | Architecture already multi-farm |

---

## 4. Included vs additional work (how to decide)

| Class | Meaning |
|-------|---------|
| **Included** | Already built; or small bugfix / wording / settings tweak needed for acceptance of Section 1 |
| **Additional work** | New feature, new platform, new integration, or large redesign not in Section 1 |
| **Post-approval ops** | Buy hosting (~$5–7/month target), domain, HTTPS API, release-signed APK — **after** written approval |

**Holding rule:** No hosting purchase, no production deploy, no production keystore use for “live” until Section 1 acceptance (or Accept-with-must-fix) is signed.

---

## 5. Go-live readiness gate

All must be true before production cutover:

- [ ] Section 1 accepted (or accepted with written must-fix list completed)
- [ ] Feedback checklist decision = Approve / Approve with must-fix
- [ ] Hosting budget confirmed ($5–7/month target)
- [ ] Release APK signed with **existing** permanent keystore (not debug)
- [ ] HTTPS API URL configured for release (no LAN HTTP in release)
- [ ] Client trained on backup / who owns the owner password

---

## 6. Sign-off

| Role | Name | Signature | Date |
|------|------|-----------|------|
| Client | | | |
| Builder / vendor | | | |

**Statement:** I understand the demo used sample DEMO data on a development network. Final live service starts only after hosting is set up following this acceptance.
