# GoodbyeDPI Türkiye — Android Uygulaması

Bu proje, `GoodbyeDPI-Turkey` içindeki Türkiye ön ayarlarını (Türk Telekom ve Superonline alternatifleri) Android cihazlarda **root gerektirmeden** yerel VPN (`VpnService`) + `ciadpi` (ByeDPI) + `hev-socks5-tunnel` motorlarıyla çalıştıran açık kaynaklı bir Android uygulamasıdır.

## APK Derleme

GitHub'da **Actions → Build GoodbyeDPI Turkey APK → Run workflow** yoluyla derlemeyi başlatabilirsiniz. Sonuçtaki **Artifacts** bölümünde `GoodbyeDPI-Turkey-APK` bulunur.

Yerel derleme için Linux x86-64 üzerinde JDK 17, Gradle 8.7 ve Android SDK gerekir. `ANDROID_HOME` ayarlandıktan sonra proje kökünde:

```sh
sdkmanager "platforms;android-34" "build-tools;34.0.0" "ndk;28.2.13676358"
bash build-native.sh
gradle assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Desteklenen cihazlar: Android 7.0 (API 24) ve üzeri, `arm64-v8a` veya `armeabi-v7a`.

## Özellikler

- **Tek dokunuşla Bağlan / Bağlantıyı Kes** (`VpnService`, trafik harici VPN sunucusuna gitmez).
- **Hazır Türkiye Ön Ayarları** (`GoodbyeDPI-Turkey` arşivinden):
  - Varsayılan (Türk Telekom / Genel)
  - Superonline Alternatif 1, 2/4, 3, 5, 6
  - Özel Komut Satırı desteği
- **DNS Seçimi:** Bağlantının IPv4 DNS sunucularını kullanan Ağ DNS'i (Otomatik), Yandex DNS (`77.88.8.8`), Cloudflare (`1.1.1.1`), Google (`8.8.8.8`), AdGuard (`94.140.14.14`).
- **Canlı Durum Günlüğü:** Motorun ve bağlantının anlık durumunu gösterir.
