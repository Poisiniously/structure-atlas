package com.structureatlas.client.world;

public record StructureEntry(
    String registryId,
    String displayName,
    String category,
    int x,
    int y,
    int z,
    String symbol,
    int xaeroColorIndex
) {}
