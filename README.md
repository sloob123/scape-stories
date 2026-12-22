# Scape Stories

A RuneLite plugin for sharing a screenshot and a short caption from the Friends List. **Development preview for Windows.** This build is under Plugin Hub review and has not been approved yet. The service is experimental. Do not post sensitive content.

## Getting started

1. Enable Scape Stories. Online access defaults to off. Read the warning in RuneLite settings and enable **Connect to Scape Stories API** for this profile to share and view online stories. Restart to switch characters.
2. Choose **Add a story** or press **Ctrl+Shift+S**. Pick the game viewport, full game frame or a manual crop. The editor masks the native chatbox and split private messages. Check for floating text, names, custom overlays and other private details.
3. Review the audience, add up to 120 characters and choose 1, 6 or 24 hours. **Post story** replaces your current post. Capturing alone does not upload it.
4. Hover over a camera beside a friend for a preview or right-click for a larger view. Click outside to close. Right-click a friend with a story, choose **Report story**, select a reason and click **Send report**. Reports remain available until expiry, replacement or deletion. Use **My story** to review or delete your post.

| Game Private setting | Default audience | With Allow public stories enabled |
| --- | --- | --- |
| Off | Save locally | Save locally |
| Unreadable | Posting disabled | Posting disabled |
| Friends | Registered friends | Registered friends |
| On | Registered friends | All signed-in service users |

With Private Off, new images and captions stay in memory until expiry, logout or plugin shutdown. On successful sync, an existing upload becomes hidden from other players until expiry, replacement or deletion, even if you later enable sharing. Offline changes cannot hide a server post. Delete a shared post before disconnecting to remove it immediately.

Uploads including replacements are limited to five attempts per account and twenty per IP in ten minutes. A further IP attempt blocks uploads for fifteen minutes. Viewing, deletion and reports have separate limits.

Friends-only refers to registered names on your list when you post. Character ownership is **unverified**. Never rely on a story to verify someone’s identity. Other users can share inappropriate or misleading images. Changes take effect on successful server updates. Loosening settings does not expand an existing restricted post. Logging out or disabling the plugin does not delete a post. Delete it first and check that deletion succeeded.

## Your data

- **Not saved:** your friends list. Friend names are sent while connected, only to find stories and control who can see yours.
- **Temporary:** posts stay in server memory until they expire or you replace or delete them. The audience you choose and the moderator can view them.
- **Kept:** your character name, hashed account ID and a key check, so the service can recognize you, plus any moderation rules.
- **Never requested:** your Jagex password or login codes.

Traffic passes through Cloudflare. See [privacy](PRIVACY.md) for full details.

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean test jar` to build and `gradle runIsolated` for a developer client with a separate test home. Online mode uses the real service. A new test home creates different credentials and cannot automatically reclaim an existing name. Keep your original credential files private.

## Help

Use [Issues](https://github.com/sloob123/scape-stories/issues) for reproducible bugs with redacted details. See [privacy](PRIVACY.md) and [reporting](SECURITY.md) before sharing information. Independent community project. No affiliation with Jagex or RuneLite.
