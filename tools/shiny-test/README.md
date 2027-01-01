# Shiny hunter test

Runs the TV app's real hunter (`ShinyCore.kt`) against a real RetroArch + mGBA on a Linux PC. `cart.c` is a stand-in
cartridge, not a Pokémon game: it only lays out its memory like Super Emerald and has the same kind of screens and
menus. It also writes down what really happened, so `Main.kt` can tell when the hunter is wrong.

1. `apt install retroarch libretro-mgba gcc-arm-none-eabi xvfb`, then `./build-carts.sh /tmp/cart`.
2. In RetroArch's settings file: `network_cmd_enable`, `network_remote_enable` and `network_remote_enable_user_p1` = `"true"`.
3. Start a cartridge, press A until the map shows (the screen is blank; see `field` in `cart.c`).
4. `kotlinc ShinyCore.kt Main.kt -include-runtime -d t.jar && java -jar t.jar RESET 0 0 3 400 <truth> <field>`, with the two
   addresses from `arm-none-eabi-nm cart.elf`.
