-- name: Treasure
-- author: PhoneCraft
-- icon:
-- ..ffffffffffff..
-- .ffffffffffffff.
-- ffffffffffffffff
-- ffffffffffffffff
-- ffff44444444ffff
-- fff4999999994fff
-- fff4999999994fff
-- fff4444aa4444fff
-- fff4999aa9994fff
-- fff4999999994fff
-- fff4999999994fff
-- fff4444444444fff
-- ffffffffffffffff
-- ffffffffffffffff
-- .44444444444444.
-- ..444444444444..

-- Walk around in the world itself: the radar only tells how close the treasure is, not where.
local RELICS = {
  {name = "Old coin", rows = {"..aaaa..", ".a9999a.", "a99aa99a", "a99a999a", "a999a99a", "a99aa99a", ".a9999a.", "..aaaa.."}},
  {name = "Ruby", rows = {"........", "..8888..", ".8ee888.", "8ee88888", ".888888.", "..8888..", "...88...", "........"}},
  {name = "Lost crown", rows = {"a..aa..a", "a..aa..a", "aa.aa.aa", "aaaaaaaa", "a8accaba", "aaaaaaaa", "99999999", "........"}},
  {name = "Sea shell", rows = {"........", "..efef..", ".efefef.", "efefefef", "efefefef", ".fefefe.", "..fefe..", "...ff..."}},
  {name = "Sky star", rows = {"...cc...", "...77...", "cc7777cc", ".777777.", "..7777..", ".777777.", ".77..77.", "cc....cc"}},
  {name = "Dragon tooth", rows = {"77777777", "77777767", ".777767.", ".777767.", "..7767..", "..7767..", "...76...", "...7...."}},
}
local FEELINGS = {
  {150, "Freezing", 0x5AA9FF}, {80, "Cold", 0x7FC8E8}, {40, "Warm", 0xFFE26B}, {15, "Hot", 0xFF9A3C}, {5, "Burning!", 0xFF5A3C},
}

local found = storage.get("found", 0)
local targetX, targetZ, world = storage.get("x"), storage.get("z"), storage.get("world")
local page, relic, ticks, lastBeep, trend, distances, quiet = "hunt", nil, 0, 0, "", {}, storage.get("quiet", false)

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function distance()
  local x, _, z = player.position()
  return math.sqrt((x - targetX) ^ 2 + (z - targetZ) ^ 2)
end

local function hunting()
  return targetX and player.dimension() == world
end

local function hunt()
  local x, _, z = player.position()
  local angle = math.random() * 2 * math.pi
  local far = math.random(50, 80) + math.min(200, found * 20)
  targetX, targetZ, world = math.floor(x + math.cos(angle) * far), math.floor(z + math.sin(angle) * far), player.dimension()
  storage.set("x", targetX)
  storage.set("z", targetZ)
  storage.set("world", world)
  distances, trend, page = {}, "", "hunt"
end

local function forget()
  targetX, targetZ, world = nil, nil, nil
  storage.set("x", nil)
  storage.set("z", nil)
  storage.set("world", nil)
end

local function dig()
  relic = math.random(#RELICS)
  found = found + 1
  storage.set("found", found)
  storage.set("relic" .. relic, storage.get("relic" .. relic, 0) + 1)
  forget()
  page = "found"
  for i, note in ipairs({7, 11, 14, 19}) do sound.play(note, i > 2 and "bell" or "harp") end
end

function update()
  ticks = ticks + 1
  if page ~= "hunt" or not hunting() then return end
  local now = distance()
  if ticks % 10 == 0 then
    table.insert(distances, 1, now)
    distances[5] = nil
    local change = distances[#distances] - now
    if change > 1.5 then trend = "Getting closer" elseif change < -1.5 then trend = "Going away" end
  end
  if ticks - lastBeep >= math.max(5, math.min(60, now / 2)) then
    lastBeep = ticks
    if not quiet then sound.play(math.max(0, math.floor(24 - now / 6)), "pling") end
  end
end

local function drawRadar()
  local now = distance()
  local feeling = {0, "Right here!", 0xFF5A3C}
  for _, one in ipairs(FEELINGS) do
    if now >= one[1] then
      feeling = one
      break
    end
  end
  local pulse = math.min(1, (ticks - lastBeep) / 8)
  for ring = 3, 1, -1 do
    local size = ring * 26 + math.floor(pulse * 3) * 2
    local left, top = math.floor((screen.width - size) / 2), math.floor(72 - size / 2)
    screen.rect(left, top, size, size, ring == math.ceil(pulse * 3) and feeling[3] or 0x38415A)
    screen.rect(left + 2, top + 2, size - 4, size - 4, 0x232838)
  end
  screen.rect(55, 66, 12, 12, feeling[3])
  centered(122, feeling[2], feeling[3], 2)
  centered(144, trend, colors.lightgray)
  if now < 5 then
    screen.button(11, 158, 100, 18, "Dig!")
  else
    screen.button(4, 158, 56, 18, quiet and "Sound off" or "Sound on")
    screen.button(62, 158, 56, 18, "Give up")
  end
end

function draw()
  screen.clear(0x232838)
  if page == "relics" then
    centered(6, "Your treasures", colors.yellow)
    for i, one in ipairs(RELICS) do
      local x, y = 8 + (i - 1) % 2 * 56, 22 + math.floor((i - 1) / 2) * 44
      local count = storage.get("relic" .. i, 0)
      screen.rect(x, y, 50, 40, 0x38415A)
      if count > 0 then
        screen.sprite(x + 9, y + 4, one.rows, 4)
        screen.text(x + 36, y + 30, "x" .. count, colors.white)
      else
        screen.text(x + 21, y + 13, "?", colors.gray, 2)
      end
    end
    screen.button(11, 158, 100, 18, "Back")
  elseif page == "found" then
    centered(14, "You found it!", colors.yellow, 2)
    screen.sprite(33, 46, RELICS[relic].rows, 7)
    centered(112, RELICS[relic].name, colors.white)
    centered(126, "Treasures found: " .. found, colors.lightgray)
    screen.button(11, 158, 100, 18, "Nice!")
  elseif hunting() then
    centered(8, "Follow the signal", colors.white)
    drawRadar()
  elseif targetX then
    centered(60, "Your treasure is in", colors.white)
    centered(72, "another dimension", colors.white)
    screen.button(11, 158, 100, 18, "Give up")
  else
    screen.sprite(37, 28, RELICS[ticks % 180 < 60 and 1 or ticks % 180 < 120 and 3 or 5].rows, 6)
    centered(88, "Something is buried", colors.white)
    centered(99, "not far from here...", colors.white)
    screen.button(11, 134, 100, 18, "Start the hunt")
    screen.button(11, 156, 100, 18, "Treasures: " .. found)
  end
end

function tap(x, y)
  if page ~= "hunt" then
    if inside(x, y, 11, 158, 100, 18) then page = "hunt" end
  elseif not targetX then
    if inside(x, y, 11, 134, 100, 18) then hunt() elseif inside(x, y, 11, 156, 100, 18) then page = "relics" end
  elseif not hunting() then
    if inside(x, y, 11, 158, 100, 18) then forget() end
  elseif distance() < 5 then
    if inside(x, y, 11, 158, 100, 18) then dig() end
  elseif inside(x, y, 4, 158, 56, 18) then
    quiet = not quiet
    storage.set("quiet", quiet)
  elseif inside(x, y, 62, 158, 56, 18) then
    forget()
  end
end

function back()
  if page ~= "hunt" then
    page = "hunt"
    return true
  end
end
