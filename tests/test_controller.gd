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
    game.controls._input(event)

func drag(index, pos):
    var event := InputEventScreenDrag.new()
    event.index = index
    event.position = pos
    event.relative = Vector2(30, 80)
    game.controls._input(event)

func test_multitouch():
    var center = game.controls._stick.get_global_rect().get_center()
    touch(0, center, true)
    touch(1, Vector2(500, 300), true)
    drag(0, center + Vector2.UP * 90)
    drag(1, Vector2(530, 380))
    assert_eq(game.controls._move, Vector2.UP)
    assert_lt(game.controls._yaw, 0.0)
    assert_lt(game.controls._pitch, -0.35)
    touch(1, Vector2.ZERO, false)
    assert_eq(game.controls._stick_id, 0)
    game.controls._notification(NOTIFICATION_APPLICATION_FOCUS_OUT)
    assert_eq(game.controls._move, Vector2.ZERO)
    assert_eq(game.controls._stick_id, -1)

func test_camera():
    game._block(Vector3(0, 2, 2), Vector3(5, 5, 0.3), Color.GRAY)
    await wait_physics_frames(10)
    assert_between(game.view._arm.get_hit_length(), 0.5, 2.0)
    game.controls._yaw = PI
    await wait_physics_frames(3)
    assert_lt(game.view._arm.get_hit_length(), 2.6)
    await wait_physics_frames(26)
    assert_gt(game.view._arm.get_hit_length(), 4.8)

func test_clearance():
    game.controls._touch_crouch = true
    await wait_physics_frames(5)
    game._block(Vector3(0, 1.5, 0), Vector3(2, 0.2, 2), Color.GRAY)
    game.controls._touch_crouch = false
    await wait_physics_frames(10)
    assert_true(game.motor._crouch)
    game.controls._move = Vector2.UP
    await wait_physics_frames(110)
    assert_false(game.motor._crouch)

func test_steps():
    game.motor.position = Vector3(-20, 0.05, -14)
    game.controls._move = Vector2.UP
    var false_falls := 0
    for i in 360:
        await wait_physics_frames(1)
        if game.pose.state in [S.AIRBORNE, S.FALLING]:
            false_falls += 1
    assert_eq(false_falls, 0)
    assert_gt(game.motor.position.y, 2.98, str(game.motor.position))
    assert_true(game.motor.is_on_floor())

func wait_physics_frames(count):
    for i in count:
        await get_tree().physics_frame

func test_wall_and_braking():
    game._block(Vector3(0, 1, -2), Vector3(4, 2, 0.3), Color.GRAY)
    game.controls._move = Vector2.UP
    game.controls._touch_run = true
    await wait_physics_frames(50)
    assert_between(game.motor.position.z, -1.60, -1.50)
    assert_eq(game.pose._anim.assigned_animation, &"idle_relaxed")
    game.controls._move = Vector2.DOWN
    await wait_physics_frames(25)
    assert_gt(game.motor.get_real_velocity().z, 5.9)
    assert_gt(game.pose.global_basis.z.dot(Vector3.FORWARD), 0.99)
    game.controls._move = Vector2.ZERO
    await wait_physics_frames(20)
    assert_lt(game.motor.get_real_velocity().length(), 0.05)

func test_touch_jump_while_running():
    game.controls._move = Vector2.UP
    touch(1, game.controls._run_button.get_global_rect().get_center(), true)
    await wait_physics_frames(24)
    assert_true(game.controls._touch_run)
    touch(2, game.controls._jump_button.get_global_rect().get_center(), true)
    await wait_physics_frames(30)
    assert_gt(game.motor.position.y, 1.2)
    assert_eq(game.pose._anim.assigned_animation, &"jump_in_the_air")
    await wait_physics_frames(45)
    assert_true(game.motor.is_on_floor())
    assert_eq(game.pose._anim.assigned_animation, &"run_sprint")

const S = preload("res://locomotion.gd").State

