#!/system/bin/sh
# After boot: deferred app install, then "apply all" if it was activated.
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
. "$MODDIR/lib.sh"
i=0
until [ "$(getprop sys.boot_completed)" = 1 ] || [ "$i" -ge 60 ]; do sleep 5; i=$((i+1)); done
APP="$MODDIR/app/VTLoutput_HQ.apk"
if [ -f "$APP" ] && { [ -f "$BASE/pending_app_install" ] || ! pm path fr.vtlo.usbaudiohq >/dev/null 2>&1; }; then
  if [ -f "$BASE/pending_app_install" ] || [ ! -f "$BASE/app_install_tried" ]; then
    : > "$BASE/app_install_tried"
    if sh "$MODDIR/install-app.sh" "$APP" >> "$LOG" 2>&1; then rm -f "$BASE/pending_app_install"; echo "$(date '+%F %T') app installed" >> "$LOG"; fi
  fi
fi
enabled || { echo "$(date '+%F %T') boot: apply-all not activated, nothing done" >> "$LOG"; exit 0; }
sleep 5
sh "$MODDIR/all.sh" boot >/dev/null 2>&1
