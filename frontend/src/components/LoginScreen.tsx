import { FormEvent, useState } from "react";
import {
  AuthTokenResponse,
  DemoSessionResponse,
  login,
  registerLandlord,
  startLandlordDemo,
} from "../api";

interface LoginScreenProps {
  onAuthenticated: (auth: AuthTokenResponse) => void;
  onDemoStarted: (demo: DemoSessionResponse) => void;
}

/**
 * Màn hình Đăng nhập & Đăng ký chia đôi 2 cột chuẩn bố cục 5F dành cho thương hiệu Homi.
 * - Cột trái: Nền xanh dương chuyển sắc hiện đại + 4 giá trị cốt lõi của Homi.
 * - Cột phải: Hộp "Dùng thử nhanh 1-Click" gọi thẳng API Demo Backend (is_demo = true)
 *   kèm biểu mẫu Đăng nhập / Đăng ký Chủ trọ thực tế.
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

  async function handleOneClickDemo() {
    setError(null);
    setBusy(true);
    try {
      const demo = await startLandlordDemo();
      onDemoStarted(demo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể khởi tạo phiên Demo");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="homi-login-shell">
      <section className="homi-login-hero">
        <div className="homi-brand-row">
          <div className="homi-logo-badge">H</div>
          <span>Homi</span>
        </div>

        <div className="homi-hero-copy">
          <h1>Quản lý nhà trọ gọn trong một ứng dụng</h1>
          <ul className="homi-hero-bullets">
            <li>✓ Sơ đồ phòng trống / đang thuê / bảo trì nhìn là thấy ngay</li>
            <li>✓ Chụp ảnh đồng hồ điện nước, Vision AI tự đọc số &amp; duyệt Maker–Checker</li>
            <li>✓ Hóa đơn có mã VietQR chuyển khoản, ví tiền thừa &amp; sổ cái cọc bất biến</li>
            <li>✓ Cảnh báo sự cố chập điện khẩn cấp, khiếu nại &amp; hợp đồng sắp hết hạn</li>
          </ul>
        </div>

        <div className="homi-hero-footer">
          Dùng tốt trên điện thoại · Dữ liệu mã hóa AES-256-GCM · PostgreSQL 16 + Spring Boot 4
        </div>
      </section>

      <section className="homi-login-panel">
        <div className="homi-login-card">
          <h2>{mode === "login" ? "Chào mừng trở lại" : "Tạo tài khoản Chủ trọ"}</h2>
          <p className="homi-login-subtitle">
            {mode === "login"
              ? "Nhập tài khoản Homi của bạn hoặc trải nghiệm ngay với 1 chạm."
              : "Khởi tạo khu trọ và quản lý phòng chỉ trong 30 giây."}
          </p>

          <div className="homi-demo-banner">
            <div>
              <strong style={{ display: "block", fontSize: "0.88rem" }}>
                Trải nghiệm ngay (Recruiter Demo)
              </strong>
              <span style={{ fontSize: "0.8rem", color: "var(--text-muted)" }}>
                Tạo sẵn Khu trọ, Phòng, Hợp đồng, Hóa đơn VietQR &amp; Sự cố khẩn cấp
              </span>
            </div>
            <button
              type="button"
              className="homi-btn primary"
              disabled={busy}
              onClick={handleOneClickDemo}
            >
              {busy ? "Đang tạo..." : "Dùng thử 1-Click"}
            </button>
          </div>

          {error && (
            <div className="homi-alert-emergency" role="alert">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit}>
            {mode === "register" && (
              <>
                <div className="homi-field">
                  <label>Họ và tên Chủ trọ *</label>
                  <input
                    className="homi-input"
                    required
                    placeholder="Nguyễn Văn An"
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                  />
                </div>
                <div className="homi-field">
                  <label>Số điện thoại liên hệ *</label>
                  <input
                    className="homi-input"
                    required
                    placeholder="0905123456"
                    value={contactPhone}
                    onChange={(e) => setContactPhone(e.target.value)}
                  />
                </div>
              </>
            )}

            <div className="homi-field">
              <label>Email / Tên tài khoản *</label>
              <input
                className="homi-input"
                required
                placeholder="chutro@homi.vn"
                value={loginIdentifier}
                onChange={(e) => setLoginIdentifier(e.target.value)}
              />
            </div>

            <div className="homi-field">
              <label>Mật khẩu *</label>
              <input
                className="homi-input"
                type="password"
                required
                minLength={8}
                placeholder="••••••••"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </div>

            <button
              type="submit"
              className="homi-btn primary"
              style={{ width: "100%", padding: "11px 16px", marginTop: 6 }}
              disabled={busy}
            >
              {busy
                ? "Đang xử lý..."
                : mode === "login"
                ? "Đăng nhập →"
                : "Đăng ký tài khoản →"}
            </button>
          </form>

          <p style={{ textAlign: "center", marginTop: 18, color: "var(--text-muted)" }}>
            {mode === "login" ? "Bạn chưa có tài khoản? " : "Đã có tài khoản Homi? "}
            <button
              type="button"
              style={{
                background: "none",
                border: "none",
                color: "var(--primary)",
                fontWeight: 700,
                cursor: "pointer",
              }}
              onClick={() => {
                setError(null);
                setMode(mode === "login" ? "register" : "login");
              }}
            >
              {mode === "login" ? "Đăng ký ngay" : "Quay lại đăng nhập"}
            </button>
          </p>

          <p style={{ textAlign: "center", marginTop: 28, fontSize: "0.78rem", color: "var(--text-muted)" }}>
            © 2027 Homi Platform · Bảo mật JWT &amp; PostgreSQL 16
          </p>
        </div>
      </section>
    </div>
  );
}
