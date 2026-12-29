-- name: Volt Bay
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..222222222222..
-- .22222222222222.
-- 22222222a22222aa
-- 2222e222a222e22a
-- 2222ee2aa22eee22
-- 22c2ee2aa2ceee22
-- 2cc2e7eaa2c7ee2c
-- 2c7cee777cceee2c
-- ccaccecaccc7ec7c
-- cccccccccccccccc
-- 5555588888855555
-- 5555877878785555
-- 5588888888888855
-- 1558005888005551
-- .15500555500551.
-- ..111111111111..

-- Lua cannot draw a world in 3D, so the mod opens its own Volt Bay in place of this file.
-- That only works while nothing in it is changed. A changed copy shows this text.

function draw()
  local lines = {"This is a changed copy", "of Volt Bay.", "", "Get the real one", "in the Store."}
  for i, line in ipairs(lines) do
    screen.text((screen.width - screen.textWidth(line)) / 2, screen.height / 2 - 40 + i * 11, line)
  end
end
