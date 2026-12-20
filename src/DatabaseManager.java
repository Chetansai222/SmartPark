import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.time.Instant;
import java.util.*;

public class DatabaseManager {
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/smartpark?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String DEFAULT_USER = "root";

    private final boolean enabled;
    private final String url;
    private final String user;
    private final String password;
    private final Path configPath;

    private volatile boolean connected = false;
    private volatile String statusMessage = "Not initialized";

    public DatabaseManager() {
        Properties props = new Properties();
        this.configPath = resolveConfigPath();
        if (this.configPath != null && Files.exists(this.configPath)) {
            try (InputStream in = Files.newInputStream(this.configPath)) {
                props.load(in);
            } catch (IOException ex) {
                System.err.println("[DatabaseManager] Warning: could not read " + configPath + ": " + ex.getMessage());
            }
        }

        this.enabled = Boolean.parseBoolean(getConfig("DB_ENABLED", props, "db.enabled", "true"));
        this.url = getConfig("DB_URL", props, "db.url", DEFAULT_URL);
        this.user = getConfig("DB_USER", props, "db.user", DEFAULT_USER);
        this.password = getConfig("DB_PASSWORD", props, "db.password", "");

        if (!this.enabled) {
            this.statusMessage = "Disabled (in-memory mode via db.enabled=false)";
            return;
        }

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ex) {
            this.statusMessage = "MySQL JDBC driver not found on classpath (expected lib/mysql-connector-j-8.4.0.jar)";
            System.err.println("[DatabaseManager] " + this.statusMessage);
            return;
        }

