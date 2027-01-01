# Homi — Nền tảng Quản lý Nhà trọ Thông minh & Chốt Điện Nước Vision AI

**Homi** là hệ thống quản lý vận hành nhà trọ quy mô vừa và nhỏ (**5–30 phòng**), tập trung giải quyết bài toán **ghi nhận chỉ số điện/nước bằng hình ảnh tích hợp Vision AI**, **tính hóa đơn tự động chuẩn xác**, **đối soát thanh toán VietQR** và **bảo toàn lịch sử tài chính – kiểm toán (Audit Trail)**.

---

## Lộ trình Triển khai Kỷ luật (4-Phase Engineering Roadmap)

Dự án được phát triển theo nguyên tắc: **Business Correctness → Architecture Correctness → Database Correctness → Working Software**.

- [x] **Phase 1 — MVP Scope, Business Specification & State Machines** (`docs/business/`)
- [x] **Phase 2 — System Architecture & Sensitive Data Decisions** (`docs/architecture/`)
- [x] **Phase 3 — PostgreSQL ERD & Flyway Migrations** (`docs/database/`, `backend/src/main/resources/db/migration/`)
- [x] **Phase 4 — Walking Skeleton & Full-Stack Implementation (Backend M0–M4 + Frontend Homi)**
  - [x] Milestone 0: Docker Compose (`PostgreSQL 16` + `pgsty/minio`), Spring Boot `4.1.3` Foundation, React/TS Shell, GitHub Actions CI
  - [x] Milestone 1: Authentication, Multi-tenancy, Boarding House, Room, Contract, Deposit Ledger & Emergency Maintenance
  - [x] Milestone 2: Meter Installation & Replacement, SHA-256 Media, Vision AI Outbox, Anomaly & Maker–Checker
  - [x] Milestone 3: Immutable Invoicing, Legal Electricity Rules, VietQR Payments, CreditLedger, Disputes & Adjustments
  - [x] Milestone 4: Isolated 1-Click Recruiter Demo (`is_demo = true`) & Full Homi React/TypeScript UI (5F-style Layout)

---

## Cấu trúc Thư mục Dự án

```text
homi/
├── backend/              # Java 21 + Spring Boot 4.1.3 (mở bằng IntelliJ IDEA)
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/sbh/
│       │   ├── identity/       # Xác thực: User, JWT, Refresh Token Rotation
│       │   ├── property/       # Chủ trọ, Khu trọ, Phòng, Đồng hồ
│       │   ├── media/          # Lưu trữ ảnh riêng tư (MinIO / S3)
│       │   ├── orchestration/  # Điều phối Use-Case giữa nhiều module
│       │   └── shared/         # Bảo mật, Xử lý lỗi RFC 7807, Correlation ID
│       ├── main/resources/db/migration/V1__init_schema.sql
│       └── test/java/com/sbh/
├── frontend/             # React 19 + TypeScript + Vite (mở bằng VS Code)
│   ├── package.json
│   └── src/
├── docs/                 # Tài liệu Nghiệp vụ, Kiến trúc & Database (Phase 1–3)
├── infra/postgres/       # Script khởi tạo role PostgreSQL `sbh_app`
└── docker-compose.yml    # Chạy PostgreSQL 16 + MinIO cục bộ
```

## Hướng dẫn Chạy Cục bộ (Local Development)

### 1. Yêu cầu môi trường
- **Docker Desktop** (chạy `PostgreSQL 16` và `MinIO`)
- **Java 21 LTS (Temurin)** & **Maven 3.9+**
- **Node.js 22 LTS** & **npm**

### 2. Khởi tạo biến môi trường & hạ tầng Docker
```bash
cp .env.example .env
docker compose up -d
```
- **PostgreSQL 16:** `localhost:5432` (tự tạo runtime role `sbh_app` qua `infra/postgres/init-roles.sql`)
- **MinIO S3 API:** `http://localhost:9000` (bucket riêng tư `sbh-private` do `minio-init` tự tạo)
- **MinIO Console:** `http://localhost:9001`

