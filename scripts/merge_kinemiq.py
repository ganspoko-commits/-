"""Merge animation channels into the mannequin GLB by glTF node name."""
import json, struct, pathlib, sys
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
def mul(a,b):
    x,y,z,w=a; X,Y,Z,W=b
    return (w*X+x*W+y*Z-z*Y,w*Y-x*Z+y*W+z*X,w*Z+x*Y-y*X+z*W,w*W-x*X-y*Y-z*Z)
def inv(q):
    x,y,z,w=q
    return (-x,-y,-z,w)
def rotation(node):
    if "matrix" in node:
        raise RuntimeError("Matrix rest transform requires explicit conversion")
    return node.get("rotation",[0,0,0,1])
wanted = {"idle_relaxed","walk_forwards","run_sprint","idle_crouching","walk_crouched_forwards","jump_in_the_air","jump_take_off","jump_landing"}
for f in sorted(p.glob("*.glb")):
    if f == model or f.stem.lower() not in wanted: continue
    a, blob = read(f)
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
            kind = target["path"]
            source_node = a["nodes"][target["node"]]
            dest_node = j["nodes"][names[name]]
            source_rest = rotation(source_node)
            dest_rest = rotation(j["nodes"][names[name]])
            correction = mul(dest_rest,inv(source_rest))
            for k in ("input","output"):
                acc = dict(a["accessors"][sampler[k]])
                view = dict(a["bufferViews"][acc["bufferView"]])
                start = view.get("byteOffset",0)
                while len(data)%4: data.append(0)
                view["byteOffset"] = len(data)
                view["buffer"] = 0
                chunk = bytearray(blob[start:start+view["byteLength"]])
                if k == "output" and kind == "rotation":
                    if acc["componentType"] != 5126 or acc["type"] != "VEC4" or "sparse" in acc:
                        raise RuntimeError("Unsupported quaternion accessor")
                    for frame in range(acc["count"]):
                        offset = acc.get("byteOffset",0)+frame*view.get("byteStride",16)
                        q = struct.unpack_from("<4f",chunk,offset)
                        struct.pack_into("<4f",chunk,offset,*mul(correction,q))
                if k == "output" and kind == "translation":
                    if acc["componentType"] != 5126 or acc["type"] != "VEC3" or "sparse" in acc:
                        raise RuntimeError("Unsupported translation accessor")
                    src = source_node.get("translation", [0,0,0])
                    dst = dest_node.get("translation", [0,0,0])
                    for frame in range(acc["count"]):
                        offset = acc.get("byteOffset",0)+frame*view.get("byteStride",12)
                        v = struct.unpack_from("<3f",chunk,offset)
                        struct.pack_into("<3f",chunk,offset,*(v[i]-src[i]+dst[i] for i in range(3)))
                data.extend(chunk)
                acc["bufferView"] = len(j.setdefault("bufferViews",[]))
                j["bufferViews"].append(view)
                sampler[k] = len(j.setdefault("accessors",[]))
                j["accessors"].append(acc)
            channels.append({"sampler":len(samplers),"target":{"node":names[name],"path":target["path"]}})
            samplers.append(sampler)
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
for f in p.glob("*.glb"):
    if f != model: f.unlink()
