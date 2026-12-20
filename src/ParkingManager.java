import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class ParkingManager {
    private final ParkingLot parkingLot = new ParkingLot("SmartPark Central Plaza");
    private final Map<String, Vehicle> registeredVehicles = new ConcurrentHashMap<>();
    private final Map<String, ParkingSession> activeSessions = new ConcurrentHashMap<>();
    private final List<ParkingSession> sessionHistory = new CopyOnWriteArrayList<>();
    private final List<Payment> payments = new CopyOnWriteArrayList<>();
    private final Map<String, PricingStrategy> pricingStrategies = new LinkedHashMap<>();
    private final Map<VehicleType, Double> hourlyRates = new EnumMap<>(VehicleType.class);
    private final List<Map<String, Object>> notifications = new CopyOnWriteArrayList<>();
    private final AtomicInteger sessionSeq = new AtomicInteger(1001);
    private final AtomicInteger notifSeq = new AtomicInteger(1);

    private volatile PricingStrategy currentStrategy;
    private final ParkingTimer parkingTimer;
    private final DatabaseManager db;

    public ParkingManager() {
        this.db = new DatabaseManager();

        pricingStrategies.put("STANDARD", new StandardPricing());
        pricingStrategies.put("PEAK", new PeakHourPricing());
        pricingStrategies.put("WEEKEND", new WeekendPricing());
        this.currentStrategy = pricingStrategies.get("STANDARD");

        hourlyRates.put(VehicleType.BIKE, 20.0);
        hourlyRates.put(VehicleType.CAR, 50.0);
        hourlyRates.put(VehicleType.TRUCK, 90.0);

        if (db.isConnected() && !db.isDatabaseEmpty()) {
            loadFromDatabase();
        } else {
            seedInitialData();
        }

        this.parkingTimer = new ParkingTimer(this);
        this.parkingTimer.start();
    }

    private void loadFromDatabase() {
        Map<String, String> settings = db.loadSettings();
        String savedStrategy = settings.get("active_strategy");
        if (savedStrategy != null && pricingStrategies.containsKey(savedStrategy)) {
            this.currentStrategy = pricingStrategies.get(savedStrategy);
        }
        int nextSeq = 1001;
        if (settings.containsKey("next_session_seq")) {
            try {
                nextSeq = Math.max(nextSeq, Integer.parseInt(settings.get("next_session_seq")));
            } catch (NumberFormatException ignored) {
            }
        }

        Map<VehicleType, Double> savedRates = db.loadHourlyRates();
        hourlyRates.putAll(savedRates);

        for (ParkingSlot slot : db.loadSlots()) {
            parkingLot.addSlot(slot);
        }

        for (Vehicle v : db.loadVehicles()) {
            registeredVehicles.put(v.getRegistrationNumber(), v);
        }

        List<ParkingSession> allSessions = db.loadSessions(registeredVehicles, pricingStrategies, currentStrategy);
        for (ParkingSession s : allSessions) {
            String sid = s.getSessionId();
            if (sid != null && sid.startsWith("SES-")) {
                try {
                    nextSeq = Math.max(nextSeq, Integer.parseInt(sid.substring(4)) + 1);
                } catch (NumberFormatException ignored) {
                }
            }
            if (s.getStatus() == SessionStatus.COMPLETED) {
                sessionHistory.add(s);
            } else {
                activeSessions.put(s.getSessionId(), s);
                try {
                    ParkingSlot slot = parkingLot.getSlotOrThrow(s.getSlotId());
                    slot.hydrate(s.getVehicle(), s.getSessionId(), SlotStatus.OCCUPIED);
                } catch (ParkingException ex) {
                    System.err.println("[ParkingManager] Warning: slot missing for active session " + s.getSessionId() + ": " + ex.getMessage());
                }
            }
        }
        sessionSeq.set(nextSeq);

        payments.addAll(db.loadPayments());

        List<Map<String, Object>> loadedNotifs = db.loadNotifications(40);
        notifications.addAll(loadedNotifs);
        int maxNotifId = 0;
        for (Map<String, Object> n : loadedNotifs) {
            Object idObj = n.get("id");
            if (idObj instanceof Number num) {
                maxNotifId = Math.max(maxNotifId, num.intValue());
            }
        }
        notifSeq.set(maxNotifId + 1);

        addNotification("SYSTEM", "Loaded " + parkingLot.getTotalSlots() + " slots, " + activeSessions.size() +
                " active sessions, and " + payments.size() + " receipts from MySQL (JDBC).", "info");
    }

    private Vehicle createVehicleInstance(VehicleType type, String reg, String owner, String contact, boolean sampleData) {
        return switch (type) {
            case BIKE -> new Bike(reg, owner, contact, sampleData);
            case CAR -> new Car(reg, owner, contact, sampleData);
            case TRUCK -> new Truck(reg, owner, contact, sampleData);
        };
    }

    private void seedInitialData() {
        for (int i = 1; i <= 8; i++) {
            parkingLot.addSlot(new ParkingSlot(String.format("B-%d", 100 + i), VehicleType.BIKE, 1, "Zone A", SlotStatus.AVAILABLE));
        }
        for (int i = 1; i <= 10; i++) {
            SlotStatus st = (i == 10) ? SlotStatus.RESERVED : SlotStatus.AVAILABLE;
            parkingLot.addSlot(new ParkingSlot(String.format("C-%d", 100 + i), VehicleType.CAR, 1, "Zone B", st));
        }
        for (int i = 1; i <= 6; i++) {
            SlotStatus st = (i == 6) ? SlotStatus.RESERVED : SlotStatus.AVAILABLE;
            parkingLot.addSlot(new ParkingSlot(String.format("T-%d", 200 + i), VehicleType.TRUCK, 2, "Zone C", st));
        }

        Instant now = Instant.now();
        seedActiveSession("KA-01-MJ-4821", "Aarav Sharma", "+91-9845011223", VehicleType.CAR, now.minus(Duration.ofMinutes(95)), 180, pricingStrategies.get("STANDARD"));
        seedActiveSession("KA-05-NB-2190", "Priya Nair", "+91-9900122334", VehicleType.CAR, now.minus(Duration.ofMinutes(118)), 120, pricingStrategies.get("PEAK"));
        seedActiveSession("MH-12-TR-7745", "Rohan Kulkarni", "+91-9822334455", VehicleType.TRUCK, now.minus(Duration.ofMinutes(62)), 180, pricingStrategies.get("STANDARD"));
        seedActiveSession("KA-03-BK-3310", "Sneha Iyer", "+91-9741556677", VehicleType.BIKE, now.minus(Duration.ofMinutes(44)), 90, pricingStrategies.get("STANDARD"));
        seedActiveSession("DL-08-EV-9042", "Vikram Menon", "+91-9811229900", VehicleType.CAR, now.minus(Duration.ofMinutes(25)), 120, pricingStrategies.get("WEEKEND"));
        seedActiveSession("TN-09-BK-6120", "Kavya Rao", "+91-9444001122", VehicleType.BIKE, now.minus(Duration.ofMinutes(130)), 120, pricingStrategies.get("PEAK"));

        seedCompletedSession("KA-01-AB-1024", "Deepak Verma", "+91-9845110022", VehicleType.CAR, now.minus(Duration.ofHours(6)), 180, pricingStrategies.get("STANDARD"), "UPI");
        seedCompletedSession("KA-02-CD-5521", "Meera Joshi", "+91-9880223311", VehicleType.BIKE, now.minus(Duration.ofHours(5)), 120, pricingStrategies.get("PEAK"), "CARD");
        seedCompletedSession("MH-14-GH-8890", "Sanjay Patel", "+91-9820445566", VehicleType.TRUCK, now.minus(Duration.ofHours(4)), 240, pricingStrategies.get("STANDARD"), "FASTAG");
        seedCompletedSession("KA-04-JK-3498", "Ananya Das", "+91-9901778899", VehicleType.CAR, now.minus(Duration.ofHours(3)), 150, pricingStrategies.get("WEEKEND"), "UPI");
        seedCompletedSession("TS-07-LM-7712", "Karthik Reddy", "+91-9849003344", VehicleType.CAR, now.minus(Duration.ofHours(2)), 90, pricingStrategies.get("PEAK"), "CARD");

        if (db.isConnected()) {
            db.saveSetting("active_strategy", currentStrategy.getId());
            for (Map.Entry<VehicleType, Double> entry : hourlyRates.entrySet()) {
                db.saveHourlyRate(entry.getKey(), entry.getValue());
            }
            for (ParkingSlot slot : parkingLot.getAllSlots()) {
                db.saveSlot(slot);
            }
            for (Vehicle v : registeredVehicles.values()) {
                db.saveVehicle(v);
            }
            for (ParkingSession s : sessionHistory) {
                db.saveSession(s);
            }
            for (ParkingSession s : activeSessions.values()) {
                db.saveSession(s);
            }
            for (Payment p : payments) {
                db.savePayment(p);
            }
            db.saveSetting("next_session_seq", String.valueOf(sessionSeq.get()));
        }

        String sourceNote = db.isConnected() ? " and saved to MySQL (JDBC)." : " (in-memory mode).";
        addNotification("SYSTEM", "SmartPark loaded 24 slots, 6 active sample sessions, and 5 sample receipts" + sourceNote, "info");
    }

    private void seedActiveSession(String reg, String owner, String contact, VehicleType type,
                                   Instant entryTime, int plannedMinutes, PricingStrategy strategy) {
        Vehicle v = createVehicleInstance(type, reg, owner, contact, true);
        registeredVehicles.put(v.getRegistrationNumber(), v);
        String sessionId = "SES-" + sessionSeq.getAndIncrement();
        ParkingSlot slot = parkingLot.allocateSlotFor(v, sessionId);
        ParkingSession session = new ParkingSession(sessionId, v, slot.getSlotId(), entryTime,
                plannedMinutes, strategy, hourlyRates.get(type), true);
        if (!Instant.now().isBefore(session.getExpectedExpiryTime())) {
            session.checkAndMarkExpired(Instant.now());
        }
        activeSessions.put(sessionId, session);
    }

    private void seedCompletedSession(String reg, String owner, String contact, VehicleType type,
                                      Instant entryTime, int durationMinutes, PricingStrategy strategy, String method) {
        Vehicle v = createVehicleInstance(type, reg, owner, contact, true);
        registeredVehicles.put(v.getRegistrationNumber(), v);
        String sessionId = "SES-" + sessionSeq.getAndIncrement();
        String slotId = switch (type) {
            case BIKE -> "B-108";
            case CAR -> "C-109";
            case TRUCK -> "T-205";
        };
        ParkingSession session = new ParkingSession(sessionId, v, slotId, entryTime,
                durationMinutes, strategy, hourlyRates.get(type), true);
        Payment payment = Payment.processPayment(session, entryTime.plus(Duration.ofMinutes(durationMinutes)), method);
        sessionHistory.add(0, session);
        payments.add(0, payment);
    }

    public synchronized Vehicle registerVehicle(String reg, String owner, String typeStr, String contact) {
        VehicleType type = VehicleType.fromString(typeStr);
        String key = reg == null ? "" : reg.trim().toUpperCase();
        if (key.isEmpty()) throw new ParkingException("Vehicle registration number is required.");
        if (registeredVehicles.containsKey(key)) {
            throw new ParkingException("Vehicle " + key + " is already registered.", 409);
        }
        Vehicle vehicle = createVehicleInstance(type, key, owner, contact, false);
        registeredVehicles.put(key, vehicle);
        db.saveVehicle(vehicle);
        addNotification("VEHICLE", "Registered " + type.getDisplayName() + " " + key + " (" + vehicle.getOwnerName() + ")", "success");
        return vehicle;
    }

    public synchronized void deleteVehicle(String reg) {
        String key = reg.trim().toUpperCase();
        Vehicle v = registeredVehicles.get(key);
        if (v == null) throw new ParkingException("Vehicle not found: " + key, 404);
        boolean parked = activeSessions.values().stream().anyMatch(s -> s.getVehicle().getRegistrationNumber().equals(key));
        if (parked) throw new ParkingException("Cannot remove " + key + " while it is currently parked.", 409);
        registeredVehicles.remove(key);
        db.deleteVehicle(key);
    }

    public synchronized ParkingSession parkVehicle(String reg, String owner, String typeStr, String contact,
                                                   int plannedMinutes, String preferredSlotId) {
        String key = reg == null ? "" : reg.trim().toUpperCase();
        if (key.isEmpty()) throw new ParkingException("Vehicle registration number is required.");
        if (activeSessions.values().stream().anyMatch(s -> s.getVehicle().getRegistrationNumber().equals(key))) {
            throw new ParkingException("Vehicle " + key + " is already parked in an active session.", 409);
        }
        Vehicle vehicle = registeredVehicles.get(key);
        if (vehicle == null) {
            VehicleType type = VehicleType.fromString(typeStr);
            vehicle = createVehicleInstance(type, key, owner, contact, false);
            registeredVehicles.put(key, vehicle);
        }
        String sessionId = "SES-" + sessionSeq.getAndIncrement();
        ParkingSlot slot;
        if (preferredSlotId != null && !preferredSlotId.trim().isEmpty()) {
            parkingLot.allocateSpecificSlot(preferredSlotId.trim().toUpperCase(), vehicle, sessionId);
            slot = parkingLot.getSlotOrThrow(preferredSlotId.trim().toUpperCase());
        } else {
            slot = parkingLot.allocateSlotFor(vehicle, sessionId);
        }
        int minutes = Math.max(1, plannedMinutes);
        double rate = hourlyRates.get(vehicle.getType());
        ParkingSession session = new ParkingSession(sessionId, vehicle, slot.getSlotId(),
                Instant.now(), minutes, currentStrategy, rate, false);
        activeSessions.put(sessionId, session);
        db.persistParkingTransaction(vehicle, slot, session, sessionSeq.get());
        addNotification("ALLOCATION", vehicle.getRegistrationNumber() + " auto-assigned to slot " + slot.getSlotId(), "success");
        return session;
    }

    public synchronized ParkingSession findActiveSessionByReg(String reg) {
        String key = reg == null ? "" : reg.trim().toUpperCase();
        return activeSessions.values().stream()
                .filter(s -> s.getVehicle().getRegistrationNumber().equals(key))
                .findFirst()
                .orElseThrow(() -> new ParkingException("No active parking session found for " + key, 404));
    }

    public synchronized Payment checkoutVehicle(String reg, String paymentMethod) {
        ParkingSession session = findActiveSessionByReg(reg);
        Instant exitTime = Instant.now();
        Payment payment = Payment.processPayment(session, exitTime, paymentMethod);
        activeSessions.remove(session.getSessionId());
        sessionHistory.add(0, session);
        payments.add(0, payment);
        parkingLot.releaseSlot(session.getSlotId());
        ParkingSlot releasedSlot = parkingLot.getSlotOrThrow(session.getSlotId());
        db.persistCheckoutTransaction(session, payment, releasedSlot);
        addNotification("CHECKOUT", session.getVehicle().getRegistrationNumber() + " checked out from " +
                session.getSlotId() + " (₹" + String.format("%.2f", payment.getAmountPaid()) + ")", "info");
        return payment;
    }

    public void monitorExpiredSessions() {
        Instant now = Instant.now();
        for (ParkingSession session : activeSessions.values()) {
            if (session.checkAndMarkExpired(now)) {
                db.updateSessionExpiry(session);
                String msg = "Parking expired for " + session.getVehicle().getRegistrationNumber() +
                        " in slot " + session.getSlotId() + " (detected by " + Thread.currentThread().getName() + ").";
                addNotification("EXPIRY", msg, "warning");
            }
        }
    }

    public synchronized void setActiveStrategy(String strategyId) {
        String key = strategyId == null ? "" : strategyId.trim().toUpperCase();
        PricingStrategy strategy = pricingStrategies.get(key);
        if (strategy == null) {
            throw new ParkingException("Unknown pricing strategy: " + strategyId);
        }
        this.currentStrategy = strategy;
        db.saveSetting("active_strategy", strategy.getId());
        addNotification("PRICING", "Active pricing strategy switched to " + strategy.getName() +
                " (" + strategy.getMultiplier() + "x)", "info");
    }

    public synchronized void updateHourlyRate(String typeStr, double rate) {
        VehicleType type = VehicleType.fromString(typeStr);
        if (rate <= 0 || rate > 10000) {
            throw new ParkingException("Hourly rate must be between ₹1 and ₹10,000.");
        }
        double rounded = Math.round(rate * 100.0) / 100.0;
        hourlyRates.put(type, rounded);
        db.saveHourlyRate(type, rounded);
        addNotification("PRICING", "Updated base hourly rate for " + type.getDisplayName() + " to ₹" +
                String.format("%.2f", hourlyRates.get(type)), "info");
    }

    public synchronized ParkingSlot addSlot(String slotId, String categoryStr, int floor, String zone, String statusStr) {
        if (slotId == null || slotId.trim().isEmpty()) throw new ParkingException("Slot ID is required.");
        VehicleType category = VehicleType.fromString(categoryStr);
        SlotStatus status = "RESERVED".equalsIgnoreCase(statusStr) ? SlotStatus.RESERVED : SlotStatus.AVAILABLE;
        ParkingSlot slot = new ParkingSlot(slotId.trim().toUpperCase(), category, Math.max(1, floor),
                (zone == null || zone.trim().isEmpty()) ? "Zone " + Math.max(1, floor) : zone.trim(), status);
        parkingLot.addSlot(slot);
        db.saveSlot(slot);
        addNotification("ADMIN", "Added new parking slot " + slot.getSlotId() + " (" + category.getDisplayName() + ")", "success");
        return slot;
    }

    public synchronized ParkingSlot updateSlotStatus(String slotId, String statusStr) {
        ParkingSlot slot = parkingLot.getSlotOrThrow(slotId.trim().toUpperCase());
        SlotStatus status;
        try {
            status = SlotStatus.valueOf(statusStr.trim().toUpperCase());
        } catch (Exception ex) {
            throw new ParkingException("Invalid slot status: " + statusStr);
        }
        slot.setStatusManually(status);
        db.saveSlot(slot);
        return slot;
    }

    public synchronized void removeSlot(String slotId) {
        String id = slotId.trim().toUpperCase();
        parkingLot.removeSlot(id);
        db.deleteSlot(id);
    }

    private void addNotification(String type, String message, String level) {
        Instant now = Instant.now();
        int dbId = db.saveNotification(type, message, level, now);
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", dbId > 0 ? dbId : notifSeq.getAndIncrement());
        n.put("type", type);
        n.put("message", message);
        n.put("level", level);
        n.put("timestamp", now.toString());
        notifications.add(0, n);
        if (notifications.size() > 40) notifications.remove(notifications.size() - 1);
    }

    public Map<String, Object> getDatabaseStatus() {
        return db.getStatusInfo();
    }

    public Map<String, Object> getDashboardSnapshot() {
        Instant now = Instant.now();
        List<ParkingSlot> allSlots = parkingLot.getAllSlots();
        int totalSlots = allSlots.size();
        int available = parkingLot.countByStatus(SlotStatus.AVAILABLE);
        int occupied = parkingLot.countByStatus(SlotStatus.OCCUPIED);
        int reserved = parkingLot.countByStatus(SlotStatus.RESERVED);
        double occupancyPct = totalSlots == 0 ? 0.0 : Math.round((occupied * 1000.0) / totalSlots) / 10.0;

        double totalRevenue = 0.0;
        double sampleRevenue = 0.0;
        double liveRevenue = 0.0;
        for (Payment p : payments) {
            totalRevenue += p.getAmountPaid();
            if (p.isSampleData()) sampleRevenue += p.getAmountPaid();
            else liveRevenue += p.getAmountPaid();
        }

        Map<String, Integer> vehicleDist = new LinkedHashMap<>();
        vehicleDist.put("BIKE", 0);
        vehicleDist.put("CAR", 0);
        vehicleDist.put("TRUCK", 0);
        for (ParkingSession s : activeSessions.values()) {
            String k = s.getVehicle().getType().name();
            vehicleDist.put(k, vehicleDist.getOrDefault(k, 0) + 1);
        }

        int[] hourlyLoad = new int[]{2, 1, 1, 0, 1, 3, 6, 11, 15, 18, 16, 14, 15, 13, 14, 17, 21, 19, 15, 11, 7, 5, 3, 2};
        int currentHour = LocalTime.now(ZoneId.systemDefault()).getHour();
        hourlyLoad[currentHour] = Math.max(hourlyLoad[currentHour], occupied);

        List<Map<String, Object>> slotList = new ArrayList<>();
        for (ParkingSlot s : allSlots) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("slotId", s.getSlotId());
            m.put("category", s.getCategory().name());
            m.put("bayLabel", s.getCategory().getBayLabel());
            m.put("floor", s.getFloor());
            m.put("zone", s.getZone());
            m.put("status", s.getStatus().name());
            Vehicle pv = s.getParkedVehicle();
            if (pv != null) {
                ParkingSession ses = s.getActiveSessionId() != null ? activeSessions.get(s.getActiveSessionId()) : null;
                Map<String, Object> vMap = new LinkedHashMap<>();
                vMap.put("registrationNumber", pv.getRegistrationNumber());
                vMap.put("ownerName", pv.getOwnerName());
                vMap.put("contactNumber", pv.getContactNumber());
                vMap.put("type", pv.getType().name());
                vMap.put("sampleData", pv.isSampleData());
                if (ses != null) {
                    vMap.put("sessionId", ses.getSessionId());
                    vMap.put("entryTime", ses.getEntryTime().toString());
                    vMap.put("expectedExpiryTime", ses.getExpectedExpiryTime().toString());
                    vMap.put("elapsedSeconds", ses.getElapsedSeconds(now));
                    vMap.put("remainingSeconds", ses.getRemainingSeconds(now));
                    vMap.put("sessionStatus", ses.getStatus().name());
                    vMap.put("runningFee", ses.getRunningFee(now));
                    vMap.put("strategyName", ses.getAppliedStrategy().getName());
                }
                m.put("vehicle", vMap);
            } else {
                m.put("vehicle", null);
            }
            slotList.add(m);
        }

        List<Map<String, Object>> activeList = new ArrayList<>();
        for (ParkingSession s : activeSessions.values()) {
            activeList.add(sessionToMap(s, now));
        }
        activeList.sort(Comparator.comparingLong(m -> ((Number) m.get("remainingSeconds")).longValue()));

        List<Map<String, Object>> historyList = new ArrayList<>();
        for (ParkingSession s : sessionHistory) {
            historyList.add(sessionToMap(s, now));
        }

        List<Map<String, Object>> vehicleList = new ArrayList<>();
        for (Vehicle v : registeredVehicles.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("registrationNumber", v.getRegistrationNumber());
            m.put("ownerName", v.getOwnerName());
            m.put("contactNumber", v.getContactNumber());
            m.put("type", v.getType().name());
            m.put("hourlyRate", hourlyRates.get(v.getType()));
            m.put("sampleData", v.isSampleData());
            m.put("registeredAt", v.getRegisteredAt().toString());
            m.put("currentlyParked", activeSessions.values().stream()
                    .anyMatch(s -> s.getVehicle().getRegistrationNumber().equals(v.getRegistrationNumber())));
            vehicleList.add(m);
        }
        vehicleList.sort(Comparator.comparing(m -> String.valueOf(m.get("registrationNumber"))));

        List<Map<String, Object>> paymentList = new ArrayList<>();
        for (Payment p : payments) {
            paymentList.add(paymentToMap(p));
        }

        List<Map<String, Object>> strategyList = new ArrayList<>();
        for (PricingStrategy ps : pricingStrategies.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ps.getId());
            m.put("name", ps.getName());
            m.put("description", ps.getDescription());
            m.put("multiplier", ps.getMultiplier());
            m.put("active", ps.getId().equals(currentStrategy.getId()));
            strategyList.add(m);
        }

        Map<String, Double> rateMap = new LinkedHashMap<>();
        for (Map.Entry<VehicleType, Double> e : hourlyRates.entrySet()) {
            rateMap.put(e.getKey().name(), e.getValue());
        }

        Map<String, Object> timerInfo = new LinkedHashMap<>();
        timerInfo.put("running", parkingTimer.isRunning());
        timerInfo.put("threadName", parkingTimer.getThreadName());
        timerInfo.put("tickCount", parkingTimer.getTickCount());

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalSlots", totalSlots);
        stats.put("availableSlots", available);
        stats.put("occupiedSlots", occupied);
        stats.put("reservedSlots", reserved);
        stats.put("parkedVehicles", activeSessions.size());
        stats.put("occupancyPercentage", occupancyPct);
        stats.put("totalRevenue", Math.round(totalRevenue * 100.0) / 100.0);
        stats.put("sampleRevenue", Math.round(sampleRevenue * 100.0) / 100.0);
        stats.put("liveRevenue", Math.round(liveRevenue * 100.0) / 100.0);
        stats.put("registeredVehiclesCount", registeredVehicles.size());
        stats.put("expiredCount", activeSessions.values().stream().filter(s -> s.getStatus() == SessionStatus.EXPIRED).count());

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("serverTime", now.toString());
        root.put("lotName", parkingLot.getLotName());
        root.put("stats", stats);
        root.put("vehicleDistribution", vehicleDist);
        root.put("hourlyLoad", hourlyLoad);
        root.put("currentStrategy", strategyToMap(currentStrategy));
        root.put("strategies", strategyList);
        root.put("hourlyRates", rateMap);
        root.put("slots", slotList);
        root.put("activeSessions", activeList);
        root.put("history", historyList);
        root.put("vehicles", vehicleList);
        root.put("payments", paymentList);
        root.put("notifications", new ArrayList<>(notifications));
        root.put("timer", timerInfo);
        root.put("database", db.getStatusInfo());
        return root;
    }

    public Map<String, Object> sessionToMap(ParkingSession s, Instant now) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sessionId", s.getSessionId());
        m.put("registrationNumber", s.getVehicle().getRegistrationNumber());
        m.put("ownerName", s.getVehicle().getOwnerName());
        m.put("contactNumber", s.getVehicle().getContactNumber());
        m.put("vehicleType", s.getVehicle().getType().name());
        m.put("slotId", s.getSlotId());
        m.put("entryTime", s.getEntryTime().toString());
        m.put("expectedExpiryTime", s.getExpectedExpiryTime().toString());
        m.put("exitTime", s.getExitTime() != null ? s.getExitTime().toString() : null);
        m.put("plannedDurationMinutes", s.getPlannedDurationMinutes());
        m.put("elapsedSeconds", s.getElapsedSeconds(now));
        m.put("remainingSeconds", s.getRemainingSeconds(now));
        m.put("durationHours", Math.round(s.getDurationHours(now) * 100.0) / 100.0);
        m.put("baseHourlyRate", s.getBaseHourlyRate());
        m.put("strategyId", s.getAppliedStrategy().getId());
        m.put("strategyName", s.getAppliedStrategy().getName());
        m.put("multiplier", s.getAppliedStrategy().getMultiplier());
        m.put("estimatedFee", s.getEstimatedFee(now));
        m.put("runningFee", s.getRunningFee(now));
        m.put("finalFee", s.getFinalFee());
        m.put("status", s.getStatus().name());
        m.put("sampleData", s.isSampleData());
        return m;
    }

    public Map<String, Object> paymentToMap(Payment p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("receiptId", p.getReceiptId());
        m.put("sessionId", p.getSessionId());
        m.put("registrationNumber", p.getRegistrationNumber());
        m.put("ownerName", p.getOwnerName());
        m.put("vehicleType", p.getVehicleType().name());
        m.put("slotId", p.getSlotId());
        m.put("strategyName", p.getStrategyName());
        m.put("baseHourlyRate", p.getBaseHourlyRate());
        m.put("multiplier", p.getMultiplier());
        m.put("durationHours", p.getDurationHours());
        m.put("amountPaid", p.getAmountPaid());
        m.put("entryTime", p.getEntryTime().toString());
        m.put("exitTime", p.getExitTime().toString());
        m.put("paymentMethod", p.getPaymentMethod());
        m.put("sampleData", p.isSampleData());
        return m;
    }

    private Map<String, Object> strategyToMap(PricingStrategy ps) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", ps.getId());
        m.put("name", ps.getName());
        m.put("description", ps.getDescription());
        m.put("multiplier", ps.getMultiplier());
        return m;
    }

    public void shutdown() {
        parkingTimer.stop();
    }
}
