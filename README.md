# Auto Font Maker

Aplikasi desktop (Windows) untuk mengubah gambar lembar huruf, baik tulisan tangan maupun desain sendiri, menjadi file font **.TTF**, **.OTF**, dan vektor **SVG**.

Alurnya tiga langkah: **buka gambar → lacak & edit glif → simpan font**.

## Fitur

- **Masukan gambar**: PNG, JPG, WEBP, SVG (juga BMP/GIF). Bisa lewat tombol *Buka*, seret file ke jendela, atau tempel dari clipboard (**Ctrl+V**). Ada *gambar contoh* untuk mencoba.
- **Hitam-putih otomatis**: ambang batas otomatis (Otsu) atau manual, balik warna, dan deteksi otomatis tulisan terang di latar gelap. Bingkai hitam di tepi foto ikut dibuang.
- **Skala resolusi**: gambar kecil diperbesar otomatis supaya hasil lacak lebih halus. Skalanya bisa diatur dari 0,5x sampai 4x.
- **Deteksi huruf otomatis**: setiap huruf dikotaki, termasuk huruf bertitik (i, j) dan tanda baca bertingkat. Urutannya mengikuti urutan baca (baris atas ke bawah, kiri ke kanan).
- **Edit kotak**: klik untuk memilih, seret untuk memindah, seret titik sudut atau sisi untuk mengubah ukuran, seret di area kosong untuk menambah kotak, dan tombol **Delete** untuk menghapus.
- **Urutan karakter**: pola siap pakai (A–Z 0–9, 0–9 A–Z, A–Z a–z 0–9, dengan tanda baca, dan lainnya) atau ketik urutan sendiri.
- **Auto trace ke vektor**: pelacak kurva buatan sendiri. Sudut tajam tetap tajam, lengkungan jadi kurva Bezier yang mulus. Pengaturan: **ketebalan** (menebal/menipis), **kehalusan kurva**, dan **perapian** (buang bintik, tutup lubang kecil).
- **Grid glif**: kartu tiap huruf dengan garis dasar. Klik kartu untuk edit cepat: ganti huruf, tandai **huruf turun** (g, j, p, q, y), atau hapus.
- **Uji coba langsung**: ketik teks dan lihat hasilnya memakai font .TTF yang baru dibuat. Ada pilihan cepat Abc / ABC / abc / 123 dan pengatur ukuran.
- **Ekspor**: .TTF (TrueType), .OTF (OpenType CFF), dan SVG (zip berisi satu file per huruf plus satu lembar ringkasan). Kalau hanya ada huruf besar, huruf kecil otomatis memakai bentuk yang sama (bisa dimatikan).

## Teknologi

- **Kotlin + Compose Multiplatform (Desktop)** untuk antarmuka, sama dengan stack yang biasa dipakai.
- Modul `core` ditulis Kotlin murni tanpa pustaka luar: pengolahan gambar, deteksi huruf, pelacak vektor, dan penulis file TTF/OTF/SVG. Semuanya buatan sendiri, jadi tidak ada lisensi pihak ketiga (misalnya GPL dari potrace) yang ikut terbawa.
- Pengemasan installer Windows memakai `jpackage` lewat plugin Compose (WiX untuk .msi diunduh otomatis oleh plugin).

```
core/   logika: gambar → hitam-putih → kotak huruf → kontur vektor → file font
app/    antarmuka Compose Desktop
tools/  skrip validasi font (fontTools + OTS) dan bantuan CI
```

## Kebutuhan

- **JDK 21** (misalnya Temurin 21). Untuk membuat installer, JDK harus punya `jpackage` (JDK 21 biasa sudah ada).
- Koneksi internet saat build pertama (Gradle mengunduh dependensi dari Maven Central dan Google Maven).
- Windows 10/11 untuk membuat installer Windows.

## Menjalankan dari kode sumber

```bash
# Windows (PowerShell / CMD)
gradlew.bat :app:run

# Linux / macOS
./gradlew :app:run
```

Untuk langsung membuka gambar contoh saat aplikasi jalan:

```bash
gradlew.bat :app:run --args="--sample"
```

## Membuat installer Windows (.msi / .exe)

Jalankan di komputer Windows:

```bash
gradlew.bat :app:packageMsi        # hasil: app\build\compose\binaries\main\msi\AutoFontMaker-1.0.0.msi
gradlew.bat :app:packageExe        # hasil: app\build\compose\binaries\main\exe\AutoFontMaker-1.0.0.exe
gradlew.bat :app:createDistributable   # versi portabel tanpa install: app\build\compose\binaries\main\app\AutoFontMaker\
```

Installer sudah membawa Java runtime sendiri, jadi pengguna tidak perlu memasang Java. Versi aplikasi diatur di `app/build.gradle.kts` (`packageVersion`). Ikon ada di `app/icons/app.ico`.

### Lewat GitHub Actions (tanpa build di komputer sendiri)

Workflow `.github/workflows/build.yml` berjalan setiap kali ada push ke `main` atau branch `claude/**`, dan setiap tag `v*`:

1. **Uji (Linux)**: unit test, uji tampilan (render layar tanpa jendela), dan validasi font hasil dengan fontTools + OTS.
2. **Installer Windows**: membuat `.msi`, `.exe`, dan zip portabel. Unduh dari tab **Actions** → pilih run → bagian **Artifacts** → `AutoFontMaker-Windows`.

Workflow juga bisa dijalankan manual dari tab Actions (**Run workflow**).

## Menjalankan unit test

```bash
gradlew.bat :core:test     # logika inti, juga menulis contoh font ke core/build/test-fonts/
gradlew.bat :app:test      # uji tampilan, tangkapan layar disimpan di app/build/ui-shots/
```

Validasi font hasil (butuh Python):

```bash
pip install fonttools opentype-sanitizer
python tools/validate_font.py core/build/test-fonts/contoh.ttf core/build/test-fonts/contoh.otf
```

## Mode baris perintah

Untuk otomatisasi tanpa jendela:

```bash
gradlew.bat :app:run --args="--cli C:\\path\\lembar.png C:\\path\\FontSaya.ttf ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 \"Font Saya\""
```

Ekstensi file hasil menentukan formatnya: `.ttf`, `.otf`, atau `.zip` (SVG).

## Tips agar hasil bagus

- Foto lembar dengan cahaya terang dan merata, kamera tegak lurus ke kertas. Hasil scan lebih baik lagi.
- Tulis huruf terpisah, jangan sampai saling menempel. Beri jarak antarbaris.
- Pakai spidol atau tinta tebal. Kalau garis terlalu tipis, naikkan **Ketebalan**.
- Isi lembar dengan urutan yang konsisten, lalu pilih pola urutan yang sama di aplikasi.
- Periksa kartu yang berwarna kuning di tab Glif: artinya huruf belum diberi nama atau hurufnya ganda.

## Catatan

- Font hasil diberi `fsType = 0` (bisa dipasang dan disematkan) dan metrik standar (unitsPerEm 1000, tinggi huruf kapital 700).
- Kerning, ligatur, dan hinting belum dibuat. Jarak antarhuruf diatur lewat *Jarak antarhuruf* dan *Lebar spasi*.
