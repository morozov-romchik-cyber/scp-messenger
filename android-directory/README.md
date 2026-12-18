Cloudflare deployment
# Optional global directory (prototype, not deployed)
A managed Cloudflare Worker + SQLite Durable Object, independent of the existing website.
Only normalized nicknames, public keys, and fingerprints are retained. The unique database
constraints and atomic transaction prevent simultaneous claims of the same nickname.
No passwords, recovery codes, files, messages, or local admin permissions are sent.
The app must be configured with a single common trusted HTTPS directory origin before
global registration can be enabled. Existing offline accounts retain their local identity;
a conflicting name must be resolved explicitly, not overwritten.
Reserved administrative names require an operator-configured ADMIN_FINGERPRINT.
Global names do not confer administrative permissions on other devices.

Local protocol test: node --test test/protocol.test.mjs
Deployment (owner approval required): configure Cloudflare account, abuse/rate limits,
backup and name recovery policy, set ADMIN_FINGERPRINT, then deploy using Wrangler.
Do not place provider API tokens or private keys in the repository or APK.
The directory is not a messaging relay. WebRTC signaling, authenticated session binding,
ICE/TURN, online delivery and Android integration still need implementation and tests.
A public directory necessarily reveals claimed usernames and public keys to the provider.
Without an online shared directory, offline-only names cannot be globally unique.

## Signaling prototype
POST /v1/signal supports signed send, poll, and ack requests by registered keys. A request binds the action, sender, recipient, session ID, signal type, base64 payload, nonce and time. Only offer/answer/ICE metadata is intended. Signals expire after two minutes; nonce records are retained for the replay window. Mailboxes are bounded, and polling is authenticated. The Android client checks the sender's public-key fingerprint against a trusted key, verifies signatures, and acknowledges after processing. Neither endpoint is deployed or connected to a WebRTC engine yet. Network addresses in SDP/ICE are visible to the service; production deployment requires abuse controls and a privacy disclosure. Run all protocol and SQLite mailbox tests with node --test test/*.test.mjs (Node 22).
