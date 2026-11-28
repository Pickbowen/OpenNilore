package tech.nilore.utils.scaffold;

public final class ScaffoldPacketOrder {
   public static boolean rightClicking;
   public static boolean swap;
   public static boolean blinking = false;

   private ScaffoldPacketOrder() {
   }

   public static void resetAllState() {
      rightClicking = false;
      swap = false;
   }
}
