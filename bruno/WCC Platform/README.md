# WCC Platform Bruno collection

If `.env` does not exist, copy `.env.example` to `.env`. Otherwise, add
`API_KEY`, `WCC_USER`, and `WCC_PASSWORD` to the existing file. The API key
must be the value expected by the backend's `X-API-KEY` header. Keep `.env`
local; it is ignored by Git.

Select the `Local` or `Prod` environment in Bruno. Their `host` values are
read from `URL_LOCAL` or `URL_PROD` in `.env`.

Run `Auth/Login` first. A successful response stores its `token` as a
runtime variable for authenticated requests. `Mentor/Mentors` requires an
ADMIN, LEADER, or MENTORSHIP_ADMIN account; page creation and updates require
ADMIN or LEADER. `Create Page` uses the `EVENTS` page type, which must not
already exist in the database.
