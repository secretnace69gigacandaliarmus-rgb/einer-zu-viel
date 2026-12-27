package de.nacedev.einerzuviel;

import com.mojang.logging.LogUtils;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Einer zu viel: psychologischer Horror, der aus den aufgezeichneten Gewohnheiten des Spielers entsteht.
 */
@Mod(EinerZuViel.MODID)
public class EinerZuViel {
    public static final String MODID = "einerzuviel";
    public static final Logger LOGGER = LogUtils.getLogger();

    public EinerZuViel() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModRegistry.register(modBus);
        Net.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.COMMON_SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
