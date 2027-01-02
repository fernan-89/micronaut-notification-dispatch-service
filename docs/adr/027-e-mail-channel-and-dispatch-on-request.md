# ADR-027: An E-mail Channel, and a Dispatch on Request

## Status
Accepted. Adds to [ADR-023](023-notification-dispatch-fsm-and-channels.md).

## Context
A person on call has to be told by something they carry. The service could only write to its log or post to one global webhook. And it sent by itself only
the welcome message of a new user: whoever created a notification through the API had to move its status by hand, which sends nothing.

## Decision
- **`EMAIL` is a third channel**, off by default, through any SMTP server (`THINKLAB_SMTP_*`). The password is only in the environment.
- **The connection is encrypted.** `STARTTLS` (the default) and `TLS` check the name of the server and send nothing without encryption. `NONE` exists for a relay
  on the same machine and for the test double of the e2e.
- **One address per notification**, and plain text. Control characters in the subject become spaces, so nobody adds a header or a hidden recipient.
- **`PUT /{id}/control/dispatch` sends now** and answers the notification as it ended: `DELIVERED`, or `FAILED` with the kind of failure. It reserves the
  notification first, like the dispatch of an event (ADR-025), so two calls send one message.
- **What the mail server says stays in the log.** The notification keeps only the name of the failure, because an answer can carry addresses.

## Consequences
- `DELIVERED` means that the mail server took the message, not that somebody read it. Whoever needs an answer, like the on-call service, goes by the incident.
- A failed notification is not sent again by itself. The caller creates another, as the on-call service does.
- SMS and phone calls need a paid provider and are left out.
