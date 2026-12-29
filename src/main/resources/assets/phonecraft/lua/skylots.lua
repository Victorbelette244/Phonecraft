-- name: Skylots
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..cccccccccccc..
-- .cccccccccccc77.
-- cccceeeeeccc777c
-- ccceeefeeecccccc
-- cceeeeeefeeccccc
-- cccceeeeeccccccc
-- cccccc7ccccccccc
-- 7ccccc7ccccaaccc
-- 77cccc7ccccaaccc
-- cc33333333333ccc
-- cc3b33b33b332ccc
-- ccc222222222cccc
-- cccc2d2222dccccc
-- 1cccccd2dcccccc1
-- .1cccccdcccccc1.
-- ..111111111111..

-- Lua cannot draw a world in 3D, so the mod opens its own Skylots in place of this file.
-- That only works while nothing in it is changed. A changed copy shows this text.

function draw()
  local lines = {"This is a changed copy", "of Skylots.", "", "Get the real one", "in the Store."}
  for i, line in ipairs(lines) do
    screen.text((screen.width - screen.textWidth(line)) / 2, screen.height / 2 - 40 + i * 11, line)
  end
end
