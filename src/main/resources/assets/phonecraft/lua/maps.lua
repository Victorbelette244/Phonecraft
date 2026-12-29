-- name: Maps
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..cccccccccccc..
-- .cccccccccccccc.
-- ccccccccccc88ccc
-- ccccccccccc888cc
-- cccccccbbcc8cccc
-- cccccbbbbbb8cccc
-- cccbbbbbbbbbbccc
-- cbbbbabbbbbbbbbc
-- c33bbbaabbbbb44c
-- c4433bbbabb4444c
-- c444433b4444444c
-- c44444434444444c
-- ccc4444344444ccc
-- ccccc44344cccccc
-- .cccccc3ccccccc.
-- ..cccccccccccc..

-- For each zoom: the width of a block on the screen. Blocks are less deep, because the view is tilted.
local PIXELS = {0.125, 0.25, 0.5, 1, 2, 4}
local BAR, PANEL, LEFT -- The buttons are below the map, and in its middle on a wide screen.
local PIN_COLORS = {colors.red, colors.yellow, colors.pink, colors.lime, colors.orange, colors.white}
local MAX_PINS = 30
-- Shows or hides the arrows in the world
local ARROW = {
  "....a....",
  "...aaa...",
  "..aaaaa..",
  ".aaaaaaa.",
  "aaaa.aaaa",
  "aaa...aaa",
  "aa.....aa",
}
local HIDDEN = {
  "....d...8",
  "...ddd.88",
  "..dddd88.",
  ".dddd88d.",
  "ddd88.ddd",
  "dd88..ddd",
  "888....dd",
}
local TOGGLE = 15
local STATES = {searching = "Searching...", walled = "Walled off! Closest", unexplored = "Unexplored! Closest", far = "Too far! Closest"}
local zoom = storage.get("view", 5)
local turn = storage.get("turn", 0)
local x, _, z = player.position()
local following, chosen, before = true, nil, nil
local moved = 0
local told = 0 -- For how many ticks to show what the button for the arrows did
-- What the player types in: a "place" to go to, or the "name" of a new pin
local typing, entry = nil, ""
local pins = {}

