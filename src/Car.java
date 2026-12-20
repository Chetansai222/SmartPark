import java.time.Instant;

public class Car extends Vehicle {
    public Car(String registrationNumber, String ownerName, String contactNumber, boolean sampleData) {
        super(registrationNumber, ownerName, contactNumber, sampleData);
    }

    public Car(String registrationNumber, String ownerName, String contactNumber, boolean sampleData, Instant registeredAt) {
        super(registrationNumber, ownerName, contactNumber, sampleData, registeredAt);
    }

    @Override
    public VehicleType getType() {
        return VehicleType.CAR;
    }

    @Override
    public VehicleType getRequiredSlotCategory() {
        return VehicleType.CAR;
    }

    @Override
    public double getDefaultHourlyRate() {
        return 50.0;
    }

    @Override
    public double getSpaceFactor() {
        return 1.0;
    }
}
