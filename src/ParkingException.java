public class ParkingException extends RuntimeException {
    private final int statusCode;

    public ParkingException(String message) {
        this(message, 400);
    }

    public ParkingException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
