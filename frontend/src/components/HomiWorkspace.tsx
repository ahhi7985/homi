import { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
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
  { name: "Xanh dương", hex: "#2563eb" },
  { name: "Xanh ngọc", hex: "#0f766e" },
  { name: "Xanh lá", hex: "#15803d" },
  { name: "Xanh chàm", hex: "#4f46e5" },
  { name: "Tím", hex: "#7c3aed" },
  { name: "Cam", hex: "#d97706" },
  { name: "Đỏ", hex: "#dc2626" },
  { name: "Đen", hex: "#18181b" },
];

const formatVnd = (val: number) =>
  new Intl.NumberFormat("vi-VN").format(Math.round(val)) + " ₫";

// Chuyển toàn bộ trạng thái hệ thống sang tiếng Việt tự nhiên, dễ hiểu cho chủ trọ
const ROOM_STATUS_VI: Record<RoomStatus, { text: string; pill: string }> = {
  AVAILABLE: { text: "Phòng trống", pill: "gray" },
  OCCUPIED: { text: "Đang thuê", pill: "green" },
  MAINTENANCE: { text: "Đang sửa", pill: "amber" },
};

const CONTRACT_STATUS_VI: Record<ContractStatus, { text: string; pill: string }> = {
  DRAFT: { text: "Bản nháp", pill: "blue" },
  ACTIVE: { text: "Đang hiệu lực", pill: "green" },
  ENDED: { text: "Đã kết thúc", pill: "gray" },
  TERMINATED: { text: "Đã chấm dứt", pill: "gray" },
};

const PAYMENT_STATUS_VI: Record<string, { text: string; pill: string }> = {
  PAID: { text: "Đã đóng đủ", pill: "green" },
  PARTIALLY_PAID: { text: "Đóng một phần", pill: "amber" },
  UNPAID: { text: "Chưa đóng", pill: "red" },
};

const READING_STATUS_VI: Record<string, { text: string; pill: string }> = {
  SUBMITTED: { text: "Vừa gửi ảnh", pill: "gray" },
  AI_VERIFIED: { text: "AI đọc rõ nét", pill: "blue" },
  PENDING_REVIEW: { text: "Cần kiểm tra lại", pill: "amber" },
  APPROVED: { text: "Đã chốt số", pill: "green" },
};

const MAINT_CATEGORY_VI: Record<string, string> = {
  ELECTRICAL: "Điện",
  PLUMBING: "Nước",
  APPLIANCE: "Thiết bị",
  STRUCTURAL: "Cửa / Tường",
  OTHER: "Khác",
};

const MAINT_PRIORITY_VI: Record<string, { text: string; pill: string }> = {
  EMERGENCY: { text: "Khẩn cấp", pill: "red" },
  URGENT: { text: "Gấp", pill: "amber" },
  NORMAL: { text: "Bình thường", pill: "blue" },
  LOW: { text: "Thấp", pill: "gray" },
};

