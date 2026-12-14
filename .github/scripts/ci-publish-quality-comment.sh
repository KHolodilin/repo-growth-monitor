#!/usr/bin/env bash
# Fork-safe publisher: treats report markdown as data, uses gh API only (no Maven / no PR scripts).
set -euo pipefail

MARKDOWN_FILE="${1:?markdown file}"
DECISION_JSON="${2:?decision json from decide-publish}"
REPO="${GITHUB_REPOSITORY:?}"
PR_NUMBER="${3:?pr number}"

if [[ ! -f "${MARKDOWN_FILE}" ]]; then
  echo "missing markdown artifact" >&2
  exit 1
fi
if [[ ! -f "${DECISION_JSON}" ]]; then
  echo "missing decision json" >&2
  exit 1
fi

SKIP="$(python3 - <<'PY' "${DECISION_JSON}"
import json,sys
d=json.load(open(sys.argv[1],encoding='utf-8'))
print('true' if d.get('skip') else 'false')
print(d.get('skipReason') or '')
print('true' if d.get('createNew') else 'false')
print('' if d.get('updateCommentId') in (None, '') else d.get('updateCommentId'))
PY
)"

mapfile -t PARTS <<<"${SKIP}"
DO_SKIP="${PARTS[0]}"
REASON="${PARTS[1]}"
CREATE_NEW="${PARTS[2]}"
COMMENT_ID="${PARTS[3]}"

if [[ "${DO_SKIP}" == "true" ]]; then
  echo "publish skipped: ${REASON}"
  exit 0
fi

BODY="$(cat "${MARKDOWN_FILE}")"
# Bound size for PR comments; full JSON stays in artifacts.
python3 - <<'PY' "${MARKDOWN_FILE}" /tmp/rgm-quality-comment-body.md
import pathlib,sys
src=pathlib.Path(sys.argv[1]).read_text(encoding='utf-8')
marker='<!-- rgm-quality-report:v1 -->'
if marker not in src:
    raise SystemExit('marker missing in markdown artifact')
max_len=60000
if len(src) > max_len:
    src = src[:max_len] + "\n\n_Comment truncated; see workflow artifacts for full report._\n"
pathlib.Path(sys.argv[2]).write_text(src, encoding='utf-8')
PY

if [[ "${CREATE_NEW}" == "true" ]]; then
  gh api \
    --method POST \
    -H "Accept: application/vnd.github+json" \
    "/repos/${REPO}/issues/${PR_NUMBER}/comments" \
    -f body="$(cat /tmp/rgm-quality-comment-body.md)" \
    --jq '.html_url'
else
  gh api \
    --method PATCH \
    -H "Accept: application/vnd.github+json" \
    "/repos/${REPO}/issues/comments/${COMMENT_ID}" \
    -f body="$(cat /tmp/rgm-quality-comment-body.md)" \
    --jq '.html_url'
fi
