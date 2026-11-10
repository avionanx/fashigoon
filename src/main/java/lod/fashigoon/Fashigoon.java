package lod.fashigoon;

import legend.core.GameEngine;
import legend.core.tags.ListTag;
import legend.core.tags.MapTag;
import legend.core.tags.RegistryIdTag;
import legend.core.tags.Tag;
import legend.game.characters.CharacterData2c;
import legend.game.modding.events.engine.EngineStateChangeEvent;
import legend.game.saves.ReadSaveDataEvent;
import legend.game.saves.WriteSaveDataEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import legend.game.submap.SMap;
import legend.lodmod.LodEngineStateTypes;
import lod.fashigoon.screens.CharacterCustomizationScreen;
import legend.core.AddRegistryEvent;
import legend.core.IoHelper;
import legend.core.platform.input.InputAction;
import legend.core.platform.input.InputActionRegistryEvent;
import legend.core.platform.input.InputKey;
import legend.core.platform.input.ScancodeInputActivation;
import legend.game.EngineState;
import legend.game.characters.CharacterTemplate;
import legend.game.combat.bent.PlayerBattleEntity;
import legend.game.inventory.WhichMenu;
import legend.game.inventory.screens.MenuStack;
import legend.game.modding.coremod.CoreMod;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.battle.CombatantModelLoadedEvent;
import legend.game.modding.events.gamestate.GameLoadedEvent;
import legend.game.modding.events.input.InputReleasedEvent;
import legend.game.modding.events.input.RegisterDefaultInputBindingsEvent;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigRegistryEvent;
import legend.game.scripting.ScriptState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.legendofdragoon.modloader.registries.MutableRegistry;
import org.legendofdragoon.modloader.registries.Registrar;
import org.legendofdragoon.modloader.registries.Registry;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.REGISTRIES;
import static legend.core.GameEngine.RENDERER;
import static legend.core.GameEngine.SCRIPTS;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Graphics.displayHeight_1f8003e4;
import static legend.game.Graphics.displayWidth_1f8003e0;
import static legend.game.Menus.whichMenu_800bdc38;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.combat.bent.BattleEntity27c.FLAG_DRAGOON;

