# Meta definition evolution benchmark

Task ID: `meta-evolution`. Freeze this task before starting the timer.

From a clean ArchForge checkout, define a small inventory meta table with a name, quantity and owner. Preview the definition, then add a nullable field without losing existing data. Demonstrate the compatibility report, explicit application, and rejection of an incompatible field change. Preserve applied migrations and manually modified generated files. Use table codes as public identity and the existing single persistence topology.

Verification: definition/schema validation, CLI preview behavior and affected compatibility/data-preservation tests. Record the first real gate, final outcome, measured human patch lines or an explicit unknown, elapsed time, commit and environment. Keep the definition, preview and test output in the change's benchmark evidence.

Run in an isolated checkout/database, with scheduler disabled for one-shot CLI operations. Do not import definitions into a live deployment.
