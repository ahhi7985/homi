# 04 — JWT Hardening, Multi-Tenancy & Vietnamese Personal Data Protection

Tài liệu này quy định **Mô hình Bảo mật Ứng dụng & Cứng hóa JWT / Refresh Cookie (Mục 11 — Required Document 14)**, **Kiến trúc Multi-Tenancy & Phân tách `Tenant` – `User` – `TenantAccount` (Required Document 10)**, và **Kiến trúc Tuân thủ Pháp luật Bảo vệ Dữ liệu Cá nhân Cập nhật 2026 (Mục 10 — Required Document 13)**.

---

## 1. Cứng hóa Xác thực JWT, Refresh Token & Bảo vệ CSRF (Mục 11 — Required Document 14)

| Thành phần Bảo mật | Thiết kế Cưỡng chế Chi tiết (`ARCH-10`) |
| :--- | :--- |
| **1. Băm mật khẩu (`Password Hashing`)** | Sử dụng `BCryptPasswordEncoder` với hệ số chi phí `strength = 12`; cấm lưu mật khẩu rõ hoặc băm yếu (`MD5`/`SHA1`). |
| **2. Giới hạn tần suất đăng nhập (`Login Rate Limiting`)** | Áp dụng bộ giới hạn trượt theo cả `IP` lẫn `login_identifier` (tối đa `5` lần sai liên tiếp trong `15 phút` → khóa tạm thời 15 phút và ghi log cảnh báo bảo mật) để chống vét cạn mật khẩu. |
| **3. `Access Token (JWT)` & Xoay khóa ký (`Signing Key Rotation`)** | Thời hạn sống ngắn **`15 phút`**. Header JWT bắt buộc gắn `kid` (Key Identifier); `NimbusJwtDecoder` nạp tập khóa xác minh hiện hành + khóa phiên bản liền trước (`Active + Previous Key Ring` từ cấu hình môi trường), cho phép **xoay khóa ký định kỳ hoặc khẩn cấp không gây văng phiên đột ngột**. |
| **4. `Refresh Token` & Băm khi lưu trữ (`Hashing at Rest`)** | Thời hạn **`7 ngày`** (`30 phút` cho tài khoản Demo). Sinh ngẫu nhiên mật mã học `256-bit`. **Tuyệt đối không lưu chuỗi Refresh Token thô trong PostgreSQL**: bảng `refresh_tokens` chỉ lưu mã băm **`SHA-256` (`token_hash`)**, `user_id`, `token_family_id`, `expires_at`, `revoked_at`, `replaced_by_hash`. |
| **5. Xoay vòng & Phát hiện Đánh cắp (`Rotation & Reuse Detection`)** | Mỗi lần gọi `/api/v1/auth/refresh`, token cũ bị đánh dấu đã xoay vòng (`replaced_by_hash IS NOT NULL`) và cấp token mới trong cùng `token_family_id`. Nếu kẻ tấn công (hoặc nạn nhân) gửi lại một `token_hash` đã từng được xoay vòng trước đó (**Token Reuse Detected**), hệ thống lập tức **thu hồi toàn bộ `token_family_id`** để cắt đứt phiên bị lộ và bắt đăng nhập lại. |
| **6. Cấu hình Cookie & Chống CSRF cho Luồng Cookie** | Refresh Token chỉ truyền qua Cookie với cờ: `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`. Để bảo vệ tuyệt đối các endpoint nhận Cookie (`/api/v1/auth/refresh`, `/api/v1/auth/logout`) trước tấn công CSRF cùng site phụ, Backend kiểm tra kép: **xác thực chặt Header `Origin` khớp danh sách domain cho phép VÀ kiểm tra Double-Submit CSRF Token (`X-CSRF-Token` header khớp cookie CSRF không-HttpOnly)**. |
| **7. Thu hồi phiên (`Token Revocation`) & Không ghi Log bí mật** | Hỗ trợ đăng xuất thiết bị hiện tại hoặc đăng xuất mọi thiết bị (`revoke all families of user_id`). Nghiêm cấm ghi JWT, Refresh Token, API Key, Secret hay số CCCD đầy đủ vào bất kỳ dòng log nào. |

---

## 2. Phân tách `Tenant` – `User` – `TenantAccount` & Cô lập Multi-Tenancy (Required Document 10)

