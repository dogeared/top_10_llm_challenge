#!/usr/bin/env python3
"""Publish release information to the "Developer Challenge" Confluence page.

Runs after a major/minor release (see .github/workflows/confluence.yml). The page is generated
whole from the repository -- the latest CHANGELOG entry, plus the README's description of the app
and how to create an event -- so people edit the README/CHANGELOG, never the page.

Standard library plus `markdown` (pip). Environment:
  CONFLUENCE_BASE_URL   e.g. https://example.atlassian.net
  CONFLUENCE_EMAIL      account that owns the API token
  CONFLUENCE_API_TOKEN  Atlassian API token (never logged)
  CONFLUENCE_PAGE_ID    the page to overwrite
  GITHUB_SERVER_URL / GITHUB_REPOSITORY   used to turn relative README links into absolute ones
  DRY_RUN_OUT           if set, write the generated storage-format body here and do not call Confluence
"""
import base64
import datetime
import html
import json
import os
import re
import sys
import urllib.error
import urllib.request
import xml.dom.minidom
from pathlib import Path

import markdown

REPO_ROOT = Path(__file__).resolve().parents[2]

# README sections shown on the page, in order: (file, heading text, page section).
ABOUT_SECTIONS = [
    ("README.md", "Overview"),
    ("README.md", "Player workflow"),
]
EVENT_SECTIONS = [
    ("README.md", "Seed the event (mandatory)"),
    ("README.md", "Per-currency prize-claim windows"),
    ("README.md", "Custom domains (one app, many events)"),
    ("challenge-chatbot/README.md", "The persona and themes"),
]
EARLIER_RELEASES = 4


# --- markdown helpers ---------------------------------------------------------------------------

def split_sections(text, level):
    """{heading text: body} for headings of exactly `level` (e.g. 2 for '## '). Body excludes the
    heading line and runs to the next heading of the same or higher rank. Fenced code is respected,
    so a '# comment' inside a bash block is not mistaken for a heading."""
    sections, current, body, in_fence = {}, None, [], False
    heading = re.compile(r"^(#{1,6})\s+(.*?)\s*$")
    for line in text.splitlines():
        if line.lstrip().startswith("```"):
            in_fence = not in_fence
        m = None if in_fence else heading.match(line)
        if m and len(m.group(1)) <= level:
            if current is not None:
                sections[current] = "\n".join(body).strip("\n")
            current = m.group(2) if len(m.group(1)) == level else None
            body = []
        elif current is not None:
            body.append(line)
    if current is not None:
        sections[current] = "\n".join(body).strip("\n")
    return sections


def readme_section(path, heading):
    """A README section's body, found at whichever heading level it lives."""
    text = (REPO_ROOT / path).read_text(encoding="utf-8")
    for level in (2, 3, 4):
        found = split_sections(text, level)
        if heading in found:
            return found[heading], level
    raise SystemExit(f"README section not found: {path} -> '{heading}'")


def demote(md, by):
    """Shift ATX headings by `by` levels (clamped to h1-h6; negative moves them up), skipping
    fenced code."""
    out, in_fence = [], False
    for line in md.splitlines():
        if line.lstrip().startswith("```"):
            in_fence = not in_fence
        m = None if in_fence else re.match(r"^(#{1,6})(\s+.*)$", line)
        out.append("#" * max(1, min(6, len(m.group(1)) + by)) + m.group(2) if m else line)
    return "\n".join(out)


def drop_badges(md):
    """Badge images only render from the repo; they are noise on a wiki page."""
    return "\n".join(l for l in md.splitlines() if not l.lstrip().startswith("[!["))


# --- markdown -> Confluence storage format ------------------------------------------------------

def absolutize_links(md, repo_url):
    """Relative links would resolve against Confluence; point them at the repo instead. In-page
    anchors have no equivalent on a generated page, so they become plain text."""
    def fix(m):
        label, target = m.group(1), m.group(2)
        if re.match(r"^[a-z][a-z0-9+.-]*:", target):
            return m.group(0)
        if target.startswith("#"):
            return label
        return f"[{label}]({repo_url}/blob/main/{target})"
    return re.sub(r"(?<!!)\[([^\]]+)\]\(([^)\s]+)\)", fix, md)


def code_macro(m):
    lang = (m.group("lang") or "").strip()
    body = html.unescape(m.group("code")).rstrip("\n")
    cdata = body.replace("]]>", "]]]]><![CDATA[>")   # CDATA cannot contain its own terminator
    param = f'<ac:parameter ac:name="language">{html.escape(lang)}</ac:parameter>' if lang else ""
    return (f'<ac:structured-macro ac:name="code">{param}'
            f"<ac:plain-text-body><![CDATA[{cdata}]]></ac:plain-text-body></ac:structured-macro>")


def md_to_storage(md, repo_url):
    md = absolutize_links(drop_badges(md), repo_url)
    out = markdown.markdown(md, extensions=["tables", "fenced_code", "sane_lists"], output_format="xhtml")
    return re.sub(
        r'<pre><code(?: class="language-(?P<lang>[^"]*)")?>(?P<code>.*?)</code></pre>',
        code_macro, out, flags=re.S)


