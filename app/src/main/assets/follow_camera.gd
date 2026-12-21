extends Node3D
const Motor = preload("res://motor.gd")
var body: Motor
var _camera: Camera3D
var _arm: SpringArm3D

func bind(player: Motor) -> void:
    body = player
    snap()
    _arm = SpringArm3D.new()
    _arm.spring_length = 5.0
    _arm.margin = 0.2
    var camera_probe := SphereShape3D.new()
    camera_probe.radius = 0.2
    _arm.shape = camera_probe
    _arm.add_excluded_object(body.get_rid())
    add_child(_arm)
    _camera = Camera3D.new()
    _arm.add_child(_camera)
    _camera.current = true


func snap() -> void:
    position = body.position + Vector3.UP * 1.4

func follow(delta: float, yaw: float, pitch: float) -> void:
    # Update the pivot before SpringArm3D sweeps the camera in physics.
    var target := body.position + Vector3.UP * (0.9 if body._crouch else 1.4)
    target.y = lerpf(position.y, target.y, 1.0 - exp(-16.0 * delta))
    position = target
    rotation = Vector3(pitch, yaw, 0)
    # Collision retracts immediately. Limit only the outward travel when a
    # wall clears, so a change in yaw cannot pop the view out by metres.
    var last := _arm.get_hit_length()
    if last > 0.0:
        _arm.spring_length = minf(5.0, maxf(0.35, last) + 10.0 * delta)
