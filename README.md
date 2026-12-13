# Remote Monitor (kerangka dasar)

Dua app: server di HP Android (`android/`) dan client di iPhone (`ios/`). Transport yang
diasumsikan: **Tailscale** (gratis, tidak perlu server sendiri).

## 0. Siapkan transport (Tailscale)
1. Pasang app **Tailscale** di HP Android dan iPhone, login dengan akun yang sama di keduanya.
2. Di Tailscale, cek alamat IP HP Android (biasanya `100.x.x.x`). Alamat ini yang dipakai
   app iPhone untuk connect, dari jaringan mana pun.

## 1. Pasang di HP Android
1. Unduh `RemoteMonitor.apk` dari halaman Releases repo ini, pasang (izinkan "install dari sumber tidak dikenal").
2. Buka app, izinkan semua permission yang diminta.
3. Tekan tombol 1–3 di layar secara berurutan:
   - Izinkan jalan tanpa batas baterai.
   - Aktifkan akses notifikasi (akan pindah ke Settings, cari "Remote Monitor" lalu aktifkan).
   - Buka setting autostart pabrikan (kalau ROM Anda MIUI/Oppo/Vivo/Samsung, aktifkan toggle untuk app ini).
4. Tekan **Mulai server pemantauan**. Catat **token** dan **port** yang ditampilkan.

## 2. Pasang di iPhone
1. Unduh `RemoteMonitorClient.ipa` dari Releases, tanda tangani & pasang lewat alat sideload Anda.
2. Buka app, isi tab Setting: host = IP Tailscale HP Android, port = yang tercatat (default 8765), token = yang tercatat.
3. Tekan Hubungkan sekarang.

## Known limitations (v1)
- MJPEG ~5fps, cukup untuk pemantauan, bukan untuk gerakan cepat.
- Token disimpan plain di SharedPreferences/UserDefaults — cukup untuk pemakaian pribadi via Tailscale, jangan expose port ini langsung ke internet publik tanpa Tailscale/VPN.
- Notification listener di Android butuh diaktifkan manual sekali (tidak bisa lewat kode).
- Background location di Android 13+ mungkin minta izin "Allow all the time" terpisah lewat Settings kalau dialog permission biasa menolaknya.
