# Termux Launcher, when working in pi

Pi has no review flow for this project, so another agent reviews and merges. These rules replace the
review, merge and push steps in the repository's `AGENTS.md`; everything else there stands.

- Don't run reviews, don't run `scripts/merge-gated.sh`, and don't push. Commit on the work's own
  branch in its own worktree and stop there.
- Tell the developer as each branch becomes ready, "ready" meaning built, tested and committed but not
  reviewed. Give the branch, its latest commit, what was checked, what was not, any product choices
  made, and the merge order when branches depend on each other.
- Check that each ready branch merges cleanly with `v2-redesign` and with the other ready branches,
  and say if they have not been tested together.
- Repeat "don't merge or push" in every subagent brief: workers don't see this file.
