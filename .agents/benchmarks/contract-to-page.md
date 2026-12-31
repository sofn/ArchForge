# Contract to page benchmark

Task ID: `contract-to-page`. Freeze this task before starting the timer.

From clean sibling backend and client checkouts, expose an authenticated self-service endpoint and connect one browser page to it. The endpoint must obtain the user identity from the session, accept only the intended fields, and reject cross-account edits. Generate the OpenAPI snapshot from the backend and regenerate the client types. The page must preserve prior server data when saving fails and show success only after persistence.

Verification: backend validation/isolation tests, generated contract/type checks, browser success/failure/reload cases, and the existing client lint/type/build gates. Record the first gate, final outcome, human patch lines if measured, elapsed time and both source commits. Never hand-edit generated schemas or put tokens in browser storage.

Use temporary sibling checkouts and local services. Do not edit another benchmark's checkout or deploy the result.
