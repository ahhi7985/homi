# 07 — Core Business Workflow Sequence Diagrams (Deliverable 5)

Tài liệu này cung cấp trọn bộ **12 Sơ đồ Tuần tự (Sequence Diagrams)** đồng bộ 100% với 38 Quy tắc Nghiệp vụ (`BR-01` – `BR-38`) và các cơ chế kiểm soát kiến trúc Phase 2 (`ARCH-01` – `ARCH-08`).

---

## 1. Người thuê Gửi Ảnh Công tơ & Ghi Hàng đợi Outbox (`BR-10`, `ARCH-03`)
*Lưu ý:* Kiểm tra Canvas ở Client chỉ mang tính gợi ý UX (`P2-03`). Upload MinIO chạy ngoài DB Transaction; đăng ký trước `UPLOADING` để dọn ảnh mồ côi an toàn nếu `Tx1` lỗi.

```mermaid
sequenceDiagram
    actor Tenant
    participant SPA as React SPA
    participant API as MeterReadingController
    participant Svc as MeterReadingSubmissionService
    participant DB as PostgreSQL
    participant S3 as Private MinIO/S3

    Tenant->>SPA: Chup anh cong to
    SPA->>SPA: Advisory Canvas Blur/Glare Check (co nut Upload Anyway)
    SPA->>API: POST /api/v1/meter-installations/{id}/readings (Multipart)
    API->>Svc: submitReading(principal, installationId, fileStream)
    Svc->>DB: Tx0 - Verify active Contract ownership & INSERT image_metadata(status='UPLOADING')
    Svc->>Svc: Validate Magic Bytes (<=10MB) & compute SHA-256 via DigestInputStream
    Svc->>S3: PutObject(immutableOriginalKey, originalBytes)
    Svc->>DB: Tx1 - UPDATE image_metadata(status='COMMITTED', sha256)
    Svc->>DB: Tx1 - INSERT meter_readings(status='SUBMITTED', original_image_id)
    Svc->>DB: Tx1 - INSERT ai_processing_outbox(reading_id, status='PENDING') & COMMIT
    Svc-->>API: 202 Accepted (readingId, status='SUBMITTED')
    API-->>Tenant: Hien thi da nhan anh & dang nhan dien AI
```

---

## 2. Xử lý Vision AI Bất đồng bộ qua Outbox Worker (`BR-11`, `BR-14`, `BR-15`, `ARCH-03`, `ARCH-07`)

```mermaid
sequenceDiagram
    participant Worker as VisionAiOutboxWorker
    participant DB as PostgreSQL
    participant S3 as Private MinIO/S3
    participant AI as VisionAiPort (External)

    Worker->>DB: TxClaim - SELECT PENDING jobs FOR UPDATE SKIP LOCKED -> status='PROCESSING'
    Worker->>S3: GetObject(originalKey) [Outside DB Tx]
    Worker->>Worker: Strip EXIF GPS/Device metadata in memory (PDPL ARCH-07)
    Worker->>AI: recognizeDigits(strippedBytes, meterType) [Timeout 8s, zero PII]
    alt AI nhan dien thanh cong
        AI-->>Worker: Result(rawDigits, confidence)
        Worker->>DB: Tx2 - Lock MeterInstallation FOR UPDATE
        Worker->>DB: Check monotonic (BR-11) + Cold-start/Zero anomaly (BR-15) + Maker-Checker (BR-16)
        Worker->>DB: UPDATE meter_readings -> AI_VERIFIED / APPROVED / PENDING_REVIEW & Outbox='COMPLETED'
    else AI loi tam thoi va attempt < 3
        AI-->>Worker: Timeout / HTTP 5xx / 429
        Worker->>DB: TxRetry - UPDATE Outbox status='PENDING', attempt+1, exponential next_run_at
    else AI that bai vinh vien (attempt == 3)
        Worker->>DB: TxFallback - UPDATE meter_readings -> PENDING_REVIEW & Outbox='FAILED_FALLBACK'
    end
```

---

