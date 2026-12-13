# GameDeck for Android

The phone companion of [GameDeck](https://github.com/athathin/GameDeck), the one library for all your PC game launchers.
Browse your PC's games and start them from the couch, keep your phone's own games next to them, and see how long you play
everywhere.

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-0070BA?logo=paypal&logoColor=white)](https://www.paypal.com/paypalme/athathin)

## What it does

**Your PC's games**
- Pair with GameDeck on your PC by scanning a QR code (on the PC: Settings › Remote › Pair the app…).
- Browse your PC's library with its covers, and press **Play** to start a game on the PC. GameDeck on the PC does the rest
  (its launch routine, playtime...).
- See what's playing on the PC right now.
- **Favorite, rate, set a status and write notes** on a PC game's page: saved in GameDeck on the PC, and the page follows
  changes made on the PC within a few seconds.
- **Media**: your PC's screenshots (the PC's Media tab) and those of your phone's games, by game, full screen with pinch
  to zoom. Each game's page shows its own.
- **Stream with Moonlight / Steam Link**: starts the game on the PC and opens your streaming app (it shows a button for
  the ones installed on the phone; set up the streaming itself as usual).
- **Long-press the app's icon** for the three PC games you played last: one tap starts one on its PC.
- **Several PCs**: pair with each of them. **All** shows every PC's games together (each says which PC it is on); the chips
  above the library (All · each PC · Phone), or Big Picture's filters, show one. Two PCs with the same name? Rename them on
  the phone (Settings › PCs › Rename).
- A PC that is off keeps its games in the library, as they were the last time, and **Turn on** wakes it (Wake-on-LAN, if
  its network card allows it); **Play** on one of its games turns it on first.
- **Close** the game running on the PC, or put the PC to **sleep** or **turn it off**, from the phone. The PC counts down
  60 seconds first, so someone at it can cancel.

**Your phone's games**
- Finds the games installed on your phone, with covers, and counts how long you play them (allow **usage access** once).
- Mark them as **favorites** (the heart on their page).

**Find your games**
- **Sort & filter**: sort by name, last played, most played, recently added or rating; filter by favorites, status, rating,
  launcher and genre. The options follow the All / PC / Phone choice.

**Stats**
- Playtime on your phone, your PC and your other linked PCs together: this week, all time, streaks, your most played games,
  the last 14 days, and a weekly recap.

**Home screen widgets**
- The PC games you played last (more of them the taller you make it), each with **Play** to continue on its PC, and
  this week's playtime (phone and PC).
- **Play stats**: this week's playtime, your streak and the last 7 days.

**Big Picture**
- A full-screen mode for a controller (Xbox, PlayStation and others), like GameDeck's Big Picture on the PC. It opens with
  the controller's Home button.

**Also**
- Settings like the PC's, a break reminder, the controller's battery, backups (export / import, or a daily one to a folder),
  and updates from this page by itself.

## Requirements

- Android 8.0 or newer.
- For the PC part: [GameDeck](https://github.com/athathin/GameDeck/releases/latest) 1.7.0 or newer on a Windows PC, with
  **Remote** turned on, and the phone on the same home network (Wi-Fi) as the PC. Turning the PC on, closing its game,
  sleep and shutdown need GameDeck 1.8.0 or newer; changing games and the Media tab need 1.9.0 or newer.

## Download

Go to the [**latest release**](https://github.com/athathin/GameDeck-Android/releases/latest), download `GameDeck.apk` on
your phone and open it. Android asks once whether your browser (or file manager) may install apps: allow it. Google Play
Protect may say it doesn't know the app; choose to install anyway.

**Usage access says "App was denied access"?** Android 13 and newer do this for apps installed from a download. Open
GameDeck's **App info** (GameDeck has a button for it next to "Allow usage access"), tap **⋮** at the top right ›
**Allow restricted settings**, then allow usage access again.

## Updates

Like every Deck app, GameDeck installs the latest release from this page whenever its version differs from yours
(Settings › System › Updates: once a day by itself, or **Check now**). It first checks that the download is really GameDeck,
signed with the same key, then hands it to Android, which may ask you to confirm. After an update, the release notes of
the new version are shown once (you can turn that off there).

## Privacy

GameDeck has no account, no ads and no tracking.

- **Your PC**: only over your home network, encrypted, and only with the PCs you paired by scanning their QR code. Your
  phone's play sessions are sent to them, so their Stats count your phone's play too.
- **Steam's store** (store.steampowered.com): the names of your phone's games are looked up there for cover art, when your
  PC can't provide one.
- **github.com**: to look for updates.

The list of apps on your phone and their usage stay on your phone, and so do your pictures: if you allow access, GameDeck
shows the screenshots taken while you played, and sends none anywhere. Android's cloud backup and phone-to-phone transfer copy
nothing of GameDeck; use its own backup to move your library.

## Bugs and suggestions

Please [open an issue](https://github.com/athathin/GameDeck-Android/issues/new) with your phone's model and Android
version, what you did, and what happened. Please leave out personal information.

## License

[MIT](LICENSE)
