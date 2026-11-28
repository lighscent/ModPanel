function eta(started, completed, total) {
  if (completed <= 0) return "?";
  const remaining = Math.max(0, total - completed);
  const seconds = Math.round(((Date.now() - started) / completed) * remaining / 1000);
  if (seconds < 60) return `${seconds}s`;
  return `${Math.floor(seconds / 60)}m ${seconds % 60}s`;
}

export function createProgress({ total, existing = 0, manifestSkipped = 0, stream = process.stdout }) {
  const tty = Boolean(stream.isTTY);
  const started = Date.now();
  let lastPrinted = -1;

  return {
    update(entry, completed, counts) {
      const shouldPrint = tty || completed === total || completed % 25 === 0;
      if (!shouldPrint || completed === lastPrinted) return;
      lastPrinted = completed;
      const percent = total === 0 ? 100 : Math.floor((completed / total) * 100);
      const line =
        `[${String(completed).padStart(4)}/${total}] ${String(percent).padStart(3)}% ` +
        `${entry.file} ` +
        `rendered ${counts.rendered} warnings ${counts.warnings} failed ${counts.failed} skipped ${counts.skipped} ` +
        `eta ${eta(started, completed, total)}`;

      if (tty) {
        stream.write(`\r${line.padEnd(150)}`);
      } else {
        stream.write(`${line}\n`);
      }
    },
    finish(summary, run = {}) {
      if (tty) stream.write("\n");
      const skippedExisting = existing + manifestSkipped;
      if ((run.completed ?? 0) === 0) {
        stream.write(
          `Nothing to render: ${skippedExisting} already complete ` +
            `(manifest: ${summary.rendered} rendered, ${summary.renderedWithWarnings} warnings, ` +
            `${summary.failed} failed, ${summary.skipped} skipped).\n`,
        );
        return;
      }
      stream.write(
        `Done this run: ${run.rendered ?? 0} rendered, ${run.warnings ?? 0} warnings, ` +
          `${run.failed ?? 0} failed, ${run.skipped ?? 0} skipped` +
          (skippedExisting ? `; ${skippedExisting} already complete` : "") +
          `\n`,
      );
    },
  };
}
