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
    private boolean connect;
    private volatile boolean pairing;
    private volatile long expires;
    private volatile String code;
    private org.bukkit.command.CommandSender viewer;

    private static String randomHex(int length) {
        byte[] bytes = new byte[length];
        new java.security.SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private void showCode() {
        if (viewer == null || code == null || expires <= now()) return;
        String formatted = code.substring(0,4)+"-"+code.substring(4,8)+"-"+code.substring(8);
        viewer.sendMessage("Cadera Connect | "+formatted+" | "+(expires-now())+" detik tersisa");
        viewer.sendMessage("https://cadera.site/dashboard → Plugin Saya → pilih server. Jangan bagikan kode.");
    }

    private void standby() {
        plugin.getLogger().info("Menunggu Cadera Connect. Jalankan /cve activate sebagai admin.");
    }

    private boolean command(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("cdrvephilimeconomy.admin")) {
            sender.sendMessage("Economy belum aktif.");
            return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("activate") || !connect) {
            sender.sendMessage(connect ? "Belum aktif. Gunakan /cve activate." : "Memeriksa lisensi.");
            return true;
        }
        viewer = sender;
        if (pairing) {
            if (expires > now()) showCode();
            else sender.sendMessage("Meminta kode dari Cadera…");
            return true;
        }
        if (key != null && !key.isEmpty()) {
            sender.sendMessage("Memeriksa aktivasi tersimpan. Coba lagi sebentar.");
            return true;
        }
        key = "CVE1-" + randomHex(32);
        try { Files.writeString(dir.resolve("connect.key"),key); }
        catch (IOException ex) { key = ""; sender.sendMessage("Gagal menyimpan identitas Connect."); return true; }
        pairing = true;
        sender.sendMessage("Meminta kode dari Cadera…");
        check();
        return true;
    }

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
            connect = key.isEmpty();
            if (!connect && !key.matches("CVE1-[0-9a-f]{64}")) throw new IOException();
            Files.createDirectories(dir);
            Path file = dir.resolve("installation");
            if (!Files.exists(file)) Files.writeString(file, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW);
            installation = UUID.fromString(Files.readString(file).trim()).toString();
        } catch (Exception ex) {
            stop("Periksa license.yml dan izin folder activation. Buat key di https://cadera.site/owner/licenses lalu restart.");
            return;
        }
        plugin.getCommand("cve").setExecutor((sender, cmd, label, args) -> command(sender,args));
        if (connect) {
            try {
                Path saved = dir.resolve("connect.key");
                if (Files.exists(saved)) key = Files.readString(saved).trim();
                if (!key.matches("CVE1-[0-9a-f]{64}")) key = "";
            } catch (IOException ex) { stop("Gagal membaca identitas Connect."); return; }
        }
        if (key.isEmpty()) standby();
        else check();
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
            boolean rotate = pairing && now() >= expires;
            Result result = request(rotate);
            if (closed) return;
            scheduler.runTask(plugin, () -> {
                if (closed) return;
                if (result.end <= now()) {
                    if (connect && !running) {
                        if (pairing && result.end == -1) {
                            if (rotate) showCode();
                            scheduler.runTaskLater(plugin,this::check,100L);
                        } else if (result.end == -2) {
                            pairing = false;
                            expires = 0;
                            key = "";
                            try { Files.deleteIfExists(dir.resolve("connect.key")); }
                            catch (IOException ex) { stop("Gagal melepas identitas Connect."); return; }
                            standby();
                        } else {
                            if (viewer != null) viewer.sendMessage("Connect belum tersedia. Mencoba lagi dalam 30 detik.");
                            scheduler.runTaskLater(plugin,this::check,600L);
                        }
                        return;
                    }
                    stop(result.message);
                    return;
                }
                pairing = false;
                code = null;
                if (viewer != null) viewer.sendMessage("VephilimEconomy terhubung ke Cadera Connect.");
                viewer = null;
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

    private Result request(boolean rotate) {
        Path cache = dir.resolve("lease");
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8)));
            String nonce = UUID.randomUUID().toString().replace("-", "");
            String json = "{\"key\":\"" + key + "\",\"installation\":\"" + installation
                    + "\",\"nonce\":\"" + nonce + "\",\"version\":\"1.7.1\"}";
            String pub;
            try (InputStream in = plugin.getResource("cadera-public.key")) {
                pub = in == null ? "" : new String(in.readAllBytes(), UTF_8).trim();
            }
            boolean pinned = !pub.isEmpty();
            String token;
            try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()) {
                if (pub.isEmpty()) pub = send(client, HttpRequest.newBuilder(API).GET());
                if (rotate) {
                    String next = randomHex(6).toUpperCase(Locale.ROOT);
                    String body = json.substring(0,json.length()-1)+",\"action\":\"pair\",\"code\":\""+next+"\"}";
                    long deadline = now()+900;
                    String result = send(client,HttpRequest.newBuilder(API).header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)));
                    if (result.equals("pending")) {
                        code = next;
                        expires = deadline;
                        return new Result(-1,false,"");
                    }
                }
                token = send(client, HttpRequest.newBuilder(API).header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)));
            } catch (IOException unavailable) {
                if (!Files.exists(cache) || !pinned)
                    return new Result(0,false,"Cadera tidak terjangkau dan izin offline tidak tersedia. Cek jaringan lalu restart.");
                return new Result(Lease.verify(Files.readString(cache), pub, hash, installation, null, now()), true, "");
            }
            if (token.equals("denied")) {
                Files.deleteIfExists(cache);
                return new Result(pairing && !rotate ? -1 : -2,false,"Lisensi ditolak atau dilepas.");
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
        if (code == 403 && response.body().trim().equals("denied")) return "denied";
        if (code != 200) throw new SecurityException();
        return response.body().trim();
    }
}
