extends Node
@export_range(0.0, 0.5) var deadzone := 0.10
var _fps_label: Label
var _yaw := 0.0
var _pitch := -0.35
var _move := Vector2.ZERO
var _stick_id := -1
var _look_id := -1
var look_time := 0
var _stick_origin := Vector2.ZERO
var _stick: Control
var _knob: Panel
var _run := false
var _jump := false
var _touch_crouch := false
var _touch_run := false
var _jump_button: Button
var _run_button: Button
var _crouch_button: Button

func _ready() -> void:
    _build_ui()

func _process(_delta: float) -> void:
    _fps_label.text = "FPS: %d" % int(Engine.get_frames_per_second())

# Radial rescaling adapted from Marco Fazio's Virtual Joystick (MIT).
# See res://Virtual-Joystick-LICENSE.txt.
func axis() -> Vector2:
    var keyboard := Vector2(float(Input.is_physical_key_pressed(KEY_D)) - float(Input.is_physical_key_pressed(KEY_A)), float(Input.is_physical_key_pressed(KEY_S)) - float(Input.is_physical_key_pressed(KEY_W)))
    _run = _touch_run or Input.is_physical_key_pressed(KEY_SHIFT)
    var magnitude := clampf((_move.length() - deadzone) / (1.0 - deadzone), 0.0, 1.0)
    return (keyboard + _move.normalized() * magnitude).limit_length()

func crouching() -> bool:
    return _touch_crouch or Input.is_physical_key_pressed(KEY_CTRL)

func consume_jump() -> bool:
    var pressed := _jump
    _jump = false
    return pressed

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
        if touch.pressed and not touch.canceled:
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
        _touch_run = false
        _touch_crouch = false
        _run = false
        if is_instance_valid(_run_button):
            _run_button.set_pressed_no_signal(false)
            _crouch_button.set_pressed_no_signal(false)
        if is_instance_valid(_knob):
            _knob.position = Vector2(64, 64)

func _look(relative: Vector2) -> void:
    look_time = Time.get_ticks_msec()
    _yaw -= relative.x * 0.005
    _pitch = clampf(_pitch - relative.y * 0.005, -1.0, -0.12)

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
