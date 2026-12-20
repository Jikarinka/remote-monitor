<p align="center">
  <img src="assets/icon-1024.png" width="120" alt="Remote Monitor icon">
</p>

<h1 align="center">Remote Monitor</h1>
<p align="center">Pantau HP Android Anda sendiri — kamera, notifikasi, lokasi — dari iPhone, lewat jaringan pribadi.</p>

<p align="center">
  <img alt="platform" src="https://img.shields.io/badge/platform-Android%20%7C%20iOS-blue">
  <img alt="license" src="https://img.shields.io/badge/license-MIT-green">
  <img alt="status" src="https://img.shields.io/badge/status-early%20skeleton-orange">
</p>

---

## Kenapa proyek ini ada

Kebanyakan app "lihat HP dari jauh" menaruh data Anda di cloud orang lain. Remote Monitor
sebaliknya: **HP Android Anda jadi servernya sendiri**, iPhone Anda cuma jadi viewer, dan
transportnya lewat [Tailscale](https://tailscale.com) (mesh VPN gratis) — tidak ada server
pihak ketiga yang menyimpan video, notifikasi, atau lokasi Anda.

Dipakai untuk:
- **Kamera jarak jauh** — pilih kamera depan/belakang, ambil foto atau rekam video pendek sesuai
  kebutuhan. Kamera cuma menyala sebentar saat dipakai, bukan live streaming terus-menerus,
  supaya tidak membebani baterai HP Android.
- **Koordinasi notifikasi WhatsApp** lintas 2 HP tanpa buka HP Android secara fisik.
- **Lacak HP Android sendiri** (lokasi real-time) kalau tertinggal atau hilang.

## Transparansi & etika

Ini **bukan** app tersembunyi. Service di Android selalu menampilkan notifikasi tetap
("Remote Monitor aktif") selama berjalan — pemilik HP selalu tahu kalau sedang dipantau.
Dirancang untuk memantau **perangkat milik sendiri**, bukan perangkat orang lain tanpa izin.

## Arsitektur

```
┌─────────────────────┐        Tailscale (WireGuard)        ┌─────────────────────┐
│   HP Android         │ <-----------------------------------> │   iPhone             │
│   (server)           │         IP privat, lintas jaringan    │   (client)           │
│                       │                                      │                      │
│  • Foreground service│   WS  /events    → notifikasi+lokasi  │  • Tab Notifikasi    │
│  • CameraX → MJPEG    │   GET /camera/mjpeg → live view       │  • Tab Lokasi (peta) │
│  • NotificationListener│  GET /location  → lokasi terakhir    │  • Tab Kamera (live) │
│  • FusedLocation      │                                       │                      │
└─────────────────────┘                                      └─────────────────────┘
```

## Unduh

Build otomatis lewat GitHub Actions setiap ada perubahan kode:

| | Unduh |
|---|---|
| **Android (server)** | [RemoteMonitor.apk](https://github.com/Jikarinka/remote-monitor/releases/download/android-latest/RemoteMonitor.apk) |
| **iPhone (client)** | [RemoteMonitorClient.ipa](https://github.com/Jikarinka/remote-monitor/releases/download/ios-latest/RemoteMonitorClient.ipa) |

## Pasang

### 0. Transport (Tailscale)
1. Pasang app **Tailscale** di HP Android dan iPhone, login dengan akun yang sama.
2. Catat IP Tailscale HP Android (biasanya `100.x.x.x`).

### 1. HP Android
1. Pasang `RemoteMonitor.apk` (izinkan install dari sumber tidak dikenal).
2. Buka app, izinkan semua permission yang diminta.
3. Tekan tombol 1–3 berurutan: battery optimization → akses notifikasi → autostart pabrikan.
4. Tekan **Mulai server pemantauan**. Catat token & port yang tampil.

### 2. iPhone
1. Pasang `RemoteMonitorClient.ipa` lewat alat sideload Anda (AltStore/SideStore/Sideloadly/TrollStore).
2. Isi tab Setting: host = IP Tailscale HP Android, port, token.
3. Tekan Hubungkan sekarang.

## Known limitations (v1 — kerangka dasar)

- MJPEG ~5fps — cukup untuk pemantauan, bukan untuk gerakan cepat.
- Token disimpan plain di SharedPreferences/UserDefaults — aman dipakai lewat Tailscale,
  jangan expose port ini langsung ke internet publik.
- Notification listener Android butuh diaktifkan manual sekali (keterbatasan OS, tidak bisa lewat kode).
- Background location Android 13+ kadang perlu "Allow all the time" terpisah lewat Settings.

## Update jarak jauh (tanpa sentuh HP Android)

Tab Setting di app iPhone punya tombol **"Perbarui Aplikasi Android"** yang membuat HP Android
mengunduh & memasang APK terbaru dari repo ini sendiri, lewat dialog konfirmasi sistem yang
ditekan otomatis oleh Accessibility Service — berguna kalau HP Android ditinggal di tempat lain
(misalnya saat Anda sedang keluar kota) dan tidak bisa diupdate manual.

**Persiapan sekali, WAJIB dilakukan selagi HP Android masih di tangan Anda, sebelum pergi:**
1. Tombol **4** di app Android: izinkan "pasang app lain" untuk Remote Monitor sendiri.
2. Tombol **5**: aktifkan Accessibility Service "Remote Monitor auto-update" di Settings.
3. Pastikan layar HP **tidak terkunci PIN/pola/biometrik** selama ditinggal (atau set "Stay awake
   while charging" di Developer Options) — Accessibility Service tidak bisa menekan apa pun di
   balik layar terkunci, dan proyek ini sengaja tidak membuat fitur pembobol lock screen.
4. Cek dasbor di app Android: "Accessibility auto-update aktif" dan "Bisa pasang app dari sumber
   ini" harus **true** keduanya.

Siapa pun yang punya token bisa memicu update ini (sama seperti kamera/lokasi/notifikasi) —
jaga token seperti kata sandi.

## Kontribusi

Proyek ini masih kerangka dasar — PR untuk fitur baru (WebRTC, autentikasi lebih kuat, UI
lebih baik) sangat welcome. Kalau menurut Anda proyek ini berguna, ⭐ sangat dihargai —
itu membantu orang lain menemukannya.

## Lisensi

MIT — lihat [LICENSE](LICENSE).
