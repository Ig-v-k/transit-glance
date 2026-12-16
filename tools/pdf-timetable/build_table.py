"""Черновик из extract.py -> файл таблицы transit-glance (формат docs/TABLE-FORMAT.md).

    python build_table.py draft.json meta.json > data/tables/pks-starogard.json

meta.json: всё, кроме patterns (operator, source, validFrom, dayTypes, notes...).
Имена остановок приводятся к одному написанию: в группе с одинаковым нормализованным
именем берётся самое частое (то же сравнение, что в приложении: без регистра, диакритики и знаков).
"""
import collections
import json
import re
import sys
import unicodedata


def normalized(name):
    name = name.replace("ł", "l").replace("Ł", "L")
    name = unicodedata.normalize("NFD", name)
    name = "".join(c for c in name if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", name.lower()).strip()


def cleaned(name):
    name = re.sub(r"(\s*>)+\s*$", "", name)
    name = name.replace("„", '"').replace("”", '"').replace(",,", ",")
    name = re.sub(r",(?=\S)", ", ", name)
    return re.sub(r"\s+", " ", name).strip()


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    draft = json.load(open(sys.argv[1], encoding="utf-8"))
    meta = json.load(open(sys.argv[2], encoding="utf-8"))
    variants = collections.defaultdict(collections.Counter)
    for pattern in draft:
        for stop in pattern["stops"]:
            variants[normalized(stop)][cleaned(stop)] += 1
    display = {key: counter.most_common(1)[0][0] for key, counter in variants.items()}
    patterns = []
    for pattern in draft:
        patterns.append({
            "line": pattern["line"],
            "dayType": pattern["dayType"],
            "stops": [display[normalized(stop)] for stop in pattern["stops"]],
            "trips": [{"notes": trip["notes"], "times": trip["times"]} if trip["notes"] else {"times": trip["times"]}
                      for trip in pattern["trips"]],
        })
    meta["patterns"] = patterns
    text = json.dumps(meta, ensure_ascii=False, indent=2)
    # Рейс в одну строку: файл удобно сверять с PDF глазами и смотреть в diff.
    text = re.sub(r'\{\s+("notes": \[[^\]]*\]),\s+("times": "[^"]*")\s+\}', r"{ \1, \2 }", text)
    text = re.sub(r'\{\s+("times": "[^"]*")\s+\}', r"{ \1 }", text)
    text = re.sub(r'\[\s+("[^"\n]*")\s+\]', r"[\1]", text)
    print(text)


if __name__ == "__main__":
    main()
