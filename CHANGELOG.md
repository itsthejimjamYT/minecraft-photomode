# Changelog

## 1.0.4

- Windows' own window for picking a folder, a recipe or a LUT is now opened with Minecraft's own Java instead of PowerShell.
  It looks the same and comes up faster.

## 1.0.3

Crashes and stuck worlds
- Fixed: on Forge 1.19.2 and 1.18.2 the game crashed at start with Photomode installed.
- Fixed: two crashes on the Replay tab: pressing a key after leaving a half-typed speed or length, and "Set to ... as it
  is now" on a key that was just deleted.
- Fixed: closing photo mode while holding Hold To Unfreeze left the world frozen.
- Fixed: on Minecraft 1.18.2 to 1.20.1, a world left while frozen or in slow motion made the next world stand still or
  run slowly too.
- Fixed: a wrong item name in a hand-edited scene file crashed the game.
- A long exposure too big for the game's memory is now called off with a message.
- Fixed: choosing a folder or a recipe file could close the whole game on Windows, because of other programs' add-ons
  in that window. It now opens outside the game.
- Fixed: the game did not start with both Photomode and Realistic Digital Camera installed (Fabric 1.20.1 and older).
- Closing photo mode or taking a very big photo no longer undoes your own /tick freeze.

Taking photos
- Fixed: with a shader pack, the game window grew to the photo's size while a photo was taken.
- Fixed: on Minecraft 1.21.4 and older, the window showed a magnified corner of the picture during a bigger photo.
- Fixed: a menu opened during a photo ended up in the picture. The photo is now cancelled with a message.
- A photo that gets stuck is given up after 30 seconds.
- Fixed: on Minecraft 1.18.2 to 1.21.4, the picture stuttered several times a second while flying in photo mode.

Your files
- Fixed: a typing mistake in the settings file reset every setting. The old file is now kept as photomode.json.bad.
- Fixed: one odd character in the saved scenes, cameras or poses file could cost all of them.
- Saved scenes, camera placements and recordings now belong to the world's folder, so two worlds with the same name no
  longer share them. The ones you already have still show up.
- Fixed: a recipe saved from a Custom slot did not contain the recipe itself.
- .cube files saved with older text encodings, and ones with their own input range, now load correctly.
- Mobs and items from a mod you no longer have are left out of a loaded scene, with a message.

Video export
- Fixed: taking a photo during an export put zoomed-in frames in the video, and F4 kept the recording running for good.
- If a video fails, you are told, and what was recorded so far is kept where possible. Closing the game during an export
  no longer leaves a broken file.

Posing, exposure and menus
- Fixed: moving an elbow or knee made it fly away.
- Fixed: auto exposure was thrown off by photo mode's own menu.
- Fixed: Load Scene did not bring back the time of day.
- Fixed: rain could stay on screen after closing photo mode when the real weather had changed.
- Fixed: Ctrl+Z did nothing for Scene Darken.
- Fixed: Reset Page did nothing on the Editor and Time / Weather tabs.
- Fixed: the Tone Curve stayed empty until scrolled fully into view (Minecraft 1.21.4).
- Fixed: the level number stayed on screen in photo mode (Minecraft 1.20.6 to 1.21.4).
- Fixed: accented, Greek and Cyrillic letters showed as "?". Chinese, Japanese and other letters now use the game's font.
- Fixed: many sliders ignored the arrow keys or fine steps (Editor, Day Time).
- Fixed: with a shader pack on some versions, opening the F3 screen turned off focus and lights on characters.
- Fixed: held items could not be picked for villagers, foxes and dolphins on Fabric before 26.1.
- Speed keys in the timeline no longer speed up your own player on a server.
- Fixed: on the Replay tab, messages ("Saved ...", errors) were hidden behind the timeline.
  Messages now also have a dark background, so they can be read on a bright picture.
- Fixed: an added character often landed outside the picture or behind the menu. It now stands where you can see it.
- Fixed: an item added while pointing at a wall was stuck in the wall and black, and a backdrop could float in the air or
  hide behind the wall.
- A dragged character now stays under the mouse, and holding Shift to turn one no longer lowers the camera.
- Fixed: the focus point could end up in the black bars beside the picture.
- Fixed: turning Depth of Field off moved the cells after it, so the next click hit another setting.
- Fixed: the tips under a side window were hard to read on a bright picture, and the Lights tip was partly covered.
- A new mask in the Editor shows its own settings right away.
- Fixed: the hint of a Subject mask was written across the histogram.
- Fixed: Show Depth went white or black with a bright or dark exposure, and film recipes and edits changed it.
- Fixed: a film recipe turned down to 0% strength still added its grain and clarity to the picture.

## 1.0.2

- Fixed: blocks and mobs lit by a photo mode light looked see-through near their edges, most of all in front of a bright
  sky. The light now covers them evenly, right out to the edge.
- Fixed: on Minecraft 26.3 with the Vulkan renderer, any mob with the Glowing effect crashed the game.
- Fixed: Characters Only and Scene Only (Lights > LIGHTS) did nothing on Minecraft 1.21.4, 26.3 and 26.4.

## 1.0.1

- Fixed: changing resource packs with photo mode open crashed the game.
- Fixed: leaving a server with photo mode open could crash the game. Photo mode now closes when you leave a world.
- Fixed: nothing could be typed in the search bars (Add Items, Add Player, item lists) or as the name of a recording on
  Minecraft 26.3 and 26.4.

## 1.0.0

First public release. Minecraft 1.18.2 to 26.4 on Fabric, Forge and NeoForge (36 jars), with and without shaders.
