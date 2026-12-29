-- request: a list of my friends that I can add to and tap to delete
-- name: Friends

local names, writing = {}, ""
for i = 1, storage.get("count", 0) do
  names[i] = storage.get("name" .. i, "")
end

local function save()
  storage.set("count", #names)
  for i, name in ipairs(names) do
    storage.set("name" .. i, name)
  end
end

local function add()
  if writing ~= "" and #names < 12 then
    names[#names + 1] = writing
    writing = ""
    save()
  end
end

function draw()
  screen.clear(colors.purple)
  screen.rect(4, 4, 80, 18, colors.black)
  screen.text(8, 9, writing .. "_", colors.white)
  screen.button(88, 4, 30, 18, "Add")
  for i, name in ipairs(names) do
    screen.text(8, 16 + i * 12, i .. ". " .. name, colors.white)
  end
end

function typed(text)
  if #writing < 14 then writing = writing .. text end
end

function key(name)
  if name == "backspace" then
    writing = writing:sub(1, -2)
  elseif name == "enter" then
    add()
  end
end

function tap(x, y)
  if x >= 88 and y >= 4 and y < 22 then
    add()
  else
    local i = math.floor((y - 16) / 12)
    if names[i] then
      table.remove(names, i)
      save()
    end
  end
end
