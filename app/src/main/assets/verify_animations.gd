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
        if not capture.is_empty() and frame % 4 == 0:
            if side_camera:
                var center: Vector3 = game._player.global_position + Vector3.UP * 0.9
                side_camera.position = center + Vector3(3.2, 0.25, -1.2)
                side_camera.look_at(center)
            RenderingServer.force_draw()
            var path := capture.path_join("%04d.png" % frame)
            if root.get_texture().get_image().save_png(path) != OK:
                failures += 1
    check(max_step < 0.24, state + " pelvis continuity " + str(max_step))
    check(game._anim.assigned_animation == game._choose_clip(state, moving), state + " active")

func inspect_cycle(clip: String, stride: float) -> void:
    var player: AnimationPlayer = game._anim
    player.stop()
    player.play(clip, 0)
    var length := player.current_animation_length
    var origin: Vector3 = game._player.position
    var pelvis_start := Vector3.ZERO
    var travel := 0.0
    var low := INF
    var drift := 0.0
    for bone in ["ball_l", "ball_r"]:
        game._support = -1
        game._asset_model.position = Vector3.ZERO
        var contact := false
        var anchor := Vector3.ZERO
        var count := 0
        for i in 121:
            var phase := i / 120.0
            game._player.position = origin + Vector3.FORWARD * stride * phase
            player.seek(length * phase, true)
            var hip: Vector3 = point("pelvis") - game._player.position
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
    game._player.position = origin
    check(travel < 0.4, clip + " in-place " + str(travel))
    check(low > 0.0 and low < 0.035, clip + " toe height " + str(low))
    check(drift < 0.1, clip + " stance drift " + str(drift))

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
    if game._anim == null or not game.verify_animations():
        push_error("Missing or static rig")
        quit(1)
        return
    skeleton = game._find_skeleton(game._asset_model)
    check(game._strides.size() == 3, "three measured strides")
    for key in game._strides:
        inspect_cycle(key, game._strides[key])
    game._anim.stop()
    game._anim.play(game._choose_clip("idle", false), 0)
    game._anim.advance(0)
    await sample(30, "idle")
    check(game._player.is_on_floor() and point("pelvis").y > 0.85, "standing")
    game._move = Vector2.UP
    await sample(100, "walk", true)
    check(absf(game._player.get_real_velocity().length() - 1.45) < 0.02, "walk speed")
    game._touch_run = true
    await sample(80, "run", true)
    check(absf(game._player.get_real_velocity().length() - 6.0) < 0.02, "run speed")
    game._touch_run = false
    game._touch_crouch = true
    await sample(120, "crouch", true)
    check(is_equal_approx(game._capsule.height, 1.2), "crouch collider")
    check(absf(game._player.get_real_velocity().length() - 1.0) < 0.02, "crouch speed")
    game._move = Vector2.ZERO
    await sample(35, "crouch")
    check(point("pelvis").y < 0.6, "crouched hips")
    game._touch_crouch = false
    await sample(35, "idle")
    game._jump = true
    await sample(7, "takeoff")
    await sample(26, "jump")
    check(game._player.position.y > 1.2, "apex")
    await sample(35, "land")
    await sample(35, "idle")
    check(game._player.is_on_floor() and absf(game._player.position.y) < 0.01, "ground contact")
    print("Regression failures: ", failures)
    quit(0 if failures == 0 else 1)
