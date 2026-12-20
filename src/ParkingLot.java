import java.util.*;

public class ParkingLot {
    private final String lotName;
    private final Map<String, ParkingSlot> slots = new LinkedHashMap<>();

    public ParkingLot(String lotName) {
        this.lotName = lotName;
    }

    public synchronized void addSlot(ParkingSlot slot) {
        if (slots.containsKey(slot.getSlotId())) {
            throw new ParkingException("Slot " + slot.getSlotId() + " already exists.", 409);
        }
        slots.put(slot.getSlotId(), slot);
    }

    public synchronized void removeSlot(String slotId) {
        ParkingSlot slot = getSlotOrThrow(slotId);
        if (slot.getStatus() == SlotStatus.OCCUPIED) {
            throw new ParkingException("Cannot remove occupied slot " + slotId + ".", 409);
        }
        slots.remove(slotId);
    }

    public synchronized ParkingSlot allocateSlotFor(Vehicle vehicle, String sessionId) {
        for (ParkingSlot slot : slots.values()) {
            if (slot.getCategory() == vehicle.getRequiredSlotCategory() && slot.getStatus() == SlotStatus.AVAILABLE) {
                slot.allocate(vehicle, sessionId);
                return slot;
            }
        }
        throw new ParkingException("No available " + vehicle.getRequiredSlotCategory().getDisplayName() +
            " parking slots for " + vehicle.getRegistrationNumber() + ".", 409);
    }

    public synchronized void allocateSpecificSlot(String slotId, Vehicle vehicle, String sessionId) {
        ParkingSlot slot = getSlotOrThrow(slotId);
        slot.allocate(vehicle, sessionId);
    }

    public synchronized void releaseSlot(String slotId) {
        ParkingSlot slot = getSlotOrThrow(slotId);
        slot.release();
    }

    public synchronized ParkingSlot getSlotOrThrow(String slotId) {
        ParkingSlot slot = slots.get(slotId);
        if (slot == null) throw new ParkingException("Parking slot not found: " + slotId, 404);
        return slot;
    }

    public synchronized List<ParkingSlot> getAllSlots() {
        return new ArrayList<>(slots.values());
    }

    public synchronized int getTotalSlots() { return slots.size(); }

    public synchronized int countByStatus(SlotStatus status) {
        int count = 0;
        for (ParkingSlot s : slots.values()) {
            if (s.getStatus() == status) count++;
        }
        return count;
    }

    public String getLotName() { return lotName; }
}
