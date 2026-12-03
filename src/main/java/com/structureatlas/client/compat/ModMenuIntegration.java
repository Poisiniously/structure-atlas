package com.structureatlas.client.compat;

import com.structureatlas.client.ui.StructureAtlasConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return StructureAtlasConfigScreen::new;
    }
}
