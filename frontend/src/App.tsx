import { useEffect, useState } from "react";

interface SystemPing {
  service: string;
  version: string;
  activeProfiles: string[];
  status: string;
  timestamp: string;
}

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function App() {
  const [ping, setPing] = useState<SystemPing | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    fetch(`${API_BASE_URL}/api/v1/system/ping`, { signal: controller.signal })
      .then((res) => {
        if (!res.ok) {
          throw new Error(`HTTP ${res.status}`);
        }
        return res.json() as Promise<SystemPing>;
      })
      .then(setPing)
      .catch((err: unknown) => {
        if (err instanceof DOMException && err.name === "AbortError") return;
        setError(err instanceof Error ? err.message : "Backend unavailable");
      });
    return () => controller.abort();
  }, []);

  return (
    <main className="page">
      <header className="hero">
        <p className="eyebrow">Phase 4 · Milestone 0 Walking Skeleton</p>
        <h1>Smart Boarding House</h1>
        <p className="subtitle">
          Quản lý phòng trọ 5–30 phòng, ghi số điện/nước bằng ảnh Vision AI, hóa đơn bất biến,
          đối soát VietQR và tiếp nhận sửa chữa sự cố.
        </p>
      </header>

      <section className="status-card" aria-live="polite">
        <h2>Backend Connectivity</h2>
        {ping && (
          <dl className="status-grid">
            <div>
              <dt>Status</dt>
              <dd className="ok">{ping.status}</dd>
            </div>
            <div>
              <dt>Service</dt>
              <dd>{ping.service}</dd>
            </div>
            <div>
              <dt>Version</dt>
              <dd>{ping.version}</dd>
            </div>
            <div>
              <dt>Profiles</dt>
              <dd>{ping.activeProfiles.join(", ")}</dd>
            </div>
          </dl>
        )}
        {!ping && !error && <p className="muted">Checking {API_BASE_URL}...</p>}
        {error && (
          <p className="err">
            Chưa kết nối được backend ({API_BASE_URL}): {error}
          </p>
        )}
      </section>
    </main>
  );
}
