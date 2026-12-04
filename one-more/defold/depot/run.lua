-- Depot Nine preview of the existing ONE MORE 60-second sprint.
local M = { seconds = 60, bounds = 72, max_enemies = 28, max_shards = 50 }
local PI = math.pi
local sqrt, abs, sin, cos = math.sqrt, math.abs, math.sin, math.cos
local styles = {
    assault = { name = "Штурм", role = 0, power = 2, interval = .28, armor = 0, speed = 0 },
    endurance = { name = "Стойкость", role = 1, power = 0, interval = .36, armor = .38, speed = 0 },
    scavenge = { name = "Поиск", role = 2, power = 0, interval = .36, armor = 0, speed = .68 },
}
M.styles = styles

local function clamp(value, lower, upper) return math.max(lower, math.min(upper, value)) end
local function distance2(x, z) return x*x + z*z end

function M.prepare(layout)
    for _, box in ipairs(layout.obstacles) do
        box.c, box.s = cos(box.yaw * PI / 180), sin(box.yaw * PI / 180)
        box.hx, box.hz = box.width / 2, box.depth / 2
    end
    return layout
end

function M.free(layout, x, z, radius)
    for _, box in ipairs(layout.obstacles) do
        local dx, dz = x - box.x, z - box.z
        if abs(dx * box.c - dz * box.s) < box.hx + radius
            and abs(dx * box.s + dz * box.c) < box.hz + radius then
            return false
        end
    end
    return true
end

local function move(layout, x, z, dx, dz, r)
    local steps = math.max(1, math.ceil(math.max(abs(dx), abs(dz)) / .23))
    for _ = 1, steps do
        local nx = clamp(x + dx/steps, -M.bounds, M.bounds)
        local nz = clamp(z + dz/steps, -M.bounds, M.bounds)
        if M.free(layout, nx, z, r) then x = nx end
        if M.free(layout, x, nz, r) then z = nz end
    end
    return x, z
end
M.move = move

