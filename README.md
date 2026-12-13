# TV Remote for Android (version 0.6.0)

Your phone becomes a remote for your LG TV (webOS) over home Wi‑Fi. No laptop needed. Free.

- 🎮 **Remote:** power on and off, arrows, OK, Back, Home, play/pause, mute, and type text into TV search boxes.
- 🖱️ **Pointer:** a touchpad that moves the pointer on the TV (drag, tap to click, two fingers to scroll). Handy for choosing a Netflix profile.
- 🔊 **Volume:** the phone's own volume buttons change the TV volume while the app is open.
- 📺 **TV apps:** see every app on your TV, see which one is on now, and switch with one tap.
- 🎬 **Movies:** your movies list, with search, "Not seen only", 🎲 Pick tonight's film, Watch on TV (Netflix, Disney+ and more), Trailer, Type title on TV, 🧒 Kids filter.

Works only at home, on the same Wi‑Fi as the TV.

👉 **Step-by-step guide: [How to install and use](docs/HOW-TO-USE.md)**

## Folders

| Folder / file | What it is |
|---|---|
| `app/src/main/assets/remote.html` | The screen you see. **New buttons go here** |
| `app/src/main/java/com/atsu/tvremote/MainActivity.kt` | What each button does. **New functions go in `runCommand`** |
| `app/src/main/java/com/atsu/tvremote/TvClient.kt` | How the phone talks to the LG TV |
| `app/src/main/assets/register.json` | The "may I connect?" message the TV shows the Accept pop-up for |
| `.github/workflows/build.yml` | GitHub builds the install file (APK) by itself after every change |
| `keystore/` | The app's signing key, so new versions install over old ones. Fine for a personal app; never use it for a Play Store app |
| `docs/` | Guide and screenshots |

## Adding a new function

1. In `MainActivity.kt`, add a line in `runCommand` above `// --- add new functions above this line ---`.
2. In `remote.html`, add a button: `<button onclick="cmd('your_name')">My button</button>`.
3. Raise `versionCode` (by 1) and `versionName` in `app/build.gradle.kts`, and add a line to `CHANGELOG.md`.
4. Save to GitHub. A new APK appears on the Releases page after about 5 minutes.

## Security

- The TV only obeys devices you accepted on the TV screen.
- The app only talks to the TV address you typed, and to your movies list website.
- To remove access: Android Settings > Apps > TV Remote > Storage > **Clear data**.

## Related

The laptop version lives in the `tv-remote` repo.
