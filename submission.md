# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 12
- **Họ và tên:** Nguyễn Trường An
- **Lớp:** 08
- **Link repository GitHub:** https://github.com/CJustin23/-HN-KS24-CNTT3_AIDD_Hackathon01
- **Hệ điều hành:** Windows (Windows 11)
- **Phiên bản Java, Node.js:** Java 17 (Gradle toolchain `17.0.21.1+2`; JDK mặc định trên máy OpenJDK `21.0.12.1`), Node.js `v24.22.1`

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp đồ giặt bị thất lạc một phần (mục 4.3):

```text
- Quy ước dự án cho agent (cụ thể, kiểm chứng được): AGENTS.md
- Tài liệu đặc tả (nêu rõ trường hợp biên, phạm vi không làm, quy tắc tự quyết): docs/spec.md
- Kế hoạch chia việc từng bước có cách kiểm: docs/plan.md
- Quyết định về trường hợp đồ giặt bị thất lạc một phần (mục 4.3):
  Tệp: docs/spec.md -> Mục "3.3.B. Self-Decided Business Rule — Partial Item Loss on Pickup (Mục 4.3)"
  (gồm đầy đủ: Câu hỏi, Quyết định về miễn phí lưu kho + giảm/bồi thường 2x phần giặt thất lạc + điểm thưởng trên phần đồ thực nhận khi đúng hạn, Lý do, và Ca kiểm).
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Lọc đơn, lọc theo dịch vụ, giặt xong)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: trạng thái sai, ngày giặt sai, lọc dịch vụ kết hợp trạng thái, dịch vụ sai, giặt xong đơn chưa tới ngày giặt, giặt xong đơn không tồn tại).

Chạy trên CSDL nạp mới từ `laundrygo-orders/database/init.sql` gốc với Backend khởi động bằng `.\gradlew.bat bootRun` (`LAUNDRYGO_TODAY=2026-12-22`):

```shell
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders?status=DONE"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders?washDate=2026-13-01"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders?serviceType=EXPRESS"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders?status=RECEIVED&serviceType=WASH_FOLD&washDate=2026-12-27"
curl.exe -s -X POST -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/2/ready"
curl.exe -s -X POST -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/12/ready"
curl.exe -s -X POST -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/999/ready"
curl.exe -s -X POST -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/3/ready"
```

```text
1) Trạng thái sai (status=DONE -> 400):
{"error":"Invalid status filter"}
HTTP 400

2) Ngày giặt sai (washDate=2026-13-01 -> 400):
{"error":"washDate is not a valid calendar date"}
HTTP 400

3) Dịch vụ sai (serviceType=EXPRESS -> 400):
{"error":"Invalid serviceType filter"}
HTTP 400

4) Lọc kết hợp status=RECEIVED & serviceType=WASH_FOLD & washDate=2026-12-27 (-> 200, đúng đơn #8 và #9):
{"orders":[{"id":8,"customer":{"id":2,"name":"Tran Van Hung","points":12},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":12,"washDate":"2026-12-27","washFee":240000,"status":"RECEIVED","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":null,"storageFee":0,"pointsEarned":0,"pickedUpDate":null,"paymentMethod":null,"lostWeightKg":0,"compensationAmount":0},{"id":9,"customer":{"id":3,"name":"Le Minh Chau","points":0},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":15,"washDate":"2026-12-27","washFee":300000,"status":"RECEIVED","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":null,"storageFee":0,"pointsEarned":0,"pickedUpDate":null,"paymentMethod":null,"lostWeightKg":0,"compensationAmount":0}]}
HTTP 200

5) Giặt xong đơn #2 chưa tới ngày giặt (2026-12-24 > 2026-12-22 -> 409):
{"error":"Order cannot be marked ready before its wash date"}
HTTP 409

6) Giặt xong đơn #12 sai trạng thái (đang READY -> 409):
{"error":"Only RECEIVED orders can be marked ready"}
HTTP 409

7) Giặt xong đơn #999 không tồn tại (-> 404):
{"error":"Order not found"}
HTTP 404

