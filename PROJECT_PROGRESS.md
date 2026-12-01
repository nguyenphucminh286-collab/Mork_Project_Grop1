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
| **VĐ-SEC-03** *(P0)* | Bổ sung `SavoraApp.escapeHtml` & `safeMediaUrl` trong `api.js`; escape toàn bộ dữ liệu động trong `.innerHTML` ở `qr-order.js`, `home.js`, `admin.js`; chuẩn hóa & chặn header HTML/XSS (`X-Forwarded-For`, `CF-IPCity`, `CF-IPCountry`) trong `UserActivityTrackingService.java` | `node --check` exit `0` trên 5 file JS; `UserActivityTrackingServiceTest` (`2/2` pass) | 2026-12-01 |
| **VĐ-BIZ-01** *(P0)* | Áp dụng khóa bi quan `PESSIMISTIC_WRITE` (`findByTableCodeForUpdate` / `findByIdForUpdate`) cho toàn bộ luồng ghi của `QrOrderService` (`submitQrOrder`, `updateTableStatusByWaiter`, `applyVoucherToTableOrder`, `checkoutTableOrder`, `removePendingOrderItem`, `markOrderItemServed`) & hợp nhất `createEmptyDineInOrder` | `QrOrderServiceWalkInBookingTest` (`7/7` pass) & `QrOrderConcurrencyIntegrationTest` (`1/1` pass với 10 luồng song song chỉ sinh 1 đơn `OPEN`) | 2026-12-01 |

---

## 2. Công việc đang thực hiện

