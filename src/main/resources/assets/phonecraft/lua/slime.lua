-- name: Slime
-- author: PhoneCraft
-- icon:
-- ..bbbbbbbbbbbb..
-- .bbbbbbbbbbbbbb.
-- bb333333333333bb
-- bb333333333333bb
-- bb000033330000bb
-- bb000033330000bb
-- bb000033330000bb
-- bb000033330000bb
-- bb333333333333bb
-- bb333333333333bb
-- bb333333003333bb
-- bb333333003333bb
-- bb333333333333bb
-- bb333333333333bb
-- .bbbbbbbbbbbbbb.
-- ..bbbbbbbbbbbb..

-- Hunger and boredom follow the time of the world, also while the phone is away. A sad slime stops growing.
local DAY = 24 * 60
local COOKIE = {".9999.", "994999", "999949", "949999", "999499", ".9999."}
local CACTUS = {".b33b.", "b3333b", ".3333.", "b3333b", ".3333.", "b3333b"}

local food, joy = storage.get("food", 80), storage.get("joy", 80)
local cookies, age, last = storage.get("cookies", 5), storage.get("age", 0), storage.get("last", -1)
local ticks, jump, speed, hearts, playing, left, falling, caught, slimeX = 0, 0, 0, 0, false, 0, {}, 0, 61
-- It stretches when it jumps and flattens when it lands, as slimes do.
local squish, squishTo, turn = 0, 0, 0

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function save()
  storage.set("food", food)
  storage.set("joy", joy)
  storage.set("cookies", cookies)
  storage.set("age", age)
  storage.set("last", last)
end

local function live()
  local time = phone.time()
  local now = time.day * DAY + time.hour * 60 + time.minute
  local passed = last < 0 and 0 or math.max(0, math.min(3 * DAY, now - last)) / DAY
  last = now
  if passed > 0 then
    local happy = food > 30 and joy > 30
    food, joy = math.max(0, food - 45 * passed), math.max(0, joy - 35 * passed)
    if happy then age = age + passed end
    save()
  end
end

live()

function update()
  ticks = ticks + 1
  if ticks % 40 == 0 then live() end
  if jump > 0 or speed > 0 then
    jump, speed = jump + speed, speed - 0.6
    if jump <= 0 then
      jump, speed = 0, 0
      squishTo = -0.5
      sound.play(5, "drum")
    end
  end
  squish = squish + (squishTo - squish) * 0.5
  squishTo = squishTo * 0.6
  if hearts > 0 then hearts = hearts - 1 end
  if not playing then
    turn = turn + (math.sin(ticks / 45) * 32 - turn) * 0.2
    return
  end
  left = left - 1
  local before = slimeX
  slimeX = math.max(16, math.min(106, (screen.mouse())))
  turn = turn + (math.max(-50, math.min(50, (slimeX - before) * 12)) - turn) * 0.3
  if left % 13 == 0 and left > 30 then
    falling[#falling + 1] = {x = math.random(6, 104), y = 22, cactus = math.random() < 0.3}
  end
  for i = #falling, 1, -1 do
    local one = falling[i]
    one.y = one.y + 2.4 + (500 - left) / 250
    if one.y > 132 and one.y < 152 and math.abs(one.x + 6 - slimeX) < 18 then
      table.remove(falling, i)
      caught = math.max(0, caught + (one.cactus and -2 or 1))
      sound.play(one.cactus and 1 or 14, one.cactus and "bass" or "bit")
      squishTo = -0.5
    elseif one.y > 170 then
      table.remove(falling, i)
    end
  end
  if left <= 0 then
    playing = false
    cookies = cookies + caught
    joy = math.min(100, joy + 35)
    hearts = 40
    sound.play(12, "bell")
    save()
  end
end

local function drawSlime(x, ground, size)
  local breath = math.sin(ticks / 10) * 0.03
  screen.slime(x, ground - jump, size, turn, 1 + squish * 0.4 + breath)
  if hearts > 0 then screen.text(x + size / 2 + 4, ground - size - jump - 8 - (40 - hearts) / 4, "<3", colors.red) end
end

local function bar(y, label, value, color)
  screen.text(5, y, label)
  screen.rect(34, y + 1, 84, 6, 0x232838)
  screen.rect(34, y + 1, math.floor(84 * value / 100), 6, value > 30 and color or colors.red)
end

function draw()
  local hour = phone.time().hour
  local night = hour < 6 or hour >= 19
  screen.clear(night and 0x1A2450 or 0x7FC4F4)
  screen.rect(90, 32, 14, 14, night and 0xE8ECF5 or 0xFFE26B)
  screen.rect(0, 140, screen.width, 40, night and 0x24502E or 0x5AA650)
  if playing then
    for _, one in ipairs(falling) do screen.sprite(one.x, one.y, one.cactus and CACTUS or COOKIE, 2) end
    drawSlime(slimeX, 154, 24)
    screen.rect(0, 0, screen.width, 18, 0x232838)
    screen.text(5, 5, "Cookies " .. caught)
    screen.text(80, 5, math.ceil(left / 20) .. "s", colors.yellow)
    return
  end
  bar(5, "Food", food, colors.orange)
  bar(16, "Joy", joy, colors.pink)
  drawSlime(61, 146, math.min(64, 26 + math.floor(age * 2)))
  screen.text(5, 28, "Day " .. math.floor(age) + 1, night and colors.white or colors.navy)
  if food <= 30 then centered(50, "It is hungry", colors.white) elseif joy <= 30 then centered(50, "It is bored", colors.white) end
  screen.button(4, 158, 56, 18, "Feed (" .. cookies .. ")")
  screen.button(62, 158, 56, 18, "Play")
end

function tap(x, y)
  if playing then return end
  if inside(x, y, 4, 158, 56, 18) then
    if cookies > 0 and food < 100 then
      cookies = cookies - 1
      food = math.min(100, food + 12)
      hearts = 40
      sound.play(9, "snare")
      save()
    elseif cookies == 0 then
      phone.notify("Play to win cookies")
    else
      phone.notify("It is full")
    end
  elseif inside(x, y, 62, 158, 56, 18) then
    playing, left, falling, caught = true, 500, {}, 0
  elseif y > 60 and jump == 0 then
    speed, squishTo = 5, 1
    hearts = 20
    joy = math.min(100, joy + 1)
    sound.play(math.random(8, 14), "flute")
  end
end

function back()
  if playing then
    playing = false
    return true
  end
end
