#!/usr/bin/env python3
"""Import mentorship feedback form responses (Google Forms CSV exports) through the platform API.

Supported exports, recognised by their column headers:
  * Long-term feedback form for mentees -> MENTOR_REVIEW + MENTORSHIP_PROGRAM
  * Ad-hoc feedback form for mentees    -> MENTOR_REVIEW + MENTORSHIP_PROGRAM
  * Overall feedback form for mentors   -> MENTORSHIP_PROGRAM

Reviewers are matched to platform members by the email given in the form. The mentee forms
only hold the mentor's name, so mentors are matched by name against the platform mentors; use
--mentor-email "Name in form=mentor@email" when a name does not match.

Nothing is approved: feedback is created as pending, so the mentorship team reviews and
approves it in the admin portal. Mentor reviews follow the website consent answer: "Yes, sure"
keeps the reviewer's name, "Yes, only anonymously" is marked anonymous, and "No" is created and
then moved to Not Published, so it is kept but never shown on the website.

Mentor reviews join the session details answer with the overall feedback about the mentor. The
platform needs 200 to 5000 characters: shorter or empty answers get a visible import note filled
with dots up to 200 characters and are moved to Not Published; longer answers are cut. A
submission repeated with the same date and text is imported once, and feedback already on the
platform is never created again, so the import can be re-run safely.

People who cannot be matched (unknown emails, mentor names that match no mentor) are listed in
unmatched-members.csv (--unmatched), so their details can be fixed on the website.

Usage (a dry run unless --apply is given; it prompts for the API key and an admin login):
  python3 scripts/import_mentor_feedback.py --env prod long-term.csv ad-hoc.csv mentors.csv
  python3 scripts/import_mentor_feedback.py --env prod long-term.csv ad-hoc.csv mentors.csv --apply

To skip the prompts, export WCC_API_KEY and either WCC_BEARER_TOKEN or WCC_ADMIN_EMAIL with
WCC_ADMIN_PASSWORD. --base-url overrides the URL of the chosen environment.

Needs Python 3.9+ and curl.
"""

import argparse
import csv
import datetime as dt
import getpass
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path
from urllib.parse import urlencode, urlparse

API_PATH = "/api/platform/v1"
ENVIRONMENTS = {
    "prod": "https://wcc-backend-prod.fly.dev",
    "local": "http://localhost:8080",
}
ADMIN_ROLES = {"ADMIN"}
MENTOR_REVIEW = "MENTOR_REVIEW"
MENTORSHIP_PROGRAM = "MENTORSHIP_PROGRAM"
LONG_TERM = "LONG_TERM"
AD_HOC = "AD_HOC"
EMPTY_ANSWERS = {"", "-", "n/a", "na", "none", "no", "nothing", "."}

LONG_TERM_MENTEE = "long-term mentee form"
AD_HOC_MENTEE = "ad-hoc mentee form"
MENTOR_OVERALL = "mentor overall form"

# Header prefixes (case-insensitive) of the columns each form needs.
FORMS = {
    LONG_TERM_MENTEE: {
        "marker": "how often did you meet with your mentor",
        "cycle_type": LONG_TERM,
        "date_format": "%m/%d/%Y %H:%M:%S",
        "columns": {
            "timestamp": "timestamp",
            "name": "full name",
            "email": "email",
            "mentor": "your mentor's name",
            "review_rating": "how satisfied were you with the sessions",
            "review_text": (
                "please share more details on the sessions",
                "please share some overall feedback about your mentor",
            ),
            "consent": "can we share your feedback",
            "program_rating": "my overall experience was positive",
            "program_texts": (
                "please share more details about your ratings above",
                "please share your suggestions on areas for improvement",
            ),
        },
    },
    AD_HOC_MENTEE: {
        "marker": "the ad-hoc month you applied for",
        "cycle_type": AD_HOC,
        "date_format": "%d/%m/%Y %H:%M:%S",
        "columns": {
            "timestamp": "timestamp",
            "name": "full name",
            "email": "email",
            "month": "the ad-hoc month you applied for",
            "mentor": "your mentor's name",
            "session_happened": "did the session happen",
            "review_rating": "how satisfied were you with the session overall",
            "review_text": (
                "please share more details on how the session went",
                "please share some overall feedback about the mentor",
            ),
            "consent": "can we share your feedback",
            "program_rating": "my overall experience with the programme was positive",
            "program_texts": (
                "please share more details about your ratings above",
                "please share your suggestions on areas for improvement",
            ),
        },
    },
    MENTOR_OVERALL: {
        "marker": "how many long-term mentees did you have",
        "cycle_type": LONG_TERM,
        "date_format": "%m/%d/%Y %H:%M:%S",
        "columns": {
            "timestamp": "timestamp",
            "name": "full name",
            "email": "email",
            "program_rating": "my overall experience was positive",
            "program_texts": (
                "please share details on the sessions with your mentee",
                "please share more details about your ratings above",
                "please share your suggestions on areas for improvement",
            ),
        },
    },
}


