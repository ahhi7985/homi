# 08 — Maintenance Request & Incident Management Architecture (`com.sbh.maintenance`)

Tài liệu này đặc tả kiến trúc tích hợp Bounded Context **`com.sbh.maintenance`** mở rộng năng lực cho **Mô-đun M1 (Property, Room & Operations Management)** theo đúng Phụ lục Nghiệp vụ v1.1 (`docs/business/06-maintenance-addendum-v1.1.md`), đảm bảo giữ nguyên 6 mô-đun sản phẩm MVP, không tạo chu trình phụ thuộc và bảo vệ tuyệt đối tính toàn vẹn tài chính.

---

## 1. Vị trí Kiến trúc & Ranh giới Bounded Context (Mục 11.1 & 11.2)

### 1.1. Cập nhật Minh bạch Cấu trúc Mô-đun Toàn Hệ thống
* **Cấp Sản phẩm (Product Scope):** Giữ nguyên **6 Mô-đun MVP cấp cao** (`M1`..`M6`); tính năng Yêu cầu sửa chữa & Quản lý sự cố là phần mở rộng trực thuộc **`M1`**.
* **Cấp Mã nguồn (Modular Monolith Bounded Contexts):**
  * **9 Business Domain Modules hiện hữu:** `auth`, `property`, `contract`, `metering`, `billing`, `payment`, `dispute`, `audit`, `demo`.
  * **+ 1 Business Bounded Context mới hỗ trợ M1:** **`maintenance` (`com.sbh.maintenance`)**.
  * **+ 1 Shared Technical Module:** `media` (`com.sbh.media`).
  * **+ 1 Stateless Application Layer:** `orchestration` (`com.sbh.orchestration`).

### 1.2. Luật Phụ thuộc Không Chu trình (`Spring Modulith 2.1.3` + `ArchUnit 1.5.1`)
* **Quyền sở hữu ghi độc quyền (`Exclusive Write Ownership`):** `com.sbh.maintenance` làm chủ các bảng: `maintenance_requests`, `maintenance_work_logs`, `maintenance_costs`, `maintenance_status_events`, các bảng nối ảnh/tài liệu `maintenance_request_media`, `maintenance_work_log_media`, `maintenance_cost_media`, cùng bảng thông báo ứng dụng `in_app_notifications` / `notification_outbox` (hoặc cổng thông báo dùng chung).
* **Phụ thuộc đi ra hợp lệ (Outbound DAG):**
  * `maintenance -> property` (Chỉ đọc thông tin `BoardingHouse` và `Room` qua Public Facade; **nghiêm cấm** sửa `RoomStatus` — `MR-11`).
  * `maintenance -> contract` (Chỉ đọc qua Public Facade để xác minh `Tenant` đang có hợp đồng `ACTIVE` tại phòng đó hoặc thuộc khu trọ đó cho sự cố `COMMON_AREA` — `MR-01`).
  * `maintenance -> media` (Lưu trữ ảnh sự cố gốc, video ngắn minh chứng, ảnh trước/sau sửa chữa và hóa đơn chi phí kèm `SHA-256` — `MR-03`).
  * `maintenance -> auth` (Kiểm tra Principal & `OwnershipGuard`).
  * `maintenance -> audit` (Ghi `AuditLog` cho thay đổi mức ưu tiên, từ chối, mở lại, chi phí và xác nhận trách nhiệm).
* **Tường lửa Tài chính (`MR-09`, `MR-10`):**
  * **Cấm tuyệt đối** `maintenance` phụ thuộc vào `billing` hay `payment`.
  * **Cấm tuyệt đối** các module `property`, `contract`, `metering`, `billing`, `payment` chọc vào Repository nội bộ `com.sbh.maintenance.internal.*`.
  * Khi và chỉ khi một khoản bồi thường hư hỏng do lỗi người thuê đã hoàn tất đủ quy trình bằng chứng & phê duyệt của `MR-10`, Use-Case **`RouteApprovedMaintenanceChargeUseCase`** tại tầng **`orchestration`** mới đọc bản ghi đã duyệt từ `MaintenanceFacade` và gọi `BillingFacade` để thêm dòng phí vào hóa đơn `DRAFT` (hoặc tạo phiếu thu bồi thường độc lập) trong 1 Transaction có ghi `AuditLog`.

