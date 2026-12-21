extends Node3D
const PLATFORM_SIZE := 100.0
const FALL_LIMIT := -25.0
var _camera: Camera3D
var _pivot: Node3D
var _arm: SpringArm3D
var _sun: DirectionalLight3D
var _fps_label: Label
var _player: CharacterBody3D
var _capsule: CapsuleShape3D
var _collider: CollisionShape3D
var _model: Node3D
var _legs: Array[Node3D] = []
var _arms: Array[Node3D] = []
var _yaw := 0.0
var _pitch := -0.35
var _phase := 0.0
var _move := Vector2.ZERO
var _stick_id := -1
var _look_id := -1
var _stick_origin := Vector2.ZERO
var _stick: Control
var _knob: Panel
var _run := false
var _crouch := false
var _jump := false
var _jump_buffer := 0.0
var _landing_time := 0.0
var _touch_crouch := false
var _touch_run := false
var _jump_button: Button
var _run_button: Button
var _crouch_button: Button
var _anim: AnimationPlayer
var _entry_rate := 1.0
var _strides := {}
var _clips := {}
var _asset_model: Node3D

func _ready() -> void:
    _build_environment()
    _build_platform()
    _build_course()
    _build_player()
    _build_camera()
    _build_ui()

func _process(delta: float) -> void:
    _fps_label.text = "FPS: %d" % int(Engine.get_frames_per_second())
    var target := _player.position + Vector3.UP * (0.9 if _crouch else 1.4)
    target.y = lerpf(_pivot.position.y, target.y, 1.0 - exp(-16.0 * delta))
    _pivot.position = target
    _pivot.rotation = Vector3(_pitch, _yaw, 0)

func _physics_process(delta: float) -> void:
    var keyboard := Vector2(float(Input.is_physical_key_pressed(KEY_D)) - float(Input.is_physical_key_pressed(KEY_A)), float(Input.is_physical_key_pressed(KEY_S)) - float(Input.is_physical_key_pressed(KEY_W)))
    var movement := (_move + keyboard).limit_length()
    if movement.length() < 0.08:
        movement = Vector2.ZERO
    _run = _touch_run or Input.is_physical_key_pressed(KEY_SHIFT)
    _set_crouch(_touch_crouch or Input.is_physical_key_pressed(KEY_CTRL))
    var direction := Vector3(movement.x, 0, movement.y).rotated(Vector3.UP, _yaw)
    var speed := 1.0 if _crouch else (6.0 if _run else 1.45)
    var acceleration := 24.0 if _player.is_on_floor() else 8.0
    var planar := Vector3(_player.velocity.x, 0, _player.velocity.z)
    planar = planar.move_toward(direction * speed, acceleration * delta)
    _player.velocity.x = planar.x
    _player.velocity.z = planar.z
    if _jump:
        _jump_buffer = 0.15
    _jump = false
    _jump_buffer = maxf(0.0, _jump_buffer - delta)
    if not _player.is_on_floor():
        _player.velocity.y -= 9.8 * delta
    elif _jump_buffer > 0.0:
        _player.velocity.y = 5.2
        _jump_buffer = 0.0
    var grounded_before := _player.is_on_floor()
    if grounded_before and _player.velocity.y <= 0.0:
        _try_step(planar * delta)
    _player.move_and_slide()
    if not grounded_before and _player.is_on_floor():
        _landing_time = 0.48 if direction.is_zero_approx() else 0.0
    _landing_time = maxf(0.0, _landing_time - delta)
    var travel := _player.get_real_velocity().slide(Vector3.UP)
    if travel.length() > 0.05:
        _model.rotation.y = rotate_toward(_model.rotation.y, atan2(-travel.x, -travel.z), delta * 16.0)
    var moving := travel.length() > 0.05 and _player.is_on_floor()
    _phase += delta * (12.0 if _run else 7.0) if moving else 0.0
    var swing := sin(_phase) * (0.85 if _run else 0.5) if moving else 0.0
    for i in range(_legs.size()):
        var sign_value := 1.0 if i == 0 else -1.0
        _legs[i].rotation.x = lerpf(_legs[i].rotation.x, swing * sign_value, minf(delta * 15, 1))
        _arms[i].rotation.x = lerpf(_arms[i].rotation.x, -swing * sign_value, minf(delta * 15, 1))
    _animate_asset(moving)
    _model.scale.y = lerpf(_model.scale.y, 0.66 if _crouch and _asset_model == null else 1.0, minf(delta * 12, 1))
    if _player.position.y < FALL_LIMIT:
        _player.position = Vector3(0, 0.1, 0)
        _player.velocity = Vector3.ZERO
        _pivot.position = _player.position + Vector3.UP * 1.4

