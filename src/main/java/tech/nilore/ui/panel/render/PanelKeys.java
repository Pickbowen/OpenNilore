package tech.nilore.ui.panel.render;

import java.util.HashMap;
import java.util.Map;

/** GLFW key code to display name table used by the panel's keybind overlay and module list. */
public final class PanelKeys {
   private static final Map<Integer, String> BINDINGS = new HashMap<>();

   private PanelKeys() {
   }

   public static String nameOf(int keyCode) {
      if (keyCode <= 0) {
         return "None";
      }

      return BINDINGS.getOrDefault(keyCode, "Unknown");
   }

   static {
      BINDINGS.put(32, "Space");
      BINDINGS.put(39, "'");
      BINDINGS.put(44, ",");
      BINDINGS.put(45, "-");
      BINDINGS.put(46, ".");
      BINDINGS.put(47, "/");
      BINDINGS.put(48, "0");
      BINDINGS.put(49, "1");
      BINDINGS.put(50, "2");
      BINDINGS.put(51, "3");
      BINDINGS.put(52, "4");
      BINDINGS.put(53, "5");
      BINDINGS.put(54, "6");
      BINDINGS.put(55, "7");
      BINDINGS.put(56, "8");
      BINDINGS.put(57, "9");
      BINDINGS.put(59, ";");
      BINDINGS.put(61, "=");

      for (int key = 65; key <= 90; key++) {
         BINDINGS.put(key, String.valueOf((char)key));
      }

      BINDINGS.put(91, "[");
      BINDINGS.put(92, "\\");
      BINDINGS.put(93, "]");
      BINDINGS.put(96, "`");
      BINDINGS.put(161, "W1");
      BINDINGS.put(162, "W2");
      BINDINGS.put(256, "Esc");
      BINDINGS.put(257, "Enter");
      BINDINGS.put(258, "Tab");
      BINDINGS.put(259, "Bksp");
      BINDINGS.put(260, "Ins");
      BINDINGS.put(261, "Del");
      BINDINGS.put(262, "Right");
      BINDINGS.put(263, "Left");
      BINDINGS.put(264, "Down");
      BINDINGS.put(265, "Up");
      BINDINGS.put(266, "PgUp");
      BINDINGS.put(267, "PgDn");
      BINDINGS.put(268, "Home");
      BINDINGS.put(269, "End");
      BINDINGS.put(280, "Caps");
      BINDINGS.put(281, "Scroll");
      BINDINGS.put(282, "NumLk");
      BINDINGS.put(283, "PrtSc");
      BINDINGS.put(284, "Pause");

      for (int i = 0; i < 12; i++) {
         BINDINGS.put(290 + i, "F" + (i + 1));
      }

      for (int i = 0; i <= 9; i++) {
         BINDINGS.put(320 + i, "KP " + i);
      }

      BINDINGS.put(330, "KP .");
      BINDINGS.put(331, "KP /");
      BINDINGS.put(332, "KP *");
      BINDINGS.put(333, "KP -");
      BINDINGS.put(334, "KP +");
      BINDINGS.put(335, "KP Enter");
      BINDINGS.put(336, "KP =");
      BINDINGS.put(340, "LShift");
      BINDINGS.put(341, "LCtrl");
      BINDINGS.put(342, "LAlt");
      BINDINGS.put(343, "LSuper");
      BINDINGS.put(344, "RShift");
      BINDINGS.put(345, "RCtrl");
      BINDINGS.put(346, "RAlt");
      BINDINGS.put(347, "RSuper");
      BINDINGS.put(348, "Menu");
   }
}
