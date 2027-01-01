import { FormEvent, useEffect, useState } from "react";
import {
  BoardingHouse,
  PricingMethod,
  Room,
  RoomStatus,
  TariffTier,
  UtilityTariff,
  UtilityType,
  changeRoomStatus,
  createBoardingHouse,
  createRoom,
  createTariff,
  listBoardingHouses,
  listRooms,
  listTariffs,
} from "../api";

interface Props {
  accessToken: string;
}

type ActiveTab = "rooms" | "tariffs";

// Mẫu biểu giá điện sinh hoạt 5 bậc tham khảo để Chủ trọ nạp nhanh và chỉnh lại theo thực tế
const SAMPLE_5_TIER_ELECTRICITY: TariffTier[] = [
  { fromUnit: 0, toUnit: 100, unitPrice: 1806 },
  { fromUnit: 100, toUnit: 200, unitPrice: 2167 },
  { fromUnit: 200, toUnit: 400, unitPrice: 2729 },
  { fromUnit: 400, toUnit: 700, unitPrice: 3250 },
  { fromUnit: 700, toUnit: null, unitPrice: 3612 },
];

/**
 * Màn hình Quản lý Khu trọ, Phòng & Biểu giá [M1-02] dành cho Chủ trọ:
 * - Cột trên: Chọn hoặc tạo mới Khu trọ (mỗi Chủ trọ chỉ thấy khu trọ của chính mình).
 * - Tab Phòng trọ: Tạo phòng, lọc theo trạng thái, chuyển nhanh Trống <-> Đang sửa.
 * - Tab Biểu giá: Xem lịch sử phiên bản giá (v1, v2...) và tạo phiên bản giá mới không ghi đè giá cũ.
 */
