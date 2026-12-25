# DichGame automatic dataset synchronization

## Decision

- Repository: `temu838655-dev/DichGame` (same repository as the app).
- Default branch: `main`.
- User behavior: import into the selected game, install locally immediately, then automatically queue a GitHub sync when online.
- Publication: upload to a dedicated branch and open a pull request; do not write imported data directly to `main`.
- Secrets: never embed a PAT, OAuth client secret, GitHub App private key, or long-lived sync credential in the APK.

## Existing app integration points

The current Android app already has:
- `KhoGameActivity` for selecting/creating a game.
- `PackActivity` for per-game translation memory.
- `GameLibraryJson` for the older paired EN/VI format (`items[].en_raw/vi`).
- `PackStore` for per-profile/per-game phrase memory.
- `CommunitySync` for downloading published community packs.

The new importer must extend these systems rather than create a parallel game library. The It Takes Two file is a different schema and is `target_only`: it has 8,491 Vietnamese targets, but no English source text. Store the complete localization records separately; do not feed null source strings into `PackStore` or pretend keys/hashes are English.

## Runtime pipeline

1. User opens a game profile in `Kho game`.
2. User selects **Import dataset** from that game's `PackActivity`.
3. Android Storage Access Framework selects a JSON file.
4. Validate UTF-8, schema version, game ID/name, language pair, entry count, unique (namespace,key), unsigned 32-bit source hash, limits, and SHA-256.
5. Write to a temporary file in app-private storage; atomically rename only after the entire file passes validation.
6. If dataset type is `paired`, verified non-empty source/target pairs can be adapted into the existing phrase memory. If `target_only`, retain namespace/key/hash/target records for later source mapping; OCR/AI fallback remains active.
7. Queue sync after local installation. If offline, retain a pending job and retry with bounded exponential backoff.
8. Sync gateway validates again, checks the authenticated user's permission to write to this repository, and creates a branch named `data/<game_id>/v<version>-<short-sha>`.
9. Gateway commits `datasets/games/<game_id>/localization_<target_language>.json`, updates `datasets/manifest.json`, and opens a PR against `main`.
10. GitHub Actions validates all changed datasets. Merge publishes the dataset through the raw GitHub catalog.

## GitHub authorization boundary

The Android app must not contain a PAT or a shared administrator token. Use a GitHub App or OAuth Device Flow, with a backend-owned credential/session exchange. The backend must:
- verify the GitHub account and repository write permission;
- allow writes only to `temu838655-dev/DichGame/datasets/**`;
- impose request/file/entry limits and rate limits;
- reject path traversal, unexpected game IDs, duplicate keys, invalid hashes, and malformed JSON;
- use a unique branch per import and never force-push;
- open a PR rather than committing directly to `main`;
- keep private keys/client secrets in Cloudflare Worker secrets, never in Git.

The existing `dichgame-community` Worker has admin-token-protected routes for its D1 community database. That is not the same as GitHub repository authorization and its `ADMIN_TOKEN` must not be copied into the Android app. GitHub repository sync requires a separately authenticated route and explicit backend configuration.

## Versioning and conflict policy

- `game_id` is stable and independent of display title.
- `version` must increase for a changed payload.
- Same version + same SHA-256 is an idempotent no-op.
- Same version + different SHA-256 is a conflict; do not overwrite.
- A newer dataset creates a new PR. Existing published versions remain available in Git history.
- Manifest entries include game ID, display name, language pair, dataset type, version, entry count, SHA-256, and relative path.
- The app downloads only datasets listed in the merged `main` manifest.

## Current implementation status

This change adds the canonical repository layout, schema, and validator. It does not yet enable Android import or GitHub upload. Those require the Android UI/storage integration and a configured GitHub authorization backend; do not show an upload as successful until the PR URL is returned by GitHub.
