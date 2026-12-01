# BÁO CÁO ĐÁNH GIÁ TOÀN DIỆN DỰ ÁN — SAVORA RESTAURANT MANAGEMENT SYSTEM

- **Dự án:** Savora Fine Dining & Lounge (`vn.edu.fpt:savora-restaurant`, `2.0.0-SNAPSHOT`)
- **Repository:** `https://github.com/nguyenphucminh286-collab/Mork_Project_Grop1.git`
- **Trạng thái Git tại thời điểm audit:** Thư mục làm việc hiện đứng trên nhánh `LongNT` (`bac1a37`), đi trước `origin/main` (`4a18410`) 2 commit (`78683a6`, `bac1a37`). Nhánh `main` hiện chưa chứa phần Forgot Password OTP v2, chỉnh sửa voucher QR/VietQR mới nhất và chuẩn hóa copy vừa đẩy lên `LongNT`.
- **Công nghệ thực tế (theo `pom.xml` & config):** Java `21`, Spring Boot `4.1.2`, Spring Data JPA + Hibernate ORM `7.4.13.Final`, Spring Security + OAuth2 Client (Google), Thymeleaf SSR, MapStruct `1.6.3`, Lombok `1.18.46`, jBCrypt `0.4`, Cloudinary `1.39.0`, Jakarta Mail / Angus Mail, MySQL `8.0+` (local) / H2 `MODE=MySQL` (profile `render` & test), Vanilla HTML/CSS/JS.
- **Ngày đánh giá & Kiểm thử build:** `2026-12-01` (không chỉnh sửa source code, không commit/push).

---

## 1. Tổng quan kiến trúc project

### 1.1 Kiến trúc tổng thể & luồng xử lý
Dự án áp dụng kiến trúc **Monolithic Spring Boot MVC + REST Hybrid**:
- **Tầng Presentation (SSR + SPA-nhẹ):** `AuthPageController`, `PageController`, `CustomerPageController`, `QrOrderPageController`, `StaffPageController`, `AdminPageController` trả về `13` template Thymeleaf (`src/main/resources/templates/**`) kế thừa fragment `header.html` và `footer.html`. Phần lớn tương tác động được xử lý qua `fetch()` (`api.js`) gọi đến các `@RestController` trả về chuẩn bọc `ApiResponse<T>`.
- **Tầng Security & Routing:** `SecurityConfig.java` vô hiệu hóa CSRF (`L29`) và mở `.anyRequest().permitAll()` (`L30-33`), chỉ giữ filter OAuth2 login (Google) và `/logout`. Toàn bộ phân quyền dựa vào `HttpSession` thông qua `AuthInterceptor.java` (đăng ký trong `WebMvcConfig.java`), kết hợp cơ chế polling `2.5s–3s` ở Chef KDS (`chef.js`) và Waiter Portal (`waiter.js`), `3s` ở QR Order (`qr-order.js`).
- **Tầng Service & Persistence:** `10` service (`AuthService`, `ReservationService`, `QrOrderService`, `AdminPortalService`, `FeedbackService`, `SavoraAiChatbotService`, `GeminiApiClient`, `SavoraEmailService`, `CloudinaryUploadService`, `UserActivityTrackingService`) làm việc qua `15` Spring Data JPA Repository và `17` Entity (`12` Enum). Database chạy qua `hibernate.ddl-auto: update` (`application.yml:14`).

### 1.2 Sai lệch cấu hình, tài liệu & dấu vết sau merge
- **`README.md` (`L1-24`) lỗi thời nghiêm trọng:** Mô tả sai phiên bản (**Java 17 + Spring Boot 3.2.5**), đường dẫn config không tồn tại (`application.properties`, port `8083`), vẫn nhắc **Facebook OAuth2** (đã bị gỡ ở commit trước, chỉ còn Google trong `pom.xml`/`application-oauth2.yml`), package cũ `vn.edu.fpt.savora.model.*`, và các thư mục static cũ (`static/public/auth/login.html`). `MIGRATION_NOTES_VI.md` (`L1-22`) phản ánh sát hơn (`Java 21`, `Spring Boot 4.1.2`, `Thymeleaf`, port `8080`).
- **Thư mục `.gitkeep` rỗng & dead code hậu merge:** Tồn tại `14` file `.gitkeep` trong `controller/*` và `static/*`, cùng `auth.js` không còn template nào load, `OrderType.PRE_ORDER`/`TAKEAWAY`, `DishImage`, `Review`, `OrderStatus.CLOSED` chưa được nối luồng thực tế.
- **Lệch dữ liệu seed đa nguồn:** Dữ liệu mẫu bị phân mảnh với tên món, giá, mô tả bàn và ngưỡng voucher khác nhau giữa `database/savora_mysql_schema.sql` (`7` món), `SavoraDatabaseSeeder.java` (`8` món), `database/migrate_seed_to_english.sql`, `view-home.html` (hardcode Deal tĩnh), và `UserActivityTrackingService.ensureSeededIfEmpty()`.

---

## 2. Danh sách chức năng đã hoàn thiện

1. **Đăng nhập Email/Password, Đăng xuất & Google OAuth2 (cơ bản):** `AuthPageController`, `AuthController`, `AuthService.login`, `AuthService.loginWithOAuth2`, `SecurityConfig` xử lý đăng nhập BCrypt (`PasswordUtils`), tự tạo tài khoản `CUSTOMER` khi login Google lần đầu, chặn tài khoản `LOCKED`/`PENDING` kể cả trong phiên đang mở (`AuthInterceptor:55-68`), điều hướng theo role (`ADMIN` -> `/admin/dashboard`, `STAFF` -> `/staff/tables`, `CHEF` -> `/staff/kitchen`, `CUSTOMER` -> `/home`).
2. **Quên mật khẩu qua Email OTP (trên nhánh `LongNT`):** `AuthService` (`L210-554`), `EmailVerificationRepository`, `SavoraEmailService.sendPasswordResetOtpEmail`, `forgot-password.html`, `forgot-password.js` hoàn thiện luồng 3 bước: OTP 6 số (`SecureRandom`), hiệu lực `90s`, cooldown `20s`, tối đa `1` resend / chu kỳ `15` phút, chính sách Mode B (sai 3 lần cảnh báo đỏ + hủy OTP hiện tại, sai >3 lần khóa đổi mật khẩu hết ngày đến `00:00` ngày mai mà vẫn cho đăng nhập thường), có `5/5` unit test pass (`AuthForgotPasswordServiceTest`). *(Lưu ý: chưa merge vào `main`).*
3. **Xem thực đơn công khai, tìm kiếm & lọc theo danh mục:** `CustomerReservationApiController.getPublicMenu`, `ReservationService.getAvailableDishesFromDb`, `view-home.html`, `home.js` tải món `AVAILABLE`, lọc theo category, tìm kiếm keyword, hiển thị nhãn `★ SIGNATURE`, giá khuyến mãi và `%` giảm giá.
4. **Kiểm tra bàn trống theo khung giờ & Đặt bàn trực tuyến (không cọc):** `ReservationService.getRealTimeTableAvailability` (`L123-243`) & `createPasGoReservation` (`L275-415`) kiểm tra trùng khung `120` phút + `10` phút dọn bàn (`130` phút), khóa dòng `PESSIMISTIC_WRITE` theo `tableId` khi tạo đơn (`DiningTableRepository.findByIdForUpdate`), chọn khu vực/bàn, số người lớn/trẻ em, dịp kỷ niệm, ghi chú, áp dụng mã voucher vào booking.
5. **Gọi món tại bàn qua Table QR (Dine-in & đồng bộ Bếp/Thu ngân):** `QrOrderPageController`, `QrOrderApiController`, `QrOrderService`, `qr-order.html`, `qr-order.js` hiển thị menu theo bàn `/qr/table/{tableCode}`, gắn tự động voucher của booking (không cho khách vãng lai/QR tự đổi voucher), hiển thị nhắc giá trị món cần gọi thêm để đạt `minOrderValue`, đẩy món vào `restaurant_orders` + `order_items` (`PENDING`), tự chuyển bàn sang `OCCUPIED` và đồng bộ lên màn Staff & Chef.
6. **Phòng bếp KDS (Chef Kitchen Display System):** `chef-kitchen.html`, `chef.js`, `StaffTableApiController` (`/api/staff/kitchen/items*`), `QrOrderService` (`L646-712`) hiển thị queue theo Kanban (`PENDING` -> `COOKING` -> `READY`) hoặc nhóm theo bàn, đồng hồ nấu/chuẩn bị, batch bắt đầu nấu (`batchStartCooking`), lịch sử món `SERVED` trong ngày, polling `2.5s`.
7. **Nghiệp vụ phục vụ & Thu ngân (Waiter Floor & Checkout Portal):** `waiter-tables.html`, `waiter.js`, `QrOrderService` hỗ trợ xem sơ đồ bàn realtime, quy tắc khóa Walk-in trước giờ đặt `< 60` phút (`evaluateWalkInEligibility`, có `7/7` unit test pass trong `QrOrderServiceWalkInBookingTest`), Check-in booking (`SEAT_BOOKING`), nhận khách vãng lai (`SEAT_WALKIN`), đánh dấu `MARK_NO_SHOW`, hủy ghế trống (`CANCEL_SEATING`), phục vụ món `READY -> SERVED`, xóa món `PENDING`, tính tiền + tạo mã VietQR + giữ cache mã QR đã tạo, xuất hóa đơn in, thanh toán (`CASH`/`BANK_TRANSFER`), ghi `payments`, trừ `voucher.quantity`, chuyển bàn sang `CLEANING` rồi mở `AVAILABLE`.
8. **Liên hệ, Góp ý & Tra cứu phản hồi qua Gmail SMTP:** `PublicFeedbackApiController`, `AdminApiController` (`/feedback*`), `FeedbackService`, `SavoraEmailService`, `view-contact.html`, `admin-dashboard.html` hỗ trợ gửi feedback sinh mã `FB-...`, gửi mail HTML xác nhận tự động, tra cứu theo mã + email, Admin trả lời trực tiếp gửi Gmail SMTP (đã có `7/7` test controller+service pass).
9. **Chatbot AI Savora & Guardrail chống lạc đề:** `PublicChatbotApiController`, `AdminAiApiController`, `SavoraAiChatbotService`, `GeminiApiClient`, `chatbot.js` hỗ trợ chat Gemini kèm rule-based DB fallback (menu, bàn trống, voucher, đặt bàn, liên hệ), chặn câu hỏi ngoài phạm vi Savora (Anh/Việt), cấu hình token DB + test kết nối + log token usage (đã có `10/10` test + integration pass).
10. **Quản trị cơ bản & Theo dõi truy cập trong Admin Dashboard:** `AdminPortalService`, `admin-dashboard.html`, `admin.js` quản lý CRUD cơ bản cho Món ăn (có upload Cloudinary + soft-delete `HIDDEN` khi đã có hóa đơn), Bàn ăn, Voucher, Tài khoản (khóa/mở/xóa unlink lịch sử), xem Hóa đơn/Đặt bàn/Activity Log.

---

## 3. Danh sách chức năng chưa hoàn thiện

