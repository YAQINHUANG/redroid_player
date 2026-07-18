import requests
import re
import json
import urllib3
urllib3.disable_warnings()

headers = {
    'User-Agent': 'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36',
    'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
    'Accept-Language': 'en-US,en;q=0.9',
}

session = requests.Session()
session.headers.update(headers)
session.verify = False

print("Trying apkpure download page with X-Requested-With...")
try:
    url = "https://apkpure.net/cn/douyin/com.ss.android.ugc.aweme/download"
    session.headers['X-Requested-With'] = 'XMLHttpRequest'
    r = session.get(url, timeout=15)
    print(f"Status: {r.status_code}, Length: {len(r.text)}")

    version_match = re.findall(r'data-version="([^"]*)"', r.text)
    print(f"Versions: {version_match[:5]}")

    dl_id = re.findall(r'data-dt_id="(\d+)"', r.text)
    print(f"dt_ids: {dl_id[:5]}")

    apk_links = re.findall(r'(https?://d\.apkpure\.net[^"\']+)', r.text)
    for l in apk_links[:5]:
        print(f"  d.apkpure: {l[:200]}")

    xapk_links = re.findall(r'(https?://[^"\']*xapk[^"\']*)', r.text, re.I)
    for l in xapk_links[:5]:
        if 'css' not in l and 'js' not in l:
            print(f"  xapk: {l[:200]}")

    all_urls = re.findall(r'https?://[a-zA-Z0-9._/\-?=&%]+', r.text)
    for u in all_urls:
        if any(k in u.lower() for k in ['download', 'xapk', 'd.apkpure', 'cdn', 'b.apkpure']):
            if not any(e in u for e in ['.css', '.js', '.png', '.jpg', '.svg', '.woff', '.ico', '.gif']):
                print(f"  -> {u[:250]}")
except Exception as e:
    print(f"Error: {e}")

print("\nTrying apkpure latest version URL...")
try:
    url = "https://apkpure.net/cn/douyin/com.ss.android.ugc.aweme/downloading"
    r = session.get(url, timeout=15)
    print(f"Status: {r.status_code}, Length: {len(r.text)}")
    ct = r.headers.get('Content-Type', '')
    print(f"Content-Type: {ct}")
    if 'apk' in ct or 'octet' in ct or len(r.content) > 10000000:
        with open('douyin.apk', 'wb') as f:
            f.write(r.content)
        print(f"SAVED! size={len(r.content)}")
    else:
        apk_links = re.findall(r'(https?://[^"\']+\.apk[^"\']*)', r.text)
        print(f"APK links: {apk_links[:5]}")
        xapk_links = re.findall(r'(https?://[^"\']+\.xapk[^"\']*)', r.text)
        print(f"XAPK links: {xapk_links[:5]}")
except Exception as e:
    print(f"Error: {e}")
