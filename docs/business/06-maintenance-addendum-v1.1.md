# 06 — Business Specification Addendum v1.1: Maintenance Request & Incident Management

> **Kiểm soát Phiên bản (Version Control — Rule 13 & 14):**
> * Tài liệu này là **Phụ lục Nghiệp vụ Phiên bản v1.1 (Addendum v1.1)** mở rộng trực tiếp năng lực của **Mô-đun M1 — Quản lý Khu trọ, Phòng & Vận hành** (giữ nguyên **6 mô-đun MVP cấp cao**, không đẻ thêm mô-đun MVP thứ 7).
> * Toàn bộ tài liệu gốc Phase 1 v1.0 (`01-mvp-overview.md` đến `05-acceptance-tests.md`), **38 Quy tắc Nghiệp vụ (`BR-01` – `BR-38`)** và **20 Kịch bản Kiểm thử (`AT-01` – `AT-20`)** được giữ nguyên 100%, không bị sửa số hay ghi đè.

---

## 1. Mục tiêu Nghiệp vụ & Phân quyền Người dùng

Cho phép người thuê báo cáo kịp thời các hư hỏng hoặc sự cố mất an toàn tại phòng đang thuê hoặc khu vực dùng chung, đồng thời giúp chủ trọ (quy mô 5–30 phòng) tiếp nhận, đánh giá mức độ khẩn cấp, lên lịch sửa chữa, lưu nhật ký công việc, kiểm soát chi phí sửa chữa tách rời khỏi hóa đơn tự động và lưu trữ bằng chứng lịch sử.

### Ma trận Quyền hạn (`TENANT` vs `LANDLORD`)

| Tác nhân | Các Thao tác Được Phép | Các Hành vi Bị Cấm Tuyệt đối |
| :--- | :--- | :--- |
| **`TENANT`** *(Người thuê hợp lệ có hợp đồng `ACTIVE`)* | 1. Gửi yêu cầu sửa chữa cho **phòng mình đang ở (`ROOM`)** hoặc **khu vực chung của khu trọ mình đang thuê (`COMMON_AREA`)**.<br>2. Chọn danh mục sự cố, mô tả chi tiết, đính kèm ảnh/video bằng chứng.<br>3. Đề xuất mức độ ưu tiên (`reported_priority`) và khung giờ thuận tiện cho thợ vào sửa.<br>4. Theo dõi tiến độ, xem phản hồi/lịch hẹn của Chủ trọ, bổ sung bình luận/bằng chứng.<br>5. Thực hiện hành động nghiệp vụ **Xác nhận hoàn tất** (`RESOLVED -> CLOSED`) hoặc **Yêu cầu mở lại** kèm lý do (`RESOLVED -> IN_PROGRESS`) khi sửa chưa triệt để; hủy yêu cầu báo nhầm khi còn ở `SUBMITTED` (trừ sự cố `EMERGENCY`). | • Xem yêu cầu sửa chữa riêng của phòng/người thuê khác.<br>• Gọi API đổi trạng thái sửa chữa tùy ý (`ACKNOWLEDGED`, `IN_PROGRESS`, `WAITING_PARTS`, `REJECTED`).<br>• Phân công thợ sửa chữa.<br>• Sửa đổi chi phí sửa chữa hoặc quyết định trách nhiệm tài chính của Chủ trọ. |
| **`LANDLORD`** *(Chủ sở hữu khu trọ)* | 1. Xem toàn bộ yêu cầu sửa chữa và bằng chứng thuộc các khu trọ mình sở hữu.<br>2. Tiếp nhận (`ACKNOWLEDGED`) hoặc từ chối yêu cầu không hợp lệ kèm lý do (`REJECTED`).<br>3. Đánh giá và ấn định mức độ ưu tiên chính thức (`assessed_priority` — thay đổi phải có lý do ghi `AuditLog`).<br>4. Lên lịch hẹn (`scheduled_at`), gán thông tin thợ/người phụ trách (`assigned_technician`).<br>5. Cập nhật tiến độ, ghi nhật ký kiểm tra/sửa chữa (`MaintenanceWorkLog`), tải ảnh trước & sau sửa chữa.<br>6. Ghi nhận chi phí sửa chữa thực tế (`MaintenanceCost`), xác nhận hoàn thành (`RESOLVED`), mở lại yêu cầu khi cần, xem thống kê lịch sử bảo trì. | • Truy cập hồ sơ bảo trì thuộc khu trọ của Chủ trọ khác.<br>• Tự động biến chi phí sửa chữa thành khoản nợ hóa đơn hoặc tự động trừ tiền cọc mà không qua quy trình phê duyệt tài chính độc lập có bằng chứng. |

