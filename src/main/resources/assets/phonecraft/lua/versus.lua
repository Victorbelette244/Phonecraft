-- name: Versus
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..eeeeeeeeeeee..
-- .eeeeeeeeeeeee2.
-- eeeeee55e5eee222
-- eeeee57f5f5e2222
-- eeee57fffff52222
-- eee57f5fffff5222
-- eee5ffffffff5222
-- eee57ff55fff5222
-- eeee55525fff5222
-- eeeeee257fff5222
-- eeeee557ffff5522
-- eeee5ffffffff522
-- eee2555555555522
-- ee22222222222222
-- .11111111111111.
-- ..111111111111..

-- Lua cannot talk to other phones, so the mod opens its own Versus app in place of this file.
-- That only works while nothing in it is changed. A changed copy shows this text.

function draw()
  local lines = {"This is a changed copy", "of the Versus app.", "", "Get the real one", "in the Store."}
  for i, line in ipairs(lines) do
    screen.text((screen.width - screen.textWidth(line)) / 2, screen.height / 2 - 40 + i * 11, line)
  end
end
