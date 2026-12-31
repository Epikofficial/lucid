// All Rights Reserved © Epik 2026
package dev.epik;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Lucid implements ModInitializer {
    public static final String MOD_ID = "lucid";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Lucid initialized");
    }
}