const MAINT_STATUS_VI: Record<MaintenanceStatus, string> = {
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

const DEPOSIT_TYPE_VI: Record<string, string> = {
  INITIAL_COLLECTION: "Thu tiền cọc",
  ADDITIONAL_COLLECTION: "Thu thêm cọc",
  DEDUCTION_DAMAGE: "Khấu trừ hư hại",
  DEDUCTION_UNPAID_INVOICE: "Trừ nợ hóa đơn",
  REFUND_TO_TENANT: "Hoàn cọc cho khách",
};

const CREDIT_TYPE_VI: Record<string, string> = {
  PAYMENT_OVERPAYMENT_CREDIT: "Tiền đóng dư",
  INVOICE_ADJUSTMENT_CREDIT: "Hoàn giảm hóa đơn",
  CREDIT_APPLIED_TO_INVOICE: "Trừ vào hóa đơn sau",
  CREDIT_REFUND: "Hoàn tiền cho khách",
};

const TARIFF_METHOD_VI: Record<string, string> = {
  REGULATED_RENTAL_ELECTRICITY: "Điện bậc thang theo quy định",
  PROGRESSIVE_TIERED: "Lũy tiến theo bậc",
  FLAT: "Đồng giá",
  WATER_FLAT: "Nước đồng giá",
  WATER_TIERED: "Nước theo bậc",
};

/**
 * Giao diện làm việc chính của Homi:
 * - Chữ to rõ, tương phản cao, 100% tiếng Việt đời thường, lược bỏ toàn bộ thuật ngữ kỹ thuật/học thuật.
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

  const [showQuickSearch, setShowQuickSearch] = useState(false);
  const [quickQuery, setQuickQuery] = useState("");
  const [showNotifPopover, setShowNotifPopover] = useState(false);
  const [showUserMenu, setShowUserMenu] = useState(false);

  const [houses, setHouses] = useState<BoardingHouse[]>([]);
  const [selectedHouseId, setSelectedHouseId] = useState<string>(initialHouseId ?? "");
  const [rooms, setRooms] = useState<Room[]>([]);
  const [tariffs, setTariffs] = useState<UtilityTariff[]>([]);
  const [tenants, setTenants] = useState<TenantAccountView[]>([]);
  const [contracts, setContracts] = useState<Contract[]>([]);
  const [maintenanceList, setMaintenanceList] = useState<MaintenanceRequest[]>([]);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [latestReading, setLatestReading] = useState<MeterReading | null>(null);
  const [creditLedger, setCreditLedger] = useState<CreditLedgerEntry[]>([]);
  const [selectedDeposits, setSelectedDeposits] = useState<{ contractCode: string; items: DepositTransaction[] } | null>(null);

  const [roomViewMode, setRoomViewMode] = useState<"grid" | "list">("grid");
  const [roomFilter, setRoomFilter] = useState<RoomStatus | "ALL">("ALL");
  const [toast, setToast] = useState<{ type: "ok" | "err"; text: string } | null>(null);
  const [emergencyNotice, setEmergencyNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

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

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
    document.documentElement.setAttribute("data-font", fontSize);
    document.documentElement.style.setProperty("--primary", primaryColor);
    document.documentElement.style.setProperty("--primary-hover", primaryColor);
  }, [theme, fontSize, primaryColor]);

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
      notify("err", err instanceof Error ? err.message : "Không tải được danh sách khu trọ");
    }
  }, [accessToken, selectedHouseId]);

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
        notify("err", err instanceof Error ? err.message : "Không tải được dữ liệu khu trọ");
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
      notify("err", err instanceof Error ? err.message : "Không tạo được khu trọ");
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
      notify("ok", "Đã thêm phòng mới");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thêm được phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleToggleRoomStatus(room: Room, nextStatus: RoomStatus) {
    setBusy(true);
    try {
      await changeRoomStatus(accessToken, room.id, nextStatus);
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Phòng ${room.code} đã chuyển sang ${ROOM_STATUS_VI[nextStatus].text}`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không đổi được trạng thái phòng");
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
      notify("ok", "Đã lưu thông tin khách thuê");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không lưu được khách thuê");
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
      notify("ok", "Đã tạo hợp đồng nháp — bấm Nhận phòng để bắt đầu cho thuê");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không tạo được hợp đồng");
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
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Đã bàn giao nhận phòng cho hợp đồng ${c.contractCode}`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể kích hoạt hợp đồng");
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
        reason: "Thanh lý hợp đồng và hoàn cọc",
      });
      await loadHouseDetails(selectedHouseId);
      notify("ok", `Đã trả phòng & hoàn đủ cọc cho hợp đồng ${c.contractCode}`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể trả phòng");
    } finally {
      setBusy(false);
    }
  }

  async function handleViewDeposits(c: Contract) {
    try {
      const items = await listDeposits(accessToken, c.id);
      setSelectedDeposits({ contractCode: c.contractCode, items });
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không tải được lịch sử tiền cọc");
    }
  }

  async function handleRunFullMeterAiDemo(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId || !meterForm.roomId) {
      notify("err", "Vui lòng chọn phòng cần ghi điện");
      return;
    }
    setBusy(true);
    try {
      const img = await uploadOriginalImage(
        accessToken,
        "image/jpeg",
        btoa("homi-meter-photo-" + Date.now())
      );
      const meter = await registerMeter(accessToken, selectedHouseId, {
        meterType: "ELECTRICITY",
        serialNumber: meterForm.serialNumber.trim() + "-" + String(Date.now()).slice(-4),
      });
      const inst = await installMeter(accessToken, meterForm.roomId, {
        meterId: meter.id,
        initialReading: Number(meterForm.initialReading),
        initialPhotoImageId: img.id,
        installReason: "Gắn đồng hồ điện",
      });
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
      const statusText = READING_STATUS_VI[aiChecked.status]?.text ?? aiChecked.status;
      notify("ok", `AI đã đọc xong: ${aiChecked.effectiveReadingValue} kWh (${statusText})`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể ghi chỉ số điện");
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
        manualOverrideReason: "Chủ trọ đã kiểm tra ảnh đồng hồ",
      });
      setLatestReading(approved);
      notify("ok", "Đã chốt chỉ số điện thành công!");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể chốt chỉ số");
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
      notify("ok", `Đã lập hóa đơn ${issued.invoiceNumber} kèm mã chuyển khoản ${issued.vietqrReference}`);
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể lập hóa đơn");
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
          ? `Đã thu tiền! Phần dư +${formatVnd(res.overpaymentCredit.signedAmount)} được tự động giữ vào Ví tiền thừa của khách.`
          : `Đã ghi nhận thu tiền (${PAYMENT_STATUS_VI[res.invoice.paymentStatus]?.text ?? res.invoice.paymentStatus})`
      );
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không ghi nhận được thanh toán");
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
          reason: "Giảm tiền nước cho khách",
        });
        const ledger = await listCreditLedger(accessToken, inv.tenantAccountId);
        setCreditLedger(ledger);
        notify("ok", "Đã giảm 200.000 ₫ — tiền dư đã tự động cộng vào Ví của khách");
      } else {
        await postDebitNote(accessToken, inv.id, {
          amount: 150000,
          reason: "Thu thêm phí dịch vụ phát sinh",
        });
        notify("ok", "Đã tạo khoản thu thêm 150.000 ₫ riêng biệt");
      }
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không thể điều chỉnh hóa đơn");
    } finally {
      setBusy(false);
    }
  }

  async function handleQuickDispute(inv: Invoice) {
    setBusy(true);
    try {
      await submitDispute(accessToken, inv.id, {
        isLateRequest: false,
        disputedComponent: "WATER",
        tenantReason: "Khách đề nghị kiểm tra lại tiền nước tháng này",
      });
      notify("ok", "Đã ghi nhận yêu cầu kiểm tra lại hóa đơn");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không gửi được yêu cầu");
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
      notify("ok", "Đã lưu phiếu báo hỏng");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không gửi được phiếu báo hỏng");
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
      notify("ok", "Đã thêm bảng giá điện bậc thang mới");
    } catch (err) {
      notify("err", err instanceof Error ? err.message : "Không tạo được bảng giá điện");
    } finally {
      setBusy(false);
    }
  }

  const pageTitles: Record<NavPage, string> = {
    overview: "Tổng quan",
    rooms: "Phòng trọ",
    contracts: "Hợp đồng & Tiền cọc",
    metering: "Ghi điện nước",
    invoices: "Hóa đơn & Thu tiền",
    tenants: "Khách thuê",
    maintenance: "Báo hỏng & Sửa chữa",
    settings: "Khu trọ & Bảng giá",
  };

  const quickNavItems: { page: NavPage; label: string; hint: string }[] = [
    { page: "overview", label: "Tổng quan", hint: "Xem nhanh tình hình khu trọ" },
    { page: "rooms", label: "Phòng trọ", hint: "Sơ đồ phòng & thêm phòng mới" },
    { page: "contracts", label: "Hợp đồng & Tiền cọc", hint: "Nhận phòng, trả phòng, xem cọc" },
    { page: "metering", label: "Ghi điện nước", hint: "Chụp ảnh đồng hồ & chốt số" },
    { page: "invoices", label: "Hóa đơn & Thu tiền", hint: "Lập hóa đơn, VietQR, ví tiền thừa" },
    { page: "tenants", label: "Khách thuê", hint: "Quản lý danh sách người ở" },
    { page: "maintenance", label: "Báo hỏng & Sửa chữa", hint: "Tiếp nhận và theo dõi sửa chữa" },
    { page: "settings", label: "Khu trọ & Bảng giá", hint: "Thêm nhà trọ, cài giá điện nước" },
  ];

  return (
    <div className="homi-app-shell">
      {/* ==================== MENU BÊN TRÁI ==================== */}
      <aside className={`homi-sidebar ${sidebarCollapsed ? "collapsed" : ""}`}>
        <div className="homi-sidebar-brand">
          <div className="homi-logo-badge solid">H</div>
          {!sidebarCollapsed && (
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 800, fontSize: "1.08rem" }}>Homi</div>
              <div style={{ fontSize: "0.8rem", color: "var(--text-muted)", overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                {currentHouse ? currentHouse.name : "Chưa có khu trọ"}
              </div>
            </div>
          )}
        </div>

        {!sidebarCollapsed && (
          <button type="button" className="homi-sidebar-search" onClick={() => setShowQuickSearch(true)}>
            <span>🔍 Tìm nhanh…</span>
            <kbd style={{ fontSize: "0.75rem", opacity: 0.75 }}>Ctrl K</kbd>
          </button>
        )}

        <nav style={{ flex: 1, paddingBottom: 16 }}>
          <button type="button" className={`homi-nav-item ${page === "overview" ? "active" : ""}`} onClick={() => setPage("overview")}>
            <span>📊 {!sidebarCollapsed && "Tổng quan"}</span>
          </button>

          {!sidebarCollapsed && <div className="homi-nav-group-label">Quản lý hằng tháng</div>}
          <button type="button" className={`homi-nav-item ${page === "rooms" ? "active" : ""}`} onClick={() => setPage("rooms")}>
            <span>🚪 {!sidebarCollapsed && "Phòng trọ"}</span>
            {!sidebarCollapsed && stats.available > 0 && <span className="homi-nav-badge neutral">{stats.available}</span>}
          </button>
          <button type="button" className={`homi-nav-item ${page === "contracts" ? "active" : ""}`} onClick={() => setPage("contracts")}>
            <span>📄 {!sidebarCollapsed && "Hợp đồng & Cọc"}</span>
            {!sidebarCollapsed && <span className="homi-nav-badge neutral">{stats.activeContracts}</span>}
          </button>
          <button type="button" className={`homi-nav-item ${page === "metering" ? "active" : ""}`} onClick={() => setPage("metering")}>
            <span>⚡ {!sidebarCollapsed && "Ghi điện nước"}</span>
          </button>
          <button type="button" className={`homi-nav-item ${page === "invoices" ? "active" : ""}`} onClick={() => setPage("invoices")}>
            <span>🧾 {!sidebarCollapsed && "Hóa đơn & Thu tiền"}</span>
            {!sidebarCollapsed && invoices.filter((i) => i.paymentStatus !== "PAID").length > 0 && (
              <span className="homi-nav-badge">{invoices.filter((i) => i.paymentStatus !== "PAID").length}</span>
            )}
          </button>

          {!sidebarCollapsed && <div className="homi-nav-group-label">Khách &amp; Sự cố</div>}
          <button type="button" className={`homi-nav-item ${page === "tenants" ? "active" : ""}`} onClick={() => setPage("tenants")}>
            <span>👥 {!sidebarCollapsed && "Khách thuê"}</span>
          </button>
          <button type="button" className={`homi-nav-item ${page === "maintenance" ? "active" : ""}`} onClick={() => setPage("maintenance")}>
            <span>🛠️ {!sidebarCollapsed && "Báo hỏng & Sửa chữa"}</span>
            {!sidebarCollapsed && stats.emergencyCount > 0 && <span className="homi-nav-badge">{stats.emergencyCount}</span>}
          </button>

          {!simpleMode && (
            <>
              {!sidebarCollapsed && <div className="homi-nav-group-label">Thiết lập</div>}
              <button type="button" className={`homi-nav-item ${page === "settings" ? "active" : ""}`} onClick={() => setPage("settings")}>
                <span>⚙️ {!sidebarCollapsed && "Khu trọ & Bảng giá"}</span>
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

      {/* ==================== THANH TRÊN CÙNG + NỘI DUNG ==================== */}
      <div className="homi-main-column">
        <header className="homi-topbar">
          <div style={{ display: "flex", alignItems: "center", gap: 8, minWidth: 0 }}>
            <span style={{ color: "var(--text-muted)", fontSize: "0.9rem" }}>Homi /</span>
            <strong style={{ fontSize: "1rem", whiteSpace: "nowrap" }}>{pageTitles[page]}</strong>
            {user.isDemo && <span className="homi-pill blue">Đang dùng thử</span>}
          </div>

          <div className="homi-topbar-right">
            {houses.length > 0 && (
              <select
                className="homi-select"
                style={{ width: "auto", padding: "7px 12px", fontSize: "0.9rem" }}
                value={selectedHouseId}
                onChange={(e) => setSelectedHouseId(e.target.value)}
              >
                {houses.map((h) => (
                  <option key={h.id} value={h.id}>
                    🏠 {h.name}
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
              👤 Tài khoản
            </button>

            {showNotifPopover && (
              <div className="homi-popover">
                <strong style={{ display: "block", marginBottom: 8 }}>Thông báo</strong>
                {stats.emergencyCount > 0 ? (
                  <div className="homi-alert-emergency" style={{ fontSize: "0.88rem", marginBottom: 0 }}>
                    🚨 Có {stats.emergencyCount} sự cố khẩn cấp cần xử lý ngay!
                  </div>
                ) : (
                  <p style={{ fontSize: "0.88rem", color: "var(--text-muted)", margin: 0 }}>
                    Hiện không có cảnh báo nào. Mọi phòng đều ổn định.
                  </p>
                )}
              </div>
            )}

            {showUserMenu && (
              <div className="homi-popover">
                <div style={{ marginBottom: 12, paddingBottom: 10, borderBottom: "1px solid var(--border)" }}>
                  <strong>{user.loginIdentifier}</strong>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)" }}>Chủ nhà trọ</div>
                </div>

                <div style={{ marginBottom: 12 }}>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)", marginBottom: 6 }}>Chế độ hiển thị</div>
                  <div style={{ display: "flex", gap: 6 }}>
                    <button type="button" className={`homi-btn ${theme === "light" ? "primary" : ""}`} onClick={() => setTheme("light")}>☀️ Sáng</button>
                    <button type="button" className={`homi-btn ${theme === "dark" ? "primary" : ""}`} onClick={() => setTheme("dark")}>🌙 Tối</button>
                  </div>
                </div>

                <div style={{ marginBottom: 12 }}>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)", marginBottom: 6 }}>Cỡ chữ</div>
                  <div style={{ display: "flex", gap: 6 }}>
                    {(["sm", "md", "lg"] as const).map((sz) => (
                      <button key={sz} type="button" className={`homi-btn ${fontSize === sz ? "primary" : ""}`} onClick={() => setFontSize(sz)}>
                        {sz === "sm" ? "Nhỏ" : sz === "md" ? "Vừa" : "Lớn"}
                      </button>
                    ))}
                  </div>
                </div>

                <div style={{ marginBottom: 12 }}>
                  <div style={{ fontSize: "0.82rem", color: "var(--text-muted)", marginBottom: 6 }}>Màu chủ đạo</div>
                  <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
                    {COLOR_PRESETS.map((c) => (
                      <button
                        key={c.hex}
                        type="button"
                        title={c.name}
                        onClick={() => setPrimaryColor(c.hex)}
                        style={{
                          width: 24,
                          height: 24,
                          borderRadius: "50%",
                          background: c.hex,
                          border: primaryColor === c.hex ? "2px solid var(--text-main)" : "1px solid transparent",
                          cursor: "pointer",
                        }}
                      />
                    ))}
                  </div>
                </div>

                <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: "0.88rem", marginBottom: 12, cursor: "pointer" }}>
                  <input type="checkbox" checked={simpleMode} onChange={(e) => setSimpleMode(e.target.checked)} />
                  Gọn menu (chỉ hiện mục hay dùng)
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
                padding: "12px 16px",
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

          {/* ==================== 1. TỔNG QUAN ==================== */}
          {page === "overview" && (
            <div>
              <div className="homi-page-head">
                <h2>Xin chào, Chủ trọ 👋</h2>
                <p>Xem nhanh tình trạng phòng, hợp đồng và các việc cần làm hôm nay.</p>
              </div>

              <div className="homi-quick-actions">
                <button type="button" className="homi-btn primary" onClick={() => setPage("metering")}>⚡ Ghi điện nước</button>
                <button type="button" className="homi-btn" onClick={() => setPage("invoices")}>🧾 Lập hóa đơn</button>
                <button type="button" className="homi-btn" onClick={() => setPage("tenants")}>👤 Thêm khách thuê</button>
                <button type="button" className="homi-btn" onClick={() => setPage("contracts")}>📄 Tạo hợp đồng</button>
              </div>

              <div className="homi-kpi-grid">
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Tỷ lệ lấp đầy</div>
                  <div className="homi-kpi-value tabular">{stats.occupancyPct}%</div>
                  <div style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>
                    {stats.occupied} / {stats.totalRooms} phòng đang thuê
                  </div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Phòng trống / Đang sửa</div>
                  <div className="homi-kpi-value tabular">{stats.available} / {stats.maintenance}</div>
                  <div style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>Phòng trống sẵn sàng cho thuê</div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Hợp đồng đang hiệu lực</div>
                  <div className="homi-kpi-value tabular">{stats.activeContracts}</div>
                  <div style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>{tenants.length} khách thuê đã lưu</div>
                </div>
                <div className="homi-kpi-card">
                  <div className="homi-kpi-label">Sự cố khẩn cấp</div>
                  <div className="homi-kpi-value tabular" style={{ color: stats.emergencyCount > 0 ? "var(--red)" : "var(--green)" }}>
                    {stats.emergencyCount}
                  </div>
                  <div style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>Cần kiểm tra sớm</div>
                </div>
              </div>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <strong style={{ fontSize: "1.02rem" }}>Sơ đồ phòng — {currentHouse?.name ?? "Khu trọ"}</strong>
                  <button type="button" className="homi-btn" onClick={() => setPage("rooms")}>Quản lý phòng →</button>
                </div>
                <div className="homi-room-grid">
                  {rooms.map((r) => (
                    <div key={r.id} className={`homi-room-card status-${r.status}`}>
                      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                        <strong style={{ fontSize: "1.05rem" }}>{r.code}</strong>
                        <span className={`homi-pill ${ROOM_STATUS_VI[r.status].pill}`}>
                          {ROOM_STATUS_VI[r.status].text}
                        </span>
                      </div>
                      <div style={{ fontSize: "0.88rem", color: "var(--text-muted)" }}>{r.floorLabel ?? "Tầng trệt"} · Tối đa {r.maxOccupants} người</div>
                      <div className="tabular" style={{ fontWeight: 700, fontSize: "1rem" }}>{formatVnd(r.baseMonthlyRent)} / tháng</div>
                    </div>
                  ))}
                  {rooms.length === 0 && (
                    <p style={{ color: "var(--text-muted)" }}>Chưa có phòng nào — bấm Quản lý phòng để thêm phòng mới.</p>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* ==================== 2. PHÒNG TRỌ ==================== */}
          {page === "rooms" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Danh sách Phòng trọ</h2>
                <p>Xem theo sơ đồ trực quan hoặc danh sách bảng, thêm phòng và chuyển trạng thái bảo trì.</p>
              </div>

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
                        {st === "ALL" ? `Tất cả (${rooms.length})` : ROOM_STATUS_VI[st].text}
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
                          <strong style={{ fontSize: "1.08rem" }}>{r.code}</strong>
                          <span className={`homi-pill ${ROOM_STATUS_VI[r.status].pill}`}>{ROOM_STATUS_VI[r.status].text}</span>
                        </div>
                        <div style={{ fontSize: "0.88rem", color: "var(--text-muted)" }}>{r.floorLabel ?? "—"} · Tối đa {r.maxOccupants} người</div>
                        <div className="tabular" style={{ fontWeight: 700, fontSize: "1rem" }}>{formatVnd(r.baseMonthlyRent)}</div>
                        <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                          {r.status === "AVAILABLE" && (
                            <button type="button" className="homi-btn" style={{ flex: 1 }} onClick={() => handleToggleRoomStatus(r, "MAINTENANCE")}>
                              🔧 Báo sửa
                            </button>
                          )}
                          {r.status === "MAINTENANCE" && (
                            <button type="button" className="homi-btn primary" style={{ flex: 1 }} onClick={() => handleToggleRoomStatus(r, "AVAILABLE")}>
                              ✓ Mở trống
                            </button>
                          )}
                          {r.status === "OCCUPIED" && (
                            <button type="button" className="homi-btn" style={{ flex: 1 }} onClick={() => setPage("contracts")}>
                              📄 Xem hợp đồng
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
                        <tr><th>Phòng</th><th>Tầng</th><th>Giá thuê</th><th>Số người</th><th>Trạng thái</th><th>Thao tác</th></tr>
                      </thead>
                      <tbody>
                        {filteredRooms.map((r) => (
                          <tr key={r.id}>
                            <td><strong>{r.code}</strong></td>
                            <td>{r.floorLabel ?? "—"}</td>
                            <td className="tabular">{formatVnd(r.baseMonthlyRent)}</td>
                            <td>{r.maxOccupants}</td>
                            <td><span className={`homi-pill ${ROOM_STATUS_VI[r.status].pill}`}>{ROOM_STATUS_VI[r.status].text}</span></td>
                            <td>
                              {r.status !== "OCCUPIED" ? (
                                <button
                                  type="button"
                                  className="homi-btn"
                                  onClick={() => handleToggleRoomStatus(r, r.status === "AVAILABLE" ? "MAINTENANCE" : "AVAILABLE")}
                                >
                                  Chuyển sang {r.status === "AVAILABLE" ? "Đang sửa" : "Phòng trống"}
                                </button>
                              ) : (
                                <span style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>Đang có khách ở</span>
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
                  <div className="homi-field"><label>Tên / Mã phòng *</label><input className="homi-input" required placeholder="P103" value={roomForm.code} onChange={(e) => setRoomForm({ ...roomForm, code: e.target.value })} /></div>
                  <div className="homi-field"><label>Tầng</label><input className="homi-input" value={roomForm.floorLabel} onChange={(e) => setRoomForm({ ...roomForm, floorLabel: e.target.value })} /></div>
                  <div className="homi-field"><label>Giá thuê (VNĐ) *</label><input className="homi-input" type="number" required value={roomForm.baseMonthlyRent} onChange={(e) => setRoomForm({ ...roomForm, baseMonthlyRent: e.target.value })} /></div>
                  <div className="homi-field"><label>Số người tối đa</label><input className="homi-input" type="number" min={1} max={10} value={roomForm.maxOccupants} onChange={(e) => setRoomForm({ ...roomForm, maxOccupants: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Lưu phòng mới</button>
              </form>
            </div>
          )}

          {/* ==================== 3. HỢP ĐỒNG & TIỀN CỌC ==================== */}
          {page === "contracts" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Hợp đồng &amp; Tiền cọc</h2>
                <p>Tạo hợp đồng cho phòng trống, bàn giao nhận phòng, trả phòng và xem lịch sử tiền cọc.</p>
              </div>

              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Hợp đồng</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead>
                      <tr><th>Mã hợp đồng</th><th>Thời hạn</th><th>Giá thuê</th><th>Tiền cọc đang giữ</th><th>Trạng thái</th><th>Thao tác</th></tr>
                    </thead>
                    <tbody>
                      {contracts.map((c) => (
                        <tr key={c.id}>
                          <td><strong>{c.contractCode}</strong></td>
                          <td className="tabular">{c.startDate} → {c.endDate}</td>
                          <td className="tabular">{formatVnd(c.agreedMonthlyRent)}</td>
                          <td className="tabular"><strong>{formatVnd(c.cachedDepositHeld)}</strong></td>
                          <td><span className={`homi-pill ${CONTRACT_STATUS_VI[c.status].pill}`}>{CONTRACT_STATUS_VI[c.status].text}</span></td>
                          <td style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                            {c.status === "DRAFT" && (
                              <button type="button" className="homi-btn primary" disabled={busy} onClick={() => handleActivateContract(c)}>✓ Nhận phòng</button>
                            )}
                            {c.status === "ACTIVE" && (
                              <button type="button" className="homi-btn danger" disabled={busy} onClick={() => handleMoveOut(c)}>Trả phòng</button>
                            )}
                            <button type="button" className="homi-btn" onClick={() => handleViewDeposits(c)}>📒 Lịch sử cọc</button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              <form className="homi-card" onSubmit={handleCreateContract}>
                <h3 style={{ marginTop: 0 }}>+ Tạo Hợp đồng mới</h3>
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
                        <option key={t.tenantAccountId} value={t.tenantAccountId}>{t.fullName} ({t.phone ?? "Chưa có SĐT"})</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field"><label>Ngày bắt đầu</label><input className="homi-input" type="date" value={contractForm.startDate} onChange={(e) => setContractForm({ ...contractForm, startDate: e.target.value })} /></div>
                  <div className="homi-field"><label>Ngày kết thúc</label><input className="homi-input" type="date" value={contractForm.endDate} onChange={(e) => setContractForm({ ...contractForm, endDate: e.target.value })} /></div>
                  <div className="homi-field"><label>Giá thuê (VNĐ)</label><input className="homi-input" type="number" value={contractForm.agreedMonthlyRent} onChange={(e) => setContractForm({ ...contractForm, agreedMonthlyRent: e.target.value })} /></div>
                  <div className="homi-field"><label>Tiền cọc (VNĐ)</label><input className="homi-input" type="number" value={contractForm.agreedDepositAmount} onChange={(e) => setContractForm({ ...contractForm, agreedDepositAmount: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Tạo hợp đồng</button>
              </form>
            </div>
          )}

          {/* ==================== 4. GHI ĐIỆN NƯỚC ==================== */}
          {page === "metering" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Ghi chỉ số điện nước</h2>
                <p>Chụp ảnh đồng hồ để hệ thống tự đọc số. Nếu ảnh mờ hoặc số bất thường, bạn có thể kiểm tra lại trước khi chốt.</p>
              </div>

              <form className="homi-card" onSubmit={handleRunFullMeterAiDemo}>
                <h3 style={{ marginTop: 0 }}>⚡ Ghi số điện mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(190px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Chọn phòng *</label>
                    <select className="homi-select" required value={meterForm.roomId} onChange={(e) => setMeterForm({ ...meterForm, roomId: e.target.value })}>
                      <option value="">-- Chọn phòng --</option>
                      {rooms.map((r) => <option key={r.id} value={r.id}>{r.code}</option>)}
                    </select>
                  </div>
                  <div className="homi-field"><label>Mã đồng hồ</label><input className="homi-input" value={meterForm.serialNumber} onChange={(e) => setMeterForm({ ...meterForm, serialNumber: e.target.value })} /></div>
                  <div className="homi-field"><label>Số cũ (kWh)</label><input className="homi-input" type="number" value={meterForm.initialReading} onChange={(e) => setMeterForm({ ...meterForm, initialReading: e.target.value })} /></div>
                  <div className="homi-field"><label>Số mới AI đọc (kWh)</label><input className="homi-input" type="number" value={meterForm.simulatedAiValue} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiValue: e.target.value })} /></div>
                  <div className="homi-field"><label>Độ rõ nét ảnh (0–1)</label><input className="homi-input" type="number" step="0.01" min="0" max="1" value={meterForm.simulatedAiConfidence} onChange={(e) => setMeterForm({ ...meterForm, simulatedAiConfidence: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>📸 Gửi ảnh &amp; Đọc số tự động</button>
              </form>

              {latestReading && (
                <div className="homi-card">
                  <div className="homi-toolbar">
                    <strong>Kết quả đọc chỉ số mới nhất</strong>
                    <span className={`homi-pill ${READING_STATUS_VI[latestReading.status]?.pill ?? "blue"}`}>
                      {READING_STATUS_VI[latestReading.status]?.text ?? latestReading.status}
                    </span>
                  </div>
                  <p className="tabular" style={{ fontSize: "1rem" }}>
                    Số cũ: <strong>{latestReading.previousReadingSnapshot} kWh</strong> → Số mới: <strong>{latestReading.effectiveReadingValue} kWh</strong> · Độ tin cậy ảnh: <strong>{Math.round((latestReading.aiConfidence ?? 0) * 100)}%</strong>
                  </p>
                  {latestReading.status === "PENDING_REVIEW" && (
                    <p style={{ color: "var(--amber)", fontWeight: 600 }}>
                      ⚠️ Ảnh chưa đủ độ rõ (dưới 95%) — vui lòng đối chiếu ảnh đồng hồ rồi bấm Chốt số.
                    </p>
                  )}
                  {latestReading.status !== "APPROVED" && (
                    <button type="button" className="homi-btn primary" disabled={busy} onClick={handleApproveReading}>
                      ✓ Xác nhận chốt số
                    </button>
                  )}
                </div>
              )}
            </div>
          )}

          {/* ==================== 5. HÓA ĐƠN & THU TIỀN ==================== */}
          {page === "invoices" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Hóa đơn &amp; Thu tiền</h2>
                <p>Lập hóa đơn tiền phòng hàng tháng kèm mã chuyển khoản VietQR, ghi nhận đóng tiền và theo dõi tiền thừa.</p>
              </div>

              <form className="homi-card" onSubmit={handleIssueInvoice}>
                <h3 style={{ marginTop: 0 }}>+ Lập Hóa đơn tháng mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Chọn Hợp đồng đang ở *</label>
                    <select className="homi-select" required value={invoiceForm.contractId} onChange={(e) => setInvoiceForm({ ...invoiceForm, contractId: e.target.value })}>
                      <option value="">-- Chọn hợp đồng --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>{c.contractCode} ({formatVnd(c.agreedMonthlyRent)})</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field"><label>Tiền điện nước tháng này (VNĐ)</label><input className="homi-input" type="number" value={invoiceForm.utilityTotal} onChange={(e) => setInvoiceForm({ ...invoiceForm, utilityTotal: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Lập hóa đơn &amp; Tạo mã VietQR</button>
              </form>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <h3 style={{ margin: 0 }}>Danh sách Hóa đơn</h3>
                  <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                    <span style={{ fontSize: "0.9rem", color: "var(--text-muted)" }}>Số tiền khách đóng (VNĐ):</span>
                    <input className="homi-input tabular" style={{ width: 150 }} type="number" value={paymentAmount} onChange={(e) => setPaymentAmount(e.target.value)} />
                  </div>
                </div>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead>
                      <tr><th>Mã hóa đơn</th><th>Nội dung chuyển khoản</th><th>Tổng tiền</th><th>Đã đóng</th><th>Trạng thái</th><th>Thao tác</th></tr>
                    </thead>
                    <tbody>
                      {invoices.map((inv) => (
                        <tr key={inv.id}>
                          <td><strong>{inv.invoiceNumber}</strong></td>
                          <td><strong>{inv.vietqrReference ?? "—"}</strong></td>
                          <td className="tabular">{formatVnd(inv.originalGrossTotal)}</td>
                          <td className="tabular">{formatVnd(inv.cashAllocated + inv.creditApplied)}</td>
                          <td>
                            <span className={`homi-pill ${PAYMENT_STATUS_VI[inv.paymentStatus]?.pill ?? "gray"}`}>
                              {PAYMENT_STATUS_VI[inv.paymentStatus]?.text ?? inv.paymentStatus}
                            </span>
                          </td>
                          <td style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                            <button type="button" className="homi-btn primary" disabled={busy} onClick={() => handleRecordPayment(inv)}>💳 Thu tiền</button>
                            <button type="button" className="homi-btn" disabled={busy} onClick={() => handleCreditOrDebit(inv, "CREDIT")}>Giảm tiền</button>
                            <button type="button" className="homi-btn" disabled={busy} onClick={() => handleCreditOrDebit(inv, "DEBIT")}>Thu thêm</button>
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
                  <h3 style={{ marginTop: 0 }}>💰 Lịch sử Ví tiền thừa của khách</h3>
                  <div className="homi-table-wrap">
                    <table className="homi-table">
                      <thead><tr><th>Nội dung</th><th>Số tiền</th><th>Số dư còn lại</th></tr></thead>
                      <tbody>
                        {creditLedger.map((e) => (
                          <tr key={e.id}>
                            <td>{CREDIT_TYPE_VI[e.entryType] ?? e.entryType}</td>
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

          {/* ==================== 6. KHÁCH THUÊ ==================== */}
          {page === "tenants" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Khách thuê</h2>
                <p>Lưu thông tin liên hệ, số CCCD bảo mật và theo dõi số tiền thừa của từng khách.</p>
              </div>

              <form className="homi-card" onSubmit={handleCreateTenant}>
                <h3 style={{ marginTop: 0 }}>+ Thêm Khách thuê mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field"><label>Họ và tên *</label><input className="homi-input" required placeholder="Trần Thị Minh" value={tenantForm.fullName} onChange={(e) => setTenantForm({ ...tenantForm, fullName: e.target.value })} /></div>
                  <div className="homi-field"><label>Số điện thoại</label><input className="homi-input" placeholder="0912345678" value={tenantForm.phone} onChange={(e) => setTenantForm({ ...tenantForm, phone: e.target.value })} /></div>
                  <div className="homi-field"><label>Số CCCD</label><input className="homi-input" placeholder="048200012345" value={tenantForm.nationalId} onChange={(e) => setTenantForm({ ...tenantForm, nationalId: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Lưu khách thuê</button>
              </form>

              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Khách thuê ({tenants.length})</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Họ tên</th><th>Số điện thoại</th><th>Tiền thừa đang giữ</th></tr></thead>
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

          {/* ==================== 7. BÁO HỎNG & SỬA CHỮA ==================== */}
          {page === "maintenance" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Báo hỏng &amp; Sửa chữa</h2>
                <p>Tiếp nhận sự cố điện nước, hỏng hóc trong phòng và cập nhật tiến độ xử lý.</p>
              </div>

              <form className="homi-card" onSubmit={handleCreateMaintenance}>
                <h3 style={{ marginTop: 0 }}>🛠️ Tạo phiếu báo hỏng</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field">
                    <label>Hợp đồng / Phòng *</label>
                    <select className="homi-select" required value={maintForm.contractId} onChange={(e) => setMaintForm({ ...maintForm, contractId: e.target.value })}>
                      <option value="">-- Chọn hợp đồng đang ở --</option>
                      {contracts.filter((c) => c.status === "ACTIVE").map((c) => (
                        <option key={c.id} value={c.id}>{c.contractCode}</option>
                      ))}
                    </select>
                  </div>
                  <div className="homi-field">
                    <label>Loại sự cố</label>
                    <select className="homi-select" value={maintForm.category} onChange={(e) => setMaintForm({ ...maintForm, category: e.target.value as typeof maintForm.category })}>
                      <option value="ELECTRICAL">Điện (Chập / Rò điện)</option>
                      <option value="PLUMBING">Nước / Ống xả</option>
                      <option value="APPLIANCE">Thiết bị (Điều hòa, nóng lạnh)</option>
                      <option value="STRUCTURAL">Cửa / Khóa / Trần</option>
                      <option value="OTHER">Khác</option>
                    </select>
                  </div>
                  <div className="homi-field">
                    <label>Mức độ</label>
                    <select className="homi-select" value={maintForm.reportedPriority} onChange={(e) => setMaintForm({ ...maintForm, reportedPriority: e.target.value as typeof maintForm.reportedPriority })}>
                      <option value="EMERGENCY">🚨 Khẩn cấp (Nguy hiểm)</option>
                      <option value="URGENT">Gấp</option>
                      <option value="NORMAL">Bình thường</option>
                      <option value="LOW">Thấp</option>
                    </select>
                  </div>
                  <div className="homi-field"><label>Tiêu đề *</label><input className="homi-input" required placeholder="Ổ cắm điện có tia lửa" value={maintForm.title} onChange={(e) => setMaintForm({ ...maintForm, title: e.target.value })} /></div>
                </div>
                <div className="homi-field"><label>Mô tả chi tiết *</label><textarea className="homi-textarea" rows={2} required placeholder="Mô tả tình trạng hỏng hóc..." value={maintForm.description} onChange={(e) => setMaintForm({ ...maintForm, description: e.target.value })} /></div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Gửi phiếu báo hỏng</button>
              </form>

              <div className="homi-card">
                <h3 style={{ marginTop: 0 }}>Danh sách Phiếu sửa chữa ({maintenanceList.length})</h3>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Sự cố</th><th>Loại</th><th>Mức độ</th><th>Trạng thái</th><th>Cập nhật</th></tr></thead>
                    <tbody>
                      {maintenanceList.map((m) => (
                        <tr key={m.id}>
                          <td><strong>{m.title}</strong><div style={{ fontSize: "0.86rem", color: "var(--text-muted)" }}>{m.description}</div></td>
                          <td>{MAINT_CATEGORY_VI[m.category] ?? m.category}</td>
                          <td><span className={`homi-pill ${MAINT_PRIORITY_VI[m.reportedPriority]?.pill ?? "amber"}`}>{MAINT_PRIORITY_VI[m.reportedPriority]?.text ?? m.reportedPriority}</span></td>
                          <td><span className="homi-pill blue">{MAINT_STATUS_VI[m.status] ?? m.status}</span></td>
                          <td>
                            {m.status === "SUBMITTED" && (
                              <button type="button" className="homi-btn" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "ACKNOWLEDGED" }); await loadHouseDetails(selectedHouseId); }}>Tiếp nhận</button>
                            )}
                            {m.status === "ACKNOWLEDGED" && (
                              <button type="button" className="homi-btn" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "IN_PROGRESS" }); await loadHouseDetails(selectedHouseId); }}>Bắt đầu sửa</button>
                            )}
                            {m.status === "IN_PROGRESS" && (
                              <button type="button" className="homi-btn primary" onClick={async () => { await transitionMaintenanceStatus(accessToken, m.id, { targetStatus: "RESOLVED" }); await loadHouseDetails(selectedHouseId); }}>Đã sửa xong</button>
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

          {/* ==================== 8. KHU TRỌ & BẢNG GIÁ ==================== */}
          {page === "settings" && (
            <div style={{ display: "grid", gap: 16 }}>
              <div className="homi-page-head">
                <h2>Khu trọ &amp; Bảng giá điện nước</h2>
                <p>Thêm khu nhà trọ mới và cài đặt bảng giá điện nước áp dụng cho từng giai đoạn.</p>
              </div>

              <form className="homi-card" onSubmit={handleCreateHouse}>
                <h3 style={{ marginTop: 0 }}>🏢 Thêm Khu nhà trọ mới</h3>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
                  <div className="homi-field"><label>Mã khu trọ *</label><input className="homi-input" required placeholder="HOMI-02" value={houseForm.code} onChange={(e) => setHouseForm({ ...houseForm, code: e.target.value })} /></div>
                  <div className="homi-field"><label>Tên khu trọ *</label><input className="homi-input" required placeholder="Nhà trọ Homi Hải Châu" value={houseForm.name} onChange={(e) => setHouseForm({ ...houseForm, name: e.target.value })} /></div>
                  <div className="homi-field"><label>Địa chỉ *</label><input className="homi-input" required placeholder="45 Lê Duẩn, Đà Nẵng" value={houseForm.addressLine} onChange={(e) => setHouseForm({ ...houseForm, addressLine: e.target.value })} /></div>
                  <div className="homi-field"><label>SĐT liên hệ khẩn</label><input className="homi-input" placeholder="0905111222" value={houseForm.emergencyContactPhone} onChange={(e) => setHouseForm({ ...houseForm, emergencyContactPhone: e.target.value })} /></div>
                </div>
                <button type="submit" className="homi-btn primary" disabled={busy}>Tạo khu nhà trọ</button>
              </form>

              <div className="homi-card">
                <div className="homi-toolbar">
                  <h3 style={{ margin: 0 }}>⚡ Bảng giá Điện / Nước</h3>
                  <button type="button" className="homi-btn primary" disabled={busy} onClick={handleQuick5TierTariff}>+ Thêm bảng giá điện 5 bậc</button>
                </div>
                <div className="homi-table-wrap">
                  <table className="homi-table">
                    <thead><tr><th>Dịch vụ</th><th>Bản giá</th><th>Cách tính</th><th>Áp dụng từ</th><th>Đến ngày</th></tr></thead>
                    <tbody>
                      {tariffs.map((t) => (
                        <tr key={t.id}>
                          <td><strong>{t.utilityType === "ELECTRICITY" ? "Điện" : "Nước"}</strong></td>
                          <td><span className="homi-pill blue">Đợt {t.versionNo}</span></td>
                          <td>{TARIFF_METHOD_VI[t.pricingMethod] ?? t.pricingMethod}</td>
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

      {/* ==================== TÌM NHANH ==================== */}
      {showQuickSearch && (
        <div className="homi-modal-backdrop" onClick={() => setShowQuickSearch(false)}>
          <div className="homi-modal" onClick={(e) => e.stopPropagation()}>
            <input
              autoFocus
              className="homi-input"
              placeholder="Gõ tên mục muốn mở (vd: phòng, hóa đơn, điện nước)..."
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
                    <span style={{ fontSize: "0.84rem", color: "var(--text-muted)" }}>{item.hint}</span>
                  </button>
                ))}
            </div>
          </div>
        </div>
      )}

      {/* ==================== LỊCH SỬ TIỀN CỌC ==================== */}
      {selectedDeposits && (
        <div className="homi-modal-backdrop" onClick={() => setSelectedDeposits(null)}>
          <div className="homi-modal" onClick={(e) => e.stopPropagation()}>
            <div className="homi-toolbar">
              <h3 style={{ margin: 0 }}>📒 Lịch sử Tiền cọc — {selectedDeposits.contractCode}</h3>
              <button type="button" className="homi-btn" onClick={() => setSelectedDeposits(null)}>Đóng</button>
            </div>
            <div className="homi-table-wrap">
              <table className="homi-table">
                <thead><tr><th>Giao dịch</th><th>Số tiền</th><th>Cọc còn giữ</th><th>Ghi chú</th></tr></thead>
                <tbody>
                  {selectedDeposits.items.map((d) => (
                    <tr key={d.id}>
                      <td><strong>{DEPOSIT_TYPE_VI[d.txType] ?? d.txType}</strong></td>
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

      {/* ==================== THANH ĐIỀU HƯỚNG ĐIỆN THOẠI ==================== */}
      <nav className="homi-mobile-nav">
        <button type="button" className={page === "rooms" ? "active" : ""} onClick={() => setPage("rooms")}>🚪<span>Phòng</span></button>
        <button type="button" className={page === "metering" ? "active" : ""} onClick={() => setPage("metering")}>⚡<span>Điện nước</span></button>
        <button type="button" className={page === "overview" ? "active" : ""} onClick={() => setPage("overview")}>📊<span>Tổng quan</span></button>
        <button type="button" className={page === "invoices" ? "active" : ""} onClick={() => setPage("invoices")}>🧾<span>Hóa đơn</span></button>
        <button type="button" className={page === "maintenance" ? "active" : ""} onClick={() => setPage("maintenance")}>🛠️<span>Sửa chữa</span></button>
      </nav>
    </div>
  );
}
