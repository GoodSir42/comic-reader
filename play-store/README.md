# Play Store listing

Texts and images are in `app/src/main/play/listings/` and are managed by Gradle Play Publisher:

- `./gradlew :app:publishReleaseListing` uploads them and **replaces** what is on Play.
- `./gradlew :app:bootstrapListing` downloads the listing and **overwrites** the local files. It has
  saved
  the images as empty files before, so check them afterwards.

Images are shown in the order of their file names. The tablet screenshots are there twice, for the
7-inch and the 10-inch field. The icon is only in `en-US`, the default language, and applies to all.

## Foldable screenshots

The plugin does not support these yet. Upload the images in `foldable/` by hand in Play Console
under **Grow users > Store presence > Main store listing**. Google requires at least one of each
kind: 1:1
and 4:3 for the inner screen and 10:16 for the outer one. The first three files cover that.

The comics shown ("Moon Mail", "Tiny Kraken", "Garden Bots" and their German versions) were drawn
for
these images. The lettering uses Bangers, Comic Neue and Lexend, all under the SIL Open Font
License.
