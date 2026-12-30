# Board settings of MAGI-R4; included from vendor/extra/BoardConfigExtra.mk (written by os/build.sh).
# Free space left in system for users to add Google apps from recovery (docs/install-google-apps.md). The stock limit
# is the R4's 6 GiB super partition; the GSI default leaves 64 MiB.
# Personal builds carry Google apps already and keep it small, so flashing stays well inside super.
ifeq ($(MAGIR4_PUBLIC),true)
BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 1610612736
else
BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 268435456
endif

# our boot animation, made by os/build.sh
TARGET_BOOTANIMATION := vendor/magir4/bootanimation.zip
