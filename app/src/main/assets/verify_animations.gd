extends SceneTree

var failures := 0

func _initialize() -> void:
    call_deferred("_verify")

func check(ok: bool, label: String) -> void:
    print("PASS " if ok else "FAIL ", label)
    if not ok:
        failures += 1

func _verify() -> void:
    var scene := load("res://main.tscn") as PackedScene
    if scene == null:
        quit(1)
        return
    var game = scene.instantiate()
    root.add_child(game)
    for i in range(30):
        await physics_frame
    check(game.verify_animations(), "required animation clips and bone motion")
    check(game._player.is_on_floor(), "spawn settles on floor")
    game._move = Vector2(0, -1)
    for i in range(60):
        await physics_frame
    check(game._player.get_real_velocity().length() > 2.0, "walk speed")
    if game._anim != null:
        check(game._anim.assigned_animation == game._choose_clip("walk", true), "walk clip")
    game._touch_run = true
    for i in range(60):
        await physics_frame
    check(game._player.get_real_velocity().length() > 5.0, "run speed")
    if game._anim != null:
        check(game._anim.assigned_animation == game._choose_clip("run", true), "run clip")
    game._touch_crouch = true
    for i in range(60):
        await physics_frame
    check(is_equal_approx(game._capsule.height, 1.2), "crouch collider")
    check(game._player.get_real_velocity().length() < 2.0, "crouch speed")
    if game._anim != null:
        check(game._anim.assigned_animation == game._choose_clip("crouch", true), "crouch clip")
    game._move = Vector2.ZERO
    for i in range(60):
        await physics_frame
    check(game._player.get_real_velocity().length() < 0.1, "stop")
    check(game._camera.global_position.is_finite(), "camera finite")
    print("Regression failures: ", failures)
    quit(0 if failures == 0 else 1)
