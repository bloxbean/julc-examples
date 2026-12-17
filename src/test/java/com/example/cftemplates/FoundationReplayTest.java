package com.example.cftemplates;

import org.julclang.compiler.JulcCompiler;
import org.julclang.core.Constant;
import org.julclang.core.PlutusData;
import org.julclang.core.Program;
import org.julclang.core.Term;
import org.julclang.core.cbor.PlutusDataCborDecoder;
import org.julclang.core.flat.UplcFlatDecoder;
import org.julclang.core.flat.UplcFlatEncoder;
import org.julclang.stdlib.StdlibRegistry;
import org.julclang.vm.EvalResult;
import org.julclang.vm.JulcVm;
import org.julclang.vm.OptimizationCostProfiles;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FoundationReplayTest {
    private static final Path ROOT = Path.of("src/test/resources/foundation");
    private static final HexFormat HEX = HexFormat.of();

    private static PlutusData data(String encoded) {
        return PlutusDataCborDecoder.decode(HEX.parseHex(encoded));
    }

    private static boolean accepts(JulcVm vm, Program program, List<PlutusData> params, PlutusData ctx, String label) {
        var result = vm.evaluateWithArgs(program.applyParams(params), List.of(ctx));
        assertFalse(result instanceof EvalResult.BudgetExhausted, label);
        if (result instanceof EvalResult.Success success) {
            assertEquals(Term.const_(Constant.unit()), success.resultTerm(), label);
            return true;
        }
        return false;
    }

    private static Program compile(String name) throws IOException {
        Path source;
        if (name.startsWith("Aligned")) {
            source = ROOT.resolve(name + ".java.txt");
        } else {
            try (var files = Files.walk(Path.of("src/main/java/com/example/cftemplates"))) {
                source = files.filter(p -> p.getFileName().toString().equals(name + ".java")).findFirst().orElseThrow();
            }
        }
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

    @Test
    void replayAgainstFoundation() throws IOException {
        var vm = JulcVm.create();
        var profile = OptimizationCostProfiles.PLUTUS_V3_PV11_COSTS_V1;
        vm.setCostModelParams(profile.costModelParameters(), profile.target());
        var sources = new HashMap<String, Program>();
        var references = new HashMap<String, Program>();
        var scenarios = new HashSet<String>();
        var rows = new ArrayList<String>();
        for (var file : List.of("vectors.tsv", "transfer-cost.tsv", "proxy-cost.tsv")) {
            rows.addAll(Files.readAllLines(ROOT.resolve(file)).stream().skip(1).toList());
        }
        for (String row : rows) {
            String[] cells = row.split("\t", -1);
            assertEquals(7, cells.length);
            String name = cells[0], reference = cells[1], label = name + " " + cells[2];
            assertTrue(scenarios.add(label), label);
            if (!sources.containsKey(name)) sources.put(name, compile(name));
            if (!references.containsKey(reference)) {
                var bytes = HEX.parseHex(Files.readString(ROOT.resolve(reference + ".hex")).strip());
                references.put(reference, UplcFlatDecoder.decodeProgram(bytes));
            }
            var params = cells[5].isEmpty() ? List.<PlutusData>of()
                    : Arrays.stream(cells[5].split(",")).map(FoundationReplayTest::data).toList();
            var ctx = data(cells[6]);
            var args = reference.equals("CfProxyValidator")
                    ? List.of(PlutusData.constr(0, params.get(0), params.get(1))) : params;
            boolean expected = decision(cells[4]);
            assertEquals(expected, accepts(vm, references.get(reference), args, ctx, label), label + " reference drift");
            boolean actual = accepts(vm, sources.get(name), params, ctx, label);
            if (name.equals("AlignedSimpleTransfer") && actual) {
                System.out.println("Simple transfer applied FLAT bytes " +
                        UplcFlatEncoder.encodeProgram(sources.get(name).applyParams(params)).length);
            }
            // Pin both decisions for candidates. Original examples may converge.
            if (name.startsWith("Aligned")) {
                assertEquals(decision(cells[3]), actual, label);
            } else if (decision(cells[3]) == expected) {
                assertEquals(expected, actual, label);
            } else {
                System.out.println(label + (actual == expected ? " now agrees" : " still differs"));
            }
        }
        assertEquals(19, references.size());
        assertEquals(35, sources.size());
        assertEquals(296, scenarios.size());
    }
}
