#!/usr/bin/env python3
"""Sync the Bruno collection in `bruno/WCC Platform` with an OpenAPI document.

Normally run through scripts/bruno-sync.sh, which produces the document from the current source.

For every operation in the document the sync
  * creates a request file when the collection has none for that method and path;
  * refreshes the generated parts of existing files: URL, parameter list and `docs`.

Anything edited by hand is kept: name, order, headers, auth, scripts, parameter values and whether
a parameter is enabled. A request body is refreshed only while it is still exactly what the sync
generated; the hashes in `.openapi-sync.json` are how that is known.

Only the Python standard library is used, so it runs in hooks and CI without an install step.
"""

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_COLLECTION = ROOT / "bruno" / "WCC Platform"
LOCK_NAME = ".openapi-sync.json"
METHODS = ("get", "post", "put", "patch", "delete")
MAX_DEPTH = 6

# OpenAPI tag -> collection folder. Tags not listed get a folder named after the tag.
FOLDERS = {
    "Platform: Authentication": "Auth",
    "Pages: General": "CMS/Pages",
    "Pages: About Us": "CMS/About Us",
    "Pages: Mentorship": "CMS/Mentorship",
    "Pages: Programmes": "CMS/Programmes",
    "Pages: Event": "Events",
    "Platform: Pages": "CMS/Admin",
    "Platform: Program": "CMS/Admin",
    "Platform: Mentors": "Mentor",
    "Platform: Mentees": "Mentee",
    "Platform: Mentees Applications": "Applications",
    "Platform: Overall Members": "Members",
    "Platform: Mentorship Resources": "Resources",
}

SETTINGS = """settings:
  encodeUrl: true
  timeout: 0
  followRedirects: true
  maxRedirects: 5
  forwardAuthorizationHeader: false
"""


# --- YAML helpers -----------------------------------------------------------------------------


def scalar(value):
    """Render a string the way Bruno does: plain when unambiguous, double-quoted otherwise."""
    text = str(value)
    plain = re.fullmatch(r"[A-Za-z][^\n\"\\]*", text) and not re.search(r": |:$| #|\s$", text)
    if plain and text.lower() not in {"true", "false", "null", "yes", "no", "on", "off", "y", "n"}:
        return text
    return json.dumps(text, ensure_ascii=False)


def unscalar(text):
    text = text.strip()
    if text.startswith('"'):
        return json.loads(text)
    if text.startswith("'"):
        return text[1:-1].replace("''", "'")
    return text


def block(text, indent):
    pad = " " * indent
    return "\n".join(pad + line if line.strip() else "" for line in text.split("\n"))


def split_sections(text, indent=0):
    """Split YAML text into ordered (key, text) sections at one indentation level."""
    pattern = re.compile(rf"^ {{{indent}}}([A-Za-z][\w-]*):")
    sections = []
    for line in text.splitlines(keepends=True):
        match = pattern.match(line)
        if match:
            sections.append([match[1], line])
        elif sections:
            sections[-1][1] += line
        else:
            sections.append(["", line])
    return sections


def get_section(sections, key):
    return next((text for name, text in sections if name == key), None)


def set_section(sections, key, text, order):
    for section in sections:
        if section[0] == key:
            section[1] = text
            return
    position = order.index(key)
    for index, (name, _) in enumerate(sections):
        if name in order and order.index(name) > position:
            sections.insert(index, [key, text])
            return
    sections.append([key, text])


def join_sections(sections):
    return "".join(text for _, text in sections)


# --- OpenAPI helpers --------------------------------------------------------------------------


def order_properties(node):
    """Put the properties of every schema in a fixed order: required first, then by name.

    Properties that come from getters follow the JVM's reflection order, which changes between runs
    of the same build. Without this the sync would report changes at random.
    """
    if isinstance(node, list):
        for item in node:
            order_properties(item)
    elif isinstance(node, dict):
        for value in node.values():
            order_properties(value)
        properties = node.get("properties")
        if isinstance(properties, dict):
            required = node.get("required")
            required = required if isinstance(required, list) else []
            names = sorted(properties, key=lambda name: (name not in required, name))
            node["properties"] = {name: properties[name] for name in names}


