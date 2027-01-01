import { useEffect, useState } from "react";
import {
  AuthTokenResponse,
  DemoSessionResponse,
  UserSummary,
  logoutSession,
  refreshSession,
} from "./api";
import { HomiWorkspace } from "./components/HomiWorkspace";
import { LoginScreen } from "./components/LoginScreen";

/**
 * Component gốc của ứng dụng web Homi:
 * - Tự động thử khôi phục phiên đăng nhập bằng Refresh Token (HttpOnly Cookie) khi tải trang.
 * - Hỗ trợ đăng nhập thường và 1-Click Recruiter Demo (cô lập hoàn toàn `is_demo = true`).
 */
export function App() {
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserSummary | null>(null);
  const [demoContext, setDemoContext] = useState<{ houseId?: string; invoiceId?: string }>({});
  const [booting, setBooting] = useState(true);

  useEffect(() => {
    refreshSession()
      .then((auth) => {
        setAccessToken(auth.accessToken);
        setUser(auth.user);
      })
      .catch(() => {
        // Chưa đăng nhập hoặc hết phiên -> mở màn hình đăng nhập Homi
      })
      .finally(() => setBooting(false));
  }, []);

  function handleAuthenticated(auth: AuthTokenResponse) {
    setAccessToken(auth.accessToken);
    setUser(auth.user);
    setDemoContext({});
  }

  function handleDemoStarted(demo: DemoSessionResponse) {
    setAccessToken(demo.accessToken);
    setUser({
      id: "demo-landlord",
      loginIdentifier: demo.demoEmail,
      role: "LANDLORD",
      isDemo: true,
    });
    setDemoContext({
      houseId: demo.boardingHouseId,
      invoiceId: demo.pendingInvoiceId,
    });
  }

  async function handleLogout() {
    try {
      await logoutSession();
    } finally {
      setAccessToken(null);
      setUser(null);
      setDemoContext({});
    }
  }

  if (booting) {
    return (
      <div style={{ minHeight: "100vh", display: "grid", placeItems: "center", color: "var(--text-muted)" }}>
        Đang khởi động Homi...
      </div>
    );
  }

  if (!accessToken || !user) {
    return <LoginScreen onAuthenticated={handleAuthenticated} onDemoStarted={handleDemoStarted} />;
  }

  return (
    <HomiWorkspace
      accessToken={accessToken}
      user={user}
      initialHouseId={demoContext.houseId}
      initialPendingInvoiceId={demoContext.invoiceId}
      onLogout={handleLogout}
    />
  );
}

export default App;
