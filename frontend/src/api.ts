// =============================================================================
// Homi Frontend API Client — Kết nối đầy đủ 100% Backend M0 -> M4
// - Tự động gửi HttpOnly Cookie (`credentials: "include"`) cho Refresh Token.
// - Tự động đọc lỗi RFC 7807 (ProblemDetail) từ Spring Boot GlobalExceptionHandler.
// =============================================================================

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

export interface DemoSessionResponse {
  accessToken: string;
  demoEmail: string;
  isDemo: boolean;
  boardingHouseId: string;
  occupiedRoomId: string;
  activeContractId: string;
  pendingInvoiceId: string;
  emergencyMaintenanceId: string;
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

export interface TenantAccountView {
  tenantId: string;
  tenantAccountId: string;
  fullName: string;
  phone?: string | null;
  cachedCreditBalance: number;
}

export type ContractStatus = "DRAFT" | "ACTIVE" | "ENDED" | "TERMINATED";

export interface Contract {
  id: string;
  boardingHouseId: string;
  roomId: string;
  tenantAccountId: string;
  contractCode: string;
  startDate: string;
  endDate: string;
  actualMoveInAt?: string | null;
  actualMoveOutAt?: string | null;
  agreedMonthlyRent: number;
  agreedDepositAmount: number;
  cachedDepositHeld: number;
  status: ContractStatus;
  terminationReason?: string | null;
}

export interface DepositTransaction {
  id: string;
  txType: string;
  signedAmount: number;
  balanceAfter: number;
  description: string;
  createdAt: string;
}

export interface ImageMetadata {
  id: string;
  imageKey: string;
  imageSha256: string;
  contentType: string;
  fileSizeBytes: number;
  storageStatus: string;
  uploadedAt: string;
}

export interface Meter {
  id: string;
  boardingHouseId: string;
  meterType: UtilityType;
  serialNumber: string;
  maxDigits: number;
  status: string;
}

export interface MeterInstallation {
  id: string;
  roomId: string;
  meterId: string;
  meterType: UtilityType;
  installedAt: string;
  initialReading: number;
  finalReadingStatus?: string | null;
  finalReading?: number | null;
  status: string;
}

export interface MeterReading {
  id: string;
  roomId: string;
  meterInstallationId: string;
  billingPeriod: string;
  previousReadingSnapshot: number;
  aiExtractedValue?: number | null;
  effectiveReadingValue?: number | null;
  aiConfidence?: number | null;
  anomalyFlags: string;
  status: string;
}

export interface Invoice {
  id: string;
  boardingHouseId: string;
  roomId: string;
  contractId: string;
  tenantAccountId: string;
  invoiceNumber: string;
  originalGrossTotal: number;
  postedCreditNotes: number;
  cashAllocated: number;
  creditApplied: number;
  invoiceStatus: string;
  paymentStatus: "UNPAID" | "PARTIALLY_PAID" | "PAID";
  vietqrReference?: string | null;
  publishedAt?: string | null;
}

export interface CreditLedgerEntry {
  id: string;
  entryType: string;
  signedAmount: number;
  balanceAfter: number;
}

export interface PaymentResult {
  invoice: Invoice;
  transaction: { id: string; amount: number; status: string };
  overpaymentCredit?: CreditLedgerEntry | null;
}

export interface InvoiceAdjustment {
  id: string;
  adjustmentType: "CREDIT_NOTE" | "DEBIT_NOTE";
  status: string;
  differenceAmount: number;
  debitPaymentStatus: string;
}

export interface Dispute {
  id: string;
  disputeTier: string;
  status: string;
}

export type MaintenanceStatus =
  | "SUBMITTED"
  | "ACKNOWLEDGED"
  | "IN_PROGRESS"
  | "WAITING_PARTS"
  | "WAITING_TENANT"
  | "RESOLVED"
  | "CLOSED"
  | "REJECTED"
  | "CANCELLED";

export interface MaintenanceRequest {
  id: string;
  boardingHouseId: string;
  roomId?: string | null;
  contractId: string;
  locationType: "ROOM" | "COMMON_AREA";
  category: "ELECTRICAL" | "PLUMBING" | "STRUCTURAL" | "APPLIANCE" | "OTHER";
  title: string;
  description: string;
  reportedPriority: "EMERGENCY" | "URGENT" | "NORMAL" | "LOW";
  assessedPriority: string;
  status: MaintenanceStatus;
  assignedTechnician?: string | null;
  statusReason?: string | null;
}

export interface MaintenanceResponse {
  request: MaintenanceRequest;
  emergencySafetyNotice?: string | null;
}

export interface MaintenanceWorkLog {
  id: string;
  logType: string;
  fromStatus?: string | null;
  toStatus?: string | null;
  workDescription: string;
  createdAt: string;
}

interface ProblemDetail {
  title?: string;
  detail?: string;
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

async function requestJson<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, init);
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as T;
}

// --- 1. Auth & 1-Click Recruiter Demo (M1-01 & M4-01) ---

export const login = (loginIdentifier: string, password: string) =>
  requestJson<AuthTokenResponse>(`${API_BASE_URL}/api/v1/auth/login`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ loginIdentifier, password }),
  });

