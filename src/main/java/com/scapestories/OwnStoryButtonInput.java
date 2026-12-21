package com.scapestories;

import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import net.runelite.client.input.MouseAdapter;

/** Normal-priority listener, after RuneLite's stretched-mode coordinate translation.
 * Consume only a direct left click on a recent rendered button; never synthesize input. */
final class OwnStoryButtonInput extends MouseAdapter
{
    private final OwnStoryButton button;
    private final Consumer<OwnStoryButton.Hit> open;
    private boolean pressed, released;

    OwnStoryButtonInput(OwnStoryButton button, Consumer<OwnStoryButton.Hit> open)
    {
        this.button = button; this.open = open;
    }

    @Override public MouseEvent mousePressed(MouseEvent event)
    {
        pressed = false; released = false;
        OwnStoryButton.Hit hit = button.hit();
        if (!event.isConsumed() && event.getButton() == MouseEvent.BUTTON1 &&
            hit != null && hit.matches(event.getX(),event.getY(),System.nanoTime())) {
            pressed = true;
            event.consume();
            open.accept(hit); // client-thread revalidation before opening
        }
        return event;
    }
    @Override public MouseEvent mouseDragged(MouseEvent event)
    {
        if (pressed) event.consume();
        return event;
    }
    @Override public MouseEvent mouseReleased(MouseEvent event)
    {
        if (pressed && event.getButton() == MouseEvent.BUTTON1) {
            pressed = false; released = true; event.consume();
        }
        return event;
    }
    @Override public MouseEvent mouseClicked(MouseEvent event)
    {
        if (released && event.getButton() == MouseEvent.BUTTON1) {
            released = false; event.consume();
        }
        return event;
    }
}
