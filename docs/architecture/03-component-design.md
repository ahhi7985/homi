# 03 — Component Boundaries, Locking Strategy & Financial Reconciliation (C4 Level 3)

Tài liệu này định nghĩa **Sơ đồ Thành phần C4 Level 3 (Deliverable 4)**, **Bản đồ Phụ thuộc 9 Module & Quy tắc `Spring Modulith` / `ArchUnit` (`P2-02` — Deliverable 6)**, **Chiến lược Khóa dòng & Chống Deadlock hoàn chỉnh (`P1-02` — Deliverable 11)**, và **Phương trình Toán học Đối soát Tài chính & Ranh giới Khiếu nại (`P1-05`, `P1-07` — Deliverable 13)**.
*(Toàn bộ 12 Sequence Diagrams chi tiết nằm tại tài liệu song hành [`07-sequence-diagrams.md`](07-sequence-diagrams.md) — Deliverable 5).*

---

## 1. Sơ đồ Thành phần 9 Mô-đun — C4 Level 3 (Deliverable 4)

```mermaid
flowchart TB
    subgraph Presentation["Presentation Layer (Thin Controllers - No Business Logic, No Repository Access)"]
        RestCtrls["REST Controllers & Webhook Endpoints (DTO Validation, Principal Extraction, RFC7807)"]
    end

    subgraph CoreModules["9 Enforced Spring Modulith Domain Modules (com.sbh.<module>)"]
        M_Demo["9. demo (Demo Seeder & Isolated Sandbox Payment Trigger)"]
        M_Dispute["7. dispute (Two-Tier Dispute Lifecycle: Standard 7d & Exceptional Late)"]
        M_Payment["6. payment (Webhook/Polling Ingestion, PaymentTransaction, PaymentAllocation, CreditLedger)"]
        M_Billing["5. billing (Prorator, Regulated Electricity Engine, Invoice, InvoiceAdjustment, Snapshot)"]
        M_Metering["4. metering (MeterInstallation, MeterReading, Outbox AI Worker, Evidence Metadata)"]
        M_Contract["3. contract (Tenant, TenantAccount, Contract, Occupants, Handover, DepositTransaction)"]
        M_Property["2. property (BoardingHouse, Room, Physical Meter, Versioned UtilityTariff, MasterBill)"]
        M_Auth["1. auth (User Identity, JWT/Refresh Rotation, OwnershipGuard)"]
        M_Audit["8. audit (Append-Only PII-Minimized AuditLog Service)"]
    end

    subgraph OutboundAdapters["Infrastructure Adapters (Hidden inside internal packages)"]
        S3Adapter["S3ObjectStorageAdapter (AWS S3 SDK v2 -> MinIO/S3)"]
        AiAdapter["VisionAiAdapter (EXIF Stripper + LLM OCR Client)"]
        PayAdapters["SePayAdapter & CassoV2Adapter (Webhook Auth + Cursor Polling) & VietQrGenerator"]
    end

    RestCtrls --> CoreModules

    M_Demo --> M_Payment
    M_Demo --> M_Billing
    M_Demo --> M_Contract
    M_Demo --> M_Property
    M_Demo --> M_Auth

    M_Dispute --> M_Billing
    M_Dispute --> M_Metering
    M_Dispute --> M_Contract
    M_Dispute --> M_Audit

    M_Payment --> M_Billing
    M_Payment --> M_Contract
    M_Payment --> PayAdapters
    M_Payment --> M_Audit

    M_Billing --> M_Contract
    M_Billing --> M_Metering
    M_Billing --> M_Property
    M_Billing --> M_Audit

    M_Metering --> M_Property
    M_Metering --> S3Adapter
    M_Metering --> AiAdapter
    M_Metering --> M_Audit

    M_Contract --> M_Property
    M_Contract --> M_Auth
    M_Contract --> M_Audit

    M_Property --> M_Auth
    M_Property --> M_Audit
```

---

