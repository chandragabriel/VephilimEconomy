## Cadera Connect 1.7.1

1. Pasang JAR, biarkan license.yml kosong dan jalankan server. Economy menunggu aktivasi.
2. Admin atau console menjalankan `/cve activate`. Kode pribadi berubah tiap 15 menit selama menunggu. Jalankan ulang untuk melihat kode saat ini.
3. Masuk ke https://cadera.site/dashboard dan daftarkan server di Server Saya. Di Plugin Saya masukkan kode untuk server tersebut. Semua akun dengan slot tersedia bisa aktivasi. Pembatasan unduh premium tetap terpisah.
4. Tunggu sekitar 5 detik. Ekonomi mulai tanpa restart. Jangan bagikan folder activation karena berisi identitas server.
5. Untuk pindah, pilih Lepaskan di Plugin Saya. Penghapusan server juga melepas slot. Plugin lama berhenti saat validasi berikutnya. Restart untuk memasangkan ulang. Server terpilih adalah label di akun, alamat jaringan tidak diverifikasi.

## Lisensi manual lama

1. Owner membuat lisensi di https://cadera.site/owner/licenses (0 hari untuk selamanya). Salin key sekali.
2. Jalankan plugin sekali. Tanpa key hanya plugin ini yang dinonaktifkan.
3. Isi `license-key: "CVE1-..."` di `plugins/CdrVephilimEconomy/license.yml` lalu restart penuh. Reload toko tidak mengganti key.
4. Pastikan panel mencatat instalasi dan versi. Jangan bagikan license.yml atau folder activation. Pertahankan UUID instalasi saat memperbarui JAR. Saat pindah server gunakan Reset dan ganti key.

API menerima key lewat HTTPS, UUID instalasi, nonce dan versi. Satu key mengikat satu UUID, salinan lengkap folder bisa menyalin identitas itu. Cek setiap 15 menit. Penolakan menghentikan plugin. Jika koneksi gagal, build dengan cadera-public.key dari CI memverifikasi bukti Ed25519 hingga 72 jam sejak verifikasi terakhir atau sampai lisensi berakhir, mana yang lebih awal. Pencabutan baru diketahui saat tersambung kembali. Build tanpa kunci publik wajib online. Setelah plugin berhenti, perbaiki penyebab lalu restart.

## v1.6.0 • Satu NPC, banyak kategori

Cadangkan plugin sebelum upgrade. Pasang satu JAR v1.6.0 saat server mati. NPC Citizens dan kategori harus sudah ada. Dua contoh nonaktif tersedia di plugins/CdrVephilimEconomy/npcs/ setelah startup.

### Panel hosting

- Salin pedagang.yml.example menjadi pedagang.yml atau pengepul.yml.example menjadi pengepul.yml. Ubah npc-id, type, display-name, size dan categories. Hanya file berakhiran .yml yang dibaca. Satu file per ID Citizens.
- Kunci kategori sama persis dengan ID di shops/. Kategori tetap harus aktif, sesuai mode dan jam buka. Atur npc-id: -1 di file kategori jika seluruh binding dikelola lewat npcs/. ID kategori yang sama dapat dipakai oleh beberapa NPC. Stok, kuota dan harga tetap milik kategori.
- Slot dihitung dari nol, unik dan lebih kecil dari size (9/18/27/36/45/54). Gunakan AUTO, material vanilla, atau ID ItemsAdder untuk ikon. Sisakan dua slot bebas di SELL untuk fitur penjualan massal.
- Jalankan cve reload lalu cve doctor di konsol hosting. Periksa pesan jika file ditolak. Hapus referensi NPC dahulu sebelum menghapus kategori.
- Tanpa file NPC khusus, beberapa toko BUY dengan npc-id yang sama otomatis digabung. Pengepul lama tetap menerima seluruh kategori jual. File khusus mengganti daftar kategori untuk ID tersebut, termasuk cakupan Jual Semua. Satu NPC tidak boleh merangkap BUY dan SELL. Lepas binding lama yang berbeda tipe sebelum mengubah tipe. Hapus file khusus dan reload untuk kembali ke binding lama.

### Dalam game

