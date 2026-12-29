-- request: count my emeralds with buttons for 1, 5 and 50, and show how many blocks that is
-- name: Emeralds

local count = storage.get("count", 0)
local buttons = {
  {x = 6, y = 90, width = 34, label = "+1", add = 1},
  {x = 44, y = 90, width = 34, label = "+5", add = 5},
  {x = 82, y = 90, width = 34, label = "+50", add = 50},
  {x = 6, y = 114, width = 110, label = "Reset", add = 0},
}

local function centered(y, text, color, scale)
  screen.text((screen.width - screen.textWidth(text, scale)) / 2, y, text, color, scale)
end

function draw()
  screen.clear(colors.green)
  centered(20, tostring(count), colors.white, 4)
  centered(60, math.floor(count / 9) .. " blocks and " .. count % 9, colors.yellow, 1)
  for _, button in ipairs(buttons) do
    screen.button(button.x, button.y, button.width, 20, button.label)
  end
end

function tap(x, y)
  for _, button in ipairs(buttons) do
    if x >= button.x and x < button.x + button.width and y >= button.y and y < button.y + 20 then
      if button.label == "Reset" then count = 0 else count = count + button.add end
      storage.set("count", count)
      sound.play(12, "bell")
    end
  end
end
