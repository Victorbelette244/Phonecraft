-- name: Beats
-- author: PhoneCraft
-- icon:
-- ..999999999999..
-- .99999999999999.
-- 9999999999999999
-- 9999999900009999
-- 9999999900009999
-- 9999999909909999
-- 9999999909909999
-- 9999999909909999
-- 9999999909909999
-- 9999999909909999
-- 9999990000009999
-- 9999900000009999
-- 9999990090099999
-- 9999999999999999
-- .44444444444444.
-- ..444444444444..

-- A pattern of eight steps that repeats. Up to four notes can sound at once.
local STEPS, TOP, LEFT, CELL = 8, 24, 19, 12
local TUNES = {
  {24, "C", 0xFF7A7A}, {21, "A", 0xFF9A3C}, {19, "G", 0xFFE26B}, {16, "E", 0x8FE06A}, {14, "D", 0x5AD8D0}, {12, "C", 0x5AA9FF}, {9, "A", 0xB78AF0},
}
local DRUMS = {{6, "Hat", 0xD5DAE6, "hat"}, {8, "Snr", 0x9AA1B0, "snare"}, {4, "Drm", 0x7C6A5A, "drum"}}
local INSTRUMENTS = {"harp", "bell", "pling", "bit", "flute", "bass"}
local SPEEDS = {{"Slow", 7}, {"Medium", 5}, {"Fast", 4}, {"Crazy", 3}}
local FIRST = "00000000000000100000100000100001000000001000010000000000101010100010001010001000"

local rows = {}
for _, tune in ipairs(TUNES) do rows[#rows + 1] = tune end
for _, drum in ipairs(DRUMS) do rows[#rows + 1] = drum end

local instrument, speed, playing, step, ticks = storage.get("instrument", 1), storage.get("speed", 2), false, 1, 0
local notes = {}
local saved = storage.get("notes", FIRST)
for i = 1, #rows * STEPS do notes[i] = saved:sub(i, i) == "1" end

local function centered(y, text, color, scale)
  screen.text(math.floor((screen.width - screen.textWidth(text, scale)) / 2), y, text, color, scale)
end

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

local function save()
  local text = {}
  for i, on in ipairs(notes) do text[i] = on and "1" or "0" end
  storage.set("notes", table.concat(text))
  storage.set("instrument", instrument)
  storage.set("speed", speed)
end

local function soundRow(row)
  sound.play(rows[row][1], rows[row][4] or INSTRUMENTS[instrument])
end

function update()
  if not playing then return end
  if ticks % SPEEDS[speed][2] == 0 then
    step = step % STEPS + 1
    for row = 1, #rows do
      if notes[(row - 1) * STEPS + step] then soundRow(row) end
    end
  end
  ticks = ticks + 1
end

function draw()
  screen.clear(0x1B2030)
  centered(7, "Beats", colors.white)
  for row, one in ipairs(rows) do
    local y = TOP + (row - 1) * CELL
    screen.text(2, y + 2, one[2], one[3])
    for column = 1, STEPS do
      local x = LEFT + (column - 1) * (CELL + 0.5)
      local on, now = notes[(row - 1) * STEPS + column], playing and column == step
      local color = on and (now and colors.white or one[3]) or now and 0x5A6484 or column % 4 == 1 and 0x38415A or 0x2C3448
      screen.rect(x, y, CELL - 1, CELL - 1, color)
    end
  end
  screen.button(3, 147, 38, 15, playing and "Stop" or "Play")
  screen.button(43, 147, 36, 15, "Clear")
  screen.button(81, 147, 38, 15, SPEEDS[speed][1])
  screen.button(3, 164, 116, 15, "Sound: " .. INSTRUMENTS[instrument])
end

local function toggle(row, column)
  local index = (row - 1) * STEPS + column
  local used = 0
  for other = 1, #rows do
    if notes[(other - 1) * STEPS + column] then used = used + 1 end
  end
  if not notes[index] and used >= 4 then
    phone.notify("Four notes at once is the most")
    return
  end
  notes[index] = not notes[index]
  if notes[index] and not playing then soundRow(row) end
  save()
end

function tap(x, y)
  if inside(x, y, 3, 147, 38, 15) then
    playing, step, ticks = not playing, STEPS, 0
  elseif inside(x, y, 43, 147, 36, 15) then
    for i in ipairs(notes) do notes[i] = false end
    save()
  elseif inside(x, y, 81, 147, 38, 15) then
    speed = speed % #SPEEDS + 1
    save()
  elseif inside(x, y, 3, 164, 116, 15) then
    instrument = instrument % #INSTRUMENTS + 1
    if not playing then soundRow(4) end
    save()
  else
    local row, column = math.floor((y - TOP) / CELL) + 1, math.floor((x - LEFT) / (CELL + 0.5)) + 1
    if row >= 1 and row <= #rows and column >= 1 and column <= STEPS then toggle(row, column) end
  end
end

function key(name)
  if name == "space" then tap(4, 148) end
end
