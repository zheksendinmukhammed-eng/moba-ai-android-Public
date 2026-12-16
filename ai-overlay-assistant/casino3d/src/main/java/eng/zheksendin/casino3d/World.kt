package eng.zheksendin.casino3d

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.ModelInstance
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.attributes.PointLightsAttribute
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight
import com.badlogic.gdx.graphics.g3d.environment.PointLight
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.CylinderShapeBuilder
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.g3d.utils.DefaultShaderProvider
import com.badlogic.gdx.graphics.g3d.shaders.DefaultShader
import com.badlogic.gdx.graphics.g3d.utils.AnimationController
import com.badlogic.gdx.graphics.VertexAttributes
import com.badlogic.gdx.input.GestureDetector
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.math.collision.BoundingBox
import net.mgsx.gltf.loaders.glb.GLBLoader
import net.mgsx.gltf.scene3d.attributes.PBRColorAttribute
import net.mgsx.gltf.scene3d.attributes.PBRTextureAttribute
import kotlin.random.Random

class Station(val name: String, val play: String, val pos: Vector3, val rotY: Float,
              val viewBack: Float, val viewHeight: Float) {
    val matrix = Matrix4()
    val viewPos = Vector3()
    val viewLook = Vector3()

    fun bake() {
        matrix.idt()
        matrix.translate(pos.x, pos.y, pos.z)
        matrix.rotate(Vector3.Y, rotY)
    }

    fun setView(cx: Float, cy: Float, cz: Float, lx: Float, ly: Float, lz: Float) {
        viewPos.set(cx, cy, cz)
        viewLook.set(lx, ly, lz)
    }
}

class NpcPart(val inst: ModelInstance, val base: Vector3)

class Npc(val parts: ArrayList<NpcPart>, val bobPhase: Float) {
    var animCtrl: AnimationController? = null
    var idleId: String? = null
    var walkId: String? = null
    var target: Vector3? = null
    var waitT: Float = 0f
    var heading: Float = 0f
    var scl: Float = 1f
    var off: Vector3? = null
    var isDealer: Boolean = false
    var curAnim: String = ""
    var baseX: Float = 0f
    var baseZ: Float = 0f
}

class CardAnim(val inst: ModelInstance, var from: Vector3, var to: Vector3, var t: Float, val dur: Float, var hold: Boolean = true)

class Particle(val inst: ModelInstance, val vel: Vector3, var life: Float, var total: Float)

class World : ApplicationAdapter() {

    var onNear: ((String?, String?) -> Unit)? = null
    var onMsg: ((String, Int) -> Unit)? = null
    var onState: (() -> Unit)? = null

    private lateinit var cam: PerspectiveCamera
    private lateinit var batch: ModelBatch
    private lateinit var env: Environment

    private val statics = ArrayList<ModelInstance>()
    private val cards = ArrayList<ModelInstance>()
    private val cardAnims = ArrayList<CardAnim>()
    private val npcs = ArrayList<Npc>()

    val stations = ArrayList<Station>()
    private var nearStation: Station? = null

    // camera / walk
    private val walkPos = Vector3(0f, 0f, 9.5f)
    private var yaw = 180f
    private var pitch = 0f
    private var state = 0 // 0 walk, 1 toTable, 2 play, 3 fromTable
    private var transT = 0f
    private var playStation: Station? = null
    private val camFrom = Vector3()
    private val lookFrom = Vector3()
    private val camTo = Vector3()
    private val lookTo = Vector3()
    private val lookCur = Vector3(0f, 1.5f, 0f)

    // joystick
    private var movePointer = -1
    private var lookPointer = -1
    private val moveOrigin = Vector2()
    private val moveVec = Vector2()

    // roulette
    private lateinit var wheel: ModelInstance
    private lateinit var ball: ModelInstance
    private var wheelAngle = 0f
    private var spinT = -1f
    private var pocketIndex = 0
    private var resultNum = 0

    // blackjack
    private val bjDeck = Deck(6)
    private val bjPlayer = ArrayList<Card>()
    private val bjDealer = ArrayList<Card>()
    private var bjBet = 0L
    private var bjPhase = 0
    private var bjTimer = 0f
    private var bjAi = false
    var bjMsg = ""
    var bjWin = 0L

    // poker
    private val pkDeck = Deck(1)
    private val pkPlayer = ArrayList<Card>()
    private val pkBots = arrayOf(ArrayList<Card>(), ArrayList<Card>(), ArrayList<Card>())
    private var pkPhase = 0
    var pkMsg = ""

    // slots
    private val drumAngles = FloatArray(3)
    private val drumSpeeds = FloatArray(3)
    private val drumStopAt = FloatArray(3)
    private val drumStopped = BooleanArray(3)
    private val drumTarget = IntArray(3)
    private var slotsMachine = 0
    private val idleAngles = FloatArray(9)
    private var slotsSpinning = false
    private var slotsTime = 0f
    private var slotsAuto = false
    private var slotsAutoTimer = 0f
    var slotsMsg = ""
    var slotsBet = 10L

    // crash
    private lateinit var crashScreen: ModelInstance
    private var crashTex: com.badlogic.gdx.graphics.Texture? = null
    private var crashTexTimer = 0f
    private var crashPhase = 0 // 0 idle, 1 run, 2 boom
    private var crashT = 0f
    private var crashAt = 1.0
    private var crashBet = 10L
    private var crashAi = false
    private var crashThreshold = 2.0
    var crashMsg = "НАЖМИ СТАРТ У ЭКРАНА"

    // npc show timers
    private var showT = 0f

    // baccarat
    private val bcDeck = Deck(8)
    private val bcPlayer = ArrayList<Card>()
    private val bcBanker = ArrayList<Card>()
    private var bcBet = 25L
    private var bcBetType = "banker"
    private var bcPhase = 0
    private var bcAi = false
    private var bcAutoTimer = 0f
    var bcMsg = "СТАВЬ И ЖМИ РАЗДАТЬ"

    // video poker
    private val vpDeck = Deck(1)
    private val vpHand = ArrayList<Card>()
    private var vpPhase = 0
    private var vpBet = 10L
    private var vpAuto = false
    private var vpAutoTimer = 0f
    private lateinit var vpScreen: ModelInstance
    private var vpTex: com.badlogic.gdx.graphics.Texture? = null
    var vpMsg = "СТАВКА 10 — РАЗДАТЬ"

    // effects
    private val particles = ArrayList<Particle>()
    private val particlePool = ArrayList<Particle>()
    private var winLight: PointLight? = null
    private var winT = 0f
    private var shakeT = 0f

    private val tmp = Matrix4()
    private val tmp2 = Matrix4()

    private val buildQueue = ArrayDeque<() -> Unit>()
    var loading = true
        private set

    override fun create() {
        try {
            createInner()
        } catch (t: Throwable) {
            glbError = "СТАРТ: " + t.javaClass.simpleName + ": " + (t.message ?: "").take(70)
            addLog("СТАРТ: " + t.javaClass.name + ": " + (t.message ?: ""))
        }
    }

