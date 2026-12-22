package com.scapestories;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairPrivacyTest {
    @Test public void noKeysOrRequestsWhenDisabled() {
        PairLink link = new PairLink(new okhttp3.OkHttpClient(), () -> {
            throw new AssertionError("Unexpected key access");
        }, () -> false);
        link.bindProfile(10);
        assertEquals("API off", assertThrows(java.io.IOException.class, () -> link.join("alpha")).getMessage());
        for (StoryState.Privacy mode : List.of(StoryState.Privacy.UNKNOWN, StoryState.Privacy.OFF)) {
            PairLink.Snapshot closed = new PairLink.Snapshot("alpha", mode, List.of("beta"));
            assertEquals("Sharing disabled", assertThrows(java.io.IOException.class,
                () -> link.post(closed, StoryImages.icon(), "private", 1)).getMessage());
        }
    }
}
