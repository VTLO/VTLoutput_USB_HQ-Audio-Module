#!/system/bin/sh
# watch.sh start|stop|loop - tiny background loop (no app, no notification).
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
. "$MODDIR/lib.sh"
ASOUND="${ASOUND:-/proc/asound}"
PID="$BASE/watch.pid"
case "$1" in
  stop) [ -f "$PID" ] && kill "$(cat "$PID")" 2>/dev/null; rm -f "$PID"; exit 0 ;;
  start)
    if [ -f "$PID" ] && kill -0 "$(cat "$PID")" 2>/dev/null; then exit 0; fi
    if command -v setsid >/dev/null 2>&1; then setsid nohup sh "$MODDIR/watch.sh" loop >/dev/null 2>&1 &
    else nohup sh "$MODDIR/watch.sh" loop >/dev/null 2>&1 & fi
    sleep 1; exit 0 ;;
  loop) ;;
  *) exit 1 ;;
esac
echo $$ > "$PID"
last="$(usb_cards | tr '\n' ' ')"; n=0
while enabled; do
  sleep "${VTLO_POLL:-4}"
  sig="$(usb_cards | tr '\n' ' ')"
  if [ "$sig" != "$last" ]; then
    last="$sig"
    if [ -n "$sig" ]; then
      echo "$(date '+%F %T') watcher: USB DAC plugged ($sig)" >> "$LOG"
      sleep 3
      sh "$MODDIR/all.sh" plug >/dev/null 2>&1
    fi
  fi
  n=$((n+1))
  if [ $((n % 15)) -eq 0 ]; then
    for kv in $PROPS; do [ "$(getprop "${kv%%=*}")" = "${kv#*=}" ] || { sh "$MODDIR/all.sh" plug >/dev/null 2>&1; break; }; done
  fi
done
rm -f "$PID"
