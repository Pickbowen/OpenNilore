package tech.nilore.utils.rotation;

/**
 * How the silent rotation interacts with movement input.
 *
 * <p>{@code Off} never touches the input, {@code Strict} remaps the input onto the aimed yaw (the
 * player walks where the crosshair points), and {@code Silent} keeps the input in the player's own
 * frame so the movement on the server matches the unrotated keys.</p>
 */
public enum MoveFixMode {
   Off,
   Silent,
   Strict;

   public static MoveFixMode getMoveFixMode(String text) {
      return Enum.valueOf(MoveFixMode.class, text);
   }
}
