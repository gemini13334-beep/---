local Run = require("depot.run")
local function check(value,name)
    assert(value,name)
    print("PASS "..name)
end

local depot = Run.prepare({obstacles={{x=5,z=0,width=2,depth=7,yaw=34}},spawns={
    {x=0,z=-12,role=0},{x=12,z=0,role=1},{x=0,z=12,role=2},{x=-12,z=0,role=1},
}})
check(not Run.free(depot,5,0,.43) and Run.free(depot,0,0,.43),"rotated obstacle has a collision footprint")
local x,z=Run.move(depot,0,0,14,0,.43)
check(x<5 and z==0 and Run.free(depot,x,z,.43),"fast movement cannot pass through a depot obstacle")

local run=Run.new(depot,1000,9)
Run.step(run,.05,1,1)
check(run.elapsed==0 and run.x==0,"simulation waits for start")
run.state="running"
for _=1,8 do Run.step(run,.05,0,0) end
check(run.pending and #run.enemies==0,"wave is announced before actors appear")
local warning=run.pending
check((run.x-warning.x)^2+(run.z-warning.z)^2>=8.8^2,"warning starts at a safe distance")
for _=1,16 do Run.step(run,.05,0,0) end
check(#run.enemies>0,"announced enemies arrive")
run.state="paused"
local time=run.elapsed
Run.step(run,.05,1,0)
check(time==run.elapsed and run.x==0,"pause freezes run and movement")
run.state="choice"
check(not Run.choose(run,"invalid") and Run.choose(run,"scavenge") and run.state=="running","style choice validates input and resumes")
local shots,kills,real_boss=0,0,false
for tick=1,2000 do
    local angle=tick*.046
    Run.step(run,.04,math.cos(angle)*.42,math.sin(angle)*.42)
    for _,event in ipairs(run.events) do
        if event.kind=="shot" then shots=shots+1 end
        if event.kind=="death" then kills=kills+1 end
    end
    run.events={}
    if run.boss then real_boss=true end
    assert(#run.enemies<=Run.max_enemies and #run.shards<=Run.max_shards,"actor budget")
    if run.state=="choice" then Run.choose(run,"assault") end
    if run.state=="clear" then break end
end
check(run.elapsed==60 and run.state=="clear","sprint finishes at exactly 60 timed seconds")
check(shots>0 and kills>0 and run.level>1,"autofire, kills and experience work through one playthrough")
check(real_boss,"boss arrives in a 60-second run")

local arena=Run.prepare({obstacles={},spawns={{x=-12,z=0,role=1}}})
local trapped=Run.new(arena,125,1)
trapped.state="running"
trapped.wave_at=999
trapped.shot_at=999
local boss={kind="boss",id=1,x=2,z=0,hp=100,next_pulse=0}
trapped.enemies={boss}
Run.step(trapped,.05,0,0)
check(trapped.hp==125 and boss.pulse,"boss warning does not deal early damage")
for _=1,20 do Run.step(trapped,.05,0,0) end
check(trapped.hp==125,"player stays healthy during the warning")
for _=1,2 do Run.step(trapped,.05,0,0) end
check(trapped.hp==99 and not boss.pulse,"boss deals directional damage only when the warning resolves")
