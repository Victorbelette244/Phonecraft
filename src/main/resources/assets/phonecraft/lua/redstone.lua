-- name: Redstone
-- author: PhoneCraft
-- icon:
-- ..555555555555..
-- .55555555555555.
-- 5555555885555555
-- 5555555885555555
-- 5555555885555555
-- 5555888888555555
-- 5555885555555555
-- 555588555aa55555
-- 55558855aaaa5555
-- 55558888aaaa5555
-- 555555555aa55555
-- 5555555555555555
-- 5555555555555555
-- 5555555555555555
-- .00000000000000.
-- ..000000000000..

-- Every board is a tree of wires that starts at the red block, with all pieces turned at random.
local NORTH, EAST, SOUTH, WEST = 1, 2, 3, 4
local MOVES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}
local SIZES = {{4, 4}, {4, 5}, {5, 5}, {5, 6}, {6, 6}, {6, 7}}
local SIZE = 20

local level = storage.get("level", 1)
local columns, rows, cells, source, turns, solved, ticks, left, top, lit

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function cell(x, y)
  return x >= 1 and x <= columns and y >= 1 and y <= rows and cells[(y - 1) * columns + x] or nil
end

local function opposite(side)
  return (side + 1) % 4 + 1
end

local function turn(one)
  one[NORTH], one[EAST], one[SOUTH], one[WEST] = one[WEST], one[NORTH], one[EAST], one[SOUTH]
end

-- Follows the power from the source through wires that touch.
local function power()
  for _, one in ipairs(cells) do one.on = false end
  source.on, lit = true, 1
  local todo = {source}
  while #todo > 0 do
    local one = table.remove(todo)
    for side, move in ipairs(MOVES) do
      local other = one[side] and cell(one.x + move[1], one.y + move[2])
      if other and other[opposite(side)] and not other.on then
        other.on = true
        lit = lit + 1
        todo[#todo + 1] = other
      end
    end
  end
  return lit == #cells
end

local function build()
  local size = SIZES[math.min(#SIZES, math.ceil(level / 2))]
  columns, rows = size[1], size[2]
  left, top = math.floor((screen.width - columns * SIZE) / 2), 22 + math.floor((156 - rows * SIZE) / 2)
  cells, turns, solved, ticks = {}, 0, false, 0
  for y = 1, rows do
    for x = 1, columns do cells[#cells + 1] = {false, false, false, false, x = x, y = y} end
  end
  source = cell(math.ceil(columns / 2), math.ceil(rows / 2))
  source.used = true
  local path = {source}
  while #path > 0 do
    local at = math.random() < 0.7 and #path or math.random(#path)
    local one, choices = path[at], {}
    for side, move in ipairs(MOVES) do
      local other = cell(one.x + move[1], one.y + move[2])
      if other and not other.used then choices[#choices + 1] = side end
    end
    if #choices == 0 then
      table.remove(path, at)
    else
      local side = choices[math.random(#choices)]
      local other = cell(one.x + MOVES[side][1], one.y + MOVES[side][2])
      one[side], other[opposite(side)], other.used = true, true, true
      path[#path + 1] = other
    end
  end
  repeat
    for _, one in ipairs(cells) do
      for _ = 1, math.random(0, 3) do turn(one) end
    end
  until not power()
end

build()

function update()
  ticks = ticks + 1
end

local function drawCell(one)
  local x, y = left + (one.x - 1) * SIZE, top + (one.y - 1) * SIZE
  local color = one.on and (solved and ticks % 10 < 5 and 0xFF8A6A or 0xFF3A2A) or 0x8A3430
  screen.rect(x, y, SIZE - 1, SIZE - 1, 0x2E3548)
  local ends = 0
  for side = 1, 4 do
    if one[side] then
      ends = ends + 1
      if side == NORTH then screen.rect(x + 8, y, 4, 8, color)
      elseif side == EAST then screen.rect(x + 12, y + 8, 8, 4, color)
      elseif side == SOUTH then screen.rect(x + 8, y + 12, 4, 8, color)
      else screen.rect(x, y + 8, 8, 4, color) end
    end
  end
  screen.rect(x + 8, y + 8, 4, 4, color)
  if one == source then
    screen.rect(x + 4, y + 4, 12, 12, 0xC22A1E)
    screen.rect(x + 6, y + 6, 8, 8, 0xFF6A5A)
  elseif ends == 1 then
    screen.rect(x + 4, y + 4, 12, 12, one.on and 0xFFD75E or 0x5A4326)
    screen.rect(x + 6, y + 6, 8, 8, one.on and 0xFFF6B8 or 0x7A5C34)
  end
end

function draw()
  screen.clear(0x1B2030)
  screen.text(5, 6, "Level " .. level)
  local text = "Turns " .. turns
  screen.text(screen.width - 5 - screen.textWidth(text), 6, text, colors.yellow)
  for _, one in ipairs(cells) do drawCell(one) end
  if solved and ticks > 15 then
    screen.rect(10, 74, 102, 40, 0x232838)
    centered(80, "Everything is lit!", colors.yellow)
    centered(96, "Click for level " .. level + 1, colors.white)
  end
end

function tap(x, y)
  if solved then
    if ticks > 15 then
      level = level + 1
      storage.set("level", level)
      build()
    end
    return
  end
  local one = cell(math.floor((x - left) / SIZE) + 1, math.floor((y - top) / SIZE) + 1)
  if not one then return end
  turn(one)
  turns = turns + 1
  local before = lit
  solved = power()
  sound.play(math.min(24, 4 + math.floor(20 * lit / #cells)), lit > before and "bit" or "hat")
  if solved then
    ticks = 0
    sound.play(12, "bell")
    sound.play(16, "bell")
    sound.play(19, "bell")
  end
end
