package com.scapestories;

import java.awt.*;
import java.awt.image.BufferedImage;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.*;

/** Additive, read-only overlay; never installs listeners on or modifies game widgets. */
final class StoryOverlay extends Overlay
{
    static final long HOVER_DELAY = 300_000_000L;
    private final ScapeStoriesPlugin plugin;
    private final Client client;
    private final BufferedImage icon;
    private int candidateIndex = -1;
    private StoryState.Demo matchedDemo;
    private final CameraHover hover = new CameraHover();
    private int ticks;

    StoryOverlay(ScapeStoriesPlugin plugin, Client client, BufferedImage icon)
    {
        this.plugin = plugin; this.client = client; this.icon = icon;
        setLayer(OverlayLayer.ABOVE_WIDGETS);
        setPosition(OverlayPosition.DYNAMIC);
    }

    void tick()
    {
        if (plugin.live()) return;
        StoryState.Demo demo = plugin.live() ? matchedDemo : plugin.activeDemo();
        if (demo == null || client.getGameState() != GameState.LOGGED_IN) { clearRow(); return; }
        if (demo != matchedDemo || ++ticks % 5 == 0) refreshRow();
    }

    void clearRow()
    {
        candidateIndex = -1; matchedDemo = null; hover.reset();
    }

    /** Scan only the selected friend's list and only while demo is active. */
    void refreshRow()
    {
        if (plugin.live()) return;
        StoryState.Demo demo = plugin.live() ? matchedDemo : plugin.activeDemo();
        Widget list = client.getWidget(InterfaceID.Friends.LIST);
        if (demo == null || list == null || list.isHidden() || client.getGameState() != GameState.LOGGED_IN) {
            clearRow(); return;
        }
        if (matchedDemo != demo) { hover.reset(); }
        matchedDemo = demo; candidateIndex = -1;
        String target = StoryState.nameKey(plugin.liveRowName(demo));
        if (target.isEmpty()) return;
        Widget[] children = list.getDynamicChildren();
        if (children == null) return;
        for (Widget child : children) {
            if (child != null && !child.isHidden() && target.equals(StoryState.nameKey(child.getText()))) {
                Rectangle bounds = child.getBounds();
                if (bounds != null && !bounds.isEmpty()) { candidateIndex = child.getIndex(); return; }
            }
        }
    }

    /** Require continuous dwell on the actual rendered camera rectangle. */
    static final class CameraHover
    {
        private Rectangle entered;
        private long since;
        void reset() { entered = null; since = 0; }
        boolean ready(Rectangle icon, net.runelite.api.Point pointer, long now)
        {
            if (icon == null || pointer == null || !icon.contains(pointer.getX(), pointer.getY())) {
                reset();
                return false;
            }
            // Reset after scroll/resize/reposition, even if the cursor is still inside the new rectangle.
            if (!icon.equals(entered)) {
                entered = new Rectangle(icon);
                since = now;
                return false;
            }
            return now - since >= HOVER_DELAY;
        }
    }

    static Rectangle clippedRow(Rectangle row, Rectangle listBounds, Rectangle canvas)
    {
        if (row == null || listBounds == null || canvas == null) return new Rectangle();
        return row.intersection(listBounds).intersection(canvas);
    }

    /** Place small camera glyph in the name field, not over the name itself. */
    static Rectangle iconBounds(Rectangle row, Rectangle clip, int approximateTextWidth)
    {
        if (row.isEmpty() || clip.isEmpty()) return null;
        int size = Math.min(12, row.height - 2);
        if (size < 6) return null;
        int y = row.y + (row.height - size) / 2;
        int x = row.x + approximateTextWidth + 3;
        Rectangle after = new Rectangle(x, y, size, size);
        if (row.contains(after) && clip.contains(after)) return after;
        return null; // do not overlay adjacent world/menu cells when room is unknown
    }

    static Rectangle popupBounds(Rectangle row, Rectangle list, Rectangle canvas, int width, int height)
    {
        int w = Math.max(1, Math.min(width, canvas.width - 4));
        int h = Math.max(1, Math.min(height, canvas.height - 4));
        int x = list.x - w - 6;
        if (x < canvas.x + 2) x = list.x + list.width + 6;
        int y = row.y;
        x = Math.max(canvas.x + 2, Math.min(x, canvas.x + canvas.width - w - 2));
        y = Math.max(canvas.y + 2, Math.min(y, canvas.y + canvas.height - h - 2));
        return new Rectangle(x, y, w, h);
    }