# Probe a complete up / forward / down path before lifting the capsule.
# Horizontal displacement still happens only in move_and_slide.
func _try_step(motion: Vector3) -> void:
    if motion.is_zero_approx():
        return
    var start := _player.global_transform
    var hit := KinematicCollision3D.new()
    if not _player.test_move(start, motion, hit) or hit.get_normal().y > 0.65:
        return
    var lift := Vector3.UP * 0.33
    if _player.test_move(start, lift):
        return
    var raised := start.translated(lift)
    var reach := motion + motion.normalized() * _capsule.radius
    if _player.test_move(raised, reach):
        return
    if not _player.test_move(raised.translated(reach), -lift, hit):
        return
    var height := lift.y + hit.get_travel().y
    if height > 0.01 and height <= 0.32 and hit.get_normal().y > 0.9:
        _player.global_position.y += height
        _player.velocity.y = 0.0

func _input(event: InputEvent) -> void:
    if _stick == null or _jump_button == null:
        return
    if event is InputEventKey:
        if event.pressed and not event.echo:
            if event.physical_keycode == KEY_SPACE:
                _jump = true
            elif event.physical_keycode == KEY_ESCAPE:
                Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
    elif event is InputEventMouseButton:
        if event.device != -1 and event.pressed and event.button_index == MOUSE_BUTTON_LEFT:
            Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
    elif event is InputEventMouseMotion:
        if event.device != -1 and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
            _look(event.relative)
    elif event is InputEventScreenTouch:
        var touch := event as InputEventScreenTouch
        if touch.pressed:
            if _jump_button.get_global_rect().has_point(touch.position):
                _jump = true
            elif _run_button.get_global_rect().has_point(touch.position):
                _touch_run = not _touch_run
                _run_button.set_pressed_no_signal(_touch_run)
            elif _crouch_button.get_global_rect().has_point(touch.position):
                _touch_crouch = not _touch_crouch
                _crouch_button.set_pressed_no_signal(_touch_crouch)
            elif _stick.get_global_rect().has_point(touch.position) and _stick_id == -1:
                _stick_id = touch.index
                _stick_origin = touch.position
            elif _look_id == -1:
                _look_id = touch.index
        else:
            if touch.index == _stick_id:
                _stick_id = -1
                _move = Vector2.ZERO
                _knob.position = Vector2(64, 64)
            if touch.index == _look_id:
                _look_id = -1
        get_viewport().set_input_as_handled()
    elif event is InputEventScreenDrag:
        if event.index == _stick_id:
            _move = ((event.position - _stick_origin) / 64.0).limit_length()
            _knob.position = Vector2(64, 64) + _move * 64.0
        elif event.index == _look_id:
            _look(event.relative)
        get_viewport().set_input_as_handled()

func _notification(what: int) -> void:
    if what == NOTIFICATION_APPLICATION_FOCUS_OUT or what == NOTIFICATION_APPLICATION_PAUSED:
        _stick_id = -1
        _look_id = -1
        _move = Vector2.ZERO
        _jump = false
        _jump_buffer = 0.0
        if is_instance_valid(_knob):
            _knob.position = Vector2(64, 64)

