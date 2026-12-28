# OwlLook

A client-side Fabric mod for Minecraft **26.2, 26.3, 26.4 and 26.4.1**. Hold a key and look around freely while your
player keeps facing and moving the same way.

> **Playing on servers:** some servers, such as Hypixel, don't allow freelook and may ban you for it. OwlLook doesn't
> turn itself off anywhere, so check the rules first.

## Using it

1. Install [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put the OwlLook jar in your `mods` folder. The same file works for every version above.
3. Hold **Left Alt** in game.

You can change the key under Options > Controls > Key Binds, in the OwlLook category. To open the settings, use
[Mod Menu](https://modrinth.com/mod/modmenu) (optional) or set the "Open Settings" key, which has no key by default.

| Setting | What it does | Default |
|---|---|---|
| Zoom Distance | How far behind you the camera goes, from 1 to 32 blocks | 4 blocks, like F5 |
| Scroll to Zoom | The mouse wheel moves the camera closer or further away while you freelook, instead of switching hotbar slots | Off |
| Camera Collisions | On: walls stop the camera. Off: it goes through blocks | On |
| Also Apply to F5 | Uses Zoom Distance and Camera Collisions for the normal third-person view too | Off |
| Zoom-Out Animation | How long the camera takes to move away, up to 1000 ms, or off | 250 ms |
| Zoom-In Animation | How long the camera takes to come back, up to 1000 ms, or off | 200 ms |
| Freelook Key | Hold the key, or press it once to start and again to stop | Hold |

Scrolling only lasts until you stop freelooking. The next time, the camera starts at your Zoom Distance again.

The settings are saved in `config/owllook.json`.

## Building

You need JDK 25. Point `JAVA_HOME` at it, then run:

```
gradlew build
```

The jar ends up in `build/libs/`. In a OneDrive folder, all other build files go to `.gradle/owllook-build` in your user
folder, because OneDrive locks files while syncing them.

### One jar

The jar is compiled against 26.2 and used as is in the later versions, so code that compiles can still break there:

- **Keys:** look them up by name. `InputConstants.KEY_LALT` is 342 in 26.2 and 226 in 26.3, and the compiler copies the
  number into the jar.
- **Widgets:** avoid `CycleButton`, render methods and `AbstractWidget` fields. They changed in 26.4.
- **Mixins:** leave out the parameters of methods whose parameters differ between versions.

### In-game tests

These start the finished jar in the real game, press keys, move the mouse and measure the camera:

```
gradlew :verify-26.2:clientTest :verify-26.3:clientTest :verify-26.4.1:clientTest --continue
```

The 26.3 and 26.4.1 clients sometimes crash or hang while starting, before any check runs. On the PC this was made on,
26.3 did that just as often without OwlLook. Running the command again only repeats what didn't pass.

`clientTestSodium` does the same with Sodium installed. The tests are in `verify/` and aren't part of the jar.

## License

[MIT](LICENSE)