---

## 2. Danh mục Sự cố & Phân cấp Mức độ Khẩn cấp

### 2.1. Năm Danh mục Sự cố Chuẩn (Có thể mở rộng cấu hình)
| Mã Danh mục (`MaintenanceCategory`) | Phạm vi Sự cố Thực tế |
| :--- | :--- |
| **`ELECTRICAL`** | Chập điện, tia lửa điện/khói ổ cắm, dây điện hở, rò điện thiết bị, mất điện phòng/tầng, hỏng CB/công tắc. |
| **`PLUMBING`** | Vỡ ống nước, rò rỉ nước, nghẹt cống thoát sàn, hỏng vòi sen/vòi rửa, hỏng bồn cầu, mất nước cục bộ. |
| **`STRUCTURAL`** | Thấm dột trần/mái, nứt tường, hỏng cửa chính/cửa sổ, kẹt hoặc gãy ổ khóa phòng/cổng. |
| **`APPLIANCE`** | Hỏng máy lạnh, bình nóng lạnh, quạt trần, tủ lạnh/máy giặt hoặc thiết bị do Chủ trọ trang bị theo hợp đồng. |
| **`OTHER`** | Các vấn đề bảo trì hạ tầng và tiện ích khác trong phòng hoặc khu vực chung. |

### 2.2. Bốn Cấp độ Ưu tiên & Quy tắc An toàn Điện Khẩn cấp (`MR-04`, `MR-05`, `MR-07`)
* **`EMERGENCY` (Nguy hiểm tức thì):** Chập điện, bốc khói/tia lửa từ thiết bị điện, dây điện sống bị hở, nghi rò điện ra vỏ kim loại/nước, nguy cơ cháy nổ hoặc điện giật.
* **`URGENT` (Khẩn cấp trong ngày):** Vỡ ống nước tràn lớn, mất điện toàn bộ phòng, hỏng khóa cửa chính không thể khóa/vào phòng.
* **`NORMAL` (Thông thường):** Máy lạnh không mát, rò nước nhỏ giọt, hỏng thiết bị gia dụng thông thường.
* **`LOW` (Ưu tiên thấp):** Lỏng tay nắm cửa, tróc sơn nhẹ, thẩm mỹ không ảnh hưởng sinh hoạt.

> **Quy tắc Bắt buộc cho Sự cố `EMERGENCY` & An toàn Điện:**
> 1. Tách riêng `reported_priority` (người thuê đề xuất) và `assessed_priority` (Chủ trọ đánh giá chính thức). Mọi thay đổi `assessed_priority` bắt buộc nhập lý do và ghi vào `AuditLog` (`MR-07`). Hệ thống **cấm tự động hạ cấp** một yêu cầu `EMERGENCY` và **cấm dùng độ tin cậy AI/nhận diện ảnh tự động** làm căn cứ duy nhất để phân loại hay bác bỏ sự cố khẩn cấp.
> 2. **Hướng dẫn An toàn Khẩn cấp Tức thì (`MR-05`):** Ngay khi người thuê chọn `ELECTRICAL` có triệu chứng nguy hiểm hoặc mức `EMERGENCY`, giao diện bắt buộc hiển thị nổi bật cảnh báo an toàn:
>    * *Tuyệt đối không chạm vào dây điện hở, thiết bị đang bốc khói hoặc khu vực ẩm ướt nghi nhiễm điện.*
>    * *Di chuyển ngay ra khỏi vùng nguy hiểm; chỉ ngắt cầu dao (CB/Aptomat) khi vị trí cầu dao khô ráo và an toàn để tiếp cận.*
>    * *Gọi điện thoại trực tiếp ngay cho Chủ trọ (hiển thị nút gọi SĐT khẩn cấp) và thợ điện chuyên môn; nếu có cháy/khói lớn hoặc tai nạn điện giật, gọi ngay Cứu hỏa `114` / Cấp cứu `115`.*
>    * *Khẳng định rõ: **Việc gửi yêu cầu trên ứng dụng KHÔNG thay thế việc gọi dịch vụ cứu hộ khẩn cấp hoặc gọi điện trực tiếp cho Chủ trọ**.*

