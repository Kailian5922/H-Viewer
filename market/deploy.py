#!/usr/bin/env python3
"""Build + deploy the H-Viewer custom market to Cloudflare Worker.

Market URL: https://hmarket.cilin.dpdns.org/source.json
To publish rule updates: edit sites/*.json (or re-copy from your_files),
bump VERSION below, run this script. Users then tap 更新 in the market.
"""
import json, subprocess, sys, os

BASE = "https://hmarket.cilin.dpdns.org"
VERSION = 2026122703          # bump on every market publish
LAST_UPDATE = "2026-12-27 16:28:00"
HERE = os.path.dirname(os.path.abspath(__file__))
ICON = "https://raw.githubusercontent.com/H-Viewer-Sites/Index/master/icons/"

# slug, title, author, icon, description, category
SITES = [
    ("cosplaytele", "CosplayTele", "守岸人", "",
     "Cosplay 图包+视频，分类/排序/热搜，视频可真下载", "Cosplay图站"),
    ("zngirls", "宅男女神", "守岸人", ICON + "宅男女神.png",
     "原站已死，替代源 GravureLab：中文套图 3.6 万本，48 分类", "写真图站"),
    ("xiuren", "秀人", "守岸人", ICON + "%E7%A7%80%E4%BA%BA.png",
     "专注模特写真及周边产业的互动平台（修复版）", "写真图站"),
    ("rosi", "Rosi", "守岸人", ICON + "Rosi.png",
     "性感美女写真（修复版）", "写真图站"),
    ("meizitu2", "妹子图2", "守岸人", ICON + "%E5%A6%B9%E5%AD%90%E5%9B%BE2.png",
     "小清新/模特/妹子图每日精选（修复版）", "写真图站"),
    ("girlatlas", "美女图片集", "守岸人", ICON + "美女图片集.png",
     "美媛馆/尤果网/推女郎等国模写真（修复版）", "写真图站"),
    ("nudeatlas", "Nude-Atlas", "守岸人", ICON + "Nude-Atlas.png",
     "国外的裸体写真站，各国的都有（修复版）", "写真图站"),
]

def build():
    cats = {}
    files = {}
    sid = 1000
    for slug, title, author, icon, desc, cat in SITES:
        path = os.path.join(HERE, "sites", slug + ".json")
        rule = json.load(open(path, encoding="utf-8"))
        assert rule["title"] == title, (slug, rule["title"], title)
        files["/sites/%s.json" % slug] = json.dumps(rule, ensure_ascii=False)
        sid += 1
        cats.setdefault(cat, []).append({
            "sid": sid, "title": title, "author": author, "icon": icon,
            "description": desc, "json": "%s/sites/%s.json" % (BASE, slug),
            "versionCode": VERSION, "lastUpdate": LAST_UPDATE, "r18": False,
        })
    source = [{"cid": i + 1, "title": t, "english": t, "r18": False, "sites": s}
              for i, (t, s) in enumerate(cats.items())]
    files["/source.json"] = json.dumps(source, ensure_ascii=False)
    with open(os.path.join(HERE, "source.json"), "w", encoding="utf-8") as f:
        f.write(files["/source.json"])
    worker = (
        "const FILES = " + json.dumps(files, ensure_ascii=False) + ";\n"
        "export default { async fetch(req) {\n"
        "  const p = new URL(req.url).pathname;\n"
        "  const body = FILES[p];\n"
        "  if (body === undefined) return new Response('not found', {status: 404});\n"
        "  return new Response(body, {headers: {'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-cache'}});\n"
        "} };\n"
    )
    with open(os.path.join(HERE, "worker.js"), "w", encoding="utf-8") as f:
        f.write(worker)
    return worker

def deploy(worker):
    code = (
        "async () => {\n"
        "  const code = " + json.dumps(worker) + ";\n"
        "  const metadata = {main_module: 'worker.js', compatibility_date: '2024-01-01'};\n"
        "  const form = new FormData();\n"
        "  form.append('metadata', new Blob([JSON.stringify(metadata)], {type: 'application/json'}));\n"
        "  form.append('worker.js', new Blob([code], {type: 'application/javascript+module'}), 'worker.js');\n"
        "  const up = await cloudflare.request({method: 'PUT', path: `/accounts/${accountId}/workers/scripts/hviewer-market`, body: form});\n"
        "  const dom = await cloudflare.request({method: 'PUT', path: `/accounts/${accountId}/workers/domains`, body: {hostname: 'hmarket.cilin.dpdns.org', service: 'hviewer-market', zone_id: 'cab680939835456d545c1aa8662ff181', environment: 'production'}});\n"
        "  return {upload: up.success, domain: dom.success, hostname: dom.result && dom.result.hostname};\n"
        "}"
    )
    r = subprocess.run(["/opt/hatch/bin/cloudflare", "execute", "--arguments-json",
                        json.dumps({"code": code})], capture_output=True, text=True)
    print(r.stdout[-2000:])
    if r.returncode != 0:
        print(r.stderr[-2000:], file=sys.stderr); sys.exit(1)

if __name__ == "__main__":
    deploy(build())
    print("deployed", BASE + "/source.json", "version", VERSION)
