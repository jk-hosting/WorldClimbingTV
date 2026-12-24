<p align="center">
  <img src="WorldClimbingTV/app/src/main/res/drawable-xhdpi/banner_tv.png" alt="World Climbing TV" width="480">
</p>

<p align="center">
  An unofficial Android TV app for watching climbing competitions: every World Cup, World
  Championship and Games stream, live and on replay, in one clean, remote-friendly place on the big screen.
</p>

<p align="center">
  <a href="https://github.com/jk-hosting/WorldClimbingTV/releases/latest"><img src="https://img.shields.io/github/v/release/jk-hosting/WorldClimbingTV?style=for-the-badge&label=Download&color=7EA6FF" alt="Download the latest release" height="32"></a>&nbsp;
  <a href="https://buymeacoffee.com/JKHosting"><img src="https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=000000" alt="Buy Me a Coffee" height="32"></a>
</p>

> **Unofficial.** Not affiliated with, endorsed or sponsored by World Climbing (IFSC), YouTube or
> Google. Streams play from World Climbing's own YouTube channel; competition names, broadcasts and
> footage belong to their owners.

## Features

- **Home**: live now, continue watching, up next and the season's events, with a pulsing LIVE button when a round is on.
- **Seasons**: every season since 2020, filtered by Boulder, Lead, Speed or Para and grouped by series (World Climbing Series, Para Series, each Games).
- **Events**: one row per competition day, with a sharp backdrop from the event's streams.
- **Player**: scrubbing with preview thumbnails, quality, audio language (English by default), captions, speed, resume, "Start over", up-next countdown.
- **Sharper replays**: YouTube's high-bitrate 1080p where a replay has it, used automatically when your connection keeps up.
- **AV1**: automatic on devices with a hardware decoder; a software decoder on others, such as the NVIDIA SHIELD (off by default, turn on *AV1 (software)* in the player settings).
- **Smooth on modest hardware**: VP9 up to 4K60, frame-rate matching (50 fps broadcasts at 50 Hz), a large buffer, quick recovery from stalls.
- **D-pad first**: full remote control, sensible Back behaviour everywhere.
- **Private**: no ads, no tracking. Signing in to YouTube is optional, only for networks YouTube flags as bots.

## Region availability

The app plays streams from World Climbing's YouTube channel. World Climbing geo-blocks the
semi-finals and finals in countries where a TV broadcaster holds the rights. Coverage changes from
event to event, but it usually looks like this:

- **Plays on YouTube**: North America, Oceania, most of Asia, Central and South America, and Africa
  at some events.
- **Blocked**: Europe (Eurosport / discovery+ / HBO Max), mainland China (Bilibili),
  Chinese Taipei (ELTA), Brazil (Globo), Mexico (TV Azteca), and sometimes the host country
  (for example Switzerland for Bern, SRF / RTS).

In a blocked country the player shows **"Not available in your region"**. To watch from there, the TV
needs a VPN connected to a country where YouTube carries the stream, such as the **United States**,
Canada or Australia. Each event's *Where to watch* page on [worldclimbing.com](https://www.worldclimbing.com)
lists that event's broadcasters. Using a VPN is your own choice and may conflict with YouTube's terms.

### "Sign in to confirm you're not a bot"

YouTube refuses some networks it doesn't trust, VPN servers especially, and the player shows
**"YouTube wants a sign-in"**. Either:

