package app.simplifymy.gallery.core.codec

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class TimedSurface(surface: Surface, val width: Int, val height: Int) {

    val pixels: ByteBuffer = ByteBuffer.allocateDirect(width * height * RGBA_BYTES)
    val stride = width * RGBA_BYTES

    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config = chooseConfig()
    private val context =
        EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
    private val window = run {
        check(FfmpegNative.setSurfaceSize(surface, width, height)) { "Couldn't size the export surface" }
        EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
    }

    init {
        check(EGL14.eglMakeCurrent(display, window, window, context)) { "Couldn't open the export surface" }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT))
        GLES20.glLinkProgram(program)
        GLES20.glUseProgram(program)
        val corner = GLES20.glGetAttribLocation(program, "corner")
        GLES20.glEnableVertexAttribArray(corner)
        GLES20.glVertexAttribPointer(corner, 2, GLES20.GL_FLOAT, false, 0, CORNERS)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, IntArray(1).also { GLES20.glGenTextures(1, it, 0) }[0])
        listOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER).forEach {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, it, GLES20.GL_NEAREST)
        }
        listOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T).forEach {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, it, GLES20.GL_CLAMP_TO_EDGE)
        }
        GLES20.glViewport(0, 0, width, height)
    }

    fun show(timeUs: Long) {
        pixels.rewind()
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels,
        )
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(display, window, timeUs * 1_000)
        check(EGL14.eglSwapBuffers(display, window)) { "Couldn't hand the frame over" }
    }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, window)
        EGL14.eglDestroyContext(display, context)
    }

    private fun chooseConfig(): EGLConfig {
        check(EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) { "EGL isn't available" }
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, IntArray(1), 0)
        return checkNotNull(found[0]) { "No EGL configuration fits" }
    }

    private fun shader(type: Int, source: String): Int = GLES20.glCreateShader(type).also {
        GLES20.glShaderSource(it, source)
        GLES20.glCompileShader(it)
    }
}

private const val RGBA_BYTES = 4
private const val VERTEX = """
attribute vec2 corner;
varying vec2 at;
void main() {
    at = vec2(corner.x, 1.0 - corner.y);
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
}
"""
private const val FRAGMENT = """
precision mediump float;
uniform sampler2D picture;
varying vec2 at;
void main() {
    gl_FragColor = texture2D(picture, at);
}
"""
private val CORNERS = ByteBuffer.allocateDirect(8 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
    .put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
    .apply { rewind() }
