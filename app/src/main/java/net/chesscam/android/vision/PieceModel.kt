package net.chesscam.android.vision

import android.content.Context
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.chesscam.android.BuildConfig

/** The model's outputs for one frame, in FEN order (a8..h1); centroids and positions only if the model gives them. */
class ModelOutputs(
    /** 64x13 probabilities */
    val probs: FloatArray,
    /** 64x2: where each square query looked */
    val centroids: FloatArray?,
    /** 64x3: each square's x, y and sigma */
    val positions: FloatArray?
) {
    companion object {
        /** Output order is up to the converter, so they are told apart by size. */
        fun of(arrays: List<FloatArray>) = ModelOutputs(
            probs = checkNotNull(arrays.find { it.size == 64 * 13 }) { "Model has no square probabilities" },
            centroids = arrays.find { it.size == 64 * 2 },
            positions = arrays.find { it.size == 64 * 3 }
        )
    }
}

/**
 * The board model (v6, static INT8) on LiteRT's CPU runtime. The GPU isn't an option: it fails to compile this model.
 * The app has one, which lives as long as the process.
 */
class PieceModel private constructor(model: CompiledModel) {
    private val model = model
    private val inputs = model.createInputBuffers()
    private val outputs = model.createOutputBuffers()

    /** Whether the model gives the squares' positions, so the session can find the board itself */
    val locates: Boolean

    init {
        // Warms up, so the first frame isn't slow
        val blank = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        locates = run(blank).positions != null
        val start = System.nanoTime()
        repeat(WARM_RUNS) { run(blank) }
        Log.i(TAG, "Model ready: ${(System.nanoTime() - start) / WARM_RUNS / 1_000_000.0} ms a frame")
    }

    /** Runs on [SIZE]x[SIZE] RGBA bytes in a direct buffer. Blocks for the whole inference. */
    @Synchronized
    fun run(rgba: ByteBuffer): ModelOutputs {
        rgba.rewind()
        inputs[0].write(rgba)
        model.run(inputs, outputs)
        return ModelOutputs.of(outputs.map { it.readFloat() })
    }

    companion object {
        const val SIZE = 320
        private const val TAG = "PieceModel"
        private const val WARM_RUNS = 3

        // The fastest on a Pixel 7a: 13 ms a frame, against 21 ms with one thread
        private const val THREADS = 4

        fun load(context: Context): PieceModel {
            val options = CompiledModel.Options(Accelerator.CPU)
            options.cpuOptions = CompiledModel.CpuOptions(THREADS, null, null)
            return PieceModel(CompiledModel.create(context.assets, BuildConfig.MODEL_FILE, options))
        }
    }
}
