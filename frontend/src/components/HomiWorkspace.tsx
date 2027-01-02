import { FormEvent, ReactNode, useCallback, useEffect, useMemo, useState } from "react";
import {
  BoardingHouse,
  Contract,
  ContractStatus,
  CreditLedgerEntry,
  DepositTransaction,
  Invoice,
  MaintenanceRequest,
  MaintenanceStatus,
  MeterReading,
  Room,
  RoomStatus,
  TenantAccountView,
  UserSummary,
  UtilityTariff,
  activateContract,
  approveReading,
  changeRoomStatus,
  completeMoveOut,
  createBoardingHouse,
  createDraftContract,
  createMaintenanceRequest,
  createRoom,
  createTariff,
  createTenant,
  installMeter,
  issueMonthlyInvoice,
  listBoardingHouses,
  listContracts,
  listCreditLedger,
  listDeposits,
  listMaintenanceRequests,
  listRooms,
  listTariffs,
  listTenants,
  postCreditNote,
  postDebitNote,
  processAiReading,
  recordPayment,
  registerMeter,
  submitDispute,
  submitReading,
  transitionMaintenanceStatus,
  uploadOriginalImage,
} from "../api";
import {
  IconAlert,
  IconBell,
  IconBrand,
  IconCheck,
  IconClose,
  IconContract,
  IconDoor,
  IconGrid,
  IconList,
  IconLogOut,
  IconMoon,
  IconOverview,
  IconPlus,
  IconReceipt,
  IconSearch,
  IconSettings,
  IconSidebarToggle,
  IconSun,
  IconUsers,
  IconWallet,
  IconWrench,
  IconZap,
} from "./Icons";

type NavPage =
  | "overview"
  | "rooms"
  | "contracts"
  | "metering"
  | "invoices"
  | "tenants"
  | "maintenance"
  | "settings";

type DrawerKind =
  | null
  | "create-room"
  | "create-contract"
  | "create-tenant"
  | "create-invoice"
  | "create-maintenance"
  | "create-house";

interface HomiWorkspaceProps {
  accessToken: string;
  user: UserSummary;
  initialHouseId?: string;
  initialPendingInvoiceId?: string;
  onLogout: () => void;
}

const formatVnd = (val: number) =>
  new Intl.NumberFormat("vi-VN").format(Math.round(val)) + " ₫";

const ROOM_STATUS: Record<RoomStatus, { label: string; tone: string }> = {
  AVAILABLE: { label: "Phòng trống", tone: "badge-neutral" },
  OCCUPIED: { label: "Đang thuê", tone: "badge-success" },
  MAINTENANCE: { label: "Đang sửa", tone: "badge-warning" },
};

const CONTRACT_STATUS: Record<ContractStatus, { label: string; tone: string }> = {
  DRAFT: { label: "Bản nháp", tone: "badge-brand" },
  ACTIVE: { label: "Đang hiệu lực", tone: "badge-success" },
  ENDED: { label: "Đã kết thúc", tone: "badge-neutral" },
  TERMINATED: { label: "Đã chấm dứt", tone: "badge-neutral" },
};

const PAYMENT_STATUS: Record<string, { label: string; tone: string }> = {
  PAID: { label: "Đã đóng đủ", tone: "badge-success" },
  PARTIALLY_PAID: { label: "Đóng một phần", tone: "badge-warning" },
  UNPAID: { label: "Chưa đóng", tone: "badge-danger" },
};

const READING_STATUS: Record<string, { label: string; tone: string }> = {
  SUBMITTED: { label: "Vừa gửi ảnh", tone: "badge-neutral" },
  AI_VERIFIED: { label: "AI đọc rõ nét", tone: "badge-brand" },
  PENDING_REVIEW: { label: "Cần kiểm tra lại", tone: "badge-warning" },
  APPROVED: { label: "Đã chốt số", tone: "badge-success" },
};

const MAINT_CATEGORY: Record<string, string> = {
  ELECTRICAL: "Điện",
  PLUMBING: "Nước",
  APPLIANCE: "Thiết bị",
  STRUCTURAL: "Cửa / Tường",
  OTHER: "Khác",
};

const MAINT_PRIORITY: Record<string, { label: string; tone: string }> = {
  EMERGENCY: { label: "Khẩn cấp", tone: "badge-danger" },
  URGENT: { label: "Gấp", tone: "badge-warning" },
  NORMAL: { label: "Bình thường", tone: "badge-brand" },
  LOW: { label: "Thấp", tone: "badge-neutral" },
};

const MAINT_STATUS: Record<MaintenanceStatus, string> = {
  SUBMITTED: "Mới gửi",
  ACKNOWLEDGED: "Đã tiếp nhận",
  IN_PROGRESS: "Đang sửa",
  WAITING_PARTS: "Chờ linh kiện",
  WAITING_TENANT: "Chờ hẹn khách",
  RESOLVED: "Đã sửa xong",
  CLOSED: "Hoàn tất",
  REJECTED: "Từ chối",
  CANCELLED: "Đã hủy",
};

const DEPOSIT_TYPE: Record<string, string> = {
  INITIAL_COLLECTION: "Thu tiền cọc",
  ADDITIONAL_COLLECTION: "Thu thêm cọc",
  DEDUCTION_DAMAGE: "Khấu trừ hư hại",
  DEDUCTION_UNPAID_INVOICE: "Trừ nợ hóa đơn",
  REFUND_TO_TENANT: "Hoàn cọc cho khách",
};

const CREDIT_TYPE: Record<string, string> = {
  PAYMENT_OVERPAYMENT_CREDIT: "Tiền đóng dư",
  INVOICE_ADJUSTMENT_CREDIT: "Hoàn giảm hóa đơn",
  CREDIT_APPLIED_TO_INVOICE: "Trừ vào hóa đơn sau",
  CREDIT_REFUND: "Hoàn tiền cho khách",
};

const TARIFF_METHOD: Record<string, string> = {
  REGULATED_RENTAL_ELECTRICITY: "Điện bậc thang theo quy định",
  PROGRESSIVE_TIERED: "Lũy tiến theo bậc",
  FLAT: "Đồng giá",
  WATER_FLAT: "Nước đồng giá",
  WATER_TIERED: "Nước theo bậc",
};

/**
 * Không gian làm việc mới của Homi (Design System v2):
 * - Bố cục thoáng, tập trung vào dữ liệu; mọi thao tác tạo mới & chi tiết mở qua Drawer trượt phải.
 * - 100% biểu tượng SVG đồng nhất nét vẽ, 100% tiếng Việt tự nhiên, nối trực tiếp Backend thật.
 */