---

## 2. Kiến trúc Thông báo Khẩn cấp Không Dùng WebSocket / Chat (Mục 4 & 9)

Giữ kiến trúc gọn nhẹ cho khu trọ 5–30 phòng (không đưa WebSocket hay Real-time Chat vào MVP):
1. **Cảnh báo An toàn Điện Tức thì (`Emergency Safety Contract` — `MR-05`):**
   * Ngay trên giao diện tạo phiếu (khi chọn `ELECTRICAL` / `EMERGENCY`) và ngay trong payload phản hồi `201 Created` của Backend, hệ thống trả về khối `emergencySafetyGuidance` cố định hướng dẫn không chạm thiết bị rò điện, ngắt CB khi an toàn, hiển thị SĐT gọi thẳng Chủ trọ (`tel:`) và khẳng định ứng dụng không thay thế gọi cứu hỏa `114` / cấp cứu `115`.
2. **Thông báo In-App + Ghim Cảnh báo Đỏ Trên Dashboard Chủ trọ:**
   * Mọi sự kiện vòng đời (`SUBMITTED`, `ACKNOWLEDGED`, `SCHEDULED`, `STATUS_CHANGED`, `RESOLVED`, `REJECTED`, `REOPENED`, bình luận/bằng chứng mới) ghi bản ghi vào `in_app_notifications` trong cùng Transaction nghiệp vụ.
   * Các phiếu có `assessed_priority == EMERGENCY` (hoặc `reported_priority == EMERGENCY` chưa đánh giá) chưa được tiếp nhận/xử lý luôn được ghim thành **Banner Đỏ Khẩn Cấp** ở đầu mọi màn hình của Chủ trọ (SPA gọi nhẹ API đếm badge mỗi `30 giây` khi mở tab).
3. **Hàng đợi Gửi Cảnh báo Khẩn cấp Ra Kênh Ngoài Có Retry (`notification_outbox` — `MR-04`):**
   * Với sự cố `EMERGENCY` và `URGENT`, cùng Transaction lưu phiếu sẽ chèn bản ghi ưu tiên cao vào bảng `notification_outbox` (`channel`: `EMAIL` hoặc kênh thông báo ngoại vi Chủ trọ cấu hình, có `lease_expires_at`, `attempt_count`, `next_run_at`).
   * Worker chạy nền gửi ngay lập tức; nếu lỗi mạng SMTP/HTTP tạm thời sẽ retry nhanh theo chu kỳ `10s -> 30s -> 90s` (tối đa 5 lần). Nếu thất bại hết số lần thử, ghi trạng thái `DELIVERY_FAILED` để Dashboard Chủ trọ cảnh báo kênh email đang lỗi, đồng thời màn hình Người thuê luôn hiển thị nút gọi điện thoại trực tiếp cho Chủ trọ để không bao giờ phụ thuộc đơn độc vào thông báo phần mềm.

---

## 3. Mở rộng Hỗ trợ Đính kèm Bằng chứng Qua Module `media` (Mục 6)

Không tạo dịch vụ lưu trữ file riêng; tái sử dụng hoàn toàn module hạ tầng `com.sbh.media`:
* **Phân loại giai đoạn bằng chứng (`MaintenanceMediaStage`):** `INCIDENT_INITIAL` (ảnh/video lúc khách báo hỏng), `BEFORE_REPAIR` (ảnh thợ chụp hiện trạng trước khi sửa), `AFTER_REPAIR` (ảnh nghiệm thu sau sửa), `COST_RECEIPT` (ảnh hóa đơn vật tư/biên nhận), `REOPEN_EVIDENCE` (bằng chứng khi yêu cầu mở lại).
* **Kiểm soát định dạng & dung lượng an toàn:**
  * Ảnh (`image/jpeg`, `image/png`, `image/webp`): tối đa `10 MB`.
  * Tài liệu chứng từ chi phí (`application/pdf`): tối đa `10 MB` (kiểm tra Magic Bytes `%PDF-`).
  * Video ngắn quay hiện tượng rò nước / tia lửa / tiếng kêu máy lạnh (`video/mp4`, `video/webm` — tùy chọn cấu hình): giới hạn nghiêm ngặt **`<= 25 MB`** (kiểm tra Magic Bytes ISO Base Media `ftyp` / EBML `1A 45 DF A3`), truyền thẳng dạng stream tính `SHA-256` lên MinIO/S3 với `If-None-Match: "*"`.
