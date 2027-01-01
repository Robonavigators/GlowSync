#!/usr/bin/env bash
# Sample only GlowSync's process on a user-selected, already-authorized TV.
# No settings changes, root, network discovery, frames, or automatic upload.
set -euo pipefail
if [[ $# -lt 2 || $# -gt 4 ]]; then
  echo "Usage: $0 ADB_SERIAL LABEL [DURATION_SECONDS=1800] [INTERVAL_SECONDS=10]" >&2
  exit 2
fi
serial="$1"; label="$2"; duration="${3:-1800}"; interval="${4:-10}"
[[ "$label" =~ ^[A-Za-z0-9_-]+$ && "$duration" =~ ^[0-9]+$ && "$interval" =~ ^[0-9]+$ ]] || exit 2
(( duration>=10 && duration<=7200 && interval>=2 && interval<=duration )) || exit 2
pkg=com.robonavigators.glowsync
adb_cmd=(adb -s "$serial")
[[ "$("${adb_cmd[@]}" get-state)" == device ]] || exit 1
out="glowsync-bench-$label-$(date +%Y%m%d-%H%M%S)"
mkdir "$out"
{
  echo "label=$label"
  printf "model="; "${adb_cmd[@]}" shell getprop ro.product.model | tr -d '\r'
  printf "api="; "${adb_cmd[@]}" shell getprop ro.build.version.sdk | tr -d '\r'
  printf "abi="; "${adb_cmd[@]}" shell getprop ro.product.cpu.abi | tr -d '\r'
  "${adb_cmd[@]}" shell wm size
  "${adb_cmd[@]}" shell dumpsys package "$pkg" | grep -E 'version(Code|Name)=' || true
} > "$out/environment.txt"
printf 'Time (UTC),app PID,CPU line,PSS line\n' > "$out/samples.csv"
start=$(date +%s)
while (( $(date +%s)-start < duration )); do
  pid=$("${adb_cmd[@]}" shell pidof "$pkg" | tr -d '\r' || true)
  if [[ -n "$pid" ]]; then
    cpu=$("${adb_cmd[@]}" shell dumpsys cpuinfo | grep -F "/$pkg:" | head -1 | tr -d '\r' || true)
    pss=$("${adb_cmd[@]}" shell dumpsys meminfo "$pkg" | grep -E 'TOTAL PSS:|^[[:space:]]+TOTAL[[:space:]]+' | head -1 | tr -d '\r' || true)
  else cpu=unavailable; pss=unavailable; pid=not-running
  fi
  printf '%s,"%s","%s","%s"\n' "$(date -u +%FT%TZ)" "$pid" "${cpu:-unavailable}" "${pss:-unavailable}" >> "$out/samples.csv"
  sleep "$interval"
done
echo "Saved local measurements to $out. Review before sharing. CPU window is Android dumpsys cpuinfo's own interval, not instantaneous."
