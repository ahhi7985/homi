# 03 — Component Design, Financial Snapshots & Transaction Strategy (C4 Level 3)

Tài liệu này định nghĩa cấu trúc phân hệ bên trong ứng dụng **Spring Boot Modular Monolith**, hợp đồng bất biến của **Financial Snapshot**, chiến lược khóa giao dịch chống Deadlock và sơ đồ tuần tự (Sequence Diagrams) cho các luồng nghiệp vụ trọng yếu.

---

## 1. Ranh giới Mô-đun trong Spring Boot (Module Boundaries)

Ứng dụng được tổ chức theo cấu trúc **Package-by-Domain / Modular Monolith** kết hợp **Ports & Adapters** cho các tích hợp ngoại vi. Nghiêm cấm đặt logic nghiệp vụ hoặc phép tính tiền trong `Controller`.

```mermaid
flowchart TB
    subgraph WebLayer["API Presentation Layer (REST Controllers & Webhook Endpoints)"]
        Controllers["REST Controllers (DTO Validation, Auth Principal Extraction, RFC7807 Mapping)"]
    end

    subgraph DomainModules["Core Domain & Application Modules (@Transactional Boundary)"]
        AuthMod["auth (Users, JWT, OwnershipGuard)"]
        PropMod["property (BoardingHouse, Room, Meter, Tariff, MasterBill)"]
        ContractMod["contract (TenantAccount, Contract, Handover, DepositTransaction)"]
        MeterMod["metering (MeterInstallation, MeterReading, AnomalyValidator)"]
        BillMod["billing (Invoice, InvoiceLine, InvoiceAdjustment, SnapshotBuilder)"]
        PayMod["payment (TenantPaymentReport, PaymentTransaction, PaymentAllocation, CreditLedger)"]
        DisputeMod["dispute (Dispute Standard & Exceptional Lifecycle)"]
        AuditMod["audit (Append-Only AuditLog Service)"]
        DemoMod["demo (Isolated Demo Seeder & Sandbox Payment Trigger)"]
    end

    subgraph PortsAdapters["Outbound Ports & Infrastructure Adapters"]
        StoragePort["ObjectStoragePort -> MinioS3StorageAdapter"]
        VisionPort["VisionAiPort -> MultimodalVisionAdapter / FallbackNoOpAdapter"]
        PaymentPort["VietQrPaymentPort -> NapasVietQrAdapter & HmacWebhookVerifier"]
        Repos["Spring Data JPA Scoped Repositories -> PostgreSQL"]
    end

    Controllers --> AuthMod
    Controllers --> PropMod
    Controllers --> ContractMod
    Controllers --> MeterMod
    Controllers --> BillMod
    Controllers --> PayMod
    Controllers --> DisputeMod
    Controllers --> DemoMod

    PropMod --> AuditMod
    ContractMod --> PropMod
    ContractMod --> AuditMod
    MeterMod --> PropMod
    MeterMod --> StoragePort
    MeterMod --> VisionPort
    MeterMod --> AuditMod
    BillMod --> ContractMod
    BillMod --> MeterMod
    BillMod --> PayMod
    BillMod --> DisputeMod
    BillMod --> AuditMod
    PayMod --> PaymentPort
    PayMod --> AuditMod
    DisputeMod --> BillMod
    DisputeMod --> MeterMod
    DisputeMod --> AuditMod

    DomainModules --> Repos
```

### Quy tắc Phụ thuộc Nội bộ (Dependency Rules)
1. **Controller mỏng (Thin Controllers):** Chỉ thực hiện `@Valid` kiểm tra cú pháp Request DTO, trích xuất `AuthenticatedUser` từ `SecurityContext`, ủy quyền cho `ApplicationService` và trả về Response DTO.
2. **Dùng chung một Động cơ Tính tiền Duy nhất:** Mọi phép tính chia ngày dương lịch (`CalendarDayProrator`), tính bậc thang điện/nước (`TariffCalculator`) và làm tròn `BigDecimal` nằm duy nhất trong module `billing` — cấm viết lặp lại công thức tính nhẩm ở Frontend hay ở các service khác.
3. **Cô lập Tích hợp Ngoại vi:** Các module nghiệp vụ chỉ gọi qua interface `ObjectStoragePort`, `VisionAiPort`, `VietQrPaymentPort` — không phụ thuộc trực tiếp vào SDK của AWS/MinIO, Gemini/OpenAI hay một cổng thanh toán cụ thể.

---

## 2. Kiến trúc Financial Snapshot Bất biến (Mục 2.3)

