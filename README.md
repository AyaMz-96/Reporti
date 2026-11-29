# Reporti
A web and mobile platform for reporting urban issues across Tunisia.

## Database setup

Run these scripts once in the Supabase SQL Editor:

- [`database/contact_feedback.sql`](database/contact_feedback.sql) creates the contact-feedback inbox table.
- [`database/report_public_comments.sql`](database/report_public_comments.sql) creates the public discussion comments table. Public visitors can read comments; only authenticated users can submit them through the backend.

The agent treatment notes use a separate table and are not exposed in public report discussions.
