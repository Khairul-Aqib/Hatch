"""Serves the apps listed in apps.json to the Hatch phone app.

Listens on this computer only; "tailscale serve" makes it reachable from the tailnet.
Paths in apps.json are relative to this folder. Edits to it apply without a restart.
"""
import hashlib, html, http.server, json, os, pathlib, re, shutil, subprocess, threading

HERE = pathlib.Path(__file__).resolve().parent
PORT = 8765
SDK = pathlib.Path(os.environ.get("ANDROID_HOME") or pathlib.Path.home() / "Android/Sdk")
NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)

cache = {}
lock = threading.Lock()

def aapt2():
    tools = sorted(SDK.glob("build-tools/*/aapt2.exe"),
                   key=lambda p: [int(n) for n in re.findall(r"\d+", p.parent.name)])
    return str(tools[-1])

def inspect(apk):
    """Name, package, version and fingerprint of an APK, cached until the file changes."""
    stat = apk.stat()
    key = (str(apk), stat.st_mtime_ns, stat.st_size)
    with lock:
        if key not in cache:
            out = subprocess.run([aapt2(), "dump", "badging", str(apk)], capture_output=True, encoding="utf-8",
                                 errors="replace", check=True, creationflags=NO_WINDOW).stdout
            package = re.search(r"^package: name='([^']+)' versionCode='(\d*)' versionName='([^']*)'", out, re.M)
            label = re.search(r"^application-label:'(.*)'", out, re.M)
            digest = hashlib.sha256()
            with apk.open("rb") as file:
                for block in iter(lambda: file.read(1 << 20), b""):
                    digest.update(block)
            cache[key] = {
                "package": package[1], "versionCode": int(package[2] or 0), "versionName": package[3],
                "name": label[1] if label else package[1],
                "size": stat.st_size, "built": int(stat.st_mtime * 1000), "sha256": digest.hexdigest(),
            }
        return dict(cache[key])

def entries():
    return {e["id"]: e for e in json.loads((HERE / "apps.json").read_text(encoding="utf-8"))}

def catalog():
    apps = []
    for id, entry in entries().items():
        apk = HERE / entry["apk"]
        if not apk.is_file():
            continue
        try:
            info = inspect(apk)
        except Exception as error:  # A half-written APK during a build must not break the list.
            print(f"Skipping {id}: {error}", flush=True)
            continue
        notes = HERE / entry.get("notes", "")
        info["notes"] = notes.read_text(encoding="utf-8").strip() if notes.is_file() else ""
        info["id"] = id
        apps.append(info)
    return apps

STYLE = (
    "body{margin:0;padding:24px 14px;background:#111316;color:#ECEDF0;font-family:system-ui,sans-serif}"
    "main{max-width:520px;margin:auto}h1{margin:0 6px 4px;font-size:24px}"
    ".status{margin:0 6px 20px;font-size:12px;color:#9aa0a8}"
    ".status i{display:inline-block;width:8px;height:8px;border-radius:4px;background:#5fd08a;margin-right:8px}"
    ".row{display:flex;align-items:center;gap:14px;margin-bottom:8px;padding:12px;border-radius:16px;background:#1a1d22}"
    ".row img{width:52px;height:52px;border-radius:14px}.row div{flex:1}.row b{display:block;font-size:15px}"
    ".row small{font-size:12px;color:#9aa0a8}"
    ".row a{padding:9px 16px;border-radius:12px;background:#8ab4ff;color:#0b1220;font-size:13px;font-weight:600;text-decoration:none}"
)

def web_page(apps):
    """The browser view, used to get the store itself onto a phone."""
    rows = "".join(
        f'<div class="row"><img src="/icon/{a["id"]}" alt=""><div><b>{html.escape(a["name"])}</b>'
        f'<small>{html.escape(a["versionName"])} · {round(a["size"] / 1e6)} MB</small></div>'
        f'<a href="/apk/{a["id"]}">Download</a></div>'
        for a in apps)
    return ('<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
            f'<title>Hatch</title><style>{STYLE}</style><main><h1>Hatch</h1>'
            f'<p class="status"><i></i>Connected to laptop</p>{rows}</main>')

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass  # Started at login without a console, where there is nowhere to log to.

    def send(self, body, type):
        self.send_response(200)
        self.send_header("Content-Type", type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/apps.json":
            return self.send(json.dumps(catalog()).encode(), "application/json")
        if self.path == "/":
            return self.send(web_page(catalog()).encode(), "text/html; charset=utf-8")
        match = re.fullmatch(r"/(apk|icon)/([\w-]+)", self.path)
        entry = match and entries().get(match[2])
        file = entry and HERE / entry["apk" if match[1] == "apk" else "icon"]
        if not file or not file.is_file():
            return self.send_error(404)
        if match[1] == "icon":
            return self.send(file.read_bytes(), "image/png")
        with file.open("rb") as data:
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Length", str(os.fstat(data.fileno()).st_size))
            self.send_header("Content-Disposition", f'attachment; filename="{match[2]}.apk"')
            self.end_headers()
            shutil.copyfileobj(data, self.wfile)

if __name__ == "__main__":
    server = http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    print(f"Serving on http://127.0.0.1:{PORT}", flush=True)
    server.serve_forever()
