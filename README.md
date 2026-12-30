# MotoTrack Android

MVP aplikasi pencatat jarak motor berbasis GPS Android.

## Fitur MVP
- Speedometer GPS sederhana.
- Start / Pause / Resume / Finish trip.
- Foreground location service agar pelacakan berlanjut ketika layar mati.
- Riwayat trip lokal.
- Odometer akumulatif mulai dari 0 km.
- Tidak memerlukan akun atau server.

## Membuka project
1. Ekstrak ZIP.
2. Buka folder `MotoTrack` menggunakan Android Studio.
3. Gunakan JDK 17.
4. Tunggu Gradle Sync dan unduh dependencies.
5. Sambungkan HP Android dengan USB debugging atau gunakan emulator.
6. Tekan Run.

## Izin
Aplikasi meminta lokasi presisi dan notifikasi. Mulai trip saat aplikasi terlihat di layar. Notifikasi MotoTrack harus tetap muncul selama tracking.

## Batasan MVP yang perlu diuji
- Akurasi bergantung pada GPS, kondisi langit, dan perangkat.
- Penghemat baterai dari vendor HP dapat menghentikan service; izinkan MotoTrack berjalan tanpa pembatasan baterai bila diperlukan.
- Force Stop oleh pengguna akan menghentikan tracking.
- Belum ada peta rute, ekspor CSV, backup, atau pemulihan trip setelah perangkat restart.
- Riwayat disimpan lokal dan tidak tersinkronisasi ke cloud.

## Identitas
Nama aplikasi: MotoTrack  
Application ID: `id.mototrack.app`  
Versi: 1.0.0