- switch the VPN to a different server, or
- sign in: on the **Info** screen press Up to reach **YouTube account**, choose **Sign in**, and enter
  the code at [yt.be/activate](https://yt.be/activate) on your phone (or scan the QR code). Then
  choose **Try again** on the video.

Signing in is optional and only needed on a flagged network. The account stays on the TV and is only
sent to YouTube; sign out from the Info screen at any time.

## Install

There are two files on each [release](https://github.com/jk-hosting/WorldClimbingTV/releases/latest):
**WorldClimbingTV-Shield-arm64.apk** for the NVIDIA SHIELD and most Android TV / Google TV devices,
and **WorldClimbingTV-arm32.apk** for older 32-bit devices. Pick one way to get it onto the TV:

**With the Downloader app (no computer needed)**
1. On the TV, install **Downloader** (by AFTVnews) from the Google Play Store.
2. Allow it to install apps: Settings → Device Preferences → Security & restrictions → Unknown sources → turn on **Downloader**.
3. Open Downloader and enter this address:
   `https://github.com/jk-hosting/WorldClimbingTV/releases/latest/download/WorldClimbingTV-Shield-arm64.apk`
4. When the download finishes, choose **Install**.

**With a USB stick**
1. Download the APK on your computer and copy it to a USB stick.
2. Plug the stick into the TV and open it with a file manager app (for example **File Commander** or **FX File Explorer** from the Play Store).
3. Select the APK, allow the file manager to install unknown apps when asked, then choose **Install**.

**With adb (developer option)**
1. Turn on Developer options and USB / network debugging on the TV.
2. From your computer: `adb connect <tv-ip-address>` then `adb install -r WorldClimbingTV-Shield-arm64.apk`

Requires Android TV / Google TV on Android 8.0 or newer. New releases install over the previous one,
keeping your progress. Each release lists SHA-256 checksums and the signing certificate fingerprint,
so you can check a download.

## Support

The app is free. If you enjoy it, a coffee helps fund new features, fixes and testing on real TVs:

<a href="https://buymeacoffee.com/JKHosting"><img src="https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=000000" alt="Buy Me a Coffee" height="32"></a>

The competition calendar comes from Nico's [ifsc-calendar](https://github.com/sportclimbing/ifsc-calendar).
You can support his work too: [buymeacoffee.com/nicoswd](https://buymeacoffee.com/nicoswd).

## More climbing apps

<a href="https://play.google.com/store/apps/details?id=com.jkhosting.boulderlog"><img src="https://img.shields.io/badge/BoulderLog-F5A524?style=for-the-badge&logo=googleplay&logoColor=000000" alt="BoulderLog on Google Play" height="32"></a>&nbsp;
<a href="https://play.google.com/store/apps/details?id=com.jkhosting.BoulderTrain"><img src="https://img.shields.io/badge/BoulderTrain-2DD4BF?style=for-the-badge&logo=googleplay&logoColor=000000" alt="BoulderTrain on Google Play" height="32"></a>&nbsp;
<a href="https://play.google.com/store/apps/details?id=com.jkhosting.BoulderHang"><img src="https://img.shields.io/badge/BoulderHang-FF5C7A?style=for-the-badge&logo=googleplay&logoColor=000000" alt="BoulderHang on Google Play" height="32"></a>

## Credits

- Competition calendar: [sportclimbing/ifsc-calendar](https://github.com/sportclimbing/ifsc-calendar) by Nico (nicoswd), MIT License.
- Playback engine: [SmartTube](https://github.com/yuliskov/SmartTube) by Yuriy Liskov (yuliskov), MIT License, used unmodified as a git submodule.
- AV1 software decoder: [dav1d](https://code.videolan.org/videolan/dav1d) by VideoLAN and the dav1d authors, BSD 2-Clause License.
- ExoPlayer, Jetpack Compose and Compose for TV, Kotlin, OkHttp, Retrofit, Gson, RxJava, Inter and others: see [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt). The app's Info screen lists them too.

## Building

JDK 17, Android SDK 34 and Gradle 8.2.1. `setup_build_env.sh` fetches the SmartTube engine and the
toolchain; `build_apk.sh` builds the release APKs.

Builds are unsigned unless you provide your own key in `signing/keystore.properties` (git-ignored):

```properties
storeFile=release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Official releases are built by the *Build WorldClimbingTV* GitHub Actions workflow, which signs with
a key kept in repository secrets.

## License

[MIT](LICENSE). Third-party components keep their own licences; see [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt).
