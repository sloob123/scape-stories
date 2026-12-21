package com.scapestories;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairPrivacyTest {
    @Test public void onlyMeDropsGrantAndPeer() {
        PairLink.Snapshot owner = new PairLink.Snapshot("alpha","opaque", StoryState.Privacy.FRIENDS,true);
        assertEquals("opaque",owner.access().get("grant").getAsString());
        PairLink.Snapshot restricted=owner.ownerOnly();
        assertEquals("",restricted.peerId);
        assertEquals("",restricted.access().get("grant").getAsString());
        assertEquals("OFF",restricted.access().get("mode").getAsString());
        assertFalse(restricted.access().has("name"));
    }
    @Test public void unknownAndOffDoNotGrant() {
        for (StoryState.Privacy mode : List.of(StoryState.Privacy.UNKNOWN,StoryState.Privacy.OFF)) {
            PairLink.Snapshot snapshot = new PairLink.Snapshot("alpha","opaque",mode,true);
            assertEquals("",snapshot.access().get("grant").getAsString());
            StoryState.Context ctx=new StoryState.Context(1,mode,List.of(StoryState.PAIRED));
            assertEquals("Visible only to you.",StoryPanel.audienceLabel(ctx,false));
        }
    }
    @Test public void narrowerChoiceWinsOverOpenChat() {
        StoryState.Context ctx = new StoryState.Context(1,StoryState.Privacy.ON,List.of());
        assertEquals("Visible only to you.",StoryPanel.audienceLabel(ctx,true));
        assertEquals("Visible to both paired clients.",StoryPanel.audienceLabel(ctx,false));
    }
}
