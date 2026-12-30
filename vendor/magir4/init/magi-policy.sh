#!/system/bin/sh
# MAGI-R4: write the audio policy audioserver reads first (see system_media.patch), from our built-in one:
# persist.magi.out_rate = the only rate of the music output, so HiBy's HAL runs the DAC at it;
# persist.magi.bit_perfect = 0 removes the bit-perfect output. Run by init; a change restarts audioserver.
src=${MAGI_POLICY_SRC:-/system_ext/etc/magi}
dir=${MAGI_POLICY_DIR:-/data/misc/magi_audio}
rate=$(getprop persist.magi.out_rate)
case "$rate" in 44100|48000|88200|96000|176400|192000|352800|384000) ;; *) rate=96000 ;; esac
edit="/name=\"deep_buffer\"/,/<\/mixPort>/s/samplingRates=\"[^\"]*\"/samplingRates=\"$rate\"/"
[ "$(getprop persist.magi.bit_perfect)" = "0" ] &&
    edit="$edit;/<mixPort name=\"bit_perfect\"/,/<\/mixPort>/d;s/,bit_perfect,/,/g"
sed "$edit" $src/audio_policy_configuration.xml > $dir/new.xml || exit 1
grep -q "samplingRates=\"$rate\"" $dir/new.xml || { rm -f $dir/new.xml; exit 1; }
for f in audio_policy_volumes default_volume_tables r_submix_audio_policy_configuration; do
    [ -L $dir/$f.xml ] || ln -s /vendor/etc/$f.xml $dir/$f.xml
done
if cmp -s $dir/new.xml $dir/audio_policy_configuration.xml; then rm $dir/new.xml; exit 0; fi
chmod 644 $dir/new.xml
mv $dir/new.xml $dir/audio_policy_configuration.xml
[ "$(getprop init.svc.audioserver)" = "running" ] && setprop sys.magi.policy "$rate-$(getprop persist.magi.bit_perfect)-$$"
exit 0
