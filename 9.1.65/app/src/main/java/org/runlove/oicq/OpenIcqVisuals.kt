package org.runlove.oicq

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush

@Composable
internal fun AppBackdrop(dark: Boolean, modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val motion = rememberInfiniteTransition(label = "HyperCeiler background").animateFloat(
        0f, 120f, infiniteRepeatable(tween(120_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "Shader time",
    )
    if (Build.VERSION.SDK_INT >= 33) {
        val material = remember(resources, dark) {
            runCatching {
                HyperCeilerMaterial(dark, resources.openRawResource(R.raw.hyperceiler_bg_frag).bufferedReader().use { it.readText() })
            }.onFailure { android.util.Log.w("OpenICQ", "HyperCeiler shader unavailable", it) }.getOrNull()
        }
        if (material != null) {
            Canvas(modifier.background(if (dark) Color(0xff060714) else Color.White)) {
                if (size.width <= 0 || size.height <= 0) return@Canvas
                material.draw(size.width, size.height, motion.value)
                drawRect(material.brush)
            }
            return
        }
    }
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(if (!dark) listOf(Color(0xffeee7ff), Color(0xfffbe7f2), Color(0xffe7efff)) else listOf(Color(0xff222048), Color(0xff111e56), Color(0xff060714))))
    }
}

// The resource is the unmodified HyperCeiler AGSL. Only Android/Compose binding lives here.
@androidx.annotation.RequiresApi(33)
private class HyperCeilerMaterial(private val dark: Boolean, source: String) {
    private val shader = RuntimeShader(source)
    val brush = ShaderBrush(shader)
    private val colors = FloatArray(16)
    private val palettes = if (!dark) arrayOf(
        floatArrayOf(1f,.9f,.94f,1f, 1f,.84f,.89f,1f, .97f,.73f,.82f,1f, .64f,.65f,.98f,1f),
        floatArrayOf(.58f,.74f,1f,1f, 1f,.9f,.93f,1f, .74f,.76f,1f,1f, .97f,.77f,.84f,1f),
        floatArrayOf(.98f,.86f,.9f,1f, .6f,.73f,.98f,1f, .92f,.93f,1f,1f, .56f,.69f,1f,1f),
    ) else arrayOf(
        floatArrayOf(.07f,.15f,.79f,.5f, .62f,.21f,.67f,.5f, .06f,.25f,.84f,.5f, 0f,.2f,.78f,.5f),
        floatArrayOf(.2f,.06f,.88f,.4f, .3f,.14f,.55f,.5f, 0f,.64f,.96f,.5f, .11f,.16f,.83f,.4f),
        floatArrayOf(.07f,.15f,.79f,.5f, .62f,.21f,.67f,.5f, .06f,.25f,.84f,.5f, 0f,.2f,.78f,.5f),
        floatArrayOf(.58f,.3f,.74f,.4f, .27f,.18f,.6f,.5f, .66f,.26f,.62f,.5f, .12f,.16f,.7f,.6f),
    )
    init {
        val empty = RuntimeShader("half4 main(float2 p) { return half4(0.0); }")
        shader.setInputShader("uTex", empty)
        shader.setInputShader("uTexBitmap", empty)
        shader.setFloatUniform("uTexWH", 1f, 1f)
        shader.setFloatUniform("uPoints", floatArrayOf(.8f,.2f,1f, .8f,.9f,1f, .2f,.9f,1f, .2f,.2f,1f))
        shader.setFloatUniform("uTranslateY", 0f)
        shader.setFloatUniform("uAlphaMulti", 1f)
        shader.setFloatUniform("uNoiseScale", 1.5f)
        shader.setFloatUniform("uPointOffset", if (dark) .4f else .2f)
        shader.setFloatUniform("uPointRadiusMulti", 1f)
        shader.setFloatUniform("uSaturateOffset", if (dark) .17f else .2f)
        shader.setFloatUniform("uLightOffset", if (dark) 0f else .1f)
        shader.setFloatUniform("uAlphaOffset", .5f)
        shader.setFloatUniform("uShadowColorMulti", .3f)
        shader.setFloatUniform("uShadowColorOffset", .3f)
        shader.setFloatUniform("uShadowNoiseScale", 5f)
        shader.setFloatUniform("uShadowOffset", .01f)
    }

