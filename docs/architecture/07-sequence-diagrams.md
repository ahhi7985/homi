# 07 — Core Business Workflow Sequence Diagrams (Final Synchronized Baseline)

Trọn bộ **12 Sơ đồ Tuần tự (Sequence Diagrams)** đồng bộ 100% với mô hình **9 Business Modules + Technical `media` Module + Use-Case Orchestration**, ngưỡng tin cậy AI `0.95`, Outbox Lease Recovery, Casso Flow V3 / SePay Cross-Provider Deduplication, khóa dòng `MasterUtilityBill` và phương trình `AdjustedObligation`.

---

## 1. Người thuê Gửi Ảnh Công tơ Qua Module `media` & Ghi Outbox (`BR-10`, `ARCH-03`, `ARCH-05`)

```mermaid
sequenceDiagram
    actor Tenant
    participant SPA as React SPA
    participant API as MeterReadingController
    participant MetSvc as MeteringSubmissionService
    participant Media as MediaFacade (media module)
    participant S3 as Private MinIO/S3
    participant DB as PostgreSQL

    Tenant->>SPA: Chup anh cong to
    SPA->>SPA: Advisory Canvas Blur/Glare Helper (co nut Upload Anyway)
    SPA->>API: POST /api/v1/meter-installations/{id}/readings (Multipart)
    API->>MetSvc: submitReading(principal, installationId, stream)
    MetSvc->>DB: Verify active Contract ownership (BR-36)
    MetSvc->>Media: initiateTwoStageUpload(landlordId, stream)
    Media->>DB: Tx0 - INSERT image_metadata(status='UPLOADING', upload_lease_expires_at=NOW()+24h)
    Media->>Media: Check Magic Bytes (<=10MB) & compute SHA-256 stream
    Media->>S3: PutObject(uniqueOriginalKey, If-None-Match='*') [Outside DB Tx]
    MetSvc->>DB: Tx1 - Lock image_metadata FOR UPDATE (verify status=='UPLOADING' -> 'COMMITTED')
    MetSvc->>DB: Tx1 - INSERT meter_readings(status='SUBMITTED', original_image_id)
    MetSvc->>DB: Tx1 - INSERT ai_processing_outbox(reading_id, status='PENDING', attempt=0) & COMMIT
    MetSvc-->>Tenant: 202 Accepted (readingId, status='SUBMITTED')
```

---

## 2. Xử lý Vision AI Bất đồng bộ Có Thu hồi Lease (`BR-11`, `BR-14`, `BR-15`, `ARCH-05`, `ARCH-09`)

```mermaid
sequenceDiagram
    participant Worker as VisionAiOutboxWorker
    participant DB as PostgreSQL
    participant Media as MediaFacade
    participant AI as VisionAiPort

    Worker->>DB: TxClaim - SELECT (PENDING or PROCESSING with expired lease_expires_at) FOR UPDATE SKIP LOCKED
    Worker->>DB: TxClaim - SET status='PROCESSING', worker_claim_id, lease_expires_at=NOW()+45s, attempt+1 & COMMIT
    Worker->>Media: loadExifStrippedBytes(originalImageId) [Outside DB Tx, zero PII]
    Worker->>AI: recognizeDigits(strippedBytes, meterType) [Timeout 8s]
    alt AI phan hoi thanh cong
        AI-->>Worker: Result(rawDigits, confidence)
        Worker->>DB: Tx2 - Lock MeterInstallation FOR UPDATE; check reading still SUBMITTED (Idempotent)
        Worker->>DB: Fetch latest APPROVED reading -> previous_reading_snapshot
        Worker->>DB: Check monotonic >= previous (BR-11) + confidence >= 0.95 & 2.5x 3-period avg / zero check (BR-15)
        Worker->>DB: UPDATE meter_readings -> AI_VERIFIED / APPROVED / PENDING_REVIEW & Outbox='COMPLETED'
    else Loi tam thoi va attempt < 3
        Worker->>DB: TxRetry - SET status='PENDING', next_run_at=exponentialBackoff, last_error
    else That bai vinh vien (attempt >= 3)
        Worker->>DB: TxFallback - If reading=='SUBMITTED' SET PENDING_REVIEW & Outbox='FAILED_FALLBACK'
    end
```

---

## 3. Chủ trọ Xem Ảnh (Ủy quyền Qua Module Nghiệp vụ) & Phê duyệt Chỉ số (`BR-13`, `BR-16`, `BR-36`)

