# THEO DÕI TIẾN ĐỘ HOÀN THIỆN DỰ ÁN — SAVORA RESTAURANT MANAGEMENT SYSTEM

- **Cập nhật lần cuối:** `2026-12-01`
- **Nhánh Git làm việc hiện tại:** `LongNT` (commit P0 theo yêu cầu người dùng).
- **Tài liệu đối chiếu:** [PROJECT_AUDIT.md](./PROJECT_AUDIT.md)
- **Nguyên tắc thực hiện:**
  1. Thực hiện theo đúng thứ tự ưu tiên **`P0 → P1 → P2 → P3`**, **chỉ chỉnh sửa code cho những hạng mục đã được người dùng duyệt**.
  2. Sửa lần lượt từng module, build và chạy test + kiểm tra regression sau mỗi module.
  3. **Chỉ đánh dấu hoàn thành (`Hoàn thành`)** khi chức năng đáp ứng đúng nghiệp vụ và có kết quả build/test xác nhận sau lần sửa cuối cùng.
  4. Không sử dụng dữ liệu giả để che giấu lỗi nghiệp vụ, không hardcode dữ liệu động, comment tiếng Việt tại các đoạn logic nghiệp vụ quan trọng.

---

## 1. Công việc đã hoàn thành

| Hạng mục | Mô tả & Phạm vi đã làm | Bằng chứng xác nhận | Ngày |
| :--- | :--- | :--- | :--- |
| Audit toàn diện & Baseline | Rà soát 13 mục kiến trúc/nghiệp vụ/bảo mật/UI/DB & đo baseline `33/33` | [PROJECT_AUDIT.md](./PROJECT_AUDIT.md) | 2026-12-01 |
| **VĐ-SEC-01** *(P0)* | Bật CSRF (`CookieCsrfTokenRepository` + `CsrfCookieFilter`), gắn `X-XSRF-TOKEN` trong `api.js` / `forgot-password.js` / `admin.js`, siết RBAC trên `SecurityConfig` & `AuthInterceptor` + `SessionSecurityBridgeFilter`, vá lọt `/admin`/`/staff`/`/chef`, bỏ bypass đuôi `.css/.js/...`, thu hồi phiên `LOCKED`/`PENDING` realtime & kiểm tra ở `/api/auth/me` | `AuthInterceptorSecurityTest` (`4/4` pass cả `springSecurity()` lẫn `AuthInterceptor`) | 2026-12-01 |
| **VĐ-SEC-02** *(P0)* | Tách quyền độc lập giữa `STAFF` (`/staff`, `/staff/tables`, `/api/staff/tables/**`, `/api/staff/order-items/**`) và `CHEF` (`/chef`, `/staff/kitchen`, `/api/staff/kitchen/**`), giữ `/staff/profile` dùng chung cho nhân viên và chặn `CUSTOMER` | `AuthInterceptorSecurityTest` (`chefAndStaffRolesAreStrictlySeparatedAcrossPagesAndApis` pass) | 2026-12-01 |
| **VĐ-SEC-03** *(P0)* | Bổ sung `SavoraApp.escapeHtml` & `safeMediaUrl` trong `api.js`; escape toàn bộ dữ liệu động trong `.innerHTML` ở `qr-order.js`, `home.js`, `admin.js`; chuẩn hóa & chặn header HTML/XSS (`X-Forwarded-For`, `CF-IPCity`, `CF-IPCountry`) trong `UserActivityTrackingService.java` | `node --check` exit `0`; `UserActivityTrackingServiceTest` (`2/2` pass) | 2026-12-01 |
| **VĐ-BIZ-01** *(P0)* | Áp dụng khóa bi quan `PESSIMISTIC_WRITE` (`findByTableCodeForUpdate` / `findByIdForUpdate`) cho toàn bộ luồng ghi của `QrOrderService` & hợp nhất `createEmptyDineInOrder` | `QrOrderServiceWalkInBookingTest` (`7/7` pass) & `QrOrderConcurrencyIntegrationTest` (`1/1` pass với 10 luồng song song chỉ sinh 1 đơn `OPEN`) | 2026-12-01 |
| **P1-A (`VĐ-SEC-07(P1)`, `VĐ-DB-03`, `VĐ-SEC-06`, `VĐ-SEC-04`)** | Bỏ fallback plain-text password ở `PasswordUtils`; khóa `findByEmailForUpdate` + rollback OTP khi gửi SMTP lỗi ở `AuthService`; kiểm tra ext/MIME/magic bytes/`ImageIO`/folder allowlist ở `CloudinaryUploadService`; chặn IDOR hủy đặt bàn trả `403 FORBIDDEN` (`ErrorCode`/`AppException`/`GlobalExceptionHandler`); bổ sung `qr_token` trên `DiningTable`, che PII public QR & chống ghi đè `order.customer` | `CloudinaryUploadServiceTest` (`3/3`), `AuthPasswordResetSecurityIntegrationTest` (`2/2`), `P1ASecurityIntegrationTest` (`2/2`) | 2026-12-01 |
| **P1-B (`VĐ-BIZ-02`..`06`)** | Chặn `SEAT_BOOKING` đè đơn Walk-in đã có món; thêm `voucher_detached` chống tự gắn lại voucher đã gỡ; trừ `voucher.quantity` nguyên tử (`decrementQuantityIfAvailable`) & chỉ trừ khi `discountAmount > 0` + chặn checkout nếu voucher đã hết lượt; đổi tính trùng lịch qua mốc `00:00` sang `LocalDateTime`; siết state machine Bếp/Đơn (`OPEN->PREPARING->SERVED->PAID->CLOSED`)/Bàn/Hủy đặt bàn | `ReservationServiceTest` (`2/2`), `QrOrderServiceWalkInBookingTest` (`7/7`), `P1BBusinessLogicIntegrationTest` (`2/2`) | 2026-12-01 |
| **P1-C (`VĐ-DB-01`, `VĐ-DB-04`, `VĐ-BIZ-08`)** | Đồng bộ `database/savora_mysql_schema.sql` (`ai_chat_config`, `ai_chat_usage_logs`, `qr_token`, `voucher_detached`, `dish_name_snapshot`); lưu snapshot tên món ở `OrderItem`; bảo vệ xóa bàn có lịch sử chuyển sang `MAINTENANCE`; validate chặt `saveDish`/`saveVoucher` (chống trùng mã, giữ quota/ngày/trạng thái + UI form)/`createStaffOrUser` (role whitelist & password >= 6) | `P1CAdminAndSchemaTest` (`3/3`) | 2026-12-01 |
| **P1-D (`VĐ-DB-02`, `P1-DEPOSIT`, `P1-SCHED`)** | Đổi `Payment -> RestaurantOrder` sang `@ManyToOne` kèm `reservation_id` & `payment_purpose` (`DEPOSIT`/`SETTLEMENT`/`REFUND`) + `PaymentStatus.FAILED`; bổ sung luồng cọc (VIP/nhóm >= 6 khách `200,000đ`, đặt món trước 50%), nâng cấp `PRE_ORDER` -> `DINE_IN` khi check-in, trừ tiền cọc khi checkout, hoàn 100% khi hủy >= 2h / mất cọc < 2h; tạo `ReservationScheduler` (`@Scheduled` giữ bàn 60m, `NO_SHOW` quá 15m, `EXPIRED` voucher) | `P1DDepositAndSchedulerIntegrationTest` (`3/3`) | 2026-12-01 |
| **P1-E (`VĐ-UI-02`, `VĐ-UI-04`)** | Thêm nút/drawer điều hướng mobile `< 900px` trong `header.html` + `global.css` + `api.js`; dời `.toast-notification` lên trên (`top: 94px`, `z-index: 2950`) hết bị Chatbot che; sửa chart 7 ngày không dồn đơn cũ + tách đủ `VietQR/VNPay`, `CARD`, `CASH`; thêm lọc ngày + phân trang hóa đơn Admin; ẩn `.admin-sidebar` khi `@media print` | `node --check` exit `0` trên 5 file JS; `P1EUiAndDashboardTest` (`1/1`) | 2026-12-01 |

