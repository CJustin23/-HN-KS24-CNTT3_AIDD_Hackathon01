# Technical Specification — LaundryGo Orders

## 1. Domain Baseline
- **System Date (`TODAY`):** `2026-12-22` (loaded from `LAUNDRYGO_TODAY` in `.env`).
- **Order Statuses:** `RECEIVED`, `READY`, `PICKED_UP`, `CANCELLED`.
- **Service Codes:** `WASH_FOLD`, `DRY_CLEAN`, `BEDDING`.
- **Wash Fee:** `washFee = weightKg * serviceType.pricePerKg` (integer VND).
- **Daily Machine Capacity:** Sum of `weightKg` of all non-`CANCELLED` orders sharing `(serviceType, washDate)`. A new total `<= serviceType.dailyCapacityKg` is allowed; `> dailyCapacityKg` returns `409`.
- **Holding Fee Formula (`calculateHoldingFee(days)`):**
  - `days <= 0` -> `0` VND
  - `days >= 1` -> `6,000 + (days - 1) * 9,000` VND (Day 1 = `6,000`; each subsequent day from Day 2 = `9,000`; e.g., 4 days = `33,000`).
- **Error Payload:** `{ "error": "<message>" }` with HTTP `400`, `404`, or `409`.

---

## 2. Database Extensions (Auto-Migrated via JPA `ddl-auto=update`)

### 2.1. New Columns on `laundry_orders`
| Column | SQL Type | Purpose |
|---|---|---|
| `payment_method` | `VARCHAR(20) NULL` | Payment method on pickup (`CASH` or `CARD`). `NULL` before pickup. |
| `lost_weight_kg` | `INT NOT NULL DEFAULT 0` | Optional kilograms reported lost on partial-loss pickup (`0` for normal pickup). |
| `compensation_amount` | `INT NOT NULL DEFAULT 0` | Discount + compensation (VND) applied for partial-loss pickup (`0` for normal pickup). |

### 2.2. New Table `reschedule_logs`
| Column | SQL Type | Purpose |
|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT PK` | Log record ID |
| `order_id` | `BIGINT NOT NULL` | ID of the rescheduled order |
| `old_wash_date` | `DATE NOT NULL` | Wash date before rescheduling |
| `new_wash_date` | `DATE NOT NULL` | Wash date after rescheduling |
| `moved_days` | `INT NOT NULL` | Number of days moved (`new_wash_date - old_wash_date`) |
| `fee` | `INT NOT NULL` | Reschedule fee charged for this move (VND) |
| `rescheduled_date` | `DATE NOT NULL` | System date (`TODAY`) when the reschedule occurred |

---

## 3. Feature Specifications & Edge Cases

### 3.1. Feature 4.1 — Order Filtering Fix, Service Filter & Mark Ready

#### A. `GET /api/orders`
- **Query parameters (all optional):** `status`, `serviceType`, `washDate`.
- **Behavior:**
  - Empty string or omitted parameter is ignored.
  - Non-empty `status` must match `OrderStatus` (`RECEIVED`, `READY`, `PICKED_UP`, `CANCELLED`); otherwise `400`.
  - Non-empty `serviceType` must match `ServiceCode` (`WASH_FOLD`, `DRY_CLEAN`, `BEDDING`); otherwise `400`.
  - Non-empty `washDate` must pass `parseStrictDate` (`YYYY-MM-DD`, valid calendar date); otherwise `400`.
  - All active filters combine with logical `AND`.
  - Results sorted ascending by `id`.
- **Response (`200 OK`):** `{ "orders": [ ... ] }`.
- **Edge Cases:**
  - `?status=DONE` -> `400` (previously `500`).
  - `?washDate=2026-13-01` or `?washDate=2026-02-30` -> `400` (previously `500`).
  - `?serviceType=EXPRESS` -> `400`.
  - `?status=RECEIVED&serviceType=WASH_FOLD&washDate=2026-12-27` -> `200` with matching orders sorted by `id`.
  - No matching orders -> `200` with `{ "orders": [] }`.

#### B. `POST /api/orders/{id}/ready`
- **Behavior:** Marks a `RECEIVED` order as `READY` once its wash date has arrived (`washDate <= TODAY`), setting `pickupDeadline = TODAY + 2`.
- **Validation & Edge Cases:**
  - Order not found -> `404`.
  - `status != RECEIVED` (`READY`, `PICKED_UP`, `CANCELLED`) -> `409`.
  - `washDate > TODAY` (not yet due for washing, e.g., `#2` on `2026-12-24`) -> `409`.
  - `washDate == TODAY` (e.g., `#1` on `2026-12-22`) -> `200`, `status = READY`, `pickupDeadline = 2026-12-24`.
  - `washDate < TODAY` (e.g., `#3` on `2026-12-21`) -> `200`, `status = READY`, `pickupDeadline = 2026-12-24`.