        try (Connection conn = openConnection()) {
            initSchema(conn);
            this.connected = true;
            this.statusMessage = "Connected to MySQL (" + sanitizeUrl(this.url) + ")";
        } catch (SQLException ex) {
            this.connected = false;
            this.statusMessage = "MySQL connection failed: " + ex.getMessage();
            System.err.println("[DatabaseManager] " + this.statusMessage);
            System.err.println("[DatabaseManager] Check MySQL Server status and credentials in " +
                    (this.configPath != null ? this.configPath : "db.properties") + ".");
            System.err.println("[DatabaseManager] Falling back to in-memory mode for this session.");
        }
    }

    private static String getConfig(String envKey, Properties props, String propKey, String fallback) {
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isEmpty()) {
            return envVal.trim();
        }
        String propVal = props.getProperty(propKey);
        return propVal != null ? propVal.trim() : fallback;
    }

    private static Path resolveConfigPath() {
        Path cwd = Paths.get("db.properties").toAbsolutePath().normalize();
        if (Files.exists(cwd)) {
            return cwd;
        }
        try {
            Path codeLocation = Paths.get(DatabaseManager.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath().normalize();
            Path baseDir = Files.isDirectory(codeLocation) ? codeLocation : codeLocation.getParent();
            if (baseDir != null) {
                Path sibling = baseDir.resolve("db.properties").normalize();
                if (Files.exists(sibling)) return sibling;
                Path parent = baseDir.getParent();
                if (parent != null) {
                    Path parentCfg = parent.resolve("db.properties").normalize();
                    if (Files.exists(parentCfg)) return parentCfg;
                }
            }
        } catch (Exception ignored) {
        }
        return cwd;
    }

    private static String sanitizeUrl(String jdbcUrl) {
        int q = jdbcUrl.indexOf('?');
        return q > 0 ? jdbcUrl.substring(0, q) : jdbcUrl;
    }

    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public boolean isConnected() {
        return connected;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public String getDatabaseUrl() {
        return sanitizeUrl(url);
    }

    public Map<String, Object> getStatusInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("enabled", enabled);
        info.put("connected", connected);
        info.put("mode", connected ? "MYSQL_JDBC" : "IN_MEMORY");
        info.put("url", sanitizeUrl(url));
        info.put("user", user);
        info.put("message", statusMessage);
        return info;
    }

    private void initSchema(Connection conn) throws SQLException {
        String[] ddl = new String[]{
            """
            CREATE TABLE IF NOT EXISTS parking_settings (
                setting_key   VARCHAR(64)  NOT NULL,
                setting_value VARCHAR(255) NOT NULL,
                PRIMARY KEY (setting_key)
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS hourly_rates (
                vehicle_type VARCHAR(16)    NOT NULL,
                hourly_rate  DECIMAL(10, 2) NOT NULL,
                PRIMARY KEY (vehicle_type)
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS parking_slots (
                slot_id            VARCHAR(32) NOT NULL,
                category           VARCHAR(16) NOT NULL,
                floor_num          INT         NOT NULL DEFAULT 1,
                zone               VARCHAR(64) NOT NULL,
                status             VARCHAR(16) NOT NULL DEFAULT 'AVAILABLE',
                active_session_id  VARCHAR(32) NULL,
                parked_vehicle_reg VARCHAR(32) NULL,
                PRIMARY KEY (slot_id)
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS vehicles (
                registration_number VARCHAR(32)  NOT NULL,
                owner_name          VARCHAR(128) NOT NULL,
                contact_number      VARCHAR(32)  NOT NULL,
                vehicle_type        VARCHAR(16)  NOT NULL,
                sample_data         BOOLEAN      NOT NULL DEFAULT FALSE,
                registered_at       VARCHAR(40)  NOT NULL,
                PRIMARY KEY (registration_number)
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS parking_sessions (
                session_id               VARCHAR(32)    NOT NULL,
                registration_number      VARCHAR(32)    NOT NULL,
                owner_name               VARCHAR(128)   NOT NULL,
                contact_number           VARCHAR(32)    NOT NULL,
                vehicle_type             VARCHAR(16)    NOT NULL,
                slot_id                  VARCHAR(32)    NOT NULL,
                entry_time               VARCHAR(40)    NOT NULL,
                expected_expiry_time     VARCHAR(40)    NOT NULL,
                exit_time                VARCHAR(40)    NULL,
                planned_duration_minutes INT            NOT NULL,
                strategy_id              VARCHAR(32)    NOT NULL,
                base_hourly_rate         DECIMAL(10, 2) NOT NULL,
                status                   VARCHAR(16)    NOT NULL,
                final_fee                DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
                expiry_notified          BOOLEAN        NOT NULL DEFAULT FALSE,
                sample_data              BOOLEAN        NOT NULL DEFAULT FALSE,
                PRIMARY KEY (session_id),
                INDEX idx_sessions_reg (registration_number),
                INDEX idx_sessions_status (status)
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS payments (
                receipt_id          VARCHAR(32)    NOT NULL,
                session_id          VARCHAR(32)    NOT NULL,
                registration_number VARCHAR(32)    NOT NULL,
                owner_name          VARCHAR(128)   NOT NULL,
                vehicle_type        VARCHAR(16)    NOT NULL,
                slot_id             VARCHAR(32)    NOT NULL,
                strategy_name       VARCHAR(64)    NOT NULL,
                base_hourly_rate    DECIMAL(10, 2) NOT NULL,
                multiplier          DECIMAL(6, 2)  NOT NULL,
                duration_hours      DECIMAL(10, 2) NOT NULL,
                amount_paid         DECIMAL(10, 2) NOT NULL,
                entry_time          VARCHAR(40)    NOT NULL,
                exit_time           VARCHAR(40)    NOT NULL,
                payment_method      VARCHAR(32)    NOT NULL,
                sample_data         BOOLEAN        NOT NULL DEFAULT FALSE,
                PRIMARY KEY (receipt_id),
                INDEX idx_payments_session (session_id),
                CONSTRAINT fk_payments_session
                    FOREIGN KEY (session_id) REFERENCES parking_sessions(session_id)
                    ON DELETE CASCADE
            ) ENGINE=InnoDB
            """,
            """
            CREATE TABLE IF NOT EXISTS notifications (
                id         INT AUTO_INCREMENT NOT NULL,
                type       VARCHAR(32)        NOT NULL,
                message    TEXT               NOT NULL,
                level      VARCHAR(16)        NOT NULL DEFAULT 'info',
                created_at VARCHAR(40)        NOT NULL,
                PRIMARY KEY (id)
            ) ENGINE=InnoDB
            """
        };
        try (Statement stmt = conn.createStatement()) {
            for (String sql : ddl) {
                stmt.execute(sql);
            }
        }
    }

    public boolean isDatabaseEmpty() {
        if (!connected) return true;
        String sql = "SELECT COUNT(*) FROM parking_slots";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() && rs.getInt(1) == 0;
        } catch (SQLException ex) {
            logError("check empty database", ex);
            return false;
        }
    }

    public Map<String, String> loadSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        if (!connected) return settings;
        String sql = "SELECT setting_key, setting_value FROM parking_settings";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                settings.put(rs.getString("setting_key"), rs.getString("setting_value"));
            }
        } catch (SQLException ex) {
            logError("load settings", ex);
        }
        return settings;
    }

    public void saveSetting(String key, String value) {
        if (!connected) return;
        String sql = """
            INSERT INTO parking_settings (setting_key, setting_value)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value)
            """;
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException ex) {
            logError("save setting " + key, ex);
        }
    }

    public Map<VehicleType, Double> loadHourlyRates() {
        Map<VehicleType, Double> rates = new EnumMap<>(VehicleType.class);
        if (!connected) return rates;
        String sql = "SELECT vehicle_type, hourly_rate FROM hourly_rates";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                VehicleType type = VehicleType.valueOf(rs.getString("vehicle_type"));
                rates.put(type, rs.getDouble("hourly_rate"));
            }
        } catch (SQLException ex) {
            logError("load hourly rates", ex);
        }
        return rates;
    }

    public void saveHourlyRate(VehicleType type, double rate) {
        if (!connected) return;
        String sql = """
            INSERT INTO hourly_rates (vehicle_type, hourly_rate)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE hourly_rate = VALUES(hourly_rate)
            """;
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type.name());
            ps.setDouble(2, rate);
            ps.executeUpdate();
        } catch (SQLException ex) {
            logError("save hourly rate for " + type, ex);
        }
    }

    public List<ParkingSlot> loadSlots() {
        List<ParkingSlot> slots = new ArrayList<>();
        if (!connected) return slots;
        String sql = "SELECT slot_id, category, floor_num, zone, status FROM parking_slots ORDER BY slot_id";
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                slots.add(new ParkingSlot(
                        rs.getString("slot_id"),
                        VehicleType.valueOf(rs.getString("category")),
                        rs.getInt("floor_num"),
                        rs.getString("zone"),
                        SlotStatus.valueOf(rs.getString("status"))
                ));
            }
        } catch (SQLException ex) {
            logError("load slots", ex);
        }
        return slots;
    }

    public void saveSlot(ParkingSlot slot) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            upsertSlot(conn, slot);
        } catch (SQLException ex) {
            logError("save slot " + slot.getSlotId(), ex);
        }
    }

    private void upsertSlot(Connection conn, ParkingSlot slot) throws SQLException {
        String sql = """
            INSERT INTO parking_slots (slot_id, category, floor_num, zone, status, active_session_id, parked_vehicle_reg)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                category = VALUES(category),
                floor_num = VALUES(floor_num),
                zone = VALUES(zone),
                status = VALUES(status),
                active_session_id = VALUES(active_session_id),
                parked_vehicle_reg = VALUES(parked_vehicle_reg)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, slot.getSlotId());
            ps.setString(2, slot.getCategory().name());
            ps.setInt(3, slot.getFloor());
            ps.setString(4, slot.getZone());
            ps.setString(5, slot.getStatus().name());
            ps.setString(6, slot.getActiveSessionId());
            Vehicle pv = slot.getParkedVehicle();
            ps.setString(7, pv != null ? pv.getRegistrationNumber() : null);
            ps.executeUpdate();
        }
    }

    public void deleteSlot(String slotId) {
        if (!connected) return;
        String sql = "DELETE FROM parking_slots WHERE slot_id = ?";
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, slotId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            logError("delete slot " + slotId, ex);
        }
    }

    public List<Vehicle> loadVehicles() {
        List<Vehicle> list = new ArrayList<>();
        if (!connected) return list;
        String sql = """
            SELECT registration_number, owner_name, contact_number, vehicle_type, sample_data, registered_at
            FROM vehicles
            ORDER BY registration_number
            """;
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                VehicleType type = VehicleType.valueOf(rs.getString("vehicle_type"));
                String reg = rs.getString("registration_number");
                String owner = rs.getString("owner_name");
                String contact = rs.getString("contact_number");
                boolean sample = rs.getBoolean("sample_data");
                Instant registeredAt = Instant.parse(rs.getString("registered_at"));
                list.add(createVehicle(type, reg, owner, contact, sample, registeredAt));
            }
        } catch (SQLException ex) {
            logError("load vehicles", ex);
        }
        return list;
    }

    public void saveVehicle(Vehicle v) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            upsertVehicle(conn, v);
        } catch (SQLException ex) {
            logError("save vehicle " + v.getRegistrationNumber(), ex);
        }
    }

    private void upsertVehicle(Connection conn, Vehicle v) throws SQLException {
        String sql = """
            INSERT INTO vehicles (registration_number, owner_name, contact_number, vehicle_type, sample_data, registered_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                owner_name = VALUES(owner_name),
                contact_number = VALUES(contact_number),
                vehicle_type = VALUES(vehicle_type),
                sample_data = VALUES(sample_data)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, v.getRegistrationNumber());
            ps.setString(2, v.getOwnerName());
            ps.setString(3, v.getContactNumber());
            ps.setString(4, v.getType().name());
            ps.setBoolean(5, v.isSampleData());
            ps.setString(6, v.getRegisteredAt().toString());
            ps.executeUpdate();
        }
    }

    public void deleteVehicle(String reg) {
        if (!connected) return;
        String sql = "DELETE FROM vehicles WHERE registration_number = ?";
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, reg);
            ps.executeUpdate();
        } catch (SQLException ex) {
            logError("delete vehicle " + reg, ex);
        }
    }

    public List<ParkingSession> loadSessions(Map<String, Vehicle> vehicleMap,
                                             Map<String, PricingStrategy> strategies,
                                             PricingStrategy fallbackStrategy) {
        List<ParkingSession> list = new ArrayList<>();
        if (!connected) return list;
        String sql = """
            SELECT session_id, registration_number, owner_name, contact_number, vehicle_type, slot_id,
                   entry_time, exit_time, planned_duration_minutes, strategy_id, base_hourly_rate,
                   status, final_fee, expiry_notified, sample_data
            FROM parking_sessions
            ORDER BY entry_time DESC
            """;
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String reg = rs.getString("registration_number");
                boolean sample = rs.getBoolean("sample_data");
                Vehicle v = vehicleMap.get(reg);
                if (v == null) {
                    v = createVehicle(
                            VehicleType.valueOf(rs.getString("vehicle_type")),
                            reg,
                            rs.getString("owner_name"),
                            rs.getString("contact_number"),
                            sample,
                            Instant.parse(rs.getString("entry_time"))
                    );
                }
                PricingStrategy strategy = strategies.getOrDefault(rs.getString("strategy_id"), fallbackStrategy);
                ParkingSession session = new ParkingSession(
                        rs.getString("session_id"),
                        v,
                        rs.getString("slot_id"),
                        Instant.parse(rs.getString("entry_time")),
                        rs.getInt("planned_duration_minutes"),
                        strategy,
                        rs.getDouble("base_hourly_rate"),
                        sample
                );
                String exitStr = rs.getString("exit_time");
                Instant exitTime = exitStr != null ? Instant.parse(exitStr) : null;
                SessionStatus status = SessionStatus.valueOf(rs.getString("status"));
                session.hydrateState(exitTime, status, rs.getDouble("final_fee"), rs.getBoolean("expiry_notified"));
                list.add(session);
            }
        } catch (SQLException ex) {
            logError("load sessions", ex);
        }
        return list;
    }

    public void saveSession(ParkingSession s) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            upsertSession(conn, s);
        } catch (SQLException ex) {
            logError("save session " + s.getSessionId(), ex);
        }
    }

    private void upsertSession(Connection conn, ParkingSession s) throws SQLException {
        String sql = """
            INSERT INTO parking_sessions (
                session_id, registration_number, owner_name, contact_number, vehicle_type,
                slot_id, entry_time, expected_expiry_time, exit_time, planned_duration_minutes,
                strategy_id, base_hourly_rate, status, final_fee, expiry_notified, sample_data
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                slot_id = VALUES(slot_id),
                exit_time = VALUES(exit_time),
                status = VALUES(status),
                final_fee = VALUES(final_fee),
                expiry_notified = VALUES(expiry_notified)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            Vehicle v = s.getVehicle();
            ps.setString(1, s.getSessionId());
            ps.setString(2, v.getRegistrationNumber());
            ps.setString(3, v.getOwnerName());
            ps.setString(4, v.getContactNumber());
            ps.setString(5, v.getType().name());
            ps.setString(6, s.getSlotId());
            ps.setString(7, s.getEntryTime().toString());
            ps.setString(8, s.getExpectedExpiryTime().toString());
            ps.setString(9, s.getExitTime() != null ? s.getExitTime().toString() : null);
            ps.setInt(10, s.getPlannedDurationMinutes());
            ps.setString(11, s.getAppliedStrategy().getId());
            ps.setDouble(12, s.getBaseHourlyRate());
            ps.setString(13, s.getStatus().name());
            ps.setDouble(14, s.getFinalFee());
            ps.setBoolean(15, s.isExpiryNotified());
            ps.setBoolean(16, s.isSampleData());
            ps.executeUpdate();
        }
    }

    public void updateSessionExpiry(ParkingSession s) {
        if (!connected) return;
        String sql = "UPDATE parking_sessions SET status = ?, expiry_notified = ? WHERE session_id = ?";
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, s.getStatus().name());
            ps.setBoolean(2, s.isExpiryNotified());
            ps.setString(3, s.getSessionId());
            ps.executeUpdate();
        } catch (SQLException ex) {
            logError("update session expiry " + s.getSessionId(), ex);
        }
    }

    public void persistParkingTransaction(Vehicle vehicle, ParkingSlot slot, ParkingSession session, int nextSeq) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try {
                upsertVehicle(conn, vehicle);
                upsertSession(conn, session);
                upsertSlot(conn, slot);
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO parking_settings (setting_key, setting_value)
                        VALUES ('next_session_seq', ?)
                        ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value)
                        """)) {
                    ps.setString(1, String.valueOf(nextSeq));
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            logError("persist parking transaction " + session.getSessionId(), ex);
        }
    }

    public void persistCheckoutTransaction(ParkingSession session, Payment payment, ParkingSlot releasedSlot) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try {
                upsertSession(conn, session);
                insertPayment(conn, payment);
                upsertSlot(conn, releasedSlot);
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            logError("persist checkout transaction " + payment.getReceiptId(), ex);
        }
    }

    public List<Payment> loadPayments() {
        List<Payment> list = new ArrayList<>();
        if (!connected) return list;
        String sql = """
            SELECT receipt_id, session_id, registration_number, owner_name, vehicle_type, slot_id,
                   strategy_name, base_hourly_rate, multiplier, duration_hours, amount_paid,
                   entry_time, exit_time, payment_method, sample_data
            FROM payments
            ORDER BY exit_time DESC
            """;
        try (Connection conn = openConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(new Payment(
                        rs.getString("receipt_id"),
                        rs.getString("session_id"),
                        rs.getString("registration_number"),
                        rs.getString("owner_name"),
                        VehicleType.valueOf(rs.getString("vehicle_type")),
                        rs.getString("slot_id"),
                        rs.getString("strategy_name"),
                        rs.getDouble("base_hourly_rate"),
                        rs.getDouble("multiplier"),
                        rs.getDouble("duration_hours"),
                        rs.getDouble("amount_paid"),
                        Instant.parse(rs.getString("entry_time")),
                        Instant.parse(rs.getString("exit_time")),
                        rs.getString("payment_method"),
                        rs.getBoolean("sample_data")
                ));
            }
        } catch (SQLException ex) {
            logError("load payments", ex);
        }
        return list;
    }

    public void savePayment(Payment p) {
        if (!connected) return;
        try (Connection conn = openConnection()) {
            insertPayment(conn, p);
        } catch (SQLException ex) {
            logError("save payment " + p.getReceiptId(), ex);
        }
    }

    private void insertPayment(Connection conn, Payment p) throws SQLException {
        String sql = """
            INSERT INTO payments (
                receipt_id, session_id, registration_number, owner_name, vehicle_type,
                slot_id, strategy_name, base_hourly_rate, multiplier, duration_hours,
                amount_paid, entry_time, exit_time, payment_method, sample_data
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE receipt_id = VALUES(receipt_id)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, p.getReceiptId());
            ps.setString(2, p.getSessionId());
            ps.setString(3, p.getRegistrationNumber());
            ps.setString(4, p.getOwnerName());
            ps.setString(5, p.getVehicleType().name());
            ps.setString(6, p.getSlotId());
            ps.setString(7, p.getStrategyName());
            ps.setDouble(8, p.getBaseHourlyRate());
            ps.setDouble(9, p.getMultiplier());
            ps.setDouble(10, p.getDurationHours());
            ps.setDouble(11, p.getAmountPaid());
            ps.setString(12, p.getEntryTime().toString());
            ps.setString(13, p.getExitTime().toString());
            ps.setString(14, p.getPaymentMethod());
            ps.setBoolean(15, p.isSampleData());
            ps.executeUpdate();
        }
    }

    public List<Map<String, Object>> loadNotifications(int limit) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (!connected) return list;
        String sql = "SELECT id, type, message, level, created_at FROM notifications ORDER BY id DESC LIMIT ?";
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("id", rs.getInt("id"));
                    n.put("type", rs.getString("type"));
                    n.put("message", rs.getString("message"));
                    n.put("level", rs.getString("level"));
                    n.put("timestamp", rs.getString("created_at"));
                    list.add(n);
                }
            }
        } catch (SQLException ex) {
            logError("load notifications", ex);
        }
        return list;
    }

    public int saveNotification(String type, String message, String level, Instant timestamp) {
        if (!connected) return -1;
        String sql = "INSERT INTO notifications (type, message, level, created_at) VALUES (?, ?, ?, ?)";
        try (Connection conn = openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, type);
            ps.setString(2, message);
            ps.setString(3, level);
            ps.setString(4, timestamp.toString());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        } catch (SQLException ex) {
            logError("save notification", ex);
        }
        return -1;
    }

    private static Vehicle createVehicle(VehicleType type, String reg, String owner, String contact,
                                         boolean sampleData, Instant registeredAt) {
        return switch (type) {
            case BIKE -> new Bike(reg, owner, contact, sampleData, registeredAt);
            case CAR -> new Car(reg, owner, contact, sampleData, registeredAt);
            case TRUCK -> new Truck(reg, owner, contact, sampleData, registeredAt);
        };
    }

    private static void logError(String action, SQLException ex) {
        System.err.println("[DatabaseManager] Failed to " + action + ": " + ex.getMessage());
    }
}
