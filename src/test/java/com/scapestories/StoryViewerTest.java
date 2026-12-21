package com.scapestories;

import java.awt.Canvas;
import java.awt.Rectangle;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.*;
import java.util.List;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;
import static org.junit.Assert.*;

/** Viewer state, geometry, routing and synthetic Java event tests; no game is launched. */
public class StoryViewerTest
{
    private static final StoryState.Context SELF = new StoryState.Context(123, StoryState.Privacy.ON, List.of("Sample Friend"));
    private static final StoryState.Context OTHER = new StoryState.Context(456, StoryState.Privacy.ON, List.of("Sample Friend"));
    private static final BufferedImage IMAGE = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
    private static StoryState.Story story()
    {
        Instant now = Instant.now();
        return new StoryState.Story(IMAGE, "Original caption", now, now.plusSeconds(60));
    }
    private static StoryState.Demo demo() { return new StoryState.Demo(SELF.profile, "Sample Friend", story()); }

    @Test public void ownStoryRequiresLoggedInProfileAndImage()
    {
        StoryViewer viewer = new StoryViewer();
        assertFalse(viewer.openOwn(StoryState.Context.NONE, story()));
        assertFalse(viewer.openOwn(SELF, null));
        StoryState.Story story = story();
        assertTrue(viewer.openOwn(SELF, story));
        assertSame(story, viewer.peek().story);
        assertFalse(viewer.peek().isDemo());
        assertEquals("My story", viewer.peek().title());
        assertSame(viewer.peek(), viewer.validated(viewer.peek(), SELF, story, null));
    }

    @Test public void ownViewerClosesOnReplacementDeletionOrExpiry()
    {
        StoryViewer viewer = new StoryViewer();
        assertTrue(viewer.openOwn(SELF, story()));
        assertNull(viewer.validated(viewer.peek(), SELF, story(), null)); // replacement object
        assertNull(viewer.peek());
        assertTrue(viewer.openOwn(SELF, story()));
        assertNull(viewer.validated(viewer.peek(), SELF, null, null)); // deletion/expired store result
        assertNull(viewer.peek());
    }

    @Test public void profileChangeClosesOwnView()
    {
        StoryViewer viewer = new StoryViewer();
        StoryState.Story story = story();
        viewer.openOwn(SELF, story);
        assertNull(viewer.validated(viewer.peek(), OTHER, story, null));
        assertNull(viewer.peek());
        viewer.openOwn(SELF, story);
        assertNull(viewer.validated(viewer.peek(), StoryState.Context.NONE, story, null));
    }

    @Test public void demoViewClearlyLabeledAndRequiresCurrentFriend()
    {
        StoryViewer viewer = new StoryViewer();
        StoryState.Demo demo = demo();
        assertFalse(viewer.openDemo(OTHER, demo));
        assertFalse(viewer.openDemo(StoryState.Context.NONE, demo));
        assertTrue(viewer.openDemo(SELF, demo));
        assertTrue(viewer.peek().isDemo());
        assertTrue(viewer.peek().title().contains("not a friend post"));
        assertSame(demo.story, viewer.peek().story);
        assertSame(viewer.peek(), viewer.validated(viewer.peek(), SELF, null, demo));
        StoryState.Context removed = new StoryState.Context(SELF.profile, StoryState.Privacy.ON, List.of());
        assertNull(viewer.validated(viewer.peek(), removed, null, demo));
        assertFalse(viewer.openDemo(removed, demo));
    }

    @Test public void demoReplacementOrClearInvalidatesViewer()
    {
        StoryViewer viewer = new StoryViewer();
        viewer.openDemo(SELF, demo());
        assertNull(viewer.validated(viewer.peek(), SELF, null, demo()));
        viewer.openDemo(SELF, demo());
        assertNull(viewer.validated(viewer.peek(), SELF, null, null));
    }

    @Test public void staleRenderCannotClearNewerView()
    {
        StoryViewer viewer = new StoryViewer();
        viewer.openOwn(SELF, story());
        StoryViewer.View old = viewer.peek();
        viewer.openDemo(SELF, demo());
        StoryViewer.View newer = viewer.peek();
        assertNull(viewer.validated(old, SELF, null, null));
        assertSame(newer, viewer.peek());
    }