### 3. Chạy Backend (Spring Boot `4.1.3`, Flyway `12.4.0`, `ddl-auto=validate`)
```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```
- Health & Readiness: `http://localhost:8080/actuator/health/readiness`
- System Ping: `http://localhost:8080/api/v1/system/ping`

### 4. Chạy Frontend (React + TypeScript + Vite)
```bash
cd frontend
npm install
npm run dev
```
- Mở trình duyệt tại: `http://localhost:5173`

### 5. Chạy toàn bộ kiểm thử tự động
```bash
cd backend && mvn -B test
cd ../frontend && npm run typecheck && npm run build
```

---

## Cấu trúc Tài liệu Nghiệp vụ (Phase 1)

| Tài liệu | Mô tả |
| :--- | :--- |
| [`docs/business/01-mvp-overview.md`](docs/business/01-mvp-overview.md) | Tổng quan MVP 1 trang: mục tiêu, đối tượng, 6 mô-đun cốt lõi, ma trận quyền hạn, phạm vi loại trừ. |
| [`docs/business/02-business-specification.md`](docs/business/02-business-specification.md) | Đặc tả nghiệp vụ chi tiết: 13 quy trình vận hành, thay đồng hồ, sổ cái `CreditLedger` & `DepositTransaction`, tuân thủ giá điện. |
| [`docs/business/03-state-machines.md`](docs/business/03-state-machines.md) | Hệ thống máy trạng thái Mermaid (`stateDiagram-v2`) đồng bộ và bảng điều kiện chuyển trạng thái. |
| [`docs/business/04-business-rules.md`](docs/business/04-business-rules.md) | 22 quy tắc nghiệp vụ bất biến (`BR-01` – `BR-22`) phân tầng thực thi (`Database`, `Transaction`, `Service`, `Scheduled Job`). |
| [`docs/business/05-acceptance-tests.md`](docs/business/05-acceptance-tests.md) | 20 kịch bản kiểm thử chấp nhận cốt lõi (`AT-01` – `AT-20`). |
| [`docs/business/06-maintenance-addendum-v1.1.md`](docs/business/06-maintenance-addendum-v1.1.md) | **Phụ lục v1.1 (Mở rộng M1):** Yêu cầu sửa chữa & Quản lý sự cố khẩn cấp (`MR-01` – `MR-12`, `MR-AT-01` – `MR-AT-15`). |
| [`docs/project/implementation-roadmap.md`](docs/project/implementation-roadmap.md) | Kế hoạch thực thi chi tiết theo Milestones & danh mục công việc. |

---

## Công nghệ Cốt lõi (Pinned Stack — Phase 2 Final)

* **Backend:** Java 21 LTS, Spring Boot `4.1.3` BOM (`Spring Framework 7.0.11`, `Spring Security 7.1.3`, `Hibernate 7.4.15.Final` với `ddl-auto=validate`, `Flyway 12.4.0`, `Testcontainers 2.0.5`), Spring Modulith `2.1.3`, ArchUnit `1.5.1`
* **Database & Storage:** PostgreSQL 16 (Transactional Ledgers, Snapshots & Lease-Protected Outbox), MinIO (Dev) / S3-compatible Private Object Storage via AWS SDK for Java v2 BOM (`2.61.7`)
* **Frontend:** React + TypeScript, Advisory HTML5 Canvas Blur & Glare Helper
* **CI/CD & Runtime:** Docker Compose, Testcontainers, GitHub Actions

---

## Cấu trúc Tài liệu Kiến trúc (Phase 2)

