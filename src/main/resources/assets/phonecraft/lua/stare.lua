-- name: Stare
-- author: PhoneCraft
-- icon:
-- ..222222222222..
-- .22222222222222.
-- 2222222222222222
-- 2222222222222222
-- 2220000000000222
-- 2220000000000222
-- 2220000000000222
-- 2220eee00eee0222
-- 2220e7e00e7e0222
-- 2220000000000222
-- 2220000000000222
-- 2220000000000222
-- 2222222222222222
-- 2222222222222222
-- .00000000000000.
-- ..000000000000..

-- Every click is one step towards the Enderman. It turns around when it hears something, or thinks that it did.
local state, pearls, steps, needed, mood, moodTicks, ticks, daybreak, lastStep = "ready", 0, 0, 14, "away", 40, 0, 0, 0
local STEP_TICKS = 4
local best = storage.get("best", 0)

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function round()
  steps, needed = 0, 12 + math.min(16, pearls * 2)
  mood, moodTicks = "away", math.random(20, 40)
  daybreak = 20 * 30
end

local function finish(reason, note)
  state = reason
  ticks = 0
  sound.play(note, "bass")
  sound.play(0, "drum")
  if pearls > best then
    best = pearls
    storage.set("best", best)
  end
end

local function changeMood()
  local quick = math.max(0.45, 1 - pearls * 0.07)
  if mood == "away" then
    mood, moodTicks = "listening", math.max(7, math.floor(14 * quick))
    sound.play(6, "flute")
  elseif mood == "listening" and math.random() < 0.75 then
    mood, moodTicks = "looking", math.random(18, 36)
    sound.play(2, "flute")
  else
    mood, moodTicks = "away", math.floor(math.random(18, 55) * quick)
  end
end

function update()
  ticks = ticks + 1
  if state ~= "playing" then return end
  moodTicks = moodTicks - 1
  if moodTicks <= 0 then changeMood() end
  daybreak = daybreak - 1
  if daybreak <= 0 then finish("late", 5) end
end

-- One unit is one pixel of the Enderman, which grows as the player gets closer.
local function drawEnderman(unit, feet)
  local shake = state == "caught" and ticks % 4 < 2 and 2 or 0
  local x, y = screen.width / 2 + shake, feet - 46 * unit
  local function part(left, up, width, height, color)
    screen.rect(math.floor(x + left * unit), math.floor(y + up * unit), math.ceil(width * unit), math.ceil(height * unit), color)
  end
  part(-3, 20, 2, 26, 0x15101C)
  part(1, 20, 2, 26, 0x15101C)
  part(-4, 8, 8, 13, 0x1C1526)
  part(-6, 9, 2, 24, 0x15101C)
  part(4, 9, 2, 24, 0x15101C)
  part(-4, 0, 8, 8, 0x1C1526)
  if mood == "looking" or state == "caught" then
    part(-4, 4, 3, 1, 0xE07BE8)
    part(1, 4, 3, 1, 0xE07BE8)
    part(-3, 4, 1, 1, 0xFFE0FF)
    part(2, 4, 1, 1, 0xFFE0FF)
    if state == "caught" then part(-3, 6, 6, 4, 0x5A1840) end
  elseif mood == "listening" then
    part(3, 4, 1, 1, 0xE07BE8)
  else
    part(-1, 12, 2, 2, 0x2FA7A0) -- The pearl that it carries on its back.
  end
end

function draw()
  local dawn = state ~= "ready" and 1 - daybreak / 600 or 0
  screen.clear(dawn > 0.8 and 0x5A4A7A or dawn > 0.5 and 0x2E2A55 or 0x141A3A)
  for i = 1, 14 do screen.rect(i * 53 % 120, 24 + i * 31 % 60, 2, 2, 0x8A93C8) end
  screen.rect(0, 100, screen.width, 80, 0x1E3A2A)
  screen.rect(0, 100, screen.width, 3, 0x2F5A3A)
  local near = steps / needed
  drawEnderman(0.9 + near * 1.9, 112 + near * 58)
  screen.rect(0, 0, screen.width, 20, 0x232838)
  screen.text(5, 6, "Pearls " .. pearls)
  local text = "Best " .. best
  screen.text(screen.width - 5 - screen.textWidth(text), 6, text, colors.yellow)
  if state == "playing" then
    screen.rect(0, 20, math.floor(screen.width * daybreak / 600), 2, colors.orange)
    if mood == "looking" then centered(26, "Freeze!", colors.red, 2)
    elseif mood == "listening" then centered(26, "...?", colors.yellow, 2) end
    if pearls == 0 and steps == 0 then centered(164, "Click to take a step", colors.white) end
  else
    screen.rect(6, 114, 110, 60, 0x232838)
    centered(119, state == "ready" and "Do not get caught" or state == "caught" and "It saw you move!" or "The sun came up!", colors.white)
    centered(132, state == "ready" and "Click to step closer." or "Pearls: " .. pearls, colors.lightgray)
    centered(143, state == "ready" and "Freeze when it looks." or "", colors.lightgray)
    centered(158, "Click to play", colors.yellow)
  end
end

local function step()
  if mood == "looking" then
    finish("caught", 0)
    return
  end
  steps = steps + 1
  sound.play(4 + steps % 2 * 2, "hat")
  if steps >= needed then
    pearls = pearls + 1
    sound.play(12, "bell")
    sound.play(19, "bell")
    round()
  end
end

function tap(x, y)
  if state == "playing" then
    if ticks - lastStep >= STEP_TICKS then
      lastStep = ticks
      step()
    end
  elseif state == "ready" or ticks > 12 then
    state, pearls = "playing", 0
    lastStep = ticks
    round()
  end
end

function key(name)
  if name == "space" or name == "up" then tap(0, 0) end
end
