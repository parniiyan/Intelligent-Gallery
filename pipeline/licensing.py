"""License verification, HTML cleanup, and SOURCES.md generation."""

from __future__ import annotations

import html
import re
from typing import Iterable

ALLOWED_LICENSE_PATTERNS = (
    re.compile(r"^cc0(?:\s+1\.0)?$", re.IGNORECASE),
    re.compile(r"^public\s+domain$", re.IGNORECASE),
    re.compile(r"^pd[-a-z0-9\s]*$", re.IGNORECASE),
    re.compile(r"^cc\s+by\s+[234]\.[05]$", re.IGNORECASE),
    re.compile(r"^cc\s+by-sa\s+[234]\.[05]$", re.IGNORECASE),
)

_TAG_RE = re.compile(r"<[^>]+>")
_WS_RE = re.compile(r"\s+")


def is_allowed_license(license_short: str) -> bool:
    """Return True only for unambiguous open-redistribution licenses."""
    cleaned = (license_short or "").strip()
    if not cleaned:
        return False
    return any(pat.match(cleaned) for pat in ALLOWED_LICENSE_PATTERNS)


def attribution_required(license_short: str) -> bool:
    """CC-BY and CC-BY-SA require attribution; CC0 and Public Domain do not."""
    cleaned = (license_short or "").strip().lower()
    return cleaned.startswith("cc by")


def strip_html(raw: str) -> str:
    """Remove HTML tags, unescape entities, and normalize whitespace."""
    if not raw:
        return ""
    text = _TAG_RE.sub(" ", raw)
    text = html.unescape(text)
    return _WS_RE.sub(" ", text).strip()


def _escape_md(value: str) -> str:
    return (value or "").replace("|", "\\|").replace("\n", " ").strip()


def render_sources_markdown(records: Iterable[dict]) -> str:
    """Render a complete, auditable SOURCES.md table from dataset records."""
    rows = list(records)
    lines = [
        "# Dataset Sources & Licensing Log",
        "",
        f"Total curated images: **{len(rows)}**  ",
        "All images below were verified against an explicit open-redistribution license whitelist "
        "(CC0, Public Domain, CC BY, CC BY-SA). Any image with unclear or non-commercial/no-derivatives "
        "terms was excluded.",
        "",
        "| ID | File | Category | Platform | Author | License | Attribution Required | Retrieved | Modified & Modifications | Source URL |",
        "| :--- | :--- | :--- | :--- | :--- | :--- | :---: | :--- | :--- | :--- |",
    ]
    for r in rows:
        lic = _escape_md(r.get("license", ""))
        lic_url = r.get("license_url", "")
        lic_cell = f"[{lic}]({lic_url})" if lic_url else lic
        attr_req = "Yes" if r.get("attribution_required") else "No"
        mod_cell = (
            f"Yes — {_escape_md(r.get('modifications', ''))}"
            if r.get("modified")
            else "No"
        )
        url = r.get("original_url", "")
        url_cell = f"[Source]({url})" if url else ""
        lines.append(
            f"| {_escape_md(r['id'])} | `{_escape_md(r['filename'])}` | {_escape_md(r['category'])} "
            f"| {_escape_md(r.get('source_platform', ''))} | {_escape_md(r.get('author', ''))} "
            f"| {lic_cell} | {attr_req} | {_escape_md(r.get('retrieved_at', ''))} "
            f"| {mod_cell} | {url_cell} |"
        )
    lines.append("")
    return "\n".join(lines)
