const state = {
  data: null,
  currentView: "dashboard",
  activeCheckoutSession: null,
  ratesInitialized: false
};

const viewMeta = {
  dashboard: ["Dashboard Overview", "Real-time metrics powered by SmartPark Java OOP backend"],
  vehicles: ["Vehicle Management", "Register & manage Bike, Car, and Truck subclasses"],
  layout: ["Automatic Parking Layout", "Green = Available • Red = Occupied • Yellow = Reserved"],
  pricing: ["Dynamic Pricing System", "Strategy Pattern — switch Standard, Peak Hour & Weekend pricing"],
  sessions: ["Parking Timers & Expiry", "Monitored live by Java ScheduledExecutorService thread"],
  checkout: ["Checkout & Payment", "Search vehicle, calculate final fee & generate digital receipt"],
  admin: ["Admin Panel & Java OOP", "Manage slots, history & revenue reports"]
};

const $ = (id) => document.getElementById(id);

function fmtCurrency(val) {
  return "₹" + Number(val || 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function fmtDuration(sec) {
  const neg = sec < 0;
  const s = Math.abs(Math.floor(sec));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  const core = h > 0 ? `${h}h ${m}m ${r}s` : `${m}m ${r}s`;
  return neg ? `-${core}` : core;
}

function fmtTime(iso) {
  if (!iso) return "—";
  return new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" });
}

function escapeHtml(str) {
  return String(str ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

function showToast(message, type = "info") {
  const el = document.createElement("div");
  el.className = `toast ${type}`;
  el.textContent = message;
  $("toastContainer").appendChild(el);
  setTimeout(() => el.remove(), 3500);
}

async function api(path, options = {}) {
  const apiBase = window.location.port === "8080" ? "" : "http://localhost:8080";
  const res = await fetch(`${apiBase}${path}`, {
    headers: { "Content-Type": "application/json" },
    ...options
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

// Navigation
document.querySelectorAll(".nav-item").forEach((btn) => {
  btn.addEventListener("click", () => {
    const view = btn.dataset.view;
    switchView(view);
    $("sidebar").classList.remove("open");
  });
});

function switchView(view) {
  state.currentView = view;
  document.querySelectorAll(".nav-item").forEach((b) => b.classList.toggle("active", b.dataset.view === view));
  document.querySelectorAll(".view").forEach((v) => v.classList.toggle("active", v.id === `view-${view}`));
  const [title, sub] = viewMeta[view] || viewMeta.dashboard;
  $("pageTitle").textContent = title;
  $("pageSubtitle").textContent = sub;
  if (state.data && view === "dashboard") {
    requestAnimationFrame(() => renderCharts(state.data));
  }
}

$("menuBtn").addEventListener("click", () => $("sidebar").classList.toggle("open"));
$("closeModalBtn").addEventListener("click", () => $("slotModal").classList.remove("open"));
$("slotModal").addEventListener("click", (e) => {
  if (e.target === $("slotModal")) $("slotModal").classList.remove("open");
});

// Fetch State
async function refreshState() {
  try {
    const data = await api("/api/state");
    state.data = data;
    renderAll(data);
  } catch (err) {
    $("sidebarThread").textContent = "Backend Disconnected";
  }
}

function renderAll(d) {
  $("topStrategyChip").textContent = `${d.currentStrategy.name} • ${d.currentStrategy.multiplier}x`;
  $("topClock").textContent = fmtTime(d.serverTime);
  $("sidebarThread").textContent = d.timer.running ? `${d.timer.threadName}` : "Timer Stopped";
  $("sidebarTicks").textContent = d.timer.tickCount;
  $("sessionThreadBadge").textContent = `${d.timer.threadName} • Tick #${d.timer.tickCount}`;

  const expCount = d.stats.expiredCount || 0;
  $("expiredBadge").style.display = expCount > 0 ? "inline-flex" : "none";
  $("expiredBadge").textContent = expCount;

  renderKPIs(d.stats);
  if (state.currentView === "dashboard") renderCharts(d);
  renderVehicles(d.vehicles);
  renderParkingLayout(d.slots);
  renderPricing(d);
  renderSessionsAndNotifs(d.activeSessions, d.notifications);
  renderAdmin(d);
}

function renderKPIs(s) {
  const cards = [
    { label: "Total Parking Slots", value: s.totalSlots, foot: `${s.reservedSlots} reserved bays`, icon: "▦", cls: "" },
    { label: "Available Slots", value: s.availableSlots, foot: "Ready for auto-allocation", icon: "✓", cls: "green" },
    { label: "Occupied Slots", value: s.occupiedSlots, foot: `${s.expiredCount} session(s) expired`, icon: "●", cls: "red" },
    { label: "Total Revenue", value: fmtCurrency(s.totalRevenue), foot: `Live: ${fmtCurrency(s.liveRevenue)} • Sample: ${fmtCurrency(s.sampleRevenue)}`, icon: "₹", cls: "green" },
    { label: "Currently Parked", value: s.parkedVehicles, foot: `${s.registeredVehiclesCount} total registered`, icon: "🚗", cls: "" },
    { label: "Occupancy Rate", value: `${s.occupancyPercentage}%`, foot: "Live bay utilization", icon: "%", cls: "yellow" }
  ];
  $("kpiGrid").innerHTML = cards.map((c) => `
    <div class="kpi-card">
      <div class="kpi-header"><span>${c.label}</span><div class="kpi-icon ${c.cls}">${c.icon}</div></div>
      <div class="kpi-value">${c.value}</div>
      <div class="kpi-foot">${c.foot}</div>
    </div>
  `).join("");
}

function setupCanvas(canvas) {
  const rect = canvas.parentElement.getBoundingClientRect();
  const w = Math.max(260, Math.floor(rect.width || 400));
  const h = 215;
  const dpr = window.devicePixelRatio || 1;
  canvas.width = w * dpr;
  canvas.height = h * dpr;
  canvas.style.width = w + "px";
  canvas.style.height = h + "px";
  const ctx = canvas.getContext("2d");
  ctx.scale(dpr, dpr);
  return { ctx, w, h };
}

function drawDonut(canvasId, legendId, segments, centerText, centerSub) {
  const canvas = $(canvasId);
  if (!canvas) return;
  const { ctx, w, h } = setupCanvas(canvas);
  const cx = w / 2, cy = h / 2, r = Math.min(w, h) * 0.36, thick = 22;
  const total = segments.reduce((a, b) => a + b.value, 0) || 1;
  let angle = -Math.PI / 2;

  ctx.lineWidth = thick;
  segments.forEach((seg) => {
    const slice = (seg.value / total) * Math.PI * 2;
    if (slice > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = seg.color;
      ctx.arc(cx, cy, r, angle, angle + slice - 0.03);
      ctx.stroke();
      angle += slice;
    }
  });
  if (segments.every((s) => s.value === 0)) {
    ctx.beginPath();
    ctx.strokeStyle = "#1e2f52";
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.stroke();
  }

  ctx.fillStyle = "#f1f5f9";
  ctx.font = "700 22px system-ui";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(centerText, cx, cy - 7);
  ctx.fillStyle = "#94a3b8";
  ctx.font = "500 11px system-ui";
  ctx.fillText(centerSub, cx, cy + 14);

  if (legendId) {
    $(legendId).innerHTML = segments.map((s) =>
      `<span class="legend-item"><span class="dot" style="background:${s.color}"></span>${s.label}: <b>${s.value}</b></span>`
    ).join("");
  }
}

function drawBarChart(canvasId, labels, values, colors, prefix = "") {
  const canvas = $(canvasId);
  if (!canvas) return;
  const { ctx, w, h } = setupCanvas(canvas);
  const padL = 48, padR = 16, padT = 22, padB = 34;
  const max = Math.max(...values, 10) * 1.18;
  const bw = (w - padL - padR) / labels.length;

  ctx.strokeStyle = "#1e2f52";
  ctx.lineWidth = 1;
  ctx.font = "11px system-ui";
  ctx.fillStyle = "#64748b";
  for (let i = 0; i <= 4; i++) {
    const y = padT + ((h - padT - padB) * i) / 4;
    ctx.beginPath();
    ctx.moveTo(padL, y);
    ctx.lineTo(w - padR, y);
    ctx.stroke();
    const val = Math.round(max * (1 - i / 4));
    ctx.textAlign = "right";
    ctx.fillText(prefix + val, padL - 6, y + 4);
  }

  labels.forEach((lbl, idx) => {
    const barW = Math.min(48, bw * 0.56);
    const x = padL + idx * bw + (bw - barW) / 2;
    const bh = (values[idx] / max) * (h - padT - padB);
    const y = h - padB - bh;
    ctx.fillStyle = colors[idx % colors.length];
    ctx.beginPath();
    ctx.roundRect ? ctx.roundRect(x, y, barW, bh, [6, 6, 0, 0]) : ctx.rect(x, y, barW, bh);
    ctx.fill();

    ctx.fillStyle = "#e2e8f0";
    ctx.textAlign = "center";
    ctx.font = "600 11px system-ui";
    ctx.fillText(prefix + Math.round(values[idx]), x + barW / 2, Math.max(12, y - 6));

    ctx.fillStyle = "#94a3b8";
    ctx.font = "11px system-ui";
    ctx.fillText(lbl, x + barW / 2, h - 12);
  });
}

function drawAreaChart(canvasId, dataPoints) {
  const canvas = $(canvasId);
  if (!canvas) return;
  const { ctx, w, h } = setupCanvas(canvas);
  const padL = 34, padR = 14, padT = 18, padB = 30;
  const max = Math.max(...dataPoints, 10) * 1.15;
  const step = (w - padL - padR) / (dataPoints.length - 1);

  ctx.strokeStyle = "#1e2f52";
  ctx.lineWidth = 1;
  for (let i = 0; i <= 3; i++) {
    const y = padT + ((h - padT - padB) * i) / 3;
    ctx.beginPath();
    ctx.moveTo(padL, y);
    ctx.lineTo(w - padR, y);
    ctx.stroke();
  }

  const grad = ctx.createLinearGradient(0, padT, 0, h - padB);
  grad.addColorStop(0, "rgba(56, 189, 248, 0.35)");
  grad.addColorStop(1, "rgba(56, 189, 248, 0.0)");

  ctx.beginPath();
  dataPoints.forEach((v, i) => {
    const x = padL + i * step;
    const y = h - padB - (v / max) * (h - padT - padB);
    if (i === 0) ctx.moveTo(x, y);
    else ctx.lineTo(x, y);
  });
  ctx.strokeStyle = "#38bdf8";
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.lineTo(padL + (dataPoints.length - 1) * step, h - padB);
  ctx.lineTo(padL, h - padB);
  ctx.closePath();
  ctx.fillStyle = grad;
  ctx.fill();

  ctx.fillStyle = "#94a3b8";
  ctx.font = "10.5px system-ui";
  ctx.textAlign = "center";
  [0, 4, 8, 12, 16, 20, 23].forEach((hr) => {
    const x = padL + hr * step;
    ctx.fillText(`${String(hr).padStart(2, "0")}:00`, x, h - 10);
  });
}

function renderCharts(d) {
  const s = d.stats;
  drawDonut("occupancyChart", "occupancyLegend", [
    { label: "Available", value: s.availableSlots, color: "#10b981" },
    { label: "Occupied", value: s.occupiedSlots, color: "#ef4444" },
    { label: "Reserved", value: s.reservedSlots, color: "#f59e0b" }
  ], `${s.occupancyPercentage}%`, "Occupied");

  const revByType = { BIKE: 0, CAR: 0, TRUCK: 0 };
  d.payments.forEach((p) => { revByType[p.vehicleType] = (revByType[p.vehicleType] || 0) + p.amountPaid; });
  drawBarChart("revenueChart",
    ["Bike", "Car", "Truck", "Live Rev", "Sample"],
    [revByType.BIKE, revByType.CAR, revByType.TRUCK, s.liveRevenue, s.sampleRevenue],
    ["#38bdf8", "#3b82f6", "#8b5cf6", "#10b981", "#64748b"], "₹");

  const vd = d.vehicleDistribution;
  drawDonut("vehicleChart", "vehicleLegend", [
    { label: "Bikes", value: vd.BIKE || 0, color: "#38bdf8" },
    { label: "Cars", value: vd.CAR || 0, color: "#3b82f6" },
    { label: "Trucks", value: vd.TRUCK || 0, color: "#f59e0b" }
  ], String(s.parkedVehicles), "Parked");

  drawAreaChart("peakChart", d.hourlyLoad || []);
}

function renderVehicles(vehicles) {
  const q = ($("vehicleSearch").value || "").trim().toLowerCase();
  const filtered = vehicles.filter((v) =>
    !q || v.registrationNumber.toLowerCase().includes(q) || v.ownerName.toLowerCase().includes(q)
  );
  $("vehiclesTableBody").innerHTML = filtered.map((v) => `
    <tr>
      <td class="mono"><b>${escapeHtml(v.registrationNumber)}</b></td>
      <td>${escapeHtml(v.ownerName)}</td>
      <td><span class="badge badge-blue">${v.type}</span></td>
      <td>${escapeHtml(v.contactNumber)}</td>
      <td class="mono">${fmtCurrency(v.hourlyRate)}</td>
      <td>${v.sampleData ? `<span class="badge badge-sample">Sample</span>` : `<span class="badge badge-live">Live</span>`}</td>
      <td>${v.currentlyParked ? `<span class="badge badge-red">Parked</span>` : `<span class="badge badge-green">Outside</span>`}</td>
      <td style="display:flex;gap:6px">
        ${!v.currentlyParked ? `<button class="btn btn-success btn-sm" onclick="quickPark('${escapeHtml(v.registrationNumber)}','${v.type}')">Park</button>` : ""}
        <button class="btn btn-danger btn-sm" onclick="removeVehicle('${escapeHtml(v.registrationNumber)}')">Remove</button>
      </td>
    </tr>
  `).join("") || `<tr><td colspan="8" style="color:var(--text-muted)">No matching vehicles found.</td></tr>`;
}

function renderParkingLayout(slots) {
  const groups = [
    ["BIKE", "Floor 1 • Zone A — Bike Bays (Compact)"],
    ["CAR", "Floor 1 • Zone B — Car Bays (Standard)"],
    ["TRUCK", "Floor 2 • Zone C — Truck Bays (Heavy)"]
  ];
  $("parkingZones").innerHTML = groups.map(([cat, title]) => {
    const items = slots.filter((s) => s.category === cat);
    const avail = items.filter((s) => s.status === "AVAILABLE").length;
    return `
      <div class="zone-block">
        <div class="zone-title"><span>${title}</span><span>${avail} / ${items.length} Available</span></div>
        <div class="slot-grid">
          ${items.map((s) => `
            <div class="slot-tile ${s.status}" onclick="openSlotModal('${escapeHtml(s.slotId)}')">
              <div class="slot-top">
                <span class="slot-id">${escapeHtml(s.slotId)}</span>
                <span class="slot-cat">${s.category}</span>
              </div>
              <div class="slot-plate">${s.vehicle ? escapeHtml(s.vehicle.registrationNumber) : "—"}</div>
              <div class="slot-state">${s.status}</div>
            </div>
          `).join("")}
        </div>
      </div>
    `;
  }).join("");
}

window.openSlotModal = function (slotId) {
  const slot = state.data?.slots.find((s) => s.slotId === slotId);
  if (!slot) return;
  $("modalSlotTitle").textContent = `Slot ${slot.slotId} (${slot.category} • ${slot.zone})`;
  if (slot.vehicle) {
    const v = slot.vehicle;
    $("modalBody").innerHTML = `
      <div class="receipt-box" style="margin-bottom:14px">
        <div class="receipt-row"><span>Status</span><span class="badge ${v.sessionStatus === "EXPIRED" ? "badge-yellow" : "badge-red"}">${v.sessionStatus || "OCCUPIED"}</span></div>
        <div class="receipt-row"><span>Record Type</span>${v.sampleData ? `<span class="badge badge-sample">Sample</span>` : `<span class="badge badge-live">Live</span>`}</div>
        <div class="receipt-row"><span>Vehicle No.</span><b class="mono">${escapeHtml(v.registrationNumber)}</b></div>
        <div class="receipt-row"><span>Owner</span><span>${escapeHtml(v.ownerName)}</span></div>
        <div class="receipt-row"><span>Contact</span><span>${escapeHtml(v.contactNumber)}</span></div>
        <div class="receipt-row"><span>Entry Time</span><span>${fmtTime(v.entryTime)}</span></div>
        <div class="receipt-row"><span>Elapsed</span><span class="mono">${fmtDuration(v.elapsedSeconds)}</span></div>
        <div class="receipt-row"><span>Remaining</span><span class="mono">${v.remainingSeconds < 0 ? "EXPIRED (" + fmtDuration(v.remainingSeconds) + ")" : fmtDuration(v.remainingSeconds)}</span></div>
        <div class="receipt-row"><span>Strategy</span><span>${escapeHtml(v.strategyName)}</span></div>
        <div class="receipt-row receipt-total"><span>Running Fee</span><span>${fmtCurrency(v.runningFee)}</span></div>
      </div>
      <div style="display:flex;gap:10px;justify-content:flex-end">
        <button class="btn" onclick="goCheckout('${escapeHtml(v.registrationNumber)}')">Proceed to Checkout</button>
      </div>
    `;
  } else {
    $("modalBody").innerHTML = `
      <p style="color:var(--text-muted);margin-bottom:16px">Slot <b>${escapeHtml(slot.slotId)}</b> is currently <b>${slot.status}</b>.</p>
      <div style="display:flex;gap:10px;flex-wrap:wrap">
        <button class="btn btn-secondary" onclick="toggleSlotStatus('${escapeHtml(slot.slotId)}','${slot.status === "AVAILABLE" ? "RESERVED" : "AVAILABLE"}')">
          Mark as ${slot.status === "AVAILABLE" ? "Reserved" : "Available"}
        </button>
      </div>
    `;
  }
  $("slotModal").classList.add("open");
};

function renderPricing(d) {
  $("strategyCards").innerHTML = d.strategies.map((ps) => `
    <div class="strategy-card ${ps.active ? "active" : ""}" onclick="selectStrategy('${ps.id}')">
      <div style="display:flex;justify-content:space-between;align-items:center">
        <b>${escapeHtml(ps.name)}</b>
        ${ps.active ? `<span class="badge badge-green">ACTIVE</span>` : `<span class="badge badge-blue">Select</span>`}
      </div>
      <div class="strategy-mult">${ps.multiplier}x</div>
      <div style="font-size:12px;color:var(--text-muted)">${escapeHtml(ps.description)}</div>
    </div>
  `).join("");

  if (!state.ratesInitialized) {
    $("rateBike").value = d.hourlyRates.BIKE;
    $("rateCar").value = d.hourlyRates.CAR;
    $("rateTruck").value = d.hourlyRates.TRUCK;
    state.ratesInitialized = true;
  }

  updateEstimator(d);
}

function updateEstimator(d = state.data) {
  if (!d) return;
  const type = $("estType").value;
  const hours = Math.max(0.25, Number($("estHours").value) || 1);
  const base = d.hourlyRates[type] || 50;
  const mult = d.currentStrategy.multiplier;
  const total = Math.round(base * hours * mult * 100) / 100;
  $("estimatorOutput").innerHTML = `
    <div class="receipt-row"><span>Base Hourly Price (${type})</span><span>${fmtCurrency(base)}</span></div>
    <div class="receipt-row"><span>Current Pricing Strategy</span><span>${escapeHtml(d.currentStrategy.name)} (${mult}x)</span></div>
    <div class="receipt-row"><span>Parking Duration</span><span>${hours} hrs</span></div>
    <div class="receipt-row receipt-total"><span>Estimated Parking Fee</span><span>${fmtCurrency(total)}</span></div>
  `;
}

function renderSessionsAndNotifs(sessions, notifs) {
  $("sessionsTableBody").innerHTML = sessions.map((s) => `
    <tr>
      <td><b class="mono">${escapeHtml(s.registrationNumber)}</b><div style="font-size:11px;color:var(--text-muted)">${escapeHtml(s.ownerName)} • ${s.vehicleType}</div></td>
      <td class="mono">${escapeHtml(s.slotId)}</td>
      <td class="mono">${fmtDuration(s.elapsedSeconds)}</td>
      <td class="mono">${s.remainingSeconds <= 0 ? `<span style="color:var(--yellow)">Over by ${fmtDuration(Math.abs(s.remainingSeconds))}</span>` : fmtDuration(s.remainingSeconds)}<div style="font-size:10.5px;color:var(--text-dim)">Exp: ${fmtTime(s.expectedExpiryTime)}</div></td>
      <td class="mono" style="color:var(--green)">${fmtCurrency(s.runningFee)}</td>
      <td>${s.status === "EXPIRED" ? `<span class="badge badge-yellow">EXPIRED</span>` : `<span class="badge badge-green">ACTIVE</span>`} ${s.sampleData ? `<span class="badge badge-sample">Sample</span>` : ""}</td>
      <td><button class="btn btn-sm" onclick="goCheckout('${escapeHtml(s.registrationNumber)}')">Checkout</button></td>
    </tr>
  `).join("") || `<tr><td colspan="7" style="color:var(--text-muted)">No active parking sessions.</td></tr>`;

  $("notifList").innerHTML = notifs.map((n) => `
    <div class="notif-item ${n.level}">
      <div><b>[${escapeHtml(n.type)}]</b> ${escapeHtml(n.message)}</div>
      <div class="notif-time">${fmtTime(n.timestamp)}</div>
    </div>
  `).join("");
}

function renderAdmin(d) {
  $("adminSlotsBody").innerHTML = d.slots.map((s) => `
    <tr>
      <td class="mono"><b>${escapeHtml(s.slotId)}</b></td>
      <td>${s.category}</td>
      <td>${escapeHtml(s.zone)}</td>
      <td><span class="badge ${s.status === "AVAILABLE" ? "badge-green" : s.status === "OCCUPIED" ? "badge-red" : "badge-yellow"}">${s.status}</span></td>
      <td style="display:flex;gap:6px">
        ${s.status !== "OCCUPIED" ? `
          <button class="btn btn-secondary btn-sm" onclick="toggleSlotStatus('${escapeHtml(s.slotId)}','${s.status === "AVAILABLE" ? "RESERVED" : "AVAILABLE"}')">${s.status === "AVAILABLE" ? "Reserve" : "Unreserve"}</button>
          <button class="btn btn-danger btn-sm" onclick="deleteSlot('${escapeHtml(s.slotId)}')">Delete</button>
        ` : `<span style="font-size:11px;color:var(--text-dim)">In use</span>`}
      </td>
    </tr>
  `).join("");

  $("revenueSummaryBadges").innerHTML = `
    <span class="badge badge-green">Total: ${fmtCurrency(d.stats.totalRevenue)}</span>
    <span class="badge badge-live">Live: ${fmtCurrency(d.stats.liveRevenue)}</span>
    <span class="badge badge-sample">Sample: ${fmtCurrency(d.stats.sampleRevenue)}</span>
  `;

  $("historyTableBody").innerHTML = d.payments.map((p) => `
    <tr>
      <td class="mono">${escapeHtml(p.receiptId)}</td>
      <td class="mono"><b>${escapeHtml(p.registrationNumber)}</b></td>
      <td class="mono">${escapeHtml(p.slotId)}</td>
      <td>${escapeHtml(p.strategyName)}</td>
      <td class="mono">${p.durationHours}h</td>
      <td>${escapeHtml(p.paymentMethod)}</td>
      <td class="mono" style="color:var(--green)"><b>${fmtCurrency(p.amountPaid)}</b></td>
      <td>${p.sampleData ? `<span class="badge badge-sample">Sample</span>` : `<span class="badge badge-live">Live</span>`}</td>
      <td><button class="btn btn-secondary btn-sm" onclick="showReceiptById('${escapeHtml(p.receiptId)}')">View</button></td>
    </tr>
  `).join("");
}

function renderCheckoutPreview(s) {
  if (!s) {
    $("checkoutPreview").innerHTML = `<div style="color:var(--text-muted)">Search an active vehicle registration number to calculate its final fee.</div>`;
    return;
  }
  $("checkoutPreview").innerHTML = `
    <div class="receipt-box" style="margin-bottom:14px">
      <div class="receipt-row"><span>Vehicle Number</span><b class="mono">${escapeHtml(s.registrationNumber)}</b></div>
      <div class="receipt-row"><span>Owner</span><span>${escapeHtml(s.ownerName)}</span></div>
      <div class="receipt-row"><span>Allocated Slot</span><span class="mono">${escapeHtml(s.slotId)}</span></div>
      <div class="receipt-row"><span>Entry Time</span><span>${fmtTime(s.entryTime)}</span></div>
      <div class="receipt-row"><span>Total Duration</span><span class="mono">${fmtDuration(s.elapsedSeconds)} (${s.durationHours} hrs)</span></div>
      <div class="receipt-row"><span>Base Hourly Rate</span><span>${fmtCurrency(s.baseHourlyRate)}/hr</span></div>
      <div class="receipt-row"><span>Applied Strategy</span><span>${escapeHtml(s.strategyName)} (${s.multiplier}x)</span></div>
      <div class="receipt-row receipt-total"><span>Final Parking Fee</span><span>${fmtCurrency(s.runningFee)}</span></div>
    </div>
    <div style="display:flex;gap:10px;align-items:center;flex-wrap:wrap">
      <select id="payMethod">
        <option value="UPI">UPI</option>
        <option value="CARD">Card</option>
        <option value="FASTAG">FASTag</option>
        <option value="CASH">Cash</option>
      </select>
      <button class="btn btn-success" onclick="completeCheckout('${escapeHtml(s.registrationNumber)}')">Complete Checkout &amp; Release Slot</button>
    </div>
  `;
}

window.showReceiptById = function (receiptId) {
  const p = state.data?.payments.find((item) => item.receiptId === receiptId);
  if (p) window.showReceipt(p);
};

window.showReceipt = function (p) {
  switchView("checkout");
  $("receiptPreview").innerHTML = `
    <div class="receipt-box">
      <div style="text-align:center;margin-bottom:12px">
        <div style="font-size:17px;font-weight:700;color:var(--blue-light)">SMARTPARK DIGITAL RECEIPT</div>
        <div style="font-size:11px;color:var(--text-muted)">Receipt ID: ${escapeHtml(p.receiptId)}</div>
      </div>
      <div class="receipt-row"><span>Record Source</span>${p.sampleData ? "SAMPLE DATA" : "LIVE TRANSACTION"}</div>
      <div class="receipt-row"><span>Vehicle No.</span><b>${escapeHtml(p.registrationNumber)}</b></div>
      <div class="receipt-row"><span>Owner</span><span>${escapeHtml(p.ownerName)}</span></div>
      <div class="receipt-row"><span>Category / Slot</span><span>${p.vehicleType} / ${escapeHtml(p.slotId)}</span></div>
      <div class="receipt-row"><span>Entry Time</span><span>${fmtTime(p.entryTime)}</span></div>
      <div class="receipt-row"><span>Exit Time</span><span>${fmtTime(p.exitTime)}</span></div>
      <div class="receipt-row"><span>Duration</span><span>${p.durationHours} hrs</span></div>
      <div class="receipt-row"><span>Pricing Strategy</span><span>${escapeHtml(p.strategyName)} (${p.multiplier}x)</span></div>
      <div class="receipt-row"><span>Base Hourly Rate</span><span>${fmtCurrency(p.baseHourlyRate)}</span></div>
      <div class="receipt-row"><span>Payment Method</span><span>${escapeHtml(p.paymentMethod)}</span></div>
      <div class="receipt-row receipt-total"><span>TOTAL PAID</span><span>${fmtCurrency(p.amountPaid)}</span></div>
      <div style="text-align:center;font-size:11px;color:var(--text-dim);margin-top:12px">Thank you for using SmartPark! Slot ${escapeHtml(p.slotId)} is now released.</div>
    </div>
  `;
};

// Actions
window.selectStrategy = async function (strategyId) {
  try {
    await api("/api/pricing/strategy", { method: "POST", body: JSON.stringify({ strategyId }) });
    showToast(`Pricing strategy updated to ${strategyId}.`, "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
};

window.removeVehicle = async function (reg) {
  try {
    await api(`/api/vehicles/${encodeURIComponent(reg)}`, { method: "DELETE" });
    showToast(`Removed vehicle ${reg}.`, "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
};

window.quickPark = function (reg, type) {
  $("parkReg").value = reg;
  $("parkType").value = type;
  switchView("layout");
};

window.goCheckout = async function (reg) {
  $("slotModal").classList.remove("open");
  $("checkoutSearch").value = reg;
  switchView("checkout");
  try {
    const session = await api(`/api/checkout/lookup?reg=${encodeURIComponent(reg)}`);
    state.activeCheckoutSession = session;
    renderCheckoutPreview(session);
  } catch (err) { showToast(err.message, "error"); }
};

window.completeCheckout = async function (reg) {
  const method = $("payMethod")?.value || "UPI";
  try {
    const receipt = await api("/api/checkout", {
      method: "POST",
      body: JSON.stringify({ registrationNumber: reg, paymentMethod: method })
    });
    showToast(`Checkout complete! Receipt ${receipt.receiptId} generated.`, "success");
    state.activeCheckoutSession = null;
    renderCheckoutPreview(null);
    window.showReceipt(receipt);
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
};

window.toggleSlotStatus = async function (slotId, status) {
  try {
    await api(`/api/slots/${encodeURIComponent(slotId)}/status`, { method: "POST", body: JSON.stringify({ status }) });
    $("slotModal").classList.remove("open");
    showToast(`Slot ${slotId} marked as ${status}.`, "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
};

window.deleteSlot = async function (slotId) {
  try {
    await api(`/api/slots/${encodeURIComponent(slotId)}`, { method: "DELETE" });
    showToast(`Deleted slot ${slotId}.`, "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
};

// Form Listeners
$("registerForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    await api("/api/vehicles", {
      method: "POST",
      body: JSON.stringify({
        ownerName: $("regOwner").value,
        registrationNumber: $("regNumber").value,
        type: $("regType").value,
        contactNumber: $("regContact").value
      })
    });
    e.target.reset();
    showToast("Vehicle registered in Java ParkingManager!", "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
});

$("vehicleSearch").addEventListener("input", () => {
  if (state.data) renderVehicles(state.data.vehicles);
});

$("parkForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    const ses = await api("/api/park", {
      method: "POST",
      body: JSON.stringify({
        registrationNumber: $("parkReg").value,
        ownerName: $("parkOwner").value || "Walk-in Driver",
        type: $("parkType").value,
        contactNumber: $("parkContact").value || "N/A",
        plannedDurationMinutes: Number($("parkDuration").value) || 60
      })
    });
    e.target.reset();
    $("parkDuration").value = 60;
    showToast(`Auto-allocated slot ${ses.slotId} for ${ses.registrationNumber}!`, "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
});

$("ratesForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    await api("/api/pricing/rates", { method: "POST", body: JSON.stringify({ vehicleType: "BIKE", rate: Number($("rateBike").value) }) });
    await api("/api/pricing/rates", { method: "POST", body: JSON.stringify({ vehicleType: "CAR", rate: Number($("rateCar").value) }) });
    await api("/api/pricing/rates", { method: "POST", body: JSON.stringify({ vehicleType: "TRUCK", rate: Number($("rateTruck").value) }) });
    showToast("Hourly rates updated in Java backend!", "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
});

$("estType").addEventListener("change", () => updateEstimator());
$("estHours").addEventListener("input", () => updateEstimator());

$("lookupForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    const session = await api(`/api/checkout/lookup?reg=${encodeURIComponent($("checkoutSearch").value.trim())}`);
    state.activeCheckoutSession = session;
    renderCheckoutPreview(session);
  } catch (err) {
    renderCheckoutPreview(null);
    showToast(err.message, "error");
  }
});

$("addSlotForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    await api("/api/slots", {
      method: "POST",
      body: JSON.stringify({
        slotId: $("newSlotId").value,
        category: $("newSlotCat").value,
        floor: Number($("newSlotFloor").value) || 1,
        status: $("newSlotStatus").value
      })
    });
    e.target.reset();
    showToast("New parking slot added!", "success");
    await refreshState();
  } catch (err) { showToast(err.message, "error"); }
});

window.addEventListener("resize", () => {
  if (state.data && state.currentView === "dashboard") renderCharts(state.data);
});

refreshState();
setInterval(refreshState, 1000);