## 2. Bản đồ Phụ thuộc 9 Module & Cưỡng chế Ranh giới (`P2-02` — Deliverable 6)

Sử dụng kết hợp **`Spring Modulith 2.1.1`** và **`ArchUnit 1.3.0`** chạy tự động trong bộ kiểm thử CI (`ApplicationModules.of(Application.class).verify()`):
* **Cấu trúc hiển thị gói (`Package Visibility`):**
  * `com.sbh.<module>` (Public API): Chỉ chứa `*Facade` / Public Service Interfaces, Command/Query Records, và Domain Events bất biến.
  * `com.sbh.<module>.internal` (Private Encapsulated): Chứa toàn bộ JPA `@Entity`, `*Repository`, Internal Services và External Adapters. **Cấm tuyệt đối** một module truy cập trực tiếp vào `Repository` hoặc sửa bảng DB do module khác làm chủ.

| Module | Làm chủ các Thực thể / Bảng Dữ liệu (Write Owner) | Được phép Gọi (Allowed Outbound Dependencies — DAG Không Chu trình) | Cấm Gọi Ngược (Prohibited Dependencies) |
| :--- | :--- | :--- | :--- |
| **`1. auth`** | `User`, `RefreshToken` | `audit` | Cấm phụ thuộc bất kỳ module nghiệp vụ nào (`property`..`demo`). |
| **`2. property`** | `BoardingHouse`, `Room`, `Meter`, `UtilityTariff`, `MasterUtilityBill`, `LandlordBankAccount` | `auth`, `audit` | Cấm gọi `contract`, `metering`, `billing`, `payment`, `dispute`. |
| **`3. contract`** | `Tenant`, `TenantAccount`, `Contract`, `ContractOccupant`, `Handover`, `DepositTransaction` | `property` (Public API để khóa/đổi `RoomStatus`), `auth`, `audit` | Cấm gọi trực tiếp `billing`, `payment`, `dispute`. *(Giao tiếp với `metering` qua API xác minh chỉ số bàn giao hoặc Domain Event).* |
| **`4. metering`** | `MeterInstallation`, `MeterReading`, `ImageMetadata`, `AiProcessingOutbox` | `property`, `auth`, `audit` | Cấm gọi `billing`, `payment`, `dispute`. |
| **`5. billing`** | `Invoice`, `InvoiceLine`, `InvoiceAdjustment` | `property`, `contract`, `metering` (đọc chỉ số `APPROVED`), `auth`, `audit` | Cấm phụ thuộc vòng trực tiếp vào `dispute` (nhận truy vấn/cổng kiểm tra `DisputeQueryPort` hoặc module `dispute` gọi vào `billing` để tạo `InvoiceAdjustment`). |
| **`6. payment`** | `IncomingPaymentEvent`, `TenantPaymentReport`, `PaymentTransaction`, `PaymentAllocation`, `CreditLedger` | `billing` (cập nhật trạng thái thanh toán hóa đơn qua Public API), `contract` (khóa `TenantAccount`), `auth`, `audit` | Cấm sửa trực tiếp `GrossTotal` của hóa đơn hoặc bảng đồng hồ. |
| **`7. dispute`** | `Dispute` | `billing`, `metering`, `contract`, `auth`, `audit` | `metering` và `billing` không gọi ngược internal của `dispute` (chỉ kiểm tra qua Port giao diện mở). |
| **`8. audit`** | `AuditLog` | Không phụ thuộc module nghiệp vụ nào (chỉ nhận bản ghi sự kiện đã che PII). | Cấm phụ thuộc ngược lên các module 1–7. |
| **`9. demo`** | Demo Seed Metadata | Được gọi Public API của các module 1–6 trong phạm vi `is_demo = true`. | Không một module sản xuất nào (1–8) được import bất kỳ class nào của `demo`! |

---

## 3. Chiến lược Giao dịch & Khóa dòng Hoàn chỉnh (`P1-02` — Deliverable 11)

