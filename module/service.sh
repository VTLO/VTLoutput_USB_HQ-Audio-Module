#!/system/bin/sh
# After boot: if "apply all" is active, run it (gains need the DAC) and start the watcher.
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
. "$MODDIR/lib.sh"
i=0
until [ "$(getprop sys.boot_completed)" = 1 ] || [ "$i" -ge 60 ]; do sleep 5; i=$((i+1)); done
enabled || { echo "$(date '+%F %T') boot: apply-all not activated, nothing done" >> "$LOG"; exit 0; }
sleep 5
sh "$MODDIR/all.sh" boot >/dev/null 2>&1
