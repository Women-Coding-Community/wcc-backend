#!/usr/bin/env python3
"""Import published mentor reviews through the platform API.

Set WCC_API_BASE_URL, WCC_API_KEY, and WCC_BEARER_TOKEN. The script reads
members, mentors, cycles, and existing feedback from the API. Preview is
read-only; --apply creates and approves matching feedback through API routes.

Preview:
  python3 scripts/import_mentor_feedback.py reviews.yml --report import-report.json

Apply:
  python3 scripts/import_mentor_feedback.py reviews.yml --apply

The API does not accept a historical createdAt value, so the review year is
preserved but createdAt will be the import time. Needs Python 3.9+, PyYAML,
and curl.
"""

import argparse
import datetime as dt
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from urllib.parse import urlencode, urlparse

import yaml

API_PATH = "/api/platform/v1"


def normalize_name(value):
    """Return a case-insensitive, whitespace-normalized mapping key."""
    return " ".join(str(value or "").split()).casefold()


def parse_date(review):
    """Return a review date from its machine- or human-readable YAML field."""
    value = review.get("date")
    if value is not None:
        text = str(value).strip()
        if re.fullmatch(r"\d{8}", text):
            return dt.datetime.strptime(text, "%Y%m%d").date()
        raise ValueError(f"Unsupported review date '{text}'")

    formatted = str(review.get("date-f") or "").strip()
    if not formatted:
        return None
    for pattern in ("%d %B %Y", "%d %b %Y"):
        try:
            return dt.datetime.strptime(formatted, pattern).date()
        except ValueError:
            continue
    raise ValueError(f"Unsupported formatted review date '{formatted}'")