    @Test public void nativeFriendMessageAndDeleteMenusMatchColoredTarget()
    {
        int friends = InterfaceID.Friends.LIST;
        assertTrue(ScapeStoriesPlugin.isFriendStoryMenu("Message", "<col=ff0000>Sample_Friend</col>", friends, MenuAction.CC_OP, "Sample Friend"));
        assertTrue(ScapeStoriesPlugin.isFriendStoryMenu("Delete", "sample friend", friends, MenuAction.CC_OP_LOW_PRIORITY, "Sample Friend"));
        assertFalse(ScapeStoriesPlugin.isFriendStoryMenu("Message", "Another", friends, MenuAction.CC_OP, "Sample Friend"));
        assertFalse(ScapeStoriesPlugin.isFriendStoryMenu("Message", "Sample Friend", InterfaceID.Chatbox.CHAT_PRIVATE_FILTER, MenuAction.CC_OP, "Sample Friend"));
        assertFalse(ScapeStoriesPlugin.isFriendStoryMenu("Message", "Sample Friend", friends, MenuAction.RUNELITE, "Sample Friend"));
        assertFalse(ScapeStoriesPlugin.isFriendStoryMenu("Add friend", "Sample Friend", friends, MenuAction.CC_OP, "Sample Friend"));
    }

    @Test public void canvasLayoutCentersFitsLandscapePortraitAndSmallImage()
    {
        for (Rectangle canvas : List.of(new Rectangle(765, 503), new Rectangle(10, 20, 1200, 640), new Rectangle(350, 240))) {
            for (int[] size : new int[][] {{1600,900},{600,1200},{1,1}}) {
                StoryViewerOverlay.Layout layout = StoryViewerOverlay.layout(canvas, size[0], size[1], true);
                assertNotNull(layout);
                assertTrue(canvas.contains(layout.card));
                assertTrue(layout.card.contains(layout.photo));
                assertTrue(Math.abs(layout.card.getCenterX()-canvas.getCenterX()) <= 1);
                assertTrue(Math.abs(layout.card.getCenterY()-canvas.getCenterY()) <= 1);
                assertTrue(layout.photo.width > 0 && layout.photo.height > 0);
                double ratio = (double)size[0]/size[1];
                assertEquals(ratio, (double)layout.photo.width/layout.photo.height, 0.06);
            }
        }
        assertNull(StoryViewerOverlay.layout(new Rectangle(50,50), 800,600,true));
    }

    @Test public void largerViewerPaintsAndClipsWithoutChangingCallerGraphics()
    {
        StoryViewer viewer = new StoryViewer();
        viewer.openOwn(SELF, story());
        BufferedImage canvas = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0,0,800,600);
            Rectangle bounds = new Rectangle(20,20,765,503);
            StoryViewerOverlay.paint(g,bounds,viewer.peek());
            assertEquals(java.awt.Color.WHITE, g.getColor());
            assertEquals(java.awt.Color.WHITE.getRGB(),canvas.getRGB(1,1));
            assertNotEquals(java.awt.Color.WHITE.getRGB(),canvas.getRGB(30,30));
        } finally { g.dispose(); }
    }

    private static MouseEvent event(Canvas canvas, int kind, int button)
    {
        return new MouseEvent(canvas, kind, System.currentTimeMillis(), 0, 5, 5, 1, false, button);
    }

    @Test public void closingClickConsumesOnlyItsGestureAndNextPressPasses()
    {
        Canvas canvas = new Canvas();
        StoryViewer viewer = new StoryViewer();
        StoryViewerInput input = new StoryViewerInput(viewer);
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)).isConsumed());
        viewer.openOwn(SELF, story());
        assertTrue(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)).isConsumed());
        assertNull(viewer.peek());
        assertTrue(input.mouseDragged(event(canvas,MouseEvent.MOUSE_DRAGGED,MouseEvent.NOBUTTON)).isConsumed());
        assertTrue(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1)).isConsumed());
        assertTrue(input.mouseClicked(event(canvas,MouseEvent.MOUSE_CLICKED,MouseEvent.BUTTON1)).isConsumed());
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)).isConsumed());
        assertFalse(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1)).isConsumed());
    }

    @Test public void rightClickAlsoDismissesButOpeningMenuReleaseDoesNot()
    {
        Canvas canvas = new Canvas();
        StoryViewer viewer = new StoryViewer();
        StoryViewerInput input = new StoryViewerInput(viewer);
        viewer.openDemo(SELF, demo());
        assertFalse(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1)).isConsumed());
        assertNotNull(viewer.peek());
        assertTrue(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON3)).isConsumed());
        assertNull(viewer.peek());
        assertTrue(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON3)).isConsumed());
        assertTrue(input.mouseClicked(event(canvas,MouseEvent.MOUSE_CLICKED,MouseEvent.BUTTON3)).isConsumed());
    }

    @Test public void nextGesturePassesEvenIfPreviousReleaseAndClickWereNotDelivered()
    {
        Canvas canvas = new Canvas();
        StoryViewer viewer = new StoryViewer();
        StoryViewerInput input = new StoryViewerInput(viewer);
        viewer.openOwn(SELF, story());
        assertTrue(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)).isConsumed());
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)).isConsumed());
        assertFalse(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1)).isConsumed());
    }
}
