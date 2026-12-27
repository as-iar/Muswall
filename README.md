# Muswall

An Android live wallpaper that shows the album art of whatever you're listening to. It installs as "Music Wallpaper".

<img src="screenshots/lock-screen.png" alt="Lock screen showing the cover of the song that is playing" width="230"> <img src="screenshots/lock-screen-2.png" alt="Lock screen with a different song" width="230"> <img src="screenshots/home-screen.png" alt="Home screen with the same cover behind the icons" width="230">

The lock screen with two different songs, and the home screen.

When a song plays, the cover appears on your home screen, lock screen or both, with its colours glowing above and below. When the music stops, it can go back to a picture you choose.

You can set how soft the glow is, pick which screens it runs on, and choose the picture for when nothing is playing.

## Install

Needs Android 9 or later, and JDK 17 to build.

```sh
./gradlew installRelease   # phone connected with USB debugging on
```

Open the app, turn on notification access, then set it as your live wallpaper. If it stops updating after a while, turn off battery optimisation for it.

It uses notification access because that's how Android lets an app see what's playing. Nothing leaves the phone.
