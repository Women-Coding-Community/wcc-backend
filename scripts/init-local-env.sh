#!/usr/bin/env bash
# --------------------------------------------------------------------------
# WCC backend seeding script for the local QA / full-application Docker stack.
#
# Seeds, in order:
#   1. the MENTORS CMS page (without it GET /api/cms/v1/mentorship/mentors
#      returns 404)
#   2. the MENTORSHIP_FAQ CMS page (without it
#      GET /api/cms/v1/mentorship/faq returns 404)
#   3. the TIMELINE_LONG_TERM CMS page (without it
#      GET /api/cms/v1/mentorship/long-term-timeline returns 404)
#   4. the About Us CMS pages (scripts/seed-about-pages.sh)
#   5. the mentorship cycle scenario (scripts/seed-cycles.sh)
#   6. mentors from seed-data/mentor-*.json (registered, then accepted as admin)
#   7. a Google Drive profile picture for the dedicated QA mentor when running
#      with Google Drive storage
#   8. members from seed-data/member-*.json
#   9. the QA login accounts listed in seed-data/qa-accounts.json: roles are
#      assigned via the API and the password is set to QA_PASSWORD (the only
#      thing the API cannot do, so it is one SQL UPDATE with an argon2 hash)
#   10. mentees from seed-data/mentee-*.json, if any, with applications to the
#      mentors (none are shipped at the moment)
#   11. feedback entries from seed-data/feedback-*.json (creating and approving
#      items marked approve: true)
#
# Only admin@wcc.dev pre-exists — the backend bootstraps it from
# `app.seed.users` in application.yml — and the script logs in as that account
# to create everything else. Every other QA account is an ordinary member or
# mentor created here; see seed-data/qa-accounts.json for the list.
#
# Idempotent: re-running it on a seeded database is a no-op (409 "already
# exists" responses are treated as success), so it is safe to run after every
# `up` and again whenever the cycle scenario changes.
#
# Runs from the host (defaults below) or inside the `seed` service of
# docker/docker-compose.qa.yml (env overrides). Needs bash, curl, jq, psql and
# argon2 (`brew install argon2` / `apk add argon2`).
#
# Usage:
#   ./scripts/init-local-env.sh
#   CYCLE_SCENARIO=ad-hoc ./scripts/init-local-env.sh
#
# Configuration (env):
#   API_BASE        default http://localhost:8080/api
#   API_KEY         default local (security.api.key in application.yml)
#   ADMIN_EMAIL     default admin@wcc.dev   (bootstrapped by the backend)
#   ADMIN_PASSWORD  default wcc-admin
#   QA_PASSWORD     default wcc-admin — password given to every qa-accounts.json entry
#   CYCLE_SCENARIO  long-term (default) | ad-hoc | both | none
#   DATA_DIR        default scripts/seed-data
#   INIT_DATA_DIR   default src/main/resources/init-data
#   PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE  see scripts/seed-cycles.sh
# --------------------------------------------------------------------------
set -euo pipefail
shopt -s nullglob  # a seed-data group with no files is simply skipped

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

API_BASE="${API_BASE:-http://localhost:8080/api}"
API_KEY="${API_KEY:-local}"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@wcc.dev}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-wcc-admin}"
QA_PASSWORD="${QA_PASSWORD:-wcc-admin}"
CYCLE_SCENARIO="${CYCLE_SCENARIO:-long-term}"
DATA_DIR="${DATA_DIR:-$SCRIPT_DIR/seed-data}"
INIT_DATA_DIR="${INIT_DATA_DIR:-$SCRIPT_DIR/../src/main/resources/init-data}"

# libpq connection for the SQL steps (defaults match docker-compose.qa.yml from the host)
export PGHOST="${PGHOST:-localhost}"
export PGPORT="${PGPORT:-5432}"
export PGUSER="${PGUSER:-postgres}"
export PGPASSWORD="${PGPASSWORD:-MFpFnhhICniFNPA}"
export PGDATABASE="${PGDATABASE:-wcc}"

