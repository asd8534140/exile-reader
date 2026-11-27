-- Emit JSON lines from a trusted, pinned PoB data checkout.
local root, stage = arg[1], arg[2]
local function read(path)
    return assert(loadfile(root .. "/" .. path))()
end
local function q(s)
    return '"' .. tostring(s):gsub('[%z\1-\31\\"]', function(c)
        if c == '\\' or c == '"' then return '\\' .. c end
        return ('\\u%04x'):format(c:byte())
    end) .. '"'
end
local function emit(...)
    local row = {...}
    for i, value in ipairs(row) do row[i] = q(value) end
    print("[" .. table.concat(row, ",") .. "]")
end

if stage == "tree" then
    local tree = read("src/TreeData/3_30/tree.lua")
    for i, class in ipairs(tree.classes) do
        emit("class", i - 1, class.name)
        for _, asc in ipairs(class.ascendancies or {}) do
            if asc.id and asc.name then emit("ascendancy", asc.id, asc.name) end
        end
    end
    for _, asc in pairs(tree.alternate_ascendancies or {}) do
        if asc.id and asc.name then emit("alternate_ascendancy", asc.id, asc.name) end
    end
    for id, node in pairs(tree.nodes) do
        if node.name and tonumber(id) then
            assert(not node.skill or tostring(node.skill) == tostring(id), tostring(id))
            local kind = node.isKeystone and "keystone" or node.isMastery and "mastery"
                or node.ascendancyName and "ascendancy_node" or "passive"
            emit(kind, id, node.name)
            for i, stat in ipairs(node.stats or {}) do
                emit("passive_effect", id, i, stat)
            end
            for _, mastery in ipairs(node.masteryEffects or {}) do
                for i, stat in ipairs(mastery.stats or {}) do
                    emit("mastery_effect", id, mastery.effect, i, stat)
                end
            end
        end
    end
elseif stage == "gems" then
    for key, gem in pairs(read("src/Data/Gems.lua")) do
        if gem.name then
            emit(gem.tags and gem.tags.support and "support_gem" or "skill_gem",
                key, gem.grantedEffectId or "", gem.variantId or "",
                gem.gameId or "", gem.name, gem.baseTypeName or gem.name)
        end
    end
elseif stage == "items" then
    local bases = {}
    for i = 3, #arg do
        local path = arg[i]
        if path:find("/Bases/", 1, true) then
            read(path)(bases)
        else
            for key, text in ipairs(read(path)) do
                if type(text) == "string" then emit("unique", path, key, text) end
            end
        end
    end
    for name, base in pairs(bases) do
        emit("base", base.baseId or "", base.type or "", name)
    end
elseif stage == "stat_descriptions" then
    local descriptions = read("src/Data/StatDescriptions/stat_descriptions.lua")
    for group_index, group in ipairs(descriptions) do
        if type(group) == "table" and group.stats then
            for variant_index, variant in ipairs(group[1] or {}) do
                if variant.text then
                    local limits = {}
                    for i, limit in ipairs(variant.limit or {}) do
                        limits[i] = tostring(limit[1]) .. ":" .. tostring(limit[2])
                    end
                    emit("item_template", group_index .. ":" .. variant_index,
                        table.concat(group.stats, " "), table.concat(limits, " "), variant.text)
                end
            end
        end
    end
else
    error("Unsupported extraction stage " .. tostring(stage))
end
