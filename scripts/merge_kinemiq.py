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
j.setdefault("animations", [])
for f in sorted(p.glob("*.glb")):
    if f == model: continue
    a, blob = read(f)
    for anim in a.get("animations", []):
        channels = []
        samplers = []
        for ch in anim["channels"]:
            target = ch["target"]
            name = a["nodes"][target["node"]].get("name")
            if name not in names or target["path"] not in ("translation","rotation","scale"): continue
            sampler = dict(anim["samplers"][ch["sampler"]])
            for k in ("input","output"):
                acc = dict(a["accessors"][sampler[k]])
                view = dict(a["bufferViews"][acc["bufferView"]])
                start = view.get("byteOffset",0)
                while len(data)%4: data.append(0)
                view["byteOffset"] = len(data)
                view["buffer"] = 0
                data.extend(blob[start:start+view["byteLength"]])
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
while len(data)%4: data.append(0)
j["buffers"][0]["byteLength"] = len(data)
encoded = json.dumps(j,separators=(",",":")).encode()
encoded += b" " * (-len(encoded)%4)
model.write_bytes(struct.pack("<4sII",b"glTF",2,28+len(encoded)+len(data))+struct.pack("<I4s",len(encoded),b"JSON")+encoded+struct.pack("<I4s",len(data),b"BIN\\x00".replace(b"\\x00",bytes([0])))+data)
for f in p.glob("*.glb"):
    if f != model: f.unlink()