# How long to wait for the backend to answer /actuator/health/ping
WAIT_ATTEMPTS="${WAIT_ATTEMPTS:-30}"
WAIT_INTERVAL_SECONDS="${WAIT_INTERVAL_SECONDS:-2}"

HEALTH_URL="${API_BASE%/api}/actuator/health/ping"

TOKEN=""
RESP_STATUS=""
RESP_BODY=""

# ---------------------------------------------------------------- helpers ---

log()  { printf '➡️  %s\n' "$*"; }
ok()   { printf '✅  %s\n' "$*"; }
skip() { printf '↩️  %s\n' "$*"; }
die()  { printf '❌  %s\n' "$*" >&2; exit 1; }

require_tools() {
  local missing=()
  for tool in curl jq psql argon2; do
    command -v "$tool" > /dev/null 2>&1 || missing+=("$tool")
  done
  [[ ${#missing[@]} -eq 0 ]] || die "Missing required tools: ${missing[*]}"
}

# api METHOD PATH [JSON_FILE_OR_STRING]
# Sends X-API-KEY always and Authorization: Bearer once logged in.
# Sets RESP_STATUS and RESP_BODY; never prints the token.
api() {
  local method="$1" path="$2" data="${3:-}"
  local args=(-s -S -X "$method" "${API_BASE}${path}"
    -H "accept: application/json"
    -H "Content-Type: application/json"
    -H "X-API-KEY: ${API_KEY}")
  [[ -n "$TOKEN" ]] && args+=(-H "Authorization: Bearer ${TOKEN}")
  if [[ -n "$data" ]]; then
    if [[ -f "$data" ]]; then args+=(--data-binary "@${data}"); else args+=(--data-binary "$data"); fi
  fi

  local tmp
  tmp="$(mktemp)"
  RESP_STATUS="$(curl "${args[@]}" -o "$tmp" -w '%{http_code}')" || { rm -f "$tmp"; die "curl failed: $method $path"; }
  RESP_BODY="$(cat "$tmp")"
  rm -f "$tmp"
}

# expect STATUS_REGEX CONTEXT — fail with the response body unless the status matches
expect() {
  local pattern="$1" context="$2"
  [[ "$RESP_STATUS" =~ ^($pattern)$ ]] || die "$context → HTTP $RESP_STATUS: $RESP_BODY"
}

wait_for_api() {
  log "Waiting for the backend at ${HEALTH_URL}..."
  local attempt
  for ((attempt = 1; attempt <= WAIT_ATTEMPTS; attempt++)); do
    if curl -sf "$HEALTH_URL" | grep -q UP; then
      ok "Backend is up."
      return
    fi
    sleep "$WAIT_INTERVAL_SECONDS"
  done
  die "Backend did not become healthy after $((WAIT_ATTEMPTS * WAIT_INTERVAL_SECONDS))s"
}

login() {
  log "Logging in as ${ADMIN_EMAIL}..."
  api POST /auth/login "$(jq -cn --arg e "$ADMIN_EMAIL" --arg p "$ADMIN_PASSWORD" '{email: $e, password: $p}')"
  expect 200 "login as ${ADMIN_EMAIL}"
  TOKEN="$(jq -r '.token // empty' <<< "$RESP_BODY")"
  [[ -n "$TOKEN" ]] || die "Login succeeded but no token in response"
  ok "Logged in (roles: $(jq -c '.roles' <<< "$RESP_BODY"))."
}

# ------------------------------------------------------------------ steps ---

seed_mentors_page() {
  log "Creating MENTORS page..."
  api POST "/platform/v1/page?pageType=MENTORS" "${INIT_DATA_DIR}/mentorsPage.json"
  case "$RESP_STATUS" in
    200|201) ok "MENTORS page created." ;;
    409)     skip "MENTORS page already exists." ;;
    *)       expect "201" "create MENTORS page" ;;
  esac
}

