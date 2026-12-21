package com.scapestories;

import org.junit.Test;
import java.awt.*;
import java.awt.image.BufferedImage;
import static org.junit.Assert.*;

public class PrivacyTest {
    @Test public void anonymousSlots() {
        assertTrue(ScapeStoriesPlugin.demoSlots(0).isEmpty());
        assertEquals(java.util.List.of("Slot 1","Slot 2"),ScapeStoriesPlugin.demoSlots(2));
    }
    @Test public void scaledListMaskedBeforePreview() {
        BufferedImage frame = new BufferedImage(400,300,BufferedImage.TYPE_INT_ARGB);
        ScapeStoriesPlugin.maskFriends(frame,new Rectangle(100,50,80,80),new Dimension(200,150));
        assertEquals(Color.BLACK.getRGB(),frame.getRGB(201,101));
        assertEquals(Color.BLACK.getRGB(),frame.getRGB(359,259));
        assertEquals(0,frame.getRGB(10,10));
    }
}
