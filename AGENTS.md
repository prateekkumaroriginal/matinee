# Replayer

## Ship every change

The owner has given standing approval to commit, push and release. Once a change is tested, ship it in the same turn without asking. A change that leaves the app itself the same (docs, comments) is committed and pushed, with no release.

1. In `app/build.gradle.kts`, add 1 to `versionCode` and raise `versionName`: third number for fixes (2.5.1), second for features or big changes (2.6).
2. Run `./gradlew :app:assembleRelease :app:testDebugUnitTest`. Continue only if both pass.
3. Commit straight to `main`, with a message that says what changed for the person using the app and ends with `Release X.Y.`, then push.
4. Copy `app-release.apk` to `Replayer.apk` and check it is signed with the same key as the previous release's. A different key means nobody can update: stop and tell the owner.
5. Run `gh release create vX.Y Replayer.apk --target <commit> --title "Replayer X.Y" --latest`, with notes in the style of the previous release that say truthfully what it was tested on.
6. Download `https://github.com/prateekkumaroriginal/replayer/releases/latest/download/Replayer.apk`, which the README button uses. Done when its checksum matches the upload; GitHub can serve the old file for a minute or two.

The file must be named `Replayer.apk`, or the README button breaks. The application ID stays `app.matinee.player`, or updates stop installing over existing copies.
