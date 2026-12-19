package app.taiga

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private data class ExplodeSpec(
    val id: String,
    val label: String?,
    val hints: List<String>,
    val restCenterX: Float,
    val restCenterY: Float = 0f,
    val restCenterZ: Float = 0f,
    val offsetX: Float,
    val offsetY: Float = 0f,
    val offsetZ: Float = 0f,
    val delay: Float,
    val twistDeg: Float = 0f,
    val stretchX: Float = 0f,
    val labelUp: Boolean = true,
)

private val AXIOM_SPECS = listOf(
    ExplodeSpec("push_button",   "BUTTON",  listOf("push_button", "clicker"),   -0.067f, 0f, 0f, -0.046f,  0.000f,  0.000f, 0.24f, twistDeg = 22f, labelUp = true),
    ExplodeSpec("rear_cap",      null,      listOf("rear_cap"),                 -0.061f, 0f, 0f, -0.026f,  0.000f,  0.000f, 0.16f),
    ExplodeSpec("clip_screw",    null,      listOf("clip_screw"),               -0.049f, 0f, 0.006f, -0.012f,  0.024f,  0.014f, 0.30f, twistDeg = 40f),
    ExplodeSpec("pocket_clip",   "CLIP",    listOf("pocket_clip", "clip"),      -0.031f, 0f, 0.007f, -0.008f,  0.015f,  0.010f, 0.20f, labelUp = true),
    ExplodeSpec("upper_barrel",  "BARREL",  listOf("upper_barrel", "barrel"),   -0.018f, 0f, 0f, -0.010f,  0.000f,  0.000f, 0.00f, labelUp = false),
    ExplodeSpec("lower_grip",    "GRIP",    listOf("lower_grip", "grip"),        0.036f, 0f, 0f,  0.016f,  0.000f,  0.000f, 0.08f, labelUp = true),
    ExplodeSpec("refill",        "REFILL",  listOf("refill"),                    0.024f, 0f, 0f,  0.010f, -0.016f,  0.000f, 0.14f, labelUp = false),
    ExplodeSpec("refill_spring", "SPRING",  listOf("refill_spring", "spring"),   0.053f, 0f, 0f,  0.040f,  0.000f,  0.000f, 0.20f, stretchX = 0.22f, labelUp = true),
    ExplodeSpec("tip_cone",      "TIP",     listOf("tip_cone", "cone"),          0.063f, 0f, 0f,  0.062f,  0.000f,  0.000f, 0.26f, labelUp = false),
)

private fun easePart(progress: Float, delay: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val span = (1f - delay).coerceAtLeast(0.05f)
    val localT = ((p - delay) / span).coerceIn(0f, 1f)
    return localT * localT * (3f - 2f * localT)
}

