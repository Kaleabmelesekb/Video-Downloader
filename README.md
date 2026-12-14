# Vidgrab

A video and music downloader for Android, in the spirit of Vidmate: paste a link, share one from another app, or browse
a site inside the app and tap **Download**. It works with YouTube, Facebook, Instagram, TikTok, X, Vimeo, SoundCloud,
Dailymotion, Twitch, Reddit and about a thousand other sites through the [yt-dlp](https://github.com/yt-dlp/yt-dlp) engine
(via [youtubedl-android](https://github.com/JunkFood02/youtubedl-android)), with ffmpeg for joining video and sound and
making MP3.

- Pick a video quality (up to the best the link has) or an audio format (MP3 320/192/128, M4A, Opus, or the original sound)
- Playlists: choose which items to download
- Queue with pause, resume, cancel and retry; up to 3 at a time; Wi-Fi only option
- Saved to `Movies/Vidgrab` and `Music/Vidgrab`, so the gallery and music apps see them
- The engine updates itself daily, and on demand in Settings

Download only what you have the right to keep. Copy-protected (DRM) streams are not supported and are not circumvented.

The build runs in GitHub Actions; every push produces a debug APK. The app is signed with the debug key kept in
`app/debug.keystore`, so new builds install over old ones.
