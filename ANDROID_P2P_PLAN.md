# SCP Messenger Android P2P migration

Status: architecture preparation only. No APK is built yet.

## Product requirements
- Android app, not a browser tab.
- Messages and attachments are stored on each participant's device (SQLite + app-private files).
- Deliver only while sender and recipient are online; no offline mailbox or server-side message history.
- Support 1:1 chats and small group chats across 2+ phones.
- End-to-end encryption; never trust a signaling service with plaintext or attachment contents.

## Proposed architecture
- Native Android client (Kotlin).
- Room/SQLite for local conversations, contacts, message states and attachment metadata.
- App-private filesystem for downloaded attachments.
- WebRTC DataChannels for direct peer-to-peer message and file transfer.
- A minimal signaling/rendezvous service exchanges only ephemeral connection setup data (SDP/ICE, peer presence and short-lived room membership). It must not persist messages, files, credentials or chat history.
- STUN helps peers discover network routes. TURN is an optional connectivity fallback; when used, traffic is relayed temporarily but remains encrypted. Without TURN, some mobile/carrier/NAT combinations will not connect.
- Group chats use a small WebRTC mesh initially; each participant establishes a connection to the other online participants. This is suitable only for small groups, not large public channels.

## Important networking constraint
Two phones on the public internet cannot reliably discover and establish a WebRTC connection using only each other's app and no rendezvous path. They need a signaling path (or a manual out-of-band exchange of connection offers). STUN is not a signaling server. The first usable build must therefore either:
1. use a tiny signaling endpoint that carries setup metadata only and stores no chat data, or
2. require users to exchange connection QR codes manually, which is less convenient and is not automatic discovery.

A fully serverless, automatic "open app and find everyone by ID" experience is not realistic across arbitrary mobile networks.

## Migration notes
The current web client is tightly coupled to the Express API, Socket.IO events, server-side accounts/chats/messages, and S3-compatible file storage. Wrapping the existing page in a WebView would not meet the local-first/no-message-server requirement. The Android P2P client therefore needs a separate native data and transport layer; the existing web/server application should remain unchanged during the prototype.

## Security housekeeping
The existing repository has environment and TLS key material committed in its history. Treat any credentials/private keys in those files as exposed: rotate/revoke them and remove them from future commits/history as appropriate before deploying any server. Do not copy those secrets into the Android app.

## Milestones
1. Native Android shell, local database, local attachment storage.
2. Device identity and QR-based pairing for an initial two-phone test.
3. WebRTC DataChannel text and file transfer; online-only delivery.
4. Small-group mesh and connection recovery.
5. Optional minimal signaling service for convenient ID-based discovery; no message/file persistence.
6. GitHub Actions debug APK build and install/test instructions.

## Current status
Only this migration plan has been added. No messaging implementation or APK is available yet.
