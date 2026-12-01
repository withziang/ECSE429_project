import csv
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

HERE = Path(__file__).parent
OUT = HERE / "charts"
SERIES = {"add": "#257de0", "change": "#f47230", "delete": "#00b894"}
LABELS = {"add": "Add", "change": "Change", "delete": "Delete"}
TEXT = "#191919"
MUTED = "#666666"
GRID = "#e6e6e6"


def style(ax, title, ylabel, xlabel):
    ax.set_title(title, loc="left", color=TEXT, fontsize=11, pad=10)
    ax.set_xlabel(xlabel, color=MUTED)
    ax.set_ylabel(ylabel, color=MUTED)
    ax.grid(axis="y", color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color("#bbbbbb")
    ax.tick_params(colors=MUTED)


def read(resource):
    rows = list(csv.DictReader(open(HERE / f"{resource}.csv")))
    counts = sorted({int(r["objectCount"]) for r in rows})
    times = {op: [float(r["timeMs"]) for r in rows if r["operation"] == op] for op in SERIES}
    first = [r for r in rows if r["operation"] == "add"]
    cpu = [float(r["cpuPercent"]) for r in first]
    mem = [int(r["freeMemoryMb"]) for r in first]
    return counts, times, cpu, mem


def save(fig, name):
    fig.tight_layout()
    fig.savefig(OUT / name, dpi=200)
    plt.close(fig)


def transaction_chart(resource, counts, times):
    fig, ax = plt.subplots(figsize=(7, 4))
    for op, color in SERIES.items():
        ax.plot(counts, times[op], color=color, linewidth=2, marker="o", markersize=5,
                markeredgecolor="white", markeredgewidth=1, label=LABELS[op])
        ax.annotate(f"{LABELS[op]} {times[op][-1]:.2f}", (counts[-1], times[op][-1]),
                    xytext=(6, 0), textcoords="offset points", va="center", color=TEXT, fontsize=8)
    ax.set_ylim(bottom=0)
    ax.set_xlim(right=counts[-1] * 1.15)
    ax.legend(frameon=False, loc="upper left")
    style(ax, f"Average transaction time against number of {resource}", "Time per operation (ms)",
          f"Number of {resource}")
    save(fig, f"{resource}-transaction-time.png")


def single_chart(resource, counts, values, ylabel, title, name, color, floor_zero):
    fig, ax = plt.subplots(figsize=(7, 3.4))
    ax.plot(counts, values, color=color, linewidth=2, marker="o", markersize=5,
            markeredgecolor="white", markeredgewidth=1)
    if floor_zero:
        ax.set_ylim(0, 100)
    else:
        pad = max(50, (max(values) - min(values)) * 0.5)
        ax.set_ylim(min(values) - pad, max(values) + pad)
    style(ax, title, ylabel, f"Number of {resource}")
    save(fig, name)


def server_process_chart(resource):
    log = HERE / "monitoring" / f"{resource}-pidstat-server.txt"
    if not log.exists():
        return
    cpu, rss = [], []
    for line in log.read_text().splitlines():
        parts = line.split()
        if len(parts) < 14 or line.startswith("#") or not parts[0][0].isdigit():
            continue
        cpu.append(float(parts[7]))
        rss.append(int(parts[12]) / 1024)
    seconds = list(range(len(cpu)))
    fig, (top, bottom) = plt.subplots(2, 1, figsize=(7, 5.2), sharex=True)
    top.plot(seconds, cpu, color="#257de0", linewidth=2)
    style(top, f"Todo Manager process during the {resource} experiment (pidstat, 1 s samples)",
          "CPU (% of one core)", "")
    bottom.plot(seconds, rss, color="#6a4ce2", linewidth=2)
    bottom.set_ylim(bottom=0)
    style(bottom, "", "Resident memory (MB)", "Elapsed time (s)")
    save(fig, f"{resource}-server-process.png")


def main():
    OUT.mkdir(exist_ok=True)
    resources = sys.argv[1:] or [r for r in ("todos", "projects", "categories") if (HERE / f"{r}.csv").exists()]
    for resource in resources:
        counts, times, cpu, mem = read(resource)
        transaction_chart(resource, counts, times)
        single_chart(resource, counts, cpu, "Machine CPU use (%)",
                     f"CPU use against number of {resource}", f"{resource}-cpu.png", "#257de0", True)
        single_chart(resource, counts, mem, "Free memory (MB)",
                     f"Free memory against number of {resource}", f"{resource}-free-memory.png", "#6a4ce2", False)
        server_process_chart(resource)
        print(f"charts written for {resource}")


main()
