package com.scapestories;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.text.AttributedString;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.PluginPanel;

/** Swing sidebar; all methods modifying its state run on the EDT. */
final class StoryPanel extends PluginPanel
{
    enum Reason {
        DISLIKE("dislike", "I don't like this"),
        OFF_TOPIC("off_topic", "Not OSRS"),
        ILLICIT("illicit", "Illicit material");

        final String code, label;
        Reason(String code, String label) { this.code = code; this.label = label; }
        @Override public String toString() { return label; }
    }

    private final JPanel reportSection = section("Report story");
    private final JTextArea reportTarget = note("");
    private final JComboBox<Reason> reason = new JComboBox<>(Reason.values());
    private final JButton submit = new JButton("Send report");
    private final JButton cancelReport = new JButton("Cancel report");
    private StoryState.Demo reporting;

    void openReport(StoryState.Demo item) {
        if (closed || (reporting != null && !cancelReport.isEnabled())) return;
        reporting = item;
        reportTarget.setText("Report story by " + item.name + "\nChoose a reason for moderator review.");
        reason.setSelectedIndex(-1);
        reason.setEnabled(true);
        submit.setEnabled(false);
        cancelReport.setEnabled(true);
        reportSection.setVisible(true);
        revalidate();
        SwingUtilities.invokeLater(() -> reportSection.scrollRectToVisible(
            new Rectangle(0, 0, reportSection.getWidth(), reportSection.getHeight())));
    }

    private void clearReport() {
        reporting = null;
        reportSection.setVisible(false);
        reportTarget.setText("");
        reason.setSelectedIndex(-1);
    }

    void reportFinished(StoryState.Demo item, boolean received) {
        if (closed || reporting != item) return;
        clearReport();
        status(received ? "Report sent for review." : "Report unconfirmed. Check the story and try again.");
    }

    enum Mode {
        FULL("Full game canvas"), VIEWPORT("Game viewport"), CROP("Drag a crop");
        final String label;
        Mode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum Expiration {
        ONE_HOUR("1 hour", 1), SIX_HOURS("6 hours", 6), DAY("24 hours", 24);
        final String label;
        final Duration duration;
        Expiration(String label, int hours) { this.label = label; this.duration = Duration.ofHours(hours); }
        @Override public String toString() { return label; }
    }

    private final ScapeStoriesPlugin plugin;
    private final JLabel privacy = new JLabel("Private: unknown");
    private final JLabel stateText = new JLabel("Log in to capture.");
    private final JButton addStory = new JButton("+ Add a story");
    private final JButton retake = new JButton("Retake screenshot");
    private final JCheckBox onlyMe = new JCheckBox("Only me");
    private final JTextArea audience = note("");
    private final JButton save = new JButton("Post story");
    private final JButton cancel = new JButton("Cancel");
    private final JButton viewOwn = new JButton("View my story");
    private final JButton delete = new JButton("Delete my story");
    private final JButton showDemo = new JButton("Enable demo preview");
    private final JButton clearDemo = new JButton("Clear demo");
    private final JComboBox<Mode> mode = new JComboBox<>(Mode.values());
    private final JTextField caption = new JTextField();
    private final JComboBox<Expiration> duration = new JComboBox<>(Expiration.values());
    private final JComboBox<String> demoFriend = new JComboBox<>();
    private final CropCanvas cropCanvas = new CropCanvas();
    private final ImageCanvas selected = new ImageCanvas(140);
    private final JPanel composer = section("Story composer");
    private final JPanel draftControls = section("Draft details");
    private final JPanel cropSection = section("Custom crop controls");
    private final JPanel ownSection = section("Active story controls");
    private final JTextArea message = note("Log in to capture.");
    private final JTextArea ownInfo = note("No local story.");
    private final JTextArea demoInfo = note("Choose a friend to display a clearly labeled, simulated story for 10 minutes.");
    private final JTextArea connection = note("Waiting for login");
    private final Timer timer;
    private final JTextArea apiWarning = note("API OFF - Online stories disabled. In RuneLite settings, open Scape Stories and turn on Connect to Scape Stories API.");

