"""Merge animation channels into the mannequin GLB by glTF node name."""
import math, json, struct, pathlib, sys
p = pathlib.Path(sys.argv[1])
def read(f):
    b = f.read_bytes()
    n = struct.unpack_from("<I", b, 12)[0]
    j = json.loads(b[20:20+n])
    return j, b[28+n:] if len(b)>20+n else b""
model = p / "KinemIQ_Mannequin.glb"
j, raw = read(model)
data = bytearray(raw)
names = {n.get("name"): i for i,n in enumerate(j["nodes"]) if n.get("name")}
j["animations"] = []
joints = {i for skin in j.get("skins", []) for i in skin["joints"]}
# The pinned clips encode absolute local TRS. Their default nodes are
# posed (frame zero), not an alternative bind skeleton. Keep the mannequin
# inverse bind matrices and original samples, including pelvis translation.
def hierarchy(doc):
    nodes = doc["nodes"]
    parents = {}
    for parent in nodes:
        for index in parent.get("children", []):
            child = nodes[index]
            name = child["name"]
            if name in parents:
                raise ValueError("Ambiguous node: " + name)
            parents[name] = parent["name"]
    return parents

parents = hierarchy(j)
joint_names = {j["nodes"][i]["name"] for i in joints}
if len(joint_names) != len(joints) or any(set(s["joints"]) != joints for s in j["skins"]):
    raise ValueError("Incompatible mannequin skins")

wanted = {"idle_relaxed","walk_forwards","run_sprint","run_jog_forwards","idle_crouching","walk_crouched_forwards","jump_in_the_air","jump_take_off","jump_landing"}
strides = {}
for f in sorted(p.glob("*.glb")):
    if f == model or f.stem.lower() not in wanted: continue
    a, blob = read(f)
    source = hierarchy(a)
    for name in joint_names:
        if source.get(name) != parents[name]:
            raise ValueError(f"{f}: parent mismatch for {name}")
    for anim in a.get("animations", []):
        channels = []
        samplers = []
        for ch in anim["channels"]:
            target = ch["target"]
            name = a["nodes"][target["node"]].get("name")
            if name not in names or names[name] not in joints or target["path"] not in ("rotation", "translation"): continue
            sampler = dict(anim["samplers"][ch["sampler"]])
            if sampler.get("interpolation","LINEAR") not in ("LINEAR","STEP"):
                raise RuntimeError("Unsupported interpolation: "+f.name)
            for k in ("input","output"):
                acc = dict(a["accessors"][sampler[k]])
                view = dict(a["bufferViews"][acc["bufferView"]])
                start = view.get("byteOffset",0)
                while len(data)%4: data.append(0)
                view["byteOffset"] = len(data)
                view["buffer"] = 0
                chunk = bytearray(blob[start:start+view["byteLength"]])
                # root rotates -90 degrees about X: pelvis local Z is up.
                # Remove only linear travel, retaining sway and vertical motion.
                if k == "output" and target["path"] == "translation" and f.stem.startswith(("Walk_", "Run_")):
                    if acc["type"] != "VEC3" or acc["componentType"] != 5126 or "sparse" in acc:
                        raise ValueError("Expected float pelvis samples")
                    times = j["accessors"][sampler["input"]]
                    time_view = j["bufferViews"][times["bufferView"]]
                    frames = []
                    for i in range(acc["count"]):
                        t = struct.unpack_from("<f", data, time_view["byteOffset"] +
                            times.get("byteOffset", 0) + i * time_view.get("byteStride", 4))[0]
                        offset = acc.get("byteOffset", 0) + i * view.get("byteStride", 12)
                        frames.append((t, offset, *struct.unpack_from("<ff", chunk, offset)))
                    start_t, _, x0, y0 = frames[0]
                    end_t, _, x1, y1 = frames[-1]
                    if y1 >= y0 or end_t <= start_t:
                        raise ValueError("Expected forward travel")
                    strides[f.stem.lower()] = y0 - y1
                    for t, offset, x, y in frames:
                        phase = (t - start_t) / (end_t - start_t)
                        struct.pack_into("<ff", chunk, offset, x - phase*(x1-x0), y - phase*(y1-y0))
                    acc.pop("min", None)
                    acc.pop("max", None)
                # Pinned CC0 jog: right toe grazes the ground during swing
                # (samples 3-4). Ease extra knee flexion in/out in local X.
                if k == "output" and f.stem == "Run_jog_forwards" and name == "calf_r":
                    if (acc["type"], acc["componentType"], acc["count"]) != ("VEC4", 5126, 27):
                        raise ValueError("Unexpected jog track")
                    for frame, degrees in enumerate((0, 3, 10, 17, 15, 7, 2, 0)):
                        offset = acc.get("byteOffset", 0) + frame * view.get("byteStride", 16)
                        x, y, z, w = struct.unpack_from("<4f", chunk, offset)
                        half = math.radians(degrees) / 2
                        c, s = math.cos(half), math.sin(half)
                        struct.pack_into("<4f", chunk, offset, c*x+s*w, c*y+s*z, c*z-s*y, c*w-s*x)
                    quaternions = [
                        struct.unpack_from("<4f", chunk, acc.get("byteOffset", 0) + i * view.get("byteStride", 16))
                        for i in range(acc["count"])
                    ]
                    acc["min"] = [min(values) for values in zip(*quaternions)]
                    acc["max"] = [max(values) for values in zip(*quaternions)]
                data.extend(chunk)
                acc["bufferView"] = len(j.setdefault("bufferViews",[]))
                j["bufferViews"].append(view)
                sampler[k] = len(j.setdefault("accessors",[]))
                j["accessors"].append(acc)
            channels.append({"sampler":len(samplers),"target":{"node":names[name],"path":target["path"]}})
            samplers.append(sampler)
        targets = [(c["target"]["node"], c["target"]["path"]) for c in channels]
        required = {(i, "rotation") for i in joints} | {(names["pelvis"], "translation")}
        if set(targets) != required or len(targets) != len(required):
            raise ValueError(f"{f}: incomplete or duplicate joint tracks")
        if channels:
            j["animations"].append({"name":f.stem.lower(),"channels":channels,"samplers":samplers})
            print(f.stem, len(channels))
        else:
            raise RuntimeError("No matching channels: "+f.name)
if {a["name"] for a in j["animations"]} != wanted:
    raise RuntimeError("Missing required clips")
while len(data)%4: data.append(0)
j["buffers"][0]["byteLength"] = len(data)
encoded = json.dumps(j,separators=(",",":")).encode()
encoded += b" " * (-len(encoded)%4)
model.write_bytes(struct.pack("<4sII",b"glTF",2,28+len(encoded)+len(data))+struct.pack("<I4s",len(encoded),b"JSON")+encoded+struct.pack("<I4s",len(data),b"BIN\\x00".replace(b"\\x00",bytes([0])))+data)
(p / "strides.json").write_text(json.dumps(strides))
for f in p.glob("*.glb"):
    if f != model: f.unlink()
