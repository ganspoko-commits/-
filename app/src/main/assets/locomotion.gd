extends Node3D
const Motor = preload("res://motor.gd")
@onready var body: Motor = get_parent()
enum State { IDLE, START, WALK, RUN, SPRINT, STOP, TURN, CROUCH, CROUCH_WALK,
    JUMP_TAKEOFF, AIRBORNE, FALLING, LANDING }
var last_blend := 0.0
var state := State.IDLE
var age := 0.0
var gait := "walk"
var _last_speed := 0.0
var _lean := Vector3.ZERO
var _air_time := 0.0
var _legs: Array[Node3D] = []
var _arms: Array[Node3D] = []
var _phase := 0.0
var _anim: AnimationPlayer
var _entry_rate := 1.0
var _strides := {}
var _clips := {}
var _asset_model: Node3D

func _ready() -> void:
    if _load_asset():
        return
    var white := Color(0.82, 0.85, 0.88)
    var dark := Color(0.25, 0.29, 0.34)
    _part(self, Vector3(0, 1.22, 0), Vector3(0.42, 0.55, 0.26), white)
    _part(self, Vector3(0, 0.94, 0), Vector3(0.34, 0.20, 0.25), dark)
    _part(self, Vector3(0, 1.65, 0), Vector3(0.24, 0.28, 0.24), white)
    _part(self, Vector3(0, 1.67, -0.13), Vector3(0.18, 0.08, 0.025), dark)
    for side in [-1, 1]:
        var leg := Node3D.new()
        leg.position = Vector3(side * 0.11, 0.88, 0)
        self.add_child(leg)
        _legs.append(leg)
        _part(leg, Vector3(0, -0.38, 0), Vector3(0.16, 0.74, 0.17), white)
        _part(leg, Vector3(0, -0.80, -0.06), Vector3(0.18, 0.13, 0.29), dark)
        var arm := Node3D.new()
        arm.position = Vector3(side * 0.29, 1.43, 0)
        self.add_child(arm)
        _arms.append(arm)
        _part(arm, Vector3(0, -0.29, 0), Vector3(0.15, 0.58, 0.16), white)

func _part(parent: Node3D, pos: Vector3, size: Vector3, color: Color) -> void:
    var mesh := BoxMesh.new()
    mesh.size = size
    var visual := MeshInstance3D.new()
    visual.mesh = mesh
    visual.material_override = _material(color)
    visual.position = pos
    parent.add_child(visual)

func _material(color: Color) -> StandardMaterial3D:
    var m := StandardMaterial3D.new()
    m.albedo_color = color
    m.roughness = 0.7
    return m


func _load_asset() -> bool:
    # Explicit manifest avoids Android asset directory enumeration differences.
    var manifest := FileAccess.open("res://kinemiq/manifest.json", FileAccess.READ)
    if manifest == null:
        return false
    var parsed: Variant = JSON.parse_string(manifest.get_as_text())
    if not parsed is Array:
        return false
    var files: Array = parsed
    var model_path := ""
    for file in files:
        if "mannequin" in String(file).to_lower():
            model_path = "res://kinemiq/" + String(file)
            break
    if model_path.is_empty():
        return false
    var scene := load(model_path) as PackedScene
    if scene == null:
        return false
    _asset_model = scene.instantiate() as Node3D
    self.add_child(_asset_model)
    _asset_model.rotation.y = PI
    var skeleton := _find_skeleton(_asset_model)
    if skeleton == null:
        push_error("KinemIQ: skeleton missing")
        _asset_model.queue_free()
        _asset_model = null
        return false
    _anim = _find_anim(_asset_model)
    if _anim == null:
        push_error("KinemIQ: merged animation player missing")
        _asset_model.queue_free()
        _asset_model = null
        return false
    _strides = JSON.parse_string(FileAccess.get_file_as_string("res://kinemiq/strides.json"))
    _ray.exclude = [body.get_rid()]
    _ray.collision_mask = body.collision_mask
    _rig = skeleton
    _toes = [skeleton.find_bone("ball_l"), skeleton.find_bone("ball_r")]
    _anim.mixer_applied.connect(_ground_pose)
    _anim.callback_mode_process = AnimationMixer.ANIMATION_CALLBACK_MODE_PROCESS_PHYSICS
    for clip in _anim.get_animation_list():
        if clip != "RESET":
            var key := String(clip).to_lower().get_file()
            _clips[key] = String(clip)
            var animation := _anim.get_animation(clip)
            animation.loop_mode = Animation.LOOP_NONE if key in ["jump_take_off", "jump_landing"] else Animation.LOOP_LINEAR
    _anim.play(_choose_clip("idle", false))
    return true

