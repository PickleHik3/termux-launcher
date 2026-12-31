package com.termux.ai;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * One signature of a {@link LiteRtGraph} with a tensor of its own for every input and output, for the
 * speech engines whose graphs are called one after another and share nothing. Tensors are found by
 * name, or by {@link #in} and {@link #out} in the order of the number their names end with
 * ({@code args_0}, {@code output_1}).
 */
final class GraphCall {
    @NonNull final String[] in;
    @NonNull final String[] out;
    private final Map<String, LiteRtGraph.Tensor> inputs = new HashMap<>();
    private final Map<String, LiteRtGraph.Tensor> outputs = new HashMap<>();
    private final Map<String, int[]> inputShapes = new HashMap<>();
    private final Map<String, int[]> outputShapes = new HashMap<>();
    private final LiteRtGraph.Signature run;

    GraphCall(@NonNull LiteRtGraph graph, @NonNull String key) {
        in = ordered(graph.inputNames(key));
        out = ordered(graph.outputNames(key));
        for (String name : in) {
            inputs.put(name, graph.newInput(key, name));
            inputShapes.put(name, graph.input(key, name).shape);
        }
        for (String name : out) {
            outputs.put(name, graph.newOutput(key, name));
            outputShapes.put(name, graph.output(key, name).shape);
        }
        run = graph.bind(key, inputs, outputs);
    }

    void run() {
        run.run();
    }

    @NonNull
    LiteRtGraph.Tensor input(@NonNull String name) {
        return known(inputs.get(name), name);
    }

    @NonNull
    int[] inputShape(@NonNull String name) {
        return known(inputShapes.get(name), name);
    }

    int inputSize(@NonNull String name) {
        return size(inputShape(name));
    }

    int outputSize(@NonNull String name) {
        return size(known(outputShapes.get(name), name));
    }

    /** Every value of the output {@code name}, into {@code into}'s first elements. */
    void read(@NonNull String name, @NonNull float[] into) {
        known(outputs.get(name), name).readFloats(0, into, Math.min(into.length, outputSize(name)));
    }

    @NonNull
    float[] read(@NonNull String name) {
        float[] values = new float[outputSize(name)];
        read(name, values);
        return values;
    }

    @NonNull
    private static <T> T known(T value, @NonNull String name) {
        if (value == null) throw new IllegalStateException("The speech graph has no tensor " + name);
        return value;
    }

    private static int size(@NonNull int[] shape) {
        int count = 1;
        for (int dim : shape) count *= Math.max(1, dim);
        return count;
    }

    @NonNull
    private static String[] ordered(@NonNull String[] names) {
        String[] sorted = names.clone();
        Arrays.sort(sorted, (a, b) -> Integer.compare(number(a), number(b)));
        return sorted;
    }

    private static int number(@NonNull String name) {
        try {
            return Integer.parseInt(name.substring(name.lastIndexOf('_') + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
