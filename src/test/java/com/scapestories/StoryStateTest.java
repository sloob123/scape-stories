package com.scapestories;

import java.awt.image.BufferedImage;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class StoryStateTest
{
    private static final class MutableClock extends Clock {
        Instant time = Instant.parse("2026-01-01T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return time; }
        void advance(long seconds) { time = time.plusSeconds(seconds); }
    }
    private final MutableClock clock = new MutableClock();
    private final StoryState store = new StoryState(clock);
    private final BufferedImage image = new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
    private StoryState.Story save(long profile, String caption, long seconds) {
        return store.save(profile,image,caption,Duration.ofSeconds(seconds));
    }
    @Test public void localStorySurvivesSyncUntilExpiry() {
        StoryState.Story shared = save(1,"shared",90);
        StoryState.Story local = save(1,"private",30);
        store.syncOwn(1, null);
        store.syncOwn(1, shared);
        assertSame(local, store.get(1));
        assertNull(store.get(2));
        clock.advance(30);
        store.syncOwn(1, shared);
        assertSame(shared, store.get(1));
        assertFalse(store.isLocal(1));
        save(1,"private",10);
        store.setOwn(1, shared);
        assertFalse(store.isLocal(1));
    }

    @Test public void oneStoryReplacementOnly()
    {
        StoryState.Story before = save(1,"first",20), after=save(1,"second",10);
        assertNotSame(before,after); assertSame(after,store.get(1)); assertEquals("second",store.get(1).caption);
    }
    @Test public void expiryExactBoundary()
    {
        save(1,"caption",2); clock.advance(1); assertNotNull(store.get(1));
        clock.advance(1); assertNull(store.get(1));
    }
    @Test public void accountIsolationAndOrdinaryLogout()
    {
        StoryState.Story original=save(41,"one",20);
        assertNull(store.get(StoryState.NO_PROFILE)); assertNull(store.get(42));
        save(42,"two",10);
        assertSame(original,store.get(41)); assertEquals("two",store.get(42).caption);
        clock.advance(10); assertNull(store.get(42)); assertSame(original,store.get(41));
    }
    @Test public void deleteOnlyOwnIdentity()
    {
        save(1,"one",30); save(2,"two",30); store.delete(1);
        assertNull(store.get(1)); assertNotNull(store.get(2));
    }
    @Test public void failedReplacementDoesNotLoseOldStory()
    {
        StoryState.Story original=save(1,"one",20);
        try { save(1,"bad",0); fail(); } catch (IllegalArgumentException expected) { }
        assertSame(original,store.get(1));
        try { store.save(1,image,"x".repeat(121),Duration.ofDays(1)); fail(); } catch (IllegalArgumentException expected) { }
        assertSame(original,store.get(1));
        try { store.save(1,image,"",Duration.ofSeconds(Long.MAX_VALUE)); fail(); } catch (IllegalArgumentException expected) { }
        assertSame(original,store.get(1));
    }
    @Test public void finiteMemoryRefusesWithoutEvicting()
    {
        for (int i=1;i<=StoryState.MAX_PROFILES;i++) save(i,"",10);
        try { save(99,"",10); fail(); } catch (IllegalStateException expected) { }
        assertNotNull(store.get(1));
        clock.advance(10); assertNotNull(save(99,"",30)); assertNull(store.get(1));
    }
    @Test public void customDuration()
    {
        assertEquals(Duration.ofSeconds(17),StoryState.duration("17",TimeUnit.SECONDS));
        assertEquals(Duration.ofMinutes(37),StoryState.duration("37",TimeUnit.MINUTES));
        assertEquals(Duration.ofHours(79),StoryState.duration("79",TimeUnit.HOURS));
        assertEquals(Duration.ofDays(19),StoryState.duration("19",TimeUnit.DAYS));
    }
    @Test public void invalidDurationAndOverflow()
    {
        for(String arg: new String[]{"", "0", "-1", "1.5","9223372036854775807"}) {
            try { StoryState.duration(arg,TimeUnit.DAYS); fail(arg); }
            catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void candidatePrivacyIsFailClosed()
    {
        assertEquals(StoryState.Privacy.ON,StoryState.Privacy.parse("<col=00ff00>On</col>"));
        assertEquals(StoryState.Privacy.FRIENDS,StoryState.Privacy.parse("Friends"));
        assertEquals(StoryState.Privacy.OFF,StoryState.Privacy.parse("Off"));
        assertFalse(StoryState.Privacy.OFF.mayPublishRemotely());
        assertFalse(StoryState.Privacy.parse("Private").mayPublishRemotely());
        assertFalse(StoryState.Privacy.parse(null).mayPublishRemotely());
    }
    @Test public void demoRequiresKnownLocalFriendAndIsLabeled()
    {
        StoryState.Context context=new StoryState.Context(1,StoryState.Privacy.OFF,List.of("Some Friend"));
        try { store.setDemo(context,"Other",image); fail(); } catch (IllegalArgumentException expected) { }
        store.setDemo(context,"some_friend",image);
        assertNotNull(store.demoFor(context));
        assertTrue(store.demoFor(context).story.caption.contains("not a friend post"));
        // A demo is synthetic and does not imply any visibility or online status, even with Off.
        assertNull(store.demoFor(new StoryState.Context(1,StoryState.Privacy.OFF,List.of("Other"))));
    }
    @Test public void demoExpiresAndNeverCrossesProfile()
    {
        StoryState.Context context=new StoryState.Context(1,StoryState.Privacy.ON,List.of("Friend"));
        store.setDemo(context,"Friend",image);
        assertNull(store.demoFor(new StoryState.Context(2,StoryState.Privacy.ON,List.of("Friend"))));
        store.setDemo(context,"Friend",image); clock.advance(600); assertNull(store.demoFor(context));
    }
    @Test public void concurrentReplacementHasOneActiveValue()
    {
        ExecutorService threads=Executors.newFixedThreadPool(4);
        try {
            List<Future<StoryState.Story>> results=new ArrayList<>();
            for (int i=0;i<20;i++) {
                final int n=i; results.add(threads.submit(()->save(1,"story "+n,100)));
            }
            for (Future<StoryState.Story> f:results) f.get(2,TimeUnit.SECONDS);
            assertNotNull(store.get(1));
            assertTrue(store.get(1).caption.startsWith("story "));
            store.delete(1); assertNull(store.get(1));
        } catch (Exception e) { throw new AssertionError(e); }
        finally { threads.shutdownNow(); }
    }
}
