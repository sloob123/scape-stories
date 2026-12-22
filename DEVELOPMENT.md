# Development

Use JDK 11 and Gradle 8.10. Run `gradle clean test jar` to build and `gradle runIsolated` for a developer client with a separate test home. Online mode uses the real service. A new test home creates different credentials and cannot automatically reclaim an existing name. Keep your original credential files private.