### 3.1. Mức Cô lập & Nguyên tắc Không Giữ Kết nối Khi Gọi Mạng
* **Mức cô lập chuẩn:** PostgreSQL `READ COMMITTED` kết hợp khóa dòng bi quan tường minh **`SELECT ... FOR UPDATE`** tại các thực thể gốc điều phối trạng thái. Lý do chọn `READ COMMITTED + Explicit Row Locks` thay vì `SERIALIZABLE` toàn hệ thống: tránh lỗi `40001` hủy giao dịch hàng loạt trên các thao tác đọc/ghi thông thường trong khi vẫn tuần tự hóa chính xác 100% các thao tác tranh chấp trên cùng một phòng, cùng một đồng hồ hoặc cùng một ví khách thuê.
* **Cấm tuyệt đối I/O mạng trong DB Transaction:** Upload file lên MinIO/S3, gọi API Vision AI, hoặc gọi HTTP Polling sang SePay/Casso đều thực hiện **ngoài `@Transactional`**.
* **Mục tiêu Hiệu năng (Benchmark Targets — Không khẳng định mù quáng khi chưa đo):** Đặt mục tiêu thời gian giữ DB Transaction cho các thao tác khóa sổ cái đạt `p95 < 50ms` trên tập dữ liệu 30 phòng và phải được kiểm chứng bằng bài test đồng thời (Concurrency Benchmark) ở Phase 4.

### 3.2. Thứ tự Khóa Chuẩn hóa & Sắp xếp UUID Tăng dần Cùng Thực thể (`ARCH-04`)
1. **Thứ tự khóa xuyên thực thể (Cross-Entity Canonical Order):**
   `BoardingHouse / Room` → `Contract` → `MeterInstallation` → `PaymentTransaction` → `Invoice` → `TenantAccount`
2. **Thứ tự khóa nhiều dòng CÙNG một loại thực thể (Same-Entity Deterministic UUID Order):**
   Khi một giao dịch cần khóa từ 2 bản ghi cùng loại trở lên (ví dụ: phân bổ 1 chuyển khoản ngân hàng vào **2 hóa đơn `INV-B` và `INV-A`**, hoặc đóng `MeterInstallation` cũ + mở `MeterInstallation` mới), Service **bắt buộc sắp xếp danh sách `UUID` theo thứ tự từ điển tăng dần (`UUID::compareTo`)** rồi mới phát lệnh `SELECT ... WHERE id IN (...) ORDER BY id ASC FOR UPDATE`. Quy tắc này triệt tiêu hoàn toàn nguy cơ Deadlock chéo `Tx1(A -> B)` vs `Tx2(B -> A)`.

### 3.3. Bảng Bảo vệ Chống Xung đột Đồng thời (Concurrency Protection Matrix)

| Kịch bản Tranh chấp Đồng thời | Thực thể Bị Khóa (`FOR UPDATE`) | Lớp Chốt chặn Vật lý Cuối cùng tại PostgreSQL | Hành vi Khi Rollback / Xung đột |
| :--- | :--- | :--- | :--- |
| **Hai request cùng kích hoạt Hợp đồng cho 1 phòng trống** | Khóa dòng `Room` trước tiên | `Partial Unique Index` trên `contracts(room_id) WHERE status='ACTIVE'` + `GiST Exclusion` | Request đến sau thấy `Room == OCCUPIED` (hoặc đụng Unique Index), rollback sạch và trả `409 ROOM_NOT_AVAILABLE`. |
| **Vừa thay đồng hồ vừa bấm duyệt chỉ số trên đồng hồ cũ** | Khóa dòng `MeterInstallation` hiện hành | `Partial Unique Index` trên `meter_installations(room_id, meter_type) WHERE status='ACTIVE'` | Tuần tự hóa: nếu đồng hồ đã `CLOSED` thì từ chối duyệt chỉ số kỳ mới sai nhiệm kỳ. |
| **Hai giao dịch cùng lúc trừ tiền trong `CreditLedger` của 1 khách** | Khóa dòng `TenantAccount` | `CHECK (cached_credit_balance >= 0)` trên `tenant_accounts` | Giao dịch thứ 2 chờ giao dịch 1 commit xong, đọc lại số dư thực tế mới để trừ (chống tiêu trùng 100%). |
| **Hai luồng đối soát cùng phân bổ 1 `PaymentTransaction` vào Hóa đơn** | Khóa `PaymentTransaction` → Khóa các `Invoice` (theo `UUID ASC`) → Khóa `TenantAccount` | `UNIQUE(provider, destination_bank_account, external_tx_id)` + `CHECK (total_settled <= gross_total)` | Luồng trùng mã giao dịch bị chặn ngay từ bước Deduplication; không thể phân bổ vượt số tiền giao dịch hoặc vượt số nợ hóa đơn. |

