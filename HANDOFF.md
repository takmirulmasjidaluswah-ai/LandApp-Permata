# SERAH TERIMA PROYEK: SID Permata (untuk dilanjutkan di chat baru)

Dokumen ini merangkum semua yang sudah dibuat dan diputuskan, supaya chat baru bisa langsung melanjutkan tanpa mengulang.
Isi lengkap proyek ada di zip yang sama (struktur folder di bagian 4).

## 1. Ringkasan
Aplikasi **Sistem Informasi Desa (SID) Desa Mustika** (Paguyaman, Boalemo):
- **Backend:** Google Apps Script + Google Spreadsheet sebagai database (`apps-script/Code.gs`).
- **Tampilan:** satu halaman web (`apps-script/Index.html`), mobile-first.
- **Aplikasi Android (APK):** pembungkus WebView, dibuild otomatis oleh GitHub Actions (tanpa Android Studio).
- Bahasa pengguna: **Indonesia**. Pengguna non-teknis; sering meminta file dikirim ulang. Selalu sertakan langkah pasang yang jelas.

## 2. Identitas dan nilai penting
| Hal | Nilai |
|---|---|
| Nama aplikasi | SID Permata |
| ID aplikasi (package) | `id.permata.sid` (JANGAN diubah lagi: ID lama `id.desa.sid` bentrok dengan aplikasi desa lain di HP) |
| Nama file APK | `SID-Permata.apk` |
| Repo GitHub (Public) | `takmirulmasjidaluswah-ai/LandApp-Permata` |
| Link /exec | `https://script.google.com/macros/s/AKfycbx52RFSOW_PH6yYo_uIF_Rmw2tBrFXWAdtIMPu_uboRevsCp5jJl3xJoVBNDJEggg6d/exec` |
| Versi Code.gs | `APP_VERSION 1.12.0`, `APP_BUILD 20261213.2` (harus sama dengan tulisan versi di Index.html bila diubah) |
| Versi APK | `1.0.<nomor run GitHub>`, tag rilis `v<versi>` |
| Logo ikon | lambang Kabupaten Boalemo (`app-config/logo.png`), latar ikon putih |
| Kata sandi admin awal | `admin123` (di sheet Config) → **sebaiknya diganti** |

## 3. Arsitektur
- Halaman dimuat di APK dalam WebView (mode "wrapper": iframe ke link /exec). Jembatan JavaScript `window.AndroidApp` menyediakan:
  `info()`, `setNotif(bool)`, `requestPermission()`, `test()`, `pollNow()`, `batteryHelp()`, `themeColor(hex)`, `ready()`, `openUrl(url)`.
- Endpoint notifikasi di server: `<exec>?api=notif` (mengembalikan JSON: `aktif`, `melayang`, `versi`, `repo`, `logo`, `nama`, `v`, `items`).
- Notifikasi: `NotifJobService` (JobScheduler ±15 menit) + pemeriksaan saat aplikasi dibuka/dilanjutkan; pesan baru dibandingkan dengan daftar "sudah dilihat" (SharedPreferences).
- Build: `tools/prepare.py` membaca `app-config/config.json` lalu membuat ikon, warna, versi, kode konfigurasi; workflow `.github/workflows/build-apk.yml` membangun APK dan menerbitkan Release.
- Kunci penandatangan dibuat otomatis pada build pertama dan disimpan di `keystore/sid.jks` (jangan dihapus; repo harus Public).

## 4. Peta berkas (di zip)
```
HANDOFF.md                      dokumen ini
PROMPT-CHAT-BARU.txt            teks pembuka yang bisa ditempel di chat baru
.github/workflows/build-apk.yml workflow build
app-config/config.json          app_name, package_id, exec_url, theme_color, icon_background, version_prefix, notif_interval_minutes
app-config/logo.png             logo (PNG transparan 512x512)
tools/prepare.py                pembuat ikon/konfigurasi/versi
apps-script/Code.gs             backend (tempel ke Apps Script)
apps-script/Index.html          tampilan SIAP TEMPEL (hasil build, tanpa backtick, dipadatkan)
dev/Index.src.html              SUMBER Index.html yang bisa dibaca/diedit
dev/build.js, dev/package.json  pembangun: node build.js  -> menulis apps-script/Index.html
android/...                     proyek Android (MainActivity, SelfieActivity, Notif, NotifJobService,
                                assets/splash.html, manifest, styles, gradle)
web/index.html                  halaman GitHub Pages (dibuat otomatis oleh prepare.py)
```
**PENTING:** `apps-script/Index.html` adalah hasil build. Untuk mengubah tampilan, edit `dev/Index.src.html`, lalu jalankan
`cd dev && npm install && node build.js`. Alasan: Apps Script/WebView pernah gagal membaca template literal (backtick), sehingga semuanya diubah ke string biasa.

