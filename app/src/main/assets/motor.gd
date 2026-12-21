extends CharacterBody3D
const Model = preload("res://biomechanics.gd")
@export var actor_id := "player"
var bio := Model.new()
var pending: Model
var momentum := Vector3.ZERO
var kinetic_energy := 0.0
var impact_energy := 0.0
var recovery := 0.0
var turn_radius := 0.0
var _vertical := 0.0

func configure(row: Dictionary, initial := false) -> bool:
    var candidate := Model.new(actor_id, row)
    if candidate.stats == null or candidate.version <= bio.version and not initial:
        return false
    if initial:
        bio = candidate
        _limits()
    else:
        pending = candidate
    return true

func _limits() -> void:
    floor_snap_length = bio.p.snap
    floor_max_angle = deg_to_rad(bio.p.slope_deg)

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
    add_to_group("pupu_motors")
    floor_constant_speed = true
    bio = Model.new(actor_id)
    bio.version = 0
    _limits()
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
    _vertical = 0.0
    recovery = 0.0
    momentum = Vector3.ZERO
    kinetic_energy = 0.0
    impact_energy = 0.0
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
    if pending and grounded and velocity.is_zero_approx() and direction.is_zero_approx() and recovery <= 0.0 and not jump and buffer <= 0:
        bio = pending
        pending = null
        _limits()
    recovery = maxf(0.0, recovery - delta)
    grace = bio.p.coyote if grounded else maxf(0.0, grace - delta)
    buffer = bio.p.buffer if jump else maxf(0.0, buffer - delta)
    jumped = (jump or buffer > 0) and (grounded or grace > 0)
    var planar := velocity.slide(Vector3.UP)
    if grounded and not jumped:
        planar = _steer(planar, direction, fast, delta)
    elif not direction.is_zero_approx() and not planar.is_zero_approx():
        # Rotate only. Air input cannot create horizontal speed.
        var steering: float = bio.p.air_steer * bio.accel * delta / planar.length()
        var angle := planar.signed_angle_to(direction, Vector3.UP)
        planar = planar.rotated(Vector3.UP, clampf(angle, -steering, steering))
    velocity.x = planar.x
    velocity.z = planar.z
    _step_window = maxf(0.0, _step_window - delta)
    if jumped:
        _step_window = 0.0
        # Convert a bounded fraction of actual run-up energy at takeoff.
        var efficiency := clampf(bio.p.jump_runup * bio.stats.agility / bio.p.agility_ref, 0.0, 0.35)
        var converted := minf(planar.length_squared() * efficiency, maxf(0.0, 2.0 * bio.p.gravity * bio.p.jump_max - bio.launch * bio.launch))
        _vertical = sqrt(bio.launch * bio.launch + converted)
        if planar.length_squared() > 0.000001:
            planar *= sqrt(maxf(0.0, 1.0 - converted / planar.length_squared()))
            velocity.x = planar.x
            velocity.z = planar.z
        buffer = 0.0
        grace = 0.0
    var vy_before := _vertical
    if jumped or not grounded:
        # Midpoint integration gives the ballistic displacement over the tick.
        velocity.y = _vertical - 0.5 * bio.p.gravity * delta
        _vertical -= bio.p.gravity * delta
    else:
        _vertical = 0.0
        velocity.y = 0.0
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

    if landed and _vertical < 0:
        # Contact lies inside the tick. Use the actual fall distance, not
        # the velocity extrapolated to the end of the tick below the floor.
        var impact_squared := maxf(0.0, vy_before * vy_before - 2.0 * bio.p.gravity * height_delta)
        impact_energy = 0.5 * bio.stats.mass_kg * impact_squared
        recovery = bio.recovery_time(impact_energy) * bio.p.landing_fraction
    if is_on_floor() or is_on_ceiling():
        _vertical = 0.0
    var actual := get_real_velocity().slide(Vector3.UP)
    acceleration = (actual - travel) / delta
    travel = actual
    speed = get_real_velocity().length() if slope else travel.length()

    momentum = bio.stats.mass_kg * get_real_velocity()
    kinetic_energy = bio.energy(get_real_velocity())

func _steer(planar: Vector3, direction: Vector3, fast: bool, delta: float) -> Vector3:
    var v := planar.length()
    var target := bio.target(direction.length(), fast, _crouch)
    var drive: float = bio.p.recovery_drive if recovery > 0 else 1.0
    var heading := direction.normalized() if v < 0.0001 else planar.normalized()
    var yaw := 0.0
    if target > 0 and v > 0.0001:
        var angle := heading.signed_angle_to(direction, Vector3.UP)
        if heading.dot(direction) < -0.85:
            # Brake to rest before reversing, instead of tracing a U-turn.
            target = 0.0
        else:
            var rate := minf(bio.turn, bio.grip / v)
            yaw = clampf(angle, -rate * delta, rate * delta)
            heading = heading.rotated(Vector3.UP, yaw)
    turn_radius = v * delta / absf(yaw) if absf(yaw) > 0.00001 else 0.0
    var limit := bio.accel * drive if target > v else bio.brake
    # Longitudinal and lateral accelerations share a friction circle.
    var lateral := v * yaw / delta
    var available := sqrt(maxf(0, bio.grip * bio.grip - lateral * lateral))
    var next := move_toward(v, target, minf(limit, available) * delta)
    return planar.move_toward(heading * next, bio.grip * delta)

# Like SimpleFPSController (CC0), require a walkable surface below.
# The rounded capsule sees the upper lip as a wall while rolling off it.
# Accept that lip only during snap, never during horizontal movement.
func _follow_tread() -> void:
    var start := global_position + Vector3.UP * 0.02
    var ray := PhysicsRayQueryParameters3D.create(start, global_position + Vector3.DOWN * float(bio.p.step_height), collision_mask, [get_rid()])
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
    var lift := Vector3.UP * float(bio.p.step_height)
    if test_move(start, lift):
        return
    var raised := start.translated(lift)
    var reach := motion + motion.normalized() * _capsule.radius
    if test_move(raised, reach):
        return
    if not test_move(raised.translated(reach), -lift, hit):
        return
    var height := lift.y + hit.get_travel().y
    if height > 0.01 and height <= bio.p.step_height and hit.get_normal().y > 0.9:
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
