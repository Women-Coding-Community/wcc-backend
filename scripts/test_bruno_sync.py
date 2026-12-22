#!/usr/bin/env python3
"""Unit tests for scripts/bruno_sync.py.

Run from the repository root:
  python3 -m unittest discover -s scripts -p "test_*.py" -v
"""

import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bruno_sync  # noqa: E402


def write_changes(changed):
    for path, text in changed.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")


def base_spec(paths, tags=None, schemas=None):
    return {
        "openapi": "3.0.1",
        "tags": tags or [],
        "paths": paths,
        "components": {"schemas": schemas or {}},
    }


class YamlHelperTest(unittest.TestCase):
    """Verify scalar quoting/unquoting and YAML body rendering helpers."""

    def test_should_keep_plain_scalar_for_simple_text(self):
        self.assertEqual(bruno_sync.scalar("Mentor"), "Mentor")
        self.assertEqual(bruno_sync.unscalar("Mentor"), "Mentor")

    def test_should_quote_yaml_reserved_words_and_special_strings(self):
        self.assertEqual(bruno_sync.scalar("true"), '"true"')
        self.assertEqual(bruno_sync.scalar("1"), '"1"')
        self.assertEqual(bruno_sync.scalar("key: value"), '"key: value"')
        self.assertEqual(bruno_sync.unscalar('"key: value"'), "key: value")
        self.assertEqual(bruno_sync.unscalar("'it''s'"), "it's")

    def test_should_escape_single_quotes_in_single_line_json_body(self):
        spec = bruno_sync.Spec(base_spec({}))
        operation = {
            "requestBody": {
                "content": {
                    "application/json": {
                        "schema": {"type": "string", "example": "Don't stop"},
                    }
                }
            }
        }
        rendered = bruno_sync.render_body(spec, operation)
        self.assertEqual(
            rendered,
            "  body:\n    type: json\n    data: '\"Don''t stop\"'\n",
        )
        data_line = rendered.splitlines()[2].split(": ", 1)[1]
        self.assertEqual(bruno_sync.unscalar(data_line), '"Don\'t stop"')

    def test_should_render_multipart_body_for_binary_and_text_fields(self):
        spec = bruno_sync.Spec(base_spec({}))
        operation = {
            "requestBody": {
                "content": {
                    "multipart/form-data": {
                        "schema": {
                            "type": "object",
                            "properties": {
                                "file": {"type": "string", "format": "binary"},
                                "label": {"type": "string"},
                            },
                        }
                    }
                }
            }
        }
        rendered = bruno_sync.render_body(spec, operation)
        self.assertIn("type: multipart-form", rendered)
        self.assertIn("name: file\n        type: file\n        value: []", rendered)
        self.assertIn("name: label\n        type: text\n        value: string", rendered)


class SpecMetadataTest(unittest.TestCase):
    """Verify deterministic property ordering and tag description merging."""

    def test_should_preserve_non_empty_tag_description_regardless_of_order(self):
        tags_empty_first = [
            {"name": "Feedback"},
            {"name": "Feedback", "description": "Feedback management APIs"},
        ]
        tags_empty_last = list(reversed(tags_empty_first))

        self.assertEqual(
            bruno_sync.Spec(base_spec({}, tags=tags_empty_first)).tags["Feedback"],
            "Feedback management APIs",
        )
        self.assertEqual(
            bruno_sync.Spec(base_spec({}, tags=tags_empty_last)).tags["Feedback"],
            "Feedback management APIs",
        )

    def test_should_pick_deterministic_description_when_multiple_non_empty_exist(self):
        tags = [
            {"name": "Pages: General", "description": "Pages and/or sections APIs"},
            {"name": "Pages: General", "description": "All other APIs"},
        ]
        self.assertEqual(
            bruno_sync.Spec(base_spec({}, tags=tags)).tags["Pages: General"],
            "All other APIs",
        )
        self.assertEqual(
            bruno_sync.Spec(base_spec({}, tags=list(reversed(tags)))).tags["Pages: General"],
            "All other APIs",
        )

    def test_should_order_required_properties_before_optional_alphabetically(self):
        doc = base_spec(
            {},
            schemas={
                "Item": {
                    "type": "object",
                    "required": ["zeta", "alpha"],
                    "properties": {
                        "optionalB": {"type": "string"},
                        "zeta": {"type": "string"},
                        "optionalA": {"type": "string"},
                        "alpha": {"type": "string"},
                    },
                }
            },
        )
        spec = bruno_sync.Spec(doc)
        self.assertEqual(
            list(spec.schemas["Item"]["properties"].keys()),
            ["alpha", "zeta", "optionalA", "optionalB"],
        )