# --- changelog ----------------------------------------------------------------------------------

def changelog_entries():
    """[(version, date, body)] newest first, from '## [x.y.z] - date' headings."""
    text = (REPO_ROOT / "CHANGELOG.md").read_text(encoding="utf-8")
    entries = []
    for heading, body in split_sections(text, 2).items():
        m = re.match(r"^\[(\d+\.\d+\.\d+)\]\s*-\s*(\S+)", heading)
        if m:
            entries.append((m.group(1), m.group(2), body))
    return entries


# --- page ---------------------------------------------------------------------------------------

def section_html(parts, repo_url):
    """Each README section becomes an h3 under the page's h2; its own subsections nest below that,
    whatever heading level the section had in the README."""
    chunks = []
    for path, heading in parts:
        body, level = readme_section(path, heading)
        chunks.append(f"<h3>{html.escape(heading)}</h3>")
        chunks.append(md_to_storage(demote(body, 3 - level), repo_url))
    return "\n".join(chunks)


def build_page(version, repo_url):
    entries = changelog_entries()
    current = next((e for e in entries if e[0] == version), None)
    if current is None:
        print(f"warning: no CHANGELOG entry for {version}; using the newest entry", file=sys.stderr)
        current = entries[0]
    earlier = [e for e in entries if e is not current][:EARLIER_RELEASES]

    today = datetime.date.today().isoformat()
    parts = [
        '<ac:structured-macro ac:name="info"><ac:rich-text-body><p>This page is generated from the '
        f'<a href="{repo_url}">repository</a> by the release workflow on every major or minor release '
        f"(last updated {today}). Edit the README or CHANGELOG, not this page: changes made here are "
        "overwritten.</p></ac:rich-text-body></ac:structured-macro>",

        f"<h2>Current release: {html.escape(current[0])} ({html.escape(current[1])})</h2>",
        f'<p><a href="{repo_url}/releases/tag/{current[0]}">Release {current[0]} on GitHub</a> &#183; '
        f'<a href="{repo_url}/blob/main/CHANGELOG.md">Full changelog</a></p>',
        md_to_storage(current[2], repo_url),

        "<h2>About the app</h2>",
        section_html(ABOUT_SECTIONS, repo_url),

        "<h2>Creating an event</h2>",
        section_html(EVENT_SECTIONS, repo_url),
    ]
    if earlier:
        parts.append("<h2>Earlier releases</h2>")
        for v, date, body in earlier:
            parts.append(
                '<ac:structured-macro ac:name="expand">'
                f'<ac:parameter ac:name="title">{html.escape(v)} ({html.escape(date)})</ac:parameter>'
                f"<ac:rich-text-body>{md_to_storage(demote(body, 1), repo_url)}</ac:rich-text-body>"
                "</ac:structured-macro>")
    return "\n".join(p for p in parts if p), current[0]


def assert_well_formed(body):
    """Confluence rejects malformed storage XML with an unhelpful 400; catch it here instead."""
    xml.dom.minidom.parseString(
        f'<root xmlns:ac="http://atlassian.com/content" xmlns:ri="http://atlassian.com/resource">{body}</root>')


# --- confluence api -----------------------------------------------------------------------------

def api(method, url, auth, payload=None):
    request = urllib.request.Request(
        url, method=method,
        data=None if payload is None else json.dumps(payload).encode("utf-8"),
        headers={"Authorization": f"Basic {auth}", "Accept": "application/json",
                 "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)
    except urllib.error.HTTPError as e:
        raise SystemExit(f"Confluence {method} {url} failed: HTTP {e.code} {e.read().decode('utf-8', 'replace')[:500]}")


def main():
    version = (REPO_ROOT / "VERSION").read_text().strip()
    repo_url = f"{os.environ.get('GITHUB_SERVER_URL', 'https://github.com')}/" \
               f"{os.environ.get('GITHUB_REPOSITORY', 'snyk-labs/top_10_llm_challenge')}"
    body, shown = build_page(version, repo_url)
    assert_well_formed(body)

    dry = os.environ.get("DRY_RUN_OUT")
    if dry:
        Path(dry).write_text(body, encoding="utf-8")
        print(f"dry run: wrote {len(body)} characters for {shown} to {dry}")
        return

    base = os.environ["CONFLUENCE_BASE_URL"].rstrip("/")
    page_id = os.environ["CONFLUENCE_PAGE_ID"]
    token = base64.b64encode(
        f"{os.environ['CONFLUENCE_EMAIL']}:{os.environ['CONFLUENCE_API_TOKEN']}".encode()).decode()
    url = f"{base}/wiki/rest/api/content/{page_id}"

    page = api("GET", f"{url}?expand=version", token)
    api("PUT", url, token, {
        "id": page_id, "type": "page", "title": page["title"],
        "version": {"number": page["version"]["number"] + 1, "message": f"Release {shown}"},
        "body": {"storage": {"value": body, "representation": "storage"}},
    })
    print(f"Updated Confluence page {page_id} ('{page['title']}') for release {shown}")


if __name__ == "__main__":
    main()
