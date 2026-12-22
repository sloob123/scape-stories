package com.scapestories;

import java.awt.Dimension;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.inject.Inject;
import com.google.inject.Provides;
import javax.swing.SwingUtilities;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.MouseManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Online access requires a manual connection. No autonomous capture,
 * game input, or claims of verified identity/relationships.
 */
@PluginDescriptor(
    internalName = "scape-stories",
    name = "Scape Stories",
    description = "Share manually posted screenshots with Scape Stories.",
    tags = {"screenshot", "friends", "stories"},
    enabledByDefault = false
)
public final class ScapeStoriesPlugin extends Plugin
{
    @Inject private okhttp3.OkHttpClient http;
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private DrawManager drawManager;
    @Inject private ClientToolbar clientToolbar;
    @Inject private OverlayManager overlayManager;
    @Inject private MouseManager mouseManager;
    @Inject private KeyManager keyManager;
    @Inject private ScapeStoriesConfig config;

    @Provides ScapeStoriesConfig provideConfig(ConfigManager manager) { return manager.getConfig(ScapeStoriesConfig.class); }


    private final StoryState stories;
    private final StoryViewer viewer = new StoryViewer();
    private StoryViewerInput viewerInput;
    private StoryViewerOverlay viewerOverlay;
    private final OwnStoryButton ownButton = new OwnStoryButton();
    private OwnStoryButtonOverlay ownButtonOverlay;
    private OwnStoryButtonInput ownButtonInput;
    private final AtomicLong generation = new AtomicLong();
    private final AtomicLong pendingCapture = new AtomicLong(-1);
    private final AtomicBoolean frameListenerQueued = new AtomicBoolean();
    private final AtomicLong lifecycle = new AtomicLong();
    private volatile StoryState.Context context = StoryState.Context.NONE;
    private volatile ScheduledExecutorService worker;
    private volatile boolean active;
    private final HotkeyListener addStoryHotkey = new HotkeyListener(() ->
        active && context.loggedIn() && config != null ? ScapeStoriesConfig.safeHotkey(config.addStoryHotkey()) : Keybind.NOT_SET)
    {
        @Override public void hotkeyPressed() { startStoryFromHotkey(); }
    };

    private StoryPanel panel; // EDT only
    private NavigationButton navigation; // EDT only
    private StoryOverlay overlay; // client thread or plugin lifecycle
    private int tickCounter;
    private volatile PairLink pair;
    private volatile long consent = StoryState.NO_PROFILE;

    boolean apiEnabled() { return active && config != null && config.apiEnabled(); }
    boolean connected() { return apiEnabled() && consent != StoryState.NO_PROFILE && consent == context.profile; }
    boolean hiddenOnServer() { return pair != null && pair.ownHidden; }
    boolean localOnly(long profile) { return stories.isLocal(profile); }

    @Subscribe public void onConfigChanged(net.runelite.client.events.ConfigChanged event) {
        if (!active || !"scapestories".equals(event.getGroup())) return;
        if (!apiEnabled() && pair != null) pair.cancel();
        clientThread.invoke(() -> { if (active) refreshContext(true); });
    }

    private final AtomicBoolean polling = new AtomicBoolean();
    private volatile PairLink.Snapshot seat;
    private volatile long nextPoll;
    private volatile long lastAudienceChange;
    private volatile String pairStatus = "Waiting for login";
    private String pairedName = "";
    private volatile long pairedProfile = StoryState.NO_PROFILE;
    boolean live() { return paired() && pair.live(); }
    private volatile java.util.Map<String,StoryState.Demo> feed = java.util.Map.of();
    StoryState.Demo friendStory(String key) {
        StoryState.Demo item = feed.get(StoryState.nameKey(key));
        return active && item != null && item.profile == context.profile && context.containsFriend(item.name)
            && item.story.activeAt(java.time.Instant.now()) ? item : null;
    }
    private void applyFeed(PairLink.Result result, long profile) {
        java.util.Map<String,StoryState.Demo> next=new java.util.HashMap<>();
        result.friends.forEach((name,story) -> {
            StoryState.Demo old=feed.get(name);
            next.put(name,old!=null && old.profile==profile && old.story==story ? old :
                new StoryState.Demo(profile,name,story,true));
        });
        feed=java.util.Map.copyOf(next);
    }
    boolean paired() { return pair != null; }
    boolean postingBlocked() { return paired() && pair.postingBlocked; }
    String connection() { return pairStatus; }

