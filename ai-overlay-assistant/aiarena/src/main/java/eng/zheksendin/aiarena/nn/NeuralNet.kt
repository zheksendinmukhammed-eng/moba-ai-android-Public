package eng.zheksendin.aiarena.nn

import java.util.Random

/**
 * Простейшая полносвязная сеть: tanh на скрытых слоях, tanh на выходе.
 * Все параметры в одном FloatArray — удобно для мутаций и скрещивания.
 */
class NeuralNet(
    val layerSizes: IntArray,
    val params: FloatArray
) {
    init {
        var need = 0
        for (i in 0 until layerSizes.size - 1) need += layerSizes[i] * layerSizes[i + 1]
        require(params.size >= need) { "params: ${params.size} < $need" }
    }

    private val activations = FloatArray(layerSizes.max())

    fun forward(input: FloatArray): FloatArray {
        System.arraycopy(input, 0, activations, 0, input.size)
        var w = 0
        for (l in 0 until layerSizes.size - 1) {
            val nIn = layerSizes[l]
            val nOut = layerSizes[l + 1]
            val srcOffset = if (l == 0) 0 else {
                var off = 0
                for (k in 0 until l) off += layerSizes[k]
                off
            }
            for (o in 0 until nOut) {
                var sum = 0f
                for (i in 0 until nIn) {
                    sum += activations[srcOffset + i] * params[w++]
                }
                activations[srcOffset + nIn + o] = tanh(sum)
            }
        }
        val outOffset = activations.size - layerSizes.last()
        return activations.copyOfRange(outOffset, activations.size)
    }

    fun copy(): NeuralNet = NeuralNet(layerSizes, params.copyOf())

    fun mutate(rate: Float, amount: Float, rnd: Random) {
        for (i in params.indices) {
            if (rnd.nextFloat() < rate) {
                params[i] += (rnd.nextFloat() * 2f - 1f) * amount
                params[i] = params[i].coerceIn(-4f, 4f)
            }
        }
    }

    companion object {
        fun tanh(x: Float): Float {
            val e2x = Math.exp(2.0 * x.coerceIn(-8f, 8f)).toFloat()
            return (e2x - 1f) / (e2x + 1f)
        }

        fun random(layerSizes: IntArray, rnd: Random): NeuralNet {
            var n = 0
            for (i in 0 until layerSizes.size - 1) n += layerSizes[i] * layerSizes[i + 1]
            val p = FloatArray(n)
            for (i in 0 until n) p[i] = (rnd.nextFloat() * 2f - 1f) * 0.8f
            return NeuralNet(layerSizes, p)
        }

        fun crossover(a: NeuralNet, b: NeuralNet, rnd: Random): NeuralNet {
            val p = a.params.copyOf()
            val cut = rnd.nextInt(p.size)
            for (i in cut until p.size) p[i] = b.params[i]
            return NeuralNet(a.layerSizes, p)
        }
    }
}
