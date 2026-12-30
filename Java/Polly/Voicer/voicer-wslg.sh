#!/usr/bin/env bash
# Launch Voicer on Fedora WSLg with ALSA routed to WSLg PulseAudio.
set -euo pipefail

if (( $# > 1 )); then
    printf 'Usage: bash %s [path-to-voicer.jar]\n' "$0" >&2
    exit 2
fi

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
voicer_jar=${1:-"$script_dir/target/voicer-1.0.0.jar"}
voicer_pulse_socket=/mnt/wslg/PulseServer

if [[ ! -f "$voicer_jar" || ! -r "$voicer_jar" ]]; then
    printf 'Cannot read Voicer JAR: %s\n' "$voicer_jar" >&2
    printf 'Build with mvn clean package or pass the path to the JAR.\n' >&2
    exit 1
fi

if [[ ! -S "$voicer_pulse_socket" ]]; then
    printf 'WSLg PulseAudio socket unavailable: %s\n' "$voicer_pulse_socket" >&2
    exit 1
fi

voicer_alsa_config=$(mktemp "${TMPDIR:-/tmp}/voicer-alsa.XXXXXX")
trap 'rm -f -- "$voicer_alsa_config"' EXIT

cat > "$voicer_alsa_config" <<'ALSA'
pcm.!default {
    type pulse
}
ALSA

ALSA_CONFIG_PATH="$voicer_alsa_config" \
PULSE_SERVER="unix:$voicer_pulse_socket" \
    java -jar "$voicer_jar"
