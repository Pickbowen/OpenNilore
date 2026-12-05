package tech.nilore.events.impl;

import tech.nilore.events.api.events.callables.EventCancellable;

/**
 * Fired once per tick at the start of the rotation pass, before rotation requests are collected.
 *
 * <p>Listeners may veto the whole silent rotation for this tick and may push their own request into
 * the same pass. Anything that has to react to "the client is about to aim somewhere" belongs here:
 * a handler bound to the tick head instead runs before targeting exists, and a handler bound to the
 * motion event runs after the packet rotation has already been decided.</p>
 */
public class EventDisableRotation extends EventCancellable {
    private boolean disableRotation;

    public boolean isDisableRotation() {
        return disableRotation;
    }

    public void setDisableRotation(boolean disableRotation) {
        this.disableRotation = disableRotation;
    }
}
