package com.structureatlas;

import com.structureatlas.client.StructureAtlasClient;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(StructureAtlasMod.MOD_ID)
public final class StructureAtlasMod {
    public static final String MOD_ID = "structureatlas";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public StructureAtlasMod() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            StructureAtlasClient.init();
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
