-- name: Bank
-- author: PhoneCraft
-- sideways: yes
-- icon:
-- ..cccccccccccc..
-- .cccccccccccccc.
-- ccccccc77ccccccc
-- ccccc777777ccccc
-- ccc7777447777ccc
-- cc7777777777774c
-- cc666666666666cc
-- ccc77cc77cc77ccc
-- ccc77cc77cc77ccc
-- ccc77cc77cc77ccc
-- ccc77cc77cc77ccc
-- cc666666666666cc
-- cc777777777777cc
-- cccccccccccccccc
-- .cccccccccccccc.
-- ..cccccccccccc..

-- Only this app can use the player's account, and only on a phone or tablet in the hand. Elsewhere "bank" is missing.

local CARD, SHINE, PAGE, FIELD, LINE = 0x1F4E8C, 0x2E68B0, 0x232838, 0x14161B, 0x2E3548
local KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "All", "0", "<"}
local TITLES = {add = "Add diamonds", take = "Take out", send = "Send"}
local MAX_NOTE = 30

local page = "home" -- or "people", "amount"
local mode, payee, amount, note, search = nil, nil, "", "", ""
local inNote, sure = false, false
local offset = 0
local wide = false
local zones = {} -- What can be tapped, from the last time everything was drawn

function turned()
  wide = screen.width >= 170
  offset = 0
end

turned()
if bank then bank.open() end

local function spaced(number)
  local text = string.format("%d", number)
  while true do
    local more, count = text:gsub("^(%d+)(%d%d%d)", "%1,%2")
    if count == 0 then return text end
    text = more
  end
end

local function ago(minutes)
  if minutes < 1 then return "now" end
  if minutes < 60 then return minutes .. "m" end
  if minutes < 1440 then return math.floor(minutes / 60) .. "h" end
  return math.floor(minutes / 1440) .. "d"
end

-- As much of a text as fits
local function fit(text, width)
  if screen.textWidth(text) <= width then return text end
  while #text > 0 and screen.textWidth(text .. "..") > width do text = text:sub(1, -2) end
  return text .. ".."
end

local function diamond(x, y)
  screen.item(x, y, "minecraft:diamond")
end