    fun draw(w: Float, h: Float, time: Float) {
        shader.setFloatUniform("uBound", 0f, 0f, 1f, 1f)
        shader.setFloatUniform("uResolution", w, h)
        shader.setFloatUniform("uAnimTime", time)
        // Original 8s color period switches at each half-cycle. Compose supplies the easing.
        val interval = if (dark) 4f else 2.5f
        val step = (time / interval).toInt()
        val progress = ((time - step * interval) / .85f).coerceIn(0f, 1f)
        val eased = FastOutSlowInEasing.transform(progress)
        val from = palettes[step % palettes.size]
        val to = palettes[(step + 1) % palettes.size]
        for (i in colors.indices) colors[i] = from[i] + (to[i] - from[i]) * eased
        shader.setFloatUniform("uColors", colors)
    }
}

@Composable
internal fun AboutLinks(dark: Boolean, version: String) {
    val context = LocalContext.current
    fun visit(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, AboutCopy.网页打开失败, Toast.LENGTH_SHORT).show()
        }
    }
    val colors = MiuixTheme.colorScheme
    val ink = colors.onBackground
    val cardColors = CardDefaults.defaultColors(color = if (dark) Color.White.copy(alpha = .12f) else Color.White)
    val heroHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .59f).coerceIn(245.dp, 530.dp)
    Column(Modifier.fillMaxWidth().heightIn(min = heroHeight), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        androidx.compose.ui.viewinterop.AndroidView(factory = { ctx -> android.widget.ImageView(ctx).apply {
            setImageResource(R.mipmap.ic_launcher); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        } }, modifier = Modifier.size(90.dp))
        Spacer(Modifier.height(14.dp))
        Text(HomeCopy.主页标题, color = ink, fontSize = 36.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(version, color = ink.copy(alpha = .62f), fontSize = 16.sp)
    }
    Card(Modifier.fillMaxWidth(), colors = cardColors) {
        BasicComponent(title = AboutCopy.作者, summary = AboutCopy.作者说明,
            startAction = {
                Image(painterResource(R.drawable.run_avatar), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(end = 16.dp).size(58.dp).clip(CircleShape))
            }, endActions = { AboutArrow() }, onClick = { visit("https://arunsweb.com/") })
    }
    Text(AboutCopy.感谢标题, modifier = Modifier.padding(start = 12.dp, top = 8.dp), fontSize = 14.sp,
        color = ink.copy(alpha = .75f))
    Card(Modifier.fillMaxWidth(), colors = cardColors) {
        AboutCopy.感谢项目.forEach { (name, url) ->
            BasicComponent(title = name, endActions = { AboutArrow() }, onClick = { visit(url) })
        }
    }
    LicenseEntry(cardColors)
}

@Composable
private fun AboutArrow() {
    val color = MiuixTheme.colorScheme.onSurface.copy(alpha = .48f)
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val middle = Offset(.66f * w, .5f * h)
        drawLine(color, Offset(.35f * w, .19f * h), middle, 1.8.dp.toPx(), StrokeCap.Round)
        drawLine(color, middle, Offset(.35f * w, .81f * h), 1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun NavigationGlyph(index: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.width / 24f
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        val line = 1.8f * u
        when (index) {
            0 -> {
                val path = Path().apply {
                    moveTo(3f*u, 10f*u); lineTo(12f*u, 3f*u); lineTo(21f*u, 10f*u)
                    lineTo(21f*u, 20f*u); lineTo(3f*u, 20f*u); close()
                }
                drawPath(path, color, style = Stroke(line))
                drawLine(color, p(10f, 16f), p(14f, 16f), line, StrokeCap.Round)
            }
            1 -> {
                for ((y, x) in listOf(8f to 9f, 16f to 15f)) {
                    drawLine(color, p(3f, y), p(x - 3f, y), line, StrokeCap.Round)
                    drawCircle(color, 2.6f*u, p(x, y), style = Stroke(line))
                    drawLine(color, p(x + 3f, y), p(21f, y), line, StrokeCap.Round)
                }
            }
            else -> {
                drawCircle(color, 9f*u, p(12f, 12f), style = Stroke(line))
                drawCircle(color, u, p(12f, 8f))
                drawLine(color, p(12f, 11f), p(12f, 16f), line, StrokeCap.Round)
            }
        }
    }
}