@Mod(id = Fashigoon.MOD_ID, version = "3.0.0")
public class Fashigoon {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Fashigoon.class);
  public static final String MOD_ID = "fashigoon";

  public static final Registrar<ConfigEntry<?>, ConfigRegistryEvent> FASHIGOON_CONFIG_REGISTRAR = new Registrar<>(REGISTRIES.config, MOD_ID);
  public static final Registry<FashionSlot> FASHION_SLOT_REGISTRY = new FashionSlotRegistry();
  public static final Registry<FashionItem> FASHION_ITEM_REGISTRY = new FashionItemRegistry();

  public static final Registrar<InputAction, InputActionRegistryEvent> FASHIGOON_INPUT_REGISTRAR = new Registrar<>(REGISTRIES.inputActions, MOD_ID);
  public static final RegistryDelegate<InputAction> FASHIGOON_INPUT_CUSTOMIZATION_MENU = FASHIGOON_INPUT_REGISTRAR.register("fashigoon_customization_menu", InputAction::editable);

  public static FashigoonSaveData FASHIGOON_SAVE_DATA;
  private final MenuStack menuStack = new MenuStack();
  private final HashMap<Integer, ArrayList<Scene>> scenes = new HashMap<>();

  public Fashigoon() {
    EVENTS.register(this);
  }

  public static RegistryId id(final String entryId) {
    return new RegistryId(MOD_ID, entryId);
  }

  @EventListener
  public void configRegistry(final ConfigRegistryEvent event) {
    FASHIGOON_CONFIG_REGISTRAR.registryEvent(event);
  }

  @EventListener
  public void gameLoadedHandler(final GameLoadedEvent event) {
    FASHIGOON_SAVE_DATA = new FashigoonSaveData();


  }

  @EventListener
  public void gameSaveDataHandler(final WriteSaveDataEvent event) {
    final ListTag fashionData = new ListTag();

    // Removed characters will be dropped from the save
    for(final CharacterData2c character : gameState_800babc8.charData_32c) {
      final MapTag charFashionData = new MapTag();
      //charFashionData.set("type", new RegistryIdTag(character.template));

      final MapTag slots = new MapTag();

      final CharacterFashionData characterFashionData = FASHIGOON_SAVE_DATA.getCharacterFashionData(character);
      characterFashionData.slots.forEach((slot, item) -> {
        slots.set(slot.toString(), new RegistryIdTag(item));
      });

      charFashionData.set("slots", slots);
      fashionData.add(charFashionData);
    }

    event.add(new RegistryId(MOD_ID + ':' + MOD_ID), fashionData);
  }

  @EventListener
  public void gameLoadDataHandler(final ReadSaveDataEvent event) {
    final FashigoonSaveData saveData = new FashigoonSaveData();

    //fix this later
    final Tag rawData = event.get(new RegistryId(MOD_ID + ':' + MOD_ID));
    if(rawData == null) {
      LOGGER.info("Fashigoon save data not found.");
      return;
    }

    final ListTag fashigoonData = rawData.asList();

    for(int tagIndex = 0; tagIndex < fashigoonData.size(); tagIndex++) {
      final CharacterFashionData characterFashionData = new CharacterFashionData();
      characterFashionData.characterData2c = gameState_800babc8.charData_32c.get(tagIndex);
      characterFashionData.slots = new HashMap<>();

      final MapTag characterFashionDataTag = fashigoonData.get(tagIndex).asMap();
      final MapTag characterSlotsTag = characterFashionDataTag.get("slots").asMap();
      for(final RegistryId slotId : FASHION_SLOT_REGISTRY) {
        RegistryId itemId = characterSlotsTag.get(slotId.toString()).asRegistryId().get();

        // If a collection or entry was removed, unequip it when loading the game
        if(itemId != null && !FASHION_ITEM_REGISTRY.getEntry(itemId).isValid()) {
          LOGGER.warn("Failed to find fashion item %s on %s, unequipping.", itemId, slotId);
          itemId = null;
        }
        characterFashionData.slots.put(slotId, itemId);
      }

      saveData.addCharacterFashionData(characterFashionData);
    }

    FASHIGOON_SAVE_DATA = saveData;
  }

  @EventListener
  public void combatantModelLoadedHandler(final CombatantModelLoadedEvent event) {
    if(event.combatant.charSlot_19c == -1) return;

    final PlayerBattleEntity player = SCRIPTS.getObject(6 + event.combatant.charSlot_19c, PlayerBattleEntity.class);
    final ScriptState state = SCRIPTS.getState(6 + event.combatant.charSlot_19c);
    final int stateIndex = 6 + event.combatant.charSlot_19c;
    final CharacterTemplate template = player.character.template;
    final boolean isDragoon = (state.getStor(0x7) & FLAG_DRAGOON) != 0;

    //TODO nuke this and canRender
    if(isDragoon) {
      if(this.scenes.containsKey(event.combatant.charSlot_19c))
        this.scenes.get(event.combatant.charSlot_19c).forEach(Scene::hide);
      else
        this.scenes.put(event.combatant.charSlot_19c, new ArrayList<>());
      return;
    } else {
      if(this.scenes.containsKey(event.combatant.charSlot_19c))
        this.scenes.get(event.combatant.charSlot_19c).forEach(Scene::show);
      else
        this.scenes.put(event.combatant.charSlot_19c, new ArrayList<>());
    }

    final CharacterFashionData charData = FASHIGOON_SAVE_DATA.getCharacterFashionData(player.character);
    final AssetLoader loader = new AssetLoader();
    if(charData != null) {
      for(final RegistryId slot : FASHION_SLOT_REGISTRY) {
        final RegistryId item = charData.slots.get(slot);

        if(item != null) {
          final String[] keys = item.entryId().split("_", 2);
          final Path assetPath = Path.of(
            "mods", "fashigoon", "collections", keys[0], keys[1] + ".glb"
          ).toAbsolutePath();
          final Scene scene = loader.loadScene(assetPath);
          player.model_148.partInvisible_f4 |= scene.getReplacementFlags();
          scene.setParent(event.model, stateIndex);
          this.scenes.get(event.combatant.charSlot_19c).add(scene);
          //this.scenes.put(event.combatant.charSlot_19c, scene);
        }
      }
    }
  }

  @EventListener
  public void registerFashionItemEventHandler(final RegisterFashionItemEvent event) {
    LOGGER.info("Registering collections");
    final Path base = Path.of("mods", "fashigoon", "collections").toAbsolutePath();
    final File[] collections = base.toFile().listFiles();
    for(final File collectionRoot : Objects.requireNonNull(collections)) {
      final String collectionName = collectionRoot.getName();

      if(!collectionRoot.isDirectory()) {
        LOGGER.info("Found invalid collection: %s, skipping" , collectionName);
        continue;
      }
      LOGGER.info("Found collection: %s" , collectionName);

      final Path csvPath = collectionRoot.toPath().resolve("config.csv");

      GameEngine.loadLangOverrides(collectionRoot.toPath());

      try {
        final List<String[]> lines = IoHelper.loadCsvFile(csvPath);
        for(final String[] line : lines) {
          final String[] entries = Arrays
            .stream(line, 2, line.length)
            // .filter(entry -> REGISTRIES.characterTemplates.getEntry(entry).isValid())
            .toArray(String[]::new);
          final ArrayList<CharacterTemplate> characterTemplates = new ArrayList<CharacterTemplate>();
          for(final String entry : entries) {
            if(REGISTRIES.characterTemplates.getEntry(entry).isValid()) {
              characterTemplates.add(REGISTRIES.characterTemplates.getEntry(entry).get());
            }
          }

          event.register(new RegistryId(MOD_ID, "%s_%s".formatted(collectionName, line[0])), new FashionItem(FashionSlotType.get(line[1]), characterTemplates));
        }
      } catch(final Exception e) {
        throw new RuntimeException(e);
      }
    }
  }

  @EventListener
  public void registerFashionSlotEventHandler(final RegisterFashionSlotEvent event) {
    FashigoonSlots.register(event);
  }

  @EventListener
  public void registerRegistries(final AddRegistryEvent event) {
    event.addRegistry(FASHION_SLOT_REGISTRY, RegisterFashionSlotEvent::new);
    event.addRegistry(FASHION_ITEM_REGISTRY, RegisterFashionItemEvent::new);
  }

  @EventListener
  public void inputReleasedHandler(final InputReleasedEvent event) {
    if(whichMenu_800bdc38 != WhichMenu.NONE_0) return;

    if(event.action == FASHIGOON_INPUT_CUSTOMIZATION_MENU.get() && !SCRIPTS.isPaused() && !gameState_800babc8.indicatorsDisabled_4e3 && currentEngineState_8004dd04 instanceof SMap) {
      SCRIPTS.pause();
      gameState_800babc8.indicatorsDisabled_4e3 = true;
      this.menuStack.pushScreen(new CharacterCustomizationScreen());
    }
  }

  @EventListener
  public void registerInputActions(final InputActionRegistryEvent event) {
    FASHIGOON_INPUT_REGISTRAR.registryEvent(event);
  }

  @EventListener
  public void registerInput(final RegisterDefaultInputBindingsEvent event) {
    event.add(FASHIGOON_INPUT_CUSTOMIZATION_MENU.get(), new ScancodeInputActivation(InputKey.P));
  }

  @EventListener
  public void renderLoop(final RenderEvent event) {
    this.menuStack.render();
  }

  @EventListener
  public void onScriptLifecycle(final ScriptLifecycleEvent event) {
    final Iterator<ArrayList<Scene>> characterScenes = this.scenes.values().iterator();
    while(characterScenes.hasNext()) {
      final Iterator<Scene> scenes = characterScenes.next().iterator();
      while(scenes.hasNext()) {
        final Scene scene = scenes.next();
        if(scene.getScriptStateIndex() == event.scriptIndex) {
          if(event.getLifecycle() == ScriptLifecycleEvent.Lifecycle.POST_RENDER_CALLBACK) {
            scene.render();
          } else if(event.getLifecycle() == ScriptLifecycleEvent.Lifecycle.PRE_DEALLOCATE) {
            scene.unload();
            scenes.remove();
            if(!scenes.hasNext()) {
              characterScenes.remove();
            }
          }
        }
      }
    }
  }

  public static String getTranslationKey(final String... args) {
    return MOD_ID + '.' + String.join(".", args);
  }
}