* **Ủy quyền truy cập (`MR-01`, `BR-36`):** `MaintenanceMediaAuthorizationService` kiểm tra người dùng là `LANDLORD` sở hữu khu trọ hoặc `TENANT` có quyền trên phiếu đó trước khi gọi `MediaFacade.generatePresignedReadUrl(...)`.

---

## 4. Tám Sơ đồ Tuần tự Luồng Bảo trì & Sự cố (Mục 11.4 — Maintenance Sequence Diagrams)

### 4.1. Người thuê Gửi Yêu cầu Sửa chữa Thông thường (`MR-AT-01`, `MR-AT-02`)
```mermaid
sequenceDiagram
    actor Tenant
    participant API as MaintenanceController
    participant Maint as MaintenanceSubmissionService
    participant Con as ContractFacade
    participant Media as MediaFacade
    participant DB as PostgreSQL

    Tenant->>API: POST /api/v1/maintenance-requests (ROOM/COMMON_AREA, PLUMBING, NORMAL, photos)
    API->>Maint: submitRequest(tenantPrincipal, cmd, files)
    Maint->>Con: verifyActiveOccupancyAccess(tenantUserId, boardingHouseId, roomId) (MR-01)
    alt Khong co hop dong ACTIVE tai phong/khu tro do
        Con-->>Maint: AccessDenied
        Maint-->>Tenant: 404 / 403 Forbidden (MR-AT-02)
    else Hop le
        opt Co dinh kem anh/video
            Maint->>Media: uploadOriginalMedia(landlordId, stream) [Two-stage UPLOADING + S3 + SHA-256]
        end
        Maint->>DB: BEGIN TX - Commit media, INSERT maintenance_requests(status='SUBMITTED', RoomStatus UNCHANGED)
        Maint->>DB: INSERT maintenance_status_events & in_app_notifications(LANDLORD) & COMMIT
        Maint-->>Tenant: 201 Created (status='SUBMITTED')
    end
```

### 4.2. Người thuê Gửi Sự cố Điện Khẩn cấp `EMERGENCY` (`MR-AT-03`, `MR-AT-04`)
```mermaid
sequenceDiagram
    actor Tenant
    participant SPA as React SPA
    participant API as MaintenanceController
    participant Maint as MaintenanceSubmissionService
    participant DB as PostgreSQL
    participant NotifW as NotificationOutboxWorker

    Tenant->>SPA: Chon ELECTRICAL + Trieu chung khoi/tia lua (EMERGENCY)
    SPA-->>Tenant: Hien thi ngay Banner An toan Dien, nut goi 114/115 & SDT Chu tro (MR-05)
    SPA->>API: POST /api/v1/maintenance-requests (category=ELECTRICAL, reportedPriority=EMERGENCY)
    API->>Maint: submitRequest(...)
    Maint->>DB: BEGIN TX - INSERT maintenance_requests(status='SUBMITTED', assessed_priority='EMERGENCY')
    Maint->>DB: INSERT High-Priority Dashboard Alert & notification_outbox(priority='EMERGENCY', status='PENDING') & COMMIT
    Maint-->>SPA: 201 Created + emergencySafetyGuidance + landlordEmergencyPhone
    NotifW->>DB: Claim EMERGENCY outbox job FOR UPDATE SKIP LOCKED
    NotifW->>NotifW: Dispatch immediate Email/Alert to Landlord (Retry 10s, 30s, 90s on failure)
```

