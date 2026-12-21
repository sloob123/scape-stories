package com.scapestories;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Objects;

/** Pure geometry and image helpers; no game interaction or IO. */
final class StoryImages
{
    static final long MAX_CAPTURE_PIXELS = 16_000_000L;
    static final int MAX_STORY_WIDTH = 1600, MAX_STORY_HEIGHT = 1200;
    private StoryImages() {}

    static BufferedImage copyFrame(Image source)
    {
        Objects.requireNonNull(source, "frame");
        int w = source.getWidth(null), h = source.getHeight(null);
        if (w <= 0 || h <= 0 || (long) w * h > MAX_CAPTURE_PIXELS)
            throw new IllegalArgumentException("Invalid or oversized frame (prototype limit: 16 MP).");
        BufferedImage copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        try {
            if (!g.drawImage(source, 0, 0, null))
                throw new IllegalArgumentException("Frame is not ready.");
        } finally { g.dispose(); }
        return copy;
    }

    static Rectangle mapRegion(Rectangle selection, Dimension logical, Dimension frame)
    {
        Objects.requireNonNull(selection);
        if (logical.width <= 0 || logical.height <= 0 || frame.width <= 0 || frame.height <= 0)
            throw new IllegalArgumentException("Invalid canvas dimensions.");
        Rectangle r = selection.intersection(new Rectangle(logical));
        if (r.isEmpty()) throw new IllegalArgumentException("Empty selection.");
        double sx = (double) frame.width / logical.width, sy = (double) frame.height / logical.height;
        int x0 = (int) Math.floor(r.x * sx), y0 = (int) Math.floor(r.y * sy);
        int x1 = Math.min(frame.width, (int) Math.ceil(((long) r.x + r.width) * sx));
        int y1 = Math.min(frame.height, (int) Math.ceil(((long) r.y + r.height) * sy));
        return new Rectangle(x0, y0, x1 - x0, y1 - y0);
    }

    static Rectangle fit(int width, int height, Rectangle area)
    {
        if (width <= 0 || height <= 0 || area.width <= 0 || area.height <= 0)
            return new Rectangle();
        double scale = Math.min((double) area.width / width, (double) area.height / height);
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        return new Rectangle(area.x + (area.width - w) / 2, area.y + (area.height - h) / 2, w, h);
    }

    static Rectangle dragRegion(Point a, Point b, Rectangle displayed, Dimension frame)
    {
        if (displayed.isEmpty()) throw new IllegalArgumentException("No displayed image.");
        int x0 = Math.max(displayed.x, Math.min(a.x, b.x));
        int y0 = Math.max(displayed.y, Math.min(a.y, b.y));
        int x1 = Math.min(displayed.x + displayed.width, Math.max(a.x, b.x));
        int y1 = Math.min(displayed.y + displayed.height, Math.max(a.y, b.y));
        if (x1 <= x0 || y1 <= y0) throw new IllegalArgumentException("Drag across an area.");
        Rectangle relative = new Rectangle(x0 - displayed.x, y0 - displayed.y, x1 - x0, y1 - y0);
        return mapRegion(relative, displayed.getSize(), frame);
    }

    static BufferedImage cropAndScale(BufferedImage source, Rectangle selection, int maxWidth, int maxHeight)
    {
        if (maxWidth <= 0 || maxHeight <= 0) throw new IllegalArgumentException("Invalid output limit.");
        Rectangle r = selection.intersection(new Rectangle(source.getWidth(), source.getHeight()));
        if (r.isEmpty()) throw new IllegalArgumentException("Empty crop.");
        double scale = Math.min(1, Math.min((double) maxWidth / r.width, (double) maxHeight / r.height));
        int w = Math.max(1, (int) Math.floor(r.width * scale));
        int h = Math.max(1, (int) Math.floor(r.height * scale));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, w, h, r.x, r.y, r.x + r.width, r.y + r.height, null);
        } finally { g.dispose(); }
        return out;
    }

    static BufferedImage demoImage()
    {
        BufferedImage image = new BufferedImage(480, 260, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setPaint(new GradientPaint(0, 0, new Color(36, 60, 57), 480, 260, new Color(32, 35, 46)));
            g.fillRect(0, 0, 480, 260);
            g.setColor(new Color(225, 192, 113));
            g.fillRoundRect(30, 34, 54, 44, 10, 10);
            g.setColor(new Color(35, 43, 40));
            g.fillOval(45, 43, 24, 24);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
            g.drawString("Scape Stories — demo", 30, 126);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
            g.drawString("This is a generated sample image.", 30, 163);
            g.drawString("No friend posted it. Nothing was uploaded.", 30, 190);
        } finally { g.dispose(); }
        return image;
    }

    static BufferedImage icon()
    {
        BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(226, 186, 106));
            g.fillRoundRect(2, 6, 20, 15, 5, 5);
            g.fillRoundRect(6, 3, 8, 5, 2, 2);
            g.setColor(new Color(42, 46, 49));
            g.fillOval(7, 8, 10, 10);
            g.setColor(new Color(245, 232, 195));
            g.fillOval(10, 10, 4, 4);
        } finally { g.dispose(); }
        return image;
    }

    static final class Frame
    {
        final BufferedImage original, preview;
        final Rectangle viewport;
        Frame(BufferedImage original, Rectangle viewport)
        {
            this.original = Objects.requireNonNull(original);
            this.viewport = viewport == null ? null : new Rectangle(viewport);
            this.preview = cropAndScale(original, all(), 800, 600);
        }
        Rectangle all() { return new Rectangle(original.getWidth(), original.getHeight()); }
    }
}
