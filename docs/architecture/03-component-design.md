# 03 — 9+1 Module Architecture, Acyclic DAG, Locking & Adjustment Accounting (C4 Level 3)

Tài liệu này định nghĩa **Kiến trúc 9 Business Modules + 1 Shared Technical `media` Module + Tầng Điều phối Use-Case không chu trình (Mục 5 — Required Documents 2, 5, 6)**, **Chiến lược Khóa dòng & Cưỡng chế Ràng buộc Tổng hợp (Mục 7 — Required Document 15)**, và **Mô hình Kế toán `InvoiceAdjustment` & Đối soát hoàn chỉnh (Mục 8 — Required Document 11)**.

---

## 1. Kiến trúc 9 Business Modules + 1 Technical `media` Module + Use-Case Orchestration (Mục 5)

### 1.1. Ba Hiệu chỉnh Ranh giới Sở hữu Quan trọng
1. **Bổ sung Technical Infrastructure Module `media` (`com.sbh.media` — Mục 5.1):**
   * Giữ nguyên 6 mô-đun nghiệp vụ MVP và 9 mô-đun miền kinh doanh (`auth`, `property`, `contract`, `metering`, `billing`, `payment`, `dispute`, `audit`, `demo`).
   * Tách `image_metadata`, `ObjectStoragePort`, `S3ObjectStorageAdapter`, luồng upload 2 pha `UPLOADING -> COMMITTED -> DELETING -> DELETED`, băm `SHA-256`, xóa EXIF và tạo Presigned URL từ `metering` sang module hạ tầng dùng chung **`media`**.
   * **Quy tắc ủy quyền ảnh bắt buộc (`Business-First Image Auth`):** Module `media` không chứa logic nghiệp vụ nhà trọ và không tự quyết định ai được xem ảnh. Khi người dùng yêu cầu xem ảnh, **module nghiệp vụ sở hữu bản ghi gốc** (`metering`, `contract`, `property`, `payment`, `dispute`) phải kiểm tra quyền sở hữu bản ghi đó trước, sau đó mới gọi `MediaFacade.generatePresignedReadUrl(imageId)`.
2. **Chuyển `LandlordBankAccount` sang `payment` (Mục 5.2):**
   * Toàn bộ cấu hình tài khoản ngân hàng nhận tiền, ánh xạ nhà cung cấp chính (`primary_provider`: `SEPAY` | `CASSO` | `NONE_MANUAL`) và con trỏ đồng bộ Polling thuộc quyền sở hữu độc quyền của module **`payment`**.
3. **Phối hợp `TenantAccount` (`contract`) – `CreditLedger` (`payment`) & Triệt tiêu Chu trình bằng Use-Case Orchestration (Mục 5.3):**
   * `contract` sở hữu định danh `TenantAccount` và cung cấp cổng công khai `TenantAccountLockFacade` (khóa dòng `FOR UPDATE` và đồng bộ số dư cache). `payment` sở hữu bảng `credit_ledger`, **cấm tuyệt đối** `payment` chọc thẳng vào JPA Repository nội bộ của `contract`.
   * **Tầng Điều phối Ứng dụng Mỏng (`com.sbh.orchestration`):** Đặt ngay bên dưới Controllers và bên trên 9 domain modules để điều phối các giao dịch xuyên module (`ActivateContractUseCase`, `IssueInvoiceUseCase`, `ReconcilePaymentUseCase`, `ApproveInvoiceAdjustmentUseCase`, `CompleteMoveOutUseCase`) trong 1 `@Transactional` mà **không để `billing` và `payment` gọi vòng qua lại nhau** và **không viết lặp bất kỳ công thức nghiệp vụ nào tại tầng điều phối**.
   * **Đảo ngược phụ thuộc `DisputeQueryPort`:** Interface `DisputeQueryPort` nằm ở gói công khai của `billing`; module `dispute` triển khai interface này (`dispute -> billing` một chiều, `billing` không import bất kỳ gói nào của `dispute`).

### 1.2. Sơ đồ Thành phần C4 Level 3 & Đồ thị Phụ thuộc Không Chu trình (DAG)