    private StoryState.Context context = StoryState.Context.NONE;
    private StoryImages.Frame frame;
    private Rectangle custom;
    private boolean busy, closed, draftOpen, revealAfterCapture;
    private StoryState.Story lastStory;

    StoryPanel(ScapeStoriesPlugin plugin)
    {
        this.plugin = plugin;
        setLayout(new BorderLayout());
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(new EmptyBorder(9, 3, 10, 3));
        JLabel title = new JLabel("Scape Stories");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        addFull(content, title);
        addFull(content, message);
        addFull(reportSection, reportTarget);
        reason.setName("Report reason");
        addFull(reportSection, reason);
        addFull(reportSection, submit);
        addFull(reportSection, cancelReport);
        reportSection.setVisible(false);
        content.add(reportSection);
        reason.addActionListener(e -> submit.setEnabled(reporting != null && reason.getSelectedIndex() >= 0));
        cancelReport.addActionListener(e -> clearReport());
        submit.addActionListener(e -> {
            if (reporting == null || reason.getSelectedIndex() < 0) return;
            submit.setEnabled(false);
            cancelReport.setEnabled(false);
            reason.setEnabled(false);
            status("Sending report...");
            plugin.submitReport(this, reporting, (Reason) reason.getSelectedItem());
        });
        if (plugin.live()) {
            apiWarning.setForeground(new Color(255, 184, 78));
            addFull(content, apiWarning);
            addFull(content, connection);
        }
        gap(content, 12);
        addFull(content, stateText);
        addFull(content, privacy);
        gap(content, 12);
        addFull(content, addStory);
        mode.setName("Screenshot region");
        duration.setName("Story expiration");
        duration.setSelectedItem(Expiration.DAY);
        addFull(composer, retake);
        addFull(draftControls, new JLabel("Screenshot region"));
        addFull(draftControls, mode);
        addFull(cropSection, cropCanvas);
        addFull(cropSection, note("Drag across the image to choose a crop."));
        draftControls.add(cropSection);
        addFull(draftControls, selected);
        addFull(draftControls, new JLabel("Caption (optional, 120 characters)"));
        addFull(draftControls, caption);
        addFull(draftControls, new JLabel("Expires after"));
        addFull(draftControls, duration);
        if (plugin.paired()) {
            if (!plugin.live()) addFull(draftControls, onlyMe);
            addFull(draftControls, audience);
            onlyMe.addActionListener(e -> updateButtons());
        }
        addFull(draftControls, save);
        composer.add(draftControls);
        addFull(composer, cancel);
        content.add(composer);
        heading(ownSection, "My story");
        addFull(ownSection, ownInfo);
        addFull(ownSection, viewOwn);
        addFull(ownSection, delete);
        content.add(ownSection);
        gap(content, 12);
        if (!plugin.paired()) {
            heading(content, "Friends-list preview test");
            addFull(content, demoInfo);
            addFull(content, demoFriend);
            addFull(content, showDemo);
            addFull(content, clearDemo);
            gap(content, 6);
            addFull(content, note("Hover the camera icon for 0.3s or right-click View story. This is a sample only."));
        }
        add(content, BorderLayout.NORTH);
        addStory.addActionListener(e -> beginDraft(false));
        retake.addActionListener(e -> { if (draftOpen && !busy) requestFrame(); });
        mode.addActionListener(e -> updateSelection());
        save.addActionListener(e -> save());
        cancel.addActionListener(e -> {
            plugin.invalidateDraft();
            resetDraft();
            status("Draft discarded. Nothing was saved or sent.");
        });
        viewOwn.addActionListener(e -> plugin.viewOwnStory(context.profile));
        delete.addActionListener(e -> {
            if (context.loggedIn()) {
                if (plugin.paired() && !plugin.localOnly(context.profile)) {
                    setBusy(true);
                    status("Deleting story...");
                    plugin.deletePaired(context.profile, this);
                    return;
                }
                plugin.deleteLocal(context.profile);
                status("Local story deleted.");
                refreshStory();
            }
        });
        showDemo.addActionListener(e -> {
            Object item = demoFriend.getSelectedItem();
            if (item != null) {
                try {
                    plugin.enableDemo(context.profile, item.toString());
                    status("Demo ready. Hover the camera icon or right-click View story.");
                } catch (RuntimeException ex) { status(ex.getMessage()); }
                refreshStory();
            }
        });
        clearDemo.addActionListener(e -> { plugin.clearDemo(); status("Demo cleared."); refreshStory(); });
        DocumentListener listener = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateButtons(); }
            public void removeUpdate(DocumentEvent e) { updateButtons(); }
            public void changedUpdate(DocumentEvent e) { updateButtons(); }
        };
        caption.getDocument().addDocumentListener(listener);
        duration.addActionListener(e -> updateButtons());
        demoFriend.addActionListener(e -> updateButtons());
        timer = new Timer(1000, e -> refreshStory());
        timer.start();
        updateButtons();
    }

    private static JTextArea note(String text)
    {
        JTextArea field = new WrappedNote(text);
        field.setEditable(false);
        field.setFocusable(false);
        field.setLineWrap(true);
        field.setWrapStyleWord(true);
        field.setOpaque(false);
        field.setBorder(new EmptyBorder(3, 0, 3, 0));
        return field;
    }
    /** Reserve enough height for wrapped status/caption text even before the first layout. */
    static final class WrappedNote extends JTextArea
    {
        WrappedNote(String text) { super(text); }
        @Override public Dimension getPreferredSize()
        {
            Insets insets = getInsets();
            int width = Math.min(190, getWidth() > 0 ? getWidth() : 190);
            int textWidth = Math.max(1, width - insets.left - insets.right - 6);
            FontRenderContext frc = new FontRenderContext(null, true, true);
            int lines = 0;
            for (String paragraph : getText().split("\\n", -1)) {
                if (paragraph.isEmpty()) { lines++; continue; }
                AttributedString attributed = new AttributedString(paragraph);
                attributed.addAttribute(TextAttribute.FONT, getFont());
                LineBreakMeasurer measurer = new LineBreakMeasurer(attributed.getIterator(), frc);
                while (measurer.getPosition() < paragraph.length()) {
                    measurer.nextLayout(textWidth);
                    lines++;
                }
            }
            return new Dimension(width, lines * (getFontMetrics(getFont()).getHeight() + 1) + insets.top + insets.bottom + 2);
        }
        @Override public Dimension getMinimumSize() { return new Dimension(60, getPreferredSize().height); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public void setText(String text) { super.setText(text); revalidate(); repaint(); }
    }
    private static void addFull(JPanel target, JComponent component)
    {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (!(component instanceof JTextArea) && !(component instanceof CropCanvas) && !(component instanceof ImageCanvas))
            component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        target.add(component);
        target.add(Box.createVerticalStrut(5));
    }
    private static JPanel section(String name)
    {
        JPanel panel = new JPanel() {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        panel.setName(name);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setOpaque(false);
        return panel;
    }
    private static void gap(JPanel p, int n) { p.add(Box.createVerticalStrut(n)); }
    private static void heading(JPanel p, String name) {
        JLabel label = new JLabel(name);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        addFull(p, label);
    }

    void setContext(StoryState.Context next)
    {
        if (closed) return;
        boolean changed = context.profile != next.profile;
        boolean friendsChanged = changed || !context.friends.equals(next.friends);
        context = next;
        if (changed) {
            clearReport();
            resetDraft();
            lastStory = null;
            status(next.loggedIn() ? "Ready." : "Log in to capture.");
        }
        stateText.setText(context.loggedIn() ? "Logged in" : "Not logged in");
        privacy.setText("Audience: " + (context.privacy == StoryState.Privacy.UNKNOWN ? "unknown" :
            context.privacy.name().toLowerCase(java.util.Locale.ROOT)) + (plugin.live() ? "" : " (candidate)"));
        if (friendsChanged && !plugin.paired()) {
            Object old = changed ? null : demoFriend.getSelectedItem();
            demoFriend.removeAllItems();
            List<String> names = context.friends;
            for (String friend : names) demoFriend.addItem(friend);
            if (old != null && context.containsFriend(old.toString())) demoFriend.setSelectedItem(old);
        }
        refreshStory();
    }

    void onCaptured(StoryImages.Frame result)
    {
        if (closed) return;
        draftOpen = true;
        frame = result;
        if (result.viewport == null && mode.getSelectedItem() == Mode.VIEWPORT) mode.setSelectedItem(Mode.CROP);
        custom = null;
        setBusy(false);
        updateSelection();
        status("Chatbox masked. Check overhead text and overlays before sharing.");
        revealIfRequested();
    }

    void failed(String reason)
    {
        if (closed) return;
        setBusy(false);
        status(reason);
        revealIfRequested();
    }
    void deleted() {
        setBusy(false);
        status("Story deleted from the server.");
        refreshStory();
    }
    void saved(StoryState.Story result)
    {
        if (closed) return;
        resetDraft();
        status(plugin.localOnly(context.profile) ? "Saved locally until expiry or logout. Nothing uploaded." : "Posted to the server.");
        refreshStory();
    }
    private void status(String value) { message.setText(value == null ? "Unable to complete the action." : value); }
    private void setBusy(boolean value) { busy = value; updateButtons(); }
    /** Explicit mouse click or configured shortcut; never silently replace an existing draft. */
    void beginDraft(boolean fromHotkey)
    {
        if (closed || !context.loggedIn()) return;
        if (draftOpen || busy) {
            if (fromHotkey && !revealAfterCapture) plugin.showComposer(this);
            return;
        }
        caption.setText("");
        mode.setSelectedItem(plugin.paired() ? Mode.VIEWPORT : Mode.FULL);
        onlyMe.setSelected(false);
        duration.setSelectedItem(Expiration.DAY);
        revealAfterCapture = fromHotkey;
        draftOpen = true;
        requestFrame();
    }

    private void revealIfRequested()
    {
        if (revealAfterCapture) {
            revealAfterCapture = false;
            plugin.showComposer(this);
        }
    }

    private void clearFrame()
    {
        frame = null;
        custom = null;
        cropCanvas.resetDrag();
        selected.setImage(null);
    }

    private void requestFrame()
    {
        clearFrame();
        setBusy(true);
        status("Waiting for the next game frameâ€¦");
        plugin.requestCapture(context.profile, this);
    }

    private void resetDraft()
    {
        draftOpen = false;
        revealAfterCapture = false;
        busy = false;
        clearFrame();
        caption.setText("");
        duration.setSelectedItem(Expiration.DAY);
        mode.setSelectedItem(Mode.FULL);
        updateButtons();
    }

    private Rectangle region()
    {
        if (frame == null) return null;
        Mode selection = (Mode) mode.getSelectedItem();
        switch (selection) {
            case FULL: return frame.all();
            case VIEWPORT: return frame.viewport == null ? null : new Rectangle(frame.viewport);
            case CROP: return custom == null ? null : new Rectangle(custom);
            default: return null;
        }
    }

    private void updateSelection()
    {
        Rectangle selection = region();
        cropCanvas.repaint();
        selected.setRegion(frame == null ? null : frame.original, selection);
        updateButtons();
    }

    private void save()
    {
        if (!context.loggedIn() || !draftOpen || frame == null || region() == null || busy) return;
        try {
            String text = caption.getText().strip();
            if (text.codePointCount(0, text.length()) > StoryState.CAPTION_LIMIT)
                throw new IllegalArgumentException("Caption exceeds 120 characters.");
            Expiration preset = (Expiration) duration.getSelectedItem();
            if (preset == null) throw new IllegalArgumentException("Select an expiration.");
            Duration ttl = preset.duration;
            // Validate the duration before crop processing. The store validates again at commit.
            Instant.now().plus(ttl);
            setBusy(true);
            status(plugin.paired() && context.privacy.mayPublishRemotely() ? "Posting to the server..." : "Saving locally...");
            plugin.saveLocal(context.profile, frame, region(), text, ttl, onlyMe.isSelected(), context.privacy, this);
        } catch (RuntimeException ex) { failed("Cannot save: " + ex.getMessage()); }
    }

    private void refreshStory()
    {
        if (closed) return;
        if (reporting != null && cancelReport.isEnabled() &&
            (!plugin.connected() || plugin.friendStory(reporting.name) != reporting)) {
            clearReport();
            status("Story no longer available. Nothing sent.");
        }
        if (plugin.paired() && !connection.getText().equals(plugin.connection())) connection.setText(plugin.connection());
        StoryState.Story story = plugin.localStory(context.profile);
        lastStory = story;
        if (story == null) ownInfo.setText("No active story for this character.");
        else {
            long remaining = Math.max(0, Duration.between(Instant.now(), story.expires).getSeconds());
            ownInfo.setText((plugin.localOnly(context.profile) ? "Local only. " : plugin.hiddenOnServer() ? "Hidden from players. " : "") + "Expires in " + formatDuration(remaining) + (story.caption.isEmpty() ? "" : "\n" + story.caption));
        }
        StoryState.Demo demo = plugin.activeDemo();
        demoInfo.setText(demo == null ? "Demo slots follow internal order and may move. Checks every 10s. No friend names sent." :
            "Demo assigned to " + demo.name + ". This is not a real friend post.");
        updateButtons();
    }

    private static String formatDuration(long seconds)
    {
        long days = seconds / 86400;
        long hours = seconds / 3600 % 24;
        long mins = seconds / 60 % 60;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "m";
        return mins > 0 ? mins + "m " + seconds % 60 + "s" : seconds + "s";
    }

    static String audienceLabel(StoryState.Context ctx, boolean onlyMe) {
        if (onlyMe || !ctx.privacy.mayPublishRemotely()) return "Visible only to you.";
        if (ctx.privacy == StoryState.Privacy.ON) return "Visible to both paired clients.";
        return ctx.containsFriend(StoryState.PAIRED) ? "Visible to your paired friend." :
            "Friends only. The other character is currently outside your list.";
    }

    private void updateButtons()
    {
        boolean available = context.loggedIn() && !closed;
        boolean editing = available && draftOpen;
        boolean hasFrame = editing && frame != null;
        boolean hasOwn = available && lastStory != null;

        addStory.setVisible(!editing);
        addStory.setEnabled(available && !busy);
        composer.setVisible(editing);
        draftControls.setVisible(hasFrame);
        cropSection.setVisible(hasFrame && mode.getSelectedItem() == Mode.CROP);
        retake.setEnabled(editing && !busy);
        cancel.setEnabled(editing && (!plugin.paired() || !busy));
        boolean local = context.privacy == StoryState.Privacy.OFF;
        if (plugin.live()) save.setText(local ? "Save locally" : "Post story");
        save.setEnabled((local || !plugin.postingBlocked()) && hasFrame && !busy && region() != null && duration.getSelectedItem() != null
            && caption.getText().codePointCount(0, caption.getText().length()) <= StoryState.CAPTION_LIMIT);
        mode.setEnabled(hasFrame && !busy);
        duration.setEnabled(hasFrame && !busy);
        if (plugin.paired()) {
            onlyMe.setEnabled(hasFrame && !busy);
            String label = !plugin.live() ? audienceLabel(context, onlyMe.isSelected()) :
                context.privacy==StoryState.Privacy.ON ? "Public to all signed-in players" :
                context.privacy==StoryState.Privacy.FRIENDS ? "Registered friends only" : "Sharing disabled";
            apiWarning.setVisible(!plugin.apiEnabled());
            connection.setVisible(plugin.apiEnabled());
            if (local && !plugin.apiEnabled() && hasOwn && !plugin.localOnly(context.profile))
                label = "Offline. An earlier upload may still be visible.";
            if (local) label = "Only you. This image stays on this device.";
            if (plugin.live() && !local && (!plugin.connected() || !context.privacy.mayPublishRemotely())) save.setEnabled(false);
            if (!label.equals(audience.getText())) audience.setText(label);
        }
        caption.setEnabled(hasFrame && !busy);
        ownSection.setVisible(hasOwn);
        viewOwn.setVisible(hasOwn);
        delete.setVisible(hasOwn);
        viewOwn.setEnabled(hasOwn && !busy);
        delete.setEnabled(hasOwn && !busy && (!plugin.live() || plugin.connected() || plugin.localOnly(context.profile)));
        demoFriend.setEnabled(available && demoFriend.getItemCount() > 0);
        showDemo.setEnabled(available && demoFriend.getSelectedItem() != null);
        clearDemo.setEnabled(available && plugin.activeDemo() != null);
        revalidate();
        repaint();
    }

    void closePanel() { closed = true; clearReport(); timer.stop();  resetDraft(); lastStory = null; updateButtons(); }

    private final class CropCanvas extends JComponent
    {
        private Point start, end;
        CropCanvas() {
            setPreferredSize(new Dimension(198, 140));
            setMinimumSize(new Dimension(80, 140));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 140));
            MouseAdapter drag = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (frame != null && mode.getSelectedItem() == Mode.CROP && !busy && display().contains(e.getPoint())) {
                        start = e.getPoint(); end = start; repaint();
                    }
                }
                @Override public void mouseDragged(MouseEvent e) { if (start != null) { end = e.getPoint(); repaint(); } }
                @Override public void mouseReleased(MouseEvent e) {
                    if (start == null) return;
                    try {
                        if (frame != null && !busy && mode.getSelectedItem() == Mode.CROP)
                            custom = StoryImages.dragRegion(start, e.getPoint(), display(), frame.all().getSize());
                    } catch (IllegalArgumentException ex) { custom = null; }
                    start = null; end = null; updateSelection();
                }
            };
            addMouseListener(drag); addMouseMotionListener(drag);
        }
        void resetDrag() { start = null; end = null; repaint(); }
        private Rectangle display() { return frame == null ? new Rectangle() :
            StoryImages.fit(frame.original.getWidth(), frame.original.getHeight(), new Rectangle(0, 0, getWidth(), getHeight())); }
        @Override protected void paintComponent(Graphics graphics)
        {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(new Color(27, 29, 30)); g.fillRect(0, 0, getWidth(), getHeight());
                if (frame == null) { hint(g, "Capture a frame"); return; }
                Rectangle d = display();
                g.drawImage(frame.preview, d.x, d.y, d.width, d.height, null);
                Rectangle region = region();
                if (start != null && end != null) {
                    try { region = StoryImages.dragRegion(start, end, d, frame.all().getSize()); }
                    catch (IllegalArgumentException ignored) { region = null; }
                }
                if (region != null) {
                    double sx = (double) d.width / frame.original.getWidth(), sy = (double) d.height / frame.original.getHeight();
                    int x = d.x + (int) Math.floor(region.x * sx), y = d.y + (int) Math.floor(region.y * sy);
                    int w = Math.max(1, (int) Math.ceil(region.width * sx)), h = Math.max(1, (int) Math.ceil(region.height * sy));
                    g.setColor(new Color(238, 195, 110)); g.drawRect(x, y, Math.max(0, w - 1), Math.max(0, h - 1));
                }
            } finally { g.dispose(); }
        }
    }

    private static final class ImageCanvas extends JComponent
    {
        private BufferedImage image; private Rectangle region;
        ImageCanvas(int height) {
            setPreferredSize(new Dimension(198, height));
            setMinimumSize(new Dimension(80, height));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        }
        void setImage(BufferedImage source) {
            setRegion(source, source == null ? null : new Rectangle(source.getWidth(), source.getHeight()));
        }
        void setRegion(BufferedImage source, Rectangle r) { image = source; region = r == null ? null : new Rectangle(r); repaint(); }
        @Override protected void paintComponent(Graphics graphics)
        {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(new Color(27, 29, 30)); g.fillRect(0, 0, getWidth(), getHeight());
                if (image == null || region == null) { hint(g, "No image"); return; }
                Rectangle p = StoryImages.fit(region.width, region.height, new Rectangle(0, 0, getWidth(), getHeight()));
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(image, p.x, p.y, p.x+p.width, p.y+p.height, region.x, region.y,
                    region.x+region.width, region.y+region.height, null);
            } finally { g.dispose(); }
        }
    }
    private static void hint(Graphics2D g, String text) { g.setColor(Color.LIGHT_GRAY); g.drawString(text, 8, 20); }
}