# Apply a bounded offset to the visual only. The capsule owns world travel.
# ball_l/r pivots are about 15 mm above the sole in the standing GLB.
const FootSolver = preload("res://foot_solver.gd")
var anchors := {}
var _corrections := {}
var _rig: Skeleton3D
var _toes: Array[int] = []
var _ray := PhysicsRayQueryParameters3D.new()
var _heights := {}
var _lowering := 0.0

func _surface(world: Vector3) -> float:
    var origin := Vector3(world.x, body.global_position.y, world.z)
    _ray.from = origin + Vector3.UP * 0.40
    _ray.to = origin + Vector3.DOWN * 0.48
    var result := body.get_world_3d().direct_space_state.intersect_ray(_ray)
    if result.is_empty() or result.normal.y < 0.65:
        return 0.0
    var gap: float = result.position.y - global_position.y
    return gap if absf(gap) > 0.008 else 0.0


func _ground_pose() -> void:
    var previous := _asset_model.position
    _asset_model.position = Vector3.ZERO
    if not _supported():
        anchors.clear()
        _corrections.clear()
        _lowering = 0.0
        return
    var lowest := INF
    var sum := Vector3.ZERO
    var lower := 0.0
    var higher := 0.0
    var offset := previous.slide(Vector3.UP)
    var cycling := _strides.has(String(_anim.assigned_animation)) and body.bio.p.foot_lock > 0.5
    for toe in _toes:
        var world := _rig.global_transform * _rig.get_bone_global_pose(toe).origin
        var height := world.y - global_position.y
        lowest = minf(lowest, height)
        if cycling and height < (body.bio.p.release if anchors.has(toe) else body.bio.p.contact):
            if not anchors.has(toe):
                anchors[toe] = world + global_basis * offset
            sum += (anchors[toe] - world).slide(Vector3.UP)
        else:
            anchors.erase(toe)
    if not anchors.is_empty():
        offset = (global_basis.inverse() * sum / anchors.size()).limit_length(body.bio.p.anchor_cap)
    else:
        offset = offset.move_toward(Vector3.ZERO, 0.012)
    for toe in _toes:
        var world := _rig.global_transform * _rig.get_bone_global_pose(toe).origin
        var sample := world + global_basis * offset
        if anchors.has(toe):
            sample += (anchors[toe] - sample).slide(Vector3.UP).limit_length(body.bio.p.foot_cap)
        var ground := _surface(sample)
        if body.speed > body.bio.p.idle_speed and not body.slope and not anchors.has(toe):
            var ahead := _surface(sample + body.travel.limit_length(1.5) * 0.045)
            if ahead > ground + 0.12:
                ground = ahead
        _heights[toe] = ground
        higher = maxf(higher, ground)
        if world.y - global_position.y < 0.09:
            lower = minf(lower, ground)
    # Share the vertical drop between pelvis and leg. A straight
    # knee cannot reach a lower tread by rotating the shin alone.
    _lowering = move_toward(_lowering, maxf(maxf(-0.21, lower), higher - 0.39), 0.048)
    offset.y = clampf(0.015 - lowest, 0.0, 0.05) + _lowering
    _asset_model.position = offset
    for toe in _toes:
        var world := _rig.global_transform * _rig.get_bone_global_pose(toe).origin
        var residual := Vector3.ZERO
        if anchors.has(toe):
            residual = (anchors[toe] - world).slide(Vector3.UP).limit_length(body.bio.p.foot_cap)
        var vertical: float = _heights[toe] - _lowering
        residual.y = clampf(vertical, -0.16, 0.43)
        var last: Vector3 = _corrections.get(toe, Vector3.ZERO)
        var adaptation := body.bio.ik_scale * get_physics_process_delta_time()
        var correction := last.slide(Vector3.UP).move_toward(residual.slide(Vector3.UP), body.bio.p.ik_rate * adaptation)
        correction.y = move_toward(last.y, residual.y, body.bio.p.ik_vertical * adaptation)
        _corrections[toe] = correction
        FootSolver.adjust(_rig, toe, correction)

