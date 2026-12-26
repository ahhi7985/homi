# 04 — Multi-Tenancy, Identity Separation & Vietnamese Personal Data Protection

Tài liệu này đặc tả **Kiến trúc Tách biệt Định danh `Tenant` – `User` – `TenantAccount` & Cô lập Đa thuê bao (`P1-04` — Deliverable 7)** cùng **Kiến trúc Bảo vệ Dữ liệu Cá nhân theo Pháp luật Việt Nam (`P1-06` — Deliverable 14)**.

---

## 1. Phân tách `Tenant` vs `User` vs `TenantAccount` (`P1-04`)

Hệ thống tách bạch hoàn toàn 3 khái niệm để phản ánh đúng thực tế một phòng trọ có nhiều người ở cùng (ví dụ 3 sinh viên ở ghép, chỉ 1 người đại diện ký hợp đồng và chịu trách nhiệm thanh toán, 2 người còn lại có thể chưa hoặc không tạo tài khoản đăng nhập):

```mermaid
flowchart LR
    User["User (Tai khoan dang nhap & xac thuc JWT - Optional cho nguoi thue)"]
    Tenant["Tenant (Ho so con nguoi thuc te do Landlord quan ly - Name, Phone, CCCD, Residency)"]
    Landlord["User (ROLE_LANDLORD)"]
    TenantAccount["TenantAccount (Quan he tai chinh: Landlord + Primary Tenant -> UNIQUE)"]
    CreditLedger["CreditLedger (So cai so du co thuoc ve TenantAccount)"]
    Contract["Contract (primary_tenant_account_id)"]
    Occupant["ContractOccupant (contract_id, tenant_id, role: PRIMARY_BILLING | CO_OCCUPANT)"]

    Tenant -->|"0..1 optional user_id"| User
    Landlord -->|"1..N"| Tenant
    Landlord -->|"1..N"| TenantAccount
    Tenant -->|"Primary Tenant"| TenantAccount
    TenantAccount -->|"1..N"| CreditLedger
    TenantAccount -->|"1..N"| Contract
    Contract -->|"1..N"| Occupant
    Tenant -->|"1..N"| Occupant
```

### Quy tắc Định danh & Quyền Riêng tư Tài chính (`BR-29`, `BR-36`)
1. **`Tenant` (Hồ sơ cá nhân thực tế):** Lưu thông tin nhân thân và tình trạng đăng ký cư trú phục vụ hợp đồng thuê và kê khai định mức điện (*Thông tư 60/2025/TT-BCT*). Một người ở cùng (`CO_OCCUPANT`) tồn tại đầy đủ dưới dạng bản ghi `Tenant` và `ContractOccupant` **mà không bắt buộc phải có bản ghi `User` đăng nhập**.
2. **`User` (Danh tính đăng nhập):** Chỉ quản lý thông tin xác thực (`login_identifier`, `password_hash`, `system_role`, `is_demo`). Khi người thuê được cấp hoặc kích hoạt tài khoản web để tự chụp đồng hồ/xem hóa đơn, `Tenant.user_id` được liên kết với `User.id`.
3. **`TenantAccount` (Tài khoản Công nợ & Credit):** Được định danh duy nhất bởi cặp **`(landlord_id, primary_tenant_id)`** — hoàn toàn **không phụ thuộc vào việc `Tenant` đó đã có `User` login hay chưa**. Toàn bộ số dư `CreditLedger` gắn với `TenantAccount` của người thuê chính chịu trách nhiệm thanh toán (`PRIMARY_BILLING`).
4. **Ranh giới bảo mật giữa những người ở cùng:** Người ở cùng (`CO_OCCUPANT`), kể cả khi được cấp tài khoản xem thông tin phòng, **tuyệt đối không được phép truy cập số dư `CreditLedger`, lịch sử giao dịch ngân hàng cá nhân hoặc tiền đặt cọc của người thuê chính** nếu không có phân quyền tường minh (`BR-36`).

---

## 2. Cây Sở hữu Multi-Tenancy & 3 Lớp Cưỡng chế (Deliverable 7)

### 2.1. Cây Sở hữu Chuẩn hóa (Không gắn mù quáng `boarding_house_id`)
* **Cấp Chủ trọ (`landlord_id`):** `BoardingHouse`, `Tenant`, `TenantAccount` (`CreditLedger`), `LandlordBankAccount`, `IncomingPaymentEvent`, `PaymentTransaction` (cho phép hứng giao dịch ngân hàng `UNMATCHED` trước khi xác định được khu trọ/phòng), `ImageMetadata`, `AuditLog`.
* **Cấp Cơ sở Nhà trọ (`boarding_house_id`):** `Room`, `Meter`, `UtilityTariff`, `MasterUtilityBill`.
* **Cấp Kế thừa qua Quan hệ Chuẩn hóa:**
  * `MeterInstallation` kế thừa từ `Room` & `Meter` → `MeterReading` & `AiProcessingOutbox` kế thừa từ `MeterInstallation`.
  * `Contract` nối `Room` & `TenantAccount` → `ContractOccupant`, `Handover`, `DepositTransaction`, `Invoice` (`InvoiceLine`, `InvoiceAdjustment`, `TenantPaymentReport`) kế thừa từ `Contract`.
  * `PaymentAllocation` nối `PaymentTransaction` & `Invoice`; `Dispute` nối `TenantAccount` & `Invoice` / `MeterReading`.

