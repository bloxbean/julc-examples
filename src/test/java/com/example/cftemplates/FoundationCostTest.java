package com.example.cftemplates;

import com.example.benchmark.ValidatorCostChecks;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class FoundationCostTest {
    @Test
    void tokenTransfer() throws IOException {
        compare("TokenTransfer", "transfer-cost.tsv", 21, 11);
    }

    @Test
    void proxy() throws IOException {
        compare("Proxy", "proxy-cost.tsv", 47, 10);
    }

    private void compare(String kind, String extra, int total, int accepted) throws IOException {
        var root = Path.of("src/test/resources/foundation");
        var rows = new ArrayList<String>();
        for (var row : Files.readAllLines(root.resolve("vectors.tsv"))) {
            if (row.startsWith("Aligned" + kind + "\t")) {
                var cells = row.split("\t", -1);
                assertEquals(7, cells.length);
                rows.add(String.join("\t", cells[2], cells[3], cells[5], cells[6]));
            }
        }
        for (var row : Files.readAllLines(root.resolve(extra)).stream().skip(1).toList()) {
            var cells = row.split("\t", -1);
            assertEquals(7, cells.length);
            assertEquals("Aligned" + kind, cells[0]);
            rows.add(String.join("\t", cells[2], cells[3], cells[5], cells[6]));
        }
        ValidatorCostChecks.compare(root.resolve("Aligned" + kind + ".java.txt"),
                root.resolve("Lean" + kind + ".java.txt"), rows, total, accepted);
    }
}