class PlatformApi:
    """Call the platform API using credentials supplied in environment variables."""

    def __init__(self, base_url, api_key, bearer_token):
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
                        "header = "
                        + self._curl_config_value(
                            "Authorization: Bearer " + self.bearer_token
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
            detail = result.stderr.strip() or result.stdout.strip()
            raise RuntimeError(f"{method} {path} failed: {detail}")
        return json.loads(result.stdout) if result.stdout.strip() else None


def load_platform_data(api):
    """Read all required lookup data and existing feedback from the API."""
    mentors = api.request("GET", f"{API_PATH}/mentors")
    members = api.request("GET", f"{API_PATH}/members")
    cycles = api.request("GET", f"{API_PATH}/admin/mentorship/cycles/all")
    approved_path = f"{API_PATH}/feedback?" + urlencode(
        {"feedbackType": "MENTOR_REVIEW", "isApproved": "true"}
    )
    pending_path = f"{API_PATH}/feedback?" + urlencode(
        {"feedbackType": "MENTOR_REVIEW", "isApproved": "false"}
    )
    approved_feedback = api.request(
        "GET", approved_path
    )
    pending_feedback = api.request(
        "GET", pending_path
    )
    for label, value in (
        ("mentors", mentors),
        ("members", members),
        ("cycles", cycles),
        ("approved feedback", approved_feedback),
        ("pending feedback", pending_feedback),
    ):
        if not isinstance(value, list):
            raise RuntimeError(f"Expected a list from the {label} API endpoint")

    return {
        "mentors": [
            {"id": mentor["id"], "fullName": mentor["fullName"]}
            for mentor in mentors
            if str(mentor.get("profileStatus", "")).upper() == "ACTIVE"
        ],
        "members": members,
        "cycles": [
            {
                "id": cycle["cycleId"],
                "year": cycle["cycleYear"],
                "type": cycle["mentorshipType"],
                "start": cycle.get("cycleStartDate"),
                "end": cycle.get("cycleEndDate"),
            }
            for cycle in cycles
        ],
        "existing_feedback": approved_feedback + pending_feedback,
    }


def extract_mentor_names(reviews_text):
    """Read source mentor names from the YAML index comments."""
    matches = re.finditer(
        r"(?m)^\s*-\s*index:\s*(?P<index>\d+)\s+#\s*(?P<name>.*?)\s*$",
        reviews_text,
    )
    return {match["index"]: match["name"].strip() for match in matches}


def resolve_member_id(name, members):
    """Resolve a member by unique normalized full name."""
    matches = [
        member
        for member in members
        if normalize_name(member["fullName"]) == normalize_name(name)
    ]
    return matches[0]["id"] if len(matches) == 1 else None


def resolve_mentor_id(name, mentors):
    """Resolve a currently active mentor by full name or unique first name."""
    normalized_name = normalize_name(name)
    matches = [
        mentor
        for mentor in mentors
        if normalize_name(mentor["fullName"]) == normalized_name
        or normalize_name(mentor["fullName"]).split(" ")[0] == normalized_name
    ]
    return matches[0]["id"] if len(matches) == 1 else None


def cycle_types(label):
    """Map the legacy cycle label to platform mentorship type names."""
    normalized_label = normalize_name(label)
    types = set()
    if "ad-hoc" in normalized_label or "ad hoc" in normalized_label:
        types.add("AD_HOC")
    if "long term" in normalized_label:
        types.add("LONG_TERM")
    return types


def normalize_cycle_type(value):
    """Normalize API enum names or descriptions to a platform cycle type."""
    normalized_value = normalize_name(value).replace("_", " ")
    if "ad hoc" in normalized_value or "ad-hoc" in normalized_value:
        return "AD_HOC"
    if "long term" in normalized_value:
        return "LONG_TERM"
    return normalized_value.upper().replace("-", "_").replace(" ", "_")


def resolve_cycle_id(review, cycles):
    """Resolve a cycle by type and date, returning None when it is ambiguous."""
    types = cycle_types(str(review.get("type") or ""))
    candidates = [
        cycle
        for cycle in cycles
        if normalize_cycle_type(cycle["type"]) in types
    ]
    review_date = parse_date(review)

    if review_date:
        matching_dates = [
            cycle
            for cycle in candidates
            if cycle.get("start")
            and str(cycle["start"]) <= review_date.isoformat()
            and (
                not cycle.get("end")
                or review_date.isoformat() <= str(cycle["end"])
            )
        ]
        if len(matching_dates) == 1:
            return matching_dates[0]["id"]
        if len(matching_dates) > 1:
            return None

        same_year = [
            cycle for cycle in candidates if cycle["year"] == review_date.year
        ]
        return same_year[0]["id"] if len(same_year) == 1 else None

    return candidates[0]["id"] if len(candidates) == 1 else None


def import_rows(reviews, platform_data, mentor_names):
    """Resolve source reviews to API IDs and collect skipped-row reasons."""
    mentors = platform_data["mentors"]
    members = platform_data["members"]
    cycles = platform_data["cycles"]
    rows = []
    skipped = []

    if not isinstance(reviews, list):
        raise ValueError("The reviews YAML root must be a list")

    for mentor in reviews:
        if not isinstance(mentor, dict) or "index" not in mentor:
            raise ValueError("Each mentor entry must contain an index")
        source_index = str(mentor["index"])
        source_mentor_name = mentor_names.get(source_index)
        mentor_id = (
            resolve_mentor_id(source_mentor_name, mentors) if source_mentor_name else None
        )
        if mentor_id is None:
            skipped.append(
                {
                    "mentorIndex": source_index,
                    "mentorName": source_mentor_name,
                    "reason": "mentor not found, not active, or name is ambiguous",
                }
            )
            continue

        for review in mentor.get("feedback") or []:
            if not isinstance(review, dict):
                raise ValueError(f"Review for mentor index {source_index} must be a mapping")

            mentee_name = str(review.get("name") or "").strip()
            if normalize_name(mentee_name) == "anonymous":
                reason = "anonymous reviewer has no member ID"
                reviewer_id = None
            else:
                reviewer_id = resolve_member_id(mentee_name, members)
                reason = (
                    None
                    if reviewer_id is not None
                    else "mentee not found or full name is ambiguous"
                )

            feedback_text = str(review.get("feedback") or "").strip()
            if reason is None and not feedback_text:
                reason = "feedback text is empty"

            cycle_label = str(review.get("type") or "").strip()
            cycle_id = resolve_cycle_id(review, cycles) if reason is None else None
            if reason is None and cycle_id is None:
                reason = f"mentorship cycle '{cycle_label}' not found or is ambiguous"

            if reason is not None:
                skipped.append(
                    {
                        "mentorIndex": source_index,
                        "menteeName": mentee_name,
                        "reason": reason,
                    }
                )
                continue

            try:
                rating = int(review["score"])
            except (KeyError, TypeError, ValueError) as error:
                raise ValueError(
                    f"Invalid or missing score for mentor index {source_index}, "
                    f"mentee '{mentee_name}'"
                ) from error
            if rating < 1 or rating > 5:
                raise ValueError(
                    f"Score must be between 1 and 5 for mentor index {source_index}, "
                    f"mentee '{mentee_name}'"
                )

            review_date = parse_date(review)
            rows.append(
                {
                    "reviewer_id": reviewer_id,
                    "reviewee_id": mentor_id,
                    "cycle_id": cycle_id,
                    "rating": rating,
                    "feedback_text": feedback_text,
                    "year": review_date.year if review_date else None,
                    "source_date": review_date.isoformat() if review_date else None,
                }
            )

    return rows, skipped


def feedback_key(feedback):
    """Return fields that identify an imported feedback row for deduplication."""
    return (
        feedback.get("reviewerId", feedback.get("reviewer_id")),
        feedback.get("revieweeId", feedback.get("reviewee_id")),
        feedback.get("mentorshipCycleId", feedback.get("cycle_id")),
        feedback.get("rating"),
        feedback.get("feedbackText", feedback.get("feedback_text")),
        feedback.get("year"),
    )


def feedback_payload(row):
    """Build the existing feedback API request body."""
    return {
        "reviewerId": row["reviewer_id"],
        "revieweeId": row["reviewee_id"],
        "mentorshipCycleId": row["cycle_id"],
        "feedbackType": "MENTOR_REVIEW",
        "rating": row["rating"],
        "feedbackText": row["feedback_text"],
        "year": row["year"],
        "isAnonymous": False,
    }


def build_plan(rows, existing_feedback):
    """Plan creates/approvals while avoiding duplicate legacy feedback."""
    existing_by_key = {}
    for existing in existing_feedback:
        existing_by_key.setdefault(feedback_key(existing), []).append(existing)

    plan = []
    planned_keys = set()
    for row in rows:
        payload = feedback_payload(row)
        key = feedback_key(payload)
        if key in planned_keys:
            plan.append(
                {
                    "action": "duplicate_in_source",
                    "sourceDate": row["source_date"],
                    "payload": payload,
                }
            )
            continue
        planned_keys.add(key)
        matches = existing_by_key.get(key, [])
        approved = next(
            (feedback for feedback in matches if feedback.get("isApproved") is True),
            None,
        )
        pending = next(
            (feedback for feedback in matches if feedback.get("isApproved") is not True),
            None,
        )
        action = (
            {"action": "already_imported"}
            if approved
            else {"action": "approve_existing", "feedbackId": pending["id"]}
            if pending
            else {"action": "create_and_approve"}
        )
        plan.append(
            {
                **action,
                "sourceDate": row["source_date"],
                "payload": payload,
            }
        )
    return plan


def apply_plan(api, plan):
    """Create missing reviews and approve all imported legacy reviews."""
    results = []
    for item in plan:
        action = item["action"]
        if action in ("already_imported", "duplicate_in_source"):
            results.append(action)
            continue

        feedback_id = item.get("feedbackId")
        if action == "create_and_approve":
            created = api.request(
                "POST", f"{API_PATH}/feedback", item["payload"]
            )
            feedback_id = created.get("id") if isinstance(created, dict) else None
            if feedback_id is None:
                raise RuntimeError("Feedback create API response did not contain an ID")

        api.request("PATCH", f"{API_PATH}/feedback/{feedback_id}/approve")
        results.append(
            "created_and_approved"
            if action == "create_and_approve"
            else "approved_existing"
        )
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("reviews_yml", type=Path)
    parser.add_argument("--report", type=Path)
    parser.add_argument(
        "--apply",
        action="store_true",
        help="create and approve feedback through the platform API",
    )
    args = parser.parse_args()

    base_url = os.environ.get("WCC_API_BASE_URL")
    api_key = os.environ.get("WCC_API_KEY")
    bearer_token = os.environ.get("WCC_BEARER_TOKEN")
    missing_environment = [
        name
        for name, value in (
            ("WCC_API_BASE_URL", base_url),
            ("WCC_API_KEY", api_key),
            ("WCC_BEARER_TOKEN", bearer_token),
        )
        if not value
    ]
    if missing_environment:
        parser.error("Set required environment variables: " + ", ".join(missing_environment))
    parsed_base_url = urlparse(base_url)
    if not parsed_base_url.netloc or (
        parsed_base_url.scheme != "https"
        and parsed_base_url.hostname not in ("localhost", "127.0.0.1")
    ):
        parser.error("WCC_API_BASE_URL must use HTTPS (HTTP is allowed for localhost)")

    reviews_text = args.reviews_yml.read_text(encoding="utf-8")
    reviews = yaml.safe_load(reviews_text)
    api = PlatformApi(base_url, api_key, bearer_token)
    try:
        platform_data = load_platform_data(api)
        rows, skipped = import_rows(
            reviews, platform_data, extract_mentor_names(reviews_text)
        )
    except (RuntimeError, ValueError, KeyError) as error:
        parser.error(str(error))

    plan = build_plan(rows, platform_data["existing_feedback"])
    try:
        results = apply_plan(api, plan) if args.apply else []
    except RuntimeError as error:
        parser.error(str(error))
    report = {
        "importable": len(rows),
        "plan": plan,
        "results": results,
        "skipped": skipped,
    }
    if args.report:
        args.report.write_text(
            json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )
    if not args.apply:
        sys.stdout.write(json.dumps(report, indent=2, ensure_ascii=False) + "\n")
    if skipped:
        print(
            f"Skipped {len(skipped)} reviews; details are in the report.",
            file=sys.stderr,
        )
    print(
        f"{'Applied' if args.apply else 'Planned'} {len(rows)} reviews; "
        f"skipped {len(skipped)}."
        + (f" Report: {args.report}" if args.report else ""),
        file=sys.stderr,
    )


if __name__ == "__main__":
    main()
