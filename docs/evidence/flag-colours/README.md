# Flag colour fidelity (pole / wall flags)

Cause of the dull Luxembourg flag: the cloth used an entity render type, which applies vanilla directional lighting on top of the renderer's own fold shading, dimming every flag to ~70 % of its data colour
(measured on the old frame: Luxembourg red (168,29,40) for data (237,41,57); light blue (0,111,153) for data (0,161,222), close to a dark Dutch blue shaded the same way).
The cloth now uses a lightmap-only render type and `FlagGeometry.shade` (flat cloth exact, folds >= 72 %). Measured after, same scene: red (233,40,56), white (251,251,251), light blue (0,158,219).
Colour data and the flat-colour screen/sign drawing (`DisplayPlane.flag`: reader screen, kiosk, overhead sign) were already exact and are unchanged.
Frames: real singleplayer client, software GL, `EquipmentShowcase` scene set `lux`.
Not verified: other lighting (night, shaders), a human colour review.