- **Hoàn tất nhóm P0 đã duyệt** (`VĐ-SEC-01`, `VĐ-SEC-02`, `VĐ-SEC-03`, `VĐ-BIZ-01`; `VĐ-SEC-05` bỏ qua theo chỉ định người dùng).
- **Chờ duyệt phạm vi triển khai tiếp theo cho nhóm `P1 – High`.**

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
| **VĐ-BIZ-02** | Waiter / QR Flow | Chặn `SEAT_BOOKING` nuốt đơn Walk-in đã có món trong `QrOrderService.java:369-433` | Bàn đang có món Walk-in từ chối `SEAT_BOOKING` (`HTTP 400`); đơn rỗng món xử lý an toàn; có unit test | `Chờ duyệt` |
| **VĐ-BIZ-03** | Voucher Flow | Không tự áp lại voucher booking sau khi Waiter chủ động gỡ qua `/api/staff/tables/{code}/voucher` (`QrOrderService.java`) | Sau khi gỡ voucher, `GET /session`, Dashboard và `POST /checkout` giữ `discountAmount = 0`; có unit test | `Chờ duyệt` |
| **VĐ-BIZ-04** | Voucher Concurrency | Chỉ trừ `voucher.quantity` khi `discountAmount > 0` và cập nhật atomic/lock (`QrOrderService.java`, `ReservationService.java`) | Đơn giảm `0 VND` không làm giảm lượt voucher; hai checkout đồng thời trên voucher còn `1` lượt chỉ `1` đơn dùng được | `Chờ duyệt` |
| **VĐ-BIZ-05** | Reservation / Time | Chuyển phép tính khung giờ `+120m/+130m` sang `LocalDateTime` tránh tràn mốc `00:00` và xử lý đơn tồn từ hôm trước (`ReservationService.java`, `Reservation.java`) | Kiểm tra trùng lịch ca tối `21:00–23:30` và `CLEANING` `23:55` chính xác | `Chờ duyệt` |
| **VĐ-BIZ-06** | State Machine | Siết chuyển trạng thái `PENDING -> COOKING -> READY -> SERVED`, dùng `OrderStatus.SERVED`/`CLOSED`, cấm sửa đơn `PAID`/`CANCELLED`, cấm `SET_AVAILABLE` đè `activeOrder`, siết cửa sổ giờ `SEAT_BOOKING`/`MARK_NO_SHOW`/`cancel` | Mọi chuyển trạng thái trái quy trình trả `HTTP 400/409`; có unit test full state machine | `Chờ duyệt` |
| **VĐ-BIZ-08** | Waiter & Admin CRUD | Khóa bàn chống double checkout; tách create/update và validate chặt `saveDish`, `saveVoucher`, `saveTable`, `createStaffOrUser` (`QrOrderService`, `AdminPortalService`) | Sửa voucher không reset `quantity`/`dates`/`status`; giá âm hoặc trùng mã trả `400/409`; không tự sinh role rác | `Chờ duyệt` |
| **VĐ-SEC-04** | IDOR & QR Privacy | Chặn IDOR `ReservationService.cancelCustomerReservation` (`customer == null`), ẩn PII khách khác trên `GET /api/public/qr/session`, thêm `qrToken` bảo vệ QR bàn | `GET /api/public/qr/session` không lộ SĐT/booking khác; user khác hủy đơn trả `403` | `Chờ duyệt` |
| **VĐ-SEC-06** | File Upload | Kiểm tra extension allowlist + magic bytes / `ImageIO` (cấm SVG XSS) & khóa/allowlist `folder` trong `CloudinaryUploadService.java` | Upload `.svg` hoặc file giả mạo ảnh trả `400`; `folder` ngoài danh sách cho phép bị từ chối | `Chờ duyệt` |
| **VĐ-SEC-07 (P1)** | Auth Hardening | Gỡ fallback so sánh plaintext password trong `PasswordUtils.java:29` *(phần `changeSessionId()` đã hoàn thành trong `VĐ-SEC-01`)* | Mật khẩu không chuẩn BCrypt không đăng nhập được | `Chờ duyệt` |
| **VĐ-DB-01** | Database Schema | Bổ sung DDL `ai_chat_config` và `ai_chat_usage_logs` (kèm index) vào `database/savora_mysql_schema.sql` | Schema SQL tạo đủ `17/17` bảng khớp JPA Entities | `Chờ duyệt` |
| **VĐ-DB-02** & **P1-DEPOSIT** | Deposit, Pre-order & Refund | Bỏ `payments.order_id UNIQUE` (`Payment.java`, SQL); thêm `reservation_id`, `payment_purpose` (`DEPOSIT`/`SETTLEMENT`/`REFUND`), `deposit_amount`; làm luồng **Đặt món trước (Pre-order)**, **Tính & thanh toán tiền cọc**, **Trừ cọc vào hóa đơn cuối** và **Hoàn cọc theo mốc giờ hủy** | Booking có thể đặt cọc, pre-order, trừ đúng tiền cọc khi checkout hoặc hoàn cọc khi hủy đúng hạn; có unit/integration test | `Chờ duyệt` |
| **VĐ-DB-03** | Auth OTP Concurrency | Khóa dòng (`PESSIMISTIC_WRITE` / `@Version`) cho `otpFailedCountToday` / `otpCycleSendCount` và tách `noRollbackFor` khỏi lỗi SMTP trong `AuthService.java` | Lỗi SMTP không mất lượt resend và không lưu OTP rác; request đồng thời không lost update | `Chờ duyệt` |
| **VĐ-DB-04** | Historical Integrity | Cấm xóa cứng bàn/món đã có lịch sử (`INACTIVE`/`ARCHIVED`), bổ sung `dish_name_snapshot` cho `OrderItem`, kiểm tra FK `Review`/`DishImage`/`UserActivityLog` | Sửa tên món không đổi hóa đơn cũ; xóa bàn lịch sử không biến đơn thành `TAKEAWAY` | `Chờ duyệt` |
| **P1-SCHED** | Operations Scheduler | Tạo `ReservationScheduler.java` (`@Scheduled`): chuyển bàn trước giờ `-60m`, tự đánh dấu `NO_SHOW` quá grace period `15m`, tự cập nhật `VoucherStatus.EXPIRED` | Scheduler chạy đúng quy tắc thời gian và không đè đơn đã check-in/đang ăn; có test | `Chờ duyệt` |
| **VĐ-UI-02** | UI Mobile & Toast | Thêm nút/drawer điều hướng mobile `< 900px` ở `header.html` + `global.css`; dời `.toast-notification` không bị Chatbot che (`home.css`) | Viewport `375px` mở được đầy đủ menu; toast hiển thị rõ trên mọi màn | `Chờ duyệt` |
| **VĐ-UI-04** | Admin Charts & Print | Sửa biểu đồ 7 ngày trong `admin.js` (chỉ lấy `[today-6d, today]`, tách `CARD`, bỏ `UNPAID`); ẩn `.admin-sidebar` trong `@media print` (`admin.css`, `admin-dashboard.html`); bổ sung filter/phân trang thiếu | Chart 7 ngày khớp doanh thu thực tế; Print Invoice sạch, không dính sidebar | `Chờ duyệt` |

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
| Sửa | [QrOrderServiceWalkInBookingTest.java](./src/test/java/vn/edu/fpt/savora/service/QrOrderServiceWalkInBookingTest.java) | Bổ sung mock `findByTableCodeForUpdate` & `findByIdForUpdate` | VĐ-BIZ-01 | Hoàn thành |