---

## 3. Máy Trạng Thái Yêu cầu Sửa chữa (`MaintenanceRequestStatus`)

```mermaid
stateDiagram-v2
    [*] --> SUBMITTED : Tenant tao yeu cau sua chua cho phong dang o hoac khu vuc chung

    SUBMITTED --> ACKNOWLEDGED : Landlord tiep nhan va xac nhan muc do uu tien assessed_priority
    SUBMITTED --> REJECTED : Landlord tu choi yeu cau khong hop le kem ly do bat buoc
    SUBMITTED --> CANCELLED : Huy yeu cau bao nham theo quy tac uy quyen kem ly do

    ACKNOWLEDGED --> IN_PROGRESS : Bat dau kiem tra hoac tien hanh sua chua
    ACKNOWLEDGED --> WAITING_TENANT : Chua the sua do can Tenant phoi hop lich hen mo cua

    IN_PROGRESS --> WAITING_PARTS : Tam dung cho mua vat tu hoac linh kien thay the
    IN_PROGRESS --> WAITING_TENANT : Tam dung cho Tenant phoi hop tiep can phong
    IN_PROGRESS --> RESOLVED : Landlord xac nhan da hoan thanh sua chua kem ket qua

    WAITING_PARTS --> IN_PROGRESS : Da co du vat tu linh kien de tiep tuc sua chua
    WAITING_TENANT --> IN_PROGRESS : Tenant da phoi hop mo cua hoac chot duoc lich tiep can

    RESOLVED --> CLOSED : Tenant bam xac nhan da khac phuc xong hoac Landlord dong sau xac minh
    RESOLVED --> IN_PROGRESS : Tenant yeu cau mo lai hoac Landlord mo lai kem ly do vi loi chua dut diem

    REJECTED --> [*]
    CANCELLED --> [*]
    CLOSED --> [*]
```

### Quy tắc Bảo toàn Máy Trạng Thái
1. Mọi bước chuyển trạng thái đều lưu `actor_id`, `timestamp` và lý do khi từ chối (`REJECTED`), hủy (`CANCELLED`) hoặc mở lại (`RESOLVED -> IN_PROGRESS`) (`MR-06`).
2. Cấp độ ưu tiên (`assessed_priority`) là thuộc tính độc lập, không phải một trạng thái trong vòng đời.
3. **Không tự động đóng theo thời gian:** Một yêu cầu ở `RESOLVED` không tự động chuyển sang `CLOSED` chỉ vì đã trôi qua một số ngày mà không có xác nhận thực tế.
4. Các bản ghi đã `CLOSED`, `REJECTED`, `CANCELLED` trở thành lịch sử bất biến (cấm sửa ngầm nội dung/chi phí) và luôn tra cứu lại được kèm toàn bộ ảnh bằng chứng (`MR-12`).

---

## 4. Mô hình Thông tin, Đánh giá Lịch sử Trạng thái & Tách biệt Tài chính – Phòng