- **Response (`200 OK`):** `{ "order": { ... } }`.

#### C. Frontend (4.1)
- Add `serviceType` dropdown (`Tất cả dịch vụ`, `WASH_FOLD`, `DRY_CLEAN`, `BEDDING`) next to status and washDate filters.
- Add `Giặt xong` button on each `RECEIVED` order row; display feedback banner and refresh table.

---

### 3.2. Feature 4.2 — Paid Rescheduling & History

#### A. `GET /api/orders/{id}`
- **Behavior:** Returns order details and all persisted reschedule log entries ordered ascending by `id`.
- **Validation:** Order not found -> `404`.
- **Response (`200 OK`):** `{ "order": { ... }, "history": [ ... ] }`.

#### B. `POST /api/orders/{id}/reschedule`
- **Request Body:** `{ "newWashDate": "YYYY-MM-DD" }`.
- **Validation Order & Edge Cases:**
  1. Order not found -> `404`.
  2. Missing body, missing `newWashDate`, bad format, or non-existent calendar date (e.g., `2026-02-30`) -> `400`.
  3. `status != RECEIVED` (`READY`, `PICKED_UP`, `CANCELLED`, e.g., `#10`) -> `409`.
  4. `washDate <= TODAY` (e.g., `#1` on `2026-12-22` or `#3` on `2026-12-21`) -> `409`.
  5. `rescheduleCount >= 2` (3rd reschedule attempt, e.g., `#6`) -> `409`.
  6. `newWashDate <= current washDate` (same day or earlier) -> `400`.
  7. `movedDays = newWashDate - current washDate > 5` (6+ days) -> `400`.
  8. Machine capacity on `newWashDate` for `order.serviceType` (excluding `CANCELLED` orders and the current order itself): if `bookedKg + order.weightKg > dailyCapacityKg` -> `409` and `washDate` remains unchanged. Exact equality (`== dailyCapacityKg`) is allowed (`200`).
- **Mutation (`@Transactional`):**
  - `fee = calculateHoldingFee(movedDays)`: 1 day = `6,000`, 2 days = `15,000`, 3 days = `24,000`, 4 days = `33,000`, 5 days = `42,000`.
  - Update `order.washDate = newWashDate`, `order.rescheduleCount += 1`, `order.rescheduleFee += fee`.
  - Insert `RescheduleLog(orderId, oldWashDate, newWashDate, movedDays, fee, rescheduledDate = TODAY)`.
- **Response (`200 OK`):** `{ "order": { ... }, "fee": <int>, "history": [ ... ] }`.

#### C. Frontend (4.2)
- Each `RECEIVED` order has a `Dời lịch` button opening a date picker form to submit `newWashDate`.
- Every order has a `Lịch sử` button loading persisted logs from `GET /api/orders/{id}`; reloading the page preserves all history from MySQL.

---

### 3.3. Feature 4.3 — Order Pickup, Loyalty Points, Partial-Loss Rule & Customer Report

#### A. `POST /api/orders/{id}/pickup`
- **Request Body:**
  ```json
  {
    "paymentMethod": "CASH",
    "lostWeightKg": 0
  }
  ```
  `paymentMethod` is REQUIRED (`CASH` or `CARD`). `lostWeightKg` is OPTIONAL (defaults to `0` when omitted or `null`, so normal pickup only requires `paymentMethod`).
- **Validation & Edge Cases:**
  1. Order not found -> `404`.
  2. Missing `paymentMethod` or value other than `"CASH"` / `"CARD"` -> `400`.
  3. `status != READY` (`RECEIVED`, `PICKED_UP`, `CANCELLED`) -> `409`.
  4. If `lostWeightKg` is provided: must satisfy `0 <= lostWeightKg < order.weightKg`; negative or `>= weightKg` (full loss is out of scope of partial loss) -> `400`.
