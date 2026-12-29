-- name: Cameras
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..cccccccccccc..
-- .cccccccccccccc.
-- cccccccccccccccc
-- cccc777777cccccc
-- ccc777777777cccc
-- ccc007777777cccc
-- ccc807777776cccc
-- cccc0066666ccccc
-- ccccccccddcccccc
-- ccccccccddcccccc
-- ccccccccddddcccc
-- cccccccccccccccc
-- cccccccccccccccc
-- 1cccccccccccccc1
-- .1cccccccccccc1.
-- ..111111111111..

-- Lua cannot show what a camera films, so the mod opens its own Cameras app in place of this file.
-- That only works while nothing in it is changed. A changed copy shows this text.

function draw()
  local lines = {"This is a changed copy", "of the Cameras app.", "", "Get the real one", "in the Store."}
  for i, line in ipairs(lines) do
    screen.text((screen.width - screen.textWidth(line)) / 2, screen.height / 2 - 40 + i * 11, line)
  end
end