### 4.1. Các Thực thể Khái niệm Cốt lõi
1. **`MaintenanceRequest`:** Lưu `id`, `landlord_id`, `boarding_house_id`, `room_id` (**nullable** cho sự cố khu vực chung `COMMON_AREA`), `contract_id` (hợp đồng ủy quyền lúc người thuê gửi), `tenant_id`, `reported_by`, `location_type` (`ROOM` | `COMMON_AREA`), `category`, `title`, `description`, `preferred_time_note`, `reported_priority`, `assessed_priority`, `status`, các mốc thời gian (`reported_at`, `acknowledged_at`, `scheduled_at`, `resolved_at`, `closed_at`), `assigned_technician`, `landlord_note`, `rejection_or_reopen_reason`.
2. **`MaintenanceWorkLog` (Nhật ký hoạt động sửa chữa):** Lưu từng đợt kiểm tra/thao tác hiện trường (`request_id`, `actor_id`, `work_description`, `started_at`, `completed_at`, `repair_result`) kèm liên kết ảnh trước/sau sửa chữa.
3. **`MaintenanceCost` (Chi phí bảo trì vận hành):** Lưu chi phí thực tế (`request_id`, `cost_category` [`PARTS`, `LABOR`, `EXTERNAL_CONTRACTOR`, `OTHER`], `description`, `amount` kiểu `BigDecimal`, `responsibility_type` [`LANDLORD_RESPONSIBILITY`, `POTENTIAL_TENANT_FAULT`, `WARRANTY_OR_THIRD_PARTY`, `UNDETERMINED`], `responsibility_decision_status`, `contractual_basis_note`, `recorded_by`, `recorded_at`) kèm ảnh hóa đơn mua vật tư/biên nhận qua module `media`.
4. **Đánh giá bảng `MaintenanceStatusHistory` vs `AuditLog` & `MaintenanceWorkLog`:**
   * **Quyết định thiết kế:** Sử dụng một bảng nhẹ **`maintenance_status_events`** bên trong bounded context `maintenance` để hiển thị dòng thời gian trạng thái thân thiện trực tiếp trên màn hình chi tiết phiếu cho cả Người thuê và Chủ trọ (*Ai chuyển từ trạng thái nào sang trạng thái nào, lúc nào, ghi chú cho khách xem*), tách biệt hoàn toàn trách nhiệm với:
     * `MaintenanceWorkLog`: Nhật ký công việc kỹ thuật của thợ/lần xuống kiểm tra thực tế.
     * `AuditLog` (`com.sbh.audit`): Sổ kiểm toán bảo mật toàn hệ thống (ghi nhận thay đổi nhạy cảm như đổi `assessed_priority`, từ chối, mở lại, chốt trách nhiệm bồi thường của khách thuê kèm `correlation_id` — nơi Người thuê không được phép đọc trực tiếp bảng `audit_logs` nội bộ của hệ thống).

### 4.2. Quy tắc Sắt về Tách biệt Chi phí Bảo trì & Sổ cái Tài chính (`MR-09`, `MR-10`)
* **Mặc định tuyệt đối:** Việc ghi nhận một `MaintenanceCost` **không bao giờ tự động tạo nợ cho người thuê, không tự động thêm dòng vào `Invoice` và không tự động trừ `DepositTransaction`**.
* Nếu Chủ trọ xác định hư hỏng do lỗi người thuê gây ra (`POTENTIAL_TENANT_FAULT` → đề xuất thu phí bồi thường): phải lập đủ hồ sơ 8 bước (mô tả hư hỏng + ảnh bằng chứng gốc + chi phí dự kiến/thực tế + căn cứ điều khoản hợp đồng + xác nhận tường minh của Chủ trọ + thông báo cho Người thuê + ghi nhận phản hồi/tranh chấp nếu có) trước khi kích hoạt một luồng nghiệp vụ tài chính riêng qua tầng `orchestration`.

### 4.3. Quy tắc Độc lập Tuyệt đối với `RoomStatus` (`MR-11`)
* *Kịch bản A (Hỏng máy lạnh khi khách đang ở):* `Contract = ACTIVE`, `RoomStatus` giữ nguyên **`OCCUPIED`**, `MaintenanceRequest = IN_PROGRESS`.
* *Kịch bản B (Khách trả phòng, hoàn tất bàn giao và phòng cần sửa chữa):* Xong `Move-out Handover` → `RoomStatus` được chuyển sang **`MAINTENANCE`**, phiếu sửa chữa chạy `IN_PROGRESS`; khi phiếu chuyển sang `RESOLVED`/`CLOSED`, `RoomStatus` **không tự động nhảy về `AVAILABLE`** mà phải do Chủ trọ nghiệm thu phòng tổng thể rồi mở lại theo vòng đời `RoomStatus`.
* *Kịch bản C (Sửa đèn hành lang khu vực chung `COMMON_AREA`):* `room_id = NULL`, trạng thái của mọi phòng trong khu trọ giữ nguyên không đổi.

---

## 5. Mười Hai Quy tắc Nghiệp vụ Mới (`MR-01` – `MR-12`)

