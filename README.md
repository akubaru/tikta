# Tikta

Keyboard Android yang 100% offline, dibuat dari [HeliBoard](https://github.com/HeliBorg/HeliBoard) dengan fokus ke bahasa Indonesia. Tikta tidak meminta izin internet, dan setiap build otomatis gagal kalau izin itu muncul.

Ini proyek pribadi yang terpisah dari HeliBoard. Kalau ada masalah di Tikta, jangan laporkan ke HeliBoard.

## Status

Berbasis HeliBoard 4.2. Rencana berikutnya:

1. Tema membulat dengan warna yang mengikuti wallpaper
2. Kamus bahasa Indonesia, termasuk kata gaul dan singkatan
3. Glide typing bawaan dengan engine open source
4. Template teks, pencarian clipboard, dan kalkulator

## Pasang

1. Buka tab **Actions**, pilih build **Tikta APK** terbaru yang berhasil di branch `tikta`, lalu unduh **Tikta-APK** (perlu login GitHub).
2. Ekstrak ZIP-nya dan pasang APK di HP.
3. Buka Tikta dan ikuti langkah untuk mengaktifkannya.

Tikta bisa dipasang berdampingan dengan HeliBoard.

## Pengembangan

- Branch `tikta` berisi kode Tikta, sedangkan `main` mengikuti HeliBoard.
- Yang diganti hanya `applicationId`. `namespace` dan nama package tetap `helium314.keyboard` supaya kode native tetap jalan dan update HeliBoard mudah digabung.
- APK ditandatangani memakai secret `TIKTA_KEYSTORE_BASE64` dan `TIKTA_KEYSTORE_PASSWORD`. Jangan pernah commit kuncinya.

README asli ada di [README-HeliBoard.md](README-HeliBoard.md).

## Lisensi dan kredit

Tikta berlisensi [GPL-3.0](LICENSE), sama seperti HeliBoard. Sebagian kode berasal dari AOSP dengan lisensi [Apache 2.0](LICENSE-Apache-2.0). Ikon Tikta dibuat baru dan berlisensi GPL-3.0. Aset HeliBoard yang masih ada di repo ini tetap memakai lisensi aslinya, termasuk ikon lama ([CC BY-SA 4.0](LICENSE-CC-BY-SA-4.0)).

Terima kasih untuk HeliBoard, OpenBoard, AOSP, dan semua kontributornya.
