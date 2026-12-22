"""Tests for importing mentorship feedback form responses."""

import csv
import importlib.util
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "import_mentor_feedback",
    Path(__file__).resolve().parent / "import_mentor_feedback.py",
)
importer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(importer)

LONG_TERM_HEADERS = [
    "Timestamp",
    "Full Name (please use the name you have registered with us as a 2026 mentee)",
    "Email",
    "Your Mentor's Name",
    "How often did you meet with your mentor?",
    "How satisfied were you with the sessions you had with your mentor?",
    "Please share some overall feedback about your mentor. ",
    "Can we share your feedback on our website as part of the mentor's profile?",
    "My overall experience was positive.",
    "Please share more details about your ratings above.\n\nPlease feel free to highlight",
    "Please share your suggestions on areas for improvement for the mentorship programme.",
    "Please share more details on the sessions and how they contributed to your overall",
]

AD_HOC_HEADERS = [
    "Timestamp",
    "Full Name",
    "Email",
    "The Ad-Hoc month you applied for?",
    "Your Mentor's Name",
    "Did the session happen?",
    "How satisfied were you with the session overall?",
    "Please share some overall feedback about the mentor.",
    "Can we share your feedback as part of the mentor's profile on our website?",
    "My overall experience with the programme was positive.\n\ni.e., the application",
    "Please share more details about your ratings above.",
    "Please share your suggestions on areas for improvement for the mentorship programme.",
    "Please share more details on how the session went and how/if it helped with the goal(s)",
]

MENTOR_HEADERS = [
    "Timestamp",
    "Full Name (please use the name you have with us as a mentor)",
    "Email",
    "How many long-term mentees did you have?",
    "Please share details on the sessions with your mentee(s) overall?",
    "My overall experience was positive",
    "Please share more details about your ratings above.",
    "Please share your suggestions on areas for improvement for the mentorship programme.",
]


