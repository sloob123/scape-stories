package com.scapestories;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.text.AttributedString;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.*;

/** Dedicated canvas-only enlarged story. No modifications to the game UI. */
final class StoryViewerOverlay extends Overlay
{
    private static final int PADDING = 12, HEADER = 31, CLOSE_HINT = 23, CAPTION_HEIGHT = 47;
    private final ScapeStoriesPlugin plugin;
    private final Client client;

    StoryViewerOverlay(ScapeStoriesPlugin plugin, Client client)
    {
        this.plugin = plugin; this.client = client;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ALWAYS_ON_TOP);
        setPriority(PRIORITY_HIGHEST);
    }

    static final class Layout
    {
        final Rectangle card, photo;
        Layout(Rectangle card, Rectangle photo) { this.card = card; this.photo = photo; }
    }

    /** Center the card and preserve the image aspect ratio inside the actual game canvas. */
    static Layout layout(Rectangle canvas, int imageW, int imageH, boolean caption)
    {
        if (canvas == null || canvas.width < 140 || canvas.height < 120 || imageW <= 0 || imageH <= 0) return null;
        int inset = Math.min(32, Math.max(8, Math.min(canvas.width, canvas.height) / 24));
        int footer = CLOSE_HINT + (caption ? CAPTION_HEIGHT : 0);
        int maxW = canvas.width - inset * 2, maxH = canvas.height - inset * 2;
        int availableW = maxW - PADDING * 2, availableH = maxH - HEADER - footer - PADDING;
        if (availableW <= 0 || availableH < 12) return null;
        Rectangle fitted = StoryImages.fit(imageW, imageH, new Rectangle(0, 0, availableW, availableH));
        int width = Math.min(maxW, Math.max(Math.min(310, maxW), fitted.width + PADDING * 2));
        int height = HEADER + fitted.height + footer + PADDING;
        Rectangle card = new Rectangle(canvas.x + (canvas.width - width) / 2, canvas.y + (canvas.height - height) / 2, width, height);
        Rectangle photo = new Rectangle(card.x + (card.width - fitted.width) / 2, card.y + HEADER, fitted.width, fitted.height);
        return new Layout(card, photo);
    }

    @Override public Dimension render(Graphics2D graphics)
    {
        StoryViewer.View view = plugin.visibleStory();
        if (view != null) paint(graphics, new Rectangle(client.getCanvasWidth(), client.getCanvasHeight()), view);
        return null;
    }

    static void paint(Graphics2D graphics, Rectangle canvas, StoryViewer.View view)
    {
        BufferedImage image = view.story.image;
        boolean caption = !view.story.caption.isBlank();
        Layout layout = layout(canvas, image.getWidth(), image.getHeight(), caption);
        if (layout == null) return;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.clip(canvas);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(new Color(0, 0, 0, 170));
            g.fillRect(canvas.x, canvas.y, canvas.width, canvas.height);
            Rectangle card = layout.card, photo = layout.photo;
            g.setColor(new Color(24, 29, 31));
            g.fillRoundRect(card.x, card.y, card.width, card.height, 11, 11);
            g.setColor(new Color(226, 186, 106));
            g.drawRoundRect(card.x, card.y, card.width - 1, card.height - 1, 11, 11);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString(shorten(g.getFontMetrics(), view.title(), card.width - 2 * PADDING), card.x + PADDING, card.y + 20);
            g.drawImage(image, photo.x, photo.y, photo.width, photo.height, null);
            if (caption) {
                g.setColor(new Color(238, 238, 238));
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
                drawCaption(g, view.story.caption, card.x + PADDING, photo.y + photo.height + 5, card.width - 2 * PADDING);
            }
            g.setColor(new Color(190, 195, 195));
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            String hint = shorten(g.getFontMetrics(), "Click anywhere in-game to close", card.width - 2 * PADDING);
            g.drawString(hint, card.x + (card.width - g.getFontMetrics().stringWidth(hint)) / 2, card.y + card.height - 10);
        } finally { g.dispose(); }
    }

    static String shorten(FontMetrics metrics, String value, int maxWidth)
    {
        if (metrics.stringWidth(value) <= maxWidth) return value;
        String ellipsis = "…";
        if (metrics.stringWidth(ellipsis) > maxWidth) return "";
        int end = value.length();
        while (end > 0 && metrics.stringWidth(value.substring(0, end) + ellipsis) > maxWidth)
            end = value.offsetByCodePoints(end, -1);
        return value.substring(0, end) + ellipsis;
    }

    /** Layout up to three caption lines; very narrow clients safely ellipsize overflow. */
    private static void drawCaption(Graphics2D g, String caption, int x, int y, int width)
    {
        if (width <= 0) return;
        String text = caption.replaceAll("[\\r\\n\\t]", " ").strip();
        if (text.isEmpty()) return;
        AttributedString attributed = new AttributedString(text);
        attributed.addAttribute(TextAttribute.FONT, g.getFont());
        LineBreakMeasurer measurer = new LineBreakMeasurer(attributed.getIterator(), g.getFontRenderContext());
        float baseline = y;
        for (int line = 0; line < 3 && measurer.getPosition() < text.length(); line++) {
            int start = measurer.getPosition();
            TextLayout layout = measurer.nextLayout(width);
            if (layout == null) break;
            baseline += layout.getAscent();
            if (line == 2 && measurer.getPosition() < text.length())
                g.drawString(shorten(g.getFontMetrics(), text.substring(start), width), x, baseline);
            else layout.draw(g, x, baseline);
            baseline += layout.getDescent() + layout.getLeading();
        }
    }
}
