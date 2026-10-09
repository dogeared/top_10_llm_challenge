"""Tests for publish_confluence.py. Run: python -m unittest discover -s .github/scripts"""
import os
import sys
import unittest
import xml.dom.minidom

sys.path.insert(0, os.path.dirname(__file__))
import publish_confluence as pc  # noqa: E402

REPO = "https://github.com/snyk-labs/top_10_llm_challenge"


class Sections(unittest.TestCase):
    def test_split_by_level_and_stop_at_next_heading(self):
        text = "# T\n## A\none\n### A1\ninner\n## B\ntwo\n"
        self.assertEqual(pc.split_sections(text, 2), {"A": "one\n### A1\ninner", "B": "two"})

    def test_hash_comment_inside_a_code_fence_is_not_a_heading(self):
        text = "## A\n```bash\n# not a heading\nls\n```\n## B\nx\n"
        self.assertIn("# not a heading", pc.split_sections(text, 2)["A"])

    def test_demote_skips_fences_and_clamps(self):
        md = "### H\n```\n### code\n```\n###### deep\n"
        self.assertEqual(pc.demote(md, 1), "#### H\n```\n### code\n```\n######" + " deep")
        self.assertEqual(pc.demote("## H", -5), "# H")


class Links(unittest.TestCase):
    def test_relative_links_become_repo_links_and_anchors_become_text(self):
        md = "[mod](common/README.md) [x](#anchor) [web](https://e.com) ![img](a.png)"
        out = pc.absolutize_links(md, REPO)
        self.assertIn(f"[mod]({REPO}/blob/main/common/README.md)", out)
        self.assertIn(" x ", out)
        self.assertIn("[web](https://e.com)", out)
        self.assertIn("![img](a.png)", out)


class Conversion(unittest.TestCase):
    def wellformed(self, body):
        pc.assert_well_formed(body)

    def test_code_fence_becomes_a_code_macro(self):
        out = pc.md_to_storage("```bash\necho \"a < b\" && x\n```", REPO)
        self.assertIn('<ac:structured-macro ac:name="code">', out)
        self.assertIn('<ac:parameter ac:name="language">bash</ac:parameter>', out)
        self.assertIn('echo "a < b" && x', out)   # unescaped inside CDATA
        self.wellformed(out)

    def test_cdata_terminator_in_code_does_not_break_the_xml(self):
        self.wellformed(pc.md_to_storage("```\na ]]> b\n```", REPO))

    def test_tables_and_lists_are_well_formed(self):
        out = pc.md_to_storage("| a | b |\n| --- | --- |\n| 1 | 2 |\n\n- x\n- y\n\n1. one\n2. two", REPO)
        self.assertIn("<table>", out)
        self.assertIn("<ul>", out)
        self.assertIn("<ol>", out)
        self.wellformed(out)

    def test_badges_are_dropped(self):
        self.assertNotIn("badges", pc.md_to_storage("[![tests](.github/badges/tests.svg)](x)\n\ntext", REPO))

    def test_malformed_xml_is_caught(self):
        with self.assertRaises(Exception):
            pc.assert_well_formed("<p>unclosed")


class Changelog(unittest.TestCase):
    def test_entries_are_newest_first_with_versions_dates_and_bodies(self):
        entries = pc.changelog_entries()
        self.assertTrue(entries)
        version, date, body = entries[0]
        self.assertRegex(version, r"^\d+\.\d+\.\d+$")
        self.assertRegex(date, r"^\d{4}-\d{2}-\d{2}$")
        self.assertTrue(body.strip())


class WholePage(unittest.TestCase):
    def test_the_real_page_builds_and_is_well_formed(self):
        body, shown = pc.build_page(open(os.path.join(pc.REPO_ROOT, "VERSION")).read().strip(), REPO)
        pc.assert_well_formed(body)
        self.assertIn("Current release", body)
        self.assertIn("About the app", body)
        self.assertIn("Creating an event", body)
        self.assertIn("Seed the event (mandatory)", body)
        self.assertNotIn("](", body)                 # no unconverted markdown links
        self.assertNotIn(".github/badges", body)

    def test_every_configured_readme_section_exists(self):
        for path, heading in pc.ABOUT_SECTIONS + pc.EVENT_SECTIONS:
            body, _ = pc.readme_section(path, heading)
            self.assertTrue(body.strip(), f"{path} -> {heading} is empty")


if __name__ == "__main__":
    unittest.main()