def normalize(value):
    """Return a case-insensitive, whitespace-normalized key."""
    return " ".join(str(value or "").split()).casefold()


def is_empty_answer(value):
    """Return true for blank or placeholder answers such as '-' or 'N/A'."""
    return normalize(value).strip(" .!") in EMPTY_ANSWERS


class PlatformApi:
    """Call the platform API using credentials supplied in environment variables."""

    def __init__(self, base_url, api_key, bearer_token=None):
        self.base_url = base_url.rstrip("/")
        self.api_key = api_key
        self.bearer_token = bearer_token

    @staticmethod
    def _curl_config_value(value):
        if "\n" in value or "\r" in value:
            raise ValueError("API credentials must not contain newline characters")
        return '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'

    def request(self, method, path, payload=None):
        """Send an authenticated API request and return its JSON response."""
        with tempfile.TemporaryDirectory(prefix="wcc-feedback-import-") as directory:
            config_path = Path(directory) / "curl.conf"
            config_path.write_text(
                "\n".join(
                    (
                        f"header = {self._curl_config_value('X-API-KEY: ' + self.api_key)}",
                        (
                            "header = "
                            + self._curl_config_value("Authorization: Bearer " + self.bearer_token)
                            if self.bearer_token
                            else ""
                        ),
                        'header = "Accept: application/json"',
                        'header = "Content-Type: application/json"',
                    )
                )
                + "\n",
                encoding="utf-8",
            )
            config_path.chmod(0o600)
            command = [
                "curl",
                "--config",
                str(config_path),
                "--fail-with-body",
                "--silent",
                "--show-error",
                "--max-time",
                "60",
                "--request",
                method,
            ]
            if payload is not None:
                command.extend(("--data-binary", "@-"))
            command.append(self.base_url + path)
            try:
                result = subprocess.run(
                    command,
                    input=json.dumps(payload) if payload is not None else None,
                    text=True,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    check=False,
                )
            except FileNotFoundError as error:
                raise RuntimeError("curl is required to call the platform API") from error

        if result.returncode:
            body = result.stdout.strip()
            try:
                body = json.loads(body).get("message") or body
            except (ValueError, AttributeError):
                pass
            detail = " - ".join(part for part in (result.stderr.strip(), body[:300]) if part)
            raise RuntimeError(f"{method} {path} failed: {detail}")
        return json.loads(result.stdout) if result.stdout.strip() else None


def normalize_cycle_type(value):
    """Normalize API enum names or descriptions ('Long-Term', 'AD_HOC') to a cycle type."""
    text = normalize(value).replace("_", " ").replace("-", " ")
    if "ad hoc" in text:
        return AD_HOC
    if "long term" in text:
        return LONG_TERM
    return text.upper().replace(" ", "_")


def login(api, email, password):
    """Log in through the auth API and return the session token."""
    response = api.request("POST", "/api/auth/login", {"email": email, "password": password})
    token = response.get("token") if isinstance(response, dict) else None
    if not token:
        message = response.get("message") if isinstance(response, dict) else None
        raise RuntimeError(f"Login failed: {message or 'no token in the response'}")
    return token


