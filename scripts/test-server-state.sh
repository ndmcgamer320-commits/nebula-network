#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TEMP_ROOT="$(mktemp -d)"
REMOTE="$TEMP_ROOT/remote.git"
WORK="$TEMP_ROOT/work"
RUNNER_TEMP_DIR="$TEMP_ROOT/runner-temp"
mkdir -p "$WORK" "$RUNNER_TEMP_DIR"
trap 'rm -rf "$TEMP_ROOT"' EXIT

git init --bare "$REMOTE" >/dev/null
git init -b main "$WORK" >/dev/null
git -C "$WORK" config user.name "Nebula test"
git -C "$WORK" config user.email "nebula-test@example.invalid"
git -C "$WORK" remote add origin "$REMOTE"

mkdir -p "$WORK/world/region" "$WORK/world/playerdata" \
         "$WORK/world/stats" "$WORK/world/advancements" \
         "$WORK/plugins/NebulaCore" "$WORK/plugins/AuthMe" \
         "$WORK/plugins/VitaminMCP" "$WORK/logs"
printf 'world fixture\n' > "$WORK/world/level.dat"
printf 'region fixture\n' > "$WORK/world/region/r.0.0.mca"
printf 'inventory fixture\n' > "$WORK/world/playerdata/test-uuid.dat"
printf '{"playtime":123}\n' > "$WORK/world/stats/test-uuid.json"
printf '{"advancements":[]}\n' > "$WORK/world/advancements/test-uuid.json"
printf 'plugin settings fixture\n' > "$WORK/plugins/NebulaCore/settings.yml"
printf 'password hash fixture\n' > "$WORK/plugins/AuthMe/authme.db"
printf 'auth config fixture\n' > "$WORK/plugins/AuthMe/config.yml"
printf 'fake-private-token\n' > "$WORK/plugins/VitaminMCP/config.yml"
printf 'player ip fixture\n' > "$WORK/banned-ips.json"
printf 'player uuid fixture\n' > "$WORK/banned-players.json"
printf 'ops fixture\n' > "$WORK/ops.json"
printf 'paper fixture\n' > "$WORK/paper.jar"
printf 'private log fixture\n' > "$WORK/logs/latest.log"

(
  cd "$WORK"
  export RUNNER_TEMP="$RUNNER_TEMP_DIR"
  export GITHUB_RUN_ID="state-test"
  export GITHUB_REPOSITORY="local/nebula-test"
  export NEBULA_BACKUP_REMOTE="$REMOTE"
  bash "$ROOT/scripts/server-state.sh" baseline
  bash "$ROOT/scripts/server-state.sh" backup
)

# The first snapshot must not contain credentials, IP-ban data or logs.
if [ -e "$WORK/plugins/AuthMe" ] || [ -e "$WORK/plugins/VitaminMCP" ] || \
   [ -e "$WORK/banned-ips.json" ] || [ -e "$WORK/logs" ]; then
  echo "Sensitive test files were not removed before the cache/backup save."
  exit 1
fi

# Simulate a new runner with an empty local server state.
rm -rf "$WORK/world" "$WORK/plugins"
rm -f "$WORK/paper.jar" "$WORK/ops.json" "$WORK/banned-players.json"

(
  cd "$WORK"
  export RUNNER_TEMP="$RUNNER_TEMP_DIR"
  export GITHUB_RUN_ID="state-test-restore"
  export GITHUB_REPOSITORY="local/nebula-test"
  export NEBULA_BACKUP_REMOTE="$REMOTE"
  bash "$ROOT/scripts/server-state.sh" restore
)

test -s "$WORK/world/level.dat"
test -s "$WORK/world/region/r.0.0.mca"
test -s "$WORK/world/playerdata/test-uuid.dat"
test -s "$WORK/world/stats/test-uuid.json"
test -s "$WORK/world/advancements/test-uuid.json"
test -s "$WORK/plugins/NebulaCore/settings.yml"
test -s "$WORK/paper.jar"
test -s "$WORK/ops.json"
test -s "$WORK/banned-players.json"
test ! -e "$WORK/plugins/AuthMe"
test ! -e "$WORK/plugins/VitaminMCP"
test ! -e "$WORK/banned-ips.json"
test ! -e "$WORK/logs"

echo "PASS: snapshot publish, checksum verification, world/player/plugin restore, and sensitive-file exclusion."
