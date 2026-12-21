extends SceneTree

var failures := 0
var game
var skeleton: Skeleton3D
var capture := OS.get_environment("PUPU_FRAMES")
var frame := 0
var side_camera: Camera3D

func _initialize() -> void:
    call_deferred("_verify")

func check(ok: bool, label: String) -> void:
    print("PASS " if ok else "FAIL ", label)
    if not ok:
        failures += 1

func point(bone: String) -> Vector3:
    return skeleton.global_transform * skeleton.get_bone_global_pose(skeleton.find_bone(bone)).origin

func sample(count: int, state: String, moving := false) -> void:
    var max_step := 0.0
    var prev := point("pelvis")
    for i in count:
        await physics_frame
        frame += 1
        var hip: Vector3 = point("pelvis")
        max_step = maxf(max_step, hip.distance_to(prev))
        prev = hip
        if not capture.is_empty() and frame % 2 == 0:
            if side_camera:
                var center: Vector3 = game.motor.global_position + Vector3.UP * 0.9
                side_camera.position = center + Vector3(3.2, 0.25, -1.2)
                side_camera.look_at(center)
                side_camera.force_update_transform()
            RenderingServer.force_draw()
            var path := capture.path_join("%04d.png" % frame)
            if root.get_texture().get_image().save_png(path) != OK:
                failures += 1
    check(max_step < 0.24, state + " pelvis continuity " + str(max_step))
    check(game.pose._anim.assigned_animation == game.pose._choose_clip(state, moving), state + " active")

func inspect_cycle(clip: String, stride: float) -> void:
    var player: AnimationPlayer = game.pose._anim
    player.stop()
    player.play(clip, 0)
    var length := player.current_animation_length
    var origin: Vector3 = game.motor.position
    var pelvis_start := Vector3.ZERO
    var travel := 0.0
    var low := INF
    var drift := 0.0
    for bone in ["ball_l", "ball_r"]:
        game.pose.anchors.clear()
        game.pose._corrections.clear()
        game.pose._asset_model.position = Vector3.ZERO
        var contact := false
        var anchor := Vector3.ZERO
        var count := 0
        for i in 121:
            var phase := i / 120.0
            game.motor.position = origin + Vector3.FORWARD * stride * phase
            player.seek(length * phase, true)
            var hip: Vector3 = point("pelvis") - game.motor.position
            if i == 0:
                pelvis_start = hip
            travel = maxf(travel, hip.distance_to(pelvis_start))
            var toe := point(bone)
            low = minf(low, toe.y)
            if toe.y < 0.035:
                if not contact:
                    anchor = toe
                contact = true
                count += 1
                drift = maxf(drift, (toe - anchor).slide(Vector3.UP).length())
            else:
                contact = false
        check(count >= 5, clip + " support " + bone)
    game.motor.position = origin
    check(travel < 0.4, clip + " in-place " + str(travel))
    check(low > 0.0 and low < 0.035, clip + " toe height " + str(low))
    check(drift < 0.025, clip + " stance drift " + str(drift))

func _verify() -> void:
    game = load("res://main.tscn").instantiate()
    root.add_child(game)
    if OS.get_environment("PUPU_SIDE") == "1":
        side_camera = Camera3D.new()
        root.add_child(side_camera)
        side_camera.fov = 38
        side_camera.current = true
    for i in 30:
        await physics_frame
    if game.pose._anim == null or not game.pose.verify_animations():
        push_error("Missing or static rig")
        quit(1)
        return
    skeleton = game.pose._find_skeleton(game.pose._asset_model)
    check(game.pose._strides.size() == 4, "four measured strides")
    for key in game.pose._strides:
        inspect_cycle(key, game.pose._strides[key])
    game.pose._anim.stop()
    game.pose._anim.play(game.pose._choose_clip("idle", false), 0)
    game.pose._anim.advance(0)
    await sample(30, "idle")
    check(game.motor.is_on_floor() and point("pelvis").y > 0.85, "standing")
    game.controls._move = Vector2.UP
    await sample(100, "walk", true)
    check(absf(game.motor.get_real_velocity().length() - 1.4) < 0.02, "walk speed")
    game.controls._touch_run = true
    game.controls._move = Vector2.UP * 0.685
    await sample(90, "run", true)
    check(absf(game.motor.speed - 3.5) < 0.02, "analog run speed")
    game.controls._move = Vector2.UP
    await sample(80, "sprint", true)
    game.controls._move = Vector2.RIGHT
    await sample(50, "sprint", true)
    check(-game.pose.global_basis.z.x > 0.99, "turn right")
    game.controls._move = Vector2.LEFT
    await sample(190, "sprint", true)
    check(game.pose.global_basis.z.x > 0.99, "reverse")
    check(absf(game.motor.get_real_velocity().length() - 6.5) < 0.02, "run speed")
    game.controls._move = Vector2.UP
    game.controls._touch_run = false
    game.controls._touch_crouch = true
    await sample(120, "crouch", true)
    check(is_equal_approx(game.motor._capsule.height, 1.2), "crouch collider")
    check(absf(game.motor.get_real_velocity().length() - 1.0) < 0.02, "crouch speed")
    game.controls._move = Vector2.ZERO
    await sample(35, "crouch")
    check(point("pelvis").y < 0.6, "crouched hips")
    game.controls._touch_crouch = false
    await sample(35, "idle")
    game.controls._jump = true
    await sample(3, "takeoff")
    await sample(13, "jump")
    check(absf(game.motor.position.y - 0.35) < 0.015, "apex")
    await sample(19, "land")
    await sample(35, "idle")
    check(game.motor.is_on_floor() and absf(game.motor.position.y) < 0.01, "ground contact")
    print("FINAL ", game.motor.position, " frame ", frame)
    print("Regression failures: ", failures)
    quit(0 if failures == 0 else 1)
