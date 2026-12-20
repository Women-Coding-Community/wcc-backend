"""Tests for importing legacy mentor feedback."""

import importlib.util
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "import_mentor_feedback",
    Path(__file__).resolve().parent / "import_mentor_feedback.py",
)
import_mentor_feedback = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(import_mentor_feedback)


class ImportMentorFeedbackTest(unittest.TestCase):
    """Given platform records and legacy reviews, resolve safe feedback rows."""

    def setUp(self):
        self.platform_data = {
            "mentors": [{"id": 123, "fullName": "Sonali Goel"}],
            "members": [{"id": 456, "fullName": "Rajashree Munoli"}],
            "cycles": [
                {
                    "id": 2,
                    "year": 2024,
                    "type": "AD_HOC",
                    "start": "2024-05-01",
                    "end": "2024-06-30",
                }
            ],
        }
        self.mentor_names = {"8": "Sonali"}

    def test_should_resolve_named_review_and_preserve_date_and_rating(self):
        reviews = [
            {
                "index": 8,
                "feedback": [
                    {
                        "name": "Rajashree Munoli",
                        "score": 5,
                        "date": 20240520,
                        "type": "Ad-Hoc",
                        "feedback": "Helpful advice",
                    }
                ],
            }
        ]

        rows, skipped = import_mentor_feedback.import_rows(
            reviews, self.platform_data, self.mentor_names
        )

        self.assertEqual(skipped, [])
        self.assertEqual(
            rows,
            [
                {
                    "reviewer_id": 456,
                    "reviewee_id": 123,
                    "cycle_id": 2,
                    "rating": 5,
                    "feedback_text": "Helpful advice",
                    "year": 2024,
                    "source_date": "2024-05-20",
                }
            ],
        )

    def test_should_skip_unmapped_mentor_and_unresolved_reviewers(self):
        reviews = [
            {
                "index": 99,
                "feedback": [{"name": "Rajashree Munoli"}],
            },
            {
                "index": 8,
                "feedback": [
                    {"name": "Missing Person", "feedback": "Text"},
                    {"name": "Anonymous", "feedback": "Private text"},
                ],
            },
        ]

        rows, skipped = import_mentor_feedback.import_rows(
            reviews, self.platform_data, self.mentor_names
        )

        self.assertEqual(rows, [])
        self.assertEqual(len(skipped), 3)
        self.assertEqual(
            skipped[0]["reason"], "mentor not found, not active, or name is ambiguous"
        )
        self.assertEqual(skipped[1]["reason"], "mentee not found or full name is ambiguous")
        self.assertEqual(skipped[2]["reason"], "anonymous reviewer has no member ID")

    def test_should_build_feedback_api_payload(self):
        rows, _ = import_mentor_feedback.import_rows(
            [
                {
                    "index": 8,
                    "feedback": [
                        {
                            "name": "Rajashree Munoli",
                            "score": 5,
                            "date": 20240520,
                            "type": "Ad-Hoc",
                            "feedback": "Helpful mentor's advice",
                        }
                    ],
                }
            ],
            self.platform_data,
            self.mentor_names,
        )

        payload = import_mentor_feedback.feedback_payload(rows[0])

        self.assertEqual(
            payload,
            {
                "reviewerId": 456,
                "revieweeId": 123,
                "mentorshipCycleId": 2,
                "feedbackType": "MENTOR_REVIEW",
                "rating": 5,
                "feedbackText": "Helpful mentor's advice",
                "year": 2024,
                "isAnonymous": False,
            },
        )

    def test_should_keep_rows_without_a_date_with_no_year(self):
        rows, _ = import_mentor_feedback.import_rows(
            [
                {
                    "index": 8,
                    "feedback": [
                        {
                            "name": "Rajashree Munoli",
                            "score": 5,
                            "type": "Ad-Hoc",
                            "feedback": "Helpful advice",
                        }
                    ],
                }
            ],
            self.platform_data,
            self.mentor_names,
        )

        self.assertIsNone(rows[0]["year"])
        self.assertIsNone(rows[0]["source_date"])

    def test_should_not_plan_a_duplicate_and_should_approve_an_existing_pending_row(self):
        rows, _ = import_mentor_feedback.import_rows(
            [
                {
                    "index": 8,
                    "feedback": [
                        {
                            "name": "Rajashree Munoli",
                            "score": 5,
                            "date": 20240520,
                            "type": "Ad-Hoc",
                            "feedback": "Helpful advice",
                        }
                    ],
                }
            ],
            self.platform_data,
            self.mentor_names,
        )
        existing_feedback = [
            {
                "id": 91,
                "reviewerId": 456,
                "revieweeId": 123,
                "mentorshipCycleId": 2,
                "rating": 5,
                "feedbackText": "Helpful advice",
                "year": 2024,
                "isApproved": False,
            }
        ]

        plan = import_mentor_feedback.build_plan(rows, existing_feedback)

        self.assertEqual(plan[0]["action"], "approve_existing")
        self.assertEqual(plan[0]["feedbackId"], 91)

    def test_should_create_and_approve_feedback_using_api(self):
        class FakeApi:
            def __init__(self):
                self.calls = []

            def request(self, method, path, payload=None):
                self.calls.append((method, path, payload))
                return {"id": 91} if method == "POST" else None

        api = FakeApi()
        plan = [
            {
                "action": "create_and_approve",
                "payload": {"feedbackType": "MENTOR_REVIEW"},
            }
        ]

        result = import_mentor_feedback.apply_plan(api, plan)

        self.assertEqual(result, ["created_and_approved"])
        self.assertEqual(api.calls[0][0:2], ("POST", "/api/platform/v1/feedback"))
        self.assertEqual(
            api.calls[1][0:2],
            ("PATCH", "/api/platform/v1/feedback/91/approve"),
        )

    def test_should_reject_out_of_range_scores(self):
        reviews = [
            {
                "index": 8,
                "feedback": [
                    {
                        "name": "Rajashree Munoli",
                        "score": 0,
                        "type": "Ad-Hoc",
                        "feedback": "Text",
                    }
                ],
            }
        ]

        with self.assertRaisesRegex(ValueError, "between 1 and 5"):
            import_mentor_feedback.import_rows(
                reviews, self.platform_data, self.mentor_names
            )

    def test_should_extract_mentor_names_from_yaml_index_comments(self):
        names = import_mentor_feedback.extract_mentor_names(
            "- index: 8 # Sonali\n  feedback: []\n- index: 21 # Adeola\n"
        )

        self.assertEqual(names, {"8": "Sonali", "21": "Adeola"})

    def test_should_skip_ambiguous_cycle_match(self):
        platform_data = {
            **self.platform_data,
            "cycles": self.platform_data["cycles"]
            + [
                {
                    "id": 3,
                    "year": 2024,
                    "type": "AD_HOC",
                    "start": "2024-05-01",
                    "end": "2024-06-30",
                }
            ],
        }
        reviews = [
            {
                "index": 8,
                "feedback": [
                    {
                        "name": "Rajashree Munoli",
                        "score": 5,
                        "date": 20240520,
                        "type": "Ad-Hoc",
                        "feedback": "Helpful advice",
                    }
                ],
            }
        ]

        rows, skipped = import_mentor_feedback.import_rows(
            reviews, platform_data, self.mentor_names
        )

        self.assertEqual(rows, [])
        self.assertEqual(
            skipped[0]["reason"],
            "mentorship cycle 'Ad-Hoc' not found or is ambiguous",
        )


if __name__ == "__main__":
    unittest.main()
