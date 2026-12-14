# NEXUS-2026-12-14-AUDIO-UPLOAD

## Requirement

Rich-text audio uploads must reach the existing file endpoint for every audio format accepted by the editor and for files up to 50 MiB.

## Root cause

The editor accepted AAC, FLAC, MP4/M4A, MP3, OGG, WAV, and WebM, while Nexus's storage MIME allowlist contained no audio types. Spring multipart and the storage limit were also 10 MiB, below the editor's 50 MiB limit.

## Acceptance criteria

- Accepted audio MIME values and common Tika aliases pass the existing deep MIME validation.
- Multipart requests accept a 50 MiB file plus multipart overhead.
- The existing image, document, and text upload behavior remains covered.
- An audio upload regression test stores the asset and persists its detected MIME type.

## Verification

- Docker build target `test` passed.
- Full Docker Maven test run passed with 476 tests, 0 failures, and 9 skips.
- Docker PMD, compile, test, and package verification passed. Spotless could not run inside the image because the image does not contain `.git`.
