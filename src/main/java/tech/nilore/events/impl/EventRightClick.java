package tech.nilore.events.impl;

import tech.nilore.events.api.events.callables.EventCancellable;

/**
 * Fired once at the head of a right-click pass, before any hand is touched.
 *
 * <p>Cancelling it skips the whole {@code startUseItem} replacement, which is how a module can
 * suppress the interact packets of a tick without racing the vanilla call order.</p>
 */
public class EventRightClick extends EventCancellable {
}
