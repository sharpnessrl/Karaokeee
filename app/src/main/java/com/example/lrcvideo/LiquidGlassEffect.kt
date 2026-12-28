
package com.example.lrcvideo

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.io.IOException

@UnstableApi
class LiquidGlassEffect(
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float
) : GlEffect {

    override fun toGlShaderProgram(
        context: Context,
        useHdr: Boolean
    ): GlShaderProgram {
        return Program(context, useHdr)
    }

    private inner class Program(
        context: Context,
        useHdr: Boolean
    ) : BaseGlShaderProgram(useHdr, 1) {

        private val gl: GlProgram

        init {
            try {
                gl = GlProgram(
                    context,
                    "shaders/vertex_shader_liquid_glass_es2.glsl",
                    "shaders/liquid_glass.frag"
                )
            } catch (e: IOException) {
                throw VideoFrameProcessingException(e)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }

            gl.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )

            gl.setFloatsUniform(
                "uTexTransformationMatrix",
                GlUtil.create4x4IdentityMatrix()
            )
        }

        override fun configure(
            inputWidth: Int,
            inputHeight: Int
        ): Size {
            gl.setFloatsUniform(
                "uResolution",
                floatArrayOf(
                    inputWidth.toFloat(),
                    inputHeight.toFloat()
                )
            )

            gl.setFloatsUniform(
                "uPanelMin",
                floatArrayOf(
                    left,
                    inputHeight - bottom
                )
            )

            gl.setFloatsUniform(
                "uPanelMax",
                floatArrayOf(
                    right,
                    inputHeight - top
                )
            )

            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(
            inputTexId: Int,
            presentationTimeUs: Long
        ) {
            try {
                gl.use()

                gl.setSamplerTexIdUniform(
                    "uTexture",
                    inputTexId,
                    0
                )

                gl.bindAttributesAndUniforms()

                GLES20.glDrawArrays(
                    GLES20.GL_TRIANGLE_STRIP,
                    0,
                    4
                )

                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(
                    e,
                    presentationTimeUs
                )
            }
        }

        override fun release() {
            try {
                gl.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            } finally {
                super.release()
            }
        }
    }
}