```mermaid
sequenceDiagram
    actor Landlord
    participant API as MeterReadingController
    participant MetSvc as MeterReadingApprovalService
    participant Media as MediaFacade
    participant DB as PostgreSQL

    Landlord->>API: GET /api/v1/meter-readings/{readingId}/image-url
    API->>MetSvc: getAuthorizedReadingImageUrl(landlordId, readingId)
    MetSvc->>DB: Verify Landlord owns MeterReading via Room -> BoardingHouse (BR-36)
    MetSvc->>Media: generatePresignedReadUrl(originalImageId, ttl=300s)
    Media-->>Landlord: Short-lived Presigned GET URL
    Landlord->>API: POST /api/v1/meter-readings/{readingId}/approve (finalValue, reason)
    API->>MetSvc: approveReading(landlordId, readingId, finalValue, reason)
    MetSvc->>DB: BEGIN TX & Lock MeterInstallation FOR UPDATE
    MetSvc->>DB: Re-verify latest APPROVED reading -> previous_reading_snapshot (Mục 7.2) & unique cycle (BR-13)
    opt finalValue != raw_ai_reading
        MetSvc->>MetSvc: Require non-empty reason (BR-16)
        MetSvc->>DB: INSERT audit_logs(METER_READING_EDITED)
    end
    MetSvc->>DB: UPDATE meter_readings SET status='APPROVED', reviewed_by=landlordId & COMMIT
```

---

## 4. Thay thế Đồng hồ Hỏng Giữa Kỳ (`BR-08`..`BR-12`)

```mermaid
sequenceDiagram
    actor Landlord
    participant Svc as MeterReplacementService
    participant Media as MediaFacade
    participant DB as PostgreSQL

    Landlord->>Svc: replaceMeter(roomId, oldFinalVal+Photo, newMeterId, newInitVal+Photo, reason)
    Svc->>Media: Upload 2 original photos (UPLOADING -> S3 If-None-Match='*') [Outside DB Tx]
    Svc->>DB: BEGIN TX & Lock Room -> Lock old & new MeterInstallation (UUID ASC)
    Svc->>DB: Commit 2 ImageMetadata rows; verify oldFinalVal >= old previous_reading_snapshot (BR-11)
    Svc->>DB: INSERT MeterReading(INSTALLATION_FINAL, APPROVED) & close old MeterInstallation -> CLOSED
    Svc->>DB: INSERT new MeterInstallation(ACTIVE, initial=newInitVal >= 0) & MeterReading(INSTALLATION_INITIAL, APPROVED)
    Svc->>DB: INSERT audit_logs(METER_REPLACED) & COMMIT
```

---

## 5. Phát hành Hóa đơn Qua `IssueInvoiceUseCase` (Khóa `MasterUtilityBill` & Trừ Credit) (`BR-20`..`BR-24`, `BR-30`)

```mermaid
sequenceDiagram
    actor Landlord
    participant UC as IssueInvoiceUseCase (orchestration)
    participant Prop as PropertyFacade
    participant Bill as BillingFacade (uses DisputeQueryPort)
    participant Pay as PaymentFacade
    participant Con as TenantAccountLockFacade
    participant DB as PostgreSQL

    Landlord->>UC: execute(landlordId, invoiceId)
    UC->>DB: BEGIN TX
    UC->>Prop: Lock MasterUtilityBill (if LANDLORD_MASTER_METER_RESIDENTIAL) & Room FOR UPDATE (BR-23)
    UC->>Con: Lock Contract & TenantAccount FOR UPDATE
    UC->>Bill: Lock Invoice(DRAFT), verify all segments APPROVED (BR-20) & 0 open room Disputes via DisputeQueryPort (BR-21)
    UC->>Bill: Compute Calendar-Day Rent (BR-17) + Supplier-Declared Electricity Quota & Master Cap Check (BR-22, BR-23)
    UC->>Pay: applyAvailableCreditAtIssuance(tenantAccountId, invoiceId, originalGrossTotal)
    Pay->>DB: If credit > 0 -> INSERT credit_ledger(CREDIT_APPLIED_TO_INVOICE, -applyAmt) & decrement cached_credit_balance
    UC->>Bill: Freeze calculation_snapshot JSONB (BR-24), set ISSUED, published_at=NOW(), PaymentStatus
    UC->>DB: INSERT audit_logs(INVOICE_ISSUED) & COMMIT
```

---

## 6. Xử lý Webhook Thanh toán & Chống Trùng Xuyên Cổng (`BR-27`, `BR-28`)