### 2.2. Ba Lớp Chốt chặn Cô lập Dữ liệu (`BR-36`, `BR-38`)
1. **Backend Authorization & Scoped Queries:** Frontend không bao giờ là hàng rào bảo mật. Mọi truy vấn ở Service đều lọc theo `landlord_id` (với `LANDLORD`) hoặc ánh xạ `User.id -> Tenant.id -> TenantAccount.id` (với `TENANT`). Dùng `UUID` cho mọi ID công khai và trả `404 Not Found` đồng nhất khi truy cập tài nguyên chéo thuê bao.
2. **PostgreSQL Composite Foreign Keys:**
   * `Room` và `Meter` khai báo `UNIQUE (id, boarding_house_id)`; `MeterInstallation` tham chiếu khóa ngoại tổ hợp tới cả hai → chặn cứng 100% lỗi gắn đồng hồ Khu trọ A vào phòng Khu trọ B.
   * `BoardingHouse` và `TenantAccount` khai báo `UNIQUE (id, landlord_id)` → chặn cứng lỗi tạo `Contract` hoặc `PaymentAllocation` nối chéo giữa hai Chủ trọ khác nhau.
3. **Demo Firewall:** JWT chứa cờ `is_demo`; kiểm tra kép trên cả Principal và Khu trọ đích, ngăn tuyệt đối trình giả lập thanh toán Demo tác động vào hóa đơn thật (`BR-38`).

---

## 3. Kiến trúc Bảo vệ Dữ liệu Cá nhân Việt Nam (`P1-06` — Deliverable 14)

Thiết kế tuân thủ **Luật Bảo vệ dữ liệu cá nhân số 91/2025/QH15** và **Nghị định số 356/2025/NĐ-CP** (cùng có hiệu lực từ ngày **01/01/2026**). Bảng dưới đây phân định rõ **Nghĩa vụ Pháp lý** và **Kiểm soát Kỹ thuật trong Kiến trúc**:

| Hạng mục Bảo vệ (12 Yêu cầu) | Căn cứ Pháp lý / Nguyên tắc | Kiểm soát Kỹ thuật Cưỡng chế trong Kiến trúc (`ARCH-07`) |
| :--- | :--- | :--- |
| **1. Tối thiểu hóa dữ liệu (`Data Minimization`)** | Chỉ thu thập dữ liệu cần thiết cho mục đích đã xác định. | Chỉ lưu Họ tên, SĐT liên hệ, số CCCD/định danh (phục vụ hợp đồng thuê & xác minh tạm trú tính định mức điện) và ảnh mặt công tơ/hiện trạng phòng. Cấm thu thập sinh trắc học khuôn mặt, danh bạ hay vị trí GPS nền. |
| **2. Giới hạn mục đích (`Processing Purpose`)** | Xử lý đúng mục đích quản lý thuê trọ, tính hóa đơn và nghĩa vụ pháp lý. | Dữ liệu người thuê không được dùng cho quảng cáo, tiếp thị chéo hay chia sẻ cho bên thứ ba ngoài luồng vận hành hợp đồng. |
| **3. Cơ sở pháp lý & Sự đồng ý (`Legal Basis & Consent`)** | Thực hiện nghĩa vụ theo hợp đồng & sự đồng ý rõ ràng của chủ thể dữ liệu (*Luật 91/2025/QH15*). | Lưu vết `privacy_notice_version`, `consented_at` khi người thuê kích hoạt tài khoản đăng nhập; đối với dữ liệu do Chủ trọ nhập từ hợp đồng giấy, yêu cầu Chủ trọ tích xác nhận đã thông báo và được người thuê đồng ý cung cấp thông tin phục vụ quản lý hợp đồng & kê khai tạm trú. |
| **4. Kiểm soát truy cập & Mã hóa dữ liệu nhạy cảm** | Bảo vệ dữ liệu cá nhân nhạy cảm / định danh công dân. | Trường số định danh/CCCD (`national_id_number`) được mã hóa ở tầng ứng dụng bằng **`AES-256-GCM`** trước khi lưu xuống PostgreSQL; trên UI mặc định hiển thị che (`********9123`), chỉ giải mã khi Chủ trọ sở hữu hợp đồng bấm xem có kiểm soát quyền. |
| **5. Chính sách lưu giữ (`Retention Policy`)** | Lưu giữ không vượt quá thời hạn cần thiết hoặc thời hạn pháp luật quy định. | • Ảnh upload dở dang (`UPLOADING` orphan): xóa sau **24 giờ**.<br>• Hồ sơ hợp đồng & chứng từ hóa đơn/sổ cái: lưu giữ trong suốt thời gian hợp đồng hiệu lực cộng thêm thời hạn lưu trữ chứng từ kế toán/thuế & thời hiệu tranh chấp dân sự theo luật định. |
| **6. Quyền truy cập & Chỉnh sửa của Chủ thể** | Quyền được biết, truy cập và yêu cầu đính chính dữ liệu sai. | Người thuê xem trực tiếp thông tin cá nhân, hợp đồng, ảnh đồng hồ của mình trên cổng Tenant và gửi yêu cầu cập nhật thông tin sai cho Chủ trọ phê duyệt có ghi `AuditLog`. |
| **7. Xóa / Ẩn danh hóa & Ngoại lệ lưu trữ pháp lý** | Quyền yêu cầu xóa dữ liệu gắn với ngoại lệ bảo toàn chứng từ tài chính/pháp lý. | Khi hợp đồng đã tất toán hết công nợ, hết hạn lưu giữ bắt buộc và có yêu cầu xóa hợp lệ: hệ thống thực hiện **Ẩn danh hóa / Xóa PII (`Pseudonymization`)** trên bản ghi `Tenant` (xóa tên, SĐT, CCCD mã hóa, gỡ `User`), trong khi vẫn **giữ nguyên các con số tài chính bất biến** trên `Invoice`, `CreditLedger`, `DepositTransaction` để không phá vỡ cân bằng sổ cái. |
| **8. Kho lưu trữ ảnh riêng tư (`Private Image Storage`)** | Ngăn chặn rò rỉ hình ảnh gắn với tài sản/chỗ ở riêng tư. | Bucket MinIO/S3 khóa `Block Public Access`; truy cập bắt buộc qua xác thực Backend và Presigned GET URL hết hạn sau `300 giây`. |
| **9. Bảo vệ khi gửi ảnh tới Vision AI bên thứ ba** | Không tiết lộ dữ liệu cá nhân không cần thiết cho bên xử lý phụ. | Trước khi gọi `VisionAiPort`: Backend **tự động xóa sạch toàn bộ EXIF Metadata** (tọa độ GPS nơi chụp, tên thiết bị điện thoại, thời gian gốc) bằng thư viện xử lý ảnh ở bộ nhớ đệm và **chỉ gửi mảng byte ảnh mặt số đồng hồ kèm mã request ngẫu nhiên** (tuyệt đối không gửi tên người thuê, số phòng, địa chỉ khu trọ hay SĐT trong prompt AI). |
| **10. Đánh giá chuyển dữ liệu xuyên biên giới** | Điều 20 *Luật 91/2025/QH15* & *NĐ 356/2025/NĐ-CP* (hồ sơ đánh giá tác động trong **60 ngày** nếu chuyển DLCN ra nước ngoài). | Nhờ kiểm soát số 9 (chỉ gửi ảnh mặt công tơ cơ học đã xóa EXIF, không chứa dữ liệu định danh cá nhân), luồng OCR giảm thiểu tối đa việc truyền DLCN qua biên giới. Ngoài ra kiến trúc triển khai ưu tiên đặt PostgreSQL & S3/MinIO tại region Việt Nam / khu vực tuân thủ; nếu đơn vị vận hành SaaS dùng hạ tầng Cloud quốc tế để lưu DB chứa PII thì phải lập Hồ sơ đánh giá tác động trong hạn 60 ngày theo luật định. |
| **11. Phát hiện sự cố & Báo cáo trong 72 giờ** | Nghĩa vụ thông báo sự cố lộ, mất dữ liệu cá nhân chậm nhất trong **72 giờ** (*NĐ 356/2025/NĐ-CP*). | Ghi cảnh báo bảo mật tự động khi phát hiện đột biến lỗi `401/403/404` (dò quét ID), sai chữ ký Webhook hoặc lạm dụng lấy URL ảnh; mã `correlation_id` và `AuditLog` cung cấp ngay phạm vi bản ghi bị ảnh hưởng để đơn vị vận hành lập báo cáo sự cố trong khung 72 giờ. |
| **12. Lọc bỏ PII trong Log & `AuditLog`** | Không phát tán dữ liệu cá nhân sang hệ thống log kỹ thuật. | Bộ lọc Logback/SLF4J che mật khẩu, token, SĐT, CCCD. Trong bảng `audit_logs` (`BR-37`), chỉ lưu `UUID` của tác nhân/thực thể và giá trị nghiệp vụ thay đổi; nếu cập nhật trường nhạy cảm như CCCD thì chỉ ghi giá trị đã che (`***123`) hoặc mã băm thay vì lưu văn bản rõ. |