func _look(relative: Vector2) -> void:
    _yaw -= relative.x * 0.005
    _pitch = clampf(_pitch - relative.y * 0.005, -1.0, -0.12)

func _build_player() -> void:
    _player = CharacterBody3D.new()
    _player.floor_snap_length = 0.35
    _player.floor_max_angle = deg_to_rad(48)
    _capsule = CapsuleShape3D.new()
    _capsule.radius = 0.28
    _capsule.height = 1.8
    _collider = CollisionShape3D.new()
    _collider.shape = _capsule
    _collider.position.y = 0.9
    _player.add_child(_collider)
    add_child(_player)
    _player.position = Vector3(0, 0.1, 0)
    _model = Node3D.new()
    _player.add_child(_model)
    if _load_asset():
        return
    var white := Color(0.82, 0.85, 0.88)
    var dark := Color(0.25, 0.29, 0.34)
    _part(_model, Vector3(0, 1.22, 0), Vector3(0.42, 0.55, 0.26), white)
    _part(_model, Vector3(0, 0.94, 0), Vector3(0.34, 0.20, 0.25), dark)
    _part(_model, Vector3(0, 1.65, 0), Vector3(0.24, 0.28, 0.24), white)
    _part(_model, Vector3(0, 1.67, -0.13), Vector3(0.18, 0.08, 0.025), dark)
    for side in [-1, 1]:
        var leg := Node3D.new()
        leg.position = Vector3(side * 0.11, 0.88, 0)
        _model.add_child(leg)
        _legs.append(leg)
        _part(leg, Vector3(0, -0.38, 0), Vector3(0.16, 0.74, 0.17), white)
        _part(leg, Vector3(0, -0.80, -0.06), Vector3(0.18, 0.13, 0.29), dark)
        var arm := Node3D.new()
        arm.position = Vector3(side * 0.29, 1.43, 0)
        _model.add_child(arm)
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

func _build_camera() -> void:
    _pivot = Node3D.new()
    add_child(_pivot)
    _pivot.position = _player.position + Vector3.UP * 1.4
    _pivot.rotation = Vector3(_pitch, _yaw, 0)
    _arm = SpringArm3D.new()
    _arm.spring_length = 5.0
    _arm.margin = 0.2
    var camera_probe := SphereShape3D.new()
    camera_probe.radius = 0.2
    _arm.shape = camera_probe
    _arm.add_excluded_object(_player.get_rid())
    _pivot.add_child(_arm)
    _camera = Camera3D.new()
    _arm.add_child(_camera)
    _camera.current = true

func _build_ui() -> void:
    var layer := CanvasLayer.new()
    add_child(layer)
    _fps_label = Label.new()
    _fps_label.position = Vector2(20, 14)
    _fps_label.add_theme_font_size_override("font_size", 30)
    layer.add_child(_fps_label)
    var root := Control.new()
    layer.add_child(root)
    root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
    root.mouse_filter = Control.MOUSE_FILTER_IGNORE
    _stick = Panel.new()
    root.add_child(_stick)
    _stick.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_LEFT)
    _stick.offset_left = 32
    _stick.offset_right = 232
    _stick.offset_top = -232
    _stick.offset_bottom = -32
    _stick.add_theme_stylebox_override("panel", _round_style(Color(0.12, 0.15, 0.2, 0.55), 100))
    _knob = Panel.new()
    _knob.mouse_filter = Control.MOUSE_FILTER_IGNORE
    _knob.size = Vector2(72, 72)
    _knob.position = Vector2(64, 64)
    _knob.add_theme_stylebox_override("panel", _round_style(Color(0.9, 0.9, 0.9, 0.8), 36))
    _stick.add_child(_knob)
    _stick.mouse_filter = Control.MOUSE_FILTER_IGNORE
    var bar := VBoxContainer.new()
    root.add_child(bar)
    bar.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_RIGHT)
    bar.offset_left = -200
    bar.offset_right = -24
    bar.offset_top = -320
    bar.offset_bottom = -24
    _jump_button = _button(bar, "Прыжок")
    _run_button = _button(bar, "Бег")
    _run_button.toggle_mode = true
    _crouch_button = _button(bar, "Присесть")
    _crouch_button.toggle_mode = true