seed_long_term_timeline_page() {
  log "Creating TIMELINE_LONG_TERM page..."
  api POST "/platform/v1/page?pageType=TIMELINE_LONG_TERM" "${INIT_DATA_DIR}/timelineLongTermPage.json"
  case "$RESP_STATUS" in
    200|201) ok "TIMELINE_LONG_TERM page created." ;;
    409)     skip "TIMELINE_LONG_TERM page already exists." ;;
    *)       expect "201" "create TIMELINE_LONG_TERM page" ;;
  esac
}

seed_mentorship_faq_page() {
  log "Creating MENTORSHIP_FAQ page..."
  api POST "/platform/v1/page?pageType=MENTORSHIP_FAQ" "${INIT_DATA_DIR}/mentorshipFaqPage.json"
  case "$RESP_STATUS" in
    200|201) ok "MENTORSHIP_FAQ page created." ;;
    409)     skip "MENTORSHIP_FAQ page already exists." ;;
    *)       expect "201" "create MENTORSHIP_FAQ page" ;;
  esac
}

seed_about_pages() {
  API_BASE="$API_BASE" API_KEY="$API_KEY" ADMIN_EMAIL="$ADMIN_EMAIL" \
    ADMIN_PASSWORD="$ADMIN_PASSWORD" INIT_DATA_DIR="$INIT_DATA_DIR" \
    bash "${SCRIPT_DIR}/seed-about-pages.sh"
}

seed_cycles() {
  log "Seeding mentorship cycles (scenario: ${CYCLE_SCENARIO})..."
  bash "${SCRIPT_DIR}/seed-cycles.sh" "$CYCLE_SCENARIO"
}

# Registers (or looks up) and accepts every scripts/seed-data/mentor-*.json.
# Fills MENTOR_IDS_JSON ({email: id}) for the mentee applications. Kept as a
# JSON string rather than a bash associative array so it runs on macOS bash 3.2.
MENTOR_IDS_JSON='{}'

lookup_mentor_id() {
  local email="$1"
  api GET /platform/v1/mentors
  expect 200 "list mentors"
  jq -r --arg e "$email" '.[] | select(.email == $e) | .id' <<< "$RESP_BODY" | head -n 1
}

seed_mentors() {
  local file email id
  for file in "${DATA_DIR}"/mentor-*.json; do
    if [[ "${file##*/}" == "mentor-qa-google-drive.json" \
        && "${STORAGE_TYPE:-local}" != "google" ]]; then
      skip "Google Drive QA mentor — storage type is not google."
      continue
    fi

    email="$(jq -r '.email' "$file")"
    log "Registering mentor ${email}..."
    api POST /platform/v1/mentors "$file"
    case "$RESP_STATUS" in
      200|201)
        id="$(jq -r '.id' <<< "$RESP_BODY")"
        ok "Mentor ${email} registered (id: ${id})." ;;
      409)
        id="$(lookup_mentor_id "$email")"
        skip "Mentor ${email} already exists (id: ${id})." ;;
      *) expect "201" "register mentor ${email}" ;;
    esac
    [[ -n "$id" && "$id" != "null" ]] || die "Could not determine id for mentor ${email}"
    MENTOR_IDS_JSON="$(jq -c --arg e "$email" --argjson id "$id" '. + {($e): $id}' <<< "$MENTOR_IDS_JSON")"

    if [[ "$(basename "$file")" == *-pending.json ]]; then
      skip "Leaving ${email} in PENDING status."
      continue
    fi

    api PATCH "/platform/v1/mentors/${id}/accept"
    case "$RESP_STATUS" in
      200)  ok "Mentor ${email} accepted (ACTIVE)." ;;
      409)  skip "Mentor ${email} is already active." ;;
      *)    expect "200" "accept mentor ${email}" ;;
    esac
  done
}

