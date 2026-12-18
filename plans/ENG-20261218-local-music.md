# ENG-20261218-LOCAL-MUSIC

Authors select an ordered list of uploaded songs when publishing an article. Keep the soundtrack outside the rich-text body so inline audio and existing documents stay independent. No external provider or playlist mode is needed.

1. Apply V206 and V207 before the web rollout. Both extend the current schema. Reuse file storage, the upload allowlist and existing authentication.
2. Verify admin library search, metadata and homepage ordering. Only publish featured tracks on the home endpoint. Fetch lyrics by filename on demand.
3. Validate up to 50 unique audio IDs and their URLs, snapshot details on save, and preserve references in drafts, revisions and copies. Empty selection clears the soundtrack. Test invalid sources, order, removal and file usage.
4. Validate with Docker, MySQL, integration tests and the generated OpenAPI document. Check readiness and the public home endpoint before switching Odyssey.

Existing editor clients can omit music on a full update. Refresh old editor tabs before editing newly scored articles. Roll back the web image first, then the API if necessary. Keep the schema and uploaded files. Avoid orphan cleanup by older workers while recovering.
