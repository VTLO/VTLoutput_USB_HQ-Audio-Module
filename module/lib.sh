#!/system/bin/sh
# Shared helpers. Properties only - nothing on /system or /vendor is modified.
BASE="${VTLO_BASE:-/data/adb/vtlo_usbaudio}"
LOG="$BASE/log.txt"
mkdir -p "$BASE" 2>/dev/null
[ -f "$LOG" ] && [ "$(wc -c < "$LOG" 2>/dev/null || echo 0)" -gt 40000 ] && : > "$LOG"
# Best resampler Android offers: PSD stopband 194 dB, half-length 520, dynamic sinc quality 7, on every sink >= 44.1 kHz.
PROPS="ro.audio.resampler.psd.enable_at_samplerate=44100 ro.audio.resampler.psd.stopband=194 ro.audio.resampler.psd.halflength=520 ro.audio.resampler.psd.tbwcheat=98 af.resampler.quality=7"
say() { echo "$*"; [ -n "$REPORT" ] && echo "$*" >> "$REPORT"; echo "$(date '+%F %T') $*" >> "$LOG"; }
enabled() { [ "$(cat "$BASE/enabled" 2>/dev/null)" = 1 ]; }
# apply_props -> sets CHANGED=1 when at least one property had to be changed
apply_props() {
  CHANGED=0
  for kv in $PROPS; do
    k="${kv%%=*}"; v="${kv#*=}"
    cur="$(getprop "$k")"
    if [ "$cur" = "$v" ]; then say "  [=] $k already $v"
    elif resetprop -n "$k" "$v" 2>>"$LOG"; then say "  [+] $k = $v (was ${cur:-unset})"; CHANGED=1
    else say "  [!] FAILED to set $k"; fi
  done
}
usb_cards() { for c in "${ASOUND:-/proc/asound}"/card[0-9]*; do [ -f "$c/usbid" ] && echo "${c##*card}"; done; }
