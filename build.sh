#!/bin/bash
# Build MAGI-R4's system image from the synced tree in build/lineage23.
#   os/build.sh prepare   apply MisterZtr's and our patches, copy our layer, make our keys (once per fresh tree)
#   os/build.sh image     compile; output: build/lineage23/out/target/product/generic_arm64/system.img
set -e
OS=$(cd "$(dirname "$0")" && pwd); ROOT=$OS/..; T=$ROOT/build/lineage23
. "$ROOT/build/lineage23-tools/env.sh"; cd "$T"
# our layer, fresh each time: tools/wallpapers.py edits the copy
layer() {
  rm -rf vendor/magir4; mkdir -p vendor/magir4; cp -r "$OS/vendor/magir4/." vendor/magir4/
  # read straight after the device's BoardConfig, while partition sizes can still be changed
  mkdir -p vendor/extra; echo 'include vendor/magir4/BoardConfigMagi.mk' > vendor/extra/BoardConfigExtra.mk
  python3 -I "$OS/tools/wallpapers.py" "$OS/wallpapers" vendor/magir4/app
  brand=$(mktemp -d); python3 -I "$OS/tools/brand/make_brand.py" "$brand"
  cp "$brand/bootanimation.zip" vendor/magir4/; cp -r "$brand/charger" vendor/magir4/charger
  cp "$brand/charger/animation.txt" vendor/lineage/charger/animation.txt; rm -rf "$brand"
  # LineageOS's font list, with test19's two families
  python3 -I "$OS/tools/fonts.py" packages/overlays/Lineage/fonts/etc/fonts_customization.xml
  # LineageOS's rule copies the prebuilt animation without listing it as an input: drop the old copy, or it stays
  rm -rf out/soong/.intermediates/vendor/lineage/bootanimation
  # the icon pack MAGI-R4 Themes fills on the device (IconPacks.java), and the signer it uses there
  pack=$(mktemp -d); python3 -I "$OS/tools/iconpack/build_template.py" "$pack/src"
  sdk=${ANDROID_SDK:-$HOME/Android/Sdk}; aapt2=$sdk/build-tools/36.0.0/aapt2
  "$aapt2" compile --dir "$pack/src/res" -o "$pack/res.zip"
  "$aapt2" link -I "$sdk/platforms/android-36/android.jar" --manifest "$pack/src/AndroidManifest.xml" \
    -A "$pack/src/assets" --min-sdk-version 29 --target-sdk-version 29 -o vendor/magir4/app/assets/iconpack.apk "$pack/res.zip"
  rm -rf "$pack"
  mkdir -p vendor/magir4/app/src/com/android; cp -r tools/apksig/src/main/java/com/android/apksig vendor/magir4/app/src/com/android/
  rm -rf vendor/magir4/app/src/com/android/apksig/kms/aws vendor/magir4/app/src/com/android/apksig/kms/gcp
  mkdir -p vendor/magir4/apps; cp "$ROOT/build/apps/Lawnchair.16.0.0.Beta.1.0.apk" vendor/magir4/apps/Lawnchair.apk
  # Widevine, from Google's firmware if it has been downloaded (docs/drm-playback.md); never in public builds
  donor=$ROOT/build/widevine/dl/sargo.zip
  if [ -f "$donor" ] && [ "${MAGIR4_PUBLIC:-}" != true ]; then
    python3 -I "$OS/tools/widevine.py" "$donor" prebuilts/vndk/v30/arm64/arch-arm64-armv8-a/shared/vndk-core/libcrypto.so \
      vendor/magir4/widevine
  fi
}
case "$1" in
  prepare)
    bash LineageOS_gsi/patches/apply-patches.sh . 2>&1 | tee "$OS/apply.log"
    ! grep "FAILED APPLYING" "$OS/apply.log"
    for p in frameworks/av:frameworks_av frameworks/av:frameworks_av_mastervol frameworks/base:frameworks_base \
             system/media:system_media system/vold:system_vold \
             packages/wallpapers/LivePicker:packages_wallpapers_LivePicker \
             lineage-sdk:lineage-sdk vendor/lineage:vendor_lineage packages/modules/Bluetooth:packages_modules_Bluetooth \
             device/phh/treble:device_phh_treble \
             packages/apps/SetupWizard:packages_apps_SetupWizard packages/apps/Glimpse:packages_apps_Glimpse; do
      git -C "${p%:*}" apply --3way "$OS/patches/${p#*:}.patch"
    done
    mkdir -p vendor/magir4 vendor/magir4-keys "$OS/keys"
    cp -r "$OS/vendor/magir4/." vendor/magir4/
    for k in releasekey platform shared media networkstack sdk_sandbox bluetooth nfc; do
      [ -f "$OS/keys/$k.pk8" ] || (cd "$OS/keys" && echo | "$T/development/tools/make_key" $k '/CN=MAGI-R4' || true)
      cp "$OS/keys/$k.pk8" "$OS/keys/$k.x509.pem" vendor/magir4-keys/
    done
    cp "$OS/keys/releasekey.pk8" vendor/magir4-keys/testkey.pk8; cp "$OS/keys/releasekey.x509.pem" vendor/magir4-keys/testkey.x509.pem
    (cd device/phh/treble && bash generate.sh lineage) ;;
  image)
    layer
    # TrebleDroid's settings app is compiled outside Android's build; signed here with our platform key, not theirs
    if [ ! -f treble_app/TrebleApp.apk ]; then
      (cd treble_app && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ANDROID_HOME="$T/treble_app/sdk" \
        GRADLE_USER_HOME="$ROOT/build/lineage23-tools/gradle" ./gradlew --no-daemon -q assembleRelease)
      "${ANDROID_SDK:-$HOME/Android/Sdk}"/build-tools/36.0.0/apksigner sign --key "$OS/keys/platform.pk8" \
        --cert "$OS/keys/platform.x509.pem" --out treble_app/TrebleApp.apk \
        treble_app/app/build/outputs/apk/release/app-release-unsigned.apk
    fi
    export USE_CCACHE=1 CCACHE_EXEC=/usr/bin/ccache; ccache -M 50G >/dev/null
    set +e; source build/envsetup.sh >/dev/null; set -e
    breakfast lineage_magir4-bp4a-userdebug
    m systemimage -j"$(nproc)" ;;
  app)   # just MAGI-R4 Audio, to update a running trial with adb install -r
    layer
    export USE_CCACHE=1 CCACHE_EXEC=/usr/bin/ccache
    set +e; source build/envsetup.sh >/dev/null; set -e
    breakfast lineage_magir4-bp4a-userdebug
    m Magir4Audio -j"$(nproc)" ;;
  *) echo "usage: build.sh prepare|image|app"; exit 1 ;;
esac
