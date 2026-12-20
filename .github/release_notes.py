"""從 Manual.kt 的更新日誌取出最新一版的內容，當作 GitHub Release 的說明。"""
import re
import sys

src = open("app/src/main/java/tw/deskpet/Manual.kt", encoding="utf-8").read()
block = src[src.index("val CHANGELOG"):]
m = re.search(r'Release\("([^"]+)",\s*"([^"]+)",\s*listOf\((.*?)\)\),', block, re.S)
if not m:
    sys.exit("找不到更新日誌")
version, date, body = m.groups()
items = re.findall(r'"((?:[^"\\]|\\.)*)"', body)
print(f"## 桌寵 v{version}（{date}）\n")
for it in items:
    print(f"- {it}")
print("""
---
**安裝**：在手機上下載下面 Assets 裡的 `.apk`，打開安裝（第一次要允許瀏覽器「安裝不明來源的應用程式」）。
已經裝了舊版的話直接安裝就會更新，設定和資料都會保留。""")
