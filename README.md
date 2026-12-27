# Eutaxia

An Android app that finds the files a phone can do without. It says in plain words what each group is, who made it and what happens if it goes, and holds what you delete for 30 days. No internet, no account, no ads. In English, French and Arabic.

**Page, with the real app to try on a made-up phone:** https://mt24learning.github.io/eutaxia/

![Eutaxia as a planet of blue tiles, with thirty tiles in orbit, one for each day a deleted file is held](site/cover.jpg)

*Eutaxia* (εὐταξία) is Greek for good order.

## Three answers

- **Safe to delete**: old installers, folders of removed apps that hold nothing of yours, temporary files, unfinished downloads, picture previews, files with nothing inside, old reports.
- **Your call**: very large files, old WhatsApp media, exact copies, old downloads and screenshots, recycle bins. Nothing is ticked for you.
- **Keep**: photos, songs, documents, chat backups, files in use, and whatever Eutaxia does not know. No delete button.

What you delete waits for 30 days in a holding folder with its old place written down. One button brings it back.

## Install it

1. On your phone, download [`Eutaxia-1.1.apk`](download/Eutaxia-1.1.apk) and open it.
2. Android asks whether your browser may install apps. Allow it, then tap Install.
3. Open Eutaxia and allow access to files.

Needs Android 8 or later. SHA-256 of the file: `78e319f69fdc1d5511202a99649cbcc3792d30bdeadbda820b783b254fb5db05`

## Why it asks for so much, and what it cannot do

It asks to manage all files, because it lists and moves them, and to see which apps are installed, because it must know which folders belong to removed ones. "Usage access" is optional and only shows the size of each app's own temporary files. The [manifest](app/src/main/AndroidManifest.xml) does not ask for the internet permission, so nothing can leave the phone.

## How it is made

| Part | Where |
| --- | --- |
| The rules: what counts as safe | [`Scan.java`](app/src/main/java/io/github/mt24learning/eutaxia/Scan.java) |
| The 30 days | [`Held.java`](app/src/main/java/io/github/mt24learning/eutaxia/Held.java) |
| Every word it says, in three languages | [`assets/words.js`](app/src/main/assets/words.js) |
| The Greek key of 100 tiles | [`assets/board.js`](app/src/main/assets/board.js) |

`Scan`, `Held` and `Report` are plain Java without Android, so the tests run them on a computer. `demo/` joins the same page to a made-up phone for the website.

## Build it

No Gradle. `build.sh` calls the Android tools one after another: `aapt2`, `javac`, `dx`, `zipalign` and `apksigner`. Give it the paths and your own signing key:

```sh
export ANDROID_JAR=… RES_JAR=… AAPT2=… KEYSTORE=… KEYPASS=…
./build.sh
```

An APK signed with another key cannot update the released one, so remove the released app before you install your own build.

## Test it

`test/flow.py` uses the app as its owner would, with the real scanning code and a phone made of temporary files. It needs a JDK, and Python with Playwright.

```sh
python3 test/flow.py
```

## Licence

The code is under the [MIT License](LICENSE). Alexandria and Handjet are under the [SIL Open Font License](app/src/main/assets/fonts-OFL.txt). The MT24 and Elenkosmos names and logos are © 2026 Mohammed Tahri, all rights reserved.

Made by Mohammed Tahri as part of [MT24 Elenkosmos](https://mt24elenkosmos.github.io/). Questions: mt24learning.support@gmail.com
