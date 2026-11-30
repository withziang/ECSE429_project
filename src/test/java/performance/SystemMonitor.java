package performance;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Samples the machine's CPU use and free memory twice a second while an experiment runs. */
final class SystemMonitor implements AutoCloseable {

    private static final long SAMPLE_INTERVAL_MS = 500;
    private static final long BYTES_PER_MB = 1024 * 1024;

    record Usage(double cpuPercent, long freeMemoryMb) {
    }

    private record Sample(long timeMs, Usage usage) {
    }

    private final OperatingSystemMXBean system =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private final List<Sample> samples = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "system-monitor");
        thread.setDaemon(true);
        return thread;
    });

    private SystemMonitor() {
    }

    static SystemMonitor start() {
        SystemMonitor monitor = new SystemMonitor();
        monitor.system.getCpuLoad(); // the first reading only starts the OS counter, so it is thrown away
        monitor.scheduler.scheduleAtFixedRate(monitor::takeSample, SAMPLE_INTERVAL_MS, SAMPLE_INTERVAL_MS,
                TimeUnit.MILLISECONDS);
        return monitor;
    }

    /** Average CPU use and free memory over the samples taken since the given time. */
    Usage averageSince(long startMs) {
        List<Usage> window = samples.stream()
                .filter(sample -> sample.timeMs() >= startMs)
                .map(Sample::usage)
                .toList();
        if (window.isEmpty()) {
            return latest();
        }
        double cpuPercent = window.stream().mapToDouble(Usage::cpuPercent).average().orElseThrow();
        long freeMemoryMb = Math.round(window.stream().mapToLong(Usage::freeMemoryMb).average().orElseThrow());
        return new Usage(cpuPercent, freeMemoryMb);
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }

    private Usage latest() {
        return samples.isEmpty() ? currentUsage() : samples.get(samples.size() - 1).usage();
    }

    private void takeSample() {
        Usage usage = currentUsage();
        if (usage.cpuPercent() >= 0) { // negative when the OS cannot report CPU use yet
            samples.add(new Sample(System.currentTimeMillis(), usage));
        }
    }

    private Usage currentUsage() {
        return new Usage(system.getCpuLoad() * 100, system.getFreeMemorySize() / BYTES_PER_MB);
    }
}