---

## 5. Kết quả kiểm thử (Sau khi hoàn tất cụm P0 đã duyệt)

- **Môi trường:** Java `21.0.10`, Apache Maven `3.9.16`, Windows 11.
- **Kiểm tra cú pháp JavaScript:** `node --check` trên `api.js`, `qr-order.js`, `home.js`, `admin.js`, `forgot-password.js` → exit code `0`.
- **Lệnh build & test cuối cùng:** `mvn -f Mork_Project_Grop1/pom.xml clean test`
- **Kết quả tổng thể:** **`BUILD SUCCESS`** (`35.145 s`) — biên dịch `99` file chính + `11` file test (`0` lỗi compile).
- **Tổng kết Surefire:** **`Tests run: 40, Failures: 0, Errors: 0, Skipped: 0`**

| Test Suite | Số test | Kết quả | Thời gian | Phạm vi & Ghi chú |
| :--- | :---: | :---: | :---: | :--- |
| `ChatbotControllersTest` | 2 | Pass | 3.080 s | Standalone `MockMvc` (mock service) |
| `SavoraAiChatbotServiceTest` | 8 | Pass | 1.384 s | Unit test mock repo & `GeminiApiClient` |
| `ApiResponseTest` | 2 | Pass | 0.006 s | Unit test wrapper `ApiResponse` |
| `FeedbackControllersTest` | 2 | Pass | 0.403 s | Standalone `MockMvc` (mock service) |
| `FeedbackServiceTest` | 5 | Pass | 0.136 s | Unit test mock repo & email service |
| `SavoraIntegrationTest` | 2 | Pass | 10.56 s | `@SpringBootTest` trên H2 `MODE=MySQL` (`/home`, chatbot & AI token) |
| `AuthInterceptorSecurityTest` | 4 | Pass | 2.756 s | `@SpringBootTest` + `springSecurity()` + `AuthInterceptor` (RBAC + CSRF + lock realtime) |
| `AuthForgotPasswordServiceTest` | 5 | Pass | 1.248 s | Unit test OTP `90s`, `1` resend, Mode B lock ngày |
| `QrOrderConcurrencyIntegrationTest` | 1 | Pass | 1.908 s | `@SpringBootTest` (H2 `MODE=MySQL`): 10 luồng đồng thời `submitQrOrder` -> chỉ tạo 1 đơn `OPEN` với đủ 10 món |
| `QrOrderServiceWalkInBookingTest` | 7 | Pass | 0.373 s | Unit test rule `60m` Walk-in, tách Walk-in vs Booking, `MARK_NO_SHOW` |
| `UserActivityTrackingServiceTest` | 2 | Pass | 0.090 s | Unit test chặn header `X-Forwarded-For` / `CF-IPCity` chứa XSS |

---

## 6. Các vấn đề còn tồn tại & Khoảng trống kiểm thử

1. **Nhóm `P1 – High`, `P2 – Medium`, `P3 – Low`** ở Mục 3 vẫn ở trạng thái `Chờ duyệt`.
2. **`VĐ-SEC-05` (Config/Secrets):** Được giữ nguyên theo xác nhận người dùng tự kiểm soát.
3. **Khoảng trống kiểm thử còn lại:** Chưa chạy trên MySQL 8.0 thật (hiện integration test dùng H2 `MODE=MySQL`), chưa test trực tiếp trên trình duyệt thật (UI E2E / Selenium / Playwright), và chưa kiểm thử dịch vụ ngoài thật (Gmail SMTP, Google OAuth2 callback, Cloudinary upload, Gemini live API, VietQR chuyển khoản thật).
4. **Git:** Đã tổng hợp toàn bộ cụm P0 (`VĐ-SEC-01`, `VĐ-SEC-02`, `VĐ-SEC-03`, `VĐ-BIZ-01`) kèm báo cáo audit và file tiến độ để push lên nhánh `LongNT`.
