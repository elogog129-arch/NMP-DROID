# NMP-DROID

A minimal, mpv-inspired local media player for Android. Pure playback, a
playlist, and keyboard-free gestures — no accounts, no ads, no bloat.

## Features

- **Local playback** of video and audio via [Media3/ExoPlayer](https://github.com/androidx/media)
  (MP4, MKV, WebM, MP3, FLAC, OGG/Opus, and more).
- **Playlist / queue**
  - Add individual files (SAF document picker) or a whole folder (SAF tree, scanned in one tap).
  - Reorder by drag, swipe or button to remove.
  - Loop modes: off / all / one, plus next/previous navigation.
  - The queue persists across app restarts, including the last track and position.
- **Library tab** listing everything MediaStore knows about (videos + audio);
  tap to enqueue, long-press to play immediately.
- **mpv-style gestures** in the player:
  - Double-tap left/right: seek ∓/± 10 s
  - Horizontal drag: scrub (with live OSD preview, committed on release)
  - Vertical drag on the left half: brightness
  - Vertical drag on the right half: volume
  - Long-press: temporary 2× speed boost (reverts on release)
  - Single tap: toggle the control overlay
- **OSD** overlays (mpv-style centered text) for seeks, volume, brightness, speed.
- **Playback speed** cycling (0.25× – 3×) from the control bar.
- **External subtitles**: load `.srt` / `.vtt` / `.ssa` / `.ttml` side-car files
  for the current item from the player.
- **Background playback** through a Media3 `MediaSessionService`, with media
  notification, audio-focus handling, and "become noisy" (unplug → pause).
- Dark, minimal UI. Nothing phones home.

## Building

Requirements: Android Studio (Koala or newer) or a local JDK 17 + Android SDK 34.

```bash
# one-time: generate the Gradle wrapper (the wrapper jar is not checked in)
gradle wrapper --gradle-version 8.9

./gradlew :app:assembleDebug
```

Or simply open the project in Android Studio and press Run.

## Project layout

```
app/src/main/java/com/nmp/droid/
  MainActivity.kt        # library + queue tabs, SAF pickers, permissions
  PlayerActivity.kt      # MediaController wiring, gestures, OSD, speed, subs
  PlaybackService.kt     # MediaSessionService (foreground playback)
  data/MediaEntry.kt     # immutable media descriptor
  data/PlaylistStore.kt  # JSON persistence of the queue + resume position
  media/MediaLibrary.kt  # MediaStore queries
  ui/                    # adapters + gesture-aware PlayerView
```

## License

MIT