## 3. Chủ trọ Phê duyệt / Hiệu chỉnh Chỉ số Maker–Checker (`BR-13`, `BR-16`, `BR-36`, `BR-37`)

```mermaid
sequenceDiagram
    actor Landlord
    participant API as MeterReadingController
    participant ImgSvc as EvidenceImageService
    participant AppSvc as MeterReadingApprovalService
    participant DB as PostgreSQL

    Landlord->>API: GET /api/v1/images/{imageId}/access-url
    API->>ImgSvc: createTemporaryReadUrl(landlordId, imageId)
    ImgSvc->>DB: Verify OwnershipGuard (BR-36)
    ImgSvc-->>Landlord: Presigned GET URL (TTL 300s)
    Landlord->>API: POST /api/v1/meter-readings/{id}/approve (finalValue, reasonIfEdited)
    API->>AppSvc: approveReading(landlordId, readingId, finalValue, reason)
    AppSvc->>DB: BEGIN TX & Lock MeterInstallation FOR UPDATE
    AppSvc->>DB: Verify monotonic >= previous_reading_snapshot (BR-11) & unique APPROVED per cycle (BR-13)
    opt finalValue != raw_ai_reading
        AppSvc->>AppSvc: Require non-empty reason (BR-16)
        AppSvc->>DB: INSERT audit_logs(METER_READING_MANUAL_OVERRIDE, old=rawAi, new=finalValue)
    end
    AppSvc->>DB: UPDATE meter_readings SET status='APPROVED', reviewed_by=landlordId & COMMIT
    AppSvc-->>Landlord: 200 OK
```

---

## 4. Thay thế Đồng hồ Hỏng Giữa Kỳ (`BR-08`, `BR-09`, `BR-10`, `BR-12`)

```mermaid
sequenceDiagram
    actor Landlord
    participant API as MeterInstallationController
    participant Svc as MeterReplacementService
    participant S3 as Private MinIO/S3
    participant DB as PostgreSQL

    Landlord->>API: POST /api/v1/rooms/{roomId}/meters/replace (oldFinalVal+Photo, newMeterId, newInitVal+Photo, reason)
    Svc->>S3: Upload 2 original photos & compute SHA-256 [Outside DB Tx]
    Svc->>DB: BEGIN TX & Lock Room -> Lock old & new MeterInstallation/Meter (UUID ASC)
    Svc->>DB: Verify oldFinalVal >= old previous_reading_snapshot (BR-11)
    Svc->>DB: INSERT MeterReading(INSTALLATION_FINAL, APPROVED) & UPDATE old MeterInstallation -> CLOSED
    Svc->>DB: UPDATE old Meter -> FAULTY / RETIRED
    Svc->>DB: INSERT new MeterInstallation(ACTIVE, initial_reading=newInitVal >= 0)
    Svc->>DB: INSERT MeterReading(INSTALLATION_INITIAL, APPROVED) & UPDATE new Meter -> INSTALLED
    Svc->>DB: INSERT audit_logs(METER_REPLACED) & COMMIT
    Svc-->>Landlord: 200 OK (Ca 2 phan doan san sang cong gop cuoi ky)
```

---

## 5. Phát hành Hóa đơn Tháng, Chốt Snapshot & Trừ `CreditLedger` Nguyên tử (`BR-20`..`BR-24`, `BR-30`)