---

## 2. Công việc đang thực hiện

- **Hoàn tất toàn bộ giai đoạn `P0` và `P1 – High` (16/16 hạng mục across `P1-A → P1-E`)**, đã build sạch & chạy toàn bộ 19 bộ test đạt **`58/58` Pass** (chưa commit/push theo nguyên tắc chỉ push khi được yêu cầu).
- **Chờ duyệt phạm vi triển khai tiếp theo cho nhóm `P2 – Medium`.**

---

## 3. Công việc chưa hoàn thành / Trạng thái tổng thể (`P0 → P1 → P2 → P3`)

> Quy ước trạng thái: `Chờ duyệt` · `Bỏ qua theo yêu cầu` · `Đang làm` · `Hoàn thành`

### 3.1 Nhóm P0 – Critical (Giai đoạn 1)

| Mã | Module | Nội dung chính | Kết quả xác nhận | Trạng thái |
| :--- | :--- | :--- | :--- | :---: |
| **VĐ-SEC-01** | Security & Config | Bật CSRF, thay `.permitAll()` bằng RBAC chuẩn, vá `/admin`/`/staff`/`/chef`, bỏ suffix bypass `.css/.js`, đồng bộ `SecurityContext` + `changeSessionId()` | Pass `AuthInterceptorSecurityTest` (`4/4`) | `Hoàn thành` |
| **VĐ-SEC-02** | Security / RBAC | Tách quyền `STAFF` vs `CHEF` trên page & `/api/staff/**` | Pass `AuthInterceptorSecurityTest` (`4/4`) | `Hoàn thành` |
| **VĐ-SEC-03** | Frontend & Tracking XSS | Escape HTML toàn bộ `.innerHTML` (`qr-order.js`, `home.js`, `admin.js`) & lọc header ở `UserActivityTrackingService` | `node --check` exit `0`; `UserActivityTrackingServiceTest` (`2/2`) | `Hoàn thành` |
| **VĐ-SEC-05** | Config / Secrets | Gỡ credential fallback trong `application.yml`, `application-oauth2.yml`, `CloudinaryConfig`, `SavoraEmailService` | Không sửa vì người dùng tự quản lý (`t control đc`) | `Bỏ qua theo yêu cầu` |
| **VĐ-BIZ-01** | QR Order & Concurrency | Khóa bi quan `findByTableCodeForUpdate` chống 2 đơn `OPEN` trùng trên 1 bàn | Pass `QrOrderConcurrencyIntegrationTest` (10 luồng) & `QrOrderServiceWalkInBookingTest` (`7/7`) | `Hoàn thành` |

---

### 3.2 Nhóm P1 – High (Nghiệp vụ cốt lõi, dữ liệu lịch sử & bảo mật mức cao — Giai đoạn 2)