```mermaid
flowchart TB
    Ctrls["Thin REST & Webhook Controllers (No Business Logic, No Repository Access)"]
    Orch["Stateless Application Use-Case Orchestration Layer (com.sbh.orchestration - @Transactional Coordinator)"]

    subgraph BusinessModules["10 Business Bounded Contexts (9 Original + maintenance supporting M1)"]
        M_Demo["9. demo (Isolated Demo Seeder & Simulator)"]
        M_Maint["10. maintenance (Supporting M1: MaintenanceRequest, WorkLog, Cost, Emergency Outbox)"]
        M_Dispute["7. dispute (Implements billing.DisputeQueryPort)"]
        M_Payment["6. payment (LandlordBankAccount, PaymentTx, Allocation, CreditLedger)"]
        M_Billing["5. billing (Invoice, Line, Adjustment, Snapshot, DisputeQueryPort)"]
        M_Metering["4. metering (MeterInstallation, MeterReading, AiOutbox)"]
        M_Contract["3. contract (Tenant, TenantAccount, Contract, Occupant, Handover, DepositTx)"]
        M_Property["2. property (BoardingHouse, Room, Meter, Tariff, MasterUtilityBill)"]
        M_Auth["1. auth (User, Hashed RefreshToken, OwnershipGuard)"]
        M_Audit["8. audit (Append-Only PII-Minimized AuditLog)"]
    end

    subgraph TechModule["1 Shared Technical Infrastructure Module"]
        M_Media["media (ImageMetadata, S3/MinIO Adapter, SHA-256, EXIF Stripper, Presigner)"]
    end

    Ctrls --> Orch
    Ctrls --> BusinessModules

    Orch --> M_Maint
    Orch --> M_Dispute
    Orch --> M_Payment
    Orch --> M_Billing
    Orch --> M_Metering
    Orch --> M_Contract
    Orch --> M_Property
    Orch --> M_Audit

    M_Demo --> Orch
    M_Demo --> M_Auth

    M_Maint --> M_Property
    M_Maint --> M_Contract
    M_Maint --> M_Media
    M_Maint --> M_Auth
    M_Maint --> M_Audit

    M_Dispute --> M_Billing
    M_Dispute --> M_Metering
    M_Dispute --> M_Contract
    M_Dispute --> M_Media
    M_Dispute --> M_Audit

    M_Payment --> M_Contract
    M_Payment --> M_Media
    M_Payment --> M_Auth
    M_Payment --> M_Audit

    M_Billing --> M_Contract
    M_Billing --> M_Metering
    M_Billing --> M_Property
    M_Billing --> M_Auth
    M_Billing --> M_Audit

    M_Metering --> M_Property
    M_Metering --> M_Media
    M_Metering --> M_Auth
    M_Metering --> M_Audit

    M_Contract --> M_Property
    M_Contract --> M_Media
    M_Contract --> M_Auth
    M_Contract --> M_Audit

    M_Property --> M_Media
    M_Property --> M_Auth
    M_Property --> M_Audit

    M_Media --> M_Audit
    M_Auth --> M_Audit
```

### 1.3. Ma trận Phụ thuộc Hợp lệ Đã Kiểm chứng Không Chu trình (DAG Matrix)

