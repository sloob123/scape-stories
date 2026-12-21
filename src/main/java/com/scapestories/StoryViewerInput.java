package com.scapestories;

import java.awt.event.MouseEvent;
import net.runelite.client.input.MouseAdapter;

/** Consume only the deliberate canvas click dismissing the enlarged image.
 * Never synthesize input and never intercept ordinary gameplay when closed.
 */
final class StoryViewerInput extends MouseAdapter
{
    private final StoryViewer viewer;
    private int pressed = MouseEvent.NOBUTTON;
    private int released = MouseEvent.NOBUTTON;

    StoryViewerInput(StoryViewer viewer) { this.viewer = viewer; }

    @Override public MouseEvent mousePressed(MouseEvent event)
    {
        released = MouseEvent.NOBUTTON;
        if (event.getButton() != MouseEvent.NOBUTTON && viewer.dismiss()) {
            pressed = event.getButton();
            event.consume();
        } else if (pressed == event.getButton()) {
            // A new press is a fresh gesture even if AWT never sent the prior release.
            pressed = MouseEvent.NOBUTTON;
        }
        return event;
    }

    @Override public MouseEvent mouseDragged(MouseEvent event)
    {
        if (pressed != MouseEvent.NOBUTTON) event.consume();
        return event;
    }

    @Override public MouseEvent mouseReleased(MouseEvent event)
    {
        if (pressed != MouseEvent.NOBUTTON && pressed == event.getButton()) {
            released = pressed;
            pressed = MouseEvent.NOBUTTON;
            event.consume();
        }
        return event;
    }

    @Override public MouseEvent mouseClicked(MouseEvent event)
    {
        if (released != MouseEvent.NOBUTTON && released == event.getButton()) {
            released = MouseEvent.NOBUTTON;
            event.consume();
        }
        return event;
    }
}
