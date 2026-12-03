package com.adrianrevilla.trading.app.cli;

import com.adrianrevilla.trading.adapter.out.marketdata.CsvDirectoryBarSource;
import com.adrianrevilla.trading.application.port.in.RunBacktest;
import com.adrianrevilla.trading.application.service.BacktestRunner;
import com.adrianrevilla.trading.backtest.adapter.out.report.ReportWriter;
import com.adrianrevilla.trading.core.domain.Isin;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Command line entry for the backtest; it does not start Spring or touch the database.
 *
 * <pre>
 * java -Dloader.main=com.adrianrevilla.trading.app.cli.BacktestMain \
 *   -cp trading-app/target/trading-app-0.1.0-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher \
 *   &lt;csvDir&gt; &lt;isinsFile&gt; &lt;benchmarkIsin&gt; &lt;outDir&gt; [gitCommit]
 * </pre>
 * The ISIN file has one instrument per line, `ISIN` or `ISIN,EXCHANGE` (XETRA when absent; # for comments). CSV files are {@code <csvDir>/<ISIN>.csv}.
 */
public final class BacktestMain {
    private BacktestMain() {}

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            // nosemgrep: java-system-out -- this is a command line tool whose job is to print to the console; it does not run inside the service
            System.err.println("Usage: BacktestMain <csvDir> <isinsFile> <benchmarkIsin> <outDir> [gitCommit]");
            System.exit(2);
        }
        // one line per instrument: ISIN or ISIN,EXCHANGE (XETRA when absent); the exchange picks its holiday calendar
        java.util.Map<Isin, String> exchanges = new java.util.LinkedHashMap<>();
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            String l = line.trim();
            if (l.isEmpty() || l.startsWith("#")) {
                continue;
            }
            String[] parts = l.split(",");
            exchanges.put(new Isin(parts[0].trim()), parts.length > 1 ? parts[1].trim() : "XETRA");
        }
        List<Isin> universe = List.copyOf(exchanges.keySet());
        // composition root of the CLI: the use case, its report adapter and its data adapter
        RunBacktest backtest = new BacktestRunner(new ReportWriter(),
                // same variables as the bot (trading.costs.*); the CLI does not know the currency of each instrument, so no conversion fee
                new com.adrianrevilla.trading.backtest.domain.CostModel(
                        new java.math.BigDecimal(env("TRADING_COSTS_SPREAD_BPS", "10")), java.util.Map.of(),
                        new java.math.BigDecimal(env("TRADING_COSTS_SLIPPAGE_BPS", "5")), java.math.BigDecimal.ZERO,
                        java.util.Set.of(), new java.math.BigDecimal(env("TRADING_COSTS_FIXED_FEE", "1")),
                        java.util.Map.of()),
                isin -> exchanges.getOrDefault(isin, "XETRA"));
        var outcome = backtest.run(new CsvDirectoryBarSource("csv", Path.of(args[0])), universe, new Isin(args[2]), Path.of(args[3]),
                args.length > 4 ? args[4] : "unknown", 3);
        // nosemgrep: java-system-out -- this is a command line tool whose job is to print to the console; it does not run inside the service
        System.out.println(Files.readString(outcome.summary()));
    }
}
