#!/system/bin/sh
# MAGI-R4: write one side of the DAC volume. Run by init on sys.magi.dac_l / _r. usage: magi-mix.sh Left|Right 0..100
exec /system/bin/tinymix -D 0 "Plat $1 Playback Volume" "$2"