class Spec:
    """Read access to the parts of an OpenAPI document the sync needs."""

    def __init__(self, document):
        self.document = document
        order_properties(document)
        self.schemas = document.get("components", {}).get("schemas", {})
        self.tags = {}
        for tag in document.get("tags", []):
            # springdoc can list a tag twice in varying order; sort to stay deterministic.
            name = tag["name"]
            text = tag.get("description", "")
            if text:
                self.tags[name] = min(self.tags[name], text) if self.tags.get(name) else text
            else:
                self.tags.setdefault(name, "")

    def operations(self):
        for path in sorted(self.document["paths"]):
            for method in METHODS:
                if method in self.document["paths"][path]:
                    yield method, path, self.document["paths"][path][method]

    def resolve(self, schema):
        if "$ref" in schema:
            name = schema["$ref"].rsplit("/", 1)[-1]
            return name, self.schemas.get(name, {})
        return None, schema

    def sample(self, schema, depth=0, seen=(), request=False):
        """Build an example value for a schema."""
        name, schema = self.resolve(schema or {})
        for key in ("example", "default"):
            if key in schema:
                return schema[key]
        if schema.get("enum"):
            return schema["enum"][0]
        for key in ("allOf", "oneOf", "anyOf"):
            if schema.get(key):
                return self.sample(schema[key][0], depth, seen, request)
        kind = schema.get("type")
        if isinstance(kind, list):
            kind = next((item for item in kind if item != "null"), None)
        too_deep = depth > MAX_DEPTH or (name and name in seen)
        if kind == "array":
            return [] if too_deep else [self.sample(schema.get("items"), depth, seen, request)]
        if kind == "object" or "properties" in schema:
            if too_deep:
                return {}
            return {
                field: self.sample(value, depth + 1, (*seen, name) if name else seen, request)
                for field, value in schema.get("properties", {}).items()
                if not (request and self.is_read_only(value))
            }
        if kind in ("integer", "number"):
            return schema.get("minimum", 1)
        if kind == "boolean":
            return True
        return {
            "email": "user@example.com",
            "date": "2026-01-31",
            "date-time": "2026-01-31T10:00:00Z",
            "uuid": "00000000-0000-0000-0000-000000000001",
            "uri": "https://example.com",
        }.get(schema.get("format"), "string")

    def is_read_only(self, schema):
        return schema.get("readOnly") or self.resolve(schema)[1].get("readOnly", False)

    def type_name(self, schema):
        name, resolved = self.resolve(schema or {})
        if name and "properties" in resolved:
            return name
        kind = resolved.get("type", "any")
        if isinstance(kind, list):
            kind = "/".join(kind)
        if kind == "array":
            return f"{self.type_name(resolved.get('items'))}[]"
        return f"{kind} ({resolved['format']})" if resolved.get("format") else kind

    def constraints(self, schema):
        """Describe a field: its text, allowed values and limits."""
        _, resolved = self.resolve(schema or {})
        parts = [resolved.get("description") or schema.get("description") or ""]
        values = resolved.get("enum") or self.resolve(resolved.get("items") or {})[1].get("enum")
        if values:
            parts.append("Allowed: " + ", ".join(f"`{value}`" for value in values))
        for key, label in (
            ("minimum", "min"),
            ("maximum", "max"),
            ("minLength", "min length"),
            ("maxLength", "max length"),
            ("minItems", "min items"),
            ("maxItems", "max items"),
            ("pattern", "pattern"),
            ("default", "default"),
        ):
            if key in resolved:
                parts.append(f"{label} `{resolved[key]}`")
        return cell("; ".join(part for part in parts if part))

    def models(self, schema, request=False):
        """Return every named object reachable from a schema, nearest first."""
        found, queue = {}, [schema or {}]
        while queue:
            name, resolved = self.resolve(queue.pop(0))
            if name in found:
                continue
            if name and "properties" in resolved:
                found[name] = resolved
            for value in resolved.get("properties", {}).values():
                if not (request and self.is_read_only(value)):
                    queue.append(value)
            for key in ("items", "additionalProperties"):
                if isinstance(resolved.get(key), dict):
                    queue.append(resolved[key])
        return found


