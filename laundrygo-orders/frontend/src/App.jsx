import { useEffect, useState } from "react";
import {
  createOrder,
  fetchCustomerReport,
  fetchCustomers,
  fetchHealth,
  fetchOrderDetail,
  fetchOrders,
  fetchServiceTypes,
  markOrderReady,
  pickupOrder,
  rescheduleOrder,
} from "./api/ordersApi";

const INITIAL_FORM = {
  customerId: "1",
  serviceType: "WASH_FOLD",
  weightKg: "3",
  washDate: "2026-12-28",
};

const STATUS_LABELS = {
  RECEIVED: "Đã nhận đồ",
  READY: "Giặt xong",
  PICKED_UP: "Khách đã lấy",
  CANCELLED: "Đã huỷ",
};

const PAYMENT_LABELS = {
  CASH: "Tiền mặt",
  CARD: "Thẻ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [serviceTypes, setServiceTypes] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", serviceType: "", washDate: "" });
  const [banner, setBanner] = useState(null);

  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [newWashDate, setNewWashDate] = useState("");
  const [historyData, setHistoryData] = useState(null);

  const [pickupTarget, setPickupTarget] = useState(null);
  const [pickupPaymentMethod, setPickupPaymentMethod] = useState("CASH");
  const [pickupLostWeightKg, setPickupLostWeightKg] = useState("0");

  const [reportRange, setReportRange] = useState({ from: "2026-12-10", to: "2026-12-21" });
  const [reportData, setReportData] = useState(null);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData, customerData] = await Promise.all([
        fetchHealth(),
        fetchOrders(nextFilters),
        fetchCustomers(),
      ]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
      setCustomers(customerData.customers);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
    fetchServiceTypes()
      .then((serviceData) => setServiceTypes(serviceData.serviceTypes))
      .catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const payload = { ...form, customerId: Number(form.customerId), weightKg: Number(form.weightKg) };
      const data = await createOrder(payload);
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  function resetFilters() {
    const cleared = { status: "", serviceType: "", washDate: "" };
    setFilters(cleared);
    refreshList(cleared);
  }

  async function handleMarkReady(orderId) {
    try {
      const data = await markOrderReady(orderId);
      setBanner({
        type: "ok",
        text: `Đơn #${data.order.id} đã giặt xong. Hạn lấy đồ: ${data.order.pickupDeadline}`,
      });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openReschedule(order) {
    setPickupTarget(null);
    setRescheduleTarget(order);
    setNewWashDate(order.washDate);
  }

  async function handleRescheduleSubmit(event) {
    event.preventDefault();
    if (!rescheduleTarget) return;
    try {
      const data = await rescheduleOrder(rescheduleTarget.id, newWashDate);
      setBanner({
        type: "ok",
        text: `Đã dời đơn #${data.order.id} sang ${data.order.washDate}. Phí dời lần này: ${money(data.fee)}`,
      });
      setRescheduleTarget(null);
      setHistoryData({ order: data.order, history: data.history });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(orderId) {
    try {
      const data = await fetchOrderDetail(orderId);
      setHistoryData(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openPickup(order) {
    setRescheduleTarget(null);
    setPickupTarget(order);
    setPickupPaymentMethod("CASH");
    setPickupLostWeightKg("0");
  }

  async function handlePickupSubmit(event) {
    event.preventDefault();
    if (!pickupTarget) return;
    try {
      const lostKg = Number(pickupLostWeightKg || 0);
      const payload = lostKg > 0
        ? { paymentMethod: pickupPaymentMethod, lostWeightKg: lostKg }
        : { paymentMethod: pickupPaymentMethod };
      const data = await pickupOrder(pickupTarget.id, payload);
      const compNote = data.order.compensationAmount > 0
        ? ` · Thất lạc ${data.order.lostWeightKg} kg, giảm/bồi thường ${money(data.order.compensationAmount)}`
        : "";
      setBanner({
        type: "ok",
        text: `Đơn #${data.order.id} đã lấy (${PAYMENT_LABELS[data.order.paymentMethod] || data.order.paymentMethod}) · Phí lưu kho: ${money(data.order.storageFee)} · Điểm thưởng: +${data.order.pointsEarned}${compNote} · Thực trả: ${money(data.payableAmount)}`,
      });
      setPickupTarget(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleLoadReport(event) {
    event.preventDefault();
    try {
      const data = await fetchCustomerReport(reportRange.from, reportRange.to);
      setReportData(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>LaundryGo</h1>
      <div className="meta">Quản lý đơn giặt là · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn giặt</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })}>
            {customers.map((customer) => (
              <option key={customer.id} value={customer.id}>
                {customer.name} ({customer.points} điểm)
              </option>
            ))}
          </select>
          <select value={form.serviceType} onChange={(e) => setForm({ ...form, serviceType: e.target.value })}>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>
                {service.name} ({money(service.pricePerKg)}/kg)
              </option>
            ))}
          </select>
          <label>
            Số kg <input type="number" min="1" max="20" value={form.weightKg} onChange={(e) => setForm({ ...form, weightKg: e.target.value })} />
          </label>
          <label>
            Ngày giặt <input type="date" value={form.washDate} onChange={(e) => setForm({ ...form, washDate: e.target.value })} />
          </label>
          <span />
          <button type="submit">Tạo đơn</button>
        </form>
        <div className="points-strip">
          <strong>Điểm thưởng khách hàng:</strong>{" "}
          {customers.map((c) => (
            <span key={c.id} className="pill">
              #{c.id} {c.name}: <strong>{c.points}</strong>đ
            </span>
          ))}
        </div>
      </div>

      <div className="card">
        <h3>Danh sách đơn giặt</h3>
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <select value={filters.serviceType} onChange={(e) => changeFilter("serviceType", e.target.value)}>
            <option value="">Tất cả dịch vụ</option>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>{service.name}</option>
            ))}
          </select>
          <label>
            Ngày giặt <input type="date" value={filters.washDate} onChange={(e) => changeFilter("washDate", e.target.value)} />
          </label>
          {(filters.status || filters.serviceType || filters.washDate) && (
            <button type="button" className="secondary" onClick={resetFilters}>
              Xoá lọc
            </button>
          )}
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Khách</th>
                <th>Dịch vụ</th>
                <th>Kg</th>
                <th>Ngày giặt</th>
                <th>Tiền giặt</th>
                <th>Phí dời / Lưu kho</th>
                <th>Hạn lấy / Đã lấy</th>
                <th>Thanh toán / Điểm</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {orders.map((order) => (
                <tr key={order.id}>
                  <td>{order.id}</td>
                  <td>{order.customer?.name}</td>
                  <td>{order.serviceType?.name}</td>
                  <td>{order.weightKg}</td>
                  <td>{order.washDate}</td>
                  <td>{money(order.washFee)}</td>
                  <td>
                    <div>Dời: {order.rescheduleCount > 0 ? `${order.rescheduleCount}x (${money(order.rescheduleFee)})` : "0"}</div>
                    {order.storageFee > 0 && <div>Lưu kho: {money(order.storageFee)}</div>}
                    {order.compensationAmount > 0 && (
                      <div className="loss-note">
                        Thất lạc {order.lostWeightKg}kg (-{money(order.compensationAmount)})
                      </div>
                    )}
                  </td>
                  <td>
                    <div>{order.pickupDeadline || "—"}</div>
                    {order.pickedUpDate && <div className="sub-text">Lấy: {order.pickedUpDate}</div>}
                  </td>
                  <td>
                    <div>{order.paymentMethod ? PAYMENT_LABELS[order.paymentMethod] || order.paymentMethod : "—"}</div>
                    {order.status === "PICKED_UP" && <div className="sub-text">+{order.pointsEarned} điểm</div>}
                  </td>
                  <td>{STATUS_LABELS[order.status] || order.status}</td>
                  <td className="actions-cell">
                    {order.status === "RECEIVED" && (
                      <>
                        <button type="button" onClick={() => handleMarkReady(order.id)}>
                          Giặt xong
                        </button>
                        <button type="button" className="secondary" onClick={() => openReschedule(order)}>
                          Dời lịch
                        </button>
                      </>
                    )}
                    {order.status === "READY" && (
                      <button type="button" onClick={() => openPickup(order)}>
                        Lấy đồ
                      </button>
                    )}
                    <button type="button" className="outline" onClick={() => handleViewHistory(order.id)}>
                      Lịch sử
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {rescheduleTarget && (
        <div className="card">
          <h3>Dời lịch đơn #{rescheduleTarget.id} ({rescheduleTarget.customer?.name})</h3>
          <p className="meta">
            Ngày giặt hiện tại: <strong>{rescheduleTarget.washDate}</strong> · Đã dời {rescheduleTarget.rescheduleCount}/2 lần
          </p>
          <form className="inline-form" onSubmit={handleRescheduleSubmit}>
            <label>
              Ngày giặt mới{" "}
              <input type="date" value={newWashDate} onChange={(e) => setNewWashDate(e.target.value)} required />
            </label>
            <button type="submit">Xác nhận dời lịch</button>
            <button type="button" className="secondary" onClick={() => setRescheduleTarget(null)}>
              Đóng
            </button>
          </form>
        </div>
      )}

      {pickupTarget && (
        <div className="card">
          <h3>Khách lấy đồ – Đơn #{pickupTarget.id} ({pickupTarget.customer?.name})</h3>
          <p className="meta">
            Số kg: <strong>{pickupTarget.weightKg} kg</strong> · Tiền giặt: <strong>{money(pickupTarget.washFee)}</strong> · Hạn lấy: <strong>{pickupTarget.pickupDeadline}</strong>
          </p>
          <form className="inline-form" onSubmit={handlePickupSubmit}>
            <label>
              Thanh toán{" "}
              <select value={pickupPaymentMethod} onChange={(e) => setPickupPaymentMethod(e.target.value)}>
                <option value="CASH">Tiền mặt (CASH)</option>
                <option value="CARD">Thẻ (CARD)</option>
              </select>
            </label>
            <label>
              Thất lạc một phần (kg, tuỳ chọn){" "}
              <input
                type="number"
                min="0"
                max={Math.max(0, pickupTarget.weightKg - 1)}
                value={pickupLostWeightKg}
                onChange={(e) => setPickupLostWeightKg(e.target.value)}
              />
            </label>
            <button type="submit">Xác nhận lấy đồ</button>
            <button type="button" className="secondary" onClick={() => setPickupTarget(null)}>
              Đóng
            </button>
          </form>
        </div>
      )}

      {historyData && (
        <div className="card">
          <div className="card-header">
            <h3>Lịch sử dời lịch – Đơn #{historyData.order.id} ({historyData.order.customer?.name})</h3>
            <button type="button" className="secondary" onClick={() => setHistoryData(null)}>
              Đóng
            </button>
          </div>
          <p className="meta">
            Số lần đã dời: {historyData.order.rescheduleCount} · Tổng phí dời: {money(historyData.order.rescheduleFee)}
          </p>
          {historyData.history.length === 0 ? (
            <p className="meta">Chưa có bản ghi lịch sử dời lịch nào trong hệ thống cho đơn này.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Ngày giặt trước</th>
                  <th>Ngày giặt sau</th>
                  <th>Số ngày dời</th>
                  <th>Phí dời</th>
                  <th>Ngày dời</th>
                </tr>
              </thead>
              <tbody>
                {historyData.history.map((item) => (
                  <tr key={item.id}>
                    <td>{item.id}</td>
                    <td>{item.oldWashDate}</td>
                    <td>{item.newWashDate}</td>
                    <td>{item.movedDays}</td>
                    <td>{money(item.fee)}</td>
                    <td>{item.rescheduledDate}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <h3>Báo cáo theo khách (theo ngày lấy đồ)</h3>
        <form className="inline-form" onSubmit={handleLoadReport}>
          <label>
            Từ ngày{" "}
            <input
              type="date"
              value={reportRange.from}
              onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })}
              required
            />
          </label>
          <label>
            Đến ngày{" "}
            <input
              type="date"
              value={reportRange.to}
              onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })}
              required
            />
          </label>
          <button type="submit">Xem báo cáo</button>
        </form>
        {reportData && (
          <div style={{ marginTop: "12px" }}>
            <div className="meta">
              Khoảng ngày lấy: <strong>{reportData.from}</strong> đến <strong>{reportData.to}</strong> ({reportData.rows.length} khách)
            </div>
            {reportData.rows.length === 0 ? (
              <p className="meta">Không có đơn đã lấy nào trong khoảng ngày này.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Mã khách</th>
                    <th>Tên khách</th>
                    <th>Số đơn đã lấy</th>
                    <th>Số đơn lấy trễ</th>
                    <th>Tổng tiền</th>
                  </tr>
                </thead>
                <tbody>
                  {reportData.rows.map((row) => (
                    <tr key={row.customerId}>
                      <td>{row.customerId}</td>
                      <td>{row.customerName}</td>
                      <td>{row.pickedUpCount}</td>
                      <td>{row.lateCount}</td>
                      <td>{money(row.totalAmount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
