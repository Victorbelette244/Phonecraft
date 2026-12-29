# Writing apps for PhoneCraft

An app is one text file that ends in `.lua`. Drop it on the open phone, or put it in the apps folder and pick it in
Apps > Import. To share it with everyone on the server, open Apps, tap it and tap Publish. Export there saves an app as such a file in the apps folder. Installing a file with the same app name again updates the app and keeps what it stored.

## A small app

```lua
-- name: Counter
-- author: Alex
-- icon:
-- ..cccccccccccc..
-- .cccccccccccccc.
-- cccccccccccccccc
-- cccccccccccccccc
-- ccccccc77ccccccc
-- ccccccc77ccccccc
-- ccccccc77ccccccc
-- cccc77777777cccc
-- cccc77777777cccc
-- ccccccc77ccccccc
-- ccccccc77ccccccc
-- ccccccc77ccccccc
-- cccccccccccccccc
-- cccccccccccccccc
-- .22222222222222.
-- ..222222222222..

local count = storage.get("count", 0)

function draw()
  screen.clear(colors.navy)
  local text = tostring(count)
  screen.text((screen.width - screen.textWidth(text, 4)) / 2, 50, text, colors.white, 4)
  screen.button(21, 120, 80, 20, "Add one")
end

function tap(x, y)
  if x >= 21 and x < 101 and y >= 120 and y < 140 then
    count = count + 1
    storage.set("count", count)
    sound.play(12, "bell")
  end
end
```

The comments at the top of the file describe the app. All are optional.

- `-- name:` is at most 16 characters. Keep it under 10 so that it fits below the icon.
- `-- author:` is at most 24 characters.
- `-- icon:` is followed by 16 comment lines of 16 characters each. Every character is a color from the list below, or
  `.` for a transparent pixel. The other apps have a filled tile with the corners cut off, as above.

## A small game

Things that move are changed in `update()`. The player steers with the mouse or the arrow keys.

```lua
-- name: Wall Ball
-- author: Alex

local PADDLE_Y, PADDLE_WIDTH = 164, 28
local ballX, ballY, speedX, speedY, score, playing = 60, 40, 1.5, 2, 0, false
local best = storage.get("best", 0)

local function start()
  ballX, ballY, speedX, speedY = math.random(10, 110), 30, 1.5, 2
  score, playing = 0, true
end

local function paddleX()
  local mouseX = screen.mouse()
  return math.max(0, math.min(screen.width - PADDLE_WIDTH, mouseX - PADDLE_WIDTH / 2))
end

function update()
  if not playing then return end
  ballX, ballY = ballX + speedX, ballY + speedY
  if ballX < 0 or ballX > screen.width - 6 then speedX = -speedX end
  if ballY < 20 then speedY = math.abs(speedY) end
  if speedY > 0 and ballY + 6 >= PADDLE_Y and ballY < PADDLE_Y
      and ballX + 6 > paddleX() and ballX < paddleX() + PADDLE_WIDTH then
    speedY = -speedY - 0.2
    score = score + 1
    sound.play(12, "bit")
  elseif ballY > screen.height then
    playing = false
    sound.play(2, "bass")
    if score > best then
      best = score
      storage.set("best", best)
    end
  end
end

function draw()
  screen.clear(colors.black)
  screen.text(4, 5, "Score " .. score .. "  Best " .. best, colors.yellow)
  screen.rect(ballX, ballY, 6, 6, colors.white)
  screen.rect(paddleX(), PADDLE_Y, PADDLE_WIDTH, 6, colors.lime)
  if not playing then
    local text = "Click to play"
    screen.text((screen.width - screen.textWidth(text)) / 2, 90, text)
  end
end

function tap(x, y)
  if not playing then start() end
end
```

## Functions that the phone calls

Write only the ones you need, as global functions.

| Function | When it is called |
| --- | --- |
| `draw()` | 20 times a second. Draw the whole screen here, every time. Drawing anywhere else is an error. |
| `update()` | 20 times a second, before `draw()`. Move things here. |
| `tap(x, y)` | The player clicked on the screen. |
| `drag(dx, dy)` | The mouse moved this far with its button held down. |
| `scroll(amount)` | The mouse wheel turned: 1 is up, -1 is down. |
| `key(name)` | A key was pressed: `"a"`, `"5"`, `"space"`, `"enter"`, `"backspace"`, `"up"`, `"down"`, `"left"`, `"right"`, ... |
| `typed(text)` | A character was typed. Use this for writing text, and `key` for controls. |
| `back()` | The back button or Escape was pressed. Return `true` if the app went back one page itself. Otherwise the app closes. |

Code outside of functions runs once when the app opens. Apps stop when they are closed, so store what must be kept.

## Screen

