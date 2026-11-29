# Reporti
A web and mobile platform for reporting urban issues across Tunisia.

## Database setup

Run these scripts once in the Supabase SQL Editor:

- [`database/contact_feedback.sql`](database/contact_feedback.sql) creates the contact-feedback inbox table.
- [`database/report_public_comments.sql`](database/report_public_comments.sql) creates the public discussion comments table. Public visitors can read comments; only authenticated users can submit them through the backend.
- [`database/report_public_comments_replies.sql`](database/report_public_comments_replies.sql) adds reply support (`parent_comment_id`) and allows anonymous authors on public comments. Run it after `report_public_comments.sql`.
- [`database/ai_features.sql`](database/ai_features.sql) adds the duplicate-tracking columns used by the AI features (see below).
- [`database/report_translations.sql`](database/report_translations.sql) creates the cache for AI post translations (see below).

The agent treatment notes use a separate table and are not exposed in public report discussions.

## Running the backend

1. Copy [`.env.example`](.env.example) to `.env` in the project root (next to `pom.xml`) and fill in your values.
2. `./mvnw spring-boot:run` (Windows: `mvnw.cmd spring-boot:run`) starts the API on port 8090.

## Running the web app

```
cd web
npm install
npm start
```

## AI features

Both features live inside the Spring Boot app (package `com.example.Reporti.ai`) and are used by sector managers in the Angular web app. The Gemini key stays on the server: the browser never talks to Gemini.

### Setup

1. Run [`database/ai_features.sql`](database/ai_features.sql) in the Supabase SQL Editor.
2. Create a key in [Google AI Studio](https://aistudio.google.com/apikey) and add `GEMINI_API_KEY=...` to your `.env` (see [`.env.example`](.env.example)).
3. Optional: set `GEMINI_MODEL` if the default in `application.properties` is not available for your key.

Without a key the app behaves exactly as before; duplicate detection is just skipped.

### Agent recommendation

In **Assignments**, the *Assign Agent* dialog ranks the available agents of the manager's sector for the report: 40 points for covering the report's category, 30 for working in its sector, up to 30 for a light workload (5 points off per open task). The best agent that covers the category is marked *Recommended*. This is plain scoring (no LLM), so the result is explainable. Endpoint: `GET /api/ai/reports/{id}/agent-recommendations`.

### Duplicate reports

When a report is created, a background job looks for older open reports of the **same category**, within `ai.duplicates.radius-meters` (500 m) and `ai.duplicates.window-hours` (72 h). If there are candidates, Gemini decides whether the new report describes the same incident, and answers with a confidence:

| Confidence | What happens |
| --- | --- |
| `>= ai.duplicates.auto-confidence` (0.85) | Automatic action, set by `ai.duplicates.auto-action`: `MERGE` (default), `REMOVE` or `FLAG_ONLY` |
| between `review-confidence` (0.60) and `auto-confidence` | Flagged for the sector manager under **Duplicates > Needs review** |
| below | Nothing happens |

- Nothing is ever deleted: a merged or removed report is archived and points to the report that stays (always the older one). On a merge, its photos and videos move to the report that stays.
- The citizen who filed the affected report is notified (`DUPLICATE_MERGED`, `DUPLICATE_REMOVED`, `DUPLICATE_RESTORED`).
- Sector managers can merge, remove or dismiss a flagged report, and **undo** any merge or removal, from the **Duplicates** page (`/sector/duplicates`), limited to their own sector.
- If Gemini fails (quota, network, blocked answer), the report simply stays as submitted.

**Manual check.** The **Duplicates** page has a *Check for duplicates now* button that rechecks the sector's newest open, unassigned reports (no pending request to an agent), oldest first. It is capped by `ai.duplicates.scan-max-reports` (30 reports per press) and rate limited by `ai.duplicates.scan-cooldown-seconds` (30 s), so it cannot burn through the Gemini quota: only reports that have a nearby candidate cost a call. Endpoints: `POST` / `GET /api/ai/duplicates/scan`.

### Post translation ("See translation")

Under each report on **Home** and **Reports**, a *See translation* link translates the title and description into the language of the interface (English, French or Arabic) with Gemini; *See original* switches back. If the report is already in the reader's language, it says so.

- Each report is translated **once per language**: the result is stored in `report_translations`, so every later reader gets it from the database at no cost.
- Public, like the report list. Only translations that are not cached count against a per-visitor limit (`ai.translation.rate-limit-per-minute`, default 20). Switch the feature off with `AI_TRANSLATION_ENABLED=false`.
- Endpoint: `GET /api/reports/{id}/translation?lang=fr`.
