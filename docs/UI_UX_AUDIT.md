# UI/UX Audit — DairyFarm V2 (pre-overhaul)

**Date:** 2026-10-25  
**Method:** Full Compose screen / navigation code review + real-device feedback framing  
**Assumption:** Phase 11 polish is **not** sufficient for commercial quality

Severity: **Critical** | **High** | **Medium** | **Low**

---

## Cross-cutting

| ID | Severity | Issue |
|----|----------|-------|
| X-01 | Critical | Design system barely adopted outside Home — inconsistent cards, type, spacing |
| X-02 | Critical | Double TopAppBar on Milk/Expenses/Cattle (shell + nested) — cramped, confusing back vs logout |
| X-03 | Critical | Nested nav exit inconsistent — Expenses/Milk/Cattle lack `popBackStack() ?: onExit()` used by Reports/Care |
| X-04 | High | Quick actions (`exp_form`, sale, production) can trap toolbar Back when stack has one entry |
| X-05 | High | Excel export buried (More → Reports → Excel); developer snake_case labels; weak Share CTA |
| X-06 | High | Three empty-state styles; no shared Loading/Error/Empty components |
| X-07 | High | Hub rows duplicated in 6+ files — visual drift |
| X-08 | Medium | Typography uses generic Serif/Sans — weak brand hierarchy |
| X-09 | Medium | Free-text dates (no picker) — friction and errors |
| X-10 | Medium | Hardcoded “PKR” on many screens despite farm currency settings |
| X-11 | Medium | Logout always in shell TopAppBar — mis-tap risk |
| X-12 | Low | Theme default System — brief asked light-first for new installs |
| X-13 | Medium | No shared Primary/Secondary button motion / pressed states beyond default M3 |

---

## By screen / area

### Welcome & authentication
| ID | Sev | Issue |
|----|-----|-------|
| A-01 | Medium | Welcome not using shared AuthScaffold; uneven hierarchy |
| A-02 | Low | Minimal brand presence vs commercial dairy product expectation |

### Home dashboard
| ID | Sev | Issue |
|----|-----|-------|
| H-01 | Low | Most polished module — still needs alignment with new tokens |
| H-02 | Medium | No direct “Export to Excel” for permitted roles |

### Milk / customers / payments
| ID | Sev | Issue |
|----|-----|-------|
| M-01 | High | HubTile pattern vs Home cards inconsistent |
| M-02 | Medium | Date fields plain text |
| M-03 | Medium | Nested back without onExit on quick sale route |

### Expenses & categories
| ID | Sev | Issue |
|----|-----|-------|
| E-01 | **Critical** | Categories Back must reliably return to Expenses hub; system Back aligned |
| E-02 | High | Double app bar on Categories |
| E-03 | High | Monthly expenses shows raw category IDs |
| E-04 | Medium | Category filter chips capped at 4 |

### Cattle & production
| ID | Sev | Issue |
|----|-----|-------|
| C-01 | High | Utilitarian lists; plain empty Text |
| C-02 | Medium | Dense forms; weak sectioning |

### Feed / health / breeding / alerts
| ID | Sev | Issue |
|----|-----|-------|
| K-01 | High | Most outdated visuals vs Home |
| K-02 | Medium | Duplicate entry points (Care hub vs Cattle profile) without unified chrome |

### Finance
| ID | Sev | Issue |
|----|-----|-------|
| F-01 | Medium | Duplicate “Finance” title (bar + body) |
| F-02 | Medium | No export affordance near P&L |

### Reports & exports
| ID | Sev | Issue |
|----|-----|-------|
| R-01 | **Critical** | Excel not discoverable as “Export to Excel” |
| R-02 | High | Report type chips use API keys (`milk_sales`) |
| R-03 | High | Share is TextButton after generate — easy to miss |
| R-04 | Medium | Online requirement not stated clearly |

### Team / month closing / settings / sync
| ID | Sev | Issue |
|----|-----|-------|
| T-01 | Medium | Functional but visually uneven vs Home |
| S-01 | Medium | Sync copy feels diagnostic, not farm-operator friendly |
| MC-01 | Low | Closest to product-ready besides Home |

---

## Navigation map (Expenses → Categories)

```
Shell tab "expenses" → ExpenseNavHost(start=exp_hub)
  exp_hub → navigate("exp_categories")
  CategoriesScreen(onBack = popBackStack)  // should return to exp_hub
```

**Risks:** Shell TopAppBar still showing logout; no `onExit` if stack empty; system Back at hub may leave app unexpectedly.

---

## Overhaul targets (this cycle)

1. Unified design system + light-first default  
2. Fix nested back / shell chrome  
3. Surface Excel/PDF export with clear labels  
4. Apply components across hubs and primary workflows  
5. Subtle motion; preserve business logic  

Full outcomes: `docs/UI_UX_OVERHAUL_REPORT.md`
