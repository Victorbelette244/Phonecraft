-- request: a magic ball that answers my questions
-- name: Magic Ball

local answers = {"Yes", "No", "Maybe", "Ask again", "Of course", "Never"}
local answer = "Click me"

function draw()
  screen.clear(colors.black)
  screen.rect(21, 40, 80, 60, colors.blue)
  screen.text((screen.width - screen.textWidth(answer, 2)) / 2, 62, answer, colors.white, 2)
  screen.button(21, 120, 80, 20, "Ask")
end

function tap(x, y)
  if x >= 21 and x < 101 and y >= 120 and y < 140 then
    answer = answers[math.random(1, #answers)]
    sound.play(math.random(8, 16), "bell")
  end
end
