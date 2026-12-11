Native YouTube Music playback and offline downloads on Android, linked playlists, a redesigned BitChord-inspired player, multi-select, playlist search and sorting, plus crossfade and UI refinements.

## YouTube Music and offline downloads
- **Sign-in and native playback:** sign in to YouTube Music directly on your phone (keeping the native Android WebView user agent) and play your playlists without copying audio from your computer. Local copies are used when available, and the queue, favorites, and playlists also keep online tracks. Importing the computer session by code remains available, and the QR scanner stays in Settings.
- **Direct offline downloads:** download YouTube Music songs and playlists (public via link or private when signed in), saving audio and cover art inside BookOS in 1 MB chunks with range and size verification before saving.
- **Downloads screen:** visible queue with progress, percentage, size, pause with partial file recovery, individual cancellation, queue resume, and retry for failed items. The service keeps running in the background and skips songs that are already downloaded.
- **Linked playlists:** link local playlists to a YouTube Music playlist from its menu to sync and download new tracks while avoiding duplicates by title and artist, keeping manually added songs, and showing the last sync date and count of added tracks. Unlinking keeps your songs.

## Player, playlists, and UI
- **Redesigned player:** layout inspired by BitChord and adapted to Material 3, with subtler artwork corners, compact primary controls without heavy backgrounds, direct *Add to playlist* action, thin progress bar, swipe-up queue (dragging rows using their actual height), and confirmation snackbars visible in full screen. The compact mini player shows when audio is preparing.
- **Home and navigation:** Home shows recent albums and songs with a compact header and filters and stats in the menu; song lists give long titles more room and highlight the current track even when paused, and song menus put *Add to playlist* and *Favorite* first. Tabs switch with a 150 ms crossfade.
- **Multi-select and Undo:** long-press a song to select multiple tracks and add them to a playlist, add to queue, or download them together (or remove them in bulk). Removing songs from a playlist or removing, reordering, or clearing pending queue tracks supports Undo without affecting newly added items.
- **Search, sorting, and quick actions:** search by title or artist and sort by title, artist, duration, recently added, or original order in both local and YouTube Music playlists without changing the saved order. *Add to playlist* supports multi-selection from the player, song menu, or playlist header; tap or long-press artwork and album/playlist covers for quick actions.

## Audio, cache, and license
- **Crossfade and syncing:** crossfade prepares the incoming track before switching players and keeps the outgoing track on its original decoder to prevent cuts and stutters; audio copying uses up to two concurrent connections with a separate status for cover art and lyrics updates.
- **Image cache:** up to 32 MB on-disk cache shared across thumbnails, notifications, and the player, also using downloaded artwork for offline background colors.
- **License:** Android is distributed under GPL-3.0-or-later and includes NewPipeExtractor; the license of the rest of the project is unchanged, and the corresponding source code accompanies each Android release.
