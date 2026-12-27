export interface UserSummary {
  id: string;
  loginIdentifier: string;
  role: "LANDLORD" | "TENANT";
  isDemo: boolean;
}

export interface AuthTokenResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserSummary;
}

export interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
  correlationId?: string;
  errors?: Record<string, string>;
}

// Lớp gọi API dùng chung cho Frontend:
// - `credentials: "include"` giúp trình duyệt tự gửi/nhận Refresh Token trong HttpOnly cookie.
// - `parseError()` đọc lỗi chuẩn RFC 7807 (ProblemDetail) từ Backend để hiển thị thông báo dễ hiểu.
export const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

async function parseError(res: Response): Promise<string> {
  try {
    const body = (await res.json()) as ProblemDetail;
    if (body.errors) {
      return Object.entries(body.errors)
        .map(([k, v]) => `${k}: ${v}`)
        .join(", ");
    }
    return body.detail ?? body.title ?? `HTTP ${res.status}`;
  } catch {
    return `HTTP ${res.status}`;
  }
}

export async function login(
  loginIdentifier: string,
  password: string
): Promise<AuthTokenResponse> {
  const res = await fetch(`${API_BASE_URL}/api/v1/auth/login`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ loginIdentifier, password }),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as AuthTokenResponse;
}

export async function registerLandlord(payload: {
  loginIdentifier: string;
  password: string;
  displayName: string;
  contactPhone: string;
}): Promise<AuthTokenResponse> {
  const res = await fetch(`${API_BASE_URL}/api/v1/auth/register/landlord`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as AuthTokenResponse;
}

export async function refreshSession(): Promise<AuthTokenResponse> {
  const res = await fetch(`${API_BASE_URL}/api/v1/auth/refresh`, {
    method: "POST",
    credentials: "include",
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as AuthTokenResponse;
}

export async function logoutSession(): Promise<void> {
  await fetch(`${API_BASE_URL}/api/v1/auth/logout`, {
    method: "POST",
    credentials: "include",
  });
}

export async function fetchMe(accessToken: string): Promise<UserSummary> {
  const res = await fetch(`${API_BASE_URL}/api/v1/auth/me`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as UserSummary;
}
