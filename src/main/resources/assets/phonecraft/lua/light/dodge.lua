-- request: a game where I dodge falling rocks
-- name: Rock Dodge

local rocks, score, playing, ticks = {}, 0, false, 0
local best = storage.get("best", 0)

local function start()
  rocks, score, ticks, playing = {}, 0, 0, true
end

local function heroX()
  local mouseX = screen.mouse()
  return math.max(0, math.min(screen.width - 12, mouseX - 6))
end

function update()
  if not playing then return end
  ticks = ticks + 1
  if ticks % 15 == 0 then
    rocks[#rocks + 1] = {x = math.random(0, 110), y = 16}
  end
  for i = #rocks, 1, -1 do
    local rock = rocks[i]
    rock.y = rock.y + 3
    if rock.y > 150 and rock.y < 170 and rock.x + 12 > heroX() and rock.x < heroX() + 12 then
      playing = false
      sound.play(2, "bass")
      if score > best then
        best = score
        storage.set("best", best)
      end
    elseif rock.y > 180 then
      table.remove(rocks, i)
      score = score + 1
    end
  end
end

function draw()
  screen.clear(colors.navy)
  for _, rock in ipairs(rocks) do
    screen.rect(rock.x, rock.y, 12, 12, colors.gray)
  end
  screen.rect(heroX(), 160, 12, 14, colors.orange)
  screen.text(4, 4, "Score " .. score .. "  Best " .. best, colors.yellow)
  if not playing then
    screen.text(30, 80, "Click to play", colors.white)
  end
end

function tap(x, y)
  if not playing then start() end
end
