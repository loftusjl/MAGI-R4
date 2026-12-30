# MAGI-R4

An unofficial Android 16 (LineageOS 23.2) system for the standard HiBy R4 player, with its own audio app, themes, lock
screens and wallpapers. It runs on HiBy's own vendor partition.

**Work in progress. Flashing can brick your player, and there is no warranty.** There are no ready-made downloads here.
Don't flash anything without a full, verified EDL backup of your own R4. The R4 EVA and other models are not supported.

## Source layout
- `vendor/magir4/`: the product, the MAGI-R4 Audio app, settings, permissions, audio policy
- `patches/`: changes to LineageOS; `upstream/`: pinned patches from others
- `tools/`: boot animation, fonts, icon pack, wallpapers, flash zip packer
- `build.sh`: applies the patches and builds the system image

## Building
Not yet possible from a fresh clone alone: `build.sh` expects to sit in an `os/` folder beside a synced LineageOS GSI
tree (`build/lineage23`), a build environment script (`build/lineage23-tools/env.sh`) and the Lawnchair release APK
(`build/apps/`), none of which are here. `MAGIR4_PUBLIC=true` leaves Google's apps and Widevine out.

No Google, HiBy or other proprietary files are included.

## Credits and licences
See `NOTICE` and `licenses/`. Not affiliated with or endorsed by HiBy, LineageOS, Google or the owners of Evangelion.