export const registerLandlord = (payload: {
  loginIdentifier: string;
  password: string;
  displayName: string;
  contactPhone: string;
}) =>
  requestJson<AuthTokenResponse>(`${API_BASE_URL}/api/v1/auth/register/landlord`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });

export const startLandlordDemo = () =>
  requestJson<DemoSessionResponse>(`${API_BASE_URL}/api/v1/demo/start-landlord`, {
    method: "POST",
  });

export const refreshSession = () =>
  requestJson<AuthTokenResponse>(`${API_BASE_URL}/api/v1/auth/refresh`, {
    method: "POST",
    credentials: "include",
  });

export async function logoutSession(): Promise<void> {
  await fetch(`${API_BASE_URL}/api/v1/auth/logout`, {
    method: "POST",
    credentials: "include",
  });
}

// --- 2. Property, Room & Versioned Tariffs (M1-02) ---

export const listBoardingHouses = (token: string) =>
  requestJson<BoardingHouse[]>(`${API_BASE_URL}/api/v1/boarding-houses`, {
    headers: authHeaders(token),
  });

export const createBoardingHouse = (
  token: string,
  payload: {
    code: string;
    name: string;
    addressLine: string;
    billingDay: number;
    dueDayOffset: number;
    prorationMethod: "ACTUAL_CALENDAR_DAYS" | "FIXED_30_DAYS";
    emergencyContactPhone?: string;
  }
) =>
  requestJson<BoardingHouse>(`${API_BASE_URL}/api/v1/boarding-houses`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const listRooms = (token: string, houseId: string, status?: RoomStatus) =>
  requestJson<Room[]>(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/rooms${status ? `?status=${status}` : ""}`,
    { headers: authHeaders(token) }
  );

export const createRoom = (
  token: string,
  houseId: string,
  payload: {
    code: string;
    floorLabel?: string;
    baseMonthlyRent: number;
    maxOccupants: number;
  }
) =>
  requestJson<Room>(`${API_BASE_URL}/api/v1/boarding-houses/${houseId}/rooms`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const changeRoomStatus = (token: string, roomId: string, status: RoomStatus) =>
  requestJson<Room>(`${API_BASE_URL}/api/v1/rooms/${roomId}/status`, {
    method: "PATCH",
    headers: authHeaders(token, true),
    body: JSON.stringify({ status }),
  });

export const listTariffs = (token: string, houseId: string) =>
  requestJson<UtilityTariff[]>(`${API_BASE_URL}/api/v1/boarding-houses/${houseId}/tariffs`, {
    headers: authHeaders(token),
  });

export const createTariff = (
  token: string,
  houseId: string,
  payload: {
    utilityType: UtilityType;
    pricingMethod: PricingMethod;
    vatRate: number;
    legalDecisionRef?: string;
    effectiveFrom: string;
    tiers: TariffTier[];
  }
) =>
  requestJson<UtilityTariff>(`${API_BASE_URL}/api/v1/boarding-houses/${houseId}/tariffs`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

// --- 3. Tenants, Contracts & Deposit Ledger (M1-03) ---

export const listTenants = (token: string) =>
  requestJson<TenantAccountView[]>(`${API_BASE_URL}/api/v1/tenants`, {
    headers: authHeaders(token),
  });

export const createTenant = (
  token: string,
  payload: { fullName: string; phone?: string; nationalId?: string }
) =>
  requestJson<TenantAccountView>(`${API_BASE_URL}/api/v1/tenants`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const listContracts = (token: string, houseId: string) =>
  requestJson<Contract[]>(`${API_BASE_URL}/api/v1/boarding-houses/${houseId}/contracts`, {
    headers: authHeaders(token),
  });

export const createDraftContract = (
  token: string,
  payload: {
    roomId: string;
    tenantAccountId: string;
    startDate: string;
    endDate: string;
    agreedMonthlyRent: number;
    agreedDepositAmount: number;
  }
) =>
  requestJson<Contract>(`${API_BASE_URL}/api/v1/contracts`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const activateContract = (
  token: string,
  contractId: string,
  payload?: { moveInAt?: string; initialDepositCollected?: number; notes?: string }
) =>
  requestJson<Contract>(`${API_BASE_URL}/api/v1/contracts/${contractId}/activate`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload ?? {}),
  });

export const completeMoveOut = (
  token: string,
  contractId: string,
  payload: {
    earlyTermination: boolean;
    damageDeductionAmount: number;
    refundRemainingDeposit: boolean;
    targetRoomStatus: "AVAILABLE" | "MAINTENANCE";
    reason: string;
  }
) =>
  requestJson<Contract>(`${API_BASE_URL}/api/v1/contracts/${contractId}/move-out`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const listDeposits = (token: string, contractId: string) =>
  requestJson<DepositTransaction[]>(`${API_BASE_URL}/api/v1/contracts/${contractId}/deposits`, {
    headers: authHeaders(token),
  });

// --- 4. Media, Meters & Vision AI (M2) ---

export const uploadOriginalImage = (
  token: string,
  contentType: string,
  base64Content: string
) =>
  requestJson<ImageMetadata>(`${API_BASE_URL}/api/v1/media/originals`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify({ contentType, base64Content }),
  });

export const registerMeter = (
  token: string,
  houseId: string,
  payload: { meterType: UtilityType; serialNumber: string }
) =>
  requestJson<Meter>(`${API_BASE_URL}/api/v1/boarding-houses/${houseId}/meters`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const installMeter = (
  token: string,
  roomId: string,
  payload: { meterId: string; initialReading: number; initialPhotoImageId: string; installReason?: string }
) =>
  requestJson<MeterInstallation>(`${API_BASE_URL}/api/v1/rooms/${roomId}/meter-installations`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const submitReading = (
  token: string,
  payload: { meterInstallationId: string; billingPeriod: string; originalPhotoImageId: string }
) =>
  requestJson<MeterReading>(`${API_BASE_URL}/api/v1/meter-readings`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const processAiReading = (
  token: string,
  readingId: string,
  payload?: { simulatedValue?: number; simulatedConfidence?: number }
) =>
  requestJson<MeterReading>(`${API_BASE_URL}/api/v1/meter-readings/${readingId}/process-ai`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload ?? {}),
  });

export const approveReading = (
  token: string,
  readingId: string,
  payload: { approvedValue: number; manualOverrideReason?: string }
) =>
  requestJson<MeterReading>(`${API_BASE_URL}/api/v1/meter-readings/${readingId}/approve`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

// --- 5. Invoices, Payments, CreditLedger & Disputes (M3) ---

export const issueMonthlyInvoice = (
  token: string,
  payload: {
    contractId: string;
    billingPeriod: string;
    periodStart: string;
    periodEnd: string;
    monthlyRent: number;
    utilityTotal: number;
  }
) =>
  requestJson<Invoice>(`${API_BASE_URL}/api/v1/invoices/issue-monthly`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const recordPayment = (
  token: string,
  invoiceId: string,
  payload: { amount: number; transferContent?: string }
) =>
  requestJson<PaymentResult>(`${API_BASE_URL}/api/v1/invoices/${invoiceId}/payments`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const postCreditNote = (
  token: string,
  invoiceId: string,
  payload: { amount: number; reason: string }
) =>
  requestJson<InvoiceAdjustment>(`${API_BASE_URL}/api/v1/invoices/${invoiceId}/credit-notes`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const postDebitNote = (
  token: string,
  invoiceId: string,
  payload: { amount: number; reason: string }
) =>
  requestJson<InvoiceAdjustment>(`${API_BASE_URL}/api/v1/invoices/${invoiceId}/debit-notes`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const submitDispute = (
  token: string,
  invoiceId: string,
  payload: { isLateRequest: boolean; disputedComponent: string; tenantReason: string; lateJustification?: string }
) =>
  requestJson<Dispute>(`${API_BASE_URL}/api/v1/invoices/${invoiceId}/disputes`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const listCreditLedger = (token: string, tenantAccountId: string) =>
  requestJson<CreditLedgerEntry[]>(
    `${API_BASE_URL}/api/v1/tenant-accounts/${tenantAccountId}/credit-ledger`,
    { headers: authHeaders(token) }
  );

// --- 6. Maintenance & Emergency Alerts (M1-04) ---

export const listMaintenanceRequests = (token: string, houseId: string) =>
  requestJson<MaintenanceRequest[]>(
    `${API_BASE_URL}/api/v1/boarding-houses/${houseId}/maintenance-requests`,
    { headers: authHeaders(token) }
  );

export const createMaintenanceRequest = (
  token: string,
  payload: {
    contractId: string;
    locationType: "ROOM" | "COMMON_AREA";
    category: "ELECTRICAL" | "PLUMBING" | "STRUCTURAL" | "APPLIANCE" | "OTHER";
    title: string;
    description: string;
    reportedPriority: "EMERGENCY" | "URGENT" | "NORMAL" | "LOW";
  }
) =>
  requestJson<MaintenanceResponse>(`${API_BASE_URL}/api/v1/maintenance-requests`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const transitionMaintenanceStatus = (
  token: string,
  requestId: string,
  payload: { targetStatus: MaintenanceStatus; reason?: string; assignedTechnician?: string }
) =>
  requestJson<MaintenanceRequest>(`${API_BASE_URL}/api/v1/maintenance-requests/${requestId}/status`, {
    method: "PATCH",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const recordMaintenanceCost = (
  token: string,
  requestId: string,
  payload: { costCategory: string; description: string; amount: number; responsibilityType: string }
) =>
  requestJson<unknown>(`${API_BASE_URL}/api/v1/maintenance-requests/${requestId}/costs`, {
    method: "POST",
    headers: authHeaders(token, true),
    body: JSON.stringify(payload),
  });

export const listMaintenanceWorkLogs = (token: string, requestId: string) =>
  requestJson<MaintenanceWorkLog[]>(
    `${API_BASE_URL}/api/v1/maintenance-requests/${requestId}/work-logs`,
    { headers: authHeaders(token) }
  );
