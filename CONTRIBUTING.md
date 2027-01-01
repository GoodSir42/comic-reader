# Contributing to Comic Reader

Thank you for your interest! Every kind of help is welcome: reports, ideas, translations and code.

## Problems and ideas

Please [open an issue](https://github.com/GoodSir42/comic-reader/issues/new/choose). For bigger
changes, do so before you start coding, so that we can agree on the direction first.

## Building the app

You need a recent Android Studio, or a JDK (17 or newer) and the Android SDK, and Git 2.29 or newer,
because this repository uses SHA-256 hashes. Keys and passwords are only needed for publishing, not
for building.

```shell
git clone https://github.com/GoodSir42/comic-reader.git
cd comic-reader
git switch develop
./gradlew :app:installDebug
```

The debug version is installed next to the one from the store.

## Finding your way around

Everything is in `app/src/main/java/eu/kutscheid/comicreader`:

- `data`: opening CBZ and PDF files, folders, and the list of books
- `download`: copying books from cloud storage
- `navigation`: the routes and how the app gets from one screen to another
- `panels`: finding the panels on a page
- `reader`: reading position, view modes and turning pages
- `ui`: the screens, built with Jetpack Compose, and their view models

## Before you open a pull request

- Run the unit tests and lint:
  ```shell
  ./gradlew :app:testDebugUnitTest :app:lintDebug
  ```
- If you changed the user interface, also run the tests on a device or emulator:
  ```shell
  ./gradlew :app:connectedDebugAndroidTest
  ```
- Add a test for what you fix or add, if possible. Panel detection is tested with generated pages,
  see `PanelDetectorTest`.
- Put new texts into both `values/strings.xml` (English) and `values-de/strings.xml` (German). If
  you don't speak German, say so in the pull request.
- Do not add pages from real comics, neither to the code nor to tests or screenshots.

## Pull requests

Create your branch from `develop` and **choose `develop` as the target**; GitHub suggests `main` by
default. Keep each pull request to one topic, describe what it changes and why, and add screenshots
for visible changes.

By contributing you agree that your work is published under the [MIT License](LICENSE).
