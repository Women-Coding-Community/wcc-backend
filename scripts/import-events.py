#!/usr/bin/env python3
"""Import the event history of the old website into the CMS init-data.

Reads ``_data/events.yml`` from the old Jekyll site (WomenCodingCommunity.github.io)
and regenerates:

* ``eventsPage.json``  -> ``data.items`` (all events, newest first) and
  ``metadata.pagination`` (totals for the default page size).
* ``landingPage.json`` -> ``events.items`` (the next upcoming events, topped up
  with the most recent past ones).

Every other field of both pages is kept as it is. Event links never point to
Meetup: a past event links to its YouTube recording, an upcoming event to its
Luma page, and an event without either links to the WCC Luma calendar.

Usage:
  git -C ../WomenCodingCommunity.github.io show remove-meetup-links:_data/events.yml \\
    > /tmp/events.yml
  python3 scripts/import-events.py /tmp/events.yml

Options:
  --init-data DIR   init-data folder (default src/main/resources/init-data)
  --today YYYYMMDD  date that splits upcoming from past events (default today)
  --landing N       number of events shown on the landing page (default 2)

Needs Python 3.9+ and PyYAML.
"""

import argparse
import datetime as dt
import json
import math
import re
import sys
from pathlib import Path
from zoneinfo import ZoneInfo

import yaml

SITE_URL = "https://womencodingcommunity.com"
LUMA_CALENDAR = "https://luma.com/calendar/cal-4v8EWQxKVHcq5Ch"
DEFAULT_PAGE_SIZE = 10
DEFAULT_DURATION = dt.timedelta(hours=1)
DATE_FORMAT = "%a, %b %d, %Y, %-I:%M %p"

ZONES = {
    "BST": "Europe/London",
    "GMT": "Europe/London",
    "UTC": "UTC",
    "CEST": "Europe/Paris",
    "CET": "Europe/Paris",
}

TOPICS = {
    "tech talk": "Tech Talk",
    "book club": "Book Club",
    "coding club": "Coding Club Python",
    "writing club": "Writing Club",
    "career club": "Career Club",
    "career talk": "Career Club",
    "carer talk": "Career Club",
    "speaking club": "Speaking Club",
}

TIME_PATTERN = re.compile(
    r"^\s*(?P<start>\d{1,2}:\d{2}\s*[AP]M)"
    r"(?:\s*to\s*(?P<end>\d{1,2}:\d{2}\s*[AP]M))?"
    r"\s*(?P<zone>[A-Z]+)\s*$",
    re.IGNORECASE,
)


def clean(value):
    """Return the stripped text of a YAML value, or an empty string."""
    return str(value or "").strip()


def parse_dates(event):
    """Return the start and end of an event as timezone-aware datetimes."""
    day = dt.datetime.strptime(clean(event["date"]).title(), "%a, %b %d, %Y").date()
    match = TIME_PATTERN.match(clean(event["time"]))
    if not match:
        raise ValueError(f"Unsupported time '{event['time']}' for '{clean(event['title'])}'")
    zone_id = ZONES.get(match["zone"].upper())
    if not zone_id:
        raise ValueError(f"Unsupported time zone '{match['zone']}'")
    zone = ZoneInfo(zone_id)

    def at(text):
        clock = dt.datetime.strptime(text.upper().replace(" ", ""), "%I:%M%p").time()
        return dt.datetime.combine(day, clock, tzinfo=zone)

    start = at(match["start"])
    end = at(match["end"]) if match["end"] else start + DEFAULT_DURATION
    if end <= start:
        end = start + DEFAULT_DURATION
    return start, end


def format_date(value):
    """Format a datetime in the backend pattern 'EEE, MMM dd, yyyy, h:mm a z'.

    The zone is the short name for that date (BST, GMT, UTC, CEST); the backend
    reads an ambiguous name such as BST as Europe/London.
    """
    return value.strftime(DATE_FORMAT + " %Z")


def absolute(path):
    """Turn a site-relative asset path into an absolute URL."""
    path = clean(path)
    if not path or path.startswith(("http://", "https://")):
        return path
    return SITE_URL + ("" if path.startswith("/") else "/") + path


def topic(event):
    """Map the old category to a ProgramType description."""
    return TOPICS.get(clean(event.get("category_name")).lower(), "Others")


