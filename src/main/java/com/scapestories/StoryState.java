package com.scapestories;

import java.awt.image.BufferedImage;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

final class StoryState
{
    static final long NO_PROFILE = -1L;
    static final int CAPTION_LIMIT = 120; // provisional prototype UI limit
    // Prevent large resource growth when testing multiple characters. Refuse, don't evict active stories.
    static final int MAX_PROFILES = 8;

    enum Privacy
    {
        ON, FRIENDS, OFF, UNKNOWN;
        static Privacy parse(String text)
        {
            if (text == null) return UNKNOWN;
            switch (text.replaceAll("<[^>]*>", "").strip().toLowerCase(Locale.ROOT)) {
                case "on": return ON;
                case "friends": return FRIENDS;
                case "off": return OFF;
                default: return UNKNOWN;
            }
        }
        boolean mayPublishRemotely() { return this == ON || this == FRIENDS; }
    }

    static String nameKey(String name)
    {
        if (name == null) return "";
        return name.replaceAll("<[^>]*>", "").replace('\u00a0', ' ').replace('_', ' ')
            .strip().toLowerCase(Locale.ROOT);
    }

    static Duration duration(String input, TimeUnit unit)
    {
        try {
            long number = Long.parseLong(input.strip());
            if (number <= 0) throw new IllegalArgumentException("Enter a positive whole number.");
            long multiplier;
            switch (unit) {
                case SECONDS: multiplier = 1; break;
                case MINUTES: multiplier = 60; break;
                case HOURS: multiplier = 3600; break;
                case DAYS: multiplier = 86400; break;
                default: throw new IllegalArgumentException("Unsupported duration unit.");
            }
            return Duration.ofSeconds(Math.multiplyExact(number, multiplier));
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new IllegalArgumentException("Invalid or too-large duration.", ex);
        }
    }

    static final class Context
    {
        static final Context NONE = new Context(NO_PROFILE, Privacy.UNKNOWN, Collections.emptyList());
        final long profile;
        final Privacy privacy;
        final List<String> friends;
        private final Set<String> friendKeys;
        Context(long profile, Privacy privacy, List<String> friends)
        {
            this.profile = profile;
            this.privacy = Objects.requireNonNull(privacy);
            this.friends = Collections.unmodifiableList(new ArrayList<>(friends));
            Set<String> keys = new HashSet<>();
            for (String friend : this.friends) keys.add(nameKey(friend));
            this.friendKeys = Collections.unmodifiableSet(keys);
        }
        boolean loggedIn() { return profile != NO_PROFILE; }
        boolean containsFriend(String name) {
            String key = nameKey(name);
            return !key.isEmpty() && friendKeys.contains(key);
        }
        @Override public boolean equals(Object obj)
        {
            if (!(obj instanceof Context)) return false;
            Context other = (Context) obj;
            return profile == other.profile && privacy == other.privacy && friends.equals(other.friends);
        }
        @Override public int hashCode() { return Objects.hash(profile, privacy, friends); }
    }

    static final class Story
    {
        final BufferedImage image;
        final String caption;
        final Instant created, expires;
        Story(BufferedImage image, String caption, Instant created, Instant expires)
        {
            this.image = Objects.requireNonNull(image);
            this.caption = Objects.requireNonNull(caption);
            this.created = created;
            this.expires = expires;
        }
        boolean activeAt(Instant time) { return time.isBefore(expires); }
    }

    static final class Demo
    {
        final long profile;
        final String name;
        final Story story;
        final boolean live;
        Demo(long profile, String name, Story story) { this(profile,name,story,false); }
        Demo(long profile, String name, Story story, boolean live) { this.live=live; this.profile = profile; this.name = name; this.story = story; }
    }

    private final Clock clock;
    private final Map<Long, Story> own = new HashMap<>();
    private final java.util.Set<Long> localOnly = new java.util.HashSet<>();
    private Demo demo;

    StoryState(Clock clock) { this.clock = Objects.requireNonNull(clock); }

    synchronized Story save(long profile, BufferedImage image, String caption, Duration ttl)
    {
        if (profile == NO_PROFILE) throw new IllegalArgumentException("No active character.");
        Objects.requireNonNull(image);
        Objects.requireNonNull(caption);
        Objects.requireNonNull(ttl);
        if (caption.codePointCount(0, caption.length()) > CAPTION_LIMIT)
            throw new IllegalArgumentException("Caption must be at most " + CAPTION_LIMIT + " characters.");
        if (ttl.isZero() || ttl.isNegative()) throw new IllegalArgumentException("Duration must be positive.");
        Instant now = clock.instant(), expiry;
        try { expiry = now.plus(ttl); }
        catch (DateTimeException | ArithmeticException e) { throw new IllegalArgumentException("Duration is too large.", e); }
        if (image.getWidth() > StoryImages.MAX_STORY_WIDTH || image.getHeight() > StoryImages.MAX_STORY_HEIGHT)
            throw new IllegalArgumentException("Story image is too large.");
        prune();
        if (!own.containsKey(profile) && own.size() >= MAX_PROFILES)
            throw new IllegalStateException("Local prototype has reached its eight-character memory limit.");
        Story result = new Story(image, caption, now, expiry);
        own.put(profile, result);
        localOnly.add(profile);
        return result;
    }

    synchronized Story get(long profile)
    {
        Story story = own.get(profile);
        if (story != null && !story.activeAt(clock.instant())) { own.remove(profile); return null; }
        return story;
    }

    synchronized boolean isLocal(long profile) {
        return get(profile) != null && localOnly.contains(profile);
    }

    synchronized void syncOwn(long profile, Story story) {
        if (!isLocal(profile)) setOwn(profile, story);
    }

    synchronized void setOwn(long profile, Story story) {
        localOnly.remove(profile);
        if (story == null) own.remove(profile);
        else own.put(profile, story);
    }

    static final String PAIRED = "Paired player";
    synchronized void setIncoming(Context context, Story story) {
        if (story == null || !context.containsFriend(PAIRED) || !story.activeAt(clock.instant())) {
            demo = null;
        } else if (demo == null || demo.profile != context.profile || demo.story != story) {
            demo = new Demo(context.profile, PAIRED, story);
        }
    }

    synchronized void delete(long profile) { localOnly.remove(profile); own.remove(profile); }

    synchronized void setDemo(Context context, String name, BufferedImage image)
    {
        if (!context.loggedIn() || !context.containsFriend(name))
            throw new IllegalArgumentException("Choose a current friend from your local list.");
        Instant now = clock.instant();
        demo = new Demo(context.profile, name, new Story(image, "Simulated preview — not a friend post.", now, now.plusSeconds(600)));
    }

    synchronized Demo demoFor(Context context)
    {
        if (demo != null && (!demo.story.activeAt(clock.instant()) || demo.profile != context.profile
            || !context.containsFriend(demo.name))) demo = null;
        return demo;
    }

    synchronized void clearDemo() { demo = null; }
    synchronized void prune() { Instant now = clock.instant(); own.values().removeIf(s -> !s.activeAt(now)); localOnly.retainAll(own.keySet()); }
    synchronized void clear() { own.clear(); localOnly.clear(); demo = null; }
}
