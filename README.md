<div align="center">

# 📞 Meet Recorder for Android

### Record a call with *both* voices — the other person and you — in one video.

For calls in apps such as WhatsApp and Google Meet. No root, no computer, no other app.

<br>

[![Download the APK](https://img.shields.io/badge/Download-MeetRecorder.apk-0B6B5D?style=for-the-badge&logo=android&logoColor=white)](../../releases/latest/download/MeetRecorder.apk)

![Android 13 or later](https://img.shields.io/badge/Android-13%2B-3a60b8?style=flat-square&logo=android&logoColor=white)
![Kotlin and Java](https://img.shields.io/badge/Kotlin_%2B_Java-Jetpack_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![No root](https://img.shields.io/badge/Root-not_needed-26969e?style=flat-square)
[![MIT license](https://img.shields.io/badge/License-MIT-26a69a?style=flat-square)](LICENSE)

[✨ Features](#-features) • [🚀 Install](#-install) • [🔧 Set up once](#-set-up-once) • [🎙️ Record](#%EF%B8%8F-record) • [🔒 Privacy](#-privacy) • [🛠️ Build](#%EF%B8%8F-build-it-yourself) • [👤 Developer](#-developed-by)

<br>

<img src="docs/screens.jpg" width="860" alt="The setup, the home page in light and dark, the settings, and a running recording">

</div>

---

> [!NOTE]
> Runs on a Motorola Edge 50 Fusion with Android 16, and is checked on an emulator with every change. Whether both voices arrive can depend on the phone.

## 💡 Why Meet Recorder?

Android does not hand the sound of a call to an ordinary app, so most screen recorders capture only your own voice — the other person is missing. Meet Recorder gets around this **from inside the phone itself**: it connects to the phone's own debugging service (ADB over Wi‑Fi), which is allowed to hear the call. No computer and no root are involved.

| | Ordinary screen recorder | Meet Recorder |
| :--- | :--- | :--- |
| **Your voice** | ✅ | ✅ |
| **The other person** | ❌ | ✅ |
| **Needs a computer** | — | No |
| **Needs root** | — | No |

## ✨ Features

<table>
  <tr>
    <td width="33%" valign="top">
      <h3>🗣️ Both voices</h3>
      The other person and you, in one MP4 with the screen.
    </td>
    <td width="33%" valign="top">
      <h3>📊 Live levels</h3>
      Two meters while recording show each side's sound is coming through.
    </td>
    <td width="33%" valign="top">
      <h3>🪶 Small files</h3>
      720p or 1080p, sized so an hour stays easy to send.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎚️ Microphone modes</h3>
      Standard, voice‑typing or call mic, for phones that behave differently.
    </td>
    <td valign="top">
      <h3>🏦 Safe for banking</h3>
      Developer options go on only during a recording, then straight back off.
    </td>
    <td valign="top">
      <h3>🗂️ Recordings list</h3>
      Play, rename, share or delete, with a thumbnail of each.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🌗 Light and dark</h3>
      Follows the phone's theme.
    </td>
    <td valign="top">
      <h3>🔑 One-time setup</h3>
      Pair once with a six‑digit code; no code needed after that.
    </td>
    <td valign="top">
      <h3>📵 Stays on the phone</h3>
      The network permission is used only to reach the phone itself.
    </td>
  </tr>
</table>

## 🚀 Install

1. **[Download `MeetRecorder.apk`](../../releases/latest/download/MeetRecorder.apk)** on the phone and open it to install. Android 13 or later.
2. Android warns about an app from outside the Play Store — allow it to install.
3. Open **Meet Recorder** and follow the one-time setup below.

## 🔧 Set up once

The app walks you through this on screen. In short:

1. Connect the phone to **Wi-Fi**.
2. Open **Developer options** → **Wireless debugging**.
3. Pair once with a **six-digit code** from that screen.

After this, **Developer options are turned off again**. The app switches them on only while a recording runs and switches them back when it stops, because many banking apps refuse to open while they are on.

> [!TIP]
> After the phone restarts, the first recording needs Wi-Fi for a moment; later ones do not. Before you travel, make a five-second test recording at home.

## 🎙️ Record

1. Tap the big **record** button and allow screen capture.
2. Go to your call. Recording keeps running in the background; stop it from the app or the notification.
3. Find your videos in **`Movies/MeetRecorder`** and in the phone's gallery.

If the other person stops hearing you, or their voice echoes on speaker, switch the **microphone mode** in Settings.

## 🔒 Privacy

- The app has **no internet access**. It uses the network permission only to reach the phone's own ADB service; nothing is sent anywhere.
- During a recording the phone accepts debugging connections on port 5555. Each new device needs your approval on screen — **never allow one you do not recognise**.
- Recordings stay in `Movies/MeetRecorder` until you delete or share them.

## ⚖️ Before you record

Tell everyone in the call that you are recording, and check your company's rules and the law where you are. Your own voice is recorded even while you are muted.

## 🛠️ Build it yourself

Every push is built and tested on GitHub Actions, including a run on an Android 16 emulator; a release build attaches the signed `MeetRecorder.apk`. The easiest way to build it yourself is to open the project in **Android Studio** and press Run. With the Gradle command line it is:

```bash
git clone https://github.com/TahirMansuri/MyMeetRecorderAndroid.git
cd MyMeetRecorderAndroid
gradle assembleRelease
```

The app is Kotlin and Java with Jetpack Compose (minSdk 33). The signing key is not part of the source; an unsigned debug build (`gradle assembleDebug`) works for testing.

<details>
<summary><b>📦 Publish a new version</b></summary>

<br>

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, then push to `main`.
2. [Create a release](../../releases/new) with a new tag, such as `v1.2`.

GitHub builds the signed APK and attaches it to the release.

</details>

## 🙏 Thanks

[scrcpy](https://github.com/Genymobile/scrcpy) showed how to capture call sound this way, and [libadb-android](https://github.com/MuntashirAkon/libadb-android) makes the connection.

## 👤 Developed by

<table>
  <tr>
    <td width="130" align="center" valign="middle">
      <a href="https://github.com/TahirMansuri"><img src="https://github.com/TahirMansuri.png?size=200" width="100" alt="Tahir Mansuri"></a>
    </td>
    <td valign="middle">
      <h3>Tahir Mansuri</h3>
      <b>Lead System Engineer &amp; HOD, IMRD College</b><br>
      8+ years of experience in IT, systems engineering and software development
      <br><br>
      <a href="https://github.com/TahirMansuri"><img src="https://img.shields.io/badge/GitHub-TahirMansuri-181717?style=flat-square&logo=github" alt="GitHub: TahirMansuri"></a>
      <a href="https://github.com/TahirMansuri/DockGlance"><img src="https://img.shields.io/badge/Also_by_Tahir-DockGlance-8e5bd6?style=flat-square" alt="Also by Tahir: DockGlance"></a>
    </td>
  </tr>
</table>

## 🤝 Contributing

Found a bug or have an idea? [Open an issue](../../issues) or send a pull request.

If Meet Recorder helps you, a ⭐ helps other people find it.

## 📄 License

Released under the [MIT License](LICENSE). © 2026 Tahir Mansuri
