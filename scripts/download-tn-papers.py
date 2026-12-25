"""Run on YOUR computer (Windows) - your network may reach TN DGE.
Usage: python scripts/download-tn-papers.py
Downloads official TN DGE question paper PDFs found on dge.tn.gov.in into tn-papers/ folder.
Then upload those PDFs in StudyFlow Question Bank (Board = Tamil Nadu State Board)."""
import os, re, sys, urllib.request, urllib.parse
BASE = "https://dge.tn.gov.in"
OUT = "tn-papers"; os.makedirs(OUT, exist_ok=True)
def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=60) as r: return r.read(), r.headers.get_content_type()
try:
    html, _ = fetch(BASE + "/")
    print("DGE reachable:", len(html), "bytes")
except Exception as e:
    print("DGE not reachable from this computer either:", e); sys.exit(1)
links = sorted(set(re.findall(r'href=["\']([^"\']+\.pdf)["\']', html.decode("utf-8", "ignore"), re.I)))
print("PDF links on homepage:", len(links))
for link in links:
    url = urllib.parse.urljoin(BASE + "/", link)
    name = os.path.basename(urllib.parse.urlparse(url).path) or "paper.pdf"
    try:
        data, ct = fetch(url)
        if data[:5] == b"%PDF-":
            open(os.path.join(OUT, name), "wb").write(data)
            print("saved", name, len(data), "from", url)
        else:
            print("skip non-PDF", url)
    except Exception as e:
        print("failed", url, e)
print("Done. Upload PDFs from tn-papers/ folder in StudyFlow.")
