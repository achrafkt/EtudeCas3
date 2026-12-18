import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Petit générateur de charge (équivalent JMeter "Thread Group" en boucle),
 * lancé sans build : java load-test/LoadTest.java ...
 *
 * Mode "load" (fermé, N utilisateurs qui enchaînent les requêtes) :
 *   java LoadTest.java load --url http://localhost:8082/api/clients/1/car/rest
 *        --threads 100 --duration 20 --warmup 5 --label eureka/rest
 *        --metrics http://localhost:8082,http://localhost:8081 --csv results/perf.csv
 *
 * Mode "rate" (ouvert, débit fixe, chronologie seconde par seconde) :
 *   java LoadTest.java rate --urls u1,u2,u3 --rate 100 --duration 60 --csv results/timeline.csv
 */
public class LoadTest {

    static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .executor(Executors.newVirtualThreadPerTaskExecutor())
            .build();

    public static void main(String[] args) throws Exception {
        Map<String, String> opt = parse(args);
        switch (args[0]) {
            case "load" -> load(opt);
            case "rate" -> rate(opt);
            default -> throw new IllegalArgumentException("mode inconnu : " + args[0]);
        }
    }

    // ------------------------------------------------------------------ load
    static void load(Map<String, String> opt) throws Exception {
        URI uri = URI.create(opt.get("url"));
        int threads = Integer.parseInt(opt.getOrDefault("threads", "10"));
        int duration = Integer.parseInt(opt.getOrDefault("duration", "20"));
        int warmup = Integer.parseInt(opt.getOrDefault("warmup", "5"));
        String label = opt.getOrDefault("label", uri.getPath());
        List<String> metricsHosts = opt.containsKey("metrics")
                ? Arrays.asList(opt.get("metrics").split(",")) : List.of();

        long start = System.nanoTime();
        long measureFrom = start + TimeUnit.SECONDS.toNanos(warmup);
        long end = measureFrom + TimeUnit.SECONDS.toNanos(duration);

        ConcurrentLinkedQueue<long[]> perThread = new ConcurrentLinkedQueue<>();
        AtomicLong ok = new AtomicLong();
        AtomicLong ko = new AtomicLong();
        HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build();

        // Échantillonnage CPU / mémoire via Actuator pendant la phase mesurée
        Map<String, List<double[]>> samples = new ConcurrentHashMap<>();
        Thread sampler = Thread.ofVirtual().start(() -> {
            while (System.nanoTime() < end) {
                if (System.nanoTime() >= measureFrom) {
                    for (String host : metricsHosts) {
                        double cpu = metric(host, "process.cpu.usage");
                        double mem = metric(host, "jvm.memory.used");
                        samples.computeIfAbsent(host, h -> new ArrayList<>()).add(new double[]{cpu, mem});
                    }
                }
                sleep(1000);
            }
        });

        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int t = 0; t < threads; t++) {
                exec.submit(() -> {
                    long[] lat = new long[1 << 16];
                    int n = 0;
                    while (true) {
                        long t0 = System.nanoTime();
                        if (t0 >= end) break;
                        boolean success;
                        try {
                            HttpResponse<Void> r = HTTP.send(req, HttpResponse.BodyHandlers.discarding());
                            success = r.statusCode() == 200;
                        } catch (Exception e) {
                            success = false;
                        }
                        long t1 = System.nanoTime();
                        if (t0 >= measureFrom && t1 <= end) {
                            if (success) {
                                ok.incrementAndGet();
                                if (n == lat.length) lat = Arrays.copyOf(lat, n * 2);
                                lat[n++] = t1 - t0;
                            } else {
                                ko.incrementAndGet();
                            }
                        }
                    }
                    perThread.add(Arrays.copyOf(lat, n));
                    return null;
                });
            }
        }
        sampler.join();

        long[] all = perThread.stream().flatMapToLong(Arrays::stream).sorted().toArray();
        double avg = Arrays.stream(all).average().orElse(0) / 1e6;
        double p50 = pct(all, 50), p95 = pct(all, 95), p99 = pct(all, 99);
        double max = all.length == 0 ? 0 : all[all.length - 1] / 1e6;
        long total = ok.get() + ko.get();
        double rps = ok.get() / (double) duration;
        double errPct = total == 0 ? 0 : 100.0 * ko.get() / total;

        StringBuilder res = new StringBuilder(String.format(Locale.ROOT,
                "%s,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%.1f,%.2f",
                label, threads, total, avg, p50, p95, p99, max, rps, errPct));
        StringBuilder human = new StringBuilder(String.format(Locale.ROOT,
                "[%s] threads=%d req=%d avg=%.1fms p95=%.1fms p99=%.1fms debit=%.0f req/s erreurs=%.2f%%",
                label, threads, total, avg, p95, p99, rps, errPct));
        for (String host : metricsHosts) {
            List<double[]> s = samples.getOrDefault(host, List.of());
            double cpuAvg = s.stream().mapToDouble(x -> x[0]).average().orElse(0) * 100;
            double cpuMax = s.stream().mapToDouble(x -> x[0]).max().orElse(0) * 100;
            double memMax = s.stream().mapToDouble(x -> x[1]).max().orElse(0) / (1024 * 1024);
            res.append(String.format(Locale.ROOT, ",%.1f,%.1f,%.0f", cpuAvg, cpuMax, memMax));
            human.append(String.format(Locale.ROOT, " | %s cpu=%.0f%% (max %.0f%%) mem=%.0fMB",
                    URI.create(host).getPort(), cpuAvg, cpuMax, memMax));
        }
        System.out.println(human);
        appendCsv(opt.get("csv"),
                "label,threads,requests,avg_ms,p50_ms,p95_ms,p99_ms,max_ms,throughput_rps,error_pct,"
                        + "client_cpu_avg_pct,client_cpu_max_pct,client_mem_max_mb,"
                        + "voiture_cpu_avg_pct,voiture_cpu_max_pct,voiture_mem_max_mb",
                res.toString());
    }

    // ------------------------------------------------------------------ rate
    static void rate(Map<String, String> opt) throws Exception {
        List<String> urls = Arrays.asList(opt.get("urls").split(","));
        int rate = Integer.parseInt(opt.getOrDefault("rate", "100"));
        int duration = Integer.parseInt(opt.getOrDefault("duration", "60"));
        String csv = opt.get("csv");

        // [seconde][url] -> {ok, ko, somme latences ms}
        long[][][] buckets = new long[duration + 15][urls.size()][3];
        long start = System.nanoTime();
        long intervalNs = 1_000_000_000L / rate;

        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            long next = start;
            long i = 0;
            while (next < start + TimeUnit.SECONDS.toNanos(duration)) {
                long wait = next - System.nanoTime();
                if (wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
                int u = (int) (i++ % urls.size());
                long sentAt = System.nanoTime();
                int sec = (int) ((sentAt - start) / 1_000_000_000L);
                exec.submit(() -> {
                    boolean success;
                    try {
                        HttpRequest req = HttpRequest.newBuilder(URI.create(urls.get(u)))
                                .timeout(Duration.ofSeconds(10)).GET().build();
                        success = HTTP.send(req, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
                    } catch (Exception e) {
                        success = false;
                    }
                    long ms = (System.nanoTime() - sentAt) / 1_000_000;
                    synchronized (buckets) {
                        buckets[sec][u][success ? 0 : 1]++;
                        buckets[sec][u][2] += ms;
                    }
                    return null;
                });
                next += intervalNs;
            }
        }

        StringBuilder header = new StringBuilder("second");
        for (String url : urls) {
            String m = url.substring(url.lastIndexOf('/') + 1);
            header.append(',').append(m).append("_ok,").append(m).append("_ko,").append(m).append("_avg_ms");
        }
        List<String> lines = new ArrayList<>();
        for (int s = 0; s < duration; s++) {
            StringBuilder line = new StringBuilder().append(s);
            for (int u = 0; u < urls.size(); u++) {
                long[] b = buckets[s][u];
                long n = b[0] + b[1];
                line.append(',').append(b[0]).append(',').append(b[1]).append(',').append(n == 0 ? 0 : b[2] / n);
            }
            lines.add(line.toString());
        }
        if (csv != null) {
            Files.write(Path.of(csv), (header + "\n" + String.join("\n", lines) + "\n").getBytes());
        }
        // Résumé par client
        for (int u = 0; u < urls.size(); u++) {
            long okTot = 0, koTot = 0;
            int firstKo = -1, lastKo = -1;
            for (int s = 0; s < duration; s++) {
                okTot += buckets[s][u][0];
                koTot += buckets[s][u][1];
                if (buckets[s][u][1] > 0) {
                    if (firstKo < 0) firstKo = s;
                    lastKo = s;
                }
            }
            System.out.printf(Locale.ROOT, "%-55s ok=%d ko=%d echec=%.1f%% premiere_erreur=%ss derniere_erreur=%ss%n",
                    urls.get(u), okTot, koTot, 100.0 * koTot / Math.max(1, okTot + koTot),
                    firstKo < 0 ? "-" : firstKo, lastKo < 0 ? "-" : lastKo);
        }
    }

    // ------------------------------------------------------------------ utils
    static final Pattern VALUE = Pattern.compile("\"value\"\\s*:\\s*([0-9.Ee+-]+)");

    static double metric(String host, String name) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(host + "/actuator/metrics/" + name))
                    .timeout(Duration.ofSeconds(2)).build();
            String body = HTTP.send(req, HttpResponse.BodyHandlers.ofString()).body();
            Matcher m = VALUE.matcher(body);
            return m.find() ? Double.parseDouble(m.group(1)) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    static double pct(long[] sorted, int p) {
        if (sorted.length == 0) return 0;
        int idx = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, idx)] / 1e6;
    }

    static void appendCsv(String file, String header, String line) throws IOException {
        if (file == null) return;
        Path p = Path.of(file);
        if (!Files.exists(p)) Files.writeString(p, header + "\n");
        Files.writeString(p, line + "\n", StandardOpenOption.APPEND);
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static Map<String, String> parse(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 1; i + 1 < args.length; i += 2) m.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        return m;
    }
}
