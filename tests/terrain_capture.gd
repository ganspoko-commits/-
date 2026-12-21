extends SceneTree

var game
var camera: Camera3D
var output := OS.get_environment("PUPU_FRAMES")

func _initialize():
    call_deferred("_capture")

func traverse(label: String, start: Vector3, direction: Vector2, ticks: int):
    game.controls._move = Vector2.ZERO
    game.motor.velocity = Vector3.ZERO
    game.motor.position = start
    for i in 45:
        await physics_frame
    game.controls._move = direction
    for i in ticks:
        await physics_frame
        if i % 12 == 0:
            var center: Vector3 = game.motor.position + Vector3.UP * 0.9
            camera.position = center + Vector3(3.9, 0.35, -0.5)
            camera.look_at(center)
            camera.force_update_transform()
            RenderingServer.force_draw()
            if root.get_texture().get_image().save_png(output.path_join("%s-%03d.png" % [label, i])) != OK:
                quit(1)
                return
    print(label, " ", game.motor.position)

func _capture():
    if output.is_empty() or DisplayServer.get_name() == "headless":
        quit(1)
        return
    game = load("res://main.tscn").instantiate()
    root.add_child(game)
    camera = Camera3D.new()
    root.add_child(camera)
    camera.fov = 36
    camera.current = true
    await traverse("up", Vector3(-20, 0.05, -14), Vector2.UP, 324)
    await traverse("down", Vector3(-20, 3.05, -22), Vector2.DOWN, 348)
    for x in [10, 22, 34]:
        await traverse("ramp%d" % x, Vector3(x, 1.8, -28), Vector2.UP, 180)
    quit()
