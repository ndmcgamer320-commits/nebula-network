#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TEMP_ROOT="$(mktemp -d)"
REMOTE="$TEMP_ROOT/remote.git"
WORK="$TEMP_ROOT/work"
RUNNER_TEMP_DIR="$TEMP_ROOT/runner-temp"
mkdir -p "$WORK" "$RUNNER_TEMP_DIR"
export AUTHME_BACKUP_KEY="test-only-nebula-authme-passphrase-32chars"
trap 'rm -rf "$TEMP_ROOT"' EXIT

git init --bare "$REMOTE" >/dev/null
git init -b main "$WORK" >/dev/null
git -C "$WORK" config user.name "Nebula test"
git -C "$WORK" config user.email "nebula-test@example.invalid"
git -C "$WORK" remote add origin "$REMOTE"

mkdir -p "$WORK/world/region" "$WORK/world/playerdata" \
         "$WORK/world/stats" "$WORK/world/advancements" \
         "$WORK/lobby/region" "$WORK/plugins/NebulaCore" "$WORK/plugins/AuthMe" \
         "$WORK/plugins/VitaminMCP" "$WORK/logs"
printf 'world fixture\n' > "$WORK/world/level.dat"
printf 'lobby fixture\n' > "$WORK/lobby/level.dat"
printf 'lobby region fixture\n' > "$WORK/lobby/region/r.0.0.mca"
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
printf '[{"uuid":"00000000-0000-0000-0000-000000000001","name":"NebulaTest","level":4,"bypassesPlayerLimit":true}]\n' > "$WORK/ops.json"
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
if [ -e "$WORK/plugins/VitaminMCP" ] || \
   [ -e "$WORK/banned-ips.json" ] || [ -e "$WORK/logs" ]; then
  echo "Sensitive test files were not removed before the cache/backup save."
  exit 1
fi

# Simulate a new runner with an empty local server state.
rm -rf "$WORK/world" "$WORK/lobby" "$WORK/plugins"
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
test -s "$WORK/lobby/level.dat"
test -s "$WORK/lobby/region/r.0.0.mca"
test -s "$WORK/world/region/r.0.0.mca"
test -s "$WORK/world/playerdata/test-uuid.dat"
test -s "$WORK/world/stats/test-uuid.json"
test -s "$WORK/world/advancements/test-uuid.json"
test -s "$WORK/plugins/NebulaCore/settings.yml"
test -s "$WORK/plugins/AuthMe/authme.db"
grep -Fxq 'password hash fixture' "$WORK/plugins/AuthMe/authme.db"
if git --git-dir="$REMOTE" ls-tree -r --name-only refs/heads/server-backup | grep -Eq '(^|/)plugins/AuthMe/'; then
  echo "AuthMe plaintext files were committed to the public snapshot."
  exit 1
fi
git --git-dir="$REMOTE" show refs/heads/server-backup:server-snapshot/authme-data.tar.gpg > "$TEMP_ROOT/authme-data.tar.gpg"
test -s "$TEMP_ROOT/authme-data.tar.gpg"
test -s "$WORK/paper.jar"
test -s "$WORK/ops.json"
python3 -m json.tool "$WORK/ops.json" >/dev/null
grep -q 'NebulaTest' "$WORK/ops.json"
test -s "$WORK/banned-players.json"
test -s "$WORK/plugins/AuthMe/authme.db"
test ! -e "$WORK/plugins/VitaminMCP"
test ! -e "$WORK/banned-ips.json"
test ! -e "$WORK/logs"

# Simulate the incomplete run #64 snapshot: remove "lobby" from the manifest
# while leaving the cache populated. Restore must ignore it, not erase the cache.
TAMPER="$TEMP_ROOT/tamper"
git clone --quiet --branch server-backup "$REMOTE" "$TAMPER"
git -C "$TAMPER" config user.name "Nebula test"
git -C "$TAMPER" config user.email "nebula-test@example.invalid"
sed -i '/^lobby$/d' "$TAMPER/server-snapshot/world-paths.txt"
git -C "$TAMPER" add server-snapshot/world-paths.txt
git -C "$TAMPER" commit -m "Test incomplete snapshot without lobby" >/dev/null
git -C "$TAMPER" push --quiet --force origin server-backup

printf 'cached lobby must survive\n' > "$WORK/lobby/level.dat"
printf 'cached rank settings must survive\n' > "$WORK/plugins/NebulaCore/settings.yml"
(
  cd "$WORK"
  export RUNNER_TEMP="$RUNNER_TEMP_DIR"
  export GITHUB_RUN_ID="state-test-incomplete-restore"
  export GITHUB_REPOSITORY="local/nebula-test"
  export NEBULA_BACKUP_REMOTE="$REMOTE"
  bash "$ROOT/scripts/server-state.sh" restore
)
grep -Fxq 'cached lobby must survive' "$WORK/lobby/level.dat"
grep -Fxq 'cached rank settings must survive' "$WORK/plugins/NebulaCore/settings.yml"
test -s "$WORK/plugins/AuthMe/authme.db"
grep -Fxq 'password hash fixture' "$WORK/plugins/AuthMe/authme.db"
test -s "$WORK/world/playerdata/test-uuid.dat"
test -s "$WORK/ops.json"
grep -q 'NebulaTest' "$WORK/ops.json"
test -s "$WORK/plugins/AuthMe/authme.db"
test ! -e "$WORK/plugins/VitaminMCP"
echo "PASS: incomplete lobby snapshot was ignored and cached lobby/rank/world data was preserved."

echo "PASS: encrypted AuthMe restore, public plaintext exclusion, snapshot checksum and world/player/plugin restore."
