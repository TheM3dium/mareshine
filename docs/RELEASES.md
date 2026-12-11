# Releases

Mareshine updates itself from this repository's GitHub releases (`Updates.java`): the APK attached to a release is downloaded, checked against the app's signing key and handed to Android's installer.

## Stable and beta

- A **stable** release has a plain version tag, such as `v2.0.1`.
- A **beta** has a pre-release suffix, such as `v2.1.0-beta.1`. It comes before its version: `2.1.0-beta.1` < `2.1.0-beta.2` < `2.1.0`.
- The app offers GitHub's *latest* release, and with **Settings → OTHER → UPDATES → Offer beta versions** on, the newest of all releases, betas among them. The switch is on by default while a beta is installed.
- A beta that should reach everyone on the stable version is published as a normal release (GitHub's latest). Later betas can be pre-releases: only those who offer betas get them.

## Going back to stable

Android installs no APK with a lower `versionCode` over a higher one, and uninstalling deletes the data folder on phones (`Android/data/…`).
So a beta's **Back to stable version** button installs the newest stable release, which must have a **higher versionCode than every beta**.
That is why the stable version a beta goes back to has a versionCode far above the betas' (1000), and the next stable version one above that.

| version | versionCode |
| --- | --- |
| 2.0.0 | 19 |
| 2.1.0-beta.1 | 20 |
| 2.0.1 (2.0.0 again, for going back; offers no betas) | 21 |
| 2.1.0-beta.2 | 22 |
| 2.0.2 (as 2.0.1, above every beta to come) | 1000 |
| betas of 2.1 | 23 to 999 |
| test builds of 2.1.0 | 1001, and 1003 to 1009 |
| 2.1.0 | 1002 |
| 2.1.1 | 1010 |
| 2.1.2 | 1012 |
| 2.1.3 | 1014 |
| test builds of 2.1.3 | 1015 |
| 2.1.4 | 1016 |
| test builds of 2.1.5 | 1017 |
| 2.1.5 | 1018 |
| test builds of 2.1.6 | 1019 |
| 2.1.6 | 1020 |
| test builds after 2.1.6, and of 2.2.0 | 1021 to 1099 |
| 2.2.0 | 1100 |
| test builds of 2.2.1 | 1101 to 1199 |
| 2.2.1 | 1200 |
| test builds after 2.2.1 | 1201 to 1259 |
| release candidates of 2.3.0 (rc.1 = 1260 and rc.2 = 1261 were built, not published; rc.3 = 1262 is the first one out, rc.4 = 1263, rc.5 = 1264 and rc.6 = 1265 follow it; rc.6 was taken back the same day) | 1260 to 1279 |
| 2.2.2 (2.2.1 again, for going back from a release candidate; not GitHub's latest) | 1280 |
| test builds of 2.3.0 | 1281 to 1299 |
| 2.3.0 | 1300 |
| test builds of 2.3.0 that ran past its number (test devices only: uninstall before installing 2.3.0) | 1301 to 1324 |

From 2.2.0 on a release takes the next full hundred (2.2.0 = 1100, the one after it 1200, hotfixes too), and test builds the numbers in between (1101 to 1199 after 2.2.0, 1201 to 1299 after 2.2.1), so a test build never takes a release's number.
2.3.0 took 1300; the next release needs 1400, and test builds after 2.3.0 start at 1325.

A release candidate goes to everyone as GitHub's latest release, with a note at the top of its release notes; its version has a suffix (`2.3.0-rc.1`), so it counts as a beta in the app.
Its **Back to stable version** button needs a stable release above it: 2.2.2, published at the same time but not marked latest, so players on 2.2.1 are offered the release candidate and not 2.2.2.

## Mods' plugins

A mod's native code can be a plugin the app fetches (`ModPlugin.java`, `src/port_include/mareshine_plugin.h`): `android/app/src/main/assets/plugins.json` lists, per mod, the game build it is made for and, per ABI, its URL and SHA-256.
The files are assets of the release tagged `plugins`, named `lib<mod>-<game build>-<abi>.so`.
The winter cutscene frame's images (`assets/winter-frame.json`) and the winter event's music (`assets/winter-music.json`) are assets of the same release, fetched when the winter event is turned on.

The game build is a hash of the game's headers. A release that changes none of them keeps it, and the plugins stay as they are.
When it changes, the configure step warns (`plugins.json: … is made for game build …`). Then, before publishing the release:

1. Build each plugin against the release tree: `-Pmareshine.plugins=<folder with the plugins' sources>` (Android: `ninja <plugin>` in the arm64-v8a build folder).
2. Put the new game build, SHA-256 and size into `plugins.json`, and build the APK again.
3. Upload the plugin to the `plugins` release under its new name. Keep the older files there: older app versions still fetch them.