| Chức năng | Phần đã có | Phần thiếu / lỗi / chưa đồng bộ | Trạng thái |
| :--- | :--- | :--- | :--- |
| **Quản lý thông tin cá nhân** | Cập nhật `firstName`, `lastName`, `phone`, `address`, `gender` tại `/customer/profile` & `/staff/profile` (`CustomerReservationApiController:83-119`, `StaffTableApiController:124-160`). | Không cho đổi mật khẩu, không đổi avatar, không cập nhật `session["authUser"]`, dùng chung template `waiter-profile.html` nên Khách hàng/Admin/Chef bị tiêu đề `"Staff Profile — Savora Waiter Portal"` và mất footer/chatbot; phone không validate regex. | **Hoàn thiện một phần** |
| **Kiểm tra bàn trống & chọn số khách** | API `/api/public/pasgo/tables` & Floor Map (`view-home.html`, `home.js`). | Backend `ReservationService.getRealTimeTableAvailability` (`L123-142`) bỏ qua tham số `adultCount`/`childCount`; frontend `home.js:80-108` (`syncGuestCapacity`) khóa dropdown số khách theo sức chứa bàn đầu tiên đang auto-select (`2` chỗ), khiến khách đi `8` người bị bẫy UI. | **Hoàn thiện một phần** |
| **Quản lý đặt bàn (Khách & Admin)** | Khách đặt bàn, xem danh sách `/customer/reservations`, hủy đơn `PENDING`/`CONFIRMED`; Admin xem bảng danh sách. | Khách **không thể sửa** ngày/giờ/số người/bàn/voucher; `my-reservations.html:108,120` dùng `window.prompt`/`alert`; Admin tab Reservations hoàn toàn read-only và thiếu filter `NO_SHOW`; `ReservationRepository.findAllByTableFromDate` dùng `=` thay vì `>=` khiến Staff mất lịch đặt bàn các ngày tới. | **Hoàn thiện một phần** |
| **Quản lý Voucher & Khuyến mãi** | Tạo/sửa cơ bản ở Admin, áp dụng khi đặt bàn và checkout bàn; `StaffTableApiController:80` có API gắn/gỡ voucher. | Form Admin (`admin-dashboard.html:433-463`) thiếu `quantity`, `startDate`, `endDate`, `status`; `AdminPortalService.saveVoucher` (`L418-422`) reset cứng các trường này mỗi lần sửa; Staff UI thiếu nút đổi/gỡ voucher trực tiếp; gỡ voucher của booking bị `QrOrderService` tự áp lại ngầm (`L587-590, 1100-1105`). | **Hoàn thiện một phần** |
| **Quản lý Thực đơn & Danh mục** | CRUD món ăn, toggle `AVAILABLE`/`OUT_OF_STOCK`, soft-delete `HIDDEN`, upload ảnh Cloudinary. | Chưa có CRUD Danh mục (`Category`); bảng Menu Admin thiếu tìm kiếm/lọc/phân trang; không validate `price <= 0` hoặc `discountPrice >= price`; upload không kiểm tra magic-bytes và để lọt SVG XSS. | **Hoàn thiện một phần** |
| **Quản lý Hóa đơn & Thanh toán** | Chốt bill tại bàn (`CASH`/`BANK_TRANSFER`), tạo VietQR động (hardcode MB Bank cá nhân), ghi `Payment`. | `OrderStatus.SERVED` và `OrderStatus.CLOSED` không bao giờ được gán; `taxAmount` luôn `0`; không có tách bill / thanh toán nhiều lần / VNPay / Momo thực tế; `admin-dashboard.html:169-175` thiếu filter `SERVED`, `CANCELLED`. | **Hoàn thiện một phần** |
| **Dashboard Thống kê & Báo cáo** | KPI doanh thu tổng/hôm nay, số đơn/bàn/user, biểu đồ 7 ngày và tỷ trọng thanh toán bằng JS (`admin.js:145-195`). | Biểu đồ 7 ngày cộng dồn toàn bộ hóa đơn cũ >6 ngày vào cột ngày đầu tiên (`admin.js:173-177`); gộp nhầm `CARD`/`UNPAID` vào `Cash Payment` (`admin.js:179-183`); không có lọc khoảng thời gian, thống kê món bán chạy, tỷ lệ hủy/no-show. | **Hoàn thiện một phần** |
| **Quản lý Tài khoản & Phân quyền** | Tạo user, khóa/mở khóa, xóa user (unlink FK lịch sử). | Không có sửa thông tin/đổi role/reset password user; mật khẩu mặc định `123456`; `AuthInterceptor` không tách quyền Waiter vs Chef và bỏ lọt route `/admin`, `/staff`, `/chef`. | **Hoàn thiện một phần** |
| **Tính năng Forgot Password OTP & Copy mới nhất** | Đã triển khai & test xong trên nhánh `LongNT` (`bac1a37`). | Chưa merge lên `main` (`4a18410`); vẫn còn lỗi JS nút `"Sending OTP..."` bị kẹt khi đổi email (`forgot-password.js:276`). | **Hoàn thiện một phần** |

---

## 4. Danh sách chức năng chưa có

1. **Đăng nhập Facebook OAuth2:** Không có provider Facebook trong `application-oauth2.yml`, `SecurityConfig` và UI `login.html` (chỉ còn mô tả lỗi thời trong `README.md`).
2. **Xác thực Email khi Đăng ký & Đổi mật khẩu khi đã đăng nhập:** `AuthService.register` kích hoạt thẳng `UserStatus.ACTIVE` không qua OTP; không có màn hình hay API `change-password` cho user đang đăng nhập.
3. **Xem chi tiết món ăn & thư viện nhiều ảnh:** Chỉ có thẻ card tóm tắt trên menu; entity `DishImage.java` chưa có repository, service hay popup/trang chi tiết món ăn.
4. **Đặt món trước khi đến nhà hàng (Pre-order):** `OrderType.PRE_ORDER` tồn tại trong enum nhưng `PasGoReservationRequest`, form đặt bàn `view-home.html` và `SEAT_BOOKING` không hỗ trợ chọn món trước hay trừ tồn kho/báo hết món đặt trước.
5. **Đặt cọc giữ bàn, Thanh toán tiền cọc, Hoàn tiền & Trừ cọc vào hóa đơn cuối:** Không có trường `deposit_amount`, chính sách hoàn tiền theo mốc thời gian hủy, cổng thanh toán cọc hay khấu trừ cọc khi `checkoutTableOrder`; `PaymentStatus.REFUNDED` hoàn toàn chưa triển khai.
6. **Chính sách & luồng Đánh giá món ăn / chất lượng phục vụ:** Entity `Review.java` tồn tại cùng `2` dòng seed trong `savora_mysql_schema.sql:448-451`, nhưng chưa có `ReviewRepository`, API hay giao diện khách hàng đánh giá sau thanh toán (`view-home.html:34` hardcode `★ 4.9 / 5.0 (128 Verified Reviews)`).
7. **Lịch sử đơn đặt món & thanh toán phía khách hàng:** Khách hàng chỉ xem được danh sách đặt bàn (`/customer/reservations`), chưa xem được lịch sử hóa đơn/chi tiết món đã dùng/thanh toán của mình.
8. **Quản lý Nguyên liệu & Kho hàng (Inventory / Recipes / Stock):** Chưa có bảng, entity hay màn hình nào theo dõi định lượng nguyên liệu, nhập/xuất kho hay tự động khóa món khi hết nguyên liệu.
9. **Thống kê nâng cao & Xuất báo cáo Excel / PDF:** Chưa có báo cáo món bán chạy (Top dishes), tỷ lệ đặt bàn thành công / hủy / No-Show theo khoảng ngày, cũng như tính năng xuất file `.xlsx` (Apache POI) hay `.pdf` (ngoài `window.print()` in từng tờ hóa đơn).
10. **Tác vụ nền tự động (`@Scheduled`):** Dù `SavoraApplication.java:15` bật `@EnableScheduling`, hệ thống chưa có job nào tự quét chuyển trạng thái bàn `RESERVED` khi tới khung giờ `-60` phút, tự đánh dấu `NO_SHOW` khi quá `15` phút hold (`view-home.html:180`), hay hết hạn `PENDING` / `VoucherStatus.EXPIRED`.
11. **Rate Limiting & Bảo vệ chống brute-force / spam API:** Chưa có rate limit cho `/login`, `/api/auth/login`, `/api/public/chatbot/ask`, `/api/public/contact/feedback`, `/api/public/qr/order` (ngoài rule cooldown/daily lock trên `forgot-password`).
12. **Quản lý Takeaway (Mang đi):** Enum `OrderType.TAKEAWAY` và trigger DB đã khai báo nhưng chưa có controller, service hay UI nào tạo/thu tiền đơn mang đi.

---

## 5. Danh sách lỗi logic nghiệp vụ

### VĐ-BIZ-01: Race condition tạo nhiều `RestaurantOrder` `OPEN` trùng lặp trên cùng 1 bàn khi đặt QR/Staff đồng thời
- **File path & dòng code:** `QrOrderService.java:148-257` (`submitQrOrder`), `:714-724` (`findActiveOrderSafely`), `DiningTableRepository.java:25-27` (`findByTableCodeForUpdate` chưa dùng).
- **Nguyên nhân:** `submitQrOrder` truy vấn `diningTableRepository.findByTableCodeIgnoreCase(code)` (`L150`) **không dùng row lock** (`PESSIMISTIC_WRITE`), sau đó gọi `findActiveOrderSafely` (`L161`) và `saveAndFlush(order)` (`L217`).
- **Hậu quả:** Hai khách tại bàn (hoặc khách + Waiter) bấm gửi món gần như cùng lúc cùng thấy `order == null`, vượt qua `evaluateWalkInEligibility` và tạo ra **2 đơn `OPEN` song song** trên cùng 1 bàn. `findActiveOrderSafely` chỉ lấy bản ghi mới nhất, khiến đơn kia bị "mồ côi" (vẫn nhảy lên Chef KDS nhưng không nằm trong hóa đơn thanh toán -> **thất thoát tiền**).
- **Cách tái hiện:** Trên một bàn `AVAILABLE`, gửi 2 request `POST /api/public/qr/order` đồng thời cho cùng `tableCode`; kiểm tra bảng `restaurant_orders` sẽ thấy 2 dòng `status = 'OPEN'`.
- **Giải pháp đề xuất:** Dùng `diningTableRepository.findByTableCodeForUpdate(code)` (`DiningTableRepository:27`) ở đầu các hàm ghi trong `QrOrderService` (`submitQrOrder`, `updateTableStatusByWaiter`, `applyVoucherToTableOrder`, `checkoutTableOrder`), kết hợp kiểm tra/khóa đơn active trước khi tạo mới.
- **Mức độ ưu tiên:** **P0 – Critical**
- **Tiêu chí nghiệm thu:** Khi 10 request `submitQrOrder` bắn đồng thời vào 1 bàn trống, DB chỉ tạo đúng `1` `RestaurantOrder` ở trạng thái `OPEN`, gộp đủ toàn bộ `OrderItem` vào đơn đó.

### VĐ-BIZ-02: `SEAT_BOOKING` nuốt (hijack) đơn Walk-in đang ăn dở sang cho khách đặt bàn trước
- **File path & dòng code:** `QrOrderService.java:369-433` (`case "SEAT_BOOKING"`).
- **Nguyên nhân:** Đoạn guard `L394-405` chỉ chặn khi `activeOrder.getReservation() != null` (tức đổi từ *booking này sang booking khác*). Nếu bàn đang có `activeOrder` của khách **Walk-in** (`activeOrder.getReservation() == null` và đã có món `billableItems`), điều kiện ở `L394` bị bỏ qua và `L420-431` gắn thẳng `target` booking + voucher của booking vào đơn Walk-in cũ.
- **Hậu quả:** Nhân viên bấm "Serve This Booking" trên bàn đang có khách vãng lai ăn dở sẽ làm lẫn món, lẫn chủ sở hữu và tự động áp sai voucher đặt bàn vào bill khách vãng lai.
- **Cách tái hiện:** Bàn `T1-B01` mở Walk-in (`SEAT_WALKIN`) và gọi món, sau đó gọi `POST /api/staff/tables/T1-B01/status` với `action=SEAT_BOOKING` và `reservationId` của 1 booking hôm nay trên `T1-B01`.
- **Giải pháp đề xuất:** Tại `SEAT_BOOKING`, chặn nếu `activeOrder != null && activeOrder.getReservation() == null && !findBillableItems(activeOrder.getOrderId()).isEmpty()`; nếu rỗng món thì hủy đơn rỗng cũ trước khi mở đơn mới cho booking.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Hệ thống từ chối `SEAT_BOOKING` khi bàn đang có món của khách Walk-in (`HTTP 400`), yêu cầu checkout hoặc hủy món `PENDING` trước.

### VĐ-BIZ-03: Gỡ voucher khỏi bàn đang phục vụ bị hệ thống tự áp lại ngầm khi render và checkout
- **File path & dòng code:** `QrOrderService.java:89-94`, `:516-518`, `:587-590`, `:1100-1113`.
- **Nguyên nhân:** Khi Waiter gỡ voucher (`applyVoucherToTableOrder(tableCode, null)` tại `L517`), `activeOrder.voucher` thành `null`, nhưng `activeOrder.reservation` vẫn giữ `linkedRes.getVoucher()`. Sau đó `buildSessionResponse` (`L1101-1105`), `getAllTablesForStaffDashboard` (`L89-90`) và `checkoutTableOrder` (`L587-589` khi `updateVoucher == false`) thấy `activeOrder.getVoucher() == null` liền tự fallback lấy lại `linkedRes.getVoucher()`.
- **Hậu quả:** Nhân viên không thể gỡ voucher đã gắn trên reservation khi khách đổi ý hoặc không đủ điều kiện áp dụng; số tiền hiển thị và số tiền thu bị tự động giảm ngoài ý muốn.
- **Cách tái hiện:** Check-in 1 booking có voucher `WELCOME50`, gọi món, gọi `POST /api/staff/tables/{code}/voucher` với `voucherCode: ""`, sau đó gọi lại `GET /session` hoặc `POST /checkout` không kèm key `voucherCode`.
- **Giải pháp đề xuất:** Phân biệt rõ trạng thái "chưa từng đồng bộ voucher từ reservation" vs "đã bị nhân viên chủ động gỡ" (thêm boolean `voucherDetached` hoặc chỉ copy voucher 1 lần tại `SEAT_BOOKING` / tạo đơn đầu tiên, không fallback lại ở `buildSessionResponse` và `checkoutTableOrder`).
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Sau khi gỡ voucher qua API `/voucher`, `GET /session`, Dashboard Staff và `POST /checkout` giữ `appliedVoucherCode = null` và `discountAmount = 0`.

