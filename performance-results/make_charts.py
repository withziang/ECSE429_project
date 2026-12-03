import csv
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

HERE = Path(__file__).parent
OUT = HERE / "charts"
MONITORING = HERE / "monitoring"
RESOURCES = ("todos", "projects", "categories")
OPERATIONS = {"add": "#257de0", "change": "#f47230", "delete": "#00b894"}
RESOURCE_COLORS = {"todos": "#257de0", "projects": "#f47230", "categories": "#00b894"}
TEXT = "#191919"
MUTED = "#666666"
GRID = "#e6e6e6"


def style(ax, title, ylabel, xlabel):
    ax.set_title(title, loc="left", color=TEXT, fontsize=10, pad=8)
    ax.set_xlabel(xlabel, color=MUTED, fontsize=9)
    ax.set_ylabel(ylabel, color=MUTED, fontsize=9)
    ax.grid(axis="y", color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color("#bbbbbb")
    ax.tick_params(colors=MUTED, labelsize=8)


def line(ax, x, y, color, label=None):
    ax.plot(x, y, color=color, linewidth=2, marker="o", markersize=4,
            markeredgecolor="white", markeredgewidth=0.8, label=label)


def read_results(resource):
    with open(HERE / f"{resource}.csv") as file:
        rows = list(csv.DictReader(file))
    counts = sorted({int(r["objectCount"]) for r in rows})
    times = {op: [float(r["timeMs"]) for r in rows if r["operation"] == op] for op in OPERATIONS}
    adds = [r for r in rows if r["operation"] == "add"]
    cpu = [float(r["cpuPercent"]) for r in adds]
    memory = [int(r["freeMemoryMb"]) for r in adds]
    return counts, times, cpu, memory


def read_server_process(resource):
    """CPU (% of one core) and resident memory (MB) of the server, one sample a second."""
    windows_log = MONITORING / f"{resource}-server-process.csv"
    linux_log = MONITORING / f"{resource}-pidstat-server.txt"
    cpu, memory = [], []
    if windows_log.exists():
        with open(windows_log) as file:
            for row in csv.DictReader(file):
                cpu.append(float(row["cpuPercentOfOneCore"]))
                memory.append(float(row["residentMemoryMb"]))
    elif linux_log.exists():
        for text in linux_log.read_text().splitlines():
            parts = text.split()
            if len(parts) < 14 or text.startswith("#") or not parts[0][0].isdigit():
                continue
            cpu.append(float(parts[7]))
            memory.append(int(parts[12]) / 1024)
    return cpu, memory


def save(fig, name):
    fig.tight_layout()
    fig.savefig(OUT / name, dpi=200)
    plt.close(fig)


def transaction_time_chart(results):
    fig, axes = plt.subplots(1, len(results), figsize=(10, 3.1), sharey=True)
    for ax, (resource, (counts, times, _, _)) in zip(axes, results.items()):
        for op, color in OPERATIONS.items():
            line(ax, counts, times[op], color, op.capitalize())
        ax.set_ylim(bottom=0)
        style(ax, resource.capitalize(), "Time per operation (ms)" if ax is axes[0] else "",
              f"Number of {resource}")
    axes[0].legend(frameon=False, loc="upper left", fontsize=8)
    save(fig, "transaction-time.png")


def cpu_memory_chart(results):
    fig, (cpu_ax, memory_ax) = plt.subplots(1, 2, figsize=(10, 3.1))
    for resource, (counts, _, cpu, memory) in results.items():
        color = RESOURCE_COLORS[resource]
        line(cpu_ax, counts, cpu, color, resource.capitalize())
        line(memory_ax, counts, [m - memory[0] for m in memory], color, resource.capitalize())
    cpu_ax.set_ylim(0, 100)
    style(cpu_ax, "Machine CPU use", "CPU use (%)", "Number of objects")
    style(memory_ax, "Change in free memory since 0 objects", "Change (MB)", "Number of objects")
    memory_ax.axhline(0, color="#bbbbbb", linewidth=0.8)
    cpu_ax.legend(frameon=False, loc="upper right", fontsize=8)
    save(fig, "cpu-memory.png")


def server_process_chart(resources):
    fig, (cpu_ax, memory_ax) = plt.subplots(1, 2, figsize=(10, 3.1))
    for resource in resources:
        cpu, memory = read_server_process(resource)
        if not cpu:
            continue
        seconds = list(range(len(cpu)))
        color = RESOURCE_COLORS[resource]
        cpu_ax.plot(seconds, cpu, color=color, linewidth=1.6, label=resource.capitalize())
        memory_ax.plot(seconds, memory, color=color, linewidth=1.6, label=resource.capitalize())
    memory_ax.set_ylim(bottom=0)
    style(cpu_ax, "Todo Manager process CPU", "CPU (% of one core)", "Elapsed time (s)")
    style(memory_ax, "Todo Manager process resident memory", "Memory (MB)", "Elapsed time (s)")
    memory_ax.legend(frameon=False, loc="lower right", fontsize=8)
    save(fig, "server-process.png")


def main():
    OUT.mkdir(exist_ok=True)
    results = {r: read_results(r) for r in RESOURCES if (HERE / f"{r}.csv").exists()}
    transaction_time_chart(results)
    cpu_memory_chart(results)
    server_process_chart(results)
    print("charts written for " + ", ".join(results))


main()
