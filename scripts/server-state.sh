#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$PWD"
STATE_BRANCH="server-backup"
BASELINE_FILE="$RUNNER_TEMP/nebula-world-baseline.tsv"
REPORT_FILE="$RUNNER_TEMP/nebula-state-report.txt"
RESTORE_DIR="$RUNNER_TEMP/nebula-state-restore"
ARCHIVE="$RUNNER_TEMP/nebula-state.tar.gz"

world_dirs() {
  find . -mindepth 2 -maxdepth 2 -type f -name level.dat -printf '%h\n' \
    | sed 's#^\./##' | LC_ALL=C sort -u
}

count_mca() {
  local dir="$1" sub="$2"
  if [ -d "$dir/$sub" ]; then
    find "$dir/$sub" -maxdepth 1 -type f -name '*.mca' | wc -l | tr -d ' '
  else
    printf '0'
  fi
}

count_playerdata() {
  local dir="$1"
  if [ -d "$dir/playerdata" ]; then
    find "$dir/playerdata" -maxdepth 1 -type f -name '*.dat' | wc -l | tr -d ' '
  else
    printf '0'
  fi
}

remove_unshareable_files() {
  # AuthMe's database is persisted separately in an encrypted AES-256 archive.
  # Never delete it here: doing so would erase every player's registration.
  # VitaminMCP writes a private authentication token into config.yml.
  rm -rf plugins/VitaminMCP plugins/vitaminmcp
  rm -f banned-ips.json
  rm -rf logs crash-reports
  rm -f server-console.log playit.log
  find plugins -type f \( -name '*.log' -o -name '*.log.*' \) -delete 2>/dev/null || true
}

write_authme_passphrase_file() {
  if [ -z "${AUTHME_BACKUP_KEY:-}" ]; then
    echo "::error::AUTHME_BACKUP_KEY is missing. AuthMe data cannot be securely preserved."
    return 1
  fi
  if ! command -v gpg >/dev/null 2>&1; then
    echo "::error::GPG is required to encrypt/decrypt the AuthMe backup."
    return 1
  fi
  local passfile="$RUNNER_TEMP/nebula-authme-passphrase"
  (umask 077; printf '%s' "$AUTHME_BACKUP_KEY" > "$passfile")
  chmod 600 "$passfile"
  printf '%s' "$passfile"
}

encrypt_authme_backup() {
  local output="$1"
  if [ ! -d "plugins/AuthMe" ] || [ ! -s "plugins/AuthMe/authme.db" ]; then
    echo "::error::AuthMe's login database is missing; refusing to publish an incomplete snapshot."
    return 1
  fi
  local passfile temp_archive
  passfile="$(write_authme_passphrase_file)" || return 1
  temp_archive="$RUNNER_TEMP/nebula-authme-plain.tar.gz"
  rm -f "$temp_archive" "$output"
  tar -czf "$temp_archive" plugins/AuthMe
  gpg --batch --yes --quiet --pinentry-mode loopback \
    --passphrase-file "$passfile" --symmetric --cipher-algo AES256 \
    --output "$output" "$temp_archive"
  rm -f "$passfile" "$temp_archive"
  test -s "$output"
  echo "AuthMe database and configuration encrypted for private persistence."
}