### 2.1. Phân tách 3 Thực thể Định danh & Quyền Riêng tư Người ở cùng
* **`Tenant`:** Hồ sơ cá nhân ngoài đời thực do Chủ trọ quản lý (`landlord_id`, họ tên, SĐT, CCCD mã hóa `AES-256-GCM`, tình trạng cư trú & kê khai điện lực, `user_id` **tùy chọn**). Những người ở ghép (`CO_OCCUPANT` trong `ContractOccupant`) tồn tại là bản ghi `Tenant` mà không bắt buộc phải có tài khoản đăng nhập `User`.
* **`User`:** Chỉ đại diện cho danh tính đăng nhập hệ thống (`ROLE_LANDLORD` | `ROLE_TENANT`, cờ `is_demo`).
* **`TenantAccount`:** Mối quan hệ công nợ tài chính duy nhất giữa **`(landlord_id, primary_tenant_id)`** — chủ sở hữu độc quyền của sổ `CreditLedger` (`BR-29`). Người thuê chính (`PRIMARY_BILLING`) chịu trách nhiệm thanh toán hóa đơn; người ở cùng không được phép xem số dư `CreditLedger`, tiền đặt cọc hay giao dịch thanh toán của người thuê chính nếu không được cấp quyền tường minh (`BR-36`).

### 2.2. Ủy quyền Xem Ảnh Qua Module Nghiệp vụ Gốc (`Business-First Image Auth` — Mục 5.1)
* Module hạ tầng `media` lưu trữ `ImageMetadata` nhưng **không tự mở endpoint công cộng tải ảnh chung chung bỏ qua ngữ cảnh nghiệp vụ**.
* Mọi yêu cầu lấy Presigned GET URL (`TTL = 300s`) đều phải đi qua kiểm tra quyền của **module nghiệp vụ đang sở hữu bản ghi gắn ảnh đó** (ví dụ: kiểm tra người dùng có quyền xem `MeterReading`, `Handover`, `DepositTransaction`, `Invoice`, `MasterUtilityBill`, `Dispute` hoặc `MaintenanceRequest` / `MaintenanceWorkLog` / `MaintenanceCost` theo `MR-01` đó hay không thông qua `OwnershipGuard`), chỉ khi hợp lệ mới ủy quyền cho `MediaFacade` ký URL tạm thời.

---

## 3. Bảo vệ Dữ liệu Cá nhân Cập nhật (*Luật 91/2025/QH15*, *NĐ 356/2025/NĐ-CP*, *NĐ 392/2026/NĐ-CP* — Mục 10)

Căn cứ hệ thống văn bản pháp luật có hiệu lực tính đến tháng 12/2026: **Luật Bảo vệ dữ liệu cá nhân số 91/2025/QH15** (hiệu lực 01/01/2026), **Nghị định 356/2025/NĐ-CP** (hiệu lực 01/01/2026) và **Nghị định 392/2026/NĐ-CP** (ban hành 20/10/2026 đồng bộ điều kiện tuân thủ an ninh trật tự đối với hoạt động xử lý dữ liệu cá nhân):

### 3.1. Phân tách Cơ sở Pháp lý Theo Từng Hoạt động Xử lý (Không Gộp Chung Một Consent Mơ hồ)

| Nhóm Dữ liệu & Hoạt động Xử lý | Cơ sở Pháp lý Áp dụng | Kiểm soát Hệ thống Tương ứng |
| :--- | :--- | :--- |
| **1. Dữ liệu cần thiết để giao kết & thực hiện Hợp đồng thuê** *(Họ tên, SĐT liên hệ, thời hạn thuê, chỉ số điện/nước, hóa đơn, thanh toán)* | **Thực hiện nghĩa vụ theo hợp đồng** mà chủ thể dữ liệu là một bên tham gia. | Lưu gắn với `Contract`; chỉ xử lý trong phạm vi tính tiền, đối soát và bàn giao phòng. |
| **2. Dữ liệu phục vụ nghĩa vụ theo quy định pháp luật** *(Thông tin xác minh tạm trú/thường trú, hồ sơ kê khai định mức điện với Điện lực, lưu trữ chứng từ kế toán/thuế)* | **Thực hiện nghĩa vụ pháp lý** theo luật định (*Luật Cư trú*, *Thông tư 60/2025/TT-BCT*, pháp luật kế toán/thuế). | Mã hóa `AES-256-GCM` cho số CCCD; áp dụng ngoại lệ bảo toàn sổ cái/chứng từ tài chính trong thời hạn luật định trước khi cho phép xóa/ẩn danh hóa. |
| **3. Tiện ích tùy chọn & Cấp tài khoản Web cho người thuê** *(Nhận thông báo điện tử tùy chọn, kích hoạt tài khoản tự tra cứu)* | **Sự đồng ý riêng biệt, rõ ràng (`Granular Consent`)** theo từng mục đích cụ thể. | Lưu vết `consent_purpose`, `policy_version`, `consented_at`, cho phép người thuê rút lại sự đồng ý đối với các tính năng tùy chọn mà không làm hủy dữ liệu công nợ hợp đồng bắt buộc. |
| **4. Xử lý ảnh công tơ qua Vision AI bên thứ ba** | **Tối thiểu hóa / Phi định danh trước khi gửi** | Backend xóa sạch toàn bộ EXIF (tọa độ GPS, model điện thoại, timestamp) và chỉ gửi byte ảnh mặt đồng hồ cơ học kèm mã yêu cầu ngẫu nhiên (**0% tên, SĐT, CCCD, địa chỉ** gửi sang AI). |