## 5. Yang sudah dikerjakan (kronologis ringkas)
1. **Error "Skrip utama tidak termuat":** penyebab awal backtick di Index.html; solusi: semua backtick diubah (Babel). Pemantau awal kini menunggu halaman selesai dimuat (jaringan HP pengguna lambat, ±5 KB/d), kotak galat hilang sendiri bila ternyata berhasil, dan menampilkan baris `Diagnosa: N skrip, X KB` (3 skrip = lengkap).
2. **Build GitHub:** workflow lama memakai secret keystore → diganti keystore otomatis; `setup-java@v5`, `setup-android@v4`, paket SDK dipasang di awal, build Gradle diulang sampai 3 kali; APK diberi nama `SID-Permata.apk`.
3. **Bentrok instalasi:** package diganti ke `id.permata.sid`, nama "SID Permata".
4. **Ikon aplikasi:** memakai `app-config/logo.png` (Boalemo). Ukuran logo dihitung otomatis supaya seluruh logo muat di topeng ikon bulat (±51,5%, maks. 55%). Opsi `"logo_dari_server": true` di config.json memakai logo yang diatur admin di server (cadangan: logo.png).
5. **Pengaturan update dari Config:** di Pengaturan admin ada **Repo GitHub APK** dan **Nama file APK** (`github_repo`, `apk_nama`) yang mengalahkan repo bawaan APK. `Code.gs` punya fungsi `tambahKonfigurasi()` untuk menambah dua baris itu di sheet Config yang sudah ada.
6. **Notifikasi:** perbaikan pemeriksaan izin (pesan tidak ditandai "sudah dilihat" bila izin belum aktif), status di layar Notifikasi (terakhir diperiksa, galat), tombol bantuan baterai, pemeriksaan saat aplikasi dibuka kembali. Notifikasi **Versi Aplikasi Terbaru** (Server + APK, flag `notif_versi`). Bila APK terpasang lebih lama dari rilis terbaru: notifikasi "Update Aplikasi" dengan isi
   `Segera Update Aplikasinya, versi terinstall saat ini [v], versi terbaru [v]` (diulang sekali sehari), dan kalimat yang sama muncul paling depan di **teks berjalan**. Tanpa update, teks berjalan menambahkan `Versi Terbaru: Server vX · APK vY`.
7. **Kamera:** `SelfieActivity` (kamera depan bawaan, tombol balik kamera, layar tinjau Ulangi/Gunakan foto, hasil JPEG ≤1600 px). Halaman dengan atribut `capture` → langsung kamera depan; input foto biasa → dialog Kamera / Galeri. Izin kamera diminta saat dipakai. Izin kamera/lokasi web diberikan untuk semua origin `https`.
8. **Launcher (layar pembuka):** latar tema berpendar, cahaya berputar, logo di lingkaran putih dengan cahaya emas, dua orbit titik, dua busur berputar, kilau, partikel emas, nama berkilau emas, "Memuat aplikasi…", bilah progres; memudar sambil membesar saat data siap. Satu sumber CSS dipakai di web (`Index.html`, kelas `#spl`) dan APK (`assets/splash.html` dalam WebView). Warna **mengikuti tema** yang sedang dipakai (halaman memanggil `AndroidApp.themeColor(hex)`; web menyimpan `sid_p` di localStorage). Pembukaan pertama memakai `theme_color` dari config.json.
9. **Navigasi bawah** hanya untuk perangkat seluler (deteksi user agent → kelas `mob`; APK selalu tampil). Tema/Admin/Notifikasi tetap ada di menu ikon gigi.
10. Ukuran Index.html ±80 KB (dipadatkan) karena jaringan lambat pengguna.

