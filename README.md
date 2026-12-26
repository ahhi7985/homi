# Smart Boarding House — Utility Photo Billing & Rental Management MVP

Hệ thống quản lý nhà trọ quy mô vừa và nhỏ (**5–30 phòng**), tập trung giải quyết bài toán **ghi nhận chỉ số điện/nước bằng hình ảnh tích hợp Vision AI**, **tính hóa đơn tự động chuẩn xác**, **đối soát thanh toán VietQR** và **bảo toàn lịch sử tài chính – kiểm toán (Audit Trail)**.

---

## Lộ trình Triển khai Kỷ luật (4-Phase Engineering Roadmap)

Dự án được phát triển theo nguyên tắc: **Business Correctness → Architecture Correctness → Database Correctness → Working Software**.

- [x] **Phase 1 — MVP Scope, Business Specification & State Machines** (`docs/business/`)
- [x] **Phase 2 — System Architecture & Sensitive Data Decisions** (`docs/architecture/`)
- [ ] **Phase 3 — PostgreSQL ERD & Flyway Migrations** (`docs/database/`, `src/main/resources/db/migration/`)
- [ ] **Phase 4 — Walking Skeleton & Vertical Slice Development**
  - Milestone 0: Docker Compose (`PostgreSQL` + `MinIO`), Spring Boot Foundation, GitHub Actions CI
  - Milestone 1: Authentication, Multi-tenancy, Boarding House, Room & Contract Lifecycle
  - Milestone 2: Meter Installation, Photo Upload, Vision AI Adapter, Anomaly & Maker–Checker
  - Milestone 3: Immutable Invoicing, Legal Electricity Rules, VietQR Webhook, Credit & Deposit Ledgers
  - Milestone 4: Isolated 1-Click Recruiter Demo & End-to-End Security/Financial Verification

---

## Cấu trúc Tài liệu Nghiệp vụ (Phase 1)

| Tài liệu | Mô tả |
| :--- | :--- |
| [`docs/business/01-mvp-overview.md`](docs/business/01-mvp-overview.md) | Tổng quan MVP 1 trang: mục tiêu, đối tượng, 6 mô-đun cốt lõi, ma trận quyền hạn, phạm vi loại trừ. |
| [`docs/business/02-business-specification.md`](docs/business/02-business-specification.md) | Đặc tả nghiệp vụ chi tiết: 13 quy trình vận hành, thay đồng hồ, sổ cái `CreditLedger` & `DepositTransaction`, tuân thủ giá điện. |
| [`docs/business/03-state-machines.md`](docs/business/03-state-machines.md) | Hệ thống máy trạng thái Mermaid (`stateDiagram-v2`) đồng bộ và bảng điều kiện chuyển trạng thái. |
| [`docs/business/04-business-rules.md`](docs/business/04-business-rules.md) | 22 quy tắc nghiệp vụ bất biến (`BR-01` – `BR-22`) phân tầng thực thi (`Database`, `Transaction`, `Service`, `Scheduled Job`). |
| [`docs/business/05-acceptance-tests.md`](docs/business/05-acceptance-tests.md) | 20 kịch bản kiểm thử chấp nhận nghiệp vụ (`Given / When / Then`) cho toàn bộ luồng tài chính & bảo mật. |
| [`docs/project/implementation-roadmap.md`](docs/project/implementation-roadmap.md) | Kế hoạch thực thi chi tiết theo Milestones & danh mục công việc. |

---

## Công nghệ Cốt lõi (Planned Stack)

* **Backend:** Java 21, Spring Boot 3.x, Spring Security, Spring Data JPA (`ddl-auto=validate`), Flyway
* **Database & Storage:** PostgreSQL (Transactional & Ledger Integrity), MinIO / S3-compatible Object Storage (Original Photo Evidence)
* **Frontend:** React + TypeScript, HTML5 Canvas (Client-side Blur & Glare Check)
* **CI/CD & Runtime:** Docker Compose, GitHub Actions
