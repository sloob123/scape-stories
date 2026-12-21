# Data and privacy

Connecting sends HTTPS requests to stories.kcharlebois.com through Cloudflare. The server receives your character name, a stable SHA-256 fingerprint derived from your RuneLite account hash and a random plugin-specific credential. The raw account hash stays on your device. No Jagex password is requested. The server associates the name with the fingerprint and a credential verifier. First registration does not prove ownership.

Windows protects the credential using DPAPI in the scape-stories/credentials folder inside your RuneLite directory. Losing the file or changing Windows users can prevent access. Never attach it to an issue. There is no automatic recovery.

While connected, polling normally occurs every five seconds. It sends normalized friend names, known story IDs and effective visibility. These names are processed for lookup and permissions. The service uses per-story tags for access and does not save a persistent friends list. A viewer may already have seen or copied a post before access changes.

Posting sends the selected image, caption, duration, audience and applicable friend names. Images are re-encoded. Posts and access grants are in memory and may disappear on restart. They expire after the selected duration unless removed or replaced sooner. Administrators can moderate posts. Sessions last up to 15 minutes before renewal. Registration records and moderation rules persist independently of story expiry. The proxy and host process IP addresses for routing, rate limits and abuse prevention. Infrastructure logs can have separate retention periods.

To stop polling, disable the plugin. To remove an active post, use Delete while connected before disabling. Do not assume that deleting a post removes registry records or copies saved by others.
