extends SceneTree

func _initialize() -> void:
    call_deferred("_verify")

func _verify() -> void:
    var scene := load("res://main.tscn") as PackedScene
    if scene == null:
        quit(1)
        return
    var game := scene.instantiate()
    root.add_child(game)
    await process_frame
    var ok: bool = game.verify_animations()
    print("KinemIQ animation verification: ", ok)
    quit(0 if ok else 1)