*(Giữ nguyên toàn vẹn `BR-01` – `BR-38`, bổ sung namespace độc lập `MR-01` – `MR-12`):*

| Rule ID | Name | Description | Enforcement Layer | Priority |
| :--- | :--- | :--- | :--- | :--- |
| **`MR-01`** | **Tenant Ownership & Scope** | Người thuê chỉ được tạo và xem yêu cầu sửa chữa cho phòng mình đang có hợp đồng `ACTIVE` hoặc khu vực chung (`COMMON_AREA`) của chính khu trọ đó (`TENANT` chỉ thấy phiếu khu vực chung do mình gửi hoặc thông báo chung được Chủ trọ công bố, không thấy phiếu phòng riêng người khác). | **Application Service** (`OwnershipGuard` + `ContractFacade`) & **Database** (`Composite FK` khu trọ) | **CRITICAL** |
| **`MR-02`** | **Required Incident Metadata** | Mọi yêu cầu sửa chữa bắt buộc có `category`, `description`, `location_type` (kèm `room_id` nếu là `ROOM`), `title` và `reported_by`. | **Application Service** (`@Valid`) & **Database** (`NOT NULL` + `CHECK` ràng buộc `location_type <-> room_id`) | **HIGH** |
| **`MR-03`** | **Media Evidence Integrity** | Ảnh/video/chứng từ đính kèm đi qua module `media` bảo toàn bản gốc kèm `SHA-256` và khóa ngoại `ON DELETE RESTRICT`. Ảnh là tùy chọn với báo hỏng thông thường nhưng bắt buộc khi chốt trách nhiệm bồi thường người thuê (`MR-10`). | **Application Service** (`MediaFacade`) & **Database** (`FK ON DELETE RESTRICT`) | **HIGH** |
| **`MR-04`** | **Emergency High-Priority Alert** | Sự cố mức `EMERGENCY` bắt buộc kích hoạt ngay cảnh báo mức cao nhất trên Dashboard Chủ trọ và đẩy vào hàng đợi `notification_outbox` có cơ chế retry khi lỗi gửi kênh ngoài. | **Transaction**, **Notification Worker** | **CRITICAL** |
| **`MR-05`** | **Mandatory Emergency Safety Disclaimer** | Giao diện và phản hồi API đối với sự cố `ELECTRICAL` nguy hiểm / `EMERGENCY` bắt buộc kèm hướng dẫn an toàn điện và tuyên bố rõ việc gửi yêu cầu trên ứng dụng không thay thế gọi cứu hộ khẩn cấp (`114`/`115`) hay liên hệ trực tiếp Chủ trọ. | **Application Service** & **Frontend UI Contract** | **CRITICAL** |
| **`MR-06`** | **Lifecycle Status Traceability** | Mọi bước chuyển `MaintenanceRequestStatus` phải hợp lệ theo máy trạng thái, ghi nhận `actor_id`, `timestamp` và bắt buộc có `reason` khi `REJECTED`, `CANCELLED` hoặc `Reopen (RESOLVED -> IN_PROGRESS)`. | **Application Service**, **Transaction**, **Database** (`maintenance_status_events`) & **AuditLog** | **HIGH** |
| **`MR-07`** | **Assessed Priority Traceability** | Mọi thay đổi `assessed_priority` (đặc biệt khi khác `reported_priority`) phải do `LANDLORD` thực hiện kèm lý do, lưu giá trị cũ – mới và tác nhân; cấm hệ thống tự động hạ cấp yêu cầu `EMERGENCY`. | **Application Service** & **AuditLog** | **HIGH** |
| **`MR-08`** | **Repair Cost Traceability** | Mọi bản ghi `MaintenanceCost` bắt buộc có số tiền `BigDecimal >= 0`, mô tả hạng mục, phân loại trách nhiệm và người ghi nhận kèm dấu thời gian. | **Application Service**, **Database** (`NUMERIC`, `CHECK (amount >= 0)`) & **AuditLog** | **HIGH** |
| **`MR-09`** | **No Automatic Tenant Charges** | Ghi nhận `MaintenanceCost` chỉ là nghiệp vụ vận hành, tuyệt đối không tự động sinh `Invoice`, không tự thêm `InvoiceLine` và không tự động khấu trừ `DepositTransaction`. | **Application Service** & **Module Boundary (`ArchUnit` cấm `maintenance` gọi ghi `billing`/`payment`)** | **CRITICAL** |
| **`MR-10`** | **Approved Financial Responsibility Workflow** | Muốn tính khoản bồi thường hư hỏng cho người thuê phải có đủ ảnh bằng chứng, mô tả, căn cứ hợp đồng, xác nhận của `LANDLORD`, thông báo cho `TENANT` (có ghi nhận đồng thuận hoặc xử lý `Dispute`), và chỉ kết chuyển qua Use-Case ở tầng `orchestration`. | **Application Service** (`orchestration`), **Transaction** & **AuditLog** | **CRITICAL** |
| **`MR-11`** | **RoomStatus Independence** | Tạo, xử lý hay đóng một `MaintenanceRequest` không bao giờ tự động làm thay đổi `RoomStatus` (`OCCUPIED`, `MAINTENANCE`, `AVAILABLE`). | **Application Service** & **Module Boundary (`ArchUnit` cấm `maintenance` ghi bảng `rooms`)** | **CRITICAL** |
| **`MR-12`** | **Immutable Historical Preservation** | Các yêu cầu ở trạng thái kết thúc (`CLOSED`, `REJECTED`, `CANCELLED`) không được phép sửa ngầm hay xóa cứng, bảo toàn toàn bộ nhật ký công việc, chi phí và ảnh bằng chứng. | **Application Service** & **Database** (Trigger chặn `DELETE` / sửa nội dung chốt khi đã đóng) | **HIGH** |

