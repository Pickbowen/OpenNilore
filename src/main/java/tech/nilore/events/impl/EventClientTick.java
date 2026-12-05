package tech.nilore.events.impl;

import tech.nilore.events.api.events.callables.EventCancellable;

/**
 * Fired once per client tick right before {@code Minecraft.handleKeybinds()}.
 *
 * <p>This is the only point where {@code gameRenderer.pick()} has already refreshed {@code hitResult}
 * for the tick while the local player has not moved yet. Attacking from here sends the interact packet
 * with the same position and look direction the server has when it resolves the hit, which is what
 * keeps reach and rotation checks quiet. Attacking from {@code Minecraft.tick} HEAD instead reuses the
 * previous tick's crosshair target and the previous tick's position delta.</p>
 */
public class EventClientTick extends EventCancellable {
}