def cell(text):
    return " ".join(str(text).split()).replace("|", "\\|")


def is_success(code):
    return code.startswith("2")


def requires_token(operation):
    return any("bearerAuth" in item for item in operation.get("security") or [])


def requires_key(path, operation):
    return path.startswith(("/api/cms/", "/api/platform/")) or any(
        "apiKey" in item for item in operation.get("security") or []
    )


def operation_key(method, path):
    """Identify an operation independently of how its path variables are named."""
    return f"{method.upper()} {re.sub(r'{[^}]+}|(?<=/):[^/]+', '{}', path)}"


def param_sample(spec, param):
    if "example" in param:
        value = param["example"]
    else:
        value = spec.sample(param.get("schema"))
    if isinstance(value, list):
        value = value[0] if value else ""
    if isinstance(value, dict):
        value = ""
    return str(value).lower() if isinstance(value, bool) else str(value)


# --- Rendering --------------------------------------------------------------------------------


def render_docs(spec, method, path, operation):
    """Write the documentation Swagger UI shows for an operation as Markdown."""
    out = [f"# {operation.get('summary') or operation['operationId']}", ""]
    out += [f"`{method.upper()} {path}`", ""]
    if operation.get("deprecated"):
        out += ["**Deprecated**", ""]
    if operation.get("description"):
        out += [operation["description"].strip(), ""]

    access = []
    if requires_key(path, operation):
        access.append("`X-API-KEY` header")
    if requires_token(operation):
        access.append("Bearer token (run `Auth/Login` first)")
    out += [f"**Access:** {' + '.join(access) or 'public'}", ""]

    params = [item for item in operation.get("parameters", []) if item["in"] in ("path", "query")]
    if params:
        out += ["## Parameters", "", "| Name | In | Type | Required | Description |"]
        out += ["|---|---|---|---|---|"]
        for param in params:
            schema = param.get("schema", {})
            details = "; ".join(
                part
                for part in (cell(param.get("description", "")), spec.constraints(schema))
                if part
            )
            required = "yes" if param.get("required") else "no"
            out.append(
                f"| `{param['name']}` | {param['in']} | {spec.type_name(schema)} "
                f"| {required} | {details} |"
            )
        out.append("")

    for media, content in operation.get("requestBody", {}).get("content", {}).items():
        schema = content.get("schema", {})
        out += ["## Request body", "", f"`{media}`: {spec.type_name(schema)}", ""]
        if "properties" in schema:
            out += render_fields(spec, schema)
        for name, model in spec.models(schema, request=True).items():
            out += [f"### {name}", "", *render_fields(spec, model)]

    out += ["## Responses", "", "| Status | Description | Body |", "|---|---|---|"]
    responses = operation.get("responses", {})
    for code in sorted(responses):
        schema = response_schema(responses[code])
        body = spec.type_name(schema) if schema else ""
        out.append(f"| {code} | {cell(responses[code].get('description', ''))} | {body} |")
    out.append("")

    for code in sorted(filter(is_success, responses)):
        schema = response_schema(responses[code])
        example = spec.sample(schema) if schema else None
        if isinstance(example, (dict, list)) and example not in ({}, [], [{}]):
            text = json.dumps(example, indent=2, ensure_ascii=False)
            out += [f"### Example {code} response", "", "```json", text, "```", ""]
    return "\n".join(line.rstrip() for line in "\n".join(out).split("\n")).strip()


def response_schema(response):
    for content in response.get("content", {}).values():
        if content.get("schema"):
            return content["schema"]
    return None


def render_fields(spec, model):
    required = model.get("required", [])
    out = ["| Field | Type | Required | Description |", "|---|---|---|---|"]
    for name, schema in model.get("properties", {}).items():
        if spec.is_read_only(schema):
            continue
        out.append(
            f"| `{name}` | {spec.type_name(schema)} | {'yes' if name in required else 'no'} "
            f"| {spec.constraints(schema)} |"
        )
    return [*out, ""]