```mermaid
sequenceDiagram
    participant Prov as SePay v2 or Casso Flow V3 Webhook
    participant WH as PaymentWebhookController
    participant Auth as ProviderWebhookAuthenticator
    participant UC as ReconcilePaymentUseCase (orchestration)
    participant DB as PostgreSQL

    Prov->>WH: POST /api/v1/webhooks/{provider}
    WH->>Auth: Authenticate (SePay Apikey | Casso HMAC-SHA512 + timestamp <= 300s)
    WH->>UC: ingestAndReconcile(normalizedEvent, rawJson)
    UC->>DB: BEGIN TX & Lock LandlordBankAccount FOR UPDATE
    UC->>DB: INSERT incoming_payment_events (UNIQUE provider + provider_event_id)
    UC->>DB: Check same-provider UNIQUE(provider, bank_account, external_tx_id)
    UC->>DB: Check cross-provider duplicate on (bank_account, bank_transaction_reference) (Mục 4.3)
    alt Trung cung cong
        UC->>DB: COMMIT & return 200 OK (Idempotent no-op)
    else Nghi trung xuyen cong (SePay + Casso cung bao 1 giao dich ngan hang)
        UC->>DB: INSERT payment_transactions(status='MANUAL_REVIEW') & COMMIT (Khong tu cong tien!)
        WH-->>Prov: 200 OK
    else Giao dich hop le moi tu primary_provider
        UC->>DB: Match ISSUED Invoice by exact vietqr_reference (no fuzzy match) -> Lock Invoice & TenantAccount
        UC->>DB: Create PaymentAllocation, update cash_allocated & PaymentStatus (+ CreditLedger if excess) & COMMIT
        WH-->>Prov: 200 OK
    end
```

---

## 7. Đồng bộ Giao dịch Bù Qua Casso Flow Open API V3 / SePay v2 Polling (`Mục 4.1, 4.2`)

```mermaid
sequenceDiagram
    participant Worker as BankTransactionPollingWorker
    participant Poll as SePayv2 / CassoFlowV3PollingAdapter
    participant Ext as Provider API (sepay.vn/v2 or openapi.casso.vn/flow/v3)
    participant UC as ReconcilePaymentUseCase
    participant DB as PostgreSQL

    Worker->>DB: Load bank accounts with active primary_provider & polling cursor
    Note over Poll,Ext: Casso V3: Exchange app_id/app_secret -> short-lived Bearer JWT | SePay: Bearer API Token (<=1 req/s)
    Worker->>Poll: fetchNewTransactions(account, cursor) [Outside DB Tx]
    Poll->>Ext: GET /transactions (since_id or fromDate)
    Ext-->>Poll: Transaction records
    loop Moi giao dich tien vao
        Worker->>UC: ingestAndReconcile(normalizedTx, rawJson) [Short DB Tx with full BR-27 dedup]
    end
    Worker->>DB: Advance polling cursor
```

---

## 8. Thanh toán Từng phần Nhiều Đợt (`BR-26`, `BR-28`)

```mermaid
sequenceDiagram
    actor Tenant
    participant UC as ReconcilePaymentUseCase
    participant DB as PostgreSQL

    Note over DB: INV-01 ISSUED: OriginalGrossTotal = 2,500,000 | AdjustedObligation = 2,500,000 | UNPAID
    Tenant->>DB: Submit TenantPaymentReport -> Saved as SUBMITTED; INV-01 stays UNPAID, CashAllocated = 0 (BR-26)
    UC->>DB: Payment 1 (+1,000,000) -> Lock Tx & INV-01 -> CashAllocated=1,000,000, Outstanding=1,500,000 (PARTIALLY_PAID)
    UC->>DB: Payment 2 (+1,000,000) -> Lock Tx & INV-01 -> CashAllocated=2,000,000, Outstanding=500,000 (PARTIALLY_PAID)
    UC->>DB: Payment 3 (+500,000) -> Lock Tx & INV-01 -> TotalSettled=2,500,000, Outstanding=0 (PAID)
```

---

## 9. Thanh toán Vượt Nghĩa vụ & Tạo `CreditLedger` (`BR-28`, `BR-29`)

```mermaid
sequenceDiagram
    participant UC as ReconcilePaymentUseCase
    participant DB as PostgreSQL

    Note over DB: INV-02: AdjustedObligation = 2,000,000, TotalSettled = 0 | Incoming Bank Tx = 2,500,000
    UC->>DB: BEGIN TX & Lock PaymentTx -> Lock INV-02 -> Lock TenantAccount (via Contract Facade) FOR UPDATE
    UC->>DB: INSERT PaymentAllocation(2,000,000) & SET PaymentTx.allocated_total = 2,000,000
    UC->>DB: UPDATE INV-02 SET cash_allocated = 2,000,000, payment_status = 'PAID'
    UC->>DB: INSERT credit_ledger(PAYMENT_OVERPAYMENT_CREDIT, +500,000, txId) & increment cached_credit_balance (+500,000) & COMMIT
```

---

## 10. Áp dụng `CreditLedger` Khóa Dòng Chống Tiêu Trùng (`BR-30`)

