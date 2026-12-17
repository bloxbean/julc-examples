package com.example.cip113;

import com.example.benchmark.ValidatorCostChecks;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

class RegistrySpendTest {
    private static final Path ROOT = Path.of("src/test/resources/cip113");

    private static List<String> cases() throws IOException {
        return Stream.concat(Files.readAllLines(ROOT.resolve("original.tsv")).stream().skip(1),
                Files.readAllLines(ROOT.resolve("supplemental.tsv")).stream().skip(1)).toList();
    }

    @Test
    void validateRegistrySpending() throws IOException {
        ValidatorCostChecks.compare(ROOT.resolve("RegistrySpendControl.java.txt"),
                ROOT.resolve("LeanRegistrySpend.java.txt"), cases(), 40, 14);
    }
}
