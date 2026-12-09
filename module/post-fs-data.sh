#!/system/bin/sh
# Runs before audioserver starts: if "apply all" was activated, the properties are in place from the first sound.
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
. "$MODDIR/lib.sh"
enabled && apply_props >/dev/null
exit 0
