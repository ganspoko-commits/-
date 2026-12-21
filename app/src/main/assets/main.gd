extends Node3D
const PLATFORM_SIZE := 100.0
const FALL_LIMIT := -25.0
var _sun: DirectionalLight3D
var local_signature := ""
var balance := preload("res://balance_store.gd").new()
var controls := preload("res://player_input.gd").new()
const Motor = preload("res://motor.gd")
var motor := Motor.new()
var pose := preload("res://locomotion.gd").new()
var view := preload("res://follow_camera.gd").new()

func _ready() -> void:
    _build_environment()
    _build_platform()
    _build_course()
    add_child(motor)
    _refresh_balance(true)
    var refresh := Timer.new()
    refresh.wait_time = 3.0
    refresh.timeout.connect(_refresh_balance)
    add_child(refresh)
    refresh.start()
    motor.add_child(pose)
    add_child(view)
    view.bind(motor)
    add_child(controls)

func _physics_process(delta: float) -> void:
    var axis := controls.axis()
    var direction := Vector3(axis.x, 0, axis.y).rotated(Vector3.UP, controls._yaw)
    motor.tick(delta, direction, controls._run, controls.crouching(), controls.consume_jump())
    if motor.position.y < FALL_LIMIT:
        motor.respawn()
        pose.reset()
        view.snap()
    pose.tick(delta, direction)
    # Камера за персонажем (GTA, Assassin's Creed): при ходьбе вперёд и без касания обзора плавно разворачивается за ним.
    var follow: float = motor.bio.p.cam_follow
    if follow > 0.0 and axis.y < -0.3 and controls._look_id == -1 and motor.is_on_floor() and Time.get_ticks_msec() - controls.look_time > 700:
        controls._yaw = lerp_angle(controls._yaw, pose.rotation.y, 1.0 - exp(-follow * delta))
    view.follow(delta, controls._yaw, controls._pitch)

func _notification(what: int) -> void:
    if what == NOTIFICATION_APPLICATION_FOCUS_OUT or what == NOTIFICATION_APPLICATION_PAUSED:
        if is_instance_valid(motor):
            motor.buffer = 0.0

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
        _mark(Vector3(float(i), 0.001, 0), Vector3(width, 0.001, 100), line)
        _mark(Vector3(0, 0.002, float(i)), Vector3(100, 0.001, width), line)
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
        _block(Vector3(x, height / 2 - 0.25 * cos(deg_to_rad(angle)), -33), Vector3(8, 0.5, length), gray, angle)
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
    _mark(Vector3(0, 0.002, 0), Vector3(5, 0.003, 5), orange)
    _sign("Старт", Vector3(-3, 2, 0))
    _mark(Vector3(30, 0.05, 23), Vector3(8, 0.03, 6), orange)
    _sign("Ускорение >>>", Vector3(30, 2, 23))
    _block(Vector3(10, 0.25, 23), Vector3(8, 0.5, 8), gray)
    _mark(Vector3(10, 0.52, 23), Vector3(6, 0.03, 6), orange)
    _sign("Прыжки", Vector3(10, 2, 23))

func _refresh_balance(initial := false) -> void:
    balance.poll()
    var row: Dictionary = balance.latest.duplicate(true)
    if row.is_empty():
        row = {"version": 1, "parameters": {}, "characters": {}}
    var file := FileAccess.open("user://balance-local.json", FileAccess.READ)
    if file and file.get_length() < 4096:
        var local: Variant = JSON.parse_string(file.get_as_text())
        if local is Dictionary and not local.is_empty():
            var candidate := row.duplicate(true)
            candidate.characters["player"] = local
            if not preload("res://biomechanics.gd").parameters(candidate).is_empty():
                row = candidate
    var signature := JSON.stringify(row)
    if signature == local_signature:
        return
    local_signature = signature
    for actor: Motor in get_tree().get_nodes_in_group("pupu_motors"):
        if not is_ancestor_of(actor):
            continue
        if initial:
            actor.configure(row, true)
        else:
            var candidate := preload("res://biomechanics.gd").new(actor.actor_id, row)
            if candidate.stats != null:
                actor.pending = candidate