| Mã | Module | Nội dung & File liên quan chính | Tiêu chí nghiệm thu (tóm tắt) | Trạng thái |
| :--- | :--- | :--- | :--- | :---: |
| **VĐ-BIZ-02** | Waiter / QR Flow | Chặn `SEAT_BOOKING` đè đơn Walk-in đã có món trong `QrOrderService.java` & đồng bộ UI `waiter.js` | Bàn đang có món Walk-in từ chối `SEAT_BOOKING` (`HTTP 400`); đơn rỗng món chuyển sạch; pass test | `Hoàn thành` |
| **VĐ-BIZ-03** | Voucher Flow | Không tự áp lại voucher booking sau khi Waiter chủ động gỡ (`voucher_detached` trên `RestaurantOrder`) | Sau khi gỡ voucher, `GET /session`, `submitQrOrder` và `POST /checkout` giữ `discountAmount = 0`; pass test | `Hoàn thành` |
| **VĐ-BIZ-04** | Voucher Concurrency | Chỉ trừ `voucher.quantity` khi `discountAmount > 0` (`decrementQuantityIfAvailable`) & chặn checkout nếu voucher đã hết lượt | Đơn giảm `0 VND` không mất lượt voucher; hết quota bị chặn sạch; pass test | `Hoàn thành` |
| **VĐ-BIZ-05** | Reservation / Time | Chuyển tính toán khung giờ `+120m/+130m` sang `LocalDateTime` + quét đặt bàn từ hôm trước trong `ReservationService.java` | Kiểm tra trùng lịch qua mốc `00:00` chính xác; pass test | `Hoàn thành` |
| **VĐ-BIZ-06** | State Machine | Siết chuyển trạng thái Bếp (`PENDING->COOKING->READY->SERVED`), Order (`OPEN->PREPARING->SERVED->PAID->CLOSED`), Bàn (`SET_AVAILABLE`) & cửa sổ giờ `SEAT_BOOKING`/`MARK_NO_SHOW`/`cancel` | Mọi chuyển trạng thái trái quy trình trả `400`; pass test full state machine | `Hoàn thành` |
| **VĐ-BIZ-08** | Waiter & Admin CRUD | Tách create/update và validate chặt `saveDish`, `saveVoucher` (chống ghi đè trùng mã, giữ quota/ngày/status), `createStaffOrUser` (role whitelist & password >= 6) | Sửa voucher giữ nguyên `quantity`/`dates`/`status`; giá/ngày/role không hợp lệ bị chặn; pass test | `Hoàn thành` |
| **VĐ-SEC-04** | IDOR & QR Privacy | Chặn IDOR `ReservationService.cancelCustomerReservation` (`customer == null` trả `403`), ẩn PII trên public QR (`getPublicTableSession`), `qr_token` chống đoán bàn, không ghi đè `order.customer` | `GET /api/public/qr/session` yêu cầu `token` & ẩn PII; user khác/guest hủy đơn trả `403`; pass test | `Hoàn thành` |
| **VĐ-SEC-06** | File Upload | Kiểm tra extension allowlist + MIME + magic bytes + `ImageIO.read` (cấm SVG/HTML giả mạo) & whitelist `folder` trong `CloudinaryUploadService.java` | Upload `.svg` hoặc ảnh giả mạo trả `400`; `folder` ngoài whitelist bị chặn; pass test | `Hoàn thành` |
| **VĐ-SEC-07 (P1)** | Auth Hardening | Gỡ fallback so sánh plain-text password trong `PasswordUtils.java` | Mật khẩu plain-text không đăng nhập được, chỉ nhận BCrypt; pass test | `Hoàn thành` |
| **VĐ-DB-01** | Database Schema | Bổ sung DDL `ai_chat_config`, `ai_chat_usage_logs`, `qr_token`, `voucher_detached`, `dish_name_snapshot`, `reservations` & `payments` mới vào `database/savora_mysql_schema.sql` | Schema SQL đồng bộ đầy đủ với JPA Entities; pass test kiểm tra DDL | `Hoàn thành` |
| **VĐ-DB-02** & **P1-DEPOSIT** | Deposit, Pre-order & Refund | Đổi `Payment -> RestaurantOrder` thành `@ManyToOne` (`VĐ-DB-02`), thêm `DepositStatus`, `PaymentPurpose`, `PaymentStatus.FAILED`; làm Pre-order + cọc VIP/6+ khách/50% pre-order, trừ cọc lúc checkout & hoàn >= 2h / mất < 2h + UI Home/MyBookings/Waiter/Admin | Đa giao dịch `DEPOSIT`+`SETTLEMENT`+`REFUND` không lỗi constraint; trừ/hoàn cọc đúng quy tắc; pass test | `Hoàn thành` |
| **VĐ-DB-03** | Auth OTP Concurrency | Khóa dòng `findByEmailForUpdate` (`PESSIMISTIC_WRITE`) ở `AuthService`/`UserRepository` và bỏ `IllegalArgumentException`/`AppException` khỏi `noRollbackFor` của `sendPasswordResetOtp` | Lỗi SMTP rollback hoàn toàn OTP & cooldown; pass test tích hợp | `Hoàn thành` |
| **VĐ-DB-04** | Historical Integrity | Lưu `dish_name_snapshot` ở `OrderItem`; cấm xóa cứng bàn có lịch sử hóa đơn (`MAINTENANCE`) hoặc có booking đang chờ (`AdminPortalService.deleteTable`) | Đổi tên món không làm biến đổi hóa đơn cũ; xóa bàn lịch sử giữ nguyên hóa đơn; pass test | `Hoàn thành` |
| **P1-SCHED** | Operations Scheduler | Tạo `ReservationScheduler.java` (`@Scheduled` 60s): giữ bàn 60m trước giờ hẹn, tự `NO_SHOW` quá grace 15m (kèm mất cọc & hủy `PRE_ORDER`), tự `EXPIRED` voucher quá hạn | Scheduler đồng bộ chính xác bàn/đặt bàn/voucher theo thời gian; pass test | `Hoàn thành` |
| **VĐ-UI-02** | UI Mobile & Toast | Thêm nút `#mobile-nav-toggle` & drawer mobile `< 900px` (`header.html`, `global.css`, `api.js`); dời `.toast-notification` (`top: 94px`, `z-index: 2950` ở `home.css`) | Mobile mở được menu điều hướng; Toast hiển thị trên Chatbot; pass test | `Hoàn thành` |
| **VĐ-UI-04** | Admin Charts & Print | Sửa chart 7 ngày không dồn đơn cũ vào cột 1 & tách riêng `VietQR/VNPay`, `CARD`, `CASH` (`admin.js`); thêm lọc ngày + phân trang hóa đơn + voucher fields (`admin-dashboard.html`); ẩn `.admin-sidebar` trong `@media print` (`admin.css`) | Chart 7 ngày & thanh toán chính xác; Print Invoice ẩn sạch sidebar; pass test | `Hoàn thành` |