def render_body(spec, operation):
    content = operation.get("requestBody", {}).get("content", {})
    if "multipart/form-data" in content:
        lines = ["  body:", "    type: multipart-form", "    data:"]
        properties = content["multipart/form-data"].get("schema", {}).get("properties", {})
        for name, schema in properties.items():
            binary = schema.get("format") == "binary"
            lines += [f"      - name: {scalar(name)}", f"        type: {'file' if binary else 'text'}"]
            value = "[]" if binary else scalar(spec.sample(schema))
            lines.append(f"        value: {value}")
        return "\n".join(lines) + "\n"
    for media, body in content.items():
        if "json" in media:
            data = spec.sample(body.get("schema"), request=True)
            text = json.dumps(data, indent=2, ensure_ascii=False)
            if "\n" not in text:
                quoted = f"'{text.replace(chr(39), chr(39) * 2)}'" if '"' in text else f'"{text}"'
                return f"  body:\n    type: json\n    data: {quoted}\n"
            return f"  body:\n    type: json\n    data: |-\n{block(text, 6)}\n"
    return None


def parse_params(text):
    """Read a Bruno `params:` section into {(type, name): fields}."""
    found = {}
    for item in re.split(r"^ {4}- ", text or "", flags=re.M)[1:]:
        fields = dict(re.findall(r"^ *(\w+): ?(.*)$", item, flags=re.M))
        fields = {key: unscalar(value) for key, value in fields.items()}
        found[fields.get("type", "query"), fields["name"]] = fields
    return found


def build_params(spec, operation, current):
    """Combine the documented parameters with the values already in the collection."""
    params = []
    for param in operation.get("parameters", []):
        if param["in"] not in ("path", "query"):
            continue
        known = current.get((param["in"], param["name"]))
        optional = param["in"] == "query" and not param.get("required")
        params.append(
            {
                "name": param["name"],
                "type": param["in"],
                "value": known.get("value", "") if known else param_sample(spec, param),
                "description": cell(param.get("description", "")),
                "disabled": known.get("disabled") == "true" if known else optional,
            }
        )
    return params


def render_params(params):
    lines = ["  params:"]
    for param in params:
        lines += [f"    - name: {scalar(param['name'])}", f"      value: {scalar(param['value'])}"]
        lines.append(f"      type: {param['type']}")
        if param["description"]:
            lines.append(f"      description: {scalar(param['description'])}")
        if param["disabled"]:
            lines.append("      disabled: true")
    return "\n".join(lines) + "\n"


def render_url(path, params):
    url = "{{host}}" + re.sub(r"{([^}]+)}", r":\1", path)
    query = "&".join(
        f"{param['name']}={param['value']}"
        for param in params
        if param["type"] == "query" and not param["disabled"]
    )
    return f"  url: {json.dumps(url + ('?' + query if query else ''), ensure_ascii=False)}\n"


def render_request(spec, name, seq, method, path, operation):
    """Render a complete new request file."""
    params = build_params(spec, operation, {})
    body = render_body(spec, operation)
    headers = [("accept", "*/*")]
    if requires_key(path, operation):
        headers.append(("X-API-KEY", "{{process.env.API_KEY}}"))
    if body and "type: json" in body:
        headers.append(("Content-Type", "application/json"))

    text = f"info:\n  name: {scalar(name)}\n  type: http\n  seq: {seq}\n\n"
    text += f"http:\n  method: {method.upper()}\n{render_url(path, params)}  headers:\n"
    for key, value in headers:
        text += f"    - name: {key}\n      value: {scalar(value)}\n"
    text += render_params(params) if params else ""
    text += body or ""
    text += "  auth: inherit\n" if requires_token(operation) else ""
    return f"{text}\n{SETTINGS}\n{render_docs_section(render_docs(spec, method, path, operation))}"


def render_docs_section(docs):
    return f"docs: |-\n{block(docs, 2)}\n"