- **Standard Calculation (`lostWeightKg == 0`):**
  - `lateDays = max(0, TODAY - pickupDeadline)`.
    - On or before `pickupDeadline` (`TODAY <= pickupDeadline`) -> `lateDays = 0`, `storageFee = 0`.
  - `storageFee = min(washFee, calculateHoldingFee(lateDays))` (capped at `washFee`; e.g., `#15` with `washFee = 40,000`, 7 days late -> raw `60,000` capped to `40,000`).
  - `pointsEarned = (lateDays == 0) ? (washFee / 10000) : 0` (integer division).
  - `compensationAmount = 0`.
- **Mutation (`@Transactional`):**
  - Update order: `status = PICKED_UP`, `pickedUpDate = TODAY`, `storageFee`, `pointsEarned`, `paymentMethod`, `lostWeightKg`, `compensationAmount`.
  - Update customer: `customer.points += pointsEarned`.
  - Post-pickup invariant: calling `/ready`, `/reschedule`, or `/pickup` again on a `PICKED_UP` order returns `409`.
- **Response (`200 OK`):**
  ```json
  {
    "order": { ... },
    "lateDays": 0,
    "payableAmount": 140000
  }
  ```

#### B. Self-Decided Business Rule — Partial Item Loss on Pickup (Mục 4.3)
- **Câu hỏi (Question):** Khi khách đến lấy đơn ở trạng thái `READY` nhưng tiệm làm thất lạc một phần đồ giặt (`1 <= lostWeightKg < weightKg`), tiệm có giảm tiền hoặc bồi thường không, tính như thế nào, phí lưu kho xử lý ra sao và có ảnh hưởng đến điểm thưởng không?
- **Quyết định (Decision):**
  1. **Tham số tuỳ chọn:** Bổ sung trường không bắt buộc `lostWeightKg` (số nguyên, mặc định `0` nếu không gửi) trong `POST /api/orders/{id}/pickup`. Lấy đồ bình thường chỉ cần gửi `{ "paymentMethod": "CASH" | "CARD" }`. Nếu `lostWeightKg < 0` hoặc `lostWeightKg >= order.weightKg` (thất lạc toàn bộ không thuộc phạm vi thất lạc một phần) → trả `400`.
  2. **Phí lưu kho (`storageFee`):** Khi `lostWeightKg > 0`, **miễn toàn bộ phí lưu kho (`storageFee = 0`)**, kể cả khi khách lấy đồ sau `pickupDeadline`.
  3. **Giảm tiền & bồi thường (`compensationAmount`):** Không thu tiền giặt cho phần kg thất lạc (`lostWashFee = lostWeightKg * serviceType.pricePerKg`) và bồi thường thêm đúng bằng `lostWashFee`:
     - `compensationAmount = 2 * lostWashFee` (lưu vào cột `compensation_amount`, và `lostWeightKg` lưu vào cột `lost_weight_kg`).
     - Số tiền khách thực trả `payableAmount = washFee + rescheduleFee + storageFee - compensationAmount` (nếu âm, giá trị âm thể hiện số tiền tiệm hoàn trả lại cho khách).
  4. **Điểm thưởng (`pointsEarned`):**
     - Nếu lấy đúng hạn (`lateDays == 0`): tính điểm trên phần tiền giặt của số đồ khách thực nhận `(weightKg - lostWeightKg) * pricePerKg / 10000` (lấy phần nguyên) và cộng vào `customer.points`.
     - Nếu lấy trễ (`lateDays >= 1`): `0` điểm.
  5. **Ảnh hưởng tới báo cáo theo khách:** Tổng tiền của mỗi đơn trong báo cáo là `washFee + rescheduleFee + storageFee - compensationAmount` (với mọi đơn lấy bình thường có `compensationAmount = 0`, công thức giữ nguyên là `washFee + rescheduleFee + storageFee`).
