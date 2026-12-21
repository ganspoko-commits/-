extends RefCounted

const Stats = preload("res://character_stats.gd")
const ATTR := ["strength", "agility", "mass_kg"]
static var spec: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://biomechanics.json"))
var stats: Stats
var p: Dictionary
var version: int
var accel: float
var brake: float
var walk: float
var run: float
var sprint: float
var crouch: float
var height: float
var launch: float
var turn: float
var transition: float
var grip: float
var ik_scale: float

static func _number(x: Variant) -> bool:
    return (x is float or x is int) and is_finite(x)

static func _valid_actor(values: Dictionary, cfg: Dictionary) -> bool:
    for key in values:
        if key not in ATTR:
            return false
    for key in ATTR:
        var value: Variant = values.get(key, cfg[key])
        if not _number(value) or value < cfg[key + "_min"] or value > cfg[key + "_max"]:
            return false
    return true

static func parameters(row: Dictionary) -> Dictionary:
    if row.size() != 3 or not row.get("parameters") is Dictionary or not row.get("characters") is Dictionary:
        return {}
    if not _number(row.get("version")) or row.version != floor(row.version) or row.version < 1 or row.version > 2147483647:
        return {}
    var cfg := {}
    for key in row.parameters:
        if not spec.has(key):
            return {}
    for key in spec:
        var rule: Array = spec[key]
        var value: Variant = row.parameters.get(key, rule[0])
        if not _number(value) or value < rule[1] or value > rule[2]:
            return {}
        cfg[key] = float(value)
    for key in cfg:
        if key.ends_with("_min") and cfg[key] >= cfg[key.trim_suffix("_min") + "_max"]:
            return {}
    if cfg.walk >= cfg.run or cfg.run >= cfg.sprint or cfg.crouch > cfg.walk:
        return {}
    if cfg.contact >= cfg.release or cfg.turn_exit >= cfg.turn_enter or cfg.gait_down >= cfg.gait_up:
        return {}
    if not _valid_actor({}, cfg):
        return {}
    var identifier := RegEx.create_from_string("^[A-Za-z0-9_-]{1,48}$")
    for actor in row.characters:
        if not actor is String or identifier.search(actor) == null:
            return {}
        if actor.is_empty() or actor.length() > 48 or not row.characters[actor] is Dictionary or not _valid_actor(row.characters[actor], cfg):
            return {}
    return cfg

func _init(actor := "player", row := {"version":1,"parameters":{},"characters":{}}) -> void:
    p = parameters(row)
    if p.is_empty():
        return
    version = row.version
    var attributes := p.duplicate()
    attributes.merge(row.characters.get(actor, {}), true)
    stats = Stats.new(actor, attributes)
    accel = bounded("accel", p.acceleration * factor("accel"))
    brake = bounded("brake", p.braking * factor("brake"))
    var scale := factor("speed")
    walk = bounded("speed", p.walk * scale)
    run = bounded("speed", p.run * scale)
    sprint = bounded("speed", p.sprint * scale)
    crouch = bounded("speed", p.crouch * scale)
    height = bounded("jump", p.height * factor("jump"))
    launch = sqrt(2.0 * p.gravity * height)
    turn = deg_to_rad(bounded("turn", p.turn_deg * factor("turn")))
    transition = bounded("blend", p.transition * factor("blend"))
    grip = p.gravity * p.traction / p.inertia
    ik_scale = p.transition / transition

func factor(key: String) -> float:
    return (pow(stats.strength / p.strength_ref, p[key + "_s"])
        * pow(stats.agility / p.agility_ref, p[key + "_a"])
        * pow(stats.mass_kg / p.mass_ref, p[key + "_m"]))

func bounded(key: String, value: float) -> float:
    return clampf(value, p[key + "_min"], p[key + "_max"])

func target(axis: float, fast: bool, low: bool) -> float:
    if low:
        return axis * crouch
    if not fast:
        if p.jog_default < 0.5:
            return axis * walk
        # Аналоговый ход как в GTA и Dark Souls: лёгкий наклон стика даёт шаг,
        # полный наклон даёт бег трусцой. Спринт остаётся отдельным режимом.
        if axis <= p.stick_walk:
            return walk * axis / p.stick_walk
        return lerpf(walk, run, (axis - p.stick_walk) / (1.0 - p.stick_walk))
    if axis <= p.stick_run:
        return run * axis / p.stick_run
    return lerpf(run, sprint, (axis - p.stick_run) / (1.0 - p.stick_run))

func energy(v: Vector3) -> float:
    return 0.5 * stats.mass_kg * v.length_squared()

func recovery_time(impact: float) -> float:
    return bounded("recovery", p.recovery * pow(impact / p.impact_ref, p.impact_power))

func blend_time(momentum: Vector3, phase: float) -> float:
    var load_ratio: float = momentum.length() / (p.mass_ref * p.sprint)
    var swing := absf(sin(TAU * phase))
    return bounded("blend", transition * (1.0 + p.momentum_weight * load_ratio * p.inertia + p.phase_weight * swing))