api_upload_profile_picture() {
  local member_id="$1" file="$2" tmp
  tmp="$(mktemp)"
  RESP_STATUS="$(
    curl -s -S -X POST \
      "${API_BASE}/platform/v1/resources/member-profile-picture?memberId=${member_id}" \
      -H "accept: application/json" \
      -H "X-API-KEY: ${API_KEY}" \
      -H "Authorization: Bearer ${TOKEN}" \
      -F "file=@${file};type=image/png" \
      -o "$tmp" -w '%{http_code}'
  )" || { rm -f "$tmp"; die "curl failed: upload Google Drive QA profile picture"; }
  RESP_BODY="$(cat "$tmp")"
  rm -f "$tmp"
}

seed_google_drive_profile_picture() {
  if [[ "${STORAGE_TYPE:-local}" != "google" ]]; then
    skip "Google Drive QA profile picture — storage type is not google."
    return
  fi

  local mentor_email="mentor-drive-image@wcc.dev"
  local member_id image_file
  image_file="${DATA_DIR}/qa-google-drive-profile.png"
  [[ -f "$image_file" ]] || die "Google Drive QA profile image not found: ${image_file}"
  member_id="$(jq -r --arg e "$mentor_email" '.[$e] // empty' <<< "$MENTOR_IDS_JSON")"
  [[ -n "$member_id" ]] || die "Could not determine id for Google Drive QA mentor."

  api GET "/platform/v1/resources/member-profile-picture/${member_id}"
  case "$RESP_STATUS" in
    200)
      if jq -e '(.resource.driveFileLink // "") | test("^https?://drive\\.google\\.com/")' \
          <<< "$RESP_BODY" > /dev/null; then
        skip "Google Drive QA profile picture already exists."
        return
      fi ;;
    404) ;;
    *) expect "200|404" "get Google Drive QA profile picture" ;;
  esac

  log "Uploading Google Drive QA profile picture..."
  api_upload_profile_picture "$member_id" "$image_file"
  expect 201 "upload Google Drive QA profile picture"
  jq -e '(.resource.driveFileLink // "") | test("^https://drive\\.google\\.com/file/d/")' \
    <<< "$RESP_BODY" > /dev/null \
    || die "Uploaded QA profile picture did not return a Google Drive web link."
  ok "Google Drive QA profile picture uploaded and linked."
}

seed_members() {
  local file email
  for file in "${DATA_DIR}"/member-*.json; do
    email="$(jq -r '.email' "$file")"
    log "Creating member ${email}..."
    api POST /platform/v1/members "$file"
    case "$RESP_STATUS" in
      200|201) ok "Member ${email} created." ;;
      409)     skip "Member ${email} already exists." ;;
      *)       expect "201" "create member ${email}" ;;
    esac
  done
}

# Argon2id hash in the encoded form Spring's Argon2PasswordEncoder verifies;
# parameters mirror the backend (m=65536, t=3, p=1, 32-byte hash, 16-byte salt).
argon2_hash() {
  local salt
  salt="$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"
  printf '%s' "$1" | argon2 "$salt" -id -t 3 -m 16 -p 1 -l 32 -e
}

lookup_user_id() {
  local email="$1"
  api GET /auth/users
  expect 200 "list users"
  jq -r --arg e "$email" '.[] | select(.email == $e) | .id' <<< "$RESP_BODY" | head -n 1
}