### 3.2. Phân định Chính xác Nghĩa vụ Ứng phó & Thông báo Sự cố Dữ liệu (Điều 23 *Luật 91/2025/QH15*)
Không phát biểu gộp rằng mọi lỗi nhỏ đều có cùng một hạn 72 giờ như nhau. Hệ thống phân tách chính xác 3 cấp độ theo luật:
1. **Ứng phó nội bộ & Lưu trữ hồ sơ sự cố (Mọi sự cố bảo mật):** Ngay khi phát hiện truy cập bất thường, hệ thống khóa phiên/tài khoản liên quan, trích xuất phạm vi ảnh hưởng qua `correlation_id` & `AuditLog`, và **lưu giữ hồ sơ ứng phó sự cố tối thiểu 05 năm** theo quy định.
2. **Nghĩa vụ thông báo cho Cơ quan chuyên trách bảo vệ dữ liệu cá nhân (Bộ Công an) trong hạn `<= 72 giờ`:** Kích hoạt bắt buộc khi phát hiện hành vi vi phạm / sự cố lộ, mất dữ liệu cá nhân **có nguy cơ gây phương hại đến quốc phòng, an ninh quốc gia, trật tự an toàn xã hội hoặc xâm phạm tính mạng, sức khỏe, danh dự, nhân phẩm, tài sản, quyền và lợi ích hợp pháp của chủ thể dữ liệu** (trường hợp thông báo sau 72 giờ phải ghi rõ lý do chậm trễ).
3. **Thông báo trực tiếp cho Chủ thể dữ liệu trong `<= 72 giờ`:** Bắt buộc áp dụng nghiêm ngặt đối với các **nhóm dữ liệu cá nhân đặc thù/nhạy cảm cao** (như dữ liệu vị trí, dữ liệu sinh trắc học — vốn được kiến trúc Smart Boarding House chủ động loại bỏ không thu thập ngay từ thiết kế).

### 3.3. Quy định Chuyển Dữ liệu Cá nhân Xuyên Biên giới (Điều 20 *Luật 91/2025/QH15* & *NĐ 356/2025/NĐ-CP*)
* **Định nghĩa kích hoạt:** Phát sinh khi dữ liệu cá nhân thu thập tại Việt Nam được chuyển ra lưu trữ hoặc xử lý trên máy chủ/đám mây đặt ngoài lãnh thổ Việt Nam.
* **Giải pháp kiến trúc & nghĩa vụ tuân thủ:**
  1. Triển khai mặc định ưu tiên đặt PostgreSQL và S3/MinIO tại máy chủ/region trong lãnh thổ Việt Nam; luồng Vision AI đã loại bỏ toàn bộ PII và EXIF trước khi gọi API.
  2. Trường hợp đơn vị vận hành thực tế triển khai Database/Backup chứa PII của người thuê trên hạ tầng Cloud đặt ở nước ngoài (và không thuộc diện miễn trừ theo luật): bên chuyển dữ liệu bắt buộc lập **Hồ sơ đánh giá tác động chuyển dữ liệu cá nhân xuyên biên giới** và nộp 01 bản chính cho cơ quan chuyên trách bảo vệ dữ liệu cá nhân trong thời hạn **60 ngày** kể từ ngày bắt đầu chuyển dữ liệu, đồng thời cập nhật khi có thay đổi theo quy định.
