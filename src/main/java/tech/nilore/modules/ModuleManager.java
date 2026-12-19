package tech.nilore.modules;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventKey;
import tech.nilore.events.impl.EventMouseClick;
import tech.nilore.exceptions.NoSuchModuleException;
import tech.nilore.modules.impl.combat.AntiBots;
import tech.nilore.modules.impl.combat.AttackCrystal;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.AimAssist;
import tech.nilore.modules.impl.combat.TriggerBot;
import tech.nilore.modules.impl.combat.AutoHeal;
import tech.nilore.modules.impl.combat.AutoThrow;
import tech.nilore.modules.impl.combat.AutoClicker;
import tech.nilore.modules.impl.combat.Criticals;
import tech.nilore.modules.impl.combat.GhostHand;
import tech.nilore.modules.impl.misc.*;
import tech.nilore.modules.impl.combat.Velocity;
import tech.nilore.modules.impl.move.*;
import tech.nilore.modules.impl.render.Animations;
import tech.nilore.modules.impl.render.AntiBlindness;
import tech.nilore.modules.impl.render.AntiNausea;
import tech.nilore.modules.impl.render.Atmosphere;
import tech.nilore.modules.impl.render.ChestESP;
import tech.nilore.modules.impl.render.ClickGUIModule;
import tech.nilore.modules.impl.render.Compass;
import tech.nilore.modules.impl.render.EffectDisplay;
import tech.nilore.modules.impl.render.FullBright;
import tech.nilore.modules.impl.render.Glow;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.Hotbar;
import tech.nilore.modules.impl.render.ItemTags;
import tech.nilore.modules.impl.render.MotionBlur;
import tech.nilore.modules.impl.render.NameProtect;
import tech.nilore.modules.impl.render.NameTags;
import tech.nilore.modules.impl.render.NoHurtCam;
import tech.nilore.modules.impl.render.NoRender;
import tech.nilore.modules.impl.render.PostProcess;
import tech.nilore.modules.impl.render.Projectile;
import tech.nilore.modules.impl.render.Scoreboard;
import tech.nilore.modules.impl.render.ScoreboardSpoof;
import tech.nilore.modules.impl.render.TargetHud;
import tech.nilore.modules.impl.render.TimeChanger;
import tech.nilore.modules.impl.render.ViewClip;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.modules.impl.render.WeaponModel;
import tech.nilore.modules.impl.render.visuals.Aurora;
import tech.nilore.modules.impl.render.visuals.EntityLightsModule;
import tech.nilore.modules.impl.render.visuals.EntityTrails;
import tech.nilore.modules.impl.render.visuals.HandOrbits;
import tech.nilore.modules.impl.render.visuals.Motes;
import tech.nilore.modules.impl.render.visuals.RealisticRain;
import tech.nilore.modules.impl.render.visuals.WetGround;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ModuleManager {
   private static final Logger log = LogManager.getLogger(ModuleManager.class);
   private final List<Module> modules = new ArrayList<>();
   private final Map<Class<? extends Module>, Module> classMap = new HashMap<>();
   private final Map<String, Module> nameMap = new HashMap<>();

   public ModuleManager() {
      try {
         this.initModules();
         this.modules.sort((o1, o2) -> o1.getName().compareToIgnoreCase(o2.getName()));
      } catch (Exception var2) {
         log.error("Failed to initialize modules", var2);
         throw new RuntimeException(var2);
      }

      Nilore.getInstance().getEventManager().register(this);
   }

   private void initModules() {
      this.registerModule(
         new Aura(),
         new TriggerBot(),
         new AimAssist(),
         new AutoHeal(),
         new Criticals(),
         new AutoThrow(),
         new MidPearl(),
         new Animations(),
         new Atmosphere(),
         new WetGround(),
         new EntityLightsModule(),
         new Motes(),
         new EntityTrails(),
         new HandOrbits(),
         new RealisticRain(),
         new Aurora(),
         new PearlPrediction(),
         new GhostHand(),
         new HUD(),
         new Velocity(),
         new NameTags(),
         new ChestStealer(),
         new InventoryCleaner(),
         new Nuker(),
         new Scaffold(),
         new AntiBots(),
         new Sprint(),
         new NoPush(),
         new ChestESP(),
         new ClickGUIModule(),
         new Teams(),
         new Glow(),
         new ItemTracker(),
         new AutoMLG(),
         new ClientFriend(),
         new NoJumpDelay(),
         new FastPlace(),
         new AntiFireball(),
         new Stuck(),
         new ScoreboardSpoof(),
         new AutoTools(),
         new ViewClip(),
         new Disabler(),
         new Projectile(),
         new TimeChanger(),
         new FullBright(),
         new NameProtect(),
         new NoHurtCam(),
         new AutoClicker(),
         new AntiBlindness(),
         new AntiNausea(),
         new Scoreboard(),
         new Compass(),
         new KillSay(),
         new PostProcess(),
         new AttackCrystal(),
         new EffectDisplay(),
         new NoRender(),
         new ItemTags(),
         new SafeWalk(),
         new MotionBlur(),
         new Spammer(),
         new Helper(),
         new NoFall(),
         new TargetHud(),
         new Watermark(),
         new Hotbar(),
         new WeaponModel()
      );
   }

   private void registerModule(Module... modules) {
      for (Module module : modules) {
         this.registerModule(module);
      }
   }

   private void registerModule(Module module) {
      module.initModule();
      this.modules.add(module);
      this.classMap.put((Class<? extends Module>)module.getClass(), module);
      this.nameMap.put(module.getName().toLowerCase(), module);
   }

   public List<Module> getModulesByCategory(Category category) {
      List<Module> modules = new ArrayList<>();

      for (Module module : this.modules) {
         if (module.getCategory() == category && !module.isHidden()) {
            modules.add(module);
         }
      }

      return modules;
   }

   public Module getModule(Class<? extends Module> clazz) {
      Module module = this.classMap.get(clazz);
      if (module == null) {
         throw new NoSuchModuleException();
      } else {
         return module;
      }
   }

   public Module getModule(String name) {
      Module module = this.nameMap.get(name.toLowerCase());
      if (module == null) {
         throw new NoSuchModuleException();
      } else {
         return module;
      }
   }

   @EventTarget
   public void onKey(EventKey e) {
      if (e.isState() && Minecraft.getInstance().screen == null) {
         for (Module module : this.modules) {
            if (module.getKey() == e.getKey()) {
               module.toggle();
            }
         }
      }
   }

   @EventTarget
   public void onKey(EventMouseClick e) {
      if (!e.isState() && (e.getKey() == 3 || e.getKey() == 4)) {
         for (Module module : this.modules) {
            if (module.getKey() == -e.getKey()) {
               module.toggle();
            }
         }
      }
   }

   public List<Module> getModules() {
      return this.modules;
   }
}
