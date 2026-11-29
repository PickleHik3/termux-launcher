package com.termux.ai;

import androidx.annotation.NonNull;

import com.google.ai.edge.litert.Accelerator;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

/**
 * The graphs {@link SubjectMaker} runs on: the CPU is {@link DepthMaker}'s interpreter opener, the
 * GPU is {@link CompiledModelGraph} (the one the speech models use) behind the same
 * {@link DepthMaker.Graph} seam. A GPU graph that cannot be made throws; the caller reports it and
 * never falls back.
 */
final class SubjectGraphs {
    private SubjectGraphs() {}

    @NonNull
    static DepthMaker.GraphOpener opener(@NonNull String accelerator) {
        if (SubjectMaker.ACCELERATOR_GPU.equals(accelerator)) return SubjectGraphs::openGpu;
        return new DepthMaker.InterpreterOpener();
    }

    @NonNull
    private static DepthMaker.Graph openGpu(@NonNull File model) throws IOException {
        CompiledModelGraph graph = null;
        try {
            graph = CompiledModelGraph.open(model, 1, Accelerator.GPU);
            String[] keys = graph.signatureKeys();
            if (keys.length == 0) throw new IOException(model.getName() + ": no signature");
            String signature = Arrays.asList(keys).contains("main") ? "main" : keys[0];
            String[] inputs = graph.inputNames(signature);
            String[] outputs = graph.outputNames(signature);
            if (inputs.length != 1 || outputs.length < 1) {
                throw new IOException(model.getName() + ": unexpected signature " + signature);
            }
            LiteRtGraph.TensorSpec in = graph.input(signature, inputs[0]);
            LiteRtGraph.TensorSpec out = graph.output(signature, outputs[0]);
            if (in.rank() != 4 || in.shape[0] != 1 || in.shape[1] != 3 || in.type != LiteRtGraph.ElementType.FLOAT32) {
                throw new IOException(model.getName() + ": unexpected input " + Arrays.toString(in.shape));
            }
            if (out.type != LiteRtGraph.ElementType.FLOAT32 || out.rank() < 2) {
                throw new IOException(model.getName() + ": output is not a float32 plane");
            }
            LiteRtGraph.Tensor inputTensor = graph.newInput(signature, inputs[0]);
            LiteRtGraph.Tensor outputTensor = graph.newOutput(signature, outputs[0]);
            LiteRtGraph.Signature bound = graph.bind(signature, Collections.singletonMap(inputs[0], inputTensor),
                Collections.singletonMap(outputs[0], outputTensor));
            return new GpuGraph(graph, in, out, inputTensor, outputTensor, bound);
        } catch (IOException e) {
            if (graph != null) graph.close();
            throw e;
        } catch (Exception | LinkageError e) {
            if (graph != null) graph.close();
            throw new IOException(model.getName() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
    }

    /** A bound CompiledModel signature behind the maker's seam. The GPU run cannot be cancelled part-way. */
    private static final class GpuGraph implements DepthMaker.Graph {
        private final CompiledModelGraph graph;
        private final LiteRtGraph.TensorSpec in;
        private final LiteRtGraph.TensorSpec out;
        private final LiteRtGraph.Tensor inputTensor;
        private final LiteRtGraph.Tensor outputTensor;
        private final LiteRtGraph.Signature bound;
        private boolean closed;

        GpuGraph(@NonNull CompiledModelGraph graph, @NonNull LiteRtGraph.TensorSpec in, @NonNull LiteRtGraph.TensorSpec out,
                 @NonNull LiteRtGraph.Tensor inputTensor, @NonNull LiteRtGraph.Tensor outputTensor,
                 @NonNull LiteRtGraph.Signature bound) {
            this.graph = graph;
            this.in = in;
            this.out = out;
            this.inputTensor = inputTensor;
            this.outputTensor = outputTensor;
            this.bound = bound;
        }

        @NonNull
        @Override
        public int[] inputSize() {
            return new int[] {in.shape[3], in.shape[2]};
        }

        @NonNull
        @Override
        public int[] outputPlane() {
            return new int[] {out.shape[out.rank() - 2], out.shape[out.rank() - 1]};
        }

        @NonNull
        @Override
        public float[] run(@NonNull float[] nchw) throws IOException {
            try {
                inputTensor.writeFloats(nchw, nchw.length);
                bound.run();
                float[] result = new float[out.elements()];
                outputTensor.readFloats(0, result, result.length);
                return result;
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
}