```mermaid
sequenceDiagram
    actor Landlord
    participant API as InvoiceController
    participant Svc as InvoiceIssuanceService
    participant DB as PostgreSQL

    Landlord->>API: POST /api/v1/invoices/{id}/issue
    API->>Svc: issueInvoice(landlordId, invoiceId)
    Svc->>DB: BEGIN TX & Lock Contract -> Lock Invoice(DRAFT) -> Lock TenantAccount FOR UPDATE
    Svc->>DB: Verify all MeterInstallation segments in period have APPROVED readings (BR-20)
    Svc->>DB: Verify 0 open Disputes for THIS room & period (BR-21 - other rooms unaffected)
    Svc->>Svc: Compute Calendar-Day Proration (BR-17) + Regulated Electricity Quota/Cap (BR-22, BR-23)
    Svc->>Svc: Freeze immutable calculation_snapshot JSONB & GrossTotal (BR-24)
    opt CachedCreditBalance > 0
        Svc->>Svc: creditToApply = min(CachedCreditBalance, GrossTotal)
        Svc->>DB: INSERT credit_ledger(CREDIT_APPLIED_TO_INVOICE, -creditToApply, invoiceId)
        Svc->>DB: UPDATE tenant_accounts SET cached_credit_balance = cached_credit_balance - creditToApply
    end
    Svc->>DB: UPDATE invoices SET invoice_status='ISSUED', payment_status=UNPAID/PARTIALLY_PAID/PAID, published_at=NOW()
    Svc->>DB: INSERT audit_logs(INVOICE_ISSUED) & COMMIT
    Svc-->>Landlord: 200 OK (Kem VietQR cho OutstandingBalance con lai)
```

---

## 6. Xử lý Webhook Thanh toán Theo Nhà cung cấp (`P0-02`, `BR-27`, `BR-28`)

```mermaid
sequenceDiagram
    participant Prov as Provider (SePay or Casso V2)
    participant WH as PaymentWebhookController
    participant Auth as ProviderWebhookAuthenticator
    participant Recon as PaymentReconciliationService
    participant DB as PostgreSQL

    Prov->>WH: POST /api/v1/webhooks/{provider} (Headers + Raw JSON)
    WH->>Auth: verifyAuthenticity(provider, headers, rawBody)
    Note over Auth: SePay: Constant-time Apikey check | Casso V2: HMAC-SHA512 + timestamp <= 300s
    Auth-->>WH: Verified NormalizedIncomingBankTx
    WH->>Recon: processIncomingTransaction(normalizedTx, rawBody)
    Recon->>DB: BEGIN TX
    Recon->>DB: INSERT incoming_payment_events (preserve raw payload)
    Recon->>DB: Check UNIQUE(provider, destination_bank_account, external_tx_id) (BR-27)
    alt Giao dich trung lap (Webhook Retry)
        Recon->>DB: COMMIT raw log / Ignore duplicate allocation
        WH-->>Prov: 200 OK (Idempotent Ack)
    else Giao dich moi
        Recon->>DB: Match ISSUED Invoice by vietqr_reference (or save PaymentTransaction=UNMATCHED)
        Recon->>DB: Lock PaymentTransaction -> Lock Invoice -> Lock TenantAccount FOR UPDATE
        Recon->>DB: Allocate & update InvoicePaymentStatus / CreditLedger + AuditLog & COMMIT
        WH-->>Prov: 200 OK
    end
```

---

## 7. Đồng bộ Giao dịch Bù bằng Polling Adapter (`P0-02`, `BR-27`, `ARCH-02`)

```mermaid
sequenceDiagram
    participant Sched as BankTransactionPollingWorker
    participant Poll as ProviderPollingAdapter (SePay / Casso)
    participant ExtAPI as Provider REST API (/v2/transactions)
    participant Recon as PaymentReconciliationService
    participant DB as PostgreSQL

    Sched->>DB: Read active LandlordBankAccounts & last_polled_cursor (since_id / fromDate)
    Sched->>Poll: fetchTransactionsSince(account, cursor) [Rate-limited <= 1 req/s, outside DB Tx]
    Poll->>ExtAPI: GET /v2/transactions (Bearer / Apikey)
    alt HTTP 429 Rate Limited
        ExtAPI-->>Poll: 429 + Retry-After header
        Poll-->>Sched: Backoff until Retry-After window
    else HTTP 200 OK
        ExtAPI-->>Poll: Page of bank transactions
        loop Moi giao dich tien vao (IN)
            Sched->>Recon: processIncomingTransaction(normalizedTx, rawRecord)
            Recon->>DB: Short TX - Deduplicate on UNIQUE(provider, bank_account, external_tx_id) & Reconcile if new
        end
        Sched->>DB: Update last_polled_cursor
    end
```

