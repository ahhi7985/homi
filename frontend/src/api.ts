// Lớp gọi API dùng chung cho Frontend:
// - `credentials: "include"` giúp trình duyệt tự gửi/nhận Refresh Token trong HttpOnly cookie.
// - `parseError()` đọc lỗi chuẩn RFC 7807 (ProblemDetail) từ Backend để hiển thị thông báo dễ hiểu.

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

export interface BoardingHouse {
  id: string;
  code: string;
  name: string;
  addressLine: string;
  ward?: string | null;
  district?: string | null;
  provinceCity?: string | null;
  billingDay: number;
  dueDayOffset: number;
  prorationMethod: "ACTUAL_CALENDAR_DAYS" | "FIXED_30_DAYS";
  emergencyContactPhone?: string | null;
  status: "ACTIVE" | "ARCHIVED";
  createdAt: string;
}

export type RoomStatus = "AVAILABLE" | "OCCUPIED" | "MAINTENANCE";

export interface Room {
  id: string;
  boardingHouseId: string;
  code: string;
  floorLabel?: string | null;
  baseMonthlyRent: number;
  maxOccupants: number;
  status: RoomStatus;
  createdAt: string;
}

export type UtilityType = "ELECTRICITY" | "WATER";
export type PricingMethod =
  | "REGULATED_RENTAL_ELECTRICITY"
  | "PROGRESSIVE_TIERED"
  | "FLAT"
  | "WATER_FLAT"
  | "WATER_TIERED";

export interface TariffTier {
  tierOrder?: number;
  fromUnit: number;
  toUnit: number | null;
  unitPrice: number;
}

export interface UtilityTariff {
  id: string;
  boardingHouseId: string;
  utilityType: UtilityType;
  versionNo: number;
  pricingMethod: PricingMethod;
  vatRate: number;
  legalDecisionRef?: string | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
  createdAt: string;
  tiers: TariffTier[];
}

export interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
  correlationId?: string;
  errors?: Record<string, string>;
}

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

function authHeaders(accessToken: string, json = false): HeadersInit {
  const headers: Record<string, string> = {
    Authorization: `Bearer ${accessToken}`,
  };
  if (json) headers["Content-Type"] = "application/json";
  return headers;
}

// --- Auth APIs (M1-01) ---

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

// --- Property & Room APIs (M1-02) ---

export async function listBoardingHouses(
  accessToken: string
): Promise<BoardingHouse[]> {
  const res = await fetch(`${API_BASE_URL}/api/v1/boarding-houses`, {
    headers: authHeaders(accessToken),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as BoardingHouse[];
}

export async function createBoardingHouse(
  accessToken: string,
  payload: {
    code: string;
    name: string;
    addressLine: string;
    billingDay: number;
    dueDayOffset: number;
    prorationMethod: "ACTUAL_CALENDAR_DAYS" | "FIXED_30_DAYS";
    emergencyContactPhone?: string;
  }
): Promise<BoardingHouse> {
  const res = await fetch(`${API_BASE_URL}/api/v1/boarding-houses`, {
    method: "POST",
    headers: authHeaders(accessToken, true),
    body: JSON.stringify(payload),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as BoardingHouse;
}

export async function listRooms(
  accessToken: string,
  houseId: string,
  status?: RoomStatus
): Promise<Room[]> {
  const query = status ? `?status=${status}` : "";
  const res = await fetch(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/rooms${query}`,
    { headers: authHeaders(accessToken) }
  );
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as Room[];
}

export async function createRoom(
  accessToken: string,
  houseId: string,
  payload: {
    code: string;
    floorLabel?: string;
    baseMonthlyRent: number;
    maxOccupants: number;
  }
): Promise<Room> {
  const res = await fetch(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/rooms`,
    {
      method: "POST",
      headers: authHeaders(accessToken, true),
      body: JSON.stringify(payload),
    }
  );
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as Room;
}

export async function changeRoomStatus(
  accessToken: string,
  roomId: string,
  status: RoomStatus
): Promise<Room> {
  const res = await fetch(`${API_BASE_URL}/api/v1/rooms/${roomId}/status`, {
    method: "PATCH",
    headers: authHeaders(accessToken, true),
    body: JSON.stringify({ status }),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as Room;
}

// --- Versioned Utility Tariff APIs (M1-02) ---

export async function listTariffs(
  accessToken: string,
  houseId: string
): Promise<UtilityTariff[]> {
  const res = await fetch(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/tariffs`,
    { headers: authHeaders(accessToken) }
  );
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as UtilityTariff[];
}

export async function createTariff(
  accessToken: string,
  houseId: string,
  payload: {
    utilityType: UtilityType;
    pricingMethod: PricingMethod;
    vatRate: number;
    legalDecisionRef?: string;
    effectiveFrom: string;
    tiers: TariffTier[];
  }
): Promise<UtilityTariff> {
  const res = await fetch(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/tariffs`,
    {
      method: "POST",
      headers: authHeaders(accessToken, true),
      body: JSON.stringify(payload),
    }
  );
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as UtilityTariff;
}
