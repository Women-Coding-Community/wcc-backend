#!/usr/bin/env python3
"""Tests for the speaker and host profile linking of import-events.py.

Run from the repository root:
  python3 -m unittest discover -s scripts -p "test_*.py"
"""

import importlib.util
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "import_events", Path(__file__).resolve().parent / "import-events.py"
)
import_events = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(import_events)

LINKS = {
    "Sonali Goel": "https://www.linkedin.com/in/sonali-goel-6b611522/",
    "Julia Babahina": "https://www.linkedin.com/in/julia-babahina-cism-crisc-30285440",
    "Ying LIU": "https://www.linkedin.com/in/yingliu-data/",
}


class ProfileTest(unittest.TestCase):
    """Given a name -> LinkedIn map, profile() links labels of one known person."""

    def test_should_link_label_that_is_exactly_one_known_name(self):
        self.assertEqual(
            import_events.profile("Sonali Goel", LINKS),
            {"label": "Sonali Goel", "uri": LINKS["Sonali Goel"]},
        )

    def test_should_match_known_name_case_insensitively(self):
        self.assertEqual(
            import_events.profile("Ying Liu", LINKS),
            {"label": "Ying Liu", "uri": LINKS["Ying LIU"]},
        )

    def test_should_link_known_name_followed_by_job_title(self):
        label = "Julia Babahina, Lead Risk Management Specialist at Swift"
        self.assertEqual(
            import_events.profile(label, LINKS),
            {"label": label, "uri": LINKS["Julia Babahina"]},
        )

    def test_should_link_job_title_with_slash(self):
        label = "Sonali Goel, Senior/Lead Engineer"
        self.assertEqual(
            import_events.profile(label, LINKS),
            {"label": label, "uri": LINKS["Sonali Goel"]},
        )

    def test_should_not_link_comma_separated_known_names(self):
        label = "Sonali Goel, Julia Babahina"
        self.assertEqual(import_events.profile(label, LINKS), {"label": label})

    def test_should_not_link_two_people_joined_by_and(self):
        label = "Sonali Goel and Julia Babahina"
        self.assertEqual(import_events.profile(label, LINKS), {"label": label})

    def test_should_not_link_name_and_title_followed_by_another_person(self):
        label = "Sonali Goel, Engineer & Jane Doe"
        self.assertEqual(import_events.profile(label, LINKS), {"label": label})

    def test_should_not_link_unknown_name(self):
        label = "Jane Doe, Software Engineer"
        self.assertEqual(import_events.profile(label, LINKS), {"label": label})

    def test_should_return_none_for_empty_label(self):
        self.assertIsNone(import_events.profile("  ", LINKS))


if __name__ == "__main__":
    unittest.main()