### 4.3. Chủ trọ Tiếp nhận, Đánh giá Ưu tiên & Lên Lịch Sửa chữa (`MR-AT-05`, `MR-AT-06`)
```mermaid
sequenceDiagram
    actor Landlord
    participant API as MaintenanceController
    participant Maint as MaintenanceManagementService
    participant Audit as AuditFacade
    participant DB as PostgreSQL

    Landlord->>API: POST /api/v1/maintenance-requests/{id}/acknowledge (assessedPriority, priorityReason, scheduledAt, technician)
    API->>Maint: acknowledgeAndSchedule(landlordId, id, cmd)
    Maint->>DB: BEGIN TX & Lock maintenance_requests FOR UPDATE (verify landlord_id)
    opt assessedPriority != reportedPriority
        Maint->>Maint: Require non-empty priorityReason; forbid auto-downgrade (MR-07)
        Maint->>Audit: log(MAINTENANCE_PRIORITY_CHANGED, oldPriority, newPriority, priorityReason)
    end
    Maint->>DB: UPDATE status='ACKNOWLEDGED', acknowledged_at=NOW(), scheduled_at, assigned_technician
    Maint->>DB: INSERT maintenance_status_events & in_app_notifications(TENANT) & COMMIT
    Maint-->>Landlord: 200 OK
```

### 4.4. Ghi nhận Tiến độ Sửa chữa & Chờ Linh kiện (`MR-AT-07`, `MR-AT-08`)
```mermaid
sequenceDiagram
    actor Landlord
    participant Maint as MaintenanceWorkService
    participant Media as MediaFacade
    participant DB as PostgreSQL

    Landlord->>Maint: startWorkAndAddLog(requestId, workDesc, beforePhotos)
    Maint->>Media: uploadOriginalMedia(BEFORE_REPAIR) [Outside DB Tx]
    Maint->>DB: BEGIN TX - UPDATE status='IN_PROGRESS' (Room stays OCCUPIED - MR-11, MR-AT-14)
    Maint->>DB: INSERT maintenance_work_logs + maintenance_work_log_media & COMMIT
    opt Can dat mua linh kien thay the
        Landlord->>Maint: markWaitingParts(requestId, partNote)
        Maint->>DB: BEGIN TX - UPDATE status='WAITING_PARTS', INSERT status_event & notify Tenant & COMMIT (MR-AT-08)
    end
```

### 4.5. Hoàn thành Sửa chữa & Người thuê Nghiệm thu Đóng Phiếu (`MR-AT-09`, `MR-AT-10`, `MR-AT-15`)
```mermaid
sequenceDiagram
    actor Landlord
    actor Tenant
    participant Maint as MaintenanceLifecycleService
    participant Media as MediaFacade
    participant DB as PostgreSQL

    Landlord->>Media: uploadOriginalMedia(AFTER_REPAIR) [Outside DB Tx]
    Landlord->>Maint: resolveRequest(requestId, resolutionNote, afterMediaIds)
    Maint->>DB: BEGIN TX - UPDATE status='RESOLVED', resolved_at=NOW() (RoomStatus UNCHANGED!)
    Maint->>DB: INSERT status_event & notify Tenant to verify & COMMIT (MR-AT-09)

    Tenant->>Maint: confirmResolution(tenantUserId, requestId)
    Maint->>DB: BEGIN TX & Lock request - Verify reporter/contract ownership & status=='RESOLVED'
    Maint->>DB: UPDATE status='CLOSED', closed_at=NOW() & INSERT status_event & AuditLog & COMMIT (MR-AT-10)
```

### 4.6. Người thuê Yêu cầu Mở lại Phiếu Do Chưa Khắc phục Dứt điểm (`MR-AT-11`)
```mermaid
sequenceDiagram
    actor Tenant
    participant Maint as MaintenanceLifecycleService
    participant Audit as AuditFacade
    participant DB as PostgreSQL

    Tenant->>Maint: requestReopen(tenantUserId, requestId, reopenReason, newEvidenceMediaIds)
    Maint->>Maint: Validate status == 'RESOLVED' & non-empty reopenReason (MR-06)
    Maint->>DB: BEGIN TX & Lock maintenance_requests FOR UPDATE
    Maint->>DB: UPDATE status='IN_PROGRESS', resolved_at=NULL
    Maint->>DB: INSERT maintenance_status_events(REOPENED, reopenReason) & high-visibility Landlord notification
    Maint->>Audit: log(MAINTENANCE_REOPENED_BY_TENANT, RESOLVED, IN_PROGRESS, reopenReason)
    Maint->>DB: COMMIT
```

