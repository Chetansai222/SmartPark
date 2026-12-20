public interface PricingStrategy {
    String getId();
    String getName();
    String getDescription();
    double getMultiplier();
    double calculateFee(double baseHourlyRate, double durationHours);
}
