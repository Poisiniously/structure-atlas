package com.structureatlas;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StructureAtlasMod {
    public static final String MOD_ID = "structureatlas";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private StructureAtlasMod() {}

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