### VĐ-BIZ-04: Trừ số lượng voucher ngay cả khi đơn giảm `0 VND` và nguy cơ âm/tranh chấp voucher giữa các bàn
- **File path & dòng code:** `QrOrderService.java:623-627` (`checkoutTableOrder`), `ReservationService.java:366-377`.
- **Nguyên nhân:** `checkoutTableOrder` (`L624`) kiểm tra `usedVoucher != null && usedVoucher.getQuantity() > 0` để trừ `quantity - 1` nhưng không kiểm tra `activeOrder.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0`, cũng không khóa dòng `Voucher`. Đồng thời `ReservationService` không giữ/giảm `quantity` khi đặt bàn.
- **Hậu quả:** Nếu khách gọi dưới `minOrderValue` (sau khi xóa bớt món `PENDING`) nên được giảm `0 VND`, voucher vẫn bị trừ mất `1` lượt; hai quầy checkout cùng lúc gây lost update `quantity`; hoặc khách đặt bàn trước có `VIPPARTY20` nhưng đến tối hết `quantity` vì khách khác dùng hết trước.
- **Cách tái hiện:** Đặt booking gắn `VIPPARTY20` (`minOrderValue = 1,000,000`), gọi 1 món `149,000 VND`, `SERVED`, rồi checkout -> `discountAmount = 0` nhưng `vouchers.quantity` giảm từ `30` xuống `29`.
- **Giải pháp đề xuất:** Chỉ trừ `quantity` khi `discountAmount > 0` bằng query atomic (`UPDATE Voucher v SET v.quantity = v.quantity - 1 WHERE v.voucherId = :id AND v.quantity > 0`) hoặc khóa `PESSIMISTIC_WRITE` trên `Voucher`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Checkout đơn có `discountAmount == 0` không làm giảm `vouchers.quantity`; hai checkout đồng thời trên voucher còn `1` lượt chỉ có 1 đơn áp thành công.

### VĐ-BIZ-05: Lỗi tràn mốc nửa đêm (`00:00`) khi tính `LocalTime.plusMinutes(...)` & đơn tồn từ hôm trước
- **File path & dòng code:** `ReservationService.java:167, 187-197, 216-226, 248-269, 315, 328-336, 350-358`, `Reservation.java:116-133`.
- **Nguyên nhân:** Các phép cộng `+120` phút / `+130` phút dùng `LocalTime` thuần (chỉ lưu giờ-phút-giây không kèm `LocalDate`). Mọi bàn `OCCUPIED` từ `21:51` trở đi cộng `130` phút sẽ quay vòng về `00:01` sáng; hoặc `CLEANING` lúc `23:55` cộng `10` phút ra `00:05`. Ngoài ra `resolveCurrentOccupiedStartTime` (`L255-268`) bỏ qua đơn mở từ hôm trước (`!createdAt.toLocalDate().equals(today)`) và fallback về `nowTime`.
- **Hậu quả:** Điều kiện `targetTime.isBefore(occupiedFreeAt)` bị sai đảo ngược; bàn đang `OCCUPIED` muộn buổi tối hoặc kẹt đơn cũ vẫn bị báo trống / sai khung giờ.
- **Cách tái hiện:** Cho 1 bàn `OCCUPIED` lúc `22:10` trong ngày (hoặc test vào lúc `23:55`), gọi `GET /api/public/pasgo/tables?date=today&time=21:00`.
- **Giải pháp đề xuất:** Chuyển toàn bộ phép tính khoảng thời gian sang `LocalDateTime` (`LocalDate.atTime(...)`), tính giao khoảng thời gian theo mốc thời gian đầy đủ thay vì `LocalTime` đơn lẻ.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Phép kiểm tra trùng lịch hoạt động chính xác với các ca ăn từ `21:00–23:30` hoặc `CLEANING` sát `23:55`.

### VĐ-BIZ-06: Sai lệch chuyển trạng thái `Table`, `Reservation`, `Order` và `OrderItem`
- **File path & dòng code:** `QrOrderService.java:288-302` (`markOrderItemServed`), `:345-347, 464-467, 483-487`, `:385-392` (`SEAT_BOOKING`), `:434-458` (`MARK_NO_SHOW`), `:496, 920-928` (`SET_AVAILABLE`), `:616-637` (`checkoutTableOrder`), `:663-688` (`updateKitchenItemStatusByChef`), `ReservationService.java:438-441`.
- **Nguyên nhân:**
  1. `updateKitchenItemStatusByChef` (`L663-688`) không kiểm tra trạng thái hiện tại của `OrderItem` và `RestaurantOrder`: cho phép Chef đảo ngược món đã `SERVED` về `COOKING`/`READY`, nhảy cóc `PENDING` -> `READY` (bỏ sót chuyển `order.status` từ `OPEN` -> `PREPARING` ở `L682`), và sửa món trên đơn `PAID`/`CANCELLED`.
  2. `markOrderItemServed` (`L288-302`) không chuyển `RestaurantOrder.status` sang `SERVED` khi tất cả món đã phục vụ; `checkoutTableOrder` không bao giờ dùng `OrderStatus.CLOSED`.
  3. `SET_AVAILABLE` (`L496, 920-928`) ghi đè `table.status` thành `AVAILABLE`/`RESERVED` ngay cả khi bàn đang có `activeOrder` mở.
  4. `MARK_NO_SHOW` (`L434-458, 1064`) cho phép Waiter đánh dấu No-Show bất kỳ lúc nào trong ngày (kể cả **trước giờ hẹn nhiều tiếng**); ngược lại khách hàng cũng được tự `cancel` sau khi đã quá giờ hẹn (`ReservationService:438-441`); `SEAT_BOOKING` cho phép check-in booking `21:00` vào lúc `10:30` sáng.
  5. `CANCEL_SEATING`/`CLOSE_TO_CLEANING` (`L465, 484`) đẩy ngược booking từ `SEATED` quay lại `CONFIRMED` dù khách đã check-in ngồi bàn rồi rời đi khi chưa gọi món.
- **Hậu quả:** Dữ liệu trạng thái giữa Bếp, Phục vụ và Khách hàng dễ lệch pha (Chef sửa món đã trả bàn; Staff bấm nhầm No-Show trước giờ khách tới; bàn có hóa đơn đang mở lại báo `AVAILABLE` trong DB).
- **Cách tái hiện:** Gửi `POST /api/staff/kitchen/items/{id}/status` với `status="COOKING"` cho `OrderItem` đã `SERVED`; hoặc gửi `POST /api/staff/tables/{code}/status` với `action="SET_AVAILABLE"` khi bàn có `activeOrder`.
- **Giải pháp đề xuất:** Ràng buộc state machine chặt ở Service: chỉ cho `PENDING -> COOKING -> READY -> SERVED`; cấm sửa item thuộc đơn `PAID`/`CANCELLED`; cấm `SET_AVAILABLE` khi `activeOrder != null`; chỉ cho `MARK_NO_SHOW` sau `reservationTime + graceMinutes` (ví dụ 15 phút); chỉ cho `SEAT_BOOKING` trong cửa sổ check-in hợp lệ (ví dụ từ `-30` phút trước giờ hẹn).
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Mọi chuyển trạng thái trái quy trình trả về `HTTP 400/409` rõ ràng và có unit test cho full state machine.

### VĐ-BIZ-07: Thiếu kiểm tra đặt bàn trùng lặp theo khách & bỏ qua `adultCount`/`childCount` ở Floor Map
- **File path & dòng code:** `ReservationService.java:123-142` (`getRealTimeTableAvailability`), `:275-359` (`createPasGoReservation`), `ReservationRepository.java:26-30` (`findAllByTableFromDate`).
- **Nguyên nhân:** `getRealTimeTableAvailability` nhận `adultCount`, `childCount` nhưng không lọc sức chứa bàn (`t.getCapacity() >= adults + children`); không đánh dấu bất khả dụng nếu `targetDate`/`targetTime` đã qua hoặc ngoài `10:30–21:00`. `createPasGoReservation` không chặn 1 khách đặt cùng lúc nhiều bàn ở cùng khung giờ. `ReservationRepository.findAllByTableFromDate` dùng `r.reservationDate = :fromDate` thay vì `>= :fromDate`.
- **Hậu quả:** Khách chọn `6` người nhưng bàn `2` chỗ vẫn báo `AVAILABLE` (`bookableForSlot=true`), đến lúc submit mới bị lỗi; nhân viên trên Waiter Portal không thấy lịch đặt các ngày tiếp theo trong chi tiết bàn dù bảng tổng hợp ngoài vẫn tồn tại dữ liệu.
- **Cách tái hiện:** Gọi `GET /api/public/pasgo/tables?date=2026-12-02&time=19:00&adults=8&children=0` -> bàn `T1-B01` (`capacity=2`) vẫn trả `bookableForSlot=true`.
- **Giải pháp đề xuất:** Đánh dấu `bookableForSlot = false` kèm lý do sức chứa khi `totalGuests > table.getCapacity()`; sửa query `findAllByTableFromDate` thành `r.reservationDate >= :fromDate`; kiểm tra cảnh báo/giới hạn số booking trùng giờ theo SĐT/userId.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Bàn thiếu chỗ hiển thị rõ `"Exceeds 2-seat capacity"` và không chọn được; Waiter xem được lịch đặt hôm nay lẫn các ngày tới.

### VĐ-BIZ-08: Checkout đôi & Race condition trên Waiter / Admin CRUD (`saveDish`, `saveVoucher`, `saveTable`)
- **File path & dòng code:** `QrOrderService.java:545-640`, `AdminPortalService.java:277, 289, 293-295, 368, 372-382, 398-424, 454-456`.
- **Nguyên nhân:**
  - Nếu bấm thanh toán 2 lần song song khi chưa khóa bàn, cả 2 vào `checkoutTableOrder` gây `DataIntegrityViolationException` ở `payments.order_id UNIQUE`.
  - `AdminPortalService.saveDish` fallback âm thầm giá `150000` (`L277`) khi giá sai format và cho phép giá âm hoặc `discountPrice >= price`.
  - `AdminPortalService.saveVoucher` ghi đè `quantity = 100`, `startDate`, `endDate`, `status = ACTIVE` (`L418-422`), và khi `voucherId == null` nhưng trùng `voucherCode` lại âm thầm ghi đè voucher cũ thay vì báo lỗi trùng mã (tương tự `saveTable`).
  - `AdminPortalService.createStaffOrUser` (`L455-456`) tự tạo role mới trong bảng `roles` nếu nhận `roleName` bất kỳ thay vì kiểm tra danh sách role hợp lệ.
- **Hậu quả:** Gây mất dữ liệu cài đặt voucher, sai giá món trên menu (và truyền thẳng sang tính tiền `QrOrderService:240`), sinh rác trong bảng `roles`, và lỗi 500 nếu trùng code khi sửa.
- **Cách tái hiện:** Sửa voucher hiện có (ví dụ còn `5` lượt, hết hạn ngày mai) qua `/admin/dashboard` -> bị reset về `quantity = 100` và gia hạn thêm 6 tháng.
- **Giải pháp đề xuất:** Dùng DTO có `@Valid` cho các endpoint Admin thay vì `Map<String, Object>`, tách rõ create vs update, validate `price > 0`, `0 <= discountPrice < price`, `quantity >= 0`, `startDate < endDate`, và khóa bảng `dining_tables` khi checkout.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Chỉnh sửa voucher giữ nguyên hoặc cập nhật đúng `quantity`/`startDate`/`endDate`/`status`; nhập giá sai hoặc trùng mã trả `HTTP 400`/`409`.

---

## 6. Danh sách lỗ hổng bảo mật

