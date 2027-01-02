#!/usr/bin/env python3
"""USBT Console OTA 发布脚本（照防火墙翻译那套）

用法：
    python3 tools/publish_ota.py "<更新说明，\\n 分隔>" [apk 路径]

做的事：
    1. 从 APK 读 versionCode/versionName，算 sha256
    2. 生成 dist/update.json（单文件自包含签名 {"payload":...,"sig":...}）
    3. 上传 dist/app-<版本>.apk、dist/app-latest.apk、dist/update.json 到 GitHub
    4. 刷新 jsDelivr 缓存，删掉上一版 APK
"""
import base64, hashlib, json, os, re, subprocess, sys, time, urllib.error, urllib.parse, urllib.request

USER = "kimzhoua"
REPO = "USBT-Console"
BRANCH = "main"
RAW = f"https://raw.githubusercontent.com/{USER}/{REPO}/{BRANCH}/dist"

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))       # .../USBT-Console/android
SECRETS = "/home/user/Doubao/secrets"
AAPT = "/home/user/toolchain/android-sdk/build-tools/34.0.0/aapt2"
TOKEN_FILE = os.path.join(SECRETS, "usbt_github_token.txt")


def token():
    if os.path.exists(TOKEN_FILE):
        return open(TOKEN_FILE).read().strip()
    return os.environ["GH_TOKEN"]


def headers():
    return {"Authorization": f"token {token()}", "Content-Type": "application/json",
            "Accept": "application/vnd.github+json"}


def get_sha(path):
    url = f"https://api.github.com/repos/{USER}/{REPO}/contents/{urllib.parse.quote(path)}?ref={BRANCH}"
    try:
        return json.load(urllib.request.urlopen(urllib.request.Request(url, headers=headers()), timeout=60)).get("sha")
    except Exception:
        return None


def put_file(path, content, message):
    body = {"message": message, "content": base64.b64encode(content).decode(), "branch": BRANCH}
    sha = get_sha(path)
    if sha:
        body["sha"] = sha
    url = f"https://api.github.com/repos/{USER}/{REPO}/contents/{urllib.parse.quote(path)}"
    req = urllib.request.Request(url, data=json.dumps(body).encode(), method="PUT", headers=headers())
    for attempt in range(6):
        try:
            urllib.request.urlopen(req, timeout=180)
            break
        except urllib.error.HTTPError as e:
            if e.code in (403, 429) and attempt < 5:
                wait = 5 * (attempt + 1)
                print(f"  限流，{wait}s 后重试 {path}")
                time.sleep(wait)
                continue
            raise
    print(f"  上传 {path}")


def delete_file(path):
    sha = get_sha(path)
    if not sha:
        return
    body = {"message": "cleanup old release", "sha": sha, "branch": BRANCH}
    url = f"https://api.github.com/repos/{USER}/{REPO}/contents/{urllib.parse.quote(path)}"
    req = urllib.request.Request(url, data=json.dumps(body).encode(), method="DELETE", headers=headers())
    try:
        urllib.request.urlopen(req, timeout=60)
        print(f"  删除旧文件 {path}")
    except Exception as exc:
        print(f"  删除失败 {path}: {exc}")


def apk_info(apk):
    out = subprocess.run([AAPT, "dump", "badging", apk], capture_output=True, text=True).stdout
    m = re.search(r"versionCode='(\d+)' versionName='([^']+)'", out)
    if not m:
        raise SystemExit("无法从 APK 读取版本信息")
    return int(m.group(1)), m.group(2)


def main():
    args = sys.argv[1:]
    notes = (args[0] if args else "").replace("\\n", "\n")
    apk = args[1] if len(args) > 1 else os.path.join(ROOT, "build", "app-debug.apk")
    code, name = apk_info(apk)
    data = open(apk, "rb").read()
    sha = hashlib.sha256(data).hexdigest()

    payload = json.dumps({
        "versionCode": code,
        "versionName": name,
        "apkUrl": f"{RAW}/app-{name}.apk",
        "rawApkUrl": f"{RAW}/app-{name}.apk",
        "manifestUrl": f"{RAW}/update.json",
        "sha256": sha,
        "size": len(data),
        "notes": notes,
    }, ensure_ascii=False, indent=2)

    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import padding
    key = serialization.load_pem_private_key(
        open(os.path.join(SECRETS, "usbt_manifest_private.pem"), "rb").read(), password=None)
    sig = base64.b64encode(key.sign(payload.encode(), padding.PKCS1v15(), hashes.SHA256())).decode()
    wrapper = json.dumps({"payload": payload, "sig": sig}, ensure_ascii=False, indent=2).encode()

    print(f"发布 v{name}（versionCode {code}） sha256={sha[:16]}…  {len(data)} 字节")
    put_file(f"dist/app-{name}.apk", data, f"Release v{name} apk")
    put_file("dist/app-latest.apk", data, f"Mirror v{name} apk")
    put_file("dist/update.json", wrapper, f"Release v{name} manifest")

    for p in ("update.json", f"app-{name}.apk", "app-latest.apk"):
        try:
            urllib.request.urlopen(
                f"https://purge.jsdelivr.net/gh/{USER}/{REPO}@main/dist/{p}", timeout=60).read()
            print(f"  已刷新 jsDelivr {p}")
        except Exception as exc:
            print(f"  刷新 {p} 失败（不影响 raw 源）: {exc}")

    keep = {f"dist/app-{name}.apk", "dist/app-latest.apk", "dist/update.json"}
    url = f"https://api.github.com/repos/{USER}/{REPO}/contents/{urllib.parse.quote('dist')}?ref={BRANCH}"
    try:
        for item in json.load(urllib.request.urlopen(urllib.request.Request(url, headers=headers()), timeout=60)):
            if item["path"] not in keep:
                delete_file(item["path"])
    except Exception as exc:
        print(f"  清理旧文件跳过: {exc}")

    print("完成：")
    print(f"  清单 {RAW}/update.json")
    print(f"  安装包 {RAW}/app-{name}.apk")


if __name__ == "__main__":
    main()