def check_access(api):
    """Fail early with a clear message when the API key or the admin login is not accepted."""
    try:
        api.request("GET", f"{API_PATH}/mentorship/cycles/current")
    except RuntimeError as error:
        if "401" in str(error):
            raise RuntimeError(
                f"{api.base_url} rejected the API key. Use the X-API-KEY of that environment "
                "(the backend's SECURITY_API_KEY, also the admin app's NEXT_PUBLIC_API_KEY)."
            ) from error
        raise
    me = api.request("GET", "/api/auth/me")
    roles = set(me.get("roles") or []) if isinstance(me, dict) else set()
    if not roles & ADMIN_ROLES:
        raise RuntimeError(
            f"The login is not an admin (roles: {sorted(roles) or 'none'}); "
            "listing members, mentors and cycles needs the ADMIN role."
        )
    member = me.get("member") or {}
    return member.get("email") or member.get("fullName") or "admin"


def load_platform_data(api):
    """Read members, mentors, cycles and existing feedback from the API."""
    mentors = api.request("GET", f"{API_PATH}/mentors")
    members = api.request("GET", f"{API_PATH}/members")
    cycles = api.request("GET", f"{API_PATH}/admin/mentorship/cycles/all")
    existing = []
    for approved in ("true", "false"):
        existing += api.request(
            "GET", f"{API_PATH}/feedback?" + urlencode({"isApproved": approved})
        ) or []
    for label, value in (("mentors", mentors), ("members", members), ("cycles", cycles)):
        if not isinstance(value, list):
            raise RuntimeError(f"Expected a list from the {label} API endpoint")

    return {
        "mentors": [{"id": m["id"], "fullName": m["fullName"]} for m in mentors],
        "members": [
            {"id": m["id"], "fullName": m.get("fullName"), "email": m.get("email")}
            for m in members
        ],
        "cycles": [
            {
                "id": c["cycleId"],
                "year": int(c["cycleYear"]),
                "month": normalize(c.get("cycleMonth")),
                "type": normalize_cycle_type(c["mentorshipType"]),
            }
            for c in cycles
        ],
        "existing_feedback": existing,
    }


def detect_form(headers):
    """Return the form kind whose marker column is present in the CSV headers."""
    normalized = [normalize(h) for h in headers]
    for kind, form in FORMS.items():
        if any(h.startswith(form["marker"]) for h in normalized):
            return kind
    raise ValueError("Unknown feedback form: no recognised column headers")


def column_index(headers, prefix):
    """Return the index of the first header starting with the prefix, or raise."""
    for index, header in enumerate(headers):
        if normalize(header).startswith(prefix):
            return index
    raise ValueError(f"Column starting with '{prefix}' not found")


def read_form(path):
    """Read a CSV export and return its form kind and rows as dicts of the needed columns."""
    with open(path, encoding="utf-8-sig", newline="") as handle:
        rows = list(csv.reader(handle))
    if not rows:
        raise ValueError(f"{path} is empty")
    headers, data = rows[0], rows[1:]
    kind = detect_form(headers)
    columns = FORMS[kind]["columns"]

    indexes = {}
    for key, prefix in columns.items():
        if isinstance(prefix, tuple):
            indexes[key] = [column_index(headers, p) for p in prefix]
        else:
            indexes[key] = column_index(headers, prefix)

    def cell(row, index):
        return row[index].strip() if index < len(row) else ""

    records = []
    for line, row in enumerate(data, start=2):
        if not any(value.strip() for value in row):
            continue
        record = {"source": f"{Path(path).name}:{line}"}
        for key, index in indexes.items():
            if isinstance(index, list):
                record[key] = [cell(row, i) for i in index]
            else:
                record[key] = cell(row, index)
        if "review_text" in record:
            record["review_text"] = program_text(record["review_text"])
        records.append(record)
    return kind, records


def parse_timestamp(value, date_format):
    """Parse a form timestamp, returning None when it is not readable."""
    try:
        return dt.datetime.strptime(value.strip(), date_format)
    except ValueError:
        return None