### 3.4. Quy tắc Rollback & Retry Giới hạn
* **Rollback:** Mọi `RuntimeException` và `DomainRuleViolationException` đều kích hoạt rollback toàn bộ `@Transactional` hiện hành (không bao giờ commit dở dang một vế của bút toán phân bổ hay kết chuyển cọc).
* **Retry cho Deadlock / Lock Timeout:** Đặt `lock_timeout = 3s` cho kết nối giao dịch; chỉ áp dụng retry tự động tối đa **2 lần** (backoff ngẫu nhiên `50ms – 150ms`) đối với lỗi hạ tầng tạm thời (`SQLState 40P01` Deadlock hoặc `40001` Serialization failure). Tuyệt đối không retry các lỗi vi phạm nghiệp vụ `4xx / 409`.

---

## 4. Phương trình Toán học Đối soát Tài chính & Ranh giới Khiếu nại (`P1-05`, `P1-07` — Deliverable 13)

### 4.1. Hệ Phương trình Kế toán Bất biến trên Mỗi Hóa đơn `ISSUED`
Mọi biến số đều dùng `BigDecimal` (đơn vị `VND`):
* `GrossTotal` = Tổng số tiền gốc của hóa đơn tại thời điểm chuyển sang `ISSUED` (**bất biến tuyệt đối**, không bao giờ bị sửa lại sau khi phát hành — `BR-24`, `BR-25`).
* `CashAllocated` = Tổng `PaymentAllocation.allocated_amount` có trạng thái hiệu lực (`ACTIVE`) gắn với hóa đơn đó.
* `CreditApplied` = Tổng giá trị tuyệt đối các bút toán áp dụng Credit có hiệu lực gắn với hóa đơn đó (`CREDIT_APPLIED_TO_INVOICE` trừ đi `CREDIT_APPLICATION_REVERSAL` nếu có).
* `TotalSettled = CashAllocated + CreditApplied` *(Ràng buộc: `0 <= TotalSettled <= GrossTotal`)*.
* `OutstandingBalance = GrossTotal - TotalSettled` *(Ràng buộc: `0 <= OutstandingBalance <= GrossTotal`)*.
* **Quy tắc xác định `InvoicePaymentStatus`:**
  * `UNPAID` khi và chỉ khi `TotalSettled == 0`
  * `PARTIALLY_PAID` khi và chỉ khi `0 < TotalSettled < GrossTotal`
  * `PAID` khi và chỉ khi `TotalSettled == GrossTotal`

### 4.2. Phương trình & Quy ước Dấu Chuẩn hóa cho `CreditLedger` (`TenantAccount`)
`CachedCreditBalance = SUM(CreditLedger.signed_amount)` *(Ràng buộc: `CachedCreditBalance >= 0`)*