class SyncWorkflowTest(unittest.TestCase):
    """Verify incremental syncing, hand-edit preservation, body transitions, and CLI exit codes."""

    def test_should_create_collection_and_be_idempotent(self):
        doc = base_spec(
            {
                "/api/platform/v1/items/{itemId}": {
                    "get": {
                        "operationId": "getItem",
                        "summary": "Get item",
                        "tags": ["Items"],
                        "security": [{"bearerAuth": []}],
                        "parameters": [
                            {
                                "name": "itemId",
                                "in": "path",
                                "required": True,
                                "schema": {"type": "integer"},
                            },
                            {
                                "name": "verbose",
                                "in": "query",
                                "required": False,
                                "schema": {"type": "boolean"},
                            },
                        ],
                        "responses": {"200": {"description": "OK"}},
                    }
                }
            },
            tags=[{"name": "Items", "description": "Item endpoints"}],
        )
        with tempfile.TemporaryDirectory() as tmp:
            collection = Path(tmp)
            changed, stale = bruno_sync.sync(bruno_sync.Spec(doc), collection)
            self.assertEqual(stale, [])
            write_changes(changed)

            request_file = collection / "Items" / "Get Item.yml"
            self.assertTrue(request_file.exists())
            content = request_file.read_text(encoding="utf-8")
            self.assertIn('url: "{{host}}/api/platform/v1/items/:itemId"', content)
            self.assertIn("auth: inherit", content)
            self.assertIn("disabled: true", content)

            changed_again, stale_again = bruno_sync.sync(bruno_sync.Spec(doc), collection)
            self.assertEqual(changed_again, {})
            self.assertEqual(stale_again, [])

    def test_should_refresh_generated_body_but_preserve_hand_edited_body(self):
        spec_v1 = base_spec(
            {
                "/api/platform/v1/notes": {
                    "post": {
                        "operationId": "createNote",
                        "tags": ["Notes"],
                        "requestBody": {
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "object",
                                        "properties": {"title": {"type": "string"}},
                                    }
                                }
                            }
                        },
                        "responses": {"201": {"description": "Created"}},
                    }
                },
                "/api/platform/v1/custom": {
                    "post": {
                        "operationId": "createCustom",
                        "tags": ["Notes"],
                        "requestBody": {
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "object",
                                        "properties": {"title": {"type": "string"}},
                                    }
                                }
                            }
                        },
                        "responses": {"201": {"description": "Created"}},
                    }
                },
            }
        )
        spec_v2 = base_spec(
            {
                "/api/platform/v1/notes": {
                    "post": {
                        "operationId": "createNote",
                        "tags": ["Notes"],
                        "requestBody": {
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "object",
                                        "properties": {
                                            "title": {"type": "string"},
                                            "priority": {"type": "integer"},
                                        },
                                    }
                                }
                            }
                        },
                        "responses": {"201": {"description": "Created"}},
                    }
                },
                "/api/platform/v1/custom": {
                    "post": {
                        "operationId": "createCustom",
                        "tags": ["Notes"],
                        "requestBody": {
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "object",
                                        "properties": {
                                            "title": {"type": "string"},
                                            "priority": {"type": "integer"},
                                        },
                                    }
                                }
                            }
                        },
                        "responses": {"201": {"description": "Created"}},
                    }
                },
            }
        )

        with tempfile.TemporaryDirectory() as tmp:
            collection = Path(tmp)
            changed, _ = bruno_sync.sync(bruno_sync.Spec(spec_v1), collection)
            write_changes(changed)

            custom_file = collection / "Notes" / "Create Custom.yml"
            custom_file.write_text(
                custom_file.read_text(encoding="utf-8").replace('"string"', '"My custom title"'),
                encoding="utf-8",
            )

            changed_v2, _ = bruno_sync.sync(bruno_sync.Spec(spec_v2), collection)
            write_changes(changed_v2)

            generated_text = (collection / "Notes" / "Create Note.yml").read_text(encoding="utf-8")
            self.assertIn('"priority": 1', generated_text)

            custom_text = custom_file.read_text(encoding="utf-8")
            self.assertIn('"My custom title"', custom_text)
            self.assertNotIn('"priority": 1', custom_text)

    def test_should_add_and_remove_body_when_endpoint_gains_or_loses_request_body(self):
        no_body_spec = base_spec(
            {
                "/api/platform/v1/items/{id}/activate": {
                    "patch": {
                        "operationId": "activateItem",
                        "tags": ["Items"],
                        "parameters": [
                            {
                                "name": "id",
                                "in": "path",
                                "required": True,
                                "schema": {"type": "integer"},
                            }
                        ],
                        "responses": {"200": {"description": "OK"}},
                    }
                }
            }
        )
        with_body_spec = base_spec(
            {
                "/api/platform/v1/items/{id}/activate": {
                    "patch": {
                        "operationId": "activateItem",
                        "tags": ["Items"],
                        "parameters": [
                            {
                                "name": "id",
                                "in": "path",
                                "required": True,
                                "schema": {"type": "integer"},
                            }
                        ],
                        "requestBody": {
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "object",
                                        "properties": {"reason": {"type": "string"}},
                                    }
                                }
                            }
                        },
                        "responses": {"200": {"description": "OK"}},
                    }
                }
            }
        )

        with tempfile.TemporaryDirectory() as tmp:
            collection = Path(tmp)
            changed, _ = bruno_sync.sync(bruno_sync.Spec(no_body_spec), collection)
            write_changes(changed)

            req_file = collection / "Items" / "Activate Item.yml"
            self.assertNotIn("  body:", req_file.read_text(encoding="utf-8"))

            changed_add, _ = bruno_sync.sync(bruno_sync.Spec(with_body_spec), collection)
            write_changes(changed_add)

            added_text = req_file.read_text(encoding="utf-8")
            self.assertIn('  body:\n    type: json\n    data: |-\n      {\n        "reason": "string"\n      }', added_text)
            lock = json.loads((collection / bruno_sync.LOCK_NAME).read_text(encoding="utf-8"))
            self.assertIn("PATCH /api/platform/v1/items/{}/activate", lock)

            changed_remove, _ = bruno_sync.sync(bruno_sync.Spec(no_body_spec), collection)
            write_changes(changed_remove)

            removed_text = req_file.read_text(encoding="utf-8")
            self.assertNotIn("  body:", removed_text)
            lock_after = json.loads((collection / bruno_sync.LOCK_NAME).read_text(encoding="utf-8"))
            self.assertNotIn("PATCH /api/platform/v1/items/{}/activate", lock_after)

    def test_should_report_stale_and_return_expected_cli_exit_codes(self):
        spec_with_ep = base_spec(
            {
                "/api/platform/v1/ping": {
                    "get": {
                        "operationId": "ping",
                        "tags": ["Health"],
                        "responses": {"200": {"description": "OK"}},
                    }
                }
            }
        )
        spec_empty = base_spec({})

        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            collection = tmp_path / "collection"
            collection.mkdir()
            spec_file = tmp_path / "spec.json"
            spec_file.write_text(json.dumps(spec_with_ep), encoding="utf-8")

            # --check fails without writing
            with mock.patch.object(
                sys, "argv", ["bruno_sync.py", str(spec_file), "--collection", str(collection), "--check"]
            ), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(bruno_sync.main(), 1)
            self.assertFalse((collection / "Health" / "Ping.yml").exists())

            # --fail-on-change writes files and exits 3
            with mock.patch.object(
                sys,
                "argv",
                ["bruno_sync.py", str(spec_file), "--collection", str(collection), "--fail-on-change"],
            ), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(bruno_sync.main(), 3)
            self.assertTrue((collection / "Health" / "Ping.yml").exists())

            # Second --fail-on-change exits 0 when up to date
            with mock.patch.object(
                sys,
                "argv",
                ["bruno_sync.py", str(spec_file), "--collection", str(collection), "--fail-on-change"],
            ), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(bruno_sync.main(), 0)

            # Removing endpoint reports stale and --prune deletes it
            spec_file.write_text(json.dumps(spec_empty), encoding="utf-8")
            with mock.patch.object(
                sys, "argv", ["bruno_sync.py", str(spec_file), "--collection", str(collection), "--prune"]
            ), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(bruno_sync.main(), 0)
            self.assertFalse((collection / "Health" / "Ping.yml").exists())


if __name__ == "__main__":
    unittest.main()
