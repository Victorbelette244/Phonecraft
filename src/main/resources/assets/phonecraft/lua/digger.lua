-- name: Digger
-- author: PhoneCraft
-- icon:
-- ..444444444444..
-- .44444444444444.
-- 4444444444444444
-- 444cccc444444444
-- 44ccccccc4444444
-- 4444444ccc444444
-- 444444444cc44444
-- 444444444cc44444
-- 4444444444c44444
-- 4444444444c44444
-- 4444444444444444
-- 4444444444444444
-- 4444444444444444
-- 4444444444444444
-- .00000000000000.
-- ..000000000000..

-- Lava looks like stone. The heat is the number of lava blocks around the miner, diagonals too.
local CELL, COLUMNS, VIEW, TOP = 13, 9, 9, 24
local ORES = {
  {name = "coal", color = 0x20242E, worth = 1, from = 1, chance = 0.10},
  {name = "iron", color = 0xE0B090, worth = 3, from = 4, chance = 0.08},
  {name = "gold", color = 0xFFD84A, worth = 8, from = 12, chance = 0.05},
  {name = "diamond", color = 0x5AE8E0, worth = 25, from = 22, chance = 0.03},
}
local MINER = {".9999.", "999aa9", ".ffff.", ".0ff0.", "cccccc", ".1..1."}

local coins, pick, lamp, best = storage.get("coins", 0), storage.get("pick", 1), storage.get("lamp", 1), storage.get("best", 0)
local state, world, x, y, strength, haul, message, ticks = "shop", {}, 5, 0, 0, 0, "", 0

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function pickPrice() return 15 * 2 ^ (pick - 1) end
local function lampPrice() return 40 * 3 ^ (lamp - 1) end
local function fullStrength() return 20 + pick * 10 end

local function block(column, row)
  if column < 1 or column > COLUMNS or row < 0 then return nil end
  local index = row * COLUMNS + column
  if not world[index] then
    local made = {kind = "stone"}
    if row == 0 then
      made.kind = "air"
    elseif row > 2 and math.random() < math.min(0.17, 0.06 + row * 0.003) then
      made.kind = "lava"
    else
      for _, ore in ipairs(ORES) do
        if row >= ore.from and math.random() < ore.chance then made.kind, made.ore = "ore", ore end
      end
    end
    world[index] = made
  end
  return world[index]
end

local function heat()
  local count = 0
  for row = y - 1, y + 1 do
    for column = x - 1, x + 1 do
      local one = block(column, row)
      if one and one.kind == "lava" then count = count + 1 end
    end
  end
  return count
end

local function start()
  world, x, y, strength, haul, state = {}, 5, 0, fullStrength(), 0, "digging"
end

local function goHome(text)
  coins = coins + haul
  storage.set("coins", coins)
  message, state = text .. " +" .. haul, "shop"
  sound.play(12, "bell")
end

local function move(dx, dy)
  local one = block(x + dx, y + dy)
  if state ~= "digging" or not one then return end
  if one.kind == "lava" then
    state, ticks = "burned", 0
    one.kind = "fire"
    sound.play(0, "bass")
    sound.play(3, "snare")
    return
  end
  x, y = x + dx, y + dy
  if y > best then
    best = y
    storage.set("best", best)
  end
  if one.kind ~= "air" then
    strength = strength - 1
    if one.ore then
      haul = haul + one.ore.worth
      sound.play(math.min(24, 10 + one.ore.worth), "bell")
    else
      sound.play(math.random(4, 7), "drum")
    end
    one.kind, one.ore = "air", nil
  end
  if strength <= 0 then goHome("Pickaxe worn out.") end
end

local function firstRow()
  return math.max(0, y - 4)
end

function update()
  ticks = ticks + 1
end

