# Production Database Backup Workflow

<!-- TOC -->

* [Production Database Backup Workflow](#production-database-backup-workflow)
    * [What this is](#what-this-is)
    * [Structure and flow](#structure-and-flow)
        * [Trigger](#trigger)
        * [Job steps](#job-steps)
        * [Concurrency](#concurrency)
        * [Encryption](#encryption)
        * [Storage and retention](#storage-and-retention)
        * [Failure notification](#failure-notification)
    * [Required secrets and variables](#required-secrets-and-variables)
        * [Generating the encryption key pair](#generating-the-encryption-key-pair)
        * [Provisioning the secrets](#provisioning-the-secrets)
    * [Running the job manually](#running-the-job-manually)
        * [Option A — GitHub UI](#option-a--github-ui)
        * [Option B — GitHub CLI](#option-b--github-cli)
    * [Downloading and decrypting a backup](#downloading-and-decrypting-a-backup)
    * [Running the script locally (troubleshooting)](#running-the-script-locally-troubleshooting)
    * [Troubleshooting a failed run](#troubleshooting-a-failed-run)
    * [Restoring from a backup](#restoring-from-a-backup)
        * [Restore locally (inspection or migration testing)](#restore-locally-inspection-or-migration-testing)
        * [Restore into production (disaster recovery)](#restore-into-production-disaster-recovery)
    * [Rotating the encryption key](#rotating-the-encryption-key)
    * [Out of scope](#out-of-scope)

<!-- TOC -->

---

## What this is

`.github/workflows/db-backup.yml` takes a full, compressed backup of the production
Postgres database, encrypts it, and stores the encrypted file as a GitHub Actions
artifact, so a bad migration or accidental deletion is recoverable.

The workflow currently runs **on demand only** — the scheduled trigger is commented
out in the workflow file. Run it manually before risky migrations or deploys (see
[Running the job manually](#running-the-job-manually)).

## Structure and flow

```text
 Maintainer runs `workflow_dispatch` manually
 (schedule trigger is currently disabled)
         │
         ▼
 ┌──────────────────────────────────────────────────────────────┐
 │ Job: backup  (runs-on: ubuntu-latest)                        │
 │                                                              │
 │  1. Checkout code             (actions/checkout)             │
 │  2. Install flyctl            (superfly/flyctl-actions,      │
 │                                pinned to a commit SHA)       │
 │  3. Install postgresql-client (apt-get) and age v1.4.0       │
 │       (official release, checksum-verified)                  │
 │  4. Run scripts/db-backup.sh                                 │
 │       a. Validate required secrets are present               │
 │       b. Open `flyctl proxy` tunnel to the Fly Postgres app  │
 │          (production DB is not publicly reachable)           │
 │       c. Wait for the tunnel to accept connections           │
 │       d. Run `pg_dump --format=custom --compress=9`          │
 │          against the forwarded local port                    │
 │       e. Close the tunnel (always, via trap on exit)         │
 │       f. Print the produced filename                         │
 │  5. Encrypt the dump with the age public key                 │
 │       (BACKUP_AGE_RECIPIENT) and delete the plaintext        │
 │  6. Upload the .dump.age file as a workflow artifact         │
 │       (actions/upload-artifact, retention-days: 30)          │
 └──────────────────────────────────────────────────────────────┘
         │
         ├─ success ──▶ Encrypted artifact appears under the run's "Artifacts" panel
         │
         └─ failure ──▶ Run is marked failed; GitHub notifies the user
                         who triggered the run
```

Any step failing (missing secret or variable, unreachable database, `pg_dump`
error, empty dump, encryption error, failed upload) makes the whole job fail
loudly — nothing is allowed to fail silently. Credential values are never echoed
to the run log, and an unencrypted dump is never uploaded.

### Trigger

| Trigger | Fires | Inputs |
|---|---|---|
| `workflow_dispatch` | On demand, by a maintainer | optional free-text `reason`, recorded in the run log for audit only |
| `schedule` | **Disabled.** Commented out in the workflow (`0 3 1,15 * *` — 1st and 15th at 03:00 UTC). Uncomment to enable. | none |

### Job steps

The job has a single `backup` job with seven steps, in order: checkout,
install `flyctl`, install `postgresql-client`, install `age` (pinned official
release, verified against its SHA-256 checksum), run
`scripts/db-backup.sh` (with DB and Fly credentials injected as `env` from
repository secrets), encrypt the resulting `.dump` file, then upload the
encrypted `.dump.age` file as an artifact. See
[scripts/db-backup.sh](../scripts/db-backup.sh) for the backup logic itself —
it is also runnable standalone (see
[Running the script locally](#running-the-script-locally-troubleshooting)).

### Concurrency

`concurrency: { group: db-backup, cancel-in-progress: false }` ensures two
runs never execute at the same time — a run that starts while another is in
progress queues behind it.

`pg_dump` only takes read locks, so the application keeps serving traffic
during a backup. A Flyway migration (run on deploy) will wait for the dump to
finish, so avoid starting a deploy while a backup is running.

### Encryption

This repository is **public**, and artifacts of a public repository can be
downloaded by any signed-in GitHub user. The dump contains member personal data
and authentication tables, so it is encrypted with
[age](https://github.com/FiloSottile/age) before upload:

- The workflow only has the age **public key** (repository variable
  `BACKUP_AGE_RECIPIENT`). The public key can encrypt but not decrypt, so
  neither GitHub nor the workflow runner can read the backup.
- The matching **private key** is held by maintainers outside GitHub (password
  manager / shared vault). It is required to decrypt any backup — if it is lost,
  existing backups cannot be recovered.
- If `BACKUP_AGE_RECIPIENT` is not set, the job deletes the plaintext dump and
  fails instead of uploading it unencrypted.
- The key is a post-quantum hybrid key (public key starts with `age1pq1`), the
  default for `age-keygen` v1.4.0. Older `age` releases, including the one in
  Ubuntu's apt repository, cannot use it — they fail with
  `couldn't start plugin: exec: "age-plugin-pq"`. Always use age v1.4.0 or
  later, both in the workflow and for decrypting.

### Storage and retention

Each successful run uploads one artifact named after the encrypted file
(`wcc-prod-backup-<YYYY-MM-DD>.dump.age`) with `retention-days: 30`. GitHub
deletes expired artifacts automatically — no custom cleanup step is needed.

### Failure notification

No custom notification integration is used. A failed run reports **failure**
status, and GitHub sends its built-in workflow-failure notification to the user
who triggered the run (subject to that user's notification settings). If the
schedule trigger is enabled in future, failures of scheduled runs are only sent
to the user who last edited the `schedule` line — check recent runs
periodically (`gh run list --workflow=db-backup.yml`) rather than relying on
email alone.

## Required secrets and variables

Configure these in the repository (**Settings → Secrets and variables →
Actions**) before the workflow can run successfully.

**Secrets** (*Secrets* tab):

| Secret | Purpose |
|---|---|
| `PROD_DB_HOST` | The Fly.io **Postgres app name** to proxy to (`wcc-postgres-prod`) — passed to `flyctl proxy -a`, not a hostname |
| `PROD_DB_NAME` | Database name to dump (the database in the backend's `SPRING_DATASOURCE_URL`) |
| `PROD_DB_USER` | Database user |
| `PROD_DB_PASSWORD` | Database password |
| `FLY_API_TOKEN_BACKUP` | A Fly.io API token scoped to the production Postgres app |

**Variables** (*Variables* tab):

| Variable | Purpose |
|---|---|
| `BACKUP_AGE_RECIPIENT` | The age **public key** (`age1...`) used to encrypt each backup. Not secret. |

None of these are read by application code — they exist only for this
workflow. Secret values must never be committed to the repository or echoed to
logs.

### Generating the encryption key pair

Do this once, on a maintainer's machine, **outside the repository folder**:

```bash
# Install age v1.4.0 or later: https://github.com/FiloSottile/age#installation
#   Windows: winget install FiloSottile.age   (then open a new terminal)
#   macOS:   brew install age
#   Linux:   download the release from https://github.com/FiloSottile/age/releases
#            (the apt package is too old for post-quantum keys)

age-keygen -o wcc-backup-key.txt
# Output: Public key: age1...
```

1. Set the printed public key (`age1...`) as the `BACKUP_AGE_RECIPIENT`
   repository variable.
2. Store `wcc-backup-key.txt` (the private key) in the maintainers' password
   manager or shared vault, accessible to at least two maintainers.
3. Delete the local copy of `wcc-backup-key.txt`. Never commit it or store it
   in GitHub secrets.

### Provisioning the secrets

The database connection details can be read from the running backend app
(`wcc-backend-prod`). Run this in your own terminal — it prints the password:

```bash
fly ssh console -a wcc-backend-prod \
  -C "printenv SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD"
```

The URL has the form `jdbc:postgresql://<postgres-app>.flycast:5432/<db-name>?...`:
`<postgres-app>` is `PROD_DB_HOST` and `<db-name>` is `PROD_DB_NAME`.

```bash
gh secret set PROD_DB_HOST --body "wcc-postgres-prod"
gh secret set PROD_DB_NAME        # prompts for the value
gh secret set PROD_DB_USER        # prompts for the value
gh secret set PROD_DB_PASSWORD    # prompts for the value

# A token scoped to the Postgres app only (expires after one year — rotate it)
fly tokens create deploy -a wcc-postgres-prod -x 8760h
gh secret set FLY_API_TOKEN_BACKUP   # paste the token when prompted

gh variable set BACKUP_AGE_RECIPIENT --body "age1..."
```

## Running the job manually

Use this whenever you need a backup — before a risky migration or a major
deploy.

> The `Run workflow` button only appears once `db-backup.yml` exists on the
> default branch (`main`).

### Option A — GitHub UI

**Actions → DB Backup → Run workflow** (optionally fill in the `reason`
field for the audit log) → **Run workflow**.

### Option B — GitHub CLI

```bash
gh workflow run db-backup.yml
# or, with a reason recorded in the run log:
gh workflow run db-backup.yml -f reason="pre-migration safety backup"

# Watch it run:
gh run watch --exit-status
```

## Downloading and decrypting a backup

You need the age private key (`wcc-backup-key.txt`) from the maintainers'
vault, and age v1.4.0 or later (`age --version`; older releases cannot decrypt
post-quantum keys). Work in a folder **outside the repository**, and delete the decrypted
`.dump` and the key file when you are done — the decrypted dump contains
production personal data.

```bash
# 1. List recent runs and grab the run ID
gh run list --workflow=db-backup.yml

# 2. Download the artifact
#    (gh puts it in a folder named after the artifact, which is the same as
#     the file name — cd into it)
gh run download <run-id>
cd wcc-prod-backup-<date>.dump.age

# 3. Decrypt with the private key
age --decrypt --identity /path/to/wcc-backup-key.txt \
  --output wcc-prod-backup-<date>.dump \
  wcc-prod-backup-<date>.dump.age

# 4. Confirm the dump is structurally valid (does not touch production)
pg_restore --list wcc-prod-backup-<date>.dump
```

Without the CLI: open the run under **Actions → DB Backup**, download the
artifact from the **Artifacts** panel (GitHub wraps it in a `.zip`), unzip it,
then run steps 3–4.

If decryption fails with `no identity matched any of the recipients`, the
backup was encrypted with a different public key than the private key you
have — check which key was in `BACKUP_AGE_RECIPIENT` when the backup was taken
(see [Rotating the encryption key](#rotating-the-encryption-key)).

## Running the script locally (troubleshooting)

`scripts/db-backup.sh` requires `flyctl` and `pg_dump` on `PATH`, and the
same five environment variables the workflow injects from secrets:

```bash
export PROD_DB_HOST=wcc-postgres-prod
export PROD_DB_NAME=<prod-db-name>
export PROD_DB_USER=<prod-db-user>
export PROD_DB_PASSWORD=<prod-db-password>
export FLY_API_TOKEN=<fly-api-token>

./scripts/db-backup.sh
```

On success it prints the produced filename
(`wcc-prod-backup-<YYYY-MM-DD>.dump`) and exits `0`. The script itself does
**not** encrypt — the local file is plaintext production data. `*.dump` is
git-ignored, but delete the file as soon as you no longer need it.

## Troubleshooting a failed run

Open the failed run's log (**Actions → DB Backup → \<failed run\>**) and
check which step failed:

| Symptom in the log | Likely cause | Fix |
|---|---|---|
| `Missing required environment variable(s): ...` | A repository secret is unset or misnamed | Re-check [Required secrets and variables](#required-secrets-and-variables) and `gh secret list` |
| `flyctl proxy exited unexpectedly before becoming ready` | Invalid/expired `FLY_API_TOKEN_BACKUP`, or the Fly Postgres app name in `PROD_DB_HOST` is wrong | Verify the token with `fly auth whoami --access-token <token>`; confirm the app name with `fly apps list -o womencodingcommunity` |
| `Timed out waiting for flyctl proxy to become ready` | Fly.io network issue, or the runner can't reach Fly's edge | Re-run; if it persists, check [Fly.io status](https://status.flyio.net/) |
| `pg_dump failed (database unreachable, connection dropped, or invalid credentials)` | Wrong `PROD_DB_NAME`/`PROD_DB_USER`/`PROD_DB_PASSWORD`, or the database is down | Verify credentials; check the Fly Postgres app is running (`fly status -a wcc-postgres-prod`) |
| `Backup file ... was not created or is empty` | `pg_dump` produced a zero-byte file despite exiting 0 (rare) | Re-run; if it repeats, check runner disk space |
| `BACKUP_AGE_RECIPIENT repository variable is not set` | The encryption public key variable is missing | Set the `BACKUP_AGE_RECIPIENT` repository variable (Variables tab, not Secrets) |
| `age: error: ... recipient` | `BACKUP_AGE_RECIPIENT` is not a valid age public key | Re-copy the `age1...` public key printed by `age-keygen` |
| `couldn't start plugin: exec: "age-plugin-pq"` | An `age` older than v1.4.0 was used with a post-quantum (`age1pq1...`) key | Use the pinned age v1.4.0 install step; don't install age from apt |
| `sha256sum: WARNING: 1 computed checksum did NOT match` | The downloaded age release does not match the pinned checksum | Do not bypass. When upgrading age, update `AGE_VERSION` and `AGE_SHA256` together from the release's published digest |
| Upload step fails after a successful dump | GitHub Actions storage issue | Re-run the job |

The workflow never retries automatically — re-run manually via
[Option A or B above](#running-the-job-manually) once the root cause is
fixed.

## Restoring from a backup

This workflow only takes and retains backups — restoring is always a
separate, manual, deliberate action. Start by
[downloading and decrypting](#downloading-and-decrypting-a-backup) the backup
you need; the steps below use the decrypted `.dump` file.

### Restore locally (inspection or migration testing)

Use this to inspect a backup's contents, recover a specific record, or test
a risky migration against real data without touching production. Requires a
local Postgres (`docker compose -f docker/docker-compose.yml up postgres -d`).

```bash
# 1. Create a clean target database (never restore over your everyday dev DB)
docker exec -it postgres psql -U postgres -c "DROP DATABASE IF EXISTS wcc_restore_test;"
docker exec -it postgres psql -U postgres -c "CREATE DATABASE wcc_restore_test;"

# 2. Restore the decrypted dump into it
PGPASSWORD=<local-postgres-password> pg_restore \
  -h localhost \
  -p 5432 \
  -U postgres \
  -d wcc_restore_test \
  --no-owner \
  --no-privileges \
  wcc-prod-backup-<date>.dump

# 3. Verify — connect and spot-check
docker exec -it postgres psql -U postgres -d wcc_restore_test -c "\dt"
```

To then run application migrations against this restored copy (e.g. to
validate a Flyway migration before it goes near production), see
[Testing a Migration Against a Production Backup](flyway_migration_troubleshooting.md#testing-a-migration-against-a-production-backup).

### Restore into production (disaster recovery)

Only do this after a confirmed incident (bad migration, accidental data
loss) and with another maintainer aware — this changes which data the live
app serves. The backup is always restored into a **new** database first, so
the current database stays intact as a fallback.

```bash
# 1. Stop the app so nothing writes to the database mid-restore
fly scale count 0 -a wcc-backend-prod

# 2. Open a proxy tunnel to the production Postgres app
fly proxy 15432:5432 -a wcc-postgres-prod &
sleep 3

# 3. Create a new, empty database for the restore
PGPASSWORD=<prod-db-password> psql \
  -h localhost -p 15432 -U <prod-db-user> -d <prod-db-name> \
  -c "CREATE DATABASE wcc_restored;"

# 4. Restore the decrypted dump into the new database
#    (do NOT use --create: it would target the original database name)
PGPASSWORD=<prod-db-password> pg_restore \
  -h localhost \
  -p 15432 \
  -U <prod-db-user> \
  -d wcc_restored \
  --no-owner \
  --no-privileges \
  wcc-prod-backup-<date>.dump

# 5. Verify the restored database's row counts / recent records look right
#    before doing anything irreversible
PGPASSWORD=<prod-db-password> psql \
  -h localhost -p 15432 -U <prod-db-user> -d wcc_restored -c "\dt"

# 6. Cut over: point the app at the restored database
#    (setting a secret triggers a redeploy of wcc-backend-prod)
fly secrets set \
  SPRING_DATASOURCE_URL="jdbc:postgresql://wcc-postgres-prod.flycast:5432/wcc_restored?sslmode=disable" \
  -a wcc-backend-prod

# 7. Resume traffic
fly scale count 1 -a wcc-backend-prod

# 8. Close the proxy tunnel and delete the decrypted dump
kill %1
rm wcc-prod-backup-<date>.dump
```

After a cut-over, the `PROD_DB_NAME` secret must be updated to
`wcc_restored` so future backups dump the database the app is actually
using. Get a second maintainer to review the cut-over step before running it.

## Rotating the encryption key

Rotate the key if the private key may have been exposed, or when a maintainer
with access leaves.

1. [Generate a new key pair](#generating-the-encryption-key-pair) and update
   `BACKUP_AGE_RECIPIENT` with the new public key.
2. Keep the **old** private key in the vault until every artifact encrypted
   with it has expired (30 days), then delete it.
3. If the old private key was exposed, delete existing backup artifacts
   encrypted with it (**Actions → DB Backup → \<run\> → Artifacts → delete**)
   and take a fresh backup.

## Out of scope

- Automatic/self-service restoring — the workflow only takes and retains
  backups; restoring is always the manual procedure above, never automated.
- Non-production environments — only the production database is backed up.
- Selective/partial backups — every backup is a full dump of the `public`
  schema.
