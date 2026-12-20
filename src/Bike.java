import java.time.Instant;

public class Bike extends Vehicle {
    public Bike(String registrationNumber, String ownerName, String contactNumber, boolean sampleData) {
        super(registrationNumber, ownerName, contactNumber, sampleData);
    }

    public Bike(String registrationNumber, String ownerName, String contactNumber, boolean sampleData, Instant registeredAt) {
        super(registrationNumber, ownerName, contactNumber, sampleData, registeredAt);
    }

    @Override
    public VehicleType getType() {
        return VehicleType.BIKE;
    }

    @Override
    public VehicleType getRequiredSlotCategory() {
        return VehicleType.BIKE;
    }

    @Override
    public double getDefaultHourlyRate() {
        return 20.0;
    }

    @Override
    public double getSpaceFactor() {
        return 0.5;
    }
}
