"""Profile the test-signed APK on a newly started, disposable Android emulator."""
import base64
import re
import struct
import zlib
import subprocess
import sys
import time
from pathlib import Path
from xml.etree import ElementTree

PACKAGE = "org.shiori.standalone"
COMPONENT = PACKAGE + "/com.desarrollodroide.pagekeeper.MainActivity"
DATABASE = f"/data/user/0/{PACKAGE}/databases/bookmarks_database"
ARTICLE_TITLE = "Offline reading fixture"


def adb(*args, data=None):
    return subprocess.check_output(
        ("adb", *args), input=data, text=True, timeout=90
    ).strip()


def shell(command, data=None):
    return adb("shell", command, data=data)


def sql(statement):
    return shell(f"sqlite3 {DATABASE}", statement + "\n")


def profile_memory():
    output = shell(f"dumpsys meminfo {PACKAGE}")
    match = re.search(r"^\s*TOTAL(?: PSS:)?\s+(\d+)", output, re.MULTILINE)
    if not match:
        raise RuntimeError(f"No process PSS in: {output}")
    return int(match.group(1))


def launch():
    shell(f"am force-stop {PACKAGE}")
    result = shell(f"am start -W -n {COMPONENT}")
    total = re.search(r"^TotalTime:\s*(\d+)", result, re.MULTILINE)
    if not total:
        raise RuntimeError(result)
    return int(total.group(1))


def profile_image(index):
    width, height = 1200, 800

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    # Banded colour varies per image. Keep the fixture reproducible and within Shiori's image budget.
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        rows.extend(bytes(((index * 19 + y // 16) % 256, 150, 210)) * width)
    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
    assert len(png) <= 96 * 1024
    encoded = base64.b64encode(png).decode("ascii")
    return (f'<figure><img width="{width}" height="{height}" alt="Fixture image {index}" '
            f'src="data:image/png;base64,{encoded}"><figcaption>Image {index}</figcaption></figure>')


def profile_article():
    image_sections = {1, 3, 5, 7, 9, 12, 72, 152}
    sections = []
    for section in range(1, 190):
        sections.append(
            f"<h3>Section {section}</h3><p>"
            + "This paragraph tests the offline reader with the network disabled. " * 14
            + f'<a href="https://fixture.invalid/references/{section}">Reference {section}</a></p>'
        )
        if section in image_sections:
            sections.append(profile_image(section))
    article = "".join(sections)
    assert len(article.encode("utf-8")) <= 768 * 1024
    return article


def seed(size, article):
    # The emulator is disposable and the app was absent before this script installed it.
    article = article.replace("'", "''")
    sql(f"""BEGIN IMMEDIATE;
      DELETE FROM bookmark_html;
      DELETE FROM bookmarks;
      WITH RECURSIVE seq(id) AS (SELECT 1 UNION ALL SELECT id+1 FROM seq WHERE id<{size})
      INSERT INTO bookmarks (
        id,url,title,excerpt,author,created_at,modified_date,image_url,has_content,
        metadataKey,articleRequestKey,normalized_url
      ) SELECT id,'https://fixture.invalid/release/'||id,
        CASE WHEN id={size} THEN '{ARTICLE_TITLE}' ELSE 'Fixture '||id END,
        '','','2026-01-01 01:00:00','2026-01-01 01:00:00','',id={size},
        NULL,NULL,'https://fixture.invalid/release/'||id FROM seq;
      INSERT INTO bookmark_html VALUES({size}, 'https://fixture.invalid/release/{size}', '{article}');
      COMMIT;""")
    if sql("SELECT count(*) FROM bookmarks;") != str(size):
        raise RuntimeError(f"Could not load {size} bookmarks")


def window():
    xml_path = "/data/local/tmp/shiori-profile-window.xml"
    shell(f"uiautomator dump {xml_path}")
    return list(ElementTree.fromstring(shell(f"cat {xml_path}")).iter("node"))


def require_reader_open():
    if not any(node.get("content-desc") == "Reading progress" for node in window()):
        raise RuntimeError("The offline reader did not open")


def profile_reader():
    card = next(node for node in window() if node.get("text") == ARTICLE_TITLE)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", card.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(2)
    require_reader_open()
    print(f"Reader PSS before scrolling: {profile_memory()} KiB")
    shell(f"dumpsys gfxinfo {PACKAGE} reset")
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
    swipe = f"input swipe {width // 2} {height * 4 // 5} {width // 2} {height // 4} 650"
    for _ in range(4):
        shell(f"for n in 1 2 3 4 5 6; do {swipe}; done")
    require_reader_open()
    frames = shell(f"dumpsys gfxinfo {PACKAGE} framestats")
    Path("reader-framestats.txt").write_text(frames + "\n")
    for line in frames.splitlines():
        if re.match(r"\s*(Total frames rendered|Janky frames|95th percentile):", line):
            print(line.strip())
    print(f"Reader PSS after 24 swipes: {profile_memory()} KiB")


def main():
    if shell("getprop ro.kernel.qemu") != "1":
        raise RuntimeError("Use a disposable emulator")
    if f"package:{PACKAGE}" in shell(f"pm list packages --user 0 {PACKAGE}").splitlines():
        raise RuntimeError(f"Start the emulator without {PACKAGE} installed")
    print(adb("root"))
    adb("wait-for-device")
    shell("cmd connectivity airplane-mode enable")
    if shell("settings get global airplane_mode_on") != "1":
        raise RuntimeError("Could not enable airplane mode")
    api = int(shell("getprop ro.build.version.sdk"))
    print(f"Android API {api}, {'native text' if api <= 29 else 'WebView'} reader")
    print(adb("install", sys.argv[1]))
    article = profile_article()
    launch()
    time.sleep(3)
    for size in (100, 1_000, 5_000):
        shell(f"am force-stop {PACKAGE}")
        seed(size, article)
        launches = [launch() for _ in range(3)]
        time.sleep(2)
        print(f"{size} bookmarks: cold starts {launches} ms, PSS {profile_memory()} KiB")
    profile_reader()


if __name__ == "__main__":
    main()
