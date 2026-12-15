package com.example.cftemplates;

import org.julclang.compiler.JulcCompiler;
import org.julclang.core.Constant;
import org.julclang.core.PlutusData;
import org.julclang.core.Program;
import org.julclang.core.Term;
import org.julclang.core.cbor.PlutusDataCborDecoder;
import org.julclang.core.flat.UplcFlatDecoder;
import org.julclang.stdlib.StdlibRegistry;
import org.julclang.vm.EvalResult;
import org.julclang.vm.JulcVm;
import org.julclang.vm.OptimizationCostProfiles;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FoundationReplayTest {
    static final Path ROOT = Path.of("src/test/resources/foundation");
    private static final HexFormat HEX = HexFormat.of();

    private static PlutusData data(String encoded) {
        return PlutusDataCborDecoder.decode(HEX.parseHex(encoded));
    }

    static EvalResult evaluate(JulcVm vm, Program program, List<PlutusData> params, PlutusData ctx, String label) {
        var result = vm.evaluateWithArgs(program.applyParams(params), List.of(ctx));
        assertFalse(result instanceof EvalResult.BudgetExhausted, label);
        if (result instanceof EvalResult.Success success) {
            assertEquals(Term.const_(Constant.unit()), success.resultTerm(), label);
        }
        return result;
    }

    static Program compile(String name) throws IOException {
        Path source;
        if (name.startsWith("Aligned") || name.startsWith("Lean")) {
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

    record Vector(String source, String reference, String scenario, boolean expected, boolean aiken,
                  List<PlutusData> params, PlutusData ctx) {
        static Vector parse(String row) {
            var cells = row.split("\t", -1);
            assertEquals(7, cells.length);
            var params = cells[5].isEmpty() ? List.<PlutusData>of()
                    : Arrays.stream(cells[5].split(",")).map(FoundationReplayTest::data).toList();
            return new Vector(cells[0], cells[1], cells[2], decision(cells[3]), decision(cells[4]),
                    params, data(cells[6]));
        }

        List<PlutusData> referenceParams() {
            return reference.equals("CfProxyValidator")
                    ? List.of(PlutusData.constr(0, params.get(0), params.get(1))) : params;
        }
    }

    static Program referenceProgram(String name) throws IOException {
        var bytes = HEX.parseHex(Files.readString(ROOT.resolve(name + ".hex")).strip());
        return UplcFlatDecoder.decodeProgram(bytes);
    }

    static JulcVm testVm() {
        var vm = JulcVm.create();
        var profile = OptimizationCostProfiles.PLUTUS_V3_PV11_COSTS_V1;
        vm.setCostModelParams(profile.costModelParameters(), profile.target());
        return vm;
    }

    @Test
    void replayAgainstFoundation() throws IOException {
        var vm = testVm();
        var sources = new HashMap<String, Program>();
        var references = new HashMap<String, Program>();
        var scenarios = new HashSet<String>();
        for (String row : Files.readAllLines(ROOT.resolve("vectors.tsv")).stream().skip(1).toList()) {
            var v = Vector.parse(row);
            String name = v.source(), reference = v.reference(), label = name + " " + v.scenario();
            assertTrue(scenarios.add(label), label);
            if (!sources.containsKey(name)) sources.put(name, compile(name));
            if (!references.containsKey(reference)) references.put(reference, referenceProgram(reference));
            boolean expected = v.aiken();
            var ref = evaluate(vm, references.get(reference), v.referenceParams(), v.ctx(), label);
            assertEquals(expected, ref instanceof EvalResult.Success, label + " reference drift");
            var result = evaluate(vm, sources.get(name), v.params(), v.ctx(), label);
            boolean actual = result instanceof EvalResult.Success;
            // Existing differences may converge. A new disagreement or any candidate mismatch fails.
            if (name.startsWith("Aligned") || v.expected() == expected) {
                assertEquals(expected, actual, label);
            } else {
                System.out.println(label + (actual == expected ? " now agrees" : " still differs"));
            }
        }
        assertEquals(19, references.size());
        assertEquals(35, sources.size());
        assertEquals(237, scenarios.size());
    }
}
