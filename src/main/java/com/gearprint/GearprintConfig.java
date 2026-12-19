package com.gearprint;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup("gearprint")
public interface GearprintConfig extends Config {
    @ConfigItem(keyName="minimumDropValue",name="Minimum drop value (GP)",
            description="Save Biggest Drops at or above this value per drop stack. Examples: 1000000, 1m, 1b. Changes apply to future loot only.")
    default String minimumDropValue(){return "1,000,000";}
    @ConfigSection(name="Personal milestones",description="Set lifetime targets for each item. Zero disables a target.",position=1,closedByDefault=true)
    String goalsSection="goals";
    @ConfigSection(name="Visible statistics",description="Hide sections without deleting or stopping tracking.",position=2,closedByDefault=true)
    String displaySection="display";
    @ConfigItem(keyName="goalHours",name="Time equipped (hours)",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=1)
    default String goalHours(){return "100";}
    @ConfigItem(keyName="goalDamage",name="Damage dealt",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=2)
    default String goalDamage(){return "1,000,000";}
    @ConfigItem(keyName="goalTaken",name="Damage taken",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=3)
    default String goalTaken(){return "500,000";}
    @ConfigItem(keyName="goalBosses",name="Boss kills",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=4)
    default String goalBosses(){return "1,000";}
    @ConfigItem(keyName="goalLoot",name="Loot value (GP)",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=5)
    default String goalLoot(){return "100,000,000";}
    @ConfigItem(keyName="goalCost",name="Supply cost (GP)",description="Target per item. 0 disables; k, m and b accepted.",section=goalsSection,position=6)
    default String goalCost(){return "10,000,000";}
    @ConfigItem(keyName="customSupplyGoals",name="Custom supply goals",description="Separate goals with semicolons. Example: Shark=500;Prayer potion (doses)=1000",section=goalsSection,position=10)
    default String customSupplyGoals(){return "Shark=500;Prayer potion=1,000";}
    @ConfigItem(keyName="notifyGoals",name="Milestone notifications",description="Notify when a target is newly reached while tracking.",section=goalsSection,position=11)
    default boolean notifyGoals(){return false;}
    @ConfigItem(keyName="showHistory",name="Equipment history",description="Show this section in Gearprint.",section=displaySection,position=0)
    default boolean showHistory(){return true;}
    @ConfigItem(keyName="showCombat",name="Combat statistics",description="Show this section in Gearprint.",section=displaySection,position=1)
    default boolean showCombat(){return true;}
    @ConfigItem(keyName="showBosses",name="Boss statistics",description="Show this section in Gearprint.",section=displaySection,position=2)
    default boolean showBosses(){return true;}
    @ConfigItem(keyName="showLoot",name="Loot & biggest drops",description="Show this section in Gearprint.",section=displaySection,position=3)
    default boolean showLoot(){return true;}
    @ConfigItem(keyName="showSupplies",name="Supplies consumed",description="Show this section in Gearprint.",section=displaySection,position=4)
    default boolean showSupplies(){return true;}
    @ConfigItem(keyName="showProfit",name="Profit analysis",description="Show this section in Gearprint.",section=displaySection,position=5)
    default boolean showProfit(){return true;}
    @ConfigItem(keyName="showGoals",name="Personal milestones",description="Show this section in Gearprint.",section=displaySection,position=6)
    default boolean showGoals(){return true;}
    @ConfigItem(keyName="showCollections",name="Collection log",description="Show this section in Gearprint.",section=displaySection,position=7)
    default boolean showCollections(){return true;}
    @ConfigItem(keyName="showNotes",name="Personal notes",description="Show this section in Gearprint.",section=displaySection,position=8)
    default boolean showNotes(){return true;}
    @ConfigItem(keyName="showManage",name="Manage item history",description="Show this section in Gearprint.",section=displaySection,position=9)
    default boolean showManage(){return true;}
}