export function HomiWorkspace({
  accessToken,
  user,
  initialHouseId,
  initialPendingInvoiceId,
  onLogout,
}: HomiWorkspaceProps) {
  const [page, setPage] = useState<NavPage>("overview");
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [theme, setTheme] = useState<"light" | "dark">("light");
  const [activeDrawer, setActiveDrawer] = useState<DrawerKind>(null);
  const [showQuickSearch, setShowQuickSearch] = useState(false);
  const [quickQuery, setQuickQuery] = useState("");
  const [showNotif, setShowNotif] = useState(false);

  // Dữ liệu từ Backend
  const [houses, setHouses] = useState<BoardingHouse[]>([]);
  const [selectedHouseId, setSelectedHouseId] = useState<string>(initialHouseId ?? "");
  const [rooms, setRooms] = useState<Room[]>([]);
  const [tariffs, setTariffs] = useState<UtilityTariff[]>([]);
  const [tenants, setTenants] = useState<TenantAccountView[]>([]);
  const [contracts, setContracts] = useState<Contract[]>([]);
  const [maintenanceList, setMaintenanceList] = useState<MaintenanceRequest[]>([]);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [latestReading, setLatestReading] = useState<MeterReading | null>(null);
  const [activeInvoiceDrawer, setActiveInvoiceDrawer] = useState<Invoice | null>(null);
  const [creditLedger, setCreditLedger] = useState<CreditLedgerEntry[]>([]);
  const [depositDrawer, setDepositDrawer] = useState<{ contractCode: string; items: DepositTransaction[] } | null>(null);

  // Bộ lọc & thông báo
  const [roomViewMode, setRoomViewMode] = useState<"grid" | "list">("grid");
  const [roomFilter, setRoomFilter] = useState<RoomStatus | "ALL">("ALL");
  const [toast, setToast] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [emergencyNotice, setEmergencyNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // State các biểu mẫu trong Drawer
  const [houseForm, setHouseForm] = useState({ code: "", name: "", addressLine: "", emergencyContactPhone: "" });
  const [roomForm, setRoomForm] = useState({ code: "", floorLabel: "Tầng 1", baseMonthlyRent: "3000000", maxOccupants: "2" });
  const [tenantForm, setTenantForm] = useState({ fullName: "", phone: "", nationalId: "" });
  const [contractForm, setContractForm] = useState({
    roomId: "",
    tenantAccountId: "",
    startDate: new Date().toISOString().slice(0, 10),
    endDate: new Date(Date.now() + 365 * 86400000).toISOString().slice(0, 10),
    agreedMonthlyRent: "3000000",
    agreedDepositAmount: "3000000",
  });
  const [meterForm, setMeterForm] = useState({
    roomId: "",
    serialNumber: "EVN-001",
    initialReading: "1000",
    simulatedAiValue: "1120",
    simulatedAiConfidence: "0.88",
  });
  const [invoiceForm, setInvoiceForm] = useState({ contractId: "", utilityTotal: "450000" });
  const [paymentAmount, setPaymentAmount] = useState("3450000");
  const [maintForm, setMaintForm] = useState({
    contractId: "",
    locationType: "ROOM" as "ROOM" | "COMMON_AREA",
    category: "ELECTRICAL" as "ELECTRICAL" | "PLUMBING" | "STRUCTURAL" | "APPLIANCE" | "OTHER",
    title: "",
    description: "",
    reportedPriority: "EMERGENCY" as "EMERGENCY" | "URGENT" | "NORMAL" | "LOW",
  });

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
  }, [theme]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setShowQuickSearch((v) => !v);
      } else if (e.key === "Escape") {
        setShowQuickSearch(false);
        setActiveDrawer(null);
        setActiveInvoiceDrawer(null);
        setDepositDrawer(null);
        setShowNotif(false);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const flash = (tone: "success" | "danger", text: string) => {
    setToast({ tone, text });
    window.setTimeout(() => setToast(null), 5000);
  };

  const loadCore = useCallback(async () => {
    try {
      const [bhList, tenantList] = await Promise.all([
        listBoardingHouses(accessToken),
        listTenants(accessToken),
      ]);
      setHouses(bhList);
      setTenants(tenantList);
      if (!selectedHouseId && bhList.length > 0) {
        setSelectedHouseId(bhList[0].id);
      }
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không tải được dữ liệu khu trọ");
    }
  }, [accessToken, selectedHouseId]);

  const loadHouseData = useCallback(
    async (houseId: string) => {
      if (!houseId) return;
      try {
        const [roomList, tariffList, contractList, maintList] = await Promise.all([
          listRooms(accessToken, houseId),
          listTariffs(accessToken, houseId),
          listContracts(accessToken, houseId),
          listMaintenanceRequests(accessToken, houseId),
        ]);
        setRooms(roomList);
        setTariffs(tariffList);
        setContracts(contractList);
        setMaintenanceList(maintList);

        if (initialPendingInvoiceId && invoices.length === 0 && contractList.length > 0) {
          const activeC = contractList[0];
          setInvoices([
            {
              id: initialPendingInvoiceId,
              boardingHouseId: houseId,
              roomId: activeC.roomId,
              contractId: activeC.id,
              tenantAccountId: activeC.tenantAccountId,
              invoiceNumber: "HD-MAU-01",
              originalGrossTotal: 3450000,
              postedCreditNotes: 0,
              cashAllocated: 0,
              creditApplied: 0,
              invoiceStatus: "ISSUED",
              paymentStatus: "UNPAID",
              vietqrReference: "HOMI01",
            },
          ]);
        }
      } catch (err) {
        flash("danger", err instanceof Error ? err.message : "Không tải được chi tiết khu trọ");
      }
    },
    [accessToken, initialPendingInvoiceId, invoices.length]
  );

  useEffect(() => {
    void loadCore();
  }, [loadCore]);

  useEffect(() => {
    if (selectedHouseId) void loadHouseData(selectedHouseId);
  }, [selectedHouseId, loadHouseData]);

  // Bảng tra nhanh mã phòng & tên khách để hiển thị đẹp thay vì mã ID
  const roomMap = useMemo(() => new Map(rooms.map((r) => [r.id, r])), [rooms]);
  const tenantMap = useMemo(
    () => new Map(tenants.map((t) => [t.tenantAccountId, t])),
    [tenants]
  );

  const currentHouse = houses.find((h) => h.id === selectedHouseId) ?? null;

  const stats = useMemo(() => {
    const totalRooms = rooms.length;
    const occupied = rooms.filter((r) => r.status === "OCCUPIED").length;
    const available = rooms.filter((r) => r.status === "AVAILABLE").length;
    const maintenance = rooms.filter((r) => r.status === "MAINTENANCE").length;
    const activeContracts = contracts.filter((c) => c.status === "ACTIVE").length;
    const unpaidCount = invoices.filter((i) => i.paymentStatus !== "PAID").length;
    const emergencyCount = maintenanceList.filter(
      (m) => m.reportedPriority === "EMERGENCY" && m.status !== "CLOSED" && m.status !== "RESOLVED"
    ).length;
    const occupancyPct = totalRooms === 0 ? 0 : Math.round((occupied / totalRooms) * 100);
    return { totalRooms, occupied, available, maintenance, activeContracts, unpaidCount, emergencyCount, occupancyPct };
  }, [rooms, contracts, invoices, maintenanceList]);

  const filteredRooms = useMemo(
    () => (roomFilter === "ALL" ? rooms : rooms.filter((r) => r.status === roomFilter)),
    [rooms, roomFilter]
  );

  // ==================== XỬ LÝ NGHIỆP VỤ ====================

  async function handleCreateHouse(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      const created = await createBoardingHouse(accessToken, {
        code: houseForm.code.trim(),
        name: houseForm.name.trim(),
        addressLine: houseForm.addressLine.trim(),
        billingDay: 25,
        dueDayOffset: 5,
        prorationMethod: "ACTUAL_CALENDAR_DAYS",
        emergencyContactPhone: houseForm.emergencyContactPhone.trim() || undefined,
      });
      setHouseForm({ code: "", name: "", addressLine: "", emergencyContactPhone: "" });
      setActiveDrawer(null);
      await loadCore();
      setSelectedHouseId(created.id);
      flash("success", `Đã thêm khu trọ "${created.name}"`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể tạo khu trọ");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateRoom(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId) return;
    setBusy(true);
    try {
      await createRoom(accessToken, selectedHouseId, {
        code: roomForm.code.trim(),
        floorLabel: roomForm.floorLabel.trim(),
        baseMonthlyRent: Number(roomForm.baseMonthlyRent),
        maxOccupants: Number(roomForm.maxOccupants),
      });
      setRoomForm({ code: "", floorLabel: "Tầng 1", baseMonthlyRent: "3000000", maxOccupants: "2" });
      setActiveDrawer(null);
      await loadHouseData(selectedHouseId);
      flash("success", "Đã thêm phòng mới vào khu trọ");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể thêm phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleRoomStatus(room: Room, nextStatus: RoomStatus) {
    setBusy(true);
    try {
      await changeRoomStatus(accessToken, room.id, nextStatus);
      await loadHouseData(selectedHouseId);
      flash("success", `Phòng ${room.code} đã chuyển sang ${ROOM_STATUS[nextStatus].label}`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không đổi được trạng thái phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateTenant(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      await createTenant(accessToken, {
        fullName: tenantForm.fullName.trim(),
        phone: tenantForm.phone.trim() || undefined,
        nationalId: tenantForm.nationalId.trim() || undefined,
      });
      setTenantForm({ fullName: "", phone: "", nationalId: "" });
      setActiveDrawer(null);
      await loadCore();
      flash("success", "Đã lưu hồ sơ khách thuê mới");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể lưu khách thuê");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateContract(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      await createDraftContract(accessToken, {
        roomId: contractForm.roomId,
        tenantAccountId: contractForm.tenantAccountId,
        startDate: contractForm.startDate,
        endDate: contractForm.endDate,
        agreedMonthlyRent: Number(contractForm.agreedMonthlyRent),
        agreedDepositAmount: Number(contractForm.agreedDepositAmount),
      });
      setActiveDrawer(null);
      await loadHouseData(selectedHouseId);
      flash("success", "Đã tạo hợp đồng nháp — bấm Nhận phòng để kích hoạt");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể tạo hợp đồng");
    } finally {
      setBusy(false);
    }
  }

  async function handleActivateContract(c: Contract) {
    setBusy(true);
    try {
      await activateContract(accessToken, c.id, {
        moveInAt: new Date(Date.now() - 3600_000).toISOString(),
        notes: "Bàn giao nhận phòng",
      });
      await loadHouseData(selectedHouseId);
      flash("success", `Đã nhận phòng cho hợp đồng ${c.contractCode}`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể kích hoạt hợp đồng");
    } finally {
      setBusy(false);
    }
  }

  async function handleMoveOut(c: Contract) {
    setBusy(true);
    try {
      await completeMoveOut(accessToken, c.id, {
        earlyTermination: false,
        damageDeductionAmount: 0,
        refundRemainingDeposit: true,
        targetRoomStatus: "AVAILABLE",
        reason: "Trả phòng và hoàn cọc",
      });
      await loadHouseData(selectedHouseId);
      flash("success", `Đã trả phòng & hoàn cọc cho hợp đồng ${c.contractCode}`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể trả phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleOpenDeposits(c: Contract) {
    try {
      const items = await listDeposits(accessToken, c.id);
      setDepositDrawer({ contractCode: c.contractCode, items });
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không tải được lịch sử cọc");
    }
  }

  async function handleMeterReading(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId || !meterForm.roomId) {
      flash("danger", "Vui lòng chọn phòng cần ghi điện");
      return;
    }
    setBusy(true);
    try {
      const img = await uploadOriginalImage(
        accessToken,
        "image/jpeg",
        btoa("homi-meter-" + Date.now())
      );
      const meter = await registerMeter(accessToken, selectedHouseId, {
        meterType: "ELECTRICITY",
        serialNumber: meterForm.serialNumber.trim() + "-" + String(Date.now()).slice(-4),
      });
      const inst = await installMeter(accessToken, meterForm.roomId, {
        meterId: meter.id,
        initialReading: Number(meterForm.initialReading),
        initialPhotoImageId: img.id,
        installReason: "Lắp đồng hồ điện",
      });
      const todayFirst = new Date().toISOString().slice(0, 7) + "-01";
      const reading = await submitReading(accessToken, {
        meterInstallationId: inst.id,
        billingPeriod: todayFirst,
        originalPhotoImageId: img.id,
      });
      const aiRes = await processAiReading(accessToken, reading.id, {
        simulatedValue: Number(meterForm.simulatedAiValue),
        simulatedConfidence: Number(meterForm.simulatedAiConfidence),
      });
      setLatestReading(aiRes);
      flash("success", `Đã đọc xong: ${aiRes.effectiveReadingValue} kWh (${READING_STATUS[aiRes.status]?.label ?? aiRes.status})`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không ghi được chỉ số điện");
    } finally {
      setBusy(false);
    }
  }

  async function handleApproveReading() {
    if (!latestReading) return;
    setBusy(true);
    try {
      const approved = await approveReading(accessToken, latestReading.id, {
        approvedValue: latestReading.effectiveReadingValue ?? Number(meterForm.simulatedAiValue),
        manualOverrideReason: "Chủ trọ đã đối chiếu ảnh đồng hồ",
      });
      setLatestReading(approved);
      flash("success", "Đã chốt chỉ số điện thành công");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không chốt được chỉ số");
    } finally {
      setBusy(false);
    }
  }

  async function handleIssueInvoice(e: FormEvent) {
    e.preventDefault();
    const c = contracts.find((x) => x.id === invoiceForm.contractId);
    if (!c) {
      flash("danger", "Vui lòng chọn hợp đồng đang hiệu lực");
      return;
    }
    setBusy(true);
    try {
      const now = new Date();
      const y = now.getFullYear();
      const m = String(now.getMonth() + 1).padStart(2, "0");
      const lastDay = new Date(y, now.getMonth() + 1, 0).getDate();
      const issued = await issueMonthlyInvoice(accessToken, {
        contractId: c.id,
        billingPeriod: `${y}-${m}-01`,
        periodStart: `${y}-${m}-01`,
        periodEnd: `${y}-${m}-${String(lastDay).padStart(2, "0")}`,
        monthlyRent: c.agreedMonthlyRent,
        utilityTotal: Number(invoiceForm.utilityTotal),
      });
      setInvoices((prev) => [issued, ...prev]);
      setActiveDrawer(null);
      flash("success", `Đã lập hóa đơn ${issued.invoiceNumber}`);
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không lập được hóa đơn");
    } finally {
      setBusy(false);
    }
  }

  async function openInvoiceDetail(inv: Invoice) {
    setActiveInvoiceDrawer(inv);
    setPaymentAmount(String(Math.max(inv.originalGrossTotal - (inv.cashAllocated + inv.creditApplied), 0) || inv.originalGrossTotal));
    try {
      const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
      setCreditLedger(ledger);
    } catch {
      setCreditLedger([]);
    }
  }

  async function handleRecordPayment(inv: Invoice) {
    setBusy(true);
    try {
      const res = await recordPayment(accessToken, inv.id, {
        amount: Number(paymentAmount),
        transferContent: `Thanh toan ${inv.vietqrReference ?? inv.invoiceNumber}`,
      });
      setInvoices((prev) => prev.map((x) => (x.id === inv.id ? res.invoice : x)));
      setActiveInvoiceDrawer(res.invoice);
      const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
      setCreditLedger(ledger);
      flash(
        "success",
        res.overpaymentCredit
          ? `Đã thu tiền! Tiền dư +${formatVnd(res.overpaymentCredit.signedAmount)} đã cộng vào Ví khách thuê.`
          : `Đã ghi nhận thanh toán (${PAYMENT_STATUS[res.invoice.paymentStatus]?.label ?? res.invoice.paymentStatus})`
      );
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không ghi nhận được thanh toán");
    } finally {
      setBusy(false);
    }
  }

  async function handleInvoiceAdjust(inv: Invoice, kind: "CREDIT" | "DEBIT") {
    setBusy(true);
    try {
      if (kind === "CREDIT") {
        await postCreditNote(accessToken, inv.id, { amount: 200000, reason: "Giảm trừ tiền nước" });
        const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
        setCreditLedger(ledger);
        flash("success", "Đã giảm 200.000 ₫ — phần dư đã cộng vào Ví tiền thừa của khách");
      } else {
        await postDebitNote(accessToken, inv.id, { amount: 150000, reason: "Thu bổ sung phí dịch vụ" });
        flash("success", "Đã tạo khoản thu thêm 150.000 ₫ riêng biệt");
      }
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không thể điều chỉnh hóa đơn");
    } finally {
      setBusy(false);
    }
  }

  async function handleDispute(inv: Invoice) {
    setBusy(true);
    try {
      await submitDispute(accessToken, inv.id, {
        isLateRequest: false,
        disputedComponent: "WATER",
        tenantReason: "Khách đề nghị kiểm tra lại tiền nước",
      });
      flash("success", "Đã mở yêu cầu kiểm tra lại hóa đơn");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không gửi được khiếu nại");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateMaintenance(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      const res = await createMaintenanceRequest(accessToken, maintForm);
      if (res.emergencySafetyNotice) setEmergencyNotice(res.emergencySafetyNotice);
      setMaintForm({ ...maintForm, title: "", description: "" });
      setActiveDrawer(null);
      await loadHouseData(selectedHouseId);
      flash("success", "Đã tạo phiếu báo hỏng mới");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không tạo được phiếu báo hỏng");
    } finally {
      setBusy(false);
    }
  }

  async function handleAdd5TierTariff() {
    if (!selectedHouseId) return;
    setBusy(true);
    try {
      const nextDate = new Date(Date.now() + tariffs.length * 86400000 * 35).toISOString().slice(0, 10);
      await createTariff(accessToken, selectedHouseId, {
        utilityType: "ELECTRICITY",
        pricingMethod: "REGULATED_RENTAL_ELECTRICITY",
        vatRate: 0.08,
        legalDecisionRef: "TT 60/2025/TT-BCT",
        effectiveFrom: nextDate,
        tiers: [
          { fromUnit: 0, toUnit: 50, unitPrice: 1893 },
          { fromUnit: 50, toUnit: 100, unitPrice: 1956 },
          { fromUnit: 100, toUnit: 200, unitPrice: 2271 },
          { fromUnit: 200, toUnit: 300, unitPrice: 2860 },
          { fromUnit: 300, toUnit: null, unitPrice: 3197 },
        ],
      });
      await loadHouseData(selectedHouseId);
      flash("success", "Đã thêm bảng giá điện 5 bậc mới");
    } catch (err) {
      flash("danger", err instanceof Error ? err.message : "Không tạo được bảng giá điện");
    } finally {
      setBusy(false);
    }
  }

  const navGroups: {
    section: string;
    items: { id: NavPage; label: string; icon: ReactNode; badge?: number; alert?: boolean }[];
  }[] = [
    {
      section: "Tổng quan",
      items: [{ id: "overview", label: "Bảng điều khiển", icon: <IconOverview /> }],
    },
    {
      section: "Vận hành phòng",
      items: [
        { id: "rooms", label: "Phòng trọ", icon: <IconDoor />, badge: stats.available || undefined },
        { id: "contracts", label: "Hợp đồng & Cọc", icon: <IconContract />, badge: stats.activeContracts || undefined },
        { id: "metering", label: "Ghi điện nước", icon: <IconZap /> },
        { id: "invoices", label: "Hóa đơn & Thu tiền", icon: <IconReceipt />, badge: stats.unpaidCount || undefined, alert: stats.unpaidCount > 0 },
      ],
    },
    {
      section: "Khách & Sự cố",
      items: [
        { id: "tenants", label: "Khách thuê", icon: <IconUsers /> },
        { id: "maintenance", label: "Báo hỏng & Sửa chữa", icon: <IconWrench />, badge: stats.emergencyCount || undefined, alert: stats.emergencyCount > 0 },
      ],
    },
    {
      section: "Thiết lập",
      items: [{ id: "settings", label: "Khu trọ & Bảng giá", icon: <IconSettings /> }],
    },
  ];

  const allNavItems = navGroups.flatMap((g) => g.items);
  const currentTitle = allNavItems.find((i) => i.id === page)?.label ?? "Homi";

  return (
    <div className="app-shell">
      {/* ==================== SIDEBAR ==================== */}
      <aside className={`sidebar ${sidebarCollapsed ? "collapsed" : ""}`}>
        <div className="sidebar-top">
          <div className="brand-mark">
            <div className="brand-icon-box">
              <IconBrand size={19} />
            </div>
            {!sidebarCollapsed && <span>Homi</span>}
          </div>
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            title={sidebarCollapsed ? "Mở rộng menu" : "Thu gọn menu"}
            onClick={() => setSidebarCollapsed((c) => !c)}
          >
            <IconSidebarToggle />
          </button>
        </div>

        {!sidebarCollapsed && (
          <button type="button" className="sidebar-search-btn" onClick={() => setShowQuickSearch(true)}>
            <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
              <IconSearch size={15} />
              Tìm nhanh…
            </span>
            <kbd style={{ fontSize: "0.74rem", opacity: 0.7 }}>Ctrl K</kbd>
          </button>
        )}

        <nav className="sidebar-nav">
          {navGroups.map((group) => (
            <div key={group.section}>
              {!sidebarCollapsed && <div className="nav-section-title">{group.section}</div>}
              {group.items.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={`nav-btn ${page === item.id ? "active" : ""}`}
                  title={item.label}
                  onClick={() => setPage(item.id)}
                >
                  <span className="nav-btn-left">
                    {item.icon}
                    {!sidebarCollapsed && <span>{item.label}</span>}
                  </span>
                  {!sidebarCollapsed && item.badge !== undefined && (
                    <span className={`nav-count ${item.alert ? "alert" : ""}`}>{item.badge}</span>
                  )}
                </button>
              ))}
            </div>
          ))}
        </nav>

        <div className="sidebar-footer">
          <button type="button" className="nav-btn" onClick={onLogout} title="Đăng xuất">
            <span className="nav-btn-left">
              <IconLogOut />
              {!sidebarCollapsed && <span>Đăng xuất</span>}
            </span>
          </button>
        </div>
      </aside>

      {/* ==================== MAIN AREA ==================== */}
      <div className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <span style={{ color: "var(--text-tertiary)", fontSize: "0.86rem" }}>Homi</span>
            <span style={{ color: "var(--border-strong)" }}>/</span>
            <strong style={{ fontSize: "0.96rem" }}>{currentTitle}</strong>
            {user.isDemo && <span className="badge badge-brand">Bản dùng thử</span>}
          </div>

          <div className="topbar-right">
            {houses.length > 0 && (
              <select
                className="select"
                style={{ width: "auto", padding: "7px 12px", fontSize: "0.86rem" }}
                value={selectedHouseId}
                onChange={(e) => setSelectedHouseId(e.target.value)}
              >
                {houses.map((h) => (
                  <option key={h.id} value={h.id}>
                    {h.name}
                  </option>
                ))}
              </select>
            )}

            <button
              type="button"
              className="btn btn-ghost btn-sm"
              title={theme === "light" ? "Chế độ tối" : "Chế độ sáng"}
              onClick={() => setTheme((t) => (t === "light" ? "dark" : "light"))}
            >
              {theme === "light" ? <IconMoon /> : <IconSun />}
            </button>

            <button
              type="button"
              className="btn btn-ghost btn-sm"
              title="Thông báo"
              onClick={() => setShowNotif((v) => !v)}
            >
              <IconBell />
              {stats.emergencyCount > 0 && <span className="nav-count alert">{stats.emergencyCount}</span>}
            </button>

            {showNotif && (
              <div className="popover-card">
                <strong style={{ display: "block", marginBottom: 10 }}>Thông báo khu trọ</strong>
                {stats.emergencyCount > 0 ? (
                  <div className="banner banner-danger" style={{ marginBottom: 0 }}>
                    <IconAlert size={16} />
                    <span>Có {stats.emergencyCount} sự cố khẩn cấp đang chờ xử lý.</span>
                  </div>
                ) : (
                  <p style={{ margin: 0, fontSize: "0.86rem", color: "var(--text-secondary)" }}>
                    Không có cảnh báo khẩn cấp. Mọi phòng đang hoạt động bình thường.
                  </p>
                )}
              </div>
            )}
          </div>
        </header>

        <main className="page-container">
          {toast && (
            <div className={`banner ${toast.tone === "success" ? "banner-success" : "banner-danger"}`}>
              {toast.tone === "success" ? <IconCheck size={17} /> : <IconAlert size={17} />}
              <span>{toast.text}</span>
            </div>
          )}

          {emergencyNotice && (
            <div className="banner banner-danger">
              <IconAlert size={18} />
              <span>{emergencyNotice}</span>
            </div>
          )}

          {/* ==================== 1. TỔNG QUAN ==================== */}
          {page === "overview" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>{currentHouse ? currentHouse.name : "Bảng điều khiển"}</h1>
                  <p>{currentHouse ? currentHouse.addressLine : "Theo dõi nhanh tình trạng phòng, hợp đồng và thu tiền."}</p>
                </div>
                <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                  <button type="button" className="btn" onClick={() => setPage("metering")}>
                    <IconZap size={15} /> Ghi điện nước
                  </button>
                  <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-invoice")}>
                    <IconPlus /> Lập hóa đơn
                  </button>
                </div>
              </div>

              <div className="kpi-strip">
                <div className="kpi-cell">
                  <div className="kpi-label">Tỷ lệ lấp đầy</div>
                  <div className="kpi-value tabular">{stats.occupancyPct}%</div>
                  <div className="kpi-meta">{stats.occupied} / {stats.totalRooms} phòng đang thuê</div>
                </div>
                <div className="kpi-cell">
                  <div className="kpi-label">Phòng trống &amp; Đang sửa</div>
                  <div className="kpi-value tabular">{stats.available} · {stats.maintenance}</div>
                  <div className="kpi-meta">{stats.available} phòng sẵn sàng cho thuê</div>
                </div>
                <div className="kpi-cell">
                  <div className="kpi-label">Hợp đồng hiệu lực</div>
                  <div className="kpi-value tabular">{stats.activeContracts}</div>
                  <div className="kpi-meta">{tenants.length} khách thuê đã lưu</div>
                </div>
                <div className="kpi-cell">
                  <div className="kpi-label">Sự cố khẩn cấp</div>
                  <div className="kpi-value tabular" style={{ color: stats.emergencyCount > 0 ? "var(--danger)" : "var(--success)" }}>
                    {stats.emergencyCount}
                  </div>
                  <div className="kpi-meta">{stats.emergencyCount > 0 ? "Cần xử lý ưu tiên" : "Khu trọ an toàn"}</div>
                </div>
              </div>

              <div className="surface">
                <div className="toolbar">
                  <strong>Sơ đồ phòng hiện tại</strong>
                  <div style={{ display: "flex", gap: 8 }}>
                    <button type="button" className="btn btn-sm" onClick={() => setActiveDrawer("create-room")}>
                      <IconPlus size={14} /> Thêm phòng
                    </button>
                    <button type="button" className="btn btn-sm" onClick={() => setPage("rooms")}>
                      Xem tất cả
                    </button>
                  </div>
                </div>
                {rooms.length > 0 ? (
                  <div className="room-grid">
                    {rooms.map((r) => (
                      <div key={r.id} className="room-tile">
                        <div className="room-tile-top">
                          <span className="room-code">{r.code}</span>
                          <span className={`badge ${ROOM_STATUS[r.status].tone}`}>
                            <span className="badge-dot" />
                            {ROOM_STATUS[r.status].label}
                          </span>
                        </div>
                        <div style={{ fontSize: "0.85rem", color: "var(--text-secondary)" }}>
                          {r.floorLabel ?? "Tầng trệt"} · Tối đa {r.maxOccupants} người
                        </div>
                        <div className="room-price tabular">{formatVnd(r.baseMonthlyRent)} / tháng</div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="empty-state">
                    <strong>Chưa có phòng nào trong khu trọ này</strong>
                    Hãy bấm "Thêm phòng" để bắt đầu tạo sơ đồ phòng của bạn.
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 2. PHÒNG TRỌ ==================== */}
          {page === "rooms" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Phòng trọ</h1>
                  <p>Quản lý danh sách phòng, giá thuê cơ bản và trạng thái bảo trì.</p>
                </div>
                <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-room")}>
                  <IconPlus /> Thêm phòng mới
                </button>
              </div>

              <div className="surface">
                <div className="toolbar">
                  <div className="segmented">
                    {(["ALL", "AVAILABLE", "OCCUPIED", "MAINTENANCE"] as const).map((st) => (
                      <button
                        key={st}
                        type="button"
                        className={roomFilter === st ? "active" : ""}
                        onClick={() => setRoomFilter(st)}
                      >
                        {st === "ALL" ? `Tất cả (${rooms.length})` : ROOM_STATUS[st].label}
                      </button>
                    ))}
                  </div>

                  <div className="segmented">
                    <button type="button" className={roomViewMode === "grid" ? "active" : ""} onClick={() => setRoomViewMode("grid")}>
                      <IconGrid size={14} /> Sơ đồ
                    </button>
                    <button type="button" className={roomViewMode === "list" ? "active" : ""} onClick={() => setRoomViewMode("list")}>
                      <IconList size={14} /> Bảng
                    </button>
                  </div>
                </div>

                {filteredRooms.length === 0 ? (
                  <div className="empty-state">
                    <strong>Không có phòng phù hợp bộ lọc</strong>
                    Thử chọn "Tất cả" hoặc thêm phòng mới.
                  </div>
                ) : roomViewMode === "grid" ? (
                  <div className="room-grid">
                    {filteredRooms.map((r) => (
                      <div key={r.id} className="room-tile">
                        <div className="room-tile-top">
                          <span className="room-code">{r.code}</span>
                          <span className={`badge ${ROOM_STATUS[r.status].tone}`}>
                            <span className="badge-dot" />
                            {ROOM_STATUS[r.status].label}
                          </span>
                        </div>
                        <div style={{ fontSize: "0.85rem", color: "var(--text-secondary)" }}>
                          {r.floorLabel ?? "—"} · Tối đa {r.maxOccupants} người
                        </div>
                        <div className="room-price tabular">{formatVnd(r.baseMonthlyRent)}</div>
                        <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
                          {r.status === "AVAILABLE" && (
                            <button type="button" className="btn btn-sm" style={{ flex: 1 }} onClick={() => handleRoomStatus(r, "MAINTENANCE")}>
                              Chuyển bảo trì
                            </button>
                          )}
                          {r.status === "MAINTENANCE" && (
                            <button type="button" className="btn btn-primary btn-sm" style={{ flex: 1 }} onClick={() => handleRoomStatus(r, "AVAILABLE")}>
                              Mở phòng trống
                            </button>
                          )}
                          {r.status === "OCCUPIED" && (
                            <button type="button" className="btn btn-sm" style={{ flex: 1 }} onClick={() => setPage("contracts")}>
                              Xem hợp đồng
                            </button>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Phòng</th><th>Tầng</th><th>Giá thuê</th><th>Tối đa</th><th>Trạng thái</th><th>Thao tác</th></tr>
                      </thead>
                      <tbody>
                        {filteredRooms.map((r) => (
                          <tr key={r.id}>
                            <td><strong>{r.code}</strong></td>
                            <td>{r.floorLabel ?? "—"}</td>
                            <td className="tabular">{formatVnd(r.baseMonthlyRent)}</td>
                            <td>{r.maxOccupants} người</td>
                            <td>
                              <span className={`badge ${ROOM_STATUS[r.status].tone}`}>
                                <span className="badge-dot" />
                                {ROOM_STATUS[r.status].label}
                              </span>
                            </td>
                            <td>
                              {r.status !== "OCCUPIED" ? (
                                <button
                                  type="button"
                                  className="btn btn-sm"
                                  onClick={() => handleRoomStatus(r, r.status === "AVAILABLE" ? "MAINTENANCE" : "AVAILABLE")}
                                >
                                  {r.status === "AVAILABLE" ? "Báo sửa" : "Mở trống"}
                                </button>
                              ) : (
                                <span style={{ fontSize: "0.84rem", color: "var(--text-tertiary)" }}>Theo hợp đồng</span>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 3. HỢP ĐỒNG & CỌC ==================== */}
          {page === "contracts" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Hợp đồng &amp; Tiền cọc</h1>
                  <p>Quản lý nhận phòng, trả phòng và lịch sử thu/hoàn tiền cọc của từng phòng.</p>
                </div>
                <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-contract")}>
                  <IconPlus /> Tạo hợp đồng mới
                </button>
              </div>

              <div className="surface">
                {contracts.length === 0 ? (
                  <div className="empty-state">
                    <strong>Chưa có hợp đồng nào</strong>
                    Bấm "Tạo hợp đồng mới" để gắn khách thuê vào phòng trống.
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Mã hợp đồng</th><th>Phòng · Khách thuê</th><th>Thời hạn</th><th>Cọc đang giữ</th><th>Trạng thái</th><th>Thao tác</th></tr>
                      </thead>
                      <tbody>
                        {contracts.map((c) => (
                          <tr key={c.id}>
                            <td><strong>{c.contractCode}</strong></td>
                            <td>
                              <strong>{roomMap.get(c.roomId)?.code ?? "Phòng"}</strong>
                              <div style={{ fontSize: "0.82rem", color: "var(--text-secondary)" }}>
                                {tenantMap.get(c.tenantAccountId)?.fullName ?? "Khách thuê"}
                              </div>
                            </td>
                            <td className="tabular">{c.startDate} → {c.endDate}</td>
                            <td className="tabular"><strong>{formatVnd(c.cachedDepositHeld)}</strong></td>
                            <td>
                              <span className={`badge ${CONTRACT_STATUS[c.status].tone}`}>
                                <span className="badge-dot" />
                                {CONTRACT_STATUS[c.status].label}
                              </span>
                            </td>
                            <td>
                              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                                {c.status === "DRAFT" && (
                                  <button type="button" className="btn btn-primary btn-sm" disabled={busy} onClick={() => handleActivateContract(c)}>
                                    Nhận phòng
                                  </button>
                                )}
                                {c.status === "ACTIVE" && (
                                  <button type="button" className="btn btn-danger btn-sm" disabled={busy} onClick={() => handleMoveOut(c)}>
                                    Trả phòng
                                  </button>
                                )}
                                <button type="button" className="btn btn-sm" onClick={() => handleOpenDeposits(c)}>
                                  <IconWallet size={14} /> Lịch sử cọc
                                </button>
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 4. GHI ĐIỆN NƯỚC ==================== */}
          {page === "metering" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Ghi chỉ số điện nước</h1>
                  <p>Gửi ảnh đồng hồ để hệ thống tự đọc số. Nếu ảnh mờ dưới 95%, bạn đối chiếu và chốt lại bằng tay.</p>
                </div>
              </div>

              <div className="split-2col">
                <form className="surface surface-pad" onSubmit={handleMeterReading}>
                  <h3 style={{ margin: "0 0 16px" }}>Gửi ảnh &amp; Đọc chỉ số điện</h3>
                  <div className="field">
                    <label>Chọn phòng *</label>
                    <select className="select" required value={meterForm.roomId} onChange={(e) => setMeterForm({ ...meterForm, roomId: e.target.value })}>
                      <option value="">-- Chọn phòng --</option>
                      {rooms.map((r) => <option key={r.id} value={r.id}>{r.code} ({ROOM_STATUS[r.status].label})</option>)}
                    </select>
                  </div>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                    <div className="field">
                      <label>Mã đồng hồ</label>
                      <input className="input" value={meterForm.serialNumber} onChange={(e) => setMeterForm({ ...meterForm, serialNumber: e.target.value })} />
                    </div>
                    <div className="field">
                      <label>Số cũ (kWh)</label>
                      <input className="input tabular" type="number" value={meterForm.initialReading} onChange={(e) => setMeterForm({ ...meterForm, initialReading: e.target.value })} />
                    </div>
                    <div className="field">
                      <label>Số mới đọc được (kWh)</label>
                      <input className="input tabular" type="number" value={meterForm.simulatedAiValue} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiValue: e.target.value })} />
                    </div>
                    <div className="field">
                      <label>Độ rõ ảnh (0 – 1)</label>
                      <input className="input tabular" type="number" step="0.01" min="0" max="1" value={meterForm.simulatedAiConfidence} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiConfidence: e.target.value })} />
                    </div>
                  </div>
                  <button type="submit" className="btn btn-primary" disabled={busy}>
                    <IconZap size={16} /> Đọc chỉ số tự động
                  </button>
                </form>

                <div className="surface surface-pad">
                  <h3 style={{ margin: "0 0 14px" }}>Kết quả kiểm tra mới nhất</h3>
                  {latestReading ? (
                    <div style={{ display: "grid", gap: 14 }}>
                      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                        <span style={{ color: "var(--text-secondary)" }}>Trạng thái đọc số</span>
                        <span className={`badge ${READING_STATUS[latestReading.status]?.tone ?? "badge-brand"}`}>
                          <span className="badge-dot" />
                          {READING_STATUS[latestReading.status]?.label ?? latestReading.status}
                        </span>
                      </div>
                      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, padding: 14, borderRadius: 10, background: "var(--bg-canvas)" }}>
                        <div>
                          <div style={{ fontSize: "0.8rem", color: "var(--text-secondary)" }}>Số cũ</div>
                          <div className="tabular" style={{ fontSize: "1.3rem", fontWeight: 800 }}>{latestReading.previousReadingSnapshot} kWh</div>
                        </div>
                        <div>
                          <div style={{ fontSize: "0.8rem", color: "var(--text-secondary)" }}>Số mới</div>
                          <div className="tabular" style={{ fontSize: "1.3rem", fontWeight: 800, color: "var(--brand)" }}>{latestReading.effectiveReadingValue} kWh</div>
                        </div>
                      </div>
                      <div style={{ fontSize: "0.9rem", color: "var(--text-secondary)" }}>
                        Độ tin cậy nhận diện: <strong>{Math.round((latestReading.aiConfidence ?? 0) * 100)}%</strong>
                      </div>
                      {latestReading.status === "PENDING_REVIEW" && (
                        <div className="banner banner-warning" style={{ marginBottom: 0 }}>
                          <IconAlert size={17} />
                          <span>Ảnh chưa đủ độ rõ (dưới 95%). Vui lòng đối chiếu lại ảnh đồng hồ trước khi chốt.</span>
                        </div>
                      )}
                      {latestReading.status !== "APPROVED" && (
                        <button type="button" className="btn btn-primary" disabled={busy} onClick={handleApproveReading}>
                          <IconCheck size={16} /> Xác nhận chốt số chính thức
                        </button>
                      )}
                    </div>
                  ) : (
                    <div className="empty-state" style={{ padding: "28px 12px" }}>
                      <strong>Chưa có lượt đọc số nào</strong>
                      Chọn phòng và bấm "Đọc chỉ số tự động" ở bên trái để kiểm tra.
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* ==================== 5. HÓA ĐƠN & THU TIỀN ==================== */}
          {page === "invoices" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Hóa đơn &amp; Thu tiền</h1>
                  <p>Bấm vào từng hóa đơn để xem mã chuyển khoản VietQR, ghi nhận thu tiền hoặc điều chỉnh.</p>
                </div>
                <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-invoice")}>
                  <IconPlus /> Lập hóa đơn tháng
                </button>
              </div>

              <div className="surface">
                {invoices.length === 0 ? (
                  <div className="empty-state">
                    <strong>Chưa có hóa đơn nào</strong>
                    Bấm "Lập hóa đơn tháng" để tự động tính tiền phòng và tạo mã chuyển khoản VietQR.
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Mã hóa đơn</th><th>Nội dung chuyển khoản</th><th>Tổng tiền</th><th>Đã thu</th><th>Trạng thái</th><th></th></tr>
                      </thead>
                      <tbody>
                        {invoices.map((inv) => (
                          <tr key={inv.id}>
                            <td><strong>{inv.invoiceNumber}</strong></td>
                            <td><strong>{inv.vietqrReference ?? "—"}</strong></td>
                            <td className="tabular"><strong>{formatVnd(inv.originalGrossTotal)}</strong></td>
                            <td className="tabular">{formatVnd(inv.cashAllocated + inv.creditApplied)}</td>
                            <td>
                              <span className={`badge ${PAYMENT_STATUS[inv.paymentStatus]?.tone ?? "badge-neutral"}`}>
                                <span className="badge-dot" />
                                {PAYMENT_STATUS[inv.paymentStatus]?.label ?? inv.paymentStatus}
                              </span>
                            </td>
                            <td style={{ textAlign: "right" }}>
                              <button type="button" className="btn btn-primary btn-sm" onClick={() => openInvoiceDetail(inv)}>
                                Thu tiền &amp; Chi tiết
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 6. KHÁCH THUÊ ==================== */}
          {page === "tenants" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Khách thuê</h1>
                  <p>Danh sách người thuê phòng, thông tin liên hệ và số tiền thừa đang giữ hộ.</p>
                </div>
                <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-tenant")}>
                  <IconPlus /> Thêm khách thuê
                </button>
              </div>

              <div className="surface">
                {tenants.length === 0 ? (
                  <div className="empty-state">
                    <strong>Chưa có hồ sơ khách thuê</strong>
                    Bấm "Thêm khách thuê" để lưu thông tin trước khi tạo hợp đồng.
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Họ và tên</th><th>Số điện thoại</th><th>Ví tiền thừa đang giữ</th></tr>
                      </thead>
                      <tbody>
                        {tenants.map((t) => (
                          <tr key={t.tenantId}>
                            <td><strong>{t.fullName}</strong></td>
                            <td className="tabular">{t.phone ?? "Chưa cập nhật"}</td>
                            <td className="tabular" style={{ fontWeight: 700, color: t.cachedCreditBalance > 0 ? "var(--success)" : "var(--text-secondary)" }}>
                              {formatVnd(t.cachedCreditBalance)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 7. BÁO HỎNG & SỬA CHỮA ==================== */}
          {page === "maintenance" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Báo hỏng &amp; Sửa chữa</h1>
                  <p>Theo dõi các sự cố điện, nước, thiết bị trong phòng và cập nhật tiến độ sửa chữa.</p>
                </div>
                <button type="button" className="btn btn-primary" onClick={() => setActiveDrawer("create-maintenance")}>
                  <IconPlus /> Tạo phiếu báo hỏng
                </button>
              </div>

              <div className="surface">
                {maintenanceList.length === 0 ? (
                  <div className="empty-state">
                    <strong>Không có phiếu báo hỏng nào</strong>
                    Mọi thiết bị trong khu trọ đang hoạt động ổn định.
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Sự cố</th><th>Loại</th><th>Mức độ</th><th>Trạng thái</th><th>Cập nhật</th></tr>
                      </thead>
                      <tbody>
                        {maintenanceList.map((m) => (
                          <tr key={m.id}>
                            <td>
                              <strong>{m.title}</strong>
                              <div style={{ fontSize: "0.84rem", color: "var(--text-secondary)" }}>{m.description}</div>
                            </td>
                            <td>{MAINT_CATEGORY[m.category] ?? m.category}</td>
                            <td>
                              <span className={`badge ${MAINT_PRIORITY[m.reportedPriority]?.tone ?? "badge-neutral"}`}>
                                <span className="badge-dot" />
                                {MAINT_PRIORITY[m.reportedPriority]?.label ?? m.reportedPriority}
                              </span>
                            </td>
                            <td><span className="badge badge-brand">{MAINT_STATUS[m.status] ?? m.status}</span></td>
                            <td>
                              {m.status === "SUBMITTED" && (
                                <button type="button" className="btn btn-sm" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "ACKNOWLEDGED" }); await loadHouseData(selectedHouseId); }}>
                                  Tiếp nhận
                                </button>
                              )}
                              {m.status === "ACKNOWLEDGED" && (
                                <button type="button" className="btn btn-sm" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "IN_PROGRESS" }); await loadHouseData(selectedHouseId); }}>
                                  Bắt đầu sửa
                                </button>
                              )}
                              {m.status === "IN_PROGRESS" && (
                                <button type="button" className="btn btn-primary btn-sm" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "RESOLVED" }); await loadHouseData(selectedHouseId); }}>
                                  Đã sửa xong
                                </button>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* ==================== 8. KHU TRỌ & BẢNG GIÁ ==================== */}
          {page === "settings" && (
            <div>
              <div className="page-header">
                <div>
                  <h1>Khu trọ &amp; Bảng giá</h1>
                  <p>Quản lý nhiều khu nhà trọ và lịch sử các đợt áp dụng giá điện, giá nước.</p>
                </div>
                <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                  <button type="button" className="btn" onClick={() => setActiveDrawer("create-house")}>
                    <IconPlus /> Thêm khu trọ
                  </button>
                  <button type="button" className="btn btn-primary" disabled={busy} onClick={handleAdd5TierTariff}>
                    <IconZap size={15} /> Thêm bảng giá điện 5 bậc
                  </button>
                </div>
              </div>

              <div className="surface">
                <div className="toolbar">
                  <strong>Lịch sử bảng giá tại {currentHouse?.name ?? "khu trọ"}</strong>
                </div>
                {tariffs.length === 0 ? (
                  <div className="empty-state">
                    <strong>Chưa có bảng giá nào</strong>
                    Bấm "Thêm bảng giá điện 5 bậc" để thiết lập bảng giá áp dụng cho khu trọ.
                  </div>
                ) : (
                  <div className="table-scroll">
                    <table className="data-table">
                      <thead>
                        <tr><th>Dịch vụ</th><th>Đợt giá</th><th>Cách tính</th><th>Áp dụng từ</th><th>Đến ngày</th></tr>
                      </thead>
                      <tbody>
                        {tariffs.map((t) => (
                          <tr key={t.id}>
                            <td><strong>{t.utilityType === "ELECTRICITY" ? "Điện" : "Nước"}</strong></td>
                            <td><span className="badge badge-brand">Đợt {t.versionNo}</span></td>
                            <td>{TARIFF_METHOD[t.pricingMethod] ?? t.pricingMethod}</td>
                            <td className="tabular">{t.effectiveFrom}</td>
                            <td className="tabular">{t.effectiveTo ?? "Đang áp dụng"}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}
        </main>
      </div>

      {/* ==================== CÁC DRAWER TRƯỢT PHẢI ==================== */}
      {activeDrawer && (
        <div className="drawer-backdrop" onClick={() => setActiveDrawer(null)}>
          <div className="drawer-panel" onClick={(e) => e.stopPropagation()}>
            <div className="drawer-header">
              <h3>
                {activeDrawer === "create-room" && "Thêm phòng mới"}
                {activeDrawer === "create-contract" && "Tạo hợp đồng thuê"}
                {activeDrawer === "create-tenant" && "Thêm khách thuê mới"}
                {activeDrawer === "create-invoice" && "Lập hóa đơn tháng"}
                {activeDrawer === "create-maintenance" && "Tạo phiếu báo hỏng"}
                {activeDrawer === "create-house" && "Thêm khu nhà trọ"}
              </h3>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setActiveDrawer(null)}>
                <IconClose />
              </button>
            </div>
            <div className="drawer-body">
              {activeDrawer === "create-room" && (
                <form onSubmit={handleCreateRoom}>
                  <div className="field"><label>Mã phòng *</label><input className="input" required placeholder="P103" value={roomForm.code} onChange={(e) => setRoomForm({ ...roomForm, code: e.target.value })} /></div>
                  <div className="field"><label>Tầng</label><input className="input" value={roomForm.floorLabel} onChange={(e) => setRoomForm({ ...roomForm, floorLabel: e.target.value })} /></div>
                  <div className="field"><label>Giá thuê hàng tháng (VNĐ) *</label><input className="input tabular" type="number" required value={roomForm.baseMonthlyRent} onChange={(e) => setRoomForm({ ...roomForm, baseMonthlyRent: e.target.value })} /></div>
                  <div className="field"><label>Số người ở tối đa</label><input className="input" type="number" min={1} max={10} value={roomForm.maxOccupants} onChange={(e) => setRoomForm({ ...roomForm, maxOccupants: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Lưu phòng mới</button>
                </form>
              )}

              {activeDrawer === "create-tenant" && (
                <form onSubmit={handleCreateTenant}>
                  <div className="field"><label>Họ và tên *</label><input className="input" required placeholder="Trần Thị Minh" value={tenantForm.fullName} onChange={(e) => setTenantForm({ ...tenantForm, fullName: e.target.value })} /></div>
                  <div className="field"><label>Số điện thoại</label><input className="input" placeholder="0912345678" value={tenantForm.phone} onChange={(e) => setTenantForm({ ...tenantForm, phone: e.target.value })} /></div>
                  <div className="field"><label>Số CCCD (được lưu bảo mật)</label><input className="input" placeholder="048200012345" value={tenantForm.nationalId} onChange={(e) => setTenantForm({ ...tenantForm, nationalId: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Lưu khách thuê</button>
                </form>
              )}

              {activeDrawer === "create-contract" && (
                <form onSubmit={handleCreateContract}>
                  <div className="field">
                    <label>Phòng trống *</label>
                    <select className="select" required value={contractForm.roomId} onChange={(e) => setContractForm({ ...contractForm, roomId: e.target.value })}>
                      <option value="">-- Chọn phòng trống --</option>
                      {rooms.filter((r) => r.status === "AVAILABLE").map((r) => (
                        <option key={r.id} value={r.id}>{r.code} ({formatVnd(r.baseMonthlyRent)})</option>
                      ))}
                    </select>
                  </div>
                  <div className="field">
                    <label>Khách thuê *</label>
                    <select className="select" required value={contractForm.tenantAccountId} onChange={(e) => setContractForm({ ...contractForm, tenantAccountId: e.target.value })}>
                      <option value="">-- Chọn khách thuê --</option>
                      {tenants.map((t) => (
                        <option key={t.tenantAccountId} value={t.tenantAccountId}>{t.fullName}</option>
                      ))}
                    </select>
                  </div>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10 }}>
                    <div className="field"><label>Ngày bắt đầu</label><input className="input" type="date" value={contractForm.startDate} onChange={(e) => setContractForm({ ...contractForm, startDate: e.target.value })} /></div>
                    <div className="field"><label>Ngày kết thúc</label><input className="input" type="date" value={contractForm.endDate} onChange={(e) => setContractForm({ ...contractForm, endDate: e.target.value })} /></div>
                  </div>
                  <div className="field"><label>Giá thuê thỏa thuận (VNĐ)</label><input className="input tabular" type="number" value={contractForm.agreedMonthlyRent} onChange={(e) => setContractForm({ ...contractForm, agreedMonthlyRent: e.target.value })} /></div>
                  <div className="field"><label>Tiền cọc (VNĐ)</label><input className="input tabular" type="number" value={contractForm.agreedDepositAmount} onChange={(e) => setContractForm({ ...contractForm, agreedDepositAmount: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Tạo hợp đồng</button>
                </form>
              )}

              {activeDrawer === "create-invoice" && (
                <form onSubmit={handleIssueInvoice}>
                  <div className="field">
                    <label>Hợp đồng đang hiệu lực *</label>
                    <select className="select" required value={invoiceForm.contractId} onChange={(e) => setInvoiceForm({ ...invoiceForm, contractId: e.target.value })}>
                      <option value="">-- Chọn hợp đồng --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>
                          {roomMap.get(c.roomId)?.code ?? c.contractCode} · {tenantMap.get(c.tenantAccountId)?.fullName ?? "Khách"} ({formatVnd(c.agreedMonthlyRent)})
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="field"><label>Tiền điện nước tháng này (VNĐ)</label><input className="input tabular" type="number" value={invoiceForm.utilityTotal} onChange={(e) => setInvoiceForm({ ...invoiceForm, utilityTotal: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Lập hóa đơn &amp; Tạo mã VietQR</button>
                </form>
              )}

              {activeDrawer === "create-maintenance" && (
                <form onSubmit={handleCreateMaintenance}>
                  <div className="field">
                    <label>Phòng / Hợp đồng *</label>
                    <select className="select" required value={maintForm.contractId} onChange={(e) => setMaintForm({ ...maintForm, contractId: e.target.value })}>
                      <option value="">-- Chọn phòng đang ở --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>{roomMap.get(c.roomId)?.code ?? c.contractCode}</option>
                      ))}
                    </select>
                  </div>
                  <div className="field">
                    <label>Loại sự cố</label>
                    <select className="select" value={maintForm.category} onChange={(e) => setMaintForm({ ...maintForm, category: e.target.value as typeof maintForm.category })}>
                      <option value="ELECTRICAL">Điện (Chập / Rò điện)</option>
                      <option value="PLUMBING">Nước / Ống xả</option>
                      <option value="APPLIANCE">Thiết bị (Điều hòa, nóng lạnh)</option>
                      <option value="STRUCTURAL">Cửa / Khóa / Trần</option>
                      <option value="OTHER">Khác</option>
                    </select>
                  </div>
                  <div className="field">
                    <label>Mức độ ưu tiên</label>
                    <select className="select" value={maintForm.reportedPriority} onChange={(e) => setMaintForm({ ...maintForm, reportedPriority: e.target.value as typeof maintForm.reportedPriority })}>
                      <option value="EMERGENCY">Khẩn cấp (Nguy hiểm)</option>
                      <option value="URGENT">Gấp</option>
                      <option value="NORMAL">Bình thường</option>
                      <option value="LOW">Thấp</option>
                    </select>
                  </div>
                  <div className="field"><label>Tiêu đề sự cố *</label><input className="input" required placeholder="Ổ cắm điện có tia lửa" value={maintForm.title} onChange={(e) => setMaintForm({ ...maintForm, title: e.target.value })} /></div>
                  <div className="field"><label>Mô tả chi tiết *</label><textarea className="textarea" rows={3} required placeholder="Mô tả tình trạng hỏng hóc..." value={maintForm.description} onChange={(e) => setMaintForm({ ...maintForm, description: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Gửi phiếu báo hỏng</button>
                </form>
              )}

              {activeDrawer === "create-house" && (
                <form onSubmit={handleCreateHouse}>
                  <div className="field"><label>Mã khu trọ *</label><input className="input" required placeholder="HOMI-02" value={houseForm.code} onChange={(e) => setHouseForm({ ...houseForm, code: e.target.value })} /></div>
                  <div className="field"><label>Tên khu trọ *</label><input className="input" required placeholder="Nhà trọ Homi Hải Châu" value={houseForm.name} onChange={(e) => setHouseForm({ ...houseForm, name: e.target.value })} /></div>
                  <div className="field"><label>Địa chỉ *</label><input className="input" required placeholder="45 Lê Duẩn, Đà Nẵng" value={houseForm.addressLine} onChange={(e) => setHouseForm({ ...houseForm, addressLine: e.target.value })} /></div>
                  <div className="field"><label>Số điện thoại liên hệ khẩn</label><input className="input" placeholder="0905111222" value={houseForm.emergencyContactPhone} onChange={(e) => setHouseForm({ ...houseForm, emergencyContactPhone: e.target.value })} /></div>
                  <button type="submit" className="btn btn-primary" style={{ width: "100%" }} disabled={busy}>Tạo khu trọ</button>
                </form>
              )}
            </div>
          </div>
        </div>
      )}

      {/* ==================== DRAWER CHI TIẾT & THANH TOÁN HÓA ĐƠN ==================== */}
      {activeInvoiceDrawer && (
        <div className="drawer-backdrop" onClick={() => setActiveInvoiceDrawer(null)}>
          <div className="drawer-panel" onClick={(e) => e.stopPropagation()}>
            <div className="drawer-header">
              <h3>Hóa đơn {activeInvoiceDrawer.invoiceNumber}</h3>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setActiveInvoiceDrawer(null)}>
                <IconClose />
              </button>
            </div>
            <div className="drawer-body" style={{ display: "grid", gap: 16 }}>
              <div style={{ padding: 16, borderRadius: 12, background: "var(--bg-canvas)", display: "grid", gap: 8 }}>
                <div style={{ display: "flex", justifyContent: "space-between" }}>
                  <span style={{ color: "var(--text-secondary)" }}>Trạng thái</span>
                  <span className={`badge ${PAYMENT_STATUS[activeInvoiceDrawer.paymentStatus]?.tone ?? "badge-neutral"}`}>
                    <span className="badge-dot" />
                    {PAYMENT_STATUS[activeInvoiceDrawer.paymentStatus]?.label ?? activeInvoiceDrawer.paymentStatus}
                  </span>
                </div>
                <div style={{ display: "flex", justifyContent: "space-between" }}>
                  <span style={{ color: "var(--text-secondary)" }}>Nội dung chuyển khoản VietQR</span>
                  <strong>{activeInvoiceDrawer.vietqrReference ?? "—"}</strong>
                </div>
                <div style={{ display: "flex", justifyContent: "space-between" }}>
                  <span style={{ color: "var(--text-secondary)" }}>Tổng tiền hóa đơn</span>
                  <strong className="tabular">{formatVnd(activeInvoiceDrawer.originalGrossTotal)}</strong>
                </div>
                <div style={{ display: "flex", justifyContent: "space-between" }}>
                  <span style={{ color: "var(--text-secondary)" }}>Đã thu</span>
                  <strong className="tabular" style={{ color: "var(--success)" }}>
                    {formatVnd(activeInvoiceDrawer.cashAllocated + activeInvoiceDrawer.creditApplied)}
                  </strong>
                </div>
              </div>

              <div>
                <div className="field">
                  <label>Số tiền khách đóng (VNĐ)</label>
                  <input className="input tabular" type="number" value={paymentAmount} onChange={(e) => setPaymentAmount(e.target.value)} />
                </div>
                <button type="button" className="btn btn-primary" style={{ width: "100%" }} disabled={busy} onClick={() => handleRecordPayment(activeInvoiceDrawer)}>
                  Ghi nhận đã thu tiền
                </button>
              </div>

              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 8 }}>
                <button type="button" className="btn btn-sm" disabled={busy} onClick={() => handleInvoiceAdjust(activeInvoiceDrawer, "CREDIT")}>Giảm 200k</button>
                <button type="button" className="btn btn-sm" disabled={busy} onClick={() => handleInvoiceAdjust(activeInvoiceDrawer, "DEBIT")}>Thu thêm 150k</button>
                <button type="button" className="btn btn-sm" disabled={busy} onClick={() => handleDispute(activeInvoiceDrawer)}>Khiếu nại</button>
              </div>

              {creditLedger.length > 0 && (
                <div>
                  <strong style={{ display: "block", marginBottom: 8 }}>Lịch sử Ví tiền thừa của khách</strong>
                  <div className="surface">
                    <table className="data-table">
                      <thead><tr><th>Nội dung</th><th>Biến động</th><th>Số dư</th></tr></thead>
                      <tbody>
                        {creditLedger.map((e) => (
                          <tr key={e.id}>
                            <td>{CREDIT_TYPE[e.entryType] ?? e.entryType}</td>
                            <td className="tabular" style={{ color: "var(--success)", fontWeight: 700 }}>+{formatVnd(e.signedAmount)}</td>
                            <td className="tabular"><strong>{formatVnd(e.balanceAfter)}</strong></td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* ==================== DRAWER LỊCH SỬ TIỀN CỌC ==================== */}
      {depositDrawer && (
        <div className="drawer-backdrop" onClick={() => setDepositDrawer(null)}>
          <div className="drawer-panel" onClick={(e) => e.stopPropagation()}>
            <div className="drawer-header">
              <h3>Lịch sử tiền cọc · {depositDrawer.contractCode}</h3>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setDepositDrawer(null)}>
                <IconClose />
              </button>
            </div>
            <div className="drawer-body">
              <div className="surface">
                <table className="data-table">
                  <thead><tr><th>Giao dịch</th><th>Số tiền</th><th>Còn giữ</th></tr></thead>
                  <tbody>
                    {depositDrawer.items.map((d) => (
                      <tr key={d.id}>
                        <td>
                          <strong>{DEPOSIT_TYPE[d.txType] ?? d.txType}</strong>
                          <div style={{ fontSize: "0.8rem", color: "var(--text-secondary)" }}>{d.description}</div>
                        </td>
                        <td className="tabular" style={{ fontWeight: 700, color: d.signedAmount >= 0 ? "var(--success)" : "var(--danger)" }}>
                          {d.signedAmount >= 0 ? "+" : ""}{formatVnd(d.signedAmount)}
                        </td>
                        <td className="tabular"><strong>{formatVnd(d.balanceAfter)}</strong></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* ==================== HỘP TÌM NHANH CTRL+K ==================== */}
      {showQuickSearch && (
        <div className="modal-center" onClick={() => setShowQuickSearch(false)}>
          <div className="command-box" onClick={(e) => e.stopPropagation()}>
            <input
              autoFocus
              className="input"
              placeholder="Gõ tên mục muốn mở (phòng, hợp đồng, hóa đơn, báo hỏng)..."
              value={quickQuery}
              onChange={(e) => setQuickQuery(e.target.value)}
            />
            <div style={{ display: "grid", gap: 4, marginTop: 10 }}>
              {allNavItems
                .filter((i) => i.label.toLowerCase().includes(quickQuery.toLowerCase()))
                .map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    className="nav-btn"
                    onClick={() => {
                      setPage(item.id);
                      setShowQuickSearch(false);
                      setQuickQuery("");
                    }}
                  >
                    <span className="nav-btn-left">
                      {item.icon}
                      <strong>{item.label}</strong>
                    </span>
                  </button>
                ))}
            </div>
          </div>
        </div>
      )}

      {/* ==================== THANH ĐIỀU HƯỚNG ĐIỆN THOẠI ==================== */}
      <nav className="mobile-bar">
        <button type="button" className={page === "overview" ? "active" : ""} onClick={() => setPage("overview")}>
          <IconOverview size={18} /><span>Tổng quan</span>
        </button>
        <button type="button" className={page === "rooms" ? "active" : ""} onClick={() => setPage("rooms")}>
          <IconDoor size={18} /><span>Phòng</span>
        </button>
        <button type="button" className={page === "metering" ? "active" : ""} onClick={() => setPage("metering")}>
          <IconZap size={18} /><span>Điện nước</span>
        </button>
        <button type="button" className={page === "invoices" ? "active" : ""} onClick={() => setPage("invoices")}>
          <IconReceipt size={18} /><span>Hóa đơn</span>
        </button>
        <button type="button" className={page === "maintenance" ? "active" : ""} onClick={() => setPage("maintenance")}>
          <IconWrench size={18} /><span>Sửa chữa</span>
        </button>
      </nav>
    </div>
  );
}
