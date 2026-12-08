# LCAM — kamera komputasional Android

LCAM adalah fondasi aplikasi kamera Android native ber-package `id.lyytzy.lcam` (Kotlin, Jetpack Compose, min API 26). Repo ini **tidak** mengubah repo lama `tratzy/lcam`.

## Implementasi saat ini

- Tampilan Compose bertema gelap dengan permukaan translusen bergaya Liquid Glass, navigasi Kamera/Galeri/Pengaturan.
- Preview CameraX, analisis frame dasar (frame ditutup tanpa inferensi), pindah kamera depan/belakang, zoom digital, flash, dan capture JPEG.
- Foto asli ditulis ke penyimpanan privat aplikasi, lalu antrean WorkManager menerbitkan hasil sebagai file baru di `Pictures/LCAM`. Baris MediaStore baru ditandai pending selama ekspor pada Android 10+.
- Status pipeline tersedia sebagai `ProcessingStage`; worker memublikasikan progres dan bertahan melewati penghentian proses aplikasi melalui WorkManager.
- Pemroses foto memakai interface `PhotoProcessor` agar backend on-device dapat dipasang kemudian.

## Batasan yang disengaja

Build awal **belum berisi model AI**, ONNX/LiteRT, OpenCV, GPU delegate, atau LUT. Karena itu denoise, detail recovery, sharpening, exposure/color correction dan grading **belum dijalankan**. Implementasi sekarang mengekspor byte foto asli sebagai fallback tanpa perubahan; UI juga menyatakan batasan tersebut. Tidak ada klaim pemrosesan AI aktif.

Fitur kamera yang belum disediakan termasuk mode Pro/manual, ISO/shutter/WB, selector resolusi/aspect, grid/horizon, timer/burst, DNG/RAW, HDR, portrait/night/landscape/macro/food/document, dan UI untuk menelusuri hasil. Dukungan hardware perlu dideteksi sebelum fitur-fitur tersebut ditambahkan.

## Build

Gunakan Android Studio dengan JDK 17, Android SDK Platform 35 dan Gradle 8.9. Dari root: `gradle :app:testDebugUnitTest :app:assembleDebug`. APK debug akan berada di `app/build/outputs/apk/debug/app-debug.apk`.

## Struktur

- `ui/`: app shell, navigasi, tema
- `camera/`: CameraX preview/capture
- `processing/`: kontrak pemroses, status, antrean WorkManager, ekspor MediaStore

Lihat [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) untuk diagram alur dan langkah pengembangan.
