# MAGI-R4 for the standard HiBy R4: MisterZtr's vanilla ext4 GSI target plus our layer.
$(call inherit-product, device/phh/treble/lineage_arm64_bvN4.mk)

PRODUCT_NAME := lineage_magir4
PRODUCT_BRAND := MAGI-R4
PRODUCT_MANUFACTURER := HiBy
PRODUCT_MODEL := HiBy R4

PRODUCT_PACKAGES += \
    Magir4Audio \
    magir4-uacd \
    magi-default-permissions.xml \
    magi-sysconfig.xml \
    magi-mix.sh \
    magi-policy.sh \
    MagiBarLargeAndroid \
    MagiBarLargeSystemui \
    MagiBarXlAndroid \
    MagiBarXlSystemui \
    magi_audio_policy_configuration.xml \
    magi_audio_policy_volumes_link \
    magi_default_volume_tables_link \
    magi_r_submix_audio_policy_configuration_link

PRODUCT_PACKAGES += Lawnchair Magir4Lawnchair

# personal builds only: os/build.sh adds these files (tools/widevine.py)
$(call inherit-product-if-exists, vendor/magir4/widevine/widevine.mk)

# Google apps (MindTheGapps), without its setup wizard, Google app, TalkBack and other large extras. Public builds
# (MAGIR4_PUBLIC=true) ship without them: docs/install-google-apps.md.
ifneq ($(MAGIR4_PUBLIC),true)
PRODUCT_SOONG_NAMESPACES += vendor/gapps/arm64 vendor/gapps/common vendor/gapps/overlay
PRODUCT_PACKAGES += \
    GmsCore \
    Phonesky \
    GoogleServicesFramework \
    GooglePartnerSetup \
    GoogleFeedback \
    PrebuiltExchange3Google \
    GoogleCalendarSyncAdapter \
    GoogleContactsSyncAdapter \
    GmsOverlay \
    GmsSettingsOverlay \
    GmsSettingsProviderOverlay \
    com.google.android.dialer.support \
    com.google.android.dialer.support.xml \
    d2d_cable_migration_feature.xml \
    default-permissions-google.xml \
    default-permissions-mtg.xml \
    gapps.rc \
    gms_fsverity_cert.der \
    google-hiddenapi-package-allowlist.xml \
    google.xml \
    privapp-permissions-google-product.xml \
    privapp-permissions-google-system-ext.xml \
    privapp-permissions-mtg.xml \
    sysconfig-mtg.xml
endif

SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/magir4/sepolicy

# our own keys (os/keys, never committed); platform and the others are taken from the same folder
PRODUCT_DEFAULT_DEV_CERTIFICATE := vendor/magir4-keys/releasekey
# the security policy takes Bluetooth's key from here; without it Android refuses to start the Bluetooth app
PRODUCT_MAINLINE_BLUETOOTH_SEPOLICY_DEV_CERTIFICATES := vendor/magir4-keys

PRODUCT_PRODUCT_PROPERTIES += \
    ro.sf.lcd_density=288
PRODUCT_SYSTEM_EXT_PROPERTIES += ro.magir4.version=3.0.0-dev

# the Android 14 build's starting settings
# product, not device overlays: those end up in /vendor, which stays HiBy's
PRODUCT_PACKAGE_OVERLAYS += vendor/magir4/overlay
# no notification or alarm sound: the R4 has no speaker (os/patches/vendor_lineage.patch makes LineageOS's optional)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.config.notification_sound= \
    ro.config.alarm_alert=

# test19's look: Inter as the system font (the Mincho family is there for M4RT33), 16 dp card corners
PRODUCT_PACKAGES += Magir4FontInter Magir4CornersAndroid Magir4CornersSystemUI
PRODUCT_COPY_FILES += vendor/magir4/fonts/MagiSegments.ttf:$(TARGET_COPY_OUT_PRODUCT)/fonts/MagiSegments.ttf
PRODUCT_COPY_FILES += $(foreach f,Inter-Regular.ttf Inter-SemiBold.ttf Inter-Bold.ttf Inter-ExtraBold.ttf \
    ShipporiMinchoB1-ExtraBold.ttf,vendor/magir4/fonts/$(f):$(TARGET_COPY_OUT_PRODUCT)/fonts/$(f))
PRODUCT_COPY_FILES += $(foreach f,OFL-Inter.txt OFL-ShipporiMinchoB1.txt, \
    vendor/magir4/fonts/$(f):$(TARGET_COPY_OUT_PRODUCT)/etc/magir4/$(f))

# off-mode charging pictures (tools/brand/make_brand.py; build.sh puts the animation file beside them)
PRODUCT_COPY_FILES += $(foreach f,magir4_scale magir4_error magir4_font, \
    vendor/magir4/charger/$(f).png:$(TARGET_COPY_OUT_PRODUCT)/etc/res/images/charger/$(f).png)

# gesture navigation, as test19; and the name Settings shows under About
PRODUCT_PRODUCT_PROPERTIES += ro.boot.vendor.overlay.theme=com.android.internal.systemui.navbar.gestural
# each partition has its own copy, and product's wins
PRODUCT_SYSTEM_PROPERTIES += ro.build.display.id=MAGI-R4-3.0.0-dev
PRODUCT_PRODUCT_PROPERTIES += ro.build.display.id=MAGI-R4-3.0.0-dev
