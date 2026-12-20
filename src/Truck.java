import java.time.Instant;

public class Truck extends Vehicle {
    public Truck(String registrationNumber, String ownerName, String contactNumber, boolean sampleData) {
        super(registrationNumber, ownerName, contactNumber, sampleData);
    }

    public Truck(String registrationNumber, String ownerName, String contactNumber, boolean sampleData, Instant registeredAt) {
        super(registrationNumber, ownerName, contactNumber, sampleData, registeredAt);
    }

    @Override
    public VehicleType getType() {
        return VehicleType.TRUCK;
    }

    @Override
    public VehicleType getRequiredSlotCategory() {
        return VehicleType.TRUCK;
    }

    @Override
    public double getDefaultHourlyRate() {
        return 90.0;
    }

    @Override
    public double getSpaceFactor() {
        return 2.0;
    }
}
