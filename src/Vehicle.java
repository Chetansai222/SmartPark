import java.time.Instant;

public abstract class Vehicle {
    private final String registrationNumber;
    private String ownerName;
    private String contactNumber;
    private final boolean sampleData;
    private final Instant registeredAt;

    protected Vehicle(String registrationNumber, String ownerName, String contactNumber, boolean sampleData) {
        this(registrationNumber, ownerName, contactNumber, sampleData, Instant.now());
    }

    protected Vehicle(String registrationNumber, String ownerName, String contactNumber, boolean sampleData, Instant registeredAt) {
        if (registrationNumber == null || registrationNumber.trim().isEmpty()) {
            throw new ParkingException("Vehicle registration number is required.");
        }
        if (ownerName == null || ownerName.trim().isEmpty()) {
            throw new ParkingException("Owner name is required.");
        }
        if (contactNumber == null || contactNumber.trim().isEmpty()) {
            throw new ParkingException("Contact number is required.");
        }
        this.registrationNumber = registrationNumber.trim().toUpperCase();
        this.ownerName = ownerName.trim();
        this.contactNumber = contactNumber.trim();
        this.sampleData = sampleData;
        this.registeredAt = registeredAt != null ? registeredAt : Instant.now();
    }

    public abstract VehicleType getType();
    public abstract VehicleType getRequiredSlotCategory();
    public abstract double getDefaultHourlyRate();
    public abstract double getSpaceFactor();

    public String getRegistrationNumber() { return registrationNumber; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) {
        if (ownerName == null || ownerName.trim().isEmpty()) throw new ParkingException("Owner name cannot be empty.");
        this.ownerName = ownerName.trim();
    }
    public String getContactNumber() { return contactNumber; }
    public void setContactNumber(String contactNumber) {
        if (contactNumber == null || contactNumber.trim().isEmpty()) throw new ParkingException("Contact number cannot be empty.");
        this.contactNumber = contactNumber.trim();
    }
    public boolean isSampleData() { return sampleData; }
    public Instant getRegisteredAt() { return registeredAt; }
}
