# ADR-0023: Account safety boundaries and capability scope

Status: accepted

Date: 2026-12-31

## Context

Admin and Web share credentials but have separate sa-token realms. A UI redirect alone cannot enforce initial,
reset or expired passwords. Optional Admin TOTP needs a password-authenticated challenge before session issuance,
encrypted secrets, atomic one-use factors, and revocation synchronized with both servers.

## Decision

- Infrastructure owns a scalar password lifecycle policy and the existing distributed per-user session lock.
  Application servers read users and enforce exact identity/change-password/logout exceptions. Infrastructure
  does not depend on the user domain; ARCH-012 remains unchanged.
- Administrator-created and administrator-reset credentials require change. Self-registration establishes the
  owner-selected password. Self change or verified email reset records UTC change
  time and clears that requirement. Expiry defaults to zero. V31 preserves ordinary existing users and marks only
  the historical seed credential, then defaults new database rows to restricted.
- Admin TOTP uses the established RFC 6238 `java-otp` library through the dependency BOM. A private JDBC store in
  Admin services holds AES-GCM ciphertext, security version, accepted time step, and recovery hashes (V32). It
  does not create a new domain module, persistence unit, or infrastructure-to-user dependency.
- The dedicated environment master key must contain 256 bits and is required only when TOTP is enabled. Random
  96-bit nonces and account-ID authenticated data prevent ciphertext substitution between users.
- Password authentication creates a five-minute, five-attempt challenge without access, refresh, or a new normal
  login session. Completion rechecks credential fingerprint and security version under the shared user lock.
  Six-digit, 30-second TOTP accepts one adjacent step on either side; a conditional SQL update prevents replay.
  Invalid login factors count against the account's existing failure policy across challenges and IPs. Password
  success does not clear attempts until full authentication completes; issuance and factor checks enforce lockout
  under the same shared lock.
- Ten 144-bit recovery codes are displayed once, hashed with SHA-256, and atomically consumed. Enrollment requires
  a recent password and new TOTP; disable/rotation require current password and TOTP or recovery. Security changes
  revoke both realms and indexed refresh under the shared lock. Admin refresh also checks an issuance security stamp.
- Only POST `/admin/auth/totp/verify` is anonymous; all setting handlers explicitly require Admin login. Both
  existing permission gates retain exhaustive coverage and recognize only these reviewed self-service handlers.
- Administrator recovery is POST `/admin/user/{userId}/reset-totp`, protected by `system:user:resetPwd`, user data
  scope, audit and caller rate limit. Delegated roles cannot reset platform admins. It clears the binding and recovery
  codes, then revokes both realms under the shared lock; it does not change the user's password.
- Request-local Web identity is cleared when authorization refuses or throws, as well as on successful request
  completion. Admin refresh validates lifecycle/security eligibility before consuming the indexed one-use token.
- Configured security paths omit logged parameters and bodies even in dev, while retaining request metadata.

## Consequences

Clients distinguish a challenge from a session and preserve `passwordChangeRequired`. Restricted sessions cannot
refresh or initialize business routes. Losing the encryption key prevents TOTP verification; recovery codes can
authenticate recovery and disable enrollment. Operators retain and protect the environment key independently.

Backend#30 and Admin#6/#7/Web#24/#25 form one coordinated merge and release batch. Complete all related merges and
default-branch checks before deploying the new backend or adopting quick-start snapshots, so restricted accounts have
the matching password-change UI. Publication uses client commits already merged into their main branches.

The capability-removal follow-up records its approved scope in this ADR after this account-safety branch.
