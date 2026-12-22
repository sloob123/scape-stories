package com.scapestories;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Keybind;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScapeStoriesConfigTest
{
    @Test public void audienceCannotExceedGamePrivacy() {
        ScapeStoriesConfig defaults = new ScapeStoriesConfig() {};
        assertFalse(defaults.publicAudience());
        for (StoryState.Privacy setting : StoryState.Privacy.values()) {
            assertEquals(setting, ScapeStoriesConfig.audience(setting, true));
            assertEquals(setting == StoryState.Privacy.ON ? StoryState.Privacy.FRIENDS : setting,
                ScapeStoriesConfig.audience(setting, defaults.publicAudience()));
        }
    }

    @Test public void noConsentOnConstruction() {
        ScapeStoriesPlugin plugin = new ScapeStoriesPlugin();
        assertFalse(new ScapeStoriesConfig() {}.apiEnabled());
        assertFalse(plugin.connected());
    }

    @Test public void defaultShortcutIsCtrlShiftS()
    {
        ScapeStoriesConfig config = new ScapeStoriesConfig() {};
        Keybind expected = new Keybind(KeyEvent.VK_S,InputEvent.CTRL_DOWN_MASK|InputEvent.SHIFT_DOWN_MASK);
        assertEquals(expected,config.addStoryHotkey());
        assertEquals(expected,ScapeStoriesConfig.safeHotkey(config.addStoryHotkey()));
    }
    @Test public void ordinaryTypingAndModifierOnlyCannotTriggerCapture()
    {
        assertEquals(Keybind.NOT_SET,ScapeStoriesConfig.safeHotkey(new Keybind(KeyEvent.VK_S,0)));
        assertEquals(Keybind.NOT_SET,ScapeStoriesConfig.safeHotkey(new Keybind(KeyEvent.VK_S,InputEvent.SHIFT_DOWN_MASK)));
        assertEquals(Keybind.NOT_SET,ScapeStoriesConfig.safeHotkey(Keybind.CTRL));
        assertEquals(Keybind.NOT_SET,ScapeStoriesConfig.safeHotkey(null));
        assertEquals(Keybind.NOT_SET,ScapeStoriesConfig.safeHotkey(Keybind.NOT_SET));
    }
    @Test public void userCanChooseModifiedOrDedicatedKeys()
    {
        for (Keybind key : new Keybind[]{new Keybind(KeyEvent.VK_K,InputEvent.ALT_DOWN_MASK),
            new Keybind(KeyEvent.VK_F8,0), new Keybind(KeyEvent.VK_F24,0), new Keybind(KeyEvent.VK_PRINTSCREEN,0)})
            assertEquals(key,ScapeStoriesConfig.safeHotkey(key));
    }
}
