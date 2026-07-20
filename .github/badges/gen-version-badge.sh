#!/usr/bin/env bash
# Generate a self-hosted "version" badge SVG from the VERSION file. Self-hosted
# (rather than shields.io) for the same reason as the tests/coverage badges:
# GitHub's image proxy won't render an external badge for a private repo, but a
# committed SVG referenced by relative path always renders. Run from repo root;
# finalize (deploy.yml) regenerates and commits it on every push to main.
set -euo pipefail

version=$(tr -d '[:space:]' < VERSION)
label="version"
value="v${version}"

# Approximate Verdana width at font-size 11 (~7px/char) + 10px padding. Widths
# are recomputed from the string so a longer version (e.g. v4.10.0) still fits.
lw=$(( ${#label} * 7 + 10 ))
vw=$(( ${#value} * 7 + 10 ))
tw=$(( lw + vw ))
lcx=$(( lw * 10 / 2 ))
vcx=$(( (lw + vw / 2) * 10 ))
ltl=$(( (lw - 10) * 10 ))
vtl=$(( (vw - 10) * 10 ))

mkdir -p .github/badges
cat > .github/badges/version.svg <<SVG
<svg xmlns="http://www.w3.org/2000/svg" width="${tw}" height="20" role="img" aria-label="version: ${value}"><linearGradient id="s" x2="0" y2="100%"><stop offset="0" stop-color="#bbb" stop-opacity=".1"/><stop offset="1" stop-opacity=".1"/></linearGradient><clipPath id="r"><rect width="${tw}" height="20" rx="3" fill="#fff"/></clipPath><g clip-path="url(#r)"><rect width="${lw}" height="20" fill="#555"/><rect x="${lw}" width="${vw}" height="20" fill="#007ec6"/><rect width="${tw}" height="20" fill="url(#s)"/></g><g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" text-rendering="geometricPrecision" font-size="110"><text aria-hidden="true" x="${lcx}" y="150" fill="#010101" fill-opacity=".3" transform="scale(.1)" textLength="${ltl}">${label}</text><text x="${lcx}" y="140" transform="scale(.1)" fill="#fff" textLength="${ltl}">${label}</text><text aria-hidden="true" x="${vcx}" y="150" fill="#010101" fill-opacity=".3" transform="scale(.1)" textLength="${vtl}">${value}</text><text x="${vcx}" y="140" transform="scale(.1)" fill="#fff" textLength="${vtl}">${value}</text></g></svg>
SVG
echo "Generated version badge: ${value} (${tw}x20)"
