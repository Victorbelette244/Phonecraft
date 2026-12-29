-- name: Places
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..cccccccccccc..
-- .cccccccccccccc.
-- ccccc888888ccccc
-- cccc88888888cccc
-- cccc88777788cccc
-- cccc88777788cccc
-- cccc88777788cccc
-- cccc88888888cccc
-- ccccc888888ccccc
-- cccccc8888cccccc
-- cccccc8888cccccc
-- ccccccc88ccccccc
-- cccbbbb88bbbbccc
-- cccbbbbbbbbbbccc
-- .11111111111111.
-- ..111111111111..

-- Remembers places and shows how far away they are, and in which direction.
local MAX, ROW, TOP = 30, 24, 40
local places, name, writing, offset, removing = {}, "", false, 0, nil

for i = 1, storage.get("count", 0) do
  local x, z, dimension, label = storage.get("place" .. i, ""):match("^(%-?%d+) (%-?%d+) (%S+) (.*)$")
  if x then places[#places + 1] = {x = tonumber(x), z = tonumber(z), dimension = dimension, name = label} end
end

local function save()
  for i = 1, MAX do
    local p = places[i]
    storage.set("place" .. i, p and string.format("%d %d %s %s", p.x, p.z, p.dimension, p.name) or nil)
  end
  storage.set("count", #places)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function direction(dx, dz)
  local names = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"}
  return names[math.floor(math.atan2(dz, dx) / (math.pi / 4) + 0.5) % 8 + 1]
end

local function add()
  local x, _, z = player.position()
  places[#places + 1] = {x = math.floor(x), z = math.floor(z), dimension = player.dimension(),
    name = name ~= "" and name or "Place " .. #places + 1}
  name, writing = "", false
  save()
  sound.play(16, "bell")
end

function turned() end -- Everything is measured while drawing.

function draw()
  local x, y, z = player.position()
  screen.clear(0x232838)
  for i, p in ipairs(places) do
    local top = TOP + (i - 1) * ROW - offset
    screen.rect(4, top, screen.width - 8, ROW - 2, 0x38415A)
    screen.text(8, top + 2, p.name)
    if p.dimension == player.dimension() then
      local dx, dz = p.x - x, p.z - z
      screen.text(8, top + 12, math.floor(math.sqrt(dx * dx + dz * dz)) .. " m " .. direction(dx, dz), colors.yellow)
    else
      screen.text(8, top + 12, (p.dimension:gsub("^.*:", "")), colors.pink)
    end
    screen.button(screen.width - 24, top + 2, 18, 18, removing == i and "?" or "x")
  end
  if #places == 0 then screen.text(8, 60, "Save the place you", colors.lightgray) screen.text(8, 70, "are at with the button.", colors.lightgray) end
  screen.rect(0, 0, screen.width, TOP - 2, colors.navy)
  screen.text(6, 5, string.format("X %d   Y %d   Z %d", math.floor(x), math.floor(y), math.floor(z)))
  if writing then
    screen.rect(4, 17, screen.width - 48, 18, colors.black)
    screen.text(8, 22, name .. "_")
    screen.button(screen.width - 42, 17, 38, 18, "Save")
  elseif #places < MAX then
    screen.button(4, 17, screen.width - 8, 18, "Save this place")
  end
end

function tap(x, y)
  if y < TOP then
    if writing and inside(x, y, screen.width - 42, 17, 38, 18) then add()
    elseif not writing and #places < MAX and inside(x, y, 4, 17, screen.width - 8, 18) then writing = true end
    return
  end
  local i = math.floor((y - TOP + offset) / ROW) + 1
  if places[i] and x >= screen.width - 24 then
    if removing == i then
      table.remove(places, i)
      removing = nil
      save()
    else
      removing = i
    end
  else
    removing = nil
  end
end

function scroll(amount)
  offset = math.max(0, math.min(offset - amount * ROW, #places * ROW - (screen.height - TOP)))
end

function typed(text)
  if writing and #name < 14 then name = name .. text end
end

function key(pressed)
  if not writing then return end
  if pressed == "backspace" then name = name:sub(1, -2) elseif pressed == "enter" then add() end
end

function back()
  if writing then
    writing, name = false, ""
    return true
  end
end