for i = 1, storage.get("pins", 0) do
  local px, pz, dimension, name = storage.get("pin" .. i, ""):match("^(%-?%d+) (%-?%d+) (%S+) (.*)$")
  if px then pins[#pins + 1] = {x = tonumber(px), z = tonumber(pz), dimension = dimension, name = name} end
end

local function savePins()
  for i = 1, MAX_PINS do
    local pin = pins[i]
    storage.set("pin" .. i, pin and string.format("%d %d %s %s", pin.x, pin.z, pin.dimension, pin.name) or nil)
  end
  storage.set("pins", #pins)
end

-- The pins of this dimension, and the place that was clicked
local function marks()
  local list = {}
  for i, pin in ipairs(pins) do
    if pin.dimension == player.dimension() then
      list[#list + 1] = {x = pin.x, z = pin.z, name = (zoom >= 4 or chosen == pin) and pin.name or "",
        color = PIN_COLORS[(i - 1) % #PIN_COLORS + 1], pin = pin}
    end
  end
  if chosen and not chosen.name then list[#list + 1] = {x = chosen.x, z = chosen.z, color = colors.blue} end
  return list
end

local function label(text, top, color)
  local width = screen.textWidth(text)
  screen.rect((screen.width - width) / 2 - 3, top, width + 6, 11, colors.black)
  screen.text((screen.width - width) / 2, top + 1, text, color)
end

function turned()
  BAR = screen.height - 20
  PANEL = BAR - 31
  LEFT = math.floor((screen.width - 122) / 2)
end

turned()

function update()
  if following then x, _, z = player.position() end
  told = math.max(0, told - 1)
end

function draw()
  screen.world(0, 0, screen.width, BAR, x, z, zoom, turn, marks())
  local way = route.get()
  if not following and not chosen then
    screen.rect(screen.width / 2 - 3, BAR / 2, 7, 1, colors.white)
    screen.rect(screen.width / 2, BAR / 2 - 3, 1, 7, colors.white)
  end
  if way and way.state == "found" then
    label(way.blocks .. " blocks to go", 2, colors.yellow)
  elseif way and way.state == "searching" then
    label(STATES.searching, 2, colors.yellow)
  elseif way then
    label(STATES[way.state] .. ": " .. way.blocks, 2, colors.orange)
  else
    label(math.floor(x) .. ", " .. math.floor(z), 2)
  end

  local shown = route.arrows()
  screen.rect(screen.width - 16, TOGGLE, 14, 13, shown and 0x232838 or colors.black)
  screen.sprite(screen.width - 14, TOGGLE + 3, shown and ARROW or HIDDEN)
  if told > 0 then
    local text = shown and "Arrows on" or "Arrows off"
    screen.rect(screen.width - 22 - screen.textWidth(text), TOGGLE + 1, screen.textWidth(text) + 6, 11, colors.black)
    screen.text(screen.width - 19 - screen.textWidth(text), TOGGLE + 2, text, shown and colors.yellow or colors.lightgray)
  end

  screen.rect(0, BAR, screen.width, screen.height - BAR, 0x232838)
  if typing then
    local hint = typing == "place" and "x z" or "Name"
    screen.rect(LEFT + 2, BAR + 1, 76, 18, colors.black)
    screen.text(LEFT + 6, BAR + 6, entry == "" and hint or entry .. "_", entry == "" and colors.gray or colors.white)
    screen.button(LEFT + 80, BAR + 1, 40, 18, typing == "place" and "Go" or "Save")
  else
    screen.button(LEFT + 1, BAR + 1, 16, 18, "-")
    screen.button(LEFT + 18, BAR + 1, 16, 18, "+")
    screen.button(LEFT + 35, BAR + 1, 28, 18, "Turn")
    screen.button(LEFT + 64, BAR + 1, 22, 18, "Me")
    screen.button(LEFT + 87, BAR + 1, 34, 18, way and "Stop" or "Go to")
    if chosen then
      screen.rect(LEFT, PANEL, 122, BAR - PANEL, 0x232838)
      local place = chosen.x .. ", " .. chosen.z
      screen.text(LEFT + 4, PANEL + 2, chosen.name or place)
      if chosen.name then screen.text(LEFT + 118 - screen.textWidth(place), PANEL + 2, place, colors.lightgray) end
      screen.button(LEFT + 1, PANEL + 12, 59, 18, "Go")
      screen.button(LEFT + 62, PANEL + 12, 59, 18, chosen.name and "Delete" or "Add pin")
    end
  end
end

local function setZoom(value)
  zoom = math.max(1, math.min(#PIXELS, value))
  storage.set("view", zoom)
end

local function go(toX, toZ)
  route.start(toX, toZ)
  chosen, typing, entry = nil, nil, ""
  sound.play(16, "bell")
end

local function goToEntry()
  local toX, toZ = entry:match("^%s*(%-?%d+)[%s,]+(%-?%d+)%s*$")
  if toX then go(tonumber(toX), tonumber(toZ)) else phone.notify("Type x and z, such as 100 -250") end
end

local function addPin()
  local pin = {x = chosen.x, z = chosen.z, dimension = player.dimension(), name = entry ~= "" and entry or "Pin " .. #pins + 1}
  pins[#pins + 1] = pin
  savePins()
  chosen, typing, entry = pin, nil, ""
  sound.play(16, "bell")
end

local function deletePin()
  for i, pin in ipairs(pins) do
    if pin == chosen then
      table.remove(pins, i)
      break
    end
  end
  chosen = nil
  savePins()
end

local function finishTyping()
  if typing == "place" then goToEntry() else addPin() end
end

local function tapPanel(tapX, tapY)
  if tapY < PANEL + 12 then return end
  if tapX < 61 then go(chosen.x, chosen.z)
  elseif chosen.name then deletePin()
  elseif #pins < MAX_PINS then typing = "name"
  else phone.notify("Delete a pin first") end
end

function tap(tapX, tapY)
  moved = 0
  if tapY < BAR then
    if typing then return end
    if chosen and tapY >= PANEL and tapX >= LEFT and tapX < LEFT + 122 then
      before = nil
      tapPanel(tapX - LEFT, tapY)
      return
    end
    if tapX >= screen.width - 18 and tapY >= TOGGLE - 2 and tapY < TOGGLE + 15 then
      before = nil
      route.arrows(not route.arrows())
      told = 40
      sound.play(16, "bell")
      return
    end
    before = {chosen}
    local shown = marks()
    local toX, height, toZ, mark = screen.placeAt(tapX, tapY)
    if mark and shown[mark] and shown[mark].pin then
      chosen = shown[mark].pin
    else
      chosen = toX and {x = toX, z = toZ} or nil
    end
  elseif typing then
    if tapX >= LEFT + 80 then finishTyping() end
  elseif tapX < LEFT + 17 then setZoom(zoom - 1)
  elseif tapX < LEFT + 34 then setZoom(zoom + 1)
  elseif tapX < LEFT + 63 then
    turn = (turn + 1) % 4
    storage.set("turn", turn)
  elseif tapX < LEFT + 86 then following = true
  elseif route.get() then route.stop()
  else typing = "place" end
end

function drag(dx, dy)
  if typing then return end
  moved = moved + math.abs(dx) + math.abs(dy)
  if moved < 4 then return end
  if before then chosen, before = before[1], nil end -- This was not a click but the start of a move.
  following = false
  local u, v = dx / PIXELS[zoom], dy / PIXELS[zoom] / 0.78
  if turn == 1 then u, v = -v, u elseif turn == 2 then u, v = -u, -v elseif turn == 3 then u, v = v, -u end
  x, z = x - u, z - v
end

function scroll(amount)
  setZoom(zoom + amount)
end

function typed(text)
  if typing == "place" and #entry < 14 and text:match("[%d%s,%-]") or typing == "name" and #entry < 12 then
    entry = entry .. text
  end
end

function key(pressed)
  if not typing then return end
  if pressed == "backspace" then entry = entry:sub(1, -2) elseif pressed == "enter" then finishTyping() end
end

function back()
  if typing then
    typing, entry = nil, ""
    return true
  elseif chosen then
    chosen = nil
    return true
  end
end
