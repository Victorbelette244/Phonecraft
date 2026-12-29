-- name: Mines
-- author: PhoneCraft
-- icon:
-- ..333333333333..
-- .33333333333333.
-- 3333333333333333
-- 333bbbbbbbbbb333
-- 333bbbbbbbbbb333
-- 333b00bbbb00b333
-- 333b00bbbb00b333
-- 333bbbb00bbbb333
-- 333bbb0000bbb333
-- 333bbb0000bbb333
-- 333bbb0bb0bbb333
-- 333bbbbbbbbbb333
-- 333bbbbbbbbbb333
-- 3333333333333333
-- .11111111111111.
-- ..111111111111..

local CELL, COLUMNS, ROWS, CREEPERS = 14, 8, 10, 13
local LEFT, TOP = 5, 36
local NUMBERS = {colors.blue, colors.green, colors.red, colors.purple, colors.brown, colors.navy, colors.black, colors.darkgray}
local CREEPER = {"bbbbbbbb", "bbbbbbbb", "b00bb00b", "b00bb00b", "bbb00bbb", "bb0000bb", "bb0000bb", "bb0bb0bb"}
local FLAG = {"..88..", "..888.", "..8888", "..888.", "..0...", ".000.."}

local cells, state, ticks, opened, flags, flagging
local best = storage.get("best", 0)

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function cell(x, y)
  return x >= 1 and x <= COLUMNS and y >= 1 and y <= ROWS and cells[(y - 1) * COLUMNS + x] or nil
end

local function neighbors(of)
  local list = {}
  for dy = -1, 1 do
    for dx = -1, 1 do
      local other = cell(of.x + dx, of.y + dy)
      if other and other ~= of then list[#list + 1] = other end
    end
  end
  return list
end

local function start()
  cells, state, ticks, opened, flags, flagging = {}, "ready", 0, 0, 0, false
  for y = 1, ROWS do
    for x = 1, COLUMNS do cells[#cells + 1] = {x = x, y = y, near = 0} end
  end
end

-- The creepers hide after the first click, and never beside it.
local function hide(first)
  local free = {}
  for _, one in ipairs(cells) do
    if math.abs(one.x - first.x) > 1 or math.abs(one.y - first.y) > 1 then free[#free + 1] = one end
  end
  for _ = 1, CREEPERS do
    local one = table.remove(free, math.random(#free))
    one.creeper = true
    for _, other in ipairs(neighbors(one)) do other.near = other.near + 1 end
  end
end

local function open(first)
  local todo = {first}
  while #todo > 0 do
    local one = table.remove(todo)
    if not one.open and not one.flag then
      one.open = true
      opened = opened + 1
      if one.creeper then
        state = "lost"
        sound.play(1, "bass")
        sound.play(0, "drum")
        return
      end
      if one.near == 0 then
        for _, other in ipairs(neighbors(one)) do todo[#todo + 1] = other end
      end
    end
  end
  if opened == COLUMNS * ROWS - CREEPERS then
    state = "won"
    local seconds = math.floor(ticks / 20)
    if best == 0 or seconds < best then
      best = seconds
      storage.set("best", best)
    end
    sound.play(12, "bell")
    sound.play(19, "bell")
  end
end

local function mark(one)
  if one.open or state ~= "playing" then return end
  one.flag = not one.flag
  flags = flags + (one.flag and 1 or -1)
  sound.play(10, "hat")
end

local function under(x, y)
  return cell(math.floor((x - LEFT) / CELL) + 1, math.floor((y - TOP) / CELL) + 1)
end

start()

function update()
  if state == "playing" then ticks = ticks + 1 end
end

function draw()
  screen.clear(0x232838)
  screen.sprite(6, 7, CREEPER, 1)
  screen.text(18, 7, tostring(CREEPERS - flags))
  local time = math.floor(ticks / 20) .. "s"
  screen.text(screen.width - 6 - screen.textWidth(time), 3, time)
  local record = best > 0 and "Best " .. best .. "s" or ""
  screen.text(screen.width - 6 - screen.textWidth(record), 13, record, colors.yellow)
  screen.rect(40, 3, 24, 20, flagging and colors.yellow or 0x38415A)
  screen.sprite(46, 7, FLAG, 2)
  local mouseX, mouseY = screen.mouse()
  local hovered = under(mouseX, mouseY)
  for _, one in ipairs(cells) do
    local x, y = LEFT + (one.x - 1) * CELL, TOP + (one.y - 1) * CELL
    if one.open and not one.creeper then
      screen.rect(x, y, CELL - 1, CELL - 1, colors.lightgray)
      if one.near > 0 then screen.text(x + 5, y + 3, tostring(one.near), NUMBERS[one.near]) end
    else
      screen.rect(x, y, CELL - 1, CELL - 1, one.open and colors.red or one == hovered and 0x8FD46A or 0x5FA850)
      screen.rect(x, y + CELL - 3, CELL - 1, 2, 0x3C7A38)
      if state == "lost" and one.creeper then
        screen.sprite(x + 2, y + 2, CREEPER, 1)
      elseif one.flag then
        screen.sprite(x + 4, y + 3, FLAG, 1)
      end
    end
  end
  if state == "won" or state == "lost" then
    screen.rect(10, 84, 102, 40, 0x232838)
    centered(90, state == "won" and "All safe!" or "Ssss... Boom!", state == "won" and colors.lime or colors.red)
    centered(106, "Click to play again", colors.yellow)
  else
    centered(26, flagging and "Click to place flags" or "Space or flag to mark", colors.lightgray)
  end
end

function tap(x, y)
  if state == "won" or state == "lost" then
    start()
    return
  end
  if inside(x, y, 40, 3, 24, 20) then
    flagging = not flagging
    return
  end
  local one = under(x, y)
  if not one then return end
  if state == "ready" then
    hide(one)
    state = "playing"
    flagging = false
  end
  if flagging then
    mark(one)
  elseif not one.open and not one.flag then
    sound.play(14, "hat")
    open(one)
  end
end

function key(name)
  if name == "space" or name == "f" then
    local one = under(screen.mouse())
    if one then mark(one) end
  end
end