func _round_style(color: Color, radius: int) -> StyleBoxFlat:
    var style := StyleBoxFlat.new()
    style.bg_color = color
    style.set_corner_radius_all(radius)
    return style

func _button(parent: Control, title: String) -> Button:
    var button := Button.new()
    button.text = title
    button.mouse_filter = Control.MOUSE_FILTER_IGNORE
    button.focus_mode = Control.FOCUS_NONE
    button.custom_minimum_size = Vector2(160, 88)
    button.add_theme_font_size_override("font_size", 28)
    parent.add_child(button)
    return button

func _set_crouch(on: bool) -> void:
    if on == _crouch:
        return
    if not on:
        var probe := CapsuleShape3D.new()
        probe.radius = _capsule.radius
        probe.height = 1.8
        var query := PhysicsShapeQueryParameters3D.new()
        query.shape = probe
        query.transform = Transform3D(Basis.IDENTITY, _player.global_position + Vector3.UP * 0.92)
        query.exclude = [_player.get_rid()]
        if not get_world_3d().direct_space_state.intersect_shape(query, 1).is_empty():
            return
    _crouch = on
    _capsule.height = 1.2 if on else 1.8
    _collider.position.y = _capsule.height / 2.0

func _build_environment() -> void:
    var env := Environment.new()
    env.background_mode = Environment.BG_COLOR
    env.background_color = Color(0.53, 0.72, 0.9)
    env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
    env.ambient_light_color = Color(0.75, 0.78, 0.82)
    env.ambient_light_energy = 0.6
    var world_env := WorldEnvironment.new()
    world_env.environment = env
    add_child(world_env)

    _sun = DirectionalLight3D.new()
    _sun.rotation_degrees = Vector3(-55.0, 35.0, 0.0)
    _sun.shadow_enabled = true
    add_child(_sun)


func _build_platform() -> void:
    var body := StaticBody3D.new()
    body.name = "Platform"
    var box := BoxMesh.new()
    box.size = Vector3(PLATFORM_SIZE, 1.0, PLATFORM_SIZE)
    var mesh_instance := MeshInstance3D.new()
    mesh_instance.mesh = box
    mesh_instance.material_override = _material(Color(0.36, 0.38, 0.43))
    body.add_child(mesh_instance)
    var box_shape := BoxShape3D.new()
    box_shape.size = box.size
    var shape := CollisionShape3D.new()
    shape.shape = box_shape
    body.add_child(shape)
    body.position = Vector3(0.0, -0.5, 0.0)
    add_child(body)


func _material(color: Color) -> StandardMaterial3D:
    var m := StandardMaterial3D.new()
    m.albedo_color = color
    m.roughness = 0.7
    return m


# Геометрия испытательного полигона. Одна единица Godot = один метр.
func _block(pos: Vector3, size: Vector3, color: Color, tilt: float = 0.0) -> void:
    var body := StaticBody3D.new()
    body.position = pos
    body.rotation_degrees.x = tilt
    var mesh := BoxMesh.new()
    mesh.size = size
    var visual := MeshInstance3D.new()
    visual.mesh = mesh
    visual.material_override = _material(color)
    body.add_child(visual)
    var shape := BoxShape3D.new()
    shape.size = size
    var collision := CollisionShape3D.new()
    collision.shape = shape
    body.add_child(collision)
    add_child(body)


func _mark(pos: Vector3, size: Vector3, color: Color) -> void:
    var mesh := BoxMesh.new()
    mesh.size = size
    var visual := MeshInstance3D.new()
    visual.mesh = mesh
    visual.position = pos
    visual.material_override = _material(color)
    add_child(visual)