8) Giặt xong đơn #3 thành công (washDate=2026-12-21 <= 2026-12-22 -> 200, pickupDeadline=2026-12-24):
{"order":{"id":3,"customer":{"id":3,"name":"Le Minh Chau","points":0},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":6,"washDate":"2026-12-21","washFee":120000,"status":"READY","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-24","storageFee":0,"pointsEarned":0,"pickedUpDate":null,"paymentMethod":null,"lostWeightKg":0,"compensationAmount":0}}
HTTP 200
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Dời lịch và lịch sử)

Ghi các ca: dời 1–2 ngày, dời từ 3 ngày, ngày mới vượt sức chứa, dời lần 3, ngày mới sai, đơn có ngày giặt là hôm nay, đơn đã huỷ, xem lịch sử.

```shell
# 1) Dời 1 ngày (#2: 2026-12-24 -> 2026-12-25, DRY_CLEAN 3kg; bỏ qua #10 CANCELLED 5kg, cộng #11 6kg = 9 <= 12)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-25\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/2/reschedule"
# 2) Vượt sức chứa (#5: 4kg WASH_FOLD -> 2026-12-27 đang có 27kg -> 31 > 30)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-27\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/5/reschedule"
# 3) Dời 3 ngày (#5: 2026-12-25 -> 2026-12-28 -> phí 6.000 + 2x9.000 = 24.000)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-28\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/5/reschedule"
# 4) Dời 2 ngày vừa đúng sức chứa (tạo #23 3kg WASH_FOLD ngày 12-25 -> dời sang 12-27: 27+3=30 -> phí 15.000)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"customerId\":1,\"serviceType\":\"WASH_FOLD\",\"weightKg\":3,\"washDate\":\"2026-12-25\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-27\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/23/reschedule"
# 5) Dời lần 3 (#6 đã dời 2 lần)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-28\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/6/reschedule"
# 6) Ngày mới sai (#16: không tồn tại 2026-02-30, không sau ngày cũ 2026-12-23, quá 5 ngày 2026-12-29)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-02-30\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/16/reschedule"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-23\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/16/reschedule"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-29\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/16/reschedule"
# 7) Ngày giặt là hôm nay (#1: 2026-12-22)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-24\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/1/reschedule"
# 8) Đơn đã huỷ (#10: CANCELLED) & đơn không tồn tại (#999)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-26\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/10/reschedule"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-26\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/999/reschedule"
# 9) Xem lịch sử qua API và kiểm tra trực tiếp trong MySQL
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/5"
mysql -u root -p -e "USE laundrygo_db; SELECT * FROM reschedule_logs ORDER BY id;"
```

```text
1) Dời #2 thêm 1 ngày (bỏ qua #10 CANCELLED -> 200, fee=6000):
{"history":[{"id":1,"orderId":2,"oldWashDate":"2026-12-24","newWashDate":"2026-12-25","movedDays":1,"fee":6000,"rescheduledDate":"2026-12-22"}],"fee":6000,"order":{"id":2,"customer":{"id":2,"name":"Tran Van Hung","points":12},"serviceType":{"id":2,"code":"DRY_CLEAN","name":"Dry Clean","pricePerKg":45000,"dailyCapacityKg":12},"weightKg":3,"washDate":"2026-12-25","washFee":135000,"status":"RECEIVED","rescheduleCount":1,"rescheduleFee":6000,"pickupDeadline":null,"storageFee":0,"pointsEarned":0,"pickedUpDate":null,"paymentMethod":null,"lostWeightKg":0,"compensationAmount":0}}
HTTP 200

2) Dời #5 sang 2026-12-27 vượt sức chứa (27+4=31 > 30 -> 409, washDate giữ nguyên 2026-12-25):
{"error":"Daily machine capacity of this service is full on the new day"}
HTTP 409

3) Dời #5 thêm 3 ngày (2026-12-25 -> 2026-12-28 -> 200, fee=24000):
{"history":[{"id":2,"orderId":5,"oldWashDate":"2026-12-25","newWashDate":"2026-12-28","movedDays":3,"fee":24000,"rescheduledDate":"2026-12-22"}],"fee":24000,"order":{"id":5,"customer":{"id":5,"name":"Vo Thu Trang","points":8},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":4,"washDate":"2026-12-28","washFee":80000,"status":"RECEIVED","rescheduleCount":1,"rescheduleFee":24000,"pickupDeadline":null,"storageFee":0,"pointsEarned":0,"pickedUpDate":null,"paymentMethod":null,"lostWeightKg":0,"compensationAmount":0}}
HTTP 200

4) Tạo #23 (3kg WASH_FOLD) và dời 2 ngày vừa đủ sức chứa 30kg (2026-12-25 -> 2026-12-27 -> 200, fee=15000):
{"order":{"id":23,...,"weightKg":3,"washDate":"2026-12-25","washFee":60000,"status":"RECEIVED",...}}
HTTP 201
{"history":[{"id":3,"orderId":23,"oldWashDate":"2026-12-25","newWashDate":"2026-12-27","movedDays":2,"fee":15000,"rescheduledDate":"2026-12-22"}],"fee":15000,"order":{"id":23,...,"washDate":"2026-12-27","rescheduleCount":1,"rescheduleFee":15000,...}}
HTTP 200

5) Dời lần 3 (#6 -> 409):
{"error":"Maximum reschedule limit (2) reached"}
HTTP 409

6) Ngày mới sai (#16 -> 400):
{"error":"newWashDate is not a valid calendar date"}
HTTP 400
{"error":"newWashDate must be after the current washDate"}
HTTP 400
{"error":"One reschedule can move the wash date by at most 5 days"}
HTTP 400

7) Đơn #1 có ngày giặt là hôm nay (2026-12-22 -> 409):
{"error":"Orders on or past their wash date cannot be rescheduled"}
HTTP 409

8) Đơn #10 đã huỷ (-> 409) và #999 không tồn tại (-> 404):
{"error":"Only RECEIVED orders can be rescheduled"}
HTTP 409
{"error":"Order not found"}
HTTP 404

9) Xem lịch sử #5 qua API (GET /api/orders/5) và MySQL (bảng reschedule_logs):
{"order":{"id":5,...,"washDate":"2026-12-28","rescheduleCount":1,"rescheduleFee":24000,...},"history":[{"id":2,"orderId":5,"oldWashDate":"2026-12-25","newWashDate":"2026-12-28","movedDays":3,"fee":24000,"rescheduledDate":"2026-12-22"}]}
HTTP 200

id	fee	moved_days	new_wash_date	old_wash_date	order_id	rescheduled_date
1	6000	1	2026-12-25	2026-12-24	2	2026-12-22
2	24000	3	2026-12-28	2026-12-25	5	2026-12-22
3	15000	2	2026-12-27	2026-12-25	23	2026-12-22
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Lấy đồ và báo cáo)

Ghi các ca: lấy đúng hạn có điểm thưởng, lấy trễ 1–2 ngày, lấy trễ từ 3 ngày, phí lưu kho chạm trần, lấy đơn chưa giặt xong, đồ thất lạc một phần (theo quyết định của bạn), báo cáo một khoảng ngày, báo cáo sai tham số.

```shell
# 1) Báo cáo khoảng ngày 2026-12-10 đến 2026-12-21 & các ca sai tham số
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/reports/customers?from=2026-12-10&to=2026-12-21"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/reports/customers?from=2026-12-10"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/reports/customers?from=2026-12-21&to=2026-12-10"
curl.exe -s -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/reports/customers?from=2026-02-30&to=2026-12-21"
# 2) Lấy đúng hạn (#12, hạn lấy 2026-12-22, CASH -> storageFee=0, +14 điểm, khách #6 từ 60 -> 74)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CASH\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/12/pickup"
# 3) Chặn giặt xong & dời lịch sau khi PICKED_UP (#12 -> 409)
curl.exe -s -X POST -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/12/ready"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"newWashDate\":\"2026-12-23\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/12/reschedule"
# 4) Lấy trễ 2 ngày (#13, hạn 12-20, CARD -> storageFee=15000, 0 điểm)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CARD\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/13/pickup"
# 5) Lấy trễ 4 ngày (#14, hạn 12-18, CASH -> storageFee=33000, 0 điểm)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CASH\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/14/pickup"
# 6) Phí lưu kho chạm trần (#15, hạn 12-15, trễ 7 ngày tính 60000 nhưng trần washFee=40000 -> thu 40000)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CASH\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/15/pickup"
# 7) Các ca lỗi lấy đồ: thiếu/sai paymentMethod, lostWeightKg >= weightKg, đơn chưa giặt xong (#1 RECEIVED), không tồn tại (#999)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/3/pickup"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"MOMO\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/3/pickup"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CARD\",\"lostWeightKg\":6}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/3/pickup"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CASH\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/1/pickup"
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CASH\"}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/999/pickup"
# 8) Đồ thất lạc một phần (#3 đang READY sau bước 4.1, 6kg WASH_FOLD 20k/kg, hạn 12-24, lostWeightKg=2, CARD)
curl.exe -s -X POST -H "Content-Type: application/json" -d '{\"paymentMethod\":\"CARD\",\"lostWeightKg\":2}' -w "\nHTTP %{http_code}\n" "http://localhost:8080/api/orders/3/pickup"
# 9) Kiểm tra MySQL điểm khách và các cột mới của laundry_orders
mysql -u root -p -e "USE laundrygo_db; SELECT id, name, points FROM customers ORDER BY id; SELECT id, status, payment_method, storage_fee, points_earned, lost_weight_kg, compensation_amount, picked_up_date FROM laundry_orders WHERE id IN (3,12,13,14,15) ORDER BY id;"
```

```text
1) Báo cáo 2026-12-10..2026-12-21 (khớp đúng 4 dòng tăng dần theo mã khách):
{"rows":[{"customerId":1,"customerName":"Nguyen Thi Lan","pickedUpCount":1,"lateCount":0,"totalAmount":150000},{"customerId":2,"customerName":"Tran Van Hung","pickedUpCount":1,"lateCount":1,"totalAmount":81000},{"customerId":5,"customerName":"Vo Thu Trang","pickedUpCount":2,"lateCount":0,"totalAmount":270000},{"customerId":6,"customerName":"Dang Gia Bao","pickedUpCount":1,"lateCount":1,"totalAmount":213000}],"from":"2026-12-10","to":"2026-12-21"}
HTTP 200

