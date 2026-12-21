package com.scapestories;

import java.awt.*;
import java.awt.image.BufferedImage;
import org.junit.Test;
import static org.junit.Assert.*;

public class StoryImagesTest
{
    @Test public void fullCanvasMapsToEntireFrame()
    {
        assertEquals(new Rectangle(0,0,1600,1200), StoryImages.mapRegion(new Rectangle(0,0,800,600),
            new Dimension(800,600), new Dimension(1600,1200)));
    }
    @Test public void viewportMapsWithIndependentScale()
    {
        assertEquals(new Rectangle(20,30,1000,450), StoryImages.mapRegion(new Rectangle(10,20,500,300),
            new Dimension(800,600), new Dimension(1600,900)));
    }
    @Test public void partiallyOutsideCropClips()
    {
        assertEquals(new Rectangle(1500,1100,100,100), StoryImages.mapRegion(new Rectangle(750,550,100,100),
            new Dimension(800,600),new Dimension(1600,1200)));
    }
    @Test(expected=IllegalArgumentException.class) public void outsideCropRejected()
    {
        StoryImages.mapRegion(new Rectangle(900,700,10,10), new Dimension(800,600),new Dimension(1600,1200));
    }
    @Test public void letterboxedDragMapsToSource()
    {
        Rectangle displayed = StoryImages.fit(1000,500,new Rectangle(0,0,200,200));
        assertEquals(new Rectangle(0,50,200,100), displayed);
        assertEquals(new Rectangle(250,100,500,300), StoryImages.dragRegion(new Point(50,70), new Point(150,130),
            displayed, new Dimension(1000,500)));
    }
    @Test public void reverseDragAndOutOfBoundsClipped()
    {
        assertEquals(new Rectangle(0,0,200,100), StoryImages.dragRegion(new Point(110,80),new Point(-20,-60),
            new Rectangle(10,30,100,50),new Dimension(200,100)));
    }
    @Test(expected=IllegalArgumentException.class) public void clickWithoutAreaRejected()
    {
        StoryImages.dragRegion(new Point(5,5),new Point(5,5),new Rectangle(0,0,10,10),new Dimension(10,10));
    }
    @Test public void frameIsIndependentCopy()
    {
        BufferedImage original = new BufferedImage(8,6,BufferedImage.TYPE_INT_RGB);
        original.setRGB(2,2,Color.RED.getRGB());
        BufferedImage copy = StoryImages.copyFrame(original);
        original.setRGB(2,2,Color.BLUE.getRGB());
        assertEquals(Color.RED.getRGB(),copy.getRGB(2,2));
    }
    @Test public void cropCopiesExactPixelsAndNoUpscale()
    {
        BufferedImage original = new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB);
        original.setRGB(4,5,Color.RED.getRGB());
        BufferedImage cropped = StoryImages.cropAndScale(original,new Rectangle(4,5,2,3),30,30);
        assertEquals(2,cropped.getWidth()); assertEquals(3,cropped.getHeight());
        assertEquals(Color.RED.getRGB(),cropped.getRGB(0,0));
        original.setRGB(4,5,Color.BLUE.getRGB());
        assertEquals(Color.RED.getRGB(),cropped.getRGB(0,0));
    }
    @Test public void largeImageDownsamplesWithoutDistortion()
    {
        BufferedImage original = new BufferedImage(2400,1200,BufferedImage.TYPE_INT_RGB);
        BufferedImage resized=StoryImages.cropAndScale(original,new Rectangle(0,0,2400,1200),1600,1200);
        assertEquals(1600,resized.getWidth()); assertEquals(800,resized.getHeight());
    }
    @Test public void demoAndToolbarArtGeneratedLocally()
    {
        assertEquals(480,StoryImages.demoImage().getWidth());
        assertEquals(24,StoryImages.icon().getWidth());
    }
}
