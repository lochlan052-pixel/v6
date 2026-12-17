# Coconut Client 2.2 (Fabric, Minecraft 1.21.11)

Client-side utility mod for private servers that allow cheats. 71 modules in 8 categories, all with settings.

## Build
Put the CONTENTS of this folder at the top level of your GitHub repo (build.gradle must sit next to .github and src).
Actions -> build -> Run workflow -> download the `coconut-client` artifact. Use the jar without `-sources` plus Fabric API.

## The new menu: Coconut Hub (Right Shift)
A completely new layout: one floating glass panel over the space background.
- Left rail: Home, the 8 module categories (with on/total counts) and tools (Block ESP, Keybinds, HUD Editor, Themes, Statistics, Notifications, Library). A pill slides between tabs.
- Modules are cards. Left click = toggle, right click = open the settings drawer, middle click or the star = pin to Home.
- Settings drawer slides in from the right: switches, sliders (drag, right click resets), segmented mode pickers, colour palettes with R/G/B sliders, key capture, Reset module, Expert toggle.
- Search box (Ctrl+F) on module pages, plus All / On / Off filter.
- Block ESP tab: every block in the game in a searchable list. Click blocks to tick them, presets for Ores / Valuables / Storage, Clear, and "Add shown" for whatever your search matches. Open "ESP settings" for range, fill, outline, tracers and colours.
- HUD Editor is a mini screen: drag widgets where you want them.
- Themes: 5 presets, copy/paste theme code, colours, radius, effects.
- UI Scale and Smooth Font are in the ClickGUI module settings. Turn Smooth Font off if text ever looks wrong.

Font: Inter (SIL Open Font License 1.1), bundled in `assets/coconut/font/`.

Config: `config/coconut.json`. Statistics stay on your computer.
Chat commands: `.help`, `.friend`, `.wp`, `.macro`, `.toggle`, `.profile`.
