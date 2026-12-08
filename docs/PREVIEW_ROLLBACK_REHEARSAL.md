# Preview Worker rollback rehearsal

Scope: isolated Preview Worker only. Production Worker and `main` were not changed.

- Preview Worker: `shahzad-labs-phase2-preview`
- Version 11: `db28ddfd-0e66-4ea8-ab61-42ac4137230d`
- Version 12: `d5a8c2b3-f632-4cf1-b289-9644e8995d03`
- Version 11 was deployed to 100% Preview traffic as a controlled rollback rehearsal.
- Version 12 was then restored to 100% Preview traffic.
- Deployment history confirms both operations.

The authenticated Preview E2E smoke test passed on version 12 before the rollback rehearsal. A post-rollback smoke test is required to certify the rehearsal end-to-end; do not infer that from deployment API success alone.
