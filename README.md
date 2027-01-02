# Tikta

Tikta is an open-source, fully offline keyboard for Android. It is a fork of [HeliBoard](https://github.com/HeliBorg/HeliBoard), which is based on OpenBoard and the AOSP keyboard.

Tikta does not request the internet permission, and automated release builds fail if that permission is ever added. Learned words, clipboard history and settings are also excluded from Android's cloud backup.

> [!WARNING]
> Tikta is in beta. Versions 0.x may still contain bugs, and features may change until the first stable release, 1.0.0.

> [!NOTE]
> Tikta is an independent project and is not affiliated with or endorsed by HeliBoard. Please report Tikta issues in this repository, not to HeliBoard.

## Features

Added in Tikta:

- Expressive theme with animated keys, popups and dialogs. Key shape, icons and animations can be changed with a live preview, and on Android 12 and newer the colors follow the system wallpaper.
- Built-in glide typing using an open-source engine (experimental). It works offline with the installed dictionaries, no additional library is needed. Accuracy can be checked in the settings.
- Toolbar that shows tools while you are not typing and suggestions once you start, with a panel for more tools
- Resize the keyboard by dragging a frame, also in one-handed, floating and split mode
- Emoji search directly on the emoji page (needs an emoji dictionary)
- Clipboard history with cards that can be pinned, or dragged into other apps. Content marked as sensitive, such as passwords copied from a password manager, is not stored.
- Tools shown when holding the comma and enter keys can be chosen
- Encrypted backups of settings and data, which can only be opened with your key file

Tikta is currently based on HeliBoard 4.2 and includes its features, such as:

- Suggestions, spell check and multilingual typing
- Customizable themes, layouts and toolbar
- One-handed mode, split keyboard and number pad
- Backup and restore of settings and learned words

See the [HeliBoard README](README-HeliBoard.md) for the full list.

## Installation

1. Open the [Releases](https://github.com/akubaru/tikta/releases) page and download the APK of the newest version.
2. Open the APK on your device (Android 5.0 or newer) to install it. Android may ask you to allow installing from this source.
3. Open Tikta and follow the setup steps.

New versions can be installed over the old one, settings are kept. APKs of the latest changes are available in the [Actions](https://github.com/akubaru/tikta/actions/workflows/tikta-apk.yml) page, which requires a GitHub account.

Tikta uses its own application ID, so it can be installed alongside HeliBoard.

## Indonesian dictionary

Tikta provides an Indonesian dictionary that also knows informal words and common abbreviations. It is not part of the APK:

1. Download [main_id.dict](https://github.com/akubaru/tikta/raw/tikta/dictionaries/main_id.dict), or tap *Indonesian* in *Settings > Dictionaries*.
2. Select the file using *Add dictionary from file*.

See [tools/dict-id](tools/dict-id/README.md) for how it is made, its sources and its license.

## Building

You need JDK 21, the Android SDK and the NDK version set in `app/build.gradle.kts`.

```sh
./gradlew assembleDebug          # debug APK
./gradlew testRunTestsUnitTest   # unit tests
```

Development happens on the `tikta` branch, while `main` follows HeliBoard. The `helium314.keyboard` namespace and package names are kept on purpose, because native code depends on them and it keeps upstream changes easy to merge.

Release builds are signed in GitHub Actions with the `TIKTA_KEYSTORE_BASE64` and `TIKTA_KEYSTORE_PASSWORD` repository secrets. Forks need their own signing key. Never commit a key to the repository.

To prepare a release, add `release-notes/<version>.md` and start the *Prepare release* workflow. It creates a draft with the signed APK, which then needs to be checked and published on GitHub.

## Contributing

Bug reports and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Tikta is licensed under the [GNU General Public License v3.0](LICENSE), like HeliBoard. Portions from the AOSP keyboard are licensed under [Apache 2.0](LICENSE-Apache-2.0).

The Tikta icon is licensed under GPL-3.0. The HeliBoard icon, which is still part of the Git history, is licensed under [CC BY-SA 4.0](LICENSE-CC-BY-SA-4.0).

## Credits

Tikta is built on the work of [HeliBoard](https://github.com/HeliBorg/HeliBoard), [OpenBoard](https://github.com/openboard-team/openboard), the [AOSP keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/) and all of their contributors.

The Indonesian dictionary is based on [several open data sources](tools/dict-id/README.md#sources-and-license).

Glide typing uses a modified version of [OpenSwipe](https://github.com/itsdestin/openswipe) by Destin Moss from the [LeanType Swipe Plugin](https://github.com/LeanBitLab/LeanType-Swipe-Plugin) (both MIT), and parts of [LeanType](https://github.com/LeanBitLab/LeanType) (GPL-3.0). See [the engine readme](app/src/main/jni/swipe/README.md) for details.
