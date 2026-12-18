# Project Conventions — LaundryGo Orders (`laundrygo-orders`)

These conventions govern all agent and developer work on this repository. Every rule below is concrete and verifiable via automated build, test, or inspection commands.

## 1. Technology Stack & Runtime
- **Backend:** Java 17 (Gradle toolchain in `laundrygo-orders/backend/build.gradle`), Spring Boot 3.3.5, Spring Data JPA, MySQL 8 (`laundrygo_db`), port `8080`. Always run via `.\gradlew.bat` (Windows) or `./gradlew` (macOS/Linux) from `laundrygo-orders/backend/`.
- **Frontend:** React 18 + Vite 5, port `5173` with `/api` proxy to `http://localhost:8080`. Always run from `laundrygo-orders/frontend/`.
- **Database:** MySQL 8 with `spring.jpa.hibernate.ddl-auto=update`.

## 2. Naming & Code Structure
- All file names, Java classes, methods, fields, enums, JSON keys, SQL tables, and SQL columns MUST use meaningful English names in standard conventions (`PascalCase` for classes/enums, `camelCase` for fields/methods/JSON, `snake_case` for MySQL tables/columns).
- User-facing UI labels in React stay in Vietnamese consistent with the starter UI.
- Keep controller classes thin (HTTP mapping and delegation only). Put all business validation, fee/point calculation, capacity checks, and transactional updates inside `com.laundrygo.service.OrderService`.
- Keep existing starter endpoints (`GET /api/health`, `GET /api/service-types`, `GET /api/customers`, `GET /api/orders`, `POST /api/orders`) backwards-compatible.

## 3. Core Domain & Calculation Invariants
- **System Date (`TODAY`):** Never call `LocalDate.now()`. Always read `orderService.getToday()` backed by `LAUNDRYGO_TODAY` (`2026-12-22`). Do NOT modify `LAUNDRYGO_TODAY` in `.env`.
- **Integer Arithmetic:** All monetary values (VND) and loyalty points are integers (`int`). Never use floating-point types (`float`/`double`) for money or points.
- **No Hardcoded Sample Data:** Never hardcode order IDs, customer IDs, service prices, daily capacities, or fixed calendar dates in business logic. Always load prices, capacities, and points from MySQL so the application passes on any alternative `init.sql` dataset.
- **Strict Dates:** Validate every date parameter (`washDate`, `newWashDate`, `from`, `to`) with `parseStrictDate` (`^\d{4}-\d{2}-\d{2}$` plus strict `LocalDate.parse` calendar check). Reject missing, malformed, or non-existent dates with HTTP `400`.
- **Uniform Error Format:** Throw `ApiException(HttpStatus, message)` so `GlobalExceptionHandler` always returns JSON `{ "error": "..." }` with status `400` (invalid input), `404` (resource not found), or `409` (invalid state or business rule violation). Never leak `500` for bad query parameters or malformed input.
- **Transactional Integrity:** Multi-write operations (rescheduling an order + saving a `reschedule_logs` row; picking up an order + updating `customers.points`) MUST be annotated with `@Transactional`.

## 4. Database Schema Compatibility with Fresh `init.sql`
- **Do NOT modify `laundrygo-orders/database/init.sql`.** Grading resets the database using an external `init.sql` with the original 3 tables (`service_types`, `customers`, `laundry_orders`).
- Any new columns added to `LaundryOrder` MUST be either nullable (`payment_method`) or have an explicit non-null SQL default (`columnDefinition = "INT NOT NULL DEFAULT 0"` for `lost_weight_kg` and `compensation_amount`) so Hibernate `ddl-auto=update` migrates existing `init.sql` rows cleanly on startup.
- New history table `reschedule_logs` is created automatically via JPA entity `RescheduleLog` (`@Table(name = "reschedule_logs")`).

## 5. Protected Files & Git Hygiene
- **Never edit:** `sample-agent.diff`, `laundrygo-orders/database/init.sql`, `laundrygo-orders/.env.example`, `laundrygo-orders/.gitignore`.
- **Never commit:** `laundrygo-orders/.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`, or `*.log`.
- Commit incrementally by milestone (baseline starter-kit -> docs -> feature 4.1 -> feature 4.2 -> feature 4.3 -> submission).

## 6. Verification Checklist (Must Pass After Each Step)
1. Backend tests & build: `.\gradlew.bat test` in `laundrygo-orders/backend/` exits with code `0`.
2. Fresh DB startup test: reload original `database/init.sql`, start backend via `.\gradlew.bat bootRun`, verify `GET http://localhost:8080/api/health` returns `{"ok":true,"today":"2026-12-22"}`.
3. Live API verification: run `curl.exe` test cases for both success (`200`/`201`) and error (`400`/`404`/`409`) scenarios and verify persistence in MySQL.
4. Frontend production build: `npm run build` (or `npm.cmd run build`) in `laundrygo-orders/frontend/` exits with code `0`.
5. Browser verification: test end-to-end UI flows on `http://localhost:5173`, reload page to confirm MySQL persistence, and verify zero red errors in browser Console.
6. Git verification: `git status` is clean, `git ls-files` contains no `.env` or build/dependency artifacts.
