-- name: Snake
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..333333333333..
-- .33333333333333.
-- 3333333333333333
-- 33bbbbbbbb333333
-- 33bbbbbbbb333333
-- 333333333bb33333
-- 333333333bb33333
-- 333bbbbbbbb33333
-- 333bbbbbbbb33333
-- 333bb33333333333
-- 333bb33333388333
-- 333bbbbbb3388333
-- 333bbbbb03333333
-- 3333333333333333
-- .11111111111111.
-- ..111111111111..

local CELL, TOP = 8, 24
local COLUMNS, ROWS = math.floor((screen.width - 2) / CELL), math.floor((screen.height - TOP - 2) / CELL)
local snake, direction, turns, food, score, ticks, state
local best = storage.get("best", 0)

local function isOnSnake(x, y)
  for _, part in ipairs(snake) do
    if part.x == x and part.y == y then return true end
  end
  return false
end

local function placeFood()
  repeat
    food = {x = math.random(0, COLUMNS - 1), y = math.random(0, ROWS - 1)}
  until not isOnSnake(food.x, food.y)
end

local function start()
  local middle = math.floor(ROWS / 2)
  snake = {{x = 7, y = middle}, {x = 6, y = middle}, {x = 5, y = middle}}
  direction, turns = {x = 1, y = 0}, {}
  score, ticks, state = 0, 0, "playing"
  placeFood()
end

local function turn(x, y)
  local last = turns[#turns] or direction
  if #turns < 2 and x ~= -last.x and y ~= -last.y then
    turns[#turns + 1] = {x = x, y = y}
  end
end

start()
state = "ready"

function update()
  if state ~= "playing" then return end
  ticks = ticks + 1
  if ticks % math.max(2, 5 - math.floor(score / 10)) ~= 0 then return end
  direction = table.remove(turns, 1) or direction
  local head = {x = snake[1].x + direction.x, y = snake[1].y + direction.y}
  if head.x < 0 or head.y < 0 or head.x >= COLUMNS or head.y >= ROWS or isOnSnake(head.x, head.y) then
    state = "over"
    sound.play(2, "bass")
    if score > best then
      best = score
      storage.set("best", best)
    end
    return
  end
  table.insert(snake, 1, head)
  if head.x == food.x and head.y == food.y then
    score = score + 1
    sound.play(math.min(24, 8 + score), "bit")
    placeFood()
  else
    table.remove(snake)
  end
end

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

function draw()
  screen.clear(colors.black)
  screen.rect(0, 0, screen.width, 20, 0x232838)
  screen.text(5, 6, "Score " .. score)
  local text = "Best " .. best
  screen.text(screen.width - 5 - screen.textWidth(text), 6, text, colors.yellow)
  screen.rect(0, TOP - 2, screen.width, ROWS * CELL + 4, colors.green)
  screen.rect(1, TOP, COLUMNS * CELL, ROWS * CELL, 0x1B2A22)
  screen.rect(1 + food.x * CELL + 1, TOP + food.y * CELL + 1, 6, 6, colors.red)
  for i, part in ipairs(snake) do
    screen.rect(1 + part.x * CELL, TOP + part.y * CELL, CELL, CELL, i == 1 and colors.yellow or colors.lime)
  end
  if state ~= "playing" then
    local top = math.floor(screen.height / 2) - 24
    screen.rect(math.floor(screen.width / 2) - 51, top, 102, 58, 0x232838)
    centered(top + 8, state == "over" and "Game over" or "Snake", colors.white, 2)
    centered(top + 30, "Arrows, WASD or click", colors.lightgray, 1)
    centered(top + 42, "Click to play", colors.yellow, 1)
  end
end

function key(name)
  if name == "up" or name == "w" or name == "z" then turn(0, -1)
  elseif name == "down" or name == "s" then turn(0, 1)
  elseif name == "left" or name == "a" or name == "q" then turn(-1, 0)
  elseif name == "right" or name == "d" then turn(1, 0)
  elseif name == "space" and state ~= "playing" then start() end
end

-- A click turns the snake towards the mouse.
function tap(x, y)
  if state ~= "playing" then
    start()
    return
  end
  local dx = x - (snake[1].x * CELL + 5)
  local dy = y - (TOP + snake[1].y * CELL + 4)
  if direction.x ~= 0 then turn(0, dy < 0 and -1 or 1) else turn(dx < 0 and -1 or 1, 0) end
end