| Loại Bút toán (`CreditEntryType`) | Dấu của `signed_amount` | Thời điểm Ghi & Ràng buộc Nguyên tử |
| :--- | :---: | :--- |
| `PAYMENT_OVERPAYMENT_CREDIT` | **Dương (`+`)** | Ghi trong cùng Transaction phân bổ giao dịch khi số tiền chuyển vượt `OutstandingBalance` của hóa đơn. |
| `INVOICE_ADJUSTMENT_CREDIT` | **Dương (`+`)** | Ghi trong cùng Transaction phê duyệt phiếu điều chỉnh giảm (`CREDIT_NOTE`) cho hóa đơn đã thu vượt số tiền đúng sau điều chỉnh. |
| `CREDIT_APPLIED_TO_INVOICE` | **Âm (`-`)** | Ghi trong **cùng DB Transaction** khi hóa đơn mới được phát hành (`DRAFT -> ISSUED`) hoặc khi khách áp dụng Credit thanh toán hóa đơn. |
| `CREDIT_REFUND` | **Âm (`-`)** | Chỉ được ghi khi có giao dịch chi hoàn tiền thật hoặc xác nhận hoàn tiền có thẩm quyền của `LANDLORD` kèm mã tham chiếu/bằng chứng. |
| `CREDIT_APPLICATION_REVERSAL` | **Dương (`+`)** | Bút toán hiệu chỉnh cộng trả lại Credit vào ví khi một hóa đơn chưa thu tiền mặt nhưng đã cấn trừ Credit bị hủy/thay thế hợp lệ. |
| `CREDIT_SOURCE_REVERSAL` | **Âm (`-`)** | Bút toán thu hồi khoản Credit từng sinh ra từ một giao dịch chuyển khoản bị đảo ngược (`REVERSED`). |

* **Nguyên tắc Đối soát Đêm (`ARCH-06`):** Job đối soát chạy hàng đêm tính lại độc lập 2 vế của toàn bộ phương trình trên từ các bảng sổ cái chi tiết. Nếu phát hiện bất kỳ dòng nào có độ lệch `!= 0`, hệ thống phát cảnh báo `CRITICAL` vào log giám sát và `Feature Health` để kỹ thuật viên kiểm tra — **tuyệt đối nghiêm cấm job chạy nền tự động sửa đè hay ghi xóa ngầm lịch sử sổ cái**.

### 4.3. Ranh giới Tác động của Khiếu nại Trước và Sau Khi Xuất Hóa đơn (`P1-07`)
1. **Kịch bản A — Trước khi phát hành hóa đơn (`Invoice` chưa tạo hoặc đang `DRAFT`):**
   * Một `Dispute` chưa đóng (`OPEN`, `LATE_REQUESTED`, `UNDER_REVIEW`, `ACCEPTED`) trên chỉ số điện/nước của phòng `P101` kỳ `2027-05` **chỉ chặn thao tác `DRAFT -> ISSUED` của riêng hóa đơn phòng `P101` trong kỳ `2027-05`** (`BR-21`).
   * Toàn bộ 19 phòng còn lại trong khu trọ hoàn toàn không bị ảnh hưởng và vẫn phát hành hóa đơn thu tiền đúng hạn bình thường.
2. **Kịch bản B — Sau khi hóa đơn đã phát hành (`InvoiceStatus == ISSUED`):**
   * Việc người thuê mở `Dispute` **không tự động thay đổi `InvoiceStatus` và không tự động thay đổi `InvoicePaymentStatus`** (`BR-35`).
   * Hóa đơn gốc, các bút toán `PaymentAllocation` đã thu và toàn bộ ảnh bằng chứng đồng hồ được giữ nguyên 100%.
   * Nếu khiếu nại được xác nhận có sai sót trên hóa đơn đã có tiền thanh toán: tạo bản ghi chỉ số mới (`APPROVED`, chuyển bản ghi chỉ số cũ sang `SUPERSEDED`), giữ hóa đơn gốc ở `ISSUED`, và phát hành chứng từ độc lập **`InvoiceAdjustment`** (`CREDIT_NOTE` hoặc `DEBIT_NOTE`) để xử lý phần chênh lệch qua `CreditLedger` hoặc khoản thu bổ sung.