func _sign(text: String, pos: Vector3) -> void:
    var label := Label3D.new()
    label.text = text
    label.font_size = 64
    label.pixel_size = 0.012
    label.billboard = BaseMaterial3D.BILLBOARD_ENABLED
    label.position = pos
    add_child(label)


func _build_course() -> void:
    var gray := Color(0.48, 0.50, 0.55)
    var orange := Color(1.0, 0.45, 0.08)
    var line := Color(0.55, 0.57, 0.62)
    for i in range(-50, 51):
        var width := 0.035 if i % 10 != 0 else 0.10
        _mark(Vector3(float(i), 0.012, 0), Vector3(width, 0.015, 100), line)
        _mark(Vector3(0, 0.022, float(i)), Vector3(100, 0.015, width), line)
    for side in [-1, 1]:
        _mark(Vector3(side * 49.8, 0.04, 0), Vector3(0.25, 0.02, 100), orange)
        _mark(Vector3(0, 0.04, side * 49.8), Vector3(100, 0.02, 0.25), orange)
    _sign("100 × 100 м / сетка 1 м", Vector3(0, 2, 46))

    # Лестница и верхняя площадка.
    for i in range(10):
        var h := float(i + 1) * 0.3
        _block(Vector3(-20, h / 2, -15 - i * 0.6), Vector3(6, h, 0.6), gray)
    _block(Vector3(-20, 1.5, -25), Vector3(12, 3, 8), gray)
    _mark(Vector3(-20, 3.02, -21.2), Vector3(12, 0.03, 0.3), orange)
    _sign("Лестница / 3 м", Vector3(-20, 5, -25))

    # Независимые наклонные поверхности.
    for i in range(3):
        var angle: float = [15.0, 30.0, 40.0][i]
        var length := 12.0
        var height := sin(deg_to_rad(angle)) * length
        var x := 10.0 + i * 12.0
        _block(Vector3(x, height / 2 + 0.25, -33), Vector3(8, 0.5, length), gray, angle)
        _sign("%d°" % int(angle), Vector3(x, height + 1.5, -37))

    # Стены и проходы лабиринта.
    for i in range(4):
        var z := 9.0 + i * 7.0
        var x := -34.0 if i % 2 == 0 else -25.0
        _block(Vector3(x, 1.5, z), Vector3(18, 3, 0.6), gray)
    _block(Vector3(-44, 1.5, 20), Vector3(0.6, 3, 28), gray)
    _block(Vector3(-15, 1.5, 20), Vector3(0.6, 3, 28), gray)
    _sign("Лабиринт", Vector3(-30, 5, 20))

    # Ворота и препятствия различной высоты.
    for x in [-42.0, -36.0]:
        _block(Vector3(x, 2, -12), Vector3(1, 4, 1), gray)
    _block(Vector3(-39, 4, -12), Vector3(7, 0.7, 1), orange)
    for i in range(5):
        var h := float(i + 1)
        _block(Vector3(-40 + i * 4, h / 2, -40), Vector3(2, h, 2), gray)
    for i in range(4):
        var h := float(i + 1) * 0.6
        _block(Vector3(14 + i * 5, h / 2, 34), Vector3(4, h, 4), gray)

    # Водная зона: визуальный бассейн с приподнятым мостом.
    _mark(Vector3(32, 0.06, 3), Vector3(22, 0.04, 18), Color(0.08, 0.38, 0.55))
    for z in [-6.0, 12.0]:
        _block(Vector3(32, 0.3, z), Vector3(23, 0.6, 0.5), gray)
    for x in [21.0, 43.0]:
        _block(Vector3(x, 0.3, 3), Vector3(0.5, 0.6, 18), gray)
    _block(Vector3(32, 0.8, 3), Vector3(24, 0.5, 4), gray)
    for z in [1.1, 4.9]:
        _mark(Vector3(32, 1.07, z), Vector3(24, 0.03, 0.15), orange)
    _sign("Бассейн / мост", Vector3(32, 3, 3))

    # Стартовая и испытательные площадки (пока без игровой механики).
    _mark(Vector3(0, 0.05, 0), Vector3(5, 0.03, 5), orange)
    _sign("Старт", Vector3(-3, 2, 0))
    _mark(Vector3(30, 0.05, 23), Vector3(8, 0.03, 6), orange)
    _sign("Ускорение >>>", Vector3(30, 2, 23))
    _block(Vector3(10, 0.25, 23), Vector3(8, 0.5, 8), gray)
    _mark(Vector3(10, 0.52, 23), Vector3(6, 0.03, 6), orange)
    _sign("Прыжки", Vector3(10, 2, 23))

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
    _model.add_child(_asset_model)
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
    _animate_asset(false)
    return true