decrypt_authme_backup() {
  local encrypted="$1" cached_dir="$2"
  local passfile plain_archive archive_paths
  if [ -s "$encrypted" ]; then
    passfile="$(write_authme_passphrase_file)" || return 1
    plain_archive="$RUNNER_TEMP/nebula-authme-restored.tar.gz"
    archive_paths="$RUNNER_TEMP/nebula-authme-restored-paths.txt"
    rm -f "$plain_archive" "$archive_paths"
    if ! gpg --batch --yes --quiet --pinentry-mode loopback \
        --passphrase-file "$passfile" --decrypt --output "$plain_archive" "$encrypted"; then
      rm -f "$passfile" "$plain_archive"
      echo "::error::AuthMe encrypted backup could not be decrypted. Refusing to start with a new empty password database."
      return 1
    fi
    tar -tzf "$plain_archive" > "$archive_paths"
    if ! grep -Eq '^plugins/AuthMe/' "$archive_paths" \
       || grep -Eq '(^/|(^|/)\.\.(/|$))' "$archive_paths" \
       || grep -Ev '^plugins/AuthMe(/|$)' "$archive_paths" | grep -q .; then
      rm -f "$passfile" "$plain_archive" "$archive_paths"
      echo "::error::The encrypted AuthMe archive contains unexpected paths. Refusing to restore it."
      return 1
    fi
    rm -rf plugins/AuthMe plugins/authme
    tar -xzf "$plain_archive" -C "$ROOT"
    rm -f "$passfile" "$plain_archive" "$archive_paths"
    if [ ! -s plugins/AuthMe/authme.db ]; then
      echo "::error::The restored AuthMe database is missing. Refusing to start with empty registrations."
      return 1
    fi
    echo "Restored encrypted AuthMe database and configuration."
  elif [ -d "$cached_dir" ]; then
    mkdir -p plugins
    rm -rf plugins/AuthMe plugins/authme
    cp -a "$cached_dir" plugins/AuthMe
    if [ ! -s plugins/AuthMe/authme.db ]; then
      echo "::error::Cached AuthMe data is incomplete. Refusing to start with an empty password database."
      return 1
    fi
    echo "::warning::Restored AuthMe from the local cache; the repository snapshot had no encrypted AuthMe archive."
  else
    echo "::warning::No previous AuthMe database exists in the snapshot or cache. First-time registrations will be encrypted at the next clean shutdown."
  fi
}

make_baseline() {
  : > "$BASELINE_FILE"
  local dir regions players bytes
  while IFS= read -r dir; do
    regions="$(count_mca "$dir" region)"
    players="$(count_playerdata "$dir")"
    bytes="$(du -sb "$dir" 2>/dev/null | cut -f1)"
    printf '%s\t%s\t%s\t%s\n' "$dir" "$regions" "$players" "${bytes:-0}" >> "$BASELINE_FILE"
  done < <(world_dirs)
  echo "World baseline recorded at $BASELINE_FILE"
  if [ -s "$BASELINE_FILE" ]; then
    cat "$BASELINE_FILE"
  else
    echo "No existing world was present before startup; this is allowed for a first run."
  fi
}

