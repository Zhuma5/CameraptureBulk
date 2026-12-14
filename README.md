# Camerapture Bulk Import

Camerapture is lovely right up until you want to bring in a folder of screenshots. Then it's one
file, one dialog, one three second cooldown, sixty times.

This is a small client-side Fabric mod that fixes that. Drop a pile of images on it, press Start,
and it hands them to Camerapture in batches with a short breather in between.

![Bulk import running](docs/media/showcase.gif)

## What it does

* Takes a whole folder at once, through the file picker or by dragging files onto the window.
* Checks the images while you're still sorting your inventory, so a broken file gets marked before
  it can stall the run halfway.
* Imports one photo at a time using Camerapture's own uploader. Same paper cost, same size limits,
  same server rules, just without the waiting.
* Pauses between photos and longer between batches, so a 60 photo import looks like a slow trickle
  instead of a burst.
* Stops by itself if you put the camera away, run out of paper, die, or disconnect.
* Remembers where it got to: Stop finishes the photo in the air, Start carries on from the next one.

![The import window](docs/media/import-window.png)

You don't need the camera in your hand to queue things up. Only Start needs it, because Camerapture
takes a paper from you for every shot.

## Settings

Reachable from Mod Menu, from the `...` button in the window, or with `/bulkimport config`.

![Settings screen](docs/media/settings.png)

| Setting | Default | What it does |
| --- | --- | --- |
| Photos per batch | 10 | How many go through before a break. 1, 5, 10, 20 or 32. |
| Pause between batches | 2.5 s | The break itself. Two seconds is the floor. |
| Pause between photos | 0.25 s | A gap after every single photo, so even a batch drips out. |
| When inventory is full | stop | Stop and keep what you have, or keep going and let the pictures hit the floor. |
| Require camera to open | off | Refuses to open the window unless a camera is in your hand. |
| Wait for other menus | on | Waits a tick before opening and backs off if another mod claimed the screen. |
| Camera tooltip hint | on | Adds "Press N for bulk import" to the camera's tooltip. |
| Chat summary | on | Says "all done" in chat when a run ends. |
| Check pictures when added | on | Background image check when files are added. |

Everything lives in `config/camerapturebulk.json` as well.

## Keeping the server happy

The mod never crafts packets. It calls Camerapture's own `tryUploadFile`, so the server's image
size, resolution and permission limits are exactly the ones you'd hit by hand. On top of that:

* one upload is in flight at a time, and the next one starts only after the previous picture has
  been sent;
* at least 100 ms between photos, at least 2 s between batches, at most 32 photos and 8 MB of
  source images per batch;
* the queue is capped at 500 files and 2 GB, source files over 32 MB and images over 50 megapixels
  are refused;
* nothing is sent while the game is paused, and if the server stops acknowledging uploads the run
  stops rather than retrying in a loop.

The worst case the sliders allow is a bit over three photos per second, and it drops as soon as the
client or the server can't keep up.

## When things go wrong

| Situation | What happens |
| --- | --- |
| Camera dropped or swapped away | stops before the next photo |
| Out of paper | stops before the next photo |
| Death | stops right away, the photo already in the air is left to finish |
| Disconnect or world change | stops, queue is kept for next time |
| Inventory full (`stop` mode) | stops before the photo that would have nowhere to go |
| Inventory full (`drop` mode) | keeps going, the server drops the pictures |
| Server goes quiet | photo times out after 10 s, then the run stops |
| Another mod opens a menu on the same key | waits a tick and backs out of the way |

Multiple cameras don't make it faster. Pacing is per session, not per camera: two cameras in your
inventory import exactly as fast as one.

## Installing

1. Fabric Loader and Fabric API for Minecraft 1.21.11.
2. [Camerapture](https://modrinth.com/mod/camerapture) 1.10 or newer.
3. Drop the jar in your `mods` folder.
4. Optionally [Mod Menu](https://modrinth.com/mod/modmenu) for the settings entry.

The default key is `N`. It opens the window anywhere, and `/bulkimport` does the same thing if you
prefer typing.

![Camera tooltip](docs/media/camera-tooltip.png)

## Building

```sh
./gradlew build
```

The jar ends up in `build/libs/`. Loom (the Fabric build plugin) needs Java 25 to run, while the mod
itself is compiled for Java 21. You don't need to install Java 25 by hand: the build asks for it in
`gradle/gradle-daemon-jvm.properties` and fetches a matching JDK if it can't find one.

On macOS or Linux you may need to mark the wrapper executable once (`chmod +x gradlew`). The GitHub
Actions workflow does that for you and uploads the jar as a build artifact.

## Credits

Camerapture is by [chrrrs](https://modrinth.com/user/chrrrs). This is a companion mod, not a fork:
it calls Camerapture's public upload entry point and doesn't patch anything on either side.

Licensed under MIT, see [LICENSE](LICENSE).