---

### 3.3 Nhóm P2 – Medium (UI/UX, Tối ưu N+1, DTO Validation, Reviews & Analytics — Giai đoạn 3)

| Mã | Module | Nội dung chính | Tiêu chí nghiệm thu (tóm tắt) | Trạng thái |
| :--- | :--- | :--- | :--- | :---: |
| **VĐ-UI-01** | Forgot Password UI | Sửa lỗi nút `#btn-fp-send-otp` kẹt chữ `"Sending OTP..."` khi quay lại Bước 1 (`forgot-password.js:273-294`) | Quay lại Bước 1 luôn hiện `"Send 6-Digit OTP Code"` | `Chờ duyệt` |
| **VĐ-BIZ-07** | Floor Map & Booking Edit | Lọc/đánh dấu sức chứa `adultCount + childCount` ở `getRealTimeTableAvailability`; sửa `findAllByTableFromDate` (`>= :fromDate`); cảnh báo trùng booking cùng giờ; hỗ trợ khách sửa booking | Bàn thiếu chỗ báo rõ lý do sức chứa; Staff xem được lịch đặt các ngày tới; khách sửa được lịch hợp lệ | `Chờ duyệt` |
| **VĐ-SEC-07 (P2)** | Auth & Account Security | OAuth2 kiểm tra `email_verified`; đồng nhất lỗi `401` chống dò email; bỏ mật khẩu mặc định `"123456"`; xác thực email khi đăng ký & API/UI đổi mật khẩu (`change-password`) | Login sai email/pass trả chung `401`; đăng ký xác thực email; user đổi được mật khẩu khi đang đăng nhập | `Chờ duyệt` |
| **VĐ-UI-03** | Chef KDS UI | Thêm CSS `.chef-alert-*` / `.btn-sm` trong `chef.css`; sửa `data-kpi-filter="PENDING"` + nút `All Active` ở `chef-kitchen.html`; áp dụng filter cho chế độ `Group by Table`; dừng polling khi ẩn tab | Kanban và Group by Table lọc đúng trạng thái; alert có màu rõ ràng | `Chờ duyệt` |
| **VĐ-UI-05** | Home, Auth & Profile UI | Gỡ mock deals/review cứng trên `view-home.html`; sửa bẫy `syncGuestCapacity` (`home.js`) + thêm loading/error state; dọn dead `auth.js` & selector thừa `qr-order.js`; hiện lỗi từng field + `aria-pressed` ở `login.html`/`register.html`; tách `customer/account/profile.html` kèm lịch sử đơn ăn & thanh toán; thay `prompt`/`alert` ở `my-reservations.html` | Khách chọn `8 Adults` lọc đúng bàn; khách xem được lịch sử hóa đơn & thanh toán; không còn dead code | `Chờ duyệt` |
| **VĐ-UI-06** | Waiter UI & Responsive | Đồng bộ `waiter-bill-modal` & cảnh báo làm mới VietQR khi order thay đổi; popup xác nhận xóa món `PENDING`; UI đổi/gỡ voucher cho Staff; bỏ hardcode STK ngân hàng cá nhân ra config/DB; bổ sung responsive `< 600px` & dark-mode badge contrast | Modal thu ngân cảnh báo khi QR lệch tổng tiền; hiển thị chuẩn ở `375px` & Dark Mode | `Chờ duyệt` |
| **VĐ-DB-05** | Performance / N+1 | Loại bỏ vòng lặp N+1 trong `AdminPortalService`, `QrOrderService`, `ReservationService`; dùng `@Transactional(readOnly = true)`; không ép `getSession(true)`/`INSERT` cho khách ẩn danh ở `UserActivityTrackingService` | Query count `O(1)` khi tải Dashboard Admin & Staff; guest ẩn danh không tạo session/log rác | `Chờ duyệt` |
| **VĐ-DB-06** | Schema Sync & Docs | Đồng bộ `@Index`/`nullable`/default JPA Entity với SQL; retry kiểm tra trùng mã `SAV-`/`ORD-SAV-`/`TXN-SAV-`; phân quyền theo `roleName` thay ID cứng; đồng nhất 1 nguồn seed data; cập nhật `README.md` & lưu ý DB cho Render | Schema JPA khớp SQL; hàm sinh mã chống trùng; `README.md` đúng Java 21 / Boot 4 | `Chờ duyệt` |
| **P2-DTO-API** | DTO Validation & Errors | Thay `Map<String, Object>` bằng `@Valid` Request DTO cho Profile, Admin CRUD, AI Settings; siết validation `PasGoReservationRequest` & `QrOrderSubmitRequest`; tách HTTP status chuẩn & SLF4J logger ở `GlobalExceptionHandler` | Input sai chuẩn trả `400/409` rõ field; không còn `printStackTrace()` | `Chờ duyệt` |
| **P2-REVIEW-CAT** | Dish Detail, Reviews & Categories | Bổ sung CRUD Danh mục (`Category`), xem chi tiết món + gallery ảnh (`DishImage`), đánh giá món ăn & chất lượng phục vụ (`Review`) sau khi thanh toán | Điểm đánh giá trên `/home` tính từ DB thật; khách gửi review cho đơn đã thanh toán | `Chờ duyệt` |
| **P2-ANALYTICS-TESTS** | Analytics & Test Coverage | Thống kê Top món bán chạy, tỷ lệ đặt bàn/hủy/No-Show ở Admin; bổ sung test tự động cho `ReservationService`, `AdminPortalService`, `CloudinaryUploadService` | Admin xem được Top món & tỷ lệ No-Show theo khoảng ngày; test pass 100% | `Chờ duyệt` |

