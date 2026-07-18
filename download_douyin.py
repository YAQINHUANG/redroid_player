import cloudscraper
import os
import sys

scraper = cloudscraper.create_scraper(
    browser={'browser': 'chrome', 'platform': 'android', 'mobile': True}
)

url = "https://d.apkpure.net/b/APK/com.ss.android.ugc.aweme?version=latest"
headers = {
    'User-Agent': 'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36',
    'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
    'Accept-Language': 'en-US,en;q=0.9',
    'Referer': 'https://m.apkpure.com/',
}

print("Requesting:", url)
try:
    r = scraper.get(url, headers=headers, allow_redirects=True, timeout=30, stream=True)
    print(f"Status: {r.status_code}")
    print(f"Content-Type: {r.headers.get('Content-Type', 'N/A')}")
    print(f"Content-Disposition: {r.headers.get('Content-Disposition', 'N/A')}")
    print(f"Final URL: {r.url}")

    content_type = r.headers.get('Content-Type', '')
    if 'html' in content_type.lower():
        print("Got HTML page, not APK. Response preview:")
        print(r.text[:2000])
    else:
        total = int(r.headers.get('Content-Length', 0))
        print(f"File size: {total / 1024 / 1024:.1f} MB")

        out = "douyin_official.apk"
        downloaded = 0
        with open(out, 'wb') as f:
            for chunk in r.iter_content(chunk_size=1024*1024):
                if chunk:
                    f.write(chunk)
                    downloaded += len(chunk)
                    if total > 0:
                        pct = downloaded * 100 / total
                        print(f"\rProgress: {downloaded/1024/1024:.1f}/{total/1024/1024:.1f} MB ({pct:.1f}%)", end='', flush=True)
        print(f"\nSaved to: {out}")
        print(f"Size: {os.path.getsize(out) / 1024 / 1024:.1f} MB")
except Exception as e:
    print(f"Error: {e}")
    import traceback
    traceback.print_exc()
