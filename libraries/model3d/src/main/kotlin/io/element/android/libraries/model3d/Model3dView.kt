/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.model3d

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.min

/** A point cloud or 3D model, to turn around. It turns slowly by itself until it's touched, which shows that it isn't a picture. */
@Composable
fun Model3dViewer(scene: Model3dScene, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { Model3dSurface(it, scene) },
        onRelease = { it.onPause() },
        modifier = modifier,
    )
}

private const val VERTEX = """#version 300 es
uniform mat4 view;
uniform float size;
in vec3 position;
in vec3 color;
out vec3 tint;
out vec3 place;
void main() {
    gl_Position = view * vec4(position, 1.0);
    gl_PointSize = clamp(size / gl_Position.w, 1.5, 24.0);
    tint = color;
    place = position;
}"""

private const val FRAGMENT = """#version 300 es
precision highp float;
uniform bool isMesh;
uniform vec3 eye;
in vec3 tint;
in vec3 place;
out vec4 result;
void main() {
    if (isMesh) {
        // Each triangle as light as it faces the viewer, which needs nothing but its corners.
        vec3 normal = normalize(cross(dFdx(place), dFdy(place)));
        float light = abs(dot(normal, normalize(eye - place)));
        result = vec4(tint * (0.25 + 0.75 * light), 1.0);
    } else {
        // Round points.
        vec2 from = gl_PointCoord - 0.5;
        if (dot(from, from) > 0.25) discard;
        result = vec4(tint, 1.0);
    }
}"""

@SuppressLint("ViewConstructor")
private class Model3dSurface(context: Context, private val scene: Model3dScene) : GLSurfaceView(context), GLSurfaceView.Renderer {
    // Changed by touches and read when drawing, which is on another thread.
    @Volatile private var camera = Model3dCamera()
    @Volatile private var isTouched = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastFingers = 0

    private var drawnAt = 0L
    private var width = 1
    private var height = 1
    private var view = 0
    private var size = 0
    private var isMesh = 0
    private var eye = 0

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            camera = camera.copy(zoom = (camera.zoom * detector.scaleFactor).coerceIn(0.3f, 50f))
            return true
        }
    })

    init {
        setEGLContextClientVersion(3)
        setRenderer(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Not for going to the next picture of the chat.
        parent?.requestDisallowInterceptTouchEvent(true)
        if (!isTouched) {
            isTouched = true
            renderMode = RENDERMODE_WHEN_DIRTY
        }
        pinch.onTouchEvent(event)
        val lifted = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else -1
        val fingers = (0 until event.pointerCount).filter { it != lifted }
        val x = fingers.map { event.getX(it) }.average().toFloat()
        val y = fingers.map { event.getY(it) }.average().toFloat()
        if (event.actionMasked == MotionEvent.ACTION_MOVE && fingers.size == lastFingers) {
            val dx = (x - lastX) / getHeight()
            val dy = (y - lastY) / getHeight()
            camera = if (fingers.size > 1) {
                scene.pan(camera, dx, dy)
            } else {
                camera.copy(azimuth = camera.azimuth - dx * 4, elevation = (camera.elevation + dy * 4).coerceIn(-1.55f, 1.55f))
            }
        }
        lastX = x
        lastY = y
        lastFingers = fingers.size
        requestRender()
        return true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val program = GLES30.glCreateProgram()
        for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            GLES30.glAttachShader(program, shader)
        }
        GLES30.glLinkProgram(program)
        GLES30.glUseProgram(program)
        view = GLES30.glGetUniformLocation(program, "view")
        size = GLES30.glGetUniformLocation(program, "size")
        isMesh = GLES30.glGetUniformLocation(program, "isMesh")
        eye = GLES30.glGetUniformLocation(program, "eye")

        val positions = scene.model.positions
        val triangles = scene.model.triangles
        val buffers = IntArray(3).also { GLES30.glGenBuffers(3, it, 0) }
        fun fill(target: Int, buffer: Int, bytes: Int, write: ByteBuffer.() -> Unit) {
            val data = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()).apply(write)
            GLES30.glBindBuffer(target, buffer)
            GLES30.glBufferData(target, bytes, data, GLES30.GL_STATIC_DRAW)
        }
        fill(GLES30.GL_ARRAY_BUFFER, buffers[0], positions.size * 4) { asFloatBuffer().put(positions) }
        bind(program, "position", GLES30.GL_FLOAT, false)
        fill(GLES30.GL_ARRAY_BUFFER, buffers[1], scene.colors.size) { put(scene.colors).position(0) }
        bind(program, "color", GLES30.GL_UNSIGNED_BYTE, true)
        if (triangles != null) fill(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[2], triangles.size * 4) { asIntBuffer().put(triangles) }
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        fun part(shift: Int) = (Model3dScene.BACKGROUND shr shift and 255) / 255f
        GLES30.glClearColor(part(16), part(8), part(0), 1f)
    }

    private fun bind(program: Int, name: String, type: Int, isShare: Boolean) {
        val at = GLES30.glGetAttribLocation(program, name)
        GLES30.glEnableVertexAttribArray(at)
        GLES30.glVertexAttribPointer(at, 3, type, isShare, 0, 0)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        if (!isTouched && drawnAt != 0L) camera = camera.copy(azimuth = camera.azimuth + min(0.1f, (now - drawnAt) / 1e9f) * 0.25f)
        drawnAt = now
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val seen = scene.view(camera, width, height)
        val triangles = scene.model.triangles
        GLES30.glUniformMatrix4fv(view, 1, false, seen.matrix, 0)
        GLES30.glUniform3fv(eye, 1, seen.eye, 0)
        GLES30.glUniform1f(size, seen.pointSize)
        GLES30.glUniform1i(isMesh, if (triangles != null) 1 else 0)
        if (triangles != null) {
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, triangles.size, GLES30.GL_UNSIGNED_INT, 0)
        } else {
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, scene.model.pointCount)
        }
    }
}
