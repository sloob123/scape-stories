package com.scapestories;

/** View session only: the image is never copied or retained after its active story is gone. */
final class StoryViewer
{
    static final class View
    {
        final long profile;
        final StoryState.Story story;
        final StoryState.FriendStory friend;
        View(long profile, StoryState.Story story, StoryState.FriendStory friend)
        {
            this.profile = profile; this.story = story; this.friend = friend;
        }
        boolean isFriend() { return friend != null; }
        String title() { return isFriend() ? friend.name + " - Friend story" : "My story"; }
        boolean validFor(StoryState.Context context, StoryState.Story own, StoryState.FriendStory currentFriend)
        {
            return context.loggedIn() && context.profile == profile &&
                (isFriend() ? friend == currentFriend && context.containsFriend(friend.name) : story == own);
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

    synchronized boolean openFriend(StoryState.Context context, StoryState.FriendStory friend)
    {
        if (!context.loggedIn() || friend == null || friend.profile != context.profile ||
            !context.containsFriend(friend.name)) return false;
        current = new View(context.profile, friend.story, friend);
        return true;
    }

    /** Reject stale image/character/friend references at render time, including replacements and expiry. */
    synchronized View validated(View expected, StoryState.Context context, StoryState.Story own, StoryState.FriendStory friend)
    {
        if (expected == null || current != expected) return null;
        if (!expected.validFor(context, own, friend)) current = null;
        return current;
    }

    synchronized boolean dismiss()
    {
        if (current == null) return false;
        current = null;
        return true;
    }
}