---

## 8. Thanh toán Từng phần Nhiều Đợt (`BR-26`, `BR-28`)

```mermaid
sequenceDiagram
    actor Tenant
    participant Recon as PaymentReconciliationService
    participant DB as PostgreSQL

    Note over DB: Invoice INV-01 ISSUED: GrossTotal = 2,500,000 | PaymentStatus = UNPAID
    Tenant->>DB: Gui TenantPaymentReport ("Da chuyen 1tr") -> Chi luu Report, INV-01 van UNPAID (BR-26)
    Recon->>DB: Tx Dot 1 (+1,000,000) -> PaymentAllocation(1,000,000) -> Outstanding=1,500,000 (PARTIALLY_PAID)
    Recon->>DB: Tx Dot 2 (+1,000,000) -> PaymentAllocation(1,000,000) -> Outstanding=500,000 (PARTIALLY_PAID)
    Recon->>DB: Tx Dot 3 (+500,000) -> PaymentAllocation(500,000) -> TotalSettled=2,500,000, Outstanding=0 (PAID)
```

---

## 9. Thanh toán Dư & Ghi nhận vào `CreditLedger` của `TenantAccount` (`BR-28`, `BR-29`)

```mermaid
sequenceDiagram
    participant Recon as PaymentReconciliationService
    participant DB as PostgreSQL

    Note over DB: Invoice INV-02: GrossTotal = 2,000,000, Outstanding = 2,000,000 | Incoming Bank Tx = 2,500,000
    Recon->>DB: BEGIN TX
    Recon->>DB: Lock PaymentTransaction -> Lock Invoice INV-02 -> Lock TenantAccount FOR UPDATE
    Recon->>DB: INSERT PaymentAllocation(txId, INV-02, allocated_amount = 2,000,000)
    Recon->>DB: UPDATE Invoice INV-02 SET cash_allocated = 2,000,000, outstanding = 0, payment_status = 'PAID'
    Recon->>DB: INSERT credit_ledger(tenant_account_id, PAYMENT_OVERPAYMENT_CREDIT, signed_amount = +500,000, txId)
    Recon->>DB: UPDATE tenant_accounts SET cached_credit_balance = cached_credit_balance + 500,000
    Recon->>DB: UPDATE PaymentTransaction SET status = 'FULLY_ALLOCATED' & COMMIT
```

---

## 10. Áp dụng `CreditLedger` Chống Tiêu Trùng (`BR-30`, `ARCH-04`)

```mermaid
sequenceDiagram
    participant ThreadA as Request A (Issue / Apply Credit to INV-03)
    participant ThreadB as Concurrent Request B (Refund Credit)
    participant DB as PostgreSQL

    Note over DB: TenantAccount CachedCreditBalance = 500,000 VND
    ThreadA->>DB: BEGIN TX A & Lock Invoice INV-03 -> Lock TenantAccount FOR UPDATE
    ThreadB->>DB: BEGIN TX B & Attempt Lock TenantAccount FOR UPDATE (Blocked waiting on TX A)
    ThreadA->>DB: Verify CachedCreditBalance (500,000) >= applyAmount (500,000)
    ThreadA->>DB: INSERT credit_ledger(CREDIT_APPLIED_TO_INVOICE, -500,000) & SET cached_credit_balance = 0
    ThreadA->>DB: UPDATE INV-03 credit_applied = 500,000 & COMMIT (Releases Lock)
    DB-->>ThreadB: Lock acquired, reads fresh cached_credit_balance = 0
    ThreadB->>DB: Insufficient credit (0 < 500,000) -> ROLLBACK & return 409 INSUFFICIENT_CREDIT
```

---

## 11. Điều chỉnh Hóa đơn Đã Thanh toán (`PAID`) Sau Khiếu nại (`BR-34`, `BR-35`)

