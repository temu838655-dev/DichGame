# DichGame datasets

This directory stores versioned, game-scoped localization datasets. Dataset files are data assets; they are not compiled into the Android APK.

## Layout

```text
datasets/
  manifest.json
  schema/
    game-dataset.schema.json
  games/
    <game_id>/
      game.json
      localization_<target-language>.json
```

## Safety and data integrity

- Each game has a stable lowercase `game_id`; display names are metadata, not identifiers.
- Every dataset declares its source and target language and its `dataset_type`.
- `target_only` datasets may contain translations without an English source. Keep `source: null`; never derive source text from a key or hash.
- `verified` is false unless the source/target pair has been reviewed against a trustworthy source.
- Preserve `namespace`, `key`, and unsigned 32-bit `source_hash` for Unreal localization records.
- The app validates a dataset before importing it. A failed validation must not partially replace an installed dataset.
- A dataset update is immutable/versioned. Do not silently overwrite a different payload with the same version.

## Publishing flow

1. Import and validate locally in the app.
2. Save locally so the dataset is usable immediately.
3. Queue an upload for the authenticated repository owner.
4. The sync gateway validates size, schema, game ID, and SHA-256.
5. The gateway writes to a dedicated branch in this repository and opens a pull request.
6. CI validates the dataset. Merge to `main` publishes it to the app's read-only catalog.

No GitHub personal access token, OAuth client secret, or GitHub App private key may be embedded in the Android app or committed here.
