package com.scapestories;

import java.awt.Rectangle;

/** Immutable hit target published by the actual native overlay render. */
final class OwnStoryButton
{
    static final long MAX_HIT_AGE_NS = 400_000_000L;
    static final class Hit
    {
        final long profile;
        final StoryState.Story story;
        final Rectangle bounds;
        final long renderedAt;
        Hit(long profile, StoryState.Story story, Rectangle bounds, long renderedAt)
        {
            this.profile = profile; this.story = story;
            this.bounds = new Rectangle(bounds); this.renderedAt = renderedAt;
        }
        boolean matches(int x, int y, long now)
        {
            long age = now - renderedAt;
            return age >= 0 && age <= MAX_HIT_AGE_NS && bounds.contains(x, y);
        }
    }
    private volatile Hit hit;
    void show(long profile, StoryState.Story story, Rectangle bounds, long now)
    {
        hit = new Hit(profile, story, bounds, now);
    }
    Hit hit() { return hit; }
    void hide() { hit = null; }

    // Header spans the title and stats, ending before the native Ignore toggle.
    static Rectangle titleBar(Rectangle header, Rectangle list, Rectangle ignore, Rectangle canvas)
    {
        if (list == null || list.isEmpty() || canvas == null || !canvas.intersects(list)) return null;
        int left = header != null && header.width >= 102 && header.x <= list.x && list.x-header.x <= 16 ? header.x : Math.max(0, list.x-5);
        int right = ignore != null && !ignore.isEmpty() && ignore.x >= left+104 ? ignore.x - 2 : list.x + list.width - 4;
        int center = header != null && !header.isEmpty() && header.y < list.y &&
            header.height <= 32 ? header.y + header.height/2 : list.y - 33;
        if (ignore != null && !ignore.isEmpty() && ignore.y < list.y && ignore.height <= 28)
            center = ignore.y + ignore.height/2;
        Rectangle bar = new Rectangle(left, center-9, right-left, 18);
        if (bar.width < 102 || bar.intersects(list) || !canvas.contains(bar) ||
            (ignore != null && bar.intersects(ignore))) return null;
        return bar;
    }

    static Rectangle buttonBounds(Rectangle bar)
    {
        return bar == null ? null : new Rectangle(bar.x,bar.y,99,bar.height);
    }

}