| Module / Layer | Bảng Dữ liệu Làm chủ Ghi (Exclusive Write Owner) | Chỉ Được Phép Phụ thuộc Vào (Acyclic Outbound) | Cấm Phụ thuộc (Verified by Spring Modulith 2.1.3 & ArchUnit 1.5.1) |
| :--- | :--- | :--- | :--- |
| **`orchestration`** | *Không sở hữu bảng nào* (chỉ điều phối `@Transactional` qua Public Facades) | Public Facades của `property`, `contract`, `metering`, `billing`, `payment`, `dispute`, `maintenance`, `audit` | Cấm chứa công thức tính tiền; cấm truy cập `*.internal.*` của mọi module. |
| **`10. maintenance`** *(Hỗ trợ M1)* | `maintenance_requests`, `maintenance_work_logs`, `maintenance_costs`, `maintenance_status_events`, `maintenance_*_media`, `in_app_notifications`, `notification_outbox` | `property`, `contract`, `media`, `auth`, `audit` | **Cấm phụ thuộc `billing`, `payment`, `metering`, `dispute`, `demo`**; cấm ghi trực tiếp bảng `rooms` hay tự tạo khoản nợ (`MR-09`, `MR-11`). |
| **`1. auth`** | `users`, `refresh_tokens` | `audit` | Cấm phụ thuộc `media` và các module nghiệp vụ `2..9`. |
| **`media` (Tech)** | `image_metadata` | `audit` | **Cấm phụ thuộc ngược** vào bất kỳ module nghiệp vụ nào (`1..7`, `9`). |
| **`2. property`** | `boarding_houses`, `rooms`, `meters`, `utility_tariffs`, `master_utility_bills` | `auth`, `media`, `audit` | Cấm phụ thuộc `contract`, `metering`, `billing`, `payment`, `dispute`, `demo`. |
| **`3. contract`** | `tenants`, `tenant_accounts`, `contracts`, `contract_occupants`, `handovers`, `handover_images`, `deposit_transactions` | `property`, `auth`, `media`, `audit` | Cấm phụ thuộc `metering`, `billing`, `payment`, `dispute`, `demo`. |
| **`4. metering`** | `meter_installations`, `meter_readings`, `ai_processing_outbox` | `property`, `auth`, `media`, `audit` | Cấm phụ thuộc `contract` internals, `billing`, `payment`, `dispute`, `demo`. |
| **`5. billing`** | `invoices`, `invoice_lines`, `invoice_adjustments` | `property`, `contract`, `metering`, `auth`, `audit` *(khai báo `DisputeQueryPort`)* | **Cấm phụ thuộc `payment` và cấm import `dispute`** (triệt tiêu hoàn toàn chu trình `billing <-> payment` và `billing <-> dispute`). |
| **`6. payment`** | `landlord_bank_accounts`, `incoming_payment_events`, `tenant_payment_reports`, `payment_transactions`, `payment_allocations`, `credit_ledger` | `contract` (`TenantAccountLockFacade`), `auth`, `media`, `audit` | **Cấm import `billing` internals** (việc khớp tiền giữa `payment` và `billing` do `ReconcilePaymentUseCase` / `IssueInvoiceUseCase` điều phối qua Facade!). |
| **`7. dispute`** | `disputes`, `dispute_images` | `billing` (implement `DisputeQueryPort`), `metering`, `contract`, `auth`, `media`, `audit` | Cấm phụ thuộc `payment` internals và `demo`. |
| **`8. audit`** | `audit_logs` | *Không phụ thuộc module nào (Leaf Sink)* | Cấm phụ thuộc ngược toàn bộ hệ thống. |
| **`9. demo`** | Demo seed metadata (`is_demo = true`) | `orchestration`, `auth` | Không một module sản xuất nào (`1..8`, `media`, `orchestration`) được chạm vào `demo`. |

---

## 2. Chiến lược Khóa Dòng & Cưỡng chế Ràng buộc Toàn vẹn Đúng Bản chất PostgreSQL (Mục 7)

### 2.1. Thứ tự Khóa Chuẩn hóa Cập nhật (Canonical Lock Order)
1. **Xuyên thực thể:**
   `BoardingHouse / MasterUtilityBill / Room` → `Contract` → `MeterInstallation` → `LandlordBankAccount / PaymentTransaction` → `Invoice` → `MaintenanceRequest / MaintenanceCost` → `TenantAccount`
2. **Cùng loại thực thể (`>= 2` dòng cùng bảng):** Luôn sắp xếp `UUID` tăng dần (`ORDER BY id ASC FOR UPDATE`) trước khi khóa. Không bao giờ giữ Transaction trong lúc gọi MinIO/S3, Vision AI hay SePay/Casso.

