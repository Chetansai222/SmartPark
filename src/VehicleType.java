public enum VehicleType {
    BIKE("Bike", "Compact Bay"),
    CAR("Car", "Standard Bay"),
    TRUCK("Truck", "Heavy Bay");

    private final String displayName;
    private final String bayLabel;

    VehicleType(String displayName, String bayLabel) {
        this.displayName = displayName;
        this.bayLabel = bayLabel;
    }

    public String getDisplayName() { return displayName; }
    public String getBayLabel() { return bayLabel; }

    public static VehicleType fromString(String value) {
        if (value == null) throw new ParkingException("Vehicle type is required.");
        try {
            return VehicleType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ParkingException("Unsupported vehicle type: " + value);
        }
    }
}