### VĐ-SEC-01: Vô hiệu hóa CSRF toàn cục & bỏ qua bảo vệ của Spring Security; lọt URL `/admin`, `/staff`, `/chef` và hậu tố tĩnh trong `AuthInterceptor`
- **File path & dòng code:** `SecurityConfig.java:29-33`, `AuthInterceptor.java:36-48, 71, 81`, `AdminPageController.java:9`, `StaffPageController.java:17, 22`.
- **Nguyên nhân:** `SecurityConfig` tắt CSRF (`http.csrf(AbstractHttpConfigurer::disable)`) và `.anyRequest().permitAll()`, phó mặc toàn bộ xác thực/phân quyền cho `AuthInterceptor`. Nhưng `AuthInterceptor` kiểm tra prefix có dấu `/` ở cuối (`path.startsWith("/admin/")`, `path.startsWith("/staff/")`) trong khi Controller map thêm route không dấu `/` (`@GetMapping({"/admin", "/admin/dashboard"})`, `{"/staff", "/staff/tables"}`, `{"/chef", "/staff/kitchen"}`). Ngoài ra `L40-46` cho qua mọi URI kết thúc bằng `.css`, `.js`, `.png`... trước khi kiểm tra session/role.
- **Hậu quả:** Người dùng **chưa đăng nhập** hoặc `CUSTOMER` có thể truy cập trực tiếp `GET /admin`, `GET /staff`, `GET /chef` để tải về toàn bộ HTML dashboard nội bộ; đồng thời việc tắt CSRF kết hợp CORS `allowCredentials(true)` (`WebMvcConfig:23-27`) mở rủi ro tấn công CSRF trên toàn bộ API `POST`/`DELETE` dùng session cookie.
- **Cách tái hiện:** Mở trình duyệt ẩn danh (chưa login) truy cập `http://localhost:8080/admin` hoặc `http://localhost:8080/chef` -> trang trả `200 OK` thay vì redirect `/login`.
- **Giải pháp đề xuất:** Đưa rule phân quyền RBAC về `SecurityConfig` (`SecurityContext` chuẩn với `.requestMatchers("/admin/**", "/admin", "/api/admin/**").hasRole("ADMIN")`), sửa matcher trong `AuthInterceptor` (`equals("/admin") || startsWith("/admin/")`), bỏ check đuôi file tùy tiện, và bật CSRF token (hoặc `CookieCsrfTokenRepository.withHttpOnlyFalse()` cho `fetch`).
- **Mức độ ưu tiên:** **P0 – Critical**
- **Tiêu chí nghiệm thu:** Truy cập `/admin`, `/staff`, `/chef` khi chưa login bị `302 -> /login`; role `CUSTOMER` nhận `403`/redirect `/home`; mọi `POST`/`PUT`/`DELETE` thiếu CSRF token bị từ chối `403`.

### VĐ-SEC-02: Không tách quyền giữa Nhân viên bàn (`STAFF`) và Đầu bếp (`CHEF`) trên `/api/staff/**`
- **File path & dòng code:** `AuthInterceptor.java:81-88`, `StaffTableApiController.java:28-123`.
- **Nguyên nhân:** `AuthInterceptor:85` cho phép cả `roleId == 3` (`STAFF`) và `roleId == 4` (`CHEF`) đi qua toàn bộ `/staff/**` và `/api/staff/**`, còn `StaffTableApiController` không kiểm tra lại role theo từng API.
- **Hậu quả:** Tài khoản `CHEF` có thể gọi API chốt thanh toán (`POST /api/staff/tables/{code}/checkout`), xóa món, gắn voucher, mở/đóng bàn; ngược lại `STAFF` có thể gọi API chuyển trạng thái nấu bếp (`/api/staff/kitchen/items/{id}/status`).
- **Cách tái hiện:** Đăng nhập bằng `chef@savora.vn` (`roleId = 4`), gửi `POST /api/staff/tables/T1-B01/checkout` -> server thực thi thanh toán thành công (`200 OK`).
- **Giải pháp đề xuất:** Tách endpoint `/api/kitchen/**` cho `CHEF` (và `ADMIN`), hoặc gắn kiểm tra role theo endpoint (`@PreAuthorize("hasAnyRole('STAFF','ADMIN')")` vs `hasAnyRole('CHEF','ADMIN')`).
- **Mức độ ưu tiên:** **P0 – Critical**
- **Tiêu chí nghiệm thu:** Tài khoản `CHEF` gọi `/api/staff/tables/**` nhận `403 Forbidden`; tài khoản `STAFF` gọi `/api/staff/kitchen/**` nhận `403 Forbidden`.

### VĐ-SEC-03: Stored XSS nghiêm trọng tại QR Ordering, Admin Activity Log (Header Injection), Admin Reservations & Home
- **File path & dòng code:** `qr-order.js:76-88, 126-136, 257-271, 294-319`; `admin.js:212, 267, 327-408, 492-527, 552-593, 728-744, 823-840, 1244-1318`; `home.js:111-135, 182-199, 228-246, 348-358`; `UserActivityTrackingService.java:215, 220-241`.
- **Nguyên nhân:** Không dùng escape HTML trước khi ghép chuỗi vào `.innerHTML`:
  - Khách không cần đăng nhập gửi note món ăn trên `/api/public/qr/order` -> render thẳng vào `#qr-kitchen-items-list.innerHTML` (`qr-order.js:133`).
  - Khách đặt bàn nhập `customerName`/`specialRequest` -> render thẳng vào `#adm-reservations-tbody.innerHTML` (`admin.js:510, 521`).
  - Kẻ tấn công gửi header giả `X-Forwarded-For` hoặc `CF-IPCity` chứa `<img src=x onerror=...>` -> `UserActivityTrackingService` lưu nguyên văn vào DB (`L220-241`) -> render vào bảng Admin Tracking (`admin.js:1253, 1308`) bằng `innerHTML` -> thực thi script trong phiên Admin!
- **Hậu quả:** Chiếm quyền điều khiển phiên `ADMIN`, `STAFF`, hoặc khách dùng QR thông qua XSS lưu trữ.
- **Cách tái hiện:** Gửi `GET /home` kèm header `CF-IPCity: <img src=x onerror=alert(document.domain)>`, sau đó mở Admin Dashboard -> tab Activity Logs. (Hoặc đặt bàn/gọi món QR với note `<img src=x onerror=alert(1)>`).
- **Giải pháp đề xuất:** Chuẩn hóa dùng `textContent`/DOM APIs hoặc bọc mọi giá trị động qua helper `escapeHtml(...)` trước khi đưa vào `innerHTML` trên toàn bộ JS; đồng thời sanitize input/header ở `UserActivityTrackingService` và chỉ tin `X-Forwarded-For` khi qua reverse proxy tin cậy.
- **Mức độ ưu tiên:** **P0 – Critical**
- **Tiêu chí nghiệm thu:** Payload `<script>` / `<img onerror=...>` nhập từ QR note, reservation, hoặc HTTP header hiển thị dạng text thuần trên mọi màn hình, không thực thi JS.

### VĐ-SEC-04: IDOR cho phép hủy đặt bàn của khách khác & lộ PII hàng loạt trên API Public QR
- **File path & dòng code:** `ReservationService.java:429-436`, `CustomerReservationApiController.java:71-81`, `QrOrderApiController.java:21-26`, `QrOrderService.java:1033-1066, 1118-1157`.
- **Nguyên nhân:**
  1. `cancelCustomerReservation` (`L433`) kiểm tra `if (customerId != null && reservation.getCustomer() != null && !reservation.getCustomer().getUserId().equals(customerId))`. Khi `reservation.getCustomer() == null` (đặt qua điện thoại hoặc tài khoản cũ đã bị xóa & unlink ở `AdminPortalService:507`), điều kiện bỏ qua -> **bất kỳ user nào đăng nhập** đều hủy được đặt bàn bằng ID tuần tự.
  2. `GET /api/public/qr/session?table=...` hoàn toàn public nhưng trả về danh sách `tableReservations` của bàn gồm `customerName`, `customerPhone`, `specialRequest`, `voucherCode`.
  3. `POST /api/public/qr/order` gắn `sessionUserId` vào `order.customer` (`QrOrderService:185-190, 225-227`), cho phép user khác chèn tên mình làm chủ đơn bàn Walk-in đang ngồi.
- **Hậu quả:** Rò rỉ số điện thoại/tên khách hàng theo từng bàn; khách hàng hủy nhầm hoặc phá đặt bàn của người khác.
- **Cách tái hiện:** Gọi `GET http://localhost:8080/api/public/qr/session?table=T2-B01` không cần cookie -> đọc được `reservedCustomerName` & `reservedCustomerPhone`.
- **Giải pháp đề xuất:** Chặn `cancelCustomerReservation` nếu `customerId == null || reservation.getCustomer() == null || !equals(customerId)`; tách DTO riêng cho public QR không trả `customerPhone` & danh sách các booking khác của bàn; bảo vệ link QR bằng token ngắn không đoán được (`qrToken` UUID theo bàn) thay vì chỉ `T1-B01`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** `GET /api/public/qr/session` không trả số điện thoại hoặc chi tiết khách booking khác; user A gọi `POST /cancel` trên booking không thuộc mình luôn bị `403`.

### VĐ-SEC-05: Lộ thông tin nhạy cảm / credential fallback trong source code Git
- **File path & dòng code:** `src/main/resources/application.yml:10-11, 22-28`, `src/main/resources/application-oauth2.yml:7`, `CloudinaryConfig.java:17-24`, `SavoraEmailService.java:21-24`.
- **Nguyên nhân:** Mặc dù có placeholder `${ENV_VAR:...}`, các file cấu hình và `@Value` vẫn hardcode giá trị thật làm default fallback cho DB password, Cloudinary cloud name/API key/API secret, Gmail sender/SMTP App Password, và Google OAuth2 Client ID *(không trích lại giá trị trong báo cáo này theo yêu cầu bảo mật)*.
- **Hậu quả:** Bất kỳ ai đọc repository trên GitHub đều thấy được thông tin xác thực dịch vụ Cloudinary và Gmail SMTP dùng chung.
- **Cách tái hiện:** Kiểm tra trực tiếp các dòng cấu hình trên trong repository Git.
- **Giải pháp đề xuất:** Xóa toàn bộ default credential thật khỏi `application*.yml` và `@Value` Java; chỉ đọc từ biến môi trường hoặc file local nằm trong `.gitignore`, đồng thời **rotate (đổi mới)** toàn bộ SMTP App Password & Cloudinary API Secret đã lọt vào lịch sử Git.
- **Mức độ ưu tiên:** **P0 – Critical**
- **Tiêu chí nghiệm thu:** Trong toàn bộ source được Git theo dõi không còn default password/API secret; app khởi động an toàn từ biến môi trường (hoặc profile test).

### VĐ-SEC-06: Upload ảnh lên Cloudinary thiếu kiểm tra thực chất file & cho phép upload SVG XSS / Path `folder`
- **File path & dòng code:** `AdminApiController.java:72-79`, `CloudinaryUploadService.java:24-54`.
- **Nguyên nhân:** `uploadImage` chỉ kiểm tra `file.getContentType().startsWith("image/")` (header do client tự gửi, dễ giả mạo) và nhận tham số `folder` trực tiếp từ request (`L39`). Quy tắc này cho phép `image/svg+xml` (chứa JS độc hại) dù thông báo lỗi ghi chỉ cho JPG/PNG/GIF/WEBP.
- **Hậu quả:** Kẻ xấu có tài khoản Admin (hoặc qua CSRF) upload SVG XSS hoặc đẩy file vào thư mục tùy ý trên Cloudinary.
- **Cách tái hiện:** Gửi multipart file `.svg` với `Content-Type: image/svg+xml` và `folder=../../evil` tới `POST /api/admin/upload-image`.
- **Giải pháp đề xuất:** Kiểm tra allowlist extension (`.jpg`, `.jpeg`, `.png`, `.webp`) + verify magic bytes / `ImageIO.read(...)` hợp lệ + khóa cứng hoặc allowlist `folder` + cấu hình `allowed_formats` khi gọi Cloudinary.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Upload file `.svg` hoặc file text đổi đuôi `.png` bị từ chối `400 Bad Request`; `folder` ngoài allowlist bị từ chối.

### VĐ-SEC-07: Các điểm yếu xác thực bổ sung (Session Fixation, Fallback Plaintext Password, OAuth2 `email_verified`, Rate Limit & Hardcode `123456`)
- **File path & dòng code:** `SecurityConfig.java:37-57`, `AuthController.java:39-58`, `AuthPageController.java:49, 75, 112-118`, `PasswordUtils.java:17-30`, `AuthService.java:67-72, 134-186, 210-236`, `AdminPortalService.java:458`, `WebMvcConfig.java:22-28`, `PublicChatbotApiController.java:24-32`, `AuthController.java:85-88`.
- **Nguyên nhân:**
  1. Không đổi `JSESSIONID` (`req.changeSessionId()`) khi đăng nhập/đăng ký/OAuth2.
  2. `PasswordUtils.checkPassword` (`L29`) fallback so sánh `plainPassword.equals(hashedPassword)` nếu hash không bắt đầu bằng `$2a$`/`$2b$`/`$2y$`.
  3. `AuthService.loginWithOAuth2` (`L135`) không kiểm tra claim `email_verified == true` và auto-link vào tài khoản nội bộ (`ADMIN`/`STAFF`/`CHEF`) theo email, đồng thời khi OAuth2 fail với `ACCOUNT_PENDING` lại redirect `/login?locked=true` (`SecurityConfig:55`).
  4. `AdminPortalService.createStaffOrUser` (`L458`) đặt mật khẩu mặc định `"123456"` nếu bỏ trống; `/login` & `/api/auth/login` phân biệt mã lỗi `400` (không thấy email) vs `401` (sai mật khẩu) -> cho phép dò email; `/api/auth/me` không kiểm tra user bị khóa realtime; hoàn toàn thiếu rate limiting cho login/chatbot/feedback/QR.
