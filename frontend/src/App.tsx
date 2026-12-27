import { FormEvent, useState } from "react";
import {
  AuthTokenResponse,
  UserSummary,
  fetchMe,
  login,
  logoutSession,
  refreshSession,
  registerLandlord,
} from "./api";

type Mode = "login" | "register";

// Màn hình chính [M1-01] (Xác thực):
// - Khi chưa đăng nhập: cho phép chuyển tab Đăng nhập / Đăng ký Chủ trọ.
// - Khi đã đăng nhập: giữ Access Token trong memory (React state, KHÔNG lưu localStorage)
//   và cung cấp nút kiểm tra /api/v1/auth/me, xoay vòng Refresh Token và Đăng xuất.
export function App() {
  const [mode, setMode] = useState<Mode>("login");
  const [session, setSession] = useState<AuthTokenResponse | null>(null);
  const [me, setMe] = useState<UserSummary | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Form fields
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
      setMe(auth.user);
      setPassword("");
      setMessage(
        mode === "login"
          ? "Đăng nhập thành công. Refresh Token đã được lưu trong HttpOnly cookie."
          : "Đăng ký Chủ trọ thành công (đã tạo đồng thời User & Landlord)."
      );
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Đã có lỗi xảy ra");
    } finally {
      setBusy(false);
    }
  }

  async function handleVerifyMe() {
    if (!session) return;
    setBusy(true);
    setError(null);
    try {
      const profile = await fetchMe(session.accessToken);
      setMe(profile);
      setMessage("JWT hợp lệ — /api/v1/auth/me trả về hồ sơ hiện tại.");
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Không thể kiểm tra /me");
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
      setMe(renewed.user);
      setMessage("Đã xoay vòng Refresh Token thành công & cấp Access Token mới.");
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Refresh thất bại");
    } finally {
      setBusy(false);
    }
  }

  async function handleLogout() {
    setBusy(true);
    setError(null);
    try {
      await logoutSession();
      setSession(null);
      setMe(null);
      setMessage("Đã đăng xuất và thu hồi toàn bộ phiên Refresh Token Family.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="page">
      <header className="hero">
        <p className="eyebrow">Phase 4 · Milestone 1 (M1-01 Auth &amp; Security)</p>
        <h1>Smart Boarding House</h1>
        <p className="subtitle">
          Xác thực không trạng thái bằng JWT (15 phút) kết hợp xoay vòng Refresh Token
          lưu dạng băm SHA-256 trong PostgreSQL và phát hiện đánh cắp token.
        </p>
      </header>

      {!session ? (
        <section className="card">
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
      ) : (
        <section className="card">
          <h2>Phiên đăng nhập hiện tại</h2>
          <dl className="status-grid">
            <div>
              <dt>Email</dt>
              <dd>{me?.loginIdentifier}</dd>
            </div>
            <div>
              <dt>Vai trò</dt>
              <dd className="ok">{me?.role}</dd>
            </div>
            <div>
              <dt>Chế độ</dt>
              <dd>{me?.isDemo ? "DEMO" : "PRODUCTION"}</dd>
            </div>
            <div>
              <dt>Hạn Access Token</dt>
              <dd>{session.expiresInSeconds}s</dd>
            </div>
          </dl>

          <div className="actions">
            <button type="button" onClick={handleVerifyMe} disabled={busy}>
              Kiểm tra /api/v1/auth/me
            </button>
            <button type="button" onClick={handleRotateRefresh} disabled={busy}>
              Xoay vòng Refresh Token
            </button>
            <button type="button" className="danger" onClick={handleLogout} disabled={busy}>
              Đăng xuất
            </button>
          </div>
        </section>
      )}

      {message && <p className="feedback ok">{message}</p>}
      {error && <p className="feedback err">{error}</p>}
    </main>
  );
}
