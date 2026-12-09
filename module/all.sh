#!/system/bin/sh
# apply-all: resampler -> audioserver restart -> analog gain to maximum -> impedance report.
# usage: all.sh [manual|boot|plug|off]
case "$0" in */*) MODDIR="${0%/*}" ;; *) MODDIR=. ;; esac
MODE="${1:-manual}"
. "$MODDIR/lib.sh"
ASOUND="${ASOUND:-/proc/asound}"
TOOL="${VTLO_TOOL:-$MODDIR/bin/vtlo-alsactl}"
REPORT="$BASE/report.txt"
: > "$REPORT"

restart_audioserver() {
  killall audioserver 2>/dev/null || pkill -x audioserver 2>/dev/null
  i=0; while [ $i -lt 10 ]; do sleep 1; i=$((i+1)); [ -n "$(pidof audioserver 2>/dev/null)" ] && break; done
  sleep 2
}

start_watcher() { sh "$MODDIR/watch.sh" start; }

# ---------------------------------------------------------------- off
if [ "$MODE" = off ]; then
  say "== Apply all: OFF =="
  rm -f "$BASE/enabled"
  sh "$MODDIR/watch.sh" stop
  say "[1] persistence disabled (no re-apply at boot or re-plug)"
  for kv in $PROPS; do resetprop --delete "${kv%%=*}" 2>/dev/null && say "  [-] ${kv%%=*} removed"; done
  restart_audioserver; say "[2] audioserver restarted: system resampler defaults are back"
  if [ -f "$BASE/gain_prev" ]; then
    while read -r n id vals; do
      [ -n "$vals" ] && "$TOOL" set "$n" "$id" $(echo "$vals" | tr ',' ' ') >/dev/null 2>&1 && say "  [-] card $n control $id restored to $vals"
    done < "$BASE/gain_prev"
    rm -f "$BASE/gain_prev"
    say "[3] DAC analog levels put back to what they were before the first apply"
  fi
  say "done."; exit 0
fi

say "== Apply all ($MODE) $(date '+%F %T') =="
echo 1 > "$BASE/enabled"

# ---------------------------------------------------------------- 1 resampler
say "[1] Resampler: best profile (stopband 194 dB, half-length 520, quality 7)"
apply_props

# ---------------------------------------------------------------- 2 audioserver
if [ "$MODE" = manual ] || [ "$CHANGED" = 1 ]; then
  say "[2] Restarting audioserver so the resampler properties are loaded"
  restart_audioserver
  say "  audioserver running: $( [ -n "$(pidof audioserver 2>/dev/null)" ] && echo yes || echo 'not seen (system will respawn it)')"
else
  say "[2] audioserver restart not needed (properties were already active)"
fi

# ---------------------------------------------------------------- 3 USB DAC + gains
say "[3] USB DAC analog gain"
i=0; CARDS="$(usb_cards)"
while [ -z "$CARDS" ] && [ $i -lt 12 ]; do sleep 1; i=$((i+1)); CARDS="$(usb_cards)"; done
if [ -z "$CARDS" ]; then
  say "  no USB audio card found - plug the DAC in; the watcher will apply the levels as soon as it appears."
else
  for n in $CARDS; do
    c="$ASOUND/card$n"
    cname="$(cat "$c/id" 2>/dev/null)"; vidpid="$(cat "$c/usbid" 2>/dev/null)"
    full="$(sed -n "s/^ *$n \[[^]]*\]: *//p" "$ASOUND/cards" 2>/dev/null | head -1)"
    say "  card $n [$cname] usb $vidpid  $full"
    [ -x "$TOOL" ] || chmod 755 "$TOOL" 2>/dev/null
    LISTING="$("$TOOL" list "$n" 2>&1)"
    CTL="$(echo "$LISTING" | awk -F'\t' '
      NF < 10 { next }
      $3 ~ /(Capture|Mic|Input|Line In)/ { next }
      { db = ($9 == "" ? "-" : $9 "/" $10); cur = ($11 == "" ? "-" : $11) }
      $4 == "int" && $3 !~ /Switch/ && $3 ~ /(Playback Volume|Master|Headphone|Speaker|PCM)/ { print $1 "\t" $5 "\t" $7 "\t" db "\t" cur "\t" $3 }
      $4 == "bool" && $3 ~ /Playback Switch$/ { print $1 "\t" $5 "\t1\t-\t" cur "\t" $3 }')"
    if [ -z "$CTL" ]; then
      say "  no playback volume control exposed by this DAC's driver (or access denied): hardware gain cannot be changed."
      echo "$LISTING" | head -3 | while read -r l; do say "    tool: $l"; done
    else
      echo "$CTL" | while IFS="$(printf '\t')" read -r id cnt val db cur name; do
        grep -q "^$n $id " "$BASE/gain_prev" 2>/dev/null || { [ "$cur" != "-" ] && echo "$n $id $cur" >> "$BASE/gain_prev"; }
        v=""; k=0; while [ $k -lt "$cnt" ]; do v="$v $val"; k=$((k+1)); done
        if "$TOOL" set "$n" "$id" $v >/dev/null 2>&1; then
          now="$("$TOOL" get "$n" "$id" 2>/dev/null)"
          [ "$db" = "-" ] && dbtxt="" || dbtxt=" (range $db cB)"
          say "  [+] $name -> max $val$dbtxt, reads back: ${now:-?}"
        else
          say "  [!] $name: set refused (SELinux or driver)"
        fi
      done
    fi

    say "  WARNING: analog levels are forced to maximum - keep the Android volume low before putting headphones on."
    # ------------------------------------------------------------ 4 impedance
    say "[4] Output impedance (card $n)"
    case "$vidpid" in
      05ac:110a) ZO=1.0; BASIS="Apple USB-C adapter: reviewers measure 0.3-1.0 ohm (1.0 used, worst case)" ;;
      *)         ZO=1.0; BASIS="not published by the DAC or Android: typical USB-C dongle value assumed" ;;
    esac
    say "  DAC source impedance Zo = $ZO ohm ($BASIS)"
    say "  Headphone impedance cannot be read over USB (Android exposes none): results for common loads:"
    awk -v zo="$ZO" 'BEGIN { split("16 32 64 150 300 600", L, " ");
      for (i = 1; i <= 6; i++) { z = L[i]; loss = 20 * log(z / (z + zo)) / log(10); df = z / zo;
        v = (df >= 8 ? "good" : (df >= 4 ? "caution" : "poor"));
        printf("    %4d ohm: level %.2f dB, damping factor %.0f -> %s\n", z, loss, df, v) } }' | while read -r l; do say "    $l"; done
  done
fi

# ---------------------------------------------------------------- 5 persistence
say "[5] Persistence"
sh "$MODDIR/watch.sh" start && say "  watcher running: re-applies on every USB DAC plug and if the properties drift"
[ -f /data/adb/modules/vtlo_usb_audio_hq/post-fs-data.sh ] && say "  module installed: re-applied at every boot" || say "  module not active yet: reboot once after flashing for boot-time persistence"
say "done."
exit 0
