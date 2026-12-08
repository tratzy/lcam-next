# Arsitektur LCAM (fondasi awal)

## Alur foto saat ini

```text
CameraX ImageCapture
  -> app-private files/originals/capture-*.jpg
  -> WorkManager OneTimeWorkRequest (unik per foto)
  -> PhotoProcessor interface
  -> PassthroughPhotoProcessor (no model bundled; returns explicit fallback)
  -> MediaStore Pictures/LCAM (new output row; pending until bytes copied on API 29+)
```

Original tidak ditimpa. WorkManager mempertahankan pekerjaan antrean ketika proses aplikasi berakhir; file sumber berada di `filesDir`, bukan cache. Worker menyimpan tahap melalui WorkManager progress: `ANALYZING`, `DENOISING`, `ENHANCING`, `COLOR_GRADING`, `EXPORTING`, `COMPLETED`/`FAILED`. `CAPTURING` merepresentasikan tahap UI/capture; saat ini status capturing belum được persist ke worker. Implementasi `PhotoProcessor` placeholder melaporkan tahap berurutan namun tidak mentransformasikan gambar, lalu worker mengekspor original sebagai fallback.

## Batas layer

- UI Compose hanya mengendalikan lifecycle kamera dan mengirim hasil capture ke antrean.
- CameraX `LifecycleCameraController` menyatukan preview, analysis, image capture, selector kamera, zoom dan flash.
- `ProcessingQueue` membentuk satu work request per original.
- `PhotoProcessor` adalah seam untuk implementasi CPU/GPU/ML; model, lisensi, memori maksimum, batching, dan kriteria kualitas belum diputuskan.
- Worker memiliki ekspor MediaStore dan menangani kegagalan insert/copy dengan menghapus row parsial.

## Tahap berikutnya

1. Tambahkan tes perangkat dan validasi lifecycle/permission serta MediaStore pada API 26 dan 29+.
2. Rancang katalog kemampuan Camera2 per kamera, lalu tampilkan hanya kontrol yang dilaporkan hardware.
3. Pilih model enhancement/LUT yang lisensi, ukuran, input/output, konsumsi memori dan kualitasnya sudah dievaluasi; implementasikan adapter CPU dahulu dan GPU hanya setelah capability check.
4. Tambahkan persistensi status untuk riwayat UI, retry policy eksplisit, pembersihan original berdasarkan retensi, dan penanganan storage penuh.
5. Bangun fitur mode kamera dan galeri dari hasil pengujian perangkat nyata.
