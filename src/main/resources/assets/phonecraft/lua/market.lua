-- name: Minemazon
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..333333333333..
-- .33333333333333.
-- 3333333773333333
-- 3333337cc7333333
-- 333337cccc733333
-- 333337c7cc733333
-- 3333337cc7333333
-- 3344444774444433
-- 334ffff44ffff433
-- 3344444444444433
-- 334ffffaaffff433
-- 334ffffaaffff433
-- 334ffffffffff433
-- 3344444444444433
-- .33333333333333.
-- ..333333333333..

-- Lua cannot take items out of an inventory, so the mod opens its own Minemazon app in place of this file.
-- That only works while nothing in it is changed. A changed copy shows this text.

function draw()
  local lines = {"This is a changed copy", "of the Minemazon app.", "", "Get the real one", "in the Store."}
  for i, line in ipairs(lines) do
    screen.text((screen.width - screen.textWidth(line)) / 2, screen.height / 2 - 40 + i * 11, line)
  end
end
