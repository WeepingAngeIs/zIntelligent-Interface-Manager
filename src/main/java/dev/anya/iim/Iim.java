package dev.anya.iim;

import com.mojang.logging.LogUtils;
import dev.anya.iim.network.IimNetwork;
import dev.anya.iim.server.ServerCatalog;
import dev.anya.iim.guide.GuideNetwork;
import dev.anya.iim.guide.IimGuideConfig;
import dev.anya.iim.guide.ItemGuideService;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(Iim.MOD_ID)
public final class Iim {
    public static final String MOD_ID = "iim";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Iim(IEventBus modBus, ModContainer container) {
        modBus.addListener(IimNetwork::register);
        modBus.addListener(GuideNetwork::register);
        container.registerConfig(ModConfig.Type.SERVER, IimGuideConfig.SPEC);
        ServerCatalog.register();
        ItemGuideService.register();
    }
}
