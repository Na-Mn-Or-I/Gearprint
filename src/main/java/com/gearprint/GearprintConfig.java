package com.gearprint;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("gearprint")
public interface GearprintConfig extends Config {
    @ConfigItem(keyName="minimumDropValue",name="Minimum drop value (GP)",
        description="Save Biggest Drops at or above this value per drop stack. Examples: 1000000, 1m, 1b. Changes apply to future loot only.")
    default String minimumDropValue(){return "1,000,000";}
}
