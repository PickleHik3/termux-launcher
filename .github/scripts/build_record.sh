#!/usr/bin/env bash
# Prints the SLSA provenance of a release's APKs, for actions/attest: the release's own commit first, then
# the workflow that built it. Read from the runner: GITHUB_*; from the job: TAG, COMMIT, WORKFLOW_COMMIT.
set -euo pipefail
: "${TAG:?}" "${COMMIT:?}" "${WORKFLOW_COMMIT:?}"
repo="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY"
path="${GITHUB_WORKFLOW_REF#"$GITHUB_REPOSITORY/"}"; path="${path%%@*}"
jq -n --arg repo "$repo" --arg path "$path" --arg tag "$TAG" --arg commit "$COMMIT" --arg workflow "$WORKFLOW_COMMIT" \
    --arg ref "$GITHUB_REF" --arg builder "$GITHUB_SERVER_URL/$GITHUB_WORKFLOW_REF" --arg event "$GITHUB_EVENT_NAME" \
    --arg run "$repo/actions/runs/$GITHUB_RUN_ID/attempts/$GITHUB_RUN_ATTEMPT" '{
  buildDefinition: {
    buildType: "\($repo)/blob/\($workflow)/\($path)",
    externalParameters: { release: $tag, commit: $commit, workflow: { repository: $repo, ref: $ref, path: $path } },
    internalParameters: { github: { event_name: $event } },
    resolvedDependencies: [
      { name: "source", uri: "git+\($repo)@refs/tags/\($tag)", digest: { gitCommit: $commit } },
      { name: "workflow", uri: "git+\($repo)@\($ref)", digest: { gitCommit: $workflow } }
    ]
  },
  runDetails: { builder: { id: $builder }, metadata: { invocationId: $run } }
}'
