package com.scapestories;

import java.awt.*;
import java.awt.image.BufferedImage;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.*;

/** Draw a compact title strip without changing native game widgets. */
final class OwnStoryButtonOverlay extends Overlay
{
    private final ScapeStoriesPlugin plugin;
    private final Client client;
    private final OwnStoryButton button;
    private final BufferedImage icon;

    OwnStoryButtonOverlay(ScapeStoriesPlugin plugin, Client client, OwnStoryButton button, BufferedImage icon)
    {
        this.plugin = plugin; this.client = client; this.button = button; this.icon = icon;
        setLayer(OverlayLayer.ABOVE_WIDGETS);
        setPosition(OverlayPosition.DYNAMIC);
    }

    private Rectangle visibleBounds(int component)
    {
        Widget w = client.getWidget(component);
        return w == null || w.isHidden() ? null : w.getBounds();
    }

    private Rectangle titleBar()
    {
        if (client.getGameState() != GameState.LOGGED_IN ||
            plugin.capturePending() || plugin.viewingStory()) return null;
        Rectangle list = visibleBounds(InterfaceID.Friends.LIST);
        if (list == null) return null;
        Rectangle container = visibleBounds(InterfaceID.Friends.LIST_CONTAINER);
        if (container != null && !container.isEmpty()) list = container;
        return OwnStoryButton.titleBar(visibleBounds(InterfaceID.Friends.HEADER), list,
            visibleBounds(InterfaceID.Friends.IGNORE), new Rectangle(client.getCanvasWidth(),client.getCanvasHeight()));
    }

    Rectangle currentBounds() { return OwnStoryButton.buttonBounds(titleBar()); }

    @Override public Dimension render(Graphics2D graphics)
    {
        StoryState.Context context = plugin.currentContext();
        StoryState.Story story = plugin.localStory(context.profile);
        Rectangle bar = story == null ? null : titleBar();
        Rectangle mark = OwnStoryButton.buttonBounds(bar);
        if (mark == null) { button.hide(); return null; }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            net.runelite.api.Point mouse = client.getMouseCanvasPosition();
            boolean hover = mouse != null && mark.contains(mouse.getX(),mouse.getY());
            g.setColor(new Color(45,37,30));
            g.fillRect(bar.x,bar.y,bar.width,bar.height);
            g.setColor(hover ? new Color(105,78,38) : new Color(68,52,32));
            g.fillRoundRect(mark.x,mark.y,mark.width,mark.height,5,5);
            g.setColor(new Color(226,186,106));
            g.drawRoundRect(mark.x,mark.y,mark.width-1,mark.height-1,5,5);
            g.drawImage(icon,mark.x+3,mark.y+2,14,14,null);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,10));
            g.setColor(hover ? Color.WHITE : new Color(255,217,139));
            g.drawString("View my story",mark.x+19,mark.y+13);
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,10));
            String world = "W" + client.getWorld();
            net.runelite.api.FriendContainer friends = client.getFriendContainer();
            String stats = friends == null ? world : world + "  " + friends.getCount();
            int available = bar.width-mark.width-3;
            if (g.getFontMetrics().stringWidth(stats)>available) stats=world;
            if (g.getFontMetrics().stringWidth(stats)<=available)
                g.drawString(stats,mark.x+mark.width+3,mark.y+13);
            if (client.isMenuOpen()) button.hide();
            else button.show(context.profile,story,mark,System.nanoTime());
        } finally { g.dispose(); }
        return null;
    }
}
