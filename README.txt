GEARPRINT — 0.1.0 DEVELOPMENT PREVIEW

1. Extract the entire ZIP to a new folder.
2. Double-click Setup-Gearprint.cmd inside the Gearprint folder. It copies only the Gradle
   wrapper from the official example-plugin project you already cloned, into this folder.
   If asked, paste the location of that original example-plugin folder.
3. In IntelliJ, choose File > Open and select this Gearprint folder (not the example project).
4. Trust this project only if you are happy to run its source. No Defender exclusions are required.
5. Let Gradle sync. If asked for the JDK, select your installed Eclipse Temurin 21.
6. Open build.gradle; search for tasks.register('run' and click the green triangle next to it.
   Alternative: use the Gradle tool window > Tasks > other > run.
7. The RuneLite development client should open. Enable Gearprint in its plugin list if needed.
   Click the gold Gearprint sidebar icon and log in. Equip and unequip some gear to test.
   Jagex Accounts may need RuneLite's official dev-login instructions:
   https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts

Implemented: equipment item records (each game item ID), approximate equipped time
based on observed game ticks, first/last observed date, searchable sidebar and local
account-separated history. Idle logged-in time counts. Charged/degraded variants can
appear separately. Changes are saved about every 30 seconds and on logout/disable.
The project does not send gameplay data anywhere or automate game actions.
Not yet implemented: GP/loot, damage, boss kills, right-click entry, sharing.
This is an initial development preview; not tested in a real RuneLite client,
not a published Plugin Hub plugin. The user must validate in IntelliJ.
