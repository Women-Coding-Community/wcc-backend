# WCC Platform Bruno collection

If `.env` does not exist, copy `.env.example` to `.env`. Otherwise, add
`API_KEY`, `WCC_USER`, and `WCC_PASSWORD` to the existing file. The API key
must be the value expected by the backend's `X-API-KEY` header. Keep `.env`
local; it is ignored by Git.

Select the `Local` or `Prod` environment in Bruno. Their `host` values are
read from `URL_LOCAL` or `URL_PROD` in `.env`. Do not end these URLs with `/`:
the resulting `//api/...` path is rejected by the backend with a 400.

Run `Auth/Login` first. A successful response stores its `token` as a
runtime variable, and the collection-level Bearer auth sends it as
`Authorization: Bearer <token>` (the `bearerAuth` scheme in Swagger) on every
request that uses `auth: inherit`. Endpoints that need no token send none. New
requests that need it only have to set `auth: inherit`; do not add an `Authorization` header by hand. Log in again after switching
environments or when the token expires.

`Mentor/Mentors` requires an
ADMIN, LEADER, or MENTORSHIP_ADMIN account; page creation and updates require
ADMIN or LEADER. `Create Page` uses the `EVENTS` page type, which must not
already exist in the database.

## Documentation

Every request has a **Docs** tab with what Swagger UI shows for the endpoint:
description, required access, parameters, body fields with their constraints,
response codes and an example response. Folders follow the Swagger tags.

Values such as `:mentorId` and the request bodies are samples; replace them
before sending. Optional query parameters are listed but switched off.

Do not run the whole collection at once: it contains requests that delete data
and send emails. For automated end-to-end tests use `api-flows` instead.

## Keeping the collection up to date

Requests and docs are generated from the controllers' OpenAPI annotations:

```shell
./scripts/bruno-sync.sh           # add new endpoints, refresh existing requests
./scripts/bruno-sync.sh --prune   # also delete requests of removed endpoints
./scripts/bruno-sync.sh --check   # change nothing, fail if outdated (used by CI)
```

It needs Java 21 and Python 3, but no Docker, database or credentials. It also runs:

- **on commit**, when a staged file under `src/main/java` is in a `controller` or
  `domain` package or is `OpenApiConfig.java`. If the collection changed, the
  commit stops so you can review and stage the result;
- **in CI**, which fails a pull request whose collection is outdated.

| Refreshed by the sync | Kept as you left it |
|---|---|
| Docs tab, URL | Request name, folder, order |
| Parameters added to or removed from the API | Parameter values and on/off state |
| Request body, while you have not edited it | Request body, once you have edited it |
| | Headers, auth, scripts, tests |

So write documentation in the Java annotations (`@Operation`, `@Parameter`,
`@Schema`), not in the Docs tab: both Swagger and Bruno then show it.
`.openapi-sync.json` records which bodies are still generated; commit it with the
collection.
