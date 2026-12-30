#!/bin/sh
# Make a DSU *trial* copy of the built image that already trusts this computer's adb key (no Allow tap).
# Never flash the result. Out: build/gsi16/magir4-trial.img.gz
set -eu
R=$(cd "$(dirname "$0")/.." && pwd); S=$R/build/lineage23/out/target/product/generic_arm64/system.img
W=$R/build/gsi16; T=$W/magir4-trial.img; C=$(mktemp); mkdir -p "$W"; cp --sparse=always "$S" "$T"
cat > "$C" <<CMD
mkdir /system/product/etc/security
sif /system/product/etc/security mode 040755
ea_set /system/product/etc/security security.selinux u:object_r:system_file:s0
cd /system/product/etc/security
write $HOME/.android/adbkey.pub adb_keys
sif adb_keys mode 0100644
ea_set adb_keys security.selinux u:object_r:adb_keys_file:s0
CMD
debugfs -w -f "$C" "$T" >/dev/null 2>&1; rm "$C"
debugfs -R "cat /system/product/etc/security/adb_keys" "$T" 2>/dev/null | cmp - "$HOME/.android/adbkey.pub"
e2fsck -fn "$T" >/dev/null
gzip -9f "$T"; stat -c %s "$S"
