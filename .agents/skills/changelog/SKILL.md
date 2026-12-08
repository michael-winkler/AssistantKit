---
name: changelog
description: >-
  Write a release changelog / release notes for the AssistantKit library in this repo's house
  style, and bump the version. Use this when the user only asks to "bump the version", "write the
  changelog" or for "release notes" — for a full release ("make a release", "cut a release",
  "release X.Y.Z") use the release skill, which calls this one. Produces GitHub-release-ready
  Markdown with the project's emoji sections and the "Full Changelog" compare link, and updates
  VERSION_NAME in gradle.properties.
---

# Release changelog (AssistantKit)

This repo ships releases via JitPack: a GitHub release/tag drives the published version, and
`VERSION_NAME` in `gradle.properties` sets the artifact version. The changelog itself lives in the
**GitHub release body** (there is no `CHANGELOG.md` in the repo), so the deliverable is Markdown the
maintainer pastes into the release — plus the version bump.

## Steps

1. **Find the previous version.** Read `VERSION_NAME` in `gradle.properties`. That is the version
   being superseded (the "from" side of the compare link).
2. **Determine the new version** (semver): the user usually gives it. If not, infer from the changes —
   new public API or features → minor bump; only fixes/deps → patch; a breaking change with no
   compatibility shim → major.
3. **Gather what changed** since the last release. Prefer the real history over memory:
   ```bash
   git fetch origin main
   git log --oneline origin/main   # read commit subjects since the previous release commit/tag
   ```
   Group commits into the sections below. Collapse many small commits on one feature into a single,
   user-facing bullet — the reader cares about behavior, not the commit-by-commit path.
4. **Bump the version** in `gradle.properties` (`VERSION_NAME=<new>`). This is the only file to edit
   for the version; README badges are dynamic (JitPack). Commit it (e.g.
   `chore(release): released version <new>`).
5. **Write the changelog Markdown** in the exact structure below and hand it to the user so they can
   create the GitHub release. Do not create the tag/release yourself unless asked.

## Structure (use this exact skeleton)

Keep the emoji headings and order. Omit a section if it has nothing real to say — never pad. Lead
each area with the highest-impact, most user-visible change.

```markdown
# Changelog - Version X.Y.Z

## 🚀 New Features
*   **Area / entry point**: One-line summary of the capability.
    *   **Sub-point**: Notable detail worth calling out.

## 🔧 API Changes
*   **Symbol**: What changed and, if it affects callers, how to adapt (one line; link the README
    migration section if there is one). Call out clearly whether it is breaking or non-breaking.

## 🛠 Bug Fixes & Improvements
*   **Short label**: What was wrong and what now happens instead.

## 📝 Documentation
*   **README / docs**: What was added or corrected.

## ℹ️ Note
One or two sentences framing the release — the theme and who benefits.

**Full Changelog**: https://github.com/michael-winkler/AssistantKit/compare/<previous>...<new>
```

## House-style guidance

- **Audience: library users**, not contributors. Describe observable behavior and public API, not
  internal refactors. ("A reminder said in one sentence fills the whole flow" — not "moved the slot
  extraction into prefill".) Fold the internal work into the outcome it produced.
- **Bold lead-in per bullet** (`**Label**: ...`) as in prior releases; nested `*` sub-bullets for
  details of the same feature.
- **Name the public symbols** users touch — composables, options, `Event` fields, helper functions —
  so the notes double as an upgrade reference.
- **API changes get their own section** when present. If a change is a breaking-but-shimmed one
  (e.g. a `@Deprecated` alias with `ReplaceWith`), say it's non-breaking and point to the migration.
- **Include the compare link** with the previous and new version filled in — it's the standard footer.
- **`ℹ️ Note`** is a short framing paragraph, not a list.

## Example (abridged)

```markdown
# Changelog - Version 1.1.0

## 🚀 New Features
*   **AssistantFlow**: Flows can now offer a searchable list for long choices.
    *   **`AssistantStep.searchable`**: Opens the choices in a sheet with a search field.

## 🛠 Bug Fixes & Improvements
*   **Matching**: "Gute Nacht" is answered as a goodbye instead of a greeting.

## ℹ️ Note
This update makes long selection steps comfortable on small screens.

**Full Changelog**: https://github.com/michael-winkler/AssistantKit/compare/1.0.0...1.1.0
```