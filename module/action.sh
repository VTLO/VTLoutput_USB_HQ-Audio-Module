#!/system/bin/sh
# Magisk "Action" button: run apply-all and show the report.
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
sh "$MODDIR/all.sh" manual
