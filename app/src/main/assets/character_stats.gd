extends RefCounted

var id: String
var strength: float
var agility: float
var mass_kg: float

func _init(actor: String, attributes: Dictionary) -> void:
    id = actor
    strength = attributes.strength
    agility = attributes.agility
    mass_kg = attributes.mass_kg
