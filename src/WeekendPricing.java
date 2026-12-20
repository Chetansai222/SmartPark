public class WeekendPricing implements PricingStrategy {
    private final double multiplier = 1.25;

    @Override
    public String getId() { return "WEEKEND"; }

    @Override
    public String getName() { return "Weekend Pricing"; }

    @Override
    public String getDescription() { return "Saturday & Sunday dynamic rate adjustment (1.25x multiplier)."; }

    @Override
    public double getMultiplier() { return multiplier; }

    @Override
    public double calculateFee(double baseHourlyRate, double durationHours) {
        double billableHours = Math.max(0.25, durationHours);
        return Math.round(baseHourlyRate * billableHours * multiplier * 100.0) / 100.0;
    }
}
