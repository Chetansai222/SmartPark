import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class ParkingTimer {
    private final ParkingManager manager;
    private final ScheduledExecutorService scheduler;
    private final AtomicLong tickCount = new AtomicLong(0);
    private volatile boolean running = false;
    private volatile String threadName = "SmartPark-Timer-Thread";

    public ParkingTimer(ParkingManager manager) {
        this.manager = manager;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SmartPark-Timer-Thread");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() {
        if (running) return;
        running = true;
        scheduler.scheduleAtFixedRate(() -> {
            try {
                threadName = Thread.currentThread().getName();
                tickCount.incrementAndGet();
                manager.monitorExpiredSessions();
            } catch (Exception ex) {
                System.err.println("[ParkingTimer] Error monitoring expiry: " + ex.getMessage());
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    public void stop() {
        running = false;
        scheduler.shutdownNow();
    }

    public boolean isRunning() { return running; }
    public long getTickCount() { return tickCount.get(); }
    public String getThreadName() { return threadName; }
}
