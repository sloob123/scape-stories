package com.scapestories;

import java.awt.Rectangle;
import org.junit.Test;
import static org.junit.Assert.*;

public class StoryOverlayTest
{
    @Test public void scrollClipPreventsPreviewInHiddenRegion()
    {
        Rectangle clipped=StoryOverlay.clippedRow(new Rectangle(10,15,100,20),new Rectangle(0,20,150,80),
            new Rectangle(0,0,800,600));
        assertEquals(new Rectangle(10,20,100,15),clipped);
        assertFalse(clipped.contains(15,19)); assertTrue(clipped.contains(15,21));
    }
    @Test public void iconDoesNotCoverText()
    {
        Rectangle row=new Rectangle(20,30,120,16);
        Rectangle icon=StoryOverlay.iconBounds(row,row,60);
        assertNotNull(icon); assertTrue(row.contains(icon)); assertTrue(icon.x>80);
    }
    @Test public void iconOmittedWhenNameLeavesNoSpace()
    {
        Rectangle row=new Rectangle(10,10,80,14);
        assertNull(StoryOverlay.iconBounds(row,row,78));
    }
    @Test public void popupClampedToCanvas()
    {
        Rectangle canvas=new Rectangle(0,0,765,503);
        Rectangle box=StoryOverlay.popupBounds(new Rectangle(580,480,100,12),new Rectangle(550,100,180,390),
            canvas,254,176);
        assertTrue(canvas.contains(box)); assertTrue(box.x+box.width<550);
    }
    @Test public void popupCanUseOtherSideAndSmallCanvas()
    {
        Rectangle canvas=new Rectangle(0,0,400,200);
        Rectangle box=StoryOverlay.popupBounds(new Rectangle(5,5,90,14),new Rectangle(0,0,100,160),
            canvas,254,176);
        assertTrue(canvas.contains(box)); assertTrue(box.x>=100);
    }

    @Test public void hoverRequiresThreeHundredMillisecondsOnIconItself()
    {
        StoryOverlay.CameraHover hover = new StoryOverlay.CameraHover();
        Rectangle camera = new Rectangle(70,20,12,12);
        assertFalse(hover.ready(camera,new net.runelite.api.Point(25,25),0));
        assertFalse(hover.ready(camera,new net.runelite.api.Point(25,25),1_000_000_000L));
        assertFalse(hover.ready(camera,new net.runelite.api.Point(75,25),1_000_000_000L));
        assertFalse(hover.ready(camera,new net.runelite.api.Point(75,25),1_299_999_999L));
        assertTrue(hover.ready(camera,new net.runelite.api.Point(75,25),1_300_000_000L));
        assertFalse(hover.ready(camera,new net.runelite.api.Point(69,25),1_300_000_001L));
        assertFalse(hover.ready(camera,new net.runelite.api.Point(75,25),1_300_000_002L));
        assertTrue(hover.ready(camera,new net.runelite.api.Point(75,25),1_600_000_002L));
    }

    @Test public void iconDisappearanceScrollAndResetRequireNewDwell()
    {
        StoryOverlay.CameraHover hover = new StoryOverlay.CameraHover();
        Rectangle first = new Rectangle(70,20,12,12);
        Rectangle shifted = new Rectangle(71,20,12,12);
        net.runelite.api.Point pointer = new net.runelite.api.Point(75,25);
        assertFalse(hover.ready(first,pointer,0));
        assertTrue(hover.ready(first,pointer,300_000_000L));
        assertFalse(hover.ready(shifted,pointer,300_000_001L));
        assertTrue(hover.ready(shifted,pointer,600_000_001L));
        assertFalse(hover.ready(null,pointer,600_000_002L));
        assertFalse(hover.ready(shifted,pointer,900_000_002L));
        hover.reset();
        assertFalse(hover.ready(shifted,pointer,1_200_000_002L));
        assertFalse(hover.ready(shifted,null,1_600_000_002L));
    }
}