Báo cáo sai tham số (-> 400):
{"error":"to must be a valid YYYY-MM-DD date"}
HTTP 400
{"error":"from must not be after to"}
HTTP 400
{"error":"from is not a valid calendar date"}
HTTP 400

2) Lấy đúng hạn (#12 -> 200, storageFee=0, pointsEarned=14, khách #6 tăng từ 60 lên 74):
{"payableAmount":140000,"lateDays":0,"order":{"id":12,"customer":{"id":6,"name":"Dang Gia Bao","points":74},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":7,"washDate":"2026-12-20","washFee":140000,"status":"PICKED_UP","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-22","storageFee":0,"pointsEarned":14,"pickedUpDate":"2026-12-22","paymentMethod":"CASH","lostWeightKg":0,"compensationAmount":0}}
HTTP 200

3) Chặn sau PICKED_UP (#12 -> 409):
{"error":"Only RECEIVED orders can be marked ready"}
HTTP 409
{"error":"Only RECEIVED orders can be rescheduled"}
HTTP 409

4) Lấy trễ 2 ngày (#13 -> 200, storageFee=15000, pointsEarned=0):
{"payableAmount":150000,"lateDays":2,"order":{"id":13,"customer":{"id":1,"name":"Nguyen Thi Lan","points":40},"serviceType":{"id":2,"code":"DRY_CLEAN","name":"Dry Clean","pricePerKg":45000,"dailyCapacityKg":12},"weightKg":3,"washDate":"2026-12-18","washFee":135000,"status":"PICKED_UP","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-20","storageFee":15000,"pointsEarned":0,"pickedUpDate":"2026-12-22","paymentMethod":"CARD","lostWeightKg":0,"compensationAmount":0}}
HTTP 200

5) Lấy trễ 4 ngày (#14 -> 200, storageFee=33000, pointsEarned=0):
{"payableAmount":213000,"lateDays":4,"order":{"id":14,"customer":{"id":2,"name":"Tran Van Hung","points":12},"serviceType":{"id":3,"code":"BEDDING","name":"Bedding","pricePerKg":30000,"dailyCapacityKg":20},"weightKg":6,"washDate":"2026-12-16","washFee":180000,"status":"PICKED_UP","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-18","storageFee":33000,"pointsEarned":0,"pickedUpDate":"2026-12-22","paymentMethod":"CASH","lostWeightKg":0,"compensationAmount":0}}
HTTP 200

6) Phí lưu kho chạm trần (#15 -> 200, trễ 7 ngày, storageFee=40000 = washFee):
{"payableAmount":80000,"lateDays":7,"order":{"id":15,"customer":{"id":3,"name":"Le Minh Chau","points":0},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":2,"washDate":"2026-12-13","washFee":40000,"status":"PICKED_UP","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-15","storageFee":40000,"pointsEarned":0,"pickedUpDate":"2026-12-22","paymentMethod":"CASH","lostWeightKg":0,"compensationAmount":0}}
HTTP 200

7) Ca lỗi lấy đồ (400 / 409 / 404):
{"error":"paymentMethod is required and must be CASH or CARD"}
HTTP 400
{"error":"paymentMethod must be CASH or CARD"}
HTTP 400
{"error":"lostWeightKg must be between 0 and weightKg - 1"}
HTTP 400
{"error":"Only READY orders can be picked up"}
HTTP 409
{"error":"Order not found"}
HTTP 404

8) Đồ thất lạc một phần (#3, 6kg WASH_FOLD, lostWeightKg=2 -> storageFee=0, compensationAmount=80000, +8 điểm cho 4kg còn lại, thực trả 40000):
{"payableAmount":40000,"lateDays":0,"order":{"id":3,"customer":{"id":3,"name":"Le Minh Chau","points":8},"serviceType":{"id":1,"code":"WASH_FOLD","name":"Wash and Fold","pricePerKg":20000,"dailyCapacityKg":30},"weightKg":6,"washDate":"2026-12-21","washFee":120000,"status":"PICKED_UP","rescheduleCount":0,"rescheduleFee":0,"pickupDeadline":"2026-12-24","storageFee":0,"pointsEarned":8,"pickedUpDate":"2026-12-22","paymentMethod":"CARD","lostWeightKg":2,"compensationAmount":80000}}
HTTP 200

9) Xác nhận dữ liệu lưu trong MySQL:
id	name	points
1	Nguyen Thi Lan	40
2	Tran Van Hung	12
3	Le Minh Chau	8
4	Pham Quoc Dat	25
5	Vo Thu Trang	8
6	Dang Gia Bao	74

id	status	payment_method	storage_fee	points_earned	lost_weight_kg	compensation_amount	picked_up_date
3	PICKED_UP	CARD	0	8	2	80000	2026-12-22
12	PICKED_UP	CASH	0	14	0	0	2026-12-22
13	PICKED_UP	CARD	15000	0	0	0	2026-12-22
14	PICKED_UP	CASH	33000	0	0	0	2026-12-22
15	PICKED_UP	CASH	40000	0	0	0	2026-12-22

* Kiểm thử giao diện trực tiếp trên http://localhost:5173/ cũng đã xác nhận toàn bộ thao tác 4.1–4.3 (lọc kết hợp dịch vụ + trạng thái, Giặt xong đơn #1, Dời lịch đơn #4 2026-12-23 -> 2026-12-25 phí 15.000 VND và tải lại trang lịch sử vẫn còn nguyên, Lấy đồ đơn #1 bằng CARD +10 điểm khách #1 từ 40 -> 50, Báo cáo 2026-12-10..2026-12-21 hiện đúng 4 dòng) với 0 lỗi đỏ trên Console.
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `OrderService.java` – hàm `markReady` (dòng 260–263 của `sample-agent.diff`): `long daysUntilWash = ChronoUnit.DAYS.between(order.getWashDate(), today); if (daysUntilWash > 0) { throw new ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date"); }` | `ChronoUnit.DAYS.between(start, end)` tính `end - start = today - washDate`, bị đảo ngược chiều so sánh so với quy tắc `washDate <= TODAY`. Với `TODAY = 2026-12-22`: đơn `#3` (`washDate = 2026-12-21`, đã qua ngày giặt, đáng lẽ được đánh dấu) cho `daysUntilWash = +1 > 0` nên bị chặn nhầm với lỗi `409`; ngược lại đơn `#2` (`washDate = 2026-12-24`, chưa tới ngày giặt) cho `daysUntilWash = -2 <= 0` nên lại được chuyển sang `READY` (`200 OK`) sai quy tắc. | Kiểm tra trực tiếp `if (order.getWashDate().isAfter(today)) { throw new ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date"); }` (hoặc đảo tham số thành `ChronoUnit.DAYS.between(today, order.getWashDate()) > 0`). |
| 2 | `OrderService.java` – hàm `rescheduleOrder` (dòng 270–290 của `sample-agent.diff`): hoàn toàn thiếu câu lệnh kiểm tra trạng thái đơn `order.getStatus() != OrderStatus.RECEIVED` trước khi cập nhật đơn và ghi `RescheduleLog`. | Vi phạm quy tắc chỉ đơn đang `RECEIVED` mới được dời lịch (3 trạng thái còn lại phải trả `409`). VD đơn `#10` (`status = CANCELLED`, `washDate = 2026-12-25 > TODAY`, `DRY_CLEAN` 5 kg, `rescheduleCount = 0`): khi gọi dời lịch sang `2026-12-26`, hệ thống vẫn cho dời thành công (`200 OK`), cập nhật `washDate`, cộng phí `6.000` VND và ghi lịch sử thay vì chặn bằng `409 Conflict`. | Thêm kiểm tra trạng thái trước khi cho dời lịch: `if (order.getStatus() != OrderStatus.RECEIVED) { throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be rescheduled"); }`. |
| 3 | `OrderService.java` – hàm `rescheduleOrder` (dòng 292–295 của `sample-agent.diff`): `int fee = LOW_DAILY_HOLDING_FEE * movedDays; if (movedDays > LOW_FEE_DAYS) { fee += HIGH_DAILY_HOLDING_FEE * (movedDays - LOW_FEE_DAYS); }` | Nhân `LOW_DAILY_HOLDING_FEE` (`6.000`) cho toàn bộ `movedDays` rồi cộng thêm `HIGH_DAILY_HOLDING_FEE` (`9.000`) cho `(movedDays - 1)` ngày còn lại, làm tính trùng `6.000` đ/ngày từ ngày thứ 2 trở đi (mỗi ngày thêm bị thu `15.000` thay vì `9.000`). VD dời đơn `#5` (`washDate = 2026-12-25`) 3 ngày sang `2026-12-28`: mã lỗi tính `6.000 × 3 + 9.000 × 2 = 36.000` VND thay vì đúng công thức `6.000 + 2 × 9.000 = 24.000` VND (sai dư `12.000` VND cả trong `laundry_orders.reschedule_fee` lẫn `reschedule_logs.fee`). | Sửa công thức phí giữ đồ đúng quy tắc (ngày đầu `6.000`, từ ngày thứ 2 mỗi ngày `9.000`): `int fee = LOW_DAILY_HOLDING_FEE + (movedDays - LOW_FEE_DAYS) * HIGH_DAILY_HOLDING_FEE;` (với `movedDays >= 1`, khi `movedDays == 1` ra đúng `6.000`). |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
--- git log --oneline (trước commit hoàn thiện submission.md) ---
20c5824 feat(4.3): add order pickup, partial-loss rule, loyalty points and customer report
54140a7 feat(4.2): add order rescheduling with fee calculation and MySQL history
d110b52 feat(4.1): fix order filters, add serviceType filter and mark-ready
596c957 docs: add project conventions, spec, and implementation plan
a71deff chore: initial starter-kit

--- git diff --stat a71deff 20c5824 ---
 AGENTS.md                                          |  40 +++
 docs/plan.md                                       |  74 ++++
 docs/spec.md                                       | 197 ++++++++++
 .../com/laundrygo/controller/OrderController.java  |  30 +-
 .../com/laundrygo/controller/ReportController.java |  25 ++
 .../java/com/laundrygo/dto/CustomerReportRow.java  |  28 ++
 .../java/com/laundrygo/dto/PickupOrderRequest.java |  12 +
 .../java/com/laundrygo/dto/RescheduleOrderRequest.java | 8 +
 .../exception/GlobalExceptionHandler.java          |   6 +
 .../java/com/laundrygo/model/LaundryOrder.java     |  19 +
 .../java/com/laundrygo/model/PaymentMethod.java    |   6 +
 .../java/com/laundrygo/model/RescheduleLog.java    |  51 +++
 .../repository/LaundryOrderRepository.java         |   3 +
 .../repository/RescheduleLogRepository.java        |   9 +
 .../java/com/laundrygo/service/OrderService.java   | 226 +++++++++++-
 .../com/laundrygo/service/OrderServiceTest.java    | 374 +++++++++++++++++++
 laundrygo-orders/frontend/src/App.jsx              | 399 +++++++++++++++++++--
 laundrygo-orders/frontend/src/api/ordersApi.js     |  26 +-
 laundrygo-orders/frontend/src/styles.css           |  12 +-
 19 files changed, 1507 insertions(+), 38 deletions(-)

--- git status ---
On branch master
nothing to commit, working tree clean

--- npm run build (trong laundrygo-orders/frontend/) ---
> laundrygo-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-pXmCg986.css    1.57 kB │ gzip:  0.66 kB
dist/assets/index-BN88QBje.js   154.81 kB │ gzip: 49.37 kB
✓ built in 1.09s

Nhận xét phạm vi sửa:
Không có tệp nào bị sửa ngoài phạm vi. Tất cả thay đổi chỉ tập trung vào bộ tài liệu chuẩn bị (AGENTS.md, docs/spec.md, docs/plan.md), mã nguồn nghiệp vụ Backend/Frontend + unit test cho mục 4.1–4.3 và phiếu nộp bài submission.md; các tệp bảo vệ (sample-agent.diff, database/init.sql, .env.example, .gitignore) giữ nguyên vẹn và .env, backend/build/, backend/.gradle/, frontend/node_modules/, frontend/dist/ không hề được đưa lên Git.
```
