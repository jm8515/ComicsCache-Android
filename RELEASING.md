# Making a release

The **Release** workflow builds the signed APK and makes a **draft** release, which nobody else sees until you press
**Publish release**.

The app's version always matches the main ComicsCache release. Tag the
[main repository](https://github.com/jm8515/ComicsCache) first; the workflow here stops if it has no tag of the same name.

1. Set `versionName` and `versionCode` in `app/build.gradle.kts` to the main release's version (`1.2.3` becomes `10203`). The code must be higher than
   the last release's; 0.1.1 was `101`.
2. Write the changelog in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most). It's
   used for the GitHub release and for F-Droid.
3. Merge both into `main`, then tag it:

   ```sh
   git switch main && git pull
   git tag v0.2.0
   git push origin v0.2.0
   ```

4. When **Actions › Release** has finished, open **Releases**, check the draft and press **Publish release**.

## The Android signing key (once)

Android only installs an update over an app signed with the same key. Release 0.1.1 was signed with the
project's key, so every later one must be too. The release workflow stops if the key is missing, or if its certificate isn't
the one that signed 0.1.1.

Use the same `.keystore` file
that signs the main repository's releases; don't make a new one.

Keep the `.keystore` file and its passwords somewhere safe (a password manager): if they are lost, no future
version can update the installed app. Then add four secrets under the repository's **Settings › Secrets and
variables › Actions › New repository secret**:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | the keystore file as base64: `base64 -w0 comicscache-release.keystore` (Linux), `base64 -i comicscache-release.keystore` (macOS), or `[Convert]::ToBase64String([IO.File]::ReadAllBytes("comicscache-release.keystore"))` (PowerShell) |
| `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| `ANDROID_KEY_ALIAS` | `comicscache` (the `-alias` above) |
| `ANDROID_KEY_PASSWORD` | the key password (the same as the keystore password unless you chose another) |

From then on the release workflow signs the APK with it.