# Turns the members/mentors created above into login accounts: exact roles via
# the API, then the QA password (no API exists for that) and enabled = true via
# SQL. Finally proves each account can log in.
seed_accounts() {
  local accounts_file="${DATA_DIR}/qa-accounts.json"
  [[ -f "$accounts_file" ]] || { skip "No ${accounts_file} — skipping QA accounts."; return; }

  local email roles user_id hash
  local saved_token="$TOKEN"
  while IFS=$'\t' read -r email roles; do
    TOKEN="$saved_token"
    log "Configuring QA account ${email} (roles: ${roles})..."
    user_id="$(lookup_user_id "$email")"
    [[ -n "$user_id" && "$user_id" != "null" ]] \
      || die "No user account for ${email} — was its member/mentor seed file created first?"

    api PUT "/auth/users/${user_id}/roles" "$(jq -cn --argjson r "$roles" '{roles: $r}')"
    expect 200 "set roles for ${email}"

    hash="$(argon2_hash "$QA_PASSWORD")"
    psql -q -v ON_ERROR_STOP=1 -v email="$email" -v hash="$hash" <<'SQL'
UPDATE user_accounts
SET password_hash = :'hash', enabled = true, updated_at = CURRENT_TIMESTAMP
WHERE email = :'email';
SQL

    TOKEN=""
    api POST /auth/login "$(jq -cn --arg e "$email" --arg p "$QA_PASSWORD" '{email: $e, password: $p}')"
    expect 200 "login check for ${email}"
    TOKEN="$saved_token"
    ok "QA account ${email} ready (id: ${user_id}, roles: $(jq -c '.roles' <<< "$RESP_BODY"))."
  done < <(jq -r '.[] | [.email, (.roles | tojson)] | @tsv' "$accounts_file")
}

# Mentee registration only works against the currently open cycle and must use
# its mentorship type, so both are read back from the API rather than hardcoded.
seed_mentees() {
  local files=("${DATA_DIR}"/mentee-*.json)
  if [[ ${#files[@]} -eq 0 ]]; then
    skip "No mentee-*.json in ${DATA_DIR} — skipping mentee registrations."
    return
  fi
  if [[ "$CYCLE_SCENARIO" == "none" ]]; then
    skip "Cycle scenario is 'none' — skipping mentee registrations (registration is closed)."
    return
  fi

  api GET /platform/v1/admin/mentorship/cycles/current
  expect 200 "get current cycle"
  local cycle_type cycle_year
  cycle_type="$(jq -r '.mentorshipType' <<< "$RESP_BODY")"
  cycle_year="$(jq -r '.cycleYear | tostring' <<< "$RESP_BODY")"
  log "Open cycle: ${cycle_type} ${cycle_year} (id: $(jq -r '.cycleId' <<< "$RESP_BODY"))"

  local file email payload
  for file in "${DATA_DIR}"/mentee-*.json; do
    email="$(jq -r '.mentee.email' "$file")"
    log "Registering mentee ${email} for ${cycle_type} ${cycle_year}..."
    payload="$(jq -c --arg type "$cycle_type" --argjson year "$cycle_year" --argjson ids "$MENTOR_IDS_JSON" '
      {
        mentee: .mentee,
        mentorshipType: $type,
        cycleYear: $year,
        applications: [ .applications[]
          | select($ids[.mentorEmail] != null)
          | { mentorId: $ids[.mentorEmail], priorityOrder, whyMentor, applicationMessage } ]
      }' "$file")"
    api POST /platform/v1/mentees "$payload"
    local mentee_id=""
    case "$RESP_STATUS" in
      200|201)
        mentee_id="$(jq -r '.id // empty' <<< "$RESP_BODY")"
        ok "Mentee ${email} registered (id: ${mentee_id})." ;;
      409)
        skip "Mentee ${email} already registered." ;;
      *)       expect "201" "register mentee ${email}" ;;
    esac

    if [[ -n "$mentee_id" ]]; then
      api PATCH "/platform/v1/mentees/${mentee_id}/activate"
      case "$RESP_STATUS" in
        200) ok "Mentee ${email} activated (ACTIVE)." ;;
        409) skip "Mentee ${email} is already active." ;;
        *)   expect "200" "activate mentee ${email}" ;;
      esac
    fi
  done
}

