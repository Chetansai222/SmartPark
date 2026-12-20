import java.time.Duration;
import java.time.Instant;

public class ParkingSession {
    private final String sessionId;
    private final Vehicle vehicle;
    private final String slotId;
    private final Instant entryTime;
    private final Instant expectedExpiryTime;
    private final int plannedDurationMinutes;
    private final PricingStrategy appliedStrategy;
    private final double baseHourlyRate;
    private final boolean sampleData;

    private Instant exitTime;
    private SessionStatus status;
    private double finalFee;
    private boolean expiryNotified;

    public ParkingSession(String sessionId, Vehicle vehicle, String slotId, Instant entryTime,
                          int plannedDurationMinutes, PricingStrategy appliedStrategy,
                          double baseHourlyRate, boolean sampleData) {
        this.sessionId = sessionId;
        this.vehicle = vehicle;
        this.slotId = slotId;
        this.entryTime = entryTime;
        this.plannedDurationMinutes = Math.max(1, plannedDurationMinutes);
        this.expectedExpiryTime = entryTime.plus(Duration.ofMinutes(this.plannedDurationMinutes));
        this.appliedStrategy = appliedStrategy;
        this.baseHourlyRate = baseHourlyRate;
        this.sampleData = sampleData;
        this.status = SessionStatus.ACTIVE;
        this.finalFee = 0.0;
        this.expiryNotified = false;
    }

    public long getElapsedSeconds(Instant now) {
        Instant end = (exitTime != null) ? exitTime : now;
        return Math.max(0, Duration.between(entryTime, end).getSeconds());
    }

    public long getRemainingSeconds(Instant now) {
        if (status == SessionStatus.COMPLETED) return 0;
        return Duration.between(now, expectedExpiryTime).getSeconds();
    }

    public double getDurationHours(Instant now) {
        return getElapsedSeconds(now) / 3600.0;
    }

    public double getEstimatedFee(Instant now) {
        if (status == SessionStatus.COMPLETED) return finalFee;
        return appliedStrategy.calculateFee(baseHourlyRate, Math.max(getDurationHours(now), plannedDurationMinutes / 60.0));
    }

    public double getRunningFee(Instant now) {
        if (status == SessionStatus.COMPLETED) return finalFee;
        return appliedStrategy.calculateFee(baseHourlyRate, getDurationHours(now));
    }

    public synchronized boolean checkAndMarkExpired(Instant now) {
        if (status == SessionStatus.ACTIVE && !now.isBefore(expectedExpiryTime)) {
            status = SessionStatus.EXPIRED;
            if (!expiryNotified) {
                expiryNotified = true;
                return true;
            }
        }
        return false;
    }

    public synchronized void complete(Instant exitTime, double finalFee) {
        this.exitTime = exitTime;
        this.finalFee = finalFee;
        this.status = SessionStatus.COMPLETED;
    }

    public synchronized void hydrateState(Instant exitTime, SessionStatus status, double finalFee, boolean expiryNotified) {
        this.exitTime = exitTime;
        this.status = status;
        this.finalFee = finalFee;
        this.expiryNotified = expiryNotified;
    }

    public String getSessionId() { return sessionId; }
    public Vehicle getVehicle() { return vehicle; }
    public String getSlotId() { return slotId; }
    public Instant getEntryTime() { return entryTime; }
    public Instant getExpectedExpiryTime() { return expectedExpiryTime; }
    public Instant getExitTime() { return exitTime; }
    public int getPlannedDurationMinutes() { return plannedDurationMinutes; }
    public PricingStrategy getAppliedStrategy() { return appliedStrategy; }
    public double getBaseHourlyRate() { return baseHourlyRate; }
    public synchronized SessionStatus getStatus() { return status; }
    public synchronized double getFinalFee() { return finalFee; }
    public synchronized boolean isExpiryNotified() { return expiryNotified; }
    public boolean isSampleData() { return sampleData; }
}
