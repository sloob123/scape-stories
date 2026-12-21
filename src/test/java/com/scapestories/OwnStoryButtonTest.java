package com.scapestories;

import java.awt.Canvas;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;
import static org.junit.Assert.*;

public class OwnStoryButtonTest
{
    private static final Rectangle CANVAS = new Rectangle(765,503);
    private static StoryState.Story story()
    {
        Instant now = Instant.now();
        return new StoryState.Story(new BufferedImage(5,5,BufferedImage.TYPE_INT_RGB),"test",now,now.plusSeconds(60));
    }

    @Test public void fixedFriendsHeaderNeedsNoFooterGap()
    {
        Rectangle list = new Rectangle(550,240,165,185);
        Rectangle ignore = new Rectangle(714,207,16,16);
        Rectangle bar = OwnStoryButton.titleBar(new Rectangle(545,206,170,18),list,ignore,CANVAS);
        Rectangle mark = OwnStoryButton.buttonBounds(bar);
        assertNotNull(mark);
        assertTrue(bar.contains(mark));
        assertTrue(CANVAS.contains(bar));
        assertFalse(bar.intersects(list));
        assertFalse(bar.intersects(ignore));
        assertEquals(215,mark.y+mark.height/2);
    }

    @Test public void headerWorksWithoutOptionalWidgetsAndAvoidsClippedControls()
    {
        Rectangle list = new Rectangle(800,400,166,270);
        Rectangle large = new Rectangle(1000,800);
        assertNotNull(OwnStoryButton.buttonBounds(OwnStoryButton.titleBar(null,list,null,large)));
        assertNull(OwnStoryButton.titleBar(null,list,null,CANVAS));
        assertNull(OwnStoryButton.titleBar(null,null,null,large));
        assertNull(OwnStoryButton.titleBar(null,list,new Rectangle(835,360,16,16),large));
        assertNull(OwnStoryButton.buttonBounds(null));
    }

    @Test public void ownPostAloneNeverCreatesAFriendMenu()
    {
        StoryState state = new StoryState(java.time.Clock.systemUTC());
        StoryState.Context ctx = new StoryState.Context(11,StoryState.Privacy.ON,java.util.List.of(StoryState.PAIRED));
        state.setOwn(11,story());
        assertNull(state.demoFor(ctx));
        state.setIncoming(ctx,story());
        assertNotNull(state.demoFor(ctx));
        state.setIncoming(ctx,null);
        assertNull(state.demoFor(ctx));
        assertNotNull(state.get(11));
        StoryState.Story expired = new StoryState.Story(story().image,"",Instant.EPOCH,Instant.EPOCH.plusSeconds(1));
        state.setIncoming(ctx,expired);
        assertNull(state.demoFor(ctx));
        assertFalse(ScapeStoriesPlugin.isFriendStoryMenu("Message","Someone",InterfaceID.Friends.LIST,MenuAction.CC_OP,""));
    }

    @Test public void hitExpiresAndHideClearsGeometry()
    {
        OwnStoryButton button=new OwnStoryButton();
        StoryState.Story story=story();
        Rectangle mark=new Rectangle(12,20,14,14);
        button.show(11,story,mark,10L);
        OwnStoryButton.Hit h=button.hit();
        mark.x=100;
        assertSame(story,h.story);
        assertEquals(11,h.profile);
        assertTrue(h.matches(13,21,10L));
        assertFalse(h.matches(26,21,10L));
        assertFalse(h.matches(13,21,10L+OwnStoryButton.MAX_HIT_AGE_NS+1));
        assertFalse(h.matches(13,21,9L));
        button.hide(); assertNull(button.hit());
    }

    private static MouseEvent event(Canvas canvas,int kind,int button,int x,int y)
    {
        return new MouseEvent(canvas,kind,System.currentTimeMillis(),0,x,y,1,false,button);
    }

    @Test public void clickOpensOnlyRenderedButtonAndConsumesGesture()
    {
        OwnStoryButton button=new OwnStoryButton();
        AtomicReference<OwnStoryButton.Hit> opened=new AtomicReference<>();
        OwnStoryButtonInput input=new OwnStoryButtonInput(button,opened::set);
        Canvas canvas=new Canvas();
        button.show(11,story(),new Rectangle(70,20,14,14),System.nanoTime());
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1,40,20)).isConsumed());
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON3,75,25)).isConsumed());
        assertNull(opened.get());
        assertTrue(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1,75,25)).isConsumed());
        assertSame(button.hit(),opened.get());
        assertTrue(input.mouseDragged(event(canvas,MouseEvent.MOUSE_DRAGGED,MouseEvent.NOBUTTON,100,100)).isConsumed());
        assertTrue(input.mouseReleased(event(canvas,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1,100,100)).isConsumed());
        assertTrue(input.mouseClicked(event(canvas,MouseEvent.MOUSE_CLICKED,MouseEvent.BUTTON1,100,100)).isConsumed());
        button.hide();
        assertFalse(input.mousePressed(event(canvas,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1,75,25)).isConsumed());
    }

    @Test public void friendMenuOnlyMatchesNativeFriendsComponents()
    {
        assertTrue(ScapeStoriesPlugin.nativeFriendsAction(MenuAction.CC_OP,InterfaceID.Friends.ADDFRIEND));
        assertTrue(ScapeStoriesPlugin.nativeFriendsAction(MenuAction.CC_OP_LOW_PRIORITY,InterfaceID.Friends.LIST));
        assertFalse(ScapeStoriesPlugin.nativeFriendsAction(MenuAction.CC_OP,InterfaceID.Chatbox.CHAT_PRIVATE_FILTER));
        assertFalse(ScapeStoriesPlugin.nativeFriendsAction(MenuAction.RUNELITE,InterfaceID.Friends.LIST));
    }
}