def match_mentor(name, mentors, members, mentor_emails):
    """Match a mentor by an explicit email override, full name, or unique first name.

    Returns a (mentor_id, reason) pair where reason explains a failed match.
    """
    if not normalize(name):
        return None, "mentor name is empty"
    override = mentor_emails.get(normalize(name))
    if override:
        member = next((m for m in members if normalize(m["email"]) == override), None)
        if member is None:
            return None, f"no member with the --mentor-email {override}"
        if member["id"] not in {m["id"] for m in mentors}:
            return None, f"member {override} is not a mentor"
        return member["id"], None

    full = [m for m in mentors if normalize(m["fullName"]) == normalize(name)]
    if len(full) == 1:
        return full[0]["id"], None
    if len(full) > 1:
        return None, f"{len(full)} mentors share this name"
    first = [m for m in mentors if normalize(m["fullName"]).split(" ")[0] == normalize(name)]
    if len(first) == 1:
        return first[0]["id"], None
    if len(first) > 1:
        return None, f"{len(first)} mentors share this first name"
    return None, "no mentor with this name"


def resolve_mentor(name, mentors, members, mentor_emails):
    """Return the matched mentor ID, or None when the name does not match one mentor."""
    return match_mentor(name, mentors, members, mentor_emails)[0]


MENTOR_NOT_FOUND = "mentor not found"
MENTEE_NOT_FOUND = "mentee not found"
UNMATCHED_FIELDS = (
    "problem",
    "reason",
    "mentor_name",
    "mentor_email",
    "mentee_name",
    "mentee_email",
    "form",
    "source",
)


def find_unmatched(kind, records, platform_data, mentor_emails):
    """List every person in the responses who cannot be matched to the platform.

    Mentee forms: the mentee's email must belong to a member, and the mentor's name must match
    a mentor. Mentor form: the mentor's email must belong to a member. It checks all responses,
    whatever their consent, so the member and mentor data on the website can be fixed.
    """
    emails = {normalize(m["email"]) for m in platform_data["members"] if m["email"]}
    unmatched = []

    def add(record, problem, reason, **people):
        unmatched.append(
            {
                "problem": problem,
                "reason": reason,
                "mentor_name": "",
                "mentor_email": "",
                "mentee_name": "",
                "mentee_email": "",
                **people,
                "form": kind,
                "source": record["source"],
            }
        )

    for record in records:
        email_known = normalize(record["email"]) in emails
        if "mentor" not in record:
            if not email_known:
                add(
                    record,
                    MENTOR_NOT_FOUND,
                    "no member with this email",
                    mentor_name=record.get("name", ""),
                    mentor_email=record["email"],
                )
            continue

        mentee = {"mentee_name": record.get("name", ""), "mentee_email": record["email"]}
        if not email_known:
            add(record, MENTEE_NOT_FOUND, "no member with this email", **mentee)
        _, reason = match_mentor(
            record["mentor"], platform_data["mentors"], platform_data["members"], mentor_emails
        )
        if reason:
            add(record, MENTOR_NOT_FOUND, reason, mentor_name=record["mentor"], **mentee)
    return unmatched