```mermaid
sequenceDiagram
    actor Tenant
    actor Landlord
    participant DispSvc as DisputeWorkflowService
    participant AdjSvc as InvoiceAdjustmentService
    participant DB as PostgreSQL

    Note over DB: Invoice INV-07: GrossTotal = 2,500,000, CashAllocated = 2,500,000 (ISSUED & PAID)
    Tenant->>DispSvc: Submit Dispute on Water Reading (<=7d -> OPEN, or >7d -> LATE_REQUESTED)
    DispSvc->>DB: INSERT Dispute (INV-07 stays ISSUED & PAID - BR-35)
    Landlord->>AdjSvc: Approve Dispute & Confirm Corrected Total = 2,000,000 (-500,000 difference)
    AdjSvc->>DB: BEGIN TX & Lock MeterInstallation -> Lock INV-07 -> Lock TenantAccount FOR UPDATE
    AdjSvc->>DB: Old MeterReading -> SUPERSEDED; INSERT corrected MeterReading(APPROVED)
    AdjSvc->>DB: Preserve INV-07 (ISSUED, PAID) & original 2,500,000 PaymentAllocation
    AdjSvc->>DB: INSERT InvoiceAdjustment(CREDIT_NOTE, original=2.5M, corrected=2.0M, diff=-500,000, APPROVED)
    AdjSvc->>DB: INSERT credit_ledger(INVOICE_ADJUSTMENT_CREDIT, +500,000, adjustmentId)
    AdjSvc->>DB: UPDATE tenant_accounts SET cached_credit_balance = cached_credit_balance + 500,000
    AdjSvc->>DB: UPDATE Dispute -> RESOLVED & INSERT audit_logs & COMMIT
```

---

## 12. Nhận phòng (`Move-in`) & Quyết toán Trả phòng (`Move-out` & `DepositTransaction`) (`BR-01`..`BR-06`, `BR-31`, `BR-32`)

```mermaid
sequenceDiagram
    actor Landlord
    participant ConSvc as ContractAndMoveOutService
    participant DB as PostgreSQL

    Note over Landlord,DB: A. Move-in Activation
    Landlord->>ConSvc: activateMoveIn(contractId)
    ConSvc->>DB: BEGIN TX & Lock Room(AVAILABLE) -> Lock Contract(DRAFT) FOR UPDATE
    ConSvc->>DB: Verify DepositTransaction(INITIAL_COLLECTION) & MOVE_IN_HANDOVER readings APPROVED (BR-04)
    ConSvc->>DB: UPDATE Contract -> ACTIVE & UPDATE Room -> OCCUPIED & COMMIT (BR-01, BR-02)

    Note over Landlord,DB: B. Move-out & Security Deposit Settlement (Initial Deposit = 3,000,000)
    Landlord->>ConSvc: completeMoveOut(contractId, damageItemsWithPhotoIds, nextRoomState)
    ConSvc->>DB: BEGIN TX & Lock Room(OCCUPIED) -> Lock Contract(ACTIVE) -> Lock FinalInvoice FOR UPDATE
    ConSvc->>DB: Verify MOVE_OUT_HANDOVER readings APPROVED (BR-05, BR-19) & Issue Final Invoice (800,000)
    ConSvc->>DB: INSERT DepositTransaction(DEDUCTION_UNPAID_INVOICE, -800,000) & PaymentAllocation(DEPOSIT_OFFSET)
    ConSvc->>DB: INSERT DepositTransaction(DEDUCTION_DAMAGE, -200,000, evidence_image_id) (BR-10, BR-31)
    alt Deposit du trang trai (Con du 2,000,000)
        ConSvc->>DB: INSERT DepositTransaction(REFUND_TO_TENANT, -2,000,000) -> FinalInvoice = PAID
    else No vuot tien coc (BR-06)
        ConSvc->>DB: Deduct up to 3,000,000 -> FinalInvoice stays PARTIALLY_PAID with residual unpaid debt (CreditLedger untouched - BR-32)
    end
    ConSvc->>DB: Mark Handover complete, UPDATE Contract -> ENDED/TERMINATED, UPDATE Room -> MAINTENANCE or AVAILABLE & COMMIT
```
