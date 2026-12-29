# Contributing to Tikta

## Reporting issues

- Search open and closed issues first, and report one topic per issue.
- Include the Tikta version, your device and Android version, and the app you were typing in.
- Remove personal text from screenshots and logs.
- If the problem also happens in HeliBoard, mention it. Follow [HeliBoard's own guidelines](https://github.com/HeliBorg/HeliBoard/blob/main/CONTRIBUTING.md) if you report it there.

## Pull requests

- Base your work on the `tikta` branch. `main` only follows HeliBoard.
- Keep each pull request about a single thing and explain what it changes and why.
- Run `./gradlew testRunTestsUnitTest` before submitting.
- Make changes that not everyone may want optional.

Some rules always apply:

- **Offline only.** The internet permission will not be added.
- **No proprietary code or binaries.** Contributions must be compatible with GPL-3.0. Link the source of any code that is not your own.
- **Keep the `helium314.keyboard` packages.** Native code depends on them, and renaming them makes upstream merges harder.
- **Prefer new files over large edits** to existing HeliBoard code, for the same reason.

## Finding your way around

- Layouts: `app/src/main/assets/layouts`, see [layouts.md](layouts.md)
- Themes and colors: `KeyboardTheme`, `Colors`
- Touch and swipe input: `PointerTracker`
- Text input: `PointerTracker` -> `KeyboardActionListenerImpl` -> `LatinIME` -> `InputLogic`
- Suggestions: `DictionaryFacilitatorImpl`, `Suggest`, `SuggestionStripView`
- Settings: `SettingsValues`, `Settings`, `Defaults`

Be careful with `InputLogic`, `Suggest` and `RichInputConnection`: small changes there can have unexpected effects in other apps.
