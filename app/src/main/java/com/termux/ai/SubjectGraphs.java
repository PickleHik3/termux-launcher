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
 * throws; the caller reports it and never falls back. A model that only gets timed
 * ({@link SubjectModelProfile#producesMask} false) runs every output and reads none back.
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
            // A mask model binds its one plane; a timing-only model binds every output so the run completes.
            int bound = profile.producesMask ? 1 : outputs.length;
            LiteRtGraph.TensorSpec[] outSpecs = new LiteRtGraph.TensorSpec[bound];
            LiteRtGraph.Tensor[] outTensors = new LiteRtGraph.Tensor[bound];
            Map<String, LiteRtGraph.Tensor> outputMap = new LinkedHashMap<>();
            for (int i = 0; i < bound; i++) {
                outSpecs[i] = graph.output(signature, outputs[i]);
                if (outSpecs[i].type != LiteRtGraph.ElementType.FLOAT32 || outSpecs[i].rank() < 2) {
                    throw new IOException(model.getName() + ": output is not a float32 plane");
                }
                outTensors[i] = graph.newOutput(signature, outputs[i]);
                outputMap.put(outputs[i], outTensors[i]);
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

    private static int cpuThreads() {
        return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    }

    /** A bound CompiledModel signature behind the maker's seam. The run cannot be cancelled part-way. */
    private static final class CompiledGraph implements DepthMaker.Graph {
        private static final float[] NOTHING = new float[0];
        private final CompiledModelGraph graph;
        private final LiteRtGraph.TensorSpec in;
        private final LiteRtGraph.TensorSpec[] outs;
        private final LiteRtGraph.Tensor inputTensor;
        private final LiteRtGraph.Tensor[] outputTensors;
        private final LiteRtGraph.Signature bound;
        private final boolean readsPlane;
        private final float[] probe = new float[1];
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
                // Timing only: one float from each output makes sure every one is finished, none is kept.
                for (LiteRtGraph.Tensor tensor : outputTensors) tensor.readFloats(0, probe, 1);
                return NOTHING;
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

    /** The interpreter for a timing-only model: every output tensor gets a buffer, none is read back. */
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
        private static final float[] NOTHING = new float[0];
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
            return NOTHING;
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
