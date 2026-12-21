extends GutTest

var game

func before_each():
    game = load("res://main.tscn").instantiate()
    add_child_autofree(game)
    await wait_physics_frames(20)

func touch(index, position, down):
    var event := InputEventScreenTouch.new()
    event.index = index
    event.position = position
    event.pressed = down
    game._input(event)

func drag(index, pos):
    var event := InputEventScreenDrag.new()
    event.index = index
    event.position = pos
    event.relative = Vector2(30, 80)
    game._input(event)

func test_multitouch():
    var center = game._stick.get_global_rect().get_center()
    touch(0, center, true)
    touch(1, Vector2(500, 300), true)
    drag(0, center + Vector2.UP * 90)
    drag(1, Vector2(530, 380))
    assert_eq(game._move, Vector2.UP)
    assert_lt(game._yaw, 0.0)
    assert_lt(game._pitch, -0.35)
    touch(1, Vector2.ZERO, false)
    assert_eq(game._stick_id, 0)
    game._notification(NOTIFICATION_APPLICATION_FOCUS_OUT)
    assert_eq(game._move, Vector2.ZERO)
    assert_eq(game._stick_id, -1)

func test_camera():
    game._block(Vector3(0, 2, 2), Vector3(5, 5, 0.3), Color.GRAY)
    await wait_physics_frames(10)
    assert_between(game._arm.get_hit_length(), 0.5, 2.0)
    game._yaw = PI
    await wait_physics_frames(10)
    assert_gt(game._arm.get_hit_length(), 4.8)

func test_clearance():
    game._touch_crouch = true
    await wait_physics_frames(5)
    game._block(Vector3(0, 1.5, 0), Vector3(2, 0.2, 2), Color.GRAY)
    game._touch_crouch = false
    await wait_physics_frames(10)
    assert_true(game._crouch)
    game._move = Vector2.UP
    await wait_physics_frames(110)
    assert_false(game._crouch)

func test_steps():
    game._player.position = Vector3(-20, 0.05, -14)
    game._move = Vector2.UP
    await wait_physics_frames(160)
    assert_gt(game._player.position.y, 1.2, str(game._player.position))
    assert_true(game._player.is_on_floor())

func wait_physics_frames(count):
    for i in count:
        await get_tree().physics_frame

func test_wall_and_braking():
    game._block(Vector3(0, 1, -2), Vector3(4, 2, 0.3), Color.GRAY)
    game._move = Vector2.UP
    game._touch_run = true
    await wait_physics_frames(50)
    assert_between(game._player.position.z, -1.60, -1.50)
    assert_eq(game._anim.assigned_animation, &"idle_relaxed")
    game._move = Vector2.DOWN
    await wait_physics_frames(25)
    assert_gt(game._player.get_real_velocity().z, 5.9)
    assert_gt(game._model.global_basis.z.dot(Vector3.FORWARD), 0.99)
    game._move = Vector2.ZERO
    await wait_physics_frames(20)
    assert_lt(game._player.get_real_velocity().length(), 0.05)

func test_touch_jump_while_running():
    game._move = Vector2.UP
    touch(1, game._run_button.get_global_rect().get_center(), true)
    await wait_physics_frames(24)
    assert_true(game._touch_run)
    touch(2, game._jump_button.get_global_rect().get_center(), true)
    await wait_physics_frames(30)
    assert_gt(game._player.position.y, 1.2)
    assert_eq(game._anim.assigned_animation, &"jump_in_the_air")
    await wait_physics_frames(45)
    assert_true(game._player.is_on_floor())
    assert_eq(game._anim.assigned_animation, &"run_sprint")
