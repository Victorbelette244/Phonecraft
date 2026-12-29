-- request: a kitchen timer
-- name: Timer

local left, running = 60 * 20, false

local function inside(x, y, left, top, width, height)
  return x >= left and x < left + width and y >= top and y < top + height
end

function update()
  if running then
    left = left - 1
    if left <= 0 then
      left, running = 0, false
      sound.play(20, "bell")
      phone.notify("Time is up!")
    end
  end
end

function draw()
  screen.clear(colors.darkgray)
  local seconds = math.ceil(left / 20)
  local text = string.format("%d:%02d", math.floor(seconds / 60), seconds % 60)
  screen.text((screen.width - screen.textWidth(text, 4)) / 2, 40, text, colors.white, 4)
  screen.button(10, 90, 48, 20, "+1 min")
  screen.button(64, 90, 48, 20, "Clear")
  screen.button(10, 116, 102, 20, running and "Pause" or "Start")
end

function tap(x, y)
  if inside(x, y, 10, 90, 48, 20) then
    left = left + 60 * 20
  elseif inside(x, y, 64, 90, 48, 20) then
    left, running = 0, false
  elseif inside(x, y, 10, 116, 102, 20) then
    running = not running and left > 0
  end
end
