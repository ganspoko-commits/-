extends SceneTree

var file: FileAccess
var failures := 0

func _initialize():
    call_deferred("_measure")

func _measure():
    file = FileAccess.open(OS.get_environment("PUPU_CSV"), FileAccess.WRITE)
    if not file:
        quit(1)
        return
    file.store_line("mass_kg,strength,agility,accel_s,sprint_mps,brake_m,turn_radius_m,jump_height_m,jump_distance_m,recovery_s,blend_s,stance_mm,contacts,impact_J,run_onset_s,sprint_onset_s,peak_momentum")
    for mass in [60,80,120]:
        for strength in [5,10,20]:
            for agility in [5,10,20]:
                await trial(mass, strength, agility)
    file.close()
    print("MATRIX failures ", failures)
    quit(1 if failures else 0)

func trial(mass: int, strength: int, agility: int):
    var g = load("res://main.tscn").instantiate()
    root.add_child(g)
    var m = g.motor
    m.position = Vector3(0,0.01,30)
    var row := {"version":1,"parameters":{},"characters":{"player":{"strength":strength,"agility":agility,"mass_kg":mass}}}
    if not m.configure(row, true):
        failures += 1
        g.queue_free()
        return
    for i in 45:
        await physics_frame
    g.controls._touch_run = true
    g.controls._move = Vector2.UP
    var ticks := 0
    var running := 0
    var sprinting := 0
    while m.speed < m.bio.sprint - 0.003 and ticks < 450:
        await physics_frame
        ticks += 1
        if g.pose.state == g.pose.State.RUN and running == 0:
            running = ticks
        if g.pose.state == g.pose.State.SPRINT and sprinting == 0:
            sprinting = ticks
    var top: float = m.speed
    var momentum: float = m.momentum.length()
    var blend: float = g.pose.last_blend
    for i in 26:
        await physics_frame
    var rig: Skeleton3D = g.pose._rig
    var anchors := {}
    var drift := 0.0
    var contacts := 0
    # Cover at least one full stride even for slow characters.
    for i in ceili(60.0 * 6.5 / top):
        await physics_frame
        for toe in g.pose._toes:
            var foot := rig.global_transform * rig.get_bone_global_pose(toe).origin
            if foot.y < 0.035:
                if not anchors.has(toe):
                    anchors[toe] = foot
                    contacts += 1
                drift = maxf(drift, (foot - anchors[toe]).slide(Vector3.UP).length())
            else:
                anchors.erase(toe)
    var start: Vector3 = m.position
    g.controls._jump = true
    var peak := 0.0
    for i in 120:
        await physics_frame
        peak = maxf(peak, m.position.y - start.y)
        if m.landed:
            break
    var distance: float = start.z - m.position.z
    var recovery := 0
    while m.recovery > 0 and recovery < 120:
        await physics_frame
        recovery += 1
    var heading: Vector3 = m.travel
    g.controls._move = Vector2.RIGHT
    await physics_frame
    var angle: float = heading.angle_to(m.travel)
    var radius: float = heading.length() / (60.0 * maxf(angle, 0.00001))
    for i in 160:
        await physics_frame
        if m.travel.x >= top - 0.005:
            break
    start = m.position
    g.controls._move = Vector2.ZERO
    for i in 400:
        await physics_frame
        if m.speed < 0.001:
            break
    var braking := start.distance_to(m.position)
    if absf(peak - m.bio.height) > 0.015 or absf(top - m.bio.sprint) > 0.005 or contacts == 0 or m.speed > 0.005 or angle <= 0 or recovery == 0 or running == 0 or sprinting <= running:
        failures += 1
        print("FAIL ", mass, " ", strength, " ", agility)
    var values := PackedStringArray()
    for x in [mass,strength,agility,ticks/60.0,top,braking,radius,peak,distance,recovery/60.0,blend,drift*1000,contacts,m.impact_energy,running/60.0,sprinting/60.0,momentum]:
        values.append(str(snappedf(x,0.0001)))
    file.store_csv_line(values)
    file.flush()
    g.queue_free()
    await physics_frame
