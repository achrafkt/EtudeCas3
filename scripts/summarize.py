"""Transforme results/perf-*.csv en tableaux Markdown (partie G).

Usage : python scripts/summarize.py > results/summary.md
"""
import csv
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent / "results"
METHODS = [("rest", "RestTemplate"), ("feign", "Feign"), ("webclient", "WebClient")]


def load(mode):
    path = ROOT / f"perf-{mode}.csv"
    if not path.exists():
        return []
    with path.open(encoding="utf-8") as f:
        return list(csv.DictReader(f))


def fmt(v, nd=1):
    return f"{float(v):.{nd}f}"


for mode in ("eureka", "consul"):
    rows = load(mode)
    if not rows:
        continue
    loads = sorted({int(r["threads"]) for r in rows})
    by = {(r["label"].split("/")[1], int(r["threads"])): r for r in rows}

    print(f"### {mode.capitalize()} — latence moyenne / P95 (ms) et débit (req/s)\n")
    print("| Méthode | " + " | ".join(f"{n} utilisateurs" for n in loads) + " |")
    print("|---|" + "---|" * len(loads))
    for key, name in METHODS:
        cells = []
        for n in loads:
            r = by.get((key, n))
            cells.append("—" if r is None else
                         f"{fmt(r['avg_ms'])} / {fmt(r['p95_ms'])} ms · **{fmt(r['throughput_rps'], 0)}** req/s"
                         + ("" if float(r["error_pct"]) == 0 else f" · {fmt(r['error_pct'], 2)} % err"))
        print(f"| {name} | " + " | ".join(cells) + " |")
    print()

    print(f"### {mode.capitalize()} — CPU / mémoire (moyenne CPU % de la machine, max mémoire JVM)\n")
    print("| Méthode | Charge | CPU client | RAM client | CPU voiture | RAM voiture |")
    print("|---|---|---|---|---|---|")
    for key, name in METHODS:
        for n in (100, 200, 500):
            r = by.get((key, n))
            if r is None:
                continue
            print(f"| {name} | {n} | {fmt(r['client_cpu_avg_pct'])} % | {fmt(r['client_mem_max_mb'], 0)} MB"
                  f" | {fmt(r['voiture_cpu_avg_pct'])} % | {fmt(r['voiture_mem_max_mb'], 0)} MB |")
    print()