restore_snapshot() {
  local rc
  set +e
  git ls-remote --exit-code --heads origin "refs/heads/$STATE_BRANCH" >/dev/null 2>&1
  rc=$?
  set -e
  if [ "$rc" -eq 2 ]; then
    echo "No repository snapshot branch exists yet; keeping the Actions cache/first-run files."
    remove_unshareable_files
    return 0
  elif [ "$rc" -ne 0 ]; then
    echo "::error::Could not check the server-backup branch (git exit $rc). Refusing to start with an uncertain restore."
    exit "$rc"
  fi

  echo "Fetching the latest verified public snapshot from $STATE_BRANCH..."
  git fetch --no-tags --depth=1 origin "+refs/heads/$STATE_BRANCH:refs/remotes/origin/$STATE_BRANCH"

  rm -rf "$RESTORE_DIR"
  mkdir -p "$RESTORE_DIR"
  git archive "refs/remotes/origin/$STATE_BRANCH" | tar -xf - -C "$RESTORE_DIR"

  local snapshot_dir="$RESTORE_DIR/server-snapshot"
  local manifest="$snapshot_dir/manifest.txt"
  if [ ! -s "$manifest" ] || [ ! -s "$snapshot_dir/world-paths.txt" ]; then
    echo "::error::The repository snapshot is incomplete; refusing to overwrite the restored cache."
    exit 1
  fi

  # The dedicated lobby is a required part of every usable Nebula snapshot.
  # Run #64 published only three vanilla worlds after its cache path changed;
  # ignore that incomplete snapshot and keep the restored Actions cache intact.
  if ! grep -Fxq "lobby" "$snapshot_dir/world-paths.txt"; then
    if [ -s "lobby/level.dat" ]; then
      echo "::warning::Snapshot does not contain the lobby. Keeping the previously restored lobby, worlds, plugin settings and rank data."
      remove_unshareable_files
      return 0
    fi
    echo "::error::Snapshot does not contain the lobby and no cached lobby is available. Refusing to start with a regenerated world."
    exit 1
  fi

  local part_files=()
  mapfile -t part_files < <(find "$snapshot_dir" -maxdepth 1 -type f -name 'state.tar.gz.part-*' -print | LC_ALL=C sort)
  if [ "${#part_files[@]}" -eq 0 ]; then
    echo "::error::No snapshot archive parts were found."
    exit 1
  fi
  cat "$snapshot_dir"/state.tar.gz.part-* > "$ARCHIVE"

  local expected actual
  expected="$(awk -F= '$1=="archive_sha256" {print $2; exit}' "$manifest")"
  actual="$(sha256sum "$ARCHIVE" | awk '{print $1}')"
  if [ -z "$expected" ] || [ "$actual" != "$expected" ]; then
    echo "::error::Snapshot checksum validation failed. The previous cache has not been trusted."
    exit 1
  fi
  tar -tzf "$ARCHIVE" > "$RESTORE_DIR/archive-paths.txt"

  # Reject unsafe archive paths before extracting a public backup.
  if grep -Eq '(^/|(^|/)\.\.(/|$))' "$RESTORE_DIR/archive-paths.txt"; then
    echo "::error::Snapshot contains an unsafe archive path."
    exit 1
  fi

  # Validate every manifest entry before deleting any restored cache data.
  local dir
  while IFS= read -r dir; do
    [ -n "$dir" ] || continue
    if ! grep -Fxq "$dir/level.dat" "$RESTORE_DIR/archive-paths.txt"; then
      echo "::error::Snapshot manifest lists $dir but its level.dat is absent from the archive. Preserving the restored cache."
      exit 1
    fi
  done < "$snapshot_dir/world-paths.txt"
  if ! grep -Eq '^plugins/' "$RESTORE_DIR/archive-paths.txt"; then
    echo "::error::Snapshot archive has no plugins directory. Preserving the restored cache."
    exit 1
  fi
  if ! grep -Fxq "paper.jar" "$RESTORE_DIR/archive-paths.txt"; then
    echo "::error::Snapshot archive has no Paper server JAR. Preserving the restored cache."
    exit 1
  fi

  # Preserve AuthMe from a previous cache while replacing the public plugin snapshot.
  local authme_cache_dir="$RESTORE_DIR/authme-cache"
  rm -rf "$authme_cache_dir"
  if [ -d plugins/AuthMe ]; then
    mkdir -p "$authme_cache_dir"
    cp -a plugins/AuthMe "$authme_cache_dir/AuthMe"
  fi

  # Replace only worlds explicitly included in this verified snapshot.
  # Cached extra/custom worlds omitted from the manifest are left untouched.
  while IFS= read -r dir; do
    [ -n "$dir" ] && rm -rf -- "$dir"
  done < "$snapshot_dir/world-paths.txt"
  rm -rf plugins
  # Keep cached ops.json if an older snapshot omitted it; a valid new snapshot overwrites it.
  rm -f paper.jar usercache.json whitelist.json banned-players.json banned-ips.json

  tar -xzf "$ARCHIVE" -C "$ROOT"

  # Restore AuthMe separately from its encrypted snapshot file.
  decrypt_authme_backup "$snapshot_dir/authme-data.tar.gpg" "$authme_cache_dir/AuthMe"

  # Re-check the restored world list against the snapshot manifest.
  while IFS= read -r dir; do
    [ -n "$dir" ] || continue
    if [ ! -s "$dir/level.dat" ]; then
      echo "::error::Restored world is missing its level.dat: $dir"
      exit 1
    fi
  done < "$snapshot_dir/world-paths.txt"

  remove_unshareable_files
  echo "Latest repository snapshot restored and checksum-verified."
}

