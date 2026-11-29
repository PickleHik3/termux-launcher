package com.termux.ai;

import androidx.annotation.NonNull;

import com.google.ai.edge.litert.Accelerator;

import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The graphs {@link SubjectMaker} runs on, behind {@link DepthMaker.Graph}: the CPU is the
 * interpreter ({@link DepthMaker}'s opener for a mask model), the GPU is {@link CompiledModelGraph}
 * (the one the speech models use) on the GPU alone, and auto is the same CompiledModel with the GPU
 * and the CPU together, so ops the GPU refuses run on the CPU. A GPU graph that cannot be made
 * throws; the caller reports it and never falls back. A feature model (the tap-to-choose encoder,
 * {@link SubjectModelProfile#producesMask} false) runs every output and returns them all joined,
 * most channels first, which is the order {@link SamEmbedding} keeps them in.
 */
final class SubjectGraphs {
    private SubjectGraphs() {}

    @NonNull
    static DepthMaker.GraphOpener opener(@NonNull String accelerator, @NonNull SubjectModelProfile profile) {
        if (SubjectMaker.ACCELERATOR_GPU.equals(accelerator)) return model -> openCompiled(model, profile, false);
        if (SubjectMaker.ACCELERATOR_AUTO.equals(accelerator)) return model -> openCompiled(model, profile, true);
        if (profile.producesMask) return new DepthMaker.InterpreterOpener();
        return SubjectGraphs::openTimingCpu;
    }

    @NonNull
    private static DepthMaker.Graph openCompiled(@NonNull File model, @NonNull SubjectModelProfile profile,
                                                 boolean withCpu) throws IOException {
        CompiledModelGraph graph = null;
        try {
            graph = withCpu ? CompiledModelGraph.openGpuWithCpu(model, cpuThreads())
                : CompiledModelGraph.open(model, 1, Accelerator.GPU);
            String[] keys = graph.signatureKeys();
            if (keys.length == 0) throw new IOException(model.getName() + ": no signature");
            String signature = Arrays.asList(keys).contains("main") ? "main" : keys[0];
            String[] inputs = graph.inputNames(signature);
            String[] outputs = graph.outputNames(signature);
            if (inputs.length != 1 || outputs.length < 1) {
                throw new IOException(model.getName() + ": unexpected signature " + signature);
            }
            LiteRtGraph.TensorSpec in = graph.input(signature, inputs[0]);
            if (in.rank() != 4 || in.shape[0] != 1 || in.shape[1] != 3 || in.type != LiteRtGraph.ElementType.FLOAT32) {
                throw new IOException(model.getName() + ": unexpected input " + Arrays.toString(in.shape));
            }
            // A mask model binds its one plane; a feature model binds every output, in the order the
            // tap decoder takes them (most channels first), so the run completes and reads back whole.
            int bound = profile.producesMask ? 1 : outputs.length;
            String[] ordered = profile.producesMask ? outputs : byChannelsDescending(graph, signature, outputs);
            LiteRtGraph.TensorSpec[] outSpecs = new LiteRtGraph.TensorSpec[bound];
            LiteRtGraph.Tensor[] outTensors = new LiteRtGraph.Tensor[bound];
            Map<String, LiteRtGraph.Tensor> outputMap = new LinkedHashMap<>();
            for (int i = 0; i < bound; i++) {
                outSpecs[i] = graph.output(signature, ordered[i]);
                if (outSpecs[i].type != LiteRtGraph.ElementType.FLOAT32 || outSpecs[i].rank() < 2) {
                    throw new IOException(model.getName() + ": output is not a float32 plane");
                }
                outTensors[i] = graph.newOutput(signature, ordered[i]);
                outputMap.put(ordered[i], outTensors[i]);
            }
            LiteRtGraph.Tensor inputTensor = graph.newInput(signature, inputs[0]);
            Map<String, LiteRtGraph.Tensor> inputMap = new HashMap<>();
            inputMap.put(inputs[0], inputTensor);
            LiteRtGraph.Signature boundSignature = graph.bind(signature, inputMap, outputMap);
            return new CompiledGraph(graph, in, outSpecs, inputTensor, outTensors, boundSignature, profile.producesMask);
        } catch (IOException e) {
            if (graph != null) graph.close();
            throw e;
        } catch (Exception | LinkageError e) {
            if (graph != null) graph.close();
            throw new IOException(model.getName() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
    }

    /** {@code outputs} ordered by their second dimension (channels), most first; ties keep their order. */
    @NonNull
    private static String[] byChannelsDescending(@NonNull CompiledModelGraph graph, @NonNull String signature,
                                                 @NonNull String[] outputs) {
        Integer[] order = new Integer[outputs.length];
        int[] channels = new int[outputs.length];
        for (int i = 0; i < outputs.length; i++) {
            order[i] = i;
            LiteRtGraph.TensorSpec spec = graph.output(signature, outputs[i]);
            channels[i] = spec.rank() > 1 ? spec.shape[1] : 0;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(channels[b], channels[a]));
        String[] out = new String[outputs.length];
        for (int i = 0; i < outputs.length; i++) out[i] = outputs[order[i]];
        return out;
    }

    /** Output indices ordered by their second dimension (channels), most first; ties keep their order. */
    @NonNull
    static Integer[] byChannelsDescending(@NonNull int[][] shapes) {
        Integer[] order = new Integer[shapes.length];
        for (int i = 0; i < shapes.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(shapes[b].length > 1 ? shapes[b][1] : 0,
            shapes[a].length > 1 ? shapes[a][1] : 0));
        return order;
    }

    private static int cpuThreads() {
        return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    }

    /** A bound CompiledModel signature behind the maker's seam. The run cannot be cancelled part-way. */
    private static final class CompiledGraph implements DepthMaker.Graph {
        private final CompiledModelGraph graph;
        private final LiteRtGraph.TensorSpec in;
        private final LiteRtGraph.TensorSpec[] outs;
        private final LiteRtGraph.Tensor inputTensor;
        private final LiteRtGraph.Tensor[] outputTensors;
        private final LiteRtGraph.Signature bound;
        private final boolean readsPlane;
        private boolean closed;

        CompiledGraph(@NonNull CompiledModelGraph graph, @NonNull LiteRtGraph.TensorSpec in,
                      @NonNull LiteRtGraph.TensorSpec[] outs, @NonNull LiteRtGraph.Tensor inputTensor,
                      @NonNull LiteRtGraph.Tensor[] outputTensors, @NonNull LiteRtGraph.Signature bound,
                      boolean readsPlane) {
            this.graph = graph;
            this.in = in;
            this.outs = outs;
            this.inputTensor = inputTensor;
            this.outputTensors = outputTensors;
            this.bound = bound;
            this.readsPlane = readsPlane;
        }

        @NonNull
        @Override
        public int[] inputSize() {
            return new int[] {in.shape[3], in.shape[2]};
        }

        @NonNull
        @Override
        public int[] outputPlane() {
            LiteRtGraph.TensorSpec out = outs[0];
            return new int[] {out.shape[out.rank() - 2], out.shape[out.rank() - 1]};
        }

        @NonNull
        @Override
        public float[] run(@NonNull float[] nchw) throws IOException {
            try {
                inputTensor.writeFloats(nchw, nchw.length);
                bound.run();
                if (readsPlane) {
                    float[] result = new float[outs[0].elements()];
                    outputTensors[0].readFloats(0, result, result.length);
                    return result;
                }
                // A feature model: every output read back whole and joined, most channels first.
                int total = 0;
                for (LiteRtGraph.TensorSpec spec : outs) total += spec.elements();
                float[] all = new float[total];
                int at = 0;
                for (int i = 0; i < outputTensors.length; i++) {
                    float[] one = new float[outs[i].elements()];
                    outputTensors[i].readFloats(0, one, one.length);
                    System.arraycopy(one, 0, all, at, one.length);
                    at += one.length;
                }
                return all;
            } catch (RuntimeException e) {
                throw new IOException(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), e);
            }
        }

        @Override
        public void cancel() {
            // CompiledModel has no way to stop a run in flight; the maker's checks fall between stages.
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            graph.close();
        }
    }

    /** The interpreter for a feature model (the tap encoder): every output gets a buffer and is read back joined. */
    @NonNull
    private static DepthMaker.Graph openTimingCpu(@NonNull File model) throws IOException {
        Interpreter.Options options = new Interpreter.Options()
            .setNumThreads(cpuThreads()).setUseXNNPACK(true).setCancellable(true);
        Interpreter interpreter = null;
        try {
            interpreter = new Interpreter(model, options);
            int[] shape = interpreter.getInputTensor(0).shape();
            if (shape.length != 4 || shape[0] != 1 || shape[1] != 3
                || interpreter.getInputTensor(0).dataType() != DataType.FLOAT32) {
                throw new IOException(model.getName() + ": unexpected input " + Arrays.toString(shape));
            }
            for (int i = 0; i < interpreter.getOutputTensorCount(); i++) {
                if (interpreter.getOutputTensor(i).dataType() != DataType.FLOAT32) {
                    throw new IOException(model.getName() + ": output is not float32");
                }
            }
            return new TimingCpuGraph(interpreter);
        } catch (IOException e) {
            if (interpreter != null) interpreter.close();
            throw e;
        } catch (RuntimeException e) {
            if (interpreter != null) interpreter.close();
            throw new IOException(model.getName() + ": " + e.getMessage(), e);
        }
    }

    private static final class TimingCpuGraph implements DepthMaker.Graph {
        private final Interpreter interpreter;
        private volatile boolean closed;

        TimingCpuGraph(@NonNull Interpreter interpreter) {
            this.interpreter = interpreter;
        }

        @NonNull
        @Override
        public int[] inputSize() {
            int[] shape = interpreter.getInputTensor(0).shape();
            return new int[] {shape[3], shape[2]};
        }

        @NonNull
        @Override
        public int[] outputPlane() {
            int[] shape = interpreter.getOutputTensor(0).shape();
            return new int[] {shape[shape.length - 2], shape[shape.length - 1]};
        }

        @NonNull
        @Override
        public float[] run(@NonNull float[] input) throws IOException {
            ByteBuffer in = ByteBuffer.allocateDirect(input.length * 4).order(ByteOrder.nativeOrder());
            in.asFloatBuffer().put(input);
            in.rewind();
            Map<Integer, Object> outputs = new HashMap<>();
            for (int i = 0; i < interpreter.getOutputTensorCount(); i++) {
                outputs.put(i, ByteBuffer.allocateDirect(interpreter.getOutputTensor(i).numBytes())
                    .order(ByteOrder.nativeOrder()));
            }
            try {
                interpreter.setCancelled(false);
                interpreter.runForMultipleInputsOutputs(new Object[] {in}, outputs);
            } catch (RuntimeException e) {
                throw new IOException(e.getMessage(), e);
            }
            // Every output read back and joined, most channels first (the tap decoder's order).
            int count = interpreter.getOutputTensorCount();
            int[][] shapes = new int[count][];
            int total = 0;
            for (int i = 0; i < count; i++) {
                shapes[i] = interpreter.getOutputTensor(i).shape();
                total += interpreter.getOutputTensor(i).numElements();
            }
            float[] all = new float[total];
            int at = 0;
            for (Integer index : byChannelsDescending(shapes)) {
                ByteBuffer bytes = (ByteBuffer) outputs.get(index);
                bytes.rewind();
                java.nio.FloatBuffer floats = bytes.asFloatBuffer();
                int n = Math.min(floats.remaining(), total - at);
                floats.get(all, at, n);
                at += n;
            }
            return all;
        }

        @Override
        public void cancel() {
            if (closed) return;
            try {
                interpreter.setCancelled(true);
            } catch (RuntimeException ignored) {
                // Closed under us: the between-stage checks still stop the run.
            }
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            interpreter.close();
        }
    }
}