## 6. Cara memasang setelah perubahan
- **Apps Script:** tempel `Code.gs` / `Index.html` ke file yang sama, lalu *Deploy > Manage deployments > Edit > New version > Deploy* (tempel dari komputer, bukan HP). Link /exec tetap sama bila memakai "New version" pada deployment yang sama.
- **GitHub:** ganti file yang berubah (folder `.github` tersembunyi: buat lewat *Add file > Create new file* bila perlu), lalu *Actions > Build APK > Run workflow*. APK ada di Releases (`SID-Permata.apk`).
- **HP:** hapus aplikasi SID lama (terutama yang ber-ID lama) sebelum memasang APK baru.
- `app-config/config.json` di repo pengguna berisi link /exec asli: **jangan ditimpa** tanpa memeriksa `exec_url`.

## 7. Batasan lingkungan dan hal yang belum teruji
- Lingkungan Claude **tidak bisa mengompilasi Android** (tidak ada akses Google Maven). Kode Java hanya diperiksa dengan `javac` + `android.jar` API 23: error pada simbol API >23 (NotificationChannel, POST_NOTIFICATIONS, areNotificationsEnabled, dll.) itu normal; build GitHub adalah ujian sebenarnya.
- **Belum diuji di perangkat nyata:** kamera selfie, pilihan kamera/galeri, notifikasi (termasuk di HP Xiaomi: perlu "Mulai otomatis" + baterai "Tanpa batasan"), tampilan visual launcher, deteksi navigasi seluler. Tidak ada browser di sini untuk tangkapan layar; yang diuji hanya logika (jsdom) dan sintaks.
- Halaman Absensi yang memakai kamera langsung (`getUserMedia`) di dalam iframe Apps Script bisa dibatasi oleh Google; jalur `<input type=file capture>` sudah ditangani.
- Video dari kamera belum didukung (hanya foto); video dipilih lewat galeri.

## 8. Ide/lanjutan yang mungkin diminta
- Memverifikasi hasil di HP lalu menyetel kecepatan/warna launcher, ukuran logo, teks pesan.
- Mengganti kata sandi admin default; peningkatan keamanan Apps Script.
- Dukungan video kamera, kompresi foto lebih kecil, mengingat pilihan kamera depan/belakang.
- Bila data/Config berubah struktur, perbarui `Code.gs` dan `tambahKonfigurasi()`.

## 9. Cara melanjutkan di chat baru
1. Unggah zip ini ke chat baru.
2. Tempel isi `PROMPT-CHAT-BARU.txt` sebagai pesan pertama, lalu tulis permintaan berikutnya.
3. Untuk mengubah tampilan, minta pengubahan pada `dev/Index.src.html` dan build ulang; untuk mengubah Android, ubah file di `android/...`.

## 10. Perubahan 23 Des 2026
- Build 20261223.1: tombol unduh APK di web langsung tampil bila `github_repo` terisi; baris "sumber" dihapus; bawaan repo Mustika dihapus dari Code.gs.
- Desa Permata: /exec dan repo `takmirulmasjidaluswah-ai/LandApp-Permata` sudah diisi. Repo Mustika terpisah, jangan dipakai untuk Permata.
- Nama aplikasi SID Permata, ID `id.permata.sid` (sebelumnya SID Mustika / `id.mustika.sid`), file `SID-Permata.apk`. Di HP menjadi aplikasi baru; yang lama harus dihapus manual.
- Build otomatis setiap push ke main/master, termasuk `apps-script/**` (hanya `*.md` diabaikan).
- Sheet Config lama: ganti `apk_nama` (jalankan `tambahKonfigurasi()`).
- Nama repo GitHub tetap `LandApp-Permata`; data desa di sheet Config tidak diubah.
- v1.13.0 (build 20261223.2): menu admin Teks berjalan (saveInfo, Config `info` dipisah •) dan ganti gambar banner (replaceBanner). Hapus hanya Superadmin.