### 2.2. Bốn Cơ chế Cưỡng chế Ràng buộc Tổng hợp & Xuyên Dòng (Sửa lỗi giả định `CHECK` đơn lẻ)
* **7.1. Giới hạn Phân bổ `PaymentAllocation` & `TotalSettled`:**
  * `CHECK` đơn lẻ không thể `SUM(...)` bảng con. Hệ thống cưỡng chế bằng cách: Khóa dòng cha `PaymentTransaction FOR UPDATE` và `Invoice FOR UPDATE`, tính và cập nhật ngay cột tổng hợp có kiểm soát trên dòng cha (`payment_transactions.allocated_total`, `invoices.cash_allocated`, `invoices.credit_applied`) trong cùng Transaction, sau đó đặt `CHECK` nội dòng trên chính bảng cha: `CHECK (allocated_total >= 0 AND allocated_total <= amount)` và `CHECK (cash_allocated + credit_applied <= adjusted_obligation_or_settled_cap)`.
* **7.2. Kiểm chứng Lịch sử Chỉ số Trước (`previous_reading_snapshot`):**
  * `CHECK (reading_value >= previous_reading_snapshot)` chỉ so sánh 2 cột cùng dòng, không chứng minh được `previous_reading_snapshot` đúng là chỉ số `APPROVED` mới nhất. Do đó cả luồng Submit lẫn luồng Approve đều bắt buộc **khóa dòng `MeterInstallation FOR UPDATE`**, truy vấn trực tiếp bản ghi `APPROVED` mới nhất của `meter_installation_id` đó để gán/đối chiếu lại `previous_reading_snapshot` trước khi cho phép chuyển sang `APPROVED`.
* **7.3. Khóa Đồng thời Trần Hóa đơn Điện Tổng (`MasterUtilityBill` Aggregate Cap — `BR-23`):**
  * Khi hai hóa đơn phòng cùng khu trọ được bấm phát hành đồng thời dưới chế độ công tơ tổng (`LANDLORD_MASTER_METER_RESIDENTIAL`), `IssueInvoiceUseCase` bắt buộc **khóa dòng `MasterUtilityBill` của kỳ đó (`SELECT ... FOR UPDATE`)**, tính:
    `CurrentAllocatedElectricity = SUM(issued room electricity charges) + SUM(approved electricity DebitNotes) - SUM(approved electricity CreditNotes)` *(đồng nhất cùng hệ quy chiếu có VAT hoặc trước VAT với `MasterUtilityBill`)*, kiểm tra `CurrentAllocatedElectricity + NewRoomElectricityCharge <= MasterUtilityBill.legal_ceiling_amount`, rồi mới commit nguyên tử.
* **7.4. Chống Chồng lấn Khoảng Thời gian Hợp đồng (`Contract Period Overlap` — `BR-01`):**
  * Chỉ dùng `Partial Unique Index WHERE status = 'ACTIVE'` sẽ bỏ lọt hợp đồng tương lai/gia hạn đã chốt lịch bị đè ngày với hợp đồng hiện tại. Hệ thống dùng **`GiST Exclusion Constraint` (`btree_gist`)** trên `(room_id WITH =, daterange(start_date, effective_end_date, '[]') WITH &&)` áp dụng cho tập trạng thái chiếm dụng hiệu lực/đã chốt lịch (khi chấm dứt hợp đồng sớm và hoàn tất `Move-out Handover`, `effective_end_date` được cập nhật về đúng ngày bàn giao thực tế `actual_move_out_date` để giải phóng khoảng ngày tương lai cho khách mới mà vẫn giữ nguyên cột `original_end_date` lịch sử!).

---

## 3. Mô hình Kế toán Điều chỉnh Hóa đơn & Đối soát Chuẩn xác (Mục 8 — Required Document 11)

