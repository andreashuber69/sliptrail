#!/usr/bin/env bash
# Downloads an artifact that a run of another workflow left for one commit, into a folder: the newest run that has it. A run
# that is still going is waited for, up to WAIT_MINUTES (10). Fails when no run of the commit has the artifact.
# Needs gh with GH_TOKEN and the permission `actions: read` of the workflow that calls it.
# Usage: scripts/fetch-artifact.sh <workflow file> <commit> <artifact> <folder> [event]
set -euo pipefail

workflow=$1 commit=$2 artifact=$3 folder=$4 event=${5:-}
deadline=$((SECONDS + 60 * ${WAIT_MINUTES:-10}))

while :; do
  runs=$(gh api "repos/{owner}/{repo}/actions/workflows/$workflow/runs?head_sha=$commit&per_page=10${event:+&event=$event}" \
    --jq '.workflow_runs[] | "\(.id) \(.status)"')
  # The first line is the newest run.
  [[ -z $runs || ${runs%%$'\n'*} == *' completed' || $SECONDS -ge $deadline ]] && break
  sleep 20
done

while read -r id status; do
  if [[ -n $id ]] && gh run download "$id" -n "$artifact" -D "$folder"; then
    echo "$artifact of run $id ($status)"
    exit 0
  fi
done <<< "$runs"
echo "No run of $workflow for $commit has the artifact $artifact." >&2
exit 1
