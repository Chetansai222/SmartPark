import java.time.Instant;
import java.util.UUID;

public class Payment {
    private final String receiptId;
    private final String sessionId;
    private final String registrationNumber;
    private final String ownerName;
    private final VehicleType vehicleType;
    private final String slotId;
    private final String strategyName;
    private final double baseHourlyRate;
    private final double multiplier;
    private final double durationHours;
    private final double amountPaid;
    private final Instant entryTime;
    private final Instant exitTime;
    private final String paymentMethod;
    private final boolean sampleData;

    public Payment(ParkingSession session, Instant exitTime, String paymentMethod, double amountPaid) {
        this(
            "RCP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
            session.getSessionId(),
            session.getVehicle().getRegistrationNumber(),
            session.getVehicle().getOwnerName(),
            session.getVehicle().getType(),
            session.getSlotId(),
            session.getAppliedStrategy().getName(),
            session.getBaseHourlyRate(),
            session.getAppliedStrategy().getMultiplier(),
            Math.round(session.getDurationHours(exitTime) * 100.0) / 100.0,
            amountPaid,
            session.getEntryTime(),
            exitTime,
            (paymentMethod == null || paymentMethod.trim().isEmpty()) ? "UPI" : paymentMethod.trim().toUpperCase(),
            session.isSampleData()
        );
    }

    public Payment(String receiptId, String sessionId, String registrationNumber, String ownerName,
                   VehicleType vehicleType, String slotId, String strategyName, double baseHourlyRate,
                   double multiplier, double durationHours, double amountPaid, Instant entryTime,
                   Instant exitTime, String paymentMethod, boolean sampleData) {
        this.receiptId = receiptId;
        this.sessionId = sessionId;
        this.registrationNumber = registrationNumber;
        this.ownerName = ownerName;
        this.vehicleType = vehicleType;
        this.slotId = slotId;
        this.strategyName = strategyName;
        this.baseHourlyRate = baseHourlyRate;
        this.multiplier = multiplier;
        this.durationHours = durationHours;
        this.amountPaid = amountPaid;
        this.entryTime = entryTime;
        this.exitTime = exitTime;
        this.paymentMethod = paymentMethod;
        this.sampleData = sampleData;
    }

    public static Payment processPayment(ParkingSession session, Instant exitTime, String paymentMethod) {
        double durationHours = session.getDurationHours(exitTime);
        double calculatedFee = session.getAppliedStrategy().calculateFee(session.getBaseHourlyRate(), durationHours);
        session.complete(exitTime, calculatedFee);
        return new Payment(session, exitTime, paymentMethod, calculatedFee);
    }

    public String getReceiptId() { return receiptId; }
    public String getSessionId() { return sessionId; }
    public String getRegistrationNumber() { return registrationNumber; }
    public String getOwnerName() { return ownerName; }
    public VehicleType getVehicleType() { return vehicleType; }
    public String getSlotId() { return slotId; }
    public String getStrategyName() { return strategyName; }
    public double getBaseHourlyRate() { return baseHourlyRate; }
    public double getMultiplier() { return multiplier; }
    public double getDurationHours() { return durationHours; }
    public double getAmountPaid() { return amountPaid; }
    public Instant getEntryTime() { return entryTime; }
    public Instant getExitTime() { return exitTime; }
    public String getPaymentMethod() { return paymentMethod; }
    public boolean isSampleData() { return sampleData; }
}