### 4.7. Chủ trọ Ghi nhận Chi phí Bảo trì — Tuyệt đối Không Tự Tạo Nợ/Hóa đơn (`MR-AT-12`, `MR-AT-13`)
```mermaid
sequenceDiagram
    actor Landlord
    participant Maint as MaintenanceCostService
    participant Media as MediaFacade
    participant Audit as AuditFacade
    participant DB as PostgreSQL

    Landlord->>Media: uploadOriginalMedia(COST_RECEIPT) [Outside DB Tx]
    Landlord->>Maint: recordCost(requestId, amount=350000, desc, responsibility='POTENTIAL_TENANT_FAULT', receiptMediaId)
    Maint->>DB: BEGIN TX - INSERT maintenance_costs(amount=350000, billing_transfer_status='NOT_BILLED')
    Maint->>Audit: log(MAINTENANCE_COST_RECORDED, amount=350000, responsibility)
    Maint->>DB: COMMIT
    Note over DB: Invoices, InvoiceLines, CreditLedger & DepositTransactions remain 100% UNTOUCHED (MR-09, MR-AT-13)
```

### 4.8. Chuyển Khoản Bồi thường Hư hỏng Đã Phê duyệt Qua `orchestration` (`MR-10`)
```mermaid
sequenceDiagram
    actor Landlord
    participant Orch as RouteApprovedMaintenanceChargeUseCase (orchestration)
    participant Maint as MaintenanceFacade
    participant Bill as BillingFacade
    participant Audit as AuditFacade
    participant DB as PostgreSQL

    Note over Landlord,Orch: Chi thuc hien sau khi da co anh bang chung, can cu hop dong, thong bao Tenant & xac nhan cua Landlord
    Landlord->>Orch: addApprovedDamageCostToDraftInvoice(landlordId, maintenanceCostId, targetDraftInvoiceId)
    Orch->>DB: BEGIN TX (Lock Contract -> Invoice(DRAFT) -> MaintenanceCost FOR UPDATE)
    Orch->>Maint: verifyAndMarkTransferredToBilling(maintenanceCostId, targetDraftInvoiceId)
    Note over Maint: Verify evidence media exists, contractual_basis_note != empty, responsibility_confirmed == true, not already billed (MR-10)
    Orch->>Bill: appendDamageLineToDraftInvoice(targetDraftInvoiceId, desc, amount, maintenanceCostId)
    Orch->>Audit: log(TENANT_MAINTENANCE_CHARGE_ROUTED, maintenanceCostId, targetDraftInvoiceId)
    Orch->>DB: COMMIT
```

---

## 5. Bảng Truy vết `MR-01` – `MR-12` & Điều kiện Tiên quyết Thiết kế Database Phase 3 (Mục 13.8 – 13.10)