export function PropertyDashboard({ accessToken }: Props) {
  const [houses, setHouses] = useState<BoardingHouse[]>([]);
  const [selectedHouseId, setSelectedHouseId] = useState<string>("");
  const [tab, setTab] = useState<ActiveTab>("rooms");

  const [rooms, setRooms] = useState<Room[]>([]);
  const [roomFilter, setRoomFilter] = useState<RoomStatus | "ALL">("ALL");
  const [tariffs, setTariffs] = useState<UtilityTariff[]>([]);

  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Form thêm Khu trọ
  const [bhCode, setBhCode] = useState("");
  const [bhName, setBhName] = useState("");
  const [bhAddress, setBhAddress] = useState("");
  const [bhBillingDay, setBhBillingDay] = useState(25);

  // Form thêm Phòng
  const [roomCode, setRoomCode] = useState("");
  const [roomFloor, setRoomFloor] = useState("Tầng 1");
  const [roomRent, setRoomRent] = useState(3000000);
  const [roomMaxOcc, setRoomMaxOcc] = useState(2);

  // Form tạo Biểu giá mới
  const [utilityType, setUtilityType] = useState<UtilityType>("ELECTRICITY");
  const [pricingMethod, setPricingMethod] = useState<PricingMethod>(
    "REGULATED_RENTAL_ELECTRICITY"
  );
  const [effectiveFrom, setEffectiveFrom] = useState(
    new Date().toISOString().slice(0, 10)
  );
  const [vatRate, setVatRate] = useState(0.08);
  const [flatPrice, setFlatPrice] = useState(15000);
  const [useFiveTiers, setUseFiveTiers] = useState(true);

  useEffect(() => {
    void loadHouses();
  }, [accessToken]);

  useEffect(() => {
    if (!selectedHouseId) return;
    void loadHouseDetails(selectedHouseId, roomFilter);
  }, [selectedHouseId, roomFilter]);

  async function loadHouses() {
    setError(null);
    try {
      const list = await listBoardingHouses(accessToken);
      setHouses(list);
      if (list.length > 0 && !selectedHouseId) {
        setSelectedHouseId(list[0].id);
      }
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Không tải được danh sách khu trọ");
    }
  }

  async function loadHouseDetails(houseId: string, filter: RoomStatus | "ALL") {
    try {
      const [roomList, tariffList] = await Promise.all([
        listRooms(accessToken, houseId, filter === "ALL" ? undefined : filter),
        listTariffs(accessToken, houseId),
      ]);
      setRooms(roomList);
      setTariffs(tariffList);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Không tải được dữ liệu khu trọ");
    }
  }

  async function handleCreateHouse(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const created = await createBoardingHouse(accessToken, {
        code: bhCode,
        name: bhName,
        addressLine: bhAddress,
        billingDay: bhBillingDay,
        dueDayOffset: 10,
        prorationMethod: "ACTUAL_CALENDAR_DAYS",
      });
      setHouses((prev) => [created, ...prev]);
      setSelectedHouseId(created.id);
      setBhCode("");
      setBhName("");
      setBhAddress("");
      setMessage(`Đã tạo khu trọ "${created.name}" (${created.code}).`);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Tạo khu trọ thất bại");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateRoom(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId) return;
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const created = await createRoom(accessToken, selectedHouseId, {
        code: roomCode,
        floorLabel: roomFloor,
        baseMonthlyRent: roomRent,
        maxOccupants: roomMaxOcc,
      });
      setRoomCode("");
      await loadHouseDetails(selectedHouseId, roomFilter);
      setMessage(`Đã thêm phòng ${created.code} (Trạng thái: Trống).`);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Thêm phòng thất bại");
    } finally {
      setBusy(false);
    }
  }

  async function handleToggleMaintenance(room: Room) {
    const next: RoomStatus =
      room.status === "AVAILABLE" ? "MAINTENANCE" : "AVAILABLE";
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      await changeRoomStatus(accessToken, room.id, next);
      await loadHouseDetails(selectedHouseId, roomFilter);
      setMessage(`Đã chuyển phòng ${room.code} sang trạng thái ${next}.`);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Đổi trạng thái phòng thất bại");
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateTariff(e: FormEvent) {
    e.preventDefault();
    if (!selectedHouseId) return;
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const tiers: TariffTier[] =
        utilityType === "ELECTRICITY" && useFiveTiers
          ? SAMPLE_5_TIER_ELECTRICITY
          : [{ fromUnit: 0, toUnit: null, unitPrice: flatPrice }];

      const created = await createTariff(accessToken, selectedHouseId, {
        utilityType,
        pricingMethod,
        vatRate,
        legalDecisionRef:
          utilityType === "ELECTRICITY" ? "Thông tư 60/2025/TT-BCT" : "Giá nước thỏa thuận",
        effectiveFrom,
        tiers,
      });
      await loadHouseDetails(selectedHouseId, roomFilter);
      setMessage(
        `Đã phát hành biểu giá ${created.utilityType} phiên bản v${created.versionNo} (hiệu lực từ ${created.effectiveFrom}).`
      );
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Tạo biểu giá thất bại");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="dashboard">
      {/* Phần 1: Danh sách & Thêm Khu trọ */}
      <section className="card">
        <h2>1. Khu trọ của tôi ({houses.length})</h2>
        {houses.length > 0 && (
          <div className="house-pills">
            {houses.map((h) => (
              <button
                key={h.id}
                type="button"
                className={h.id === selectedHouseId ? "pill active" : "pill"}
                onClick={() => setSelectedHouseId(h.id)}
              >
                {h.code} · {h.name}
              </button>
            ))}
          </div>
        )}

        <form onSubmit={handleCreateHouse} className="inline-form">
          <input
            required
            placeholder="Mã (VD: NT-DN01)"
            value={bhCode}
            onChange={(e) => setBhCode(e.target.value)}
          />
          <input
            required
            placeholder="Tên khu trọ"
            value={bhName}
            onChange={(e) => setBhName(e.target.value)}
          />
          <input
            required
            placeholder="Địa chỉ"
            value={bhAddress}
            onChange={(e) => setBhAddress(e.target.value)}
          />
          <input
            type="number"
            min={1}
            max={28}
            value={bhBillingDay}
            onChange={(e) => setBhBillingDay(Number(e.target.value))}
            title="Ngày chốt sổ hàng tháng (1-28)"
          />
          <button type="submit" className="primary" disabled={busy}>
            + Thêm khu trọ
          </button>
        </form>
      </section>

      {/* Phần 2: Quản lý Phòng & Biểu giá của khu trọ đang chọn */}
      {selectedHouseId && (
        <section className="card">
          <div className="tabs">
            <button
              type="button"
              className={tab === "rooms" ? "tab active" : "tab"}
              onClick={() => setTab("rooms")}
            >
              Phòng trọ ({rooms.length})
            </button>
            <button
              type="button"
              className={tab === "tariffs" ? "tab active" : "tab"}
              onClick={() => setTab("tariffs")}
            >
              Biểu giá Điện / Nước ({tariffs.length})
            </button>
          </div>

          {tab === "rooms" ? (
            <>
              <div className="filter-bar">
                {(["ALL", "AVAILABLE", "OCCUPIED", "MAINTENANCE"] as const).map(
                  (st) => (
                    <button
                      key={st}
                      type="button"
                      className={roomFilter === st ? "pill active" : "pill"}
                      onClick={() => setRoomFilter(st)}
                    >
                      {st === "ALL" ? "Tất cả" : st}
                    </button>
                  )
                )}
              </div>

              <form onSubmit={handleCreateRoom} className="inline-form">
                <input
                  required
                  placeholder="Mã phòng (P101)"
                  value={roomCode}
                  onChange={(e) => setRoomCode(e.target.value)}
                />
                <input
                  placeholder="Tầng (Tầng 1)"
                  value={roomFloor}
                  onChange={(e) => setRoomFloor(e.target.value)}
                />
                <input
                  type="number"
                  min={0}
                  step={100000}
                  value={roomRent}
                  onChange={(e) => setRoomRent(Number(e.target.value))}
                  placeholder="Giá thuê (VND)"
                />
                <input
                  type="number"
                  min={1}
                  max={20}
                  value={roomMaxOcc}
                  onChange={(e) => setRoomMaxOcc(Number(e.target.value))}
                  title="Số người tối đa"
                />
                <button type="submit" className="primary" disabled={busy}>
                  + Thêm phòng
                </button>
              </form>

              <div className="list">
                {rooms.map((room) => (
                  <div key={room.id} className="list-row">
                    <div>
                      <strong>{room.code}</strong>{" "}
                      <span className="muted">
                        ({room.floorLabel ?? "—"} · tối đa {room.maxOccupants} người)
                      </span>
                      <div className="muted">
                        {room.baseMonthlyRent.toLocaleString("vi-VN")} VND / tháng
                      </div>
                    </div>
                    <div className="row-actions">
                      <span className={`badge ${room.status.toLowerCase()}`}>
                        {room.status}
                      </span>
                      {room.status !== "OCCUPIED" && (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => handleToggleMaintenance(room)}
                        >
                          {room.status === "AVAILABLE"
                            ? "Đưa đi bảo trì"
                            : "Mở lại phòng trống"}
                        </button>
                      )}
                    </div>
                  </div>
                ))}
                {rooms.length === 0 && (
                  <p className="muted">Chưa có phòng nào. Hãy thêm phòng đầu tiên ở trên.</p>
                )}
              </div>
            </>
          ) : (
            <>
              <form onSubmit={handleCreateTariff} className="form">
                <div className="inline-form">
                  <select
                    value={utilityType}
                    onChange={(e) => {
                      const nextType = e.target.value as UtilityType;
                      setUtilityType(nextType);
                      setPricingMethod(
                        nextType === "ELECTRICITY"
                          ? "REGULATED_RENTAL_ELECTRICITY"
                          : "WATER_FLAT"
                      );
                      setUseFiveTiers(nextType === "ELECTRICITY");
                    }}
                  >
                    <option value="ELECTRICITY">Điện (kWh)</option>
                    <option value="WATER">Nước (m³)</option>
                  </select>

                  <input
                    type="date"
                    required
                    value={effectiveFrom}
                    onChange={(e) => setEffectiveFrom(e.target.value)}
                  />

                  <input
                    type="number"
                    step="0.01"
                    min={0}
                    max={1}
                    value={vatRate}
                    onChange={(e) => setVatRate(Number(e.target.value))}
                    title="Thuế VAT (VD: 0.08 = 8%)"
                  />

                  {!(utilityType === "ELECTRICITY" && useFiveTiers) && (
                    <input
                      type="number"
                      min={0}
                      value={flatPrice}
                      onChange={(e) => setFlatPrice(Number(e.target.value))}
                      placeholder="Đơn giá (VND)"
                    />
                  )}

                  <button type="submit" className="primary" disabled={busy}>
                    + Tạo phiên bản giá mới
                  </button>
                </div>
              </form>

              <div className="list">
                {tariffs.map((t) => (
                  <div key={t.id} className="list-row">
                    <div>
                      <strong>
                        {t.utilityType} · v{t.versionNo}
                      </strong>{" "}
                      <span className="muted">({t.pricingMethod})</span>
                      <div className="muted">
                        Hiệu lực: {t.effectiveFrom} → {t.effectiveTo ?? "Hiện tại"} · VAT{" "}
                        {Math.round(t.vatRate * 100)}%
                      </div>
                      <div className="muted">
                        {t.tiers
                          .map(
                            (tier) =>
                              `Bậc ${tier.tierOrder}: ${tier.fromUnit}-${tier.toUnit ?? "∞"} = ${tier.unitPrice.toLocaleString("vi-VN")}đ`
                          )
                          .join(" | ")}
                      </div>
                    </div>
                  </div>
                ))}
                {tariffs.length === 0 && (
                  <p className="muted">Chưa cấu hình biểu giá điện/nước cho khu trọ này.</p>
                )}
              </div>
            </>
          )}
        </section>
      )}

      {message && <p className="feedback ok">{message}</p>}
      {error && <p className="feedback err">{error}</p>}
    </div>
  );
}