local function zone(x, y, width, height, action)
  zones[#zones + 1] = {x = x, y = y, width = width, height = height, action = action}
end

local function button(x, y, width, height, label, action)
  screen.button(x, y, width, height, label)
  zone(x, y, width, height, action)
end

local function centered(text, x, width, y, color, size)
  screen.text(math.floor(x + (width - screen.textWidth(text, size)) / 2), y, text, color, size)
end

local function show(next)
  page, offset, sure = next, 0, false
end

local function start(kind)
  mode, payee, amount, note, search, inNote = kind, nil, "", "", "", false
  if kind == "send" then
    bank.open() -- Who is online may have changed.
    show("people")
  else
    show("amount")
  end
end

local function available(account)
  return mode == "add" and bank.diamonds() or account.balance
end

-- Home

local function drawEntry(entry, x, y, width)
  local plus = entry.kind == "deposited" or entry.kind == "received"
  local title = entry.kind == "deposited" and "Added" or entry.kind == "withdrawn" and "Taken out" or entry.name
  local sum = (plus and "+" or "-") .. spaced(entry.amount)
  local detail = entry.note ~= "" and entry.note or entry.kind == "sent" and "Sent" or entry.kind == "received" and "Received" or ""
  local when = ago(entry.minutes)
  screen.rect(x, y, width, 21, LINE)
  screen.text(x + 4, y + 2, fit(title, width - 14 - screen.textWidth(sum)), colors.white)
  screen.text(x + width - 4 - screen.textWidth(sum), y + 2, sum, plus and colors.lime or colors.orange)
  screen.text(x + 4, y + 11, fit(detail, width - 14 - screen.textWidth(when)), colors.gray)
  screen.text(x + width - 4 - screen.textWidth(when), y + 11, when, colors.gray)
end

local function drawHome(account)
  local cardWidth = wide and math.floor(screen.width * 0.45) or screen.width - 8
  local listX = wide and cardWidth + 9 or 4
  local listTop = wide and 16 or 92
  local listWidth = screen.width - listX - 4
  offset = math.max(0, math.min(offset, listTop + #account.history * 23 - screen.height))
  for i, entry in ipairs(account.history) do
    local y = listTop + (i - 1) * 23 - offset
    if y > listTop - 23 and y < screen.height then drawEntry(entry, listX, y, listWidth) end
  end
  if #account.history == 0 then
    centered("Nothing yet", listX, listWidth, listTop + 14, colors.gray)
  end
  screen.rect(listX, 0, listWidth, listTop, PAGE)
  screen.text(listX + 1, listTop - 11, "Activity", colors.lightgray)

  screen.rect(5, 4, cardWidth - 2, 51, CARD)
  screen.rect(4, 5, cardWidth, 49, CARD)
  screen.rect(4, 5, cardWidth, 13, SHINE)
  screen.text(10, 7, fit(player.name(), cardWidth - 14), colors.white)
  local balance = spaced(account.balance)
  local size = screen.textWidth(balance, 3) <= cardWidth - 36 and 3 or screen.textWidth(balance, 2) <= cardWidth - 36 and 2 or 1
  diamond(10, 26)
  screen.text(32, 34 - size * 4, balance, colors.white, size)

  if wide then
    button(4, 60, cardWidth, 17, "Send", function() start("send") end)
    button(4, 79, math.floor(cardWidth / 2) - 1, 17, "Add", function() start("add") end)
    button(5 + math.floor(cardWidth / 2), 79, math.ceil(cardWidth / 2) - 1, 17, "Take out", function() start("take") end)
  else
    button(4, 59, 34, 17, "Add", function() start("add") end)
    button(40, 59, 42, 17, "Take out", function() start("take") end)
    button(84, 59, 34, 17, "Send", function() start("send") end)
  end
end

-- Who to pay

local function found(account)
  local list = {}
  for _, person in ipairs(account.people) do
    if person.name:lower():find(search:lower(), 1, true) then list[#list + 1] = person end
  end
  return list
end

local function choose(name)
  payee = name
  show("amount")
end

local function drawPeople(account)
  local list = found(account)
  offset = math.max(0, math.min(offset, 36 + #list * 18 - screen.height))
  for i, person in ipairs(list) do
    local y = 36 + (i - 1) * 18 - offset
    if y > 18 and y < screen.height then
      screen.rect(4, y, screen.width - 8, 16, LINE)
      screen.rect(9, y + 6, 4, 4, person.online and colors.lime or colors.darkgray)
      screen.text(18, y + 4, fit(person.name, screen.width - 26), colors.white)
      zone(4, math.max(y, 36), screen.width - 8, 16 - math.max(0, 36 - y), function() choose(person.name) end)
    end
  end
  if #list == 0 then
    centered(#account.people == 0 and "Nobody else has been here" or "Nobody found", 0, screen.width, 60, colors.gray)
  end
  screen.rect(0, 0, screen.width, 35, PAGE)
  screen.text(5, 5, "Send to", colors.white)
  screen.rect(4, 17, screen.width - 8, 15, FIELD)
  screen.text(8, 20, search == "" and "Type a name" or search .. "_", search == "" and colors.gray or colors.white)
end

-- How much

local function press(account, pressed)
  sure, inNote = false, false
  if pressed == "All" then
    amount = tostring(available(account))
  elseif pressed == "<" then
    amount = amount:sub(1, -2)
  elseif #amount < 9 then
    amount = amount .. pressed
  end
  amount = amount:gsub("^0+", "")
end

local function finish(account)
  local count = tonumber(amount) or 0
  if count == 0 then
    phone.notify("Type how many first")
  elseif count > available(account) then
    phone.notify("You only have " .. spaced(available(account)))
  elseif mode == "send" and not sure then
    sure = true
  else
    if mode == "add" then bank.deposit(count)
    elseif mode == "take" then bank.withdraw(count)
    else bank.send(payee, count, note) end
    sound.play(16, "bell")
    show("home")
  end
end

local function drawAmount(account)
  local side = wide and math.floor(screen.width / 2) or screen.width
  screen.text(5, 5, fit(payee and "Send to " .. payee or TITLES[mode], side - 8), colors.white)
  screen.text(5, 16, (mode == "add" and "You carry " or "In the bank ") .. spaced(available(account)), colors.lightgray)
  local shown = amount == "" and "0" or spaced(tonumber(amount))
  local tooMuch = (tonumber(amount) or 0) > available(account)
  screen.rect(4, 27, side - 8, 24, FIELD)
  diamond(7, 31)
  local size = screen.textWidth(shown, 2) <= side - 36 and 2 or 1
  screen.text(side - 9 - screen.textWidth(shown, size), 39 - size * 4, shown, tooMuch and colors.red or amount == "" and colors.gray or colors.white, size)
  if mode == "send" then
    screen.rect(4, 54, side - 8, 15, FIELD)
    local text = note == "" and not inNote and "Add a note" or note .. (inNote and "_" or "")
    while screen.textWidth(text) > side - 16 do text = text:sub(2) end
    screen.text(8, 57, text, note == "" and not inNote and colors.gray or colors.white)
    zone(4, 54, side - 8, 15, function() inNote, sure = true, false end)
  end

  local label = mode == "add" and "Add" or mode == "take" and "Take out" or sure and "Tap again to send" or "Send"
  local bottom = wide and 74 or screen.height - 22
  button(4, bottom, side - 8, 19, label, function() finish(account) end)
  local x = wide and side or 4
  local top = wide and 5 or 73
  local width = math.floor((screen.width - x - 4) / 3)
  local height = math.min(26, math.floor(((wide and screen.height - 4 or bottom - 3) - top) / 4))
  for i, name in ipairs(KEYS) do
    button(x + (i - 1) % 3 * width, top + math.floor((i - 1) / 3) * height, width - 1, height - 1, name, function() press(account, name) end)
  end
end

function draw()
  zones = {}
  screen.clear(PAGE)
  local account = bank and bank.account()
  if not bank then
    centered("The bank opens on a", 0, screen.width, 50, colors.white)
    centered("phone in your hand.", 0, screen.width, 60, colors.white)
    centered("If it is, get the update", 0, screen.width, 78, colors.gray)
    centered("in the Store.", 0, screen.width, 88, colors.gray)
  elseif not account then
    centered("Loading...", 0, screen.width, screen.height / 2 - 6, colors.gray)
  elseif page == "home" then
    drawHome(account)
  elseif page == "people" then
    drawPeople(account)
  else
    drawAmount(account)
  end
end

function tap(x, y)
  for i = #zones, 1, -1 do
    local one = zones[i]
    if x >= one.x and x < one.x + one.width and y >= one.y and y < one.y + one.height then
      one.action()
      return
    end
  end
end

function scroll(steps)
  offset = offset - steps * 23
end

function drag(dx, dy)
  if page == "home" then offset = offset - dy end
end

function typed(text)
  if page == "people" and #search < 16 then
    search, offset = search .. text, 0
  elseif page == "amount" and inNote then
    if #note < MAX_NOTE then note = note .. text end
  elseif page == "amount" and text:match("^%d$") and bank.account() then
    press(bank.account(), text)
  end
end

function key(pressed)
  local account = bank and bank.account()
  if not account then return end
  if pressed == "backspace" then
    if page == "people" then search = search:sub(1, -2)
    elseif page == "amount" and inNote then note = note:sub(1, -2)
    elseif page == "amount" then press(account, "<") end
  elseif pressed == "enter" or pressed == "keypad.enter" then
    if page == "people" and #found(account) == 1 then choose(found(account)[1].name)
    elseif page == "amount" and inNote then inNote = false
    elseif page == "amount" then finish(account) end
  end
end

function back()
  if page == "home" then return false end
  show(page == "amount" and mode == "send" and "people" or "home")
  return true
end
