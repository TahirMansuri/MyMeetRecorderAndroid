# My Meet Recorder for Android

Records the screen with **both sides of a call**: the other person and you, in one MP4. Works with calls in apps such as WhatsApp and Google Meet.

![The setup, the home page in light and dark, the settings, and a running recording](docs/screens.jpg)

Android does not give the sound of a call to ordinary apps, so most screen recorders only catch your own voice. This app connects to the phone's own debugging service (ADB) from inside the phone, which may hear it. It needs no root, no computer and no other app.

> Runs on a Motorola Edge 50 Fusion with Android 16, and is checked on an emulator with every change. Whether both voices arrive depends on the phone.

## Set up once

1. Download `MeetRecorder.apk` from the [latest release](../../releases/latest) and install it. Android 13 or later.
2. Open the app and follow the steps. You connect to Wi-Fi, open Developer options, and type a six-digit code once.

After that, Developer options are off. The app turns them on when a recording starts and puts them back when it ends, because many banking apps do not run while they are on.

## Good to know

- **Tell everyone** in a call before you record it, and check your company's rules and the law where you are.
- After the phone restarts, the first recording needs Wi-Fi for a moment. Later ones do not.
- Your voice is recorded even while you are muted in the meeting.
- Recordings are in `Movies/MeetRecorder`. The app sends nothing to the internet; it uses the network permission only to reach the phone itself.
- During a recording the phone accepts debugging connections on port 5555. Each new device needs your approval on the screen, so never allow one that you do not know.

## Thanks

[scrcpy](https://github.com/Genymobile/scrcpy) showed how to capture sound this way, and [libadb-android](https://github.com/MuntashirAkon/libadb-android) makes the connection.

Made by [Tahir Mansuri](https://github.com/TahirMansuri). [MIT license](LICENSE).
