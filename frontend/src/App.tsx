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
 * - Tự động khôi phục phiên đăng nhập bằng Refresh Token khi mở lại trang.
 * - Hỗ trợ đăng nhập chủ trọ thường và 1-Click Dùng thử ngay.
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
        // Chưa đăng nhập -> mở màn hình đăng nhập Homi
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
      <div style={{ minHeight: "100vh", display: "grid", placeItems: "center", color: "var(--text-secondary)" }}>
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