func _find_skeleton(node: Node) -> Skeleton3D:
    if node is Skeleton3D:
        return node as Skeleton3D
    for child in node.get_children():
        var found := _find_skeleton(child)
        if found != null:
            return found
    return null

func _find_anim(node: Node) -> AnimationPlayer:
    if node is AnimationPlayer:
        return node as AnimationPlayer
    for child in node.get_children():
        var found := _find_anim(child)
        if found != null:
            return found
    return null

func _choose_clip(wanted: String, moving: bool) -> String:
    var key := ""
    match wanted:
        "idle": key = "idle_relaxed"
        "walk": key = "walk_forwards"
        "run": key = "run_jog_forwards"
        "sprint": key = "run_sprint"
        "crouch": key = "walk_crouched_forwards" if moving else "idle_crouching"
        "jump": key = "jump_in_the_air"
        "takeoff": key = "jump_take_off"
        "land": key = "jump_landing"
    return _clips.get(key, "")


func reset() -> void:
    state = State.IDLE
    age = 0.0
    _air_time = 0.0
    anchors.clear()
    _corrections.clear()
    _lowering = 0.0
    _lean = Vector3.ZERO
    _last_speed = 0.0
    gait = "walk"

func _supported() -> bool:
    return body.is_on_floor() or body.climbing

func _next(direction: Vector3, turning: bool) -> State:
    if not _supported():
        if body.jumped or (state == State.JUMP_TAKEOFF and age < body.bio.transition * body.bio.p.launch_fraction and body.velocity.y > 0):
            return State.JUMP_TAKEOFF
        return State.FALLING if body.velocity.y < -0.5 else State.AIRBORNE
    if body.landed and _air_time > 0.12:
        return State.LANDING
    if state == State.LANDING and body.recovery > 0.0:
        return State.LANDING
    if body._crouch:
        return State.CROUCH_WALK if body.speed > body.bio.p.idle_speed else State.CROUCH
    if turning:
        return State.TURN
    if body.speed < body.bio.p.idle_speed:
        return State.IDLE
    if direction.is_zero_approx():
        return State.STOP
    if _last_speed < body.bio.p.idle_speed or (state == State.START and age < body.bio.transition * body.bio.p.start_fraction):
        return State.START
    if gait == "sprint":
        return State.SPRINT
    return State.RUN if gait == "run" else State.WALK

func tick(delta: float, direction: Vector3) -> void:
    if _supported() and (body.climbing or absf(body.height_delta) > 0.085):
        position.y = clampf(position.y - body.height_delta, -0.20, 0.20)
    position.y = lerpf(position.y, 0, 1.0 - exp(-22.0 * delta))
    var moving: bool = body.speed > body.bio.p.idle_speed and _supported()
    var facing := body.travel
    if _supported() and direction.length() > 0.05 and (moving or _last_speed > 0.05):
        facing = direction
    var error := 0.0
    if facing.length() > 0.05:
        var target := atan2(-facing.x, -facing.z)
        error = angle_difference(rotation.y, target)
        var angular := body.bio.turn
        if not _supported():
            angular *= body.bio.p.air_turn
        elif body.speed > body.bio.walk:
            angular = minf(angular, body.bio.grip / body.speed)
        rotation.y = rotate_toward(rotation.y, target, delta * angular)
    # Hysteresis prevents stick noise around gait boundaries from restarting clips.
    if body.speed > lerpf(body.bio.run, body.bio.sprint, body.bio.p.gait_down if gait == "sprint" else body.bio.p.gait_up):
        gait = "sprint"
    elif body.speed > lerpf(body.bio.walk, body.bio.run, body.bio.p.gait_down if gait != "walk" else body.bio.p.gait_up):
        gait = "run"
    else:
        gait = "walk"
    age += delta
    var next := _next(direction, absf(error) > (body.bio.p.turn_exit if state == State.TURN else body.bio.p.turn_enter))
    if next != state:
        state = next
        age = 0.0
    _last_speed = body.speed
    _air_time = 0.0 if _supported() else _air_time + delta
    if _anim == null:
        _fallback(delta, moving)
        return
    var local := global_basis.inverse() * body.acceleration.limit_length(25)
    var tilt: Vector3 = Vector3(local.z, 0, -local.x) * body.bio.p.lean * body.bio.p.inertia
    if state == State.TURN:
        tilt.z += clampf(error, -1.0, 1.0) * 0.035
    _lean = _lean.lerp(tilt if _supported() else Vector3.ZERO, 1.0 - exp(-3.25 * delta / body.bio.transition))
    _asset_model.quaternion = Basis.from_euler(_lean).get_rotation_quaternion() * Quaternion(Vector3.UP, PI)
    _animate_asset(moving)