def event_type(event):
    """Infer the event type; the old site only marks in-person events."""
    text = f"{clean(event.get('category_name'))} {clean(event.get('title'))}".lower()
    return "IN_PERSON" if "in-person" in text or "in person" in text else "ONLINE_MEETUP"


def event_link(event):
    """Recording or Luma link of the event, never Meetup."""
    link = event.get("link") or {}
    uri = clean(link.get("path"))
    if "meetup.com" in uri:
        uri = ""
    if uri:
        label = clean(link.get("title")) or (
            "Watch recording" if "youtu" in uri else "View event"
        )
        return {"label": label, "uri": uri}
    return {"label": "View events on Luma", "uri": LUMA_CALENDAR}


def profile(name):
    """Label-only profile: the old site has names but no profile links."""
    name = clean(name)
    return {"label": name} if name else None


def to_event(event):
    """Map one events.yml entry to the backend Event model."""
    start, end = parse_dates(event)
    image = event.get("image") or {}
    item = {
        "title": clean(event["title"]),
        "description": clean(event["description"]),
        "eventType": event_type(event),
        "startDate": format_date(start),
        "endDate": format_date(end),
        "topics": topic(event),
        "images": [
            {
                "path": absolute(image.get("path")),
                "alt": clean(image.get("alt")) or "WCC event image",
                "type": "desktop",
            }
        ],
    }
    speaker = profile(event.get("speaker"))
    host = profile(event.get("host"))
    if speaker:
        item["speakerProfile"] = speaker
    if host:
        item["hostProfile"] = host
    item["eventLink"] = event_link(event)
    resources = event.get("resources") or {}
    if resources.get("presentation"):
        item["eventResources"] = [
            {"link": {"label": "Slides", "uri": absolute(resources["presentation"])}}
        ]
    return item, start


def landing_items(events, today, count):
    """Next upcoming events first, then the latest past ones."""
    upcoming = sorted((e for e in events if e[2] >= today), key=lambda e: e[1])
    past = sorted((e for e in events if e[2] < today), key=lambda e: e[1], reverse=True)
    chosen = (upcoming + past)[:count]
    items = []
    for item, _, _ in chosen:
        speaker = item.get("speakerProfile") or item.get("hostProfile")
        landing = {}
        for key, value in item.items():
            if key == "hostProfile" or (key == "eventLink" and "speakerProfile" not in landing):
                landing["speakerProfile"] = speaker or {"label": "Women Coding Community"}
            landing[key] = value
        items.append(landing)
    return items


def write_json(path, data):
    """Write JSON the way the init-data files are formatted."""
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("events_yml", type=Path)
    parser.add_argument("--init-data", type=Path, default=Path("src/main/resources/init-data"))
    parser.add_argument("--today", default=dt.date.today().strftime("%Y%m%d"))
    parser.add_argument("--landing", type=int, default=2)
    args = parser.parse_args()

    raw = yaml.safe_load(args.events_yml.read_text(encoding="utf-8"))
    events = []
    for entry in raw:
        item, start = to_event(entry)
        events.append((item, start, clean(entry.get("expiration"))))
    events.sort(key=lambda e: e[1], reverse=True)
    items = [item for item, _, _ in events]

    events_file = args.init_data / "eventsPage.json"
    page = json.loads(events_file.read_text(encoding="utf-8"))
    page_size = page.get("metadata", {}).get("pagination", {}).get("pageSize", DEFAULT_PAGE_SIZE)
    page["metadata"] = {
        "pagination": {
            "totalItems": len(items),
            "totalPages": max(1, math.ceil(len(items) / page_size)),
            "currentPage": 1,
            "pageSize": page_size,
        }
    }
    page["data"] = {"items": items}
    write_json(events_file, page)

    landing_file = args.init_data / "landingPage.json"
    landing = json.loads(landing_file.read_text(encoding="utf-8"))
    landing["events"]["items"] = landing_items(events, args.today, args.landing)
    write_json(landing_file, landing)

    print(f"Imported {len(items)} events into {events_file}", file=sys.stderr)
    print(f"Landing page now shows {len(landing['events']['items'])} events", file=sys.stderr)


if __name__ == "__main__":
    main()