| Tài liệu | Mô tả |
| :--- | :--- |
| [`docs/architecture/01-system-context.md`](docs/architecture/01-system-context.md) | Chốt phiên bản `Spring Boot 4.1.3` (`P0-01`) & Sơ đồ C4 Level 1 System Context. |
| [`docs/architecture/02-container-diagram.md`](docs/architecture/02-container-diagram.md) | Sơ đồ C4 Level 2 Container (Internal Outbox/Polling Workers) & Health Probes 3 tầng (`P2-01`). |
| [`docs/architecture/03-component-design.md`](docs/architecture/03-component-design.md) | Ranh giới 9 Module (`Spring Modulith`), Khóa dòng `UUID ASC` (`P1-02`) & Phương trình Đối soát Tài chính (`P1-05`, `P1-07`). |
| [`docs/architecture/04-security-and-multitenancy.md`](docs/architecture/04-security-and-multitenancy.md) | Phân tách `Tenant` – `User` – `TenantAccount` (`P1-04`), Multi-tenancy & Bảo vệ Dữ liệu Cá nhân *Luật 91/2025/QH15* (`P1-06`). |
| [`docs/architecture/05-storage-and-integrations.md`](docs/architecture/05-storage-and-integrations.md) | Khóa ngoại `ImageMetadata` (`P1-03`), Thu hồi ảnh mồ côi & Outbox AI (`P1-01`), SePay/Casso Webhook + Polling (`P0-02`), Định mức Điện *Thông tư 60/2025/TT-BCT* (`P0-03`). |
| [`docs/architecture/06-deployment-design.md`](docs/architecture/06-deployment-design.md) | PII Log Redaction, `RFC 7807`, Đối soát đêm chỉ đọc, Deployment, Quyết định Mở & Phase 2 Approval Gate. |
| [`docs/architecture/07-sequence-diagrams.md`](docs/architecture/07-sequence-diagrams.md) | Trọn bộ 12 Sequence Diagrams cho toàn bộ luồng nghiệp vụ & bất đồng bộ. |
| [`docs/architecture/08-maintenance-architecture.md`](docs/architecture/08-maintenance-architecture.md) | Kiến trúc Bounded Context `com.sbh.maintenance`, 8 Sequence Diagrams bảo trì, cảnh báo điện `EMERGENCY` & Prerequisites cho Phase 3 DB. |

---

## Cấu trúc Tài liệu Cơ sở Dữ liệu & Flyway (Phase 3)

| Tài liệu / Script | Mô tả |
| :--- | :--- |
| [`docs/database/01-erd.md`](docs/database/01-erd.md) | Ma trận sở hữu 11 modules (**43 bảng vật lý**), Sơ đồ `erDiagram`, giải quyết Single-Source-of-Truth & Controlled Denormalization. |
| [`docs/database/02-data-dictionary.md`](docs/database/02-data-dictionary.md) | Từ điển dữ liệu đầy đủ cho 43 bảng (PK, Composite Multi-Tenant & Demo FKs, `NUMERIC`, `billing_period DATE`, AES-256-GCM). |
| [`docs/database/03-constraints-and-indexes.md`](docs/database/03-constraints-and-indexes.md) | Ma trận Composite FK, Partial Unique Index, GiST Exclusion (`[)`), 10 nhóm Triggers, Index Strategy & Truy vết `BR-01..38` / `MR-01..12`. |
| [`docs/database/04-migration-guide.md`](docs/database/04-migration-guide.md) | Chính sách Flyway `12.4.0`, `Hibernate 7.4.15.Final` (`ddl-auto=validate`), Least-Privilege `sbh_app` Role & Hướng dẫn chạy 33 bài test. |
| [`src/main/resources/db/migration/V1__init_schema.sql`](src/main/resources/db/migration/V1__init_schema.sql) | Script DDL khởi tạo toàn bộ 43 bảng PostgreSQL 16, Triggers bất biến sổ cái/hóa đơn & phân quyền `sbh_app`. |
| [`docs/database/phase3-verifier/`](docs/database/phase3-verifier/) | Bộ **33 kịch bản kiểm thử tích hợp & đa luồng (`CountDownLatch`)** chạy thực tế với Testcontainers PostgreSQL 16 + Hibernate `ddl-auto=validate`. |
| [`docs/database/verify_v1_constraints.sql`](docs/database/verify_v1_constraints.sql) | Kịch bản SQL Smoke Verification kiểm đếm đúng 43 bảng & chèn luồng cốt lõi trên PostgreSQL 16. |
