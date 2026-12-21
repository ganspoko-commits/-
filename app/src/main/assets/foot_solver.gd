extends RefCounted

# A two-link solve in Skeleton3D space. Retain the animated bend plane
# and foot orientation, never write joint offsets, bind matrices or scale.
static func adjust(rig: Skeleton3D, toe: int, correction: Vector3) -> void:
    if correction.length_squared() < 0.000001:
        return
    var foot := rig.get_bone_parent(toe)
    var knee := rig.get_bone_parent(foot)
    var hip := rig.get_bone_parent(knee)
    var thigh := rig.get_bone_global_pose(hip)
    var shin := rig.get_bone_global_pose(knee)
    var ankle := rig.get_bone_global_pose(foot)
    var upper := shin.origin - thigh.origin
    var lower := ankle.origin - shin.origin
    var target := ankle.origin + rig.global_basis.inverse() * correction - thigh.origin
    var axis := target.normalized()
    var pole := upper.slide((upper + lower).normalized()).slide(axis)
    if pole.length_squared() < 0.000025:
        return
    var a := upper.length()
    var b := lower.length()
    var d := clampf(target.length(), absf(a - b) + 0.001, a + b - 0.0001)
    var along := (d*d + a*a - b*b) / (2.0*d)
    var bent := axis * along + pole.normalized() * sqrt(maxf(0, a*a - along*along))
    var upper_rotation := Quaternion(upper.normalized(), bent.normalized()) * thigh.basis.get_rotation_quaternion()
    var lower_rotation := Quaternion(lower.normalized(), (axis*d - bent).normalized()) * shin.basis.get_rotation_quaternion()
    var pelvis := rig.get_bone_global_pose(rig.get_bone_parent(hip)).basis.get_rotation_quaternion()
    rig.set_bone_pose_rotation(hip, (pelvis.inverse() * upper_rotation).normalized())
    rig.set_bone_pose_rotation(knee, (upper_rotation.inverse() * lower_rotation).normalized())
    rig.set_bone_pose_rotation(foot, (lower_rotation.inverse() * ankle.basis.get_rotation_quaternion()).normalized())
