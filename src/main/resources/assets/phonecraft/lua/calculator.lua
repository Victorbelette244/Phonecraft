-- name: Calc
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..999999999999..
-- .99999999999999.
-- 9999999999999999
-- 9900000000000099
-- 990000000000bb99
-- 990000000000bb99
-- 9999999999999999
-- 9977977977977999
-- 9977977977977999
-- 9999999999999999
-- 9977977977988999
-- 9977977977988999
-- 9999999999999999
-- 9999999999999999
-- .44444444444444.
-- ..444444444444..

local ROWS = {{"C", "<", "%", "/"}, {"7", "8", "9", "*"}, {"4", "5", "6", "-"}, {"1", "2", "3", "+"}, {"0", ".", "+/-", "="}}
local LEFT, TOP, WIDTH, HEIGHT = 3
local low -- a phone on its side has little height
local shown, first, operator, fresh = "0", nil, nil, true

function turned()
  low = screen.height < 150
  TOP = low and 26 or 48
  WIDTH = math.floor((screen.width - 5) / 4)
  HEIGHT = low and 17 or math.floor((screen.height - TOP) / 5)
end

turned()

local function show(number)
  if number ~= number or number == math.huge or number == -math.huge then return "Error" end
  return string.format("%.10g", number)
end

local function calculate()
  local second = tonumber(shown) or 0
  if operator == "+" then return first + second end
  if operator == "-" then return first - second end
  if operator == "*" then return first * second end
  return second == 0 and math.huge or first / second
end

local function press(label)
  sound.play(14, "hat")
  if label:match("%d") then
    if fresh then shown, fresh = "", false end
    if #shown < 12 then shown = (shown == "0" and "" or shown) .. label end
  elseif label == "." then
    if fresh then shown, fresh = "0", false end
    if not shown:find(".", 1, true) then shown = shown .. "." end
  elseif label == "C" then
    shown, first, operator, fresh = "0", nil, nil, true
  elseif label == "<" then
    shown = (#shown > 1 and not fresh) and shown:sub(1, -2) or "0"
  elseif label == "+/-" then
    shown = show(-(tonumber(shown) or 0))
  elseif label == "%" then
    shown = show((tonumber(shown) or 0) / 100)
  else
    if operator and not fresh then shown = show(calculate()) end
    first, fresh = tonumber(shown) or 0, true
    operator = label ~= "=" and label or nil
  end
end

function draw()
  screen.clear(0x232838)
  screen.rect(3, 3, screen.width - 6, low and 21 or 39, colors.black)
  if operator then screen.text(8, low and 9 or 8, show(first) .. " " .. operator, colors.gray) end
  local scale = screen.textWidth(shown, 2) > screen.width - 16 and 1 or 2
  screen.text(screen.width - 8 - screen.textWidth(shown, scale), low and 6 or 22, shown, colors.lime, scale)
  for row, labels in ipairs(ROWS) do
    for column, label in ipairs(labels) do
      screen.button(LEFT + (column - 1) * WIDTH, TOP + (row - 1) * HEIGHT, WIDTH - 1, HEIGHT - 1, label)
    end
  end
end

function tap(x, y)
  local labels = ROWS[math.floor((y - TOP) / HEIGHT) + 1]
  local label = labels and labels[math.floor((x - LEFT) / WIDTH) + 1]
  if label then press(label) end
end

function typed(text)
  if text:match("^[%d%.%+%-%*/%%=]$") then press(text) elseif text == "," then press(".") end
end

function key(name)
  if name == "enter" or name == "keypad.enter" then press("=")
  elseif name == "backspace" then press("<") end
end
