package tech.nilore;

import tech.nilore.commands.CommandManager;
import tech.nilore.configs.ConfigsManager;
import tech.nilore.events.api.EventManager;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventShutdown;
import tech.nilore.files.FileManager;
import tech.nilore.modules.ModuleManager;
import tech.nilore.modules.impl.render.ClickGUIModule;
import tech.nilore.ui.notification.NotificationManager;
import tech.nilore.utils.BedTracker;
import tech.nilore.utils.ChestTracker;
import tech.nilore.utils.EntityWatcher;
import tech.nilore.utils.EventWrapper;
import tech.nilore.utils.LogUtils;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.utils.ServerUtils;
import tech.nilore.utils.TickTimeHelper;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.values.HasValueManager;
import tech.nilore.values.ValueManager;
import java.awt.FontFormatException;
import java.io.IOException;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.neoforged.neoforge.common.NeoForge;

public class Nilore {
   public static final String CLIENT_NAME = "Nilore";
   public static final String CLIENT_DISPLAY_NAME = "Nilore";
   private static Nilore instance;
   private final EventManager eventManager;
   private final EventWrapper eventWrapper;
   private final ValueManager valueManager;
   private final HasValueManager hasValueManager;
   private final RotationManager rotationManager;
   public final ModuleManager moduleManager;
   private final CommandManager commandManager;
   private final FileManager fileManager;
   private final ConfigsManager configsManager;
   private final NotificationManager notificationManager;
   public static float TICK_TIMER = 1.0F;
   public static int skipTicks = 0;
   public static Queue<Runnable> skipTasks = new ConcurrentLinkedQueue<>();

   private Nilore() {
      System.out.println("Nilore Init");
      instance = this;
      this.eventManager = new EventManager();
      try {
         Fonts.loadFonts();
      } catch (IOException var2) {
         throw new RuntimeException(var2);
      } catch (FontFormatException var3) {
         throw new RuntimeException(var3);
      }

      this.eventWrapper = new EventWrapper();
      this.valueManager = new ValueManager();
      this.hasValueManager = new HasValueManager();
      this.moduleManager = new ModuleManager();
      this.rotationManager = new RotationManager();
      this.commandManager = new CommandManager();
      this.fileManager = new FileManager();
      this.notificationManager = new NotificationManager();
      this.fileManager.load();
      this.configsManager = new ConfigsManager();
      this.configsManager.loadSession();
      this.moduleManager.getModule(ClickGUIModule.class).setEnabled(false);
      this.eventManager.register(getInstance());
      this.eventManager.register(this.eventWrapper);
      this.eventManager.register(this.rotationManager);
      this.eventManager.register(new MovementFreezeManager());
      new tech.nilore.utils.MovementUtils().performActionEx();
      this.eventManager.register(new AttackTracker());
      this.eventManager.register(new NetworkUtils());
      this.eventManager.register(new ServerUtils());
      this.eventManager.register(new EntityWatcher());
      this.eventManager.register(BedTracker.INSTANCE);
      this.eventManager.register(ChestTracker.getInstance());
      NeoForge.EVENT_BUS.register(this.eventWrapper);
      tech.nilore.commands.ClientCommands.register();
      // Both startup routes construct this class and neither can rely on mod-loader events
      // (the DLL path never runs NiloreClientSetup), so the world visuals register themselves here.
      tech.nilore.visuals.WorldVisuals.install();
   }

   public static void modRegister() {
      try {
         new Nilore();
      } catch (Exception var1) {
         System.err.println("Failed to load client");
         var1.printStackTrace(System.err);
      }
   }

   @EventTarget
   public void onShutdown(EventShutdown e) {
      this.configsManager.saveAll();
      this.fileManager.save();
      LogUtils.close();
   }

   @EventTarget(4)
   public void onEarlyTick(EventRunTicks e) {
      if (e.getType() == EventType.PRE) {
         TickTimeHelper.update();
         this.configsManager.tick();
      }
   }

   public static Nilore getInstance() {
      return instance;
   }

   public EventManager getEventManager() {
      return this.eventManager;
   }

   public EventWrapper getEventWrapper() {
      return this.eventWrapper;
   }

   public ValueManager getValueManager() {
      return this.valueManager;
   }

   public HasValueManager getHasValueManager() {
      return this.hasValueManager;
   }

   public RotationManager getRotationManager() {
      return this.rotationManager;
   }

   public ModuleManager getModuleManager() {
      return this.moduleManager;
   }

   public CommandManager getCommandManager() {
      return this.commandManager;
   }

   public FileManager getFileManager() {
      return this.fileManager;
   }

   public ConfigsManager getConfigsManager() {
      return this.configsManager;
   }

   public NotificationManager getNotificationManager() {
      return this.notificationManager;
   }
}