@Composable
fun PenDiagram(modifier: Modifier = Modifier, ink: Color = Black) {
    val context = LocalContext.current
    val hasGlb = remember(context) { assetExists(context, "pen_exploded.glb") }
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

    var scrollProgress by remember { mutableFloatStateOf(0f) }
    var tapOverride by remember { mutableStateOf<Boolean?>(null) }
    var useFallback2D by remember { mutableStateOf(!hasGlb) }
    var yaw by remember { mutableFloatStateOf(0.24f) }
    var pitch by remember { mutableFloatStateOf(0.22f) }

    val anim = remember { Animatable(0f) }
    val target = when (val ov = tapOverride) {
        true -> 1f
        false -> 0f
        null -> scrollProgress
    }
    LaunchedEffect(target) {
        anim.animateTo(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
        )
    }
    val e = anim.value

    Column(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val y = coords.positionInWindow().y
                val h = coords.size.height.toFloat()
                val center = y + h * 0.5f
                // Smoothly explode as the pen enters the middle of the viewport
                val startY = screenHeightPx * 0.88f
                val endY = screenHeightPx * 0.36f
                val raw = ((startY - center) / (startY - endY).coerceAtLeast(1f)).coerceIn(0f, 1f)
                scrollProgress = raw
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(380f / 250f),
        ) {
            if (!useFallback2D) {
                FilamentPenViewport(
                    progress = e,
                    yaw = yaw,
                    pitch = pitch,
                    onOrbitDelta = { dx, dy ->
                        yaw -= dx * 0.007f
                        pitch = (pitch + dy * 0.005f).coerceIn(-0.85f, 0.85f)
                    },
                    onToggleExplode = {
                        tapOverride = when (tapOverride) {
                            null -> e < 0.5f
                            true -> false
                            false -> true
                        }
                    },
                    onFallbackNeeded = { useFallback2D = true },
                    modifier = Modifier.fillMaxSize(),
                )
                FloatingPartLabelsOverlay(
                    progress = e,
                    yaw = yaw,
                    pitch = pitch,
                    ink = ink,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Fallback2DPenCanvas(
                    e = e,
                    ink = ink,
                    onToggle = {
                        tapOverride = !(tapOverride ?: (e >= 0.5f))
                    },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            "Scroll to explode · Drag to inspect",
            style = sans(600, 11.sp, ink.copy(alpha = 0.45f), tracking = 0.3.sp),
        )
    }
}

@Composable
private fun FloatingPartLabelsOverlay(
    progress: Float,
    yaw: Float,
    pitch: Float,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = sans(800, 9.sp, ink, tracking = 1.1.sp)

    Canvas(modifier) {
        val labelAlpha = ((progress - 0.35f) / 0.55f).coerceIn(0f, 1f)
        if (labelAlpha <= 0.01f) return@Canvas

        val w = size.width
        val h = size.height
        val aspect = w / h.coerceAtLeast(1f)
        val fovRad = 34.0 * PI / 180.0
        val f = (1.0 / tan(fovRad * 0.5)).toFloat()

        val radius = 0.25f + 0.11f * progress
        val camYaw = yaw + 0.12f * progress
        val camPitch = pitch - 0.04f * progress

        val eyeX = cos(camPitch) * sin(camYaw) * radius
        val eyeY = sin(camPitch) * radius
        val eyeZ = cos(camPitch) * cos(camYaw) * radius

        // Camera basis vectors looking at (0, 0, 0)
        val fwdLen = sqrt(eyeX * eyeX + eyeY * eyeY + eyeZ * eyeZ).coerceAtLeast(1e-5f)
        val fx = -eyeX / fwdLen
        val fy = -eyeY / fwdLen
        val fz = -eyeZ / fwdLen

        // right = normalize(cross(fwd, up(0,1,0))) = (-fz, 0, fx)
        var rx = -fz
        var ry = 0f
        var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen
        rz /= rLen

        // camUp = cross(right, fwd)
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        val stemPx = 22.dp.toPx()

        for (spec in AXIOM_SPECS) {
            val label = spec.label ?: continue
            val eased = easePart(progress, spec.delay)
            val wx = spec.restCenterX + spec.offsetX * eased
            val wy = spec.restCenterY + spec.offsetY * eased
            val wz = spec.restCenterZ + spec.offsetZ * eased

            val dx = wx - eyeX
            val dy = wy - eyeY
            val dz = wz - eyeZ

            val cx = dx * rx + dy * ry + dz * rz
            val cy = dx * ux + dy * uy + dz * uz
            val cz = dx * fx + dy * fy + dz * fz
            if (cz <= 0.02f) continue

            val ndcX = (cx * f / aspect) / cz
            val ndcY = (cy * f) / cz
            val sx = (ndcX * 0.5f + 0.5f) * w
            val sy = (0.5f - ndcY * 0.5f) * h
            if (sx < 0f || sx > w || sy < 0f || sy > h) continue

            val anchorY = if (spec.labelUp) (sy - stemPx).coerceAtLeast(14.dp.toPx())
            else (sy + stemPx).coerceAtMost(h - 14.dp.toPx())

            drawLine(
                color = ink.copy(alpha = 0.35f * labelAlpha),
                start = Offset(sx, sy),
                end = Offset(sx, anchorY),
                strokeWidth = 1.dp.toPx(),
            )
            drawCircle(
                color = Orange.copy(alpha = 0.85f * labelAlpha),
                radius = 2.dp.toPx(),
                center = Offset(sx, sy),
            )

            val layout = measurer.measure(label, labelStyle.copy(color = ink.copy(alpha = 0.85f * labelAlpha)))
            val tx = (sx - layout.size.width * 0.5f).coerceIn(2.dp.toPx(), w - layout.size.width - 2.dp.toPx())
            val ty = if (spec.labelUp) anchorY - layout.size.height - 3.dp.toPx() else anchorY + 3.dp.toPx()
            drawText(layout, topLeft = Offset(tx, ty))
        }
    }
}

@Composable
private fun FilamentPenViewport(
    progress: Float,
    yaw: Float,
    pitch: Float,
    onOrbitDelta: (Float, Float) -> Unit,
    onToggleExplode: () -> Unit,
    onFallbackNeeded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val latestProgress = remember { mutableFloatStateOf(progress) }
    latestProgress.value = progress
    val latestYaw = remember { mutableFloatStateOf(yaw) }
    latestYaw.value = yaw
    val latestPitch = remember { mutableFloatStateOf(pitch) }
    latestPitch.value = pitch

    var controller by remember { mutableStateOf<FilamentPenController?>(null) }

    DisposableEffect(Unit) {
        onDispose { controller?.destroy() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PenTextureView(
                context = ctx,
                onOrbitDelta = onOrbitDelta,
                onTap = onToggleExplode,
                onReady = { surface, textureView ->
                    try {
                        val ctrl = FilamentPenController(context, textureView, surface)
                        controller = ctrl
                        textureView.rendererCallback = {
                            ctrl.renderFrame(
                                progress = latestProgress.value,
                                yaw = latestYaw.value,
                                pitch = latestPitch.value,
                            )
                        }
                    } catch (t: Throwable) {
                        Log.e("PenDiagram", "Filament init failed; falling back to 2D", t)
                        onFallbackNeeded()
                    }
                },
            )
        },
        update = { view ->
            view.requestRender()
        },
    )
}

private class PenTextureView(
    context: Context,
    private val onOrbitDelta: (Float, Float) -> Unit,
    private val onTap: () -> Unit,
    private val onReady: (Surface, PenTextureView) -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {

    var rendererCallback: (() -> Unit)? = null
    private var surface: Surface? = null
    private var lastX = 0f
    private var lastY = 0f

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap()
            return true
        }
    })

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (surface?.isValid == true) {
                rendererCallback?.invoke()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                // Only capture horizontal orbit drags; let vertical swipes scroll the page
                if (kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.15f) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onOrbitDelta(dx, dy)
                }
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    fun requestRender() {
        if (surface?.isValid == true) {
            rendererCallback?.invoke()
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val s = Surface(st)
        surface = s
        onReady(s, this)
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        rendererCallback?.invoke()
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
}

private class FilamentPenController(
    context: Context,
    private val textureView: TextureView,
    surface: Surface,
) {
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camera: Camera
    private val swapChain: SwapChain
    private val assetLoader: AssetLoader
    private val materialProvider: MaterialProvider
    private val resourceLoader: ResourceLoader
    private val asset: FilamentAsset
    private val baseTransforms = HashMap<Int, FloatArray>()
    private val matchedEntities = HashMap<String, List<Int>>()
    private val keyLight: Int
    private val rimLight: Int

    init {
        Filament.init()
        Gltfio.init()

        engine = Engine.create()
        renderer = engine.createRenderer()
        val clearOpts = renderer.clearOptions
        clearOpts.clear = true
        clearOpts.clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        renderer.clearOptions = clearOpts

        scene = engine.createScene()
        keyLight = engine.entityManager.create()
        rimLight = engine.entityManager.create()
        camera = engine.createCamera(engine.entityManager.create())
        view = engine.createView().apply {
            this.camera = this@FilamentPenController.camera
            this.scene = this@FilamentPenController.scene
            ambientOcclusionOptions = View.AmbientOcclusionOptions().apply { enabled = true }
            blendMode = View.BlendMode.TRANSLUCENT
        }
        swapChain = engine.createSwapChain(surface)

        // Transparent backdrop so Compose Paper shows through seamlessly
        scene.skybox = null
        scene.indirectLight = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(0.92f, 0.91f, 0.90f))
            .intensity(24_000f)
            .build(engine)

        // Key directional light (warm-neutral top-front-right)
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.98f, 0.94f)
            .intensity(120_000f)
            .direction(-0.40f, -0.78f, -0.48f)
            .castShadows(true)
            .build(engine, keyLight)
        scene.addEntity(keyLight)

        // Rim directional light (cool highlight from behind-left for metallic edge separation)
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.86f, 0.92f, 1.0f)
            .intensity(65_000f)
            .direction(0.55f, 0.35f, 0.75f)
            .castShadows(false)
            .build(engine, rimLight)
        scene.addEntity(rimLight)

        materialProvider = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materialProvider, engine.entityManager)
        resourceLoader = ResourceLoader(engine)

        val bytes = context.assets.open("pen_exploded.glb").use { it.readBytes() }
        val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() }
        asset = assetLoader.createAsset(buf) ?: error("Failed to parse pen_exploded.glb")
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        scene.addEntities(asset.entities)

        val tm = engine.transformManager
        for (spec in AXIOM_SPECS) {
            val matches = asset.entities.filter { entity ->
                val n = asset.getName(entity)?.lowercase().orEmpty()
                n.isNotBlank() && spec.hints.any { h -> n == h || n.contains(h) }
            }
            matchedEntities[spec.id] = matches
            matches.forEach { entity ->
                val inst = tm.getInstance(entity)
                if (inst != 0) {
                    val m = FloatArray(16)
                    tm.getTransform(inst, m)
                    baseTransforms[entity] = m
                }
            }
        }
    }

    fun renderFrame(progress: Float, yaw: Float, pitch: Float) {
        val w = textureView.width.coerceAtLeast(1)
        val h = textureView.height.coerceAtLeast(1)
        view.viewport = Viewport(0, 0, w, h)
        camera.setProjection(34.0, w.toDouble() / h.toDouble(), 0.01, 5.0, Camera.Fov.VERTICAL)

        val radius = 0.25f + 0.11f * progress
        val camYaw = yaw + 0.12f * progress
        val camPitch = pitch - 0.04f * progress
        val eyeX = cos(camPitch) * sin(camYaw) * radius
        val eyeY = sin(camPitch) * radius
        val eyeZ = cos(camPitch) * cos(camYaw) * radius
        camera.lookAt(eyeX.toDouble(), eyeY.toDouble(), eyeZ.toDouble(), 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

        applyExplosion(progress)

        if (renderer.beginFrame(swapChain, 0L)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    private fun applyExplosion(progress: Float) {
        val tm = engine.transformManager
        for (spec in AXIOM_SPECS) {
            val eased = easePart(progress, spec.delay)
            val rad = (spec.twistDeg * eased * PI / 180.0).toFloat()
            val c = cos(rad)
            val s = sin(rad)
            val sx = 1f + spec.stretchX * eased

            val rotScale = floatArrayOf(
                sx, 0f, 0f, 0f,
                0f, c, -s, 0f,
                0f, s, c, 0f,
                0f, 0f, 0f, 1f,
            )

            for (entity in matchedEntities[spec.id].orEmpty()) {
                val base = baseTransforms[entity] ?: continue
                val inst = tm.getInstance(entity)
                if (inst == 0) continue
                val out = FloatArray(16)
                multiplyMat4(base, rotScale, out)
                out[12] += spec.offsetX * eased
                out[13] += spec.offsetY * eased
                out[14] += spec.offsetZ * eased
                tm.setTransform(inst, out)
            }
        }
    }

    private fun multiplyMat4(a: FloatArray, b: FloatArray, out: FloatArray) {
        for (col in 0..3) {
            val cOff = col * 4
            for (row in 0..3) {
                out[cOff + row] =
                    a[row] * b[cOff] +
                    a[4 + row] * b[cOff + 1] +
                    a[8 + row] * b[cOff + 2] +
                    a[12 + row] * b[cOff + 3]
            }
        }
    }

    fun destroy() {
        resourceLoader.asyncCancelLoad()
        resourceLoader.evictResourceData()
        assetLoader.destroyAsset(asset)
        assetLoader.destroy()
        materialProvider.destroy()
        engine.entityManager.destroy(keyLight)
        engine.entityManager.destroy(rimLight)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(camera.entity)
        engine.destroySwapChain(swapChain)
        engine.destroy()
    }
}

private fun assetExists(context: Context, name: String): Boolean =
    runCatching { context.assets.open(name).close(); true }.getOrDefault(false)

@Composable
private fun Fallback2DPenCanvas(e: Float, ink: Color, onToggle: () -> Unit) {
    val measurer = rememberTextMeasurer()
    val labelStyle = sans(800, 9.sp, ink, tracking = 1.sp)
    val parts = remember {
        listOf(
            Triple("CLICKER", 118f to 14f, 6f),
            Triple("BARREL", 132f to 80f, 34f),
            Triple("SPRING", 146f to 40f, 130f),
            Triple("REFILL", 172f to 85f, 186f),
            Triple("CONE AND TIP", 212f to 60f, 287f),
        )
    }

    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onToggle() } }) {
        val s = size.width / 380f
        val cy = 115f
        val th = 15f
        fun px(x: Float) = x * s
        fun at(idx: Int): Float {
            val (_, span, x1) = parts[idx]
            return span.first + (x1 - span.first) * e
        }

        drawLine(
            ink.copy(alpha = 0.35f * e),
            Offset(0f, px(cy)),
            Offset(size.width, px(cy)),
            strokeWidth = 1f * s,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * s, 5f * s)),
        )

        val barrelX = at(1)
        drawRoundRect(Paper, Offset(px(barrelX), px(cy - th)), Size(px(80f), px(2 * th)), CornerRadius(px(6f)))
        drawRoundRect(ink, Offset(px(barrelX), px(cy - th)), Size(px(80f), px(2 * th)), CornerRadius(px(6f)), style = Stroke(2f * s))

        val btnX = at(0)
        drawRoundRect(Orange, Offset(px(btnX), px(cy - 8f)), Size(px(14f), px(16f)), CornerRadius(px(4f)))
        drawRoundRect(ink, Offset(px(btnX), px(cy - 8f)), Size(px(14f), px(16f)), CornerRadius(px(4f)), style = Stroke(2f * s))

        val sprX = at(2)
        val spring = Path().apply {
            moveTo(px(sprX), px(cy))
            for (i in 1..8) lineTo(px(sprX + 40f * i / 8f), px(cy + if (i % 2 == 1) -9f else 9f))
            lineTo(px(sprX + 40f), px(cy))
        }
        drawPath(spring, ink, style = Stroke(1.6f * s))

        val rfX = at(3)
        drawRect(Orange, Offset(px(rfX), px(cy - 3f)), Size(px(85f), px(6f)))
        drawRect(ink, Offset(px(rfX), px(cy - 3f)), Size(px(85f), px(6f)), style = Stroke(1.4f * s))

        val cnX = at(4)
        val cone = Path().apply {
            moveTo(px(cnX), px(cy - th))
            lineTo(px(cnX + 52f), px(cy - 4f))
            lineTo(px(cnX + 60f), px(cy))
            lineTo(px(cnX + 52f), px(cy + 4f))
            lineTo(px(cnX), px(cy + th))
            close()
        }
        drawPath(cone, Paper)
        drawPath(cone, ink, style = Stroke(2f * s))

        parts.forEachIndexed { i, (label, span, _) ->
            val mid = at(i) + span.second / 2f
            val up = i % 2 == 0
            val a = e * e
            val y0 = if (up) cy - th - 4f else cy + th + 4f
            val y1 = if (up) 52f else 174f
            drawLine(ink.copy(alpha = 0.6f * a), Offset(px(mid), px(y0)), Offset(px(mid), px(y1)), strokeWidth = 1f * s)
            val t = measurer.measure(label, labelStyle.copy(color = ink.copy(alpha = a)))
            val tx = (px(mid) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
            drawText(t, topLeft = Offset(tx, if (up) px(y1) - t.size.height - 2f else px(y1) + 2f))
        }
    }
}
