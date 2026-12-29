-- request: a game where I pick the chest with the diamond
-- name: Lucky Chest

local choices = {"Left", "Middle", "Right"}
local message, wins, losses = "Pick a chest", 0, 0

local function choose(choice)
  local diamond = choices[math.random(1, #choices)]
  if choice == diamond then
    wins = wins + 1
    message = "You found it!"
    sound.play(18, "bell")
  else
    losses = losses + 1
    message = "It was " .. diamond
    sound.play(4, "bass")
  end
end

function draw()
  screen.clear(colors.brown)
  screen.text((screen.width - screen.textWidth(message)) / 2, 30, message, colors.white)
  screen.text(8, 50, "Won " .. wins .. "   Lost " .. losses, colors.yellow)
  for i, choice in ipairs(choices) do
    screen.button(21, 50 + i * 26, 80, 20, choice)
  end
end

function tap(x, y)
  for i, choice in ipairs(choices) do
    if x >= 21 and x < 101 and y >= 50 + i * 26 and y < 70 + i * 26 then
      choose(choice)
    end
  end
end