- **Hậu quả:** Dễ brute-force mật khẩu/chatbot, dò email hợp lệ, rủi ro session fixation và tài khoản nhân viên mang mật khẩu yếu mặc định.
- **Cách tái hiện:** Login sai email vs đúng email trên `/api/auth/login` quan sát HTTP status `400` vs `401`.
- **Giải pháp đề xuất:** Gọi `request.changeSessionId()` khi login; bỏ fallback plaintext ở `PasswordUtils`; check `email_verified` trong OAuth2; đồng nhất thông báo `"Invalid email or password."` với HTTP `401`; bắt buộc nhập mật khẩu mạnh khi Admin tạo user; bổ sung rate limit theo IP/session cho `/login`, `/api/public/chatbot/ask`, `/api/public/contact/feedback`.
- **Mức độ ưu tiên:** **P2 – Medium** (P1 cho `changeSessionId` & bỏ plaintext fallback)
- **Tiêu chí nghiệm thu:** Session ID thay đổi sau login; login sai email và sai password trả cùng mã `401` & message; user tạo mới bắt buộc có password >= 8 ký tự.

---

## 7. Danh sách lỗi giao diện (UI/UX, Frontend–Backend & CSS)

### VĐ-UI-01: Nút gửi OTP ở `/forgot-password` bị kẹt chữ `"Sending OTP..."` khi quay lại Bước 1
- **File path & dòng code:** `forgot-password.js:273-294` (`requestOtpForEmail`, submit Step 1, `#btn-fp-change-email`, `#btn-fp-lock-other-email`).
- **Nguyên nhân:** Handler submit Step 1 (`L276`) đổi text nút `#btn-fp-send-otp` thành `'Sending OTP...'` *trước* khi gọi `requestOtpForEmail(...)`. Bên trong `requestOtpForEmail` (`L212`) lưu `origHtml = triggerBtn.innerHTML` (lúc này đã là `'Sending OTP...'`), rồi `finally` (`L240`) khôi phục lại chính `'Sending OTP...'`. Vì `currentStep` đã sang `2`, dòng `L278` (`if (btn && currentStep === 1)`) không chạy.
- **Hậu quả:** Khi người dùng bấm `Change` ở Bước 2 (hoặc `Try Another Email` khi khóa ngày) để quay về Bước 1, nút submit chính vẫn hiện `"Sending OTP..."` gây hiểu nhầm trang bị treo.
- **Cách tái hiện:** Vào `/forgot-password`, nhập email hợp lệ và gửi OTP -> sang Bước 2 -> bấm nút `Change`.
- **Giải pháp đề xuất:** Lưu text/HTML gốc trước khi đổi label sang trạng thái loading (hoặc khôi phục cứng nhãn `"Send 6-Digit OTP Code"` khi `setStep(1)`).
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Quay lại Bước 1 từ Bước 2 hoặc màn Lockout luôn hiển thị đúng nhãn `"Send 6-Digit OTP Code"`.

### VĐ-UI-02: Mất hoàn toàn thanh điều hướng trên Mobile (`< 900px`) & Toast thông báo bị Chatbot che khuất
- **File path & dòng code:** `global.css:582-584, 616-620`, `home.css:785-799`, `header.html:22-30`.
- **Nguyên nhân:** Ở `@media (max-width: 900px)` (`global.css:582-584`), `.header__nav { display: none; }` ẩn menu `Home`, `Deals`, `Floor Map`, `Menu`, `Contact`, nhưng `header.html` không có nút hamburger hay drawer cho mobile. Đồng thời `.toast-notification` (`home.css:788-799`, `bottom: 84px; right: 26px; z-index: 2500`) bị đè trực tiếp dưới `.savora-chat-root` (`global.css:616-620`, `bottom: 92px; right: 26px; z-index: 2750`).
- **Hậu quả:** Khách dùng điện thoại không có menu điều hướng đến `/contact` hay các mục trên `/home`; thông báo toast trên màn QR Ordering (`qr-order.js:39, 52, 339`) bị nút/cửa sổ Savora AI che mất.
- **Cách tái hiện:** Co cửa sổ trình duyệt xuống `< 900px` tại `/home` (không thấy link `/contact`); mở `/qr/table/T1-B01` bấm `+ Add` món ăn và quan sát góc dưới phải màn hình.
- **Giải pháp đề xuất:** Thêm nút toggle menu mobile trên `header.html`; dịch `.toast-notification` sang `top: 84px; right: 24px` (hoặc `bottom: 24px; left: 50%`) với `z-index` hợp lý.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Trên màn hình `375px`, khách mở được menu điều hướng đầy đủ và nhìn rõ toast không bị chatbot che.

### VĐ-UI-03: Bộ lọc & Alert bị hỏng trên Chef KDS (`chef-kitchen.html`, `chef.js`)
- **File path & dòng code:** `chef-kitchen.html:52, 65, 134, 202`, `chef.js:55-64, 235-256, 359-382, 428`.
- **Nguyên nhân:** `chef-kitchen.html:134` & `chef.js:57` dùng class `.alert`, `.alert-success`, `.alert-error` (và `.btn-sm`) nhưng không có CSS định nghĩa trong `global.css`, `home.css`, hay `chef.css`; KPI card `1. Pending to Cook` (`chef-kitchen.html:65`) gắn `data-kpi-filter="ALL"`, nên bấm vào không lọc cột `PENDING` mà hiện cả `PENDING + COOKING + READY`; ở chế độ `Group by Table` (`chef.js:235-242`), filter `COOKING`/`READY` bị bỏ qua. Ngoài ra polling `2.5s` không dừng khi tab ẩn và `batchStartCooking` bỏ qua lỗi bộ phận.
- **Hậu quả:** Đầu bếp bấm nhầm filter tưởng xem món mới thì vẫn thấy lẫn món đang nấu/sẵn sàng; thông báo lỗi/thành công trên KDS không có màu nền/viền phân biệt.
- **Cách tái hiện:** Vào `/staff/kitchen`, bấm thẻ `1. Pending to Cook` hoặc chuyển sang `Group by Table` rồi bấm `2. Currently Cooking`.
- **Giải pháp đề xuất:** Định nghĩa `.chef-alert--success/--error` trong `chef.css`, đổi `1. Pending to Cook` sang `data-kpi-filter="PENDING"` (thêm nút `All Active`), áp dụng `activeKpiFilter` cho cả chế độ `Group by Table`.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Cả chế độ Kanban và Group by Table lọc đúng trạng thái khi bấm KPI; thông báo hiển thị rõ màu xanh/đỏ.

### VĐ-UI-04: Sai lệch dữ liệu biểu đồ Admin Overview, thiếu phân trang/filter & lỗi Print Invoice dính Sidebar
- **File path & dòng code:** `admin.js:173-183`, `admin-dashboard.html:17, 169-175, 214-221, 573-578, 699`, `admin.css:1031-1035`.
- **Nguyên nhân:**
  1. `admin.js:173-177` gán mọi hóa đơn thanh toán cũ hơn 6 ngày vào `days[0]` (cột ngày đầu tiên của biểu đồ 7 ngày). `admin.js:179-183` đẩy tất cả payment không phải `BANK_TRANSFER`/`VN_PAY` (kể cả `CARD` hoặc `UNPAID`) vào cột `Cash Payment`.
  2. `@media print` (`admin.css:1031-1035`) ẩn `main, .admin-main, .header` nhưng không ẩn `.admin-sidebar` (nằm ngoài `<main>` ở `admin-dashboard.html:17`).
  3. Dropdown lọc Hóa đơn thiếu `SERVED`/`CANCELLED`, Đặt bàn thiếu `NO_SHOW`, tab Accounts vẫn có `PENDING`, tab Page Visits mặc định trộn cả `LOGIN` + `PAGE_VISIT`. Tab Menu/Tables/Accounts/AI Logs chưa có phân trang.
- **Hậu quả:** Báo cáo biểu đồ doanh thu 7 ngày bị sai lệch số liệu nghiêm trọng nếu có đơn từ tuần trước; bấm in hóa đơn từ Admin bị dính thanh sidebar bên trái.
- **Cách tái hiện:** Tạo 1 hóa đơn `PAID` có `closedAt` cách 10 ngày -> biểu đồ 7 ngày cộng số tiền đó vào ngày đầu tiên; nhấn Print Invoice từ Admin -> Print Preview thấy `.admin-sidebar`.
- **Giải pháp đề xuất:** Lọc chỉ các đơn nằm trong đúng `[today-6d, today]` vào biểu đồ 7 ngày; tách nhánh `CARD` và bỏ qua `UNPAID`; thêm `.no-print` vào `.admin-sidebar` và ẩn trong `@media print`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Biểu đồ 7 ngày chỉ tính hóa đơn thuộc 7 ngày gần nhất; Print Invoice chỉ in đúng khung hóa đơn sạch.

### VĐ-UI-05: Dữ liệu mock hardcode, cái bẫy chọn số người đặt bàn & lỗi UX/JS chết trên trang Khách hàng + Auth
- **File path & dòng code:** `view-home.html:32-35, 85-116, 133, 371`; `home.js:80-108, 458`; `qr-order.js:59, 344-362, 418-421`; `auth.js`; `login.html:120-123, 164-183`; `register.html:9, 80, 188-189, 231-239`; `waiter-profile.html:6, 41`; `my-reservations.html:108, 120`.
- **Nguyên nhân:**
  - `view-home.html` hardcode deals tĩnh với mốc giá sai so với `SavoraDatabaseSeeder` (`SAVORA10` ghi 500k/100k thay vì 300k/200k; `VIPPARTY20` ghi 1M thay vì 500k), hardcode `All Zones (8 Tables)`, `★ 4.9 / 5.0 (128 Verified Reviews)`.
  - `home.js:80-108` (`syncGuestCapacity`) giới hạn dropdown số khách theo bàn đầu tiên được tự chọn (`2` chỗ), không tải spinner cho lưới bàn/menu và dùng `Promise.allSettled` không báo lỗi.
  - `auth.js` bị bỏ quên không nhúng vào HTML, khiến inline script của `login.html`/`register.html` quên cập nhật `aria-pressed`; checkbox `"Keep me signed in"` không hoạt động; link `"Terms & Privacy Policy"` trên `register.html` không có link; `login.html`/`register.html` chỉ báo lỗi chung chung thay vì lỗi từng field.
  - `qr-order.js` gắn listener cho `#btn-refresh-kitchen` và ghi vào `#qr-breadcrumb-table` không tồn tại trong `qr-order.html`; `waiter-profile.html` dùng chung cho khách hàng nhưng tiêu đề vẫn là `"Staff Profile — Savora Waiter Portal"` và thiếu footer.
- **Hậu quả:** Khách xem sai điều kiện voucher trước khi JS load xong, khó chọn bàn nhóm đông, không thấy phản hồi khi API lỗi hoặc đang tải.
- **Cách tái hiện:** Vào `/home` bằng tài khoản khách -> thử chọn `8 Adults` ngay khi trang vừa tải (trước khi click bàn VIP) -> dropdown chỉ cho tối đa `2 Adults`.
- **Giải pháp đề xuất:** Gỡ mock HTML cứng (dùng SSR model hoặc skeleton loading + error retry); cho phép chọn số người `1..16` trước rồi lọc/highlight bàn đủ chỗ tương ứng; dọn dead `auth.js` / dead selectors; tách `customer-profile.html` hoặc dynamic title theo role.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Khách chọn `8 Adults` -> Floor Map lọc/làm nổi bật bàn `VIP-01`/`VIP-02`/`T2-B02`; mọi grid đều có loading/empty/error state.

### VĐ-UI-06: Hạn chế giao diện Waiter Portal & điểm chết responsive/dark-mode CSS
- **File path & dòng code:** `waiter-tables.html:27, 83, 293, 307, 319-320`; `waiter.js:212-246, 525, 781-796, 951-955, 1163`; `home.css:73-83, 377-381, 448, 505, 556`; `qr-order.css:80-92, 230`; `waiter.css:885, 958`; `contact.css:235-245, 384-414`.
- **Nguyên nhân:**
  - Waiter Bill Modal giữ nguyên `currentBillAmount` & ảnh QR lúc mở modal dù polling `3s` bên dưới cập nhật thêm món từ QR khách; xóa món `PENDING` không hiện modal xác nhận; `Add Dish` bắn request lẻ từng món rồi tự chuyển tab; hardcode tài khoản ngân hàng cá nhân (`MBBank • 0332280605 • NGUYENMINH`) trong HTML/JS thay vì config từ DB/Admin.
  - Thiếu `@media (max-width: 600px)` cho form đặt bàn 3 cột/lưới giờ/occasion trên `home.css` và lưới hóa đơn trên `waiter.css`; badge màu sáng ở `home.css`, `admin.css`, `contact.css`, `qr-order.css` thiếu dark-mode override.
