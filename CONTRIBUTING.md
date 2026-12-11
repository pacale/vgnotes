# Contributing to VGnotes

Thank you for your interest in contributing to **VGnotes**!

VGnotes is developed and maintained by **pacale** under the **GNU GPLv3** license. Community bug reports, device compatibility feedback, translations, and pull requests are very welcome.

## Reporting Bugs

Before opening a new issue, please check existing [GitHub Issues](https://github.com/pacale/vgnotes/issues).
When filing a bug report, please use the **Bug Report** template and include:

- Tablet model (e.g., Samsung Galaxy Tab S9, Redmi Pad 2 Pro, OnePlus Pad 2, Lenovo Tab)
- Android / OEM OS version (One UI, HyperOS, OxygenOS, etc.)
- Stylus model (if applicable)
- Exact steps to reproduce and VGnotes version

## Pull Requests

1. Fork `pacale/vgnotes` and create a focused branch from `main`.
2. Keep changes clean, minimal, and consistent with existing Kotlin / Jetpack Compose conventions.
3. Run unit tests and lint before opening a PR:
   ```bash
   ./gradlew testDebugUnitTest :app:lintDebug
   ```
4. Explain *why* the change is needed and which tablet/Android version you tested it on.
5. By submitting a pull request, you agree that your contribution is licensed under the **GNU GPLv3** license.

Please note that **pacale** retains final direction over architecture, UX design, roadmap, and official releases (see [TRADEMARK.md](TRADEMARK.md)).
