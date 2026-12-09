SKIPUNZIP=0
api="${API:-$(getprop ro.build.version.sdk)}"
ui_print "- USB Audio HQ (VTLO) v2.0"
[ "$api" -ge 31 ] 2>/dev/null || abort "! Android 12+ required (the resampler tuning needs it)"
mkdir -p /data/adb/vtlo_usbaudio
set_perm_recursive "$MODPATH" 0 0 0755 0644
for f in all.sh lib.sh watch.sh post-fs-data.sh service.sh action.sh uninstall.sh bin/vtlo-alsactl system/bin/usbaudio-status system/bin/usbaudio-apply; do
  set_perm "$MODPATH/$f" 0 0 0755
done
ui_print "- Nothing is changed until you switch 'Apply all' on in the VTLoutput_HQ app"
ui_print "  (or press this module's Action button in Magisk)."
