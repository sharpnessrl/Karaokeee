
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
    private val panelLeft: Float,
    private val panelTop: Float,
    private val panelRight: Float,
    private val panelBottom: Float,
    private val cornerRadius: Float = 40f,
    private val refractionStrength: Float = 23f,
    private val chromaticAberration: Float = 1.2f,
    private val opacity: Float = 1f
) : GlEffect {

    override fun toGlShaderProgram(
        context: Context,
        useHdr: Boolean
    ): GlShaderProgram {
        return LiquidGlassShaderProgram(
            context = context,
            useHdr = useHdr,
            panelLeft = panelLeft,
            panelTop = panelTop,
            panelRight = panelRight,
            panelBottom = panelBottom,
            cornerRadius = cornerRadius,
            refractionStrength = refractionStrength,
            chromaticAberration = chromaticAberration,
            opacity = opacity
        )
    }

    @UnstableApi
    private class LiquidGlassShaderProgram(
        context: Context,
        useHdr: Boolean,
        private val panelLeft: Float,
        private val panelTop: Float,
        private val panelRight: Float,
        private val panelBottom: Float,
        private val cornerRadius: Float,
        private val refractionStrength: Float,
        private val chromaticAberration: Float,
        private val opacity: Float
    ) : BaseGlShaderProgram(useHdr, 1) {

        private val program: GlProgram

        init {
            try {
                program = GlProgram(
                    context,
                    "shaders/vertex_shader_liquid_glass_es2.glsl",
                    "shaders/liquid_glass.frag"
                )
            } catch (e: IOException) {
                throw VideoFrameProcessingException(e)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }

            program.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )

            program.setFloatsUniform(
                "uTexTransformationMatrix",
                GlUtil.create4x4IdentityMatrix()
            )

            program.setFloatUniform(
                "uCornerRadius",
                cornerRadius.coerceAtLeast(0f)
            )

            program.setFloatUniform(
                "uRefractionStrength",
                refractionStrength.coerceAtLeast(0f)
            )

            program.setFloatUniform(
                "uChromaticAberration",
                chromaticAberration.coerceAtLeast(0f)
            )

            program.setFloatUniform(
                "uOpacity",
                opacity.coerceIn(0f, 1f)
            )
        }

        override fun configure(
            inputWidth: Int,
            inputHeight: Int
        ): Size {
            /*
             * Canvas использует начало координат сверху слева.
             * OpenGL использует начало координат снизу слева.
             *
             * Поэтому координаты панели по Y необходимо перевернуть.
             */
            val glPanelTop = inputHeight - panelBottom
            val glPanelBottom = inputHeight - panelTop

            program.setFloatsUniform(
                "uResolution",
                floatArrayOf(
                    inputWidth.toFloat(),
                    inputHeight.toFloat()
                )
            )

            program.setFloatsUniform(
                "uPanelMin",
                floatArrayOf(
                    panelLeft,
                    glPanelTop
                )
            )

            program.setFloatsUniform(
                "uPanelMax",
                floatArrayOf(
                    panelRight,
                    glPanelBottom
                )
            )

            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(
            inputTexId: Int,
            presentationTimeUs: Long
        ) {
            try {
                program.use()

                program.setSamplerTexIdUniform(
                    "uTexture",
                    inputTexId,
                    0
                )

                program.bindAttributesAndUniforms()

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
                program.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            } finally {
                super.release()
            }
        }
    }
}