backup_snapshot() {
  if [ ! -f "$BASELINE_FILE" ]; then
    echo "::error::World baseline is missing; refusing to publish an unchecked snapshot."
    exit 1
  fi

  # Clean sensitive files before the Actions cache post-job save as well.
  remove_unshareable_files

  local dir before_regions before_players before_bytes now_regions now_players now_bytes
  while IFS="$(printf '\t')" read -r dir before_regions before_players before_bytes; do
    [ -n "$dir" ] || continue
    if [ ! -s "$dir/level.dat" ]; then
      echo "::error::A world present before startup is missing after shutdown: $dir"
      echo "::error::The previous good repository snapshot will be kept."
      exit 1
    fi
    now_regions="$(count_mca "$dir" region)"
    now_players="$(count_playerdata "$dir")"
    now_bytes="$(du -sb "$dir" 2>/dev/null | cut -f1)"
    if [ "$now_regions" -lt "$before_regions" ]; then
      echo "::error::Region files decreased in $dir ($before_regions -> $now_regions). Snapshot rejected to avoid replacing a good backup with a reset world."
      exit 1
    fi
    if [ "$now_players" -lt "$before_players" ]; then
      echo "::error::Player data files decreased in $dir ($before_players -> $now_players). Snapshot rejected."
      exit 1
    fi
    echo "Verified $dir: regions=$now_regions playerdata=$now_players bytes=${now_bytes:-0}"
  done < "$BASELINE_FILE"

  local world_dirs_now=()
  mapfile -t world_dirs_now < <(world_dirs)
  if [ "${#world_dirs_now[@]}" -eq 0 ]; then
    echo "::error::No world containing level.dat was found after shutdown. Snapshot rejected."
    exit 1
  fi
  if ! printf '%s\n' "${world_dirs_now[@]}" | grep -Fxq "lobby"; then
    echo "::error::The persistent lobby world is missing. Snapshot rejected; the previous good snapshot will be preserved."
    exit 1
  fi
  if [ ! -d plugins ]; then
    echo "::error::plugins/ is missing after shutdown. Snapshot rejected."
    exit 1
  fi
  if [ ! -s paper.jar ]; then
    echo "::error::paper.jar is missing after shutdown. Snapshot rejected."
    exit 1
  fi

  if [ ! -s ops.json ]; then
    echo "::error::ops.json is missing after shutdown. Refusing to publish a snapshot that could remove operator access."
    exit 1
  fi
  python3 - ops.json <<'PY'
import json, sys
with open(sys.argv[1], encoding="utf-8") as handle:
    operators = json.load(handle)
if not isinstance(operators, list):
    raise SystemExit("ops.json must contain a JSON array.")
for operator in operators:
    if not isinstance(operator, dict) or not operator.get("uuid") or not operator.get("name"):
        raise SystemExit("ops.json contains an invalid operator record.")
PY

  rm -f "$ARCHIVE"
  local archive_paths=("${world_dirs_now[@]}" plugins paper.jar ops.json)
  for dir in usercache.json whitelist.json banned-players.json; do
    [ -e "$dir" ] && archive_paths+=("$dir")
  done

  tar -czf "$ARCHIVE" \
    --exclude='plugins/AuthMe' --exclude='plugins/AuthMe/**' \
    --exclude='plugins/authme' --exclude='plugins/authme/**' \
    --exclude='plugins/VitaminMCP' --exclude='plugins/VitaminMCP/**' \
    --exclude='plugins/vitaminmcp' --exclude='plugins/vitaminmcp/**' \
    --exclude='banned-ips.json' --exclude='*/banned-ips.json' \
    --exclude='logs' --exclude='logs/**' --exclude='*/logs' --exclude='*/logs/**' \
    --exclude='crash-reports' --exclude='crash-reports/**' \
    --exclude='*.log' --exclude='*.pid' --exclude='server.stdin' \
    -- "${archive_paths[@]}"

  tar -tzf "$ARCHIVE" > "$RUNNER_TEMP/nebula-archive-paths.txt"
  if ! grep -Fxq "ops.json" "$RUNNER_TEMP/nebula-archive-paths.txt"; then
    echo "::error::ops.json was not added to the snapshot archive. Snapshot rejected."
    exit 1
  fi
  if grep -Eiq '(^|/)(AuthMe|authme|VitaminMCP|vitaminmcp|banned-ips\.json|logs|crash-reports)(/|$)|(^|/)(server-console\.log|playit\.log)$' "$RUNNER_TEMP/nebula-archive-paths.txt"; then
    echo "::error::A private authentication, IP-ban, or log path entered the snapshot. Snapshot rejected."
    exit 1
  fi

  local archive_bytes
  archive_bytes="$(stat -c '%s' "$ARCHIVE")"
  # Keep the compressed archive below the practical single-push limit.
  # Individual Git blobs are split to 90 MiB, below GitHub's 100 MiB file limit.
  if [ "$archive_bytes" -gt 1500000000 ]; then
    echo "::error::Snapshot is $archive_bytes bytes. Public branch backup limit is 1,500,000,000 compressed bytes; the previous snapshot is preserved and the Actions cache will still attempt its save."
    exit 1
  fi

  local part_dir="$RUNNER_TEMP/nebula-state-parts"
  local backup_repo="$RUNNER_TEMP/nebula-backup-git"
  rm -rf "$part_dir" "$backup_repo"
  mkdir -p "$part_dir"
  split -b 90m -d -a 4 "$ARCHIVE" "$part_dir/state.tar.gz.part-"

  local archive_sha
  archive_sha="$(sha256sum "$ARCHIVE" | awk '{print $1}')"
  mkdir -p "$backup_repo/server-snapshot"
  cp "$part_dir"/state.tar.gz.part-* "$backup_repo/server-snapshot/"
  printf '%s\n' "${world_dirs_now[@]}" > "$backup_repo/server-snapshot/world-paths.txt"
  encrypt_authme_backup "$backup_repo/server-snapshot/authme-data.tar.gpg"
  {
    printf 'created_utc=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    printf 'run_id=%s\n' "$GITHUB_RUN_ID"
    printf 'archive_bytes=%s\n' "$archive_bytes"
    printf 'archive_sha256=%s\n' "$archive_sha"
    printf 'world_count=%s\n' "${#world_dirs_now[@]}"
    printf 'authme_data=encrypted\n'
    printf 'ip_ban_list=excluded\n'
    printf 'logs_and_tunnel_output=excluded\n'
  } > "$backup_repo/server-snapshot/manifest.txt"

  {
    echo "Nebula Network snapshot: SUCCESS"
    echo "Created UTC: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "Compressed archive bytes: $archive_bytes"
    echo "SHA-256: $archive_sha"
    echo "World folders:"
    for dir in "${world_dirs_now[@]}"; do
      printf ' - %s: %s files, %s bytes, %s region files, %s playerdata files\n' \
        "$dir" \
        "$(find "$dir" -type f | wc -l | tr -d ' ')" \
        "$(du -sb "$dir" | cut -f1)" \
        "$(count_mca "$dir" region)" \
        "$(count_playerdata "$dir")"
    done
    echo "Plugin data: $(find plugins -type f | wc -l | tr -d ' ') files"
    echo "UUID/inventory/location/stat data is included."
    echo "AuthMe database/config: AES-256 encrypted in server-snapshot/authme-data.tar.gpg."
    echo "IP-ban list, logs and tunnel output are excluded."
  } > "$REPORT_FILE"

  git -C "$backup_repo" init -b "$STATE_BRANCH"
  git -C "$backup_repo" config user.name "github-actions[bot]"
  git -C "$backup_repo" config user.email "41898282+github-actions[bot]@users.noreply.github.com"
  git -C "$backup_repo" add server-snapshot
  git -C "$backup_repo" commit -m "Save Nebula server snapshot run $GITHUB_RUN_ID"
  local remote_url="${NEBULA_BACKUP_REMOTE:-https://github.com/$GITHUB_REPOSITORY.git}"
  git -C "$backup_repo" remote add origin "$remote_url"
  if [ -n "${NEBULA_BACKUP_REMOTE:-}" ]; then
    # Local bare remotes are used by the validation test only.
    git -C "$backup_repo" push --force origin "HEAD:refs/heads/$STATE_BRANCH"
  else
    if [ -z "$GITHUB_TOKEN" ]; then
      echo "::error::GITHUB_TOKEN is missing; cannot publish the public snapshot."
      exit 1
    fi
    local auth_header
    auth_header="$(printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 -w0)"
    git -C "$backup_repo" \
      -c "http.https://github.com/.extraheader=AUTHORIZATION: basic $auth_header" \
      push --force origin "HEAD:refs/heads/$STATE_BRANCH"
  fi

  echo "Verified snapshot pushed to public branch $STATE_BRANCH."
  cat "$REPORT_FILE"
}

case "${1:-}" in
  restore) restore_snapshot ;;
  baseline) make_baseline ;;
  backup) backup_snapshot ;;
  *)
    echo "Usage: bash scripts/server-state.sh {restore|baseline|backup}"
    exit 2
    ;;
esac
