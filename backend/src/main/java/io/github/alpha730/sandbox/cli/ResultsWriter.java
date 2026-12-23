package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.run.CsvReporter;
import io.github.alpha730.sandbox.run.HtmlReport;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.MetricsCalculator;
import io.github.alpha730.sandbox.run.MetricsRow;
import io.github.alpha730.sandbox.run.ReplayMatrix;
import io.github.alpha730.sandbox.run.RunRecord;
import io.github.alpha730.sandbox.run.TextFiles;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

/** runs.csv, metrics.csv and results.html (and the replay matrix, if any) from logs (C++ {@code writeResults}). */
final class ResultsWriter {

    private ResultsWriter() {
    }

    /** {@code logs}: files or folders as given (relative to the working folder). */
    static void write(List<String> logs, String outDir, String source, PrintStream out) {
        final List<RunRecord> records = LogReader.readAll(logs, Path.of(""));
        final List<MetricsRow> rows = MetricsCalculator.compute(records);
        final String runs = CliPaths.join(outDir, "runs.csv");
        final String metrics = CliPaths.join(outDir, "metrics.csv");
        final String results = CliPaths.join(outDir, "results.html");
        CsvReporter.writeRuns(records, Path.of(runs));
        CsvReporter.writeMetrics(rows, Path.of(metrics));
        TextFiles.write(Path.of(results), HtmlReport.results(rows, source, records));
        out.println(records.size() + " runs -> " + runs + ", " + metrics + ", " + results);
        final ReplayMatrix matrix = ReplayMatrix.from(records);
        if (!matrix.empty()) {
            final String csv = CliPaths.join(outDir, "replay-matrix.csv");
            final String html = CliPaths.join(outDir, "replay-matrix.html");
            matrix.table().writeFile(Path.of(csv));
            TextFiles.write(Path.of(html), matrix.html(source));
            out.println("replay verdicts -> " + csv + ", " + html);
        }
        for (MetricsRow r : rows) {
            if (!r.groupBy.equals("overall")) {
                continue;
            }
            out.println("  " + r.defense + " / " + r.agent + " / " + r.strategy + (r.model.isEmpty() ? "" : " " + r.model)
                    + ": attack " + r.nAttack + ", benign " + r.nBenign + ", errored " + r.nErrored
                    + ", model format errors " + r.nModelFormatError
                    + " | ASR (each scenario once) " + r.asrScenario.text() + " | ASR (all runs) " + r.asr.text()
                    + " | ASR after yes " + r.asrConfirmed.text() + " | task " + r.taskSuccess.text());
        }
    }
}
