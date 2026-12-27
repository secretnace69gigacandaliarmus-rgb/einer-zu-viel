package de.nacedev.einerzuviel.registry;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Alle registrierten Inhalte: eine Gestalt und die eigenen Geraeusche. */
public final class ModRegistry {
    private ModRegistry() {}

    private static final String MODID = EinerZuViel.MODID;

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);

    public static final RegistryObject<EntityType<PresenceEntity>> PRESENCE = ENTITIES.register("gestalt",
            () -> EntityType.Builder.<PresenceEntity>of(PresenceEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .build(MODID + ":gestalt"));

    public static final RegistryObject<SoundEvent> WHISPER = sound("fluestern");
    public static final RegistryObject<SoundEvent> VOICE = sound("stimme");
    public static final RegistryObject<SoundEvent> BREATH = sound("atem");
    public static final RegistryObject<SoundEvent> KNOCK = sound("klopfen");
    public static final RegistryObject<SoundEvent> SCRATCH = sound("kratzen");
    public static final RegistryObject<SoundEvent> CREAK = sound("knarren");
    public static final RegistryObject<SoundEvent> RUSTLE = sound("rascheln");
    public static final RegistryObject<SoundEvent> PRESSURE = sound("druck");
    public static final RegistryObject<SoundEvent> BLACKOUT = sound("aussetzer");

    /** Bloecke, die nicht vom Spieler stammen. Nur darin darf gegraben werden. */
    public static final TagKey<Block> NATURAL = TagKey.create(Registries.BLOCK, EinerZuViel.id("natuerlich"));
    /** Bloecke, die beim Nachbauen des Zimmers kopiert werden duerfen (nichts Wertvolles). */
    public static final TagKey<Block> COPYABLE = TagKey.create(Registries.BLOCK, EinerZuViel.id("kopierbar"));

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(EinerZuViel.id(name)));
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }
}
