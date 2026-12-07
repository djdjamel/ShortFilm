package com.shortfilm.engine.effects

import com.shortfilm.domain.model.TransitionType

/**
 * OpenGL ES 2.0 shaders used by [GlTransitionRenderer] to composite two source textures
 * across a normalized transition progress `uProgress in [0.0, 1.0]`.
 */
object TransitionShaders {

    const val VERTEX_SHADER: String = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vTexCoord = aTexCoord;
        }
    """

    const val CROSS_DISSOLVE_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float alpha = smoothstep(0.0, 1.0, clamp(uProgress, 0.0, 1.0));
            vec4 colA = texture2D(uTexA, vTexCoord);
            vec4 colB = texture2D(uTexB, vTexCoord);
            gl_FragColor = mix(colA, colB, alpha);
        }
    """

    const val WHIP_PAN_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        uniform float uDirX;
        uniform float uDirY;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            float alpha = smoothstep(0.0, 1.0, p);
            float blurBell = sin(p * 3.14159265);
            vec2 dir = vec2(uDirX, uDirY);
            vec2 stepOffset = dir * 0.018 * blurBell;

            vec4 sumA = vec4(0.0);
            vec4 sumB = vec4(0.0);
            float totalWeight = 0.0;
            for (int i = -3; i <= 3; i++) {
                float fi = float(i);
                float w = 1.0 - (abs(fi) / 4.0);
                vec2 uvA = clamp(vTexCoord + stepOffset * fi + dir * p * 0.16, 0.0, 1.0);
                vec2 uvB = clamp(vTexCoord - stepOffset * fi - dir * (1.0 - p) * 0.16, 0.0, 1.0);
                sumA += texture2D(uTexA, uvA) * w;
                sumB += texture2D(uTexB, uvB) * w;
                totalWeight += w;
            }
            vec4 blurredA = sumA / totalWeight;
            vec4 blurredB = sumB / totalWeight;
            gl_FragColor = mix(blurredA, blurredB, alpha);
        }
    """

    const val FADE_WHITE_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            vec4 colA = texture2D(uTexA, vTexCoord);
            vec4 colB = texture2D(uTexB, vTexCoord);
            vec4 white = vec4(1.0, 1.0, 1.0, 1.0);
            if (p < 0.5) {
                float w = smoothstep(0.0, 0.5, p);
                gl_FragColor = mix(colA, white, w);
            } else {
                float w = smoothstep(0.5, 1.0, p);
                gl_FragColor = mix(white, colB, w);
            }
        }
    """

    const val SLIDE_LEFT_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = smoothstep(0.0, 1.0, clamp(uProgress, 0.0, 1.0));
            float splitX = 1.0 - p;
            if (vTexCoord.x < splitX) {
                vec2 uvA = vec2(clamp(vTexCoord.x + p, 0.0, 1.0), vTexCoord.y);
                gl_FragColor = texture2D(uTexA, uvA);
            } else {
                vec2 uvB = vec2(clamp(vTexCoord.x - splitX, 0.0, 1.0), vTexCoord.y);
                gl_FragColor = texture2D(uTexB, uvB);
            }
        }
    """

    const val SLIDE_RIGHT_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = smoothstep(0.0, 1.0, clamp(uProgress, 0.0, 1.0));
            if (vTexCoord.x < p) {
                vec2 uvB = vec2(clamp(1.0 - p + vTexCoord.x, 0.0, 1.0), vTexCoord.y);
                gl_FragColor = texture2D(uTexB, uvB);
            } else {
                vec2 uvA = vec2(clamp(vTexCoord.x - p, 0.0, 1.0), vTexCoord.y);
                gl_FragColor = texture2D(uTexA, uvA);
            }
        }
    """

    const val ZOOM_BLUR_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            float alpha = smoothstep(0.25, 0.75, p);
            float bell = sin(p * 3.14159265);
            vec2 center = vec2(0.5, 0.5);
            vec2 toCenter = center - vTexCoord;

            vec2 zoomA = center + (vTexCoord - center) * (1.0 - 0.35 * p);
            vec2 zoomB = center + (vTexCoord - center) * (1.30 - 0.30 * p);

            vec4 sumA = vec4(0.0);
            vec4 sumB = vec4(0.0);
            float totalW = 0.0;
            for (int i = 0; i < 6; i++) {
                float fi = float(i) / 5.0;
                float w = 1.0 - fi * 0.5;
                vec2 radialStep = toCenter * (0.08 * bell * fi);
                sumA += texture2D(uTexA, clamp(zoomA + radialStep, 0.0, 1.0)) * w;
                sumB += texture2D(uTexB, clamp(zoomB - radialStep, 0.0, 1.0)) * w;
                totalW += w;
            }
            gl_FragColor = mix(sumA / totalW, sumB / totalW, alpha);
        }
    """

    const val LUMA_WIPE_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            vec4 colA = texture2D(uTexA, vTexCoord);
            vec4 colB = texture2D(uTexB, vTexCoord);
            float lumaB = dot(colB.rgb, vec3(0.2126, 0.7152, 0.0722));
            float mapVal = lumaB * 0.65 + vTexCoord.x * 0.35;
            float softness = 0.14;
            float threshold = p * (1.0 + softness * 2.0) - softness;
            float mask = smoothstep(threshold - softness, threshold + softness, mapVal);
            gl_FragColor = mix(colB, colA, mask);
        }
    """

    const val GLITCH_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            float bell = sin(p * 3.14159265);
            float bandY = floor(vTexCoord.y * 14.0);
            float tick = floor(p * 16.0);
            float randBand = fract(sin(bandY * 43.17 + tick * 19.31) * 43758.5453);
            float sliceActive = step(0.58, randBand);
            float sliceShift = (randBand - 0.5) * 0.14 * bell * sliceActive;
            float rgbOffset = 0.028 * bell;

            vec2 baseUv = vec2(clamp(vTexCoord.x + sliceShift, 0.0, 1.0), vTexCoord.y);
            vec2 uvR = vec2(clamp(baseUv.x + rgbOffset, 0.0, 1.0), baseUv.y);
            vec2 uvB = vec2(clamp(baseUv.x - rgbOffset, 0.0, 1.0), baseUv.y);

            vec4 colA = vec4(
                texture2D(uTexA, uvR).r,
                texture2D(uTexA, baseUv).g,
                texture2D(uTexA, uvB).b,
                1.0
            );
            vec4 colB = vec4(
                texture2D(uTexB, uvR).r,
                texture2D(uTexB, baseUv).g,
                texture2D(uTexB, uvB).b,
                1.0
            );
            float mixFactor = smoothstep(0.18, 0.82, p);
            gl_FragColor = mix(colA, colB, mixFactor);
        }
    """

    fun fragmentShaderFor(type: TransitionType): String? = when (type) {
        TransitionType.CROSS_DISSOLVE -> CROSS_DISSOLVE_FRAGMENT_SHADER
        TransitionType.WHIP_PAN -> WHIP_PAN_FRAGMENT_SHADER
        TransitionType.FADE_WHITE -> FADE_WHITE_FRAGMENT_SHADER
        TransitionType.SLIDE_LEFT -> SLIDE_LEFT_FRAGMENT_SHADER
        TransitionType.SLIDE_RIGHT -> SLIDE_RIGHT_FRAGMENT_SHADER
        TransitionType.ZOOM_BLUR -> ZOOM_BLUR_FRAGMENT_SHADER
        TransitionType.LUMA_WIPE -> LUMA_WIPE_FRAGMENT_SHADER
        TransitionType.GLITCH -> GLITCH_FRAGMENT_SHADER
        TransitionType.CUT, TransitionType.MATCH_CUT, TransitionType.FADE_BLACK -> null
    }
}
