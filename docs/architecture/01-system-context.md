# 01 — System Context Architecture (C4 Level 1)

Tài liệu này xác định ranh giới tổng thể của hệ thống **Smart Boarding House**, các tác nhân con người tương tác trực tiếp và các hệ thống bên ngoài được tích hợp qua các cổng giao tiếp cô lập.

---

## 1. Mục tiêu Kiến trúc Tổng thể
Thiết kế hệ thống phù hợp thực tế vận hành cho các khu nhà trọ quy mô **5–30 phòng**:
* **Đủ gọn nhẹ để vận hành và bảo trì:** Không lạm dụng Microservices, Kafka hay hạ tầng doanh nghiệp cồng kềnh không cần thiết.
* **Đủ chặt chẽ cho dữ liệu tiền bạc & bằng chứng pháp lý:** Đảm bảo tính nguyên tử (ACID) cho hóa đơn/sổ cái, cô lập tuyệt đối dữ liệu giữa các chủ trọ (Multi-tenancy), bảo vệ ảnh chụp công tơ gốc và không phụ thuộc cứng vào một nhà cung cấp AI hay cổng thanh toán duy nhất.

---

## 2. Sơ đồ Ngữ cảnh Hệ thống (System Context Diagram)

```mermaid
flowchart TB
    Landlord["Landlord (Chu nha tro 5-30 phong)"]
    Tenant["Tenant (Nguoi thue tro)"]
    Recruiter["Recruiter / Evaluator (1-Click Demo Viewer)"]

    SBH["Smart Boarding House Platform (Rental, Photo Metering, Billing & Ledger System)"]

    VisionAI["External Vision AI Service (OCR / Multimodal LLM API)"]
    PaymentHub["VietQR & Bank Webhook Provider (Napas247 QR / Bank Transaction Aggregator)"]
    ObjectStore["S3-Compatible Object Storage (MinIO Local / Cloud S3 Private Bucket)"]

    Landlord -->|"Quan ly khu tro, hop dong, duyet chi so, phat hanh hoa don, doi soat thu chi (HTTPS)"| SBH
    Tenant -->|"Chup anh cong to, xem hoa don & anh goc, quet VietQR, gui khieu nai (HTTPS)"| SBH
    Recruiter -->|"Trai nghiem 1-Click Landlord/Tenant Demo tren tap du lieu co lap (HTTPS)"| SBH

    SBH -->|"Gui anh cong to doc chi so & nhan JSON ket qua + confidence (HTTPS REST)"| VisionAI
    SBH -->|"Sinh du lieu ma VietQR dong theo hoa don"| PaymentHub
    PaymentHub -->|"Day Webhook bien dong so du kem chu ky HMAC (HTTPS Webhook)"| SBH
    SBH -->|"Luu anh goc bat bien & cap Presigned URL ngan han (S3 API)"| ObjectStore
```

---

## 3. Đặc tả các Tác nhân & Hệ thống Ngoại vi

### 3.1. Các Tác nhân Người dùng (Human Actors)
| Tác nhân | Giao diện sử dụng | Trách nhiệm & Ranh giới Tin cậy |
| :--- | :--- | :--- |
| **`LANDLORD` (Chủ trọ)** | Web App (Desktop & Mobile Browser) | Chủ sở hữu dữ liệu của các khu trọ do mình tạo; chịu trách nhiệm phê duyệt cuối cùng các chỉ số `PENDING_REVIEW`, chỉ số do người thuê gửi, phát hành hóa đơn và quyết toán tiền cọc. |
| **`TENANT` (Người thuê)** | Web App ưu tiên Mobile Browser (Camera) | Truy cập giới hạn trong phạm vi hợp đồng, phòng, hóa đơn, sổ `CreditLedger` và tiền cọc của chính mình. Mọi dữ liệu người thuê gửi lên (ảnh công tơ, thông báo chuyển khoản) đều được xem là **Input chưa tin cậy (Untrusted Input)** phải qua xác thực. |
| **`DEMO_VIEWER` (Nhà tuyển dụng)** | Web App (1-Click Demo Entry) | Sử dụng luồng nghiệp vụ thật trên khu trọ mẫu được gắn cờ `is_demo = true`, tuyệt đối không chạm được vào dữ liệu của người dùng thật và không gọi ra cổng thanh toán thật. |

### 3.2. Các Hệ thống Tích hợp Bên ngoài (External Systems)
| Hệ thống Ngoại vi | Vai trò | Chiến lược Chịu lỗi (Fault Tolerance & Fallback) |
| :--- | :--- | :--- |
| **Vision AI Service** | Nhận diện dãy chữ số trên mặt đồng hồ điện/nước và trả về `confidence_score`. | **Không phải điểm nghẽn sống còn (Non-blocking):** Nếu API AI bị lỗi mạng, hết quota hoặc quá thời gian chờ (`timeout > 8s`), hệ thống vẫn lưu thành công ảnh gốc và tự động chuyển bản ghi sang `PENDING_REVIEW` để người dùng nhập/duyệt tay — không bao giờ làm tê liệt kỳ thu tiền trọ. |
| **VietQR & Bank Webhook Provider** | Sinh chuỗi QR chuẩn Napas247 gắn mã tham chiếu hóa đơn; gửi thông báo giao dịch tiền vào tài khoản ngân hàng của Chủ trọ. | Nếu dịch vụ Webhook tạm ngưng hoặc Chủ trọ chưa kết nối Webhook tự động, hệ thống hoạt động trọn vẹn qua luồng **Manual Reconciliation** (đối soát sao kê/tiền mặt có lưu vết kiểm toán). |
| **S3-Compatible Object Storage** | Lưu trữ file nhị phân ảnh chụp công tơ, ảnh hư hỏng tài sản, ảnh hóa đơn điện tổng EVN và chứng từ thanh toán. | Tách hoàn toàn dữ liệu file nặng khỏi PostgreSQL. Mọi bucket đều ở chế độ **Private**; ứng dụng kiểm tra quyền sở hữu trước khi cho phép truy xuất ảnh. |
