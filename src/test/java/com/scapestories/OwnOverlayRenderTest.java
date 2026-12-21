package com.scapestories;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;
import static org.junit.Assert.*;

public class OwnOverlayRenderTest {
    private static Widget widget(Rectangle bounds) {
        return (Widget)Proxy.newProxyInstance(Widget.class.getClassLoader(), new Class[]{Widget.class},
            (p,m,args)-> {
                if (m.getName().equals("getBounds")) return bounds;
                if (m.getName().equals("isHidden")) return false;
                return null;
            });
    }
    @Test public void renderAndRemoveOwnStory() throws Exception {
        Widget list=widget(new Rectangle(550,240,165,185));
        Widget ignore=widget(new Rectangle(714,207,16,16));
        Client client=(Client)Proxy.newProxyInstance(Client.class.getClassLoader(),new Class[]{Client.class},
            (p,m,args)->{
                switch (m.getName()) {
                    case "getWidget":
                        int id=(int)args[0];
                        if(id==InterfaceID.Friends.LIST) return list;
                        return id==InterfaceID.Friends.IGNORE ? ignore : null;
                    case "getGameState": return GameState.LOGGED_IN;
                    case "getCanvasWidth": return 765;
                    case "getCanvasHeight": return 503;
                    case "getWorld": return 403;
                    case "isMenuOpen": return false;
                    default: return null;
                }
            });
        StoryState state=new StoryState(Clock.systemUTC());
        ScapeStoriesPlugin plugin=new ScapeStoriesPlugin(state);
        Field f=ScapeStoriesPlugin.class.getDeclaredField("context");
        f.setAccessible(true);
        f.set(plugin,new StoryState.Context(11,StoryState.Privacy.ON,List.of()));
        OwnStoryButton button=new OwnStoryButton();
        OwnStoryButtonOverlay overlay=new OwnStoryButtonOverlay(plugin,client,button,StoryImages.icon());
        BufferedImage frame=new BufferedImage(765,503,BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g=frame.createGraphics();
        try {
            overlay.render(g);
            assertNull(button.hit());
            state.save(11,StoryImages.icon(),"",Duration.ofHours(1));
            overlay.render(g);
            assertNotNull(button.hit());
            assertEquals(button.hit().bounds,overlay.currentBounds());
            assertNotEquals(0,frame.getRGB(560,215));
            state.delete(11);
            overlay.render(g);
            assertNull(button.hit());
        } finally { g.dispose(); }
    }
}