- **Hậu quả:** Thu ngân dễ đưa khách quét mã QR thiếu tiền nếu khách vừa bấm gọi thêm món trên QR; giao diện mobile hẹp bị chật và nút/chữ badge khó đọc ở Dark Mode.
- **Cách tái hiện:** Mở `#waiter-bill-modal` trên bàn `T1-B01`, từ tab khác gửi thêm 1 món bằng `/qr/table/T1-B01` -> tổng tiền QR trên modal thu ngân không tự cập nhật.
- **Giải pháp đề xuất:** Đồng bộ lại nội dung/tổng tiền modal hoặc khóa nút thanh toán + hiện banner `"Order updated — please regenerate QR"` khi `activeOrder` thay đổi; đưa thông tin tài khoản VietQR vào `application.yml`/DB settings; bổ sung responsive `< 600px` & dark mode variables.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Bill modal tự phát hiện thay đổi đơn và cảnh báo làm mới QR; giao diện các trang đạt chuẩn hiển thị trên viewport `375px` và Dark Mode.

---

## 8. Danh sách vấn đề database

### VĐ-DB-01: Thiếu hoàn toàn DDL 2 bảng `ai_chat_config` và `ai_chat_usage_logs` trong `savora_mysql_schema.sql`
- **File path & dòng code:** `AiChatConfig.java:11-76`, `AiChatUsageLog.java:11-72`, `database/savora_mysql_schema.sql` (không có).
- **Nguyên nhân:** Tính năng AI Settings & Token Logging được thêm qua JPA Entity dựa vào `spring.jpa.hibernate.ddl-auto: update` nhưng chưa cập nhật lại file schema SQL khởi tạo.
- **Hậu quả:** Nếu triển khai production với `ddl-auto: validate` hoặc chạy script SQL thuần mà không bật `update`, app sẽ crash khi khởi động hoặc lỗi bảng không tồn tại.
- **Cách tái hiện:** Import `savora_mysql_schema.sql` rồi đổi `application.yml` `ddl-auto: validate` và chạy `mvn spring-boot:run`.
- **Giải pháp đề xuất:** Bổ sung `CREATE TABLE ai_chat_config` và `CREATE TABLE ai_chat_usage_logs` (cùng index) vào `savora_mysql_schema.sql`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** `savora_mysql_schema.sql` tạo đủ toàn bộ `17` bảng tương ứng `17` entity, vượt qua `spring.jpa.hibernate.ddl-auto=validate`.

### VĐ-DB-02: `payments.order_id UNIQUE` chặn thanh toán nhiều lần, đặt cọc và hoàn tiền
- **File path & dòng code:** `database/savora_mysql_schema.sql:301-312`, `Payment.java:20-53`.
- **Nguyên nhân:** Thiết kế quan hệ `1-1` (`@OneToOne` + `order_id UNIQUE`) buộc mỗi `RestaurantOrder` chỉ có tối đa 1 bản ghi `Payment`, và không có khóa ngoại liên kết `Payment` tới `Reservation` (tiền cọc) hay trường `refund_amount`/`refund_reason`/`refunded_at`.
- **Hậu quả:** Không thể lưu tách riêng: (a) giao dịch đặt cọc bàn -> trừ tiền cọc khi checkout, (b) chia hóa đơn / thanh toán kết hợp Tiền mặt + Chuyển khoản, (c) lịch sử hoàn tiền hoặc thử thanh toán lại sau khi lỗi.
- **Cách tái hiện:** Thử lưu 1 giao dịch đặt cọc hoặc 2 phương thức thanh toán cho cùng 1 `order_id` -> vi phạm ràng buộc `UNIQUE`.
- **Giải pháp đề xuất:** Chuyển `Payment` -> `RestaurantOrder` thành `Many-to-One` (bỏ `UNIQUE` trên `order_id`), bổ sung `reservation_id` (nullable), `payment_purpose` (`DEPOSIT`, `SETTLEMENT`, `REFUND`), `deposit_amount` trên `reservations`/`restaurant_orders`, hoặc bảng `payment_refunds`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Một booking có thể có 1 payment `DEPOSIT`, chuyển sang `RestaurantOrder` với 1+ payment `SETTLEMENT`, hoặc `REFUND` khi hủy hợp lệ.

### VĐ-DB-03: Không khóa dòng khi sửa bộ đếm OTP & `noRollbackFor` commit rác khi gửi mail thất bại
- **File path & dòng code:** `AuthService.java:241-329, 475-522`, `User.java:66-81`.
- **Nguyên nhân:** `AuthService` đọc và cộng `User.otpFailedCountToday` / `otpCycleSendCount` không có `@Lock` hay `@Version` (optimistic locking). Đồng thời `sendPasswordResetOtp` gắn `noRollbackFor = {IllegalArgumentException.class}` mà `SavoraEmailService` lại ném `IllegalArgumentException` khi lỗi SMTP (`SavoraEmailService:266`).
- **Hậu quả:** Gửi đồng thời 2 request `verify-otp` có thể làm mất lượt cộng dồn (`lost update`); và nếu Gmail SMTP rớt mạng/sai cấu hình, OTP cũ đã bị vô hiệu hóa (`isUsed = true`), `otpCycleSendCount` đã bị trừ mất 1 lượt, và 1 OTP chưa gửi được lại lưu trong DB.
- **Cách tái hiện:** Đặt sai SMTP password rồi gọi `POST /api/auth/forgot-password/send-otp` -> API báo lỗi gửi mail nhưng bảng `email_verifications` vẫn thêm bản ghi `is_used = false` và `users.otp_cycle_send_count` tăng lên `1`.
- **Giải pháp đề xuất:** Gửi mail trước hoặc chỉ dùng `noRollbackFor` cho `ForgotPasswordException` (không áp cho lỗi SMTP `IllegalArgumentException`), kết hợp `@Lock(PESSIMISTIC_WRITE)` trên `User` hoặc `@Version` khi cập nhật bộ đếm OTP/cycle.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Lỗi SMTP không làm mất lượt resend của khách và không tạo OTP rác; request đồng thời không làm sai lệch `otpFailedCountToday`.

### VĐ-DB-04: Xóa Bàn hoặc Sửa Món/Voucher làm biến dạng dữ liệu lịch sử hóa đơn (`TAKEAWAY` giả & đổi giá/tên món cũ)
- **File path & dòng code:** `AdminPortalService.java:81, 100, 326-350, 386-395, 398-424`, `OrderItem.java:34-43`, `savora_mysql_schema.sql:174, 252`.
- **Nguyên nhân:**
  1. `deleteTable` (`L386-395`) chỉ chặn khi `OCCUPIED`, cho phép xóa bàn từng có hóa đơn cũ hoặc bàn đang `RESERVED`. Trong MySQL `ON DELETE SET NULL` biến `table_id` trên các đơn cũ thành `NULL` -> `AdminPortalService:100` hiển thị tất cả đơn cũ đó thành `"TAKEAWAY"`! Trong H2 không có `ON DELETE SET NULL` -> crash lỗi khóa ngoại.
  2. `OrderItem` có `unit_price` (tốt!) nhưng thiếu `dish_name` snapshot: sửa tên món trên Admin sẽ đổi tên món trong tất cả hóa đơn quá khứ (`AdminPortalService:81`).
  3. `deleteDish` (`L326-350`) không check `Review` / `DishImage`; `deleteUser` (`L489-529`) không cập nhật `UserActivityLog.userId` (đang không map quan hệ JPA ở `UserActivityLog.java:31-32`).
- **Hậu quả:** Sai lệch báo cáo/lịch sử hóa đơn, mất thông tin bàn đặt trước khi Admin xóa bàn, hoặc lỗi FK trên môi trường H2/Render.
- **Cách tái hiện:** Thanh toán xong 1 hóa đơn trên `T1-B01` (bàn về `CLEANING` rồi `AVAILABLE`), sau đó vào Admin -> Delete Table `T1-B01` -> quay lại tab Invoices thấy hóa đơn cũ biến thành `TAKEAWAY` (hoặc crash trên H2).
- **Giải pháp đề xuất:** Chặn xóa cứng `DiningTable` nếu có bất kỳ `Reservation` hoặc `RestaurantOrder` tham chiếu (thay bằng trạng thái `INACTIVE`/`ARCHIVED`); bổ sung cột `dish_name_snapshot` vào `order_items`.
- **Mức độ ưu tiên:** **P1 – High**
- **Tiêu chí nghiệm thu:** Không thể xóa cứng bàn/món đã có lịch sử giao dịch; đổi tên món không làm biến đổi tên trên hóa đơn đã chốt.

### VĐ-DB-05: Nhiều truy vấn N+1 Query & ghi DB Session/Log trên mỗi request GET ẩn danh
- **File path & dòng code:** `AdminPortalService.java:44-118`, `QrOrderService.java:61-133, 234-251, 646-712`, `ReservationService.java:123-142, 248-269`, `AuthInterceptor.java:55-68, 98`, `UserActivityTrackingService.java:53-104`.
- **Nguyên nhân:**
  - `getAdminDashboardOverview` (`AdminPortalService:73`) query `orderItemRepository` theo từng order trong vòng lặp toàn bộ lịch sử đơn hàng và đặt `@Transactional` thường (read-write) thay vì `readOnly = true`.
  - `getAllTablesForStaffDashboard` (`QrOrderService:64-132`) lặp qua từng bàn thực hiện 4–5 câu SELECT riêng lẻ (`activeOrder`, `seatedReservation`, `evaluateWalkInEligibility`, `findAllTableReservationDtos`, `orderItems`).
  - `getChefKitchenQueue` không `JOIN FETCH oi.order`, gây thêm SELECT theo từng order.
  - `AuthInterceptor` truy vấn `userRepository.findById(userId)` ở **mọi** request (kể cả API polling `2.5s`) và gọi `UserActivityTrackingService.recordPageNavigation` ép `req.getSession(true)` + `count()` + `INSERT` ngay cả với visitor chưa đăng nhập.
- **Hậu quả:** Số lượng query tăng tuyến tính theo số lượng đơn hàng/bàn, tạo áp lực ghi DB không cần thiết và phình bảng `user_activity_logs` + `HttpSession` trên server.
- **Cách tái hiện:** Bật `spring.jpa.show-sql=true`, mở Admin Dashboard với 20 đơn hàng hoặc mở Staff + Chef polling -> quan sát hàng chục/trăm câu SQL mỗi lần tải.
- **Giải pháp đề xuất:** Dùng batch query (`findByOrder_OrderIdIn(...)`, `JOIN FETCH`, query theo ngày) và phân trang server-side cho Admin; thêm `@Transactional(readOnly = true)` cho các API đọc; bỏ `req.getSession(true)` cho khách ẩn danh hoặc chuyển tracking bất đồng bộ/chọn lọc.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Tải Waiter Dashboard hoặc Admin Dashboard chỉ tốn <= `5–8` query cố định không tăng theo số lượng đơn/bàn (`O(1)` query count).

### VĐ-DB-06: Sai lệch JPA Entity vs SQL Schema (`NULL`, Default, Index, Trigger) & Rủi ro va chạm mã sinh ngẫu nhiên 6 số
- **File path & dòng code:** `User.java:32,51-81`, `GuestFeedback.java:38-52`, `EmailVerification.java:12`, `Dish.java:14`, `OrderItem.java:16`, `ReservationService.java:379`, `QrOrderService.java:202, 611, 839`, `User.java:73`, `savora_mysql_schema.sql:34, 66, 99, 188-227, 295`.
- **Nguyên nhân:**
  - Thiếu `@Index` trong `EmailVerification`, `Dish`, `OrderItem` (sẽ thiếu index khi chạy `ddl-auto: update` trên DB mới/H2).
  - `User.status` mặc định `PENDING` trong Java nhưng SQL đặt `DEFAULT 'ACTIVE'`; `User.otp_failed_count_today`, `otp_cycle_send_count` và các cột `created_at`/`updated_at` không khai báo `nullable = false` ở JPA dù SQL đặt `NOT NULL`.
  - `User.roles` dùng `Set` không thứ tự trong khi code gọi `.stream().findFirst()`, và `AuthInterceptor` lại khóa cứng theo ID số `1, 3, 4` thay vì `roleName`.
  - Mã `SAV-xxxxxx`, `ORD-SAV-xxxxxx`, `TXN-SAV-xxxxxx` sinh bằng `ThreadLocalRandom.nextInt(100000, 999999)` **không kiểm tra trùng DB** trong khi cột mang `UNIQUE` (dễ va chạm theo nghịch lý ngày sinh khi dữ liệu tăng).
  - `Dockerfile` + `render.yaml` dùng file H2 cục bộ `./data/savora_cloud_db` trên `plan: free` không gắn persistent disk -> mất toàn bộ dữ liệu mỗi lần container restart.
