package com.scapestories;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;

@ConfigGroup("scapestories")
public interface ScapeStoriesConfig extends Config
{
    @ConfigItem(keyName = "apiEnabled", name = "Connect to Scape Stories API", position = -1,
        description = "Enable online stories for this RuneLite profile. Delete any shared post before switching off to remove it.",
        warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers.\n\n"
            + "Connect to api.scapestories.ca? Scape Stories never asks for or sends your Jagex password or login codes.\n\n"
            + "To recognize your character, we send your character name, a hashed account ID and a key used only by Scape Stories. "
            + "To show stories and control who can see them, we send friend names, privacy settings and story IDs.\n\n"
            + "Posting shares your selected image, caption, audience and duration. Reporting sends the story ID and reason. Other players provide the images you see.\n\n"
            + "Your friends list is not saved. Posts are kept only in memory until they expire or you replace or delete them. "
            + "We keep your character name, hashed account ID and a key check so we can recognize you. The moderator can view active posts.")
    default boolean apiEnabled() { return false; }

    @ConfigItem(keyName = "publicAudience", name = "Allow public stories",
        description = "When Private is On, allow anyone signed into Scape Stories to see new posts. Existing friends-only posts stay restricted.")
    default boolean publicAudience() { return false; }

    static StoryState.Privacy audience(StoryState.Privacy setting, boolean allowPublic) {
        return !allowPublic && setting == StoryState.Privacy.ON ? StoryState.Privacy.FRIENDS : setting;
    }

    @ConfigItem(keyName = "addStoryHotkey", name = "Add story hotkey",
        description = "Manually capture and open the story editor. Use Ctrl/Alt/Meta with a key, a function key, or Print Screen. Clear to disable.")
    default Keybind addStoryHotkey()
    {
        return new Keybind(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
    }

    /** Do not turn normal letters/space or modifier-only presses into screenshot triggers. */
    static Keybind safeHotkey(Keybind keybind)
    {
        if (keybind == null || keybind.getKeyCode() == KeyEvent.VK_UNDEFINED) return Keybind.NOT_SET;
        int key = keybind.getKeyCode();
        int strongModifiers = InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;
        if ((keybind.getModifiers() & strongModifiers) != 0 ||
            (key >= KeyEvent.VK_F1 && key <= KeyEvent.VK_F12) ||
            (key >= KeyEvent.VK_F13 && key <= KeyEvent.VK_F24) || key == KeyEvent.VK_PRINTSCREEN) return keybind;
        return Keybind.NOT_SET;
    }
}