/cve admin → Multi NPC → klik kanan NPC → pilih BUY atau SELL saat daftar kosong → klik kategori → pilih posisi. Klik lagi untuk mengubah ikon atau melepas kategori. Atur ukuran dan nama, simpan lalu konfirmasi. Daftar khusus bersifat tetap sehingga kategori baru perlu ditambahkan sendiri. File baru disimpan sebagai npcs/npc-<id>.yml.

Jika hanya satu kategori yang buka, produk langsung tampil. Tombol panah kembali ada di slot kosong terakhir jika diperlukan. Pada toko yang seluruh slotnya berisi produk, tekan Q di atas slot toko. Pada SELL dengan satu kategori, kembali ke menu untuk membuka Jual Semua atau memilih barang.

Uji di staging dengan dua NPC berjauhan yang memakai kategori sama. Cek stok dan kuota bersama, pindah NPC setelah menu terbuka, pembatasan SELL per NPC, klik kembali, tutup toko, dan reload dengan slot duplikat. Panduan versi lama berikut berlaku untuk fitur lainnya.

## v1.5.0 • Pedagang dan Pengepul

Panduan versi ini menggantikan petunjuk lama tentang lokasi kategori dan binding NPC. Versi sebelumnya tetap didokumentasikan di bawah.

1. Matikan server dan cadangkan folder plugin utuh serta JAR lama. Pasang hanya CdrVephilimEconomy-1.5.0.jar. Uji pada salinan server dengan saldo Vault terpisah.
2. Startup memindahkan kategori lama ke shops/buy/ (BUY, campuran, kosong) atau shops/sell/ (khusus SELL). File lama dicadangkan. Jangan salin ulang file yang sudah dimigrasi. Sebelum downgrade, pulihkan folder lama termasuk stok dan jurnal yang sudah direkonsiliasi.
3. /cve admin → Bind NPC Pengepul → klik kanan Citizens dalam 30 detik → konfirmasi. Alternatif /cve collector 12 jika ID NPC benar-benar 12. Lepas dengan /cve collector -1. ID ini berlaku untuk seluruh kategori dan disimpan dalam snapshot internal shops.yml. Gunakan NPC berbeda dari NPC BUY.
4. /cve admin → Buy Shop Manager atau Sell Shop Manager. Buat kategori, tambahkan item, pilih mode dan aktifkan toko. Untuk BUY bind satu NPC per toko. Untuk SELL dan BUY_SELL, semua kategori aktif yang sedang buka otomatis tersedia di Pengepul. NPC lama khusus SELL berhenti melayani transaksi. Sebelum bind Pengepul, seluruh penjualan pemain belum tersedia.
5. Lewat panel hosting buat satu file per ID, misalnya shops/sell/mining.yml. Pertahankan ID unik di seluruh folder. Gunakan mining_buy dan mining_sell bila memerlukan dua stok terpisah. Untuk stok bersama gunakan satu listing BUY_SELL di shops/buy/. Mode produk menentukan arah transaksi. Jalankan /cve reload lalu /cve doctor.

```yaml
shops:
  mining:
    display-name: "<gold>Hasil Tambang</gold>"
    enabled: true
    npc-id: -1
    size: 27
    listings:
      iron:
        material: IRON_INGOT
        slot: 13
        mode: SELL
        sell-price: 125
        initial-stock: 0
        max-stock: 512
```

Klik kiri di pedagang untuk membeli. Klik kanan di kategori Pengepul untuk menjual. Shift menambah jumlah sesuai konfigurasi. Judul dan label menu tersedia di gui/buy.yml, gui/sell.yml dan gui/sell-categories.yml. Tema ItemsAdder mempertahankan posisi judul asli.

Pengepul menawarkan Jual semua dan Pilih barang dari inventory. Klik tumpukan untuk memilih secara virtual. Tidak ada penitipan item. Harga tertinggi diprioritaskan untuk template yang sama, dengan batas kuota dan kapasitas. Periksa semua halaman estimasi sebelum konfirmasi. Batch diproses berurutan dengan cooldown dan pengecekan ulang harga, jarak, jam, saldo, stok serta metadata. Tutup menu untuk menghentikan sisa antrean. Transaksi sukses sebelumnya tetap berlaku. Jika ada penolakan, buka ulang estimasi untuk sisa barang.