---

### 3.4 Nhóm P3 – Low (Mở rộng & Tối ưu — Giai đoạn 4)

| Mã | Module | Nội dung chính | Tiêu chí nghiệm thu (tóm tắt) | Trạng thái |
| :--- | :--- | :--- | :--- | :---: |
| **P3-EXPORT** | Báo cáo | Xuất báo cáo doanh thu, đặt bàn, món bán chạy ra Excel (`.xlsx`) và PDF (`ReportExportService`) | Tải được file `.xlsx`/`.pdf` khớp số liệu dashboard | `Chờ duyệt` |
| **P3-INVENTORY** | Kho & Nguyên liệu | Quản lý nguyên liệu, định lượng theo món, trừ kho khi chế biến & tự chuyển `OUT_OF_STOCK` khi hết nguyên liệu | Nhập/xuất kho chính xác; hết nguyên liệu tự khóa món tương ứng | `Chờ duyệt` |
| **P3-TAKEAWAY-OAUTH** | Takeaway & Facebook | Hoàn thiện luồng đặt/thanh toán đơn Mang đi (`OrderType.TAKEAWAY`) và xác định phạm vi Facebook OAuth2 | Tạo, xử lý bếp và thanh toán đơn `TAKEAWAY` hoàn chỉnh | `Chờ duyệt` |
| **P3-RATELIMIT-WS** | Rate Limit & Real-time | Rate limiting cho `/login`, `/api/auth/login`, `/api/public/chatbot/ask`, `/api/public/contact/feedback`, `/api/public/qr/order`; nâng cấp WebSocket/STOMP thay polling `2.5s–3s` | Vượt ngưỡng trả `429 Too Many Requests`; bếp/thu ngân cập nhật realtime qua WebSocket | `Chờ duyệt` |

---

## 4. File đã sửa hoặc tạo mới

