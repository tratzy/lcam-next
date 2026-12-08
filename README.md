# LCAM — kamera komputasional Android

LCAM adalah aplikasi kamera Android native ber-package `id.lyytzy.lcam` (Kotlin, Jetpack Compose, min API 26). Repo ini **tidak** mengubah repo lama `tratzy/lcam`.

## Implementasi saat ini

- Compose dark UI bergaya Liquid Glass dengan tab Kamera/Galeri/Pengaturan.
- CameraX preview, kamera depan/belakang, zoom dan flash; capture JPEG meminta `CAPTURE_MODE_MAXIMIZE_QUALITY` dan `HIGHEST_AVAILABLE_STRATEGY`. Ukuran nyata tetap ditentukan perangkat.
- Original disimpan di direktori privat aplikasi dan tidak ditimpa. WorkManager menjalankan denoise lalu menulis hasil sebagai file baru ke `Pictures/LCAM`.
- `LiteRtNafNetPhotoProcessor` melakukan inferensi denoise NAFNet-SIDD-width32 dengan LiteRT GPU dan CPU fallback. Bobot diunduh pada penggunaan pertama, lalu ukuran dan SHA-256 diverifikasi.

## Model, privasi, dan batasan kualitas

Model: [NAFNet-SIDD-width32 LiteRT](https://huggingface.co/litert-community/NAFNet-SIDD-width32-LiteRT), revision `780c44a552597e7befb66f97ac71d2b44ad0fbc6`, bobot 62,454,048 byte. Lisensi model card: MIT (mengacu [lisensi upstream NAFNet](https://github.com/megvii-research/NAFNet/blob/main/LICENSE)); runtime `litert` dan `litert-gpu` versi 2.4.1 berlisensi Apache-2.0. Model tidak masuk APK/repo; unduhan pertama perlu internet dan sekitar 63 MB. Aplikasi memverifikasi hash SHA-256 `f8fbaa422411683c53e802cf7cc7cf9be0a0de00886ad4af057232e26b172a0c` sebelum memakainya.

Model hanya **mengurangi noise**; ia bukan super-resolution, deblur, sharpening, exposure/color correction, atau LUT. Foto diproses per tile 256×256 RGB [0,1] dengan overlap tepi, lalu dienkode sebagai JPEG kualitas 96. Foto terlalu besar bagi batas RAM aplikasi, kegagalan download, checksum, atau inferensi akan memakai original tanpa mengubahnya; output WorkManager mencatat `used_ai=false` dan alasan fallback. AI tidak menciptakan detail yang tak tertangkap sensor, dan belum ada pengujian visual pada perangkat fisik untuk versi ini.

Capture meminta kualitas maksimal dan resolusi tertinggi yang didukung CameraX, tetapi fokus, lensa, gerakan tangan, cahaya rendah, sensor, atau batasan perangkat masih memengaruhi hasil. Kualitas aktual perlu diuji di ponsel target.

Belum ada mode Pro/manual, ISO/shutter/WB, aspect selector, grid/horizon, timer/burst, RAW/DNG, HDR, portrait/night/macro/food/document, atau galeri yang menampilkan hasil.

## Build

JDK 17, Android SDK Platform 35, Gradle 8.9: `gradle :app:testDebugUnitTest :app:assembleDebug`. Bobot diunduh saat runtime, jadi build CI tidak mengambil model. APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

## Struktur

- `ui/`: shell, navigasi, tema
- `camera/`: CameraX preview dan capture
- `processing/`: interface/pemroses, status, antrean, MediaStore

Lihat [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
