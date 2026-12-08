# Preview backup and restore evidence

Scope: isolated Preview D1 only. Production D1 was not read, written, exported, or restored.

- Preview database: `shahzad-labs-phase2-preview`
- Preview D1 ID: `8bc41d68-1f64-44cb-924e-5d3c5eef1f49`
- 8 Dec 2026: D1 SQL export completed successfully after migrations 0018–0020.
- Export bookmark: `00000026-000000db-0000513b-0795f52f1d48b8b32d9d7709a11deeda`
- Current Time Travel bookmark captured separately after the export.

## Rehearsal status

The export operation completed, but a separate-target import/restore rehearsal did not complete. A temporary scratch D1 was created for the rehearsal and then deleted after the signed export download returned HTTP 403. No restore was attempted against the existing Preview database because that would risk overwriting test data.

Next safe step: repeat export/import using an approved secure transfer path into a new disposable D1, verify table counts and checksums, then delete the scratch database. This is not a Production backup certification.