| Loại | Đường dẫn file | Mô tả thay đổi | Hạng mục | Trạng thái |
| :--- | :--- | :--- | :--- | :---: |
| Tạo mới | [PROJECT_AUDIT.md](./PROJECT_AUDIT.md) | Báo cáo kiểm toán toàn diện 13 mục | Audit ban đầu | Hoàn thành |
| Tạo mới | [PROJECT_PROGRESS.md](./PROJECT_PROGRESS.md) | Theo dõi tiến độ `P0 → P1 → P2 → P3` | Theo dõi | Hoàn thành |
| Tạo mới | [SecurityAuthorizationSupport.java](./src/main/java/vn/edu/fpt/savora/security/util/SecurityAuthorizationSupport.java) | Chuẩn hóa URI, resolve role, xoay session ID + sync `SecurityContext`, JSON error | VĐ-SEC-01/02 | Hoàn thành |
| Tạo mới | [SessionSecurityBridgeFilter.java](./src/main/java/vn/edu/fpt/savora/security/filter/SessionSecurityBridgeFilter.java) | Bridge session sang `SecurityContext` & thu hồi phiên `LOCKED`/`PENDING` realtime | VĐ-SEC-01/02 | Hoàn thành |
| Sửa | [SecurityConfig.java](./src/main/java/vn/edu/fpt/savora/config/SecurityConfig.java) | Bật CSRF (`XSRF-TOKEN`), cấu hình RBAC phân tách `ADMIN`/`STAFF`/`CHEF`/`CUSTOMER`, `CsrfCookieFilter`, sửa OAuth2 `locked` redirect | VĐ-SEC-01/02 | Hoàn thành |
| Sửa | [AuthInterceptor.java](./src/main/java/vn/edu/fpt/savora/security/interceptor/AuthInterceptor.java) | Bỏ suffix bypass `.css/.js/...`, khớp prefix không cần `/`, tách `STAFF` vs `CHEF` vs `/staff/profile` | VĐ-SEC-01/02 | Hoàn thành |
| Sửa | [AuthService.java](./src/main/java/vn/edu/fpt/savora/service/AuthService.java) | Thêm `getActiveUserIfValid(userId)` phục vụ kiểm tra trạng thái tài khoản realtime | VĐ-SEC-01 | Hoàn thành |
| Sửa | [AuthController.java](./src/main/java/vn/edu/fpt/savora/controller/auth/AuthController.java) | Đồng bộ `establishAuthenticatedSession`, check lock ở `/api/auth/me`, clear auth khi logout | VĐ-SEC-01 | Hoàn thành |
| Sửa | [AuthPageController.java](./src/main/java/vn/edu/fpt/savora/controller/auth/AuthPageController.java) | Đồng bộ `establishAuthenticatedSession` trên form `/login` và `/register` | VĐ-SEC-01 | Hoàn thành |
| Sửa | [api.js](./src/main/resources/static/assets/js/common/api.js) | Thêm `getCsrfToken()`, `getCsrfHeaders()`, tự gắn `X-XSRF-TOKEN`; thêm `escapeHtml()`, `safeMediaUrl()` | VĐ-SEC-01/03 | Hoàn thành |
| Sửa | [forgot-password.js](./src/main/resources/static/assets/js/public/forgot-password.js) | Đính kèm `X-XSRF-TOKEN` trong `callForgotApi` | VĐ-SEC-01 | Hoàn thành |
| Sửa | [admin.js](./src/main/resources/static/assets/js/admin/admin.js) | Gắn `X-XSRF-TOKEN` khi upload Cloudinary; escape HTML toàn bộ bảng/modal ở Admin Dashboard | VĐ-SEC-01/03 | Hoàn thành |
| Sửa | [qr-order.js](./src/main/resources/static/assets/js/public/qr-order.js) | Escape HTML & safe URL cho banner, giỏ hàng, tracker bếp và thẻ món QR | VĐ-SEC-03 | Hoàn thành |
| Sửa | [home.js](./src/main/resources/static/assets/js/public/home.js) | Escape HTML & safe URL cho lưới bàn, zone pills, menu, deals/voucher và modal xác nhận booking | VĐ-SEC-03 | Hoàn thành |
| Sửa | 9 HTML templates (`admin-dashboard.html`, `my-reservations.html`, `forgot-password.html`, `view-contact.html`, `view-home.html`, `qr-order.html`, `chef-kitchen.html`, `waiter-profile.html`, `waiter-tables.html`) | Cập nhật `/assets/js/common/api.js?v=4` | VĐ-SEC-01/03 | Hoàn thành |
| Sửa | [UserActivityTrackingService.java](./src/main/java/vn/edu/fpt/savora/service/UserActivityTrackingService.java) | Validate IP `X-Forwarded-For`/`X-Real-IP`, lọc allowlist `CF-IPCity`/`CF-IPCountry` & sanitize log text | VĐ-SEC-03 | Hoàn thành |
| Sửa | [RestaurantOrderRepository.java](./src/main/java/vn/edu/fpt/savora/repository/RestaurantOrderRepository.java) | Bổ sung `findAllByDiningTable_TableIdAndOrderTypeAndStatusIn` phục vụ kiểm tra đơn active trên bàn | VĐ-BIZ-01 | Hoàn thành |
| Sửa | [QrOrderService.java](./src/main/java/vn/edu/fpt/savora/service/QrOrderService.java) | Khóa bi quan `findByTableCodeForUpdate`/`findByIdForUpdate` mọi luồng ghi bàn, không nuốt exception tìm đơn khi ghi, dùng chung `createEmptyDineInOrder` | VĐ-BIZ-01 | Hoàn thành |
| Tạo mới | [AuthInterceptorSecurityTest.java](./src/test/java/vn/edu/fpt/savora/security/AuthInterceptorSecurityTest.java) | 4 integration test kiểm chứng RBAC, `/admin`/`/staff`/`/chef`, CSRF cookie/token, lock realtime | VĐ-SEC-01/02 | Hoàn thành |
| Tạo mới | [UserActivityTrackingServiceTest.java](./src/test/java/vn/edu/fpt/savora/service/UserActivityTrackingServiceTest.java) | 2 unit test kiểm chứng lọc header XSS `X-Forwarded-For` / `CF-IPCity` | VĐ-SEC-03 | Hoàn thành |
| Tạo mới | [QrOrderConcurrencyIntegrationTest.java](./src/test/java/vn/edu/fpt/savora/service/QrOrderConcurrencyIntegrationTest.java) | Integration test 10 luồng đồng thời trên H2/JPA chỉ sinh 1 đơn `OPEN` | VĐ-BIZ-01 | Hoàn thành |
| Sửa | [QrOrderServiceWalkInBookingTest.java](./src/test/java/vn/edu/fpt/savora/service/QrOrderServiceWalkInBookingTest.java) | Bổ sung mock `findByTableCodeForUpdate`, `decrementQuantityIfAvailable`, `findFirstByOrder_OrderIdAndPaymentPurposeOrderByPaidAtDesc`; cập nhật test Walk-in guard (`VĐ-BIZ-02`) | VĐ-BIZ-01/02/04 | Hoàn thành |
| Sửa | [PasswordUtils.java](./src/main/java/vn/edu/fpt/savora/security/util/PasswordUtils.java) | Bỏ plain-text fallback, chỉ chấp nhận hash BCrypt | VĐ-SEC-07(P1) | Hoàn thành |
| Sửa | [ErrorCode.java](./src/main/java/vn/edu/fpt/savora/exception/ErrorCode.java), [AppException.java](./src/main/java/vn/edu/fpt/savora/exception/AppException.java), [GlobalExceptionHandler.java](./src/main/java/vn/edu/fpt/savora/exception/GlobalExceptionHandler.java) | Bổ sung `FORBIDDEN`/`NOT_FOUND` và custom exception message trả JSON HTTP status chuẩn | VĐ-SEC-04/06 | Hoàn thành |
| Sửa | [UserRepository.java](./src/main/java/vn/edu/fpt/savora/repository/UserRepository.java), [AuthService.java](./src/main/java/vn/edu/fpt/savora/service/AuthService.java) | Khóa `PESSIMISTIC_WRITE` (`findByEmailForUpdate`) và tách `noRollbackFor = {ForgotPasswordException.class}` để rollback OTP khi SMTP lỗi | VĐ-DB-03 | Hoàn thành |
| Sửa | [CloudinaryUploadService.java](./src/main/java/vn/edu/fpt/savora/service/CloudinaryUploadService.java) | Kiểm tra extension + MIME + magic bytes + `ImageIO.read` & folder allowlist | VĐ-SEC-06 | Hoàn thành |
| Sửa | [DiningTable.java](./src/main/java/vn/edu/fpt/savora/entity/DiningTable.java), [QrOrderPageController.java](./src/main/java/vn/edu/fpt/savora/controller/customer/QrOrderPageController.java), [QrOrderApiController.java](./src/main/java/vn/edu/fpt/savora/controller/customer/QrOrderApiController.java), [QrOrderSubmitRequest.java](./src/main/java/vn/edu/fpt/savora/dto/request/QrOrderSubmitRequest.java), [QrTableSessionResponse.java](./src/main/java/vn/edu/fpt/savora/dto/response/QrTableSessionResponse.java), [StaffTableCardResponse.java](./src/main/java/vn/edu/fpt/savora/dto/response/StaffTableCardResponse.java), [qr-order.html](./src/main/resources/templates/public/qr/qr-order.html), [qr-order.js](./src/main/resources/static/assets/js/public/qr-order.js) | Cơ chế `qr_token` xác thực bàn QR, ẩn PII trên public session & ngăn chiếm `order.customer` | VĐ-SEC-04/P1-D | Hoàn thành |
| Sửa | [OrderItem.java](./src/main/java/vn/edu/fpt/savora/entity/OrderItem.java), [RestaurantOrder.java](./src/main/java/vn/edu/fpt/savora/entity/RestaurantOrder.java), [VoucherRepository.java](./src/main/java/vn/edu/fpt/savora/repository/VoucherRepository.java), [waiter.js](./src/main/resources/static/assets/js/staff/waiter.js) | Thêm `dish_name_snapshot`, `voucher_detached`, `decrementQuantityIfAvailable`, cập nhật UI Waiter chặn switch khi Walk-in có món & trừ tiền cọc lúc checkout | VĐ-BIZ-02/03/04, VĐ-DB-04, P1-D | Hoàn thành |
| Tạo mới / Sửa | [DepositStatus.java](./src/main/java/vn/edu/fpt/savora/enums/DepositStatus.java), [PaymentPurpose.java](./src/main/java/vn/edu/fpt/savora/enums/PaymentPurpose.java), [PaymentStatus.java](./src/main/java/vn/edu/fpt/savora/enums/PaymentStatus.java), [Payment.java](./src/main/java/vn/edu/fpt/savora/entity/Payment.java), [Reservation.java](./src/main/java/vn/edu/fpt/savora/entity/Reservation.java), [PaymentRepository.java](./src/main/java/vn/edu/fpt/savora/repository/PaymentRepository.java), [ReservationRepository.java](./src/main/java/vn/edu/fpt/savora/repository/ReservationRepository.java), [PasGoReservationRequest.java](./src/main/java/vn/edu/fpt/savora/dto/request/PasGoReservationRequest.java), [ReservationDetailResponse.java](./src/main/java/vn/edu/fpt/savora/dto/response/ReservationDetailResponse.java), [ReservationService.java](./src/main/java/vn/edu/fpt/savora/service/ReservationService.java), [ReservationScheduler.java](./src/main/java/vn/edu/fpt/savora/scheduler/ReservationScheduler.java), [view-home.html](./src/main/resources/templates/public/home/view-home.html), [my-reservations.html](./src/main/resources/templates/customer/reservation/my-reservations.html), [home.js](./src/main/resources/static/assets/js/public/home.js) | Cọc đặt bàn, Pre-order món, `@ManyToOne` thanh toán, hoàn/mất cọc >= 2h, scheduler 60m/15m/expired voucher, tính trùng lịch `LocalDateTime` | VĐ-BIZ-05/06, VĐ-DB-02, P1-DEPOSIT, P1-SCHED | Hoàn thành |
| Sửa | [AdminPortalService.java](./src/main/java/vn/edu/fpt/savora/service/AdminPortalService.java), [AdminApiController.java](./src/main/java/vn/edu/fpt/savora/controller/admin/AdminApiController.java), [admin-dashboard.html](./src/main/resources/templates/admin/dashboard/admin-dashboard.html), [admin.js](./src/main/resources/static/assets/js/admin/admin.js), [admin.css](./src/main/resources/static/assets/css/admin/admin.css), [database/savora_mysql_schema.sql](./database/savora_mysql_schema.sql) | Schema DDL AI/Order/Payment/Reservation; bảo vệ xóa bàn lịch sử; validate món/voucher/user; sửa chart 7 ngày + `CARD`, lọc ngày + phân trang hóa đơn, ẩn sidebar khi in | VĐ-DB-01/04, VĐ-BIZ-08, VĐ-UI-04 | Hoàn thành |
| Sửa | [header.html](./src/main/resources/templates/fragments/header.html), [global.css](./src/main/resources/static/assets/css/public/global.css), [home.css](./src/main/resources/static/assets/css/public/home.css), [api.js](./src/main/resources/static/assets/js/common/api.js) | Nút mở drawer menu mobile `< 900px` & chỉnh vị trí Toast không bị Chatbot che | VĐ-UI-02 | Hoàn thành |
| Tạo mới / Sửa (Tests P1) | `CloudinaryUploadServiceTest`, `AuthPasswordResetSecurityIntegrationTest`, `P1ASecurityIntegrationTest`, `ReservationServiceTest`, `P1BBusinessLogicIntegrationTest`, `P1CAdminAndSchemaTest`, `P1DDepositAndSchedulerIntegrationTest`, `P1EUiAndDashboardTest`, `AuthForgotPasswordServiceTest`, `QrOrderConcurrencyIntegrationTest` | Bộ unit & integration test bao phủ đầy đủ 16 hạng mục `P1-A → P1-E` | Toàn bộ P1 | Hoàn thành |