# Seeds feedback entries from scripts/seed-data/feedback-*.json using the
# platform Feedback API. Resolves member and cycle IDs dynamically so it stays
# independent of auto-increment sequence numbers and skips entries whose text
# and type already exist.
seed_feedback() {
  local files=("${DATA_DIR}"/feedback-*.json)
  if [[ ${#files[@]} -eq 0 ]]; then
    skip "No feedback-*.json in ${DATA_DIR} — skipping feedback."
    return
  fi

  api GET /platform/v1/members
  expect 200 "list members for feedback seeding"
  local member_ids_json
  member_ids_json="$(jq -c 'map({(.email): .id}) | add // {}' <<< "$RESP_BODY")"

  api GET /platform/v1/mentorship/cycles
  expect 200 "list published cycles for feedback seeding"
  local cycle_ids_json
  cycle_ids_json="$(jq -c '
    reduce .[] as $c ({};
      if .[$c.mentorshipType] == null then . + {($c.mentorshipType): $c.cycleId} else . end
    )' <<< "$RESP_BODY")"

  api GET "/platform/v1/feedback?status=APPROVED"
  expect 200 "list approved feedback"
  local approved_existing="$RESP_BODY"
  api GET "/platform/v1/feedback?status=PENDING"
  expect 200 "list pending feedback"
  local pending_existing="$RESP_BODY"
  api GET "/platform/v1/feedback?status=NOT_PUBLISHED"
  expect 200 "list not-published feedback"
  local existing_feedback
  existing_feedback="$(jq -c -n \
    --argjson a "$approved_existing" \
    --argjson p "$pending_existing" \
    --argjson n "$RESP_BODY" '$a + $p + $n')"

  local file item reviewer_email reviewee_email cycle_type fb_type fb_text target_status
  local reviewer_id reviewee_id cycle_id payload created_id exists
  for file in "${files[@]}"; do
    while IFS= read -r item; do
      reviewer_email="$(jq -r '.reviewerEmail' <<< "$item")"
      reviewee_email="$(jq -r '.revieweeEmail // empty' <<< "$item")"
      cycle_type="$(jq -r '.cycleType // empty' <<< "$item")"
      fb_type="$(jq -r '.feedbackType' <<< "$item")"
      fb_text="$(jq -r '.feedbackText' <<< "$item")"
      target_status="$(jq -r '.status // (if .approve then "APPROVED" else "PENDING" end)' <<< "$item")"

      exists="$(jq -r --arg type "$fb_type" --arg text "$fb_text" \
        'any(.[]; .feedbackType == $type and .feedbackText == $text)' <<< "$existing_feedback")"
      if [[ "$exists" == "true" ]]; then
        skip "Feedback (${fb_type}) already exists."
        continue
      fi

      reviewer_id="$(jq -r --arg e "$reviewer_email" '.[$e] // empty' <<< "$member_ids_json")"
      if [[ -z "$reviewer_id" ]]; then
        if [[ "$CYCLE_SCENARIO" == "none" ]]; then
          skip "Reviewer ${reviewer_email} not seeded under CYCLE_SCENARIO=none — skipping feedback."
          continue
        fi
        die "Could not find reviewer member ${reviewer_email}"
      fi

      reviewee_id=""
      if [[ -n "$reviewee_email" ]]; then
        reviewee_id="$(jq -r --arg e "$reviewee_email" '.[$e] // empty' <<< "$member_ids_json")"
        if [[ -z "$reviewee_id" ]]; then
          if [[ "$CYCLE_SCENARIO" == "none" ]]; then
            skip "Reviewee ${reviewee_email} not seeded under CYCLE_SCENARIO=none — skipping feedback."
            continue
          fi
          die "Could not find reviewee member ${reviewee_email}"
        fi
      fi

      cycle_id=""
      if [[ -n "$cycle_type" ]]; then
        cycle_id="$(jq -r --arg t "$cycle_type" '.[$t] // empty' <<< "$cycle_ids_json")"
        if [[ -z "$cycle_id" ]]; then
          if [[ "$CYCLE_SCENARIO" == "none" ]]; then
            skip "No published cycle for type ${cycle_type} under CYCLE_SCENARIO=none — skipping feedback."
            continue
          fi
          die "Could not find published cycle for type ${cycle_type}"
        fi
      fi

      payload="$(jq -c \
        --argjson reviewerId "$reviewer_id" \
        --arg revieweeId "$reviewee_id" \
        --arg cycleId "$cycle_id" \
        '{
          reviewerId: $reviewerId,
          feedbackType: .feedbackType,
          rating: .rating,
          feedbackText: .feedbackText,
          year: .year,
          isAnonymous: .isAnonymous
        }
        + (if $revieweeId != "" then {revieweeId: ($revieweeId | tonumber)} else {} end)
        + (if $cycleId != "" then {mentorshipCycleId: ($cycleId | tonumber)} else {} end)' <<< "$item")"

      log "Creating ${fb_type} feedback from ${reviewer_email}..."
      api POST /platform/v1/feedback "$payload"
      expect "200|201" "create ${fb_type} feedback"
      created_id="$(jq -r '.id' <<< "$RESP_BODY")"
      ok "Feedback created (id: ${created_id})."

      if [[ "$target_status" == "APPROVED" ]]; then
        api PATCH "/platform/v1/feedback/${created_id}/approve"
        expect "200|204" "approve feedback ${created_id}"
        ok "Feedback ${created_id} approved."
      elif [[ "$target_status" == "NOT_PUBLISHED" ]]; then
        api PATCH "/platform/v1/feedback/${created_id}/unpublish"
        expect "200|204" "mark feedback ${created_id} as NOT_PUBLISHED"
        ok "Feedback ${created_id} marked NOT_PUBLISHED."
      fi
    done < <(jq -c '.[]' "$file")
  done
}

print_summary() {
  echo
  log "Summary"
  api GET /cms/v1/mentorship/mentors
  expect 200 "public mentors page"
  printf '   Public mentors listed : %s\n' "$(jq '.mentors | length' <<< "$RESP_BODY")"
  printf '   Mentors with reviews  : %s\n' "$(jq '[.mentors[] | select(.feedbackSection.feedbacks | length > 0)] | length' <<< "$RESP_BODY")"
  printf '   Open cycle (public)   : %s\n' "$(jq -c '.openCycle // "none"' <<< "$RESP_BODY")"
  api GET "/platform/v1/feedback?status=APPROVED"
  if [[ "$RESP_STATUS" == "200" ]]; then
    printf '   Approved feedback     : %s\n' "$(jq 'length' <<< "$RESP_BODY")"
  fi
  api GET "/platform/v1/feedback?status=PENDING"
  if [[ "$RESP_STATUS" == "200" ]]; then
    printf '   Pending feedback      : %s\n' "$(jq 'length' <<< "$RESP_BODY")"
  fi
  api GET "/platform/v1/feedback?status=NOT_PUBLISHED"
  if [[ "$RESP_STATUS" == "200" ]]; then
    printf '   Not Published feedback: %s\n' "$(jq 'length' <<< "$RESP_BODY")"
  fi
  api GET /platform/v1/admin/mentorship/cycles/current
  if [[ "$RESP_STATUS" == "200" ]]; then
    printf '   Current cycle (admin) : %s %s (%s → %s)\n' \
      "$(jq -r '.mentorshipType' <<< "$RESP_BODY")" "$(jq -r '.cycleYear | tostring' <<< "$RESP_BODY")" \
      "$(jq -r '.registrationStartDate' <<< "$RESP_BODY")" "$(jq -r '.registrationEndDate' <<< "$RESP_BODY")"
  else
    printf '   Current cycle (admin) : none open (HTTP %s)\n' "$RESP_STATUS"
  fi
  echo
  ok "Seed complete."
}

# ------------------------------------------------------------------- main ---

echo "🚀 WCC backend seed — ${API_BASE} (cycle scenario: ${CYCLE_SCENARIO})"
require_tools
wait_for_api
seed_about_pages
login
seed_mentors_page
seed_mentorship_faq_page
seed_long_term_timeline_page
seed_cycles
seed_mentors
seed_google_drive_profile_picture
seed_members
seed_accounts
seed_mentees
seed_feedback
print_summary