    @Override public Dimension render(Graphics2D graphics)
    {
        if (plugin.live()) {
            Widget list=client.getWidget(InterfaceID.Friends.LIST);
            if (list==null || list.isHidden() || plugin.capturePending() || plugin.viewingStory()
                || client.getGameState()!=GameState.LOGGED_IN) { clearRow(); return null; }
            Widget[] children=list.getDynamicChildren();
            if (children==null) return null;
            StoryState.Demo target=null;
            int index=-1;
            net.runelite.api.Point mouse=client.getMouseCanvasPosition();
            Graphics2D g=(Graphics2D)graphics.create();
            try {
                g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,12));
                for (Widget child:children) {
                    if (child==null || child.isHidden()) continue;
                    StoryState.Demo item=plugin.friendStory(child.getText());
                    if (item==null) continue;
                    Rectangle row=child.getBounds();
                    if (row==null || list.getBounds()==null) continue;
                    Rectangle mark=iconBounds(row,row.intersection(list.getBounds()),g.getFontMetrics().stringWidth(item.name));
                    if (mark==null) continue;
                    g.drawImage(icon,mark.x,mark.y,mark.width,mark.height,null);
                    if (mouse!=null && mark.contains(mouse.getX(),mouse.getY())) { target=item; index=child.getIndex(); }
                }
            } finally { g.dispose(); }
            if (target!=matchedDemo) hover.reset();
            matchedDemo=target; candidateIndex=index;
        }
        return renderPreview(graphics);
    }

    private Dimension renderPreview(Graphics2D graphics)
    {
        StoryState.Demo demo = plugin.live() ? matchedDemo : plugin.activeDemo();
        if (demo == null || demo != matchedDemo || plugin.capturePending() || plugin.viewingStory() ||
            client.getGameState() != GameState.LOGGED_IN ||
            candidateIndex < 0) { hover.reset(); return null; }
        Widget list = client.getWidget(InterfaceID.Friends.LIST);
        Widget container = client.getWidget(InterfaceID.Friends.LIST_CONTAINER);
        Widget candidate = list == null ? null : list.getChild(candidateIndex);
        String rowName = plugin.liveRowName(demo);
        if (rowName.isBlank() || list == null || candidate == null || list.isHidden() || candidate.isHidden() ||
            (container != null && container.isHidden()) ||
            candidate.getIndex() < 0 || list.getChild(candidate.getIndex()) != candidate ||
            !StoryState.nameKey(rowName).equals(StoryState.nameKey(candidate.getText()))) {
            hover.reset(); return null;
        }
        Rectangle canvas = new Rectangle(client.getCanvasWidth(), client.getCanvasHeight());
        Rectangle listBounds = list.getBounds();
        if (listBounds == null || canvas.isEmpty()) { hover.reset(); return null; }
        if (container != null && container.getBounds() != null) listBounds = listBounds.intersection(container.getBounds());
        Rectangle raw = candidate.getBounds();
        Rectangle row = clippedRow(raw, listBounds, canvas);
        if (row.isEmpty()) { hover.reset(); return null; }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            int textWidth = g.getFontMetrics().stringWidth(rowName);
            Rectangle mark = iconBounds(raw, row, textWidth);
            if (mark != null) g.drawImage(icon, mark.x, mark.y, mark.width, mark.height, null);
            // The icon remains under the native context menu; only the hover popup is suppressed.
            if (client.isMenuOpen()) { hover.reset(); return null; }
            net.runelite.api.Point mouse = client.getMouseCanvasPosition();
            if (!hover.ready(mark, mouse, System.nanoTime())) return null;
            Rectangle box = popupBounds(row, listBounds, canvas, 254, 176);
            if (box.width < 150 || box.height < 90) return null;
            g.setColor(new Color(20, 25, 27, 245));
            g.fillRoundRect(box.x, box.y, box.width, box.height, 10, 10);
            g.setColor(new Color(230, 190, 108));
            g.drawRoundRect(box.x, box.y, box.width - 1, box.height - 1, 10, 10);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            g.drawString(plugin.paired() ? "Friend story" : "DEMO • NOT A FRIEND POST", box.x + 8, box.y + 15);
            Rectangle photo = StoryImages.fit(demo.story.image.getWidth(), demo.story.image.getHeight(),
                new Rectangle(box.x + 8, box.y + 22, box.width - 16, box.height - 47));
            g.drawImage(demo.story.image, photo.x, photo.y, photo.width, photo.height, null);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            g.setColor(new Color(220, 220, 220));
            g.drawString("Local sample — nothing shared", box.x + 8, box.y + box.height - 9);
        } finally { g.dispose(); }
        return null;
    }
}