The screen is 122 wide and 180 high. The top left corner is 0, 0. An app with the line `-- sideways: yes` in the comments
at its top also works on a phone that lies on its side, about 192 wide and 110 high, and it fills a television. Read
`screen.width` and `screen.height` then. When they change, `turned()` is called, or the app starts again if it has none. The pixel art of the phone is drawn at 2 units per
pixel, so even positions and sizes look best.

- `screen.width`, `screen.height`
- `screen.clear(color)` fills the whole screen.
- `screen.rect(x, y, width, height, color)`
- `screen.text(x, y, text, color, scale)` The color is white and the scale is 1 if left out. The scale is a whole
  number from 1 to 8. Text at scale 1 is about 8 high, and its characters are about 5 wide. Text does not wrap.
- `screen.textWidth(text, scale)` returns how wide a text would be. Use it to center text.
- `screen.button(x, y, width, height, label)` draws a button like the phone's own. It only draws: check in `tap`
  whether the click was inside. A good height is 18.
- `screen.sprite(x, y, rows, scale)` draws a picture from a table of texts, in the same way as the icon:
  `screen.sprite(10, 10, {".88.", "8888", ".88."}, 2)`
- `screen.item(x, y, name, scale)` draws the texture of a Minecraft item, 16 by 16 at scale 1:
  `screen.item(10, 10, "minecraft:diamond")`
- `screen.slime(x, y, size, turn, stretch)` draws Minecraft's slime in 3D, `size` wide, standing on the point x, y. Turn is
  in degrees: at 0 it looks at the player. Stretch above 1 makes it taller and below 1 flatter. Both can be left out.
- `screen.map(x, y, width, height, centerX, centerZ, blocksPerPixel)` shows the world from above around a place, where
  the player has been before. Blocks per pixel is 0.1 to 16. One map at a time.
- `screen.world(x, y, width, height, centerX, centerZ, zoom, turn, pins)` shows the same places as a model on a table, seen
  at an angle, with the player and the route. Zoom is from 1 (far) to 6 (near). Turn is 0 to 3 quarter turns.
  Pins can be left out: `{{x = 10, z = -20, name = "Home", color = colors.red}}`, at most 100.
- `screen.placeAt(x, y)` returns the world's x, height and z at a point of that model, or `nil`. When
  there is a pin at that point, a fourth value is its number in the list of pins.
- `screen.mouse()` returns the x and y of the mouse.

## Colors

A color is a number such as `0xFF9A3C`, or one of these. The character in front is the one for icons and sprites.

`0` colors.black, `1` colors.navy, `2` colors.purple, `3` colors.green, `4` colors.brown, `5` colors.darkgray,
`6` colors.lightgray, `7` colors.white, `8` colors.red, `9` colors.orange, `a` colors.yellow, `b` colors.lime,
`c` colors.blue, `d` colors.gray, `e` colors.pink, `f` colors.peach

## Phone, player, sound and storage

- `phone.number()` returns this phone's number as text.
- `phone.time()` returns the time in the world: a table with `hour` (0 to 23), `minute` and `day`.
- `phone.notify(text)` shows a short message at the top of the phone.
- `player.name()`, `player.health()` (20 is full), `player.dimension()` (such as `"minecraft:the_nether"`)
- `player.direction()` returns where the player looks, in degrees: 0 is north, 90 is east.
- `player.position()` returns three numbers: x, y and z. Use `math.floor` to show them.
- `route.start(x, z)` looks for the shortest way from the player to a place. It never climbs 2 blocks at once or drops
  more than 3. The way also shows in the world, until the player arrives or `route.stop()`.
- `route.arrows(on)` shows or hides the arrows along the way in the world: `true` or `false`. Without an argument it only
  returns whether they show. The player keeps this choice.
- `route.get()` returns `nil`, or a table with `x`, `z`, `blocks` (how far it still is) and `state`: `"searching"`,
  `"found"`, or `"walled"`, `"unexplored"` or `"far"` when the way ends at the closest place that can be reached.
- `sound.play(note, instrument)` plays a note from 0 to 24. Instruments: `harp`, `bell`, `bit`, `pling`, `bass`, `flute`,
  `drum`, `snare`, `hat`. At most 4 notes each time the phone calls the app.
- `storage.set(name, value)` keeps a text, a number or a boolean on this phone. `nil` removes it.
- `storage.get(name, default)` returns it, or the default if there is none. An app can keep 100 values and 8000
  characters in all. Tables can not be stored, so store their values one by one or joined into a text.

## Lua

Apps use Lua 5.2 with `string`, `table` and `math`, and the basic functions: `pairs`, `ipairs`, `pcall`, `tostring`,
`tonumber`, `setmetatable`, `load` and so on. There is no `require`, `io`, `os`, `print` or `coroutine`. Lua 5.3's `//`
and `&` operators do not exist, so use `math.floor(a / b)`. Give whole numbers to `string.format("%d")`.

An app that takes too long, uses too much memory or makes a mistake is stopped, and the phone shows the line of the
error. An app can not see files, the internet, other apps or other players.
