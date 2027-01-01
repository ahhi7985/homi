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
 * Màn hình Đăng nhập & Đăng ký của Homi:
 * - Thiết kế chữ rõ nét, ngôn ngữ gần gũi, bỏ toàn bộ thuật ngữ kỹ thuật.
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
      setError(err instanceof Error ? err.message : "Không thể tạo phiên dùng thử");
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
            <li>✓ Sơ đồ phòng trống, đang thuê và đang sửa nhìn là thấy ngay</li>
            <li>✓ Chụp ảnh đồng hồ điện nước, tự đọc số và kiểm tra nhanh</li>
            <li>✓ Tự tính hóa đơn hàng tháng kèm mã chuyển khoản VietQR</li>
            <li>✓ Quản lý hợp đồng, tiền cọc, ví tiền thừa và báo hỏng phòng</li>
          </ul>
        </div>

        <div className="homi-hero-footer">
          Dùng mượt trên điện thoại · Lưu trữ an toàn · Dành cho chủ trọ 5–30 phòng
        </div>
      </section>

      <section className="homi-login-panel">
        <div className="homi-login-card">
          <h2>{mode === "login" ? "Chào mừng trở lại" : "Tạo tài khoản Chủ trọ"}</h2>
          <p className="homi-login-subtitle">
            {mode === "login"
              ? "Đăng nhập tài khoản Homi hoặc bấm dùng thử ngay."
              : "Tạo tài khoản để bắt đầu quản lý khu trọ của bạn."}
          </p>

          <div className="homi-demo-banner">
            <div>
              <strong style={{ display: "block", fontSize: "0.92rem" }}>
                Dùng thử ngay không cần đăng ký
              </strong>
              <span style={{ fontSize: "0.84rem", color: "var(--text-muted)" }}>
                Có sẵn nhà trọ, phòng, hợp đồng và hóa đơn mẫu để xem thử
              </span>
            </div>
            <button
              type="button"
              className="homi-btn primary"
              disabled={busy}
              onClick={handleOneClickDemo}
            >
              {busy ? "Đang mở..." : "Dùng thử ngay"}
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
                  <label>Số điện thoại *</label>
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
              <label>Email đăng nhập *</label>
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
                placeholder="Tối thiểu 8 ký tự"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </div>

            <button
              type="submit"
              className="homi-btn primary"
              style={{ width: "100%", padding: "12px 16px", marginTop: 6 }}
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
            {mode === "login" ? "Bạn chưa có tài khoản? " : "Đã có tài khoản? "}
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

          <p style={{ textAlign: "center", marginTop: 24, fontSize: "0.8rem", color: "var(--text-muted)" }}>
            © 2027 Homi · Phần mềm quản lý nhà trọ
          </p>
        </div>
      </section>
    </div>
  );
}
