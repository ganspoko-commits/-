extends Node3D
## Полигон «Пупу»: платформа, кубы и шары с физикой.
## Сцена строится кодом: файл остаётся текстом, его удобно править ИИ-агентам.
## Управление на планшете: один палец вращает камеру, щипок меняет расстояние.

const PLATFORM_SIZE := 24.0
const START_OBJECTS := 12
const MAX_OBJECTS := 150
const FALL_LIMIT := -25.0

var _camera: Camera3D
var _pivot: Node3D
var _sun: DirectionalLight3D
var _fps_label: Label
var _count_label: Label
var _shadow_button: Button
var _objects: Array[RigidBody3D] = []
var _rng := RandomNumberGenerator.new()
var _yaw := 0.6
var _pitch := -0.6
var _distance := 22.0
var _touch_points := {}


func _ready() -> void:
    _rng.randomize()
    _build_environment()
    _build_platform()
    _build_camera()
    _build_ui()
    for _i in START_OBJECTS:
        _spawn_random()
    _update_camera()
    _update_labels()


func _process(_delta: float) -> void:
    _fps_label.text = "FPS: %d" % int(Engine.get_frames_per_second())


func _physics_process(_delta: float) -> void:
    # Упавшие с платформы объекты удаляем, чтобы не копить нагрузку.
    var removed := false
    for i in range(_objects.size() - 1, -1, -1):
        var body := _objects[i]
        if body.global_position.y < FALL_LIMIT:
            body.queue_free()
            _objects.remove_at(i)
            removed = true
    if removed:
        _update_labels()


func _unhandled_input(event: InputEvent) -> void:
    if event is InputEventScreenTouch:
        var touch := event as InputEventScreenTouch
        if touch.pressed:
            _touch_points[touch.index] = touch.position
        else:
            _touch_points.erase(touch.index)
    elif event is InputEventScreenDrag:
        var drag := event as InputEventScreenDrag
        _touch_points[drag.index] = drag.position
        if _touch_points.size() == 1:
            _yaw -= drag.relative.x * 0.006
            _pitch = clampf(_pitch - drag.relative.y * 0.006, -1.45, -0.12)
            _update_camera()
    elif event is InputEventMagnifyGesture:
        var pinch := event as InputEventMagnifyGesture
        _distance = clampf(_distance / pinch.factor, 6.0, 45.0)
        _update_camera()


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
    mesh_instance.material_override = _material(Color(0.35, 0.62, 0.35))
    body.add_child(mesh_instance)
    var box_shape := BoxShape3D.new()
    box_shape.size = box.size
    var shape := CollisionShape3D.new()
    shape.shape = box_shape
    body.add_child(shape)
    body.position = Vector3(0.0, -0.5, 0.0)
    add_child(body)


func _build_camera() -> void:
    _pivot = Node3D.new()
    _pivot.position = Vector3(0.0, 1.0, 0.0)
    add_child(_pivot)
    _camera = Camera3D.new()
    _pivot.add_child(_camera)
    _camera.current = true


func _update_camera() -> void:
    _pivot.rotation = Vector3(_pitch, _yaw, 0.0)
    _camera.position = Vector3(0.0, 0.0, _distance)


func _build_ui() -> void:
    var layer := CanvasLayer.new()
    add_child(layer)

    _fps_label = Label.new()
    _fps_label.position = Vector2(20.0, 14.0)
    _fps_label.add_theme_font_size_override("font_size", 30)
    layer.add_child(_fps_label)

    _count_label = Label.new()
    _count_label.position = Vector2(20.0, 54.0)
    _count_label.add_theme_font_size_override("font_size", 30)
    layer.add_child(_count_label)

    var bar := HBoxContainer.new()
    layer.add_child(bar)
    bar.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_WIDE, Control.PRESET_MODE_MINSIZE, 24)
    bar.grow_vertical = Control.GROW_DIRECTION_BEGIN
    bar.add_theme_constant_override("separation", 10)

    _add_button(bar, "Куб", _spawn_above.bind("cube"))
    _add_button(bar, "Шар", _spawn_above.bind("sphere"))
    _add_button(bar, "+10", _spawn_many.bind(10))
    _add_button(bar, "Сброс", _reset)
    _shadow_button = _add_button(bar, "Тени: вкл", _toggle_shadows)
    _add_button(bar, "Ближе", _zoom.bind(0.8))
    _add_button(bar, "Дальше", _zoom.bind(1.25))


func _add_button(parent: Control, text: String, callback: Callable) -> Button:
    var button := Button.new()
    button.text = text
    button.custom_minimum_size = Vector2(0.0, 96.0)
    button.size_flags_horizontal = Control.SIZE_EXPAND_FILL
    button.add_theme_font_size_override("font_size", 30)
    button.pressed.connect(callback)
    parent.add_child(button)
    return button


func _material(color: Color) -> StandardMaterial3D:
    var m := StandardMaterial3D.new()
    m.albedo_color = color
    m.roughness = 0.7
    return m


func _spawn(kind: String, pos: Vector3) -> void:
    if _objects.size() >= MAX_OBJECTS:
        var oldest: RigidBody3D = _objects.pop_front()
        oldest.queue_free()
    var size := _rng.randf_range(0.6, 1.4)
    var body := RigidBody3D.new()
    body.position = pos
    var mesh_instance := MeshInstance3D.new()
    var shape := CollisionShape3D.new()
    if kind == "sphere":
        var sphere := SphereMesh.new()
        sphere.radius = size * 0.5
        sphere.height = size
        mesh_instance.mesh = sphere
        var sphere_shape := SphereShape3D.new()
        sphere_shape.radius = size * 0.5
        shape.shape = sphere_shape
    else:
        var cube := BoxMesh.new()
        cube.size = Vector3(size, size, size)
        mesh_instance.mesh = cube
        var cube_shape := BoxShape3D.new()
        cube_shape.size = cube.size
        shape.shape = cube_shape
    mesh_instance.material_override = _material(Color.from_hsv(_rng.randf(), 0.65, 0.95))
    body.add_child(mesh_instance)
    body.add_child(shape)
    add_child(body)
    _objects.append(body)


func _spawn_random() -> void:
    var kind := "sphere" if _rng.randf() < 0.5 else "cube"
    var half := PLATFORM_SIZE * 0.4
    var pos := Vector3(
        _rng.randf_range(-half, half),
        _rng.randf_range(3.0, 9.0),
        _rng.randf_range(-half, half)
    )
    _spawn(kind, pos)


func _spawn_above(kind: String) -> void:
    var half := PLATFORM_SIZE * 0.35
    var pos := Vector3(_rng.randf_range(-half, half), 9.0, _rng.randf_range(-half, half))
    _spawn(kind, pos)
    _update_labels()


func _spawn_many(count: int) -> void:
    for _i in count:
        _spawn_random()
    _update_labels()


func _reset() -> void:
    for body in _objects:
        body.queue_free()
    _objects.clear()
    for _i in START_OBJECTS:
        _spawn_random()
    _update_labels()


func _toggle_shadows() -> void:
    _sun.shadow_enabled = not _sun.shadow_enabled
    _shadow_button.text = "Тени: вкл" if _sun.shadow_enabled else "Тени: выкл"


func _zoom(factor: float) -> void:
    _distance = clampf(_distance * factor, 6.0, 45.0)
    _update_camera()


func _update_labels() -> void:
    _count_label.text = "Объектов: %d" % _objects.size()