Uji kedua arah pada produk campuran, dua pemain bersamaan, barang ItemsAdder berbeda dengan bahan dasar sama, inventory penuh, harga berubah, ESC, keluar server, menjauh dari Pengepul, kuota, dan restart. Cocokkan laporan pembayaran dengan saldo, inventory dan stok sesungguhnya sebelum produksi.

## v1.4.0 • Jadwal, kuota, pasokan dan harga

Gunakan /cve admin dengan izin admin penuh. Lakukan backup saat server mati sebelum upgrade. Default toko lama tetap buka 24 jam tanpa kuota dan memakai stok terbatas tanpa restock.

- Kategori → Pengaturan toko → Jam dan kuota. Masukkan HHMM dalam WIB (contoh 2200 hingga 0200). Jam akhir tidak termasuk. Jam yang sama berarti 24 jam. Kuota menghitung unit BUY dan SELL bersama untuk tiap UUID per toko termasuk shift-click, reset pukul 00.00 WIB. Nilai 0 menonaktifkan pencatatan kuota. Menu yang terlanjur terbuka tetap diperiksa saat transaksi.
- Kategori → item → Restock. Interval 0 berarti mati. Jumlah 0 mengisi sampai maksimum. Hanya listing BUY dan BUY_SELL pada toko aktif yang diisi. Jadwal tetap berjalan di luar jam buka, dicek tiap 10 detik dan berhenti selama safety stop. Setelah downtime hanya satu pengisian tertunda. Mode tanpa batas membekukan stok tersimpan untuk kedua arah transaksi. Kuota dan pembayaran tetap berlaku. Hindari SELL tanpa batas jika sumber barang tidak terkendali.
- Kategori → item → Harga dinamis. Aktifkan sakelar global dan sakelar item. Sakelar global memengaruhi semua kebijakan. Atur target rasio 0.05–0.95, sensitivitas 0–5, pengali minimum dan maksimum >0 sampai 10. Nilai desimal lewat Angka khusus. Simpan satu perubahan per konfirmasi. Harga tetap mengikuti stabilisasi pasar yang sudah ada. Stok beku tidak memberikan sinyal perubahan stok.
- Di shops/<id>.yml, open-minute dan close-minute adalah menit sejak tengah malam (0–1439). daily-limit berada di tingkat toko. unlimited, restock-minutes dan restock-amount berada di tiap listing. Harga dinamis tetap di settings/pricing.yml. Kuota dan timer disimpan di data/stock.yml. Jangan menghapus snapshot atau penanda stok.

Uji staging: coba shift-click di atas sisa kuota, toko lintas tengah malam, restart sebelum jadwal restock, transaksi dua arah saat stok tanpa batas, dan harga sebelum/sesudah cooldown. Periksa saldo, item, audit, sisa kuota dan stok. Lanjutkan tes v1.3 berikut.

## v1.3.0 • ItemsAdder dan editor tampilan

Versi ini mencakup v1.1 dan v1.2. Cadangkan folder plugin lengkap ketika server mati. Uji pada salinan server dengan provider ekonomi terpisah sebelum produksi. Ikuti catatan migrasi v1.2 di bawah jika masih memakai lokasi stok lama.

### Instalasi

1. Ekstrak JAR dari artifact CdrVephilimEconomy-1.3.0 ke plugins. Sisakan satu versi plugin.
2. Untuk tema, ekstrak artifact VephilimEconomy-ItemsAdder-1.3.0 ke plugins sehingga ada `plugins/ItemsAdder/contents/vephilim_economy/shop.yml`. Jangan menimpa namespace lain.
3. Jalankan server. Muat konten dengan `/iareload`, bangun pack dengan `/iazip`, lalu pastikan klien memakai pack terbaru.
4. Buka `/cve admin` → kategori → Pengaturan toko → Tampilan toko. Pilih ocean, amber atau none. Pilih ikon kategori, dekorasi dan pola border, bottom atau empty. Dekorasi hanya mengisi slot kosong. Preview tidak menjalankan transaksi. Tema default none. Tanpa API/tema yang tersedia, judul biasa digunakan.

### Menambah item

Klik Tambah dari inventory, klik kiri item sumber, pilih slot kosong lalu atur harga dan stok. Item sumber tidak dikonsumsi. Gunakan item template yang memang boleh diduplikasi. Hindari item berisi barang, ID unik, data pribadi, atau item yang terikat pada seorang pemain. Metadata disalin dari satu unit dengan batas 64 KiB teks Base64. Perintah additem berbasis material tetap untuk item polos.

