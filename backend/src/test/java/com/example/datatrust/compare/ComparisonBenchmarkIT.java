package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** 显式运行的本机基准，防止共享 CI 的机器负载影响常规测试。 */
class ComparisonBenchmarkIT {
    private final ComparisonEngineImpl engine = new ComparisonEngineImpl();

    enum Scenario {
        SHUFFLE, DUPLICATES, ALL_CHANGED, TOLERANCE, NO_KEY_CHANGED, NO_KEY_TOLERANCE
    }

    @Test
    void benchmark() throws IOException {
        Path dir = Files.createDirectories(Path.of("target/m2-benchmark"));
        var lines = new ArrayList<String>();
        lines.add("scenario,rows,round,elapsed_ms,pass,missing,extra,fields");
        for (int size : List.of(100, 1000, 10000)) {
            for (var scenario : Scenario.values()) {
                boolean unkeyed = scenario.name().startsWith("NO_KEY");
                if (unkeyed && size > Integer.getInteger("benchmark.maxUnkeyed", 10000)) {
                    continue;
                }
                var input = input(scenario, size);
                List<String> keys = unkeyed ? List.of() : List.of("id");
                boolean changed = scenario == Scenario.ALL_CHANGED || scenario == Scenario.NO_KEY_CHANGED;
                long[] times = new long[7];
                for (int round = -2; round < times.length; round++) {
                    long start = System.nanoTime();
                    var outcome = engine.compare(input, keys);
                    long nanos = System.nanoTime() - start;
                    var diff = outcome.diff();
                    assertThat(outcome.pass()).isEqualTo(!changed);
                    assertThat(diff.missing()).hasSize(changed ? size : 0);
                    assertThat(diff.extra()).hasSize(changed ? size : 0);
                    assertThat(diff.mismatched()).hasSize(changed && !unkeyed ? size : 0);
                    if (round >= 0) {
                        times[round] = nanos;
                        lines.add(String.format(Locale.ROOT, "%s,%d,%d,%.3f,%b,%d,%d,%d",
                                scenario, size, round + 1, nanos / 1e6, outcome.pass(), diff.missing().size(),
                                diff.extra().size(), diff.mismatched().size()));
                    }
                }
                Arrays.sort(times);
                System.out.printf(Locale.ROOT, "%s %d median=%.3f ms max=%.3f ms%n",
                        scenario, size, times[3] / 1e6, times[6] / 1e6);
                Files.write(dir.resolve("comparison.csv"), lines);
                if (size == 10000) {
                    assertThat(times[3]).as("%s median", scenario).isLessThan(1_000_000_000L);
                }
            }
        }
    }

    private ComparisonInput input(Scenario scenario, int size) {
        var left = new ArrayList<List<Object>>(size);
        var right = new ArrayList<List<Object>>(size);
        for (int i = 0; i < size; i++) {
            int id = scenario == Scenario.DUPLICATES ? i % 10 : i;
            double value = id + 0.25;
            double delta = switch (scenario) {
                case TOLERANCE, NO_KEY_TOLERANCE -> 0.0000001;
                case ALL_CHANGED, NO_KEY_CHANGED -> 0.5;
                default -> 0;
            };
            left.add(List.of(id, value));
            right.add(List.of(id, value + delta));
        }
        Collections.shuffle(right, new Random(42));
        return new ComparisonInput(scenario.name(), List.of("id", "value"), left, right, null);
    }
}
