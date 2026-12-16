# Install & Delivery Guide (TVXueTang English)

## 1. USB drive delivery (recommended for TVs)

1. On a computer, download `TVXueTang-English-TV.apk` (fixed URL: `https://github.com/Heiyixiake/TVXueTang-English/releases/download/en-build/TVXueTang-English-TV.apk`).
2. Copy the APK to the root of a USB drive (NTFS / FAT32 both work; some TVs only read FAT32).
3. Plug the USB drive into the TV → open the file manager / media player → tap the APK to install. If "unknown sources" is blocked, allow it in Settings and install again.
4. The first launch shows the Welcome page; follow the on-screen steps to scan for the Parent app or start learning right away.

> Some Hisense, Skyworth and Huawei smart screens restrict third-party installs. If the USB drive does not work, use ADB (see below).

## 2. Install the Parent app by scanning

1. Scan the QR code on the TV Welcome page with your phone camera / WeChat to download `TVXueTang-English-Parent.apk` and install it (allow the browser / WeChat to install unknown apps).
2. The Parent app only requests network access; it does not read other data.
3. Open the Parent app and follow the "Enable TV permissions" wizard to grant permissions for the TV.

If GitHub downloads are slow in mainland China, the Parent APK is also mirrored on Gitee:
`https://gitee.com/jelly-mulberry/tvxuetang-en-apk/releases/download/en-build/TVXueTang-English-Parent.apk`

## 3. How the Parent app enables permissions (wireless ADB)

1. **Enable Developer options on the TV**: Settings → About / About device → tap "Build number" 7 times.
2. **Enable debugging**: Developer options → turn on **USB debugging**, and **Network debugging / ADB over network** for wireless connections.
3. Connect the TV and phone to the **same Wi-Fi**; note the TV's IP (Settings → Network / About, e.g. `192.168.1.100`).
4. In the Parent app, tap "Add device" at the top right → scan for devices (or type the IP) → "Start enabling permissions".
5. When the TV shows "Allow USB debugging / Allow network debugging", use the TV remote to choose **Always allow / OK**.
6. After the wizard finishes, go back to the TV and tap "Start Learning" or "Done, open Parent Settings".

### Where to find ADB on common brands

| Brand | Path |
|---|---|
| Xiaomi / Redmi | Settings → About → tap "Model" repeatedly → Developer options |
| TCL / FFalcon | Settings → About → Device info → press "Up Down Left Right" on the remote → "More" at the bottom → ADB |
| Sony | Settings → Device preferences → About → tap "Build number" 7 times |
| Hisense / Vidda | Developer options on the About page; some models have a dedicated menu |
| Skyworth / Coocaa | About page or a developer menu |
| Konka / Changhong | Look for Developer options under the specific model |
| OPPO | Settings → System → About device → Device model + key combination |

## 4. Using it without the Parent app

- **Enable permissions on the TV directly**: on the Welcome page tap "Set Up Permissions on This TV" and work through the checklist, opening each system settings page.
- **Enable nothing**: tap "Start Learning" on the Welcome page to enter pure quiz & flashcard mode (no permissions, no password).
- **Install the TV APK over ADB from a computer** (when USB installation is blocked):

```bash
adb connect 192.168.1.100:5555     # replace with the TV IP
adb devices                        # a device shows up when the connection works
adb install -r TVXueTang-English-TV.apk
adb shell monkey -p com.tvxuetang.en.tv -c android.intent.category.LAUNCHER 1
```

## 5. Parent console

- On the TV, "Parent Settings → Connection" shows the LAN console address (like `http://192.168.1.30:8099/admin/`) and a QR code.
- Connect the phone / computer to the same Wi-Fi and scan the code or open the address in a browser.
- Before the first visit, create an admin password on the TV (6–64 characters; there is no default password). Until then, web login reminds you to create one on the TV first.
- On the study screen, press ↑ five times at the very top on the TV, or tap the top-left title five times on a phone, to reopen Parent Settings at any time.
- Setting a fixed DHCP lease for the TV in your router avoids the console address changing when the IP changes.

## 6. Installing alongside other editions

The English edition uses its own application IDs (`com.tvxuetang.en.tv`, `com.tvxuetang.en.mobile`, `com.tvxuetang.en.parent`) and its own LAN port and database, so it can be installed alongside other TVXueTang / LearnOnTV editions without overwriting their data.
