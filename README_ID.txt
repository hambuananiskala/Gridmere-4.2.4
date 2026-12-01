GRIDMERE FISHING ASSISTANT v4.2.4 BETA – KALIBRASI TITIK

Project Android, bukan APK. Build melalui GitHub Actions (JDK 17, Gradle 8.9).
Aktifkan Accessibility, pilih BUKA GRIDMERE. Panel dan kalibrasi dapat digunakan tanpa tangkapan layar. Untuk START, izinkan tangkapan seluruh layar terlebih dahulu. Buka Gridmere dalam landscape.
Ketuk AF, pilih Atur 5 titik sentuh. Otomatisasi berhenti selama kalibrasi.
Geser lingkaran yang tampil ke pusat kontrol yang sesuai; tekan Simpan titik ini.
Titik berikutnya / sebelumnya untuk memilih kontrol lain. Masing-masing disimpan terpisah.
1 Kiri; 2 Kanan; 3 Lempar kail; 4 Tarik saat sambaran; 5 Tarik saat progres penuh.
Kalibrasikan tiap titik ketika tombol game terkait tampil, dengan bermain manual.
Selesai / keluar menghilangkan penanda; perubahan yang belum disimpan tidak digunakan.
START untuk mengaktifkan kembali setelah layar normal. Jangan letakkan panel AF di atas titik sentuh.
Auto Recast tetap opsional; aktifkan melalui pengaturan utama setelah menyimpan lokasi lempar.
Lempar pertama tetap manual. Tantangan visual/Quick Check tetap diselesaikan manual.
Detektor gambar dan OCR tidak diubah; kalibrasi memperbaiki pemetaan input, bukan deteksi visual.
Belum dikompilasi atau diuji pada Android. Jika rotasi/resolusi berubah, kalibrasi ulang.

Panel tidak ditutup oleh event widget overlay sendiri. Kembali ke menu utama menghentikan otomatisasi.

4.2.4: AF > Aktifkan tangkapan layar > setujui dialog resmi Android. Kembali ke Gridmere jika belum kembali otomatis. Layar AKTIF hanya jika frame diterima dalam 3 detik terakhir. Jika menunggu frame terus, hentikan tangkapan lalu minta izin baru. Kalibrasi tetap tersedia tanpa capture. START terpisah; tidak otomatis setelah izin. Hentikan capture ketika selesai untuk privasi. Tidak menyimpan atau mengirim screenshot tambahan.

4.2.4: Gesture arah berkelanjutan: segmen 55 ms disambung tanpa melepas, diakhiri segmen pelepas saat arah berubah atau target tercapai; refresh frame 40 ms; arah kedaluwarsa 220 ms. Tarik akhir diprioritaskan ketika progres 99,5% terdeteksi dua frame, bukan berlomba dengan gesture arah. Deteksi sambaran perlu HUD Day dan pita hitam kuat di atas/bawah, serta bagian tengah terlihat. OCR tetap memblokir verifikasi dan layar tidak dikenali. Notifikasi dari aplikasi lain memicu jeda sementara; fokus Gridmere diperiksa kembali melalui package root Accessibility (tidak membaca isi teks aplikasi lain). Aktifkan kembali Accessibility bila diminta Android setelah update. Jangan paksa melanjutkan selama notifikasi menutupi kontrol atau saat Quick Check. Semua titik tetap kalibrasi manual.

4.2.4: mode hold menggunakan continueStroke Android API 26+. Deteksi sambaran tetap mensyaratkan HUD dan pita gelap. Periksa titik 4 dan 5, dan pastikan panel tidak menutupi titik. Belum diuji pada HP.