Contoh bagian kategori di shops/ore.yml (sesuaikan material dasar dan ID dengan pack sendiri).

```yaml
shops:
  ore:
    enabled: false
    npc-id: -1
    size: 27
    gui:
      theme: ocean
      icon: DIAMOND
      decoration: BLUE_STAINED_GLASS_PANE
      pattern: border
    listings:
      crystal:
        material: AMETHYST_SHARD
        itemsadder: "contoh:crystal"
        slot: 13
        mode: BUY_SELL
        buy-price: 50
        sell-price: 25
        initial-stock: 8
        max-stock: 64
```

GUI menyimpan snapshot item-data beserta ID ItemsAdder jika dikenali. Untuk listing ItemsAdder manual tanpa snapshot, template diambil dari registry saat transaksi. Jika ID, material atau snapshot tidak cocok, listing tidak dapat diperdagangkan. Setelah mengganti model atau metadata di pack, periksa ulang template. Jangan menghapus item-data untuk barang custom non-ItemsAdder karena itu akan menjadikan listing material polos.

### Uji gabungan di server

- Cek ukuran 9, 18, 27, 36, 45, 54 dengan kedua tema. Bandingkan preview dan tampilan NPC. Periksa area inventory bawah dan perataan judul.
- Siapkan item polos serta dua item custom berbeda dengan material dasar sama. Jual satu jenis dan periksa jenis lain tetap utuh. Beli ulang dan periksa nama, lore, enchantment dan data custom.
- Uji inventory penuh, stok kosong, item rusak, shift-click, reload pack, NPC yang tidak aktif, dan ID ItemsAdder yang hilang. Pastikan transaksi yang ditolak tidak mengubah saldo, stok atau inventory.
- Ikuti juga pengujian binding, migrasi dan restart v1.2 di bawah.

## v1.2.0 • Pengelolaan toko lewat inventory

**Upgrade saat server mati.** Simpan salinan lengkap folder plugin, termasuk file tersembunyi, dan JAR lama. Pasang satu JAR v1.2.0. Versi ini sudah mencakup v1.1.0. Uji dahulu pada salinan server dengan provider ekonomi terpisah. Untuk rollback sebelum transaksi baru terjadi, pulihkan seluruh folder lama beserta JAR lama. Jangan menjalankan versi lama dengan folder baru karena lokasi stok berbeda. Setelah ada transaksi, rekonsiliasi stok dan saldo dahulu.