# Apply a bounded offset to the visual only. The capsule owns world travel.
# ball_l/r pivots are about 15 mm above the sole in the standing GLB.
var _support := -1
var _anchor := Vector3.ZERO
var _rig: Skeleton3D
var _toes: Array[int] = []

func _ground_pose() -> void:
    var previous := _asset_model.position
    _asset_model.position = Vector3.ZERO
    if not _player.is_on_floor():
        _support = -1
        return
    var lowest := INF
    var candidate := -1
    for toe in _toes:
        var world := _rig.global_transform * _rig.get_bone_global_pose(toe).origin
        var height := world.y - _player.global_position.y
        if height < lowest:
            lowest = height
            candidate = toe
    var offset := previous.slide(Vector3.UP)
    if lowest < 0.035 and _strides.has(String(_anim.assigned_animation)):
        var foot := _rig.global_transform * _rig.get_bone_global_pose(candidate).origin
        if candidate != _support:
            _support = candidate
            _anchor = foot + _model.global_basis * offset
        offset = (_model.global_basis.inverse() * (_anchor - foot)).slide(Vector3.UP).limit_length(0.065)
    else:
        _support = -1
        offset = offset.move_toward(Vector3.ZERO, 0.012)
    offset.y = clampf(0.015 - lowest, 0.0, 0.05)
    _asset_model.position = offset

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
        "run": key = "run_sprint"
        "crouch": key = "walk_crouched_forwards" if moving else "idle_crouching"
        "jump": key = "jump_in_the_air"
        "takeoff": key = "jump_take_off"
        "land": key = "jump_landing"
    return _clips.get(key, "")

func _animate_asset(moving: bool) -> void:
    if _anim == null:
        return
    var wanted := "idle"
    if not _player.is_on_floor():
        wanted = "takeoff" if _player.velocity.y > 3.5 else "jump"
    elif _landing_time > 0.0 and not moving and not _crouch:
        wanted = "land"
    elif _crouch:
        wanted = "crouch"
    elif moving:
        wanted = "run" if _player.get_real_velocity().slide(Vector3.UP).length() > 2.0 else "walk"
    var clip := _choose_clip(wanted, moving)
    if clip.is_empty():
        return
    var rate := 1.0
    if _strides.has(clip):
        var speed := _player.get_real_velocity().slide(Vector3.UP).length()
        rate = speed * _anim.get_animation(clip).length / float(_strides[clip])
    elif wanted == "land":
        rate = 2.2
    if _anim.assigned_animation != clip:
        var blend := 0.08 if wanted == "takeoff" else 0.16
        _entry_rate = rate
        _anim.play(clip, blend, _entry_rate)
    _anim.speed_scale = rate / _entry_rate

func verify_animations() -> bool:
    if _anim == null:
        return false
    var skeleton := _find_skeleton(_asset_model)
    for state in ["idle", "walk", "run", "jump", "takeoff", "land", "crouch"]:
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