```mermaid
sequenceDiagram
    participant ReqA as Transaction A (Apply Credit to INV-03)
    participant ReqB as Concurrent Transaction B (Credit Refund)
    participant Con as TenantAccountLockFacade
    participant DB as PostgreSQL

    Note over DB: TenantAccount CachedCreditBalance = 500,000 VND
    ReqA->>Con: lockTenantAccount(tenantAccountId) -> SELECT FOR UPDATE acquired
    ReqB->>Con: lockTenantAccount(tenantAccountId) -> Blocked waiting for ReqA
    ReqA->>DB: INSERT credit_ledger(CREDIT_APPLIED_TO_INVOICE, -500,000) & SET cached_credit_balance = 0 & COMMIT
    Con-->>ReqB: Lock acquired, reads updated cached_credit_balance = 0
    ReqB->>DB: 0 < 500,000 -> ROLLBACK & return 409 INSUFFICIENT_CREDIT_BALANCE
```

---

## 11. Kế toán Điều chỉnh Hóa đơn (`AdjustedObligation` — Examples A, B, C) (`BR-34`, `BR-35`)

```mermaid
sequenceDiagram
    actor Landlord
    participant UC as ApproveInvoiceAdjustmentUseCase (orchestration)
    participant DB as PostgreSQL

    Landlord->>UC: approveAdjustment(invoiceId, disputeId, type, diffAmount)
    UC->>DB: BEGIN TX & Lock MeterInstallation -> Lock Invoice -> Lock TenantAccount FOR UPDATE
    UC->>DB: Preserve Invoice.original_gross_total, invoice_status='ISSUED' & historical PaymentAllocations
    UC->>DB: INSERT invoice_adjustments(APPROVED) & recompute AdjustedObligation = OriginalGross + DebitNotes - CreditNotes
    alt Example A: Paid 2.5M, CreditNote 500k -> AdjustedObligation=2.0M, TotalSettled=2.5M
        UC->>DB: ExcessSettlement = 500,000 (DeltaExcess = 500,000) -> INSERT credit_ledger(+500,000) & mark settled_excess_transferred=500,000
    else Example B: Partially Paid 1.0M on 2.5M, CreditNote 500k -> AdjustedObligation=2.0M, TotalSettled=1.0M
        UC->>DB: OutstandingBalance = 1,000,000, ExcessSettlement = 0 -> KHONG tao CreditLedger ao!
    else Example C: Paid 2.0M, DebitNote +300k -> AdjustedObligation=2.3M
        UC->>DB: Original Invoice keeps historical PAID status; DebitNote tracks independent receivable 300,000 (UNPAID)
    end
    UC->>DB: UPDATE Dispute -> RESOLVED & INSERT audit_logs & COMMIT
```

---

## 12. Nhận phòng (`Move-in`) & Quyết toán Trả phòng (`Move-out` & `DepositTransaction`) (`BR-01`..`BR-06`, `BR-31`, `BR-32`)

```mermaid
sequenceDiagram
    actor Landlord
    participant UC as ContractHandoverUseCases (orchestration)
    participant DB as PostgreSQL

    Note over Landlord,DB: Move-in: GiST daterange check + Atomic Room Occupancy
    Landlord->>UC: activateMoveIn(contractId)
    UC->>DB: BEGIN TX & Lock Room(AVAILABLE) -> Lock Contract(DRAFT) FOR UPDATE
    UC->>DB: Verify GiST non-overlap (BR-01), initial deposit & MOVE_IN_HANDOVER readings APPROVED (BR-04)
    UC->>DB: UPDATE Contract -> ACTIVE & UPDATE Room -> OCCUPIED & COMMIT (BR-02)

    Note over Landlord,DB: Move-out: Handover + Deposit Settlement (3.0M Deposit - 800k Final Bill - 200k Photo Damage = 2.0M Refund)
    Landlord->>UC: completeMoveOut(contractId, damageItemsWithMediaIds, targetRoomState)
    UC->>DB: BEGIN TX & Lock Room(OCCUPIED) -> Lock Contract(ACTIVE) -> Lock FinalInvoice FOR UPDATE
    UC->>DB: Verify MOVE_OUT_HANDOVER readings APPROVED (BR-05, BR-19) & issue Final Invoice
    UC->>DB: INSERT DepositTransaction(DEDUCTION_UNPAID_INVOICE) + DepositTransaction(DEDUCTION_DAMAGE with FK image_metadata) (BR-31)
    UC->>DB: Record REFUND_TO_TENANT (or keep residual unpaid debt on Final Invoice if debt > deposit without touching CreditLedger - BR-06, BR-32)
    UC->>DB: Set handover_completed_at, effective_end_date, Contract -> ENDED/TERMINATED, Room -> MAINTENANCE/AVAILABLE & COMMIT
```