class ImportMentorFeedbackTest(unittest.TestCase):
    """Given form exports and platform data, resolve feedback rows safely."""

    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        original_min = importer.MIN_TEXT_LENGTH
        importer.MIN_TEXT_LENGTH = 1
        self.addCleanup(setattr, importer, "MIN_TEXT_LENGTH", original_min)
        self.platform_data = {
            "mentors": [
                {"id": 10, "fullName": "Ana Nogal"},
                {"id": 11, "fullName": "Ying Liu"},
            ],
            "members": [
                {"id": 10, "fullName": "Ana Nogal", "email": "ana@example.com"},
                {"id": 11, "fullName": "Ying Liu", "email": "ying@example.com"},
                {"id": 20, "fullName": "Jane Doe", "email": "jane@example.com"},
            ],
            "cycles": [
                {"id": 1, "year": 2026, "month": "march", "type": "LONG_TERM"},
                {"id": 2, "year": 2026, "month": "july", "type": "AD_HOC"},
                {"id": 3, "year": 2026, "month": "september", "type": "AD_HOC"},
            ],
            "existing_feedback": [],
        }

    def tearDown(self):
        self.directory.cleanup()

    def write_csv(self, headers, *rows):
        path = Path(self.directory.name) / f"form-{len(list(Path(self.directory.name).iterdir()))}.csv"
        with open(path, "w", encoding="utf-8", newline="") as handle:
            writer = csv.writer(handle)
            writer.writerow(headers)
            writer.writerows(rows)
        return path

    def import_file(self, path, mentor_emails=None):
        kind, records = importer.read_form(path)
        rows, skipped = importer.build_rows(
            kind, records, self.platform_data, mentor_emails or {}
        )
        return kind, rows, skipped

    def long_term_row(self, email="JANE@example.com ", mentor="Ana Nogal", consent="Yes, sure"):
        return [
            "8/31/2026 12:49:20", "Jane Doe", email, mentor, "Weekly", "5",
            "Ana was great.", consent, "4", "Well organised.", "-",
        ]

    def test_should_import_long_term_review_and_programme_feedback_by_email(self):
        kind, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row())
        )

        self.assertEqual(kind, importer.LONG_TERM_MENTEE)
        self.assertEqual(skipped, [])
        review, program = rows
        self.assertEqual(
            importer.feedback_payload(review),
            {
                "reviewerId": 20,
                "revieweeId": 10,
                "mentorshipCycleId": 1,
                "feedbackType": "MENTOR_REVIEW",
                "rating": 5,
                "feedbackText": "Ana was great.",
                "year": 2026,
                "isAnonymous": False,
            },
        )
        self.assertEqual(program["type"], "MENTORSHIP_PROGRAM")
        self.assertEqual(program["rating"], 4)
        self.assertEqual(program["text"], "Well organised.")

    def test_should_import_anonymous_review_when_consent_is_anonymous(self):
        _, rows, _ = self.import_file(
            self.write_csv(
                LONG_TERM_HEADERS, self.long_term_row(consent="Yes, only anonymously")
            )
        )

        self.assertTrue(rows[0]["anonymous"])

    def test_should_plan_review_without_website_consent_as_not_published(self):
        _, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(consent="No, thank you"))
        )

        self.assertEqual(skipped, [])
        review, program = rows
        self.assertTrue(review["not_published"])
        self.assertFalse(review["anonymous"])
        self.assertFalse(program["not_published"])
        plan = importer.build_plan(rows, [])
        self.assertEqual(
            [item["action"] for item in plan], ["create_not_published", "create"]
        )

    def test_should_unpublish_a_pending_review_without_consent_but_leave_moderated_ones(self):
        _, rows, _ = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(consent="No, thank you"))
        )
        existing = {
            "id": 5,
            "reviewerId": 20,
            "revieweeId": 10,
            "mentorshipCycleId": 1,
            "year": 2026,
            "feedbackType": "MENTOR_REVIEW",
            "feedbackText": "Ana was great.",
        }

        def action_for(**status):
            return importer.build_plan(rows[:1], [{**existing, **status}])[0]["action"]

        self.assertEqual(action_for(status="PENDING"), "unpublish_existing")
        self.assertEqual(action_for(isApproved=False), "unpublish_existing")
        self.assertEqual(action_for(status="NOT_PUBLISHED"), "already_imported")
        self.assertEqual(action_for(status="APPROVED"), "already_imported")

    def test_should_skip_everything_when_reviewer_email_is_not_a_member(self):
        _, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(email="nobody@example.com"))
        )

        self.assertEqual(rows, [])
        self.assertEqual(len(skipped), 2)
        self.assertTrue(all("no member with email" in s["reason"] for s in skipped))

    def test_should_skip_review_when_mentor_name_does_not_match(self):
        _, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(mentor="Unknown Person"))
        )

        self.assertEqual([row["type"] for row in rows], ["MENTORSHIP_PROGRAM"])
        self.assertEqual(
            skipped[0]["reason"], "mentor 'Unknown Person': no mentor with this name"
        )

    def test_should_resolve_mentor_by_email_override(self):
        _, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(mentor="Ying (mentor)")),
            mentor_emails=importer.parse_mentor_emails(["Ying (mentor)=YING@example.com"]),
        )

        self.assertEqual(skipped, [])
        self.assertEqual(rows[0]["reviewee_id"], 11)

    def test_should_resolve_mentor_by_unique_first_name(self):
        _, rows, _ = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(mentor=" ana "))
        )

        self.assertEqual(rows[0]["reviewee_id"], 10)

    def test_should_match_ad_hoc_cycle_by_month_and_read_day_first_timestamps(self):
        path = self.write_csv(
            AD_HOC_HEADERS,
            ["13/11/2026 16:01:55", "Jane Doe", "jane@example.com", "September", "Ying Liu",
             "Yes", "4", "Ying was clear.", "Yes, sure", "5", "Easy application.", ""],
            ["10/11/2026 11:04:54", "Jane Doe", "jane@example.com", "October", "Ana Nogal",
             "Yes", "5", "Ana helped.", "Yes, sure", "5", "Good.", ""],
        )

        kind, rows, skipped = self.import_file(path)

        self.assertEqual(kind, importer.AD_HOC_MENTEE)
        self.assertEqual(rows[0]["cycle_id"], 3)
        self.assertEqual(rows[0]["submitted"], "2026-11-13T16:01:55")
        self.assertEqual(len(skipped), 2)
        self.assertTrue(all("no single AD_HOC October 2026 cycle" in s["reason"] for s in skipped))

    def test_should_import_mentor_form_as_programme_feedback_joining_answers(self):
        path = self.write_csv(
            MENTOR_HEADERS,
            ["8/31/2026 12:48:00", "Ana Nogal", "ana@example.com", "2",
             "Sessions went well.", "5", "N/A", "More meetups."],
        )

        kind, rows, skipped = self.import_file(path)

        self.assertEqual(kind, importer.MENTOR_OVERALL)
        self.assertEqual(skipped, [])
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["reviewer_id"], 10)
        self.assertEqual(rows[0]["text"], "Sessions went well.\n\nMore meetups.")

    def test_should_pad_short_texts_to_200_and_import_them_as_not_published(self):
        importer.MIN_TEXT_LENGTH = 200

        _, rows, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row())
        )

        self.assertEqual(skipped, [])
        review, program = rows
        self.assertEqual(
            review["text"],
            "Ana was great.\n\n(Imported from the feedback form; the original answer was "
            "shorter than 200 characters.) ".ljust(200, "."),
        )
        self.assertEqual(len(review["text"].strip()), 200)
        self.assertEqual(len(program["text"].strip()), 200)
        self.assertTrue(review["padded"] and program["padded"])
        self.assertTrue(review["not_published"] and program["not_published"])
        plan = importer.build_plan(rows, [])
        self.assertEqual({item["action"] for item in plan}, {"create_not_published"})
        self.assertEqual(
            importer.summarize(plan, []),
            {
                "MENTORSHIP_PROGRAM create_not_published (text padded to 200 characters)": 1,
                "MENTOR_REVIEW create_not_published (text padded to 200 characters)": 1,
            },
        )

    def test_should_not_pad_texts_that_are_long_enough(self):
        importer.MIN_TEXT_LENGTH = 200
        text = "x" * 200

        self.assertEqual(importer.pad_short_text(f"  {text}  "), (text, False))

    def test_should_keep_the_whole_note_when_text_is_just_under_the_minimum(self):
        importer.MIN_TEXT_LENGTH = 200
        text = "x" * 199

        padded, was_padded = importer.pad_short_text(text)

        self.assertTrue(was_padded)
        self.assertTrue(padded.startswith(text + "\n\n(Imported from the feedback form"))
        self.assertTrue(padded.endswith("characters.)"))
        self.assertGreaterEqual(len(padded.strip()), 200)

    def test_should_cut_texts_longer_than_the_platform_maximum(self):
        text, adjustment = importer.fit_text("x" * 5001 + " tail")

        self.assertEqual((text, adjustment), ("x" * 5000, "truncated"))
        self.assertEqual(importer.fit_text("x" * 5000), ("x" * 5000, None))

    def test_should_keep_cut_texts_pending_and_label_them_in_the_summary(self):
        row = self.long_term_row()
        row[6] = "y" * 6000
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, row))

        plan = importer.build_plan(rows[:1], [])

        self.assertEqual(len(plan[0]["payload"]["feedbackText"]), 5000)
        self.assertEqual(plan[0]["action"], "create")
        self.assertEqual(
            importer.summarize(plan, []),
            {"MENTOR_REVIEW create (text cut to 5000 characters)": 1},
        )

    def test_should_import_empty_texts_with_a_note_as_not_published(self):
        importer.MIN_TEXT_LENGTH = 200
        row = self.long_term_row()
        row[6] = ""
        row[9] = "N/A"
        row[10] = "-"
        _, rows, skipped = self.import_file(self.write_csv(LONG_TERM_HEADERS, row))

        self.assertEqual(skipped, [])
        for fitted in rows:
            self.assertTrue(fitted["text"].startswith(importer.EMPTY_NOTE))
            self.assertEqual(len(fitted["text"]), 200)
            self.assertEqual(fitted["text_adjustment"], "empty")
            self.assertTrue(fitted["not_published"])

    def test_should_import_a_repeated_submission_once_when_date_and_text_match(self):
        row = self.long_term_row()
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, row, row))

        kept, duplicates = importer.drop_duplicate_submissions(rows)

        self.assertEqual(len(kept), 2)
        self.assertEqual(len(duplicates), 2)
        self.assertIn("same date and text", duplicates[0]["reason"])
        self.assertEqual(
            importer.summarize([], duplicates),
            {
                "MENTORSHIP_PROGRAM skipped: duplicate": 1,
                "MENTOR_REVIEW skipped: duplicate": 1,
            },
        )

    def test_should_keep_same_text_sent_on_another_date(self):
        first = self.long_term_row()
        second = self.long_term_row()
        second[0] = "9/1/2026 10:00:00"
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, first, second))

        kept, duplicates = importer.drop_duplicate_submissions(rows)

        self.assertEqual((len(kept), len(duplicates)), (4, 0))

    def test_should_create_only_the_copies_missing_from_the_platform(self):
        first = self.long_term_row()
        second = self.long_term_row()
        second[0] = "9/1/2026 10:00:00"
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, first, second))
        reviews = [row for row in rows if row["type"] == "MENTOR_REVIEW"]
        existing = [{**importer.feedback_payload(reviews[0]), "id": 1, "status": "PENDING"}]

        plan = importer.build_plan(reviews, existing)

        self.assertEqual([item["action"] for item in plan], ["already_imported", "create"])

    def test_should_not_mix_up_identical_texts_from_different_reviewers(self):
        payload = {"feedbackType": "MENTORSHIP_PROGRAM", "mentorshipCycleId": 1, "year": 2026,
                   "feedbackText": "Same.", "isAnonymous": False}

        self.assertNotEqual(
            importer.feedback_key({**payload, "reviewerId": 1}),
            importer.feedback_key({**payload, "reviewerId": 2}),
        )
        self.assertEqual(
            importer.feedback_key({**payload, "reviewerId": 1, "isAnonymous": True}),
            importer.feedback_key({**payload, "reviewerId": None, "isAnonymous": True}),
        )

    def test_should_recognise_a_padded_text_that_was_already_imported(self):
        importer.MIN_TEXT_LENGTH = 200
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, self.long_term_row()))
        existing = [{**importer.feedback_payload(rows[0]), "status": "NOT_PUBLISHED"}]

        plan = importer.build_plan(rows[:1], existing)

        self.assertEqual(plan[0]["action"], "already_imported")

    def test_should_join_session_details_and_overall_mentor_feedback_in_the_review(self):
        row = self.long_term_row() + ["Sessions were focused."]
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, row))

        self.assertEqual(rows[0]["text"], "Sessions were focused.\n\nAna was great.")

    def test_should_join_ad_hoc_session_details_and_skip_placeholders(self):
        base = ["13/11/2026 16:01:55", "Jane Doe", "jane@example.com", "September", "Ana Nogal",
                "Yes", "4", "Good mentor.", "Yes, sure", "5", "Fine.", ""]
        _, rows, _ = self.import_file(
            self.write_csv(AD_HOC_HEADERS, base + ["It helped with my CV."], base + ["N/A"])
        )

        reviews = [row["text"] for row in rows if row["type"] == "MENTOR_REVIEW"]
        self.assertEqual(reviews, ["It helped with my CV.\n\nGood mentor.", "Good mentor."])

    def test_should_import_every_submission_from_the_same_reviewer(self):
        first = self.long_term_row()
        second = self.long_term_row()
        second[0] = "9/1/2026 10:00:00"
        second[6] = "Another review."
        _, rows, skipped = self.import_file(self.write_csv(LONG_TERM_HEADERS, first, second))

        plan = importer.build_plan(rows, [])

        self.assertEqual(skipped, [])
        self.assertEqual(len(plan), 4)
        self.assertEqual({item["action"] for item in plan}, {"create"})
        reviews = [i["payload"]["feedbackText"] for i in plan if i["payload"]["feedbackType"] == "MENTOR_REVIEW"]
        self.assertEqual(sorted(reviews), ["Ana was great.", "Another review."])

    def test_should_plan_create_and_skip_already_imported_feedback(self):
        _, rows, _ = self.import_file(self.write_csv(LONG_TERM_HEADERS, self.long_term_row()))
        review, program = rows
        existing = [
            {
                "id": 7,
                "reviewerId": 20,
                "year": 2026,
                "revieweeId": 10,
                "mentorshipCycleId": 1,
                "feedbackType": "MENTOR_REVIEW",
                "feedbackText": " Ana was great. ",
                "isApproved": False,
            }
        ]

        plan = importer.build_plan([review, program], existing)

        self.assertEqual(plan[0]["action"], "already_imported")
        self.assertEqual(plan[0]["feedbackId"], 7)
        self.assertEqual(plan[1]["action"], "create")

    def test_should_create_feedback_unpublish_without_consent_and_never_approve(self):
        calls = []

        class FakeApi:
            def request(self, method, path, payload=None):
                calls.append((method, path))
                return {"id": 99} if method == "POST" else None

        plan = [
            {"action": "create", "source": "a", "payload": {}},
            {"action": "create_not_published", "source": "b", "payload": {}},
            {"action": "unpublish_existing", "source": "c", "payload": {}, "feedbackId": 7},
            {"action": "already_imported", "source": "d", "payload": {}},
        ]

        results = importer.apply_plan(FakeApi(), plan)

        self.assertEqual(
            calls,
            [
                ("POST", "/api/platform/v1/feedback"),
                ("POST", "/api/platform/v1/feedback"),
                ("PATCH", "/api/platform/v1/feedback/99/unpublish"),
                ("PATCH", "/api/platform/v1/feedback/7/unpublish"),
            ],
        )
        self.assertEqual({result["status"] for result in results}, {"done"})

    def test_should_record_a_rejected_item_and_continue_with_the_rest(self):
        class FakeApi:
            def __init__(self):
                self.posts = 0

            def request(self, method, path, payload=None):
                self.posts += 1
                if self.posts == 1:
                    raise RuntimeError("POST failed: error: 400 - too short")
                return {"id": 5}

        plan = [
            {"action": "create", "source": "a", "payload": {}},
            {"action": "create", "source": "b", "payload": {}},
        ]

        results = importer.apply_plan(FakeApi(), plan)

        self.assertEqual([r["status"] for r in results], ["failed", "done"])
        self.assertIn("400", results[0]["error"])
        self.assertEqual(results[1]["feedbackId"], 5)

    def test_should_stop_on_an_authentication_error(self):
        class FakeApi:
            def request(self, method, path, payload=None):
                raise RuntimeError("POST failed: error: 403 - forbidden")

        with self.assertRaisesRegex(RuntimeError, "403"):
            importer.apply_plan(FakeApi(), [{"action": "create", "source": "a", "payload": {}}])

    def test_should_reject_unknown_forms_and_bad_mentor_overrides(self):
        with self.assertRaises(ValueError):
            importer.read_form(self.write_csv(["Timestamp", "Email"], ["x", "y"]))
        with self.assertRaises(ValueError):
            importer.parse_mentor_emails(["Ana Nogal"])

    def test_should_report_who_sent_a_skipped_response_and_what_they_answered(self):
        _, _, skipped = self.import_file(
            self.write_csv(LONG_TERM_HEADERS, self.long_term_row(email="nobody@example.com"))
        )

        review = next(item for item in skipped if item["type"] == "MENTOR_REVIEW")
        program = next(item for item in skipped if item["type"] == "MENTORSHIP_PROGRAM")
        self.assertEqual(review["reason"], "no member with email nobody@example.com")
        self.assertEqual(review["reviewer_name"], "Jane Doe")
        self.assertEqual(review["reviewer_email"], "nobody@example.com")
        self.assertEqual(review["reviewer_role"], "mentee")
        self.assertEqual(review["mentor_name"], "Ana Nogal")
        self.assertEqual(review["text"], "Ana was great.")
        self.assertIn("consent", review)
        self.assertEqual(program["form"], importer.LONG_TERM_MENTEE)
        self.assertTrue(program["text"])
        self.assertNotIn("consent", program)

    def test_should_report_mentor_form_reviewer_details_when_skipped(self):
        _, records = importer.read_form(
            self.write_csv(
                MENTOR_HEADERS,
                ["8/31/2026 13:00:00", "Bea Lu", "bea@example.com", "1", "Fine.", "4", "", ""],
            )
        )

        _, skipped = importer.build_rows(
            importer.MENTOR_OVERALL, records, self.platform_data, {}
        )

        self.assertEqual(skipped[0]["reviewer_role"], "mentor")
        self.assertEqual(skipped[0]["reviewer_name"], "Bea Lu")
        self.assertEqual(skipped[0]["reviewer_email"], "bea@example.com")
        self.assertNotIn("mentor_name", skipped[0])

    def unmatched(self, *rows, headers=LONG_TERM_HEADERS):
        kind, records = importer.read_form(self.write_csv(headers, *rows))
        return importer.find_unmatched(kind, records, self.platform_data, {})

    def test_should_list_unmatched_mentor_with_mentee_name_and_email(self):
        unmatched = self.unmatched(
            self.long_term_row(mentor="Unknown Person"), self.long_term_row()
        )

        self.assertEqual(
            unmatched,
            [
                {
                    "problem": "mentor not found",
                    "reason": "no mentor with this name",
                    "mentor_name": "Unknown Person",
                    "mentor_email": "",
                    "mentee_name": "Jane Doe",
                    "mentee_email": "JANE@example.com",
                    "form": importer.LONG_TERM_MENTEE,
                    "source": unmatched[0]["source"],
                }
            ],
        )

    def test_should_list_mentee_whose_email_is_not_a_member(self):
        unmatched = self.unmatched(self.long_term_row(email="nobody@example.com"))

        self.assertEqual(len(unmatched), 1)
        self.assertEqual(unmatched[0]["problem"], "mentee not found")
        self.assertEqual(unmatched[0]["reason"], "no member with this email")
        self.assertEqual(unmatched[0]["mentee_name"], "Jane Doe")
        self.assertEqual(unmatched[0]["mentee_email"], "nobody@example.com")

    def test_should_list_both_problems_when_mentee_and_mentor_are_not_found(self):
        unmatched = self.unmatched(
            self.long_term_row(mentor="Unknown", email="nobody@example.com")
        )

        self.assertEqual(
            [u["problem"] for u in unmatched], ["mentee not found", "mentor not found"]
        )

    def test_should_list_unmatched_mentors_even_without_consent(self):
        unmatched = self.unmatched(
            self.long_term_row(mentor="Unknown", consent="No, thank you")
        )

        self.assertEqual(len(unmatched), 1)

    def test_should_explain_empty_and_ambiguous_mentor_names(self):
        self.platform_data["mentors"].append({"id": 12, "fullName": "Ana Silva"})

        unmatched = self.unmatched(
            self.long_term_row(mentor=""), self.long_term_row(mentor="Ana")
        )

        self.assertEqual(
            [u["reason"] for u in unmatched],
            ["mentor name is empty", "2 mentors share this first name"],
        )

    def test_should_list_unmatched_mentors_from_the_ad_hoc_form(self):
        unmatched = self.unmatched(
            ["13/11/2026 16:01:55", "Mona Lee", "jane@example.com", "September", "Zed",
             "Yes", "4", "Good.", "Yes, sure", "5", "Fine.", ""],
            headers=AD_HOC_HEADERS,
        )

        self.assertEqual(unmatched[0]["mentee_name"], "Mona Lee")
        self.assertEqual(unmatched[0]["form"], importer.AD_HOC_MENTEE)

    def test_should_list_mentor_form_reviewer_whose_email_is_not_a_member(self):
        known = ["8/31/2026 12:48:00", "Ana Nogal", "ana@example.com", "2", "Fine.", "5", "", ""]
        unknown = ["8/31/2026 13:00:00", "Bea Lu", "bea@example.com", "1", "Fine.", "4", "", ""]

        unmatched = self.unmatched(known, unknown, headers=MENTOR_HEADERS)

        self.assertEqual(len(unmatched), 1)
        self.assertEqual(unmatched[0]["problem"], "mentor not found")
        self.assertEqual(unmatched[0]["reason"], "no member with this email")
        self.assertEqual(unmatched[0]["mentor_name"], "Bea Lu")
        self.assertEqual(unmatched[0]["mentor_email"], "bea@example.com")
        self.assertEqual(unmatched[0]["form"], importer.MENTOR_OVERALL)

    def test_should_write_unmatched_csv_grouped_by_problem_and_sorted_by_name(self):
        unmatched = self.unmatched(
            self.long_term_row(mentor="Zoe"),
            self.long_term_row(mentor="Bea", email="nobody@example.com"),
        )
        path = Path(self.directory.name) / "unmatched.csv"

        importer.write_unmatched(path, unmatched)

        with open(path, encoding="utf-8", newline="") as handle:
            rows = list(csv.DictReader(handle))
        self.assertEqual(
            [(row["problem"], row["mentor_name"]) for row in rows],
            [("mentee not found", ""), ("mentor not found", "Bea"), ("mentor not found", "Zoe")],
        )
        self.assertEqual(list(rows[0]), list(importer.UNMATCHED_FIELDS))

    def test_should_explain_a_rejected_api_key(self):
        class RejectingApi:
            base_url = "https://example.test"

            def request(self, method, path, payload=None):
                raise RuntimeError(f"{method} {path} failed: curl: (22) error: 401 - Invalid API Key")

        with self.assertRaisesRegex(RuntimeError, "rejected the API key"):
            importer.check_access(RejectingApi())

    def test_should_require_an_admin_login(self):
        class ApiFor:
            base_url = "https://example.test"

            def __init__(self, roles):
                self.roles = roles

            def request(self, method, path, payload=None):
                if path == "/api/auth/me":
                    return {"roles": self.roles, "member": {"email": "me@example.com"}}
                return {}

        self.assertEqual(importer.check_access(ApiFor(["ADMIN"])), "me@example.com")
        with self.assertRaisesRegex(RuntimeError, "not an admin"):
            importer.check_access(ApiFor(["MENTOR"]))

    def test_should_return_the_login_token_or_fail(self):
        class LoginApi:
            def __init__(self, response):
                self.response = response

            def request(self, method, path, payload=None):
                return self.response

        self.assertEqual(importer.login(LoginApi({"token": "abc"}), "a@b.c", "pw"), "abc")
        with self.assertRaisesRegex(RuntimeError, "Invalid credentials"):
            importer.login(LoginApi({"message": "Invalid credentials"}), "a@b.c", "pw")

    def test_should_normalize_api_cycle_type_descriptions(self):
        self.assertEqual(importer.normalize_cycle_type("Long-Term"), "LONG_TERM")
        self.assertEqual(importer.normalize_cycle_type("AD_HOC"), "AD_HOC")
        self.assertEqual(importer.normalize_cycle_type("Ad-Hoc"), "AD_HOC")


if __name__ == "__main__":
    unittest.main()