def write_unmatched(path, unmatched):
    """Write the unmatched people as CSV, grouped by problem and sorted by name."""
    with open(path, "w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=UNMATCHED_FIELDS)
        writer.writeheader()
        writer.writerows(
            sorted(
                unmatched,
                key=lambda u: (
                    u["problem"],
                    normalize(u["mentor_name"] or u["mentee_name"]),
                    u["source"],
                ),
            )
        )


def resolve_cycle(cycle_type, year, month, cycles):
    """Resolve the cycle of a type and year, and of a month for ad-hoc cycles."""
    candidates = [c for c in cycles if c["type"] == cycle_type and c["year"] == year]
    if month:
        candidates = [c for c in candidates if c["month"] == normalize(month)]
    return candidates[0]["id"] if len(candidates) == 1 else None


def parse_rating(value):
    """Return a 1-5 rating, or None when the answer is not a valid rating."""
    try:
        rating = int(str(value).strip())
    except ValueError:
        return None
    return rating if 1 <= rating <= 5 else None


def program_text(texts):
    """Join free-text answers, leaving out empty or placeholder answers."""
    return "\n\n".join(text for text in texts if not is_empty_answer(text))


MIN_TEXT_LENGTH = 200
MAX_TEXT_LENGTH = 5000


PADDING_NOTE = (
    "(Imported from the feedback form; the original answer was shorter than "
    "{minimum} characters.)"
)
EMPTY_NOTE = "(Imported from the feedback form; no written answer was given.)"
PADDED, EMPTY, TRUNCATED = "padded", "empty", "truncated"
ADJUSTMENT_LABELS = {
    PADDED: f"text padded to {MIN_TEXT_LENGTH} characters",
    EMPTY: "no text, import note added",
    TRUNCATED: f"text cut to {MAX_TEXT_LENGTH} characters",
}


def fit_text(text):
    """Fit feedback text to the platform's length limits.

    Empty text gets an import note, short text gets the note appended, and both are filled with
    dots up to the minimum: the backend strips whitespace before checking the length, so the
    padding has to be visible. Text over the maximum is cut. Returns the text and which
    adjustment was made (None, "empty", "padded" or "truncated").
    """
    text = text.strip()
    if len(text) > MAX_TEXT_LENGTH:
        return text[:MAX_TEXT_LENGTH].rstrip(), TRUNCATED
    if len(text) >= MIN_TEXT_LENGTH:
        return text, None
    if text:
        fitted, adjustment = f"{text}\n\n{PADDING_NOTE.format(minimum=MIN_TEXT_LENGTH)}", PADDED
    else:
        fitted, adjustment = EMPTY_NOTE, EMPTY
    if len(fitted) < MIN_TEXT_LENGTH:
        fitted = f"{fitted} ".ljust(MIN_TEXT_LENGTH, ".")
    return fitted, adjustment


def pad_short_text(text):
    """Return the fitted text and whether it was padded or filled because it was too short."""
    fitted, adjustment = fit_text(text)
    return fitted, adjustment in (PADDED, EMPTY)


def skip_details(kind, record, feedback_type):
    """Return who sent a skipped response and what they answered, for the report."""
    details = {
        "form": kind,
        "submitted_at": record["timestamp"],
        "reviewer_role": "mentor" if "mentor" not in record else "mentee",
        "reviewer_name": record.get("name", ""),
        "reviewer_email": record["email"],
    }
    if "mentor" in record:
        details["mentor_name"] = record["mentor"]
    if record.get("month"):
        details["month"] = record["month"]
    if feedback_type == MENTOR_REVIEW:
        details["consent"] = record["consent"]
        details["rating"] = record["review_rating"]
        details["text"] = record["review_text"]
    else:
        details["rating"] = record["program_rating"]
        details["text"] = program_text(record["program_texts"])
    return details


def build_rows(kind, records, platform_data, mentor_emails):
    """Turn form records into feedback rows and collect the reasons for skipped ones."""
    form = FORMS[kind]
    members_by_email = {normalize(m["email"]): m for m in platform_data["members"] if m["email"]}
    rows, skipped = [], []

    def skip(record, feedback_type, reason):
        skipped.append(
            {
                "source": record["source"],
                "type": feedback_type,
                "reason": reason,
                **skip_details(kind, record, feedback_type),
            }
        )

    for record in records:
        submitted = parse_timestamp(record["timestamp"], form["date_format"])
        reviewer = members_by_email.get(normalize(record["email"]))
        year = submitted.year if submitted else None
        cycle_id = (
            resolve_cycle(form["cycle_type"], year, record.get("month"), platform_data["cycles"])
            if year
            else None
        )
        base_reason = None
        if reviewer is None:
            base_reason = f"no member with email {record['email'] or '(empty)'}"
        elif year is None:
            base_reason = f"unreadable timestamp '{record['timestamp']}'"
        elif cycle_id is None:
            month = f" {record['month']}" if record.get("month") else ""
            base_reason = f"no single {form['cycle_type']}{month} {year} cycle"

        base = {
            "source": record["source"],
            "submitted": submitted.isoformat() if submitted else None,
            "reviewer_email": normalize(record["email"]),
            "reviewer_id": reviewer["id"] if reviewer else None,
            "cycle_id": cycle_id,
            "year": year,
        }

        if "mentor" in record:
            consent = normalize(record["consent"])
            reason = base_reason
            if reason is None and normalize(record.get("session_happened", "yes")) != "yes":
                reason = "the session did not happen"
            mentor_id = None
            if reason is None:
                mentor_id, mentor_reason = match_mentor(
                    record["mentor"],
                    platform_data["mentors"],
                    platform_data["members"],
                    mentor_emails,
                )
                if mentor_id is None:
                    reason = f"mentor '{record['mentor']}': {mentor_reason}"
            rating = parse_rating(record["review_rating"])
            if reason is None and rating is None:
                reason = f"invalid rating '{record['review_rating']}'"
            review_text, review_adjustment = fit_text(record["review_text"])
            review_padded = review_adjustment in (PADDED, EMPTY)
            if reason is None and mentor_id == base["reviewer_id"]:
                reason = "reviewer and mentor are the same member"
            if reason:
                skip(record, MENTOR_REVIEW, reason)
            else:
                rows.append(
                    {
                        **base,
                        "type": MENTOR_REVIEW,
                        "reviewee_id": mentor_id,
                        "mentor_name": record["mentor"],
                        "rating": rating,
                        "text": review_text,
                        "anonymous": "anonymous" in consent,
                        "padded": review_padded,
                        "text_adjustment": review_adjustment,
                        "not_published": review_padded or not consent.startswith("yes"),
                    }
                )

        rating = parse_rating(record["program_rating"])
        text = program_text(record["program_texts"])
        reason = base_reason
        if reason is None and rating is None:
            reason = f"invalid rating '{record['program_rating']}'"
        if reason:
            skip(record, MENTORSHIP_PROGRAM, reason)
        else:
            text, adjustment = fit_text(text)
            padded = adjustment in (PADDED, EMPTY)
            rows.append(
                {
                    **base,
                    "type": MENTORSHIP_PROGRAM,
                    "reviewee_id": None,
                    "rating": rating,
                    "text": text,
                    "anonymous": False,
                    "padded": padded,
                    "text_adjustment": adjustment,
                    "not_published": padded,
                }
            )
    return rows, skipped


def feedback_payload(row):
    """Build the feedback API request body."""
    payload = {
        "reviewerId": row["reviewer_id"],
        "mentorshipCycleId": row["cycle_id"],
        "feedbackType": row["type"],
        "rating": row["rating"],
        "feedbackText": row["text"],
        "year": row["year"],
        "isAnonymous": row["anonymous"],
    }
    if row["reviewee_id"] is not None:
        payload["revieweeId"] = row["reviewee_id"]
    return payload


def feedback_key(feedback):
    """Identify feedback for deduplication: type, mentor, cycle, year, reviewer and text.

    The reviewer is only compared for non-anonymous feedback, because the API hides the
    reviewer of anonymous feedback.
    """
    reviewer = None if feedback.get("isAnonymous") else feedback.get("reviewerId")
    return (
        feedback.get("feedbackType"),
        feedback.get("revieweeId"),
        feedback.get("mentorshipCycleId"),
        feedback.get("year"),
        reviewer,
        normalize(feedback.get("feedbackText")),
    )


def drop_duplicate_submissions(rows):
    """Drop rows that repeat an earlier row's reviewer, type, mentor, cycle, date and text.

    Forms sometimes hold the same submission twice; it is imported once. Different submissions,
    even with the same text on another date, are all kept.
    """
    seen = {}
    kept, duplicates = [], []
    for row in rows:
        key = (
            row["reviewer_id"],
            row["type"],
            row["reviewee_id"],
            row["cycle_id"],
            row["submitted"],
            normalize(row["text"]),
        )
        if key in seen:
            duplicates.append(
                {
                    "source": row["source"],
                    "type": row["type"],
                    "reason": f"duplicate of {seen[key]} (same date and text)",
                }
            )
        else:
            seen[key] = row["source"]
            kept.append(row)
    return kept, duplicates


def feedback_status(feedback):
    """Return the moderation status, derived from isApproved for older API responses."""
    if feedback.get("status"):
        return feedback["status"]
    return "APPROVED" if feedback.get("isApproved") is True else "PENDING"


def build_plan(rows, existing_feedback):
    """Plan creates and approvals, skipping feedback that was already imported."""
    existing = {}
    for feedback in existing_feedback:
        existing.setdefault(feedback_key(feedback), []).append(feedback)

    plan = []
    for row in rows:
        payload = feedback_payload(row)
        candidates = existing.get(feedback_key(payload))
        match = candidates.pop(0) if candidates else None
        if match is None:
            action = "create_not_published" if row["not_published"] else "create"
        elif row["not_published"] and feedback_status(match) == "PENDING":
            action = "unpublish_existing"
        else:
            action = "already_imported"
        item = {"action": action, "source": row["source"], "payload": payload}
        if match is not None:
            item["feedbackId"] = match.get("id")
        if row.get("mentor_name"):
            item["mentorName"] = row["mentor_name"]
        if row.get("padded"):
            item["padded"] = True
        if row.get("text_adjustment"):
            item["textAdjustment"] = row["text_adjustment"]
        plan.append(item)
    return plan


def apply_plan(api, plan):
    """Create the missing feedback as pending, and move reviews without website consent to
    Not Published. Approval is left to the mentorship team.

    A rejected item is recorded and the rest continue; an authentication error (401 or 403)
    stops the run, since every later request would fail the same way.
    """
    results = []
    for item in plan:
        action = item["action"]
        result = {"source": item["source"], "action": action, "status": "done"}
        try:
            feedback_id = apply_item(api, item)
            if feedback_id is not None:
                result["feedbackId"] = feedback_id
        except RuntimeError as error:
            if " 401" in str(error) or " 403" in str(error):
                raise
            result.update(status="failed", error=str(error))
        results.append(result)
    return results


def apply_item(api, item):
    """Apply one plan item and return the feedback ID it touched."""
    action = item["action"]
    feedback_id = item.get("feedbackId")
    if action in ("create", "create_not_published"):
        created = api.request("POST", f"{API_PATH}/feedback", item["payload"])
        feedback_id = created.get("id") if isinstance(created, dict) else None
        if feedback_id is None and action == "create_not_published":
            raise RuntimeError(f"Create response for {item['source']} had no ID")
    if action in ("create_not_published", "unpublish_existing"):
        api.request("PATCH", f"{API_PATH}/feedback/{feedback_id}/unpublish")
    return feedback_id


def parse_mentor_emails(values):
    """Parse --mentor-email 'Name=email' overrides into a normalized mapping."""
    mapping = {}
    for value in values or []:
        name, separator, email = value.partition("=")
        if not separator or not name.strip() or "@" not in email:
            raise ValueError(f"--mentor-email must look like 'Name=email', got '{value}'")
        mapping[normalize(name)] = normalize(email)
    return mapping


def summarize(plan, skipped):
    """Return counts per feedback type and action, and per skip reason."""
    counts = {}
    for item in plan:
        key = f"{item['payload']['feedbackType']} {item['action']}"
        if item.get("textAdjustment"):
            key += f" ({ADJUSTMENT_LABELS[item['textAdjustment']]})"
        counts[key] = counts.get(key, 0) + 1
    for item in skipped:
        reason = item["reason"]
        if reason.startswith("mentor '"):
            reason = "mentor not matched (see the unmatched CSV)"
        for separator in (" with email ", " '", " of "):
            reason = reason.split(separator)[0]
        if reason == "no member":
            reason = "no member with this email (see the unmatched CSV)"
        key = f"{item['type']} skipped: {reason}"
        counts[key] = counts.get(key, 0) + 1
    return dict(sorted(counts.items()))


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("csv_files", type=Path, nargs="+", help="Google Forms CSV exports")
    parser.add_argument(
        "--env", choices=sorted(ENVIRONMENTS), required=True, help="backend to import into"
    )
    parser.add_argument("--base-url", help="override the URL of the chosen environment")
    parser.add_argument("--report", type=Path, help="write the full plan and skips as JSON")
    parser.add_argument(
        "--unmatched",
        "--unmatched-mentors",
        dest="unmatched",
        type=Path,
        default=Path("unmatched-members.csv"),
        help="CSV listing mentors and mentees that were not found "
        "(default: unmatched-members.csv)",
    )
    parser.add_argument(
        "--mentor-email",
        action="append",
        metavar="NAME=EMAIL",
        help="map a mentor name used in the forms to the mentor's platform email",
    )
    parser.add_argument(
        "--apply",
        action="store_true",
        help="create the feedback as pending; without it the run is a dry run that changes nothing",
    )
    parser.add_argument("--yes", action="store_true", help="do not ask before applying")
    args = parser.parse_args()

    base_url = args.base_url or ENVIRONMENTS[args.env]
    parsed = urlparse(base_url)
    if not parsed.netloc or (
        parsed.scheme != "https" and parsed.hostname not in ("localhost", "127.0.0.1")
    ):
        parser.error("The base URL must use HTTPS (HTTP is allowed for localhost)")

    for path in args.csv_files:
        if not path.is_file():
            parser.error(f"CSV file not found: {path}")

    print(f"Environment: {args.env} ({base_url})", file=sys.stderr)
    try:
        api_key = os.environ.get("WCC_API_KEY") or getpass.getpass(
            f"API key for {args.env} (hidden): "
        ).strip()
        api = PlatformApi(base_url, api_key, os.environ.get("WCC_BEARER_TOKEN"))
        if not api.bearer_token:
            email = os.environ.get("WCC_ADMIN_EMAIL") or input("Admin email: ").strip()
            password = os.environ.get("WCC_ADMIN_PASSWORD") or getpass.getpass(
                "Admin password (hidden): "
            )
            api.bearer_token = login(api, email, password)
        print(f"Signed in as {check_access(api)}", file=sys.stderr)
    except (RuntimeError, ValueError) as error:
        parser.error(str(error))
    except (KeyboardInterrupt, EOFError):
        parser.error("cancelled")

    try:
        mentor_emails = parse_mentor_emails(args.mentor_email)
        platform_data = load_platform_data(api)
        rows, skipped, unmatched = [], [], []
        for path in args.csv_files:
            kind, records = read_form(path)
            print(f"{path.name}: {kind}, {len(records)} responses", file=sys.stderr)
            form_rows, form_skipped = build_rows(kind, records, platform_data, mentor_emails)
            rows += form_rows
            skipped += form_skipped
            unmatched += find_unmatched(kind, records, platform_data, mentor_emails)
        if unmatched:
            write_unmatched(args.unmatched, unmatched)
    except (RuntimeError, ValueError, KeyError, OSError) as error:
        parser.error(str(error))

    rows, duplicates = drop_duplicate_submissions(rows)
    skipped += duplicates
    plan = build_plan(rows, platform_data["existing_feedback"])
    summary = summarize(plan, skipped)
    for line, count in summary.items():
        print(f"  {count:3d}  {line}", file=sys.stderr)

    changes = sum(1 for item in plan if item["action"] != "already_imported")
    if args.apply and changes and not args.yes:
        answer = input(f"Write {changes} feedback changes to {args.env}? Type 'apply': ")
        if answer.strip() != "apply":
            parser.error("cancelled, nothing was changed")
    try:
        results = apply_plan(api, plan) if args.apply else []
    except RuntimeError as error:
        parser.error(str(error))

    report = {"summary": summary, "plan": plan, "results": results, "skipped": skipped}
    if args.report:
        args.report.write_text(
            json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )
    if unmatched:
        mentors = sum(1 for u in unmatched if u["problem"] == MENTOR_NOT_FOUND)
        mentees = len(unmatched) - mentors
        print(
            f"Not found: {mentors} mentor and {mentees} mentee entries; see {args.unmatched}",
            file=sys.stderr,
        )
    failed = [result for result in results if result["status"] == "failed"]
    for result in failed:
        print(f"  failed: {result['source']}: {result['error']}", file=sys.stderr)
    if args.apply:
        written = sum(
            1
            for result in results
            if result["status"] == "done" and result["action"] != "already_imported"
        )
        headline = f"Applied: {written} written, {len(failed)} failed,"
    else:
        headline = f"Dry run, nothing was changed: {len(plan)} feedback,"
    print(
        f"{headline} {len(skipped)} skipped."
        + (f" Report: {args.report}" if args.report else ""),
        file=sys.stderr,
    )
    if failed:
        sys.exit(1)


if __name__ == "__main__":
    main()
