# How to install and use TV Remote on Android

One action per step. Part A is only done once.

## Part A: Install the app (about 5 minutes, free)

1. On your phone, open **Chrome**.
2. Go to `github.com/anishimori123/tv-remote-phone/releases` and sign in to GitHub if asked (the repo is private, so only you can see it).
3. Under the newest version, tap **tv-remote.apk**. It downloads.
4. Tap the download when it finishes (or open **Files** > **Downloads** > **tv-remote.apk**).
5. Android says it can't install apps from this source. Tap **Settings**, turn on **Allow from this source**, then go back.
   (This lets Chrome install this one app. You can turn it off again afterwards.)
6. Tap **Install**.
7. If **Google Play Protect** warns "unknown app", tap **More details** > **Install anyway**. It warns because the app isn't from the Play Store.
8. ✅ Success: a **TV Remote** icon appears on your phone.

## Part B: Connect to the TV (once)

1. Turn the TV **on**.
2. Make sure the phone is on the **same home Wi‑Fi** as the TV.
3. Open **TV Remote** and tap **🔍 Find my TV automatically**. After about 3 seconds the TV address appears at the top.
4. Tap **🔊 +**.
5. **Look at the TV** and press **Accept** with the TV remote.
6. ✅ Success: the TV volume goes up.

## Part B2: Let the phone turn the TV on (once)

The **⏻ On** button only works if the TV allows it:
1. On the TV remote, press ⚙️ **Settings**, then **All Settings**.
2. Go to **General** > **Devices** > **External Devices**.
3. Open **TV On With Mobile** and switch on **Turn on via Wi‑Fi**.
   (Menu names can differ a little. Look for "TV On With Mobile" or "Mobile TV On".)
4. With the TV **on**, open TV Remote and tap any button once. The app learns the TV's network ID.
5. Test: turn the TV off with **⏻ Off**, wait 10 seconds, then tap **⏻ On**.
6. ✅ Success: the TV turns on within a few seconds.

## Part C: Every day

| Tab | What you can do |
|---|---|
| 🎮 Remote | ⏻ On and ⏻ Off, arrows, OK, Back, Home, play, pause, mute, Off. Type text and tap **Send** to fill a TV search box |
| 🖱️ Pointer | A touchpad for the TV pointer: drag to move, tap to click, two fingers up/down to scroll. Use the Speed slider if it's too slow or fast |
| 📺 Apps | Netflix, YouTube, Disney+, your movies page, and every app on your TV. The one on now has a gold border. Tap to switch |
| 🎬 Movies | Search your list, tick **🧒 Kids** for films for age 10 and under, 🎲 Pick tonight's film, **▶ Watch on TV** (opens the film on Netflix, Disney+ or another app that has it; if none, says where to rent it), 🎞 Trailer, Type title on TV |

- 🔊 The phone's **volume buttons** change the **TV** volume while TV Remote is open.
- 📱➜📺 To play a phone video on the TV: in **YouTube** or **YouTube TV** on the phone, tap the **Cast** icon (rectangle with Wi‑Fi waves) and pick your LG TV. Then open TV Remote for volume and buttons.

💲 Netflix, Disney+ and YouTube TV need subscriptions. Most films on YouTube cost money to rent or buy.

## Part D: Update to a new version
Do Part A steps 1 to 6 again with the newest file. Your TV address and pairing stay.

## If something goes wrong

| What you see | What to do |
|---|---|
| "No LG TV found" | TV on? Phone on home Wi‑Fi, not mobile data? Try again. Still nothing: find the address by hand (Part C of the laptop guide in the `tv-remote` repo), type it, tap **Save** |
| "Can't reach the TV" | TV on? Phone on home Wi‑Fi (not mobile data)? The TV address can change after a router restart: check it again |
| "The TV said no" | You pressed Decline, or waited too long. Tap a button again and press **Accept** on the TV |
| No pop-up on the TV | Tap a button again and look at the TV within 60 seconds |
| Trailer only opens YouTube | Search on the TV with **Type text** on the Remote tab, and tell Claude |
| ⏻ On does nothing | Check Part B2 step 3 is switched on. Tap any button once while the TV is on, so the app learns its ID. If the TV was unplugged, use its own remote once |
| "App not installed" when updating | Uninstall TV Remote, then install the new file |
