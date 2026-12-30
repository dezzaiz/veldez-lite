# Veldez Lite (`id.veldez.lite`)

APK Android native (Kotlin + Jetpack Compose) super ringan untuk menjalankan autonomous coding agent dengan router **Veldez** (`https://veldez.eu.cc/v1`) dan 4 backend eksekusi:

1. **Local (`This phone`)** — shell lokal + on-demand download Alpine minirootfs (~3.5 MB) agar ukuran APK awal tetap kecil.
2. **Pterodactyl Panel** — mode Client API (`ptlc_...`) langsung tanpa setup, atau mode **Veldez Bridge** (`veldez-bridge/bridge.js`) untuk eksekusi bash/python penuh.
3. **VPS SSH** — konek langsung ke VPS Linux (termasuk NAT VPS custom port) via SSH/key/password.
4. **boxd (`boxd.sh`)** — konek ke microVM boxd via SSH + opsional REST proxy.

## Cara Build APK di GitHub Actions

1. Buat repository baru di GitHub (misal `veldez-lite`).
2. Ekstrak file `veldez-lite.zip` lalu upload seluruh isinya (termasuk folder `.github/workflows/build-apk.yml`) ke branch `main`.
3. Buka tab **Actions** di GitHub → workflow **Build Veldez Lite APK** akan otomatis berjalan.
4. Setelah selesai (~2-4 menit), download APK dari **Actions → Artifacts** atau langsung dari menu **Releases**.

## (Opsional) Signing Release Permanen agar Bisa Update Tanpa Uninstall

1. Buat keystore sekali saja:
   `keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias release`
2. Encode ke base64:
   `base64 -w 0 release.jks`
3. Tambahkan di GitHub **Settings → Secrets and variables → Actions**:
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS` (`release`)
   - `KEY_PASSWORD`
4. Push ulang atau klik **Run workflow** → APK otomatis ter-build sebagai **Signed Release** (R8 minify aktif, ukuran jauh lebih kecil).

## Cara Pakai Veldez Bridge di Pterodactyl (Opsional untuk Full Bash)

1. Upload `veldez-bridge/bridge.js` ke container Pterodactyl Node.js kamu.
2. Ganti konstanta `BRIDGE_TOKEN` di baris atas `bridge.js`.
3. Jalankan `node bridge.js`, lalu masukkan URL (atau domain Cloudflare Tunnel) + token di Settings Veldez Lite.
