extends RefCounted
const Model = preload("res://biomechanics.gd")
var base: String
var latest := {}
var checked := ""

func _init(folder := "user://") -> void:
    base = folder
    for name in ["balance-a.json", "balance-b.json"]:
        var row := read(name)
        if row.get("version", 0) > latest.get("version", 0):
            latest = row

func read(name: String) -> Dictionary:
    var file := FileAccess.open(base.path_join(name), FileAccess.READ)
    if not file or file.get_length() > 65536:
        return {}
    var value: Variant = JSON.parse_string(file.get_as_text())
    if not value is Dictionary or Model.parameters(value).is_empty():
        return {}
    return value

func poll() -> void:
    var path := base.path_join("balance-inbox.json")
    var input := FileAccess.open(path, FileAccess.READ)
    if not input or input.get_length() > 65536:
        return
    var text := input.get_as_text()
    if text == checked:
        return
    var row: Variant = JSON.parse_string(text)
    if not row is Dictionary or Model.parameters(row).is_empty() or row.version <= latest.get("version", 0):
        checked = text
        return
    # Overwrite the older slot only, and read it back before accepting.
    var a := read("balance-a.json")
    var b := read("balance-b.json")
    var name := "balance-a.json" if a.get("version",0) <= b.get("version",0) else "balance-b.json"
    var output := FileAccess.open(base.path_join(name), FileAccess.WRITE)
    if not output:
        return
    output.store_string(text)
    output.close()
    if read(name) == row:
        latest = row
        checked = text
