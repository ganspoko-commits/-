extends CharacterBody3D
const COYOTE := 0.10
const BUFFER := 0.15
var climbing := false
var _step_window := 0.0
var height_delta := 0.0
var slope := false
var grace := 0.0
var buffer := 0.0
var landed := false
var jumped := false
var travel := Vector3.ZERO
var acceleration := Vector3.ZERO
var speed := 0.0
var _capsule: CapsuleShape3D
var _collider: CollisionShape3D
var _crouch := false

func _ready() -> void:
    floor_constant_speed = true
    floor_snap_length = 0.35
    floor_max_angle = deg_to_rad(48)
    _capsule = CapsuleShape3D.new()
    _capsule.radius = 0.28
    _capsule.height = 1.8
    _collider = CollisionShape3D.new()
    _collider.shape = _capsule
    _collider.position.y = 0.9
    add_child(_collider)

    respawn()

func respawn() -> void:
    position = Vector3(0, 0.1, 0)
    velocity = Vector3.ZERO
    grace = 0.0
    buffer = 0.0
    climbing = false
    _step_window = 0.0
    height_delta = 0.0
    travel = Vector3.ZERO
    acceleration = Vector3.ZERO
    speed = 0.0
    landed = false
    jumped = false

func tick(delta: float, direction: Vector3, fast: bool, low: bool, jump: bool) -> void:
    _set_crouch(low)
    var grounded := is_on_floor()
    var previous_height := global_position.y
    grace = COYOTE if grounded else maxf(0.0, grace - delta)
    buffer = BUFFER if jump else maxf(0.0, buffer - delta)
    var planar := velocity.slide(Vector3.UP)
    var limit := 1.0 if _crouch else (6.0 if fast else 1.45)
    var target := direction * limit
    var force := 20.0 if target.length_squared() > planar.length_squared() else 24.0
    if planar.dot(target) < 0:
        force = 32.0
    if not grounded:
        force = 7.0 if not direction.is_zero_approx() else 1.0
    planar = planar.move_toward(target, force * delta)
    velocity.x = planar.x
    velocity.z = planar.z
    _step_window = maxf(0.0, _step_window - delta)
    jumped = buffer > 0.0 and grace > 0.0
    if jumped:
        _step_window = 0.0
        velocity.y = 5.2
        buffer = 0.0
        grace = 0.0
    elif not grounded:
        velocity.y -= 9.8 * delta
    else:
        velocity.y = 0
        _try_step(planar * delta)
    move_and_slide()
    if grounded and not jumped and not is_on_floor() and velocity.y <= 0.0 and global_position.y <= previous_height + 0.001:
        _follow_tread()
    # The capsule can briefly lose floor contact as its round edge
    # crosses a verified riser. Keep the gait, but continue real gravity.
    height_delta = global_position.y - previous_height
    climbing = _step_window > 0.0
    landed = not grounded and is_on_floor() and not climbing
    slope = is_on_floor() and get_floor_normal().y > 0.68 and get_floor_normal().y < 0.995

    var actual := get_real_velocity().slide(Vector3.UP)
    acceleration = (actual - travel) / delta
    travel = actual
    speed = get_real_velocity().length() if slope else travel.length()

# Like SimpleFPSController (CC0), require a walkable surface below.
# The rounded capsule sees the upper lip as a wall while rolling off it.
# Accept that lip only during snap, never during horizontal movement.
func _follow_tread() -> void:
    var start := global_position + Vector3.UP * 0.02
    var ray := PhysicsRayQueryParameters3D.create(start, global_position + Vector3.DOWN * 0.33, collision_mask, [get_rid()])
    var below := get_world_3d().direct_space_state.intersect_ray(ray)
    if below.is_empty() or below.normal.y < 0.98:
        return
    var angle := floor_max_angle
    floor_max_angle = deg_to_rad(89)
    apply_floor_snap()
    floor_max_angle = angle

# Probe a complete up / forward / down path before lifting the capsule.
# Horizontal displacement still happens only in move_and_slide.
func _try_step(motion: Vector3) -> void:
    if motion.is_zero_approx():
        return
    var start := global_transform
    var hit := KinematicCollision3D.new()
    if not test_move(start, motion, hit) or hit.get_normal().y > 0.65:
        return
    var lift := Vector3.UP * 0.33
    if test_move(start, lift):
        return
    var raised := start.translated(lift)
    var reach := motion + motion.normalized() * _capsule.radius
    if test_move(raised, reach):
        return
    if not test_move(raised.translated(reach), -lift, hit):
        return
    var height := lift.y + hit.get_travel().y
    if height > 0.01 and height <= 0.32 and hit.get_normal().y > 0.9:
        _step_window = 0.17
        global_position.y += height
        velocity.y = 0.0

func _set_crouch(on: bool) -> void:
    if on == _crouch:
        return
    if not on:
        var probe := CapsuleShape3D.new()
        probe.radius = _capsule.radius
        probe.height = 1.8
        var query := PhysicsShapeQueryParameters3D.new()
        query.shape = probe
        query.transform = Transform3D(Basis.IDENTITY, global_position + Vector3.UP * 0.92)
        query.exclude = [get_rid()]
        if not get_world_3d().direct_space_state.intersect_shape(query, 1).is_empty():
            return
    _crouch = on
    _capsule.height = 1.2 if on else 1.8
    _collider.position.y = _capsule.height / 2.0
