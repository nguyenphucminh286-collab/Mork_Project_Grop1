# Savora Fine Dining & Lounge — Restaurant Management System

**Savora** is a web-based Restaurant Management System built with **Java 21 + Spring Boot 4.1.2 + Thymeleaf + MySQL 8.0 / H2 + HTML/CSS/JS**.

---

## 1. Tech Stack

- **Backend:** Java 21, Spring Boot `4.1.2` (`spring-boot-starter-webmvc`, `spring-boot-starter-thymeleaf`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-security`, `spring-boot-starter-oauth2-client`)
- **Database:** MySQL 8.0 (`savora_db`, default profile) and H2 in MySQL compatibility mode (`render` profile & test suite)
- **Libraries:** Lombok `1.18.46`, MapStruct `1.6.3`, jBCrypt `0.4`, Cloudinary `1.39.0`, Jakarta Mail `2.1.5` / Angus Mail `2.0.3`
- **Frontend:** Thymeleaf SSR templates, Vanilla CSS & JavaScript (`src/main/resources/static/assets/`)
- **Server Port:** `http://localhost:8080` (overrideable via `PORT` / `SERVER_PORT`)

---

## 2. Core Features & Portals

- **Public & Customer Experience (`/home`, `/contact`, `/customer/**`):**
  - Live floor map and real-time table availability filtering by date, arrival time (10:30–21:00, 120m dining + 10m cleaning turnaround), zone, and party size (`adults + children <= capacity`).
  - Online reservations with optional **Visual Pre-Order Menu** (50% dish deposit), VIP / group (`>= 6` guests) 200,000 VND hold deposit, event/occasion discounts (`Birthday -15%`, `Anniversary -10%`, `Business -10%`, `Dating -5%`), and active promotional vouchers.
  - **Savora Wallet (`/customer/wallet`):** MBBank VietQR top-up with SePay webhook auto-verification (`1–2s` silent polling & confirmation animation), instant deposit settlement, and automatic `100%` refund to Wallet on cancellations `>= 2` hours prior.
  - **Dedicated Customer Account Profile (`/customer/profile`)** and **3-step Email OTP Password Reset (`/forgot-password`)**, plus **Email/Password** and **Google OAuth2** sign-in.
  - **Domain-Locked Savora AI Concierge:** Gemini-powered + local fallback assistant with live menu/table/voucher awareness and signed-in customer recognition.
- **Table QR Dine-In Ordering (`/qr/table/{tableCode}?token=...`):**
  - Token-secured table menu with mobile-first 2-column dish grid, sticky glass order bar & drawer, sold-out visibility (`OUT_OF_STOCK` disabled), live kitchen progress polling, VietQR / Cash settlement, and **1–5★ Dish Ratings** after serving.
- **Waiter Portal (`/staff/tables`) & Chef Kitchen Display (`/staff/kitchen`):**
  - Role-separated Waiter floor management (Today & Upcoming bookings, Walk-in 60m safety lock, Early check-in, Voucher & Event Discount billing modal, VietQR / Cash checkout) and Chef KDS (Kanban + Group by Table views, KPI status filters, batch cook controls).
- **Admin Dashboard (`/admin/dashboard`):**
  - Style 3 gallery views for Menu Dishes & Tables/QR with pagination and modal editors, Voucher management, Live Table Orders monitor, Wallet & Deposit queue, Analytics, User Activity Logs, and AI configuration/usage logs.

---

## 3. Project Structure

```text
src/main/java/vn/edu/fpt/savora/
├── common/         # Shared API response wrapper
├── config/         # SecurityConfig, WebMvcConfig, SavoraDatabaseSeeder, schema migration
├── controller/     # auth/, customer/, publicpage/, qr/, staff/, admin/
├── dto/            # request/, response/
├── entity/         # 19 JPA entities
├── enums/          # 16 domain enums
├── exception/      # AppException, ErrorCode, GlobalExceptionHandler
├── mapper/         # MapStruct mappers
├── repository/     # 18 Spring Data JPA repositories
├── scheduler/      # Scheduled reservation/payment/voucher expiration jobs
├── security/       # AuthInterceptor, SessionSecurityBridgeFilter, CSRF filter, PasswordUtils
└── service/        # 14 business & integration services

src/main/resources/
├── application.yml           # Default MySQL config (port 8080)
├── application-render.yml    # H2 file DB profile (`SPRING_PROFILES_ACTIVE=render`)
├── application-oauth2.yml    # Google OAuth2 client settings
├── static/assets/            # css/, js/, images/
└── templates/                # Thymeleaf pages & fragments
```

---

## 4. Running Locally & Testing

### Prerequisites
- JDK 21+
- Maven 3.9+
- MySQL 8.0+ (for default profile) or run with `-Dspring-boot.run.profiles=render` for zero-setup H2

### Run Application
```bash
# Default MySQL profile (jdbc:mysql://localhost:3306/savora_db)
mvn spring-boot:run

# Quick H2 profile without local MySQL
mvn spring-boot:run -Dspring-boot.run.profiles=render
```

Open `http://localhost:8080`. Sensitive local overrides (such as `GOOGLE_CLIENT_SECRET`, `email.sender`, `email.password`) belong in gitignored `src/main/resources/application-local.properties` or environment variables (`DB_PASSWORD`, `GEMINI_API_KEY`, `MODA_EMAIL_SENDER`, `MODA_EMAIL_PASSWORD`, `BREVO_API_KEY`, `EMAIL_WEBHOOK_URL`, `EMAIL_WEBHOOK_SECRET`, `SAVORA_SEPAY_WEBHOOK_API_KEY`). For Render Free (where outbound SMTP port 587 is blocked), configure HTTPS delivery via `EMAIL_WEBHOOK_URL` (Google Apps Script) or `BREVO_API_KEY`.

### Demo Accounts (Seeded on Empty DB, Password: `123456`)
- **Admin:** `admin@savora.vn`
- **Staff (Waiter):** `staff@savora.vn`
- **Chef:** `chef@savora.vn`
- **Customer:** `customer@savora.vn`

### Run Test Suite
```bash
mvn test -B
```
