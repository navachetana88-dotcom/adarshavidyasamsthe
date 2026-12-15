#!/usr/bin/env bash
set -euo pipefail

: "${ADARSHA_IMPORT_DB_HOST:?Set ADARSHA_IMPORT_DB_HOST}"
: "${ADARSHA_IMPORT_DB_NAME:?Set ADARSHA_IMPORT_DB_NAME}"
: "${ADARSHA_IMPORT_DB_USER:?Set ADARSHA_IMPORT_DB_USER}"
: "${ADARSHA_IMPORT_DUMP_DIR:?Set ADARSHA_IMPORT_DUMP_DIR to a private dump directory}"

port="${ADARSHA_IMPORT_DB_PORT:-3306}"
if [[ ! "$port" =~ ^[0-9]+$ ]]; then
  echo "ADARSHA_IMPORT_DB_PORT must be a number." >&2
  exit 1
fi

if ! command -v mysql >/dev/null 2>&1; then
  echo "The MySQL command-line client is required." >&2
  exit 1
fi

if [[ ! -d "$ADARSHA_IMPORT_DUMP_DIR" ]]; then
  echo "Dump directory not found: $ADARSHA_IMPORT_DUMP_DIR" >&2
  exit 1
fi
dump_dir="$(cd -- "$ADARSHA_IMPORT_DUMP_DIR" && pwd)"
dump_files=(
  adarsha_vidya_institutions.sql
  adarsha_vidya_admin_users.sql
  adarsha_vidya_achievements.sql
  adarsha_vidya_admission_enquiries.sql
  adarsha_vidya_announcements.sql
  adarsha_vidya_campus_gallery.sql
  adarsha_vidya_activities_gallery.sql
  adarsha_vidya_contact_settings.sql
  adarsha_vidya_gallery.sql
  adarsha_vidya_management_profiles.sql
  adarsha_vidya_site_settings.sql
)

for file in "${dump_files[@]}"; do
  if [[ ! -f "$dump_dir/$file" ]]; then
    echo "Required dump file not found: $dump_dir/$file" >&2
    exit 1
  fi
done

mysql_cmd=(
  mysql
  --protocol=TCP
  "--host=$ADARSHA_IMPORT_DB_HOST"
  "--port=$port"
  "--user=$ADARSHA_IMPORT_DB_USER"
  --password
)

table_count="$("${mysql_cmd[@]}" --database="$ADARSHA_IMPORT_DB_NAME" \
  --batch --skip-column-names \
  --execute="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE();")"
if [[ "$table_count" != "0" ]]; then
  echo "Refusing to import: target database contains $table_count table(s). Use a new, empty database." >&2
  exit 1
fi

dump_paths=()
for file in "${dump_files[@]}"; do
  dump_paths+=("$dump_dir/$file")
done

cat "${dump_paths[@]}" | "${mysql_cmd[@]}" "$ADARSHA_IMPORT_DB_NAME"
echo "Application tables imported successfully."