func test_deadzone_and_gaits():
    game.controls.deadzone = 0.2
    game.controls._move = Vector2.UP * 0.18
    await wait_physics_frames(8)
    assert_eq(game.pose.state, S.IDLE)
    game.controls._move = Vector2.UP * 0.6
    await wait_physics_frames(2)
    assert_eq(game.pose.state, S.START)
    await wait_physics_frames(16)
    assert_almost_eq(game.motor.speed, 0.725, 0.015)
    assert_eq(game.pose.state, S.WALK)
    game.controls._touch_run = true
    await wait_physics_frames(18)
    assert_eq(game.pose.state, S.RUN)
    assert_eq(game.pose._anim.assigned_animation, &"run_jog_forwards")
    game.controls._move = Vector2.UP
    await wait_physics_frames(18)
    assert_eq(game.pose.state, S.SPRINT)
    game.controls._move = Vector2.ZERO
    await wait_physics_frames(4)
    assert_eq(game.pose.state, S.STOP)
    await wait_physics_frames(20)
    assert_eq(game.pose.state, S.IDLE)

func test_pivots():
    game.controls._touch_run = true
    game.controls._move = Vector2.UP
    await wait_physics_frames(25)
    for axis in [Vector2.RIGHT, Vector2.LEFT]:
        game.controls._move = axis
        await wait_physics_frames(2)
        assert_eq(game.pose.state, S.TURN)
        await wait_physics_frames(35)
        assert_gt((-game.pose.global_basis.z).dot(Vector3(axis.x, 0, axis.y)), 0.99)
        assert_eq(game.pose.state, S.SPRINT)

func test_coyote_and_no_double_jump():
    game.motor.position = Vector3(10, 0.55, 23)
    await wait_physics_frames(15)
    game.controls._touch_run = true
    game.controls._move = Vector2.UP
    for i in 90:
        await wait_physics_frames(1)
        if not game.motor.is_on_floor():
            break
    assert_false(game.motor.is_on_floor())
    await wait_physics_frames(2)
    game.controls._jump = true
    await wait_physics_frames(2)
    assert_eq(game.pose.state, S.JUMP_TAKEOFF)
    assert_gt(game.motor.velocity.y, 4.5)
    game.controls._jump = true
    await wait_physics_frames(13)
    assert_eq(game.pose.state, S.AIRBORNE)
    assert_lt(game.motor.velocity.y, 3.3)

func test_buffered_landing():
    game.controls._jump = true
    await wait_physics_frames(59)
    assert_eq(game.pose.state, S.FALLING)
    game.controls._jump = true
    var landed := false
    for i in 12:
        await wait_physics_frames(1)
        landed = landed or game.pose.state == S.LANDING
    assert_true(landed)
    assert_eq(game.pose.state, S.JUMP_TAKEOFF)
    assert_gt(game.motor.velocity.y, 3.0)

func test_stair_descent():
    game.motor.position = Vector3(-20, 3.05, -22)
    await wait_physics_frames(15)
    game.controls._move = Vector2.DOWN
    var airborne := 0
    for i in 355:
        await wait_physics_frames(1)
        if not game.motor.is_on_floor():
            airborne += 1
    assert_lt(airborne, 3)
    assert_lt(game.motor.position.y, 0.02)

func test_ramps():
    for x in [10, 22, 34]:
        game.controls._move = Vector2.ZERO
        game.motor.velocity = Vector3.ZERO
        game.motor.position = Vector3(x, 1.8, -28)
        await wait_physics_frames(50)
        var height: float = game.motor.position.y
        game.controls._move = Vector2.UP
        await wait_physics_frames(95)
        assert_true(game.motor.is_on_floor())
        assert_gt(game.motor.position.y, height + 0.45)
        assert_almost_eq(game.motor.get_real_velocity().length(), 1.45, 0.08)
        game.controls._move = Vector2.DOWN
        await wait_physics_frames(95)
        assert_lt(game.motor.position.y, height + 0.30)

