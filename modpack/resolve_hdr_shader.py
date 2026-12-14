#!/usr/bin/env python3
"""Pin the HDR shader pack (Revelation, Apache-2.0) into hdr-shader.json: one mrpack file entry per file at a fixed commit.
Listing files one by one puts shaders/ directly under shaderpacks/Revelation/; GitHub's zip nests it in a folder.
Network step, stdlib only: python3 -I modpack/resolve_hdr_shader.py"""
import hashlib, io, json, os, urllib.parse, urllib.request, zipfile

REPO, COMMIT = "HaringPro/Revelation", "9c23380bc62af3e23328adff06a58b125a52e21e"
HERE = os.path.dirname(os.path.abspath(__file__))

z = zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(f"https://github.com/{REPO}/archive/{COMMIT}.zip").read()))
files = []
for i in sorted(z.infolist(), key=lambda i: i.filename):
    path = i.filename.split("/", 1)[1]
    if i.is_dir() or not (path.startswith("shaders/") or path == "LICENSE"):
        continue
    data = z.read(i)
    files.append({"path": "shaderpacks/Revelation/" + path,
                  "hashes": {"sha1": hashlib.sha1(data).hexdigest(), "sha512": hashlib.sha512(data).hexdigest()},
                  "env": {"client": "required", "server": "unsupported"},
                  "downloads": [f"https://raw.githubusercontent.com/{REPO}/{COMMIT}/{urllib.parse.quote(path)}"],
                  "fileSize": len(data)})
with open(os.path.join(HERE, "hdr-shader.json"), "w", newline="\n") as fh:
    json.dump(files, fh, indent=1)
    fh.write("\n")
print(len(files), "files,", sum(f["fileSize"] for f in files), "bytes")
