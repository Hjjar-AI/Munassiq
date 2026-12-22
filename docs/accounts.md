# Account milestone

## Permissions

Every account is a regular user. Additional role grants are independent:
organizer, moderator and admin. Admin is not Django's unrestricted superuser.
Moderation accepts moderator or admin; administrative routes require admin,
plus the configured IP allowlist when enabled. Creator permissions require
organizer even for admins/moderators.
The verified organizer badge will derive from the organizer role.

Policy updates create a new immutable version; existing signup consent remains
attached to its original version. New signup requires the latest policy ID.
Bootstrap is a local, one-time exception to public signup and does not grant organizer.

Login failures persist account and IP lockout counters. Login requests have an
additional route/IP limit. Staff have a stricter default threshold. Successful
login attempts also count toward the bounded lockout window to limit abuse.
Source IP headers are accepted only from an explicitly configured loopback proxy.
No CAPTCHA or two-factor authentication is added.

Bearer sessions store only token hashes. Refresh rotates tokens within a write
transaction. Revoked, expired or banned sessions cannot access protected endpoints.
Banned login with correct credentials returns the ban reason; incorrect credentials
return the generic failure. Bans retain account records and revoke sessions.
Bans now suppress queued pushes and remove devices; unban does not replay old
notifications. See [notification behavior](notifications.md).

## Organizer applications

`POST /api/v1/organizer-requests/` is multipart, with fields `name`, `workplace`,
`reason` and `credential`. It requires a verified email. Only one open request is
allowed per account; rejected applicants and users whose organizer role was removed
can reapply immediately. Approval is required again; existing verification, active-account
and upload rate-limit rules still apply.
Credentials accept JPEG/PNG or an unencrypted PDF, at most 5 MB.
A streaming upload handler stops oversized file data before the complete file is stored. Image decoding
and re-encoding strips metadata; PDF parsing validates basic document structure.
This is file-type validation, not a malware scanner. Files are stored with random
names outside public media and are accessible only through audited moderator/admin
attachment downloads. Server directories must already be prepared by the helper.

Review queue displays the lock holder's name. Claim is atomic; only the holder can
decide. Locks do not expire automatically; an admin can unlock. Approval grants
organizer and rejection leaves roles unchanged. Documents are removed after the
committed decision. Decisions queue bilingual email and an essential push intent;
the configured notification worker attempts delivery.

Account emails name Munassiq, say how long the link lasts and what to do if you did
not ask for it. API errors follow `Accept-Language`: `core/messages.py` holds the
Arabic wording, and a test fails when an error in the code has none.

## Data deletion and export

Account export includes current account details, consents, application metadata
and session dates. Passwords, token hashes, raw tokens and credential files are excluded.
Own deletion requires the current password; admin deletion is audited. The last
active admin cannot be banned, deleted or stripped of the admin role.
Dependent account records are removed and audit actors become anonymous references.
Private-file cleanup follows the commit. Published items transfer to moderator stewardship with personal author/contact
references removed; account deletion releases registration seats and removes unpublished items.

## Scheduled work

`cleanup_accounts` and `send_account_emails` record runs in `MaintenanceRun`.
Cleanup is repeatable; SMTP retries are bounded by message expiry with exponential
backoff. SMTP can duplicate a message if the process crashes after acceptance.
No real email, FCM or internet HTTPS verification has occurred yet.