func test_live_stance():
    var rig: Skeleton3D = game.pose._rig
    for mode in ["walk", "run", "sprint", "crouch"]:
        game.controls._touch_crouch = mode == "crouch"
        game.controls._touch_run = mode in ["sprint", "run"]
        game.controls._move = Vector2.UP * (0.68 if mode == "run" else 1.0)
        game.motor.position = Vector3(0, 0.001, 0)
        await wait_physics_frames(45)
        var anchors := {}
        var worst := 0.0
        var contacts := 0
        var low := INF
        var length_error := 0.0
        for i in 140:
            await get_tree().physics_frame
            for toe in game.pose._toes:
                var foot := rig.global_transform * rig.get_bone_global_pose(toe).origin
                low = minf(low, foot.y)
                if foot.y < 0.035:
                    if not anchors.has(toe):
                        anchors[toe] = foot
                        contacts += 1
                    worst = maxf(worst, (foot - anchors[toe]).slide(Vector3.UP).length())
                else:
                    anchors.erase(toe)
                var bone := rig.get_bone_parent(toe)
                for link in 2:
                    var parent := rig.get_bone_parent(bone)
                    var length := rig.get_bone_global_pose(bone).origin.distance_to(rig.get_bone_global_pose(parent).origin)
                    length_error = maxf(length_error, absf(length - rig.get_bone_rest(bone).origin.length()))
                    bone = parent
        print("STANCE ", mode, " contacts=", contacts, " drift=", worst, " minimum=", low)
        assert_gt(contacts, 2)
        assert_lt(worst, 0.02)
        assert_gt(low, 0.0)
        assert_lt(length_error, 0.001)

func test_focus_and_crouch_toggle():
    var center = game.controls._stick.get_global_rect().get_center()
    touch(0, center, true)
    touch(1, Vector2(500, 300), true)
    drag(0, center + Vector2.UP * 75)
    touch(2, game.controls._crouch_button.get_global_rect().get_center(), true)
    await wait_physics_frames(10)
    assert_eq(game.pose.state, S.CROUCH_WALK)
    touch(0, center, false)
    await wait_physics_frames(12)
    assert_eq(game.pose.state, S.CROUCH)
    game.controls._notification(NOTIFICATION_APPLICATION_PAUSED)
    await wait_physics_frames(8)
    assert_eq(game.controls._look_id, -1)
    assert_eq(game.pose.state, S.IDLE)

func test_terrain_contact():
    var rig: Skeleton3D = game.pose._rig
    var ray := PhysicsRayQueryParameters3D.new()
    ray.exclude = [game.motor.get_rid()]
    for start in [Vector3(-20, 0.05, -14), Vector3(-20, 3.05, -22),
            Vector3(10, 1.8, -28), Vector3(22, 1.8, -28), Vector3(34, 1.8, -28)]:
        game.motor.position = start
        game.motor.velocity = Vector3.ZERO
        game.controls._move = Vector2.ZERO
        await wait_physics_frames(45)
        game.controls._move = Vector2.DOWN if start.z == -22 else Vector2.UP
        var gaps: Array[float] = []
        var dips := 0
        for i in (340 if start.x < 0 else 158):
            await get_tree().physics_frame
            var lowest := INF
            for toe in game.pose._toes:
                var foot := rig.global_transform * rig.get_bone_global_pose(toe).origin
                ray.from = foot + Vector3.UP * 0.55
                ray.to = foot + Vector3.DOWN * 0.8
                var hit: Dictionary = game.get_world_3d().direct_space_state.intersect_ray(ray)
                if not hit.is_empty():
                    lowest = minf(lowest, foot.y - hit.position.y - 0.015)
            if lowest < -0.05:
                dips += 1
            gaps.append(absf(lowest))
        gaps.sort()
        var median := gaps[gaps.size() / 2]
        var p90 := gaps[int(gaps.size() * 0.9)]
        print("CONTACT ", start, " median ", median, " p90 ", p90, " dips ", dips)
        # Regression budgets for this course. These allow brief edge misses.
        assert_lt(median, 0.02)
        assert_lt(p90, 0.10)
        assert_lt(float(dips) / gaps.size(), 0.04)