local function drawMine()
  screen.clear(0x0E1018)
  for row = firstRow(), firstRow() + VIEW - 1 do
    for column = 1, COLUMNS do
      local one = block(column, row)
      local left, top = 3 + (column - 1) * CELL, TOP + (row - firstRow()) * CELL
      local far = math.abs(column - x) + math.abs(row - y)
      if row == 0 then
        screen.rect(left, top, CELL, CELL, 0x5FB0F0)
      elseif one.kind == "air" then
        screen.rect(left, top, CELL, CELL, 0x2A2430)
      elseif one.kind == "fire" or state == "burned" and one.kind == "lava" then
        screen.rect(left, top, CELL, CELL, ticks % 8 < 4 and 0xFF7A1A or 0xFFB52E)
      elseif far <= lamp + 1 then
        screen.rect(left, top, CELL - 1, CELL - 1, row < 3 and 0x8A6040 or 0x6E7484)
        if one.ore then
          screen.rect(left + 2, top + 3, 3, 3, one.ore.color)
          screen.rect(left + 7, top + 2, 3, 3, one.ore.color)
          screen.rect(left + 5, top + 7, 4, 3, one.ore.color)
        end
      else
        screen.rect(left, top, CELL - 1, CELL - 1, 0x1A1E2A)
      end
    end
  end
  screen.sprite(3 + (x - 1) * CELL + 1, TOP + (y - firstRow()) * CELL + 1, MINER, 2)
  screen.rect(0, 0, screen.width, 22, 0x232838)
  screen.text(4, 2, "Depth " .. y)
  screen.text(4, 12, "Haul " .. haul, colors.yellow)
  local warm = heat()
  screen.text(66, 2, "Heat " .. warm, warm == 0 and colors.lime or warm < 3 and colors.orange or colors.red)
  screen.rect(66, 14, 50, 5, 0x38415A)
  screen.rect(66, 14, math.floor(50 * strength / fullStrength()), 5, colors.blue)
  if state == "burned" then
    screen.rect(8, 60, 106, 44, 0x232838)
    centered(66, "Lava!", colors.orange, 2)
    centered(88, "The haul is lost", colors.white)
  end
  screen.button(11, 160, 100, 18, state == "burned" and "Back to the shop" or "Go home with " .. haul)
end

function draw()
  if state ~= "shop" then
    drawMine()
    return
  end
  screen.clear(0x232838)
  centered(8, "Digger", colors.white, 2)
  centered(28, "Coins " .. coins .. "   Deepest " .. best, colors.yellow)
  centered(42, message, colors.lime)
  screen.text(6, 58, "Pickaxe " .. pick .. ": " .. fullStrength() .. " blocks")
  screen.button(6, 69, 110, 18, "Better, " .. string.format("%d", pickPrice()) .. " coins")
  screen.text(6, 94, "Lamp " .. lamp .. ": sees " .. lamp + 1 .. " far")
  if lamp < 5 then screen.button(6, 105, 110, 18, "Brighter, " .. string.format("%d", lampPrice()) .. " coins") end
  centered(130, "Heat counts lava around you", colors.lightgray)
  screen.button(6, 148, 110, 22, "Dig!")
end

local function buy(price)
  if coins < price then
    message = "Not enough coins"
    sound.play(3, "bass")
    return false
  end
  coins = coins - price
  storage.set("coins", coins)
  message = "Bought!"
  sound.play(16, "bell")
  return true
end

function tap(clickX, clickY)
  if state == "shop" then
    if inside(clickX, clickY, 6, 69, 110, 18) then
      if buy(pickPrice()) then
        pick = pick + 1
        storage.set("pick", pick)
      end
    elseif lamp < 5 and inside(clickX, clickY, 6, 105, 110, 18) then
      if buy(lampPrice()) then
        lamp = lamp + 1
        storage.set("lamp", lamp)
      end
    elseif inside(clickX, clickY, 6, 148, 110, 22) then
      start()
    end
  elseif inside(clickX, clickY, 11, 160, 100, 18) then
    if state == "burned" then
      state, message = "shop", "Better luck next time"
    else
      goHome("Home safe.")
    end
  elseif clickY >= TOP and clickY < TOP + VIEW * CELL then
    local dx = clickX - (3 + (x - 0.5) * CELL)
    local dy = clickY - (TOP + (y - firstRow() + 0.5) * CELL)
    if math.max(math.abs(dx), math.abs(dy)) < CELL / 2 then return end
    if math.abs(dx) > math.abs(dy) then move(dx < 0 and -1 or 1, 0) else move(0, dy < 0 and -1 or 1) end
  end
end

function key(name)
  if name == "up" or name == "w" or name == "z" then move(0, -1)
  elseif name == "down" or name == "s" then move(0, 1)
  elseif name == "left" or name == "a" or name == "q" then move(-1, 0)
  elseif name == "right" or name == "d" then move(1, 0) end
end
