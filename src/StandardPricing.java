public class StandardPricing implements PricingStrategy {
    private final double multiplier = 1.0;

    @Override
    public String getId() { return "STANDARD"; }

    @Override
    public String getName() { return "Standard Pricing"; }

    @Override
    public String getDescription() { return "Regular weekday base hourly rate (1.0x multiplier)."; }

    @Override
    public double getMultiplier() { return multiplier; }

    @Override
    public double calculateFee(double baseHourlyRate, double durationHours) {
        double billableHours = Math.max(0.25, durationHours);
        return Math.round(baseHourlyRate * billableHours * multiplier * 100.0) / 100.0;
    }
}
