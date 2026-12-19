# Photomode

A client-side photo mode for Minecraft. Press **P** to open it.

> **Use at your own risk.** Photomode has a free camera. Some servers and anti-cheat plugins treat a free camera as
> cheating and may ban you for using one, even though Photomode only changes what you see. Check a server's rules
> before using it there. The authors are not responsible for any bans.

- **Lens:** real depth of field from the aperture, autofocus or a picked focus point, focal lengths from 14 to 600 mm, tilt-shift.
- **Exposure:** shutter, aperture and ISO, with automatic exposure.
- **Looks:** color recipes and a photo editor (tone curve, color grading, LUTs), double exposure.
- **Lights:** add spot lights with shadows, color and temperature; Scene Darken for night shots.
- **Time and weather:** set the time of day, rain, snow and fog for the shot.
- **Studio:** add players (by username), mobs and items to the scene, give them gear, pose them, edit their joints.
- **Photos:** high-resolution photos (tiled), several frame shapes (16:9, 3:2, 4:5 ...).
- **Save Scene:** keep a set-up and load it again later.

Client side only: it works on any server, and the server doesn't need it. Characters and items added in the Studio
are seen only by you.

## Downloads

One jar per Minecraft version and loader. Pick the one that matches your game:

| Minecraft | Fabric | Forge | NeoForge |
|---|---|---|---|
| 26.4 | yes | yes | yes |
| 26.3 | yes | yes | yes |
| 26.2 | yes | yes | yes |
| 26.1.2 | yes | yes | yes |
| 1.21.11 | yes | yes | yes |
| 1.21.10 | yes | yes | yes |
| 1.21.8 | yes | yes | yes |
| 1.21.4 | yes | yes | yes |
| 1.21.1 | yes | | yes |
| 1.20.6 | yes | | yes |
| 1.20.4 | yes | | yes |
| 1.20.1 | yes | yes | |
| 1.19.2 | yes | yes | |
| 1.18.2 | yes | yes | |

Fabric needs [Fabric API](https://modrinth.com/mod/fabric-api).

## Shaders

Works with and without shader packs: Iris (Fabric, NeoForge) and Oculus (Forge).

## Keys

All keys can be changed in Minecraft's Controls menu (category Photomode). Inside photo mode, Ctrl+H lists them.

## Known issues

- With the Complementary shader pack, a lit character can show a thin band of the background along its outline.
  Other packs, and no pack, are fine.
- Under a shader pack, the lights' "Characters Only" / "Scene Only" choice is not offered (the light lights everything).

## License

MIT. See [LICENSE](LICENSE).
