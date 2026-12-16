"""PDF расписания PKS Starogard -> черновик таблицы transit-glance (JSON patterns).

Колонка рейса = метка над ней (U, Um, Ubm, UNR...). Время относится к ближайшей метке по x-центру.
"""
import json
import re
import sys

import pdfplumber

TIME = re.compile(r"\d{1,2}:\d{2}")
MARK = re.compile(r"(?:[UR]V?|V)(?:NR)?[a-z]*")


def tokens(page):
    """Слова с разбивкой склеенных времён и меток по символам."""
    out = []
    for word in page.extract_words(x_tolerance=1.5, extra_attrs=[]):
        text = word["text"]
        chars = [c for c in page.chars if word["x0"] - 0.5 <= c["x0"] <= word["x1"] and abs(c["top"] - word["top"]) < 2]
        chars.sort(key=lambda c: c["x0"])
        joined = "".join(c["text"] for c in chars)
        if joined != text or len(chars) != len(text):
            chars = None
        if TIME.match(text) and len(TIME.findall(text)) > 1 and "".join(TIME.findall(text)) == text:
            pos = 0
            for match in TIME.finditer(text):
                if chars:
                    x0 = chars[match.start()]["x0"]
                    x1 = chars[match.end() - 1]["x1"]
                else:
                    width = (word["x1"] - word["x0"]) / len(text)
                    x0 = word["x0"] + match.start() * width
                    x1 = word["x0"] + match.end() * width
                out.append(dict(text=match.group(), x0=x0, x1=x1, top=word["top"]))
            continue
        if MARK.fullmatch(text) is None and re.fullmatch(r"(?:(?:[UR]V?|V)(?:NR)?[a-z]*){2,}", text):
            for match in MARK.finditer(text):
                width = (word["x1"] - word["x0"]) / len(text)
                out.append(dict(text=match.group(), x0=word["x0"] + match.start() * width,
                                x1=word["x0"] + match.end() * width, top=word["top"]))
            continue
        out.append(dict(text=text, x0=word["x0"], x1=word["x1"], top=word["top"]))
    return out


def rows_of(words):
    rows = []
    for word in sorted(words, key=lambda w: w["top"]):
        if rows and abs(rows[-1][0] - word["top"]) < 4:
            rows[-1][1].append(word)
        else:
            rows.append([word["top"], [word]])
    return [(top, sorted(ws, key=lambda w: w["x0"])) for top, ws in rows]


def day_type(header):
    upper = header.upper()
    if "POWSZEDNIE" in upper:
        return "weekdays"
    if "SOBOT" in upper:
        return "saturdays"
    if "NIEDZIEL" in upper:
        return "sundays"
    raise ValueError(header)


def extract(path, line):
    patterns = []
    with pdfplumber.open(path) as pdf:
        for page_index, page in enumerate(pdf.pages):
            words = tokens(page)
            rows = rows_of(words)
            headers = [w for w in words if w["text"] == "LINIA:"]
            valid = sorted(w["x0"] for w in words if w["text"].startswith("(wa"))
            if not headers:
                print(f"! {path} page {page_index}: no header", file=sys.stderr)
                continue
            header_top = min(h["top"] for h in headers)
            all_marks = sorted((w for w in words if MARK.fullmatch(w["text"]) and header_top + 2 < w["top"] < header_top + 30), key=lambda w: w["x0"])
            starts = [0]
            for valid_x in valid[1:]:
                left_marks = [m for m in all_marks if m["x1"] < valid_x]
                edge = max(m["x1"] for m in left_marks) + 2
                names = [w["x0"] for w in words if w["x0"] > edge and w["top"] > header_top + 8 and not TIME.fullmatch(w["text"]) and not MARK.fullmatch(w["text"])]
                starts.append(min(names) - 1)
            ends = starts[1:] + [page.width + 1]
            for table_index, (start, end) in enumerate(zip(starts, ends)):
                header_words = [w for _, ws in rows for w in ws if abs(w["top"] - header_top) < 4 and start <= w["x0"] < end]
                header_text = " ".join(w["text"] for w in header_words)
                kind = day_type(header_text)
                in_table = [(top, [w for w in ws if start <= w["x0"] < end]) for top, ws in rows]
                marks = []
                for top, ws in in_table:
                    if top < header_top + 2 or top > header_top + 30:
                        continue
                    found = [w for w in ws if MARK.fullmatch(w["text"])]
                    if len(found) >= 1 and all(MARK.fullmatch(w["text"]) or w["text"].startswith(("(wa", "od", "01.", "0")) for w in ws):
                        marks.extend(found)
                marks.sort(key=lambda w: w["x0"])
                centers = [(m["x0"] + m["x1"]) / 2 for m in marks]
                stops, columns = [], [[] for _ in marks]
                for top, ws in in_table:
                    if top <= header_top + 2:
                        continue
                    times = [w for w in ws if TIME.fullmatch(w["text"])]
                    if not times:
                        continue
                    name = " ".join(w["text"] for w in ws if not TIME.fullmatch(w["text"]) and w["x1"] <= times[0]["x0"])
                    stops.append(name)
                    row = [None] * len(marks)
                    for time in times:
                        center = (time["x0"] + time["x1"]) / 2
                        nearest = min(range(len(centers)), key=lambda i: abs(centers[i] - center))
                        if abs(centers[nearest] - center) > 9:
                            print(f"! {path} p{page_index} t{table_index} {name} {time['text']} far from column ({abs(centers[nearest]-center):.1f})", file=sys.stderr)
                        if row[nearest] is not None:
                            print(f"! {path} p{page_index} t{table_index} {name}: two times in column {nearest}: {row[nearest]} {time['text']}", file=sys.stderr)
                        row[nearest] = time["text"]
                    for index, value in enumerate(row):
                        columns[index].append(value)
                trips = []
                for mark, times in zip(marks, columns):
                    notes = re.sub(r"^(?:[UR]V?|V)", "", mark["text"])
                    notes = [n for n in (["NR"] if "NR" in notes else []) + [re.sub("NR", "", notes)] if n]
                    fixed, previous = [], None
                    for t in times:
                        if t is not None:
                            h, m = map(int, t.split(":"))
                            while previous is not None and h * 60 + m < previous - 180:
                                h += 24
                            previous = h * 60 + m
                            t = f"{h}:{m:02d}"
                        fixed.append(t)
                    trips.append({"notes": notes, "times": " ".join(t or "-" for t in fixed)})
                patterns.append({"line": line, "dayType": kind, "page": page_index, "stops": stops, "trips": trips})
    return patterns


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8"); sys.stderr.reconfigure(encoding="utf-8")
    result = []
    for arg in sys.argv[1:]:
        path, line = arg.split("=")
        result.extend(extract(path, line))
    json.dump(result, sys.stdout, ensure_ascii=False, indent=1)