Khi một hóa đơn chuyển từ `DRAFT` sang `ISSUED`, hệ thống đóng băng toàn bộ dữ liệu đầu vào và kết quả tính toán thành hai lớp lưu trữ bổ trợ lẫn nhau trong PostgreSQL:
1. **Các cột cấu trúc trên `Invoice` và `InvoiceLine`:** Phục vụ truy vấn tài chính, tổng hợp số dư và kiểm tra ràng buộc bằng kiểu `NUMERIC(15, 0)` / `NUMERIC(15, 2)` ánh xạ sang `BigDecimal`.
2. **Tài liệu `calculation_snapshot` (`JSONB` bất biến gắn trên `Invoice`):** Chứa bản chụp hoàn chỉnh không bao giờ thay đổi để có thể hiển thị và kiểm toán lại 100% phép tính sau nhiều năm, kể cả khi Chủ trọ đã đổi bảng giá điện 10 lần hoặc khách đã gia hạn hợp đồng giá mới:
   * **Thông tin kỳ & hợp đồng:** `billing_period`, `period_start`, `period_end`, `calendar_days_in_month` (`28/29/30/31`), `chargeable_days`, `contract_id`, `agreed_monthly_rent_snapshot`, `registered_occupants_snapshot`, `rounding_mode` (`HALF_UP_1_VND`).
   * **Chi tiết điện & nước đa phân đoạn:** Danh sách từng đoạn `MeterInstallation` tham gia kỳ đó (`meter_installation_id`, `meter_serial`, `start_reading_id`, `start_value`, `start_photo_sha256`, `end_reading_id`, `end_value`, `end_photo_sha256`, `segment_consumption`), tổng sản lượng.
   * **Chi tiết biểu giá áp dụng:** `tariff_id`, `tariff_version`, `pricing_method` (`REGULATED_RENTAL_ELECTRICITY` / `PROGRESSIVE_TIERED` / `FLAT`), hệ số định mức hộ (`occupants / 4`), bảng phân bổ từng bậc (`tier_index`, `from_unit`, `to_unit`, `quota_units`, `consumed_units`, `unit_price`, `vat_rate`, `tier_subtotal`).
   * **Phí dịch vụ, Credit & Tổng kết:** Danh sách `service_fees`, `gross_total`, `credit_applied_at_issuance` (tham chiếu `credit_ledger_entry_id`), `net_payable_at_issuance`.

---

## 3. Chiến lược Giao dịch & Thứ tự Khóa Chống Deadlock (Transaction & Locking)

* **Mức cô lập mặc định:** `READ COMMITTED` của PostgreSQL kết hợp **Khóa dòng bi quan tường minh (`SELECT ... FOR UPDATE`)** tại các điểm ghi nhạy cảm (tốt hơn `SERIALIZABLE` toàn cục vốn dễ gây lỗi retry hàng loạt cho người dùng).
* **Không giữ DB Transaction khi gọi mạng ra ngoài:** Khi upload ảnh công tơ, Backend lưu ảnh lên MinIO và gọi Vision AI **bên ngoài** DB Transaction ngắn (hoặc tách thành 2 Transaction ngắn: Tx1 lưu `SUBMITTED` + metadata ảnh → gọi Vision AI → Tx2 cập nhật kết quả AI và trạng thái `AI_VERIFIED` / `PENDING_REVIEW`), tuyệt đối không giữ kết nối HikariCP trong 5 giây chờ LLM phản hồi.
* **Thứ tự Khóa Cố định (Canonical Lock Ordering) để không bao giờ xảy ra Deadlock:**
  1. `BoardingHouse` / `Room`
  2. `Contract`
  3. `MeterInstallation`
  4. `PaymentTransaction`
  5. `Invoice`
  6. `TenantAccount` (chứa số dư `CreditLedger` đồng bộ)

---

## 4. Sơ đồ Tuần tự cho 4 Luồng Nghiệp vụ Cốt lõi (Sequence Diagrams)

### 4.1. Kích hoạt Nhận phòng Đồng bộ Nguyên tử (`Move-in & Room Occupancy`)

```mermaid
sequenceDiagram
    actor Landlord
    participant API as ContractController
    participant Svc as ContractLifecycleService
    participant DB as PostgreSQL
    participant Audit as AuditLogService

    Landlord->>API: POST /api/v1/contracts/{id}/activate
    API->>Svc: activateContract(landlordId, contractId)
    Svc->>DB: BEGIN TRANSACTION
    Svc->>DB: SELECT Contract + Room FOR UPDATE (verify landlord ownership)
    Svc->>DB: Verify RoomStatus == AVAILABLE & no overlapping ACTIVE Contract
    Svc->>DB: Verify DepositTransaction(INITIAL_COLLECTION) & Handover MeterReadings == APPROVED
    Svc->>DB: UPDATE Contract SET status = 'ACTIVE'
    Svc->>DB: UPDATE Room SET status = 'OCCUPIED'
    Svc->>Audit: appendLog(CONTRACT_ACTIVATED, oldState, newState)
    Audit->>DB: INSERT INTO audit_logs
    Svc->>DB: COMMIT
    Svc-->>API: ActivatedContractResponse
    API-->>Landlord: 200 OK
```

### 4.2. Ghi số Điện/Nước 4 Lớp (Tách I/O Ngoại vi khỏi DB Transaction)

