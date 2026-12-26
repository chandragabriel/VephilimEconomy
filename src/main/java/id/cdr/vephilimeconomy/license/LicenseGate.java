package id.cdr.vephilimeconomy.license;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class LicenseGate {
    private static final URI API = URI.create("https://cadera.site/api/licenses/vephilim-economy");
    private final JavaPlugin plugin;
    private final Path dir;
    private final Runnable start;
    private volatile boolean closed;
    private boolean running;
    private long validUntil;
    private String installation;
    private String key;

    public LicenseGate(JavaPlugin plugin, Runnable start) {
        this.plugin = plugin;
        this.start = start;
        dir = plugin.getDataFolder().toPath().resolve("activation");
    }

    public void close() { closed = true; }

    public void begin() {
        try {
            YamlConfiguration config = new YamlConfiguration();
            config.load(new File(plugin.getDataFolder(), "license.yml"));
            key = config.getString("license-key", "").trim();
            if (!key.matches("CVE1-[0-9a-f]{64}")) throw new IOException();
            Files.createDirectories(dir);
            Path file = dir.resolve("installation");
            if (!Files.exists(file)) Files.writeString(file, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW);
            installation = UUID.fromString(Files.readString(file).trim()).toString();
        } catch (Exception ex) {
            stop("Periksa license.yml dan izin folder activation. Buat key di https://cadera.site/owner/licenses lalu restart.");
            return;
        }
        check();
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!closed && running && now() >= validUntil) stop("Masa aktivasi habis. Cek koneksi dan lisensi.");
        }, 20L, 20L);
    }

    private void stop(String reason) {
        plugin.getLogger().severe(reason);
        plugin.getServer().getPluginManager().disablePlugin(plugin);
    }

    private void check() {
        if (closed) return;
        var scheduler = plugin.getServer().getScheduler();
        scheduler.runTaskAsynchronously(plugin, () -> {
            Result result = request();
            if (closed) return;
            scheduler.runTask(plugin, () -> {
                if (closed) return;
                if (result.end <= now()) {
                    stop(result.message);
                    return;
                }
                validUntil = result.end;
                if (result.offline) plugin.getLogger().warning("Cadera offline. Izin lokal sampai " + Instant.ofEpochSecond(validUntil));
                if (!running) {
                    running = true;
                    try { start.run(); }
                    catch (RuntimeException | LinkageError error) {
                        plugin.getLogger().log(java.util.logging.Level.SEVERE, "Startup gagal", error);
                        stop("Economy dihentikan.");
                        return;
                    }
                }
                if (!closed) scheduler.runTaskLater(plugin, this::check, 20L * (result.offline ? 180 : 900));
            });
        });
    }

    private record Result(long end, boolean offline, String message) {}
    private static long now() { return Instant.now().getEpochSecond(); }

    private Result request() {
        Path cache = dir.resolve("lease");
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8)));
            String nonce = UUID.randomUUID().toString().replace("-", "");
            String json = "{\"key\":\"" + key + "\",\"installation\":\"" + installation
                    + "\",\"nonce\":\"" + nonce + "\",\"version\":\"1.7.0\"}";
            String pub;
            try (InputStream in = plugin.getResource("cadera-public.key")) {
                pub = in == null ? "" : new String(in.readAllBytes(), UTF_8).trim();
            }
            boolean pinned = !pub.isEmpty();
            String token;
            try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()) {
                if (pub.isEmpty()) pub = send(client, HttpRequest.newBuilder(API).GET());
                token = send(client, HttpRequest.newBuilder(API).header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)));
            } catch (IOException unavailable) {
                if (!Files.exists(cache) || !pinned)
                    return new Result(0,false,"Cadera tidak terjangkau dan izin offline tidak tersedia. Cek jaringan lalu restart.");
                return new Result(Lease.verify(Files.readString(cache), pub, hash, installation, null, now()), true, "");
            }
            long end = Lease.verify(token, pub, hash, installation, nonce, now());
            Path tmp = Files.createTempFile(dir,"lease",".tmp");
            try {
                Files.writeString(tmp, token);
                Files.move(tmp, cache, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(tmp); }
            return new Result(end,false,"");
        } catch (Exception ex) {
            try { Files.deleteIfExists(cache); } catch (IOException ignored) {}
            return new Result(0,false,"Aktivasi gagal. Cek lisensi, instalasi, waktu server, dan versi JAR.");
        }
    }

    private static String send(HttpClient client, HttpRequest.Builder builder) throws IOException, InterruptedException {
        var response = client.send(builder.timeout(Duration.ofSeconds(7)).build(), HttpResponse.BodyHandlers.ofString(UTF_8));
        int code = response.statusCode();
        if (code == 429 || code >= 500) throw new IOException();
        if (code != 200) throw new SecurityException();
        return response.body().trim();
    }
}