- **Hậu quả:** Hành vi khác nhau giữa môi trường MySQL và H2/Render, rủi ro lỗi trùng mã ngẫu nhiên (`HTTP 500`), mất dữ liệu trên cloud free tier.
- **Cách tái hiện:** Kiểm tra định nghĩa schema H2 sinh ra bởi `ddl-auto: update` vs `savora_mysql_schema.sql`; kiểm tra `render.yaml` không có mục `disk` hay external DB.
- **Giải pháp đề xuất:** Đồng bộ `@Index`, `nullable`, default giữa Entity & SQL; sinh mã duy nhất dựa theo sequence/timestamp+random hoặc retry check tồn tại; phân quyền theo `roleName`; cấu hình external PostgreSQL/MySQL nếu deploy Render.
- **Mức độ ưu tiên:** **P2 – Medium**
- **Tiêu chí nghiệm thu:** Entity và SQL khớp hoàn toàn các index/ràng buộc; hàm sinh mã có retry kiểm tra trùng.

---

## 9. Danh sách file cần chỉnh sửa

| Nhóm | File cần chỉnh sửa | Nội dung cần sửa chính |
| :--- | :--- | :--- |
| **Security & Config** | `src/main/java/vn/edu/fpt/savora/config/SecurityConfig.java` | Bật CSRF, thay `.permitAll()` bằng RBAC chuẩn (`ADMIN`, `STAFF`, `CHEF`, `CUSTOMER`), sửa OAuth2 `PENDING` redirect, `changeSessionId()`. |
| | `src/main/java/vn/edu/fpt/savora/security/interceptor/AuthInterceptor.java` | Sửa lỗ hổng `/admin`, `/staff`, `/chef` không dấu `/`, bỏ bypass đuôi `.css/.js/.png`, tách quyền `STAFF` vs `CHEF`, tối ưu check lock không query thừa mọi request tĩnh/polling. |
| | `src/main/java/vn/edu/fpt/savora/config/WebMvcConfig.java` | Bỏ `/api/auth/**` khỏi exclude hoặc tách check `/api/auth/me` với DB lock; siết CORS origins qua config env. |
| | `src/main/resources/application.yml` & `application-oauth2.yml` & `CloudinaryConfig.java` | Xóa hoàn toàn credential fallback hardcode khỏi repo Git; bổ sung cấu hình thông tin VietQR ngân hàng của nhà hàng. |
| | `src/main/java/vn/edu/fpt/savora/security/util/PasswordUtils.java` | Gỡ fallback so sánh plaintext `plainPassword.equals(hashedPassword)`. |
| | `src/main/java/vn/edu/fpt/savora/exception/GlobalExceptionHandler.java` | Tách HTTP status chuẩn (401/403/404/409/413/502) thay vì dồn hết vào `400`/`500`; dùng SLF4J logger thay `printStackTrace()`. |
| **Controllers & DTOs** | `src/main/java/vn/edu/fpt/savora/controller/customer/CustomerReservationApiController.java` | Bỏ raw `Map` ở profile update (dùng DTO validate), cập nhật lại `authUser` trong session; sửa `getRealTimeTableAvailability` dùng `adults`/`children`. |
| | `src/main/java/vn/edu/fpt/savora/controller/staff/StaffTableApiController.java` | Tách endpoint Waiter vs Chef, bỏ trùng lặp profile update, thêm check role rõ ràng. |
| | `src/main/java/vn/edu/fpt/savora/controller/customer/QrOrderApiController.java` | Bỏ PII khách khác khỏi `/session`, áp dụng table `qrToken` xác thực đang ngồi tại bàn, xóa hoặc hoàn thiện endpoint `/voucher`. |
| | `src/main/java/vn/edu/fpt/savora/controller/admin/AdminApiController.java` & `AdminAiApiController.java` | Chuyển từ `Map<String, Object>` sang `@Valid` Request DTO cho Dish, Table, Voucher, User, AI Settings; chỉ trả `200` khi test token kết nối thành công hoặc chuẩn hóa payload. |
| | `src/main/java/vn/edu/fpt/savora/controller/auth/AuthController.java` & `AuthPageController.java` | Thống nhất session fixation `changeSessionId()`, trạng thái HTTP chuẩn (`401`/`409`/`201`), lọc lỗi cụ thể trong `login.html`/`register.html`. |
| | `src/main/java/vn/edu/fpt/savora/dto/request/PasGoReservationRequest.java` & `QrOrderSubmitRequest.java` | Bổ sung `@Max`, `@Size` khớp cột DB, `@Email`, `@Pattern` phone; thêm field đặt món trước (Pre-order). |
| **Services** | `src/main/java/vn/edu/fpt/savora/service/QrOrderService.java` | Dùng `findByTableCodeForUpdate`, chặn `SEAT_BOOKING` đè Walk-in có món, sửa fallback voucher sau khi gỡ, chỉ trừ voucher khi `discount > 0`, thêm state machine bếp/đơn (`SERVED`/`CLOSED`), xử lý N+1 query & cọc trừ bill. |
| | `src/main/java/vn/edu/fpt/savora/service/ReservationService.java` | Kiểm tra `customerId` chặt ở `cancelCustomerReservation` (chặn IDOR), tính thời gian bằng `LocalDateTime` (tránh tràn `00:00`), dùng sức chứa ở `getRealTimeTableAvailability`, hỗ trợ sửa booking, pre-order, cọc & hoàn tiền. |
| | `src/main/java/vn/edu/fpt/savora/service/AuthService.java` | Sửa `firstName`/`lastName` OAuth2 (`given_name` -> `firstName`), check `email_verified`, khóa dòng khi tăng OTP fail/cycle, không nuốt lỗi SMTP vào `noRollbackFor`, ẩn tồn tại email ở `/login`, thêm `changePassword`. |
| | `src/main/java/vn/edu/fpt/savora/service/AdminPortalService.java` | Sửa N+1 & `@Transactional(readOnly = true)`, giữ nguyên/nhận đúng `quantity`/`dates`/`status` của voucher, validate giá/mã trùng, chặn xóa bàn có lịch sử, bỏ tạo role rác, thêm thống kê bán chạy & tỷ lệ hủy. |
| | `src/main/java/vn/edu/fpt/savora/service/CloudinaryUploadService.java` | Kiểm tra magic bytes / `ImageIO` + extension allowlist (cấm SVG), sanitize/khóa `folder`. |
| | `src/main/java/vn/edu/fpt/savora/service/UserActivityTrackingService.java` | Bỏ tạo session cho guest ẩn danh, sanitize `X-Forwarded-For`/`CF-IPCity`, bỏ auto-seed rác có hardcoded `userId 1..4`. |
| **Entities, Repos & SQL** | `User.java`, `EmailVerification.java`, `Dish.java`, `OrderItem.java`, `Payment.java`, `Reservation.java`, `GuestFeedback.java`, `UserActivityLog.java` | Đồng bộ `@Index`, `nullable`, bỏ `UNIQUE` ở `payments.order_id` để hỗ trợ cọc/split/hoàn tiền, thêm `dish_name_snapshot` ở `OrderItem`, thêm cột cọc/hoàn tiền, xóa dead code `overlapsWith`. |
| | `ReservationRepository.java`, `OrderItemRepository.java` | Sửa `findAllByTableFromDate` thành `>= :fromDate`; thêm batch/JOIN FETCH queries diệt N+1. |
| | `database/savora_mysql_schema.sql` & `SavoraDatabaseSeeder.java` & `README.md` | Thêm DDL `ai_chat_config` & `ai_chat_usage_logs`, đồng nhất seed data 1 nguồn, cập nhật `README.md` đúng Java 21 / Spring Boot 4 / Thymeleaf / Google OAuth2. |
| **Frontend Templates, JS & CSS** | `src/main/resources/static/assets/js/public/qr-order.js`, `home.js`, `src/main/resources/static/assets/js/admin/admin.js` | Escape HTML chống Stored XSS ở mọi `.innerHTML`; sửa biểu đồ 7 ngày & bucket `CARD`/`UNPAID` ở `admin.js`; sửa `syncGuestCapacity`, loading/error state ở `home.js`; dọn dead IDs ở `qr-order.js`. |
| | `forgot-password.js`, `login.html`, `register.html`, `auth.js` | Sửa kẹt nhãn `"Sending OTP..."`; đồng bộ toggle `aria-pressed`; hiển thị lỗi validation theo từng field; bỏ/nối lại `"Keep me signed in"`. |
| | `chef-kitchen.html`, `chef.js`, `chef.css` | Định nghĩa `.chef-alert-*` / `.btn-sm`; sửa `data-kpi-filter="PENDING"` và filter ở chế độ Group by Table. |
| | `waiter-tables.html`, `waiter.js`, `waiter-profile.html`, `my-reservations.html` | Cảnh báo làm mới VietQR khi order cập nhật lúc mở bill modal; xác nhận trước khi xóa món `PENDING`; thêm UI áp/gỡ voucher cho Staff; bỏ hardcode STK ngân hàng cá nhân; tách trang profile khách vs staff; thay `prompt`/`alert` bằng modal. |
| | `header.html`, `footer.html`, `view-home.html`, `view-contact.html`, `admin-dashboard.html`, `global.css`, `home.css`, `admin.css`, `contact.css`, `qr-order.css`, `waiter.css`, `login.css` | Thêm mobile nav drawer `< 900px`, chuyển toast tránh bị chatbot che, fix `@media print` ẩn `.admin-sidebar`, đồng bộ deals trên `view-home.html` từ DB, sửa dark-mode & `< 600px` responsive, dọn selector CSS chết. |

---

## 10. Danh sách file cần tạo thêm

1. **Migration SQL đồng bộ nâng cấp (tùy chọn Flyway hoặc script nâng cấp):**
   - `database/migration_v2_payments_deposit_audit.sql`: Mở rộng `payments` (cho phép nhiều giao dịch/đơn, thêm `reservation_id`, `payment_purpose`, `refund_reason`, `refunded_at`), thêm `deposit_amount` / `qr_token` (cho bàn/booking), `dish_name_snapshot` ở `order_items`, và bảng `ai_chat_config` / `ai_chat_usage_logs`.
2. **DTOs & Repositories bổ sung để loại bỏ raw `Map` & hỗ trợ tính năng còn thiếu:**
   - `dto/request/ProfileUpdateRequest.java`, `dto/request/ChangePasswordRequest.java`
   - `dto/request/AdminDishRequest.java`, `AdminTableRequest.java`, `AdminVoucherRequest.java`, `AdminCreateUserRequest.java`, `AdminAiSettingsRequest.java`
   - `dto/request/ReviewSubmitRequest.java` & `repository/ReviewRepository.java` & `repository/DishImageRepository.java` (nếu kích hoạt đánh giá món & gallery ảnh).
3. **Service & Scheduler vận hành nhà hàng:**
   - `service/ReservationScheduler.java`: Quét định kỳ trạng thái `RESERVED` trước giờ `-60m`, tự động chuyển `NO_SHOW` khi quá giờ hold `15m` (có ghi log/nhả bàn) và cập nhật `VoucherStatus.EXPIRED`.
   - `service/ReportExportService.java` (nếu bổ sung xuất Excel/PDF báo cáo doanh thu, đặt bàn, món bán chạy).
   - `service/DepositRefundService.java` (hoặc mở rộng `ReservationService` + `Payment` để tính cọc, xác nhận thanh toán cọc và chính sách hoàn cọc theo mốc giờ hủy).
4. **Template giao diện còn thiếu cho Khách hàng & Quản trị:**
   - `templates/customer/account/profile.html` (tách khỏi `waiter-profile.html`, hỗ trợ đổi mật khẩu, xem lịch sử đơn ăn & thanh toán).
   - `templates/public/home/dish-detail-fragment` hoặc modal chi tiết món + đánh giá (`Review`).
5. **Bộ test tự động còn thiếu (`src/test/java/vn/edu/fpt/savora/`):**
   - `service/ReservationServiceTest.java` (kiểm tra overlap, vượt sức chứa, đặt cọc/hoàn tiền, chống IDOR hủy đặt bàn, tràn `00:00`).
   - `security/AuthInterceptorSecurityTest.java` (`@SpringBootTest` + `MockMvc` kiểm tra toàn bộ ma trận quyền `GUEST`, `CUSTOMER`, `STAFF`, `CHEF`, `ADMIN`, gồm `/admin`, `/staff`, `/chef` và bypass đuôi `.css`).
   - `service/AdminPortalServiceTest.java` & `service/CloudinaryUploadServiceTest.java`.

---

## 11. Roadmap hoàn thiện project

Thiết kế theo mức độ khả thi cho một Mock Project sinh viên nhưng đảm bảo chuẩn vận hành & bảo mật thực tế:

- **Giai đoạn 1 — Vá P0 Bảo mật, Concurrency & Dữ liệu lõi (Ưu tiên bắt buộc trước khi demo/bảo vệ):**
  1. Bịt lỗ hổng `AuthInterceptor` (`/admin`, `/staff`, `/chef`, suffix bypass), tách quyền `STAFF` vs `CHEF`, bật CSRF, sửa IDOR `cancelCustomerReservation`, bỏ plaintext password fallback & xóa credential hardcode khỏi Git (`rotate` secret).
  2. Chống Stored XSS bằng `escapeHtml`/DOM APIs trong `qr-order.js`, `admin.js`, `home.js` + sanitize tracking header; khóa kiểm tra upload thực chất file trong `CloudinaryUploadService`.
  3. Dùng `findByTableCodeForUpdate` chống race tạo 2 đơn trên cùng bàn QR; chặn `SEAT_BOOKING` đè Walk-in; sửa lỗi `LocalDateTime` qua nửa đêm `00:00`.
  4. Merge nhánh `LongNT` vào `main` sau khi sửa nút `"Sending OTP..."` ở `forgot-password.js`.

- **Giai đoạn 2 — Hoàn thiện Nghiệp vụ Nhà hàng (P1 Core Business):**
  1. **Đặt món trước & Đặt cọc/Hoàn tiền:** Mở `payments.order_id` từ `1-1` sang `N-1`; thêm đặt món trước lúc đặt bàn, tính & thu tiền cọc (VietQR/mô phỏng thanh toán thành công/thất bại), trừ tiền cọc vào hóa đơn cuối ở `checkoutTableOrder`, và quy tắc hoàn cọc khi hủy trước mốc giờ (ví dụ >2h hoàn 100%, <2h mất cọc).
  2. **Chuẩn hóa State Machine & Dữ liệu lịch sử:** Siết state machine Bếp -> Phục vụ -> Thanh toán (`OrderStatus.SERVED` -> `PAID` -> `CLOSED`); sửa logic fallback voucher khi Waiter gỡ; thêm `dish_name_snapshot`, chặn xóa bàn/món đã phát sinh giao dịch; sửa CRUD Voucher/Dish/Table ở Admin.
  3. **Scheduler vận hành (`@Scheduled`):** Tự động chuyển trạng thái bàn sắp đến giờ `-60m`, tự đánh dấu `NO_SHOW` quá 15 phút và hết hạn voucher.

- **Giai đoạn 3 — Hoàn thiện UI/UX, Đánh giá & Báo cáo (P2 Medium):**
  1. Thêm mobile hamburger navigation `< 900px`, di chuyển Toast không bị Chatbot che, sửa filter/alert Chef KDS, sửa biểu đồ 7 ngày & `@media print` cho Admin Dashboard, bỏ hardcode deals trên `view-home.html` và sửa `syncGuestCapacity`.
  2. Tách Profile Khách hàng (kèm đổi mật khẩu & lịch sử hóa đơn/thanh toán), kích hoạt bảng `reviews` (đánh giá món sau khi thanh toán xong thay cho rating giả `4.9`), thống kê Top món bán chạy & tỷ lệ hủy/No-Show.
  3. Diệt các vòng lặp N+1 query chính trên Dashboard Admin & Staff; thay `Map` bằng DTO `@Valid` và chuẩn hóa HTTP status codes + `savora_mysql_schema.sql` + `README.md`.

- **Giai đoạn 4 — Tính năng mở rộng & Tối ưu (P3 Low):**
  1. Xuất báo cáo doanh thu / hóa đơn Excel (`.xlsx`) và PDF.
  2. Quản lý nguyên liệu & định lượng tồn kho cơ bản (trừ kho khi xác nhận chế biến, tự động báo `OUT_OF_STOCK` khi hết nguyên liệu).
  3. Hoàn thiện luồng Takeaway (Mang đi), Rate Limiting (Bucket4j/Redis hoặc in-memory filter), và đồng bộ real-time qua WebSocket/STOMP thay thế polling `2.5s–3s`.

---

## 12. Kết quả build và kiểm thử

### 12.1 Kết quả chạy thực tế trong phiên đánh giá
- **Môi trường đo được:** Java `21.0.10` (Oracle Corporation), Apache Maven `3.9.16`, OS Windows 11.
- **Lệnh thực thi:** `mvn -f Mork_Project_Grop1/pom.xml clean test`
- **Biên dịch:** Thành công `97` source files chính (`src/main/java`) + `8` test files (`src/test/java`) — `0` lỗi compile (`BUILD SUCCESS`, tổng thời gian `49.770 s`).
- **Tổng kết Surefire:** **`Tests run: 33, Failures: 0, Errors: 0, Skipped: 0`**

| Test Suite | Số test | Kết quả | Thời gian | Phạm vi & Giới hạn thực chất |
| :--- | :---: | :---: | :---: | :--- |
| `ChatbotControllersTest` | 2 | Pass | 4.813 s | Standalone `MockMvc` (mock service, **không chạy** `AuthInterceptor`/`SecurityConfig`). |
| `SavoraAiChatbotServiceTest` | 8 | Pass | 1.524 s | Unit test mock repo & `GeminiApiClient` (không gọi Gemini API thật). |
| `ApiResponseTest` | 2 | Pass | 0.007 s | Unit test wrapper `ApiResponse`. |
| `FeedbackControllersTest` | 2 | Pass | 0.538 s | Standalone `MockMvc` (mock service, **không chạy** `AuthInterceptor`). |
| `FeedbackServiceTest` | 5 | Pass | 0.163 s | Unit test mock repo & email service (không gửi SMTP thật). |
| `SavoraIntegrationTest` | 2 | Pass | 17.76 s | `@SpringBootTest` trên H2 `MODE=MySQL` (profile `render`, exclude OAuth2); kiểm tra `/home` & `/api/admin/ai-settings` + `/admin/dashboard`. |
| `AuthForgotPasswordServiceTest` | 5 | Pass | 1.408 s | Unit test OTP `90s`, `1` resend, Mode B lock ngày với `Clock` giả lập & mock repo. |
| `QrOrderServiceWalkInBookingTest` | 7 | Pass | 0.419 s | Unit test rule `60m` Walk-in, tách đơn Walk-in vs Booking, `MARK_NO_SHOW` với mock repo. |

### 12.2 Những hạng mục chưa thể kiểm chứng (không suy đoán kết quả pass)
- **Kết nối & Trigger MySQL 8.0 trực tiếp:** Chưa chạy kiểm thử trực tiếp trên MySQL 8 thật (integration test hiện chạy H2 `MODE=MySQL`, bỏ qua triggers & `ON DELETE SET NULL`/`CASCADE`).
- **Tích hợp dịch vụ bên thứ ba thật:** Chưa thực hiện giao dịch thật với Gmail SMTP, Google OAuth2 callback, Cloudinary upload API, VietQR chuyển khoản ngân hàng thật hay Gemini API live token.
- **Kiểm thử tự động cho Reservation, Admin CRUD, RBAC Security Matrix đầy đủ & E2E trình duyệt:** Chưa có test cho `ReservationService`, `AdminPortalService`, `AuthService.register/loginWithOAuth2`, `AuthInterceptor` full matrix hay browser E2E (`Selenium`/`Playwright`).
- **Môi trường Render Docker runtime:** Chưa kiểm chứng deploy thực tế trên Render container.

---

## 13. Điểm đánh giá từng module (Thang điểm 10)

| Module | Điểm / 10 | Tiêu chí đánh giá | Bằng chứng quan sát thực tế |
| :--- | :---: | :--- | :--- |
| **1. Authentication & Security** | **5.0 / 10** | Xác thực, phân quyền RBAC, bảo mật session/XSS/CSRF, quên mật khẩu. | Có BCrypt, Forgot Password OTP v2 chặt chẽ trên `LongNT` (`5/5` tests), check user `LOCKED` trong `AuthInterceptor`. Nhưng mất điểm nặng vì `SecurityConfig` tắt CSRF & `.permitAll()`, lọt `/admin`/`/staff`/`/chef`, không tách `STAFF`/`CHEF`, plaintext fallback, credential fallback trong Git, IDOR hủy đơn, XSS ở JS. |
| **2. Database Design & Persistence** | **5.8 / 10** | Chuẩn hóa bảng, ràng buộc khóa, index, locking, hiệu năng query. | Có index chính tốt, `BigDecimal(12,2)`, `unit_price` snapshot trên `order_items`, dùng `findByIdForUpdate` ở đặt bàn. Bị trừ vì thiếu 2 bảng AI trong SQL schema, `payments.order_id UNIQUE` bó 1-1 cản trở cọc/split/hoàn tiền, thiếu lock trên `QrOrderService`/`AuthService`, nhiều vòng lặp N+1 và lệch seed đa nguồn. |
| **3. Customer Home & Table Booking** | **6.5 / 10** | Luồng tìm món, kiểm tra bàn realtime, đặt bàn, quản lý booking. | Logic kiểm tra trùng `130m` và UI đặt bàn trực quan. Thiếu chọn món trước, chưa có cọc/hoàn tiền, bỏ qua `adults`/`children` ở backend floor map, bẫy `syncGuestCapacity` trên JS, mock deal tĩnh và không sửa được booking. |
| **4. Table QR Ordering** | **7.0 / 10** | Tiện lợi gọi món tại bàn, đồng bộ bếp & ưu đãi booking. | Quy trình đặt món qua QR đồng bộ ngay sang Staff/Chef, tự gắn deal booking & ẩn voucher cho vãng lai rất gọn (`7/7` tests rule buffer). Còn thiếu khóa dòng chống tạo 2 đơn trùng, bảo vệ token QR, ẩn PII khách khác và escape `innerHTML` chống XSS. |
| **5. Waiter POS & Checkout** | **7.2 / 10** | Điều phối bàn thực tế, phục vụ, thanh toán VietQR/Cash. | Nghiệp vụ bàn rất sát thực tế (`SEAT_WALKIN`, `SEAT_BOOKING`, `MARK_NO_SHOW`, giữ cache VietQR, in bill, phục vụ từng món). Còn lỗi `SEAT_BOOKING` đè Walk-in, tự áp lại voucher đã gỡ, modal thu ngân không tự cập nhật QR khi khách gọi thêm từ QR và hardcode STK cá nhân. |
| **6. Chef KDS** | **7.5 / 10** | Theo dõi hàng đợi bếp, nhóm bàn, cập nhật trạng thái món. | Giao diện Kanban & Group by Table rõ ràng, có timer, batch start cooking và lịch sử `SERVED`. Thiếu kiểm soát state machine không cho đảo/nhảy trạng thái ở backend và lỗi CSS `.alert`/KPI filter `PENDING` ở UI. |
| **7. Admin Dashboard & Analytics** | **6.0 / 10** | Đầy đủ CRUD, biểu đồ doanh thu, nhật ký, xuất báo cáo. | Bao quát nhiều tab (Overview, Invoices, Reservations, Menu, Tables, Vouchers, Users, Tracking, Feedback, AI). Nhưng còn lỗi N+1 nặng, `saveVoucher` ghi đè field, chart 7 ngày cộng sai hóa đơn cũ, XSS trong các bảng `innerHTML`, in bill dính sidebar, thiếu xuất Excel/PDF & báo cáo món bán chạy. |
| **8. AI Chatbot, Feedback & Email** | **7.8 / 10** | Trợ lý AI bám sát domain, gửi nhận Gmail SMTP, quản trị token. | Guardrail chống lạc đề tốt, fallback DB mượt khi tắt Gemini, HTML email đẹp (`17/17` tests controller+service+IT). Vẫn còn gọi mạng đồng bộ trong `@Transactional`, thiếu rate limit API public, một vài chỗ lộ XSS/lỗi cấu hình token fallback. |
| **9. UI/UX, CSS & Responsive** | **6.4 / 10** | Thẩm mỹ Fine Dining, đồng bộ, xử lý state & mobile. | Phong cách Savora đồng nhất (Cream/Espresso + Dark Mode), wording tiếng Anh tự nhiên. Bị trừ do mất menu mobile `< 900px`, toast bị chatbot đè, thiếu spinner/error UI ở Home/QR/Contact, bảng chưa responsive mobile `< 600px` và CSS chết/thiếu. |
| **10. Build, Test & DevOps** | **6.0 / 10** | Độ phủ kiểm thử tự động, tài liệu, khả năng đóng gói deploy. | Build Java 21 / Spring Boot 4 sạch (`33/33` test pass). Nhưng thiếu test cho `ReservationService`, `AdminPortalService`, full RBAC `AuthInterceptor` và UI E2E; `README.md` sai lệch nặng; `render.yaml` dùng H2 file không persistent disk. |

- **Điểm trung bình tổng thể dự án:** **`6.5 / 10`** *(Đạt mức khá tốt cho một Mock Project sinh viên về mặt giao diện và ý tưởng nghiệp vụ nhà hàng, nhưng cần xử lý nhóm lỗ hổng bảo mật P0, khóa đồng thời P0/P1 và hoàn thiện luồng đặt cọc/pre-order/lịch sử trước khi vận hành thực tế hoặc bảo vệ điểm tối đa).*