    private fun createInner() {
        val shCfg = DefaultShader.Config()
        shCfg.numBones = 64
        batch = ModelBatch(DefaultShaderProvider(shCfg))
        env = Environment()
        env.set(ColorAttribute.createAmbient(0.55f, 0.53f, 0.58f, 1f))
        env.add(DirectionalLight().set(0.55f, 0.52f, 0.45f, -0.5f, -2f, -0.4f))
        val p1 = PointLight()
        p1.set(1f, 0.85f, 0.55f, 0f, 4.6f, 0f, 22f)
        env.add(p1)
        val wl = PointLight()
        wl.set(1f, 0.85f, 0.45f, 0f, -10f, 0f, 0f)
        env.add(wl)
        winLight = wl
        cam = PerspectiveCamera(60f, Gdx.graphics.width.toFloat(), Gdx.graphics.height.toFloat())
        cam.near = 0.08f
        cam.far = 120f

        buildHall()

        val q = buildQueue
        q.add { buildRoulette() }
        q.add { buildBlackjack() }
        q.add { buildPoker() }
        q.add { buildSlots() }
        q.add { buildCrash() }
        q.add { buildBaccarat() }
        q.add { buildVideoPoker() }
        q.add { buildDecorBar() }
        q.add { buildDecorLounge() }
        q.add { buildDecorEast() }
        q.add { buildDecorRound() }
        q.add { buildDecorPlants() }
        q.add { buildDecorRich() }

        try { Gdx.graphics.setForegroundFPS(30) } catch (t: Throwable) {}

        try { Sfx.init(Gdx.app as android.content.Context) } catch (t: Throwable) {}

        Gdx.input.inputProcessor = object : com.badlogic.gdx.InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (state == 2) {
                    tapAction(screenX, screenY)
                    return true
                }
                if (state != 0) return false
                if (screenX < Gdx.graphics.width / 2) {
                    if (movePointer == -1) {
                        movePointer = pointer
                        moveOrigin.set(screenX.toFloat(), screenY.toFloat())
                        moveVec.set(0f, 0f)
                    }
                } else if (lookPointer == -1) {
                    lookPointer = pointer
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if (pointer == movePointer) {
                    val dx = screenX - moveOrigin.x
                    val dy = screenY - moveOrigin.y
                    moveVec.set(dx, dy)
                    if (moveVec.len() > 160f) moveVec.nor().scl(160f)
                } else if (pointer == lookPointer) {
                    yaw -= Gdx.input.getDeltaX(pointer) * 0.22f
                    pitch -= Gdx.input.getDeltaY(pointer) * 0.18f
                    pitch = MathUtils.clamp(pitch, -55f, 55f)
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == movePointer) {
                    movePointer = -1
                    moveVec.set(0f, 0f)
                }
                if (pointer == lookPointer) lookPointer = -1
                return true
            }
        }
    }

    private fun bakeViews() {
        for (st in stations) {
            when (st.play) {
                "roulette" -> st.setView(0f, 1.8f, 0.9f, 0f, 0.85f, -3.4f)
                "blackjack" -> st.setView(0f, 1.7f, 6.3f, 0f, 0.95f, 4.4f)
                "poker" -> st.setView(-6.5f, 1.7f, 2.1f, -6.5f, 0.95f, 0.4f)
                "crash" -> st.setView(0f, 1.6f, -8.6f, 0f, 1.7f, -11.9f)
                "baccarat" -> st.setView(-7.5f, 1.7f, -5.9f, -7.5f, 0.95f, -7.7f)
                "slots" -> st.setView(4.6f, 1.5f, st.pos.z, 6.45f, 1.2f, st.pos.z)
                "videopoker" -> st.setView(4.6f, 1.5f, 6f, 6.55f, 1.4f, 6f)
            }
        }
    }

    private fun addStatic(inst: ModelInstance) {
        statics.add(inst)
    }

    private fun buildHall() {
        addStatic(ModelInstance(Mesh3D.boxTex(24f, 0.3f, 24f, Tex3D.carpetTexture())))
        val n = ModelInstance(Mesh3D.boxTex(24f, 5f, 0.4f, Tex3D.wallTexture())); n.transform.setToTranslation(0f, 2.5f, -12.2f); addStatic(n)
        val s = ModelInstance(Mesh3D.boxTex(24f, 5f, 0.4f, Tex3D.wallTexture())); s.transform.setToTranslation(0f, 2.5f, 12.2f); addStatic(s)
        val w = ModelInstance(Mesh3D.boxTex(0.4f, 5f, 24f, Tex3D.wallTexture())); w.transform.setToTranslation(-12.2f, 2.5f, 0f); addStatic(w)
        val e = ModelInstance(Mesh3D.boxTex(0.4f, 5f, 24f, Tex3D.wallTexture())); e.transform.setToTranslation(12.2f, 2.5f, 0f); addStatic(e)
        val base = Color(0.55f, 0.42f, 0.12f, 1f)
        val bn = ModelInstance(Mesh3D.box(24f, 0.3f, 0.1f, base)); bn.transform.setToTranslation(0f, 0.15f, -11.95f); addStatic(bn)
        val bs = ModelInstance(Mesh3D.box(24f, 0.3f, 0.1f, base)); bs.transform.setToTranslation(0f, 0.15f, 11.95f); addStatic(bs)
        val bw = ModelInstance(Mesh3D.box(0.1f, 0.3f, 24f, base)); bw.transform.setToTranslation(-11.95f, 0.15f, 0f); addStatic(bw)
        val be = ModelInstance(Mesh3D.box(0.1f, 0.3f, 24f, base)); be.transform.setToTranslation(11.95f, 0.15f, 0f); addStatic(be)
        for (cx in intArrayOf(-8, 8)) {
            for (cz in intArrayOf(-8, 8)) {
                val col = ModelInstance(Mesh3D.cylinderTex(0.45f, 5f, Tex3D.woodTexture(), 20))
                col.transform.setToTranslation(cx.toFloat(), 2.5f, cz.toFloat())
                addStatic(col)
                val lamp = ModelInstance(Mesh3D.glowSphere(0.35f, Color(1f, 0.88f, 0.55f, 1f)))
                lamp.transform.setToTranslation(cx.toFloat(), 4.7f, cz.toFloat())
                addStatic(lamp)
            }
        }
        val ring = ModelInstance(Mesh3D.cylinder(1.5f, 0.1f, Color(0.55f, 0.42f, 0.12f, 1f), 32))
        ring.transform.setToTranslation(0f, 4.35f, 0f)
        addStatic(ring)
        for (k in 0 until 8) {
            val a = MathUtils.degreesToRadians * (k * 45f)
            val bulb = ModelInstance(Mesh3D.glowSphere(0.16f, Color(1f, 0.92f, 0.6f, 1f)))
            bulb.transform.setToTranslation(MathUtils.cos(a) * 1.35f, 4.5f, MathUtils.sin(a) * 1.35f)
            addStatic(bulb)
        }
        val rug = ModelInstance(Mesh3D.cylinder(3.2f, 0.05f, Color(0.55f, 0.42f, 0.12f, 1f), 48))
        rug.transform.setToTranslation(0f, 0.18f, -5f)
        addStatic(rug)
    }

    private fun buildDecorBar() {
        placeGlb("tableCrossCloth", 10.2f, 7.5f, 0.92f, 90f)
        placeGlb("cocktail", 10.2f, 8.0f, 0.17f, 0f, 0.93f)
        placeGlb("wine-red", 10.0f, 7.2f, 0.21f, 30f, 0.93f)
        placeGlb("wine-white", 10.4f, 6.9f, 0.21f, -20f, 0.93f)
        placeGlb("soda-glass", 10.5f, 7.7f, 0.14f, 0f, 0.93f)
        placeGlb("donut-sprinkles", 10.2f, 6.6f, 0.10f, 0f, 0.93f)
        placeGlb("cup-coffee", 10.4f, 8.2f, 0.11f, 0f, 0.93f)
        placeGlb("loungeChair", 9.1f, 6.4f, 0.95f, -90f)
        placeGlb("loungeChair", 9.1f, 8.7f, 0.95f, -90f)
        placeGlb("lampRoundFloor", 11.0f, 10.3f, 1.6f, 0f)
        placeGlb("coatRackStanding", 11.0f, 4.2f, 1.7f, 0f)
        collider(10.2f, 7.5f, 0.9f)
        collider(9.1f, 6.4f, 0.4f)
        collider(9.1f, 8.7f, 0.4f)
        collider(11.0f, 10.3f, 0.3f)
        collider(11.0f, 4.2f, 0.2f)
        makeNpc(9.4f, 6.8f, 90f, Color(0.2f, 0.3f, 0.2f, 1f))
    }

    private fun buildDecorLounge() {
        placeGlb("rugRound", -10.0f, 8.5f, 2.4f, 0f)
        placeGlb("loungeSofa", -11.1f, 8.5f, 1.0f, 90f)
        placeGlb("tableCoffee", -9.6f, 8.5f, 0.45f, 0f)
        placeGlb("books", -9.6f, 8.5f, 0.12f, 20f, 0.47f)
        placeGlb("pillow", -11.1f, 7.8f, 0.35f, 80f, 0.42f)
        placeGlb("lampSquareFloor", -11.1f, 10.4f, 1.5f, 0f)
        placeGlb("speaker", -11.1f, 6.6f, 0.8f, 90f)
        placeGlb("bookcaseOpen", -11.1f, 4.6f, 1.9f, 90f)
        collider(-11.1f, 8.5f, 1.0f)
        collider(-9.6f, 8.5f, 0.5f)
        collider(-11.1f, 10.4f, 0.3f)
        collider(-11.1f, 6.6f, 0.4f)
        collider(-11.1f, 4.6f, 0.4f)
        makeNpc(-10.0f, 6.9f, 180f, Color(0.15f, 0.25f, 0.5f, 1f))
    }

    private fun buildDecorEast() {
        placeGlb("loungeSofa", 11.1f, -8.5f, 1.0f, -90f)
        placeGlb("tableCoffee", 9.6f, -8.5f, 0.45f, 0f)
        placeGlb("lampRoundFloor", 11.1f, -10.4f, 1.6f, 0f)
        collider(11.1f, -8.5f, 1.0f)
        collider(9.6f, -8.5f, 0.5f)
        collider(11.1f, -10.4f, 0.3f)
    }

    private fun buildDecorRound() {
        placeGlb("tableRound", -10.2f, -9.8f, 0.9f, 0f)
        placeGlb("chairRounded", -10.2f, -8.6f, 0.95f, 180f)
        placeGlb("chairRounded", -9.0f, -9.8f, 0.95f, 90f)
        placeGlb("plantSmall1", -10.2f, -9.8f, 0.35f, 0f, 0.92f)
        collider(-10.2f, -9.8f, 0.7f)
        collider(-10.2f, -8.6f, 0.3f)
        collider(-9.0f, -9.8f, 0.3f)
    }

    private fun buildDecorPlants() {
        placeGlb("pottedPlant", 7.4f, 7.4f, 1.2f, 0f)
        placeGlb("pottedPlant", -7.4f, 7.4f, 1.2f, 0f)
        placeGlb("pottedPlant", 7.4f, -7.4f, 1.2f, 0f)
        placeGlb("pottedPlant", -7.4f, -7.4f, 1.2f, 0f)
        collider(7.4f, 7.4f, 0.3f)
        collider(-7.4f, 7.4f, 0.3f)
        collider(7.4f, -7.4f, 0.3f)
        collider(-7.4f, -7.4f, 0.3f)
    }

    private fun neonSign(text: String, x: Float, y: Float, z: Float, color: Int) {
        val tex = Tex3D.textTextureDyn(text, 512, 128, 78f, color, 0xFF12060A.toInt())
        val sign = ModelInstance(Mesh3D.boxTex(2.4f, 0.6f, 0.08f, tex))
        sign.transform.setToTranslation(x, y, z)
        addStatic(sign)
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val glow = ModelInstance(Mesh3D.glowBox(2.5f, 0.7f, 0.05f, Color(r, g, b, 1f)))
        glow.transform.setToTranslation(x, y, z + 0.05f)
        addStatic(glow)
    }

    private fun painting(x: Float, z: Float, rotY: Float, glyph: String) {
        val frame = ModelInstance(Mesh3D.box(1.7f, 1.2f, 0.08f, Color(0.45f, 0.32f, 0.10f, 1f)))
        frame.transform.idt()
        frame.transform.translate(x, 2.6f, z)
        frame.transform.rotate(Vector3.Y, rotY)
        addStatic(frame)
        val tex = Tex3D.textTextureDyn(glyph, 256, 192, 120f, 0xFFE8C15A.toInt(), 0xFF1A0E14.toInt())
        val canvas = ModelInstance(Mesh3D.boxTex(1.45f, 0.95f, 0.03f, tex))
        canvas.transform.idt()
        canvas.transform.translate(x, 2.6f, z)
        canvas.transform.rotate(Vector3.Y, rotY)
        canvas.transform.translate(0f, 0f, 0.03f)
        addStatic(canvas)
    }

    private fun buildDecorRich() {
        placeGlb("counter", 11.1f, 7.5f, 1.05f, -90f)
        placeGlb("bookcaseOpen", 11.6f, 9.6f, 1.9f, -90f)
        placeGlb("bookcaseOpen", 11.6f, 5.4f, 1.9f, -90f)
        placeGlb("books", 11.55f, 9.6f, 0.3f, -90f, 0.62f)
        placeGlb("speaker", 11.3f, 10.9f, 1.15f, -45f)
        placeGlb("speaker", -11.3f, 10.9f, 1.15f, 45f)
        placeGlb("coatRackStanding", -11.4f, 2.6f, 1.75f, 90f)
        placeGlb("plantSmall1", -9.6f, 8.5f, 0.34f, 0f, 0.5f)
        placeGlb("books", -9.6f, 8.9f, 0.22f, 20f, 0.5f)
        placeGlb("stoolBar", 10.1f, 6.4f, 0.78f, -90f)
        placeGlb("stoolBar", 10.1f, 7.5f, 0.78f, -90f)
        placeGlb("stoolBar", 10.1f, 8.6f, 0.78f, -90f)
        placeGlb("sideboard", -11.4f, -3.0f, 0.95f, 90f)
        placeGlb("bottle", -11.4f, -3.0f, 0.26f, 0f, 0.98f)
        placeGlb("bowl", -11.4f, -3.4f, 0.18f, 0f, 0.98f)
        placeGlb("lampTable", 11.4f, -4.5f, 0.6f, 0f)
        placeGlb("candle", -9.6f, 8.1f, 0.2f, 0f, 0.5f)
        collider(11.1f, 7.5f, 0.7f)
        collider(11.6f, 9.6f, 0.4f)
        collider(11.6f, 5.4f, 0.4f)
        collider(11.3f, 10.9f, 0.4f)
        collider(-11.3f, 10.9f, 0.4f)
        collider(-11.4f, 2.6f, 0.3f)
        collider(-11.4f, -3.0f, 0.5f)
        collider(11.4f, -4.5f, 0.3f)
        collider(10.1f, 6.4f, 0.3f)
        collider(10.1f, 8.6f, 0.3f)

        val gold = Color(0.75f, 0.58f, 0.16f, 1f)
        for (px in floatArrayOf(-2.6f, 2.6f)) {
            val post = ModelInstance(Mesh3D.cylinder(0.06f, 0.95f, gold, 14))
            post.transform.setToTranslation(px, 0.475f, 11.3f)
            addStatic(post)
            val ball = ModelInstance(Mesh3D.glowSphere(0.1f, Color(1f, 0.85f, 0.4f, 1f)))
            ball.transform.setToTranslation(px, 0.98f, 11.3f)
            addStatic(ball)
            collider(px, 11.3f, 0.25f)
        }
        val rope = ModelInstance(Mesh3D.box(5.2f, 0.07f, 0.07f, Color(0.55f, 0.08f, 0.12f, 1f)))
        rope.transform.setToTranslation(0f, 0.85f, 11.3f)
        addStatic(rope)

        painting(-4.2f, -11.9f, 0f, "♠ ♥")
        painting(4.2f, -11.9f, 0f, "♦ ♣")
        painting(-11.9f, 4.5f, 90f, "7 7 7")
        painting(11.9f, -8.5f, -90f, "$ ¤")

        neonSign("РУЛЕТКА", 0f, 3.4f, -7.6f, 0xFFFFD54F.toInt())
        neonSign("БЛЭКДЖЕК", 0f, 3.4f, 6.9f, 0xFF7CFFB2.toInt())
        neonSign("ПОКЕР", -6.5f, 3.3f, -2.3f, 0xFFFF8A80.toInt())

        makeNpc(-4.0f, -10.2f, 20f, Color(0.5f, 0.35f, 0.1f, 1f))
        makeNpc(3.2f, 9.2f, 160f, Color(0.4f, 0.1f, 0.4f, 1f))
        makeNpc(-3.0f, 2.0f, -30f, Color(0.1f, 0.4f, 0.35f, 1f))
    }

    private val skins = arrayOf(
        Color(0.90f, 0.72f, 0.58f, 1f),
        Color(0.78f, 0.58f, 0.42f, 1f),
        Color(0.58f, 0.41f, 0.27f, 1f),
        Color(0.42f, 0.29f, 0.19f, 1f)
    )
    private val hairs = arrayOf(
        Color(0.12f, 0.08f, 0.05f, 1f),
        Color(0.35f, 0.22f, 0.10f, 1f),
        Color(0.78f, 0.68f, 0.32f, 1f),
        Color(0.45f, 0.45f, 0.48f, 1f),
        Color(0.55f, 0.30f, 0.12f, 1f)
    )

    private fun part(parts: ArrayList<NpcPart>, x: Float, z: Float, rotY: Float,
                     lx: Float, ly: Float, lz: Float, model: Model): ModelInstance {
        val off = Vector3(lx, ly, lz).rot(Matrix4().rotate(Vector3.Y, rotY))
        val inst = ModelInstance(model)
        inst.transform.setToTranslation(x + off.x, off.y, z + off.z)
        inst.transform.rotate(Vector3.Y, rotY)
        parts.add(NpcPart(inst, Vector3(x + off.x, off.y, z + off.z)))
        return inst
    }

    private val glbCache = HashMap<String, Model?>()
    var glbError: String? = null

    val logLines = ArrayDeque<String>()
    fun addLog(s: String) {
        logLines.addLast(s)
        while (logLines.size > 150) logLines.removeFirst()
    }

    fun modelsStatus(): String {
        var ok = 0
        for (v in glbCache.values) if (v != null) ok++
        return if (glbError == null && ok > 0) "3D-МОДЕЛИ: OK ($ok)" else "3D-МОДЕЛИ: ОШИБКА " + (glbError ?: "нет файлов")
    }

    private fun glb(name: String): Model? {
        if (glbCache.containsKey(name)) return glbCache[name]
        if (!Gdx.files.internal("models/" + name + ".glb").exists()) {
            addLog("GLB $name: нет файла (пропущено)")
            glbCache[name] = null
            return null
        }
        val m: Model? = try {
            val asset = GLBLoader().load(Gdx.files.internal("models/" + name + ".glb"))
            val model = asset.scene.model
            for (mat in model.materials) {
                val tex = mat.get(PBRTextureAttribute.BaseColorTexture)
                if (tex != null) {
                    mat.set(TextureAttribute.createDiffuse((tex as TextureAttribute).textureDescription.texture))
                } else {
                    val col = mat.get(PBRColorAttribute.BaseColorFactor)
                    if (col != null) mat.set(ColorAttribute.createDiffuse(Color((col as ColorAttribute).color)))
                }
            }
            model
        } catch (t: Throwable) {
            glbError = t.javaClass.simpleName + ": " + (t.message ?: "").take(90)
            addLog("GLB $name ОШИБКА: " + t.javaClass.name + ": " + (t.message ?: ""))
            null
        }
        glbCache[name] = m
        return m
    }

    private fun placeGlb(name: String, x: Float, z: Float, targetH: Float, rotY: Float, y0: Float = 0f): ModelInstance? {
        val m = glb(name) ?: return null
        return try {
            val inst = ModelInstance(m)
            val bb = inst.calculateBoundingBox(BoundingBox())
            val h = bb.height
            if (h <= 0.0001f) return null
            val s = targetH / h
            inst.transform.idt()
            inst.transform.translate(x, y0, z)
            inst.transform.rotate(Vector3.Y, rotY)
            inst.transform.scale(s, s, s)
            inst.transform.translate(-(bb.min.x + bb.max.x) / 2f, -bb.min.y, -(bb.min.z + bb.max.z) / 2f)
            addStatic(inst)
            inst
        } catch (t: Throwable) {
            null
        }
    }

    private val people = arrayOf(
        "character-a", "character-b", "character-c", "character-d", "character-e",
        "character-f", "character-g", "character-h", "character-i", "character-j",
        "character-k", "character-l", "character-m", "character-n", "character-o",
        "character-p", "character-q", "character-r"
    )

    private val decorColliders = ArrayList<Vector3>()

    private fun collider(x: Float, z: Float, r: Float) {
        decorColliders.add(Vector3(x, z, r))
    }

    private val suitColors = arrayOf(
        Color(1f, 1f, 1f, 1f),
        Color(0.55f, 0.68f, 1f, 1f)
    )

    private fun human(tintIdx: Int): Model? {
        val name = "soldier" + tintIdx
        if (glbCache.containsKey(name)) return glbCache[name]
        var m: Model? = null
        try {
            val asset = GLBLoader().load(Gdx.files.internal("models/Soldier.glb"))
            val model = asset.scene.model
            val c = suitColors[tintIdx]
            for (mat in model.materials) {
                val tex = mat.get(PBRTextureAttribute.BaseColorTexture)
                if (tex != null) {
                    mat.set(TextureAttribute.createDiffuse((tex as TextureAttribute).textureDescription.texture))
                } else {
                    val col = mat.get(PBRColorAttribute.BaseColorFactor)
                    if (col != null) mat.set(ColorAttribute.createDiffuse(Color((col as ColorAttribute).color)))
                }
                mat.set(ColorAttribute.createDiffuse(c))
            }
            m = model
        } catch (t: Throwable) {
            glbError = t.javaClass.simpleName + ": " + (t.message ?: "").take(90)
            addLog("SOLDIER $tintIdx ОШИБКА: " + t.javaClass.name + ": " + (t.message ?: ""))
        }
        glbCache[name] = m
        return m
    }

    private fun findAnim(inst: ModelInstance, key: String): String? {
        for (a in inst.animations) if (a.id.lowercase().contains(key)) return a.id
        return null
    }

    private fun playNpcAnim(n: Npc, id: String?) {
        val c = n.animCtrl ?: return
        if (id == null || n.curAnim == id) return
        try {
            c.setAnimation(id, -1, 1f, null)
            n.curAnim = id
        } catch (t: Throwable) {}
    }

    private fun applyHumanTransform(inst: ModelInstance, x: Float, z: Float, heading: Float, s: Float, off: Vector3) {
        inst.transform.idt()
        inst.transform.translate(x, 0f, z)
        inst.transform.rotate(Vector3.Y, heading + 180f)
        inst.transform.scale(s, s, s)
        inst.transform.translate(-off.x, -off.y, -off.z)
    }

    private fun npcBlocked(x: Float, z: Float): Boolean {
        for (st in stations) {
            val dx = x - st.pos.x
            val dz = z - st.pos.z
            if (dx * dx + dz * dz < 2.4f * 2.4f) return true
        }
        for (c in decorColliders) {
            val dx = x - c.x
            val dz = z - c.y
            if (dx * dx + dz * dz < (c.z + 0.3f) * (c.z + 0.3f)) return true
        }
        return false
    }

    private fun pickWanderPoint(n: Npc): Vector3? {
        for (k in 0 until 14) {
            val x = (Random.nextFloat() - 0.5f) * 21f
            val z = (Random.nextFloat() - 0.5f) * 21f
            if (npcBlocked(x, z)) continue
            var bad = false
            for (o in npcs) {
                if (o !== n && o.off != null) {
                    val dx = x - o.baseX
                    val dz = z - o.baseZ
                    if (dx * dx + dz * dz < 1.2f) { bad = true; break }
                }
            }
            if (!bad) return Vector3(x, 0f, z)
        }
        return null
    }

    private fun makeNpc(x: Float, z: Float, rotY: Float, suit: Color, dealer: Boolean = false) {
        val m = human(Random.nextInt(suitColors.size))
        if (m != null) {
            try {
                val inst = ModelInstance(m)
                val bb = inst.calculateBoundingBox(BoundingBox())
                if (bb.height > 0.0001f) {
                    val s = 1.7f / bb.height
                    val npc = Npc(ArrayList(), Random.nextFloat() * 6.28f)
                    npc.scl = s
                    npc.off = Vector3((bb.min.x + bb.max.x) / 2f, bb.min.y, (bb.min.z + bb.max.z) / 2f)
                    npc.heading = rotY
                    npc.isDealer = dealer
                    npc.baseX = x
                    npc.baseZ = z
                    npc.parts.add(NpcPart(inst, Vector3(x, 0f, z)))
                    applyHumanTransform(inst, x, z, rotY, s, npc.off!!)
                    try {
                        if (inst.animations.size > 0) {
                            npc.animCtrl = AnimationController(inst)
                            npc.idleId = findAnim(inst, "idle") ?: inst.animations.first().id
                            npc.walkId = findAnim(inst, "walk")
                            playNpcAnim(npc, npc.idleId)
                        }
                    } catch (t: Throwable) {}
                    npcs.add(npc)
                    return
                }
            } catch (t: Throwable) {}
        }
        val inst = placeGlb(people[Random.nextInt(people.size)], x, z, 1.55f, rotY)
        if (inst != null) {
            addLog("NPC fallback blocky @ $x,$z")
            val parts = ArrayList<NpcPart>()
            parts.add(NpcPart(inst, Vector3(x, 0f, z)))
            npcs.add(Npc(parts, Random.nextFloat() * 6.28f))
        } else {
            addLog("NPC fallback процедурный @ $x,$z")
            makeNpcFallback(x, z, rotY, suit, dealer)
        }
    }
    private fun makeNpcFallback(x: Float, z: Float, rotY: Float, suit: Color, dealer: Boolean) {
        val parts = ArrayList<NpcPart>()
        val skin = skins[Random.nextInt(skins.size)]
        val hair = hairs[Random.nextInt(hairs.size)]
        val female = !dealer && Random.nextInt(100) < 35
        val pants = Color(0.13f, 0.14f, 0.20f, 1f)
        val shoe = Color(0.07f, 0.06f, 0.08f, 1f)
        if (dealer) {
            part(parts, x, z, rotY, 0f, 0.95f, 0f, Mesh3D.cylinder(0.21f, 0.58f, suit, 16))
            part(parts, x, z, rotY, 0f, 1.13f, 0.17f, Mesh3D.box(0.11f, 0.05f, 0.03f, Color(0.78f, 0.10f, 0.14f, 1f)))
            part(parts, x, z, rotY, -0.10f, 0.34f, 0f, Mesh3D.cylinder(0.07f, 0.62f, pants, 12))
            part(parts, x, z, rotY, 0.10f, 0.34f, 0f, Mesh3D.cylinder(0.07f, 0.62f, pants, 12))
            part(parts, x, z, rotY, -0.10f, 0.03f, 0.06f, Mesh3D.box(0.10f, 0.06f, 0.20f, shoe))
            part(parts, x, z, rotY, 0.10f, 0.03f, 0.06f, Mesh3D.box(0.10f, 0.06f, 0.20f, shoe))
            val la = part(parts, x, z, rotY, -0.24f, 0.86f, 0.06f, Mesh3D.cylinder(0.05f, 0.42f, suit, 10))
            la.transform.rotate(Vector3.X, 28f)
            val ra = part(parts, x, z, rotY, 0.24f, 0.86f, 0.06f, Mesh3D.cylinder(0.05f, 0.42f, suit, 10))
            ra.transform.rotate(Vector3.X, 28f)
            part(parts, x, z, rotY, -0.26f, 0.70f, 0.24f, Mesh3D.sphere(0.055f, skin))
            part(parts, x, z, rotY, 0.26f, 0.70f, 0.24f, Mesh3D.sphere(0.055f, skin))
            part(parts, x, z, rotY, 0f, 1.20f, 0f, Mesh3D.cylinder(0.06f, 0.08f, skin, 10))
            part(parts, x, z, rotY, 0f, 1.33f, 0f, Mesh3D.sphere(0.145f, skin))
            val hr = part(parts, x, z, rotY, 0f, 1.365f, -0.02f, Mesh3D.sphere(0.15f, hair))
            hr.transform.scale(1f, 0.7f, 1f)
        } else {
            part(parts, x, z, rotY, 0f, 0.275f, 0f, Mesh3D.cylinder(0.26f, 0.55f, Color(0.20f, 0.16f, 0.10f, 1f), 16))
            part(parts, x, z, rotY, 0f, 0.57f, 0f, Mesh3D.cylinder(0.26f, 0.05f, Color(0.30f, 0.24f, 0.15f, 1f), 16))
            part(parts, x, z, rotY, -0.09f, 0.175f, 0.24f, Mesh3D.box(0.09f, 0.35f, 0.09f, pants))
            part(parts, x, z, rotY, 0.09f, 0.175f, 0.24f, Mesh3D.box(0.09f, 0.35f, 0.09f, pants))
            part(parts, x, z, rotY, -0.09f, 0.60f, 0.17f, Mesh3D.box(0.13f, 0.11f, 0.36f, pants))
            part(parts, x, z, rotY, 0.09f, 0.60f, 0.17f, Mesh3D.box(0.13f, 0.11f, 0.36f, pants))
            part(parts, x, z, rotY, -0.09f, 0.03f, 0.34f, Mesh3D.box(0.09f, 0.06f, 0.16f, shoe))
            part(parts, x, z, rotY, 0.09f, 0.03f, 0.34f, Mesh3D.box(0.09f, 0.06f, 0.16f, shoe))
            if (female) {
                part(parts, x, z, rotY, 0f, 0.84f, 0f, Mesh3D.cylinder(0.17f, 0.50f, suit, 16))
                part(parts, x, z, rotY, 0f, 0.50f, 0f, Mesh3D.cylinder(0.27f, 0.36f, suit, 16))
            } else {
                part(parts, x, z, rotY, 0f, 0.90f, 0f, Mesh3D.cylinder(0.20f, 0.50f, suit, 16))
            }
            val la = part(parts, x, z, rotY, -0.22f, 0.86f, 0.05f, Mesh3D.cylinder(0.048f, 0.40f, suit, 10))
            la.transform.rotate(Vector3.X, 32f)
            val ra = part(parts, x, z, rotY, 0.22f, 0.86f, 0.05f, Mesh3D.cylinder(0.048f, 0.40f, suit, 10))
            ra.transform.rotate(Vector3.X, 32f)
            part(parts, x, z, rotY, -0.24f, 0.73f, 0.22f, Mesh3D.sphere(0.05f, skin))
            part(parts, x, z, rotY, 0.24f, 0.73f, 0.22f, Mesh3D.sphere(0.05f, skin))
            part(parts, x, z, rotY, 0f, 1.16f, 0f, Mesh3D.cylinder(0.055f, 0.08f, skin, 10))
            part(parts, x, z, rotY, 0f, 1.30f, 0f, Mesh3D.sphere(0.14f, skin))
            val hr = part(parts, x, z, rotY, 0f, 1.335f, -0.02f, Mesh3D.sphere(0.145f, hair))
            hr.transform.scale(1f, 0.72f, 1f)
            if (female) {
                part(parts, x, z, rotY, 0f, 1.16f, -0.09f, Mesh3D.box(0.19f, 0.30f, 0.09f, hair))
            }
        }
        npcs.add(Npc(parts, Random.nextFloat() * 6.28f))
    }

    private fun buildRoulette() {
        val st = Station("РУЛЕТКА", "roulette", Vector3(0f, 0f, -5f), 0f, 3.6f, 2.6f)
        stations.add(st)
        val ped = ModelInstance(Mesh3D.cylinder(1.15f, 0.95f, Color(0.24f, 0.17f, 0.08f, 1f), 32))
        ped.transform.setToTranslation(0f, 0.475f, -5f)
        addStatic(ped)
        wheel = ModelInstance(Mesh3D.wheel())
        ball = ModelInstance(Mesh3D.sphere(0.14f, Color(0.98f, 0.98f, 0.95f, 1f)))
        val rleg = ModelInstance(Mesh3D.box(3.0f, 0.85f, 1.5f, Color(0.2f, 0.15f, 0.08f, 1f)))
        rleg.transform.setToTranslation(0f, 0.425f, -2.8f)
        addStatic(rleg)
        val rtop = ModelInstance(Mesh3D.boxTex(2.0f, 0.12f, 3.5f, rouletteTableTexture()))
        rtop.transform.setToTranslation(0f, 0.91f, -2f)
        addStatic(rtop)
        val rail = ModelInstance(Mesh3D.box(2.1f, 0.08f, 0.08f, Color(0.75f, 0.58f, 0.16f, 1f)))
        rail.transform.setToTranslation(0f, 0.99f, -0.22f)
        addStatic(rail)
        resScreen = ModelInstance(Mesh3D.box(1.5f, 0.75f, 0.06f, Color(0.06f, 0.07f, 0.1f, 1f)))
        resScreen.transform.setToTranslation(0f, 2.5f, -5.9f)
        resScreen.transform.rotate(Vector3.X, 6f)
        addStatic(resScreen)
        updateResTexture(-1)
        collider(0f, -2f, 1.0f)
        makeNpc(2.2f, -6.6f, -54f, Color(0.5f, 0.1f, 0.12f, 1f))
    }

    private val rouletteReds = hashSetOf(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36)

    private fun rouletteTableTexture(): com.badlogic.gdx.graphics.Texture {
        val W = 512
        val H = 1024
        val bmp = Tex3D.drawBitmap(W, H) { c ->
            c.drawColor(0xFF0A5A2E.toInt())
            val gold = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            gold.style = android.graphics.Paint.Style.STROKE
            gold.strokeWidth = 4f
            gold.color = 0xFFE8C15A.toInt()
            c.drawRect(6f, 6f, (W - 6).toFloat(), (H - 6).toFloat(), gold)
            val numP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            numP.color = 0xFFFFFFFF.toInt()
            numP.textSize = 52f
            numP.textAlign = android.graphics.Paint.Align.CENTER
            numP.isFakeBoldText = true
            val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            for (r in 0 until 12) {
                for (col in 0 until 3) {
                    val num = (11 - r) * 3 + (3 - col)
                    val x0 = 96f + col * 128f
                    val y0 = 40f + r * 78f
                    fill.color = if (rouletteReds.contains(num)) 0xFFC41430.toInt() else 0xFF15161C.toInt()
                    c.drawRect(x0, y0, x0 + 124f, y0 + 74f, fill)
                    gold.strokeWidth = 3f
                    c.drawRect(x0, y0, x0 + 124f, y0 + 74f, gold)
                    numP.textSize = 52f
                    c.drawText(num.toString(), x0 + 62f, y0 + 52f, numP)
                }
            }
            fill.color = 0xFF0E7A3C.toInt()
            c.drawRect(16f, 40f, 86f, 976f, fill)
            gold.strokeWidth = 3f
            c.drawRect(16f, 40f, 86f, 976f, gold)
            c.save()
            c.rotate(-90f, 51f, 508f)
            c.drawText("0", 51f, 528f, numP)
            c.restore()
            val dP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            dP.textSize = 40f
            dP.textAlign = android.graphics.Paint.Align.CENTER
            dP.isFakeBoldText = true
            val dia = android.graphics.Path()
            fun diamond(cx: Float, cy: Float, rad: Float, color: Int) {
                dia.reset()
                dia.moveTo(cx, cy - rad)
                dia.lineTo(cx + rad, cy)
                dia.lineTo(cx, cy + rad)
                dia.lineTo(cx - rad, cy)
                dia.close()
                fill.color = color
                c.drawPath(dia, fill)
                gold.strokeWidth = 3f
                c.drawPath(dia, gold)
            }
            fill.color = 0xFF073D1F.toInt()
            c.drawRect(96f, 945f, 480f, 1016f, fill)
            fill.color = 0xFFC41430.toInt()
            c.drawRect(100f, 949f, 246f, 1012f, fill)
            gold.strokeWidth = 3f
            c.drawRect(100f, 949f, 246f, 1012f, gold)
            diamond(173f, 980f, 26f, 0xFFE0304A.toInt())
            fill.color = 0xFF15161C.toInt()
            c.drawRect(270f, 949f, 430f, 1012f, fill)
            gold.strokeWidth = 3f
            c.drawRect(270f, 949f, 430f, 1012f, gold)
            diamond(350f, 980f, 26f, 0xFF3A3D4E.toInt())
        }
        return Tex3D.mkTex(bmp)
    }

    private fun buildBlackjack() {
        val st = Station("БЛЭКДЖЕК", "blackjack", Vector3(0f, 0f, 4.5f), 0f, 3.4f, 3.1f)
        stations.add(st)
        val leg = ModelInstance(Mesh3D.box(1.6f, 0.85f, 0.9f, Color(0.2f, 0.15f, 0.08f, 1f)))
        leg.transform.setToTranslation(0f, 0.425f, 4.5f)
        addStatic(leg)
        val top = ModelInstance(Mesh3D.boxTex(3.4f, 0.12f, 2.2f, Tex3D.feltTexture()))
        top.transform.setToTranslation(0f, 0.91f, 4.5f)
        addStatic(top)
        val shoe = ModelInstance(Mesh3D.boxTex(0.3f, 0.1f, 0.42f, Tex3D.cardTexture(2, 0, true)))
        shoe.transform.setToTranslation(1.3f, 1.02f, 3.8f)
        addStatic(shoe)
        makeNpc(0f, 3.2f, 0f, Color(0.85f, 0.85f, 0.9f, 1f), dealer = true)
        makeNpc(-1.2f, 3.4f, 0f, Color(0.15f, 0.25f, 0.5f, 1f))
    }

    private fun buildPoker() {
        val st = Station("ПОКЕР", "poker", Vector3(-6.5f, 0f, 0.5f), 0f, 3.4f, 3.1f)
        stations.add(st)
        val leg = ModelInstance(Mesh3D.cylinder(0.5f, 0.85f, Color(0.2f, 0.15f, 0.08f, 1f), 24))
        leg.transform.setToTranslation(-6.5f, 0.425f, 0.5f)
        addStatic(leg)
        val top = ModelInstance(Mesh3D.cylinderTex(1.5f, 0.1f, Tex3D.feltTexture(), 48))
        top.transform.setToTranslation(-6.5f, 0.90f, 0.5f)
        addStatic(top)
        makeNpc(-7.9f, -0.7f, 49f, Color(0.5f, 0.35f, 0.1f, 1f))
        makeNpc(-5.1f, -0.7f, -49f, Color(0.1f, 0.4f, 0.35f, 1f))
        for (i in 0 until 3) {
            for (k in 0 until 2) {
                val cd = ModelInstance(Mesh3D.boxTex(0.25f, 0.014f, 0.36f, Tex3D.cardTexture(2, 0, true)))
                val ang = MathUtils.degreesToRadians * (-45f + i * 45f)
                val bx = -6.5f + MathUtils.sin(ang) * 0.9f
                val bz = 0.5f - MathUtils.cos(ang) * 0.9f
                cd.transform.setToTranslation(bx + k * 0.13f, 0.97f, bz)
                addStatic(cd)
            }
        }
    }

    private val slotBodies = ArrayList<ModelInstance>()
    private val drums = ArrayList<ModelInstance>()
    private val symbols = listOf("🍒", "🍋", "🔔", "⭐", "💎", "7")

    private fun buildSlots() {
        val symBmp = ArrayList<android.graphics.Bitmap>()
        for (s in symbols) symBmp.add(Tex3D.symbolBitmap(s))
        val drumTex = makeDrumTexture(symBmp)
        for (i in 0 until 3) {
            val z = -3f + i * 3f
            val st = Station("СЛОТ " + (i + 1), "slots", Vector3(6.8f, 0f, z), -90f, 2.9f, 2.0f)
            stations.add(st)
            val body = ModelInstance(Mesh3D.box(1.1f, 1.7f, 0.8f, Color(0.35f, 0.08f, 0.2f, 1f)))
            body.transform.setToTranslation(7.0f, 0.85f, z)
            body.transform.rotate(Vector3.Y, -90f)
            addStatic(body)
            slotBodies.add(body)
            val trim = ModelInstance(Mesh3D.glowBox(1.15f, 0.12f, 0.85f, Color(1f, 0.75f, 0.2f, 1f)))
            trim.transform.setToTranslation(7.0f, 1.75f, z)
            trim.transform.rotate(Vector3.Y, -90f)
            addStatic(trim)
            val marquee = ModelInstance(Mesh3D.box(1.0f, 0.34f, 0.66f, Color(0.55f, 0.12f, 0.3f, 1f)))
            marquee.transform.setToTranslation(7.0f, 1.98f, z)
            marquee.transform.rotate(Vector3.Y, -90f)
            addStatic(marquee)
            val mTrim = ModelInstance(Mesh3D.glowBox(1.06f, 0.42f, 0.72f, Color(1f, 0.85f, 0.35f, 1f)))
            mTrim.transform.setToTranslation(6.98f, 1.98f, z)
            mTrim.transform.rotate(Vector3.Y, -90f)
            addStatic(mTrim)
            val btn = ModelInstance(Mesh3D.box(0.55f, 0.1f, 0.55f, Color(0.12f, 0.1f, 0.14f, 1f)))
            btn.transform.setToTranslation(6.6f, 0.72f, z)
            addStatic(btn)
            val tray = ModelInstance(Mesh3D.box(0.62f, 0.14f, 0.24f, Color(0.09f, 0.08f, 0.1f, 1f)))
            tray.transform.setToTranslation(6.6f, 0.42f, z)
            addStatic(tray)
            val drum = ModelInstance(Mesh3D.cylinderTex(0.4f, 0.3f, drumTex, 36))
            drums.add(drum)
            val drum2 = ModelInstance(Mesh3D.cylinderTex(0.4f, 0.3f, drumTex, 36))
            drums.add(drum2)
            val drum3 = ModelInstance(Mesh3D.cylinderTex(0.4f, 0.3f, drumTex, 36))
            drums.add(drum3)
            makeNpc(5.6f, z - 0.5f, 70f, Color(0.2f, 0.3f, 0.2f, 1f))
        }
        drumSpeeds[1] = 1.6f
    }

    private fun makeDrumTexture(symTex: List<android.graphics.Bitmap>): com.badlogic.gdx.graphics.Texture {
        val w = 128
        val rowH = 128
        val h = rowH * symbols.size
        val w2 = 128 * symbols.size
        val bmp = Tex3D.drawBitmap(w2, rowH) { c ->
            c.drawColor(0xFFF5F0E6.toInt())
            for (i in symbols.indices) {
                val m = android.graphics.Matrix()
                m.postRotate(-90f)
                val rot = android.graphics.Bitmap.createBitmap(symTex[i], 0, 0, symTex[i].width, symTex[i].height, m, true)
                c.drawBitmap(rot, (i * 128).toFloat(), 0f, null)
            }
        }
        val tex = com.badlogic.gdx.graphics.Texture(Tex3D.bitmapToPixmap(bmp))
        tex.setFilter(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, com.badlogic.gdx.graphics.Texture.TextureFilter.Linear)
        return tex
    }

    private fun buildCrash() {
        val st = Station("КРЭШ", "crash", Vector3(0f, 0f, -10.6f), 0f, 3.2f, 1.9f)
        stations.add(st)
        crashScreen = ModelInstance(Mesh3D.box(3.6f, 2.0f, 0.12f, Color(0.05f, 0.06f, 0.1f, 1f)))
        crashScreen.transform.setToTranslation(0f, 2.2f, -11.9f)
        addStatic(crashScreen)
        val frame = ModelInstance(Mesh3D.glowBox(3.9f, 2.3f, 0.06f, Color(1f, 0.78f, 0.25f, 1f)))
        frame.transform.setToTranslation(0f, 2.2f, -11.98f)
        addStatic(frame)
        makeNpc(-1.8f, -9.6f, 140f, Color(0.25f, 0.25f, 0.3f, 1f))
        updateCrashTexture("x1.00", 0xFF00E5B0.toInt())
    }

    private fun buildBaccarat() {
        val st = Station("БАККАРА", "baccarat", Vector3(-7.5f, 0f, -7.5f), 0f, 3.4f, 3.0f)
        stations.add(st)
        val leg = ModelInstance(Mesh3D.box(1.6f, 0.85f, 0.9f, Color(0.2f, 0.15f, 0.08f, 1f)))
        leg.transform.setToTranslation(-7.5f, 0.425f, -7.5f)
        addStatic(leg)
        val top = ModelInstance(Mesh3D.boxTex(3.4f, 0.12f, 2.2f, Tex3D.feltTexture()))
        top.transform.setToTranslation(-7.5f, 0.91f, -7.5f)
        addStatic(top)
        val trim = Color(0.75f, 0.58f, 0.16f, 1f)
        val tf = ModelInstance(Mesh3D.box(3.5f, 0.06f, 0.06f, trim)); tf.transform.setToTranslation(-7.5f, 0.97f, -6.38f); addStatic(tf)
        val tb = ModelInstance(Mesh3D.box(3.5f, 0.06f, 0.06f, trim)); tb.transform.setToTranslation(-7.5f, 0.97f, -8.62f); addStatic(tb)
        val tl = ModelInstance(Mesh3D.box(0.06f, 0.06f, 2.34f, trim)); tl.transform.setToTranslation(-9.22f, 0.97f, -7.5f); addStatic(tl)
        val tr = ModelInstance(Mesh3D.box(0.06f, 0.06f, 2.34f, trim)); tr.transform.setToTranslation(-5.78f, 0.97f, -7.5f); addStatic(tr)
        makeNpc(-7.5f, -8.9f, 0f, Color(0.85f, 0.85f, 0.9f, 1f), dealer = true)
        makeNpc(-8.9f, -6.3f, 130f, Color(0.15f, 0.25f, 0.5f, 1f))
    }

    private fun buildVideoPoker() {
        val st = Station("ВИДЕОПОКЕР", "videopoker", Vector3(6.8f, 0f, 6f), -90f, 2.9f, 2.0f)
        stations.add(st)
        val body = ModelInstance(Mesh3D.box(1.1f, 1.7f, 0.8f, Color(0.08f, 0.2f, 0.38f, 1f)))
        body.transform.setToTranslation(7.0f, 0.85f, 6f)
        body.transform.rotate(Vector3.Y, -90f)
        addStatic(body)
        val trim = ModelInstance(Mesh3D.glowBox(1.15f, 0.12f, 0.85f, Color(0.3f, 0.9f, 1f, 1f)))
        trim.transform.setToTranslation(7.0f, 1.75f, 6f)
        trim.transform.rotate(Vector3.Y, -90f)
        addStatic(trim)
        val marquee = ModelInstance(Mesh3D.box(1.0f, 0.34f, 0.66f, Color(0.1f, 0.3f, 0.5f, 1f)))
        marquee.transform.setToTranslation(7.0f, 1.98f, 6f)
        marquee.transform.rotate(Vector3.Y, -90f)
        addStatic(marquee)
        val mTrim = ModelInstance(Mesh3D.glowBox(1.06f, 0.42f, 0.72f, Color(0.3f, 0.9f, 1f, 1f)))
        mTrim.transform.setToTranslation(6.98f, 1.98f, 6f)
        mTrim.transform.rotate(Vector3.Y, -90f)
        addStatic(mTrim)
        val btn = ModelInstance(Mesh3D.box(0.55f, 0.1f, 0.55f, Color(0.12f, 0.1f, 0.14f, 1f)))
        btn.transform.setToTranslation(6.6f, 0.72f, 6f)
        addStatic(btn)
        val tray = ModelInstance(Mesh3D.box(0.62f, 0.14f, 0.24f, Color(0.09f, 0.08f, 0.1f, 1f)))
        tray.transform.setToTranslation(6.6f, 0.42f, 6f)
        addStatic(tray)
        vpScreen = ModelInstance(Mesh3D.box(1.3f, 0.85f, 0.06f, Color(0.03f, 0.05f, 0.09f, 1f)))
        vpScreen.transform.setToTranslation(6.66f, 1.48f, 6f)
        vpScreen.transform.rotate(Vector3.Y, -90f)
        addStatic(vpScreen)
        makeNpc(5.6f, 5.5f, 70f, Color(0.3f, 0.2f, 0.1f, 1f))
        updateVpTexture(null, "СТАВКА 10", 0xFF9FD8FF.toInt())
    }

    private fun updateVpTexture(hand: List<Card>?, status: String, color: Int) {
        vpTex?.dispose()
        val W = 1024
        val H = 640
        val bmp = Tex3D.drawBitmap(W, H) { c ->
            c.drawColor(0xFF04101E.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFF9FD8FF.toInt()
            p.textSize = 44f
            p.textAlign = android.graphics.Paint.Align.CENTER
            p.isFakeBoldText = true
            c.drawText("J O K E R S  O R  B E T T E R", W / 2f, 56f, p)
            val cw = 170f
            val ch = 250f
            val gap = (W - 5 * cw) / 6f
            for (i in 0 until 5) {
                val x0 = gap + i * (cw + gap)
                val y0 = 110f
                if (hand == null || i >= hand.size) {
                    p.color = 0xFF12283F.toInt()
                    p.style = android.graphics.Paint.Style.FILL
                    c.drawRoundRect(x0, y0, x0 + cw, y0 + ch, 16f, 16f, p)
                    continue
                }
                val cd = hand[i]
                val col = if (cd.isRed) 0xFFD23A4E.toInt() else 0xFF22252F.toInt()
                p.style = android.graphics.Paint.Style.FILL
                p.color = 0xFFF5F2EA.toInt()
                c.drawRoundRect(x0, y0, x0 + cw, y0 + ch, 16f, 16f, p)
                p.color = col
                p.textSize = 64f
                p.textAlign = android.graphics.Paint.Align.LEFT
                c.drawText(cd.label, x0 + 14f, y0 + 70f, p)
                c.drawText(cd.suitChar, x0 + 14f, y0 + 135f, p)
                p.textSize = 120f
                p.textAlign = android.graphics.Paint.Align.CENTER
                val fm = p.fontMetrics
                c.drawText(cd.suitChar, x0 + cw * 0.62f, y0 + ch * 0.72f - (fm.ascent + fm.descent) / 2f, p)
            }
            p.style = android.graphics.Paint.Style.FILL
            p.color = color
            p.textSize = 58f
            p.textAlign = android.graphics.Paint.Align.CENTER
            c.drawText(status, W / 2f, H - 60f, p)
        }
        val t = Tex3D.mkTex(bmp)
        t.setFilter(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, com.badlogic.gdx.graphics.Texture.TextureFilter.Linear)
        vpTex = t
        vpScreen.materials.first().set(TextureAttribute.createDiffuse(t))
    }

    private fun updateCrashTexture(text: String, color: Int) {
        crashTex?.dispose()
        crashTex = Tex3D.textTextureDyn(text, 512, 256, 110f, color, 0xFF0A0E1A.toInt())
        crashScreen.materials.first().set(TextureAttribute.createDiffuse(crashTex))
    }

    // ===== public API =====

    fun tapAction(screenX: Int, screenY: Int) {
        val play = playStation?.play ?: return
        when (play) {
            "roulette" -> {
                val ctx = Gdx.app as android.content.Context
                if (Bank3D.balance(ctx) <= 0) Bank3D.add(ctx, 1000)
                if (spinT < 0f) placeRouletteChip(screenX, screenY)
            }
            "blackjack" -> when (bjPhase) {
                0 -> bjDeal()
                1 -> bjHit()
                3 -> bjNew()
                else -> {}
            }
            "poker" -> when (pkPhase) {
                0 -> pokerDeal()
                1 -> pokerDraw()
                2 -> pokerNew()
                else -> {}
            }
            "slots" -> slotsSpin()
            "crash" -> if (crashPhase == 0) crashStart() else if (crashPhase == 1) crashCashout()
            "baccarat" -> when (bcPhase) {
                0 -> bcDeal()
                2 -> bcNew()
                else -> {}
            }
            "videopoker" -> when (vpPhase) {
                0 -> vpDeal()
                1 -> vpDraw()
                2 -> vpNew()
                else -> {}
            }
        }
        uiDirty = true
    }

    fun walkState(): Boolean = state == 0

    fun nearestName(): String? = nearStation?.name

    fun enterStation(play: String) {
        val st = stations.firstOrNull { it.play == play } ?: return
        playStation = st
        camFrom.set(cam.position)
        lookFrom.set(lookCur)
        camTo.set(st.viewPos)
        lookTo.set(st.viewLook)
        transT = 0f
        state = 1
        movePointer = -1
        lookPointer = -1
        moveVec.set(0f, 0f)
        if (play == "blackjack") {
            bjPhase = 0
            bjMsg = "СТАВЬ И ЖМИ РАЗДАТЬ"
            bjWin = 0
        } else if (play == "poker") {
            pkPhase = 0
            pkMsg = "СТАВКА 20 — РАЗДАТЬ"
        } else if (play == "crash") {
            crashMsg = "НАЖМИ СТАРТ"
        } else if (play == "baccarat") {
            bcPhase = 0
            bcMsg = "СТАВЬ И ЖМИ РАЗДАТЬ"
        } else if (play == "videopoker") {
            vpPhase = 0
            vpMsg = "СТАВКА 10 — РАЗДАТЬ"
        }
        onState?.invoke()
    }

    fun exitStation() {
        if (state != 2 && state != 1) return
        camFrom.set(cam.position)
        lookFrom.set(lookCur)
        camTo.set(walkPos.x, 1.55f, walkPos.z)
        lookTo.set(walkPos.x - MathUtils.sin(MathUtils.degreesToRadians * yaw), 1.5f + pitch / 20f,
            walkPos.z - MathUtils.cos(MathUtils.degreesToRadians * yaw))
        transT = 0f
        state = 3
        if (rouletteBets.isNotEmpty()) {
            val ctx = Gdx.app as android.content.Context
            var ref = 0L
            for ((_, amt) in rouletteBets) ref += amt
            if (ref > 0) Bank3D.add(ctx, ref)
            rouletteBets.clear()
        }
        rouletteChips.clear()
        bjCards.clear()
        pkCards.clear()
        bcCards.clear()
        onState?.invoke()
    }

    fun currentPlay(): String? = if (state >= 1) playStation?.play else null

    // roulette api
    var rouletteSpin: ((Long) -> Boolean)? = null

    private val rouletteChips = ArrayList<ModelInstance>()
    var rouletteChip = 25L

    private fun placeRouletteChip(screenX: Int, screenY: Int) {
        val ray = cam.getPickRay(screenX.toFloat(), screenY.toFloat())
        if (ray.direction.y >= -0.0001f) return
        val t = (0.97f - ray.origin.y) / ray.direction.y
        if (t <= 0f) return
        val hx = ray.origin.x + ray.direction.x * t
        val hz = ray.origin.z + ray.direction.z * t
        if (hz < -3.75f) {
            if (kotlin.math.abs(hx) < 1.7f && hz > -7.5f && spinRouletteBets()) Sfx.play("whoosh")
            return
        }
        if (hz > -0.25f || hx < -1f || hx > 1f) return
        val px = (hx + 1f) / 2f * 512f
        val py = (hz + 3.75f) / 3.5f * 1024f
        val key: String
        val col: Color
        when {
            px in 16f..86f && py in 40f..976f -> { key = "n0"; col = Color(0.16f, 0.55f, 0.3f, 1f) }
            px in 96f..250f && py >= 945f -> { key = "red"; col = Color(0.8f, 0.15f, 0.2f, 1f) }
            px in 266f..434f && py >= 945f -> { key = "black"; col = Color(0.15f, 0.15f, 0.2f, 1f) }
            px in 96f..480f && py in 40f..976f -> {
                val c = ((px - 96f) / 128f).toInt().coerceIn(0, 2)
                val r = ((py - 40f) / 78f).toInt().coerceIn(0, 11)
                key = "n" + ((11 - r) * 3 + (3 - c))
                col = Color(0.9f, 0.9f, 0.95f, 1f)
            }
            else -> return
        }
        val ctx = Gdx.app as android.content.Context
        val amt = rouletteChip.coerceAtMost(Bank3D.balance(ctx))
        if (amt <= 0) return
        Bank3D.add(ctx, -amt)
        rouletteBets[key] = (rouletteBets[key] ?: 0L) + amt
        val chip = ModelInstance(Mesh3D.cylinder(0.07f, 0.03f, col, 16))
        chip.transform.setToTranslation(hx, 0.99f, hz)
        rouletteChips.add(chip)
        Sfx.play("chip")
        onMsg?.invoke("СТАВКА $amt → $key (ВСЕГО " + rouletteBets.values.sum() + ")", 0xFFFFD54F.toInt())
        uiDirty = true
    }

    fun spinRouletteBets(): Boolean {
        if (rouletteBets.isEmpty() || spinT >= 0f) return false
        pocketIndex = Random.nextInt(37)
        resultNum = Roulette.ORDER[pocketIndex]
        rouletteA0 = wheelAngle
        rouletteTarget = wheelAngle + 720f + Random.nextFloat() * 180f
        spinT = 0f
        return true
    }

    fun spinRoulette(total: Long, numSel: Int, selType: String, aiOn: Boolean): Boolean {
        val ctx = Gdx.app as android.content.Context
        val t = total.coerceAtMost(Bank3D.balance(ctx))
        if (t <= 0 || spinT >= 0f) return false
        Bank3D.add(ctx, -t)
        rouletteBets.clear()
        if (numSel >= 0) {
            rouletteBets["n" + numSel] = t
        } else if (aiOn) {
            val half = t / 2
            rouletteBets["red"] = half
            rouletteBets["black"] = t - half
        } else {
            rouletteBets[selType] = t
        }
        pocketIndex = Random.nextInt(37)
        resultNum = Roulette.ORDER[pocketIndex]
        rouletteA0 = wheelAngle
        rouletteTarget = wheelAngle + 720f + Random.nextFloat() * 180f
        spinT = 0f
        return true
    }

    val rouletteBets = LinkedHashMap<String, Long>()

    // blackjack api
    fun bjSetBet(v: Long) {
        bjBet = v
    }

    fun bjDeal() {
        val ctx = Gdx.app as android.content.Context
        if (bjBet > Bank3D.balance(ctx)) bjBet = Bank3D.balance(ctx)
        if (bjBet <= 0 || bjPhase != 0) return
        Bank3D.add(ctx, -bjBet)
        bjPlayer.clear()
        bjDealer.clear()
        bjPlayer.add(bjDeck.draw())
        bjDealer.add(bjDeck.draw())
        bjPlayer.add(bjDeck.draw())
        bjDealer.add(bjDeck.draw())
        bjPhase = 1
        bjTimer = 0.8f
        bjMsg = ""
        bjWin = 0
        Sfx.play("card")
        rebuildBjCards()
    }

    fun bjHit() {
        if (bjPhase != 1) return
        bjPlayer.add(bjDeck.draw())
        Sfx.play("card")
        rebuildBjCards()
        if (bjHandValue(bjPlayer) > 21) bjEnd("ПЕРЕБОР — ПРОИГРЫШ", 0)
    }

    fun bjStand() {
        if (bjPhase != 1) return
        bjPhase = 2
        bjTimer = 0.7f
    }

    fun bjDbl() {
        val ctx = Gdx.app as android.content.Context
        if (bjPhase != 1 || bjPlayer.size != 2 || bjBet > Bank3D.balance(ctx)) return
        Bank3D.add(ctx, -bjBet)
        bjBet *= 2
        bjPlayer.add(bjDeck.draw())
        rebuildBjCards()
        if (bjHandValue(bjPlayer) > 21) bjEnd("ПЕРЕБОР — ПРОИГРЫШ", 0) else bjStand()
    }

    fun bjNew() {
        bjPhase = 0
        bjPlayer.clear()
        bjDealer.clear()
        rebuildBjCards()
        bjMsg = "СТАВЬ И ЖМИ РАЗДАТЬ"
        bjWin = 0
        val ctx = Gdx.app as android.content.Context
        if (Bank3D.balance(ctx) <= 0) {
            Bank3D.add(ctx, 1000)
            bjMsg = "БОНУС +1000"
        }
    }

    private fun bjHandValue(h: List<Card>): Int {
        var t = 0
        var aces = 0
        for (cd in h) {
            t += cd.blackjackValue()
            if (cd.rank == 14) aces++
        }
        while (t > 21 && aces > 0) {
            t -= 10
            aces--
        }
        return t
    }

    private fun bjIsSoft(h: List<Card>): Boolean {
        var t = 0
        var aces = 0
        for (cd in h) {
            t += cd.blackjackValue()
            if (cd.rank == 14) aces++
        }
        return aces > 0 && t + 10 <= 21
    }

    private fun bjAiAction(): String {
        val up = bjDealer[0].blackjackValue()
        val v = bjHandValue(bjPlayer)
        val soft = bjIsSoft(bjPlayer)
        if (soft) {
            return when {
                v >= 19 -> "stand"
                v == 18 -> when {
                    up in 3..6 -> "double"
                    up == 2 || up == 7 || up == 8 -> "stand"
                    else -> "hit"
                }
                v >= 15 && up in 4..6 -> "double"
                else -> "hit"
            }
        }
        return when {
            v >= 17 -> "stand"
            v in 13..16 -> if (up in 2..6) "stand" else "hit"
            v == 12 -> if (up in 4..6) "stand" else "hit"
            v == 11 -> "double"
            v == 10 -> if (up in 2..9) "double" else "hit"
            v == 9 -> if (up in 3..6) "double" else "hit"
            else -> "hit"
        }
    }

    fun bjSetAi(on: Boolean) {
        bjAi = on
    }

    private fun bjEnd(text: String, netWin: Long) {
        bjMsg = text
        bjWin = netWin
        bjPhase = 3
        if (netWin > 0) Sfx.play("win") else Sfx.play("lose", 0.7f)
    }

    private fun bjDealerTurn() {
        while (bjHandValue(bjDealer) < 17) bjDealer.add(bjDeck.draw())
        rebuildBjCards()
        val pv = bjHandValue(bjPlayer)
        val dv = bjHandValue(bjDealer)
        val pBJ = bjPlayer.size == 2 && pv == 21
        val dBJ = bjDealer.size == 2 && dv == 21
        val ctx = Gdx.app as android.content.Context
        when {
            pv > 21 -> bjEnd("ПЕРЕБОР — ПРОИГРЫШ", 0)
            dBJ && !pBJ -> bjEnd("БЛЭКДЖЕК У ДИЛЕРА", 0)
            pBJ && !dBJ -> {
                val w = bjBet + bjBet * 3 / 2
                Bank3D.add(ctx, w)
                celebrate(0f, 1.2f, 4.5f)
                bjEnd("БЛЭКДЖЕК! ВЫПЛАТА 3:2 (+" + (w - bjBet) + ")", w - bjBet)
            }
            dv > 21 -> { Bank3D.add(ctx, bjBet * 2); celebrate(0f, 1.2f, 4.5f); bjEnd("ДИЛЕР ПЕРЕБОР — ВЫИГРЫШ", bjBet) }
            pv > dv -> { Bank3D.add(ctx, bjBet * 2); celebrate(0f, 1.2f, 4.5f); bjEnd("ТЫ ВЫИГРАЛ", bjBet) }
            pv == dv -> { Bank3D.add(ctx, bjBet); bjEnd("НИЧЬЯ — ВОЗВРАТ", 0) }
            else -> bjEnd("ДИЛЕР СИЛЬНЕЕ", 0)
        }
    }

    // poker api
    fun pokerDeal() {
        val ctx = Gdx.app as android.content.Context
        if (pkPhase != 0) return
        if (Bank3D.balance(ctx) < 20) Bank3D.add(ctx, 1000)
        Bank3D.add(ctx, -20)
        pkPlayer.clear()
        for (b in pkBots) b.clear()
        for (i in 0 until 5) pkPlayer.add(pkDeck.draw())
        for (b in pkBots) for (i in 0 until 5) b.add(pkDeck.draw())
        pkPhase = 1
        pkMsg = "ОСТАВЬ КАРТЫ ПО ИИ И ЖМИ ЗАМЕНИТЬ"
        rebuildPokerCards()
    }

    fun pokerDraw() {
        if (pkPhase != 1) return
        val holds = aiHolds(pkPlayer)
        for (i in pkPlayer.indices) if (!holds[i]) pkPlayer[i] = pkDeck.draw()
        for (b in pkBots) {
            val cnt = HashMap<Int, Int>()
            for (cd in b) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
            for (i in b.indices) {
                if ((cnt[b[i].rank] ?: 0) < 2 && Random.nextInt(100) < 80) b[i] = pkDeck.draw()
            }
        }
        pkPhase = 2
        val ps = PokerEval.score(pkPlayer)
        var best = ps
        var bestName = "ТЫ"
        var bestHand = PokerEval.name(pkPlayer)
        for (i in pkBots.indices) {
            val s = PokerEval.score(pkBots[i])
            if (s > best) {
                best = s
                bestName = "БОТ " + (i + 1)
                bestHand = PokerEval.name(pkBots[i])
            }
        }
        rebuildPokerCards()
        if (bestName == "ТЫ") {
            Bank3D.add(Gdx.app as android.content.Context, 80)
            celebrate(-6.5f, 1.2f, 0.5f)
            pkMsg = "ПОБЕДА! " + bestHand + " → +80"
        } else {
            pkMsg = bestName + " выиграл с " + bestHand
        }
    }

    fun pokerNew() {
        pkPhase = 0
        pkPlayer.clear()
        for (b in pkBots) b.clear()
        rebuildPokerCards()
        pkMsg = "СТАВКА 20 — РАЗДАТЬ"
    }

    private fun aiHolds(hand: List<Card>): BooleanArray {
        val holds = BooleanArray(5)
        val cnt = HashMap<Int, Int>()
        for (cd in hand) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        val suits = hand.map { it.suit }.toSet().size
        for (i in hand.indices) {
            val same = cnt[hand[i].rank] ?: 0
            if (same >= 2) holds[i] = true
            else if (suits == 4) holds[i] = true
            else if (hand[i].rank >= 11 && Random.nextInt(100) < 40) holds[i] = true
        }
        return holds
    }

    // slots api
    fun slotsSpin(): Boolean {
        if (slotsSpinning) return false
        val ctx = Gdx.app as android.content.Context
        var b = slotsBet
        if (b > Bank3D.balance(ctx)) b = Bank3D.balance(ctx)
        if (b <= 0) {
            Bank3D.add(ctx, 1000)
            slotsMsg = "БОНУС +1000"
            return false
        }
        Bank3D.add(ctx, -b)
        slotsBet = b
        slotsMsg = ""
        slotsTime = 0f
        slotsMachine = (((playStation?.pos?.z ?: 0f) + 3f) / 3f).toInt().coerceIn(0, 2)
        for (i in 0..2) {
            drumSpeeds[i] = 720f + i * 120f
            drumStopAt[i] = 1.0f + i * 0.7f
            drumStopped[i] = false
            drumTarget[i] = Random.nextInt(symbols.size)
        }
        slotsSpinning = true
        return true
    }

    fun slotsSetAuto(on: Boolean) {
        slotsAuto = on
        if (on) slotsAutoTimer = 0.5f
    }

    fun slotsSetBet(v: Long) {
        slotsBet = v
    }

    private fun slotsEvaluate() {
        val a = drumTarget[0]
        val b = drumTarget[1]
        val c = drumTarget[2]
        val ctx = Gdx.app as android.content.Context
        val pay = intArrayOf(8, 8, 12, 15, 25, 50)
        val win: Long = when {
            a == b && b == c -> slotsBet * pay[a]
            a == b || b == c || a == c -> slotsBet * 2
            else -> 0
        }
        if (win > 0) {
            Bank3D.add(ctx, win)
            slotsMsg = "ВЫИГРЫШ $win"
            celebrate(6.8f, 1.5f, 0f)
            Sfx.play("win")
        } else {
            slotsMsg = "НЕ ПОВЕЗЛО"
            Sfx.play("lose", 0.6f)
        }
    }

    // crash api
    fun crashStart() {
        if (crashPhase != 0) return
        val ctx = Gdx.app as android.content.Context
        var b = crashBet
        if (b > Bank3D.balance(ctx)) b = Bank3D.balance(ctx)
        if (b <= 0) {
            Bank3D.add(ctx, 1000)
            crashMsg = "БОНУС +1000"
            return
        }
        Bank3D.add(ctx, -b)
        crashBet = b
        val r = Random.nextDouble()
        crashAt = (0.97 / (1.0 - r)).coerceIn(1.02, 100.0)
        crashT = 0f
        crashPhase = 1
        crashMsg = "ЛЕТИТ..."
        Sfx.play("click")
    }

    fun crashCashout() {
        if (crashPhase != 1) return
        val m = crashMult()
        val win = (crashBet * m).toLong()
        Bank3D.add(Gdx.app as android.content.Context, win)
        crashMsg = "ЗАБРАЛ x" + String.format("%.2f", m) + " → +" + (win - crashBet)
        celebrate(0f, 2.4f, -11.5f)
        Sfx.play("win")
        crashPhase = 0
        updateCrashTexture("x" + String.format("%.2f", m), 0xFF00E5B0.toInt())
    }

    fun crashSetBet(v: Long) {
        crashBet = v
    }

    fun crashSetAi(on: Boolean) {
        crashAi = on
    }

    fun crashAdjustThreshold(d: Double) {
        crashThreshold = (crashThreshold + d).coerceIn(1.2, 10.0)
    }

    fun crashThresholdText(): String = "ИИ ВЫВОД: x" + String.format("%.1f", crashThreshold)

    private fun crashMult(): Double = Math.exp(0.30 * crashT)

    // baccarat api
    fun bcSetBetType(t: String) {
        bcBetType = t
    }

    fun bcSetBet(v: Long) {
        bcBet = v
    }

    fun bcSetAi(on: Boolean) {
        bcAi = on
        if (on) bcAutoTimer = 0.6f
    }

    fun bcDeal() {
        if (bcPhase != 0) return
        val ctx = Gdx.app as android.content.Context
        var b = bcBet
        if (b > Bank3D.balance(ctx)) b = Bank3D.balance(ctx)
        if (b <= 0) {
            Bank3D.add(ctx, 1000)
            bcMsg = "БОНУС +1000"
            return
        }
        Bank3D.add(ctx, -b)
        bcBet = b
        bcPlayer.clear()
        bcBanker.clear()
        bcPlayer.add(bcDeck.draw())
        bcBanker.add(bcDeck.draw())
        bcPlayer.add(bcDeck.draw())
        bcBanker.add(bcDeck.draw())
        val pNat = Baccarat.total(bcPlayer) >= 8
        val bNat = Baccarat.total(bcBanker) >= 8
        var playerDrew = false
        var third: Card? = null
        if (!pNat && !bNat) {
            if (Baccarat.total(bcPlayer) <= 5) {
                third = bcDeck.draw()
                bcPlayer.add(third)
                playerDrew = true
            }
            if (Baccarat.bankerDraws(Baccarat.total(bcBanker), third, playerDrew)) bcBanker.add(bcDeck.draw())
        }
        val pt = Baccarat.total(bcPlayer)
        val bt = Baccarat.total(bcBanker)
        val win: Long = when {
            pt == bt -> if (bcBetType == "tie") bcBet * 9 else bcBet
            pt > bt -> if (bcBetType == "player") bcBet * 2 else 0
            else -> if (bcBetType == "banker") bcBet + bcBet * 19 / 20 else 0
        }
        val outcome = when {
            pt == bt -> "НИЧЬЯ $pt : $bt"
            pt > bt -> "ИГРОК $pt : $bt"
            else -> "БАНКИР $pt : $bt"
        }
        if (win > 0) {
            Bank3D.add(ctx, win)
            bcMsg = outcome + " → +" + (win - bcBet)
            celebrate(-7.5f, 1.2f, -7.5f)
            Sfx.play("win")
        } else {
            bcMsg = outcome + " — ПРОИГРЫШ"
            Sfx.play("lose", 0.7f)
        }
        rebuildBcCards()
        bcPhase = 2
        uiDirty = true
    }

    fun bcNew() {
        bcPhase = 0
        bcPlayer.clear()
        bcBanker.clear()
        rebuildBcCards()
        bcMsg = "СТАВЬ И ЖМИ РАЗДАТЬ"
    }

    private fun updateBaccarat(dt: Float) {
        if (!bcAi) return
        bcAutoTimer -= dt
        if (bcAutoTimer <= 0) {
            if (bcPhase == 0) {
                bcBetType = "banker"
                bcDeal()
                bcAutoTimer = 3f
            } else if (bcPhase == 2) {
                bcPhase = 0
                bcPlayer.clear()
                bcBanker.clear()
                rebuildBcCards()
                bcAutoTimer = 0.5f
            }
        }
    }

    // video poker api
    private fun cardsLine(h: List<Card>): String {
        val sb = StringBuilder()
        for (cd in h) sb.append(cd.label).append(cd.suitChar).append(" ")
        return sb.toString().trim()
    }

    fun vpDeal() {
        if (vpPhase != 0) return
        val ctx = Gdx.app as android.content.Context
        if (vpBet > Bank3D.balance(ctx)) vpBet = Bank3D.balance(ctx)
        if (vpBet <= 0) {
            Bank3D.add(ctx, 1000)
            vpMsg = "БОНУС +1000"
            return
        }
        Bank3D.add(ctx, -vpBet)
        vpHand.clear()
        for (i in 0 until 5) vpHand.add(vpDeck.draw())
        vpPhase = 1
        vpMsg = "ЖМИ ЗАМЕНИТЬ ПО ИИ"
        Sfx.play("card")
        updateVpTexture(vpHand, "ЗАМЕНИТЬ ПО ИИ", 0xFF9FD8FF.toInt())
        uiDirty = true
    }

    fun vpDraw() {
        if (vpPhase != 1) return
        val holds = aiHolds(vpHand)
        for (i in vpHand.indices) if (!holds[i]) vpHand[i] = vpDeck.draw()
        Sfx.play("card")
        val m = VideoPoker.payoutMultiplier(vpHand)
        val win = vpBet * m
        vpPhase = 2
        if (win > 0) {
            Bank3D.add(Gdx.app as android.content.Context, win)
            vpMsg = VideoPoker.name(m) + " → +" + win
            updateVpTexture(vpHand, VideoPoker.name(m) + " x" + m, 0xFF00E5B0.toInt())
            celebrate(6.55f, 1.6f, 6f)
            Sfx.play("win")
        } else {
            vpMsg = "НЕТ ВЫИГРЫША"
            updateVpTexture(vpHand, "НЕТ ВЫИГРЫША", 0xFFFF7086.toInt())
            Sfx.play("lose", 0.6f)
        }
        if (vpAuto) vpAutoTimer = 2.2f
        uiDirty = true
    }

    fun vpNew() {
        vpPhase = 0
        vpHand.clear()
        vpMsg = "СТАВКА 10 — РАЗДАТЬ"
        updateVpTexture(null, "СТАВКА 10", 0xFF9FD8FF.toInt())
        uiDirty = true
    }

    fun vpSetAuto(on: Boolean) {
        vpAuto = on
        if (on) vpAutoTimer = 0.5f
    }

    private fun updateVideoPoker(dt: Float) {
        if (!vpAuto) return
        vpAutoTimer -= dt
        if (vpAutoTimer <= 0) {
            if (vpPhase == 0) {
                vpDeal()
                vpAutoTimer = 1.2f
            } else if (vpPhase == 1) {
                vpDraw()
                vpAutoTimer = 2.2f
            } else if (vpPhase == 2) {
                vpNew()
                vpAutoTimer = 0.5f
            }
        }
    }

    // effects
    private fun initParticles() {
        for (i in 0 until 40) {
            val col = if (i % 3 == 0) Color(0.3f, 1f, 0.6f, 1f) else Color(1f, 0.82f, 0.3f, 1f)
            val inst = ModelInstance(Mesh3D.glowSphere(0.07f, col))
            inst.transform.setToTranslation(0f, -50f, 0f)
            particlePool.add(Particle(inst, Vector3(), 0f, 1f))
        }
    }

    fun celebrate(x: Float, y: Float, z: Float) {
        var spawned = 0
        val it = particlePool.iterator()
        while (it.hasNext() && spawned < 14) {
            val p = it.next()
            it.remove()
            p.life = 1.1f
            p.total = 1.1f
            p.inst.transform.setToTranslation(x, y, z)
            p.vel.set((Random.nextFloat() - 0.5f) * 2.4f, 1.8f + Random.nextFloat() * 1.6f, (Random.nextFloat() - 0.5f) * 2.4f)
            particles.add(p)
            spawned++
        }
        winT = 0.8f
        winLight?.set(1f, 0.85f, 0.45f, x, y + 0.4f, z, 10f)
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0f) {
                p.inst.transform.setToTranslation(0f, -50f, 0f)
                particlePool.add(p)
                it.remove()
            } else {
                p.vel.y -= 2.2f * dt
                val t = Vector3()
                p.inst.transform.getTranslation(t)
                t.add(p.vel.x * dt, p.vel.y * dt, p.vel.z * dt)
                val s = (p.life / p.total).coerceIn(0.2f, 1f)
                p.inst.transform.setToTranslation(t)
                p.inst.transform.scale(s, s, s)
            }
        }
        if (winT > 0f) {
            winT -= dt
            val k = (winT / 0.8f).coerceIn(0f, 1f)
            winLight?.intensity = 4f + 14f * k * kotlin.math.abs(MathUtils.sin(time * 22f))
        } else {
            winLight?.intensity = 0f
        }
        if (shakeT > 0f) shakeT -= dt
    }

    // ===== card helpers =====

    private val bjCards = ArrayList<ModelInstance>()
    private val pkCards = ArrayList<ModelInstance>()
    private val bcCards = ArrayList<ModelInstance>()
    private val showCards = ArrayList<CardAnim>()
    private var uiDirty = false

    fun dirtyUi() {
        uiDirty = true
    }

    private fun bjTablePos(localX: Float, localZ: Float): Vector3 {
        return Vector3(0f + localX, 0.99f, 4.5f + localZ)
    }

    private fun rebuildBjCards() {
        bjCards.clear()
        for (i in bjDealer.indices) {
            val faceDown = bjPhase == 1 && i == 1
            val inst = ModelInstance(Mesh3D.boxTex(0.28f, 0.4f, 0.014f, Tex3D.cardTexture(bjDealer[i].rank, bjDealer[i].suit, faceDown)))
            val p = bjTablePos(-0.55f + i * 0.34f, -0.62f)
            inst.transform.setToTranslation(p.x, 1.12f, p.z)
            bjCards.add(inst)
        }
        for (i in bjPlayer.indices) {
            val inst = ModelInstance(Mesh3D.boxTex(0.28f, 0.4f, 0.014f, Tex3D.cardTexture(bjPlayer[i].rank, bjPlayer[i].suit, false)))
            val p = bjTablePos(-0.5f + i * 0.32f, 0.68f)
            inst.transform.setToTranslation(p.x, 1.15f, p.z)
            bjCards.add(inst)
        }
        uiDirty = true
    }

    private fun rebuildPokerCards() {
        pkCards.clear()
        for (i in pkPlayer.indices) {
            val inst = ModelInstance(Mesh3D.boxTex(0.25f, 0.36f, 0.014f, Tex3D.cardTexture(pkPlayer[i].rank, pkPlayer[i].suit, false)))
            val p = Vector3(-6.5f - 0.45f + i * 0.28f, 1.15f, 1.05f)
            inst.transform.setToTranslation(p.x, p.y, p.z)
            pkCards.add(inst)
        }
        uiDirty = true
    }

    private fun rebuildBcCards() {
        bcCards.clear()
        for (i in bcPlayer.indices) {
            val inst = ModelInstance(Mesh3D.boxTex(0.28f, 0.4f, 0.014f, Tex3D.cardTexture(bcPlayer[i].rank, bcPlayer[i].suit, false)))
            inst.transform.setToTranslation(-8.4f + i * 0.32f, 1.15f, -6.9f)
            bcCards.add(inst)
        }
        for (i in bcBanker.indices) {
            val inst = ModelInstance(Mesh3D.boxTex(0.28f, 0.4f, 0.014f, Tex3D.cardTexture(bcBanker[i].rank, bcBanker[i].suit, false)))
            inst.transform.setToTranslation(-8.4f + i * 0.32f, 1.15f, -8.1f)
            bcCards.add(inst)
        }
        uiDirty = true
    }

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

    // ===== main loop =====

    override fun render() {
        try {
            renderInner()
        } catch (t: Throwable) {
            val prev = glbError
            if (prev == null || !prev.startsWith("КАДР: ")) {
                glbError = "КАДР: " + t.javaClass.simpleName + ": " + (t.message ?: "").take(70)
                addLog("КАДР: " + t.javaClass.name + ": " + (t.message ?: "") + "\n" +
                    t.stackTrace.take(6).joinToString("\n") { "  at " + it.className + "." + it.methodName + ":" + it.lineNumber })
                onUi?.invoke()
            }
        }
    }

    private fun renderInner() {
        val dt = Gdx.graphics.deltaTime
        time += dt
        if (loading) {
            val step = buildQueue.removeFirstOrNull()
            if (step != null) {
                try {
                    step()
                } catch (t: Throwable) {
                    glbError = t.javaClass.simpleName + ": " + (t.message ?: "").take(90)
                    addLog("ШАГ ЗАЛА: " + t.javaClass.name + ": " + (t.message ?: ""))
                }
            } else {
                for (s in stations) s.bake()
                bakeViews()
                initParticles()
                loading = false
                onUi?.invoke()
            }
            Gdx.gl.glClearColor(0.02f, 0.02f, 0.05f, 1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
            return
        }
        updateNpcs(dt)
        updateRoulette(dt)
        updateBlackjack(dt)
        updateSlots(dt)
        updateCrash(dt)
        updateBaccarat(dt)
        updateVideoPoker(dt)
        updateShowCards(dt)
        updateParticles(dt)
        updateCameraAndWalk(dt)

        Gdx.gl.glClearColor(0.02f, 0.02f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
        batch.begin(cam)
        for (s in statics) batch.render(s, env)
        for (n in npcs) {
            for (p in n.parts) batch.render(p.inst, env)
        }
        for (c in bjCards) batch.render(c, env)
        for (c in pkCards) batch.render(c, env)
        for (c in bcCards) batch.render(c, env)
        for (c in rouletteChips) batch.render(c, env)
        for (sc in showCards) batch.render(sc.inst, env)
        for (p in particles) batch.render(p.inst, env)
        batch.render(wheel, env)
        batch.render(ball, env)
        for (d in drums) batch.render(d, env)
        batch.end()

        if (uiDirty) {
            uiDirty = false
            onUi?.invoke()
        }
    }

    var onUi: (() -> Unit)? = null
    private var time = 0f

    private fun updateNpcs(dt: Float) {
        for (n in npcs) {
            val c = n.animCtrl
            if (c != null && n.off != null) {
                c.update(dt)
                if (!n.isDealer) {
                    if (n.waitT > 0f) {
                        n.waitT -= dt
                        playNpcAnim(n, n.idleId)
                        if (n.waitT <= 0f) n.target = pickWanderPoint(n)
                    } else {
                        val t = n.target
                        if (t == null) {
                            n.target = pickWanderPoint(n)
                            if (n.target == null) n.waitT = 2f
                        } else {
                            val dx = t.x - n.baseX
                            val dz = t.z - n.baseZ
                            val d = kotlin.math.sqrt(dx * dx + dz * dz)
                            if (d < 0.2f) {
                                n.target = null
                                n.waitT = 0.6f + Random.nextFloat() * 1.8f
                                playNpcAnim(n, n.idleId)
                            } else {
                                val sp = 1.9f * dt
                                val nx = n.baseX + dx / d * sp
                                val nz = n.baseZ + dz / d * sp
                                if (npcBlocked(nx, nz)) {
                                    n.target = null
                                    n.waitT = 0.6f
                                    playNpcAnim(n, n.idleId)
                                } else {
                                    n.baseX = nx
                                    n.baseZ = nz
                                    n.heading = MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees
                                    playNpcAnim(n, n.walkId ?: n.idleId)
                                }
                            }
                        }
                    }
                } else {
                    playNpcAnim(n, n.idleId)
                }
                val part = n.parts.first()
                applyHumanTransform(part.inst, n.baseX, n.baseZ, n.heading, n.scl, n.off!!)
                part.base.set(n.baseX, 0f, n.baseZ)
            } else {
                val bob = MathUtils.sin(time * 2.2f + n.bobPhase) * 0.018f
                for (p in n.parts) {
                    p.inst.transform.setTranslation(p.base.x, p.base.y + bob, p.base.z)
                }
            }
        }
        showT += dt
        if (showT > 7f) showT = 0f
        if ((state == 0 || playStation?.play != "blackjack") && showCards.isEmpty() && showT > 1f && showT < 1.05f) {
            spawnShowCard(-0.2f)
            spawnShowCard(0.15f)
        }
    }

    private fun spawnShowCard(offsetX: Float) {
        val from = Vector3(1.3f, 1.08f, 3.8f)
        val to = Vector3(offsetX, 1.0f, 5.3f)
        val inst = ModelInstance(Mesh3D.boxTex(0.28f, 0.4f, 0.014f, Tex3D.cardTexture(2, 0, false)))
        inst.transform.setToTranslation(from)
        cards.add(inst)
        showCards.add(CardAnim(inst, from, to, 0f, 0.5f))
    }

    private fun updateShowCards(dt: Float) {
        val it = showCards.iterator()
        while (it.hasNext()) {
            val a = it.next()
            a.t += dt
            val k = (a.t / a.dur).coerceIn(0f, 1f)
            val e = easeOutCubic(k)
            val x = a.from.x + (a.to.x - a.from.x) * e
            val y = a.from.y + (a.to.y - a.from.y) * e + MathUtils.sin(k * 3.14f) * 0.25f
            val z = a.from.z + (a.to.z - a.from.z) * e
            a.inst.transform.setTranslation(x, y, z)
            if (a.t >= a.dur + 2.5f && a.hold) {
                a.hold = false
                val f = a.from
                a.from = Vector3(a.to)
                a.to = Vector3(f)
                a.t = 0f
            } else if (!a.hold && a.t >= a.dur) {
                cards.remove(a.inst)
                it.remove()
            }
        }
    }

    private var rouletteA0 = 0f
    private var rouletteTarget = 0f
    private var rouletteTickAcc = 0f
    private lateinit var resScreen: ModelInstance
    private var resTex: com.badlogic.gdx.graphics.Texture? = null

    private fun updateResTexture(num: Int) {
        try {
            resTex?.dispose()
            val col = if (num == 0) 0xFF00E5B0.toInt() else if (rouletteReds.contains(num)) 0xFFFF6B7E.toInt() else 0xFFE8C15A.toInt()
            val name = when {
                num == 0 -> "ЗЕРО"
                rouletteReds.contains(num) -> "КРАСНОЕ"
                else -> "ЧЁРНОЕ"
            }
            val t = if (num < 0) Tex3D.textTextureDyn2("РУЛЕТКА", "ТАП ПО КОЛЕСУ = КРУТИТЬ", 512, 256, 90f, 46f, 0xFFE8C15A.toInt(), 0xFF101418.toInt())
            else Tex3D.textTextureDyn2(num.toString(), name, 512, 256, 150f, 70f, col, 0xFF101418.toInt())
            t.setFilter(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, com.badlogic.gdx.graphics.Texture.TextureFilter.Linear)
            resTex = t
            resScreen.materials.first().set(TextureAttribute.createDiffuse(t))
        } catch (tt: Throwable) {
            addLog("resTex: " + tt.javaClass.simpleName)
        }
    }

    private fun updateRoulette(dt: Float) {
        if (spinT >= 0f) {
            spinT += dt
            val t = (spinT / 5.5f).coerceIn(0f, 1f)
            rouletteTickAcc += dt
            val tickGap = 0.04f + 0.34f * t * t
            if (rouletteTickAcc >= tickGap) {
                rouletteTickAcc = 0f
                Sfx.play("tick", 0.7f)
            }
            wheelAngle = rouletteA0 + (rouletteTarget - rouletteA0) * easeOutCubic(t)
            if (spinT >= 5.5f) {
                spinT = -1f
                val ctx = Gdx.app as android.content.Context
                var win = 0L
                for ((type, amt) in rouletteBets) win += Roulette.payout(resultNum, type, amt)
                rouletteBets.clear()
                rouletteChips.clear()
                Sfx.play("ball")
                updateResTexture(resultNum)
                if (win > 0) {
                    Bank3D.add(ctx, win)
                    celebrate(0f, 1.3f, -5f)
                    Sfx.play("bigwin")
                } else {
                    Sfx.play("lose", 0.7f)
                }
                onMsg?.invoke(
                    if (win > 0) "ВЫПАЛО $resultNum — ВЫИГРЫШ $win" else "ВЫПАЛО $resultNum — ПРОИГРЫШ",
                    if (win > 0) 0xFF00E5B0.toInt() else 0xFFFF5252.toInt()
                )
                uiDirty = true
            }
        } else {
            wheelAngle += dt * 20f
        }
        val seg = 360f / 37f
        wheel.transform.idt()
        wheel.transform.translate(0f, 1.06f, -5f)
        wheel.transform.rotate(Vector3.X, 58f)
        wheel.transform.rotate(Vector3.Y, wheelAngle)

        val ballLocal = if (spinT >= 0f) {
            val t = (spinT / 5.5f).coerceIn(0f, 1f)
            val e4 = 1f - (1f - t) * (1f - t) * (1f - t) * (1f - t)
            sectorAngle(pocketIndex) + 1080f * (e4 - 1f)
        } else {
            time * 240f
        }
        val ballR = if (spinT >= 0f) 0.85f - 0.16f * ((spinT / 5.5f).coerceIn(0f, 1f)) else 0.72f
        val ba = MathUtils.degreesToRadians * ballLocal
        tmp.setToTranslation(MathUtils.cos(ba) * ballR, 0.10f, MathUtils.sin(ba) * ballR)
        ball.transform.set(wheel.transform)
        ball.transform.mul(tmp)
    }

    private fun sectorAngle(i: Int): Float = i * (360f / 37f) + (360f / 37f) / 2f

    private fun updateBlackjack(dt: Float) {
        if (bjPhase == 1 && bjAi) {
            bjTimer -= dt
            if (bjTimer <= 0) {
                when (bjAiAction()) {
                    "hit" -> { bjHit(); bjTimer = 0.7f }
                    "double" -> {
                        if (bjPlayer.size == 2 && bjBet <= Bank3D.balance(Gdx.app as android.content.Context)) bjDbl()
                        else { bjHit(); bjTimer = 0.7f }
                    }
                    else -> bjStand()
                }
            }
        } else if (bjPhase == 2) {
            bjTimer -= dt
            if (bjTimer <= 0) bjDealerTurn()
        }
    }

    private fun updateSlots(dt: Float) {
        if (slotsSpinning) {
            slotsTime += dt
            var allStopped = true
            for (i in 0..2) {
                if (slotsTime < drumStopAt[i]) {
                    drumAngles[i] += drumSpeeds[i] * dt
                    allStopped = false
                } else {
                    if (!drumStopped[i]) {
                        drumStopped[i] = true
                        Sfx.play("reel", 0.8f)
                    }
                    val final = -drumTarget[i] * 60f
                    var cur = drumAngles[i]
                    var delta = final - cur
                    while (delta > 180f) delta -= 360f
                    while (delta < -180f) delta += 360f
                    if (kotlin.math.abs(delta) > 1f) {
                        drumAngles[i] = cur + delta * MathUtils.clamp(dt * 6f, 0f, 1f)
                        allStopped = false
                    } else {
                        drumAngles[i] = final
                    }
                }
            }
            if (allStopped) {
                slotsSpinning = false
                slotsEvaluate()
                if (slotsAuto) slotsAutoTimer = 0.8f
                uiDirty = true
            }
        } else if (slotsAuto) {
            slotsAutoTimer -= dt
            if (slotsAutoTimer <= 0) slotsSpin()
        } else {
            drumAngles[1] += 22f * dt
        }
        for (m in 0..2) {
            val z0 = -3f + m * 3f
            for (r in 0..2) {
                val idx = m * 3 + r
                val ang = if (m == slotsMachine) drumAngles[r] else idleAngles[idx]
                drums[idx].transform.idt()
                drums[idx].transform.translate(6.35f, 1.3f, z0 + (r - 1) * 0.42f)
                drums[idx].transform.rotate(Vector3.X, 90f)
                drums[idx].transform.rotate(Vector3.Y, ang)
            }
        }
        if (!slotsSpinning) {
            for (idx in 0..8) {
                if (idx / 3 == slotsMachine) continue
                idleAngles[idx] += 18f * dt
            }
        }
    }

    private fun updateCrash(dt: Float) {
        if (crashPhase == 1) {
            crashT += dt
            crashTexTimer -= dt
            if (crashTexTimer <= 0) {
                crashTexTimer = 0.3f
                updateCrashTexture("x" + String.format("%.2f", crashMult()), 0xFF00E5B0.toInt())
            }
            if (crashAi && crashMult() >= crashThreshold) {
                crashCashout()
                uiDirty = true
            } else if (crashMult() >= crashAt) {
                crashPhase = 0
                shakeT = 0.5f
                crashMsg = "ВЗРЫВ НА x" + String.format("%.2f", crashAt) + " — ПРОИГРЫШ"
                Sfx.play("lose")
                updateCrashTexture("ВЗРЫВ", 0xFFFF5252.toInt())
                onMsg?.invoke(crashMsg, 0xFFFF5252.toInt())
                uiDirty = true
            }
        }
    }

    private fun easeInOutCubic(t: Float): Float {
        val u = -2f * t + 2f
        return if (t < 0.5f) 4f * t * t * t else 1f - u * u * u / 2f
    }

    private fun updateCameraAndWalk(dt: Float) {
        if (state == 1 || state == 3) {
            transT += dt / 1.7f
            val t = transT.coerceIn(0f, 1f)
            val e = easeInOutCubic(t)
            val lift = MathUtils.sin(MathUtils.degreesToRadians * 180f * t) * 0.85f
            cam.position.set(
                camFrom.x + (camTo.x - camFrom.x) * e,
                camFrom.y + (camTo.y - camFrom.y) * e + lift,
                camFrom.z + (camTo.z - camFrom.z) * e
            )
            lookCur.set(
                lookFrom.x + (lookTo.x - lookFrom.x) * e,
                lookFrom.y + (lookTo.y - lookFrom.y) * e,
                lookFrom.z + (lookTo.z - lookFrom.z) * e
            )
            if (t >= 1f) {
                state = if (state == 1) 2 else 0
                if (state == 0) {
                    lookCur.set(walkPos.x - MathUtils.sin(MathUtils.degreesToRadians * yaw), 1.5f,
                        walkPos.z - MathUtils.cos(MathUtils.degreesToRadians * yaw))
                }
                onState?.invoke()
            }
        } else if (state == 2) {
            val st = playStation
            if (st != null) {
                val sway = MathUtils.sin(time * 0.5f) * 0.03f
                cam.position.set(st.viewPos.x + sway, st.viewPos.y + MathUtils.sin(time * 0.8f) * 0.02f, st.viewPos.z)
                lookCur.set(st.viewLook)
            }
        } else {
            if (movePointer != -1 && moveVec.len2() > 4f) {
                val my = -moveVec.y / 160f
                val mx = moveVec.x / 160f
                val yr = MathUtils.degreesToRadians * yaw
                val fx = -MathUtils.sin(yr)
                val fz = -MathUtils.cos(yr)
                val rx = -fz
                val rz = fx
                val speed = 3.4f
                walkPos.x += (fx * my + rx * mx) * speed * dt
                walkPos.z += (fz * my + rz * mx) * speed * dt
                walkPos.x = MathUtils.clamp(walkPos.x, -11f, 11f)
                walkPos.z = MathUtils.clamp(walkPos.z, -11f, 11f)
                for (st in stations) {
                    val dx = walkPos.x - st.pos.x
                    val dz = walkPos.z - st.pos.z
                    val d2 = dx * dx + dz * dz
                    if (d2 < 2.2f * 2.2f && d2 > 0.0001f) {
                        val d = kotlin.math.sqrt(d2)
                        walkPos.x = st.pos.x + dx / d * 2.2f
                        walkPos.z = st.pos.z + dz / d * 2.2f
                    }
                }
                for (c in decorColliders) {
                    val dx = walkPos.x - c.x
                    val dz = walkPos.z - c.y
                    val d2 = dx * dx + dz * dz
                    if (d2 < c.z * c.z && d2 > 0.0001f) {
                        val d = kotlin.math.sqrt(d2)
                        walkPos.x = c.x + dx / d * c.z
                        walkPos.z = c.y + dz / d * c.z
                    }
                }
                for (n in npcs) {
                    val b = n.parts.firstOrNull()?.base ?: continue
                    val dx = walkPos.x - b.x
                    val dz = walkPos.z - b.z
                    val d2 = dx * dx + dz * dz
                    if (d2 < 0.35f * 0.35f && d2 > 0.0001f) {
                        val d = kotlin.math.sqrt(d2)
                        walkPos.x = b.x + dx / d * 0.35f
                        walkPos.z = b.z + dz / d * 0.35f
                    }
                }
            }
            cam.position.set(walkPos.x, 1.55f, walkPos.z)
            val pr = MathUtils.degreesToRadians * pitch
            lookCur.set(
                walkPos.x - MathUtils.sin(MathUtils.degreesToRadians * yaw) * MathUtils.cos(pr) * 10f,
                1.55f + MathUtils.sin(pr) * 10f,
                walkPos.z - MathUtils.cos(MathUtils.degreesToRadians * yaw) * MathUtils.cos(pr) * 10f
            )
            checkNear()
        }
        if (shakeT > 0f) {
            val k = shakeT / 0.5f
            cam.position.add(
                (Random.nextFloat() - 0.5f) * 0.25f * k,
                (Random.nextFloat() - 0.5f) * 0.25f * k,
                (Random.nextFloat() - 0.5f) * 0.25f * k
            )
        }
        cam.lookAt(lookCur)
        cam.up.set(0f, 1f, 0f)
        cam.update()
    }

    private var lastNear: Station? = null

    private fun checkNear() {
        var best: Station? = null
        var bestD = 3.4f
        for (st in stations) {
            val dx = walkPos.x - st.pos.x
            val dz = walkPos.z - st.pos.z
            val d = kotlin.math.sqrt(dx * dx + dz * dz)
            if (d < bestD) {
                bestD = d
                best = st
            }
        }
        if (best !== lastNear) {
            lastNear = best
            onNear?.invoke(best?.name, best?.play)
        }
    }
}
