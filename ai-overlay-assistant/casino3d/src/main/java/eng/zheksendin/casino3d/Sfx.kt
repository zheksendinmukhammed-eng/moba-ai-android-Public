package eng.zheksendin.casino3d

import android.media.AudioManager
import android.media.SoundPool
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object Sfx {
    private var pool: SoundPool? = null
    private val ids = HashMap<String, Int>()
    private const val SR = 22050

    fun init(ctx: android.content.Context) {
        if (pool != null) return
        try {
            pool = SoundPool(6, AudioManager.STREAM_MUSIC, 0)
            val dir = File(ctx.cacheDir, "sfx")
            dir.mkdirs()
            val defs = linkedMapOf(
                "click" to click(),
                "chip" to chip(),
                "card" to card(),
                "tick" to tick(),
                "reel" to reel(),
                "whoosh" to whoosh(),
                "ball" to ball(),
                "win" to win(),
                "bigwin" to bigwin(),
                "lose" to lose()
            )
            for ((name, pcm) in defs) {
                val f = File(dir, name + ".wav")
                if (!f.exists()) writeWav(f, pcm)
                ids[name] = pool!!.load(f.absolutePath, 1)
            }
        } catch (t: Throwable) {
            pool = null
        }
    }

    fun play(name: String, vol: Float = 1f) {
        try {
            val id = ids[name] ?: return
            pool?.play(id, vol, vol, 1, 0, 1f)
        } catch (t: Throwable) {}
    }

    private fun env(i: Int, n: Int, k: Float): Float {
        val t = i.toFloat() / n
        return exp(-k * t).toFloat()
    }

    private fun tone(ms: Int, freq: Float, vol: Float, k: Float = 7f): FloatArray {
        val n = SR * ms / 1000
        val out = FloatArray(n)
        for (i in 0 until n) {
            out[i] = vol * env(i, n, k) * sin(2.0 * PI * freq * i / SR).toFloat()
        }
        return out
    }

    private fun noise(ms: Int, vol: Float, k: Float = 6f): FloatArray {
        val n = SR * ms / 1000
        val out = FloatArray(n)
        for (i in 0 until n) {
            out[i] = vol * env(i, n, k) * (Random.nextFloat() * 2f - 1f)
        }
        return out
    }

    private fun mix(vararg parts: FloatArray): FloatArray {
        var n = 0
        for (p in parts) if (p.size > n) n = p.size
        val out = FloatArray(n)
        for (p in parts) for (i in p.indices) out[i] += p[i]
        for (i in 0 until n) out[i] = out[i].coerceIn(-1f, 1f)
        return out
    }

    private fun seq(vararg parts: FloatArray): FloatArray {
        var n = 0
        for (p in parts) n += p.size
        val out = FloatArray(n)
        var o = 0
        for (p in parts) {
            for (i in p.indices) out[o + i] = p[i]
            o += p.size
        }
        return out
    }

    private fun click() = tone(30, 1800f, 0.5f, 14f)
    private fun chip() = mix(tone(70, 2400f, 0.4f, 18f), tone(70, 1600f, 0.3f, 18f))
    private fun card() = mix(noise(90, 0.5f, 9f), tone(90, 1200f, 0.15f, 9f))
    private fun tick() = tone(18, 2600f, 0.45f, 20f)
    private fun reel() = tone(60, 700f, 0.5f, 12f)
    private fun ball() = mix(tone(80, 900f, 0.4f, 10f), noise(40, 0.3f, 12f))

    private fun whoosh(): FloatArray {
        val n = SR * 600 / 1000
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val e = sin(PI * t).toFloat()
            out[i] = 0.3f * e * (Random.nextFloat() * 2f - 1f)
        }
        return out
    }

    private fun win() = seq(tone(140, 523f, 0.45f, 5f), tone(140, 659f, 0.45f, 5f), tone(220, 784f, 0.5f, 5f))
    private fun bigwin() = seq(tone(150, 523f, 0.45f, 4f), tone(150, 659f, 0.45f, 4f), tone(150, 784f, 0.45f, 4f), tone(280, 1046f, 0.5f, 4f))

    private fun lose(): FloatArray {
        val n = SR * 350 / 1000
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val f = 220f - 110f * t
            out[i] = 0.4f * env(i, n, 3f) * sin(2.0 * PI * f * i / SR).toFloat()
        }
        return out
    }

    private fun writeWav(f: File, pcm: FloatArray) {
        val data = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            val s = (pcm[i].coerceIn(-1f, 1f) * 32767f).toInt()
            data[i * 2] = (s and 0xFF).toByte()
            data[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        val total = data.size + 36
        val head = ByteArray(44)
        fun le32(off: Int, v: Int) { head[off] = (v and 0xFF).toByte(); head[off+1] = ((v shr 8) and 0xFF).toByte(); head[off+2] = ((v shr 16) and 0xFF).toByte(); head[off+3] = ((v shr 24) and 0xFF).toByte() }
        fun le16(off: Int, v: Int) { head[off] = (v and 0xFF).toByte(); head[off+1] = ((v shr 8) and 0xFF).toByte() }
        head[0]='R'.code.toByte(); head[1]='I'.code.toByte(); head[2]='F'.code.toByte(); head[3]='F'.code.toByte()
        le32(4, total)
        head[8]='W'.code.toByte(); head[9]='A'.code.toByte(); head[10]='V'.code.toByte(); head[11]='E'.code.toByte()
        head[12]='f'.code.toByte(); head[13]='m'.code.toByte(); head[14]='t'.code.toByte(); head[15]=' '.code.toByte()
        le16(16, 16); le16(18, 1); le16(20, 1)
        le32(24, SR); le32(28, SR * 2); le16(32, 2); le16(34, 16)
        head[36]='d'.code.toByte(); head[37]='a'.code.toByte(); head[38]='t'.code.toByte(); head[39]='a'.code.toByte()
        le32(40, data.size)
        f.outputStream().use { it.write(head); it.write(data) }
    }
}