    private boolean hasPeer() {
        if (pair.peer.isEmpty()) return false;
        FriendContainer container = client.getFriendContainer();
        if (container == null) return false;
        Friend[] members = container.getMembers();
        if (members == null) return false;
        for (int i = 0; i < Math.min(container.getCount(), members.length); i++) {
            if (members[i] != null && pair.peer.equals(StoryState.nameKey(members[i].getName()))) return true;
        }
        return false;
    }

    private void updateSeat(long profile, StoryState.Privacy privacy) {
        String name = StoryState.nameKey(client.getLocalPlayer().getName());
        PairLink.Snapshot old = seat;
        if (live()) {
            FriendContainer container=client.getFriendContainer();
            Friend[] members=container==null ? null : container.getMembers();
            if (members==null || container.getCount()>members.length || privacy==StoryState.Privacy.UNKNOWN) {
                seat=null; feed=java.util.Map.of(); pairStatus="Waiting for friends and privacy settings"; return;
            }
            java.util.TreeSet<String> names=new java.util.TreeSet<>();
            for (int i=0;i<container.getCount();i++) {
                if (members[i]==null) { seat=null; feed=java.util.Map.of(); return; }
                String n=StoryState.nameKey(members[i].getName());
                if (!n.equals(name) && n.matches("[a-z0-9 ]{1,12}")) names.add(n);
            }
            List<String> list=List.copyOf(names);
            if (old==null || !old.name.equals(name) || old.mode!=privacy || !old.friends.equals(list)) {
                seat = new PairLink.Snapshot(name, privacy, list);
                // Restrict immediately. Coalesce additions and reorder churn.
                long now = System.currentTimeMillis();
                boolean restrict = old == null || old.mode != privacy || !names.containsAll(old.friends);
                nextPoll = restrict ? 0 : Math.min(nextPoll, Math.max(now, lastAudienceChange + 5000));
                lastAudienceChange = now;
            }
        } else {
        boolean added = hasPeer();
        String id = pair.peerId;
        if (old == null || !old.name.equals(name) || old.mode != privacy ||
            old.added != added || !old.peerId.equals(id)) {
            seat = new PairLink.Snapshot(name, id, privacy, added);
            nextPoll = 0;
        }
        }
        if (pairedProfile == StoryState.NO_PROFILE && !name.isEmpty()) {
            pair.bindProfile(profile);
            pairedProfile = profile;
            pairedName = name;
        }
    }

    private void pollPair() {
        PairLink.Snapshot snapshot = seat;
        ScheduledExecutorService executor = worker;
        long profile = context.profile;
        if (snapshot == null || executor == null || snapshot.name.isEmpty()) return;
        if (profile != pairedProfile) {
            pairStatus = "Character changed. Restart this client.";
            feed=java.util.Map.of(); stories.clearDemo();
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextPoll || !polling.compareAndSet(false,true)) return;
        nextPoll = now + (live() ? (pair.slowPoll ? 60000 : 30000) : 10000);
        try {
            executor.execute(() -> {
                try {
                    if (!active || snapshot != seat) return;
                    PairLink.Result result = pair.poll(snapshot);
                    if (!active || snapshot != seat || context.profile != profile) return;
                    if (pair.slowPoll && nextPoll != 0) nextPoll = now + 60000;
                    stories.syncOwn(profile,result.own);
                    if (live()) applyFeed(result,profile); else stories.setIncoming(context,result.friend);
                    if (snapshot != seat || !active) {
                        feed=java.util.Map.of(); stories.clearDemo();
                        return;
                    }
                    pairStatus = pair.postingBlocked ? "Posting restricted by moderator." : live() ? "Online | " + feed.size() + " friend stories" : (pair.peer.isEmpty() ? "Waiting for other login" :
                        snapshot.added ? "Paired player in friends" : "Other player outside your list")
                        + (result.level < 0 ? "" : result.level == 2 ? " | Post: both clients" :
                            result.level == 1 && snapshot.added ? " | Post: friends" : " | Post: only you");
                } catch (Exception ex) {
                    pair.clearIncoming();
                    if (seat == snapshot) {
                        if (live()) nextPoll = System.currentTimeMillis() + 30000;
                        feed=java.util.Map.of(); stories.clearDemo();
                        pairStatus = "HTTP 409".equals(ex.getMessage()) ? "Name or account already linked. Check the character." :
                            "HTTP 403".equals(ex.getMessage()) ? "Account credential rejected." :
                            "Invalid credential".equals(ex.getMessage()) ? "Cannot read the local key." :
                            ex instanceof java.nio.file.FileSystemException ? "Can't save the Scape Stories key. Check folder permissions." :
                            "Waiting for Scape Stories. Retrying in 30 seconds.";
                    }
                } finally { polling.set(false); }
            });
        } catch (RejectedExecutionException ex) { polling.set(false); }
    }

