package com.gearprint;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class GearprintLauncher {
    public static void main(String[] args) throws Exception {
        ExternalPluginManager.loadBuiltin(GearprintPlugin.class);
        RuneLite.main(args);
    }
}
