# Arsitektur LCAM (fondasi awal)

## Alur foto

```text
CameraX ImageCapture (quality mode + highest available selector)
  -> app-private files/originals/capture-*.jpg
  -> WorkManager OneTimeWorkRequest per photo
  -> LiteRtNafNetPhotoProcessor
  -> download pinned NAFNet-SIDD-width32 LiteRT model; size and SHA-256 verification
  -> GPU + CPU fallback denoising, 256x256 RGB NCHW [0,1] tiles
  -> new JPEG output (quality 96)
  -> MediaStore Pictures/LCAM (pending until copied on API 29+)
```

Original tidak ditimpa. Source berada di `filesDir`, bukan cache; WorkManager mempertahankan queue melewati process death. Model (MIT upstream NAFNet) diunduh ke direktori privat non-backup saat pemrosesan pertama; model pinned pada revision dan hash, bukan bagian dari APK. Inferensi LiteRT 2.4.1 memakai GPU dengan CPU fallback. Tensor model memuat satu tile 256x256 dengan overlap 32 px; area tengah disalin untuk menekan seam. Pemeriksaan resolusi/estimasi heap mencegah decode foto lebih dari batas 16 MP atau estimasi RAM yang melewati ambang. Foto memori-unsafe/model gagal/unduhan gagal diekspor sebagai original dengan alasan fallback dan `used_ai=false`. File hasil AI merupakan JPEG baru q96. Progress Worker memuat status pipeline; `CAPTURING` hanya merepresentasikan UI capture.

Denoiser bukan deblur/upscaler. Stage `COLOR_GRADING` sekarang pass-through, tanpa LUT/color model. Tak ada klaim fitur itu aktif.

## Batas layer

- UI Compose mengikat lifecycle kamera dan memasukkan hasil capture ke queue.
- CameraX controller menangani preview, capture, selector kamera, zoom dan flash.
- CameraX diminta `CAPTURE_MODE_MAXIMIZE_QUALITY` dan `HIGHEST_AVAILABLE_STRATEGY`; kamera dapat memilih resolusi aktual yang berbeda.
- `ProcessingQueue` membuat unique work per foto.
- `PhotoProcessor` adalah batas abstraksi. `LiteRtNafNetPhotoProcessor` melakukan denoise; runtime LiteRT dan GPU accelerator dideklarasikan terpisah.
- Worker mengekspor dengan MediaStore, menghapus row parsial jika salin gagal.

## Berikutnya

1. Uji UI/camera lifecycle, izin dan MediaStore pada API 26 dan 29+; cocokkan input/output AI di perangkat target.
2. Bandingkan hasil pada kamera target; performa GPU/CPU dan dukungan model bervariasi antarperangkat.
3. Bangun katalog karakteristik Camera2 sehingga kontrol hanya muncul bila didukung hardware.
4. Evaluasi model berlisensi untuk deblur, super-resolution dan LUT; NAFNet ini hanya denoise.
5. Persist status/progress untuk galeri, policy retry dan pembersihan original.