---

## 6. Mười Lăm Kịch bản Kiểm thử Chấp nhận (`MR-AT-01` – `MR-AT-15`)

| Test ID | Scenario | Given / When Summary | Expected Result | Related Rules |
| :--- | :--- | :--- | :--- | :--- |
| **`MR-AT-01`** | Người thuê gửi yêu cầu sửa chữa thông thường | `Tenant` có hợp đồng `ACTIVE` tại `P101` gửi báo hỏng vòi nước (`PLUMBING`, `NORMAL`) kèm ảnh. | Phiếu được tạo ở trạng thái `SUBMITTED`, ảnh gốc lưu qua `media` kèm `SHA-256`, thông báo gửi tới `Landlord`. | `MR-01`, `MR-02`, `MR-03` |
| **`MR-AT-02`** | Người thuê cố báo hỏng cho phòng của người khác | `Tenant` phòng `P101` gửi request truyền `room_id` của phòng `P102` (hoặc khu trọ khác). | Hệ thống từ chối truy cập (`403/404`), không có bản ghi nào được tạo. | `MR-01`, `BR-36` |
| **`MR-AT-03`** | Chủ trọ nhận cảnh báo sự cố `EMERGENCY` | `Tenant` gửi sự cố chập điện ổ cắm với mức `EMERGENCY`. | Tạo ngay cảnh báo ưu tiên cao nhất ghim trên Dashboard `Landlord` và ghi bản ghi ưu tiên cao vào `notification_outbox` có cơ chế retry. | `MR-04` |
| **`MR-AT-04`** | Sự cố điện nguy hiểm hiển thị hướng dẫn an toàn | Người thuê chọn danh mục `ELECTRICAL` / mức `EMERGENCY` có triệu chứng khói/tia lửa/hở điện. | Hệ thống hiển thị rõ hướng dẫn an toàn điện, SĐT khẩn cấp và cảnh báo không phụ thuộc riêng vào app để gọi cứu hộ `114`/`115`. | `MR-05` |
| **`MR-AT-05`** | Chủ trọ tiếp nhận yêu cầu | `Landlord` mở phiếu `SUBMITTED`, xác nhận mức ưu tiên và bấm Tiếp nhận. | Trạng thái chuyển sang `ACKNOWLEDGED`, lưu `acknowledged_at`, thông báo tới `Tenant`. | `MR-06`, `MR-07` |
| **`MR-AT-06`** | Chủ trọ lên lịch hẹn sửa chữa | `Landlord` cập nhật lịch hẹn `scheduled_at` và thông tin thợ `assigned_technician`. | Lịch hẹn và người phụ trách được lưu trữ, gửi thông báo khung giờ sửa cho `Tenant`. | `MR-06` |
| **`MR-AT-07`** | Ghi nhận tiến độ kiểm tra & sửa chữa | Chủ trọ/người phụ trách bắt đầu sửa (`IN_PROGRESS`) và thêm nhật ký kiểm tra kèm ảnh trước khi sửa. | Bản ghi `MaintenanceWorkLog` mới được tạo kèm thời gian và liên kết ảnh trong `media`. | `MR-03`, `MR-06` |
| **`MR-AT-08`** | Tạm dừng chờ linh kiện thay thế | Đang sửa máy lạnh (`IN_PROGRESS`) phát hiện hỏng bo mạch phải đặt hàng 2 ngày. | Trạng thái chuyển hợp lệ sang `WAITING_PARTS` kèm ghi chú lý do, thông báo cho `Tenant`. | `MR-06` |
| **`MR-AT-09`** | Hoàn thành sửa chữa tại hiện trường | Có đủ linh kiện (`WAITING_PARTS -> IN_PROGRESS`), sửa xong và tải ảnh sau sửa chữa. | Trạng thái chuyển sang `RESOLVED`, ghi nhận `resolved_at` và thông báo mời `Tenant` nghiệm thu. | `MR-06` |
| **`MR-AT-10`** | Người thuê xác nhận đã sửa tốt | Phiếu đang ở `RESOLVED`, `Tenant` kiểm tra thiết bị hoạt động tốt và bấm Xác nhận hoàn tất. | Trạng thái chuyển sang `CLOSED`, lưu `closed_at` và khóa chỉnh sửa bản ghi. | `MR-06`, `MR-12` |
| **`MR-AT-11`** | Người thuê yêu cầu mở lại do lỗi tái diễn | Phiếu đang ở `RESOLVED`, nước vẫn rỉ nên `Tenant` bấm Yêu cầu mở lại kèm lý do & ảnh mới. | Lý do được lưu vào lịch sử & `AuditLog`, trạng thái quay lại `IN_PROGRESS` và báo ngay cho `Landlord` (nếu thiếu lý do thì từ chối). | `MR-06` |
| **`MR-AT-12`** | Chủ trọ ghi nhận chi phí & bằng chứng hư hỏng | `Landlord` nhập `MaintenanceCost` (`350.000 VND`, thay khóa cửa gãy) kèm ảnh chụp khóa hỏng & hóa đơn vật tư. | Chi phí, phân loại trách nhiệm và khóa ngoại ảnh bằng chứng được lưu đầy đủ kèm `AuditLog`. | `MR-03`, `MR-08` |
| **`MR-AT-13`** | Ghi nhận chi phí bảo trì KHÔNG tự sinh hóa đơn/trừ cọc | Ngay sau khi `Landlord` lưu `MaintenanceCost` ở `MR-AT-12` (kể cả chọn `POTENTIAL_TENANT_FAULT`). | Số lượng `Invoice`, `InvoiceLine` và `DepositTransaction` của khách thuê giữ nguyên không đổi (`0 VND` tự động cộng nợ). | `MR-09`, `MR-10` |
| **`MR-AT-14`** | Phòng đang có người ở trong suốt quá trình sửa chữa | Phòng `P101` đang `OCCUPIED` (`Contract = ACTIVE`), có phiếu sửa máy lạnh đi từ `SUBMITTED` -> `IN_PROGRESS` -> `RESOLVED`. | `RoomStatus` của `P101` luôn giữ nguyên là **`OCCUPIED`** ở mọi bước. | `MR-11` |
| **`MR-AT-15`** | Phòng trống đang khóa bảo trì sau khi khách cũ trả phòng | Khách cũ đã xong `Move-out Handover`, `Landlord` đặt `RoomStatus = MAINTENANCE` và tạo phiếu sơn lại tường; sau đó thợ sơn xong đóng phiếu sang `CLOSED`. | Dù phiếu sửa chữa đã `CLOSED`, `RoomStatus` vẫn giữ nguyên **`MAINTENANCE`** cho đến khi `Landlord` chủ động mở lại `AVAILABLE`. | `MR-11`, `BR-03`, `BR-05` |
