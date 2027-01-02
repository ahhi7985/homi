import { FormEvent, useState } from "react";
import {
  AuthTokenResponse,
  DemoSessionResponse,
  login,
  registerLandlord,
  startLandlordDemo,
} from "../api";
import { IconAlert, IconBrand, IconCheck } from "./Icons";

interface LoginScreenProps {
  onAuthenticated: (auth: AuthTokenResponse) => void;
  onDemoStarted: (demo: DemoSessionResponse) => void;
}

/**
 * Màn hình Đăng nhập & Đăng ký của Homi (phiên bản thiết kế mới):
 * - Bố cục chia 2 cột rõ ràng, tông Xanh Ngọc Trầm tạo cảm giác tin cậy tài chính.
 * - Có nút "Dùng thử ngay" 1 chạm khởi tạo sẵn khu trọ mẫu để trải nghiệm lập tức.
 */
export function LoginScreen({ onAuthenticated, onDemoStarted }: LoginScreenProps) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [loginIdentifier, setLoginIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [contactPhone, setContactPhone] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      const auth =
        mode === "login"
          ? await login(loginIdentifier.trim(), password)
          : await registerLandlord({
              loginIdentifier: loginIdentifier.trim(),
              password,
              displayName: displayName.trim(),
              contactPhone: contactPhone.trim(),
            });
      onAuthenticated(auth);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể kết nối máy chủ Homi");
    } finally {
      setBusy(false);
    }
  }

  async function handleDemo() {
    setError(null);
    setBusy(true);
    try {
      const demo = await startLandlordDemo();
      onDemoStarted(demo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể khởi tạo phiên dùng thử");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="auth-layout">
      <section className="auth-showcase">
        <div className="brand-mark">
          <div className="brand-icon-box">
            <IconBrand size={20} />
          </div>
          <span>Homi</span>
        </div>

        <div className="auth-headline">
          <h1>Vận hành nhà trọ rõ ràng từng phòng, chuẩn xác từng đồng.</h1>
          <p>
            Thay thế sổ giấy và bảng tính rời rạc bằng một không gian gọn gàng dành riêng cho chủ trọ 5–30 phòng.
          </p>
          <ul className="auth-checklist">
            <li>
              <span className="auth-check-dot"><IconCheck size={13} /></span>
              <span>Sơ đồ phòng trực quan: biết ngay phòng trống, đang thuê và đang sửa</span>
            </li>
            <li>
              <span className="auth-check-dot"><IconCheck size={13} /></span>
              <span>Chụp ảnh đồng hồ điện nước, tự đọc số và cảnh báo khi ảnh mờ</span>
            </li>
            <li>
              <span className="auth-check-dot"><IconCheck size={13} /></span>
              <span>Hóa đơn hàng tháng kèm mã chuyển khoản VietQR, tự giữ tiền thừa</span>
            </li>
            <li>
              <span className="auth-check-dot"><IconCheck size={13} /></span>
              <span>Theo dõi tiền cọc minh bạch và xử lý nhanh sự cố điện nước khẩn cấp</span>
            </li>
          </ul>
        </div>

        <div className="auth-footer-note">
          Homi · Quản lý nhà trọ gọn nhẹ trên cả máy tính và điện thoại
        </div>
      </section>

      <section className="auth-form-pane">
        <div className="auth-box">
          <h2>{mode === "login" ? "Đăng nhập Homi" : "Tạo tài khoản Chủ trọ"}</h2>
          <p className="auth-sub">
            {mode === "login"
              ? "Quản lý toàn bộ phòng trọ, hợp đồng và thu chi tại một nơi."
              : "Tạo tài khoản mới để bắt đầu thiết lập khu trọ của bạn."}
          </p>

          <div className="demo-callout">
            <div>
              <strong>Trải nghiệm ngay không cần đăng ký</strong>
              <span>Vào thẳng khu trọ mẫu có sẵn phòng, hợp đồng và hóa đơn</span>
            </div>
            <button type="button" className="btn btn-primary" disabled={busy} onClick={handleDemo}>
              {busy ? "Đang mở..." : "Dùng thử ngay"}
            </button>
          </div>

          {error && (
            <div className="banner banner-danger" role="alert">
              <IconAlert size={18} />
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={handleSubmit}>
            {mode === "register" && (
              <>
                <div className="field">
                  <label>Họ và tên Chủ trọ *</label>
                  <input
                    className="input"
                    required
                    placeholder="Nguyễn Văn An"
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                  />
                </div>
                <div className="field">
                  <label>Số điện thoại *</label>
                  <input
                    className="input"
                    required
                    placeholder="0905123456"
                    value={contactPhone}
                    onChange={(e) => setContactPhone(e.target.value)}
                  />
                </div>
              </>
            )}

            <div className="field">
              <label>Email đăng nhập *</label>
              <input
                className="input"
                required
                placeholder="chutro@homi.vn"
                value={loginIdentifier}
                onChange={(e) => setLoginIdentifier(e.target.value)}
              />
            </div>

            <div className="field">
              <label>Mật khẩu *</label>
              <input
                className="input"
                type="password"
                required
                minLength={8}
                placeholder="Nhập mật khẩu (tối thiểu 8 ký tự)"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </div>

            <button
              type="submit"
              className="btn btn-primary"
              style={{ width: "100%", padding: "11px 16px", marginTop: 4 }}
              disabled={busy}
            >
              {busy ? "Đang xử lý..." : mode === "login" ? "Đăng nhập" : "Tạo tài khoản"}
            </button>
          </form>

          <p style={{ textAlign: "center", marginTop: 20, color: "var(--text-secondary)", fontSize: "0.9rem" }}>
            {mode === "login" ? "Chưa có tài khoản? " : "Đã có tài khoản Homi? "}
            <button
              type="button"
              style={{
                background: "none",
                border: "none",
                color: "var(--brand)",
                fontWeight: 700,
                cursor: "pointer",
                fontFamily: "inherit",
                fontSize: "inherit",
              }}
              onClick={() => {
                setError(null);
                setMode(mode === "login" ? "register" : "login");
              }}
            >
              {mode === "login" ? "Đăng ký ngay" : "Quay lại đăng nhập"}
            </button>
          </p>
        </div>
      </section>
    </div>
  );
}