```mermaid
sequenceDiagram
    actor Submitter as Tenant or Landlord
    participant SPA as React SPA (Canvas Check)
    participant API as MeterReadingController
    participant Svc as MeterReadingWorkflowService
    participant Store as MinIO / S3 Adapter
    participant AI as VisionAiAdapter
    participant DB as PostgreSQL

    Submitter->>SPA: Chup anh mat dong ho
    SPA->>SPA: Kiem tra Laplacian Blur & Glare (< 50ms)
    SPA->>API: POST /api/v1/meter-installations/{id}/readings (Multipart Image)
    API->>Svc: submitReading(actor, installationId, imageStream, manualOverride)
    Svc->>DB: Verify ownership & installation.status == ACTIVE
    Svc->>Svc: Validate MIME magic bytes & compute SHA-256 stream
    Svc->>Store: PutObject(immutableOriginalKey, bytes)
    Svc->>DB: Tx1 - INSERT ImageMetadata(ORIGINAL) & MeterReading(SUBMITTED)
    Svc->>AI: recognizeDigits(imageBytes) [Timeout 8s]
    alt Vision AI phan hoi thanh cong
        AI-->>Svc: ReadingResult(rawDigits, confidenceScore)
    else Vision AI timeout hoac loi mang
        AI-->>Svc: FallbackResult(unreadable, confidence = 0.0)
    end
    Svc->>DB: Tx2 - Lock MeterInstallation, run Monotonic + ColdStart Anomaly + MakerChecker rules
    Svc->>DB: UPDATE MeterReading -> AI_VERIFIED / APPROVED / PENDING_REVIEW (+ AuditLog if edited)
    Svc-->>API: MeterReadingResponse
    API-->>Submitter: 201 Created
```

### 4.3. Phát hành Hóa đơn, Chốt Financial Snapshot & Tự động Trừ `CreditLedger`

```mermaid
sequenceDiagram
    actor Landlord
    participant API as InvoiceController
    participant Svc as InvoiceIssuanceService
    participant DB as PostgreSQL

    Landlord->>API: POST /api/v1/invoices/{id}/issue
    API->>Svc: issueInvoice(landlordId, invoiceId)
    Svc->>DB: BEGIN TRANSACTION
    Svc->>DB: Lock Invoice (DRAFT) & TenantAccount FOR UPDATE
    Svc->>DB: Verify all MeterInstallation segments APPROVED & 0 active Disputes
    Svc->>Svc: Build immutable calculation_snapshot JSONB + VietQR reference
    alt TenantAccount.creditBalance > 0
        Svc->>Svc: applyAmount = min(creditBalance, invoiceTotal)
        Svc->>DB: INSERT CreditLedger(CREDIT_APPLIED_TO_INVOICE, -applyAmount)
        Svc->>DB: UPDATE TenantAccount SET credit_balance = credit_balance - applyAmount
    end
    Svc->>DB: UPDATE Invoice SET invoice_status='ISSUED', payment_status=UNPAID/PARTIALLY_PAID/PAID, published_at=NOW()
    Svc->>DB: INSERT AuditLog(INVOICE_ISSUED)
    Svc->>DB: COMMIT
    Svc-->>API: IssuedInvoiceResponse (with VietQR payload)
    API-->>Landlord: 200 OK
```

### 4.4. Đối soát Webhook VietQR Chống trùng, Phân bổ Thanh toán & Tiền dư vào `CreditLedger`

```mermaid
sequenceDiagram
    participant Bank as VietQR Webhook Provider
    participant API as PaymentWebhookController
    participant Svc as PaymentReconciliationService
    participant DB as PostgreSQL

    Bank->>API: POST /api/v1/webhooks/vietqr (Payload + X-Signature HMAC)
    API->>Svc: handleWebhook(rawPayload, signature)
    Svc->>Svc: Verify HMAC-SHA256 signature (reject 401 if invalid)
    Svc->>DB: BEGIN TRANSACTION
    Svc->>DB: Check UNIQUE(provider, bank_account, external_tx_id)
    alt Giao dich da xu ly truoc do (Duplicate Webhook)
        Svc->>DB: ROLLBACK / NO-OP
        Svc-->>API: DuplicateIgnored
        API-->>Bank: 200 OK (Idempotent Ack)
    else Giao dich moi
        Svc->>DB: Match Invoice by vietqr_reference
        alt Khong tim thay ma hoa don hop le
            Svc->>DB: INSERT PaymentTransaction(UNMATCHED)
        else Khop hoa don ISSUED
            Svc->>DB: Lock PaymentTransaction -> Lock Invoice -> Lock TenantAccount FOR UPDATE
            Svc->>Svc: alloc = min(txAmount, invoiceOutstanding); excess = txAmount - alloc
            Svc->>DB: INSERT PaymentTransaction(FULLY_ALLOCATED) & PaymentAllocation(alloc)
            Svc->>DB: UPDATE Invoice paid_amount & payment_status (PARTIALLY_PAID or PAID)
            opt Co tien chuyen thua (excess > 0)
                Svc->>DB: INSERT CreditLedger(PAYMENT_OVERPAYMENT_CREDIT, +excess)
                Svc->>DB: UPDATE TenantAccount SET credit_balance = credit_balance + excess
            end
            Svc->>DB: INSERT AuditLog(PAYMENT_RECONCILED)
        end
        Svc->>DB: COMMIT
        Svc-->>API: Reconciled
        API-->>Bank: 200 OK
    end
```
