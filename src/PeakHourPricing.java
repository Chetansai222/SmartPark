public class PeakHourPricing implements PricingStrategy {
    private final double multiplier = 1.5;

    @Override
    public String getId() { return "PEAK"; }

    @Override
    public String getName() { return "Peak Hour Pricing"; }

    @Override
    public String getDescription() { return "High-demand surge pricing during rush hours (1.5x multiplier)."; }

    @Override
    public double getMultiplier() { return multiplier; }

    @Override
    public double calculateFee(double baseHourlyRate, double durationHours) {
        double billableHours = Math.max(0.25, durationHours);
        return Math.round(baseHourlyRate * billableHours * multiplier * 100.0) / 100.0;
    }
}