### 5.1. Ma trận Truy vết Quy tắc Bảo trì (`MR-01` – `MR-12`)
| Rule ID | Bounded Context | Application Service / Use Case | Conceptual Database Enforcement | Acceptance Tests |
| :---: | :--- | :--- | :--- | :--- |
| `MR-01` | `maintenance`, `contract` | `MaintenanceSubmissionService` | Composite FK `(boarding_house_id, landlord_id)` + kiểm tra quyền hợp đồng `ACTIVE` | `MR-AT-01`, `MR-AT-02` |
| `MR-02` | `maintenance` | `MaintenanceSubmissionService` | `NOT NULL` + `CHECK ((location_type='ROOM' AND room_id IS NOT NULL) OR (location_type='COMMON_AREA' AND room_id IS NULL))` | `MR-AT-01` |
| `MR-03` | `maintenance`, `media` | `MediaFacade`, `MaintenanceCostService` | Bảng nối `maintenance_*_media` với `FK REFERENCES image_metadata(id) ON DELETE RESTRICT` | `MR-AT-01`, `MR-AT-07`, `MR-AT-12` |
| `MR-04` | `maintenance` | `MaintenanceSubmissionService`, `NotificationOutboxWorker` | Ghi nguyên tử `in_app_notifications` + `notification_outbox` có `lease_expires_at` & retry | `MR-AT-03` |
| `MR-05` | `maintenance` | `EmergencySafetyPolicy` | Trả kèm hằng số hướng dẫn an toàn điện & disclaimer trên mọi sự cố điện/khẩn cấp | `MR-AT-04` |
| `MR-06` | `maintenance`, `audit` | `MaintenanceLifecycleService` | Bảng `maintenance_status_events` + `CHECK` bắt buộc `reason` khi `REJECTED`/`CANCELLED`/`REOPENED` + `AuditLog` | `MR-AT-05`..`MR-AT-11` |
| `MR-07` | `maintenance`, `audit` | `MaintenanceManagementService` | Ghi `AuditLog` khi đổi `assessed_priority`; cấm tự động hạ cấp `EMERGENCY` | `MR-AT-05` |
| `MR-08` | `maintenance`, `audit` | `MaintenanceCostService` | `NUMERIC(15,0)`, `CHECK (amount >= 0)`, `recorded_by NOT NULL` + `AuditLog` | `MR-AT-12` |
| `MR-09` | `maintenance` | `MaintenanceCostService` | `ArchUnit` cấm `maintenance` gọi ghi `billing`/`payment`/`contract`; không có DB Trigger cộng tiền tự động | `MR-AT-13` |
| `MR-10` | `orchestration`, `maintenance`, `billing` | `RouteApprovedMaintenanceChargeUseCase` | Cột `billing_transfer_status` + `UNIQUE` chống kết chuyển trùng 1 khoản chi phí 2 lần + `CHECK` đủ căn cứ hợp đồng | `MR-AT-12`, `MR-AT-13` |
| `MR-11` | `maintenance`, `property` | All Maintenance Services | `ArchUnit` cấm `maintenance` ghi bảng `rooms`; hai máy trạng thái độc lập hoàn toàn | `MR-AT-14`, `MR-AT-15` |
| `MR-12` | `maintenance` | `MaintenanceLifecycleService` | Trigger / Service chặn `DELETE` và chặn sửa phiếu ở trạng thái `CLOSED`, `REJECTED`, `CANCELLED` | `MR-AT-10`, `MR-AT-12` |

### 5.2. Điều kiện Tiên quyết Bổ sung Cho Phase 3 (PostgreSQL ERD & Flyway Prerequisites)
Khi thiết kế ERD và `V1__init_schema.sql` ở Phase 3, kiến trúc Database phải bao phủ thêm nhóm thực thể bảo trì sau (chuẩn hóa chặt, không dư thừa):
1. `maintenance_requests`: Hỗ trợ `room_id` nullable kèm `CHECK` ràng buộc chặt với `location_type` (`ROOM` vs `COMMON_AREA`); Composite FK `(room_id, boarding_house_id)` đảm bảo phòng báo hỏng thuộc đúng khu trọ đó; tách cột `reported_priority` và `assessed_priority`; Index tối ưu cho truy vấn ghim cảnh báo đỏ `(landlord_id, status, assessed_priority)`.
2. `maintenance_status_events`: Lưu lịch sử chuyển trạng thái hiển thị cho khách thuê & chủ trọ.
3. `maintenance_work_logs`: Lưu hoạt động kiểm tra, sửa chữa thực tế của thợ.
4. `maintenance_costs`: Lưu chi phí `NUMERIC`, phân loại trách nhiệm, căn cứ hợp đồng, trạng thái kết chuyển tài chính chống tính trùng.
5. Các bảng gắn kết media có kiểu (`maintenance_request_media`, `maintenance_work_log_media`, `maintenance_cost_media`) trỏ `FK ... ON DELETE RESTRICT` tới bảng quản lý tệp của module `media`.
6. `in_app_notifications` và `notification_outbox` (có cơ chế `lease_expires_at` tương tự `ai_processing_outbox`) phục vụ thông báo vòng đời bảo trì, hóa đơn và cảnh báo `EMERGENCY`.
