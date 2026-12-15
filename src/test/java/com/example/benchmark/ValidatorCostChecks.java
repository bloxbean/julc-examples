package com.example.benchmark;

import org.julclang.compiler.JulcCompiler;
import org.julclang.core.Constant;
import org.julclang.core.PlutusData;
import org.julclang.core.Program;
import org.julclang.core.Term;
import org.julclang.core.cbor.PlutusDataCborDecoder;
import org.julclang.core.flat.UplcFlatEncoder;
import org.julclang.stdlib.StdlibRegistry;
import org.julclang.vm.EvalResult;
import org.julclang.vm.JulcVm;
import org.julclang.vm.OptimizationCostProfiles;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public final class ValidatorCostChecks {
    private ValidatorCostChecks() {}

    private static final HexFormat HEX = HexFormat.of();

    private static PlutusData data(String encoded) {
        return PlutusDataCborDecoder.decode(HEX.parseHex(encoded));
    }

    private static EvalResult evaluate(JulcVm vm, Program program, List<PlutusData> params, PlutusData ctx, String label) {
        var result = vm.evaluateWithArgs(program.applyParams(params), List.of(ctx));
        assertFalse(result instanceof EvalResult.BudgetExhausted, label);
        if (result instanceof EvalResult.Success success) {
            assertEquals(Term.const_(Constant.unit()), success.resultTerm(), label);
        }
        return result;
    }

    private static Program compile(Path source) throws IOException {
        var result = new JulcCompiler(StdlibRegistry.defaultRegistry()).compile(Files.readString(source));
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        return result.program();
    }

    private static boolean decision(String value) {
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(value);
        };
    }

    private static JulcVm testVm() {
        var vm = JulcVm.create();
        var profile = OptimizationCostProfiles.PLUTUS_V3_PV11_COSTS_V1;
        vm.setCostModelParams(profile.costModelParameters(), profile.target());
        return vm;
    }

    public static void verify(Path control, List<String> rows, int total, int accepted) throws IOException {
        check(compile(control), null, rows, total, accepted);
    }

    public static void compare(Path control, Path variant, List<String> rows, int total, int accepted)
            throws IOException {
        check(compile(control), compile(variant), rows, total, accepted);
    }

    private static void check(Program baseline, Program candidate, List<String> rows, int total, int accepted) {
        var vm = testVm();
        var seen = new HashSet<String>();
        int successes = 0;
        for (String row : rows) {
            var cells = row.split("\t", -1);
            assertEquals(4, cells.length);
            String label = cells[0];
            assertTrue(seen.add(label), label);
            boolean expected = decision(cells[1]);
            var params = Arrays.stream(cells[2].split(",")).map(ValidatorCostChecks::data).toList();
            var ctx = data(cells[3]);
            var old = evaluate(vm, baseline, params, ctx, label);
            assertEquals(expected, old instanceof EvalResult.Success, label + " control");
            if (expected) successes++;
            if (candidate == null) continue;
            var result = evaluate(vm, candidate, params, ctx, label);
            assertEquals(expected, result instanceof EvalResult.Success, label + " candidate");
            assertEquals(old.traces(), result.traces(), label);
            int oldSize = UplcFlatEncoder.encodeProgram(baseline.applyParams(params)).length;
            int size = UplcFlatEncoder.encodeProgram(candidate.applyParams(params)).length;
            assertTrue(size < oldSize, label + " bytes " + size + " vs " + oldSize);
            if (expected) {
                var before = ((EvalResult.Success) old).consumed();
                var after = ((EvalResult.Success) result).consumed();
                assertTrue(after.cpuSteps() < before.cpuSteps(), label + " CPU " + after + " vs " + before);
                assertTrue(after.memoryUnits() < before.memoryUnits(), label + " memory " + after + " vs " + before);
            }
        }
        assertEquals(total, seen.size());
        assertEquals(accepted, successes);
    }
}
