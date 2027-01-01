import { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import {
  BoardingHouse,
  Contract,
  CreditLedgerEntry,
  DepositTransaction,
  Invoice,
  MaintenanceRequest,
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

type NavPage =
  | "overview"
  | "rooms"
  | "contracts"
  | "metering"
  | "invoices"
  | "tenants"
  | "maintenance"
  | "settings";

interface HomiWorkspaceProps {
  accessToken: string;
  user: UserSummary;
  initialHouseId?: string;
  initialPendingInvoiceId?: string;
  onLogout: () => void;
}

const COLOR_PRESETS = [
  { name: "Xanh dương 5F", hex: "#2563eb" },
  { name: "Xanh ngọc", hex: "#0f766e" },
  { name: "Xanh lá", hex: "#16a34a" },
  { name: "Chàm", hex: "#4f46e5" },
  { name: "Tím", hex: "#7c3aed" },
  { name: "Cam đất", hex: "#d97706" },
  { name: "Đỏ san hô", hex: "#dc2626" },
  { name: "Đen tối giản", hex: "#18181b" },
];

const formatVnd = (val: number) =>
  new Intl.NumberFormat("vi-VN").format(Math.round(val)) + " ₫";

const ROOM_STATUS_LABEL: Record<RoomStatus, { text: string; pill: string }> = {
  AVAILABLE: { text: "Phòng trống", pill: "gray" },
  OCCUPIED: { text: "Đang thuê", pill: "green" },
  MAINTENANCE: { text: "Đang bảo trì", pill: "amber" },
};

/**
 * Không gian làm việc chính của Homi — tái hiện chuẩn bố cục & trải nghiệm 5F:
 * - Sidebar gom nhóm (Tổng quan, Vận hành, Khách thuê, Sửa chữa, Cài đặt) + nút thu gọn.
 * - Topbar: Breadcrumb, Tìm nhanh (Ctrl/⌘K), Chuông thông báo, Menu cá nhân (Sáng/Tối, Cỡ chữ, 8 Màu, Chế độ đơn giản).
 * - Kết nối 100% API thật của Backend Homi (M0–M4) kèm Cổng khách thuê xem nhanh.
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
  const [simpleMode, setSimpleMode] = useState(false);
  const [theme, setTheme] = useState<"light" | "dark">("light");
  const [fontSize, setFontSize] = useState<"sm" | "md" | "lg">("md");
  const [primaryColor, setPrimaryColor] = useState("#2563eb");

  // Popovers & Command Palette
  const [showQuickSearch, setShowQuickSearch] = useState(false);
  const [quickQuery, setQuickQuery] = useState("");
  const [showNotifPopover, setShowNotifPopover] = useState(false);
  const [showUserMenu, setShowUserMenu] = useState(false);

  // Dữ liệu lõi từ Backend
  const [houses, setHouses] = useState<BoardingHouse[]>([]);
  const [selectedHouseId, setSelectedHouseId] = useState<string>(initialHouseId ?? "");
  const [rooms, setRooms] = useState<Room[]>([]);
  const [tariffs, setTariffs] = useState<UtilityTariff[]>([]);
  const [tenants, setTenants] = useState<TenantAccountView[]>([]);
  const [contracts, setContracts] = useState<Contract[]>([]);
  const [maintenanceList, setMaintenanceList] = useState<MaintenanceRequest[]>([]);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [latestReading, setLatestReading] = useState<MeterReading | null>(null);
  const [activeInstallationId, setActiveInstallationId] = useState<string>("");
  const [creditLedger, setCreditLedger] = useState<CreditLedgerEntry[]>([]);
  const [selectedDeposits, setSelectedDeposits] = useState<{ contractCode: string; items: DepositTransaction[] } | null>(null);

  // Trạng thái UI phụ
  const [roomViewMode, setRoomViewMode] = useState<"grid" | "list">("grid");
  const [roomFilter, setRoomFilter] = useState<RoomStatus | "ALL">("ALL");
  const [toast, setToast] = useState<{ type: "ok" | "err"; text: string } | null>(null);
  const [emergencyNotice, setEmergencyNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Form states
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
  const [meterForm, setMeterForm] = useState({ roomId: "", serialNumber: "EVN-001", initialReading: "1000", simulatedAiValue: "1120", simulatedAiConfidence: "0.88" });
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

  // Đồng bộ Theme, Cỡ chữ và 8 Màu chủ đạo vào DOM
  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
    document.documentElement.setAttribute("data-font", fontSize);
    document.documentElement.style.setProperty("--primary", primaryColor);
    document.documentElement.style.setProperty("--primary-hover", primaryColor);
  }, [theme, fontSize, primaryColor]);

  // Phím tắt Ctrl+K / ⌘K mở Tìm nhanh giống 5F
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setShowQuickSearch((prev) => !prev);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const notify = (type: "ok" | "err", text: string) => {
    setToast({ type, text });
    window.setTimeout(() => setToast(null), 5000);
  };

  // Tải toàn bộ Khu trọ & Khách thuê
  const loadCoreData = useCallback(async () => {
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
      notify("err", err instanceof Error ? err.message : "Lỗi tải danh sách khu trọ");
    }
  }, [accessToken, selectedHouseId]);

  // Tải dữ liệu chi tiết theo Khu trọ đang chọn
  const loadHouseDetails = useCallback(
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

        // Nếu vừa vào từ 1-Click Demo và có sẵn invoiceId, hiển thị thẻ hóa đơn mẫu để thao tác ngay
        if (initialPendingInvoiceId && invoices.length === 0 && contractList.length > 0) {
          const activeC = contractList[0];
          setInvoices([
            {
              id: initialPendingInvoiceId,
              boardingHouseId: houseId,
              roomId: activeC.roomId,
              contractId: activeC.id,
              tenantAccountId: activeC.tenantAccountId,
              invoiceNumber: "INV-DEMO-01",
              originalGrossTotal: 3450000,
              postedCreditNotes: 0,
              cashAllocated: 0,
              creditApplied: 0,
              invoiceStatus: "ISSUED",
              paymentStatus: "UNPAID",
              vietqrReference: "SBHDEMO01",
            },
          ]);
        }
      } catch (err) {
        notify("err", err instanceof Error ? err.message : "Lỗi tải chi tiết khu trọ");
      }
    },
    [accessToken, initialPendingInvoiceId, invoices.length]
  );

  useEffect(() => {
    void loadCoreData();
  }, [loadCoreData]);

  useEffect(() => {
    if (selectedHouseId) {
      void loadHouseDetails(selectedHouseId);
    }
  }, [selectedHouseId, loadHouseDetails]);

  const currentHouse = houses.find((h) => h.id === selectedHouseId) ?? null;

  const stats = useMemo(() => {
    const totalRooms = rooms.length;
    const occupied = rooms.filter((r) => r.status === "OCCUPIED").length;
    const available = rooms.filter((r) => r.status === "AVAILABLE").length;
    const maintenance = rooms.filter((r) => r.status === "MAINTENANCE").length;
    const activeContracts = contracts.filter((c) => c.status === "ACTIVE").length;
    const emergencyCount = maintenanceList.filter(
      (m) => m.reportedPriority === "EMERGENCY" && m.status !== "CLOSED" && m.status !== "RESOLVED"
    ).length;
    const occupancyPct = totalRooms === 0 ? 0 : Math.round((occupied / totalRooms) * 100);
    return { totalRooms, occupied, available, maintenance, activeContracts, emergencyCount, occupancyPct };
  }, [rooms, contracts, maintenanceList]);

  const filteredRooms = useMemo(
    () => (roomFilter === "ALL" ? rooms : rooms.filter((r) => r.status === roomFilter)),
    [rooms, roomFilter]
  );

  // --- Handlers nghiệp vụ thật nối Backend ---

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
      await loadCoreData();
      setSelectedHouseId(created.id);
      notify("ok", `Đã tạo khu trọ "${created.name}"`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi tạo khu trọ");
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
      await loadHouseDetails(selectedHouseId);
      notify("ok", "Đã thêm phòng mới vào khu trọ");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi thêm phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleToggleRoomStatus(room: Room, nextStatus: RoomStatus) {
    setBusy(true);
    try {
      await changeRoomStatus(accessToken, room.id, nextStatus);
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Đã chuyển phòng ${room.code} sang ${ROOM_STATUS_LABEL[nextStatus].text}`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể đổi trạng thái phòng");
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
      await loadCoreData();
      notify("ok", "Đã tạo hồ sơ khách thuê (CCCD đã mã hóa AES-256-GCM)");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi tạo khách thuê");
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
      await loadHouseDetails(selectedHouseId);
      notify("ok", "Đã tạo hợp đồng nháp (DRAFT) — bấm Kích hoạt để bàn giao nhận phòng");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi tạo hợp đồng");
    } finally {
      setBusy(false);
    }
  }

  async function handleActivateContract(c: Contract) {
    setBusy(true);
    try {
      await activateContract(accessToken, c.id, {
        moveInAt: new Date(Date.now() - 3600_000).toISOString(),
        notes: "Bàn giao nhận phòng qua Homi",
      });
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Hợp đồng ${c.contractCode} đã ACTIVE, phòng chuyển Đang thuê & đã ghi sổ cọc`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi kích hoạt hợp đồng");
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
        reason: "Thanh lý hợp đồng và hoàn cọc qua Homi",
      });
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Đã thanh lý ${c.contractCode}, hoàn đủ tiền cọc và trả phòng về Trống`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi trả phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleViewDeposits(c: Contract) {
    try {
      const items = await listDeposits(accessToken, c.id);
      setSelectedDeposits({ contractCode: c.contractCode, items });
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi tải sổ cái cọc");
    }
  }

  async function handleRunFullMeterAiDemo(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId || !meterForm.roomId) {
      notify("err", "Vui lòng chọn phòng cần lắp đồng hồ & chốt số AI");
      return;
    }
    setBusy(true);
    try {
      // 1. Tải ảnh mẫu lên Media Module (tính SHA-256 ở Backend)
      const img = await uploadOriginalImage(
        accessToken,
        "image/jpeg",
        btoa("homi-meter-photo-" + Date.now())
      );
      // 2. Đăng ký đồng hồ & lắp vào phòng
      const meter = await registerMeter(accessToken, selectedHouseId, {
        meterType: "ELECTRICITY",
        serialNumber: meterForm.serialNumber.trim() + "-" + String(Date.now()).slice(-4),
      });
      const inst = await installMeter(accessToken, meterForm.roomId, {
        meterId: meter.id,
        initialReading: Number(meterForm.initialReading),
        initialPhotoImageId: img.id,
        installReason: "Lắp đặt đồng hồ điện qua Homi",
      });
      setActiveInstallationId(inst.id);
      // 3. Nộp ảnh chốt số kỳ này & chạy Vision AI Outbox
      const todayFirst = new Date().toISOString().slice(0, 7) + "-01";
      const reading = await submitReading(accessToken, {
        meterInstallationId: inst.id,
        billingPeriod: todayFirst,
        originalPhotoImageId: img.id,
      });
      const aiChecked = await processAiReading(accessToken, reading.id, {
        simulatedValue: Number(meterForm.simulatedAiValue),
        simulatedConfidence: Number(meterForm.simulatedAiConfidence),
      });
      setLatestReading(aiChecked);
      notify(
        "ok",
        `Vision AI hoàn tất: ${aiChecked.effectiveReadingValue} kWh (Độ tin cậy ${aiChecked.aiConfidence}) -> ${aiChecked.status}`
      );
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi quy trình chốt số Vision AI");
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
        manualOverrideReason: "Chủ trọ đã đối chiếu ảnh gốc rõ nét (Maker-Checker)",
      });
      setLatestReading(approved);
      notify("ok", "Đã duyệt chỉ số chính thức (APPROVED) và ghi nhận AuditLog!");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi duyệt chỉ số");
    } finally {
      setBusy(false);
    }
  }

  async function handleIssueInvoice(e: FormEvent) {
    e.preventDefault();
    const targetContract = contracts.find((c) => c.id === invoiceForm.contractId);
    if (!targetContract) {
      notify("err", "Vui lòng chọn hợp đồng đang hiệu lực");
      return;
    }
    setBusy(true);
    try {
      const now = new Date();
      const y = now.getFullYear();
      const m = String(now.getMonth() + 1).padStart(2, "0");
      const lastDay = new Date(y, now.getMonth() + 1, 0).getDate();
      const issued = await issueMonthlyInvoice(accessToken, {
        contractId: targetContract.id,
        billingPeriod: `${y}-${m}-01`,
        periodStart: `${y}-${m}-01`,
        periodEnd: `${y}-${m}-${String(lastDay).padStart(2, "0")}`,
        monthlyRent: targetContract.agreedMonthlyRent,
        utilityTotal: Number(invoiceForm.utilityTotal),
      });
      setInvoices((prev) => [issued, ...prev]);
      notify("ok", `Đã phát hành hóa đơn ${issued.invoiceNumber} (VietQR: ${issued.vietqrReference})`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi phát hành hóa đơn");
    } finally {
      setBusy(false);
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
      const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
      setCreditLedger(ledger);
      notify(
        "ok",
        res.overpaymentCredit
          ? `Đã gạch nợ (${res.invoice.paymentStatus})! Tiền chuyển dư +${formatVnd(res.overpaymentCredit.signedAmount)} đã vào Ví tiền thừa.`
          : `Đã ghi nhận thanh toán -> Trạng thái: ${res.invoice.paymentStatus}`
      );
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi ghi nhận thanh toán");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreditOrDebit(inv: Invoice, kind: "CREDIT" | "DEBIT") {
    setBusy(true);
    try {
      if (kind === "CREDIT") {
        await postCreditNote(accessToken, inv.id, {
          amount: 200000,
          reason: "Điều chỉnh giảm tiền nước qua Credit Note (giữ nguyên hóa đơn gốc)",
        });
        const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
        setCreditLedger(ledger);
        notify("ok", "Đã phát hành Credit Note -200.000 ₫ (tiền dư đã cộng vào Ví người thuê)");
      } else {
        await postDebitNote(accessToken, inv.id, {
          amount: 150000,
          reason: "Thu bổ sung phí dịch vụ qua Debit Note độc lập",
        });
        notify("ok", "Đã phát hành Debit Note độc lập +150.000 ₫ (không làm bẩn hóa đơn cũ)");
      }
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi phát hành chứng từ điều chỉnh");
    } finally {
      setBusy(false);
    }
  }

  async function handleQuickDispute(inv: Invoice) {
    setBusy(true);
    try {
      const d = await submitDispute(accessToken, inv.id, {
        isLateRequest: false,
        disputedComponent: "WATER",
        tenantReason: "Khách yêu cầu kiểm tra lại chỉ số nước tháng này",
      });
      notify("ok", `Đã mở khiếu nại (${d.disputeTier} / ${d.status})`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi gửi khiếu nại");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateMaintenance(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      const res = await createMaintenanceRequest(accessToken, maintForm);
      if (res.emergencySafetyNotice) {
        setEmergencyNotice(res.emergencySafetyNotice);
      }
      setMaintForm({ ...maintForm, title: "", description: "" });
      await loadHouseDetails(selectedHouseId);
      notify("ok", "Đã tiếp nhận yêu cầu sửa chữa & ghi nhật ký xử lý");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi gửi yêu cầu sửa chữa");
    } finally {
      setBusy(false);
    }
  }

  async function handleQuick5TierTariff() {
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
      await loadHouseDetails(selectedHouseId);
      notify("ok", "Đã tạo phiên bản biểu giá điện 5 bậc mới (tự động đóng phiên bản cũ)");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Lỗi tạo biểu giá điện");
    } finally {
      setBusy(false);
    }
  }

  const pageTitles: Record<NavPage, string> = {
    overview: "Tổng quan",
    rooms: "Phòng trọ",
    contracts: "Hợp đồng thuê & Sổ cọc",
    metering: "Ghi chỉ số & Vision AI",
    invoices: "Hóa đơn, VietQR & Ví tiền thừa",
    tenants: "Khách thuê",
    maintenance: "Sửa chữa - Bảo dưỡng",
    settings: "Cài đặt Tòa nhà & Biểu giá",
  };

  const quickNavItems: { page: NavPage; label: string; hint: string }[] = [
    { page: "overview", label: "Tổng quan", hint: "KPI & việc cần làm" },
    { page: "rooms", label: "Phòng trọ (Sơ đồ / Danh sách)", hint: "Quản lý trạng thái phòng" },
    { page: "contracts", label: "Hợp đồng thuê & Sổ cọc", hint: "Nhận phòng / Trả phòng" },
    { page: "metering", label: "Ghi điện nước & Vision AI", hint: "Tải ảnh SHA-256 & duyệt số" },
    { page: "invoices", label: "Hóa đơn & VietQR", hint: "Thanh toán, Credit Note, Ví thừa" },
    { page: "tenants", label: "Khách thuê", hint: "CCCD mã hóa AES-256-GCM" },
    { page: "maintenance", label: "Sửa chữa - Bảo dưỡng", hint: "Cảnh báo khẩn cấp EMERGENCY" },
    { page: "settings", label: "Tòa nhà & Biểu giá 5 bậc", hint: "Cấu hình khu trọ" },
  ];

  return (
    <div className="homi-app-shell">
      {/* ==================== SIDEBAR CHUẨN 5F ==================== */}
      <aside className={`homi-sidebar ${sidebarCollapsed ? "collapsed" : ""}`}>
        <div className="homi-sidebar-brand">
          <div className="homi-logo-badge solid">H</div>
          {!sidebarCollapsed && (
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 800, fontSize: "1.02rem" }}>Homi</div>
              <div style={{ fontSize: "0.76rem", color: "var(--text-muted)", overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                {currentHouse ? currentHouse.name : "Chưa có khu trọ"}
              </div>
            </div>
          )}
        </div>

        {!sidebarCollapsed && (
          <button type="button" className="homi-sidebar-search" onClick={() => setShowQuickSearch(true)}>
            <span>🔍 Tìm nhanh…</span>
            <kbd style={{ fontSize: "0.74rem", opacity: 0.7 }}>⌘K</kbd>
          </button>
        )}

        <nav style={{ flex: 1, paddingBottom: 16 }}>
          <button
            type="button"
            className={`homi-nav-item ${page === "overview" ? "active" : ""}`}
            onClick={() => setPage("overview")}
          >
            <span>📊 {!sidebarCollapsed && "Tổng quan"}</span>
          </button>

          {!sidebarCollapsed && <div className="homi-nav-group-label">Vận hành</div>}
          <button type="button" className={`homi-nav-item ${page === "rooms" ? "active" : ""}`} onClick={() => setPage("rooms")}>
            <span>🚪 {!sidebarCollapsed && "Phòng trọ"}</span>
            {!sidebarCollapsed && stats.available > 0 && <span className="homi-nav-badge neutral">{stats.available}</span>}
          </button>
          <button type="button" className={`homi-nav-item ${page === "contracts" ? "active" : ""}`} onClick={() => setPage("contracts")}>
            <span>📄 {!sidebarCollapsed && "Hợp đồng thuê"}</span>
            {!sidebarCollapsed && <span className="homi-nav-badge neutral">{stats.activeContracts}</span>}
          </button>
          <button type="button" className={`homi-nav-item ${page === "metering" ? "active" : ""}`} onClick={() => setPage("metering")}>
            <span>⚡ {!sidebarCollapsed && "Ghi chỉ số AI"}</span>
          </button>
          <button type="button" className={`homi-nav-item ${page === "invoices" ? "active" : ""}`} onClick={() => setPage("invoices")}>
            <span>🧾 {!sidebarCollapsed && "Hóa đơn & VietQR"}</span>
            {!sidebarCollapsed && invoices.filter((i) => i.paymentStatus !== "PAID").length > 0 && (
              <span className="homi-nav-badge">{invoices.filter((i) => i.paymentStatus !== "PAID").length}</span>
            )}
          </button>

          {!sidebarCollapsed && <div className="homi-nav-group-label">Khách &amp; Sự cố</div>}
          <button type="button" className={`homi-nav-item ${page === "tenants" ? "active" : ""}`} onClick={() => setPage("tenants")}>
            <span>👥 {!sidebarCollapsed && "Khách thuê"}</span>
          </button>
          <button type="button" className={`homi-nav-item ${page === "maintenance" ? "active" : ""}`} onClick={() => setPage("maintenance")}>
            <span>🛠️ {!sidebarCollapsed && "Sửa chữa - Bảo dưỡng"}</span>
            {!sidebarCollapsed && stats.emergencyCount > 0 && <span className="homi-nav-badge">{stats.emergencyCount}</span>}
          </button>

          {!simpleMode && (
            <>
              {!sidebarCollapsed && <div className="homi-nav-group-label">Cài đặt</div>}
              <button type="button" className={`homi-nav-item ${page === "settings" ? "active" : ""}`} onClick={() => setPage("settings")}>
                <span>⚙️ {!sidebarCollapsed && "Tòa nhà & Biểu giá"}</span>
              </button>
            </>
          )}
        </nav>

        <button
          type="button"
          className="homi-nav-item"
          style={{ borderTop: "1px solid var(--border)", borderRadius: 0, margin: 0, width: "100%", padding: "12px 16px" }}
          onClick={() => setSidebarCollapsed((c) => !c)}
        >
          <span>{sidebarCollapsed ? "➡️" : "⬅️ Thu gọn menu"}</span>
        </button>
      </aside>

      {/* ==================== CỘT CHÍNH + TOPBAR ==================== */}
      <div className="homi-main-column">
        <header className="homi-topbar">
          <div style={{ display: "flex", alignItems: "center", gap: 10, minWidth: 0 }}>
            <span style={{ color: "var(--text-muted)", fontSize: "0.86rem" }}>Homi /</span>
            <strong style={{ whiteSpace: "nowrap" }}>{pageTitles[page]}</strong>
            {user.isDemo && <span className="homi-pill blue">Phiên Demo Cô Lập</span>}
          </div>

          <div className="homi-topbar-right">
            {houses.length > 0 && (
              <select
                className="homi-select"
                style={{ width: "auto", padding: "6px 10px", fontSize: "0.85rem" }}
                value={selectedHouseId}
                onChange={(e) => setSelectedHouseId(e.target.value)}
              >
                {houses.map((h) => (
                  <option key={h.id} value={h.id}>
                    🏠 {h.name} ({h.code})
                  </option>
                ))}
              </select>
            )}

            <button
              type="button"
              className="homi-btn"
              onClick={() => {
                setShowNotifPopover((v) => !v);
                setShowUserMenu(false);
              }}
            >
              🔔 {stats.emergencyCount > 0 && <span className="homi-pill red">{stats.emergencyCount}</span>}
            </button>

            <button
              type="button"
              className="homi-btn"
              onClick={() => {
                setShowUserMenu((v) => !v);
                setShowNotifPopover(false);
              }}
            >
              👤 {user.loginIdentifier.split("@")[0]}
            </button>

            {showNotifPopover && (
              <div className="homi-popover">
                <strong style={{ display: "block", marginBottom: 8 }}>Thông báo hệ thống</strong>
                {stats.emergencyCount > 0 ? (
                  <div className="homi-alert-emergency" style={{ fontSize: "0.84rem" }}>
                    🚨 Có {stats.emergencyCount} sự cố KHẨN CẤP (EMERGENCY) đang chờ xử lý!
                  </div>
                ) : (
                  <p style={{ fontSize: "0.84rem", color: "var(--text-muted)", margin: 0 }}>
                    Không có sự cố khẩn cấp nào. Tất cả khu trọ đang ổn định.
                  </p>
                )}
              </div>
            )}

            {showUserMenu && (
              <div className="homi-popover">
                <div style={{ marginBottom: 10, paddingBottom: 10, borderBottom: "1px solid var(--border)" }}>
                  <strong>{user.loginIdentifier}</strong>
                  <div style={{ fontSize: "0.78rem", color: "var(--text-muted)" }}>Chủ nhà trọ · Homi SaaS</div>
                </div>

                <div style={{ marginBottom: 10 }}>
                  <div style={{ fontSize: "0.78rem", color: "var(--text-muted)", marginBottom: 6 }}>Giao diện</div>
                  <div style={{ display: "flex", gap: 6 }}>
                    <button type="button" className={`homi-btn ${theme === "light" ? "primary" : ""}`} onClick={() => setTheme("light")}>☀️ Sáng</button>
                    <button type="button" className={`homi-btn ${theme === "dark" ? "primary" : ""}`} onClick={() => setTheme("dark")}>🌙 Tối</button>
                  </div>
                </div>

                <div style={{ marginBottom: 10 }}>
                  <div style={{ fontSize: "0.78rem", color: "var(--text-muted)", marginBottom: 6 }}>Cỡ chữ</div>
                  <div style={{ display: "flex", gap: 6 }}>
                    {(["sm", "md", "lg"] as const).map((sz) => (
                      <button key={sz} type="button" className={`homi-btn ${fontSize === sz ? "primary" : ""}`} onClick={() => setFontSize(sz)}>
                        {sz === "sm" ? "Nhỏ" : sz === "md" ? "Vừa" : "Lớn"}
                      </button>
                    ))}
                  </div>
                </div>

                <div style={{ marginBottom: 10 }}>
                  <div style={{ fontSize: "0.78rem", color: "var(--text-muted)", marginBottom: 6 }}>8 Màu chủ đạo</div>
                  <div style={{ display: "flex", flexWrap: "wrap", gap: 6 }}>
                    {COLOR_PRESETS.map((c) => (
                      <button
                        key={c.hex}
                        type="button"
                        title={c.name}
                        onClick={() => setPrimaryColor(c.hex)}
                        style={{
                          width: 22,
                          height: 22,
                          borderRadius: "50%",
                          background: c.hex,
                          border: primaryColor === c.hex ? "2px solid var(--text-main)" : "1px solid transparent",
                          cursor: "pointer",
                        }}
                      />
                    ))}
                  </div>
                </div>

                <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: "0.85rem", marginBottom: 12, cursor: "pointer" }}>
                  <input type="checkbox" checked={simpleMode} onChange={(e) => setSimpleMode(e.target.checked)} />
                  Chế độ đơn giản (ẩn Cài đặt nâng cao)
                </label>

                <button type="button" className="homi-btn danger" style={{ width: "100%" }} onClick={onLogout}>
                  Đăng xuất
                </button>
              </div>
            )}
          </div>
        </header>

        <main className="homi-content">
          {toast && (
            <div
              className="homi-card"
              style={{
                marginBottom: 14,
                padding: "10px 14px",
                borderColor: toast.type === "err" ? "var(--red)" : "var(--green)",
                background: toast.type === "err" ? "var(--red-soft)" : "var(--green-soft)",
                fontWeight: 600,
              }}
            >
              {toast.type === "ok" ? "✅ " : "⚠️ "}
              {toast.text}
            </div>
          )}

          {emergencyNotice && (
            <div className="homi-alert-emergency">
              🚨 {emergencyNotice}
            </div>
          )}

          {/* ==================== TRANG 1: TỔNG QUAN ==================== */}
          {page === "overview" && (
            <div>
              <h2 style={{ margin: "0 0 12px" }}>Xin chào, Chủ trọ Homi 👋</h2>
              <div className="homi-quick-actions">
                <button type="button" className="homi-btn primary" onClick={() => setPage("metering")}>⚡ Ghi điện nước AI</button>
                <button type="button" className="homi-btn" onClick={() => setPage("invoices")}>🧾 Lập hóa đơn VietQR</button>
                <button type="button" className="homi-btn" onClick={() => setPage("tenants")}>👤 Thêm khách thuê</button>
                <button type="button" className="homi-btn" onClick={() => setPage("contracts")}>📄 Tạo hợp đồng</button>
              </div>

              <div className="homi-kpi-grid">
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Tỷ lệ lấp đầy</div>
                  <div className="homi-kpi-value tabular">{stats.occupancyPct}%</div>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)" }}>
                    {stats.occupied}/{stats.totalRooms} phòng đang thuê
                  </div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Phòng trống / Bảo trì</div>
                  <div className="homi-kpi-value tabular">{stats.available} / {stats.maintenance}</div>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)" }}>Sẵn sàng cho thuê ngay</div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Hợp đồng đang hiệu lực</div>
                  <div className="homi-kpi-value tabular">{stats.activeContracts}</div>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)" }}>{tenants.length} hồ sơ khách thuê</div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Sự cố khẩn cấp (EMERGENCY)</div>
                  <div className="homi-kpi-value tabular" style={{ color: stats.emergencyCount > 0 ? "var(--red)" : "var(--green)" }}>
                    {stats.emergencyCount}
                  </div>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)" }}>Ưu tiên xử lý an toàn điện</div>
                </div>
              </div>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <strong>Sơ đồ nhanh các phòng tại {currentHouse?.name ?? "khu trọ"}</strong>
                  <button type="button" className="homi-btn" onClick={() => setPage("rooms")}>Xem tất cả phòng →</button>
                </div>
                <div className="homi-room-grid">
                  {rooms.map((r) => (
                    <div key={r.id} className={`homi-room-card status-${r.status}`}>
                      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                        <strong>{r.code}</strong>
                        <span className={`homi-pill ${ROOM_STATUS_LABEL[r.status].pill}`}>
                          {ROOM_STATUS_LABEL[r.status].text}
                        </span>
                      </div>
                      <div style={{ fontSize: "0.84rem", color: "var(--text-muted)" }}>{r.floorLabel ?? "Tầng trệt"} · Tối đa {r.maxOccupants} người</div>
                      <div className="tabular" style={{ fontWeight: 700 }}>{formatVnd(r.baseMonthlyRent)} / tháng</div>
                    </div>
                  ))}
                  {rooms.length === 0 && (
                    <p style={{ color: "var(--text-muted)" }}>Chưa có phòng nào — sang mục Phòng trọ hoặc Cài đặt để tạo ngay.</p>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* ==================== TRANG 2: PHÒNG TRỌ (SƠ ĐỒ + DANH SÁCH) ==================== */}
          {page === "rooms" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-card">
                <div className="homi-toolbar">
                  <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
                    {(["ALL", "AVAILABLE", "OCCUPIED", "MAINTENANCE"] as const).map((st) => (
                      <button
                        key={st}
                        type="button"
                        className={`homi-btn ${roomFilter === st ? "primary" : ""}`}
                        onClick={() => setRoomFilter(st)}
                      >
                        {st === "ALL" ? `Tất cả (${rooms.length})` : ROOM_STATUS_LABEL[st].text}
                      </button>
                    ))}
                  </div>
                  <div style={{ display: "flex", gap: 8 }}>
                    <button type="button" className={`homi-btn ${roomViewMode === "grid" ? "primary" : ""}`} onClick={() => setRoomViewMode("grid")}>▦ Sơ đồ</button>
                    <button type="button" className={`homi-btn ${roomViewMode === "list" ? "primary" : ""}`} onClick={() => setRoomViewMode("list")}>☰ Danh sách</button>
                  </div>
                </div>

                {roomViewMode === "grid" ? (
                  <div className="homi-room-grid">
                    {filteredRooms.map((r) => (
                      <div key={r.id} className={`homi-room-card status-${r.status}`}>
                        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                          <strong style={{ fontSize: "1.05rem" }}>{r.code}</strong>
                          <span className={`homi-pill ${ROOM_STATUS_LABEL[r.status].pill}`}>{ROOM_STATUS_LABEL[r.status].text}</span>
                        </div>
                        <div style={{ fontSize: "0.84rem", color: "var(--text-muted)" }}>{r.floorLabel ?? "—"} · {r.maxOccupants} người</div>
                        <div className="tabular" style={{ fontWeight: 700 }}>{formatVnd(r.baseMonthlyRent)}</div>
                        <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                          {r.status === "AVAILABLE" && (
                            <button type="button" className="homi-btn" style={{ flex: 1, fontSize: "0.8rem" }} onClick={() => handleToggleRoomStatus(r, "MAINTENANCE")}>
                              🔧 Bảo trì
                            </button>
                          )}
                          {r.status === "MAINTENANCE" && (
                            <button type="button" className="homi-btn primary" style={{ flex: 1, fontSize: "0.8rem" }} onClick={() => handleToggleRoomStatus(r, "AVAILABLE")}>
                              ✓ Mở trống
                            </button>
                          )}
                          {r.status === "OCCUPIED" && (
                            <button type="button" className="homi-btn" style={{ flex: 1, fontSize: "0.8rem" }} onClick={() => setPage("contracts")}>
                              📄 Xem HĐ
                            </button>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="homi-table-wrap">
                    <table className="homi-table">
                      <thead>
                        <tr><th>Mã phòng</th><th>Tầng</th><th>Giá thuê</th><th>Tối đa</th><th>Trạng thái</th><th>Thao tác</th></tr>
                      </thead>
                      <tbody>
                        {filteredRooms.map((r) => (
                          <tr key={r.id}>
                            <td><strong>{r.code}</strong></td>
                            <td>{r.floorLabel ?? "—"}</td>
                            <td className="tabular">{formatVnd(r.baseMonthlyRent)}</td>
                            <td>{r.maxOccupants}</td>
                            <td><span className={`homi-pill ${ROOM_STATUS_LABEL[r.status].pill}`}>{ROOM_STATUS_LABEL[r.status].text}</span></td>
                            <td>
                              {r.status !== "OCCUPIED" ? (
                                <button
                                  type="button"
                                  className="homi-btn"
                                  onClick={() => handleToggleRoomStatus(r, r.status === "AVAILABLE" ? "MAINTENANCE" : "AVAILABLE")}
                                >
                                  Đổi sang {r.status === "AVAILABLE" ? "Bảo trì" : "Trống"}
                                </button>
                              ) : (
                                <span style={{ fontSize: "0.8rem", color: "var(--text-muted)" }}>Khóa theo HĐ</span>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>

              <form className="homi-card" onSubmit={handleCreateRoom}>
                <h3 style={{ marginTop: 0 }}>+ Thêm phòng mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))", gap: 12 }}>
                  <div className="homi-field"><label>Mã phòng *</label><input className="homi-input" required placeholder="P103" value={roomForm.code} onChange={(e) => setRoomForm({ ...roomForm, code: e.target.value })} /></div>
                  <div className="homi-field"><label>Tầng</label><input className="homi-input" value={roomForm.floorLabel} onChange={(e) => setRoomForm({ ...roomForm, floorLabel: e.target.value })} /></div>
                  <div className="homi-field"><label>Giá thuê (VND) *</label><input className="homi-input" type="number" required value={roomForm.baseMonthlyRent} onChange={(e) => setRoomForm({ ...roomForm, baseMonthlyRent: e.target.value })} /></div>
                  <div className="homi-field"><label>Số người tối đa</label><input className="homi-input" type="number" min={1} max={10} value={roomForm.maxOccupants} onChange={(e) => setRoomForm({ ...roomForm, maxOccupants: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Lưu phòng mới</button>
              </form>
            </div>
          )}

          {/* ==================== TRANG 3: HỢP ĐỒNG & SỔ CỌC ==================== */}
          {page === "contracts" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Hợp đồng thuê</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead>
                      <tr><th>Mã HĐ</th><th>Thời hạn</th><th>Giá thuê</th><th>Cọc đang giữ</th><th>Trạng thái</th><th>Thao tác</th></tr>
                    </thead>
                    <tbody>
                      {contracts.map((c) => (
                        <tr key={c.id}>
                          <td><strong>{c.contractCode}</strong></td>
                          <td className="tabular">{c.startDate} → {c.endDate}</td>
                          <td className="tabular">{formatVnd(c.agreedMonthlyRent)}</td>
                          <td className="tabular">{formatVnd(c.cachedDepositHeld)}</td>
                          <td><span className={`homi-pill ${c.status === "ACTIVE" ? "green" : c.status === "DRAFT" ? "blue" : "gray"}`}>{c.status}</span></td>
                          <td style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                            {c.status === "DRAFT" && (
                              <button type="button" className="homi-btn primary" disabled={busy} onClick={() => handleActivateContract(c)}>✓ Nhận phòng (Move-in)</button>
                            )}
                            {c.status === "ACTIVE" && (
                              <button type="button" className="homi-btn danger" disabled={busy} onClick={() => handleMoveOut(c)}>Trả phòng (Move-out)</button>
                            )}
                            <button type="button" className="homi-btn" onClick={() => handleViewDeposits(c)}>📒 Sổ cọc</button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              <form className="homi-card" onSubmit={handleCreateContract}>
                <h3 style={{ marginTop: 0 }}>+ Tạo Hợp đồng mới (DRAFT)</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Chọn phòng trống *</label>
                    <select className="homi-select" required value={contractForm.roomId} onChange={(e) => setContractForm({ ...contractForm, roomId: e.target.value })}>
                      <option value="">-- Chọn phòng --</option>
                      {rooms.filter((r) => r.status === "AVAILABLE").map((r) => (
                        <option key={r.id} value={r.id}>{r.code} ({formatVnd(r.baseMonthlyRent)})</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field">
                    <label>Chọn khách thuê *</label>
                    <select className="homi-select" required value={contractForm.tenantAccountId} onChange={(e) => setContractForm({ ...contractForm, tenantAccountId: e.target.value })}>
                      <option value="">-- Chọn khách thuê --</option>
                      {tenants.map((t) => (
                        <option key={t.tenantAccountId} value={t.tenantAccountId}>{t.fullName} ({t.phone ?? "Không SĐT"})</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field"><label>Ngày bắt đầu</label><input className="homi-input" type="date" value={contractForm.startDate} onChange={(e) => setContractForm({ ...contractForm, startDate: e.target.value })} /></div>
                  <div className="homi-field"><label>Ngày kết thúc</label><input className="homi-input" type="date" value={contractForm.endDate} onChange={(e) => setContractForm({ ...contractForm, endDate: e.target.value })} /></div>
                  <div className="homi-field"><label>Giá thuê (VND)</label><input className="homi-input" type="number" value={contractForm.agreedMonthlyRent} onChange={(e) => setContractForm({ ...contractForm, agreedMonthlyRent: e.target.value })} /></div>
                  <div className="homi-field"><label>Tiền cọc (VND)</label><input className="homi-input" type="number" value={contractForm.agreedDepositAmount} onChange={(e) => setContractForm({ ...contractForm, agreedDepositAmount: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Tạo hợp đồng nháp</button>
              </form>
            </div>
          )}

          {/* ==================== TRANG 4: GHI CHỈ SỐ & VISION AI ==================== */}
          {page === "metering" && (
            <div style={{ display: "grid", gap: 16 }}>
              <form className="homi-card" onSubmit={handleRunFullMeterAiDemo}>
                <h3 style={{ marginTop: 0 }}>⚡ Chốt ảnh đồng hồ &amp; Chạy Vision AI Outbox</h3>
                <p style={{ color: "var(--text-muted)", marginTop: 0 }}>
                  Ảnh gốc được tính mã băm <code>SHA-256</code> ở Backend. Nếu độ tin cậy AI <strong>&lt; 0.95</strong>, hệ thống tự đẩy sang <strong>PENDING_REVIEW</strong> để Chủ trọ duyệt Maker–Checker.
                </p>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(190px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Chọn phòng *</label>
                    <select className="homi-select" required value={meterForm.roomId} onChange={(e) => setMeterForm({ ...meterForm, roomId: e.target.value })}>
                      <option value="">-- Chọn phòng --</option>
                      {rooms.map((r) => <option key={r.id} value={r.id}>{r.code}</option>)}
                    </select>
                  </div>
                  <div className="homi-field"><label>Số seri đồng hồ</label><input className="homi-input" value={meterForm.serialNumber} onChange={(e) => setMeterForm({ ...meterForm, serialNumber: e.target.value })} /></div>
                  <div className="homi-field"><label>Chỉ số cũ (kWh)</label><input className="homi-input" type="number" value={meterForm.initialReading} onChange={(e) => setMeterForm({ ...meterForm, initialReading: e.target.value })} /></div>
                  <div className="homi-field"><label>Chỉ số AI đọc (kWh)</label><input className="homi-input" type="number" value={meterForm.simulatedAiValue} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiValue: e.target.value })} /></div>
                  <div className="homi-field"><label>Độ tin cậy AI (0–1)</label><input className="homi-input" type="number" step="0.01" min="0" max="1" value={meterForm.simulatedAiConfidence} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiConfidence: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>📸 Tải ảnh SHA-256 &amp; Chạy Vision AI</button>
              </form>

              {latestReading && (
                <div className="homi-card">
                  <div className="homi-toolbar">
                    <strong>Kết quả kiểm tra Vision AI (Installation: {activeInstallationId.slice(0, 8)})</strong>
                    <span className={`homi-pill ${latestReading.status === "APPROVED" ? "green" : latestReading.status === "PENDING_REVIEW" ? "amber" : "blue"}`}>
                      {latestReading.status}
                    </span>
                  </div>
                  <p className="tabular">
                    Chỉ số cũ: <strong>{latestReading.previousReadingSnapshot}</strong> → AI đọc: <strong>{latestReading.effectiveReadingValue}</strong> (Độ tin cậy: <strong>{latestReading.aiConfidence}</strong>) · Cờ bất thường: <code>{latestReading.anomalyFlags}</code>
                  </p>
                  {latestReading.status !== "APPROVED" && (
                    <button type="button" className="homi-btn primary" disabled={busy} onClick={handleApproveReading}>
                      ✓ Xác nhận duyệt tay (Maker–Checker APPROVED)
                    </button>
                  )}
                </div>
              )}
            </div>
          )}

          {/* ==================== TRANG 5: HÓA ĐƠN, VIETQR & VÍ TIỀN THỪA ==================== */}
          {page === "invoices" && (
            <div style={{ display: "grid", gap: 16 }}>
              <form className="homi-card" onSubmit={handleIssueInvoice}>
                <h3 style={{ marginTop: 0 }}>+ Phát hành Hóa đơn tháng (Khóa Snapshot &amp; Sinh mã VietQR)</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Chọn Hợp đồng đang hiệu lực *</label>
                    <select className="homi-select" required value={invoiceForm.contractId} onChange={(e) => setInvoiceForm({ ...invoiceForm, contractId: e.target.value })}>
                      <option value="">-- Chọn hợp đồng ACTIVE --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>{c.contractCode} ({formatVnd(c.agreedMonthlyRent)})</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field"><label>Tổng tiền điện nước (VND)</label><input className="homi-input" type="number" value={invoiceForm.utilityTotal} onChange={(e) => setInvoiceForm({ ...invoiceForm, utilityTotal: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Phát hành hóa đơn &amp; Tạo VietQR</button>
              </form>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <h3 style={{ margin: 0 }}>Danh sách Hóa đơn &amp; Ghi nhận Thanh toán</h3>
                  <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                    <span style={{ fontSize: "0.84rem", color: "var(--text-muted)" }}>Số tiền thu (VND):</span>
                    <input className="homi-input tabular" style={{ width: 140 }} type="number" value={paymentAmount} onChange={(e) => setPaymentAmount(e.target.value)} />
                  </div>
                </div>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead>
                      <tr><th>Số HĐ</th><th>Mã VietQR</th><th>Tổng tiền</th><th>Đã thu</th><th>Thanh toán</th><th>Thao tác tài chính</th></tr>
                    </thead>
                    <tbody>
                      {invoices.map((inv) => (
                        <tr key={inv.id}>
                          <td><strong>{inv.invoiceNumber}</strong></td>
                          <td><code>{inv.vietqrReference ?? "—"}</code></td>
                          <td className="tabular">{formatVnd(inv.originalGrossTotal)}</td>
                          <td className="tabular">{formatVnd(inv.cashAllocated + inv.creditApplied)}</td>
                          <td><span className={`homi-pill ${inv.paymentStatus === "PAID" ? "green" : inv.paymentStatus === "PARTIALLY_PAID" ? "amber" : "red"}`}>{inv.paymentStatus}</span></td>
                          <td style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                            <button type="button" className="homi-btn primary" disabled={busy} onClick={() => handleRecordPayment(inv)}>💳 Ghi nhận thu tiền</button>
                            <button type="button" className="homi-btn" disabled={busy} onClick={() => handleCreditOrDebit(inv, "CREDIT")}>Credit Note</button>
                            <button type="button" className="homi-btn" disabled={busy} onClick={() => handleCreditOrDebit(inv, "DEBIT")}>Debit Note</button>
                            <button type="button" className="homi-btn" disabled={busy} onClick={() => handleQuickDispute(inv)}>Khiếu nại</button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              {creditLedger.length > 0 && (
                <div className="homi-card">
                  <h3 style={{ marginTop: 0 }}>💰 Sổ cái Ví tiền thừa Người thuê (CreditLedger)</h3>
                  <div className="homi-table-wrap">
                    <table className="homi-table">
                      <thead><tr><th>Loại giao dịch</th><th>Biến động</th><th>Số dư sau giao dịch</th></tr></thead>
                      <tbody>
                        {creditLedger.map((e) => (
                          <tr key={e.id}>
                            <td><code>{e.entryType}</code></td>
                            <td className="tabular" style={{ color: "var(--green)", fontWeight: 700 }}>+{formatVnd(e.signedAmount)}</td>
                            <td className="tabular"><strong>{formatVnd(e.balanceAfter)}</strong></td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          )}

          {/* ==================== TRANG 6: KHÁCH THUÊ ==================== */}
          {page === "tenants" && (
            <div style={{ display: "grid", gap: 16 }}>
              <form className="homi-card" onSubmit={handleCreateTenant}>
                <h3 style={{ marginTop: 0 }}>+ Thêm Khách thuê mới (Mã hóa CCCD AES-256-GCM)</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field"><label>Họ và tên *</label><input className="homi-input" required placeholder="Trần Thị Minh" value={tenantForm.fullName} onChange={(e) => setTenantForm({ ...tenantForm, fullName: e.target.value })} /></div>
                  <div className="homi-field"><label>Số điện thoại</label><input className="homi-input" placeholder="0912345678" value={tenantForm.phone} onChange={(e) => setTenantForm({ ...tenantForm, phone: e.target.value })} /></div>
                  <div className="homi-field"><label>Số CCCD (Mã hóa tự động)</label><input className="homi-input" placeholder="048200012345" value={tenantForm.nationalId} onChange={(e) => setTenantForm({ ...tenantForm, nationalId: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Lưu hồ sơ khách thuê</button>
              </form>

              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Khách thuê ({tenants.length})</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Họ tên</th><th>Số điện thoại</th><th>Ví tiền thừa (Credit)</th></tr></thead>
                    <tbody>
                      {tenants.map((t) => (
                        <tr key={t.tenantId}>
                          <td><strong>{t.fullName}</strong></td>
                          <td>{t.phone ?? "—"}</td>
                          <td className="tabular" style={{ fontWeight: 700, color: t.cachedCreditBalance > 0 ? "var(--green)" : "var(--text-muted)" }}>
                            {formatVnd(t.cachedCreditBalance)}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          )}

          {/* ==================== TRANG 7: SỬA CHỮA - BẢO DƯỠNG ==================== */}
          {page === "maintenance" && (
            <div style={{ display: "grid", gap: 16 }}>
              <form className="homi-card" onSubmit={handleCreateMaintenance}>
                <h3 style={{ marginTop: 0 }}>🛠️ Gửi Yêu cầu Sửa chữa / Sự cố Khẩn cấp</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Hợp đồng liên quan *</label>
                    <select className="homi-select" required value={maintForm.contractId} onChange={(e) => setMaintForm({ ...maintForm, contractId: e.target.value })}>
                      <option value="">-- Chọn hợp đồng ACTIVE --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>{c.contractCode}</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field">
                    <label>Hạng mục</label>
                    <select className="homi-select" value={maintForm.category} onChange={(e) => setMaintForm({ ...maintForm, category: e.target.value as typeof maintForm.category })}>
                      <option value="ELECTRICAL">Điện (Chập/Rò điện)</option>
                      <option value="PLUMBING">Nước / Ống xả</option>
                      <option value="APPLIANCE">Thiết bị (Điều hòa, nóng lạnh)</option>
                      <option value="STRUCTURAL">Cửa / Khóa / Trần</option>
                      <option value="OTHER">Khác</option>
                    </select>
                  </div>
                  <div className="homi-field">
                    <label>Mức ưu tiên</label>
                    <select className="homi-select" value={maintForm.reportedPriority} onChange={(e) => setMaintForm({ ...maintForm, reportedPriority: e.target.value as typeof maintForm.reportedPriority })}>
                      <option value="EMERGENCY">🚨 KHẨN CẤP (EMERGENCY)</option>
                      <option value="URGENT">Gấp (URGENT)</option>
                      <option value="NORMAL">Bình thường (NORMAL)</option>
                      <option value="LOW">Thấp (LOW)</option>
                    </select>
                  </div>
                  <div className="homi-field"><label>Tiêu đề sự cố *</label><input className="homi-input" required placeholder="Ổ cắm điện có tia lửa" value={maintForm.title} onChange={(e) => setMaintForm({ ...maintForm, title: e.target.value })} /></div>
                </div>
                <div className="homi-field"><label>Mô tả chi tiết *</label><textarea className="homi-textarea" rows={2} required placeholder="Mô tả tình trạng sự cố..." value={maintForm.description} onChange={(e) => setMaintForm({ ...maintForm, description: e.target.value })} /></div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Gửi yêu cầu sửa chữa</button>
              </form>

              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Phiếu sửa chữa ({maintenanceList.length})</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Tiêu đề</th><th>Hạng mục</th><th>Ưu tiên</th><th>Trạng thái</th><th>Chuyển bước</th></tr></thead>
                    <tbody>
                      {maintenanceList.map((m) => (
                        <tr key={m.id}>
                          <td><strong>{m.title}</strong><div style={{ fontSize: "0.8rem", color: "var(--text-muted)" }}>{m.description}</div></td>
                          <td>{m.category}</td>
                          <td><span className={`homi-pill ${m.reportedPriority === "EMERGENCY" ? "red" : "amber"}`}>{m.reportedPriority}</span></td>
                          <td><span className="homi-pill blue">{m.status}</span></td>
                          <td>
                            {m.status === "SUBMITTED" && (
                              <button type="button" className="homi-btn" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "ACKNOWLEDGED" }); await loadHouseDetails(selectedHouseId); }}>Tiếp nhận</button>
                            )}
                            {m.status === "ACKNOWLEDGED" && (
                              <button type="button" className="homi-btn" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "IN_PROGRESS" }); await loadHouseDetails(selectedHouseId); }}>Đang sửa</button>
                            )}
                            {m.status === "IN_PROGRESS" && (
                              <button type="button" className="homi-btn primary" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "RESOLVED" }); await loadHouseDetails(selectedHouseId); }}>Hoàn thành</button>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          )}

          {/* ==================== TRANG 8: CÀI ĐẶT TÒA NHÀ & BIỂU GIÁ ==================== */}
          {page === "settings" && (
            <div style={{ display: "grid", gap: 16 }}>
              <form className="homi-card" onSubmit={handleCreateHouse}>
                <h3 style={{ marginTop: 0 }}>🏢 Thêm Khu nhà trọ mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field"><label>Mã khu trọ *</label><input className="homi-input" required placeholder="HOMI-02" value={houseForm.code} onChange={(e) => setHouseForm({ ...houseForm, code: e.target.value })} /></div>
                  <div className="homi-field"><label>Tên khu trọ *</label><input className="homi-input" required placeholder="Nhà trọ Homi Hải Châu" value={houseForm.name} onChange={(e) => setHouseForm({ ...houseForm, name: e.target.value })} /></div>
                  <div className="homi-field"><label>Địa chỉ *</label><input className="homi-input" required placeholder="45 Lê Duẩn, Đà Nẵng" value={houseForm.addressLine} onChange={(e) => setHouseForm({ ...houseForm, addressLine: e.target.value })} /></div>
                  <div className="homi-field"><label>SĐT khẩn cấp</label><input className="homi-input" placeholder="0905111222" value={houseForm.emergencyContactPhone} onChange={(e) => setHouseForm({ ...houseForm, emergencyContactPhone: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Tạo khu nhà trọ</button>
              </form>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <h3 style={{ margin: 0 }}>⚡ Biểu giá Điện / Nước có phiên bản (v1 → v2)</h3>
                  <button type="button" className="homi-btn primary" disabled={busy} onClick={handleQuick5TierTariff}>+ Tạo biểu giá điện 5 bậc chuẩn luật</button>
                </div>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Loại</th><th>Phiên bản</th><th>Phương pháp tính</th><th>Hiệu lực từ</th><th>Kết thúc</th></tr></thead>
                    <tbody>
                      {tariffs.map((t) => (
                        <tr key={t.id}>
                          <td><strong>{t.utilityType}</strong></td>
                          <td><span className="homi-pill blue">v{t.versionNo}</span></td>
                          <td>{t.pricingMethod}</td>
                          <td className="tabular">{t.effectiveFrom}</td>
                          <td className="tabular">{t.effectiveTo ?? "Đang áp dụng"}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          )}
        </main>
      </div>

      {/* ==================== MODAL TÌM NHANH ⌘K ==================== */}
      {showQuickSearch && (
        <div className="homi-modal-backdrop" onClick={() => setShowQuickSearch(false)}>
          <div className="homi-modal" onClick={(e) => e.stopPropagation()}>
            <input
              autoFocus
              className="homi-input"
              placeholder="Gõ tên trang hoặc thao tác (vd: phòng, hóa đơn, AI)..."
              value={quickQuery}
              onChange={(e) => setQuickQuery(e.target.value)}
            />
            <div style={{ display: "grid", gap: 6, marginTop: 12 }}>
              {quickNavItems
                .filter((item) => item.label.toLowerCase().includes(quickQuery.toLowerCase()))
                .map((item) => (
                  <button
                    key={item.page}
                    type="button"
                    className="homi-nav-item"
                    style={{ margin: 0, width: "100%" }}
                    onClick={() => {
                      setPage(item.page);
                      setShowQuickSearch(false);
                      setQuickQuery("");
                    }}
                  >
                    <span><strong>{item.label}</strong></span>
                    <span style={{ fontSize: "0.8rem", color: "var(--text-muted)" }}>{item.hint}</span>
                  </button>
                ))}
            </div>
          </div>
        </div>
      )}

      {/* ==================== MODAL SỔ CÁI TIỀN CỌC ==================== */}
      {selectedDeposits && (
        <div className="homi-modal-backdrop" onClick={() => setSelectedDeposits(null)}>
          <div className="homi-modal" onClick={(e) => e.stopPropagation()}>
            <div className="homi-toolbar">
              <h3 style={{ margin: 0 }}>📒 Sổ cái Tiền cọc — {selectedDeposits.contractCode}</h3>
              <button type="button" className="homi-btn" onClick={() => setSelectedDeposits(null)}>Đóng</button>
            </div>
            <div className="homi-table-wrap">
              <table className="homi-table">
                <thead><tr><th>Loại</th><th>Biến động</th><th>Số dư sau</th><th>Mô tả</th></tr></thead>
                <tbody>
                  {selectedDeposits.items.map((d) => (
                    <tr key={d.id}>
                      <td><code>{d.txType}</code></td>
                      <td className="tabular" style={{ fontWeight: 700, color: d.signedAmount >= 0 ? "var(--green)" : "var(--red)" }}>
                        {d.signedAmount >= 0 ? "+" : ""}{formatVnd(d.signedAmount)}
                      </td>
                      <td className="tabular">{formatVnd(d.balanceAfter)}</td>
                      <td>{d.description}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* ==================== MOBILE BOTTOM BAR 5 TAB GIỐNG 5F ==================== */}
      <nav className="homi-mobile-nav">
        <button type="button" className={page === "rooms" ? "active" : ""} onClick={() => setPage("rooms")}>🚪<span>Phòng</span></button>
        <button type="button" className={page === "metering" ? "active" : ""} onClick={() => setPage("metering")}>⚡<span>Ghi số</span></button>
        <button type="button" className={page === "overview" ? "active" : ""} onClick={() => setPage("overview")}>📊<span>Tổng quan</span></button>
        <button type="button" className={page === "invoices" ? "active" : ""} onClick={() => setPage("invoices")}>🧾<span>Hóa đơn</span></button>
        <button type="button" className={page === "maintenance" ? "active" : ""} onClick={() => setPage("maintenance")}>🛠️<span>Sửa chữa</span></button>
      </nav>
    </div>
  );
}