---

## 5. Kết quả kiểm thử (Sau khi hoàn tất toàn bộ nhóm `P0` + `P1`)

- **Môi trường:** Java `21.0.10`, Apache Maven `3.9.16`, Windows 11.
- **Kiểm tra cú pháp JavaScript:** `node --check` trên `api.js`, `home.js`, `qr-order.js`, `waiter.js`, `admin.js` → exit code `0`.
- **Lệnh build & test cuối cùng:** `mvn -f Mork_Project_Grop1/pom.xml clean test`
- **Kết quả tổng thể:** **`BUILD SUCCESS`** (`49.918 s`) — biên dịch `102` file chính + `19` file test (`0` lỗi compile).
- **Tổng kết Surefire:** **`Tests run: 58, Failures: 0, Errors: 0, Skipped: 0`**

| Test Suite | Số test | Kết quả | Thời gian | Phạm vi & Ghi chú |
| :--- | :---: | :---: | :---: | :--- |
| `ChatbotControllersTest` | 2 | Pass | 3.881 s | Standalone `MockMvc` (mock service) |
| `SavoraAiChatbotServiceTest` | 8 | Pass | 1.327 s | Unit test mock repo & `GeminiApiClient` |
| `ApiResponseTest` | 2 | Pass | 0.006 s | Unit test wrapper `ApiResponse` |
| `FeedbackControllersTest` | 2 | Pass | 0.419 s | Standalone `MockMvc` (mock service) |
| `FeedbackServiceTest` | 5 | Pass | 0.138 s | Unit test mock repo & email service |
| `P1EUiAndDashboardTest` | 1 | Pass | 11.63 s | `@SpringBootTest`: mobile drawer `/home`, admin date filter/pagination/voucher form & CSS |
| `SavoraIntegrationTest` | 2 | Pass | 2.027 s | `@SpringBootTest` (`/home` sticky header, chatbot & AI token) |
| `AuthInterceptorSecurityTest` | 4 | Pass | 2.385 s | `@SpringBootTest` + `springSecurity()` + `AuthInterceptor` (RBAC + CSRF + lock realtime) |
| `P1ASecurityIntegrationTest` | 2 | Pass | 2.042 s | `@SpringBootTest`: IDOR cancel (`403`), `qr_token` public QR, che PII & không chiếm `order.customer` |
| `AuthForgotPasswordServiceTest` | 5 | Pass | 1.377 s | Unit test OTP + khóa dòng `findByEmailForUpdate` |
| `AuthPasswordResetSecurityIntegrationTest` | 2 | Pass | 1.787 s | `@SpringBootTest`: reject plain-text password (`PasswordUtils`) & rollback OTP khi SMTP lỗi |
| `CloudinaryUploadServiceTest` | 3 | Pass | 0.420 s | Unit test chặn SVG/HTML/magic bytes sai/folder traversal; nhận PNG/JPG/WEBP thật |
| `P1BBusinessLogicIntegrationTest` | 2 | Pass | 2.108 s | `@SpringBootTest`: `voucher_detached`, `discount=0` không mất quota, atomic limit & state machine Bếp/Order/Bàn |
| `P1CAdminAndSchemaTest` | 3 | Pass | 1.657 s | `@SpringBootTest`: SQL DDL schema sync, `dish_name_snapshot`, bảo vệ xóa bàn, validation món/voucher/user |
| `P1DDepositAndSchedulerIntegrationTest` | 3 | Pass | 1.440 s | `@SpringBootTest`: VIP+pre-order deposit, nhiều `Payment` trên 1 đơn, trừ/hoàn cọc >= 2h/< 2h & Scheduler |
| `QrOrderConcurrencyIntegrationTest` | 1 | Pass | 1.325 s | `@SpringBootTest` (H2 `MODE=MySQL`): 10 luồng đồng thời `submitQrOrder` với `qr_token` |
| `QrOrderServiceWalkInBookingTest` | 7 | Pass | 0.584 s | Unit test rule `60m` Walk-in, chặn `SEAT_BOOKING` khi Walk-in có món, `MARK_NO_SHOW` |
| `ReservationServiceTest` | 2 | Pass | 0.009 s | Unit test overlap qua `00:00` bằng `LocalDateTime` & chặn hủy sau giờ bắt đầu |
| `UserActivityTrackingServiceTest` | 2 | Pass | 0.136 s | Unit test chặn header `X-Forwarded-For` / `CF-IPCity` chứa XSS |

---

## 6. Các vấn đề còn tồn tại & Khoảng trống kiểm thử

1. **Nhóm `P2 – Medium`, `P3 – Low`** ở Mục 3 vẫn ở trạng thái `Chờ duyệt`.
2. **`VĐ-SEC-05` (Config/Secrets):** Được giữ nguyên theo xác nhận người dùng tự kiểm soát.
3. **Khoảng trống kiểm thử còn lại:** Chưa chạy trên MySQL 8.0 thật (hiện integration test dùng H2 `MODE=MySQL`), chưa test tương tác trực tiếp trên trình duyệt thật (Playwright/Selenium), và chưa kiểm thử dịch vụ ngoài thật (Gmail SMTP, Google OAuth2 callback, Cloudinary API thật, Gemini live API, VietQR chuyển khoản thật).
4. **Git:** Đã hoàn tất chỉnh sửa toàn bộ nhóm P1 trong working tree nhánh `LongNT` và sẵn sàng để bạn kiểm tra / quyết định commit & push khi cần.
