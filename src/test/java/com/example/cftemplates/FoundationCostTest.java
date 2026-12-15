package com.example.cftemplates;

import org.julclang.core.flat.UplcFlatEncoder;
import org.julclang.vm.EvalResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;

import static com.example.cftemplates.FoundationReplayTest.*;
import static org.junit.jupiter.api.Assertions.*;

class FoundationCostTest {
    @Test
    void tokenTransfer() throws IOException {
        compare("TokenTransfer", "transfer-cost.tsv", 21, 11, 0);
    }

    @Test
    void proxy() throws IOException {
        compare("Proxy", "proxy-cost.tsv", 47, 10, 4);
    }

    private void compare(String kind, String extra, int total, int accepted, int differences) throws IOException {
        var vm = testVm();
        var baseline = compile("Aligned" + kind);
        var candidate = compile("Lean" + kind);
        var reference = referenceProgram("Cf" + kind + "Validator");
        var seen = new HashSet<String>();
        int common = 0;
        int divergent = 0;
        for (var file : List.of("vectors.tsv", extra)) {
            for (var row : Files.readAllLines(ROOT.resolve(file)).stream().skip(1).toList()) {
                if (!row.startsWith("Aligned" + kind + "\t")) continue;
                var v = Vector.parse(row);
                String label = kind + " " + v.scenario();
                assertTrue(seen.add(label), label);
                assertEquals("Cf" + kind + "Validator", v.reference(), label);
                var old = evaluate(vm, baseline, v.params(), v.ctx(), label);
                var result = evaluate(vm, candidate, v.params(), v.ctx(), label);
                var ref = evaluate(vm, reference, v.referenceParams(), v.ctx(), label);
                assertEquals(v.expected(), old instanceof EvalResult.Success, label + " control");
                assertEquals(v.expected(), result instanceof EvalResult.Success, label + " candidate");
                assertEquals(v.aiken(), ref instanceof EvalResult.Success, label + " reference");
                assertEquals(old.traces(), result.traces(), label);
                int oldSize = UplcFlatEncoder.encodeProgram(baseline.applyParams(v.params())).length;
                int size = UplcFlatEncoder.encodeProgram(candidate.applyParams(v.params())).length;
                assertTrue(size < oldSize, label);
                if (v.expected() != v.aiken()) divergent++;
                if (v.expected() && v.aiken()) {
                    common++;
                    var before = ((EvalResult.Success) old).consumed();
                    var after = ((EvalResult.Success) result).consumed();
                    assertTrue(after.cpuSteps() < before.cpuSteps(), label + " CPU " + after + " vs " + before);
                    assertTrue(after.memoryUnits() < before.memoryUnits(), label + " memory " + after + " vs " + before);
                }
            }
        }
        assertEquals(total, seen.size());
        assertEquals(accepted, common);
        assertEquals(differences, divergent);
    }
}