local function event(run, kind, value)
    run.events[#run.events+1] = {kind=kind, value=value}
end

function M.new(layout, base_health, base_power)
    return {layout = layout, hp = base_health, max_hp = base_health, power = base_power,
        state = "ready", elapsed = 0, x = 0, z = 0, angle = 0, kills = 0, xp = 0, score = 0, level = 1,
        next_level = 12, next_supply = false, wave_at = .35, shot_at = .15, invulnerable = 0,
        enemies = {}, shards = {}, events = {}, next_id = 0, spawn_index = 0, wave = 0, combo = 0,
        style = false, boss = false, pending = false}
end

local function choose_spawn(run)
    local best, score
    local preferred = run.style and styles[run.style].role
    local radius = 11 + math.min(run.level, 5) * .75
    local entries = run.layout.spawns
    for k=1,#entries do
        local index = (run.spawn_index+k-1) % #entries + 1
        local point = entries[index]
        local d = sqrt(distance2(point.x-run.x, point.z-run.z))
        if d >= 8.8 and d <= 23 and M.free(run.layout,point.x,point.z,.5) then
            local value = abs(d-radius) + (preferred and preferred ~= point.role and 5 or 0) + k*.004
            if not best or value < score then best, score = index, value end
        end
    end
    if best then
        run.spawn_index = best
        return entries[best]
    end
    for i=0,11 do
        local angle = (i + run.wave*.37) * PI/6
        local x = clamp(run.x + cos(angle)*radius,-71,71)
        local z = clamp(run.z + sin(angle)*radius,-71,71)
        if distance2(x-run.x,z-run.z) > 80 and M.free(run.layout,x,z,.5) then
            return {x=x,z=z,role=0}
        end
    end
end

local function add_enemy(run, x, z, kind)
    run.next_id = run.next_id + 1
    local stage = math.floor(run.level/5)
    local hp = (kind == "boss" and 95 or kind == "armored" and 21 or 12) + stage*5
    local enemy = {id=run.next_id,x=x,z=z,kind=kind,hp=hp,max_hp=hp,next_pulse=run.elapsed+3}
    run.enemies[#run.enemies+1] = enemy
    event(run,"enemy",enemy)
    return enemy
end

local function wave(run)
    if run.pending and run.elapsed >= run.pending.at then
        local point = run.pending
        run.pending = false
        if distance2(point.x-run.x,point.z-run.z) >= 36 then
            local cap = math.min(M.max_enemies-#run.enemies, 2 + math.floor(run.elapsed/13))
            for i=1,cap do
                local side = (i-1)*.86
                local x = clamp(point.x+side,-71,71)
                local z = clamp(point.z+(i%2)*.75,-71,71)
                if M.free(run.layout,x,z,.43) then
                    add_enemy(run,x,z,(run.level>=5 or run.elapsed>22) and i%2==0 and "armored" or "scout")
                end
            end
        end
        if #run.enemies < M.max_enemies and not run.boss and run.elapsed >= 45 then
            if distance2(point.x-run.x,point.z-run.z) >= 36 then
                run.boss = add_enemy(run,point.x,point.z,"boss")
            end
        end
    end
    if not run.pending and run.elapsed >= run.wave_at and #run.enemies < M.max_enemies then
        run.wave_at = run.elapsed + math.max(1.05, 2.45-run.elapsed*.023)
        local point = choose_spawn(run)
        if point then
            run.wave = run.wave + 1
            run.pending = {x=point.x,z=point.z,role=point.role,at=run.elapsed+.75}
            event(run,"warning",run.pending)
        end
    end
end

local function damage(run, value)
    local armor = run.style and styles[run.style].armor or 0
    run.hp = math.max(0,run.hp-value*(1-armor))
    event(run,"hurt",value)
end

local function advance_enemy(run, actor, dt)
    local x,z = run.x-actor.x,run.z-actor.z
    local d = sqrt(distance2(x,z))
    if actor.pulse then
        if run.elapsed >= actor.pulse.at then
            local a = actor.pulse
            local along, across = x*a.dx+z*a.dz, x*a.dz-z*a.dx
            if along>=0 and along<=7.5 and abs(across)<=1.25 then damage(run,26) end
            actor.pulse,actor.next_pulse = false,run.elapsed+4.3
        end
        return
    end
    if actor.kind=="boss" and d<7 and run.elapsed>=actor.next_pulse and d>.05 then
        actor.pulse={at=run.elapsed+1.05,dx=x/d,dz=z/d,x=actor.x,z=actor.z}
        event(run,"boss_warning",actor.pulse)
        return
    end
    if d>.06 then
        local speed = (actor.kind=="scout" and 3.6 or actor.kind=="armored" and 2.45 or 2.0)
        local step = math.min(d,dt*(speed+math.min(.9,run.elapsed*.016)+math.floor(run.level/5)*.25))
        local dx,dz = x/d*step,z/d*step
        local nx,nz = move(run.layout,actor.x,actor.z,dx,dz, .42)
        if distance2(nx-actor.x,nz-actor.z)<step*step*.04 then
            local side = actor.id%2==0 and 1 or -1
            nx,nz = move(run.layout,actor.x,actor.z,-dz*side,dx*side,.42)
        end
        actor.x,actor.z=nx,nz
        actor.dx,actor.dz=x/d,z/d
    end
    if run.invulnerable<=0 and distance2(run.x-actor.x,run.z-actor.z)<.84 then
        damage(run,actor.kind=="boss" and 17 or 11)
        run.invulnerable=.44
    end
end

local function line_clear(run,x,z)
    local dx,dz=x-run.x,z-run.z
    for i=1,10 do
        if not M.free(run.layout,run.x+dx*i/10,run.z+dz*i/10,.02) then return false end
    end
    return true
end

local function shoot(run)
    local target, best
    local range = run.style == "scavenge" and 12 or 10.3
    for i,actor in ipairs(run.enemies) do
        local d = distance2(actor.x-run.x,actor.z-run.z)
        if d <= range*range and (not best or d<best) and line_clear(run,actor.x,actor.z) then
            target,best=i,d
        end
    end
    if not target then
        run.shot_at=run.elapsed+.08
        return
    end
    local style = run.style and styles[run.style]
    run.shot_at=run.elapsed+(style and style.interval or .36)
    local actor=run.enemies[target]
    actor.hp=actor.hp-run.power-(style and style.power or 0)-math.floor(run.level/3)
    event(run,"shot",{x=actor.x,z=actor.z,actor=actor})
    if actor.hp<=0 then
        table.remove(run.enemies,target)
        event(run,"death",actor)
        run.kills=run.kills+1
        run.combo=math.min(20,run.combo+1)
        run.combo_until=run.elapsed+3
        run.score=run.score+(actor.kind=="boss" and 900 or 65)+run.combo*7
        run.xp=run.xp+1+(run.style=="assault" and run.kills%4==0 and 1 or 0)
        if #run.shards < M.max_shards then
            run.next_id=run.next_id+1
            local shard={id=run.next_id,x=actor.x,z=actor.z,at=run.elapsed}
            run.shards[#run.shards+1]=shard
            event(run,"shard",shard)
        end
        if actor.kind=="boss" then event(run,"boss_defeated",actor) end
    end
end

function M.required(level) return 8+level*4 end

function M.choose(run,key)
    if run.state~="choice" or not styles[key] then return false end
    run.style=key
    if key=="endurance" then run.hp=math.min(run.max_hp,run.hp+24) end
    run.state="running"
    return true
end

function M.step(run, dt, dx, dz)
    if run.state~="running" then return end
    dt=clamp(dt,0,.05)
    run.elapsed=math.min(M.seconds,run.elapsed+dt)
    if run.elapsed>=M.seconds then run.state="clear" return end
    local d=sqrt(distance2(dx,dz))
    if d>1 then dx,dz=dx/d,dz/d end
    local speed=6.9+(run.style and styles[run.style].speed or 0)
    run.x,run.z=move(run.layout,run.x,run.z,dx*speed*dt,dz*speed*dt,.43)
    run.invulnerable=run.invulnerable-dt
    if run.combo_until and run.elapsed>run.combo_until then run.combo=0 end
    wave(run)
    for _,actor in ipairs(run.enemies) do advance_enemy(run,actor,dt) end
    if run.hp<=0 then run.state="down" return end
    if run.elapsed>=run.shot_at then shoot(run) end
    local magnet=run.style=="scavenge" and 3.35 or 1.8
    for i=#run.shards,1,-1 do
        local shard=run.shards[i]
        local x,z=run.x-shard.x,run.z-shard.z
        local dist=sqrt(distance2(x,z))
        if dist<.63 or run.elapsed-shard.at>19 then
            if dist<.63 then
                run.xp=run.xp+(run.style=="scavenge" and 2 or 1)
                run.score=run.score+18
                event(run,"collect",shard)
            else event(run,"expire",shard) end
            table.remove(run.shards,i)
        elseif dist<magnet then
            shard.x,shard.z=shard.x+x/dist*dt*9,shard.z+z/dist*dt*9
        end
    end
    if run.elapsed>=run.next_level and run.xp>=M.required(run.level) then
        run.xp=run.xp-M.required(run.level)
        run.next_level=run.elapsed+12
        run.level=run.level+1
        run.hp=math.min(run.max_hp,run.hp+14)
        run.state="choice"
        event(run,"level",run.level)
    end
end

return M
