extends SceneTree

const Motor = preload("res://motor.gd")
const Rig = preload("res://locomotion.gd")
var actors := []
var camera: Camera3D
var caption: Label

func _initialize():
    call_deferred("_start")

func _start():
    var output := OS.get_environment("PUPU_FRAMES")
    if output.is_empty() or DisplayServer.get_name() == "headless":
        quit(1)
        return
    var g = load("res://main.tscn").instantiate()
    root.add_child(g)
    g.set_physics_process(false)
    g.controls.queue_free()
    g.motor.queue_free()
    g.view.queue_free()
    await physics_frame
    var ui := CanvasLayer.new()
    root.add_child(ui)
    caption = Label.new()
    caption.position = Vector2(30, 18)
    caption.add_theme_font_size_override("font_size", 28)
    caption.add_theme_constant_override("outline_size", 6)
    ui.add_child(caption)
    var row := {"version":1,"parameters":{},"characters":{}}
    for mass in [60,80,120]:
        row.characters[str(mass)] = {"mass_kg":mass}
    for i in 3:
        var m := Motor.new()
        m.actor_id = str([60,80,120][i])
        g.add_child(m)
        m.configure(row, true)
        m.position = Vector3(-18, 0.01, (i - 1) * 3.8 - 8)
        var pose := Rig.new()
        m.add_child(pose)
        pose.rotation.y = -PI / 2
        var tag := Label3D.new()
        tag.text = m.actor_id + " кг"
        tag.position.y = 2.1
        tag.font_size = 48
        tag.pixel_size = 0.0075
        tag.outline_size = 12
        tag.billboard = BaseMaterial3D.BILLBOARD_ENABLED
        m.add_child(tag)
        actors.append([m,pose])
    camera = Camera3D.new()
    root.add_child(camera)
    camera.current = true
    camera.projection = Camera3D.PROJECTION_ORTHOGONAL
    camera.size = 9.5
    for i in 365:
        await physics_frame
        var direction := Vector3.RIGHT if i >= 35 and i < 245 else Vector3.ZERO
        var average := 0.0
        for pair in actors:
            pair[0].tick(1.0 / 60.0, direction, true, false, i == 191)
            pair[1].tick(1.0 / 60.0, direction)
            average += pair[0].position.x / 3.0
        var focus := Vector3(average, 1.15, -8)
        camera.position = focus + Vector3(0, 12, 14)
        camera.look_at(focus)
        camera.force_update_transform()
        caption.text = "Пупу   /   Сила 10    Ловкость 10       %.2f с" % (i / 60.0)
        if i % 3 == 0:
            RenderingServer.force_draw()
            if root.get_texture().get_image().save_png(output.path_join("%04d.png" % i)) != OK:
                quit(1)
                return
    quit()
