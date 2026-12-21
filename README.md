# Scape Stories

A RuneLite plugin for sharing a screenshot and a short caption from the Friends List. **Development preview for Windows.** This build has not been submitted to the Plugin Hub. The service is experimental. Do not post sensitive content.

## Getting started

1. Enable Scape Stories and open its sidebar. Read the disclosure before choosing **Connect**. This starts network requests for the current character. Restart the client to switch characters.
2. Choose **Add a story** or press **Ctrl+Shift+S**. Pick the game viewport, full game frame or a manual crop. Check for chat, private messages, names and other details you want to keep private.
3. Review the audience, add up to 120 characters and choose 1, 6 or 24 hours. **Post story** replaces your current post. Capturing alone does not upload it.
4. Hover over a camera beside a friend for a preview or right-click for a larger view. Click outside to close. Use **My story** to review or delete your post.

| Game Private setting | Default audience | With Allow public stories enabled |
| --- | --- | --- |
| Off or unreadable | Posting disabled | Posting disabled |
| Friends | Registered friends | Registered friends |
| On | Registered friends | All signed-in service users |

Friends-only refers to registered names on your list when you post. Character ownership is **unverified**. Never rely on a story to verify someone’s identity. Other users can share inappropriate or misleading images. Changes take effect on successful server updates. Loosening settings does not expand an existing restricted post. Logging out or disabling the plugin does not delete a post. Delete it first and check that deletion succeeded.

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean test jar` to build and `gradle runIsolated` for a developer client with a separate test home. Online mode uses the real service. A new test home creates different credentials and cannot automatically reclaim an existing name. Keep your original credential files private.

## Help

Use [Issues](https://github.com/sloob123/scape-stories/issues) for reproducible bugs with redacted details. See [privacy](PRIVACY.md) and [reporting](SECURITY.md) before sharing information. Independent community project. No affiliation with Jagex or RuneLite.