    void deletePaired(long profile, StoryPanel origin) {
        PairLink.Snapshot snapshot = seat;
        ScheduledExecutorService executor = worker;
        if (snapshot == null || executor == null || profile != pairedProfile || profile != context.profile) {
            origin.failed("Reconnect before deleting."); return;
        }
        try {
            executor.execute(() -> {
                try {
                    if (!active || seat != snapshot || context.profile != profile) throw new java.io.IOException();
                    pair.delete(snapshot.name);
                    stories.delete(profile);
                    nextPoll = 0;
                    SwingUtilities.invokeLater(() -> {
                        if (panel == origin && context.profile == profile) origin.deleted();
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        if (panel == origin && context.profile == profile) origin.failed("Delete unconfirmed. Retry.");
                    });
                }
            });
        } catch (RejectedExecutionException ex) { origin.failed("Client closing."); }
    }

    public ScapeStoriesPlugin() { this(new StoryState(Clock.systemUTC())); }
    ScapeStoriesPlugin(StoryState stories) { this.stories = Objects.requireNonNull(stories); }

    @Override protected void startUp()
    {
        long life = lifecycle.incrementAndGet();
        pair = new PairLink(http, this::getPluginDirectory, this::apiEnabled);
        pairedProfile = consent = StoryState.NO_PROFILE;
        pairedName = "";
        pairStatus = "Offline";
        nextPoll = 0;
        active = true;
        tickCounter = 0;
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "scape-stories-local-image");
            t.setDaemon(true);
            return t;
        });
        overlay = new StoryOverlay(this, client, StoryImages.icon());
        overlayManager.add(overlay);
        viewerOverlay = new StoryViewerOverlay(this, client);
        overlayManager.add(viewerOverlay);
        viewerInput = new StoryViewerInput(viewer);
        mouseManager.registerMouseListener(0, viewerInput);
        ownButtonOverlay = new OwnStoryButtonOverlay(this, client, ownButton, StoryImages.icon());
        overlayManager.add(ownButtonOverlay);
        ownButtonInput = new OwnStoryButtonInput(ownButton, this::openFromNativeButton);
        // Normal order: RuneLite's stretched-mode listener is inserted at the front.
        mouseManager.registerMouseListener(ownButtonInput);
        keyManager.registerKeyListener(addStoryHotkey);
        SwingUtilities.invokeLater(() -> {
            if (!active || lifecycle.get() != life) return;
            panel = new StoryPanel(this);
            navigation = NavigationButton.builder()
                .tooltip("Scape Stories — local prototype")
                .icon(StoryImages.icon()).priority(7).panel(panel).build();
            clientToolbar.addNavigation(navigation);
            panel.setContext(context);
        });
        clientThread.invoke(() -> {
            if (active && lifecycle.get() == life) refreshContext(true);
        });
    }

    @Override protected void shutDown()
    {
        lifecycle.incrementAndGet();
        active = false;
        if (pair != null) pair.cancel();
        consent = StoryState.NO_PROFILE;
        feed = java.util.Map.of();
        seat = null;
        keyManager.unregisterKeyListener(addStoryHotkey);
        addStoryHotkey.focusLost();
        invalidateDraft();
        context = StoryState.Context.NONE;
        stories.clear();
        viewer.dismiss();
        ownButton.hide();
        if (ownButtonInput != null) mouseManager.unregisterMouseListener(ownButtonInput);
        ownButtonInput = null;
        if (ownButtonOverlay != null) overlayManager.remove(ownButtonOverlay);
        ownButtonOverlay = null;
        if (viewerInput != null) mouseManager.unregisterMouseListener(viewerInput);
        viewerInput = null;
        if (viewerOverlay != null) overlayManager.remove(viewerOverlay);
        viewerOverlay = null;
        ScheduledExecutorService executor = worker;
        worker = null;
        if (executor != null) {
            if (paired()) {
                executor.execute(pair::signOut);
                executor.shutdown();
            } else executor.shutdownNow();
        }
        if (overlay != null) overlayManager.remove(overlay);
        overlay = null;
        SwingUtilities.invokeLater(() -> {
            if (navigation != null) clientToolbar.removeNavigation(navigation);
            navigation = null;
            if (panel != null) panel.closePanel();
            panel = null;
        });
    }

    @Subscribe public void onGameStateChanged(GameStateChanged event)
    {
        if (active) refreshContext(true);
    }

    @Subscribe public void onGameTick(GameTick event)
    {
        if (!active) return;
        // Local list is bounded by OSRS. Re-read every 3 game ticks or on an interface refresh.
        refreshContext(++tickCounter % 3 == 0);
        stories.prune();
    }

    @Subscribe public void onScriptPostFired(ScriptPostFired event)
    {
        if (active && event.getScriptId() == ScriptID.FRIENDS_UPDATE) {
            refreshContext(true);
            if (overlay != null) overlay.refreshRow();
        }
    }

    @Subscribe public void onClientTick(ClientTick event)
    {
        if (active && overlay != null) overlay.tick();
    }

    private void refreshContext(boolean reloadFriends)
    {
        StoryState.Context previous = context;
        long profile = client.getGameState() == GameState.LOGGED_IN && client.getLocalPlayer() != null
            ? client.getAccountHash() : StoryState.NO_PROFILE;
        StoryState.Context next;
        if (paired() && pairedProfile != StoryState.NO_PROFILE && profile != StoryState.NO_PROFILE &&
            (profile != pairedProfile || !pairedName.equals(StoryState.nameKey(client.getLocalPlayer().getName())))) {
            profile = StoryState.NO_PROFILE;
            pairStatus = "Different character. Restart this client.";
        }
        if (profile == StoryState.NO_PROFILE) next = StoryState.Context.NONE;
        else {
            boolean newProfile = profile != previous.profile;
            StoryState.Privacy privacy = ScapeStoriesConfig.audience(readPrivacy(), config.publicAudience());
            List<String> names;
            if (paired()) {
                if (apiEnabled()) {
                    if (consent != profile) pairStatus = "Connecting...";
                    consent = profile;
                    updateSeat(profile, privacy);
                } else {
                    if (consent != StoryState.NO_PROFILE) {
                        consent = StoryState.NO_PROFILE;
                        feed = java.util.Map.of();
                        viewer.dismiss();
                        pair.cancel();
                        worker.execute(pair::clearIncoming);
                    }
                    seat = null;
                    pairStatus = "Offline";
                }
                names = live() ? (seat==null ? List.of() : seat.friends) : seat.added ? List.of(StoryState.PAIRED) : Collections.emptyList();
            } else names = reloadFriends || newProfile ? demoSlots() : previous.friends;
            next = new StoryState.Context(profile, privacy, names);
        }
        if (paired() && !next.loggedIn()) {
            seat = null;
            if (client.getGameState() != GameState.LOGGED_IN) pairStatus = "Waiting for login";
            if (previous.loggedIn()) {
                stories.clear();
                ScheduledExecutorService executor = worker;
                if (executor != null && !executor.isShutdown()) executor.execute(pair::signOut);
            }
        }
        if (next.profile != previous.profile) {
            invalidateDraft();
            feed=java.util.Map.of(); stories.clearDemo();
            viewer.dismiss();
            ownButton.hide();
            if (overlay != null) overlay.clearRow();
        }
        if (!next.equals(previous)) {
            context = next;
            SwingUtilities.invokeLater(() -> {
                if (active && panel != null && context == next) panel.setContext(next);
            });
        }
        if (paired() && next.loggedIn()) pollPair();
    }

    // Demo slots are positions, not identities. No name snapshot or stable identifiers.
    static List<String> demoSlots(int count)
    {
        List<String> result = new ArrayList<>();
        for (int i = 1; i <= count; i++) result.add("Slot " + i);
        return result;
    }

    private List<String> demoSlots()
    {
        FriendContainer container = client.getFriendContainer();
        return demoSlots(container == null ? 0 : container.getCount());
    }

    // Resolve just one slot on the client thread for this draw/menu event only.
    String liveRowName(StoryState.Demo demo)
    {
        if (live()) return demo != null && friendStory(demo.name)==demo ? demo.name : "";
        if (paired()) return demo != null && context.containsFriend(StoryState.PAIRED) ? pair.peer : "";
        if (demo == null || !demo.name.startsWith("Slot ")) return "";
        int index;
        try { index = Integer.parseInt(demo.name.substring(5)) - 1; }
        catch (NumberFormatException ex) { return ""; }
        FriendContainer container = client.getFriendContainer();
        if (container == null || index < 0 || index >= container.getCount()) return "";
        Friend[] members = container.getMembers();
        if (members == null || index >= members.length || members[index] == null) return "";
        return Objects.toString(members[index].getName(), "");
    }

    /** Candidate visible label; unknown/hidden is never an authorization. */
    private StoryState.Privacy readPrivacy()
    {
        Widget widget = client.getWidget(InterfaceID.Chatbox.CHAT_PRIVATE_FILTER);
        return widget == null || widget.isHidden() ? StoryState.Privacy.UNKNOWN : StoryState.Privacy.parse(widget.getText());
    }

    StoryState.Context currentContext() { return context; }
    StoryState.Story localStory(long profile) { stories.prune(); return profile == StoryState.NO_PROFILE ? null : stories.get(profile); }
    StoryState.Demo activeDemo() { return active ? stories.demoFor(context) : null; }
    boolean capturePending() { return pendingCapture.get() != -1L; }
    boolean viewingStory() { return viewer.peek() != null; }

    StoryViewer.View visibleStory()
    {
        StoryViewer.View expected = viewer.peek();
        if (expected == null) return null;
        if (!active || !liveCharacter(expected.profile) || capturePending()) {
            viewer.dismiss();
            return null;
        }
        if (StoryViewerOverlay.layout(new Rectangle(client.getCanvasWidth(), client.getCanvasHeight()), expected.story.image.getWidth(),
            expected.story.image.getHeight(), !expected.story.caption.isBlank()) == null) {
            viewer.dismiss();
            return null;
        }
        StoryState.Context snapshot = context;
        return viewer.validated(expected, snapshot, expected.isDemo() ? null : localStory(snapshot.profile),
            expected.isDemo() ? (live() ? friendStory(expected.demo.name) : activeDemo()) : null);
    }

    private void startStoryFromHotkey()
    {
        long life = lifecycle.get();
        long profile = context.profile;
        SwingUtilities.invokeLater(() -> {
            if (active && lifecycle.get() == life && panel != null && context.loggedIn() && context.profile == profile)
                panel.beginDraft(true);
        });
    }

    /** Open the editor on EDT after a shortcut's screenshot finishes, avoiding resize before capture. */
    void showComposer(StoryPanel origin)
    {
        if (active && panel == origin && navigation != null) clientToolbar.openPanel(navigation);
    }

    void viewOwnStory(long profile)
    {
        if (!active) return;
        clientThread.invoke(() -> {
            StoryState.Context snapshot = context;
            if (active && !capturePending() && snapshot.profile == profile && liveCharacter(profile))
                viewer.openOwn(snapshot, localStory(profile));
        });
    }

    private void openFromNativeButton(OwnStoryButton.Hit hit)
    {
        if (!active) return;
        clientThread.invoke(() -> {
            StoryState.Context snapshot = context;
            OwnStoryButtonOverlay nativeOverlay = ownButtonOverlay;
            if (!active || nativeOverlay == null || client.isMenuOpen() || snapshot.profile != hit.profile ||
                !liveCharacter(hit.profile) || localStory(hit.profile) != hit.story) return;
            Rectangle bounds = nativeOverlay.currentBounds();
            if (bounds != null && bounds.equals(hit.bounds)) {
                ownButton.hide();
                viewer.openOwn(snapshot, hit.story);
            }
        });
    }

    static boolean nativeFriendsAction(MenuAction type, int component)
    {
        return (type == MenuAction.CC_OP || type == MenuAction.CC_OP_LOW_PRIORITY) &&
            WidgetUtil.componentToInterface(component) == InterfaceID.FRIENDS;
    }

    // Match an existing native Friends-list action, not generic player/chat menus.
    static boolean isFriendStoryMenu(String option, String target, int component, MenuAction type, String friend)
    {
        return nativeFriendsAction(type,component) &&
            ("Message".equals(option) || "Delete".equals(option)) &&
            !StoryState.nameKey(friend).isEmpty() && StoryState.nameKey(friend).equals(StoryState.nameKey(target));
    }

    private void reportStory(StoryState.Demo item) {
        SwingUtilities.invokeLater(() -> {
            if (!connected() || panel == null || friendStory(item.name) != item) return;
            panel.openReport(item);
            showComposer(panel);
        });
    }

    void submitReport(StoryPanel origin, StoryState.Demo item, StoryPanel.Reason reason) {
        PairLink link = pair;
        ScheduledExecutorService executor = worker;
        if (!connected() || executor == null || link == null || !link.reporting || friendStory(item.name) != item) {
            origin.reportFinished(item, false);
            return;
        }
        try {
            executor.execute(() -> {
                boolean received = false;
                try {
                    if (connected() && pair == link && friendStory(item.name) == item) {
                        link.report(item.name, item.story, reason);
                        received = true;
                    }
                } catch (java.io.IOException | RuntimeException ignored) {
                    // Only a positive server response counts as confirmation.
                }
                boolean confirmed = received;
                SwingUtilities.invokeLater(() -> {
                    if (active && panel == origin && pair == link) origin.reportFinished(item, confirmed);
                });
            });
        } catch (RejectedExecutionException stopped) {
            origin.reportFinished(item, false);
        }
    }

    @Subscribe public void onMenuOpened(MenuOpened event)
    {
        if (!active || viewingStory() || capturePending() || client.getGameState() != GameState.LOGGED_IN) return;
        if (live()) {
            Menu m=client.getMenu();
            if (m==null || m.getMenuEntries()==null) return;
            for (MenuEntry e : m.getMenuEntries()) if (e!=null && "View story".equals(e.getOption())) return;
            for (MenuEntry e : m.getMenuEntries()) if (e!=null) {
                StoryState.Demo item=friendStory(e.getTarget());
                if (item==null || !isFriendStoryMenu(e.getOption(),e.getTarget(),e.getParam1(),e.getType(),item.name)) continue;
                if (pair.reporting)
                    m.createMenuEntry(1).setOption("Report story").setTarget("").setType(MenuAction.RUNELITE)
                        .onClick(clicked -> reportStory(item));
                m.createMenuEntry(1).setOption("View story").setTarget("").setType(MenuAction.RUNELITE)
                    .onClick(clicked -> {
                        if (!capturePending() && liveCharacter(item.profile) && friendStory(item.name)==item)
                            viewer.openDemo(context,item);
                    });
                return;
            }
            return;
        }
        StoryState.Demo story = activeDemo();
        if (story == null) return;
        String rowName = liveRowName(story);
        if (rowName.isBlank()) return;
        Menu menu = client.getMenu();
        if (menu == null) return;
        MenuEntry[] entries = menu.getMenuEntries();
        if (entries == null) return;
        boolean matches = false;
        for (MenuEntry entry : entries) if (entry != null) {
            if ("View story".equals(entry.getOption())) return;
            matches |= isFriendStoryMenu(entry.getOption(), entry.getTarget(),
                entry.getParam1(), entry.getType(), rowName);
        }
        if (!matches || activeDemo() != story) return;
        menu.createMenuEntry(Math.min(1,entries.length))
            .setOption("View story")
            .setTarget("")
            .setType(MenuAction.RUNELITE)
            .onClick(clicked -> {
                StoryState.Context now = context;
                if (active && !capturePending() && liveCharacter(now.profile) && activeDemo() == story)
                    viewer.openDemo(now,story);
            });
    }

    void enableDemo(long profile, String friend)
    {
        StoryState.Context snapshot = context;
        if (!active || snapshot.profile != profile) throw new IllegalStateException("Character changed; select a friend again.");
        stories.setDemo(snapshot, friend, StoryImages.demoImage());
    }

    void showBackendSample(long profile, String friend, java.awt.image.BufferedImage image)
    {
        StoryState.Context snapshot = context;
        if (!active || snapshot.profile != profile || !snapshot.containsFriend(friend))
            throw new IllegalStateException("Select a current friend again.");
        stories.setDemo(snapshot, friend, image);
    }
    void clearDemo() { feed=java.util.Map.of(); stories.clearDemo(); }
    void deleteLocal(long profile) {
        if (active && profile != StoryState.NO_PROFILE && context.profile == profile) stories.delete(profile);
    }

    void invalidateDraft() { generation.incrementAndGet(); pendingCapture.set(-1); }

    private boolean stillValid(long token, long profile)
    {
        return active && generation.get() == token && profile != StoryState.NO_PROFILE && context.profile == profile;
    }
    private boolean liveCharacter(long profile)
    {
        return client.getGameState() == GameState.LOGGED_IN && client.getLocalPlayer() != null && client.getAccountHash() == profile;
    }

    void requestCapture(long profile, StoryPanel origin)
    {
        viewer.dismiss();
        ownButton.hide();
        final long token = generation.incrementAndGet();
        if (!stillValid(token, profile)) { origin.failed("Log in to a character first."); return; }
        ScheduledExecutorService executor = worker;
        if (executor == null) { origin.failed("Plugin is stopping."); return; }
        pendingCapture.set(token);
        try {
            executor.schedule(() -> {
                if (pendingCapture.compareAndSet(token, -1))
                    fail(token, profile, origin, "No game frame arrived. Please try Capture again.");
            }, 8, TimeUnit.SECONDS);
        } catch (RejectedExecutionException ex) {
            pendingCapture.compareAndSet(token, -1);
            origin.failed("Plugin is stopping.");
            return;
        }
        clientThread.invoke(() -> {
            if (!stillValid(token, profile) || pendingCapture.get() != token) return;
            if (!liveCharacter(profile)) {
                pendingCapture.compareAndSet(token, -1);
                fail(token, profile, origin, "Character changed. Capture cancelled.");
                return;
            }
            try {
                if (!frameListenerQueued.compareAndSet(false, true)) {
                    pendingCapture.compareAndSet(token, -1);
                    fail(token, profile, origin, "A previous frame request is still draining; try again after the game redraws.");
                    return;
                }
                drawManager.requestNextFrameListener(image -> {
                    frameListenerQueued.set(false);
                    receiveFrame(token, profile, origin, image);
                });
            } catch (RuntimeException ex) {
                frameListenerQueued.set(false);
                pendingCapture.compareAndSet(token, -1);
                fail(token, profile, origin, "Could not request a game frame.");
            }
        });
    }

    static void maskFriends(BufferedImage frame, Rectangle area, Dimension canvas)
    {
        if (area == null || area.isEmpty()) throw new IllegalArgumentException("Close friends list and retry.");
        Rectangle mask = StoryImages.mapRegion(area, canvas, new Dimension(frame.getWidth(), frame.getHeight()));
        mask.grow(4, 4);
        java.awt.Graphics2D graphics = frame.createGraphics();
        try {
            graphics.setColor(java.awt.Color.BLACK);
            graphics.fillRect(mask.x, mask.y, mask.width, mask.height);
        } finally { graphics.dispose(); }
    }

    static void redactChat(Client client, BufferedImage frame) {
        Dimension canvas = new Dimension(client.getCanvasWidth(), client.getCanvasHeight());
        Widget chat = client.getWidget(InterfaceID.Chatbox.UNIVERSE);
        if (chat == null || chat.isHidden() || client.isMenuOpen())
            throw new IllegalArgumentException("Chat layout unavailable");
        maskFriends(frame, chat.getBounds(), canvas);
        Widget area = client.getWidget(InterfaceID.Chatbox.CHATAREA);
        if (area != null && !area.isHidden()) maskFriends(frame, area.getBounds(), canvas);
        Widget pm = client.getWidget(InterfaceID.PmChat.CONTAINER);
        if (pm != null && !pm.isHidden()) {
            for (int id = InterfaceID.PmChat.PM1; id <= InterfaceID.PmChat.PM5; id++) {
                Widget line = client.getWidget(id);
                if (line == null) throw new IllegalArgumentException("Missing PM line");
                if (line.isHidden() || line.getText() == null || line.getText().isEmpty()) continue;
                Rectangle bounds = line.getBounds();
                if (bounds == null || bounds.isEmpty()) throw new IllegalArgumentException("Missing PM bounds");
                // Long split messages can extend beyond the widget width.
                maskFriends(frame, new Rectangle(0, bounds.y - 4, canvas.width, bounds.height + 8), canvas);
            }
        }
    }

    private void receiveFrame(long token, long profile, StoryPanel origin, Image image)
    {
        if (!pendingCapture.compareAndSet(token, -1)) return;
        if (!stillValid(token, profile) || !liveCharacter(profile)) {
            fail(token, profile, origin, "Character changed; capture cancelled.");
            return;
        }
        try {
            // Copy on the callback thread: the renderer is free to reuse its frame afterward.
            BufferedImage frame = StoryImages.copyFrame(image);
            try {
                redactChat(client, frame);
            } catch (RuntimeException unavailable) {
                fail(token, profile, origin, "Cannot hide chat safely. Close menus, show the chatbox and retry.");
                return;
            }
            Widget list = client.getWidget(InterfaceID.Friends.LIST);
            if (list != null && !list.isHidden()) {
                Widget container = client.getWidget(InterfaceID.Friends.LIST_CONTAINER);
                Rectangle area = container != null && !container.isHidden() ? container.getBounds() : list.getBounds();
                maskFriends(frame, area, new Dimension(client.getCanvasWidth(), client.getCanvasHeight()));
            }
            Rectangle viewport = null;
            try {
                viewport = StoryImages.mapRegion(new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(),
                    client.getViewportWidth(), client.getViewportHeight()),
                    new Dimension(client.getCanvasWidth(), client.getCanvasHeight()),
                    new Dimension(frame.getWidth(), frame.getHeight()));
            } catch (IllegalArgumentException ignored) { /* Full/drag remain available. */ }
            final Rectangle selectedViewport = viewport;
            ScheduledExecutorService executor = worker;
            if (executor == null) return;
            executor.execute(() -> {
                if (!stillValid(token, profile)) return;
                try {
                    StoryImages.Frame result = new StoryImages.Frame(frame, selectedViewport);
                    deliver(token, profile, origin, () -> origin.onCaptured(result));
                } catch (RuntimeException ex) { fail(token, profile, origin, "Unable to prepare screenshot."); }
            });
        } catch (RuntimeException ex) { fail(token, profile, origin, "Cannot capture: " + ex.getMessage()); }
    }

    void saveLocal(long profile, StoryImages.Frame frame, Rectangle selection, String caption, Duration ttl, boolean onlyMe, StoryState.Privacy reviewed, StoryPanel origin)
    {
        PairLink.Snapshot snapshot = seat;
        boolean local = reviewed == StoryState.Privacy.OFF || onlyMe;
        if (!local && paired() && (!connected() || snapshot == null || profile != pairedProfile || snapshot.name.isEmpty())) {
            origin.failed("Connect before posting."); return;
        }
        long token = generation.incrementAndGet();
        if (!stillValid(token, profile)) { origin.failed("Character changed. Nothing saved."); return; }
        ScheduledExecutorService executor = worker;
        if (executor == null) { origin.failed("Plugin is stopping."); return; }
        try {
            executor.execute(() -> {
                if (!stillValid(token, profile)) return;
                try {
                    BufferedImage cropped = StoryImages.cropAndScale(frame.original, selection,
                        StoryImages.MAX_STORY_WIDTH, StoryImages.MAX_STORY_HEIGHT);
                    if (local) {
                        deliver(token, profile, origin, () -> {
                            try { origin.saved(stories.save(profile, cropped, caption, ttl)); }
                            catch (RuntimeException ex) { origin.failed(ex.getMessage()); }
                        });
                        return;
                    }
                    if (paired()) {
                        if (!connected() || !stillValid(token,profile) || snapshot != seat || snapshot.mode != reviewed) {
                            fail(token,profile,origin,"Audience changed. Review before posting again."); return;
                        }
                        try {
                            PairLink.Snapshot audience = onlyMe ? snapshot.ownerOnly() : snapshot;
                            StoryState.Story post = pair.post(audience,cropped,caption,ttl.toHours());
                            if (!stillValid(token,profile)) return;
                            stories.setOwn(profile,post);
                            nextPoll = 0;
                            deliver(token,profile,origin,() -> origin.saved(post));
                        } catch (java.io.IOException ex) {
                            fail(token,profile,origin,"HTTP 429".equals(ex.getMessage()) ? "Upload limit reached. Try again in 15 minutes." : "HTTP 403".equals(ex.getMessage()) ? "Posting restricted or credential rejected." : "Post unconfirmed. Check connection and caption.");
                        }
                        return;
                    }
                    deliver(token, profile, origin, () -> {
                        try { origin.saved(stories.save(profile, cropped, caption, ttl)); }
                        catch (RuntimeException ex) { origin.failed(ex.getMessage()); }
                    });
                } catch (RuntimeException ex) { fail(token, profile, origin, "Unable to prepare selected image."); }
            });
        } catch (RejectedExecutionException ex) { origin.failed("Plugin is stopping."); }
    }

    private void fail(long token, long profile, StoryPanel origin, String reason)
    {
        deliver(token, profile, origin, () -> origin.failed(reason));
    }

    private void deliver(long token, long profile, StoryPanel origin, Runnable action)
    {
        SwingUtilities.invokeLater(() -> {
            if (stillValid(token, profile) && panel == origin) action.run();
        });
    }
}