### 3.1. Hệ Phương trình Nghĩa vụ Tài chính Sau Điều chỉnh (`BigDecimal`)
Cho một hóa đơn đã `ISSUED` với tổng tiền gốc bất biến `OriginalGrossTotal`:
* `PostedDebitNotes` = Tổng các phiếu điều chỉnh tăng (`DEBIT_NOTE`, trạng thái `APPROVED`) gắn với hóa đơn.
* `PostedCreditNotes` = Tổng giá trị tuyệt đối các phiếu điều chỉnh giảm (`CREDIT_NOTE`, trạng thái `APPROVED`) gắn với hóa đơn.
* **`AdjustedObligation = OriginalGrossTotal + PostedDebitNotes - PostedCreditNotes`** *(Ràng buộc: `AdjustedObligation >= 0`; `OriginalGrossTotal` không bao giờ bị sửa đổi)*.
* **`CashAllocated`** = Tổng `PaymentAllocation.allocated_amount` hiệu lực (`ACTIVE`).
* **`CreditApplied`** = Tổng giá trị ròng các bút toán `CreditLedger` đã áp dụng vào hóa đơn đó.
* **`TotalSettled = CashAllocated + CreditApplied`**.
* **`OutstandingBalance = MAX(AdjustedObligation - TotalSettled, 0)`** *(Số tiền thực tế khách còn phải đóng thêm)*.
* **`ExcessSettlement = MAX(TotalSettled - AdjustedObligation, 0)`** *(Số tiền thực tế khách đã đóng vượt nghĩa vụ sau khi giảm trừ)*.
* **Chống sinh Credit trùng lặp 2 lần:** Hóa đơn (hoặc phiếu điều chỉnh) theo dõi `settled_excess_transferred` (tổng phần dư đã kết chuyển sang `CreditLedger` hoặc đã `REFUND`). Khi có thêm `CreditNote` mới, lượng Credit/Refund tối đa được phép sinh ra chỉ bằng **`DeltaExcess = ExcessSettlement - settled_excess_transferred`**.

### 3.2. Kiểm chứng qua 3 Kịch bản Thực tế (Examples A, B, C)
1. **Example A — Hóa đơn đã trả đủ (`PAID`), điều chỉnh giảm:**
   * `OriginalGrossTotal = 2.500.000`, `CashAllocated = 2.500.000` (`PAID`). Phát hành `CreditNote = 500.000`.
   * `AdjustedObligation = 2.000.000`; `TotalSettled = 2.500.000` → `OutstandingBalance = 0`, **`ExcessSettlement = 500.000`**.
   * Hệ thống ghi đúng 1 lần `+500.000 VND (INVOICE_ADJUSTMENT_CREDIT)` vào `CreditLedger` của `TenantAccount` (hoặc chi hoàn tiền thật theo yêu cầu), đánh dấu `settled_excess_transferred = 500.000`. Hóa đơn gốc giữ nguyên `OriginalGrossTotal = 2.500.000` và giao dịch thanh toán gốc.
2. **Example B — Hóa đơn mới trả một phần (`PARTIALLY_PAID`), điều chỉnh giảm:**
   * `OriginalGrossTotal = 2.500.000`, `CashAllocated = 1.000.000` (`PARTIALLY_PAID`). Phát hành `CreditNote = 500.000`.
   * `AdjustedObligation = 2.000.000`; `TotalSettled = 1.000.000` → **`OutstandingBalance = 1.000.000 VND`**, **`ExcessSettlement = 0`**.
   * **Kết quả chuẩn:** Khách chỉ giảm số còn nợ từ `1,5 triệu` xuống `1 triệu`, **tuyệt đối không tạo ra `500.000 VND` Credit ảo** vì khách chưa hề trả vượt mức `2.000.000 VND`!
3. **Example C — Hóa đơn đã trả đủ (`PAID`), điều chỉnh tăng (`DebitNote`):**
   * `OriginalGrossTotal = 2.000.000`, `CashAllocated = 2.000.000` (`PAID`). Phát hành `DebitNote = 300.000`.
   * Hóa đơn gốc **giữ nguyên trạng thái lịch sử `ISSUED` & `PAID`** đối với nghĩa vụ ban đầu `2.000.000 VND`.
   * Bản thân chứng từ **`InvoiceAdjustment (DEBIT_NOTE)`** mang mã tham chiếu thanh toán riêng và cột theo dõi thanh toán độc lập (`adjustment_payment_status`: `UNPAID` → `PARTIALLY_PAID` → `PAID`) để khách thanh toán khoản thu bổ sung `300.000 VND` qua luồng `PaymentAllocation` / VietQR bình thường (`OutstandingBalance` tổng hợp của kỳ là `300.000 VND`).