- **Lý do (Rationale):**
  - Khách hàng không phải trả tiền dịch vụ cho phần đồ bị mất và được bồi thường thoả đáng bằng 100% giá trị giặt của phần đồ thất lạc (tổng giảm/bồi thường = `2 × lostWashFee`), sử dụng hoàn toàn số nguyên VND và đơn giá động từ CSDL.
  - Miễn phí lưu kho vì sự cố thất lạc thuộc trách nhiệm vận hành của tiệm.
  - Vẫn bảo toàn quyền tích điểm thưởng công bằng cho phần đồ nguyên vẹn khách thực nhận khi đến đúng hạn, đồng thời tách biệt hoàn toàn với luồng lấy đồ bình thường nhờ `lostWeightKg` là trường tuỳ chọn.
- **Ca kiểm (Test Case):**
  - Dữ liệu mẫu: Đơn `#13` (`customerId = 1` đang có `40` điểm, `DRY_CLEAN` đơn giá `45,000` VND/kg, `weightKg = 3`, `washFee = 135,000`, `status = READY`, `pickupDeadline = 2026-12-20`, `TODAY = 2026-12-22` -> trễ `2` ngày).
  - Gọi `POST /api/orders/13/pickup` với `{ "paymentMethod": "CARD", "lostWeightKg": 1 }`.
  - Kết quả mong đợi (`200 OK`):
    - `order.status = "PICKED_UP"`, `order.pickedUpDate = "2026-12-22"`, `order.paymentMethod = "CARD"`
    - `order.lostWeightKg = 1`
    - `order.storageFee = 0` (được miễn phí lưu kho dù trễ 2 ngày)
    - `order.compensationAmount = 90000` (`2 * 1 * 45,000`)
    - `order.pointsEarned = 0` (vì trễ 2 ngày; khách #1 vẫn `40` điểm)
    - `payableAmount = 45000` (`135,000 + 0 + 0 - 90,000`)
  - Trường hợp biên lỗi: Gọi `POST /api/orders/14/pickup` với `{ "paymentMethod": "CASH", "lostWeightKg": 6 }` (`lostWeightKg == weightKg`) → `400 Bad Request`.

#### C. `GET /api/reports/customers?from=YYYY-MM-DD&to=YYYY-MM-DD`
- **Validation & Edge Cases:**
  - Missing `from` or `to`, invalid format, or non-existent calendar date -> `400`.
  - `from > to` -> `400`.
  - `from == to` -> valid (`200`), returns customers with `PICKED_UP` orders on that exact day.
  - No matching orders -> `200`, `{ "from": ..., "to": ..., "rows": [] }`.
- **Aggregation:**
  - Include only orders where `status == PICKED_UP` and `from <= pickedUpDate <= to`.
  - Group by `customer.id`, include only customers with `pickedUpCount >= 1`.
  - Fields per row:
    - `customerId`, `customerName`
    - `pickedUpCount`: count of matching orders
    - `lateCount`: count of matching orders where `pickupDeadline != null && pickedUpDate > pickupDeadline`
    - `totalAmount`: sum of `washFee + rescheduleFee + storageFee - compensationAmount`
  - Sort strictly ascending by `customerId` (no ranking).
- **Response (`200 OK`):** `{ "from": "2026-12-10", "to": "2026-12-21", "rows": [ ... ] }`.

#### D. Frontend (4.3)
- `Lấy đồ` action on `READY` orders opening a form with `paymentMethod` (`CASH`/`CARD`) and optional `lostWeightKg` (default `0`). Refreshes orders and customer points.
- Customer summary / points display updated immediately after pickup.
- Customer Report card with `from` / `to` date inputs, `Xem báo cáo` button, and report table (`Mã khách`, `Tên khách`, `Số đơn đã lấy`, `Số đơn lấy trễ`, `Tổng tiền`).

---

## 4. Out of Scope (Phạm vi không làm)
- User authentication, login, roles, or payment gateway integration.
- Order cancellation (`CANCELLED`), order deletion, or editing `weightKg`/`serviceType` after creation.
- Loyalty point redemption/spending or customer ranking/leaderboards in reports.
- Full-order loss (`lostWeightKg >= weightKg` is explicitly rejected with `400`).
- Modifying `database/init.sql`, `sample-agent.diff`, `.env.example`, `.gitignore`, or changing `LAUNDRYGO_TODAY` from `2026-12-22`.
