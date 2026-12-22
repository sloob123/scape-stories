package com.scapestories;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.time.Clock;
import java.time.Duration;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Headless Swing controls only; no client launched and no game events generated. */
public class StoryPanelTest
{
    private static JButton button(Container root, String title)
    {
        for(Component c:root.getComponents()) {
            if(c instanceof JButton && title.equals(((JButton)c).getText())) return (JButton)c;
            if(c instanceof Container) {
                JButton b=button((Container)c,title);
                if(b!=null) return b;
            }
        }
        return null;
    }

    private static boolean effectivelyVisible(Component component)
    {
        for (Component c = component; c != null; c = c.getParent())
            if (!c.isVisible()) return false;
        return true;
    }

    private static Component byName(Container container, String name)
    {
        for (Component component : container.getComponents()) {
            if (name.equals(component.getName())) return component;
            if (component instanceof Container) {
                Component child = byName((Container) component, name);
                if (child != null) return child;
            }
        }
        return null;
    }

    @Test public void reportRequiresExplicitReasonAndCancelResetsIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            StoryState store = new StoryState(Clock.systemUTC());
            StoryPanel panel = new StoryPanel(new ScapeStoriesPlugin(store));
            try {
                StoryState.FriendStory item = new StoryState.FriendStory(9, "alpha",
                    store.save(9, StoryImages.icon(), "hello", Duration.ofHours(1)));
                JButton send = button(panel, "Send report");
                assertFalse(effectivelyVisible(send));
                panel.openReport(item);
                JComboBox<?> reason = (JComboBox<?>) byName(panel, "Report reason");
                assertEquals(3, reason.getItemCount());
                assertEquals(-1, reason.getSelectedIndex());
                assertFalse(send.isEnabled());
                reason.setSelectedIndex(2);
                assertEquals("Illicit material", reason.getSelectedItem().toString());
                assertTrue(send.isEnabled());
                button(panel,"Cancel report").doClick(0);
                assertFalse(effectivelyVisible(send));
                panel.openReport(item);
                assertEquals(-1, reason.getSelectedIndex());
                assertFalse(send.isEnabled());
            } finally { panel.closePanel(); }
        });
    }

    @Test public void expirationDropdownHasExactlyThreePresets()
    {
        StoryPanel.Expiration[] presets = StoryPanel.Expiration.values();
        assertEquals(3, presets.length);
        assertEquals("1 hour", presets[0].toString());
        assertEquals(Duration.ofHours(1), presets[0].duration);
        assertEquals("6 hours", presets[1].toString());
        assertEquals(Duration.ofHours(6), presets[1].duration);
        assertEquals("24 hours", presets[2].toString());
        assertEquals(Duration.ofHours(24), presets[2].duration);
    }

    @Test public void savedStoryShowsOwnControlsAndCollapsesComposer()
    {
        try {
            SwingUtilities.invokeAndWait(() -> {
                StoryState store = new StoryState(Clock.systemUTC());
                StoryPanel panel = new StoryPanel(new ScapeStoriesPlugin(store));
                try {
                    StoryState.Context context = new StoryState.Context(9, StoryState.Privacy.ON, List.of());
                    panel.setContext(context);
                    JButton view = button(panel, "View my story");
                    JButton delete = button(panel, "Delete my story");
                    assertFalse(effectivelyVisible(view)); assertFalse(effectivelyVisible(delete));
                    BufferedImage image=new BufferedImage(100,50,BufferedImage.TYPE_INT_RGB);
                    panel.onCaptured(new StoryImages.Frame(image,new Rectangle(0,0,100,50)));
                    assertTrue(effectivelyVisible(button(panel,"Post story")));
                    StoryState.Story own = store.save(9, image, "test", Duration.ofHours(1));
                    panel.saved(own);
                    assertTrue(effectivelyVisible(view)); assertTrue(view.isEnabled());
                    assertTrue(effectivelyVisible(delete)); assertTrue(delete.isEnabled());
                    assertFalse(effectivelyVisible(button(panel,"Post story")));
                    assertTrue(effectivelyVisible(button(panel,"+ Add a story")));
                    store.delete(9);
                    panel.setContext(context);
                    assertFalse(effectivelyVisible(view));
                    assertFalse(effectivelyVisible(delete));
                } finally { panel.closePanel(); }
            });
        } catch (Exception e) { throw new AssertionError(e); }
    }

    @Test public void draftPanelsDoNotShowCropInstructionsUnlessCropSelected() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            StoryPanel panel = new StoryPanel(new ScapeStoriesPlugin());
            try {
                panel.setContext(new StoryState.Context(9, StoryState.Privacy.OFF, List.of()));
                Component composer = byName(panel,"Story composer");
                Component crop = byName(panel,"Custom crop controls");
                assertNotNull(composer); assertNotNull(crop);
                assertFalse(effectivelyVisible(composer)); assertFalse(effectivelyVisible(crop));
                BufferedImage screenshot = new BufferedImage(200,100,BufferedImage.TYPE_INT_RGB);
                panel.onCaptured(new StoryImages.Frame(screenshot,null));
                assertTrue(effectivelyVisible(composer)); assertFalse(effectivelyVisible(crop));
                JComboBox<?> modes = (JComboBox<?>) byName(panel,"Screenshot region");
                JComboBox<?> expires = (JComboBox<?>) byName(panel,"Story expiration");
                assertEquals(3,expires.getItemCount());
                assertEquals(StoryPanel.Expiration.DAY,expires.getSelectedItem());
                modes.setSelectedItem(StoryPanel.Mode.CROP);
                assertTrue(effectivelyVisible(crop));
                assertFalse(button(panel,"Save locally").isEnabled());
                modes.setSelectedItem(StoryPanel.Mode.FULL);
                assertFalse(effectivelyVisible(crop));
                assertTrue(button(panel,"Save locally").isEnabled());
            } finally { panel.closePanel(); }
        });
    }

    @Test public void postingStaysDisabledWithoutAConnection() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            StoryPanel panel = new StoryPanel(new ScapeStoriesPlugin());
            try {
                BufferedImage screenshot = new BufferedImage(200,100,BufferedImage.TYPE_INT_RGB);
                long profile = 9;
                for (StoryState.Privacy mode : List.of(StoryState.Privacy.ON,StoryState.Privacy.FRIENDS,StoryState.Privacy.UNKNOWN)) {
                    panel.setContext(new StoryState.Context(profile++, mode, List.of()));
                    panel.onCaptured(new StoryImages.Frame(screenshot,null));
                    assertFalse(button(panel,"Post story").isEnabled());
                }
            } finally { panel.closePanel(); }
        });
    }

    @Test public void multiLineNotesReserveWrappedHeight() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            StoryPanel.WrappedNote note = new StoryPanel.WrappedNote("Short.");
            int shortHeight = note.getPreferredSize().height;
            note.setText("This sentence must wrap across multiple lines at the narrow RuneLite sidebar width.\nAnother line after the break.");
            assertTrue(note.getPreferredSize().height >= shortHeight * 3);
            assertEquals(note.getPreferredSize().height, note.getMaximumSize().height);
        });
    }

    @Test public void sidebarGatesCaptureAndSaveAndDiscardsOnAccountSwitch() throws Exception
    {
        SwingUtilities.invokeAndWait(()->{
            ScapeStoriesPlugin plugin=new ScapeStoriesPlugin();
            StoryPanel panel=new StoryPanel(plugin);
            try {
                JButton capture=button(panel,"+ Add a story");
                JButton save=button(panel,"Post story");
                JButton cancel=button(panel,"Cancel");
                JButton viewOwn=button(panel,"View my story");
                assertNotNull(viewOwn); assertFalse(viewOwn.isEnabled());
                assertNotNull(capture); assertNotNull(save); assertNotNull(cancel);
                assertFalse(capture.isEnabled()); assertFalse(save.isEnabled());
                assertFalse(effectivelyVisible(save));
                panel.setContext(new StoryState.Context(9,StoryState.Privacy.OFF,List.of("Example friend")));
                assertTrue(capture.isEnabled()); assertFalse(save.isEnabled()); assertFalse(viewOwn.isEnabled());
                assertTrue(effectivelyVisible(capture)); assertFalse(effectivelyVisible(cancel));
                capture.doClick(); // no game: inactive plugin simulates immediate capture failure
                assertFalse(effectivelyVisible(capture)); assertTrue(effectivelyVisible(cancel));
                assertFalse(effectivelyVisible(save));
                BufferedImage image=new BufferedImage(800,600,BufferedImage.TYPE_INT_RGB);
                panel.onCaptured(new StoryImages.Frame(image,new Rectangle(1,1,700,500)));
                assertTrue(save.isEnabled()); assertTrue(cancel.isEnabled());
                assertTrue(effectivelyVisible(save)); assertFalse(effectivelyVisible(capture));
                cancel.doClick(); // Swing-only action, not game input
                assertFalse(save.isEnabled()); assertFalse(effectivelyVisible(cancel));
                assertTrue(effectivelyVisible(capture));
                panel.onCaptured(new StoryImages.Frame(image,null)); assertTrue(save.isEnabled());
                panel.setContext(new StoryState.Context(10,StoryState.Privacy.ON,List.of("Other friend")));
                assertFalse(save.isEnabled()); assertTrue(capture.isEnabled());
                assertFalse(effectivelyVisible(save)); assertTrue(effectivelyVisible(capture));
                panel.setContext(StoryState.Context.NONE); assertFalse(capture.isEnabled());
            } finally { panel.closePanel(); }
        });
    }

    @Test public void shortcutDoesNotDiscardExistingDraft() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            StoryPanel panel = new StoryPanel(new ScapeStoriesPlugin());
            try {
                panel.setContext(new StoryState.Context(9,StoryState.Privacy.OFF,List.of()));
                BufferedImage screenshot=new BufferedImage(200,100,BufferedImage.TYPE_INT_RGB);
                panel.onCaptured(new StoryImages.Frame(screenshot,null));
                JComboBox<?> expiration=(JComboBox<?>) byName(panel,"Story expiration");
                expiration.setSelectedItem(StoryPanel.Expiration.SIX_HOURS);
                panel.beginDraft(true);
                assertEquals(StoryPanel.Expiration.SIX_HOURS,expiration.getSelectedItem());
                assertTrue(button(panel,"Save locally").isEnabled());
            } finally { panel.closePanel(); }
        });
    }
}
