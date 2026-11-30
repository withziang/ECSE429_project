package performance;

import common.ApiClient;
import common.ApiResponse;
import common.HttpStatus;
import common.ServiceRunningCheck;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Times adding, changing and deleting one object of a resource as the number of objects grows.
 *
 * <p>At each object count, {@value #REPETITIONS} new objects are added, changed and deleted one at a time, and
 * the average time of each operation is written to {@code performance-results/<resource>.csv}. The CPU use and
 * free memory of each row are averaged over the step that grew the system to that count and measured it.
 * Every object the experiment creates is deleted at the end.
 */
public final class PerformanceExperiment {

    private static final List<String> RESOURCES = List.of("todos", "projects", "categories");
    private static final int[] OBJECT_COUNTS = {0, 100, 500, 1000, 2500, 5000, 10000};
    private static final int REPETITIONS = 50;
    private static final int WARM_UP_OPERATIONS = 1000;
    private static final Path RESULTS_DIRECTORY = Path.of("performance-results");
    private static final String CSV_HEADER = "resource,operation,objectCount,timeMs,cpuPercent,freeMemoryMb";

    private record Timed(ApiResponse response, double ms) {
    }

    private final String resource;
    private final SystemMonitor monitor;
    private final List<String> populatedIds = new ArrayList<>();
    private final List<String> csvLines = new ArrayList<>(List.of(CSV_HEADER));

    private PerformanceExperiment(String resource, SystemMonitor monitor) {
        this.resource = resource;
        this.monitor = monitor;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1 || !RESOURCES.contains(args[0])) {
            System.err.println("Usage: PerformanceExperiment <todos|projects|categories>");
            System.exit(1);
        }
        ServiceRunningCheck.assertRunning();
        try (SystemMonitor monitor = SystemMonitor.start()) {
            new PerformanceExperiment(args[0], monitor).run();
        }
    }

    private void run() throws IOException {
        warmUp();
        for (int objectCount : OBJECT_COUNTS) {
            long stepStartMs = System.currentTimeMillis();
            populateTo(objectCount);
            measureAt(objectCount, stepStartMs);
        }
        deleteAll(populatedIds);
        Path results = writeResults();
        System.out.println("Wrote " + results.toAbsolutePath());
    }

    /** Runs some operations first so that the first measurements are not slowed down by start-up work. */
    private void warmUp() {
        for (int i = 0; i < WARM_UP_OPERATIONS; i++) {
            String id = create();
            change(id);
            delete(id);
        }
    }

    private void populateTo(int objectCount) {
        while (populatedIds.size() < objectCount) {
            populatedIds.add(create());
        }
    }

    private void measureAt(int objectCount, long stepStartMs) {
        List<String> ids = new ArrayList<>();
        double addMs = 0;
        double changeMs = 0;
        double deleteMs = 0;
        for (int i = 0; i < REPETITIONS; i++) {
            Timed add = timed(() -> ApiClient.post(path(), RandomData.createBody(resource)), HttpStatus.CREATED);
            ids.add(idOf(add.response()));
            addMs += add.ms();
        }
        for (String id : ids) {
            changeMs += timed(() -> ApiClient.post(path(id), RandomData.changeBody()), HttpStatus.OK).ms();
        }
        for (String id : ids) {
            deleteMs += timed(() -> ApiClient.delete(path(id)), HttpStatus.OK).ms();
        }
        SystemMonitor.Usage usage = monitor.averageSince(stepStartMs);
        record(objectCount, "add", addMs / REPETITIONS, usage);
        record(objectCount, "change", changeMs / REPETITIONS, usage);
        record(objectCount, "delete", deleteMs / REPETITIONS, usage);
        System.out.printf(Locale.ROOT, "%s: %5d objects | add %6.3f ms | change %6.3f ms | delete %6.3f ms"
                        + " | CPU %5.1f %% | free memory %d MB%n", resource, objectCount, addMs / REPETITIONS,
                changeMs / REPETITIONS, deleteMs / REPETITIONS, usage.cpuPercent(), usage.freeMemoryMb());
    }

    private void record(int objectCount, String operation, double averageMs, SystemMonitor.Usage usage) {
        csvLines.add(String.format(Locale.ROOT, "%s,%s,%d,%.3f,%.1f,%d", resource, operation, objectCount,
                averageMs, usage.cpuPercent(), usage.freeMemoryMb()));
    }

    private Path writeResults() throws IOException {
        Files.createDirectories(RESULTS_DIRECTORY);
        return Files.write(RESULTS_DIRECTORY.resolve(resource + ".csv"), csvLines);
    }

    private String create() {
        return idOf(expect(ApiClient.post(path(), RandomData.createBody(resource)), HttpStatus.CREATED));
    }

    private void change(String id) {
        expect(ApiClient.post(path(id), RandomData.changeBody()), HttpStatus.OK);
    }

    private void delete(String id) {
        expect(ApiClient.delete(path(id)), HttpStatus.OK);
    }

    private void deleteAll(List<String> ids) {
        System.out.println("Deleting the " + ids.size() + " " + resource + " created by the experiment");
        ids.forEach(this::delete);
    }

    private String path() {
        return "/" + resource;
    }

    private String path(String id) {
        return path() + "/" + id;
    }

    private static Timed timed(Supplier<ApiResponse> request, int expectedStatus) {
        long start = System.nanoTime();
        ApiResponse response = request.get();
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        return new Timed(expect(response, expectedStatus), ms);
    }

    private static ApiResponse expect(ApiResponse response, int expectedStatus) {
        if (response.status() != expectedStatus) {
            throw new IllegalStateException("expected status " + expectedStatus + " but got " + response.status()
                    + ": " + response.body());
        }
        return response;
    }

    private static String idOf(ApiResponse response) {
        return response.json().path("id").asText();
    }
}
