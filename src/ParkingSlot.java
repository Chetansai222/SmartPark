public class ParkingSlot {
    private final String slotId;
    private final VehicleType category;
    private final int floor;
    private final String zone;
    private SlotStatus status;
    private Vehicle parkedVehicle;
    private String activeSessionId;

    public ParkingSlot(String slotId, VehicleType category, int floor, String zone, SlotStatus status) {
        this.slotId = slotId;
        this.category = category;
        this.floor = floor;
        this.zone = zone;
        this.status = status;
    }

    public synchronized void allocate(Vehicle vehicle, String sessionId) {
        if (this.status == SlotStatus.OCCUPIED) {
            throw new ParkingException("Slot " + slotId + " is already occupied by " +
                (parkedVehicle != null ? parkedVehicle.getRegistrationNumber() : "another vehicle") + ".", 409);
        }
        if (this.status == SlotStatus.RESERVED) {
            throw new ParkingException("Slot " + slotId + " is reserved and cannot be auto-allocated.", 409);
        }
        if (vehicle.getRequiredSlotCategory() != this.category) {
            throw new ParkingException("Vehicle type " + vehicle.getType() +
                " cannot be parked in " + this.category + " slot " + slotId + ".");
        }
        this.parkedVehicle = vehicle;
        this.activeSessionId = sessionId;
        this.status = SlotStatus.OCCUPIED;
    }

    public synchronized void release() {
        this.parkedVehicle = null;
        this.activeSessionId = null;
        this.status = SlotStatus.AVAILABLE;
    }

    public synchronized void hydrate(Vehicle vehicle, String sessionId, SlotStatus status) {
        this.parkedVehicle = vehicle;
        this.activeSessionId = sessionId;
        this.status = status;
    }

    public synchronized void setStatusManually(SlotStatus newStatus) {
        if (this.status == SlotStatus.OCCUPIED && newStatus != SlotStatus.OCCUPIED) {
            throw new ParkingException("Cannot change status of occupied slot " + slotId + ". Checkout the vehicle first.", 409);
        }
        if (newStatus == SlotStatus.OCCUPIED && this.parkedVehicle == null) {
            throw new ParkingException("Cannot mark slot " + slotId + " as OCCUPIED without assigning a vehicle.");
        }
        this.status = newStatus;
    }

    public String getSlotId() { return slotId; }
    public VehicleType getCategory() { return category; }
    public int getFloor() { return floor; }
    public String getZone() { return zone; }
    public synchronized SlotStatus getStatus() { return status; }
    public synchronized Vehicle getParkedVehicle() { return parkedVehicle; }
    public synchronized String getActiveSessionId() { return activeSessionId; }
}
