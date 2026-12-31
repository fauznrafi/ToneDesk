<div align="center">

# 🎧 ToneDesk

**Ubah perangkat Android lama atau cadanganmu menjadi Digital Audio Player (DAP) minimalis yang bebas distraksi.**

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Audio](https://img.shields.io/badge/Audio-Bit--Perfect%20Ready-FFB800?style=flat-square)
![Theme](https://img.shields.io/badge/UI-OLED%20Dark%20Minimal-000000?style=flat-square)

*Home Launcher sekaligus Music Player Dashboard berbasis Kotlin & Jetpack Compose yang dirancang khusus untuk pengalaman mendengarkan musik audiophile.*

</div>

---

## 📖 Tentang Proyek

**ToneDesk** lahir dari ide sederhana: memberikan kehidupan kedua bagi smartphone Android lama atau perangkat cadangan (seperti Samsung Galaxy Note 10 dengan dongle DAC eksternal) agar berfungsi penuh layaknya **dedicated Digital Audio Player (DAP)**. 

Alih-alih tampil seperti HP Android biasa yang penuh notifikasi dan ikon aplikasi yang mengganggu, ToneDesk menggantikan *Home Screen* dan *Lock Screen* bawaan menjadi antarmuka musik yang gelap, bersih, dan terfokus—lengkap dengan kontrol audio tingkat lanjut, lirik tersinkronisasi, dan perlindungan pendengaran untuk mode Bit-Perfect.

---

## ✨ Fitur Utama

### 1. 🏠 Home Launcher Khusus DAP
* Menggantikan layar utama bawaan Android (`CATEGORY_HOME`) sehingga setiap kali tombol Home ditekan atau perangkat dinyalakan, kamu langsung disambut dashboard musik.
* Dilengkapi **Status Bar kustom minimalis** di bagian atas (jam, persentase baterai, dan indikator status Silent DAP Mode) agar tampil bersih tanpa gangguan ikon sistem HP biasa.
* **App Drawer Minimalis** yang dapat diakses dengan mudah untuk meluncurkan aplikasi penting lainnya.

### 2. 🔒 Lock Screen Frosted Blur
* Menampilkan gambar **Cover/Album Art layar penuh** saat perangkat terkunci.
* Dilengkapi lapisan **frosted blur semi-transparan** di belakang teks lirik dan informasi lagu agar tetap terbaca dengan sangat jelas tanpa bertabrakan dengan warna cover album.
* Kontrol sentuh cepat (*tap for controls*) untuk memunculkan tombol Play/Pause/Prev/Next, seekbar tipis di bagian bawah, dan gestur **swipe up to open** untuk kembali ke layar utama.

### 3. 🎤 Lirik Tersinkronisasi (Inline & Full Screen)
* **Main Menu (3 Baris Inline):** Selalu menampilkan 3 bait lirik secara langsung di bawah cover album—baris sebelumnya (redup), baris aktif (terang & tegas), dan baris berikutnya (redup)—tanpa perlu menyembunyikan gambar cover lagu.
* **Halaman Full Lyrics:** Ketuk area lirik di Main Menu untuk membuka tampilan lirik layar penuh dengan latar belakang blur dinamis yang mengikuti warna album art, dukungan *dual-line* (lirik asli + romaji/terjemahan jika tersedia), auto-scroll halus, dan fitur **tap-to-seek**.
* Mendukung file **`.lrc` lokal (sidecar)**, tag **embedded** (ID3v2/FLAC/ALAC), serta **auto-fetch lirik online** melalui API publik LRCLIB untuk lagu dari aplikasi streaming.

### 4. 📊 Detail Signal Path Interaktif
* Baris info audio teknis di layar utama (contoh: `FLAC 24/96 → SPEAKER • 48 kHz`) dapat diketuk untuk membuka halaman detail **Signal Path**.
* Menampilkan alur pemrosesan sinyal dalam bentuk **node vertikal (timeline)**:
  `File → Decode → Sample Rate → Volume → Output`
* Dilengkapi legenda visual **`○ unchanged`** (tidak diubah) dan **`● changed`** (dikonversi/diproses) sehingga pengguna langsung tahu apakah output audio bersifat **`BIT-PERFECT`** atau **`CONVERTED`**.

### 5. 🛡️ Mode Bit-Perfect & Safety Volume Guard
* **Bit-Perfect Mode:** Mem-bypass resampling dan efek suara sistem Android saat menggunakan USB DAC eksternal untuk menjaga kemurnian sinyal audio pada *native sample rate*.
* **Safety Volume Guard (Perlindungan Telinga):** Mengatasi masalah umum di pemutar audio Android di mana volume tiba-tiba melompat ke 100% saat mode Direct USB/Bit-Perfect aktif. ToneDesk secara otomatis membatasi volume awal ke level aman (default 20%, dapat diatur 10%–100%) dan menyediakan opsi **Soft Ramp-In** (volume naik perlahan selama 1–2 detik).

### 6. 🔇 Silent DAP Mode & Pengaturan Audiophile
* **Silent DAP Mode:** Satu ketukan untuk mengaktifkan *Do Not Disturb* guna membisukan dering telepon, notifikasi, alarm, dan suara sentuhan sistem selama sesi mendengarkan musik.
* **Allow Speaker Playback:** Saklar pengaman untuk mencegah suara keluar dari speaker internal HP jika tidak ada IEM/headphone, Bluetooth, atau USB DAC yang terhubung.
* **Pengaturan Lanjutan:** Dukungan pilihan **Volume Steps**, perilaku tombol volume saat layar mati, **Internal Resampling Engine**, **ReplayGain** (*Off / Track / Album*), **5-Band Equalizer**, serta pintasan cepat ke *Android Sound Settings* bawaan pabrik.

### 7. 🌐 Universal Media Controller
* Memanfaatkan `NotificationListenerService` dan `MediaSessionManager` untuk membaca metadata, menampilkan cover lagu, serta mengontrol pemutaran dari aplikasi musik lain (Spotify, Qobuz, Apple Music, YouTube Music, UAPP, HiBy Music, dll.) langsung dari dashboard ToneDesk.

### 8. 📂 Manajemen Library Lokal & Whitelist Folder
* Jelajahi koleksi audio lokal (`FLAC`, `WAV`, `MP3`, `ALAC`) berdasarkan tab **`ALBUMS`**, **`ARTISTS`**, **`TRACKS`**, dan **`PLAYLISTS`**.
* **Library Folders (Whitelist):** Pilih folder spesifik tempat kamu menyimpan lagu menggunakan *Storage Access Framework* agar rekaman suara, audio WhatsApp, atau suara game tidak ikut tercampur ke dalam Library.
* Dilengkapi fitur **Search**, **Sort/Filter**, tombol **Shuffle all**, **Alphabetical Fast Scrollbar** (`#`, `A–Z`, dan dukungan karakter non-latin), menu opsi cepat di tiap lagu, serta **Sticky Mini Player Bar** di atas navigasi bawah.

---

## 🎨 Pilihan Tema Tampilan
* **Obsidian:** Gelap matte dengan aksen hangat yang nyaman di mata.
* **OLED:** Hitam pekat (*true black*) untuk kontras maksimal dan efisiensi baterai.
* **Paper:** Tema terang minimalis dengan tipografi bersih.

---

## 🛠️ Teknologi & Arsitektur
* **Bahasa:** Kotlin
* **UI Framework:** Jetpack Compose (Material 3)
* **API Sistem & Media:**
  * `CATEGORY_HOME` Intent Filter (Home Launcher Replacement)
  * `MediaSessionManager` & `NotificationListenerService` (Universal Media Control)
  * `MediaStore` & Storage Access Framework / `ACTION_OPEN_DOCUMENT_TREE` (Local Library & Folder Whitelist)
  * `NotificationManager` (Do Not Disturb / Silent DAP Mode)

---

## 🚀 Cara Menggunakan
1. **Clone repositori** ini ke komputer atau buka di lingkungan Android Studio / GitHub Codespaces.
2. **Build APK** menggunakan Android Studio atau jalankan *workflow* GitHub Actions untuk menghasilkan file APK debug/rilis.
3. **Install** di perangkat Android kamu, lalu buka tab **SETTINGS** di dalam aplikasi untuk mengaktifkan izin yang diperlukan:
   * **Default Home Launcher** — agar ToneDesk menggantikan layar utama.
   * **Notification Access** — untuk membaca metadata & mengontrol aplikasi musik lain.
   * **Local Media / Folder Whitelist** — untuk memindai koleksi lagu lokal pilihanmu.
   * **Do Not Disturb Policy** — untuk mengaktifkan fitur *Silent DAP Mode*.

---

<div align="center">
<sub>Terinspirasi dari antarmuka DAP minimalis seperti <b>reTONE</b> dan pengalaman lirik modern ala <b>BitChord</b>.</sub>
</div>
