import { FormEvent, useState } from "react";
import {
  AuthTokenResponse,
  login,
  logoutSession,
  refreshSession,
  registerLandlord,
} from "./api";
import { PropertyDashboard } from "./components/PropertyDashboard";

type Mode = "login" | "register";

// Màn hình chính của ứng dụng:
// - Khi chưa đăng nhập: hiển thị form Đăng nhập / Đăng ký Chủ trọ [M1-01].
// - Khi đã đăng nhập: giữ Access Token trong memory (React state, KHÔNG lưu localStorage)
//   và mở trực tiếp không gian Quản lý Khu trọ, Phòng & Biểu giá [M1-02].
export function App() {
  const [mode, setMode] = useState<Mode>("login");
  const [session, setSession] = useState<AuthTokenResponse | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [contactPhone, setContactPhone] = useState("");

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const auth =
        mode === "login"
          ? await login(email, password)
          : await registerLandlord({
              loginIdentifier: email,
              password,
              displayName,
              contactPhone,
            });
      setSession(auth);
      setPassword("");
      setMessage(
        mode === "login"
          ? "Đăng nhập thành công."
          : "Đăng ký Chủ trọ thành công."
      );
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Đã có lỗi xảy ra");
    } finally {
      setBusy(false);
    }
  }

  async function handleRotateRefresh() {
    setBusy(true);
    setError(null);
    try {
      const renewed = await refreshSession();
      setSession(renewed);
      setMessage("Đã gia hạn phiên & xoay vòng Refresh Token.");
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Refresh thất bại");
    } finally {
      setBusy(false);
    }
  }

  async function handleLogout() {
    setBusy(true);
    try {
      await logoutSession();
      setSession(null);
      setMessage("Đã đăng xuất an toàn.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="page">
      <header className="topbar">
        <div>
          <p className="eyebrow">Smart Boarding House · M1-02</p>
          <h1>Quản lý Nhà trọ Thông minh</h1>
        </div>
        {session && (
          <div className="actions">
            <span className="muted">
              {session.user.loginIdentifier} ({session.user.role})
            </span>
            <button type="button" onClick={handleRotateRefresh} disabled={busy}>
              Làm mới phiên
            </button>
            <button
              type="button"
              className="danger"
              onClick={handleLogout}
              disabled={busy}
            >
              Đăng xuất
            </button>
          </div>
        )}
      </header>

      {!session ? (
        <section className="card auth-card">
          <div className="tabs">
            <button
              type="button"
              className={mode === "login" ? "tab active" : "tab"}
              onClick={() => {
                setMode("login");
                setError(null);
                setMessage(null);
              }}
            >
              Đăng nhập
            </button>
            <button
              type="button"
              className={mode === "register" ? "tab active" : "tab"}
              onClick={() => {
                setMode("register");
                setError(null);
                setMessage(null);
              }}
            >
              Đăng ký Chủ trọ
            </button>
          </div>

          <form onSubmit={handleSubmit} className="form">
            <label>
              Email đăng nhập
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="chutro@example.com"
              />
            </label>

            <label>
              Mật khẩu (tối thiểu 8 ký tự)
              <input
                type="password"
                required
                minLength={8}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
              />
            </label>

            {mode === "register" && (
              <>
                <label>
                  Tên hiển thị Chủ trọ
                  <input
                    type="text"
                    required
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                    placeholder="Nhà trọ Minh Tâm"
                  />
                </label>
                <label>
                  Số điện thoại liên hệ
                  <input
                    type="tel"
                    required
                    value={contactPhone}
                    onChange={(e) => setContactPhone(e.target.value)}
                    placeholder="0905123456"
                  />
                </label>
              </>
            )}

            <button type="submit" className="primary" disabled={busy}>
              {busy
                ? "Đang xử lý..."
                : mode === "login"
                  ? "Đăng nhập"
                  : "Tạo tài khoản Chủ trọ"}
            </button>
          </form>
        </section>
      ) : session.user.role === "LANDLORD" ? (
        <PropertyDashboard accessToken={session.accessToken} />
      ) : (
        <section className="card">
          <p className="muted">
            Cổng Người thuê sẽ được mở ở Bước 2 (Hợp đồng &amp; Bàn giao).
          </p>
        </section>
      )}

      {message && <p className="feedback ok">{message}</p>}
      {error && <p className="feedback err">{error}</p>}
    </main>
  );
}
