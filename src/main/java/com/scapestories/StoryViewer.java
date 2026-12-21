package com.scapestories;

/** View session only: the image is never copied or retained after its active story is gone. */
final class StoryViewer
{
    static final class View
    {
        final long profile;
        final StoryState.Story story;
        final StoryState.Demo demo;
        View(long profile, StoryState.Story story, StoryState.Demo demo)
        {
            this.profile = profile; this.story = story; this.demo = demo;
        }
        boolean isDemo() { return demo != null; }
        String title() { if (isDemo() && demo.live) return demo.name + " - Friend story"; if (isDemo() && StoryState.PAIRED.equals(demo.name)) return "Friend story"; return isDemo() ? "DEMO · " + demo.name + " (not a friend post)" : "My story"; }
        boolean validFor(StoryState.Context context, StoryState.Story own, StoryState.Demo currentDemo)
        {
            return context.loggedIn() && context.profile == profile &&
                (isDemo() ? demo == currentDemo && context.containsFriend(demo.name) : story == own);
        }
    }

    private View current;
    synchronized View peek() { return current; }

    synchronized boolean openOwn(StoryState.Context context, StoryState.Story story)
    {
        if (!context.loggedIn() || story == null) return false;
        current = new View(context.profile, story, null);
        return true;
    }

    synchronized boolean openDemo(StoryState.Context context, StoryState.Demo demo)
    {
        if (!context.loggedIn() || demo == null || demo.profile != context.profile ||
            !context.containsFriend(demo.name)) return false;
        current = new View(context.profile, demo.story, demo);
        return true;
    }

    /** Reject stale image/character/demo references at render time, including replacements and expiry. */
    synchronized View validated(View expected, StoryState.Context context, StoryState.Story own, StoryState.Demo demo)
    {
        if (expected == null || current != expected) return null;
        if (!expected.validFor(context, own, demo)) current = null;
        return current;
    }

    synchronized boolean dismiss()
    {
        if (current == null) return false;
        current = null;
        return true;
    }
}
