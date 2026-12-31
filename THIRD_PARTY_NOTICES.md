# Third-party notices

Volna is distributed under the GNU General Public License v3.0. It uses the
following open-source components:

## NewPipeExtractor

- Project: https://github.com/TeamNewPipe/NewPipeExtractor
- License: GNU General Public License v3.0 or later
- Used for searching and extracting media stream URLs from YouTube and
  SoundCloud.

## ByeDPI

- Project: https://github.com/hufrea/byedpi
- License: MIT
- Source: `app/src/main/cpp/byedpi/`
- Used as a local SOCKS5 proxy that applies TCP-level DPI evasion. No traffic is
  sent to a remote server.

## ByeDPIAndroid

- Project: https://github.com/dovecoteescapee/ByeDPIAndroid
- License: GNU General Public License v3.0
- The JNI wrapper and part of the Android integration are based on this project.
- Used only for the local proxy mode; the VPN mode and its native tunnel are not
  included.

## ByeByeDPI strategy list

- Project: https://github.com/romanvht/ByeByeDPI
- License: GNU General Public License v3.0
- Several ready-made ciadpi argument combinations are adapted from its public
  proxy-test strategy list.

## zaprett strategies

- Project: https://github.com/CherretGit/zaprett-hosts-repo
- Ready-made ByeDPI strategies for Russian networks (including a YouTube/MTS
  variant) are adapted from this public repository.

## Other libraries

Jetpack Compose, Media3/ExoPlayer, OkHttp, Coil, Kotlin coroutines and AndroidX
are used under their respective Apache 2.0 licenses.

## Winter decoration assets (raster images)

All decorative images are photographs or raster textures under CC0 1.0
Universal, Public Domain Mark 1.0 or public domain, compatible with GPL-3.0.

- `app/src/main/res/drawable-nodpi/winter_frost.webp`
  - Source: "Hoar frost on Korean Fir branches" by Ian Schneider, Wikimedia Commons
  - https://commons.wikimedia.org/wiki/File:Hoar_frost_on_Korean_Fir_branches_(Unsplash).jpg
  - License: CC0 1.0 Universal
  - Changes: cropped, resized, feathered alpha mask.
- `app/src/main/res/drawable-nodpi/snow_crystal.webp`,
  `snow_crystal_soft.webp`
  - Source: "Snowflake" by Alexey Kljatov, Flickr
  - https://www.flickr.com/photos/53601471@N08/51949900240
  - License: Public Domain Mark 1.0 (Openverse)
  - Changes: cropped, converted to a white alpha mask, resized; soft copy blurred.
- `app/src/main/res/drawable-nodpi/snow_drift.webp`
  - Source: ambientCG "Snow 006" (https://ambientcg.com/a/Snow006)
  - License: CC0 1.0 Universal
  - Changes: resized, desaturated, brightened to a cool snow tone.
