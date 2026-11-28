package tech.nilore.modules;

import tech.nilore.Nilore;
import tech.nilore.modules.impl.render.ClickGUIModule;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.ui.notification.Notification;
import tech.nilore.ui.notification.NotificationLevel;
import tech.nilore.utils.SmoothAnimationTimer;
import tech.nilore.values.HasValue;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

public class Module extends HasValue {
   protected static final Minecraft mc = Minecraft.getInstance();
   public static boolean update = true;
   private final SmoothAnimationTimer animation = new SmoothAnimationTimer(100.0F);
   private String name;
   private String prettyName;
   private String description;
   private String suffix;
   private Category category;
   private boolean enabled;
   private boolean hidden;
   private int minPermission = 0;
   private int key;

   public Module(String name, String description, Category category) {
      this.name = name;
      this.description = description;
      this.category = category;
      super.setName(name);
      this.setPrettyName();
   }

   public void setSuffix(String suffix) {
      if (suffix == null) {
         this.suffix = null;
         update = true;
      } else if (!suffix.equals(this.suffix)) {
         this.suffix = suffix;
         update = true;
      }
   }

   private void setPrettyName() {
      StringBuilder builder = new StringBuilder();
      char[] chars = this.name.toCharArray();

      for (int i = 0; i < chars.length - 1; i++) {
         if (Character.isLowerCase(chars[i]) && Character.isUpperCase(chars[i + 1])) {
            builder.append(chars[i]).append(" ");
         } else {
            builder.append(chars[i]);
         }
      }

      builder.append(chars[chars.length - 1]);
      this.prettyName = builder.toString();
   }

   protected void initModule() {
      if (this.getClass().isAnnotationPresent(ModuleInfo.class)) {
         ModuleInfo moduleInfo = this.getClass().getAnnotation(ModuleInfo.class);
         this.name = moduleInfo.name();
         this.description = moduleInfo.description();
         this.category = moduleInfo.category();
         this.hidden = moduleInfo.hidden();
         super.setName(this.name);
         this.setPrettyName();
         Nilore.getInstance().getHasValueManager().registerHasValue(this);
      }
   }

   public boolean isHidden() {
      return this.hidden;
   }

   public void onEnable() {
   }

   public void onDisable() {
   }

   public void setEnabled(boolean enabled) {
      try {
         Nilore nilore = Nilore.getInstance();
         if (enabled) {
            this.enabled = true;
            nilore.getEventManager().register(this);
            this.onEnable();
            if (!(this instanceof ClickGUIModule)) {
               HUD module = (HUD)Nilore.getInstance().getModuleManager().getModule(HUD.class);
               if (module.moduleToggleSound.getCurrentValue()) {
                  mc.player.playSound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.5F, 1.3F);
               }

               Notification notification = new Notification(NotificationLevel.SUCCESS, this.name + " Enabled!", 3000L);
               nilore.getNotificationManager().addNotification(notification);
            }
         } else {
            this.enabled = false;
            nilore.getEventManager().unregister(this);
            this.onDisable();
            if (!(this instanceof ClickGUIModule)) {
               HUD module = (HUD)Nilore.getInstance().getModuleManager().getModule(HUD.class);
               if (module.moduleToggleSound.getCurrentValue()) {
                  mc.player.playSound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, 0.5F, 0.8F);
               }

               Notification notification = new Notification(NotificationLevel.ERROR, this.name + " Disabled!", 3000L);
               nilore.getNotificationManager().addNotification(notification);
            }
         }
      } catch (Exception var5) {
      }
   }

   public void toggle() {
      this.setEnabled(!this.enabled);
   }

   public SmoothAnimationTimer getAnimation() {
      return this.animation;
   }

   @Override
   public String getName() {
      return this.name;
   }

   public String getPrettyName() {
      return this.prettyName;
   }

   public String getDescription() {
      return this.description;
   }

   public String getSuffix() {
      return this.suffix;
   }

   public Category getCategory() {
      return this.category;
   }

   public boolean isEnabled() {
      return this.enabled;
   }

   public int getMinPermission() {
      return this.minPermission;
   }

   public int getKey() {
      return this.key;
   }

   public Module() {
   }

   public void setMinPermission(int minPermission) {
      this.minPermission = minPermission;
   }

   public void setKey(int key) {
      this.key = key;
   }
}