HTTP_ORDER = ["method", "url", "headers", "params", "body", "auth"]
TOP_ORDER = ["info", "http", "runtime", "settings", "examples", "docs"]


def digest(text):
    return hashlib.sha256(text.strip().encode()).hexdigest()[:16]


def update_request(text, spec, method, path, operation, body_hash):
    """Refresh the generated parts of an existing request file."""
    sections = split_sections(text)
    http = split_sections(get_section(sections, "http"), indent=2)

    current = parse_params(get_section(http, "params"))
    params = build_params(spec, operation, current)
    set_section(http, "url", render_url(path, params), HTTP_ORDER)
    if params:
        # Bruno may quote values differently when it saves a file; only rewrite real changes.
        if parse_params(render_params(params)) != current:
            set_section(http, "params", render_params(params), HTTP_ORDER)
    else:
        http = [section for section in http if section[0] != "params"]

    body = get_section(http, "body")
    generated = render_body(spec, operation)
    if body and generated and digest(body) == body_hash:
        trailing = body[len(body.rstrip("\n")) + 1 :]
        set_section(http, "body", generated + trailing, HTTP_ORDER)
    elif not body and generated and body_hash is None:
        set_section(http, "body", generated, HTTP_ORDER)
        body_index = next(i for i, section in enumerate(http) if section[0] == "body")
        if body_index:
            http[body_index - 1][1] = http[body_index - 1][1].rstrip("\n") + "\n"
    elif body and not generated and digest(body) == body_hash:
        http = [section for section in http if section[0] != "body"]

    http_text = join_sections(http).rstrip("\n") + "\n\n"
    set_section(sections, "http", http_text, TOP_ORDER)
    docs = render_docs_section(render_docs(spec, method, path, operation))
    set_section(sections, "docs", docs, TOP_ORDER)
    index = next(i for i, section in enumerate(sections) if section[0] == "docs")
    if index:
        sections[index - 1][1] = sections[index - 1][1].rstrip("\n") + "\n\n"
    return join_sections(sections)


# --- Sync -------------------------------------------------------------------------------------


def request_name(operation):
    """Turn an operationId into a title, dropping springdoc's `_1` de-duplication suffix."""
    words = re.sub(r"_\d+$", "", operation["operationId"])
    words = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", words)
    return words[:1].upper() + words[1:]


def folder_for(operation):
    tag = (operation.get("tags") or ["Other"])[0]
    default = re.sub(r"^(Platform|Pages): ", "", tag)
    return tag, FOLDERS.get(tag, re.sub(r'[\\/:*?"<>|]', "-", default))


def read_request(path):
    """Return the operation key and sequence number of a request file, or None."""
    sections = split_sections(path.read_text(encoding="utf-8"))
    http = get_section(sections, "http")
    if not http:
        return None
    fields = {key: text.split(":", 1)[1] for key, text in split_sections(http, indent=2) if key}
    url = unscalar(fields.get("url", '""')).split("?")[0]
    if "/api/" not in url and "/actuator" not in url:
        return None
    url = re.sub(r"^({{[^}]+}}|https?://[^/]+)", "", url)
    seq = re.search(r"^  seq: (\d+)", get_section(sections, "info") or "", flags=re.M)
    method = unscalar(fields.get("method", "GET")).lower()
    return operation_key(method, url), int(seq[1]) if seq else 0


def folder_file(name, seq, description):
    text = f"info:\n  name: {scalar(name)}\n  type: folder\n  seq: {seq}\n\nrequest:\n  auth: inherit\n"
    if description:
        text += f"\ndocs:\n  content: {scalar(description)}\n  type: text/markdown\n"
    return text


