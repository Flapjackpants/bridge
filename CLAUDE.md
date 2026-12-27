# Discord Bridge

## Installing locally

`./install.sh` builds the mod and puts the new jar into every ATLauncher instance that uses Fabric and exactly the `minecraft_version` from `gradle.properties`. Instances on other versions are never touched.

- It installs into matching instances that do not have the mod yet, and removes older jars of this mod only. Other mods and `disabledmods` stay as they are.
- It skips matching instances without Fabric API, because Fabric would refuse to launch.
- If the build fails, no instance is changed.
- Set `INSTANCES_DIR` to use a different instances folder, for example a temporary one for testing.

The script is intentionally untracked, through `.git/info/exclude`. Do not commit it or add it to `.gitignore`.
