package eng.zheksendin.casino3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.VertexAttributes
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Material
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.ModelInstance
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.BoxShapeBuilder
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.CylinderShapeBuilder
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.SphereShapeBuilder
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector3

object Bank3D {
    private const val PREF = "casino3d_bank"

    fun balance(ctx: Context): Long = ctx.getSharedPreferences(PREF, 0).getLong("balance", 1000L)

    fun add(ctx: Context, delta: Long): Long {
        val sp = ctx.getSharedPreferences(PREF, 0)
        val b = (sp.getLong("balance", 1000L) + delta).coerceAtLeast(0L)
        sp.edit().putLong("balance", b).apply()
        return b
    }
}

object Tex3D {
    private val cache = HashMap<String, Texture>()

    fun bitmapToPixmap(bmp: Bitmap): Pixmap {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val pm = Pixmap(w, h, Pixmap.Format.RGBA8888)
        val buf = pm.pixels
        var i = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = px[i]
                i++
                val a = (c ushr 24) and 0xFF
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val idx = (y * w + x) * 4
                buf.put(idx, r.toByte())
                buf.put(idx + 1, g.toByte())
                buf.put(idx + 2, b.toByte())
                buf.put(idx + 3, a.toByte())
            }
        }
        bmp.recycle()
        return pm
    }

    fun drawBitmap(w: Int, h: Int, fn: (Canvas) -> Unit): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        fn(canvas)
        return bmp
    }

    fun mkTex(bmp: Bitmap): Texture {
        val tex = Texture(bitmapToPixmap(bmp))
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        return tex
    }

    fun textTexture(text: String, w: Int, h: Int, sizePx: Float, color: Int, bg: Int): Texture {
        val key = "t:" + text + ":" + color + ":" + bg
        val cached = cache[key]
        if (cached != null) return cached
        val bmp = drawBitmap(w, h) { c ->
            c.drawColor(bg)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = color
            p.textSize = sizePx
            p.textAlign = android.graphics.Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            val fm = p.fontMetrics
            c.drawText(text, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun textTextureDyn(text: String, w: Int, h: Int, sizePx: Float, color: Int, bg: Int): Texture {
        val bmp = drawBitmap(w, h) { c ->
            c.drawColor(bg)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = color
            p.textSize = sizePx
            p.textAlign = android.graphics.Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            val fm = p.fontMetrics
            c.drawText(text, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
        }
        return mkTex(bmp)
    }

    fun cardTexture(rank: Int, suit: Int, faceDown: Boolean): Texture {
        val key = "c:" + rank + ":" + suit + ":" + faceDown
        val cached = cache[key]
        if (cached != null) return cached
        val w = 128
        val h = 192
        val bmp = drawBitmap(w, h) { c ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            if (faceDown) {
                c.drawColor(0xFF1E2E5A.toInt())
                p.color = 0xFF8A6A1F.toInt()
                p.style = android.graphics.Paint.Style.STROKE
                p.strokeWidth = 10f
                c.drawRoundRect(8f, 8f, w - 16f, h - 16f, 18f, 18f, p)
                p.color = 0xFFE8C15A.toInt()
                p.style = android.graphics.Paint.Style.FILL
                p.textSize = 90f
                p.textAlign = android.graphics.Paint.Align.CENTER
                val fm = p.fontMetrics
                c.drawText("♦", w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
            } else {
                c.drawColor(0xFFF5F2EA.toInt())
                val card = Card(rank, suit)
                val col = if (card.isRed) 0xFFD23A4E.toInt() else 0xFF22252F.toInt()
                p.color = col
                p.textSize = 52f
                p.textAlign = android.graphics.Paint.Align.LEFT
                c.drawText(card.label, 12f, 56f, p)
                c.drawText(card.suitChar, 12f, 110f, p)
                p.textSize = 96f
                p.textAlign = android.graphics.Paint.Align.CENTER
                val fm = p.fontMetrics
                c.drawText(card.suitChar, w * 0.62f, h * 0.62f - (fm.ascent + fm.descent) / 2f, p)
            }
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun symbolBitmap(glyph: String): android.graphics.Bitmap {
        val w = 128
        val h = 128
        return drawBitmap(w, h) { c ->
            c.drawColor(0xFFF5F0E6.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF22252F.toInt()
            p.textSize = 84f
            p.textAlign = android.graphics.Paint.Align.CENTER
            val fm = p.fontMetrics
            c.drawText(glyph, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
        }
    }

    fun textTextureDyn2(text1: String, text2: String, w: Int, h: Int, size1: Float, size2: Float, color: Int, bg: Int): Texture {
        val bmp = drawBitmap(w, h) { c ->
            c.drawColor(bg)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.textAlign = android.graphics.Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            p.color = color
            p.textSize = size1
            val fm1 = p.fontMetrics
            c.drawText(text1, w / 2f, h * 0.40f - (fm1.ascent + fm1.descent) / 2f, p)
            p.textSize = size2
            val fm2 = p.fontMetrics
            c.drawText(text2, w / 2f, h * 0.76f - (fm2.ascent + fm2.descent) / 2f, p)
        }
        return mkTex(bmp)
    }

    fun carpetTexture(): Texture {
        val key = "carpet"
        val cached = cache[key]
        if (cached != null) return cached
        val bmp = drawBitmap(512, 512) { c ->
            c.drawColor(0xFF4A0E14.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.style = android.graphics.Paint.Style.FILL
            for (gy in 0 until 8) {
                for (gx in 0 until 8) {
                    val cx = gx * 64f + 32f
                    val cy = gy * 64f + 32f
                    p.color = 0xFF6E1620.toInt()
                    val path = android.graphics.Path()
                    path.moveTo(cx, cy - 26f)
                    path.lineTo(cx + 26f, cy)
                    path.lineTo(cx, cy + 26f)
                    path.lineTo(cx - 26f, cy)
                    path.close()
                    c.drawPath(path, p)
                    p.color = 0xFFC9A227.toInt()
                    c.drawCircle(cx, cy, 5f, p)
                }
            }
            p.color = 0xFF380A10.toInt()
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = 3f
            for (i in 0..8) {
                c.drawLine(i * 64f, 0f, i * 64f, 512f, p)
                c.drawLine(0f, i * 64f, 512f, i * 64f, p)
            }
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun wallTexture(): Texture {
        val key = "wall"
        val cached = cache[key]
        if (cached != null) return cached
        val bmp = drawBitmap(512, 256) { c ->
            c.drawColor(0xFF14121C.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF211E30.toInt()
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = 4f
            c.drawLine(40f, 0f, 120f, 256f, p)
            c.drawLine(160f, 0f, 260f, 256f, p)
            c.drawLine(300f, 0f, 380f, 256f, p)
            c.drawLine(430f, 0f, 500f, 256f, p)
            c.drawLine(0f, 60f, 512f, 90f, p)
            p.color = 0xFF6E5618.toInt()
            p.style = android.graphics.Paint.Style.FILL
            c.drawRect(0f, 216f, 512f, 256f, p)
            p.color = 0xFFE8C15A.toInt()
            c.drawRect(0f, 210f, 512f, 216f, p)
            p.color = 0xFF8A6A1F.toInt()
            c.drawRect(0f, 244f, 512f, 250f, p)
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun feltTexture(): Texture {
        val key = "felt"
        val cached = cache[key]
        if (cached != null) return cached
        val bmp = drawBitmap(256, 256) { c ->
            c.drawColor(0xFF0B4D27.toInt())
            val p = android.graphics.Paint()
            for (i in 0 until 500) {
                val x = (i * 97) % 256
                val y = (i * 53) % 256
                p.color = if (i % 2 == 0) 0xFF0E5A2E.toInt() else 0xFF093F20.toInt()
                c.drawCircle(x.toFloat(), y.toFloat(), 1.5f, p)
            }
            p.color = 0xFFC9A227.toInt()
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = 8f
            c.drawRoundRect(10f, 10f, 236f, 236f, 20f, 20f, p)
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun woodTexture(): Texture {
        val key = "wood"
        val cached = cache[key]
        if (cached != null) return cached
        val bmp = drawBitmap(256, 256) { c ->
            c.drawColor(0xFF2E2014.toInt())
            val p = android.graphics.Paint()
            for (i in 0 until 26) {
                p.color = if (i % 2 == 0) 0xFF3B2A18.toInt() else 0xFF241810.toInt()
                p.strokeWidth = 4f
                c.drawLine(0f, (i * 10 + 5).toFloat(), 256f, (i * 10 + (i % 3) * 4).toFloat(), p)
            }
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }

    fun symbolTexture(glyph: String): Texture {
        val key = "s:" + glyph
        val cached = cache[key]
        if (cached != null) return cached
        val w = 128
        val h = 128
        val bmp = drawBitmap(w, h) { c ->
            c.drawColor(0xFFF5F0E6.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF22252F.toInt()
            p.textSize = 84f
            p.textAlign = android.graphics.Paint.Align.CENTER
            val fm = p.fontMetrics
            c.drawText(glyph, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
        }
        val tex = mkTex(bmp)
        cache[key] = tex
        return tex
    }
}

object Mesh3D {
    private val cache = HashMap<String, Model>()
    val ATTRS = (VertexAttributes.Usage.Position
        or VertexAttributes.Usage.Normal
        or VertexAttributes.Usage.TextureCoordinates).toLong()

    fun box(w: Float, h: Float, d: Float, color: Color): Model {
        val key = "b:" + w + ":" + h + ":" + d + ":" + color
        val cached = cache[key]
        if (cached != null) return cached
        val model = ModelBuilder().createBox(w, h, d, Material(ColorAttribute.createDiffuse(color)), ATTRS)
        cache[key] = model
        return model
    }

    fun boxTex(w: Float, h: Float, d: Float, tex: Texture): Model {
        val key = "bt2:" + w + ":" + h + ":" + d + ":" + tex.hashCode()
        val cached = cache[key]
        if (cached != null) return cached
        val mat = Material(TextureAttribute.createDiffuse(tex))
        val mb = ModelBuilder()
        mb.begin()
        val part = mb.part("bx", GL20.GL_TRIANGLES, ATTRS, mat)
        val hw = w / 2f
        val hh = h / 2f
        val hd = d / 2f
        val x0 = -hw; val x1 = hw
        val y0 = -hh; val y1 = hh
        val z0 = -hd; val z1 = hd
        fun vi(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder.VertexInfo {
            return com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder.VertexInfo()
                .set(null, null, null, null).setPos(x, y, z).setNor(nx, ny, nz).setUV(u, v)
        }
        part.rect(vi(x0, y0, z1, 0f, 0f, 1f, 0f, 0f), vi(x1, y0, z1, 0f, 0f, 1f, 1f, 0f), vi(x1, y1, z1, 0f, 0f, 1f, 1f, 1f), vi(x0, y1, z1, 0f, 0f, 1f, 0f, 1f))
        part.rect(vi(x1, y0, z0, 0f, 0f, -1f, 0f, 0f), vi(x0, y0, z0, 0f, 0f, -1f, 1f, 0f), vi(x0, y1, z0, 0f, 0f, -1f, 1f, 1f), vi(x1, y1, z0, 0f, 0f, -1f, 0f, 1f))
        part.rect(vi(x1, y0, z1, 1f, 0f, 0f, 0f, 0f), vi(x1, y0, z0, 1f, 0f, 0f, 1f, 0f), vi(x1, y1, z0, 1f, 0f, 0f, 1f, 1f), vi(x1, y1, z1, 1f, 0f, 0f, 0f, 1f))
        part.rect(vi(x0, y0, z0, -1f, 0f, 0f, 0f, 0f), vi(x0, y0, z1, -1f, 0f, 0f, 1f, 0f), vi(x0, y1, z1, -1f, 0f, 0f, 1f, 1f), vi(x0, y1, z0, -1f, 0f, 0f, 0f, 1f))
        part.rect(vi(x0, y1, z1, 0f, 1f, 0f, 0f, 0f), vi(x1, y1, z1, 0f, 1f, 0f, 1f, 0f), vi(x1, y1, z0, 0f, 1f, 0f, 1f, 1f), vi(x0, y1, z0, 0f, 1f, 0f, 0f, 1f))
        part.rect(vi(x0, y0, z0, 0f, -1f, 0f, 0f, 0f), vi(x1, y0, z0, 0f, -1f, 0f, 1f, 0f), vi(x1, y0, z1, 0f, -1f, 0f, 1f, 1f), vi(x0, y0, z1, 0f, -1f, 0f, 0f, 1f))
        val model = mb.end()
        cache[key] = model
        return model
    }

    fun cylinder(r: Float, h: Float, color: Color, div: Int = 48): Model {
        val key = "cy:" + r + ":" + h + ":" + color + ":" + div
        val cached = cache[key]
        if (cached != null) return cached
        val model = ModelBuilder().createCylinder(r, h, r, div, Material(ColorAttribute.createDiffuse(color)), ATTRS)
        cache[key] = model
        return model
    }

    fun cylinderTex(r: Float, h: Float, tex: Texture, div: Int = 48): Model {
        val key = "cyt:" + r + ":" + h + ":" + tex.hashCode()
        val cached = cache[key]
        if (cached != null) return cached
        val mat = Material(TextureAttribute.createDiffuse(tex))
        val model = ModelBuilder().createCylinder(r, h, r, div, mat, ATTRS)
        cache[key] = model
        return model
    }

    fun sphere(r: Float, color: Color): Model {
        val key = "sp:" + r + ":" + color
        val cached = cache[key]
        if (cached != null) return cached
        val model = ModelBuilder().createSphere(r, r, r, 20, 14, Material(ColorAttribute.createDiffuse(color)), ATTRS)
        cache[key] = model
        return model
    }

    fun glowBox(w: Float, h: Float, d: Float, color: Color): Model {
        val key = "gb:" + w + ":" + h + ":" + d + ":" + color
        val cached = cache[key]
        if (cached != null) return cached
        val mat = Material()
        mat.set(ColorAttribute.createDiffuse(color))
        mat.set(ColorAttribute.createEmissive(color))
        val model = ModelBuilder().createBox(w, h, d, mat, ATTRS)
        cache[key] = model
        return model
    }

    fun glowSphere(r: Float, color: Color): Model {
        val key = "gs:" + r + ":" + color
        val cached = cache[key]
        if (cached != null) return cached
        val mat = Material()
        mat.set(ColorAttribute.createDiffuse(color))
        mat.set(ColorAttribute.createEmissive(color))
        val model = ModelBuilder().createSphere(r, r, r, 16, 12, mat, ATTRS)
        cache[key] = model
        return model
    }

    fun chip(color: Color): Model = cylinder(0.22f, 0.055f, color, 32)

    fun wheel(): Model {
        val key = "wheel"
        val cached = cache[key]
        if (cached != null) return cached
        val mb = ModelBuilder()
        mb.begin()
        val seg = 360f / 37f
        for (i in 0 until 37) {
            val n = Roulette.ORDER[i]
            val color = when {
                n == 0 -> Color(0.12f, 0.63f, 0.35f, 1f)
                n in Roulette.REDS -> Color(0.84f, 0.20f, 0.20f, 1f)
                else -> Color(0.10f, 0.11f, 0.14f, 1f)
            }
            val node = mb.node()
            node.id = "s" + i
            val a = MathUtils.degreesToRadians * (i * seg + seg / 2f)
            node.translation.set(MathUtils.cos(a) * 0.8f, 0.02f, MathUtils.sin(a) * 0.8f)
            node.rotation.setFromAxisRad(Vector3.Y, -a)
            val part = mb.part("p" + i, GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(color)))
            BoxShapeBuilder.build(part, 0.15f, 0.07f, 0.42f)
        }
        for (i in 0 until 37) {
            val node = mb.node()
            node.id = "fret" + i
            val a = MathUtils.degreesToRadians * (i * seg)
            node.translation.set(MathUtils.cos(a) * 0.8f, 0.05f, MathUtils.sin(a) * 0.8f)
            node.rotation.setFromAxisRad(Vector3.Y, -a)
            val part = mb.part("fr" + i, GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(Color(0.85f, 0.70f, 0.28f, 1f))))
            BoxShapeBuilder.build(part, 0.035f, 0.1f, 0.44f)
        }
        val rimNode = mb.node()
        rimNode.id = "rim"
        val rimPart = mb.part("rim", GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(Color(0.55f, 0.42f, 0.12f, 1f))))
        CylinderShapeBuilder.build(rimPart, 2.35f, 0.10f, 2.35f, 48)
        val diskNode = mb.node()
        diskNode.id = "disk"
        val diskPart = mb.part("disk", GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(Color(0.16f, 0.13f, 0.07f, 1f))))
        CylinderShapeBuilder.build(diskPart, 2.15f, 0.06f, 2.15f, 48)
        val hubNode = mb.node()
        hubNode.id = "hub"
        val hubPart = mb.part("hub", GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(Color(0.75f, 0.60f, 0.20f, 1f))))
        CylinderShapeBuilder.build(hubPart, 0.42f, 0.16f, 0.42f, 32)
        for (k in 0 until 8) {
            val node = mb.node()
            node.id = "spoke" + k
            val a = MathUtils.degreesToRadians * (k * 45f)
            node.translation.set(MathUtils.cos(a) * 0.42f, 0.01f, MathUtils.sin(a) * 0.42f)
            node.rotation.setFromAxisRad(Vector3.Y, -a)
            val part = mb.part("sp" + k, GL20.GL_TRIANGLES, ATTRS, Material(ColorAttribute.createDiffuse(Color(0.85f, 0.70f, 0.28f, 1f))))
            BoxShapeBuilder.build(part, 0.80f, 0.05f, 0.07f)
        }
        val model = mb.end()
        cache[key] = model
        return model
    }
}

abstract class Base3D : com.badlogic.gdx.ApplicationListener {
    lateinit var cam: PerspectiveCamera
    lateinit var batch: ModelBatch
    lateinit var env: Environment
    val instances = ArrayList<ModelInstance>()
    var time = 0f

    override fun create() {
        batch = ModelBatch()
        env = Environment()
        env.set(ColorAttribute.createAmbient(0.5f, 0.5f, 0.58f, 1f))
        env.add(DirectionalLight().set(0.85f, 0.8f, 0.65f, -1f, -2f, -0.8f))
        cam = PerspectiveCamera(55f, GdxWidth().toFloat(), GdxHeight().toFloat())
        cam.near = 0.1f
        cam.far = 100f
        setup()
    }

    abstract fun setup()

    abstract fun step(dt: Float)

    override fun render() {
        val dt = com.badlogic.gdx.Gdx.graphics.deltaTime
        time += dt
        step(dt)
        com.badlogic.gdx.Gdx.gl.glClearColor(0.03f, 0.04f, 0.08f, 1f)
        com.badlogic.gdx.Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
        cam.update()
        batch.begin(cam)
        batch.render(instances, env)
        batch.end()
    }

    override fun resize(w: Int, h: Int) {
        cam.viewportWidth = GdxWidth().toFloat()
        cam.viewportHeight = GdxHeight().toFloat()
        cam.update()
    }

    override fun pause() {}
    override fun resume() {}
    override fun dispose() {
        batch.dispose()
    }
}

fun GdxWidth(): Int = com.badlogic.gdx.Gdx.graphics.width
fun GdxHeight(): Int = com.badlogic.gdx.Gdx.graphics.height

object Overlay {
    fun title(activity: android.app.Activity, text: String): TextView {
        val tv = TextView(activity)
        tv.text = text
        tv.setTextColor(0xFFE8C15A.toInt())
        tv.textSize = 26f
        tv.setTypeface(Typeface.DEFAULT_BOLD)
        tv.gravity = Gravity.CENTER
        return tv
    }

    fun label(activity: android.app.Activity, text: String, size: Float = 18f, color: Int = 0xFFF5F5F5.toInt()): TextView {
        val tv = TextView(activity)
        tv.text = text
        tv.setTextColor(color)
        tv.textSize = size
        tv.gravity = Gravity.CENTER
        return tv
    }

    fun panelBg(activity: android.app.Activity, fill: Int, stroke: Int, strokeAlpha: Int = 0x66): android.graphics.drawable.GradientDrawable {
        val d = android.graphics.drawable.GradientDrawable()
        d.setColor(fill)
        d.cornerRadius = 14f * activity.resources.displayMetrics.density
        if (strokeAlpha > 0) {
            d.setStroke((1.2f * activity.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                (strokeAlpha shl 24) or (stroke and 0xFFFFFF))
        }
        return d
    }

    fun button(activity: android.app.Activity, text: String, action: () -> Unit): Button {
        val b = Button(activity)
        b.text = text
        b.setTextColor(0xFFE8C15A.toInt())
        b.setTypeface(Typeface.DEFAULT_BOLD)
        b.isAllCaps = false
        b.textSize = 10f
        b.setPadding(7, 1, 7, 1)
        b.minimumHeight = 0
        b.minimumWidth = 0
        b.includeFontPadding = false
        b.isClickable = true
        b.background = panelBg(activity, 0xE6182032.toInt(), 0xFFE8C15A.toInt(), 0x55)
        b.setOnClickListener {
            Sfx.play("click", 0.8f)
            action()
        }
        return b
    }

    fun row(activity: android.app.Activity, vararg views: android.view.View): LinearLayout {
        val l = LinearLayout(activity)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER
        for (v in views) {
            l.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(8, 4, 8, 4)
            })
        }
        return l
    }

    fun root(activity: android.app.Activity): LinearLayout {
        val l = LinearLayout(activity)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(16, 12, 16, 16)
        l.gravity = Gravity.CENTER
        return l
    }

    fun show(activity: android.app.Activity, layout: android.view.ViewGroup) {
        activity.addContentView(layout, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT))
    }
}
