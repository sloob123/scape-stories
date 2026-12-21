package com.scapestories;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Official example-plugin development-client loading pattern. */
public final class ScapeStoriesLauncher
{
    private ScapeStoriesLauncher() {}
    public static void main(String[] args) throws Exception
    {
        ExternalPluginManager.loadBuiltin(ScapeStoriesPlugin.class);
        RuneLite.main(args);
    }
}