func _fallback(delta: float, moving: bool) -> void:
    _phase += delta * (12.0 if body.speed > 2.0 else 7.0) if moving else 0.0
    var swing := sin(_phase) * (0.85 if body.speed > 2.0 else 0.5) if moving else 0.0
    for i in range(_legs.size()):
        var sign_value := 1.0 if i == 0 else -1.0
        _legs[i].rotation.x = lerpf(_legs[i].rotation.x, swing * sign_value, minf(delta * 15, 1))
        _arms[i].rotation.x = lerpf(_arms[i].rotation.x, -swing * sign_value, minf(delta * 15, 1))
    scale.y = lerpf(scale.y, 0.66 if body._crouch else 1.0, minf(delta * 12, 1))

func _animate_asset(moving: bool) -> void:
    var wanted := "idle"
    match state:
        State.JUMP_TAKEOFF: wanted = "takeoff"
        State.AIRBORNE, State.FALLING: wanted = "jump"
        State.LANDING: wanted = "land" if not moving and not body._crouch else ("crouch" if body._crouch else gait)
        State.CROUCH, State.CROUCH_WALK: wanted = "crouch"
        State.START, State.WALK, State.RUN, State.SPRINT, State.STOP, State.TURN:
            wanted = gait if moving else "idle"
    var clip := _choose_clip(wanted, moving)
    if clip.is_empty():
        return
    var rate := 1.0
    if _strides.has(clip):
        rate = maxf(body.speed, body.bio.p.idle_speed) * body.bio.p.stride_rate * _anim.get_animation(clip).length / float(_strides[clip])
    elif wanted == "land":
        rate = _anim.get_animation(clip).length / maxf(body.recovery, body.bio.p.recovery_min)
    if _anim.assigned_animation != clip:
        var sync := _strides.has(clip) and _strides.has(String(_anim.assigned_animation)) and _anim.is_playing()
        var phase := _anim.current_animation_position / _anim.current_animation_length if sync else 0.0
        var blend := body.bio.blend_time(body.momentum, phase)
        if wanted == "takeoff" or wanted == "land":
            blend *= body.bio.p.blend_jump
        last_blend = blend
        _entry_rate = rate
        _anim.play(clip, blend, rate)
        if sync:
            _anim.seek(phase * _anim.get_animation(clip).length, false)
    _anim.speed_scale = rate / _entry_rate

func verify_animations() -> bool:
    if _anim == null:
        return false
    var skeleton := _find_skeleton(_asset_model)
    for state in ["idle", "walk", "run", "sprint", "jump", "takeoff", "land", "crouch"]:
        for moving in ([true, false] if state == "crouch" else [true]):
            var clip := _choose_clip(state, moving)
            if clip.is_empty():
                push_error("Missing exact animation: " + state)
                return false
            _anim.play(clip)
            _anim.advance(0.0)
            var before: Array[Quaternion] = []
            for bone in range(skeleton.get_bone_count()):
                before.append(skeleton.get_bone_pose_rotation(bone))
            _anim.advance(minf(0.2, _anim.get_animation(clip).length * 0.5))
            var changed := false
            for bone in range(skeleton.get_bone_count()):
                if absf(before[bone].dot(skeleton.get_bone_pose_rotation(bone))) < 0.99999:
                    changed = true
            if not changed:
                push_error("No bone motion: " + clip)
                return false
    return true
