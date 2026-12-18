# Implementation Plan — LaundryGo Orders

Work is split into small, independently verifiable milestones. Each milestone updates Backend, MySQL schema (via JPA), and React UI, followed by real execution checks and a dedicated Git commit.

---

## Step 0 — Baseline & Preparation Docs
- **Scope:**
  - Commit 1: untouched `starter-kit` baseline (excluding `.env`).
  - Configure local `.env` (`DB_PASSWORD`), load `database/init.sql`, verify `.\gradlew.bat compileJava` and `npm.cmd install`.
  - Write `AGENTS.md`, `docs/spec.md`, `docs/plan.md`.
- **Verification:**
  - `git ls-files` confirms `.env` is NOT tracked.
  - MySQL `laundrygo_db` contains 3 service types, 6 customers, 22 orders.
  - Commit 2: `docs: add project conventions, spec, and implementation plan`.

---

## Step 1 — Feature 4.1: Filter Validation, Service Type Filter & Mark Ready
- **Backend changes:**
  - Update `OrderController.java` to accept optional `serviceType` on `GET /api/orders` and add `POST /api/orders/{id}/ready`.
  - Update `OrderService.java`:
    - Validate `status`, `serviceType`, and `washDate` in `listOrders` (throw `400` instead of `500`).
    - Implement `markReady(Long orderId)`: `404` if missing, `409` if `status != RECEIVED` or `washDate > TODAY`; otherwise set `READY` and `pickupDeadline = TODAY + 2`.
  - Update `GlobalExceptionHandler.java` to map `MethodArgumentTypeMismatchException` to `400`.
- **Frontend changes:**
  - Update `ordersApi.js` (`fetchOrders` with `serviceType`, add `markOrderReady`).
  - Update `App.jsx`: add service type filter dropdown and `Giặt xong` button on `RECEIVED` orders.
- **Verification:**
  - Automated JUnit tests for `listOrders` and `markReady` (valid + `400`/`404`/`409` edge cases).
  - Live `curl.exe` calls against running backend: `?status=DONE` (`400`), `?washDate=2026-13-01` (`400`), `?serviceType=BAD` (`400`), `?status=RECEIVED&serviceType=WASH_FOLD` (`200`), `POST /api/orders/3/ready` (`200`, deadline `2026-12-24`), `POST /api/orders/2/ready` (`409`), `POST /api/orders/999/ready` (`404`).
  - Commit 3: `feat(4.1): fix order filters, add serviceType filter and mark-ready`.

---

## Step 2 — Feature 4.2: Paid Rescheduling & History Persistence
- **Backend & MySQL changes:**
  - Add `RescheduleLog` entity (`@Table(name = "reschedule_logs")`), `RescheduleLogRepository`, and `RescheduleOrderRequest` DTO.
  - Add `calculateHoldingFee(int days)` helper in `OrderService.java`.
  - Implement `getOrderDetail(Long id)` (`GET /api/orders/{id}`) and `@Transactional rescheduleOrder(Long id, String newWashDate)` (`POST /api/orders/{id}/reschedule`).
- **Frontend changes:**
  - Update `ordersApi.js` (`fetchOrderDetail`, `rescheduleOrder`).
  - Update `App.jsx` & `styles.css`: add `Dời lịch` button/form and `Lịch sử` button/history panel on each order.
- **Verification:**
  - Automated JUnit tests for 1-day fee (`6,000`), 2–5 day fees (`15,000`..`42,000`), exact capacity & ignoring `CANCELLED` (`200`), over-capacity rollback (`409`), 3rd reschedule (`409`), `washDate <= TODAY` (`409`), non-`RECEIVED` (`409`), invalid date / `<= oldWashDate` / `> 5 days` (`400`), missing order (`404`).
  - Live `curl.exe` + MySQL `SELECT * FROM reschedule_logs` check to confirm persistence.
  - Commit 4: `feat(4.2): add order rescheduling with fee calculation and MySQL history`.

---

## Step 3 — Feature 4.3: Order Pickup, Loyalty Points, Partial Loss & Customer Report
- **Backend & MySQL changes:**
  - Add `PaymentMethod` enum (`CASH`, `CARD`).
  - Add `payment_method`, `lost_weight_kg`, `compensation_amount` columns to `LaundryOrder`.
  - Add `PickupOrderRequest` and `CustomerReportRow` DTOs; add `ReportController` (`GET /api/reports/customers`).
  - Implement `@Transactional pickupOrder(Long id, PickupOrderRequest req)` (including standard late fee cap, points, and self-decided partial-loss rule) and `getCustomerReport(String from, String to)` in `OrderService.java`.
- **Frontend changes:**
  - Update `ordersApi.js` (`pickupOrder`, `fetchCustomerReport`).
  - Update `App.jsx` & `styles.css`: add `Lấy đồ` button/panel (payment method + optional `lostWeightKg`), display customer points & order fees/payment/points columns, add `Báo cáo theo khách` card with `from`/`to` inputs and summary table.
- **Verification:**
  - Automated JUnit tests covering on-time pickup, 1-day late, capped late fee (`#15`), zero points when late, missing/invalid payment method (`400`), wrong status (`409`), missing order (`404`), post-`PICKED_UP` blocks on `/ready` and `/reschedule` (`409`), partial-loss calculation & invalid `lostWeightKg` (`400`), customer report accuracy & invalid date params (`400`).
  - Live `curl.exe` checks against freshly reloaded `init.sql` verifying exact report output for `2026-12-10`..`2026-12-21` (4 customer rows).
  - Commit 5: `feat(4.3): add order pickup, partial-loss rule, loyalty points and customer report`.

---

## Step 4 — End-to-End Integration, UI Verification, Diff Review & Submission
- **Verification:**
  - Reload original untouched `database/init.sql`, restart backend via `.\gradlew.bat bootRun`, verify `GET /api/health` and all starter + new features work seamlessly.
  - Run `npm.cmd run build` in `laundrygo-orders/frontend/` -> 0 errors.
  - Verify live React UI on `http://localhost:5173` (4.1 filters & ready, 4.2 reschedule & reload-persistent history, 4.3 pickup, partial loss & customer report, zero browser console errors).
  - Re-run all real `curl.exe` evidence commands on a clean `init.sql` dataset so every line recorded in `submission.md` is 100% reproducible.
  - Complete `submission.md` (header info, doc paths, real command outputs for 4.1–4.3, 3 bugs in `sample-agent.diff`, `git log`, `git diff --stat`, `git status`, `npm run build`).
  - Commit 6: `docs: complete submission evidence and sample-agent diff review`.
