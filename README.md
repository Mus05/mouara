# Mouara

Pemain muzik untuk Android, Windows dan head unit kereta, dengan lirik yang bergerak ikut perkataan dan enjin bunyi sendiri.

Mouara ialah klien **tidak rasmi** untuk YouTube Music. Ia tiada kaitan dengan Google, YouTube atau YouTube Music.

| Folder | Isi |
|---|---|
| `android/` | App telefon dan tablet (Kotlin, Jetpack Compose, Android 8.0 ke atas) |
| `pc/` | App Windows (Compose Multiplatform Desktop) |
| `car/` | App head unit (Android 7.0 ke atas) |
| `web/` | Laman web; `version.json` menyimpan maklumat versi |

## Bina sendiri

Perlukan JDK 21, dan Android SDK 35 untuk `android/` dan `car/`.

```bash
cd android && ./gradlew assembleDebug
cd car && ./gradlew assembleDebug
cd pc && ./gradlew createDistributable
```

Kunci tandatangan release tidak disertakan.

Akaun, simpanan awan dan Geng dalam `android/` perlukan projek Firebase kau sendiri: ikut `android/firebase.properties.example` dan terbitkan
peraturan dalam `android/firebase/`. Tanpanya app tetap dibina dan memainkan muzik, cuma tanpa akaun.

## Lesen

GPL-3.0, lihat [LICENSE](LICENSE). Komponen pihak ketiga dan lesennya ada dalam folder `licenses/` setiap app. Mouara menggunakan
atau diadaptasi daripada InnerTubeX, QuackJS dan Metrolist (MetrolistGroup), Audile (AudileTeam), Backdrop dan Shapes (Kyant0),
Lucide serta Ionicons.