def sync(spec, collection):
    """Compute the desired files. Returns (files to write, stale request files)."""
    lock_path = collection / LOCK_NAME
    lock = json.loads(lock_path.read_text()) if lock_path.exists() else {}
    before = {
        path: path.read_text(encoding="utf-8")
        for path in sorted(collection.rglob("*.yml"))
        if "node_modules" not in path.parts and "environments" not in path.parts
    }
    after = dict(before)

    existing = {}
    for path in before:
        if path.name not in ("folder.yml", "opencollection.yml"):
            request = read_request(path)
            if request:
                existing.setdefault(request[0], []).append(path)

    hashes = {}
    documented = set()
    for method, path, operation in spec.operations():
        key = operation_key(method, path)
        documented.add(key)
        if key not in existing:
            target = new_request(spec, collection, after, method, path, operation)
            after_text = after[target]
            body = get_section(split_sections(get_section(split_sections(after_text), "http"), 2), "body")
            if body:
                hashes[key] = digest(body)
            continue
        for target in existing[key]:
            after[target] = update_request(
                before[target], spec, method, path, operation, lock.get(key)
            )
        generated = render_body(spec, operation)
        if generated:
            if any(generated.strip() in after[target] for target in existing[key]):
                hashes[key] = digest(generated)
            elif key in lock:
                hashes[key] = lock[key]

    stale = [path for key, paths in existing.items() if key not in documented for path in paths]
    after[lock_path] = json.dumps(hashes, indent=2, sort_keys=True) + "\n"
    if lock_path.exists():
        before[lock_path] = lock_path.read_text()
    changed = {path: text for path, text in after.items() if before.get(path) != text}
    return changed, stale


def new_request(spec, collection, files, method, path, operation):
    tag, folder_name = folder_for(operation)
    folder = collection
    parts = folder_name.split("/")
    for index, part in enumerate(parts):
        parent, folder = folder, folder / part
        marker = folder / "folder.yml"
        if marker not in files:
            seq = max(
                [0]
                + [
                    int(match[1])
                    for file, text in files.items()
                    if file.name == "folder.yml" and file.parent.parent == parent
                    for match in [re.search(r"^  seq: (\d+)", text, flags=re.M)]
                    if match
                ]
            )
            last = index == len(parts) - 1
            files[marker] = folder_file(part, seq + 1, spec.tags.get(tag) if last else "")

    name = request_name(operation)
    target = folder / f"{name}.yml"
    taken = {str(file).lower() for file in files}
    if str(target).lower() in taken:
        suffix = [part for part in path.split("/") if part and not part.startswith("{")][-1]
        name = f"{name} ({suffix})"
        target = folder / f"{name}.yml"
    if str(target).lower() in {str(file).lower() for file in files}:
        raise SystemExit(f"Two operations map to {target}; give one a distinct operationId")
    seqs = [
        int(match[1])
        for file, text in files.items()
        if file.parent == folder and file.name != "folder.yml"
        for match in [re.search(r"^  seq: (\d+)", text, flags=re.M)]
        if match
    ]
    files[target] = render_request(spec, name, max(seqs, default=0) + 1, method, path, operation)
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    parser.add_argument("spec", type=Path, help="OpenAPI document (JSON)")
    parser.add_argument("--collection", type=Path, default=DEFAULT_COLLECTION)
    parser.add_argument(
        "--check", action="store_true", help="write nothing; exit 1 if the collection is outdated"
    )
    parser.add_argument(
        "--prune", action="store_true", help="delete requests whose endpoint no longer exists"
    )
    parser.add_argument(
        "--fail-on-change",
        action="store_true",
        help="write changes, then exit 3 if anything changed or is stale (used by pre-commit)",
    )
    args = parser.parse_args()

    spec = Spec(json.loads(args.spec.read_text(encoding="utf-8")))
    changed, stale = sync(spec, args.collection)

    for path, text in sorted(changed.items()):
        print(f"{'update' if path.exists() else 'create'}  {path.relative_to(args.collection)}")
        if not args.check:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
    for path in sorted(stale):
        delete = args.prune and not args.check
        print(f"{'delete' if delete else 'stale '}  {path.relative_to(args.collection)}")
        if delete:
            path.unlink()
    if stale and not args.prune:
        print("Stale requests call endpoints that no longer exist; run with --prune to delete them.")

    if not changed and not stale:
        print("Bruno collection is up to date.")
    elif args.check:
        print("Bruno collection is outdated. Run ./scripts/bruno-sync.sh and commit the result.")
        return 1
    elif args.fail_on_change:
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