| Lokasi | Fungsi |
|---|---|
| shops/*.yml | Satu file per kategori |
| gui/admin.yml | Judul, dekorasi dan ikon, label, slot toolbar utama. Buka ulang menu setelah diedit. |
| settings/pricing.yml | Kebijakan harga |
| messages/player.yml | Pesan pemain per kunci tanpa pembungkus messages. Nilai di config.yml menjadi fallback. |
| data/stock.yml | Stok, backup dan penanda inisialisasi. Jangan menghapus data atau file tersembunyi .layout-v2. |
| backups/ | Salinan migrasi dan backup manual |
| config.yml | Pengaturan runtime dan governance |

Jika root dan data berisi dua sumber stok, startup berhenti. Simpan keduanya dan periksa jurnal sebelum memilih snapshot yang benar.

### Uji di Paper 1.21.11 dengan Citizens dan Vault

1. Catat NPC, harga, stok, dan saldo akun uji. Bandingkan lagi sesudah startup dan restart kedua. Jalankan /cve doctor.
2. /cve admin → Buat shop → masukkan ID dengan keyboard inventory. Buka kategori dan ubah nama serta ukuran melalui Pengaturan toko.
3. Tambah dari inventory → klik kiri material vanilla di inventory bawah. Sejak v1.3 metadata ikut disalin. Periksa jumlah item pemain tetap sama setelah menutup menu. 
4. Pilih slot kosong. Atur mode, harga, stok awal dan batas, lalu simpan. Coba angka khusus dan tombol ±1/10/100. Perubahan harga tetap mengikuti aturan governance. Untuk BUY_SELL isi kedua harga dan pastikan BUY ≥ SELL.
5. Buka preview. Uji klik biasa, shift, tombol angka dan drag. Pastikan tidak terjadi transaksi. Tutup dengan ESC.
6. Bind dari daftar NPC atau klik kanan NPC lalu konfirmasi. Aktifkan toko. Uji transaksi dari akun pemain, cek saldo, stok, lalu coba menyimpan perubahan stok lama setelah ada transaksi. Editor harus meminta pemeriksaan ulang.
7. Uji /cve backup, /cve reload, /cve reload hard dan restart. Periksa saldo, stok, binding dan hak akses pemain biasa.

## v1.1.0 • Shop Manager

- Gunakan Java 21 dan Paper 1.21.11 dengan Vault, provider ekonomi, dan Citizens. Stop server dan cadangkan folder plugin sebelum upgrade.
- Startup pertama memecah katalog ke `plugins/CdrVephilimEconomy/shops/<id>.yml` setelah validasi. Pertahankan struktur `shops.<id>` dan gunakan satu ID per file. Salin satu kategori lalu ganti nama file dan ID untuk menambah kategori. Gunakan huruf kecil, angka, tanda minus atau garis bawah.
- Edit kategori di folder tersebut. File root `shops.yml` adalah snapshot internal untuk journal dan schema. Jangan mengeditnya langsung. Penghapusan file menghapus kategori saat reload. Jangan mengosongkan folder secara manual.
- `/cve admin` membutuhkan `cdrvephilimeconomy.admin`. Pilih kategori → Bind NPC → klik kanan Citizens dalam 30 detik → konfirmasi. Buka kembali menu untuk membatalkan. Aktifkan shop secara terpisah. Input nama, item, harga dan stok memakai tautan perintah di chat, lengkapi lalu kirim.
- `/cve reload` memvalidasi kategori dan memuat runtime. `/cve reload hard` juga menolak transaksi pending, flush stok dan membuat backup sebelum membangun ulang runtime transaksi, harga, audit, GUI dan listener. Safety lock tetap aktif. Ganti JAR dengan restart server.
- `/cve backup` menyimpan snapshot konfigurasi inti, kategori dan stok di `backups/shop-*`. Untuk memulihkan konfigurasi, stop server, simpan salinan kondisi terkini, ganti folder shops beserta shops.yml dari satu backup lalu restart. Jangan menimpa stok atau jurnal saat ada transaksi yang belum direkonsiliasi. Backup ini tidak mencakup saldo provider Vault. Kelola retensi backup secara manual.

# CdrVephilimEconomy

`CdrVephilimEconomy` adalah economy plugin khusus **Vephilim Roleplay** dengan pendekatan NPC-first. Citizens menjadi front-end perdagangan, sedangkan plugin menangani stock, harga, transaksi, recovery, audit, shop management, governance staff, controlled dynamic pricing, dan RP market events.

## Status

- **Current development:** `1.0.0-RC1` — Production Hardening
- **Frozen RP Market Events baseline:** `0.1.0-beta.5`
- **Frozen Controlled Dynamic Pricing baseline:** `0.1.0-beta.4`
- **Frozen Governance baseline:** `0.1.0-beta.3`
- **Frozen Shop Management baseline:** `0.1.0-beta.2`
- **Frozen Core Economy baseline:** `0.1.0-beta.1`
- Active branch: `dev/v1.0.0`

`1.0.0-RC1` bukan production FINAL. RC ini menutup gap persistence/runtime yang ditemukan saat final production audit awal.

## 1.0.0-RC1 Production Hardening

RC1 menambahkan:

- official Vephilim NPC catalog (`food`, `ore`, `farmer`, `fisherman`);
- `governance.yml.initialized` untuk mencegah assignment governance ter-reset diam-diam saat primary file hilang;
- deterministic recovery dari `governance.yml.bak` bila marker menunjukkan state pernah diinisialisasi;
- fail-closed bila governance primary hilang dan backup tidak valid/tersedia;
- post-commit governance audit semantics: mutation yang sudah committed tidak lagi dilaporkan sebagai gagal hanya karena SUCCESS audit write gagal;
- explicit `MarketRuntimeBootstrap` untuk single registration supply listener + expiry lifecycle.

Dokumentasi RC1: [`docs/V1_RC1.md`](docs/V1_RC1.md)  
Production regression plan: [`docs/V1_TEST_PLAN.md`](docs/V1_TEST_PLAN.md)

## Official Vephilim NPC Catalog

Default `shops.yml` membawa empat shop resmi:

```text
food       — player BUY makanan dari NPC
ore        — player SELL ore/mineral ke NPC
farmer     — player SELL hasil farm ke NPC
fisherman  — player SELL hasil nelayan ke NPC
```

Harga dan blacklist resmi: [`docs/VEPHILIM_NPC_CATALOG.md`](docs/VEPHILIM_NPC_CATALOG.md).

Semua default shop tetap:

```yaml
npc-id: -1
enabled: false
```

Existing server yang sudah memiliki `plugins/CdrVephilimEconomy/shops.yml` tidak ditimpa otomatis. Catalog harus di-merge ke kategori terkait atau dibuat melalui `/cve shop ...` agar binding/config existing aman.

## Core Economy

- Citizens NPC shop.
- BUY / SELL / BUY_SELL per listing.
- Persistent stock.
- Vault economy bridge.
- transaction journal + persistent safety lock.
- anti-double-click / per-player in-flight / listing lock.
- stale-GUI price protection.
- local + Discord transaction audit.
- `/cve doctor`, `/cve status`, `/cve safety`.

## Shop Management

- create/delete shop;
- bind/unbind Citizens NPC;
- enable/disable;
- listing CRUD;
- mode, slot, display name, GUI size;
- base price + runtime/config stock management;
- schema migration + admin mutation journal;
- candidate validation + backup + rollback;
- granular permissions.

## Governance

Role:

```text
ECONOMY_STAFF
ECONOMY_MANAGER
ROYAL_TREASURER
```

Governance memiliki per-shop scope, sensitive-change approval, anti-self-approval, rolling quota/cooldown, two-person approval untuk extreme mutation, dan durable approval/recovery evidence.

## Controlled Dynamic Pricing

Base price tetap berasal dari `shops.yml`.

```text
base price
 -> bounded stock-driven multiplier
 -> sampled market state
 -> RP market event multiplier
 -> effective quote
```

Dynamic layer memiliki min/max multiplier, quote cooldown, minimum stock delta, persistent `market-state.yml`, stale-price protection, anti BUY↔SELL churn, market statistics, dan governed pricing management.

## RP Market Events

Price events:

```text
SCARCITY
KINGDOM_BUY_BONUS
DISCOUNT
```

Supply shipment:

```text
/cve market supply create <id> <shop> <listing> <amount> [announcement]
```

Supply menggunakan PREPARED/APPLIED/COMPLETED durable evidence dan deterministic crash recovery. Natural expiry event memiliki durable `expiry-recorded-at` evidence dan at-most-once notification contract.

## Persistence Penting

```text
stock.yml
safety.lock
pending-transactions/
shops.yml
pricing.yml
market-state.yml
market-events.yml
market-supply.yml
governance.yml
governance.yml.initialized
governance-approvals.yml
governance-usage.yml
governance-dual-approval.yml
```

## Runtime

- Paper 1.21.11
- Java 21
- Citizens
- Vault + economy provider
- LuckPerms opsional
- Discord webhook opsional

## Dokumentasi

- [`ROADMAP.md`](ROADMAP.md)
- [`docs/V1_RC1.md`](docs/V1_RC1.md)
- [`docs/V1_TEST_PLAN.md`](docs/V1_TEST_PLAN.md)
- [`docs/VEPHILIM_NPC_CATALOG.md`](docs/VEPHILIM_NPC_CATALOG.md)
- [`docs/BETA1_FINAL.md`](docs/BETA1_FINAL.md)
- [`docs/BETA2_FINAL.md`](docs/BETA2_FINAL.md)
- [`docs/BETA3_FINAL.md`](docs/BETA3_FINAL.md)
- [`docs/BETA4_FINAL.md`](docs/BETA4_FINAL.md)
- [`docs/BETA5_FINAL.md`](docs/BETA5_FINAL.md)
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/ECONOMY_DESIGN.md`](docs/ECONOMY_DESIGN.md)

## Production Exit

Sebelum `1.0.0` FINAL: core regression, concurrency/stress test, restart/crash recovery drill, persistence migration audit, install/config/permission docs, dan final security audit harus selesai tanpa blocker.

Plugin dikembangkan oleh **MenkiPlugcore** untuk **Vephilim Roleplay**.
