#!/usr/bin/env bash
# Says whether the very content that a PR's run is about to test has passed that workflow before: the trees of the commit that
# the run checks out (GITHUB_SHA) and of any further commits are the key, and a run that passes leaves the artifact
# passed-<workflow>-<key>. So a new head commit with the same trees (a stacked PR rebased onto its merged base) does not run
# everything again. Only a PR's synchronize event skips; for another event and when anything goes wrong skip is false.
# Writes key= and skip= to GITHUB_OUTPUT; needs gh with GH_TOKEN (both reads are of public data).
# Usage: scripts/tree-passed.sh <workflow> [commit...]
set -uo pipefail

workflow=$1
shift
key="" skip=false
if [[ $GITHUB_EVENT_NAME == pull_request ]]; then
  trees=""
  for commit in "$GITHUB_SHA" "$@"; do
    tree=$(gh api "repos/{owner}/{repo}/git/commits/$commit" --jq .tree.sha) && [[ -n $tree ]] || { trees=""; break; }
    trees+=$tree
  done
  if [[ -n $trees ]]; then
    key=$(sha1sum <<< "$trees" | cut -c1-40)
    run=$(gh api "repos/{owner}/{repo}/actions/artifacts?name=passed-$workflow-$key" \
      --jq '[.artifacts[] | select(.expired | not)] | first | .workflow_run.id // empty' || true)
    if [[ ${ACTION:-} == synchronize && -n $run ]]; then
      skip=true
      echo "Nothing to run: the same content passed this workflow in run $run." | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
    fi
  fi
fi
echo "key=$key" >> "$GITHUB_OUTPUT"
echo "skip=$skip" >> "$GITHUB_OUTPUT"
